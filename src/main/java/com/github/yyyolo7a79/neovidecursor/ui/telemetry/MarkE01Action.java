package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import org.jetbrains.annotations.NotNull;

/**
 * 「Neovide 光标：标记 E01 录屏事件」（C1.1 唯一新增的可见入口）。
 *
 * <p><b>它做什么</b>：只在当前测量窗口里写一条 {@code manual-e01} 事件
 * （时刻 + 最近一个 TARGET 的 trace / tick 序号），不修改编辑器内容、
 * 不读键名或文本。用户在录屏时每次操作后执行一次，事后就能用事件序号
 * 把视频时间对齐到 tick / 四角 / repaint / paint / painted。
 *
 * <p><b>为什么只在查找操作里</b>：与 C1 的 Start/Stop 相同，<b>不加
 * {@code add-to-group}</b>，Tools 菜单仍只有 3 项（{@code VFrameTelemetry} T-12 守）。
 */
public final class MarkE01Action extends AnAction {

    public MarkE01Action() {
        super("Neovide 光标：标记 E01 录屏事件",
                "在录屏中打一个时间标记，只记录时刻与最近一次 TARGET 关联；不读文本/键名", null);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        FrameTelemetry.markE01();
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
