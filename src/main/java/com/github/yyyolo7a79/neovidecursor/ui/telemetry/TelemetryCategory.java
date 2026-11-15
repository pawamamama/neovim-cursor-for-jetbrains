package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

/**
 * 一次 tick 所属的 animator 分类（C1 · 解决旧日志层 P1「不用的编辑器也被计入」）。
 *
 * <p><b>为什么必须分类</b>：插件给所有有项目的编辑器都挂了 animator，连控制台
 * （{@code EditorKind.CONSOLE}）也挂。旧日志把这些 animator 的 tick 混在一起统计，
 * 于是「隐藏标签页 / 控制台在空转」和「当前编辑器在掉帧」变成同一个数字。
 * C1 只让 {@link #TARGET} 进分布，其它三类单列汇总。
 *
 * <p><b>判据来源</b>：
 * <ul>
 *   <li>显示状态：{@code content.isShowing()}（{@code CaretAnimator} 已有调用点）；</li>
 *   <li>焦点：复用生产 {@code CaretAnimator.isEditorFocused()}（键盘焦点是否落在编辑器内容组件内）；</li>
 *   <li>静态光标：生产字段 {@code staticCaret}（控制台编辑器只补画静止光标）。</li>
 * </ul>
 *
 * <p><b>为什么做成纯函数</b>：分类必须能被离线探针验证（{@code VFrameTelemetry} T-4），
 * 不能把判断埋进 {@code CaretAnimator} 的私有方法里。生产与探针调用同一份实现。
 */
public enum TelemetryCategory {

    /** 当前持有键盘焦点、正在显示、且不是静态光标的编辑器 —— 唯一进分布的类别。 */
    TARGET,

    /** 显示中但没有键盘焦点（分屏的另一个编辑器、IDE 窗口失焦）。 */
    VISIBLE_UNFOCUSED,

    /** {@code !isShowing()}：后台标签页、尚未完成初始化的编辑器。 */
    HIDDEN,

    /** 静态光标编辑器（控制台）：只补画光标，不参与拖尾。 */
    STATIC,

    /** 非 TARGET 的 paint 在它第一次 tick 之前发生，类别未知。 */
    UNKNOWN;

    /**
     * 纯函数分类。
     *
     * <p>顺序有语义：先判隐藏，再判静态光标，最后判焦点。控制台在后台被隐藏时
     * 归 {@link #HIDDEN}（它连画都没画，不需要单独一条「静态」记录）。
     *
     * @param showing     编辑器内容组件是否正在显示
     * @param focused     键盘焦点是否在编辑器内容组件内
     * @param staticCaret 是否静态光标（控制台）
     */
    public static TelemetryCategory classify(boolean showing, boolean focused, boolean staticCaret) {
        if (!showing) {
            return HIDDEN;
        }
        if (staticCaret) {
            return STATIC;
        }
        if (!focused) {
            return VISIBLE_UNFOCUSED;
        }
        return TARGET;
    }
}
