import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * E01 离线重放（C1.1）。
 *
 * <p><b>它调用生产 {@code SpringTrail}，不复刻弹簧 / rank / jump 算法。</b>
 * {@code SpringTrail} 是包私有 final 类，因此按 {@code VShapeGolden} 的既有模式用反射
 * 调 {@code setTarget / applyCharsMoved / update}，只读 {@code corners} 字段。
 *
 * <h2>两种输入</h2>
 * <ul>
 *   <li>{@code --synthetic}：内置 E01（Enter 新行 / Backspace 合并 / 单行输入），
 *       初始吸附与真实 jump 分开；位移取一整行高，避免「两字符位移太小」的无效设计。</li>
 *   <li>{@code --input <detail-trails.csv> --ticks <detail-ticks.csv>}：读实机
 *       detail 流；缺速度/隐藏配置/行合并历史时输出标「部分重放」。</li>
 * </ul>
 *
 * <h2>三组输出</h2>
 * <ul>
 *   <li>{@code recorded-dt}：按实机每个 dt 驱动生产类；</li>
 *   <li>{@code fixed-dt-*}：同一目标/jump 事件落在相同墙钟位置，事件之间用固定 dt；</li>
 *   <li>{@code reference.csv}：实机实际四角/时长（合成模式下与 recorded 同源，
 *       不是独立真机参考）。</li>
 * </ul>
 *
 * <p><b>边界</b>：固定 dt 是离线对照，不回写生产、不代表真机观感；屏幕呈现只能用外部录屏。
 */
public final class E01Replay {

    private static final double TOLERANCE = 1e-3;

    /** 一次目标事件（时间 + 目标矩形 + 分支语义）。 */
    static final class Event {
        final long timeNs;
        final double cx;
        final double cy;
        final double w;
        final double h;
        final int charsMoved;
        final int line;
        final boolean syntheticInitial;

        Event(long timeNs, double cx, double cy, double w, double h,
              int charsMoved, int line, boolean syntheticInitial) {
            this.timeNs = timeNs;
            this.cx = cx;
            this.cy = cy;
            this.w = w;
            this.h = h;
            this.charsMoved = charsMoved;
            this.line = line;
            this.syntheticInitial = syntheticInitial;
        }
    }

    /** 一步采样。 */
    static final class Step {
        final long timeNs;
        final long dtNs;
        final int eventIndex;
        final double[] coords;
        final double[] durationsMs;
        final boolean jumped;

        Step(long timeNs, long dtNs, int eventIndex, double[] coords,
             double[] durationsMs, boolean jumped) {
            this.timeNs = timeNs;
            this.dtNs = dtNs;
            this.eventIndex = eventIndex;
            this.coords = coords;
            this.durationsMs = durationsMs;
            this.jumped = jumped;
        }
    }

    /** 一次重放的完整结果。 */
    public static final class Result {
        public final List<Step> recorded = new ArrayList<>();
        public final List<Step> fixed120 = new ArrayList<>();
        public final List<Step> fixed60 = new ArrayList<>();
        public final List<Step> reference = new ArrayList<>();
        public final List<Event> events = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
        public boolean partial;
        public int comparedRows;
        public double maxDiff;
        public int compareFailures;

        public int fixedRows() {
            return fixed120.size() + fixed60.size();
        }
    }

    private E01Replay() {
    }

    // ==================== main ====================

