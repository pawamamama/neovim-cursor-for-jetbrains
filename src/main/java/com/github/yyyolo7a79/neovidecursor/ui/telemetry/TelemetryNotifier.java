package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

/**
 * 测量层对用户的可见出口（开始 / 完成 / 失败）。
 *
 * <p><b>为什么抽成接口</b>：C1 §4.1.7 要求「失败不静默」——写报告失败必须
 * {@code LOG.warn} + 错误通知。把通知抽象出来，探针 T-11 才能用一个假实现断言
 * 「失败真的被通知了」，而不是只断言「返回 false」。
 */
public interface TelemetryNotifier {

    /** 普通信息通知（开始 / 完成）。 */
    void info(String title, String content);

    /** 错误通知（必须可见）。 */
    void error(String title, String content);

    /** 诊断日志；{@code t} 可为 null。 */
    void warn(String message, Throwable t);
}
