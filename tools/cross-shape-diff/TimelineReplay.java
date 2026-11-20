import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;

import java.io.BufferedWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * TimelineReplay —— 时间轴对账的 P-old / P-clk 驱动器（2026-11-20，阶段 2）。
 *
 * <p>它调用生产 {@code SpringTrail}（反射，同 {@code CrossShapeDiff.TrailDriver}），
 * 输入是实机 {@code detail-ticks/trails} 导出的统一 tick 序列：
 * <pre>tick_seq,wall_ms,prev_line,line,cx,cy,w,h,jump_mask</pre>
 * 输出逐 tick 的几何与 M2 所需的时间账：
 * <pre>tick_seq,wall_ms,raw_dt_ms,provided_dt_ms,consumed_ms,sim_ms,lag_ms,...
 *      x0..y3,px0..py3,jump,clock_nanos</pre>
 *
 * <h2>两种模式</h2>
 * <ul>
 *   <li><b>update</b>：调用 {@code SpringTrail.update(dt)}。dt 按 0.9.162
 *       {@code CaretAnimator.tick()} 的规则搬运（行号见 REPORT）：
 *       {@code dt = min(rawDt, MAX_DT)}；{@code rawDt > 0.1s} 时短恢复取 8ms、
 *       长恢复取 rawDt（{@code CaretAnimator.java:1693-1742}）。用旧 classes 跑即 P-old。</li>
 *   <li><b>clocked</b>：调用现行 {@code updateClocked(...)}（R1/R2），同一时刻做一次
 *       「完整覆盖」的 {@code resolvePaintGeometry}（R3/R4）——即 T-B 的 EDT 零等待理想上屏。
 *       用现行 classes 跑即 P-clk。</li>
 * </ul>
 *
 * <h2>M2（时间滞后）</h2>
 * <p>{@code Lag(t) = wall_ms(t) − Σ consumed_ms}，起点是输入的第一个 tick
 * （跳变前的静止 tick）。consumed 是本次 tick 真正喂进弹簧/时钟的模拟时间：
 * <ul>
 *   <li>update 模式：consumed = providedDt；</li>
 *   <li>clocked 模式：跳变帧按 {@code TrailClock.onJump} 的实际返回
 *       （clocked 路径 = min(providedDt, nominal)，否则 providedDt）；
 *       恢复帧 = providedDt；暂停帧 = 0；其余 = 时钟推进量
 *       （{@code tickNanos − 调用前 clockNanos}）。</li>
 * </ul>
 * 这些都是生产状态/一行为准，不重算弹簧几何。
 *
 * <h2>用法</h2>
 * <pre>
 * java TimelineReplay --input ticks.csv --mode update --out p-old.csv
 * java TimelineReplay --input ticks.csv --mode clocked --out p-clk.csv
 *      [--nominal 0.004166666666666667] [--max-dt 0.03333333333333333]
 *      [--shortfall-tick 5 --shortfall-ms 10]   # AC-3：故意少给 10ms
 * </pre>
 * 失败打印原因并非零退出；输出已存在时失败不覆盖。
 */
public final class TimelineReplay {

    private static final double ANIMATION_LENGTH = 0.1;
    private static final double SHORT_ANIMATION_LENGTH = 0.11;
    private static final double TRAIL_SIZE = 1.0;
    private static final float STRETCH_K = 4.5f;
    private static final float SLOPE = 0f;
    private static final float SMOOTH = 0f;
    private static final int GLOW_PAD = 11;

    // 与 0.9.162 / 0.9.165 的 CaretAnimator 常量一致（行号见 REPORT）
    private static final double RECOVERY_GAP = 0.1;        // CaretAnimator.java:248
    private static final double RECOVERY_STEP_CAP = 0.5;   // CaretAnimator.java:266
    private static final double ACTIVE_DELAY = 0.008;      // ACTIVE_DELAY_MS = 8

