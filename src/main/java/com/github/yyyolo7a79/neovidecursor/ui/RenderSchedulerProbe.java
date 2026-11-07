package com.github.yyyolo7a79.neovidecursor.ui;

/**
 * 探针用：暴露 {@link RenderScheduler} 的包内实现（A1）。
 *
 * <p>探针断言的是生产实现，不复刻等待逻辑与因数规则（CLAUDE.md 陷阱 3）。
 */
public final class RenderSchedulerProbe {
    private RenderSchedulerProbe() {
    }

    /** 精确等待到 {@code dueNanos}；与生产调度线程走同一个方法。 */
    public static void awaitUntil(long dueNanos) throws InterruptedException {
        RenderScheduler.awaitUntil(dueNanos);
    }

    /** 目标帧率 → 刷新率整数因数（纯函数，当前未接线）。 */
    public static int fpsAlignedToRefresh(int targetFps, int refreshHz) {
        return RenderScheduler.fpsAlignedToRefresh(targetFps, refreshHz);
    }
}
