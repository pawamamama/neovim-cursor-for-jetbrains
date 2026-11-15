package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.ui.popup.JBPopupFactory;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;

/**
 * 「Neovide 光标：开始帧测量」（用户已拍板：只放在「查找操作」里，不进 Tools 菜单）。
 *
 * <p>流程：Ctrl+Shift+A → 搜到本动作 → 选场景（S01–S08 或「自由」）→ 才开始。
 * 取消弹窗 = 不开始。已在测量中时动作被禁用（{@link #update}），
 * 即便通过其它入口触发，{@link FrameTelemetry#start} 也只会通知「已在测量中」。
 *
 * <p><b>为什么不加 {@code add-to-group}</b>：plugin.xml 的 Tools 菜单约定仍只有 3 项
 * （结构由门禁 {@code VFrameTelemetry} T-12 守）。
 */
public final class StartFrameTelemetryAction extends AnAction {

    public StartFrameTelemetryAction() {
        super("Neovide 光标：开始帧测量",
                "选择场景后记录插件内部 tick/paint 指标；默认关闭，不保存任何状态", null);
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent event) {
        List<TelemetryScenario> items = Arrays.asList(TelemetryScenario.values());
        JBPopupFactory.getInstance()
                .createPopupChooserBuilder(items)
                .setTitle("选择帧测量场景")
                .setItemChosenCallback(FrameTelemetry::start)
                .createPopup()
                .showInFocusCenter();
    }

    @Override
    public void update(@NotNull AnActionEvent event) {
        event.getPresentation().setEnabled(!FrameTelemetry.isEnabled());
    }

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.EDT;
    }
}
