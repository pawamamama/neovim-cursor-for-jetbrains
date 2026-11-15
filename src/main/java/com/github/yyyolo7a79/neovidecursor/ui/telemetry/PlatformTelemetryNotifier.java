package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import com.intellij.notification.NotificationGroup;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;

/**
 * 生产环境的通知实现（2026.1 平台 API 已用 {@code javap} 核实）。
 *
 * <p>通知组 {@link #GROUP_ID} 在 {@code plugin.xml} 里注册：
 * {@code <notificationGroup id="NeovideCursor.FrameTelemetry" displayType="BALLOON"/>}。
 * 没注册时平台会返回 null —— 这里 {@code LOG.warn} 而不是静默丢弃，
 * 因为「用户等一条完成通知却什么都没有」正是 C1 要避免的静默失败。
 */
public final class PlatformTelemetryNotifier implements TelemetryNotifier {

    public static final String GROUP_ID = "NeovideCursor.FrameTelemetry";

    private static final Logger LOG = Logger.getInstance(PlatformTelemetryNotifier.class);

    @Override
    public void info(String title, String content) {
        notify(title, content, NotificationType.INFORMATION);
    }

    @Override
    public void error(String title, String content) {
        notify(title, content, NotificationType.ERROR);
    }

    @Override
    public void warn(String message, Throwable t) {
        try {
            if (t == null) {
                LOG.warn(message);
            } else {
                LOG.warn(message, t);
            }
        } catch (Throwable ignored) {
            // 日志子系统不可用时不能反过来连累测量/收尾（同 RenderScheduler 的 catch 体）
        }
    }

    private void notify(String title, String content, NotificationType type) {
        Application app = ApplicationManager.getApplication();
        if (app != null && !app.isDispatchThread()) {
            // 统计在后台线程完成；通知统一转投 EDT，避免在非 EDT 上碰 UI。
            try {
                app.invokeLater(() -> notifyNow(title, content, type));
            } catch (Throwable t) {
                LOG.warn("neovide-cursor telemetry: 通知转投 EDT 失败 title=" + title, t);
            }
            return;
        }
        notifyNow(title, content, type);
    }

    private void notifyNow(String title, String content, NotificationType type) {
        try {
            NotificationGroup group = NotificationGroupManager.getInstance()
                    .getNotificationGroup(GROUP_ID);
            if (group == null) {
                LOG.warn("neovide-cursor telemetry: 通知组未注册 " + GROUP_ID
                        + "（plugin.xml 的 notificationGroup 缺失）");
                return;
            }
            group.createNotification(title, content, type).notify(null);
        } catch (Throwable t) {
            // 通知失败不能把测量结果变成异常；至少留一行证据
            LOG.warn("neovide-cursor telemetry: 发送通知失败 title=" + title, t);
        }
    }
}
