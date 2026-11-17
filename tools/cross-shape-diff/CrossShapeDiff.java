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
import java.util.Random;

/**
 * CrossShapeDiff —— 跨行 A-like 与真上游逐帧对照的本项目驱动器（2026-11-17，阶段 B）。
 *
 * <p><b>它调用生产 {@code SpringTrail}，不复刻弹簧 / rank / jump / 时钟算法</b>
 * （照 {@code tools/e01-replay/E01Replay.java} 的反射写法）。上游侧由
 * {@code upstream-oracle.mjs} 用 node:vm 执行用户本机扩展原文，两边共用同一份
 * 帧文件（本驱动器生成）。
 *
 * <h2>两种时序</h2>
 * <ul>
 *   <li><b>T-A 同时序</b>：理想 240 Hz（4.1667ms），{@code dt = min(Δ, 1/30)}，
 *       走生产 {@code update(dt)}（不经首帧时钟）。只检验公式与分支。</li>
 *   <li><b>T-B 生产时序</b>：走生产 {@code updateClocked(...)}（R1/R2），
 *       帧时刻同时是「tick 时刻」与「paint 时刻」（同一时刻先 tick 后完整 paint，
 *       等价于 EDT 零等待的理想化生产链）；几何取生产
 *       {@code SpringTrail.resolvePaintGeometry}（R3/R4）的输出。
 *       T-B − T-A 的差 = X3/X4 的贡献。</li>
 * </ul>
 *
 * <h2>用法</h2>
 * <pre>
 *   java CrossShapeDiff --scenario C1 --mode ta --out <目录> [--w 2] [--h 20]
 *        [--char-w 8] [--line-h 20] [--seed 20261117]
 *   java CrossShapeDiff --scenario G1 --mode tb --out <目录>
 *   java CrossShapeDiff --selftest            （AC-1 自检：C4 首帧 + 确定性）
 * </pre>
 * 输出：{@code <ID>-frames.csv}（喂给上游对照器）、{@code <ID>-ours.csv}（本项目逐帧）、
 * {@code <ID>-meta.txt}（配置与场景参数，REPORT 引用）。已存在同名文件则失败，不覆盖。
 *
 * <p>rank / branch 的口径：branch = 生产 {@code TrailCorner.lastJumpWasShort()}（逐角），
 * rank 由「jump 后的时长匹配哪一档」反推不可靠（hardSnap 会覆盖），所以 rank 输出的是
 * <b>生产 assignRanks 的实际排序结果</b>：反射读 corners 数组顺序不变，用 jump 后各角
 * 时长与理论档位比对标注「反推」；locked_count = 时长 ≤ 20ms 的角数（两边同口径）。
 */
public final class CrossShapeDiff {

    // ==== 实机配置（PROMPT §1.2；REPORT 列出全部取值）====
    private static final double ANIMATION_LENGTH = 0.1;
    private static final double SHORT_ANIMATION_LENGTH = 0.13;
    private static final double TRAIL_SIZE = 1.0;
    private static final float STRETCH_K = 4.5f;
    private static final float SLOPE = 0f;
    private static final float SMOOTH = 0f;
    private static final double NOMINAL_DT = 1.0 / 240;
    private static final double MAX_DT = 1.0 / 30;
    private static final int GLOW_PAD = 11;      // ceil(0.161×20)+4 ≈ 8；取生产同式见 meta
    private static final long SEED = 20261117L;