    public static void main(String[] args) {
        try {
            Map<String, String> opts = parseArgs(args);
            Path out = Paths.get(require(opts, "out"));
            double fixedDt = opts.containsKey("fixed-dt")
                    ? Double.parseDouble(opts.get("fixed-dt")) : 1.0 / 120.0;
            Result result;
            String inputKind;
            if (opts.containsKey("synthetic")) {
                inputKind = "synthetic";
                result = runSynthetic();
            } else {
                String input = require(opts, "input");
                inputKind = input;
                Path ticks = opts.containsKey("ticks")
                        ? Paths.get(opts.get("ticks"))
                        : guessTicks(Paths.get(input));
                int trail = opts.containsKey("trail") ? Integer.parseInt(opts.get("trail")) : 0;
                result = runDetail(Paths.get(input), ticks, trail);
            }
            writeOutputs(out, inputKind, fixedDt, result);
            System.out.println("E01-REPLAY RESULT: OK rows="
                    + (result.recorded.size() + result.fixedRows())
                    + " events=" + result.events.size()
                    + " partial=" + result.partial
                    + " compareFailures=" + result.compareFailures);
        } catch (Throwable t) {
            System.err.println("E01-REPLAY RESULT: FAILED "
                    + t.getClass().getSimpleName() + ": " + t.getMessage());
            System.exit(1);
        }
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> opts = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (!a.startsWith("--")) {
                throw new IllegalArgumentException("未知参数：" + a);
            }
            String key = a.substring(2);
            if ("synthetic".equals(key)) {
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

    private static Path guessTicks(Path trails) {
        String name = trails.getFileName().toString();
        String ticks = name.replace("-detail-trails.csv", "-detail-ticks.csv");
        Path p = trails.resolveSibling(ticks);
        if (!Files.isRegularFile(p)) {
            throw new IllegalArgumentException("找不到对应的 ticks 文件：" + p
                    + "（用 --ticks 指定）");
        }
        return p;
    }

    // ==================== 合成 E01 ====================

    /** 合成 E01：Enter 新行 → Backspace 合并 → 单行输入；位移为一整行高。 */
    public static Result runSynthetic() {
        List<Event> events = new ArrayList<>();
        events.add(new Event(0L, 100.0, 100.0, 8.0, 20.0, 0, 0, true));
        events.add(new Event(120_000_000L, 100.0, 120.0, 8.0, 20.0,
                Integer.MAX_VALUE, 1, false));
        events.add(new Event(420_000_000L, 100.0, 100.0, 8.0, 20.0,
                Integer.MAX_VALUE, 0, false));
        events.add(new Event(720_000_000L, 112.0, 100.0, 8.0, 20.0, 0, 0, false));
        long endNs = 1_200_000_000L;
        return replay(events, endNs, true, false, 1.0 / 120.0, 1.0 / 60.0, null, null);
    }

    // ==================== 实机 detail 输入 ====================

    /** 读 detail-trails + detail-ticks，取指定 trail 的目标序列重放。 */
    public static Result runDetail(Path trailsCsv, Path ticksCsv, int trailOrdinal) {
        List<Map<String, String>> trailRows = readCsv(trailsCsv);
        List<Map<String, String>> tickRows = readCsv(ticksCsv);
        Map<Integer, Long> tickStart = new HashMap<>();
        Map<Integer, Long> tickDt = new HashMap<>();
        for (Map<String, String> r : tickRows) {
            int seq = intOf(r, "tick_seq");
            tickStart.put(seq, longOf(r, "start_ns"));
            String dt = r.get("dt_ns");
            if (dt == null || dt.isEmpty()) {
                throw new IllegalArgumentException("detail-ticks 缺 tick_seq=" + seq
                        + " 的 dt_ns（不能重算近似值）");
            }
            tickDt.put(seq, Long.parseLong(dt));
        }
        List<Map<String, String>> selected = new ArrayList<>();
        for (Map<String, String> r : trailRows) {
            if (intOf(r, "trail_ordinal") == trailOrdinal) {
                selected.add(r);
            }
        }
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("detail-trails 里没有 trail_ordinal="
                    + trailOrdinal + "（可用 ordinal 见文件）");
        }
        List<Event> events = new ArrayList<>();
        List<Long> recordedTimes = new ArrayList<>();
        List<Long> recordedDts = new ArrayList<>();
        int previousLine = Integer.MIN_VALUE;
        long previousTick = -1L;
        for (int i = 0; i < selected.size(); i++) {
            Map<String, String> r = selected.get(i);
            int seq = intOf(r, "tick_seq");
            if (seq < previousTick) {
                throw new IllegalArgumentException("detail-trails 的 tick_seq 乱序："
                        + previousTick + " → " + seq);
            }
            previousTick = seq;
            Long start = tickStart.get(seq);
            Long dt = tickDt.get(seq);
            if (start == null || dt == null) {
                throw new IllegalArgumentException("detail-ticks 缺 tick_seq=" + seq
                        + "（不能重算近似时间）");
            }
            recordedTimes.add(start);
            recordedDts.add(dt);
            int line = intOf(r, "current_line");
            boolean changed = "1".equals(r.get("target_changed"));
            if (i == 0 || changed) {
                int chars = (i == 0) ? 0 : semantic(previousLine, line);
                events.add(new Event(start, doubleOf(r, "target_cx"),
                        doubleOf(r, "target_cy"), doubleOf(r, "target_w"),
                        doubleOf(r, "target_h"), chars, line, i == 0));
            }
            previousLine = line;
        }
        if (events.isEmpty()) {
            throw new IllegalArgumentException("没有可用目标事件");
        }
        long lastEventNs = events.get(events.size() - 1).timeNs;
        long endNs = Math.max(lastEventNs,
                recordedTimes.get(recordedTimes.size() - 1)) + 500_000_000L;
        Result result = replay(events, endNs, false, true, 1.0 / 120.0, 1.0 / 60.0,
                recordedTimes, recordedDts);
        for (Map<String, String> r : selected) {
            int seq = intOf(r, "tick_seq");
            Long start = tickStart.get(seq);
            if (start == null) {
                continue;
            }
            result.reference.add(new Step(start, 0L, -1,
                    new double[]{doubleOf(r, "x0"), doubleOf(r, "y0"),
                            doubleOf(r, "x1"), doubleOf(r, "y1"),
                            doubleOf(r, "x2"), doubleOf(r, "y2"),
                            doubleOf(r, "x3"), doubleOf(r, "y3")},
                    new double[]{doubleOf(r, "duration_ms0"),
                            doubleOf(r, "duration_ms1"),
                            doubleOf(r, "duration_ms2"),
                            doubleOf(r, "duration_ms3")},
                    !"0".equals(r.get("jump_mask"))));
        }
        result.partial = true;
        result.notes.add("实机输入：速度历史/隐藏配置/行合并历史不可恢复，标「部分重放」。");
        result.notes.add("charsMoved 由 detail current_line 变化推断（同一行→0，变化→MAX），"
                + "通过生产 semanticCharsMoved 计算。");
        compareReference(result);
        return result;
    }

    private static int semantic(int previousLine, int currentLine) {
        try {
            Class<?> st = Class.forName(
                    "com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
            Method m = st.getDeclaredMethod("semanticCharsMoved",
                    boolean.class, int.class, int.class);
            m.setAccessible(true);
            return (Integer) m.invoke(null, true, previousLine, currentLine);
        } catch (Throwable t) {
            throw new IllegalStateException("调用生产 semanticCharsMoved 失败："
                    + t.getMessage(), t);
        }
    }

    // ==================== 重放核心 ====================

    private static Result replay(List<Event> events, long endNs, boolean synthetic,
                                 boolean partial, double fixedDt1, double fixedDt2,
                                 List<Long> recordedTimes, List<Long> recordedDts) {
        Result result = new Result();
        result.events.addAll(events);
        result.partial = partial;
        if (synthetic) {
            result.notes.add("合成 E01：Enter 新行（+20px）→ Backspace 合并（-20px）→ 单行输入。");
        }
        try {
            List<Long> times = recordedTimes != null
                    ? recordedTimes : buildRecordedTimes(events, endNs);
            List<Long> dts = recordedDts;
            replayRecorded(events, times, dts, result.recorded);
            replayFixed(events, endNs, fixedDt1, result.fixed120);
            replayFixed(events, endNs, fixedDt2, result.fixed60);
            if (synthetic) {
                result.reference.addAll(result.recorded);
                compareReference(result);
                result.notes.add("合成模式下 reference.csv 与 recorded-dt 同源，"
                        + "不是独立真机参考。");
            }
            return result;
        } catch (Exception e) {
            throw new IllegalStateException("重放失败：" + e.getMessage(), e);
        }
    }

    /** 构造实机 dt 序列对应的时间点：事件时刻必须精确出现（插入或截断）。 */
    private static List<Long> buildRecordedTimes(List<Event> events, long endNs) {
        List<Long> times = new ArrayList<>();
        long now = events.get(0).timeNs;
        times.add(now);
        long dt = 6_944_444L;
        int i = 1;
        while (now < endNs && times.size() < 2_000_000) {
            long next = now + dt;
            if (i < events.size() && next > events.get(i).timeNs) {
                next = events.get(i).timeNs;
            }
            if (next <= now) {
                next = now + 1L;
            }
            times.add(next);
            now = next;
            i++;
            if (i % 100 == 0) {
                dt = 33_333_333L;
            } else if (i % 50 == 0) {
                dt = 16_666_667L;
            } else {
                dt = 6_944_444L;
            }
        }
        return times;
    }

    private static void replayRecorded(List<Event> events, List<Long> times,
                                       List<Long> dts, List<Step> out) throws Exception {
        TrailDriver driver = new TrailDriver();
        int eventIndex = -1;
        long previous = times.get(0);
        for (int i = 0; i < times.size(); i++) {
            long now = times.get(i);
            // 实机输入用 detail-ticks 的 dt_ns；合成输入用相邻 start 差。
            long dtNs = dts != null && i < dts.size() ? dts.get(i) : now - previous;
            previous = now;
            while (eventIndex + 1 < events.size()
                    && events.get(eventIndex + 1).timeNs <= now) {
                eventIndex++;
                applyEvent(driver, events.get(eventIndex), eventIndex == 0);
            }
            driver.update(dtNs / 1_000_000_000.0);
            out.add(snapshot(driver, now, dtNs, eventIndex));
        }
    }

    private static void replayFixed(List<Event> events, long endNs, double fixedDt,
                                    List<Step> out) throws Exception {
        TrailDriver driver = new TrailDriver();
        long fixedNs = Math.max(1L, Math.round(fixedDt * 1_000_000_000.0));
        long now = events.get(0).timeNs;
        applyEvent(driver, events.get(0), true);
        driver.update(0.0);
        out.add(snapshot(driver, now, 0L, 0));
        int eventIndex = 0;
        int guard = 0;
        while (now < endNs && guard++ < 2_000_000) {
            long next = now + fixedNs;
            if (eventIndex + 1 < events.size() && next > events.get(eventIndex + 1).timeNs) {
                next = events.get(eventIndex + 1).timeNs;
            }
            if (next <= now) {
                next = now + 1L;
            }
            while (eventIndex + 1 < events.size()
                    && events.get(eventIndex + 1).timeNs <= next) {
                eventIndex++;
                applyEvent(driver, events.get(eventIndex), false);
            }
            driver.update((next - now) / 1_000_000_000.0);
            out.add(snapshot(driver, next, next - now, eventIndex));
            now = next;
        }
    }

    private static void applyEvent(TrailDriver driver, Event e, boolean initial)
            throws Exception {
        if (initial) {
            driver.setTarget(e.cx, e.cy, e.w, e.h);
        } else {
            driver.applyCharsMoved(e.charsMoved);
            driver.setTarget(e.cx, e.cy, e.w, e.h);
        }
    }

    private static Step snapshot(TrailDriver driver, long timeNs, long dtNs,
                                 int eventIndex) {
        return new Step(timeNs, dtNs, eventIndex, driver.coords(),
                driver.durationsMs(), driver.lastJumped());
    }

    // ==================== 比较 ====================

    /** 按 tick 时间对齐 recorded-dt 与 reference（同一 tick 一行比较）。 */
    private static void compareReference(Result result) {
        Map<Long, Step> recordedByTime = new HashMap<>();
        for (Step s : result.recorded) {
            recordedByTime.putIfAbsent(s.timeNs, s);
        }
        long lastTime = Long.MIN_VALUE;
        for (Step ref : result.reference) {
            if (ref.timeNs == lastTime) {
                continue;
            }
            lastTime = ref.timeNs;
            Step rec = recordedByTime.get(ref.timeNs);
            if (rec == null) {
                continue;
            }
            double diff = maxAbsDiff(rec.coords, ref.coords);
            result.comparedRows++;
            if (diff > result.maxDiff) {
                result.maxDiff = diff;
            }
            if (diff > TOLERANCE) {
                result.compareFailures++;
            }
        }
    }

    private static double maxAbsDiff(double[] a, double[] b) {
        double max = 0;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) {
            if (!Double.isFinite(a[i]) || !Double.isFinite(b[i])) {
                return Double.POSITIVE_INFINITY;
            }
            double d = Math.abs(a[i] - b[i]);
            if (d > max) {
                max = d;
            }
        }
        return max;
    }

    // ==================== 输出 ====================

    private static void writeOutputs(Path out, String inputKind, double fixedDt,
                                     Result result) throws Exception {
        Files.createDirectories(out);
        Path replay = out.resolve("replay.csv");
        Path reference = out.resolve("reference.csv");
        Path summary = out.resolve("summary.md");
        for (Path p : new Path[]{replay, reference, summary}) {
            if (Files.exists(p)) {
                throw new IllegalStateException("输出已存在，不覆盖：" + p);
            }
        }
        Files.writeString(summary, buildSummary(inputKind, fixedDt, result, out),
                StandardCharsets.UTF_8);
        writeReplay(replay, result, fixedDt);
        writeReference(reference, result.reference);
    }

    private static void writeReplay(Path path, Result result, double fixedDt)
            throws Exception {
        try (var w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            w.write("run,event_index,event_time_ns,sample_dt_ns,step_index,state_time_ns,"
                    + "target_cx,target_cy,target_w,target_h,x0,y0,x1,y1,x2,y2,x3,y3,"
                    + "area_px2,duration_ms0,duration_ms1,duration_ms2,duration_ms3,"
                    + "jump_mask,flags");
            w.newLine();
            writeSteps(w, "recorded-dt", result.recorded, result.events);
            writeSteps(w, "fixed-dt-" + fmt(1.0 / 120.0), result.fixed120, result.events);
            writeSteps(w, "fixed-dt-" + fmt(1.0 / 60.0), result.fixed60, result.events);
        }
    }

    private static void writeSteps(java.io.BufferedWriter w, String run, List<Step> steps,
                                   List<Event> events) throws java.io.IOException {
        for (int i = 0; i < steps.size(); i++) {
            writeStepRow(w, run, steps.get(i), i, events);
        }
    }

    private static void writeStepRow(java.io.BufferedWriter w, String run, Step s,
                                     int stepIndex, List<Event> events)
            throws java.io.IOException {
        w.write(run);
        w.write(',');
        w.write(Integer.toString(s.eventIndex));
        w.write(',');
        w.write(Long.toString(eventTime(s, events)));
        w.write(',');
        w.write(Long.toString(s.dtNs));
        w.write(',');
        w.write(Integer.toString(stepIndex));
        w.write(',');
        w.write(Long.toString(s.timeNs));
        w.write(',');
        Event e = s.eventIndex >= 0 && s.eventIndex < events.size()
                ? events.get(s.eventIndex) : null;
        w.write(toStr(e == null ? Double.NaN : e.cx));
        w.write(',');
        w.write(toStr(e == null ? Double.NaN : e.cy));
        w.write(',');
        w.write(toStr(e == null ? Double.NaN : e.w));
        w.write(',');
        w.write(toStr(e == null ? Double.NaN : e.h));
        for (int k = 0; k < 8; k++) {
            w.write(',');
            w.write(toStr(s.coords[k]));
        }
        w.write(',');
        w.write(toStr(quadArea(s.coords)));
        for (int k = 0; k < 4; k++) {
            w.write(',');
            w.write(toStr(s.durationsMs[k]));
        }
        w.write(',');
        w.write(s.jumped ? "15" : "0");
        w.write(',');
        w.write("0");
        w.newLine();
    }

    private static long eventTime(Step s, List<Event> events) {
        return s.eventIndex >= 0 && s.eventIndex < events.size()
                ? events.get(s.eventIndex).timeNs : -1L;
    }

    private static void writeReference(Path path, List<Step> steps) throws Exception {
        try (var w = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            w.write("event_time_ns,step_index,x0,y0,x1,y1,x2,y2,x3,y3,area_px2,"
                    + "duration_ms0,duration_ms1,duration_ms2,duration_ms3,jump");
            w.newLine();
            for (int i = 0; i < steps.size(); i++) {
                Step s = steps.get(i);
                w.write(Long.toString(s.timeNs));
                w.write(',');
                w.write(Integer.toString(i));
                for (int k = 0; k < 8; k++) {
                    w.write(',');
                    w.write(toStr(s.coords[k]));
                }
                w.write(',');
                w.write(toStr(quadArea(s.coords)));
                for (int k = 0; k < 4; k++) {
                    w.write(',');
                    w.write(toStr(s.durationsMs[k]));
                }
                w.write(',');
                w.write(s.jumped ? "1" : "0");
                w.newLine();
            }
        }
    }

    private static String buildSummary(String inputKind, double fixedDt, Result result,
                                       Path out) {
        StringBuilder sb = new StringBuilder(2048);
        sb.append("# E01 离线重放\n\n");
        sb.append("- 输入：").append(inputKind).append('\n');
        sb.append("- 指定的固定 dt：").append(fmt(fixedDt)).append(" s\n");
        sb.append("- 事件数：").append(result.events.size()).append('\n');
        sb.append("- recorded-dt 行：").append(result.recorded.size()).append('\n');
        sb.append("- fixed-dt-1/120 行：").append(result.fixed120.size()).append('\n');
        sb.append("- fixed-dt-1/60 行：").append(result.fixed60.size()).append('\n');
        sb.append("- reference 行：").append(result.reference.size()).append('\n');
        sb.append("- 部分重放：").append(result.partial ? "是" : "否").append('\n');
        sb.append("- 对照（recorded-dt vs reference）：").append(result.comparedRows)
                .append(" 行，maxDiff=").append(fmt(result.maxDiff))
                .append("，超容差 ").append(fmt(TOLERANCE))
                .append(" 的行数=").append(result.compareFailures).append("\n\n");
        sb.append("## 说明\n\n");
        sb.append("- 全部由生产 `SpringTrail.setTarget/applyCharsMoved/update` 驱动；")
                .append("没有复刻弹簧、rank 或 jump 公式。\n");
        sb.append("- `fixed-dt` 只在事件之间按固定步长推进；事件时刻保持实机墙钟。")
                .append("它是离线对照，不是生产修复。\n");
        sb.append("- 实机输入缺速度历史/隐藏配置时只能部分重放；不一致不代表产品 bug。\n");
        sb.append("- 内部几何不是屏幕呈现证据；断带需用户录屏裁决。\n");
        for (String note : result.notes) {
            sb.append("- ").append(note).append('\n');
        }
        sb.append('\n');
        sb.append("输出目录：`").append(out.toAbsolutePath()).append("`\n");
        return sb.toString();
    }

    // ==================== CSV ====================

    static List<Map<String, String>> readCsv(Path path) {
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            if (lines.isEmpty()) {
                throw new IllegalArgumentException("空 CSV：" + path);
            }
            String[] header = splitCsv(lines.get(0));
            List<Map<String, String>> rows = new ArrayList<>();
            for (int i = 1; i < lines.size(); i++) {
                if (lines.get(i).isEmpty()) {
                    continue;
                }
                String[] cells = splitCsv(lines.get(i));
                if (cells.length != header.length) {
                    throw new IllegalArgumentException(path.getFileName()
                            + " 第 " + (i + 1) + " 行列数 " + cells.length
                            + " != 表头 " + header.length + "（缺字段/乱序）");
                }
                Map<String, String> row = new HashMap<>();
                for (int k = 0; k < header.length; k++) {
                    row.put(header[k], cells[k]);
                }
                rows.add(row);
            }
            return rows;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("读 CSV 失败：" + path + "：" + e.getMessage(), e);
        }
    }