    public static void main(String[] args) {
        try {
            Map<String, String> opts = parseArgs(args);
            run(opts);
        } catch (Throwable t) {
            System.err.println("TIMELINE-REPLAY RESULT: FAILED "
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace();
            System.exit(1);
        }
    }

    private static void run(Map<String, String> opts) throws Exception {
        Path input = Paths.get(require(opts, "input"));
        Path out = Paths.get(require(opts, "out"));
        String mode = opts.getOrDefault("mode", "update");
        if (!mode.equals("update") && !mode.equals("clocked")) {
            throw new IllegalArgumentException("mode 只能是 update / clocked");
        }
        double nominal = Double.parseDouble(opts.getOrDefault(
                "nominal", Double.toString(1.0 / 240)));
        double maxDt = Double.parseDouble(opts.getOrDefault(
                "max-dt", Double.toString(1.0 / 30)));
        long shortfallTick = opts.containsKey("shortfall-tick")
                ? Long.parseLong(opts.get("shortfall-tick")) : Long.MIN_VALUE;
        double shortfallMs = Double.parseDouble(opts.getOrDefault("shortfall-ms", "0"));
        int pad = Integer.parseInt(opts.getOrDefault("pad", Integer.toString(GLOW_PAD)));

        if (Files.exists(out)) {
            throw new IllegalStateException("输出已存在，不覆盖：" + out);
        }
        List<Tick> ticks = readTicks(input);
        if (ticks.size() < 2) {
            throw new IllegalArgumentException("输入至少要有 2 个 tick");
        }

        Driver d = new Driver(mode);
        Tick first = ticks.get(0);
        d.setTarget(first.cx, first.cy, first.w, first.h);

        try (BufferedWriter w = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
            w.write("tick_seq,wall_ms,raw_dt_ms,provided_dt_ms,consumed_ms,sim_ms,lag_ms,"
                    + "x0,y0,x1,y1,x2,y2,x3,y3,px0,py0,px1,py1,px2,py2,px3,py3,"
                    + "jump,clock_nanos,clock_active");
            w.newLine();

            double simMs = 0.0;
            double prevWall = first.wallMs;
            Tick prev = first;
            for (int i = 1; i < ticks.size(); i++) {
                Tick t = ticks.get(i);
                double rawDt = (t.wallMs - prevWall) / 1000.0;
                if (!(rawDt > 0.0)) {
                    throw new IllegalStateException("tick " + t.seq + " 的墙钟间隔非正");
                }
                boolean recovery = rawDt > RECOVERY_GAP;
                double provided = recovery
                        ? (rawDt <= RECOVERY_STEP_CAP ? ACTIVE_DELAY : rawDt)
                        : Math.min(rawDt, maxDt);
                if (t.seq == shortfallTick) {
                    provided = Math.max(0.0, provided - shortfallMs / 1000.0);
                }
                boolean jump = t.cx != prev.cx || t.cy != prev.cy
                        || t.w != prev.w || t.h != prev.h;
                if (jump) {
                    d.applyCharsMoved(semanticCharsMoved(
                            true, (int) Math.round(prev.line), (int) Math.round(t.line)));
                    d.setTarget(t.cx, t.cy, t.w, t.h);
                }

                double consumed;
                double[] geom;
                double[] paint;
                long clockNanos = 0;
                boolean clockActive = false;
                if (mode.equals("update")) {
                    d.update(provided);
                    geom = d.coords();
                    paint = geom;
                    consumed = provided;
                } else {
                    long tickNs = Math.round(t.wallMs * 1_000_000.0);
                    long before = d.clockNanos();
                    boolean activeBefore = d.clockActive();
                    boolean awaitingBefore = activeBefore && d.clockAwaiting();
                    d.updateClocked(provided, tickNs, nominal, maxDt, recovery);
                    long after = d.clockNanos();
                    if (jump) {
                        boolean cross = !d.corners[0].lastJumpWasShort();
                        boolean clockedPath = cross && !recovery;
                        consumed = clockedPath ? Math.min(provided, nominal) : provided;
                    } else if (recovery) {
                        consumed = provided;
                    } else if (!activeBefore) {
                        // tickDt 首句 !active：原样返回 providedDt（时钟不推进）
                        consumed = provided;
                    } else if (awaitingBefore) {
                        // R2 暂停：返回 0；50ms 兜底那一 tick 返回 providedDt 且 clockNanos 对齐
                        consumed = (after == tickNs) ? provided : 0.0;
                    } else {
                        // 非暂停：dt = tickNanos − clockNanos
                        consumed = (tickNs - before) / 1_000_000_000.0;
                    }
                    d.resolvePaintGeometry(tickNs, maxDt, pad, null,
                            new java.awt.Rectangle(0, 0, 100000, 100000));
                    geom = d.coords();
                    paint = d.paintCoords();
                    clockNanos = d.clockNanos();
                    clockActive = d.clockActive();
                }
                simMs += consumed * 1000.0;
                double lagMs = t.wallMs - simMs;

                StringBuilder sb = new StringBuilder();
                sb.append(t.seq).append(',')
                        .append(fmt(t.wallMs)).append(',')
                        .append(fmt(rawDt * 1000.0)).append(',')
                        .append(fmt(provided * 1000.0)).append(',')
                        .append(fmt(consumed * 1000.0)).append(',')
                        .append(fmt(simMs)).append(',')
                        .append(fmt(lagMs));
                for (double v : geom) {
                    sb.append(',').append(fmt(v));
                }
                for (double v : paint) {
                    sb.append(',').append(fmt(v));
                }
                sb.append(',').append(jump ? 1 : 0)
                        .append(',').append(clockNanos)
                        .append(',').append(clockActive ? 1 : 0);
                w.write(sb.toString());
                w.newLine();
                prevWall = t.wallMs;
                prev = t;
            }
        }
        System.out.println("TIMELINE-REPLAY RESULT: OK mode=" + mode
                + " ticks=" + (ticks.size() - 1) + " out=" + out);
    }

    private static String fmt(double v) {
        return Double.toString(v);
    }

    private static String require(Map<String, String> opts, String key) {
        String v = opts.get(key);
        if (v == null || v.isEmpty()) {
            throw new IllegalArgumentException("缺少 --" + key);
        }
        return v;
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> opts = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) {
                throw new IllegalArgumentException("未知参数：" + a);
            }
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("参数缺值：" + a);
            }
            opts.put(a.substring(2), args[++i]);
        }
        return opts;
    }

    // ==================== 输入 ====================

    private record Tick(long seq, double wallMs, double prevLine, double line,
                        double cx, double cy, double w, double h) {
    }

    private static List<Tick> readTicks(Path file) throws Exception {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("空输入：" + file);
        }
        String[] head = lines.get(0).split(",");
        Map<String, Integer> idx = new LinkedHashMap<>();
        for (int i = 0; i < head.length; i++) {
            idx.put(head[i], i);
        }
        for (String k : new String[]{"tick_seq", "wall_ms", "prev_line", "line",
                "cx", "cy", "w", "h"}) {
            if (!idx.containsKey(k)) {
                throw new IllegalArgumentException("输入缺列：" + k);
            }
        }
        List<Tick> out = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty()) {
                continue;
            }
            String[] v = line.split(",");
            out.add(new Tick(
                    Long.parseLong(v[idx.get("tick_seq")]),
                    Double.parseDouble(v[idx.get("wall_ms")]),
                    Double.parseDouble(v[idx.get("prev_line")]),
                    Double.parseDouble(v[idx.get("line")]),
                    Double.parseDouble(v[idx.get("cx")]),
                    Double.parseDouble(v[idx.get("cy")]),
                    Double.parseDouble(v[idx.get("w")]),
                    Double.parseDouble(v[idx.get("h")])));
        }
        return out;
    }

    // ==================== 生产反射驱动 ====================

    static final class Driver {
        private final Object trail;
        private final Method setTarget;
        private final Method applyCharsMoved;
        private final Method update;
        private final Method updateClocked;
        private final Method resolvePaintGeometry;
        final TrailCorner[] corners;
        private final Object clock;
        private final Method clockNanos;
        private final Method clockActive;
        private final Method clockAwaiting;
        private final double[] paintX = new double[4];
        private final double[] paintY = new double[4];

        Driver(String mode) throws Exception {
            NeovideConfig cfg = new NeovideConfig();
            cfg.animationLength = (float) ANIMATION_LENGTH;
            cfg.shortAnimationLength = (float) SHORT_ANIMATION_LENGTH;
            cfg.trailSize = (float) TRAIL_SIZE;
            cfg.typingMaxChars = 3f;
            cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(STRETCH_K, SMOOTH, SLOPE);
            Class<?> st = Class.forName(
                    "com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
            Constructor<?> ctor = st.getDeclaredConstructor(NeovideConfig.class);
            ctor.setAccessible(true);
            trail = ctor.newInstance(cfg);
            setTarget = st.getDeclaredMethod("setTarget",
                    double.class, double.class, double.class, double.class);
            setTarget.setAccessible(true);
            applyCharsMoved = st.getDeclaredMethod("applyCharsMoved", int.class);
            applyCharsMoved.setAccessible(true);
            update = st.getDeclaredMethod("update", double.class);
            update.setAccessible(true);
            // 0.9.162 没有 updateClocked / resolvePaintGeometry：只在 clocked 模式反射，
            // update 模式（P-old）不触碰它们。
            Object clockObj = null;
            Method uc = null;
            Method rpg = null;
            Method nanos = null;
            Method active = null;
            Method awaiting = null;
            if (mode.equals("clocked")) {
                uc = st.getDeclaredMethod("updateClocked",
                        double.class, long.class, double.class, double.class, boolean.class);
                uc.setAccessible(true);
                rpg = st.getDeclaredMethod("resolvePaintGeometry",
                        long.class, double.class, int.class, java.awt.Rectangle.class,
                        java.awt.Rectangle.class, double[].class, double[].class);
                rpg.setAccessible(true);
            }
            updateClocked = uc;
            resolvePaintGeometry = rpg;

            Field cornersField = st.getDeclaredField("corners");
            cornersField.setAccessible(true);
            corners = (TrailCorner[]) cornersField.get(trail);

            if (mode.equals("clocked")) {
                Field clockField = st.getDeclaredField("clock");
                clockField.setAccessible(true);
                clockObj = clockField.get(trail);
                nanos = clockObj.getClass().getDeclaredMethod("clockNanosForProbe");
                nanos.setAccessible(true);
                active = clockObj.getClass().getDeclaredMethod("isActive");
                active.setAccessible(true);
                awaiting = clockObj.getClass().getDeclaredMethod("isAwaitingFirstPaint");
                awaiting.setAccessible(true);
            }
            clock = clockObj;
            clockNanos = nanos;
            clockActive = active;
            clockAwaiting = awaiting;

            // 实验开 + 前缘贴合关（与实机配置 crossShapeExperiment=true 一致）
            Method setExp = st.getDeclaredMethod("setCrossShapeExperiment", boolean.class);
            setExp.setAccessible(true);
            setExp.invoke(trail, true);
            Method setSnap = st.getDeclaredMethod("setLeadingSnap", boolean.class);
            setSnap.setAccessible(true);
            setSnap.invoke(trail, false);
        }

        void setTarget(double cx, double cy, double w, double h) throws Exception {
            setTarget.invoke(trail, cx, cy, w, h);
        }

        void applyCharsMoved(int chars) throws Exception {
            applyCharsMoved.invoke(trail, chars);
        }

        void update(double dt) throws Exception {
            update.invoke(trail, dt);
        }

        void updateClocked(double dt, long tickNs, double nominal, double maxDt,
                           boolean recovery) throws Exception {
            updateClocked.invoke(trail, dt, tickNs, nominal, maxDt, recovery);
        }

        void resolvePaintGeometry(long paintNs, double maxDt, int pad,
                                  java.awt.Rectangle clip, java.awt.Rectangle paintable)
                throws Exception {
            resolvePaintGeometry.invoke(trail, paintNs, maxDt, pad, clip, paintable,
                    paintX, paintY);
        }

        double[] coords() {
            double[] out = new double[8];
            for (int i = 0; i < 4; i++) {
                out[i * 2] = corners[i].getCurrentX();
                out[i * 2 + 1] = corners[i].getCurrentY();
            }
            return out;
        }

        double[] paintCoords() {
            double[] out = new double[8];
            for (int i = 0; i < 4; i++) {
                out[i * 2] = paintX[i];
                out[i * 2 + 1] = paintY[i];
            }
            return out;
        }

        long clockNanos() throws Exception {
            return (Long) clockNanos.invoke(clock);
        }

        boolean clockActive() throws Exception {
            return (Boolean) clockActive.invoke(clock);
        }

        boolean clockAwaiting() throws Exception {
            return (Boolean) clockAwaiting.invoke(clock);
        }
    }

    private static int semanticCharsMoved(boolean sameVisualBlock, int prevLine, int line)
            throws Exception {
        Class<?> st = Class.forName(
                "com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Method m = st.getDeclaredMethod("semanticCharsMoved",
                boolean.class, int.class, int.class);
        m.setAccessible(true);
        return (Integer) m.invoke(null, sameVisualBlock, prevLine, line);
    }
}
