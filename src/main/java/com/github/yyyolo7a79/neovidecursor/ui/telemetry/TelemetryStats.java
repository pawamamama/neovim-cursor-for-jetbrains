package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 帧测量的统计层（C1 §4.4）。
 *
 * <p><b>为什么这些计算不在 EDT 上做</b>：排序、百分位、面积并集之后的聚合全部
 * 放后台线程（{@code FrameTelemetry.stop} 提交到 pooled thread）。EDT 在停止时
 * 只做「摘下缓冲区引用」这一件事。
 *
 * <p><b>口径</b>：
 * <ul>
 *   <li>百分位按<b>帧数</b>算（nearest-rank），不是按时间；</li>
 *   <li>时间加权指标单独给，防止 coordinated omission（EDT 卡住时「本该有的帧」
 *       根本没投递，按帧数统计会低估尾部）；</li>
 *   <li>tick 分布只含 {@link TelemetryCategory#TARGET} 且 {@code active=true} 的帧，
 *       空闲帧的节奏单列；</li>
 *   <li>{@code tickPerSecond} / {@code paintPerSecond} <b>不是</b>屏幕呈现帧率。</li>
 * </ul>
 */
public final class TelemetryStats {

    private static final long NANOS_PER_MS = 1_000_000L;
    private static final long PREWARM_NS = TelemetrySnapshot.PREWARM_MS * NANOS_PER_MS;

    private static final long[] FIXED_THRESHOLDS_NS = {
            16_700_000L, 33_300_000L, 50_000_000L, 100_000_000L
    };
    private static final String[] FIXED_THRESHOLD_LABELS = {
            "> 16.7ms", "> 33.3ms", "> 50ms", "> 100ms"
    };

    private TelemetryStats() {
    }

    // ==================== 纯函数（探针直接调用） ====================

    /**
     * 按帧数的百分位（nearest-rank）：{@code index = ceil(p*n) - 1}，再夹到 [0,n-1]。
     *
     * <p>选 nearest-rank 而不是线性插值：它总返回一个<b>真实观测到的</b>间隔，
     * 报告里不会出现「0.5 帧」这种不存在的值。
     *
     * @param sorted 已升序排序
     * @param n      有效长度
     */
    public static long percentileSorted(long[] sorted, int n, double p) {
        if (n <= 0) {
            return 0L;
        }
        int idx = (int) Math.ceil(p * n) - 1;
        if (idx < 0) {
            idx = 0;
        }
        if (idx >= n) {
            idx = n - 1;
        }
        return sorted[idx];
    }

    /** 由一个样本数组算完整分布（内部复制 + 排序，不改调用方数组）。 */
    public static TelemetryAnalysis.Stats statsOf(long[] values, int n) {
        if (n <= 0) {
            return TelemetryAnalysis.Stats.empty();
        }
        long[] sorted = Arrays.copyOf(values, n);
        Arrays.sort(sorted);
        double sum = 0.0;
        for (int i = 0; i < n; i++) {
            sum += sorted[i];
        }
        return new TelemetryAnalysis.Stats(
                n,
                sorted[0],
                percentileSorted(sorted, n, 0.50),
                percentileSorted(sorted, n, 0.90),
                percentileSorted(sorted, n, 0.95),
                percentileSorted(sorted, n, 0.99),
                percentileSorted(sorted, n, 0.999),
                sorted[n - 1],
                sum / n);
    }

    /**
     * 一个间隔「错过了几次截止」：{@code max(0, ceil(interval / expected) - 1)}。
     *
     * <p>expected ≤ 0（未知 / 首帧）时返回 0。
     */
    public static int missedDeadlines(long intervalNs, long expectedNs) {
        if (intervalNs <= 0L || expectedNs <= 0L) {
            return 0;
        }
        long periods = (intervalNs + expectedNs - 1L) / expectedNs;
        long missed = periods - 1L;
        return missed > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) missed;
    }

    /**
     * 按时间积分的 x% low：把间隔从大到小累加，累加到「总时长的 x%」时落在哪个间隔。
     *
     * <p>这是 CapFrameX「x% low integral」的做法：它反映「最差的那 x% 时间有多差」，
     * 而不是「最差的那 x% 帧有多差」。{@code totalDurationNs <= 0} 时返回 0。
     */
    public static long onePercentLowByTime(long[] values, int n, long totalDurationNs) {
        if (n <= 0 || totalDurationNs <= 0L) {
            return 0L;
        }
        long[] sorted = Arrays.copyOf(values, n);
        Arrays.sort(sorted);
        long target = Math.max(1L, totalDurationNs / 100L);
        long acc = 0L;
        for (int i = n - 1; i >= 0; i--) {
            acc += sorted[i];
            if (acc >= target) {
                return sorted[i];
            }
        }
        return sorted[0];
    }

    /** 超过阈值的样本累计时长（整段间隔都算，不扣阈值本身）。 */
    public static long timeAbove(long[] values, int n, long thresholdNs) {
        long sum = 0L;
        for (int i = 0; i < n; i++) {
            if (values[i] > thresholdNs) {
                sum += values[i];
            }
        }
        return sum;
    }

    /** 超过阈值的样本个数。 */
    public static int countAbove(long[] values, int n, long thresholdNs) {
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (values[i] > thresholdNs) {
                count++;
            }
        }
        return count;
    }

    // ==================== 主分析 ====================

    public static TelemetryAnalysis analyze(TelemetrySnapshot snap) {
        TelemetryBuffers b = snap.buffers;
        TickMetrics tick = buildTickMetrics(b, snap);
        PaintMetrics paint = buildPaintMetrics(b, snap);
        AllStats stats = buildAllStats(tick, paint);
        // 刷新率未知时必须是「unknown」而不是 0（报告按 <0 显示 unknown）。
        long displayMissed = snap.displayPeriodNs() > 0L ? tick.missedDisplay : -1L;
        LongList repaintAreas = buildRepaintAreas(b);
        LongList unionAreas = buildUnionAreas(b);
        LongList caretIntervals = buildCaretIntervals(b);
        return new TelemetryAnalysis(
                stats.tickInterval, stats.tickCost, stats.tickLateness,
                stats.dispatchSleep, stats.dispatchEdtWait, stats.idleTickInterval,
                stats.paintInterval, stats.paintCost, stats.repaintToPaint,
                stats.regionExt, stats.caretToPaint,
                statsOf(repaintAreas.data, repaintAreas.size),
                statsOf(unionAreas.data, unionAreas.size),
                statsOf(caretIntervals.data, caretIntervals.size),
                b.caretCount(), b.pendingDropped(), b.nonTargetDropped(),
                tick.activeTicks, tick.activeSegments,
                tick.prewarmTicks, paint.prewarmPaints,
                tick.activeDurationNs,
                rate(tick.activeTicks, tick.activeDurationNs),
                rate(paint.count, tick.activeDurationNs),
                buildThresholds(tick, tick.activeDurationNs),
                onePercentLowByTime(tick.intervals.data, tick.intervals.size,
                        tick.activeDurationNs),
                tick.missedDelay, displayMissed,
                b.repaintCount(), sumCoalesced(b), buildNonTargets(b),
                b.hookCalls(), b.sampledCalls(), b.sampledNanos(), overheadEstimate(b));
    }

    private static double rate(long count, long durationNs) {
        return durationNs > 0L ? count * 1_000_000_000.0 / durationNs : 0.0;
    }

    private static long sumCoalesced(TelemetryBuffers b) {
        long sum = 0L;
        for (int i = 0; i < b.paintCount(); i++) {
            sum += b.paintCoalesced[i];
        }
        return sum;
    }

    private static long overheadEstimate(TelemetryBuffers b) {
        if (b.sampledCalls() <= 0L) {
            return 0L;
        }
        return (b.sampledNanos() / b.sampledCalls()) * b.hookCalls();
    }

    /** 一次分析里全部按帧数的分布，集中构造以避免 analyze 过长。 */
    private static final class AllStats {
        final TelemetryAnalysis.Stats tickInterval;
        final TelemetryAnalysis.Stats tickCost;
        final TelemetryAnalysis.Stats tickLateness;
        final TelemetryAnalysis.Stats dispatchSleep;
        final TelemetryAnalysis.Stats dispatchEdtWait;
        final TelemetryAnalysis.Stats idleTickInterval;
        final TelemetryAnalysis.Stats paintInterval;
        final TelemetryAnalysis.Stats paintCost;
        final TelemetryAnalysis.Stats repaintToPaint;
        final TelemetryAnalysis.Stats regionExt;
        final TelemetryAnalysis.Stats caretToPaint;

        AllStats(TickMetrics tick, PaintMetrics paint) {
            tickInterval = statsOf(tick.intervals.data, tick.intervals.size);
            tickCost = statsOf(tick.costs.data, tick.costs.size);
            tickLateness = statsOf(tick.lateness.data, tick.lateness.size);
            dispatchSleep = statsOf(tick.sleeps.data, tick.sleeps.size);
            dispatchEdtWait = statsOf(tick.waits.data, tick.waits.size);
            idleTickInterval = statsOf(tick.idleIntervals.data, tick.idleIntervals.size);
            paintInterval = statsOf(paint.intervals.data, paint.intervals.size);
            paintCost = statsOf(paint.costs.data, paint.costs.size);
            repaintToPaint = statsOf(paint.toPaint.data, paint.toPaint.size);
            regionExt = statsOf(paint.regionExt.data, paint.regionExt.size);
            caretToPaint = statsOf(paint.caretToPaint.data, paint.caretToPaint.size);
        }
    }

    private static AllStats buildAllStats(TickMetrics tick, PaintMetrics paint) {
        return new AllStats(tick, paint);
    }

    private static LongList buildRepaintAreas(TelemetryBuffers b) {
        LongList list = new LongList();
        for (int i = 0; i < b.repaintCount(); i++) {
            list.add((long) b.repaintW[i] * b.repaintH[i]);
        }
        return list;
    }

    private static LongList buildUnionAreas(TelemetryBuffers b) {
        LongList list = new LongList();
        for (int i = 0; i < b.paintCount(); i++) {
            if (b.paintUnionArea[i] >= 0L) {
                list.add(b.paintUnionArea[i]);
            }
        }
        return list;
    }

    private static LongList buildCaretIntervals(TelemetryBuffers b) {
        LongList list = new LongList();
        for (int i = 1; i < b.caretCount(); i++) {
            list.add(b.caretEventNs[i] - b.caretEventNs[i - 1]);
        }
        return list;
    }

    // ==================== tick 层 ====================

    private static final class TickMetrics {
        final LongList intervals = new LongList();
        final LongList expected = new LongList();
        final LongList costs = new LongList();
        final LongList lateness = new LongList();
        final LongList sleeps = new LongList();
        final LongList waits = new LongList();
        final LongList idleIntervals = new LongList();
        int activeTicks;
        int activeSegments;
        int prewarmTicks;
        long activeDurationNs;
        long missedDelay;
        long missedDisplay;
    }

    private static TickMetrics buildTickMetrics(TelemetryBuffers b, TelemetrySnapshot snap) {
        TickMetrics m = new TickMetrics();
        int n = b.tickCount();
        long cutoff = snap.windowStartNs + PREWARM_NS;
        long displayPeriod = snap.displayPeriodNs();
        int segStart = -1;
        int prevActive = -1;
        boolean prevIdleValid = false;
        int prevIdleTrace = 0;
        long prevIdleStart = 0L;
        for (int i = 0; i < n; i++) {
            if (b.tickStartNs[i] < cutoff) {
                m.prewarmTicks++;
                closeSegment(b, m, segStart, prevActive);
                segStart = -1;
                prevActive = -1;
                prevIdleValid = false;
                continue;
            }
            int trace = b.tickTraceId[i];
            if (b.tickActive[i] != 1) {
                closeSegment(b, m, segStart, prevActive);
                segStart = -1;
                prevActive = -1;
                if (prevIdleValid && prevIdleTrace == trace) {
                    m.idleIntervals.add(b.tickStartNs[i] - prevIdleStart);
                }
                prevIdleValid = true;
                prevIdleTrace = trace;
                prevIdleStart = b.tickStartNs[i];
                continue;
            }
            prevIdleValid = false;
            // prevActive 初值为 -1；必须显式排除，否则首帧会命中 -1 == i-1 并读越界。
            boolean sameSegment = prevActive >= 0 && prevActive == i - 1
                    && b.tickTraceId[prevActive] == trace;
            if (sameSegment) {
                recordInterval(b, m, i, prevActive, displayPeriod);
            } else {
                closeSegment(b, m, segStart, prevActive);
                segStart = i;
                m.activeSegments++;
            }
            recordActiveFrame(b, m, i);
            prevActive = i;
        }
        closeSegment(b, m, segStart, prevActive);
        return m;
    }

    private static void recordInterval(TelemetryBuffers b, TickMetrics m, int i,
                                       int prevActive, long displayPeriod) {
        long interval = b.tickStartNs[i] - b.tickStartNs[prevActive];
        long expected = b.tickExpectedNs[prevActive];
        m.intervals.add(interval);
        m.expected.add(expected);
        m.missedDelay += missedDeadlines(interval, expected);
        if (displayPeriod > 0L) {
            m.missedDisplay += missedDeadlines(interval, displayPeriod);
        }
    }

    private static void recordActiveFrame(TelemetryBuffers b, TickMetrics m, int i) {
        m.activeTicks++;
        m.costs.add(b.tickEndNs[i] - b.tickStartNs[i]);
        if (b.tickDueNs[i] != Long.MIN_VALUE) {
            m.lateness.add(b.tickStartNs[i] - b.tickDueNs[i]);
        }
        if (b.tickPostedNs[i] != Long.MIN_VALUE) {
            m.waits.add(b.tickStartNs[i] - b.tickPostedNs[i]);
            if (b.tickDueNs[i] != Long.MIN_VALUE) {
                m.sleeps.add(b.tickPostedNs[i] - b.tickDueNs[i]);
            }
        }
    }

    /** 关闭一个活动段：累加「最后一帧结束 − 第一帧开始」。 */
    private static void closeSegment(TelemetryBuffers b, TickMetrics m, int segStart, int segEnd) {
        if (segStart >= 0 && segEnd >= segStart) {
            m.activeDurationNs += b.tickEndNs[segEnd] - b.tickStartNs[segStart];
        }
    }

    private static List<TelemetryAnalysis.ThresholdRow> buildThresholds(
            TickMetrics m, long activeDurationNs) {
        List<TelemetryAnalysis.ThresholdRow> rows = new ArrayList<>();
        if (m.intervals.size == 0) {
            return rows;
        }
        long[] values = m.intervals.data;
        long[] expected = m.expected.data;
        int n = m.intervals.size;

        rows.add(relativeRow("> 1.5×期望", values, expected, n, 1.5, activeDurationNs));
        rows.add(relativeRow("> 2×期望", values, expected, n, 2.0, activeDurationNs));
        rows.add(relativeRow("> 3×期望", values, expected, n, 3.0, activeDurationNs));
        for (int k = 0; k < FIXED_THRESHOLDS_NS.length; k++) {
            long threshold = FIXED_THRESHOLDS_NS[k];
            long count = countAbove(values, n, threshold);
            long duration = timeAbove(values, n, threshold);
            rows.add(new TelemetryAnalysis.ThresholdRow(
                    FIXED_THRESHOLD_LABELS[k], count, duration,
                    percent(duration, activeDurationNs)));
        }
        return rows;
    }

    private static TelemetryAnalysis.ThresholdRow relativeRow(
            String label, long[] values, long[] expected, int n,
            double factor, long activeDurationNs) {
        long count = 0L;
        long duration = 0L;
        for (int i = 0; i < n; i++) {
            long e = expected[i];
            if (e > 0L && values[i] > e * factor) {
                count++;
                duration += values[i];
            }
        }
        return new TelemetryAnalysis.ThresholdRow(
                label, count, duration, percent(duration, activeDurationNs));
    }

    private static double percent(long partNs, long totalNs) {
        return totalNs > 0L ? partNs * 100.0 / totalNs : 0.0;
    }

    // ==================== paint 层 ====================

    private static final class PaintMetrics {
        final LongList intervals = new LongList();
        final LongList costs = new LongList();
        final LongList toPaint = new LongList();
        final LongList regionExt = new LongList();
        final LongList caretToPaint = new LongList();
        int count;
        int prewarmPaints;
    }

    private static PaintMetrics buildPaintMetrics(TelemetryBuffers b, TelemetrySnapshot snap) {
        PaintMetrics m = new PaintMetrics();
        int n = b.paintCount();
        long cutoff = snap.windowStartNs + PREWARM_NS;
        long prevStart = 0L;
        boolean havePrev = false;

        for (int i = 0; i < n; i++) {
            if (b.paintStartNs[i] < cutoff) {
                m.prewarmPaints++;
                havePrev = false;
                continue;
            }
            m.count++;
            long start = b.paintStartNs[i];
            if (havePrev) {
                m.intervals.add(start - prevStart);
            }
            prevStart = start;
            havePrev = true;

            m.costs.add(b.paintEndNs[i] - start);
            if (b.paintCoalesced[i] > 0 && b.paintEarliestNs[i] >= 0L) {
                m.toPaint.add(start - b.paintEarliestNs[i]);
            }
            if (b.paintRegionExtMilli[i] >= 0) {
                m.regionExt.add(b.paintRegionExtMilli[i]);
            }
            if (b.paintCaretNs[i] >= 0L) {
                m.caretToPaint.add(b.paintCaretNs[i]);
            }
        }
        return m;
    }

    // ==================== 非 TARGET 汇总 ====================

    private static List<TelemetryAnalysis.NonTargetRow> buildNonTargets(TelemetryBuffers b) {
        List<TelemetryAnalysis.NonTargetRow> rows = new ArrayList<>();
        int n = b.nonTargetCount();
        for (int i = 0; i < n; i++) {
            int ordinal = b.nonTargetCategory(i);
            TelemetryCategory category = ordinal >= 0 && ordinal < TelemetryCategory.values().length
                    ? TelemetryCategory.values()[ordinal] : TelemetryCategory.UNKNOWN;
            rows.add(new TelemetryAnalysis.NonTargetRow(
                    b.nonTargetTraceId(i), category, editorKindName(b.nonTargetKind(i)),
                    b.nonTargetTicks(i), b.nonTargetTickNs(i),
                    b.nonTargetPaints(i), b.nonTargetPaintNs(i)));
        }
        return rows;
    }

    /**
     * {@code EditorKind} 的序号 → 名字。
     *
     * <p>顺序来自 2026-11-15 对 2026.1 平台 {@code javap} 的结果：
     * {@code UNTYPED, MAIN_EDITOR, CONSOLE, PREVIEW, DIFF}。写在探针可见的位置，
     * 避免每次统计都去读平台枚举（也会让后台线程碰平台类）。
     */
    public static String editorKindName(int ordinal) {
        switch (ordinal) {
            case 0:
                return "UNTYPED";
            case 1:
                return "MAIN_EDITOR";
            case 2:
                return "CONSOLE";
            case 3:
                return "PREVIEW";
            case 4:
                return "DIFF";
            default:
                return "UNKNOWN";
        }
    }

    // ==================== 基本工具 ====================

    /** 后台线程用的可增长 long 数组（只在统计阶段分配，不在 EDT 上）。 */
    static final class LongList {
        long[] data = new long[64];
        int size;

        void add(long v) {
            if (size == data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            data[size++] = v;
        }
    }
}