    private static String[] splitCsv(String line) {
        return line.split(",", -1);
    }

    private static int intOf(Map<String, String> row, String key) {
        return Integer.parseInt(valueOf(row, key));
    }

    private static long longOf(Map<String, String> row, String key) {
        return Long.parseLong(valueOf(row, key));
    }

    private static double doubleOf(Map<String, String> row, String key) {
        return Double.parseDouble(valueOf(row, key));
    }

    private static String valueOf(Map<String, String> row, String key) {
        String v = row.get(key);
        if (v == null) {
            throw new IllegalArgumentException("缺列：" + key);
        }
        if (v.isEmpty()) {
            throw new IllegalArgumentException("列 " + key + " 为空（未知不是 0）");
        }
        return v;
    }

    // ==================== 工具 ====================

    private static String toStr(double v) {
        return Double.toString(v);
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }

    /** 鞋带公式（与 TelemetryDetailWriter.quadArea 同一公式；已知用例见文档）。 */
    static double quadArea(double[] p) {
        double sum = p[0] * p[3] - p[2] * p[1]
                + p[2] * p[5] - p[4] * p[3]
                + p[4] * p[7] - p[6] * p[5]
                + p[6] * p[1] - p[0] * p[7];
        return Math.abs(sum) * 0.5;
    }

