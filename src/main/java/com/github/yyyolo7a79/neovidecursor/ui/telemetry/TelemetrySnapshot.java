package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import java.util.Locale;

/**
 * 一次测量停止时交给后台线程的不可变快照（C1 §4.5.4）。
 *
 * <p><b>为什么要有这个对象</b>：停止时必须把缓冲区引用从 EDT 侧「摘下来」，
 * 让后台线程独占读取；EDT 随后继续跑动画，不再碰这些数组。数组本身不再被写入，
 * 所以后台线程读取是安全的（提交任务本身提供 happens-before）。
 *
 * <p>环境信息在<b>开始</b>时采集（插件版本 / IDE / JDK / OS / 配置快照），
 * 墙钟结束时间与停止原因在<b>停止</b>时填。nanoTime 只用于窗口内的间隔，
 * 墙钟只用于文件名与报告抬头 —— 两者不混用。
 */
public final class TelemetrySnapshot {

    /** 预热排除窗口（毫秒）：开始后这段时间的数据计入次数，但不进分布。 */
    public static final long PREWARM_MS = 500L;

    public final TelemetryBuffers buffers;
    /** C1.1 detail 七条流；null = 本次没有 detail（旧探针构造的快照）。 */
    public final TelemetryDetailBuffers detail;
    public final TelemetryScenario scenario;
    public final String stopReason;
    public final long windowStartNs;
    public final long windowEndNs;
    public final long wallStartMs;
    public final long wallEndMs;
    public final String pluginVersion;
    public final String ideNameBuild;
    public final String javaVersion;
    public final String osName;
    public final String settingsDump;
    public final boolean settingsAvailable;
    public final boolean diagLogging;
    /** 显示器刷新率（Hz）；-1 = 未知。 */
    public final int displayRefreshHz;
    /** 显示器缩放（例如 1.25）；-1 = 未知。 */
    public final float displayScale;
    /** 采集配置快照失败时的说明；null = 正常。 */
    public final String settingsError;

    /** 旧签名（C1 探针使用）：没有 detail 层。 */
    public TelemetrySnapshot(TelemetryBuffers buffers,
                             TelemetryScenario scenario,
                             String stopReason,
                             long windowStartNs,
                             long windowEndNs,
                             long wallStartMs,
                             long wallEndMs,
                             String pluginVersion,
                             String ideNameBuild,
                             String javaVersion,
                             String osName,
                             String settingsDump,
                             boolean settingsAvailable,
                             boolean diagLogging,
                             int displayRefreshHz,
                             float displayScale,
                             String settingsError) {
        this(buffers, null, scenario, stopReason, windowStartNs, windowEndNs,
                wallStartMs, wallEndMs, pluginVersion, ideNameBuild, javaVersion, osName,
                settingsDump, settingsAvailable, diagLogging, displayRefreshHz,
                displayScale, settingsError);
    }

    public TelemetrySnapshot(TelemetryBuffers buffers,
                             TelemetryDetailBuffers detail,
                             TelemetryScenario scenario,
                             String stopReason,
                             long windowStartNs,
                             long windowEndNs,
                             long wallStartMs,
                             long wallEndMs,
                             String pluginVersion,
                             String ideNameBuild,
                             String javaVersion,
                             String osName,
                             String settingsDump,
                             boolean settingsAvailable,
                             boolean diagLogging,
                             int displayRefreshHz,
                             float displayScale,
                             String settingsError) {
        this.buffers = buffers;
        this.detail = detail;
        this.scenario = scenario;
        this.stopReason = stopReason;
        this.windowStartNs = windowStartNs;
        this.windowEndNs = windowEndNs;
        this.wallStartMs = wallStartMs;
        this.wallEndMs = wallEndMs;
        this.pluginVersion = pluginVersion;
        this.ideNameBuild = ideNameBuild;
        this.javaVersion = javaVersion;
        this.osName = osName;
        this.settingsDump = settingsDump;
        this.settingsAvailable = settingsAvailable;
        this.diagLogging = diagLogging;
        this.displayRefreshHz = displayRefreshHz;
        this.displayScale = displayScale;
        this.settingsError = settingsError;
    }

    /** 窗口时长（纳秒）。 */
    public long windowDurationNs() {
        return Math.max(0L, windowEndNs - windowStartNs);
    }

    /** 窗口时长（秒，报告用）。 */
    public double windowDurationSeconds() {
        return windowDurationNs() / 1_000_000_000.0;
    }

    /**
     * 显示器刷新周期（纳秒）；未知或非法时返回 -1。
     *
     * <p>只用于「按显示器刷新周期再算一份 missedDeadlines」，不参与主指标。
     */
    public long displayPeriodNs() {
        if (displayRefreshHz <= 0) {
            return -1L;
        }
        return Math.round(1_000_000_000.0 / displayRefreshHz);
    }

    /** 供报告写「1.25」这种稳定文本（Locale.ROOT，避免德语系统出现逗号）。 */
    public String displayScaleText() {
        if (displayScale <= 0f) {
            return "unknown";
        }
        return String.format(Locale.ROOT, "%.2f", displayScale);
    }
}
