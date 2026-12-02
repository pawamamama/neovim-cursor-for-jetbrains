package com.github.yyyolo7a79.neovidecursor.ui;

import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.ToggleAction;
import org.jetbrains.annotations.NotNull;

/**
 * 「常驻刷新」开关 —— 让调度器在编辑器<b>可见且未被门控</b>时保持当前目标档的
 * 调度频率，不再因空闲而降频。
 *
 * <p><b>它解决的是"冷启动"</b>：默认策略下光标停止后调度间隔会从 8ms 涨到
 * 120ms（失焦时 600ms）。于是停手后第一次操作，从按键到画出第一帧之间
 * 最长要等一个空闲周期 —— 这就是「看代码时删个空行会卡一下」的时序根源。
 * 开启后按<b>当前目标帧率</b>给出调度目标（默认 125fps ≈ 8ms；
 * 144 / 240 档分别约 6.94ms / 4.17ms，见 {@code CaretAnimator.computeNextDelayNs}），
 * 缩短这个等待。
 *
 * <p><b>边界</b>：这只是<b>调度目标</b>，不保证恒定投递、零延迟、永不停止或
 * 屏幕呈现频率。不可见编辑器仍由 {@code CaretAnimator.hiddenTierDelayNs} 降到
 * 空闲档；投递也可能因 {@code framePending} 或 EDT 繁忙被丢弃 / 延后。
 *
 * <p><b>代价</b>：按当前目标帧率向 EDT 持续投递任务（默认 125fps ≈ 125 次/秒；
 * 240 档约 240 次/秒）。EDT 是单线程，编辑器繁忙时会和编辑器抢时间；
 * 标签页很多或机器较慢时可能反而更卡。详见 {@code NeovideConfig#alwaysHighFps}。
 */
public class ToggleAlwaysHighFpsAction extends ToggleAction {

    @Override
    public boolean isSelected(@NotNull AnActionEvent e) {
        return NeovideCaretManager.isAlwaysHighFps();
    }

    @Override
    public void setSelected(@NotNull AnActionEvent e, boolean state) {
        NeovideCaretManager.setAlwaysHighFps(state);
    }
}