    // ==================== 生产 SpringTrail 反射驱动 ====================

    static final class TrailDriver {
        private final Object trail;
        private final Method setTarget;
        private final Method applyCharsMoved;
        private final Method update;
        private final TrailCorner[] corners;
        private final Field jumpedField;
        private boolean lastJumped;

        TrailDriver() throws Exception {
            NeovideConfig cfg = new NeovideConfig();
            cfg.animationLength = 0.1f;
            cfg.shortAnimationLength = 0.11f;
            cfg.trailSize = 1.0f;
            cfg.typingMaxChars = 3f;
            cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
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
            Field cornersField = st.getDeclaredField("corners");
            cornersField.setAccessible(true);
            corners = (TrailCorner[]) cornersField.get(trail);
            jumpedField = st.getDeclaredField("jumped");
            jumpedField.setAccessible(true);
        }

        void setTarget(double cx, double cy, double w, double h) throws Exception {
            setTarget.invoke(trail, cx, cy, w, h);
        }

        void applyCharsMoved(int chars) throws Exception {
            applyCharsMoved.invoke(trail, chars);
        }

        void update(double dt) throws Exception {
            // update() 内部会 assignRanks() 后把 jumped 清零，必须在调用前读。
            lastJumped = jumped();
            update.invoke(trail, dt);
        }

        boolean lastJumped() {
            return lastJumped;
        }

        boolean jumped() {
            try {
                return jumpedField.getBoolean(trail);
            } catch (Throwable t) {
                return false;
            }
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
    }
}
