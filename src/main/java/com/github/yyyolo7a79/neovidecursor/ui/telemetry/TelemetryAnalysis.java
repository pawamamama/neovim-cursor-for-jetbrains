package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import java.util.List;

/**
 * 后台统计结果（C1 §4.4 的全部指标）。
 *
 * <p>所有分布都按<b>帧数</b>算百分位（与 CapFrameX 的口径一致：FPS 只是间隔的倒数，
 * 主指标是间隔分布）。时间加权指标单独列出，防止 coordinated omission 让尾部被低估。
 *
 * <p><b>注意</b>：这里的 {@code tickPerSecond} / {@code paintPerSecond} 是插件内部
 * 频率，<b>不是屏幕呈现帧率</b>。屏幕呈现需要外部采集（下一轮 C2）。
 */
public final class TelemetryAnalysis {

    /** 一个按帧数统计的分布。 */
    public static final class Stats {
        public final int n;
        public final long min;
        public final long p50;
        public final long p90;
        public final long p95;
        public final long p99;
        public final long p999;
        public final long max;
        public final double mean;

        Stats(int n, long min, long p50, long p90, long p95, long p99, long p999,
              long max, double mean) {
            this.n = n;
            this.min = min;
            this.p50 = p50;
            this.p90 = p90;
            this.p95 = p95;
            this.p99 = p99;
            this.p999 = p999;
            this.max = max;
            this.mean = mean;
        }

        public static Stats empty() {
            return new Stats(0, 0, 0, 0, 0, 0, 0, 0, 0.0);
        }
    }

    /** 时间加权阈值行：超过阈值的间隔个数与累计时长。 */
    public static final class ThresholdRow {
        public final String label;
        public final long count;
        public final long durationNs;
        public final double durationPercent;

        ThresholdRow(String label, long count, long durationNs, double durationPercent) {
            this.label = label;
            this.count = count;
            this.durationNs = durationNs;
            this.durationPercent = durationPercent;
        }
    }

    /** 非 TARGET animator 汇总行。 */
    public static final class NonTargetRow {
        public final int traceId;
        public final TelemetryCategory category;
        public final String editorKind;
        public final long tickCount;
        public final long tickTotalNs;
        public final long paintCount;
        public final long paintTotalNs;

        NonTargetRow(int traceId, TelemetryCategory category, String editorKind,
                     long tickCount, long tickTotalNs, long paintCount, long paintTotalNs) {
            this.traceId = traceId;
            this.category = category;
            this.editorKind = editorKind;
            this.tickCount = tickCount;
            this.tickTotalNs = tickTotalNs;
            this.paintCount = paintCount;
            this.paintTotalNs = paintTotalNs;
        }
    }

    public final Stats tickInterval;
    public final Stats tickCost;
    public final Stats tickLateness;
    public final Stats dispatchSleep;
    public final Stats dispatchEdtWait;
    public final Stats idleTickInterval;
    public final Stats paintInterval;
    public final Stats paintCost;
    public final Stats repaintToPaint;
    public final Stats regionExtensionMilli;
    public final Stats caretToPaint;
    /** 每个 repaint 请求的面积分布（消费原始 repaint 流，避免「只写不读」）。 */
    public final Stats repaintRequestArea;
    /** 每次 paint 覆盖的请求面积并集分布。 */
    public final Stats paintUnionArea;
    /** 相邻光标事件间隔分布（消费原始 caret 事件流）。 */
    public final Stats caretEventInterval;
    public final long caretEventCount;
    public final long pendingDropped;
    public final long nonTargetDropped;

    public final int activeTicks;
    public final int activeSegments;
    public final int prewarmTicksExcluded;
    public final int prewarmPaintsExcluded;
    public final long activeDurationNs;
    public final double tickPerSecond;
    public final double paintPerSecond;

    public final List<ThresholdRow> intervalThresholds;
    public final long onePercentLowNs;
    public final long missedDeadlinesDelayBased;
    /** 按显示器刷新周期计算的错过截止次数；刷新率未知时为 -1。 */
    public final long missedDeadlinesDisplayBased;

    public final long totalRepaintRequests;
    public final long totalCoalesced;
    public final List<NonTargetRow> nonTargets;

    public final long hookCalls;
    public final long sampledHookCalls;
    public final long sampledHookNanos;
    /** 按抽样均值推算的测量层总开销（纳秒）。 */
    public final long estimatedOverheadNs;

    TelemetryAnalysis(Stats tickInterval, Stats tickCost, Stats tickLateness,
                      Stats dispatchSleep, Stats dispatchEdtWait, Stats idleTickInterval,
                      Stats paintInterval, Stats paintCost, Stats repaintToPaint,
                      Stats regionExtensionMilli, Stats caretToPaint,
                      Stats repaintRequestArea, Stats paintUnionArea, Stats caretEventInterval,
                      long caretEventCount, long pendingDropped, long nonTargetDropped,
                      int activeTicks, int activeSegments,
                      int prewarmTicksExcluded, int prewarmPaintsExcluded,
                      long activeDurationNs, double tickPerSecond, double paintPerSecond,
                      List<ThresholdRow> intervalThresholds, long onePercentLowNs,
                      long missedDeadlinesDelayBased, long missedDeadlinesDisplayBased,
                      long totalRepaintRequests, long totalCoalesced,
                      List<NonTargetRow> nonTargets,
                      long hookCalls, long sampledHookCalls, long sampledHookNanos,
                      long estimatedOverheadNs) {
        this.tickInterval = tickInterval;
        this.tickCost = tickCost;
        this.tickLateness = tickLateness;
        this.dispatchSleep = dispatchSleep;
        this.dispatchEdtWait = dispatchEdtWait;
        this.idleTickInterval = idleTickInterval;
        this.paintInterval = paintInterval;
        this.paintCost = paintCost;
        this.repaintToPaint = repaintToPaint;
        this.regionExtensionMilli = regionExtensionMilli;
        this.caretToPaint = caretToPaint;
        this.repaintRequestArea = repaintRequestArea;
        this.paintUnionArea = paintUnionArea;
        this.caretEventInterval = caretEventInterval;
        this.caretEventCount = caretEventCount;
        this.pendingDropped = pendingDropped;
        this.nonTargetDropped = nonTargetDropped;
        this.activeTicks = activeTicks;
        this.activeSegments = activeSegments;
        this.prewarmTicksExcluded = prewarmTicksExcluded;
        this.prewarmPaintsExcluded = prewarmPaintsExcluded;
        this.activeDurationNs = activeDurationNs;
        this.tickPerSecond = tickPerSecond;
        this.paintPerSecond = paintPerSecond;
        this.intervalThresholds = intervalThresholds;
        this.onePercentLowNs = onePercentLowNs;
        this.missedDeadlinesDelayBased = missedDeadlinesDelayBased;
        this.missedDeadlinesDisplayBased = missedDeadlinesDisplayBased;
        this.totalRepaintRequests = totalRepaintRequests;
        this.totalCoalesced = totalCoalesced;
        this.nonTargets = nonTargets;
        this.hookCalls = hookCalls;
        this.sampledHookCalls = sampledHookCalls;
        this.sampledHookNanos = sampledHookNanos;
        this.estimatedOverheadNs = estimatedOverheadNs;
    }

    /** 测量层自身开销占活动段时长的百分比；活动段为 0 时返回 0。 */
    public double overheadPercentOfActive() {
        if (activeDurationNs <= 0L) {
            return 0.0;
        }
        return estimatedOverheadNs * 100.0 / activeDurationNs;
    }
}