    public static void main(String[] args) {
        try {
            Map<String, String> opts = parseArgs(args);
            if (opts.containsKey("selftest")) {
                selftest();
                return;
            }
            String scenario = require(opts, "scenario");
            String mode = opts.getOrDefault("mode", "ta");
            if (!mode.equals("ta") && !mode.equals("tb")) {
                throw new IllegalArgumentException("mode 只能是 ta / tb");
            }
            Path out = Paths.get(require(opts, "out"));
            double w = Double.parseDouble(opts.getOrDefault("w", "2"));
            double h = Double.parseDouble(opts.getOrDefault("h", "20"));
            double charW = Double.parseDouble(opts.getOrDefault("char-w", "8"));
            double lineH = Double.parseDouble(opts.getOrDefault("line-h", "20"));
            long seed = Long.parseLong(opts.getOrDefault("seed", Long.toString(SEED)));
            run(scenario, mode, out, w, h, charW, lineH, seed);
        } catch (Throwable t) {
            System.err.println("CROSS-SHAPE-DIFF RESULT: FAILED "
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
            t.printStackTrace();
            System.exit(1);
        }
    }

    // ==================== 场景生成 ====================

    /** 一个目标事件：tMs 时刻光标左上角到达 (col×charW, line×lineH)。 */
    record Target(double tMs, double col, double line) {
    }

    /** 生成场景的目标事件序列（不含初始吸附事件；初始位置由 initial() 给）。 */
    static List<Target> scenarioTargets(String id, double charW, double lineH, long seed) {
        List<Target> t = new ArrayList<>();
        switch (id) {
            case "C1":  // 行尾第 40 列 Enter → 下一行第 4 列
                t.add(new Target(100, 4, 1));
                break;
            case "C2":  // 第 10 列 Enter → 下一行第 0 列
                t.add(new Target(100, 0, 1));
                break;
            case "C3":  // 行首 Backspace 合并到上一行第 40 列
                t.add(new Target(100, 40, 0));
                break;
            case "C4":  // Down 同列（纯纵向）
                t.add(new Target(100, 10, 1));
                break;
            case "C5":  // C1 后 +60ms 同行右移 1 字（X1）
                t.add(new Target(100, 4, 1));
                t.add(new Target(160, 5, 1));
                break;
            case "G1": {  // 300ms 向下 20 行，每 4.17ms 一个目标，列 ±3 字抖动
                Random r = new Random(seed);
                double col = 20;
                for (int i = 1; i <= 72; i++) {
                    double line = i * (20.0 / 72.0);
                    col = 20 + (r.nextInt(7) - 3);
                    t.add(new Target(100 + i * (300.0 / 72.0), col, line));
                }
                break;
            }
            case "G2": {  // 同 G1 但每帧跨 2–3 行（加速）
                Random r = new Random(seed);
                double line = 0;
                for (int i = 1; i <= 24; i++) {
                    line += 2 + r.nextInt(2);
                    double col = 20 + (r.nextInt(7) - 3);
                    t.add(new Target(100 + i * 12.5, col, line));
                }
                break;
            }
            case "G3": {  // 同 G1 但目标间隔 2–12ms 不均匀（离电）
                Random r = new Random(seed);
                double now = 100;
                double line = 0;
                while (line < 20) {
                    now += 2 + r.nextInt(11);
                    line += 20.0 / 40.0;
                    double col = 20 + (r.nextInt(7) - 3);
                    t.add(new Target(now, col, Math.min(line, 20)));
                }
                break;
            }
            case "L1":  // 一次 1600px 大跳（X2 钳制）
                t.add(new Target(100, 1600.0 / charW, 0));
                break;
            default:
                throw new IllegalArgumentException("未知场景：" + id);
        }
        return t;
    }

    /** 场景初始位置（左上角，字符格坐标）。 */
    static Target initial(String id) {
        switch (id) {
            case "C1": return new Target(0, 40, 0);
            case "C2": return new Target(0, 10, 0);
            case "C3": return new Target(0, 0, 1);
            case "C4": return new Target(0, 10, 0);
            case "C5": return new Target(0, 40, 0);
            case "G1": case "G2": case "G3": return new Target(0, 20, 0);
            case "L1": return new Target(0, 0, 0);
            default: throw new IllegalArgumentException("未知场景：" + id);
        }
    }

    // ==================== 驱动 ====================

    private static void run(String scenario, String mode, Path out, double w, double h,
                            double charW, double lineH, long seed) throws Exception {
        List<Target> targets = scenarioTargets(scenario, charW, lineH, seed);
        Target init = initial(scenario);
        double lastT = targets.get(targets.size() - 1).tMs();
        double endMs = lastT + 400;    // 尾巴 400ms：足够 100ms 弹簧收敛
        double stepMs = 1000.0 / 240;

        // 偏移：上游忽略 x<=0&&y<=0，且 C3/G 场景有 col=0 → 整体 +200px/+200px
        final double offX = 200, offY = 200;

        Files.createDirectories(out);
        Path framesPath = out.resolve(scenario + "-" + mode + "-frames.csv");
        Path oursPath = out.resolve(scenario + "-" + mode + "-ours.csv");
        Path metaPath = out.resolve(scenario + "-" + mode + "-meta.txt");
        for (Path p : new Path[]{framesPath, oursPath, metaPath}) {
            if (Files.exists(p)) {
                throw new IllegalStateException("输出已存在，不覆盖：" + p);
            }
        }

        TrailDriver driver = new TrailDriver(w, h);
        // 初始吸附（两边一致：无动画）
        double cx = offX + init.col() * charW + w / 2;
        double cy = offY + init.line() * lineH + h / 2;
        driver.setTarget(cx, cy, w, h);

        try (BufferedWriter fw = Files.newBufferedWriter(framesPath, StandardCharsets.UTF_8);
             BufferedWriter ow = Files.newBufferedWriter(oursPath, StandardCharsets.UTF_8)) {
            fw.write("frame,t_ms,target_left,target_top,width,height");
            fw.newLine();
            // 初始行（对照器用它初始化）
            fw.write(String.format(Locale.ROOT, "0,0.0,%s,%s,%s,%s",
                    fmt(offX + init.col() * charW), fmt(offY + init.line() * lineH), fmt(w), fmt(h)));
            fw.newLine();
            ow.write("scenario,mode,frame,t_ms,x0,y0,x1,y1,x2,y2,x3,y3,"
                    + "len0,len1,len2,len3,branch0,branch1,branch2,branch3,"
                    + "locked_count,width_x,width_perp,area,jumped,clock_active");
            ow.newLine();

            int ti = 0;
            double prevMs = 0;
            int frame = 0;
            double curCol = init.col(), curLine = init.line();
            double prevCol = curCol, prevLine = curLine;
            for (double t = stepMs; t <= endMs + 1e-9; t += stepMs) {
                frame++;
                // 采样保持：应用所有 tMs <= t 的目标（每帧最多一次 move 语义由
                // 「只保留最后一个」实现；中间目标在同帧内被覆盖 —— 与上游 rAF 一致）
                boolean moved = false;
                while (ti < targets.size() && targets.get(ti).tMs() <= t + 1e-9) {
                    prevCol = curCol;
                    prevLine = curLine;
                    curCol = targets.get(ti).col();
                    curLine = targets.get(ti).line();
                    ti++;
                    moved = true;
                }
                double left = offX + curCol * charW;
                double top = offY + curLine * lineH;
                fw.write(String.format(Locale.ROOT, "%d,%s,%s,%s,%s,%s",
                        frame, fmt(t), fmt(left), fmt(top), fmt(w), fmt(h)));
                fw.newLine();

                double dt = Math.min((t - prevMs) / 1000.0, MAX_DT);
                prevMs = t;
                long tickNs = Math.round(t * 1_000_000.0);
                boolean jumped;
                double[] geom = new double[8];
                boolean clockActive;
                if (moved) {
                    int chars = semantic(prevLine, curLine);
                    driver.applyCharsMoved(chars);
                    driver.setTarget(left + w / 2, top + h / 2, w, h);
                }
                if (mode.equals("ta")) {
                    jumped = driver.update(dt);
                    System.arraycopy(driver.coords(), 0, geom, 0, 8);
                    clockActive = false;
                } else {
                    jumped = driver.updateClocked(dt, tickNs, NOMINAL_DT, MAX_DT, false);
                    // T-B：同一时刻做一次「完整覆盖」的生产 paint 取几何（R3/R4）。
                    // clip=null 视为完整；paintable 给足够大的矩形。
                    driver.resolvePaintGeometry(tickNs, MAX_DT, GLOW_PAD, null,
                            new java.awt.Rectangle(0, 0, 100000, 100000), geom);
                    clockActive = driver.clockActive();
                }
                double[] lens = driver.durationsMs();
                boolean[] branches = driver.branchesShort();
                int locked = 0;
                for (double len : lens) {
                    if (len <= 20.0 + 1e-9) {
                        locked++;
                    }
                }
                double minX = Math.min(Math.min(geom[0], geom[2]), Math.min(geom[4], geom[6]));
                double maxX = Math.max(Math.max(geom[0], geom[2]), Math.max(geom[4], geom[6]));
                // 垂直于运动方向的宽度：运动方向 = 本帧目标 − 上一帧目标（无移动时用上一次）
                double dx = (curCol - prevCol) * charW;
                double dy = (curLine - prevLine) * lineH;
                double widthPerp = perpWidth(geom, dx, dy, w, h);
                ow.write(String.format(Locale.ROOT,
                        "%s,%s,%d,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%d,%d,%d,%d,%d,%s,%s,%s,%d,%d",
                        scenario, mode, frame, fmt(t),
                        fmt(geom[0]), fmt(geom[1]), fmt(geom[2]), fmt(geom[3]),
                        fmt(geom[4]), fmt(geom[5]), fmt(geom[6]), fmt(geom[7]),
                        fmt(lens[0]), fmt(lens[1]), fmt(lens[2]), fmt(lens[3]),
                        branches[0] ? 1 : 0, branches[1] ? 1 : 0,
                        branches[2] ? 1 : 0, branches[3] ? 1 : 0,
                        locked, fmt(maxX - minX), fmt(widthPerp),
                        fmt(quadArea(geom)), jumped ? 1 : 0, clockActive ? 1 : 0));
                ow.newLine();
            }
        }
        Files.writeString(metaPath, meta(scenario, mode, w, h, charW, lineH, seed, targets),
                StandardCharsets.UTF_8);
        System.out.println("CROSS-SHAPE-DIFF RESULT: OK scenario=" + scenario + " mode=" + mode
                + " targets=" + targets.size() + " out=" + out);
    }

    /** 垂直于运动方向的四边形投影宽度；无方向（dx=dy=0）时退回横向宽度。 */
    private static double perpWidth(double[] g, double dx, double dy, double w, double h) {
        double len = Math.hypot(dx, dy);
        if (len < 1e-9) {
            double minX = Math.min(Math.min(g[0], g[2]), Math.min(g[4], g[6]));
            double maxX = Math.max(Math.max(g[0], g[2]), Math.max(g[4], g[6]));
            return maxX - minX;
        }
        double nx = -dy / len, ny = dx / len;
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            double p = g[i * 2] * nx + g[i * 2 + 1] * ny;
            min = Math.min(min, p);
            max = Math.max(max, p);
        }
        return max - min;
    }

