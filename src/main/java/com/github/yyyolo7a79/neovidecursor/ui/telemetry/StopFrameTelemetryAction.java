package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import org.jetbrains.annotations.NotNull;

/**
 * 「Neovide 光标：停止帧测量」。
 *
 * <p>停止后由后台线程统计并写 9 份文件（Markdown 汇总 + frames.csv + 7 份 detail CSV），
 * 完成后弹一条通知显示关键数字与路径。
 * 没有在测量时动作被禁用。
 */
public final class StopFrameTelemetryAction extends AnAction {

    public StopFrameTelemetryAction() {
        super("Neovide 光标：停止帧测量",
                "结束当前测量、写汇总与原始数据，并显示关键数字", null);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        FrameTelemetry.stop("manual");
    }

    @Override
    public void update(@NotNull AnActionEvent event) {
        event.getPresentation().setEnabled(FrameTelemetry.isEnabled());
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.EDT;
    }
}
