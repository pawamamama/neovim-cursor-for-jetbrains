package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

/**
 * 测量场景标签（用户开始测量时从弹窗里选一个）。
 *
 * <p>标签逐字对应 {@code docs/SCENARIOS.md} 的 S01–S08；{@link #FREE} 用于用户
 * 自己描述之外的操作。场景只是报告抬头里的标记，<b>不改变测量逻辑</b>：
 * 无论选哪个，窗口内每一帧都记。
 *
 * <p>不改设置面板、不持久化 —— 每次 IDE 启动都从「未测量」开始。
 */
public enum TelemetryScenario {

    S01("S01", "S01 单行连续输入 ASCII"),
    S02("S02", "S02 单行连续输入中文"),
    S03("S03", "S03 按住退格连续删除"),
    S04("S04", "S04 左右方向键跨行回绕"),
    S05("S05", "S05 中文长行上下跨行"),
    S06("S06", "S06 鼠标点击 + 首次输入"),
    S07("S07", "S07 切换窗口后回来"),
    S08("S08", "S08 多光标 / 滚动 / 隐藏编辑器"),
    FREE("FREE", "自由");

    /** 文件名里使用的短 id。 */
    public final String id;

    /** 弹窗与报告里展示的完整标签。 */
    public final String label;

    TelemetryScenario(String id, String label) {
        this.id = id;
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}