    private static String meta(String scenario, String mode, double w, double h,
                               double charW, double lineH, long seed, List<Target> targets) {
        StringBuilder sb = new StringBuilder();
        sb.append("scenario=").append(scenario).append(" mode=").append(mode).append('\n');
        sb.append("cursor w=").append(w).append(" h=").append(h).append('\n');
        sb.append("charW=").append(charW).append(" lineH=").append(lineH).append('\n');
        sb.append("seed=").append(seed).append('\n');
        sb.append("animationLength=").append(ANIMATION_LENGTH)
                .append(" shortAnimationLength=").append(SHORT_ANIMATION_LENGTH)
                .append(" trailSize=").append(TRAIL_SIZE)
                .append(" stretchK=").append(STRETCH_K)
                .append(" slope=").append(SLOPE).append(" smooth=").append(SMOOTH).append('\n');
        sb.append("crossShapeExperiment=true leadingSnap=false\n");
        sb.append("nominalDt=").append(NOMINAL_DT).append(" maxDt=").append(MAX_DT)
                .append(" glowPad=").append(GLOW_PAD).append('\n');
        sb.append("targets=").append(targets.size()).append('\n');
        for (Target t : targets) {
            sb.append("  t=").append(t.tMs()).append(" col=").append(t.col())
                    .append(" line=").append(t.line()).append('\n');
        }
        return sb.toString();
    }

