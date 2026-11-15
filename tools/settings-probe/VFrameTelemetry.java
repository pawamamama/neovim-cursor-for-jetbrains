import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.FrameTelemetry;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryAnalysis;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryBuffers;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryCategory;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryNotifier;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryReportWriter;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryScenario;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetrySnapshot;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryStats;
import com.sun.management.ThreadMXBean;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;

/**
 * V-FRAME-TELEMETRY —— C1 测量层自检（T-1…T-12）：关闭零开销、开启零分配、
 * 统计公式、分类断段、带符号量、repaint/paint 配对、自动停止、输出上限与文档表头、
 * 热路径源码黑名单、架构边界、失败不静默、入口结构。
 *
 * <p>零分配用 {@code com.sun.management.ThreadMXBean#getThreadAllocatedBytes} 测：
 * 预热后连续 100,000 次调用，增量必须为 0（取多轮最小值避开 JIT 噪声）。
 */
public final class VFrameTelemetry {
    private static int pass;
    private static int fail;
    private static Path root;

    /** 分配测量 bean 必须缓存：每次调 getThreadMXBean() 本身会分配 792 字节（实测）。 */
    private static final ThreadMXBean ALLOC_BEAN =
            (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final long THREAD_ID = Thread.currentThread().getId();
    private static final String TELEMETRY_DIR =
            "src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/";
    private static final String CARET_ANIMATOR =
            "src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java";
    private static final String CURSOR_DIAG =
            "src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorDiag.java";
    private static final String PLUGIN_XML =
            "src/main/resources/META-INF/plugin.xml";
    private static final String DOC = "docs/FRAME-TELEMETRY.md";

    /** 热路径禁止出现的记号（剥掉注释与字符串后检查）。 */
    private static final String[] BLACKLIST = {
            "new ", "synchronized", "String.format", "StringBuilder", "LOG.",
            "Files.", "getProperty", "getBoolean", "Thread.sleep"
    };
    private static final String[] FRAME_HOT_METHODS = {
            "beginTick", "endTick", "markFrameActive", "onRepaintRequest",
            "onCaretPositionChanged", "onPaintStart", "onPaintEnd"
    };
    private static final String[] BUFFER_HOT_METHODS = {
            "appendTick", "addRepaintRequest", "addPending", "beginPaint", "endPaint",
            "addCaretEvent", "addNonTargetTick", "addNonTargetPaint", "nonTargetIndex",
            "enterHook", "exitHook", "intersects", "unionArea", "insertionSort",
            "insertionSortPairs"
    };
    public static void main(String[] args) throws Exception {
        System.out.println("=== V-FRAME-TELEMETRY：C1 测量层自检（T-1..T-12）===");
        root = locateRepoRoot();
        if (root == null) {
            check("T-0 定位仓库根", false, "未找到 CLAUDE.md；请用 -Dneovide.repo=<仓库根>");
            finish();
            return;
        }
        t1();
        t2();
        t3();
        t4();
        t5();
        t6();
        t7();
        t8();
        t9();
        t10();
        t11();
        t12();
        finish();
    }
    // ==================== T-1 关闭零开销 ====================
    private static void t1() throws IOException {
        check("T-1a 默认关闭", !FrameTelemetry.isEnabled(),
                "isEnabled()=" + FrameTelemetry.isEnabled());

        callDisabledHooks(100_000);
        long minDelta = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long before = allocatedBytes();
            callDisabledHooks(100_000);
            long delta = allocatedBytes() - before;
            minDelta = Math.min(minDelta, delta);
        }
        check("T-1b 关闭时 100,000 次钩子零分配", minDelta == 0L,
                "minDelta=" + minDelta + " 字节");

        String src = readSource(CARET_ANIMATOR);
        int helper = src.indexOf("private void telemetryBeginTick");
        int focus = src.indexOf("isEditorFocused()", helper);
        int helperEnd = focus < 0 ? -1 : src.indexOf("\n    }", focus);
        int call = src.indexOf("telemetryBeginTick(telemetryStartNs)");
        int guard = src.indexOf("if (telemetryOn) {");
        // 注意：既有 computeNextDelayNs 也会调 isEditorFocused()，那是原本的行为，
        // 不是测量层新增的调用；这里只守「测量自己的那次」在 helper 内且被守卫。
        boolean inside = helper > 0 && focus > helper && helperEnd > focus
                && call > 0 && guard >= 0 && guard < call;
        check("T-1c 关闭时不调用 isEditorFocused（测量调用点在 telemetryOn 守卫的 helper 内）",
                inside, "helper=" + helper + " focus=" + focus + " end=" + helperEnd
                        + " call=" + call + " guard=" + guard);
        check("T-1d 关闭时缓冲区为 null", !FrameTelemetry.hasActiveBuffersForProbe(),
                "hasActiveBuffers=" + FrameTelemetry.hasActiveBuffersForProbe());
    }
    private static void callDisabledHooks(int n) {
        for (int i = 0; i < n; i++) {
            FrameTelemetry.beginTick(1, 1, true, true, false, 0L, 0L, 0L, null);
            FrameTelemetry.endTick(1, 0L, 0L);
            FrameTelemetry.markFrameActive(true);
            FrameTelemetry.onRepaintRequest(1, 0, 0, 10, 10);
            FrameTelemetry.onCaretPositionChanged(1);
            FrameTelemetry.onPaintStart(1, null, 0L);
            FrameTelemetry.onPaintEnd(1, 0L);
        }
    }
    // ==================== T-2 开启无分配 ====================
    private static void t2() {
        TelemetryBuffers b = new TelemetryBuffers(200_000);
        callEnabledHot(b, 100_000);
        long minDelta = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long before = allocatedBytes();
            callEnabledHot(b, 100_000);
            long delta = allocatedBytes() - before;
            minDelta = Math.min(minDelta, delta);
        }
        check("T-2a 缓冲层开启时 100,000 次调用零分配", minDelta == 0L,
                "minDelta=" + minDelta + " 字节");
        t2Facade();
    }

    /** T-2b：真实门面钩子在 enabled 状态下也零分配；每轮 stopForProbe 丢弃缓冲区避免写满。 */
    private static void t2Facade() {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics graphics = image.createGraphics();
        // 新建 BufferedImage 的 Graphics 裁剪区可能是 0×0；不设的话 beginPaint 不消费
        // 请求 → pending 环溢出 → buffer-full 自动停止，测到的就不是「开启热路径」。
        graphics.setClip(0, 0, 10, 10);
        try {
            FrameTelemetry.startForProbe(300_000);
            callFacadeHooks(graphics, 10_000);
            FrameTelemetry.stopForProbe();
            long minDelta = Long.MAX_VALUE;
            for (int round = 0; round < 5; round++) {
                FrameTelemetry.startForProbe(300_000);
                long before = allocatedBytes();
                callFacadeHooks(graphics, 100_000);
                long delta = allocatedBytes() - before;
                FrameTelemetry.stopForProbe();
                minDelta = Math.min(minDelta, delta);
            }
            check("T-2b 门面热钩子开启时 100,000 次零分配", minDelta == 0L,
                    "minDelta=" + minDelta + " 字节");
        } finally {
            FrameTelemetry.stopForProbe();
            graphics.dispose();
        }
    }
    private static void callFacadeHooks(java.awt.Graphics graphics, int n) {
        for (int i = 0; i < n; i++) {
            FrameTelemetry.beginTick(1, 1, true, true, false, i, i, i, null);
            FrameTelemetry.markFrameActive(true);
            FrameTelemetry.endTick(1, i + 1L, 8_000_000L);
            FrameTelemetry.onRepaintRequest(1, 0, 0, 10, 10);
            FrameTelemetry.onCaretPositionChanged(1);
            FrameTelemetry.onPaintStart(1, graphics, i);
            FrameTelemetry.onPaintEnd(1, i + 1L);
        }
    }
    private static void callEnabledHot(TelemetryBuffers b, int n) {
        for (int i = 0; i < n; i++) {
            b.appendTick(i, i + 1L, i, i, 8_000_000L, 7, true);
            b.addRepaintRequest(i, 0, 0, 10, 10);
            b.beginPaint(i, 0, 0, 10, 10, 0L);
            b.endPaint(i + 1L);
            b.addCaretEvent(i);
            b.addNonTargetTick(42, 1, 1, 1L);
            long sample = b.enterHook();
            b.exitHook(sample);
        }
    }
    private static long allocatedBytes() {
        return ALLOC_BEAN.getThreadAllocatedBytes(THREAD_ID);
    }
    // ==================== T-3 统计正确 ====================
    private static void t3() {
        t3BasicStats();
        t3Window();
    }
    private static void t3BasicStats() {
        long[] values = {10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
        TelemetryAnalysis.Stats stats = TelemetryStats.statsOf(values, values.length);
        check("T-3a p50/p99/max（nearest-rank）",
                stats.n == 10 && stats.p50 == 50 && stats.p99 == 100 && stats.max == 100,
                "n=" + stats.n + " p50=" + stats.p50 + " p99=" + stats.p99 + " max=" + stats.max);
        check("T-3b 阈值累计时长",
                TelemetryStats.countAbove(values, values.length, 95) == 1
                        && TelemetryStats.timeAbove(values, values.length, 95) == 100,
                "count=" + TelemetryStats.countAbove(values, values.length, 95)
                        + " time=" + TelemetryStats.timeAbove(values, values.length, 95));

        long[] flat = new long[200];
        Arrays.fill(flat, 1L);
        check("T-3c 1% low 按时间积分（200 个 1ms）",
                TelemetryStats.onePercentLowByTime(flat, flat.length, 200L) == 1L,
                "oneLow=" + TelemetryStats.onePercentLowByTime(flat, flat.length, 200L));

        check("T-3d missedDeadlines 公式",
                TelemetryStats.missedDeadlines(25_000_000L, 8_000_000L) == 3
                        && TelemetryStats.missedDeadlines(7_000_000L, 8_000_000L) == 0
                        && TelemetryStats.missedDeadlines(8_000_000L, 8_000_000L) == 0,
                "25/8=" + TelemetryStats.missedDeadlines(25_000_000L, 8_000_000L)
                        + " 7/8=" + TelemetryStats.missedDeadlines(7_000_000L, 8_000_000L));
    }
    private static void t3Window() {
        TelemetryBuffers b = new TelemetryBuffers(16);
        long base = 1_000_000_000L;
        appendActive(b, base + 100_000_000L, 7, 8_000_000L); // 预热
        appendActive(b, base + 600_000_000L, 7, 8_000_000L);
        appendActive(b, base + 610_000_000L, 7, 8_000_000L);
        appendActive(b, base + 630_000_000L, 7, 8_000_000L);
        appendActive(b, base + 680_000_000L, 7, 8_000_000L);
        TelemetryAnalysis a = TelemetryStats.analyze(
                snapshot(b, base, base + 700_000_000L, 144));

        check("T-3e 预热排除", a.prewarmTicksExcluded == 1,
                "prewarm=" + a.prewarmTicksExcluded);
        check("T-3f 间隔分布",
                a.tickInterval.n == 3
                        && a.tickInterval.p50 == 20_000_000L
                        && a.tickInterval.p99 == 50_000_000L
                        && a.tickInterval.max == 50_000_000L,
                "n=" + a.tickInterval.n + " p50=" + a.tickInterval.p50
                        + " p99=" + a.tickInterval.p99 + " max=" + a.tickInterval.max);
        check("T-3g 活动段时长与 tick/s",
                a.activeDurationNs == 81_000_000L
                        && Math.abs(a.tickPerSecond - 4.0e9 / 81.0e6) < 0.01,
                "duration=" + a.activeDurationNs + " rate=" + a.tickPerSecond);

        TelemetryAnalysis.ThresholdRow row = threshold(a, "> 16.7ms");
        boolean thresholdOk = row != null && row.count == 2
                && Math.abs(row.durationPercent - 70.0 * 100.0 / 81.0) < 0.01;
        check("T-3h 时间加权占比（>16.7ms：2 次 / 70ms / 86.42%）", thresholdOk,
                row == null ? "缺行" : ("count=" + row.count + " pct=" + row.durationPercent));

        check("T-3i 按时间积分的 1% low", a.onePercentLowNs == 50_000_000L,
                "oneLow=" + a.onePercentLowNs);
        check("T-3j missedDeadlines（上一帧期望）", a.missedDeadlinesDelayBased == 9,
                "missed=" + a.missedDeadlinesDelayBased);
        check("T-3k missedDeadlines（显示器刷新周期 144Hz）",
                a.missedDeadlinesDisplayBased == 10,
                "missed=" + a.missedDeadlinesDisplayBased);
    }
    // ==================== T-4 分类 ====================
    private static void t4() {
        boolean pure = TelemetryCategory.classify(false, true, false) == TelemetryCategory.HIDDEN
                && TelemetryCategory.classify(true, false, false)
                        == TelemetryCategory.VISIBLE_UNFOCUSED
                && TelemetryCategory.classify(true, true, true) == TelemetryCategory.STATIC
                && TelemetryCategory.classify(true, true, false) == TelemetryCategory.TARGET;
        check("T-4a 纯函数分类", pure, "hidden/unfocused/static/target 之一不符");

        TelemetryBuffers b = new TelemetryBuffers(8);
        long base = 1_000_000_000L;
        appendActive(b, base + 600_000_000L, 1, 8_000_000L);
        appendActive(b, base + 610_000_000L, 1, 8_000_000L);
        appendActive(b, base + 620_000_000L, 2, 8_000_000L);
        appendActive(b, base + 630_000_000L, 2, 8_000_000L);
        TelemetryAnalysis a = TelemetryStats.analyze(
                snapshot(b, base, base + 700_000_000L, 144));
        check("T-4b TARGET 换人时断段", a.activeSegments == 2 && a.tickInterval.n == 2,
                "segments=" + a.activeSegments + " intervals=" + a.tickInterval.n);
    }
    // ==================== T-5 带符号 ====================
    private static void t5() throws IOException {
        TelemetryBuffers b = new TelemetryBuffers(8);
        long base = 1_000_000_000L;
        b.appendTick(base + 600_000_000L, base + 601_000_000L,
                1000L, 900L, 8_000_000L, 1, true);
        TelemetrySnapshot snap = snapshot(b, base, base + 700_000_000L, 144);
        TelemetryAnalysis a = TelemetryStats.analyze(snap);
        check("T-5a 提前投递得到负的 dispatch.sleep",
                a.dispatchSleep.n == 1 && a.dispatchSleep.min == -100L,
                "n=" + a.dispatchSleep.n + " min=" + a.dispatchSleep.min);

        TelemetryReportWriter.WriteResult r =
                TelemetryReportWriter.write(snap, a, tempDir("t5"));
        String[] lines = Files.readString(r.csvPath, StandardCharsets.UTF_8).split("\\R");
        // 0 schema / 1 tick_seq / 2 trace_id / 3 start / 4 end / 5 due / 6 posted /
        // 7 expected / 8 active / 9 prewarm / 10 cost / 11 dispatch.sleep
        String sleep = lines.length > 1 ? lines[1].split(",", -1)[11] : "缺行";
        check("T-5b CSV 保留负号（不是 ?）", "-100".equals(sleep), "field=" + sleep);
    }
    // ==================== T-6 repaint 配对 ====================
    private static void t6() {
        TelemetryBuffers b = new TelemetryBuffers(16);
        b.addRepaintRequest(1000L, 0, 0, 10, 10);
        b.addRepaintRequest(2000L, 20, 0, 10, 10);
        b.addRepaintRequest(3000L, 0, 0, 5, 5);
        b.addRepaintRequest(4000L, 100, 100, 10, 10);

        b.beginPaint(5000L, 0, 0, 30, 10, 2000L);
        b.endPaint(6000L);
        check("T-6a coalesced=3", b.paintCoalesced[0] == 3,
                "coalesced=" + b.paintCoalesced[0]);
        check("T-6b repaint.toPaint 取最早请求", b.paintEarliestNs[0] == 1000L,
                "earliest=" + b.paintEarliestNs[0]);
        check("T-6c 面积并集（两个 10x10，5x5 被包含）", b.paintUnionArea[0] == 200L,
                "union=" + b.paintUnionArea[0]);
        check("T-6d 区域扩大比 = 300/200 = 1.5", b.paintRegionExtMilli[0] == 1500,
                "regionExt=" + b.paintRegionExtMilli[0]);
        check("T-6e caret.toPaint = paintEnd - event", b.paintCaretNs[0] == 4000L,
                "caretToPaint=" + b.paintCaretNs[0]);

        b.beginPaint(7000L, 100, 100, 10, 10, 0L);
        b.endPaint(8000L);
        check("T-6f 未覆盖请求留到下一次",
                b.paintCoalesced[1] == 1 && b.paintEarliestNs[1] == 4000L
                        && b.paintUnionArea[1] == 100L,
                "coalesced=" + b.paintCoalesced[1] + " earliest=" + b.paintEarliestNs[1]
                        + " union=" + b.paintUnionArea[1]);
    }
    // ==================== T-7 自动停止 ====================
    private static void t7() {
        long max = FrameTelemetry.MAX_WINDOW_NS;
        check("T-7a 119.999s 不停止",
                FrameTelemetry.stopReasonFor(max - 1L, false) == null,
                "reason=" + FrameTelemetry.stopReasonFor(max - 1L, false));
        check("T-7b 120s 自动停止",
                "auto-120s".equals(FrameTelemetry.stopReasonFor(max, false)),
                "reason=" + FrameTelemetry.stopReasonFor(max, false));
        check("T-7c 缓冲区满停止",
                "buffer-full".equals(FrameTelemetry.stopReasonFor(0L, true)),
                "reason=" + FrameTelemetry.stopReasonFor(0L, true));
        check("T-7d 120s 优先于缓冲区满",
                "auto-120s".equals(FrameTelemetry.stopReasonFor(max, true)),
                "reason=" + FrameTelemetry.stopReasonFor(max, true));

        TelemetryBuffers b = new TelemetryBuffers(2);
        b.appendTick(0L, 1L, 0L, 0L, 1L, 1, true);
        boolean before = b.isFull();
        b.appendTick(1L, 2L, 1L, 1L, 1L, 1, true);
        check("T-7e 缓冲区写满标记", !before && b.isFull(),
                "before=" + before + " after=" + b.isFull());

        final String[] captured = new String[1];
        FrameTelemetry.setStopSinkForProbe(reason -> captured[0] = reason);
        boolean autoStopped = FrameTelemetry.maybeStop(max, false);
        check("T-7f 决策真的接到 stop（auto-120s）",
                autoStopped && "auto-120s".equals(captured[0]), "sink=" + captured[0]);
        captured[0] = null;
        boolean fullStopped = FrameTelemetry.maybeStop(0L, true);
        check("T-7g 决策真的接到 stop（buffer-full）",
                fullStopped && "buffer-full".equals(captured[0]), "sink=" + captured[0]);
        FrameTelemetry.setStopSinkForProbe(null);
    }
    // ==================== T-8 输出上限与命名 ====================
    private static void t8() throws IOException {
        TelemetryBuffers b = new TelemetryBuffers(128);
        long base = 1_000_000_000L;
        for (int i = 0; i < 50; i++) {
            appendActive(b, base + 600_000_000L + i * 10_000_000L, 7, 8_000_000L);
        }
        TelemetrySnapshot snap = snapshot(b, base, base + 1_200_000_000L, 144);
        TelemetryAnalysis a = TelemetryStats.analyze(snap);
        TelemetryReportWriter.WriteResult r =
                TelemetryReportWriter.write(snap, a, tempDir("t8"));
        check("T-8a 写出成功", r.ok && r.summaryPath != null && r.csvPath != null,
                r.error == null ? "ok" : r.error);
        if (!r.ok) {
            return;
        }
        check("T-8b 汇总 ≤ 64KB",
                Files.size(r.summaryPath) <= TelemetryReportWriter.SUMMARY_MAX_BYTES,
                "size=" + Files.size(r.summaryPath));
        String csv = Files.readString(r.csvPath, StandardCharsets.UTF_8);
        check("T-8c CSV 行数 ≤ 容量 + 表头", csv.split("\\R").length <= b.capacity() + 1,
                "rows=" + csv.split("\\R").length + " capacity=" + b.capacity());
        String summary = Files.readString(r.summaryPath, StandardCharsets.UTF_8);
        check("T-8d 内部指标不出现 fps 字样", !summary.contains("fps"),
                "出现位置=" + around(summary, "fps"));
        check("T-8e 含固定声明句",
                summary.contains("不是屏幕呈现帧率") && summary.contains("PresentMon"),
                "缺固定声明");
        String doc = readSource(DOC);
        String docHeader = firstLineStartingWith(doc, "schema=1,");
        check("T-8f CSV 表头与文档逐字一致",
                TelemetryReportWriter.CSV_HEADER.equals(docHeader),
                "doc=" + docHeader);
        String summaryName = r.summaryPath.getFileName().toString();
        String csvName = r.csvPath.getFileName().toString();
        check("T-8g 文件名含场景与后缀",
                summaryName.endsWith("-S01-summary.md") && csvName.endsWith("-S01-frames.csv"),
                summaryName + " / " + csvName);
        String[] headerFields = TelemetryReportWriter.CSV_HEADER.split(",", -1);
        String[] dataFields = csv.split("\\R")[1].split(",", -1);
        check("T-8k 表头与数据行列数一致（schema 列不能只出现在表头）",
                headerFields.length == dataFields.length,
                headerFields.length + " vs " + dataFields.length);
        checkDiagWarning(b, a, base);
        checkSettingsDump(a);
    }

    /** AC-6：diagLogging 开着时报告首行必须标「受旧诊断日志干扰」。 */
    private static void checkDiagWarning(TelemetryBuffers b, TelemetryAnalysis a, long base)
            throws IOException {
        long now = System.currentTimeMillis();
        TelemetrySnapshot snap = new TelemetrySnapshot(b, TelemetryScenario.S01, "manual",
                base, base + 1_200_000_000L, now - 1000L, now,
                "0.9.161", "IDE", "JDK", "OS", "k=v\n", true, true, 144, 1.0f, null);
        TelemetryReportWriter.WriteResult r =
                TelemetryReportWriter.write(snap, a, tempDir("t8-diag"));
        String text = Files.readString(r.summaryPath, StandardCharsets.UTF_8);
        check("T-8h diagLogging=true 时首行标注受干扰",
                text.startsWith("> ⚠ 受旧诊断日志干扰"),
                text.substring(0, Math.min(50, text.length())));
    }

    /** AC-8：报告必须包含全部 SettingsField 键值（用真实字段表构造快照）。 */
    private static void checkSettingsDump(TelemetryAnalysis a) throws IOException {
        try {
            // 探针环境没有 Application 实例，不能调 NeovideCursorSettings.getInstance()；
            // 这里只验证「字段表的每个 key 都出现在报告里」，值的真实来源由 T-8j 守源码。
            StringBuilder dump = new StringBuilder();
            for (SettingsField f : SettingsField.FIELDS) {
                dump.append(f.key).append("=probe\n");
            }
            long base = 1_000_000_000L;
            long now = System.currentTimeMillis();
            TelemetryBuffers b = new TelemetryBuffers(8);
            TelemetrySnapshot snap = new TelemetrySnapshot(b, TelemetryScenario.S01, "manual",
                    base, base + 1_000_000L, now - 1000L, now,
                    "0.9.161", "IDE", "JDK", "OS", dump.toString(), true, false,
                    144, 1.0f, null);
            TelemetryReportWriter.WriteResult r =
                    TelemetryReportWriter.write(snap, a, tempDir("t8-settings"));
            String text = Files.readString(r.summaryPath, StandardCharsets.UTF_8);
            boolean all = true;
            StringBuilder missing = new StringBuilder();
            for (SettingsField f : SettingsField.FIELDS) {
                if (!text.contains(f.key + "=")) {
                    all = false;
                    missing.append(f.key).append(' ');
                }
            }
            check("T-8i 报告含全部 SettingsField 键值", all, missing.toString());
        } catch (Throwable t) {
            check("T-8i 报告含全部 SettingsField 键值", false, t.toString());
        }
        String frameSrc = readSource(TELEMETRY_DIR + "FrameTelemetry.java");
        check("T-8j 生产端配置快照遍历 SettingsField.FIELDS",
                frameSrc.contains("SettingsField.FIELDS")
                        && frameSrc.contains("f.readState(state)"),
                "源码缺少 FIELDS 遍历");
    }
    // ==================== T-9 热路径源码扫描 ====================
    private static void t9() throws IOException {
        String frame = readSource(TELEMETRY_DIR + "FrameTelemetry.java");
        String buffers = readSource(TELEMETRY_DIR + "TelemetryBuffers.java");
        StringBuilder bad = new StringBuilder();
        boolean ok = true;
        for (String method : FRAME_HOT_METHODS) {
            ok &= scanMethod(frame, method, bad);
        }
        for (String method : BUFFER_HOT_METHODS) {
            ok &= scanMethod(buffers, method, bad);
        }
        check("T-9a 热路径方法体无黑名单", ok, bad.toString());

        String caret = readSource(CARET_ANIMATOR);
        boolean hookLinesOk = true;
        StringBuilder hookBad = new StringBuilder();
        for (String line : caret.split("\\R")) {
            if (!line.contains("FrameTelemetry.")) {
                continue;
            }
            String stripped = stripCommentsAndStrings(line);
            for (String token : BLACKLIST) {
                if (stripped.contains(token)) {
                    hookLinesOk = false;
                    hookBad.append(token).append(" -> ").append(line.trim()).append("; ");
                }
            }
        }
        check("T-9b CaretAnimator 钩子调用行无黑名单", hookLinesOk, hookBad.toString());
    }
    private static boolean scanMethod(String source, String name, StringBuilder bad) {
        String body = extractMethod(stripCommentsAndStrings(source), name);
        if (body == null) {
            bad.append(name).append(": 未找到方法体; ");
            return false;
        }
        boolean ok = true;
        for (String token : BLACKLIST) {
            if (body.contains(token)) {
                ok = false;
                bad.append(name).append(" 含 ").append(token).append("; ");
            }
        }
        return ok;
    }
    // ==================== T-10 架构边界 ====================
    private static void t10() throws IOException {
        Path core = root.resolve("src/main/java/com/github/yyyolo7a79/neovidecursor/core");
        boolean noImport = true;
        StringBuilder offenders = new StringBuilder();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(core, "*.java")) {
            for (Path p : stream) {
                if (Files.readString(p, StandardCharsets.UTF_8).contains("ui.telemetry")) {
                    noImport = false;
                    offenders.append(p.getFileName()).append(' ');
                }
            }
        }
        check("T-10a core 不 import ui.telemetry", noImport, offenders.toString());

        String diag = readSource(CURSOR_DIAG);
        boolean formatKept = diag.contains("writeTrace(id, \"tick\"")
                && diag.contains("writeTrace(id, \"paint\"")
                && diag.contains("TOTAL_MAX_LINES = 200_000")
                && diag.contains("TRACE_MAX_LINES = 5000")
                && diag.contains("TRAIL_MAX_LINES = 5000");
        check("T-10b 旧 CursorDiag 逐帧格式未变", formatKept,
                "缺少 [tick]/[paint] 或行数上限常量");
    }
    // ==================== T-11 不静默失败 ====================
    private static void t11() throws IOException {
        TelemetryBuffers b = new TelemetryBuffers(8);
        long base = 1_000_000_000L;
        appendActive(b, base + 600_000_000L, 7, 8_000_000L);
        TelemetrySnapshot snap = snapshot(b, base, base + 700_000_000L, 144);
        TelemetryAnalysis a = TelemetryStats.analyze(snap);

        Path baseDir = tempDir("t11");
        Path blocker = baseDir.resolve("blocked");
        Files.writeString(blocker, "x", StandardCharsets.UTF_8);
        TelemetryReportWriter.WriteResult failed =
                TelemetryReportWriter.write(snap, a, blocker.resolve("sub"));
        check("T-11a 不可写目录返回失败",
                !failed.ok && failed.error != null,
                "ok=" + failed.ok + " error=" + failed.error);

        FakeNotifier fake = new FakeNotifier();
        FrameTelemetry.publish(failed, snap, a, fake);
        check("T-11b 失败时 warn + 错误通知",
                fake.warnCount == 1 && fake.errorCount == 1,
                "warn=" + fake.warnCount + " error=" + fake.errorCount);

        TelemetryReportWriter.WriteResult ok =
                TelemetryReportWriter.write(snap, a, tempDir("t11-good"));
        FakeNotifier fakeOk = new FakeNotifier();
        FrameTelemetry.publish(ok, snap, a, fakeOk);
        check("T-11c 成功时 info 通知",
                fakeOk.infoCount == 1 && fakeOk.errorCount == 0,
                "info=" + fakeOk.infoCount + " error=" + fakeOk.errorCount);
    }
    private static final class FakeNotifier implements TelemetryNotifier {
        int infoCount;
        int errorCount;
        int warnCount;

        @Override
        public void info(String title, String content) {
            infoCount++;
        }

        @Override
        public void error(String title, String content) {
            errorCount++;
        }

        @Override
        public void warn(String message, Throwable t) {
            warnCount++;
        }
    }
    // ==================== T-12 入口 ====================
    private static void t12() throws IOException {
        String xml = readSource(PLUGIN_XML);
        boolean registered = xml.contains("id=\"NeovideCursor.FrameTelemetry.Start\"")
                && xml.contains("id=\"NeovideCursor.FrameTelemetry.Stop\"");
        check("T-12a 两个动作已注册", registered, "缺 action id");
        check("T-12b 两个动作无 add-to-group",
                !tagContains(xml, "NeovideCursor.FrameTelemetry.Start", "add-to-group")
                        && !tagContains(xml, "NeovideCursor.FrameTelemetry.Stop", "add-to-group"),
                "动作被加进了菜单组");
        int tools = countOccurrences(xml, "add-to-group group-id=\"ToolsMenu\"");
        check("T-12c Tools 菜单仍 3 项", tools == 3, "count=" + tools);
        check("T-12d 通知组已注册",
                xml.contains("<notificationGroup id=\"NeovideCursor.FrameTelemetry\""),
                "缺 notificationGroup");
    }
    // ==================== 辅助 ====================
    private static void appendActive(TelemetryBuffers b, long startNs, int trace,
                                     long expectedNs) {
        long due = startNs - expectedNs;
        b.appendTick(startNs, startNs + 1_000_000L, due, due, expectedNs, trace, true);
    }
    private static TelemetrySnapshot snapshot(TelemetryBuffers b, long startNs, long endNs,
                                              int refreshHz) {
        long now = System.currentTimeMillis();
        return new TelemetrySnapshot(b, TelemetryScenario.S01, "manual",
                startNs, endNs, now - 1000L, now,
                "0.9.161", "IntelliJ IDEA 2026.1 build 261.0",
                "21.0.6 / JetBrains", "Windows 11 10.0 (amd64)",
                "animPresetBase=0\n", true, false, refreshHz, 1.0f, null);
    }
    private static TelemetryAnalysis.ThresholdRow threshold(TelemetryAnalysis a, String label) {
        for (TelemetryAnalysis.ThresholdRow row : a.intervalThresholds) {
            if (label.equals(row.label)) {
                return row;
            }
        }
        return null;
    }

    /**
     * 按「声明行」取方法体（不能 {@code indexOf(name+"(")}：会命中别的方法体内的调用，
     * 旧实现因此漏扫 nonTargetIndex/intersects/unionArea/insertionSort*）。
     */
    private static String extractMethod(String source, String name) {
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "(?m)^\\s{4}(?:public|private|protected)\\s+[^\\n]*\\b" + name + "\\s*\\(");
        java.util.regex.Matcher matcher = pattern.matcher(source);
        if (!matcher.find()) {
            return null;
        }
        int brace = source.indexOf('{', matcher.end());
        if (brace < 0) {
            return null;
        }
        int depth = 0;
        for (int i = brace; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return source.substring(brace, i + 1);
                }
            }
        }
        return null;
    }

    /** 去掉 //、注释块与字符串/字符字面量，避免黑名单误命中注释或文本。 */
    private static String stripCommentsAndStrings(String source) {
        StringBuilder out = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (c == '/' && i + 1 < source.length() && source.charAt(i + 1) == '/') {
                while (i < source.length() && source.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < source.length() && source.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < source.length()
                        && !(source.charAt(i) == '*' && source.charAt(i + 1) == '/')) {
                    i++;
                }
                i = Math.min(source.length(), i + 2);
            } else if (c == '"' || c == '\'') {
                char quote = c;
                i++;
                while (i < source.length()) {
                    char d = source.charAt(i);
                    if (d == '\\') {
                        i += 2;
                    } else if (d == quote) {
                        i++;
                        break;
                    } else {
                        i++;
                    }
                }
                out.append(' ');
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }
    private static boolean tagContains(String xml, String id, String needle) {
        int start = xml.indexOf("id=\"" + id + "\"");
        if (start < 0) {
            return true;
        }
        int end = xml.indexOf("/>", start);
        return end > start && xml.substring(start, end).contains(needle);
    }
    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            int idx = text.indexOf(needle, from);
            if (idx < 0) {
                return count;
            }
            count++;
            from = idx + needle.length();
        }
    }
    private static String firstLineStartingWith(String text, String prefix) {
        for (String line : text.split("\\R")) {
            if (line.startsWith(prefix)) {
                return line;
            }
        }
        return null;
    }
    private static String around(String text, String needle) {
        int idx = text.indexOf(needle);
        if (idx < 0) {
            return "";
        }
        int from = Math.max(0, idx - 30);
        int to = Math.min(text.length(), idx + 30);
        return text.substring(from, to).replace('\n', ' ');
    }
    private static Path tempDir(String tag) throws IOException {
        Path dir = root.resolve("build/v2-probe/telemetry-test-" + tag + "-" + System.nanoTime());
        Files.createDirectories(dir);
        return dir;
    }
    private static String readSource(String relative) throws IOException {
        return Files.readString(root.resolve(relative), StandardCharsets.UTF_8);
    }
    private static Path locateRepoRoot() {
        String prop = System.getProperty("neovide.repo");
        if (prop != null && !prop.isEmpty()) {
            Path p = Paths.get(prop);
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p.toAbsolutePath().normalize();
            }
        }
        Path p = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        for (int i = 0; i < 5 && p != null; i++) {
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p;
            }
            p = p.getParent();
        }
        return null;
    }
    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("PASS " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name + " — " + detail);
        }
    }
    private static void finish() {
        System.out.println();
        System.out.printf(Locale.ROOT, "=== V-FRAME-TELEMETRY 结果：PASS %d，FAIL %d ===%n",
                pass, fail);
        if (fail > 0) {
            System.out.println("V-FRAME-TELEMETRY RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-FRAME-TELEMETRY RESULT: ALL PASS");
    }
}