    // ==================== AC-1 自检 ====================

    private static void selftest() throws Exception {
        int failures = 0;
        // C4：Down 同列。首帧（jump 帧）两只下角应为 20ms（hardSnap），
        // 上两角按 rank 拿 100/72ms。注意 T-A 的 dt=4.167ms < 20ms，不会短路。
        TrailDriver d = new TrailDriver(2, 20);
        d.setTarget(300, 300, 2, 20);
        d.applyCharsMoved(Integer.MAX_VALUE);
        d.setTarget(300, 320, 2, 20);
        d.update(1.0 / 240);
        double[] lens = d.durationsMs();
        // 纯向下：BR/BL（下角）对齐度 +0.707 > 0.5 → 20ms；TL/TR 按 rank 100/72。
        // 容差 1e-5：config.animationLength 是 float（0.1f = 0.10000000149…），
        // ×1000 后与上游 JS 的 double 0.1 天然差 ~1.5e-6 ms —— 生产事实，非缺陷。
        boolean ok = Math.abs(lens[2] - 20) < 1e-5 && Math.abs(lens[3] - 20) < 1e-5
                && Math.abs(lens[0] - 100) < 1e-5 && Math.abs(lens[1] - 72) < 1e-5;
        System.out.println((ok ? "  PASS  " : "  FAIL  ")
                + "AC-1a C4 首帧：下角 20/20ms、上角 100/72ms   [lens="
                + lens[0] + "," + lens[1] + "," + lens[2] + "," + lens[3] + "]");
        if (!ok) {
            failures++;
        }
        // 确定性：同输入跑两次逐位相同
        double[] a = runC4Once();
        double[] b = runC4Once();
        boolean same = java.util.Arrays.equals(a, b);
        System.out.println((same ? "  PASS  " : "  FAIL  ") + "AC-1b 同输入两次逐位相同   ["
                + a.length + " 个值]");
        if (!same) {
            failures++;
        }
        System.out.println(failures == 0 ? "CROSS-SHAPE-DIFF SELFTEST: ALL PASS"
                : "CROSS-SHAPE-DIFF SELFTEST: FAILED " + failures);
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static double[] runC4Once() throws Exception {
        TrailDriver d = new TrailDriver(2, 20);
        d.setTarget(300, 300, 2, 20);
        d.applyCharsMoved(Integer.MAX_VALUE);
        d.setTarget(300, 320, 2, 20);
        List<Double> all = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            d.update(1.0 / 240);
            for (double v : d.coords()) {
                all.add(v);
            }
        }
        double[] out = new double[all.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = all.get(i);
        }
        return out;
    }

    // ==================== 生产反射驱动（照 E01Replay.TrailDriver） ====================

    static final class TrailDriver {
        private final Object trail;
        private final Method setTarget;
        private final Method applyCharsMoved;
        private final Method update;
        private final Method updateClocked;
        private final Method resolvePaintGeometry;
        private final TrailCorner[] corners;
        private final Object clock;
        private final Method clockIsActive;
        private final double[] paintX = new double[4];
        private final double[] paintY = new double[4];

        TrailDriver(double w, double h) throws Exception {
            NeovideConfig cfg = new NeovideConfig();
            cfg.animationLength = (float) ANIMATION_LENGTH;
            cfg.shortAnimationLength = (float) SHORT_ANIMATION_LENGTH;
            cfg.trailSize = (float) TRAIL_SIZE;
            cfg.typingMaxChars = 3f;
            cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(STRETCH_K, SMOOTH, SLOPE);
            Class<?> st = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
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
            updateClocked = st.getDeclaredMethod("updateClocked",
                    double.class, long.class, double.class, double.class, boolean.class);
            updateClocked.setAccessible(true);
            resolvePaintGeometry = st.getDeclaredMethod("resolvePaintGeometry",
                    long.class, double.class, int.class, java.awt.Rectangle.class,
                    java.awt.Rectangle.class, double[].class, double[].class);
            resolvePaintGeometry.setAccessible(true);
            Field cornersField = st.getDeclaredField("corners");
            cornersField.setAccessible(true);
            corners = (TrailCorner[]) cornersField.get(trail);
            Field clockField = st.getDeclaredField("clock");
            clockField.setAccessible(true);
            clock = clockField.get(trail);
            clockIsActive = clock.getClass().getDeclaredMethod("isActive");
            clockIsActive.setAccessible(true);
            // 实验开 + 前缘贴合关（PROMPT 指定）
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

        boolean update(double dt) throws Exception {
            return (Boolean) update.invoke(trail, dt);
        }

        boolean updateClocked(double dt, long tickNs, double nominal, double maxDt,
                              boolean recovery) throws Exception {
            return (Boolean) updateClocked.invoke(trail, dt, tickNs, nominal, maxDt, recovery);
        }

        void resolvePaintGeometry(long paintNs, double maxDt, int pad,
                                  java.awt.Rectangle clip, java.awt.Rectangle paintable,
                                  double[] out8) throws Exception {
            resolvePaintGeometry.invoke(trail, paintNs, maxDt, pad, clip, paintable,
                    paintX, paintY);
            for (int i = 0; i < 4; i++) {
                out8[i * 2] = paintX[i];
                out8[i * 2 + 1] = paintY[i];
            }
        }

        boolean clockActive() throws Exception {
            return (Boolean) clockIsActive.invoke(clock);
        }

        double[] coords() {
            double[] out = new double[8];
            for (int i = 0; i < 4; i++) {
                out[i * 2] = corners[i].getCurrentX();
                out[i * 2 + 1] = corners[i].getCurrentY();
            }
            return out;
        }

        double[] durationsMs() {
            double[] out = new double[4];
            for (int i = 0; i < 4; i++) {
                out[i] = corners[i].animationLengthForProbe() * 1000.0;
            }
            return out;
        }

        boolean[] branchesShort() {
            boolean[] out = new boolean[4];
            for (int i = 0; i < 4; i++) {
                out[i] = corners[i].lastJumpWasShort();
            }
            return out;
        }
    }

    /** charsMoved 用生产 semanticCharsMoved（同视觉行 0 / 换行 MAX）。 */
    private static int semantic(double prevLine, double curLine) throws Exception {
        Class<?> st = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Method m = st.getDeclaredMethod("semanticCharsMoved", boolean.class, int.class, int.class);
        m.setAccessible(true);
        // 视觉行取整：场景里 line 是逻辑行号（合成场景无软换行）
        return (Integer) m.invoke(null, true, (int) Math.round(prevLine), (int) Math.round(curLine));
    }

    private static double quadArea(double[] p) {
        return com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryDetailWriter
                .quadArea(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]);
    }

    private static String fmt(double v) {
        return Double.toString(v);
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> opts = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) {
                throw new IllegalArgumentException("未知参数：" + a);
            }
            String key = a.substring(2);
            if (key.equals("selftest")) {
                opts.put(key, "1");
            } else {
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("参数缺值：" + a);
                }
                opts.put(key, args[++i]);
            }
        }
        return opts;
    }

    private static String require(Map<String, String> opts, String key) {
        String v = opts.get(key);
        if (v == null || v.isEmpty()) {
            throw new IllegalArgumentException("缺少 --" + key);
        }
        return v;
    }
}