package com.github.yyyolo7a79.neovidecursor.ui.settings;

import com.github.yyyolo7a79.neovidecursor.settings.CursorPresets;
import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.github.yyyolo7a79.neovidecursor.settings.CustomPresets;
import com.github.yyyolo7a79.neovidecursor.ui.CursorPresetApplier;
import com.github.yyyolo7a79.neovidecursor.ui.NeovideCaretManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.observable.properties.GraphProperty;
import com.intellij.openapi.observable.properties.PropertyGraph;
import com.intellij.openapi.options.BoundConfigurable;
import com.intellij.openapi.options.SearchableConfigurable;
import com.intellij.openapi.ui.DialogPanel;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.ColorPanel;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBTextField;
import com.intellij.ui.dsl.builder.BottomGap;
import com.intellij.ui.dsl.builder.BuilderKt;
import com.intellij.ui.dsl.builder.ButtonKt;
import com.intellij.ui.dsl.builder.Cell;
import com.intellij.ui.dsl.builder.ComboBoxKt;
import com.intellij.ui.dsl.builder.HyperlinkEventAction;
import com.intellij.ui.dsl.builder.MutableProperty;
import com.intellij.ui.dsl.builder.Panel;
import com.intellij.ui.dsl.builder.RightGap;
import com.intellij.ui.dsl.builder.Row;
import com.intellij.ui.dsl.builder.RowLayout;
import com.intellij.ui.dsl.builder.SliderKt;
import com.intellij.ui.dsl.gridLayout.VerticalAlign;
import com.intellij.ui.dsl.builder.TextFieldKt;
import com.intellij.ui.dsl.builder.TopGap;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import kotlin.ranges.IntRange;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JSlider;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Color;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;

/**
 * Neovide 拖尾光标的设置面板（0.9.5：预设 + 吸附滑块 + 布局重排）。
 *
 * <p><b>为什么继承 {@link BoundConfigurable} 而不是裸实现 {@code SearchableConfigurable}：
 * </b>父类已经实现了 {@code createComponent / isModified / reset / apply / disposeUIResources}，
 * 子类只需要给出 {@link #createPanel()}。手写那几个方法等于把"什么时候把控件值刷回模型"
 * 的时序自己重新发明一遍，而 {@code DialogPanel} 已经做对了。
 *
 * <p><b>仍然是「OK 生效」，不做实时预览。</b>拖动滑块时右侧数值会跟着变——那只是<b>改一个
 * JLabel 的文字 + 写预览副本 {@link #pending}</b>，不碰 {@code CONFIG}、不调
 * {@code applyConfig()}、不落盘，与"实时预览"是两件事。
 *
 * <p><b>数据流</b>（{@code SETTINGS-UI-CONTRACT.md} §3.3 / §3.4）：
 * <pre>
 *   reset()   service.getState() --深拷贝--&gt; pending + baseline --DialogPanel--&gt; 控件
 *   apply()   控件 --DialogPanel--&gt; pending --逐字段(pending!=baseline)--&gt; service.getState()
 *                                              --&gt; persistQuietly()
 *                                              --&gt; NeovideCaretManager.applyConfig()
 *                                              --&gt; baseline 前移
 * </pre>
 *
 * <p><b>缺陷 1 是三层缺陷，不是一个 bug</b>（契约 §1.1 的 L1/L2/L3），三条修法缺一不可：
 * <ol>
 *   <li><b>修法 1</b>：显式 {@code slider.addChangeListener} —— 写 {@code pending} + 刷标签；</li>
 *   <li><b>修法 2</b>：{@link #isModified()} 必须自己比 {@code pending vs state} ——
 *       否则补了 ChangeListener 之后 {@code super.isModified()} 恒 false（B-1：应用按钮变灰、
 *       改动静默丢失）；</li>
 *   <li><b>修法 3</b>：滑块的 getter 必须返回 <b>吸附后的</b> pending（{@link #snapToTick}）——
 *       否则"精确值 vs 刻度值"不一致时 {@code isModified()} 永真（B-2：OK 按钮永远亮着）。</li>
 * </ol>
 * 修法 2 与修法 3 是<b>对向陷阱</b>：只修一个就会踩另一个。
 */
public final class NeovideCursorConfigurable extends BoundConfigurable
        implements SearchableConfigurable, ProbeFacade {

    /**
     * 配置页 id。
     *
     * <p>必须是插件 id 前缀（官方原话 "The FQN should be based on the plugin id"）。
     * 0.9.7 起用 fork 的独立 id —— 与 {@code plugin.xml} 的 {@code applicationConfigurable}
     * 的 {@code id} 必须一致。
     */
    public static final String ID = "com.pawamamama.neovidecursor.settings";

    /** 页面名称。**同时**写在 plugin.xml 的 displayName 里（平台取名字时不必实例化本类）。 */
    public static final String DISPLAY_NAME = "Neovide Cursor";

    private static final Logger LOG = Logger.getInstance(NeovideCursorConfigurable.class);

    /**
     * 落盘失败时的标题与正文（P-C-1）。
     *
     * <p><b>措辞的红线</b>：不能写「已保存」。产生侧
     * {@code NeovideCursorSettings.persistQuietly()} 的注释已经写明：
     * 只有 {@code CONFIRMED} 才勉强算「平台没抛异常」，而 {@code FAILED} 是<b>明确的</b>
     * 「没写成」。所以这里写「已应用」（内存里生效了）+「未能写入磁盘」+「重启后会恢复」，
     * 让用户知道「现在能用，但别指望它活过重启」。
     */
    private static final String PERSIST_FAILED_TITLE =
            NeovideCursorBundle.message("settings.dialog.persistFailed.title");

    private static final String PERSIST_FAILED_MESSAGE =
            NeovideCursorBundle.message("settings.dialog.persistFailed.message");

    /** 【P-M-1】apply() 中途抛出的标题。与落盘失败（P-C-1）是两种不同的失败，文案分开。 */
    private static final String APPLY_FAILED_TITLE =
            NeovideCursorBundle.message("settings.dialog.applyFailed.title");

    private static final String APPLY_FAILED_MESSAGE =
            NeovideCursorBundle.message("settings.dialog.applyFailed.message");

    /** 【P-M-1】回滚后补写磁盘未确认时的文案 —— 不能再说「已回滚到应用前」而不提磁盘。 */
    private static final String APPLY_FAILED_MESSAGE_DISK =
            NeovideCursorBundle.message("settings.dialog.applyFailedDisk.message");

    /** 预设快照损坏时的标题（P-H-3）。 */
    private static final String PRESET_BROKEN_TITLE =
            NeovideCursorBundle.message("settings.dialog.presetBroken.title");

    /**
     * 预设快照里有越界数值、已被夹回合法区间时的标题（P-M-5）。
     *
     * <p>与 {@link #PRESET_BROKEN_TITLE} 分开：那一条是「这份预设不能用，什么都没改」，
     * 这一条是「用上了，但有几个值替你收回了合法范围」—— 两种结论不能共用一个标题。
     */
    private static final String PRESET_CLAMPED_TITLE =
            NeovideCursorBundle.message("settings.dialog.presetClamped.title");

    // ==================== 警告文案（契约 §2.2 / §7.3 / §9.4，逐字，不得改动）====================

    private static final String W_ALWAYS_HIGH_FPS =
            NeovideCursorBundle.message("settings.comment.alwaysHighFps");

    private static final String W_HIDE_NATIVE =
            NeovideCursorBundle.message("settings.comment.hideNative");

    private static final String W_COUPLING =
            NeovideCursorBundle.message("settings.comment.coupling");

    /**
     * 目标帧率的说明。
     *
     * <p><b>2026-11-16 更正</b>：本文原写「为什么只有 125 / 144 两档」，引用 0.9.76 时代的实测
     * （{@code docs/PERFORMANCE-FPS.md}：165 → 129.9fps、240 → 91.7fps，「达不到」）。
     * 那组数字是在旧调度实现下测的；0.9.141 起动画帧走精确等待（{@code RenderScheduler.awaitUntil}），
     * 前提已经变了，0.9.164 起提供 240 档；它的实机表现以
     * {@code docs/sessions/2026-11-16-fps-240-tier/REPORT.md} 的对照为准，
     * 未测之前不在这里写成结论。这里也不再引用旧数字、不替用户判定「做不到」。
     */
    private static final String W_TARGET_FPS =
            NeovideCursorBundle.message("settings.comment.targetFps");

    /**
     * 「斜度」的说明。
     *
     * <p>实测各档位（2×32 光标，单行右移一字符，tools/bench/BenchSlopeRange）：
     * <pre>
     *   0%   → 斜度 0.00px  0.0°  纯矩形（四角等速）
     *   25%  → 斜度 0.58px  1.0°  轻微
     *   50%  → 斜度 1.35px  2.4°  明显
     *   75%  → 斜度 3.03px  5.4°  很斜
     *   100% → 斜度 8.87px 15.5°  极端
     *   跟随 → 由「拉伸强度」决定（默认 k=4.5 时 4.06px / 7.2°）
     * </pre>
     */
    private static final String W_SLOPE =
            NeovideCursorBundle.message("settings.comment.slope");

    /**
     * 目标帧率：值 → 下拉文案，<b>一张表就是唯一真相源</b>（顺序 = 面板显示顺序）。
     *
     * <p><b>为什么不是两张平行表</b>：审查 M2。第一版写成 {@code FPS_ITEMS}（文案）
     * 与 {@code FPS_VALUES}（值）两张 list，只靠注释「顺序必须逐项相同」维持一致 ——
     * 加第 4 档时只改其中一张，值就会静默指向错误的文案。现在值即键、文案即值，
     * 没有第二份需要同步的顺序；下拉项也从同一张表派生。
     */
    private static final Map<Integer, String> FPS_ITEMS_BY_VALUE = buildFpsItemsByValue();

    private static Map<Integer, String> buildFpsItemsByValue() {
        Map<Integer, String> items = new LinkedHashMap<>();
        items.put(NeovideCursorSettings.TARGET_FPS_125,
                NeovideCursorBundle.message("settings.item.fps125"));
        items.put(NeovideCursorSettings.TARGET_FPS_144,
                NeovideCursorBundle.message("settings.item.fps144"));
        items.put(NeovideCursorSettings.TARGET_FPS_240,
                NeovideCursorBundle.message("settings.item.fps240"));
        return items;
    }

    /** 下拉项（row.comboBox 要求 Collection）—— 从 {@link #FPS_ITEMS_BY_VALUE} 派生。 */
    private static final java.util.List<String> FPS_ITEMS =
            new ArrayList<>(FPS_ITEMS_BY_VALUE.values());

    /**
     * 值 → 下拉文案。非法值先经 {@link NeovideCursorSettings#normalizeTargetFps} 收敛到 125。
     *
     * <p>兜底：normalize 只可能返回表里的三个值；万一表被改坏，记 warn 并退回第一项
     * （= 125 的文案），而不是抛异常把整页设置打不开。
     */
    private static String fpsItemFor(int fps) {
        int normalized = NeovideCursorSettings.normalizeTargetFps(fps);
        String label = FPS_ITEMS_BY_VALUE.get(normalized);
        if (label != null) {
            return label;
        }
        LOG.warn("neovide-cursor: 目标帧率表缺少档位 " + normalized + "，下拉回退到第一项");
        return FPS_ITEMS_BY_VALUE.values().iterator().next();
    }

    /**
     * 下拉文案 → 值。未知文案回落到 125（与白名单的回落规则一致），
     * 保证写进 {@code pending} 的永远是合法档位。
     */
    private static int fpsValueOf(String item) {
        for (Map.Entry<Integer, String> e : FPS_ITEMS_BY_VALUE.entrySet()) {
            if (e.getValue().equals(item)) {
                // 再过一次白名单函数：读、写两条路径都经过同一个判定入口（F1）。
                return NeovideCursorSettings.normalizeTargetFps(e.getKey());
            }
        }
        return NeovideCursorSettings.TARGET_FPS_125;
    }

    private static final String W_GLOW_LAYERS =
            NeovideCursorBundle.message("settings.comment.glowLayers");

    /**
     * 辉光锐度/外扩的说明（0.9.6 / M6：显示层从「外扩幅度」改成「锐度」，内部值不变）。
     *
     * <p>原文案「0.6 是原版 JS 的夸张光雾（约 40px）」保留其事实，但主语换成锐度 ——
     * 否则用户看到一个叫「锐度」的滑块配一段讲 0.6 的文案，会以为滑块坏了。
     */
    // 【2026-10-29 补】用户报「预览里辉光很大，和编辑器里不一样」。
    // 查证结论：半径公式两边同一个（shadowBlurFactor × 光标较长边），
    // 真正的差别是**窗口尺寸**——预览窗只有 110px 高，20px 的光晕占去近两成；
    // 编辑器窗口近千像素，同一半径只占个位数百分比。不是 bug，但要说明。
    private static final String W_SHADOW_BLUR =
            NeovideCursorBundle.message("settings.comment.shadowBlur");

    /**
     * 拉伸强度的说明。
     *
     * <p><b>0.9.72 补两点用户实际踩到的事实</b>：
     * <ol>
     *   <li>它<b>只作用于单行</b>：跨行分支（{@code TrailCorner.jump} 的 else 分支）
     *       完全不读 {@code trailFactors}，所以调它换行时毫无反应。原文只说了
     *       「跨行缎带由拖尾密度控制」，没点明「调本项对跨行无效」。</li>
     *   <li>它会被「输入平滑」抵消：实测 k 从 4.5 拉到 8.0，最短角只从 0.38 变到 0.26，
     *       而 {@code round2} 取整 + 平滑把梯度朝 1.0 压，净效果很小。
     *       用户「拉满了怎么没变化」的疑问就来自这里。</li>
     * </ol>
     */
    private static final String W_STRETCH =
            NeovideCursorBundle.message("settings.comment.stretch");

    private static final String W_FADE_OFF =
            NeovideCursorBundle.message("settings.comment.fadeOff");

    /** 契约 §9.4：跨行动画时长的 comment，逐字。 */
    private static final String W_ANIM_LEN =
            NeovideCursorBundle.message("settings.comment.animLen");

    /**
     * 契约 §9.4：短动画时长的 comment。<b>两边界版本</b>（t7 / R-06 定稿）。
     *
     * <p><b>为什么不再是「下限 0.05s 是硬边界」</b>：那句话把
     * 当时的 {@code MAX_DT = 0.05s} 直接当成了滑块下限（2026-11-10 起 MAX_DT 已改为
     * 真上游值 1/30 ≈ 33.3ms），但滑块量程是 <b>0.02–0.25</b>
     * （契约 §7.1，captain 已裁决保持），文案与量程互相矛盾。
     *
     * <p>真实机制是：<b>前缘（rank3）</b>的有效时长 = 本值 × {@code trailFactors[3]=0.22}，
     * 而 {@code DampedSpring.update()} 首句是
     * {@code if (animationLength <= dt) 归零} —— 所以短路发生在<b>前缘</b>而不是整体，
     * 且阈值是 {@code 0.0333 / 0.22 ≈ 0.151s}（卡顿帧，dt 取现行 {@code MAX_DT}=1/30）
     * 与 {@code 0.008 / 0.22 ≈ 0.036s}（日常帧），不是 0.05s。
     *
     * <p>文案由 verifier §10.0 实测 + reviewer 独立复算确认（0.03 起步步归零、0.04 起能跑）。
     */
    /**
     * <b>分行渲染的写法（t9 / t8-R11）</b>：DSL 的 comment 走 {@code DslLabel}（继承
     * {@code JEditorPane}，按 HTML 渲染），串里的字面 {@code \n} <b>不会</b>变成换行
     * —— HTML 会把连续空白折叠成一个空格。必须显式写 {@code <br/>}。
     *
     * <p>为什么不拆成多条 {@code rowComment}：那会在语义上变成「多条独立提示」，
     * 而这 6 行是<b>同一条</b>提示的连续说明（前半句 + 三种取值区间 + 实测注记），
     * 拆开会让回退/检索时难以判断它们属于同一个字段；用 {@code <br/>} 保持「一个 comment」语义。
     */
    private static final String BR = "<br/>";

    private static final String W_SHORT_LEN =
            NeovideCursorBundle.message("settings.comment.shortLen");

    /** 契约 §7.3 第三行：动画时序组底部，恒显示，逐字。 */
    private static final String W_ANIM_COUPLING =
            NeovideCursorBundle.message("settings.comment.animCoupling");

    /**
     * 「拖尾密度」（trailSize）的说明 —— 0.9.72 新增。
     *
     * <p><b>为什么必须解释</b>：这个参数的效果极强但完全没有文案。
     * 它在跨行分支里决定 {@code leading = animationLength × (1 - trailSize)}：
     * <pre>
     *   trailSize = 1.0 → 公式算出 0 → 前缘两角【几乎瞬时吸附】，只有后缘拖出缎带
     *   trailSize = 0.5 → leading = 半个 animationLength → 前缘也开始拖
     *   trailSize = 0.0 → leading = 满 animationLength → 前后缘等速，缎带消失
     * </pre>
     * 用户把滑块推到 1.0 会看到「前缘几乎贴死、后缘拉很长」这种不规则四边形 ——
     * 那正是缎带效果的核心，但没有文案的话会被当成 bug（「怎么一边是硬的」）。
     *
     * <p><b>2026-11-03 起没有下限（Step C 已撤回）</b>：公式算出 0 时就是 0，
     * {@code DampedSpring.update()} 首句使其第一帧到位 —— 这正是缎带形状的来源。
     * 0.9.90~0.9.130 曾加过 {@code 短动画时长 × 0.5} 的下限，本意是压「同行连打被误判成
     * 跨行」的抖动，但它同时拖慢了真跨行，已撤回。误判本身仍是 0.9.131 的已知行为；
     * Step B 曾尝试拆分判据，因收益不可感知、副作用可见，已于 2026-11-04 撤回。
     * 见 {@code TrailCorner.jump()}。
     */
    private static final String W_TRAIL_SIZE =
            NeovideCursorBundle.message("settings.comment.trailSize");

    /** 「跨行动画时长」补充说明：它同时是 trailSize 的基准。 */
    private static final String W_ANIM_LEN_EXTRA =
            NeovideCursorBundle.message("settings.comment.animLenExtra");

    /**
     * 动画时序：「输入平滑」的说明。
     *
     * <p><b>当前（@verified 2026-12-02）</b>：平滑<b>不随预设变化</b>
     * （0.9.73 用户澄清「平滑一直不参与预设」，{@code applyAnimPresetFields} 不写它）。
     * 文案必须保留它与「拉伸强度」<b>互相抵消</b>这个关键事实。
     *
     * <p><b>历史 · 0.9.72</b>：当时曾把「全局设置，不随预设变化」判为错误陈述，
     * 理由是 0.9.67 把平滑加进了预设（三个预设各带 smooth 值）。该判断已被 0.9.73
     * 覆盖 —— 不要按 0.9.72 的口径改文案。
     */
    private static final String W_TYPING_SMOOTH =
            NeovideCursorBundle.message("settings.comment.typingSmooth");

    /** 高级（诊断）区：性能诊断开关的说明。该项不持久化。 */
    private static final String W_PAINT_DIAG =
            NeovideCursorBundle.message("settings.comment.paintDiag");

    // ==================== 下拉项文案（契约 §2.4：不得只显示枚举名）====================

    private static final String MODE_SPRING_TEXT =
            NeovideCursorBundle.message("settings.item.modeSpring");
    private static final String MODE_AFTERIMAGE_TEXT =
            NeovideCursorBundle.message("settings.item.modeAfterimage");
    private static final List<String> MODE_ITEMS = Arrays.asList(MODE_SPRING_TEXT, MODE_AFTERIMAGE_TEXT);

    private static final int COMMENT = -1;

    private static final HyperlinkEventAction NO_LINK = HyperlinkEventAction.HTML_HYPERLINK_INSTANCE;

    /** 「恢复为默认值」按钮的文案键（带 {0} 占位符）。 */
    private static final String RESTORE_KEY = "settings.button.restoreDefault";

    // ==================== 2026-10-28：「是否随预设」的统一提示 ====================
    //
    // 用户原话：「检查设置讲解措辞是否明晰，一定要在开头写，是什么设置，不随预设改变这样的，
    //          但是我觉得提醒不够明显」。
    //
    // 做法：预设区顶部一段总说明 + 两个可复用的标签常量。
    // **只给「不随预设」的项加标签**，随预设的默认不标（用户要求：随预设不用写）。
    //
    // 说明文本走 DslLabel（JEditorPane，按 HTML 渲染），所以能用 <b> 与 <font color>；
    // 换行必须写 <br/>（字面 \n 会被折叠成空格）。
    //
    // 颜色：用户 2026-10-28 确认「蓝色和橙色很好看」，保留。
    // （中途我曾误以为「蓝色不对」= 不要彩色，去掉了两个标签的颜色，被用户纠正。）
    // 选蓝灰/土黄而不是红绿：红绿在深色主题下容易与警告色混淆。
    /** 全局设置标签（设备开关 + 输入平滑）。 */
    private static final String TAG_GLOBAL =
            NeovideCursorBundle.message("settings.tag.global") + " ";
    /** 颜色预设域标签（拖尾色 / 辉光色 / 光标渐变）。 */
    private static final String TAG_COLOR =
            NeovideCursorBundle.message("settings.tag.color") + " ";

    /** 预设区顶部的总说明。 */
    private static final String PRESET_SCOPE_HINT =
            NeovideCursorBundle.message("settings.comment.presetScopeHint");

    // 【2026-10-28 删除「自定义（未保存）」占位项】
    //
    // 它 0.9.9 引入时的顾虑是「ComboBox 不接受 -1」，但 0.9.38 已实测证明
    // setSelectedIndex(-1) 会渲染成空白（比一个点不动的假项诚实）。
    // 当时只改了选中逻辑，**没删掉加项的代码** —— 于是下拉里常年挂着一个
    // 永远选不中、点它也不写任何字段的项。
    //
    // 删除后：当前值不匹配任何预设时下拉显示空白；键入中间值时的临时显示也改成空白
    // （见 refreshPresetDisplayForInput），不再借用这个假项的下标。

    // ==================== 滑块的刻度表（契约 §6.2，逐值冻结）====================

    /**
     * 一个滑块的完整建模。<b>滑块刻度值</b>是唯一的中间表示：
     * <ul>
     *   <li>滑块只在刻度上（{@code setSnapToTicks(true)}）；</li>
     *   <li>输入框任意值；</li>
     *   <li>{@code pending} 存<b>精确值</b>（由 {@link #write} 换算）。</li>
     * </ul>
     * 步长不能随便定（契约 §0.2 的 R-2）：淡出时长必须是 25（默认 0.075 = 刻度 75），
     * 百分比类必须是 5（默认 0.55 / 预设 0.45、0.40、0.30 都落在 5 的网格上）。
     * 定错一档，<b>设置页一打开默认值就漂移</b>，直接违反硬纪律 1。
     */
    /** 滑块规格。包私有以便 {@link SettingsSearchIndex} 按字段 key 定位标签。 */
    static final class SliderSpec {
        final String key;
        final int min;
        final int max;
        final int step;
        final String unitSuffix;
        /** 从 pending 读<b>刻度整数</b>。 */
        final java.util.function.ToIntFunction<NeovideCursorSettings.State> readTick;
        /** 把刻度整数写回 pending。 */
        final java.util.function.BiConsumer<NeovideCursorSettings.State, Integer> writeTick;
        /** 右侧数值标签的格式（可含多段信息，如拉伸强度）。 */
        final java.util.function.BiFunction<NeovideCursorConfigurable, Integer, String> valueText;
        /** 刻度轴上的文字（必须短，否则又挤成一团）。 */
        final IntFunction<String> tickText;

        SliderSpec(String key, int min, int max, int step, String unitSuffix,
                   java.util.function.ToIntFunction<NeovideCursorSettings.State> readTick,
                   java.util.function.BiConsumer<NeovideCursorSettings.State, Integer> writeTick,
                   java.util.function.BiFunction<NeovideCursorConfigurable, Integer, String> valueText,
                   IntFunction<String> tickText) {
            this.key = key;
            this.min = min;
            this.max = max;
            this.step = step;
            this.unitSuffix = unitSuffix;
            this.readTick = readTick;
            this.writeTick = writeTick;
            this.valueText = valueText;
            this.tickText = tickText;
        }
    }

    private static final int DELAY_STEP = 50;

    private static final int FADE_STEP = 25;

    private static final int PCT_STEP = 5;

    private static final int LAYERS_STEP = 1;

    private static final int STRETCH_STEP = 5;

    private static final int ANIM_STEP = 1;

    private static final int SHORT_STEP = 1;

    /**
     * 刻度表。<b>数组顺序不再承担任何契约</b> —— 取值一律走 {@link #specOf(String)}，
     * 按 key 查。往中间插入新项不会影响任何已有调用点。
     *
     * <p><b>历史</b>：原来注释写着「顺序 = 面板从上到下的顺序（探针按此下标取滑块）」，
     * 而生产代码用 {@code SPECS[11]} 这种硬编码下标取值。两者叠加的结果是：
     * 插入一项 → 后面全部偏移 → 编译期无提示 → 症状是「拖 A 滑块 B 参数变了」。
     * 0.9.65 改成按 key 查。
     *
     * <p><b>面板视觉顺序</b>由 {@code build*Group} 里各 {@code addSlider(...)} 的
     * 调用顺序决定，与本数组顺序无关。
     *
     * <p><b>端点不在这里写（2026-10-31 校验下沉）</b>：每条刻度的 {@code [min,max]}
     * 由 {@link SettingsField} 该字段自己的区间<b>导出</b>（见 {@link #spec}），
     * 本类不再保留任何端点字面量。理由：量程是数据契约，唯一来源必须是字段表；
     * 面板里再抄一份，就是「同一语义存在于两处」——下沉前的 13 个字段 × 2 个端点
     * 共 26 个数字，正是「改了字段忘了改滑块」这类缺陷的温床。
     */
    private static final SliderSpec[] SPECS = buildSpecs();

    /**
     * 由字段表的区间导出一条滑块规格。
     *
     * <p>做法：把字段区间的两个端点原始值分别写进一个临时 {@code State}，
     * 再用该字段自己的 {@code readTick} 换算成刻度。两个端点<b>取小/取大排序</b> ——
     * 有的刻度是反的（{@code shadowBlurFactor}：锐度 0 = 外扩 0.60、锐度 100 = 外扩 0.05），
     * 排序后 {@code JSlider} 的 min/max 才是合法的。
     */
    private static SliderSpec spec(String key, int step, String unitSuffix,
                                   java.util.function.ToIntFunction<NeovideCursorSettings.State> readTick,
                                   java.util.function.BiConsumer<NeovideCursorSettings.State, Integer> writeTick,
                                   java.util.function.BiFunction<NeovideCursorConfigurable, Integer, String> valueText,
                                   IntFunction<String> tickText) {
        SettingsField f = SettingsField.byKey(key);
        if (f == null || !f.hasRange()) {
            // 宁可类加载时立刻炸，也不要静默生成一个没有量程的滑块 ——
            // 那会让越界值绕过唯一一层校验（与 loadState 的区间不再是同一份）。
            throw new IllegalStateException(
                    "SPECS 的字段 " + key + " 在字段表里没有区间：量程只有一份，端点必须由它导出");
        }
        int t1 = readTick.applyAsInt(stateWith(f, f.min));
        int t2 = readTick.applyAsInt(stateWith(f, f.max));
        return new SliderSpec(key, Math.min(t1, t2), Math.max(t1, t2), step, unitSuffix,
                readTick, writeTick, valueText, tickText);
    }

    /** 造一个只有这个字段被写成 {@code raw} 的临时 State（{@link #spec} 求端点用）。 */
    private static NeovideCursorSettings.State stateWith(SettingsField f, double raw) {
        NeovideCursorSettings.State probe = new NeovideCursorSettings.State();
        f.writeRaw(probe, raw);
        return probe;
    }

    private static SliderSpec[] buildSpecs() {
        java.util.List<SliderSpec> out = new java.util.ArrayList<>();

        // 1. 淡出前保持时长：刻度 = 毫秒
        out.add(spec("cursorDisappearDelay", DELAY_STEP, " ms",
                s -> s.cursorDisappearDelay,
                (s, v) -> s.cursorDisappearDelay = v,
                (c, v) -> v + " ms",
                v -> String.valueOf(v)));

        // 2. 淡出时长：刻度 / 1000f = 秒
        out.add(spec("cursorFadeOutDuration", FADE_STEP, " ms",
                s -> Math.round(s.cursorFadeOutDuration * 1000f),
                (s, v) -> s.cursorFadeOutDuration = v / 1000f,
                (c, v) -> v + " ms",
                v -> String.valueOf(v)));

        // 3. 拖尾不透明度：刻度 / 100f
        out.add(spec("tailOpacity", PCT_STEP, "",
                s -> Math.round(s.tailOpacity * 100f),
                (s, v) -> s.tailOpacity = v / 100f,
                (c, v) -> fmt2(v / 100f),
                v -> fmt2(v / 100f)));

        // 4. 辉光峰值不透明度：刻度 / 100f
        out.add(spec("glowOpacity", PCT_STEP, "",
                s -> Math.round(s.glowOpacity * 100f),
                (s, v) -> s.glowOpacity = v / 100f,
                (c, v) -> fmt2(v / 100f),
                v -> fmt2(v / 100f)));

        // 5. 辉光层数：刻度 = 层数
        out.add(spec("glowLayers", LAYERS_STEP,
                NeovideCursorBundle.message("settings.unit.layersSuffix"),
                s -> s.glowLayers,
                (s, v) -> s.glowLayers = v,
                (c, v) -> NeovideCursorBundle.message("settings.unit.layers",
                        String.valueOf(v)),
                v -> String.valueOf(v)));

        // 6. 辉光锐度（0.9.6 / M6）：刻度 **0..100 = 锐度**，存储仍是 shadowBlurFactor（外扩 0.05..0.60）。
        //    0 ⇒ 外扩 0.60（最柔）、100 ⇒ 外扩 0.05（最锐）—— 向右拖 = 更锐，方向符合直觉。
        //    端点由字段区间 (0.05, 0.60) 反向换算得到，排序后仍是 {0, 100}。
        out.add(spec("shadowBlurFactor", 1, "",
                s -> sharpnessOf(s.shadowBlurFactor),
                (s, v) -> s.shadowBlurFactor = blurOfSharpness(v),
                (c, v) -> NeovideCursorBundle.message("settings.unit.sharpness",
                        v, fmt2(blurOfSharpness(v))),
                v -> v == 0 ? NeovideCursorBundle.message("settings.tick.soft")
                        : (v == 100 ? NeovideCursorBundle.message("settings.tick.sharp")
                        : String.valueOf(v))));

        // 7. 拖尾密度：刻度 / 100f
        out.add(spec("trailSize", PCT_STEP, "",
                s -> Math.round(s.trailSize * 100f),
                (s, v) -> s.trailSize = v / 100f,
                (c, v) -> fmt2(v / 100f),
                v -> fmt2(v / 100f)));

        // 8. 拖尾拉伸强度：刻度 / 10f = 倍率（标签要显示派生时长，故用实例方法）
        out.add(spec("stretchRatioK", STRETCH_STEP, "",
                s -> Math.round(s.stretchRatioK * 10f),
                (s, v) -> s.stretchRatioK = v / 10f,
                (c, v) -> c.stretchText(v / 10f),
                v -> String.format(Locale.ROOT, "%.1f×", v / 10f)));

        // 8b. 斜度（0.9.79 拆自 stretchRatioK 的第二个职责）：0 = 四角等速（纯矩形），
        // 100 = 极端梯度。区间端点在字段表里。
        out.add(spec("slopeTicks", 5, "",
                s -> s.slopeTicks,
                (s, v) -> s.slopeTicks = v,
                (c, v) -> v + "%",
                v -> v + "%"));

        // 9. 跨行动画时长：刻度 / 100f = 秒（0.9.5 新增可调，契约 §7.1）
        out.add(spec("animationLength", ANIM_STEP, " s",
                s -> Math.round(s.animationLength * 100f),
                (s, v) -> s.animationLength = v / 100f,
                (c, v) -> fmt2(v / 100f) + " s",
                v -> fmt2(v / 100f)));

        // 10. 短动画时长：刻度 / 100f = 秒（0.9.5 新增可调，契约 §7.1）
        out.add(spec("shortAnimationLength", SHORT_STEP, " s",
                s -> Math.round(s.shortAnimationLength * 100f),
                (s, v) -> s.shortAnimationLength = v / 100f,
                (c, v) -> fmt2(v / 100f) + " s",
                v -> fmt2(v / 100f)));

        // 11. 输入平滑：刻度 = 百分比（0.9.6 / M4 新增）。它只压平短跳的四角梯度，
        // 不改任何总时长 —— 派生公式见 NeovideCursorSettings#deriveTrailFactors(float, float)。
        out.add(spec("typingSmoothness", PCT_STEP, " %",
                s -> Math.round(s.typingSmoothness * 100f),
                (s, v) -> s.typingSmoothness = v / 100f,
                (c, v) -> v + " %",
                v -> v + "%"));

        // ---- 12. 光标宽度 ----
        out.add(spec("cursorWidthPx", 1, " px",
                s -> s.cursorWidthPx,
                (s, v) -> s.cursorWidthPx = v,
                (c, v) -> v + " px",
                v -> String.valueOf(v)));

        // ---- 13. 光标高度 ----
        out.add(spec("cursorHeightRatio", 10, " %",
                s -> Math.round(s.cursorHeightRatio * 100f),
                (s, v) -> s.cursorHeightRatio = v / 100f,
                (c, v) -> v + " %",
                v -> v + "%"));

        return out.toArray(new SliderSpec[0]);
    }

    // ==================== 预览副本 + 基线 + 抑制标志 ====================

    /** 编辑会话：唯一能改变 {@code pending} / {@code baseline} 指向的地方（Phase 1）。 */
    private final EditSession session = new EditSession();

    /**
     * 面板正在编辑的副本（{@link EditSession} 的只读镜像）。
     *
     * <p><b>绝不在 {@code apply()} 之前写进 service</b>——那是「OK 生效」的语义边界。
     * <b>不允许在本类里给它赋值</b>：唯一赋值点是 {@link #syncSessionViews()}，
     * 而它只由 {@link EditSession} 的操作触发（RF-4 判据）。
     */
    private NeovideCursorSettings.State pending;

    /**
     * 面板打开那一刻的 state 快照（契约 §3.3 / §3.4）。<b>只作比较基准，不是真相源。</b>
     *
     * <p>缺陷 3 的修法：{@code apply()} 逐字段比较 {@code pending} 与 {@code baseline}，
     * 只有<b>用户真改过</b>的字段才写进 {@code state}。于是「面板打开期间 Tools 改了 X」时，
     * 因为 {@code pending.X == baseline.X}，X 不会被面板覆盖；而用户拖过的 Y
     * （{@code pending.Y != baseline.Y}）以用户为准 —— 两个方向都不丢。
     *
     * <p><b>时效</b>：{@code createPanel()} / {@code reset()} 时与 pending 同时拍快照，
     * {@code apply()} 成功后前移为 {@code deepCopy(target)}，{@code disposeUIResources()} 置 null。
     */
    private NeovideCursorSettings.State baseline;

    /**
     * 「正在由代码改控件」抑制标志（契约 §6.4）。
     *
     * <p>滑块监听器<b>写 pending + 刷标签</b>，程序化 {@code setValue()} 也会触发它；
     * 输入框的 DocumentListener 同理。若不抑制，{@code reset()} / 应用预设时
     * 用吸附值回灌控件就会把「精确值 333」改写成「刻度 350」，
     * 于是 {@code isModified()} 永远为真（契约附录 B 的 B-2 变体）。
     */
    private boolean syncingControls;

    /**
     * 「正在程序化装载/保存」标志 —— 期间<b>禁止自动派生自定义预设</b>。
     *
     * <p>{@link #afterPendingEdited()} 的语义是「用户刚改了参数，给他一个落脚点」。
     * 但 {@code reset()} / {@code apply()} 也会经 {@code syncAllControlsFromPending()}
     * 调到 {@code refreshPresetDisplay()} —— 那不是用户编辑。
     * 不屏蔽的话，装载一份「与内置常量不同」的历史 state 会凭空派生出一个副本，
     * 让 {@code isModified()} 恒为真（VDefects 的 V11-3c 当场抓到）。
     */
    private boolean suppressDerive;

    // ==================== 用户可见提示（第 3 批审查 P-C-1 / P-H-3）====================

    /**
     * 最近一次「必须让用户知道」的提示（标题：正文）。
     *
     * <p><b>为什么要单独留一份记录</b>：这两类提示（落盘失败、预设快照损坏）都是
     * 「用户以为操作成功了，其实没有」的场景，光写日志用户看不到。弹框是给用户看的，
     * 而记录是给探针与日志用的 —— headless 探针里没有屏幕，无法断言「弹框长什么样」，
     * 但可以断言「面板确实决定要告诉用户，且文案说清了后果」。
     */
    private String lastUserNotice;

    /** 累计提示次数（探针据此判断「这一次确实新增了一条」，而不是陈年记录）。 */
    private int userNoticeCount;

    /**
     * 最近一次 {@code apply()} 的持久化是否失败（P-C-1）。
     *
     * <p><b>为什么需要它（审查 H-1，2026-10-31）</b>：平台的
     * {@code ConfigurableEditor.apply()} 先用 {@code isModified()} 当闸门，
     * 只有为真才会真正调用本页的 {@code apply()}。而我们的 A3 在落盘<b>之前</b>
     * 已经把 pending 写进了活 state —— 于是 {@code isModified()} 的
     * 「pending vs state」判据在 FAILED 之后会变成 false，平台<u>不会再调</u>
     * 我们的 apply，用户连重试的机会都没有。
     *
     * <p>置真之后 {@link #isModified()} 直接返回 true：应用/确定按钮保持可用，
     * 再点一次就会真的重新写盘。成功落盘或 {@link #reset()}（重新装载配置）时清零。
     */
    private boolean persistFailed;

    // 非 DSL 绑定控件：DialogPanel 不追踪它们，必须在 reset/apply/isModified 里手工同步
    /** 预览窗（行内输入删除）—— 参数变化时同步配置 */
    private AnimationPreview inlinePreview;

    /** 预览窗（跨行移动） */
    private AnimationPreview crossPreview;

    /**
     * 预览窗（辉光 / 淡出）—— 新增，服务于标签页「辉光」。
     *
     * <p><b>为什么需要第三个预览</b>：用户建这个标签页的唯一理由是
     * 「调辉光时看不到预览，等于盲调」。辉光层数 / 峰值 / 锐度 / 淡出四项
     * 全是纯视觉参数，没有预览就只能靠猜。
     *
     * <p><b>为什么用 {@link AnimationPreview#inline} 而不是跨行模式</b>：
     * 辉光与淡出在「打字 → 停顿 → 逐字退格」这个节奏里都看得见 ——
     * 打字时光标本体带着辉光移动，停顿 800ms 时能看到淡出把辉光熄灭。
     * 跨行模式（CROSS）只跳一次、节奏慢，淡出反而看不出来。
     */
    private AnimationPreview glowPreview;

    /** 预览专用配置副本（与 pending 同步，不碰全局 CONFIG） */
    private NeovideConfig previewConfig;

    /**
     * 颜色面板绑定组 —— 三个方向的同步都收在这里。
     *
     * <p><b>为什么需要它</b>：{@code ColorPanel} 不是 DialogPanel 的绑定控件，
     * 平台不追踪。原来每个面板要在 reset/apply/isModified 各写一遍手工同步，
     * 加第三个颜色面板时要再写 3 处，漏一个就静默失效（详见 ColorPanelBinding 的注释）。
     *
     * <p>现在只需在 {@link #initColorBindings()} 里登记一次。
     * 探针 {@code VColorBinding} 断言「登记数 == 面板上的 ColorPanel 数」。
     */
    private final ColorPanelBinding.Group colorBindings = new ColorPanelBinding.Group();

    private ColorPanel tailColorPanel;
    private ColorPanel shadowColorPanel;

    // 预设下拉（手工驱动：选中末项「X（已修改）」不写任何字段，契约 §5.7）
    private com.intellij.openapi.ui.ComboBox<String> animPresetCombo;

    /** 末项文案的「基准预设」下标（0.9.6 / M5）：最近一次匹配成功或手动选中的预设。 */
    private int animBaseIdx = CursorPresets.ANIM_PRESET_DEFAULT_INDEX;
    private int colorBaseIdx = CursorPresets.COLOR_PRESET_DEFAULT_INDEX;

    /** 「恢复为「X」默认值」按钮（0.9.6 / M5）。点它把基准预设的常量重新写进 pending。 */
    private javax.swing.JButton animRestoreBtn;
    /** 0.9.9：自定义预设的三个动作按钮（内置预设选中时全部置灰）。 */
    private javax.swing.JButton animNewBtn;
    private javax.swing.JButton animRenameBtn;
    private javax.swing.JButton animDeleteBtn;
    private javax.swing.JButton colorRestoreBtn;
    /** 颜色预设的三个动作按钮（2026-10-29，与动画侧完全对称）。 */
    private javax.swing.JButton colorNewBtn;
    private javax.swing.JButton colorRenameBtn;
    private javax.swing.JButton colorDeleteBtn;
    private com.intellij.openapi.ui.ComboBox<String> colorPresetCombo;

    private final List<String> animPresetItems = new ArrayList<>();
    private final List<String> colorPresetItems = new ArrayList<>();

    /** 滑块的建模对象（滑块 + 输入框 + 数值标签三者一组），一项一个 SliderSpec。 */
    private final List<SliderBinding> bindings = new ArrayList<>();

    // 动画时序组的两条动态耦合提示（契约 §7.4：禁止写死数字）
    private JLabel singleMoveHint;
    private JLabel crossMoveHint;

    /** 「拖尾渲染模式」下拉。仅为探针保留引用（M2 的 U24：Tools 改模式后下拉必须跟着变）。 */
    private com.intellij.openapi.ui.ComboBox<String> trailModeCombo;

    /**
     * 性能诊断（高级区）。**唯一不持久化**的开关：不进 State、不进 CONFIG、不进 isModified，
     * 只在 {@code apply()} 时下发给 {@link NeovideCaretManager}。
     */
    private boolean paintDiag;

    /**
     * 探针专用（P-M-1）：在 A5.5 之后、落盘三态判断之前注入一次动作（通常抛异常）。
     *
     * <p>生产恒为 {@code null}，代价只是一次实例字段读。
     */
    private Runnable applyFaultForProbe;

    /** 探针用（P-M-1）：注入一次 apply 中途故障；{@code null} = 拆除。 */
    public void setApplyFaultForProbe(Runnable r) {
        this.applyFaultForProbe = r;
    }

    /** 「性能诊断」复选框组件本身。T3-2：它才是勾选状态的真相源（字段会陈旧）。 */
    private JBCheckBox paintDiagCheck;

    // 联动置灰用的三个实时属性（由控件自身的监听器驱动）
    private final PropertyGraph graph = new PropertyGraph();
    private final GraphProperty<Boolean> springMode = graph.property(Boolean.TRUE);
    private final GraphProperty<Boolean> shadowOn = graph.property(Boolean.TRUE);
    private final GraphProperty<Boolean> fadeOn = graph.property(Boolean.TRUE);
    /**
     * 「拖尾密度」是否可调：弹簧模式且跨行形状实验关闭。
     *
     * <p>现有 {@code enabledIf} 只接受单个属性，无法表达「springMode && !实验」；
     * 用一个派生属性，在 graphReset / 模式下拉 / 新复选框回调三处同步。
     */
    private final GraphProperty<Boolean> crossTrailSizeEnabled = graph.property(Boolean.TRUE);

    /**
     * 构造器<b>不得创建任何 Swing 组件</b>：application 级 Configurable
     * "may be instantiated on a background thread"，且 {@code buildSearchableOptions}
     * 会为取关键字而实例化它。所有 UI 都在 {@link #createPanel()} 里建。
     *
     * <p>父类构造器是<b>两个 String</b>：{@code BoundConfigurable(String displayName, String helpTopic)}。
     * 官方 Kotlin 示例是单参数（带默认值），照抄到 Java 会编译失败。
     */
    /**
     * 登记颜色面板绑定 —— 加新颜色面板时只需在这里加一行。
     *
     * <p>用 Supplier 而不是直接传控件：控件在 {@code createPanel()} 里才创建，
     * 而绑定必须在面板创建前就登记好（reset 可能先于 createPanel 被调）。
     */
    private void initColorBindings() {
        if (colorBindings.size() > 0) {
            return;                     // 幂等：只登记一次
        }
        colorBindings.add(new ColorPanelBinding("tailColor",
                () -> tailColorPanel,
                s -> s.tailColor,
                (s, v) -> s.tailColor = v));
        colorBindings.add(new ColorPanelBinding("shadowColor",
                () -> shadowColorPanel,
                s -> s.shadowColor,
                (s, v) -> s.shadowColor = v));
    }

    /** 供探针：已登记的颜色绑定数 */
    public int colorBindingCountForProbe() {
        initColorBindings();
        return colorBindings.size();
    }

    public NeovideCursorConfigurable() {
        super(DISPLAY_NAME, null);
        initColorBindings();
    }

    @Override
    public String getId() {
        return ID;
    }

    // ==================== 面板构建 ====================

    /**
     * 纯 DSL 构建，<b>不依赖 Project / Editor</b>——
     * {@code buildSearchableOptions}、{@code TraverseUIStarter} 会在无项目环境下调用它。
     *
     * <p><b>布局顺序（契约 §9.1 的线框）</b>：
     * <pre>
     *   [预设]   动画预设 [▾]    颜色预设 [▾]        ← 最显眼，置顶
     *   总开关    （4 行 + 耦合提示）
     *   淡出      （开关 + 2 个滑块）
     *   颜色与辉光（2 个 ColorPanel + 开关 + 3 个滑块）
     *   ▾ 拖尾手感（折叠，默认展开）
     *   ▾ 动画时序（折叠，默认折叠 = 高级）
     * </pre>
     * 每个分组的第一行都加 {@code topGap(MEDIUM)} —— 这是 JetBrains Layout 规范
     * 「用垂直间距把控件分组」的落地方式（{@code Panel} 接口没有 topGap，只有 {@code Row} 有）。
     */
    /** 行内预览：懒创建 */
    private javax.swing.JComponent inlinePreview() {
        if (previewConfig == null) {
            previewConfig = new NeovideConfig();
        }
        if (inlinePreview == null) {
            inlinePreview = AnimationPreview.inline(previewConfig);
        }
        return inlinePreview;
    }

    /** 跨行预览：懒创建 */
    private javax.swing.JComponent crossPreview() {
        if (previewConfig == null) {
            previewConfig = new NeovideConfig();
        }
        if (crossPreview == null) {
            crossPreview = AnimationPreview.cross(previewConfig);
        }
        return crossPreview;
    }

    /** 辉光预览：懒创建（与另外两个共用同一份 previewConfig，参数由 refreshPreviews 推） */
    private javax.swing.JComponent glowPreview() {
        if (previewConfig == null) {
            previewConfig = new NeovideConfig();
        }
        if (glowPreview == null) {
            glowPreview = AnimationPreview.inline(previewConfig);
        }
        return glowPreview;
    }

    /**
     * 把 pending 的动画参数同步进预览配置 —— 预览窗下一帧就会用新参数。
     *
     * <p><b>只同步影响动画的那几个</b>，不是全部：颜色/辉光走 CaretTrailPanel.refreshStyles()，
     * 由 {@link #refreshPreviews()} 单独处理。
     */
    private void syncPreviewAnimation() {
        if (previewConfig == null) {
            return;
        }
        previewConfig.animationLength = pending.animationLength;
        previewConfig.shortAnimationLength = pending.shortAnimationLength;
        previewConfig.trailSize = pending.trailSize;
        // typingSmoothness / stretchRatioK / slopeTicks 在 NeovideCursorSettings 里
        // （不在 NeovideConfig），它们的作用就是派生 trailFactors —— 这里直接算好写进预览配置。
        //
        // 【0.9.89 修复：漏传 slopeTicks】
        // 原来调的是两参数重载 deriveTrailFactors(k, smooth)，
        // 它内部走 deriveTrailFactors(k) —— **完全不看斜度**，
        // 等于预览的斜度永远是最斜的那档。
        // 用户实测「斜度拉到 0 了但预览还是斜的」，就是这个原因。
        // 生产路径（CaretAnimator）一直用的是三参数版，所以只有预览错。
        previewConfig.trailFactors = NeovideCursorSettings.deriveTrailFactors(
                pending.stretchRatioK, pending.typingSmoothness, pending.slopeTicks);
    }

    /**
     * 把光标尺寸 / 渐变 / 彩虹 / 跨行形状实验 / 前缘贴合推给三个预览窗 ——
     * 改动立即生效，不需要点「应用」。
     *
     * <p><b>名字为什么从 syncPreviewCursorSize 改过来（P-L-16）</b>：它经 {@code pushStyleTo}
     * 推的不止尺寸，还有渐变、彩虹、跨行形状实验与前缘贴合。旧名字与行为不符，
     * 正是纪律四-J ③「名字与行为不符 → 改名」。
     *
     * <p><b>为什么预览可以实时、编辑器不行</b>：预览是面板内部的 Swing 组件，
     * 改它不涉及任何持久化状态；而真实编辑器的光标尺寸是持久级配置，
     * 必须在点「应用 / OK」后才写进 State —— 这是面板的语义边界，不能被预览带偏。
     * 所以「实时」只到这里为止。
     */
    private void syncPreviewStyle() {
        pushStyleTo(inlinePreview);
        pushStyleTo(crossPreview);
        pushStyleTo(glowPreview);
    }

    /**
     * 把「光标尺寸 / 渐变 / 彩虹 / 跨行形状实验 / 前缘贴合」五项推给一个预览窗。
     *
     * <p><b>为什么抽成一个方法</b>：加第三个预览窗时，若沿用原来「每个预览各写一段」
     * 的写法，同一组五项调用要在三处复制。将来加第四个预览就会漏推其中一项，
     * 而「漏推」的症状正是本标签页要修的同类问题 —— 预览不跟随、用户盲调。
     * 现在推送点只有这一处，加预览只需在 {@link #syncPreviewStyle()} 里加一行。
     *
     * <p>传 {@code null} 直接返回：三个预览都是懒创建，没建过的那个就是 null。
     */
    private void pushStyleTo(AnimationPreview preview) {
        if (preview == null) {
            return;
        }
        preview.setUserCursorSize(pending.cursorWidthPx, pending.cursorHeightRatio);
        // RGB 是持久化配置（只在 State 里，NeovideConfig 没这个字段），
        // 所以必须由面板显式推送 —— 原来只推给了真实编辑器，预览收不到。
        preview.setRgbGradient(pending.rgbGradient);
        // 【0.9.89】彩虹是**另一个字段**，也要推 ——
        // 否则选「彩虹（动态）」时预览完全不变（用户报「彩虹没有到预览」）。
        // 判据与 CaretAnimator.resolveRgbWash 一致：颜色匹配到的预设带 rgbWash 标记。
        preview.setCursorRgbWash(isRainbowSelected());
        // 跨行形状实验：实例级开关，AnimationPreview 只让 Mode.CROSS 消费；
        // inlinePreview / glowPreview 的 setter 会直接 return。
        preview.setCrossShapeExperiment(pending.crossShapeExperiment);
        // 前缘贴合：2026-11-08 起短跳也消费它，所以所有预览模式都必须接收
        // （AnimationPreview.setLeadingSnap 不再按 Mode 过滤）。
        preview.setLeadingSnap(pending.leadingSnap);
    }

    /**
     * 当前选中的颜色预设是不是「彩虹（动态）」。
     *
     * <p>判据与 {@code CaretAnimator.resolveRgbWash} 保持一致：
     * 用 {@code matchColorPreset} 反推当前颜色属于哪个预设，看它的
     * {@code rgbWash} 标记。匹配不上任何预设 → false（走双拼/纯色）。
     */
    private boolean isRainbowSelected() {
        try {
            CursorPresets.ColorPreset p = CursorPresetApplier.matchColorPreset(pending);
            return p != null && p.rgbWash();
        } catch (Throwable t) {
            // 【P-L-11】吞了要留痕：将来 matchColorPreset 因字段改动抛异常时，
            // 否则预览会永远走双拼/纯色且没有任何线索。
            try {
                LOG.warn("neovide-cursor: isRainbowSelected 判定失败，按非彩虹处理", t);
            } catch (Throwable ignored) {
                // 日志子系统不可用：不能反过来连累预览
            }
            return false;
        }
    }

    /**
     * 刷新两个预览窗（动画参数 + 光标尺寸 + 颜色样式）。
     *
     * <p><b>0.9.66：加入光标尺寸实时同步</b>。原来预览自己算 cursorW/cursorH
     * （{@code size/16} 与 {@code lineH*0.8}），**完全不看用户在「光标（尺寸）」
     * 组设的值** —— 拖宽度滑块预览毫无反应，那就不叫预览。
     *
     * <p>这里把 pending 里的两个值推给预览；预览内部再按行高比例换算
     * （见 {@code AnimationPreview#applyCursorSize}），避免直接搬物理像素
     * 导致大字号下细得看不见。
     */
    private void refreshPreviews() {
        if (previewConfig == null) {
            return;
        }
        syncPreviewAnimation();
        syncPreviewStyle();
        previewConfig.tailColor = pending.tailColor;
        previewConfig.tailOpacity = pending.tailOpacity;
        previewConfig.useShadow = pending.useShadow;
        previewConfig.shadowColor = pending.shadowColor;
        previewConfig.glowLayers = pending.glowLayers;
        previewConfig.glowOpacity = pending.glowOpacity;
        previewConfig.shadowBlurFactor = pending.shadowBlurFactor;
        // 【2026-10-29 补三项】淡出三件套原来<b>从未</b>推给预览。
        //
        // 后果是一条完整的预览/生产分家：CaretAnimator 一直按这三项算淡出
        // （停止后先保持 cursorDisappearDelay，再线性熄灭 cursorFadeOutDuration），
        // 而预览窗既拿不到参数，也从不调 CaretTrailPanel.setGlowFade() ——
        // 于是预览的辉光永远满强度、永不熄灭。用户拖「淡出」两个滑块时，
        // 预览毫无反应，回车后编辑器里却真的有淡出。
        previewConfig.overlayFadeOut = pending.overlayFadeOut;
        previewConfig.cursorDisappearDelay = pending.cursorDisappearDelay;
        previewConfig.cursorFadeOutDuration = pending.cursorFadeOutDuration;
        // 三个预览窗共用同一份 previewConfig，参数已在上面全部写入 ——
        // 这里只要逐个通知即可。用数组遍历而不是三段 if：
        // 加第四个预览时只改这一行，不会出现「新预览忘了通知」的漏推。
        for (AnimationPreview preview : new AnimationPreview[]{inlinePreview, crossPreview, glowPreview}) {
            if (preview != null) {
                preview.onConfigChanged();
            }
        }
    }

    /**
     * 读取本插件的真实版本号（jar 内 plugin.xml 的 {@code <version>}）。
     *
     * <p><b>为什么用运行时查询而不是写死常量</b>：写死的常量永远会和 jar 脱节 ——
     * 本项目 0.9.10~0.9.23 期间因为没有显示版本，用户和我都多次误判「装的是哪一版」。
     *
     * <p>取不到时返回 {@code "(未知)"}，不影响面板加载。
     */
    private static String pluginVersion() {
        try {
            com.intellij.openapi.extensions.PluginId pid =
                    com.intellij.openapi.extensions.PluginId.getId("com.pawamamama.neovidecursor");
            com.intellij.ide.plugins.IdeaPluginDescriptor desc =
                    com.intellij.ide.plugins.PluginManagerCore.getPlugin(pid);
            if (desc != null && desc.getVersion() != null) {
                return desc.getVersion();
            }
        } catch (Throwable ignored) {
            // 插件还没注册完 / API 不可用：返回占位
        }
        return NeovideCursorBundle.message("settings.version.unknown");
    }

    @Override
    public DialogPanel createPanel() {
        // 构建面板是【程序化装载】，不是用户编辑 —— 期间禁止自动派生自定义预设。
        // 否则一份「与当前内置常量不同」的历史 state（例如刚被 Tools 改过）
        // 会在打开设置页时凭空多出一个副本，并让 isModified() 恒为真。
        // 【P-M-9】保存前值：本方法可能被一条已处于抑制态的调用链嵌套进入，
        // 硬置 false 会把外层标志清掉（嵌套后外层剩余语句被当成「用户编辑」）。
        boolean prevDerive = suppressDerive;
        suppressDerive = true;
        try {
            // 契约 §3.4：平台可能只调 createPanel 不调 reset —— 所以这里也要开一次会话。
            // 【为什么不能写成两行 deepCopy】两者必须同源；写成一行由 EditSession 保证。
            session.openAt(currentState());
            syncSessionViews();
            graphReset(pending);
            bindings.clear();
            animPresetItems.clear();
            colorPresetItems.clear();
            singleMoveHint = null;
            crossMoveHint = null;
            paintDiag = NeovideCaretManager.isPaintDisabled();
            // 基准预设从持久化状态里读（不是从值猜）—— 否则重启后当前项会漂到别的内置预设
            animBaseIdx = CursorPresets.clampAnimPresetIndex(pending.animPresetBase);
            // 2026-10-29：从持久化基准读，不再每次打开都重置成 0 ——
            // 原来那个 0 会让「自定义颜色」状态下重新打开面板后恢复到错误的预设。
            colorBaseIdx = CursorPresets.clampColorPresetIndex(pending.colorPresetBase);

            // 0.9.6 / M5-fix：下拉**只有真预设**，没有「已修改」伪条目。
            // 「已修改」是把基准那一项**就地改名**（不新增条目），由 refreshPresetDisplay() 负责。
            animPresetItems.addAll(animPresetNames());
            colorPresetItems.addAll(colorPresetNames());
            // 颜色不参与预设语义，末项只是兜底（显示名走 bundle，选中逻辑仍是下标）
            colorPresetItems.add(NeovideCursorBundle.message("settings.item.customColor"));

            // ---------- 7 个标签页 = 7 个内层 DialogPanel ----------
            //
            // 【为什么是「每个标签页一个独立 DialogPanel」而不是「一个 DialogPanel 里
            //   塞 JTabbedPane + panel{...}」】
            //
            // DSL 的 panel.panel{...} 会把内层当成父面板的**一行**挂进父容器的 Grid，
            // 之后再想把那个组件搬进 JTabbedPane，就和一个已经登记过的布局约束失联了。
            // 而「建几个独立 DialogPanel，再用 DialogPanel.registerIntegratedPanel()
            // 登记到外层」是平台自带的组合机制 —— javap 实证：
            // DialogPanel.apply() / reset() / isModified() 的**第一段**就是逐个遍历
            // integratedPanels 并委托给它们（#81 字段 integratedPanels）。所以
            // 「应用 / 重置 / 有没有未保存改动」依旧覆盖标签页里的每一个控件，
            // 不需要自己重新发明一套时序。
            //
            // 【已知副作用，刻意接受】平台只在 createComponent() 里给**外层**面板调
            // registerValidators，内层面板的 IntRange 输入校验器因此不会被登记 ——
            // 唯一后果是「输入框里敲越界数字不再实时画红框」；数值仍由
            // intTextField 的 IntRange 过滤 + 失焦时 normalizeTextField() 的 clamp 兜底。
            // 这里**故意不**给内层补 registerValidators：离线探针 ProbeSettingsV2
            // 直接调 createComponent() 且不 disableValidators，多登记一批校验器
            // 会让它在没有 JBPopupFactory 的环境里炸掉。
            //
            // 【标签顺序 = 控件遍历顺序】VUi.collect() 是深度优先递归，
            // 所以「标签页加入顺序 + 页内从上到下」就是探针看到的
            // 滑块 / 复选框 / 下拉下标顺序。改下面这几行的先后，
            // 等于改动 VUi.KEYS / SPEC 的下标契约。
            DialogPanel tabMaster = BuilderKt.panel(p -> {
                // 顶行：左边版本+提示，右边插件信息
                buildVersionRow(p);
                // 预设区（下拉 / 一键恢复 / 自定义预设动作）
                buildPresetRows(p);
                // 全局开关
                buildMasterGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            DialogPanel tabColor = BuilderKt.panel(p -> {
                buildColorGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            // 【0.9.105 拆分】原来的「单行输入输出」组 + 光标组拆成两半：
            // 「光标渐变」归标签 2（颜色），「光标宽度 / 高度」留在这里（手感）。
            // 【P11 2026-10-31】「光标宽度 / 高度」不再是页级独立组，改为
            // 预览行右侧的子块（见 buildInlineGroup 里的注释），所以这里只建一个组。
            DialogPanel tabCursorLine = BuilderKt.panel(p -> {
                buildInlineGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            DialogPanel tabCrossLine = BuilderKt.panel(p -> {
                buildCrossGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            // 【2026-10-30：拆出独立的「辉光」页（标签 5）】
            //
            // 用户反馈：「调辉光时看不到预览，等于盲调」。
            // 原来辉光组 / 淡出组和「实验性」挤在同一个「特殊」页，页内没有预览窗，
            // 拖动层数 / 峰值 / 锐度 / 淡出四项时看不到任何反馈。
            //
            // 现在辉光组 + 淡出组搬到独立标签页，并在**页首**放一个预览窗：
            // 调这四个参数时，预览窗里的辉光当场变化（参数由 refreshPreviews 推送）。
            //
            // 预览窗放在组外而不是组内第一行 —— 与标签 3 / 标签 4 的做法一致：
            // 它属于整页的「结果反馈」，不属于某一个参数组。
            // 【P11 面板重构 2026-10-31】预览右边接「辉光」组 —— 拖层数 / 锐度时眼睛
            // 不用离开预览（与标签 3 / 标签 4 同一套语法）。淡出组仍整宽留在下方。
            DialogPanel tabGlow = BuilderKt.panel(p -> {
                p.row("", row -> {
                    row.layout(RowLayout.INDEPENDENT);
                    row.topGap(TopGap.SMALL);
                    row.cell(glowPreview()).verticalAlign(VerticalAlign.CENTER);
                    row.panel(np -> {
                        buildGlowGroup(np);
                        return kotlin.Unit.INSTANCE;
                    });
                    return kotlin.Unit.INSTANCE;
                });
                buildFadeGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            // 【2026-10-30】「特殊」页现在只剩「实验性（官方不建议使用）」折叠组。
            // 里面的渲染模式下拉不变，只是它所在的页不再包含辉光 / 淡出。
            DialogPanel tabSpecial = BuilderKt.panel(p -> {
                buildExperimentalGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            DialogPanel tabDiag = BuilderKt.panel(p -> {
                buildDiagGroup(p);
                return kotlin.Unit.INSTANCE;
            });

            com.intellij.ui.components.JBTabbedPane tabs =
                    new com.intellij.ui.components.JBTabbedPane();
            tabs.addTab(NeovideCursorBundle.message("settings.tab.master"), tabMaster);
            tabs.addTab(NeovideCursorBundle.message("settings.tab.color"), tabColor);
            tabs.addTab(NeovideCursorBundle.message("settings.tab.cursorLine"), tabCursorLine);
            tabs.addTab(NeovideCursorBundle.message("settings.tab.crossLine"), tabCrossLine);
            tabs.addTab(NeovideCursorBundle.message("settings.tab.glow"), tabGlow);
            tabs.addTab(NeovideCursorBundle.message("settings.tab.special"), tabSpecial);
            tabs.addTab(NeovideCursorBundle.message("settings.tab.diag"), tabDiag);

            DialogPanel outer = BuilderKt.panel(panel -> {
                // 整页只放这一行：标签页占满宽度（Cell 默认横向 FILL）
                panel.row("", row -> {
                    row.cell(tabs);
                    return kotlin.Unit.INSTANCE;
                });
                return kotlin.Unit.INSTANCE;
            });

            // 登记之后，外层的 apply / reset / isModified 才会覆盖这 7 个内层。
            // 漏掉这一步的症状是「控件能改、点应用没反应」—— 与陷阱 2（字段接通了
            // ≠ 字段生效了）同类的静默失效，所以放在 return 之前且不可省略。
            outer.registerIntegratedPanel(tabMaster);
            outer.registerIntegratedPanel(tabColor);
            outer.registerIntegratedPanel(tabCursorLine);
            outer.registerIntegratedPanel(tabCrossLine);
            outer.registerIntegratedPanel(tabGlow);
            outer.registerIntegratedPanel(tabSpecial);
            outer.registerIntegratedPanel(tabDiag);
            return outer;
        } finally {
            suppressDerive = prevDerive;      // 【P-M-9】恢复前值，嵌套时不清掉外层
        }
    }

    // ==================== 分组构建（S3：从 createPanel 逐组抽出）====================
    //
    // 【为什么分组抽成方法】createPanel() 原本是一个 465 行的 lambda，9 个组
    // 平铺在里面。加一个新参数要在 400 多行里找位置、改缩进、补逗号，
    // 每次都要重新读一遍上下文 —— 这是「加功能容易坏」的真正原因，
    // 不是代码量本身。
    //
    // 现在每组一个方法，签名统一为 (Panel panel)。组内顺序、注释、字段赋值
    // 原样保留，只是搬了个位置。新增一组 = 写一个方法 + 在 createPanel 里加一行。
    //
    // 【纪律】抽组必须手工逐个进行，每抽一个编译一次 —— 机械切行会破坏
    // panel.group(..., g -> { 的闭合括号（已经因此回滚过两次）。

    /**
     * 0a. 顶行 —— 左边版本号 + 使用提示，右边插件信息条（GitHub / 检查更新）。
     *
     * <p>【用户要求】「顶行右边有点空 建议这边打个广告 简单介绍一下插件
     * 然后弄个 github 跳转 检查更新」。
     *
     * <p>用 BorderLayout：WEST 放版本说明，EAST 放 PluginInfoBar ——
     * 这样右侧空白被利用起来，且不挤压左侧的说明文字。
     */
    private void buildVersionRow(Panel panel) {
        panel.row("", row -> {
            javax.swing.JPanel bar = new javax.swing.JPanel(new java.awt.BorderLayout(12, 0));
            bar.setOpaque(false);

            javax.swing.JLabel ver = new javax.swing.JLabel(
                    "<html>" + NeovideCursorBundle.message("settings.versionRow", pluginVersion())
                            + "</html>");
            ver.setForeground(new Color(0x8A8A8A));
            ver.setFont(ver.getFont().deriveFont(java.awt.Font.PLAIN, 11f));
            bar.add(ver, java.awt.BorderLayout.WEST);

            bar.add(PluginInfoBar.create(pluginVersion()), java.awt.BorderLayout.EAST);

            row.cell(bar);
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * 0b/0c. 预设区 —— 两个下拉、两个「一键恢复」、三个自定义预设动作。
     *
     * <p>三块合成一个方法：它们操作的是同一组字段（animPresetCombo /
     * animRestoreBtn / animNewBtn …），拆开反而要来回跳。
     */
    private void buildPresetRows(Panel panel) {
        // 【P11 第二轮 2026-10-31】预设区收进组框，四行共享一张列网格。
        //
        // 【为什么以前不齐】这四行原来是**页级独立行**，DSL 给每一行单独一套网格 ——
        // 于是「下拉在第 2 列」和「按钮在第 1 列」各算各的，用户看到的就是三行按钮
        // 全部顶在最左（用户原话：「预设控件对齐可以吗，有空间」）。
        //
        // 【现在】① 收进 group（组自带一张网格）；② 每行声明 RowLayout.PARENT_GRID
        // （平台定义：整行参与父网格，用于「列对齐的表单」）；③ 动作行最前面放一个空 cell。
        //
        // 【这个空 cell 占的是「下拉」列，不是「标签」列（P-L-3 更正）】
        // {@code row("")} 已经自动补了一个标签列 cell，所以后面这个显式 {@code cell()}
        // 落在第二列（下拉列）。**不要删它** —— 删掉后三个按钮会整体左移一列。
        // 实测列位（plans/panel-refactor.md:276）：标签 21 / 下拉 97 /
        // 恢复与动作首列 220（按钮与「恢复默认值」同列）。
        panel.group(NeovideCursorBundle.message("settings.group.presets"), true, g -> {
            // 动画预设：下拉 + 它自己的「恢复默认值」（一键恢复的语义不变：
            // 把该预设已保存的值重新写进 pending，落库仍由「应用 / OK」完成）。
            g.row(NeovideCursorBundle.message("settings.row.animPreset"), row -> {
                row.layout(RowLayout.PARENT_GRID);
                row.topGap(TopGap.SMALL);
                animPresetCombo = row.comboBox(animPresetItems, null).getComponent();
                animPresetCombo.addActionListener(e -> onAnimPresetPicked());
                animRestoreBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message(RESTORE_KEY, "…"));
                animRestoreBtn.addActionListener(e -> restoreAnimPreset());
                row.cell(animRestoreBtn);
                return kotlin.Unit.INSTANCE;
            });

            // 0c. 自定义预设的三个动作（0.9.9）。
            //
            // 【为什么「新建」不是多余的】自动派生只在「改动画字段」时发生；
            // 用户想「把当前整套观感（含颜色/拉伸强度等）存下来」时需要一个显式出口。
            // 「重命名」「删除」只对自定义预设可用 —— 内置预设永久只读，按钮置灰。
            g.row("", row -> {
                row.layout(RowLayout.PARENT_GRID);
                row.cell();                     // 占住【下拉】列（标签列由 row("") 自动补）→ 按钮从第三列起
                animNewBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message("settings.button.newAnimPreset"));
                animNewBtn.addActionListener(e -> createCustomPreset());
                row.cell(animNewBtn);
                animRenameBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message("settings.button.renameAnimPreset"));
                animRenameBtn.addActionListener(e -> renameCustomPreset());
                row.cell(animRenameBtn);
                animDeleteBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message("settings.button.deleteAnimPreset"));
                animDeleteBtn.addActionListener(e -> deleteCustomPreset());
                row.cell(animDeleteBtn);
                // 初值：内置预设选中时改名/删除置灰。之后每次 refreshPresetDisplay 会再刷。
                animRenameBtn.setEnabled(false);
                animDeleteBtn.setEnabled(false);
                return kotlin.Unit.INSTANCE;
            });

            // 0c2. 颜色预设：与动画侧完全对称（2026-10-29 用户要求「颜色也做成完整预设」）。
            g.row(NeovideCursorBundle.message("settings.row.colorPreset"), row -> {
                row.layout(RowLayout.PARENT_GRID);
                colorPresetCombo = row.comboBox(colorPresetItems, null).getComponent();
                colorPresetCombo.addActionListener(e -> onColorPresetPicked());
                colorRestoreBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message(RESTORE_KEY, "…"));
                colorRestoreBtn.addActionListener(e -> restoreColorPreset());
                row.cell(colorRestoreBtn);
                return kotlin.Unit.INSTANCE;
            });

            g.row("", row -> {
                row.layout(RowLayout.PARENT_GRID);
                row.cell();
                colorNewBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message("settings.button.newColorPreset"));
                colorNewBtn.addActionListener(e -> createCustomColorPreset());
                row.cell(colorNewBtn);
                colorRenameBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message("settings.button.renameColorPreset"));
                colorRenameBtn.addActionListener(e -> renameCustomColorPreset());
                row.cell(colorRenameBtn);
                colorDeleteBtn = new javax.swing.JButton(
                        NeovideCursorBundle.message("settings.button.deleteColorPreset"));
                colorDeleteBtn.addActionListener(e -> deleteCustomColorPreset());
                row.cell(colorDeleteBtn);
                colorRenameBtn.setEnabled(false);
                colorDeleteBtn.setEnabled(false);
                return kotlin.Unit.INSTANCE;
            });

            // 0d. 总说明（2026-10-28）：回答「哪些设置随预设变」。
            g.row("", row -> {
                row.bottomGap(BottomGap.MEDIUM);
                row.rowComment(PRESET_SCOPE_HINT, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * A. 总开关组 —— 四项全局开关 + 耦合提示。
     *
     * <p>全是「影响整个插件行为」的东西，不随动画预设变化。
     */
    private void buildMasterGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.master"), true, g -> {
            g.row(NeovideCursorBundle.message("settings.row.enableTrail"), row -> {
                row.topGap(TopGap.SMALL);
                bindCheck(row, () -> pending.enabled, v -> pending.enabled = v);
                return kotlin.Unit.INSTANCE;
            });

            // 【P11 第二轮 2026-10-31】说明从「控件右侧」（Cell.comment）改成
            // 「控件下方」（row.rowComment）：全页说明统一到行标题列的同一条左缘。
            // 原来右侧说明在 x≈580、下方说明在 x≈330，同一页两种左缘 = 用户说的「放得随意」。
            g.row(NeovideCursorBundle.message("settings.row.hideNative"), row -> {
                bindCheck(row, () -> pending.hideNativeCaret, v -> pending.hideNativeCaret = v);
                row.rowComment(W_HIDE_NATIVE, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            g.row(NeovideCursorBundle.message("settings.row.alwaysHighFps"), row -> {
                bindCheck(row, () -> pending.alwaysHighFps, v -> pending.alwaysHighFps = v);
                row.rowComment(W_ALWAYS_HIGH_FPS, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            // 【0.9.78 新增：目标帧率】
            //
            // 历史：0.9.76 时 targetFps 已加进 State / loadState / copyFrom / FIELDS，
            // 也接进了 CaretAnimator.computeNextDelayNs，但面板里没有控件 —— 用户根本没有
            // 入口选 144。0.9.78 补上了下面这个下拉；0.9.164 起加到 125/144/240 三项。
            g.row(NeovideCursorBundle.message("settings.row.targetFps"), row -> {
                ComboBoxKt.bindItem(
                        row.comboBox(FPS_ITEMS, null),
                        new MutableProperty<String>() {
                            @Override public String get() {
                                // 按值映射（不是 get(1)/get(2) 的下标契约）：
                                // 加档只改 FPS_ITEMS_BY_VALUE 这一张表，这里不动。
                                return fpsItemFor(pending.targetFps);
                            }
                            @Override public void set(String v) {
                                pending.targetFps = fpsValueOf(v);
                            }
                        });
                row.rowComment(TAG_GLOBAL + W_TARGET_FPS, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            // 【多光标不辉光】全局设置，不随预设变化
            g.row(NeovideCursorBundle.message("settings.row.multiCursorNoGlow"), row -> {
                bindCheck(row, () -> pending.multiCursorNoGlow,
                        v -> pending.multiCursorNoGlow = v);
                row.rowComment(TAG_GLOBAL
                                + NeovideCursorBundle.message("settings.comment.multiCursorNoGlow"),
                        COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            // 契约 §2.2：W_COUPLING 挂在 #3/#4 下方的 rowComment
            g.row("", row -> {
                row.rowComment(W_COUPLING, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * D. 单行输入输出 —— 预览窗 + 只影响行内打字/退格的三个参数。
     *
     * <p>【分组依据】看预览窗。用户不需要记参数名 ——
     * 想调「打字时的感觉」就来这一组，想调「换行时的缎带」就去下一组。
     * 预览窗和它影响的参数放在同一组，看着窗调，调的就是窗里发生的事。
     */
    private void buildInlineGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.inline"), true, g -> {
            // 【P11 面板重构 2026-10-31】预览窗左移，光标宽/高并排到它右边。
            //
            // ① 为什么必须 layout(RowLayout.INDEPENDENT)：
            //    row("") 带一个空标签，默认 RowLayout.LABEL_ALIGNED 会把「标签列」也算进
            //    父网格 —— 实测预览窗因此被推到 x=166（用户截图里左边那块空的来源）。
            //    改成 INDEPENDENT 后同一行预览窗落到 x=21，左移 145px。
            //    依据：平台 API 的 RowLayout 枚举 + 离线实测 —— 同一行在 INDEPENDENT 前后
            //    预览窗 x 坐标 166 → 21（离屏探针量的，复现方法见 plans/panel-refactor.md §0.4）。
            //    线上文档 https://plugins.jetbrains.com/docs/intellij/kotlin-ui-dsl-version-2.html
            //    在本机网络下访问不了，所以结论以实测为准、不以文档措辞为准。
            //
            // ② 为什么用 row.panel{} 而不是再建一个 DialogPanel：
            //    官方指南 "Multi-column blocks: put several panel { } cells in one row"。
            //    嵌套 panel 自带独立网格（实测子块里的 rowComment 在子块内部换行，
            //    不会跑到第 6 列），且绑定仍登记在同一个 DialogPanelConfig 上 ——
            //    所以不需要 registerIntegratedPanel，apply / reset / isModified 自动覆盖。
            //
            // ③ 为什么 verticalAlign(CENTER)：两侧高度不等（预览 110 / 尺寸块更高），
            //    顶端对齐会在下方留出参差，视觉上不像一组（make-interfaces-feel-better
            //    的 Alignment 原则）。
            g.row("", row -> {
                row.layout(RowLayout.INDEPENDENT);
                row.topGap(TopGap.SMALL);
                row.cell(inlinePreview()).verticalAlign(VerticalAlign.CENTER);
                row.panel(np -> {
                    buildCursorSizeBlock(np);
                    return kotlin.Unit.INSTANCE;
                });
                return kotlin.Unit.INSTANCE;
            });
            g.row(NeovideCursorBundle.message("settings.row.shortAnimLen"), row -> {
                addSlider(row, specOf("shortAnimationLength"), null);
                row.rowComment(W_SHORT_LEN, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            g.row(NeovideCursorBundle.message("settings.row.typingSmooth"), row -> {
                addSlider(row, specOf("typingSmoothness"), null);
                row.rowComment(TAG_GLOBAL + W_TYPING_SMOOTH, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            // 【0.9.38：从「多行缎带」移到此处】
            //
            // 它改的是 trailFactors，而 trailFactors 只在【短跳】分支被读
            // （见 TrailCorner.jump 的 isShortJump 分支），跨行分支用的是
            // trailSize + animationLength。
            // 放在「多行缎带」下会让用户以为它管跨行 —— 调了没反应。
            g.row(NeovideCursorBundle.message("settings.row.stretch"), row -> {
                addSlider(row, specOf("stretchRatioK"), springMode);
                row.rowComment(W_STRETCH, COMMENT, NO_LINK).enabledIf(springMode);
                return kotlin.Unit.INSTANCE;
            });
            // 【0.9.79 新增：斜度】从「拉伸强度」拆出来的第二个职责。
            //
            // 用户想更斜时，原来只能把「拉伸强度」拉到 8 —— 而那个滑块的标签
            // 是「拉伸强度」，用户以为改的是拖尾长度。两个职责挤在一个字段里
            // 正是纪律四-D 说的定时炸弹，这里拆开。
            //
            // 默认「跟随拉伸强度」：不碰它 = 旧行为完全不变。
            g.row(NeovideCursorBundle.message("settings.row.slope"), row -> {
                addSlider(row, specOf("slopeTicks"), springMode);
                row.rowComment(W_SLOPE, COMMENT, NO_LINK).enabledIf(springMode);
                return kotlin.Unit.INSTANCE;
            });
            // 【2026-10-31 前缘贴合（半边拖尾）→ 2026-11-01 回退 → 2026-11-08 重新接线】
            //
            // 三版实现模型（前缘 0ms 吸附 / 四角同长 + 绘制层固定尾巴 /
            // 前缘 0ms + 短后缘）实机验收全部不可行，2026-11-01 回退；
            // 2026-11-08 以「短跳前缘 20ms + 普通跨行前缘 0ms（对齐度 > 0.5）」
            // 重新接线（A-like 实验分支不读它）。当前【会改变观感】。
            // 历史决策：docs/archive/reports/LEADING-SNAP-ISSUES-2026-11-01.md、
            // docs/archive/decisions/LEADING-SNAP-DECISION-2026-11-01.md。
            //
            // 位置不变：紧跟在「斜度」之后 —— 两者都涉及单行拖尾的形状；
            // 设备级开关不跟随预设，所以文案挂 TAG_GLOBAL。
            g.row(NeovideCursorBundle.message("settings.row.leadingSnap"), row -> {
                // 【M-6】与同组「拉伸强度 / 斜度」同一条规则：原实现只被 SpringTrail 消费，
                // 残影（AFTERIMAGE）模式走 tickAfterimage、根本不跑 assignRanks ——
                // 沿用置灰规则，避免出现「看起来可点但完全无效」的开关。
                Cell<JBCheckBox> leadingSnapCell = bindCheck(row, () -> pending.leadingSnap,
                        v -> pending.leadingSnap = v).enabledIf(springMode);
                JBCheckBox leadingSnapBox = leadingSnapCell.getComponent();
                if (leadingSnapBox != null) {
                    // 勾选/取消时同步「拖尾密度」置灰（两者共同决定该滑块是否可用）。
                    leadingSnapBox.addActionListener(e -> syncCrossTrailSizeEnabled());
                }
                // 【文案口径】必须让用户一眼看出实际语义（2026-11-08 起已接线）。
                row.rowComment(TAG_GLOBAL
                                + NeovideCursorBundle.message("settings.comment.leadingSnap"),
                        COMMENT, NO_LINK)
                        .enabledIf(springMode);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * E. 多行缎带 —— 跨行预览窗 + 只影响换行/跳转的参数。
     *
     * <p>【顺序必须保持 6 → 7 → 8】探针 Probe4Bugs 的 SLIDER_NAMES /
     * SLIDER_TARGET / tickOf() 都按【索引】硬编码。曾为了分组语义把顺序改成
     * 8→7→6，结果 B1-1 报「7/11 跟随」—— 拖动 sliders[6] 时校验的是
     * tickOf(6)=trailSize，而那个滑块实际是 animationLength。
     * 语义上没坏，但索引契约被破坏。恢复原序。
     */
    private void buildCrossGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.cross"), true, g -> {
            // 【P11 面板重构 2026-10-31】预览窗左移，跨行两个参数并排到它右边 ——
            // 与标签 3（光标行手感）同一套语法：预览在左、本页核心参数在右、说明在下方。
            // INDEPENDENT / verticalAlign 的理由见 buildInlineGroup 的注释。
            //
            // 为什么参数要放进 row.panel{} 而不是直接再加两个 cell：
            // 直接并排时，「拖尾密度」那条三段式说明会被挤进预览窗右侧的窄列里
            // （实测整页被撑到 1173px）；放进子面板后说明在子面板内部按它自己的宽度换行。
            g.row("", row -> {
                row.layout(RowLayout.INDEPENDENT);
                row.topGap(TopGap.SMALL);
                row.cell(crossPreview()).verticalAlign(VerticalAlign.CENTER);
                row.panel(np -> {
                    // 【0.9.72 文案修正】
                    //
                    // 原文写「也影响行内，但行内主要由『缎带拉伸强度』决定」—— 这是错的。
                    // 核实 TrailCorner.jump()：短跳分支只读 shortAnimationLength
                    // 与 trailFactors，**完全不读 trailSize**。trailSize 只出现在跨行分支。
                    // 所以「也影响行内」是没有依据的陈述，会误导用户去调它试行内手感。
                    np.row(NeovideCursorBundle.message("settings.row.trailSize"), r -> {
                        addSlider(r, specOf("trailSize"), crossTrailSizeEnabled);
                        r.rowComment(W_TRAIL_SIZE, COMMENT, NO_LINK).enabledIf(crossTrailSizeEnabled);
                        return kotlin.Unit.INSTANCE;
                    });
                    np.row(NeovideCursorBundle.message("settings.row.animLen"), r -> {
                        addSlider(r, specOf("animationLength"), null);
                        r.rowComment(W_ANIM_LEN + BR + W_ANIM_LEN_EXTRA, COMMENT, NO_LINK);
                        return kotlin.Unit.INSTANCE;
                    });
                    return kotlin.Unit.INSTANCE;
                });
                return kotlin.Unit.INSTANCE;
            });
            // 【2026-11-05】设备级跨行形状实验：默认关；开启只接管跨行/鼠标拖动路径。
            // 位置在预览+两个跨行参数之后，跨行提示之前，与「列手感」页的预览同屏。
            g.row(NeovideCursorBundle.message("settings.row.crossShapeExperiment"), row -> {
                bindCheck(row, () -> pending.crossShapeExperiment, v -> {
                    pending.crossShapeExperiment = v;
                    syncCrossTrailSizeEnabled();
                }).enabledIf(springMode);
                row.rowComment(TAG_GLOBAL
                                + NeovideCursorBundle.message("settings.comment.crossShapeExperiment"),
                        COMMENT, NO_LINK)
                        .enabledIf(springMode);
                return kotlin.Unit.INSTANCE;
            });
            // 契约 §7.3 / §7.4：耦合提示保留在这里（它们讲的就是跨行与短跳的关系）
            g.row("", row -> {
                row.rowComment(W_ANIM_COUPLING, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            g.row("", row -> {
                singleMoveHint = new JLabel();
                row.cell(singleMoveHint);
                return kotlin.Unit.INSTANCE;
            });
            g.row("", row -> {
                crossMoveHint = new JLabel();
                row.cell(crossMoveHint);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * 「光标渐变」的说明（0.9.83 重写）。
     *
     * <p><b>为什么必须重写</b>：旧文案写「下端=蓝紫」，但 0.9.75 起实现
     * 已被换成色相循环（彩虹）——文案与行为不符了好几个版本。
     * 现在恢复「同色系深浅渐变」，文案必须说清两端的颜色从哪来。
     */
    private static final String W_CURSOR_GRADIENT =
            NeovideCursorBundle.message("settings.comment.cursorGradient");

    /** C. 颜色 —— 拖尾纯色 + 不透明度 + 辉光色 + 光标渐变。 */
    private void buildColorGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.color"), true, g -> {
            // 【0.9.105 起本组是标签页 2 的全部内容】
            //
            // 原来「辉光颜色」在辉光组、「光标渐变」在光标组，两者都与「颜色」
            // 强相关却在别的组里 —— 分标签时必须归到这里，否则「辉光颜色」
            // 会留在标签 5（那里讲的是辉光的形状），用户找颜色会找错页。
            //
            // 归属变了，联动没变：「辉光颜色」仍然挂 enabledIf(shadowOn)，
            // 关掉「启用辉光」（标签 5 里那个复选框）时它照样变灰。
            // 【P11 面板重构 2026-10-31】两个取色器并排。
            //
            // 为什么值得并排：这两个颜色是「光标渐变」的两端（上端=拖尾色、下端=辉光色），
            // 分开两行时用户要上下看才能判断「是不是同一色系」；并排后一眼可比。
            //
            // 为什么用 row.label 而不是再开一行：平台 DSL 的 row 是网格里的一行，
            // 一行内多对「标签 + 控件」正是它支持的写法（预设下拉那一行就是同款）。
            g.row(NeovideCursorBundle.message("settings.row.tailColor"), row -> {
                row.topGap(TopGap.SMALL);
                tailColorPanel = new ColorPanel();
                tailColorPanel.setSupportTransparency(false);
                // t7 / R-02：ColorPanel 不是 DialogPanel 的绑定控件，它改了 pending 不会
                // 自动反映到「当前预设」下拉上 —— 必须自己挂 ActionListener 重算。
                tailColorPanel.addActionListener(e -> onColorPanelChanged());
                row.cell(tailColorPanel);
                row.label(NeovideCursorBundle.message("settings.row.glowColor"))
                        .gap(RightGap.COLUMNS);
                shadowColorPanel = new ColorPanel();
                shadowColorPanel.setSupportTransparency(false);
                shadowColorPanel.addActionListener(e -> onColorPanelChanged());
                row.cell(shadowColorPanel).enabledIf(shadowOn);
                return kotlin.Unit.INSTANCE;
            });

            g.row(NeovideCursorBundle.message("settings.row.tailOpacity"), row -> {
                addSlider(row, specOf("tailOpacity"), null);
                return kotlin.Unit.INSTANCE;
            });

            // 【0.9.83】改名 + 重写说明。
            //
            // 原名「RGB 渐变（实验性）」+ 文案「下端=蓝紫」，但 0.9.75 起
            // 实现被换成了色相循环（彩虹），文案与实际行为早已不符。
            // 现在恢复「光标自身的同色系渐变」语义，文案同步重写。
            g.row(NeovideCursorBundle.message("settings.row.cursorGradient"), row -> {
                bindCheck(row, () -> pending.rgbGradient,
                        v -> pending.rgbGradient = v);
                row.rowComment(TAG_COLOR + W_CURSOR_GRADIENT, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            return kotlin.Unit.INSTANCE;
        });
    }

    /** C2. 辉光 —— 围绕光标矩形的光晕。「辉光颜色」不在这里，在标签 2（颜色）。 */
    private void buildGlowGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.glow"), true, g -> {
            g.row(NeovideCursorBundle.message("settings.row.enableGlow"), row -> {
                row.topGap(TopGap.SMALL);
                bindCheck(row, () -> pending.useShadow, v -> {
                    pending.useShadow = v;
                    shadowOn.set(v);
                });
                return kotlin.Unit.INSTANCE;
            });

            // 【0.9.105 迁走】「辉光颜色」这一行现在在 buildColorGroup（标签 2）。
            // 留在本组会让「改颜色」这件事分散在两个标签页里。
            // shadowColorPanel 的创建 / 监听没有丢：只是换了个组构建它。
            // 本组下面三项的 enabledIf(shadowOn) 与它仍然是同一个属性对象，联动同步。
            g.row(NeovideCursorBundle.message("settings.row.glowOpacity"), row -> {
                addSlider(row, specOf("glowOpacity"), shadowOn);
                return kotlin.Unit.INSTANCE;
            });

            g.row(NeovideCursorBundle.message("settings.row.glowLayers"), row -> {
                addSlider(row, specOf("glowLayers"), shadowOn);
                row.rowComment(W_GLOW_LAYERS, COMMENT, NO_LINK).enabledIf(shadowOn);
                return kotlin.Unit.INSTANCE;
            });

            g.row(NeovideCursorBundle.message("settings.row.glowSharpness"), row -> {
                addSlider(row, specOf("shadowBlurFactor"), shadowOn);
                row.rowComment(W_SHADOW_BLUR, COMMENT, NO_LINK).enabledIf(shadowOn);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * C3. 光标尺寸（宽度 / 高度）—— 只管「光标这个矩形多大」。
     *
     * <p>【0.9.105 拆分】原方法叫 {@code buildCursorGroup}，把「尺寸」和
     * 「光标渐变」放在同一组。分标签后「光标渐变」是颜色语义，搬去标签 2
     * （{@link #buildColorGroup}）。
     *
     * <p>【P11 面板重构 2026-10-31】本组从「页面底部独立一组」改为
     * <b>嵌到预览窗右侧的子面板</b>：用户原话「光标尺寸颜色效果可以放到动画预览窗口旁边，
     * 能放开，左移窗口就行了」。方法名随之从 {@code buildCursorSizeGroup} 改为
     * {@code buildCursorSizeBlock}（它不再是页级的一个组，而是预览行里的一个块）。
     *
     * <p>【组名修正】原名「光标（尺寸 / 颜色效果）」里的「颜色效果」从 0.9.105 起就是空的
     * （那一项已迁去颜色页），属于 CLAUDE.md §十 点名的「组名与内容不符」，本次改为「光标尺寸」。
     *
     * <p>这两项都是<b>持久配置</b>，不随动画预设变化。
     */
    private void buildCursorSizeBlock(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.cursorSize"), true, cur -> {
            cur.row(NeovideCursorBundle.message("settings.row.cursorWidth"), row -> {
                // 【0.9.59】0 的语义取消 —— 用户反馈「0 光标不变，实际 2px」，
                // 那个档位看不出区别。改成纯 1-5px。
                addSlider(row, specOf("cursorWidthPx"), null);
                row.rowComment(TAG_GLOBAL
                                + NeovideCursorBundle.message("settings.comment.cursorWidth"),
                        COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            // 【0.9.105 迁走】「光标渐变（上下深浅）」这一行现在在 buildColorGroup。

            cur.row(NeovideCursorBundle.message("settings.row.cursorHeight"), row -> {
                addSlider(row, specOf("cursorHeightRatio"), null);
                row.rowComment(TAG_GLOBAL
                                + NeovideCursorBundle.message("settings.comment.cursorHeight"),
                        COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /** B. 淡出 —— 辉光停止后柔和熄灭。两项时长受「辉光淡出」联动置灰。 */
    private void buildFadeGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.fade"), true, g -> {
            g.row(NeovideCursorBundle.message("settings.row.glowFade"), row -> {
                row.topGap(TopGap.SMALL);
                bindCheck(row, () -> pending.overlayFadeOut, v -> {
                    pending.overlayFadeOut = v;
                    fadeOn.set(v);
                });
                return kotlin.Unit.INSTANCE;
            });

            g.row(NeovideCursorBundle.message("settings.row.fadeHold"), row -> {
                addSlider(row, specOf("cursorDisappearDelay"), fadeOn);
                row.rowComment(W_FADE_OFF, COMMENT, NO_LINK).enabledIf(fadeOn);
                return kotlin.Unit.INSTANCE;
            });

            g.row(NeovideCursorBundle.message("settings.row.fadeDuration"), row -> {
                addSlider(row, specOf("cursorFadeOutDuration"), fadeOn);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * G. 实验性 —— 目前只有「拖尾渲染模式」一项。
     *
     * <p>残影模式从「总开关组」拆到这里，并明确标注「官方不建议使用」。
     * 理由：AfterimageTrail 是单条历史轨迹模型，多光标只跟主光标；
     * 且掉帧时残影稀疏、观感与弹簧模式差异大，容易让人误以为是 bug。
     *
     * <p>【P11 面板重构 2026-10-31】折叠组改平铺（用户原话「特殊和调试改控件」，
     * 二次确认为「折叠组改平铺」）。警示文案<b>不删</b>：组名里的「官方不建议使用」
     * 与组内那条 ⚠ 说明都保留，只是不再需要先点开。
     */
    private void buildExperimentalGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.experimental"), true, g -> {
            g.row(NeovideCursorBundle.message("settings.row.renderMode"), row -> {
                Cell<com.intellij.openapi.ui.ComboBox<String>> cell = ComboBoxKt.bindItem(
                        row.comboBox(MODE_ITEMS, null),
                        new MutableProperty<String>() {
                            @Override public String get() { return modeText(pending.trailMode); }
                            @Override public void set(String v) { pending.trailMode = textToMode(v); }
                        });
                com.intellij.openapi.ui.ComboBox<String> box = cell.getComponent();
                trailModeCombo = box;
                box.addActionListener(e -> {
                    springMode.set(isSpringText(box.getSelectedItem()));
                    syncCrossTrailSizeEnabled();
                });
                return kotlin.Unit.INSTANCE;
            });
            g.row("", row -> {
                row.rowComment(
                        NeovideCursorBundle.message("settings.comment.renderModeWarning"),
                        COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    /**
     * F. 高级（诊断）—— 平铺（P11 起不再折叠）。
     *
     * <p>从 Tools 菜单挪进来（0.9.6 / M1）：菜单只留 3 项，诊断属于「偶尔用一次」
     * 的高级项。注意「性能诊断」<b>不持久化</b> —— 所以也不参与 isModified()：
     * 勾选后点「应用」才生效，重启即失效。「诊断日志」则写进 State，会持久化。
     *
     * <p>【P11 面板重构 2026-10-31】折叠组改平铺。这一页只有两个复选框，
     * 折叠只是多一次点击。
     */
    private void buildDiagGroup(Panel panel) {
        panel.group(NeovideCursorBundle.message("settings.group.diag"), true, g -> {
            g.row(NeovideCursorBundle.message("settings.row.paintDiag"), row -> {
                row.topGap(TopGap.SMALL);
                // 【0.9.88 修复：不能用 bindCheck】
                //
                // 原来这里是 `bindCheck(row, () -> paintDiag, v -> paintDiag = v)`。
                // `bindSelected` 会让控件成为 JBPanel 的**绑定控件**，于是它参与
                // `isModified()` —— 点一下「性能诊断」，设置面板就显示「有未保存改动」，
                // 进而触发自动派生「XX 副本」。
                //
                // 但 paintDiag **不是 State 字段**（不持久化，只活在面板里），
                // 它本该是「调试开关」而不是「配置项」。本方法开头的 javadoc
                // 早就写着「不参与 isModified()」—— 代码与注释矛盾了。
                // （原文在这里写死了一个行号，行号会随重构漂移，2026-10-31 已删掉。）
                //
                // 修法：用**原生复选框**（row.checkBox 直接拿组件，不调 bindSelected），
                // 自己监听状态变化。这样它不在绑定控件表里，isModified() 看不到它。
                //
                // 为什么仍然保留 paintDiagCheck 字段：换了预设后要能把勾选状态复原，
                // 否则「停止重绘」会在用户不知情时被重置（那是 T3-2 修过的回归）。
                paintDiagCheck = row.checkBox("").getComponent();
                paintDiagCheck.setSelected(paintDiag);
                // 【捕获局部变量，不读字段】（2026-10-31）disposeUIResources() 现在会把
                // paintDiagCheck 置 null（P-M-11）。监听器若解引用字段，理论上存在一条
                // 「dispose 之后仍收到 ItemEvent」的 NPE 路径。控件自己就在事件源里，
                // 用 e.getSource() 语义完全等价，且与 trailModeCombo 的写法一致。
                paintDiagCheck.addItemListener(e ->
                        paintDiag = ((javax.swing.AbstractButton) e.getSource()).isSelected());
                row.rowComment(W_PAINT_DIAG, COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });

            // 诊断日志开关 —— 必须【独立一行】。
            //
            // 曾经把它塞进上面「性能诊断」那一行，结果两行 label 不匹配：
            // 行标题写着「性能诊断（跳过重绘，只跑计算）」，下面却有两个复选框，
            // 用户看到「诊断那里怎么两个框框」。
            g.row(NeovideCursorBundle.message("settings.row.diagLogging"), row -> {
                row.bottomGap(BottomGap.SMALL);
                bindCheck(row, () -> pending.diagLogging, v -> pending.diagLogging = v);
                row.rowComment(
                        NeovideCursorBundle.message("settings.comment.diagLogging"),
                        COMMENT, NO_LINK);
                return kotlin.Unit.INSTANCE;
            });
            return kotlin.Unit.INSTANCE;
        });
    }

    // ==================== 滑块构建（缺陷 1 + 缺陷 2 + 吸附 + 输入框）====================

    /**
     * 建一条「滑块 → 输入框 → 数值标签」的 row，并接进双向绑定。
     *
     * <p><b>三列的先后【必须】是 滑块 → 输入框 → 标签</b>（契约 §6.7）：
     * {@code DialogPanel} 的 apply 回调表是 {@code LinkedHashMap}（javap 实证），
     * 因此回调按<b>构建顺序</b>执行。输入框必须<b>最后</b>写 {@code pending} ——
     * 否则用户键入的精确值会被滑块的吸附值覆盖（实测 A-4 的 A/B 段：333 被 350 覆盖）。
     * <b>调换这三行的顺序就是静默的数据丢失。</b>
     *
     * @param spec      刻度表里的一项
     * @param enabledIf 联动置灰属性，可为 null
     */
    private Cell<JSlider> addSlider(Row row, SliderSpec spec, GraphProperty<Boolean> enabledIf) {
        SliderBinding b = new SliderBinding(spec);

        // ---- 1) 滑块（必须最先建）----
        Cell<JSlider> cell = row.slider(spec.min, spec.max, spec.step, spec.step);  // minor == major
        b.slider = cell.getComponent();
        // 吸附开关：拖动只落在刻度上（契约 §1.4；paintTicks=false 不影响吸附）
        b.slider.setSnapToTicks(true);
        // 【P-L-9】DSL 的 slider() 不设初值，JSlider 默认停在 50 —— 平台若只调
        // createPanel 不调 reset（buildSearchableOptions 的后台路径），控件会与 pending 脱节。
        // 这里按 pending 显式初始化；此刻 ChangeListener 还没挂（见下方「修法 1」），无副作用。
        b.slider.setValue(snapToTick(spec.readTick.applyAsInt(pending),
                spec.min, spec.max, spec.step));

        // ---- 2) 缺陷 2 的修法：只给 min / mid / max 三个关键刻度（契约 §2.2）----
        // labelTable 的条目数 = (max-min)/majorTickSpacing + 1，原来是 51 / 101 / 201 条 → 挤成一团。
        Map<Integer, JComponent> marks = new LinkedHashMap<>();
        marks.put(spec.min, new JLabel(spec.tickText.apply(spec.min)));
        int mid = spec.min + ((spec.max - spec.min) / 2 / spec.step) * spec.step;   // 必须对齐到 step
        if (mid > spec.min && mid < spec.max) {
            marks.put(mid, new JLabel(spec.tickText.apply(mid)));
        }
        marks.put(spec.max, new JLabel(spec.tickText.apply(spec.max)));
        SliderKt.labelTable(cell, marks);
        // labelTable 内部是 new Hashtable + setLabelTable，【不会】替你打开 paintLabels → 必须显式设置
        b.slider.setPaintLabels(true);
        b.slider.setPaintTicks(false);     // 不画刻度线，只保留 label 的位置语义

        // ---- 3) 输入框（必须建在滑块【之后】）----
        Cell<JBTextField> tf = row.intTextField(
                new IntRange(spec.min, spec.max), spec.readTick.applyAsInt(pending));
        b.textField = tf.getComponent();
        TextFieldKt.bindIntText(tf,
                // getter 返回【精确值】，不 snap：用户键入的 333 必须原样进 pending
                (Function0<Integer>) () -> spec.readTick.applyAsInt(pending),
                (Function1<Integer, kotlin.Unit>) v -> {
                    spec.writeTick.accept(pending, v);
                    refreshDerivedHints();
                    return kotlin.Unit.INSTANCE;
                });
        b.textField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { onTextEdited(b); }
            @Override public void removeUpdate(DocumentEvent e) { onTextEdited(b); }
            @Override public void changedUpdate(DocumentEvent e) { onTextEdited(b); }
        });
        // 契约 §6.5：失焦才做 clamp + 回写（键入过程中不 clamp，否则 999 会被改成 500 打不下去）
        b.textField.addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { normalizeTextField(b); }
        });

        // ---- 4) 右侧数值标签 ----
        JLabel valueLabel = new JLabel(spec.valueText.apply(this, spec.readTick.applyAsInt(pending)));
        b.valueLabel = valueLabel;
        Cell<JLabel> labelCell = row.cell(valueLabel);

        // ---- 修法 3：getter 返回【吸附后的】 pending（防 B-2）----
        SliderKt.bindValue(cell,
                (Function0<Integer>) () -> snapToTick(spec.readTick.applyAsInt(pending),
                        spec.min, spec.max, spec.step),
                (Function1<Integer, kotlin.Unit>) v -> {
                    spec.writeTick.accept(pending, v);
                    refreshDerivedHints();
                    return kotlin.Unit.INSTANCE;
                });

        // ---- 修法 1：显式 ChangeListener（缺陷 1 的直接修复）----
        // 用 JSlider 的 ChangeListener（不是 ItemListener）。吸附开启后一次 setValue 可能
        // 触发 2 次 ChangeEvent（实测 [100, 100]），因此监听器必须幂等 —— 它只写「当前值」。
        b.slider.addChangeListener(e -> {
            if (syncingControls) {
                return;                                  // 程序化回灌，不回写
            }
            int v = b.slider.getValue();                 // 已被 JSlider 吸附过
            spec.writeTick.accept(pending, v);           // ① 写 pending（脏标记需要）
            // 【P-L-7】写 pending 之后的界面刷新包一层：中途抛出会停在
            // 「数据已改、界面半更新」的混合态。当前没有已知抛点，属结构性防护。
            try {
                valueLabel.setText(spec.valueText.apply(this, v));   // ② 右侧标签实时跟随 ← 缺陷 1
                syncTextFieldIfDifferent(b, v);              // ③ 输入框文字同步
                refreshDerivedHints();
                // ④ 预设下拉的显示必须跟着变（t7 / R-02）。
                //    pending 一变，原先匹配上的预设就可能不再匹配 → 必须重算，
                //    否则下拉继续显示「原版粉色」，而实际值早已不是它（显示层撒谎）。
                refreshPresetDisplay();
            } catch (Throwable t) {
                LOG.warn("neovide-cursor: 滑块刷新失败（pending 已写入 " + v + "）", t);
            }
        });

        if (enabledIf != null) {
            cell.enabledIf(enabledIf);
            tf.enabledIf(enabledIf);
            labelCell.enabledIf(enabledIf);
        }

        // 【按 SPECS 索引插入，而不是简单 append】
        //
        // 视觉顺序（按职责分组）与索引顺序（探针契约）是两件事：
        //   · 视觉：单行组在前（9,10），多行组在后（6,7,8）
        //   · 索引：0..5, 6, 7, 8, 9, 10
        //
        // 探针 Probe4Bugs / VerifyPanel 的 SLIDER_NAMES / SLIDER_TARGET /
        // tickOf(index) 全按索引硬编码，slidersForProbe() 也按 bindings 顺序返回。
        // 若直接 append，索引就错位了 —— 表现为「拖动滑块 6，校验的是 tickOf(6)」。
        int specIndex = indexOfSpec(spec);
        int insertAt = bindings.size();
        for (int i = 0; i < bindings.size(); i++) {
            if (indexOfSpec(bindings.get(i).spec) > specIndex) {
                insertAt = i;
                break;
            }
        }
        bindings.add(insertAt, b);
        return cell;
    }

    /**
     * 按 <b>key</b> 取刻度表里的一项 —— 取代 `SPECS[数字]` 这种硬编码下标。
     *
     * <p><b>为什么必须去掉数字下标</b>：原来写的是 {@code SPECS[11]} / {@code SPECS[12]}
     * 这类硬编码下标，一旦有人在数组中间插入一项，它后面所有下标全部偏移，
     * 而<b>编译期毫无提示</b>。
     * 症状会是「拖 A 滑块，B 参数变了」这种极难定位的错。
     *
     * <p><b>为什么用 key 而不是常量（如 SPEC_CURSOR_WIDTH = 11）</b>：
     * 常量仍然要人工数下标，插项时照样得改；key 是字符串，与数组位置完全解耦。
     *
     * <p><b>写错 key 会怎样</b>：这里直接抛 {@link IllegalStateException}，
     * 面板构建时立刻炸 —— 而不是静默返回一个错误刻度。<b>宁可启动失败，也不要静默错位。</b>
     * 另外 {@code VAddSetting} 的 A-1/A-2 会在门禁里先抓到这类拼写问题。
     */
    private static SliderSpec specOf(String key) {
        for (SliderSpec s : SPECS) {
            if (s.key.equals(key)) {
                return s;
            }
        }
        throw new IllegalStateException(
                "SPECS 里没有 key=\"" + key + "\" 的刻度项 —— 检查拼写，或确认它已加入 SPECS 数组");
    }

    /** SPECS 数组里某 spec 的下标；找不到返回 Integer.MAX_VALUE（排最后） */
    private static int indexOfSpec(SliderSpec spec) {
        for (int i = 0; i < SPECS.length; i++) {
            if (SPECS[i] == spec) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    /**
     * 把任意原始值<b>吸附</b>到最近刻度，并 <b>clamp</b> 到 {@code [min, max]}。
     *
     * <p>它【必须】同时做两件事：
     * <ul>
     *   <li><b>clamp</b>：越界输入（如 XML 里被手改成 9999）不能进滑块；</li>
     *   <li><b>吸附</b>：抹平「精确值 vs 刻度值」的差异 —— 只 clamp 不吸附时，
     *       {@code pending=333} / 滑块显示 {@code 350} 会让 {@code isModified()} 恒真（B-2）。</li>
     * </ul>
     * {@code Math.round} 对 .5 向上，与 {@code JSlider} 的 tick 吸附规则一致
     * （契约 §1.3.1 的样本：333→350 / 37→50 / -9→0 / 9999→500 / 25→50）。
     */
    static int snapToTick(int raw, int min, int max, int step) {
        int clamped = Math.max(min, Math.min(max, raw));
        int k = Math.round((float) (clamped - min) / step);
        return Math.max(min, Math.min(max, min + k * step));
    }

    // ==================== 双向同步（契约 §6.4 / §6.5）====================

    /** 方向 1：滑块 → 输入框。只改文字，不碰 pending。 */
    private void syncTextFieldIfDifferent(SliderBinding b, int v) {
        boolean prevSync = syncingControls;      // 【P-M-9】保存前值，嵌套时不清掉外层
        syncingControls = true;
        try {
            String txt = String.valueOf(v);
            if (!txt.equals(b.textField.getText())) {
                b.textField.setText(txt);
            }
        } finally {
            syncingControls = prevSync;
        }
    }

    /**
     * 方向 2：输入框 → 滑块位置 + <b>量程内立即写 pending</b>（2026-11-01 BUG-A 之后的语义）。
     *
     * <p>历史：原来这里只挪滑块，pending 一律交给 {@code apply()} 写。
     * 现在改成「键入即写（仅量程内）」，理由见方法内 BUG-A 那段注释；
     * apply 仍以组件文本为准（平台 {@code CellImpl.bind} 的 onApply），两边不冲突：
     * 键入写一次、apply 再写一次同一个值。
     */
    private void onTextEdited(SliderBinding b) {
        if (syncingControls) {
            return;
        }
        String t = b.textField.getText();
        if (t == null || !t.trim().matches("-?\\d+")) {
            return;                                   // 非数字：什么都不做
        }
        int v;
        try {
            v = Integer.parseInt(t.trim());
        } catch (NumberFormatException ex) {
            return;
        }
        boolean prevSync = syncingControls;      // 【P-M-9】保存前值
        syncingControls = true;
        try {
            int snapped = snapToTick(v, b.spec.min, b.spec.max, b.spec.step);
            if (b.slider.getValue() != snapped) {
                b.slider.setValue(snapped);
            }
        } finally {
            syncingControls = prevSync;
        }
        // 标签显示【用户输入】而不是滑块值（契约 §6.1 / B-2b）
        b.valueLabel.setText(b.spec.valueText.apply(this, v));

        // ==================== 【2026-11-01 修 BUG-A】量程内立即写 pending + 刷预览 ====================
        //
        // 原来这里<b>不写 pending</b>，只在 apply() 时由平台的 onApply 统一写回。
        // 后果不是「存不下来」（apply 那条路一直是通的，ProbeSettingsV2 S6 早就守着），
        // 而是<b>时机</b>：
        //   · 预览窗只跟 pending 走（refreshPreviews 把 pending 推给 previewConfig）；
        //   · 拖滑块 → ChangeListener → refreshPresetDisplay → afterPendingEdited
        //     → refreshPreviews，预览实时变；
        //   · 在输入框里键入 → 只挪滑块和标签，pending 不变 → 预览一动不动。
        // 同一张面板上两种输入两种观感，用户原话就是「数字输入没效果」。
        //
        // 现在键入即写 pending（仅量程内），与滑块的观感对齐。
        // 越界值<b>仍然不写</b>：apply() 的 getValidatedIntValue 会拒绝越界
        // （ProbeSettingsV2 S8 的既有契约），这里也不该把 9999 灌进 pending。
        if (v >= b.spec.min && v <= b.spec.max) {
            b.spec.writeTick.accept(pending, v);
        }
        // 【P-L-7 同构】写 pending 之后的界面刷新包一层：中途抛出会停在
        // 「数据已改、界面半更新」的混合态。滑块路径（addSlider 的 ChangeListener）
        // 一直是这么做的，键入路径原来裸奔 —— 2026-11-01 代码审查 M-4 指出后补齐。
        try {
            refreshDerivedHints();
            // t7 / R-02：预设下拉按「用户输入值覆盖 pending 后」的视图匹配。
            // 量程内时 pending 已经等于该值（上面刚写），这里再算一次是为了
            // 越界值（不写 pending）也给出正确的<b>显示</b>。
            //
            // 【为什么不直接换 refreshPresetDisplay()】
            // 那会走 afterPendingEdited() → 在每一次按键上派生/更新「XX 副本」。
            // 键入是中间态（"1"→"12"→"125"），中途派生副本属于用户没要求的副作用；
            // 而 apply() 末尾本来就会调 afterPendingEdited()，最终状态完全一致。
            // 代价：键入后、apply 前切换预设，键入的中间值会丢（apply 前本来就不落任何东西）。
            refreshPresetDisplayForInput(b, v);
            // BUG-A 的直接修法：把新 pending 推给三个预览窗（与滑块路径同一终点）。
            refreshPreviews();
        } catch (Throwable ex) {
            LOG.warn("neovide-cursor: 输入框刷新失败（pending 已写入 " + v + "）", ex);
        }
    }

    /** 契约 §6.5：失焦规整 —— 非法回滚、越界 clamp 后写回 pending。 */
    private void normalizeTextField(SliderBinding b) {
        String t = b.textField.getText();
        int v = b.spec.readTick.applyAsInt(pending);
        if (t != null && t.trim().matches("-?\\d+")) {
            try {
                v = Integer.parseInt(t.trim());
            } catch (NumberFormatException ignored) {
                // 保持 pending 现值
            }
        }
        int clamped = Math.max(b.spec.min, Math.min(b.spec.max, v));
        boolean prevSync = syncingControls;      // 【P-M-9】保存前值
        syncingControls = true;
        try {
            b.textField.setText(String.valueOf(clamped));
            b.slider.setValue(snapToTick(clamped, b.spec.min, b.spec.max, b.spec.step));
        } finally {
            syncingControls = prevSync;
        }
        b.spec.writeTick.accept(pending, clamped);
        b.valueLabel.setText(b.spec.valueText.apply(this, clamped));
        refreshDerivedHints();
        refreshPresetDisplay();      // t7 / R-02：失焦规整也会改 pending，下拉必须重算
    }

    /**
     * 把 {@code pending} 灌进全部控件（reset / 预设应用 / 预设恢复共用）。
     *
     * <p><b>两个抑制标志必须同生同死</b>：
     * <ul>
     *   <li>{@code syncingControls} —— 控件监听器不回写；</li>
     *   <li>{@code suppressDerive} —— 本方法末尾的 {@code refreshPresetDisplay()}
     *       会走到 {@code afterPendingEdited()}，那是「程序化回灌」而不是「用户编辑」，
     *       绝不能在那里自动派生副本（否则 reset() 装载历史配置就会凭空多出副本，
     *       isModified() 恒为真 —— V11-3c / U13 各抓到过一次）。</li>
     * </ul>
     *
     * <p><b>为什么放在这里而不是三个调用点各写一遍</b>：之前放在调用点，
     * 漏掉了 {@code reset()} 末尾这一次，同一个 bug 复发。放进方法内部后，
     * 任何调用路径都自动受保护。
     *
     * <p><b>为什么用一个 try/finally 而不是两个</b>：两个 finally 时，
     * 第一段抛异常会让第二段也被跳过，{@code suppressDerive} 就永久卡在 true ——
     * 此后所有编辑都不再派生副本，而且没有任何报错。一个 finally 里同时恢复才安全。
     */
    private void syncAllControlsFromPending() {
        boolean prevSuppress = suppressDerive;
        boolean prevSync = syncingControls;      // 【P-M-9】syncingControls 也要保存前值
        suppressDerive = true;
        syncingControls = true;
        try {
            // ---- ① 复选框 / 下拉 / 联动属性 ----
            //
            // 【2026-10-22 团队审查的 F1/F4 —— 这是三个已报 bug 的共同根因】
            // 本方法原来只回灌「滑块 + ColorPanel + 提示」，漏掉了：
            //   · 6 个复选框（enabled / hideNativeCaret / alwaysHighFps /
            //     overlayFadeOut / useShadow / 性能诊断）
            //   · trailModeCombo 下拉
            //   · 3 个 GraphProperty（springMode / shadowOn / fadeOn）→ 控件置灰状态
            //
            // 后果：切到自定义预设后，那 6 个字段的【控件】仍是旧值，
            // apply() 时被陈旧控件值反冲回去 → 19 字段快照实际只存住 13 个。
            // 而且辉光/淡出的复选框不跟着变 → 用户看到「恢复预设没用」「切换预设辉光不回来」。
            //
            // super.reset() 走 DialogPanel 自己的回调表（全部绑定控件，含复选框与下拉），
            // 这是平台提供的完整回灌路径 —— 自己再手写一份必然漏。
            super.reset();
            // GraphProperty 不在 DialogPanel 的绑定表里，必须单独刷
            graphReset(pending);

            // ---- ② 非绑定控件：滑块三件套 + ColorPanel ----
            for (SliderBinding b : bindings) {
                int exact = b.spec.readTick.applyAsInt(pending);
                int snapped = snapToTick(exact, b.spec.min, b.spec.max, b.spec.step);
                if (b.slider.getValue() != snapped) {
                    b.slider.setValue(snapped);
                }
                String txt = String.valueOf(exact);
                if (!txt.equals(b.textField.getText())) {
                    b.textField.setText(txt);
                }
                b.valueLabel.setText(b.spec.valueText.apply(this, exact));
            }
            // 颜色面板：State → 控件（三个方向的同步统一走 ColorPanelBinding）
            colorBindings.pullAll(pending);

            // ---- ③ 派生显示 ----
            refreshDerivedHints();
            refreshPresetDisplay();
        } finally {
            syncingControls = prevSync;         // 【P-M-9】恢复前值，嵌套时不清掉外层
            suppressDerive = prevSuppress;      // ← 同一个 finally 里恢复，异常时也不会漏
            // reset() / 切预设 / apply() 之后也要刷预览 ——
            // syncingControls 已复位，refreshPreviews 里改控件不会造成回环。
            refreshPreviews();
        }
    }

    // ==================== 预设（契约 §5.7 / §8.6）====================

    /**
     * 动画预设被选中。<b>只写 {@code pending}，绝不直接写 state / CONFIG</b>。
     *
     * <p><b>0.9.9 起下拉里有两类项</b>：
     * <ul>
     *   <li>下标 {@code < ANIM_PRESETS.length} → <b>内置预设</b>（永久只读，写
     *       {@code SettingsField.PRESET_FIELDS} 的全部 13 项预设字段）；</li>
     *   <li>下标 {@code >= ANIM_PRESETS.length} → <b>自定义预设</b>（恢复它的<b>全参数快照</b>）。</li>
     * </ul>
     *
     * <p>选内置预设时会把 {@code animCustomName} 清空 —— 于是此后任何参数改动都会
     * 重新派生一份新副本（见 {@link #afterPendingEdited()}），内置那份永远不被污染。
     */
    private void onAnimPresetPicked() {
        if (syncingControls || animPresetCombo == null) {
            return;
        }
        int idx = animPresetCombo.getSelectedIndex();
        if (idx < 0) {
            refreshPresetDisplay();
            return;
        }
        if (idx < CursorPresets.ANIM_PRESETS.length) {
            // 内置预设：写【全部】预设字段（含辉光/淡出开关）
            // 【为什么不再是「只写 6 个动画字段」】那套正交性判据成立于「预设只描述动画」，
            // 但用户要的是「预设 = 一整套观感」，且「纯平滑输入」必须能关辉光。
            // 颜色两个 HEX 仍然不碰（颜色预设独立，这是真正需要正交的部分）。
            applyAnimPresetFields(pending, CursorPresets.ANIM_PRESETS[idx]);
            animBaseIdx = idx;
            pending.animPresetBase = idx;
            pending.animCustomName = "";
        } else {
            java.util.List<CustomPresets.Entry> entries =
                    CustomPresets
                            .parse(pending.customAnimPresets);
            int ci = idx - CursorPresets.ANIM_PRESETS.length;
            if (ci < 0 || ci >= entries.size()) {
                refreshPresetDisplay();
                return;
            }
            CustomPresets.Entry e = entries.get(ci);
            // 【BLOCKER 修复：必须用 restoreSkipping，不能用 restore】
            //
            // 自定义预设快照存的是全部字段，其中包含 4 个「运行环境开关」：
            //   enabled / hideNativeCaret / trailMode / alwaysHighFps
            //
            // 直接 restore 的后果（审查实测确认）：
            //   · 快照里 enabled=false → 选中该预设并应用 → **整个插件被关掉**
            //   · hideNativeCaret 被改写 → 触发 IDEA 配色方案 CARET_COLOR 的
            //     不可逆落盘副作用
            //
            // 而 Tools 菜单那条路径（CursorPresetApplier）早已用 restoreSkipping 修过。
            // 两条路径语义必须一致，否则「菜单切预设安全、面板切预设危险」。
            // 【runtimeSwitch 重构】跳过清单已搬进字段自身（f.runtimeSwitch），
            // 调用方不再传数组，两条路径也不可能再各自维护一份。
            SettingsField.RestoreReport report =
                    SettingsField.restoreSkippingReported(pending, e.snapshot);
            int applied = report.applied;
            // 【P-H-3，2026-10-31 第 3 批审查】applied == 0 = 这条快照一个字段都解不出来
            // （整条损坏）。此时若照写 animCustomName，下拉会显示「已切换到 X」，
            // 而实际一个参数都没变 —— 显示层撒谎。
            // 参照实现是 CursorPresetApplier:120-145（Tools 菜单那条路径早就这样处理），
            // 两条路径语义必须一致。
            //
            // 【不要顺手把 0 < applied < total 也判成失败】那是文档化的向后兼容：
            // 旧版本存的预设天然缺新字段，缺键保持当前值是对的。只有「一个都解不出」
            // 才说明数据坏了。
            if (applied == 0) {
                showUserNotice(PRESET_BROKEN_TITLE,
                        NeovideCursorBundle.message("settings.dialog.presetBroken.message",
                                e.name,
                                NeovideCursorBundle.message(
                                        "settings.dialog.presetBroken.noFields")), false);
                // 【必须抑制派生（审查 M-1）】refreshPresetDisplay() 第一件事是
                // afterPendingEdited()。如果此刻 pending 已经偏离基准（例如用户先改了
                // 参数、原预设又被删），它会派生出一个「X 副本」——
                // 与上面刚说的「当前设置保持不变」自相矛盾。这里只是把下拉拉回真实状态。
                boolean prevSuppress = suppressDerive;
                suppressDerive = true;
                try {
                    refreshPresetDisplay();
                } finally {
                    suppressDerive = prevSuppress;
                }
                return;
            }
            // 【P-M-5 / U-1，2026-10-31 校验下沉】快照里的数值**已经由下沉层夹回**：
            // SettingsField.decode 现在按字段自己的区间夹取（与 loadState 同一份区间）。
            // 面板不再自己遍历 SPECS 算第二遍 —— 这里只消费它返回的报告：
            //   ① 有字段被夹回 → 自愈回写快照 + 给用户一行提示；
            //   ② 「夹了哪些」由唯一一层判定，两条入口（面板 / Tools）不可能给出不同答案。
            //
            // 自愈回写的理由不变（2026-10-31 审查实测）：不回写的话，用户在这个坏预设上
            // **每点一次下拉就弹一次模态警告**，直到他手动拖一次滑块。
            // 「站在自定义预设上编辑 → 快照实时保存」本来就是这条路径的既定语义，
            // 而夹回正是一次由用户操作引起的编辑。三参 put 会保留父引用。
            if (!report.clamped.isEmpty()) {
                pending.customAnimPresets = CustomPresets.put(
                        pending.customAnimPresets, e.name, SettingsField.snapshot(pending));
            }
            reportClampedNumerics(e.name, report.clamped);
            pending.animCustomName = e.name;
        }
        syncAllControlsFromPending();
    }

    /**
     * 颜色预设被选中。
     *
     * <p><b>与动画预设正交</b>：不碰任何时长 / 拉伸 / 辉光字段（硬判据）。
     *
     * <p><b>当前（@verified 2026-12-02）</b>：只写两个 HEX + {@code colorPresetBase} /
     * {@code colorCustomName}，<b>不写</b> {@code rgbGradient}（0.9.88 起删除）。
     * 彩虹由 {@code CaretAnimator.resolveRgbWash()} 从「当前颜色匹配哪个预设」反推；
     * {@code rgbGradient} 是独立的「光标渐变（双拼）」开关，颜色预设无权改写它。
     *
     * <p><b>历史 · 0.9.75~0.9.85</b>：当时 rgbGradient 表示「走不走色相循环」，
     * 所以选彩虹置 true、选其余置 false；0.9.85 改语义后这段写入被 0.9.88 删除。
     */
    private void onColorPresetPicked() {
        if (syncingControls || colorPresetCombo == null) {
            return;
        }
        int idx = colorPresetCombo.getSelectedIndex();
        if (idx < 0) {
            refreshPresetDisplay();
            return;
        }
        if (idx < CursorPresets.COLOR_PRESETS.length) {
            // 内置颜色预设：写两个 HEX，并把「基准」记下来
            CursorPresets.ColorPreset p = CursorPresets.COLOR_PRESETS[idx];
            pending.tailColor = p.tailColor();
            pending.shadowColor = p.shadowColor();
            pending.colorPresetBase = idx;
            pending.colorCustomName = "";
        } else {
            // 自定义颜色预设，或末项「自定义颜色」（它不是可选项）
            java.util.List<CustomPresets.Entry> entries =
                    CustomPresets.parse(pending.customColorPresets);
            int ci = idx - CursorPresets.COLOR_PRESETS.length;
            if (ci < 0 || ci >= entries.size()) {
                refreshPresetDisplay();          // 末项「自定义颜色」：只刷新，不写字段
                return;
            }
            CustomPresets.Entry e = entries.get(ci);
            // 【P-M-6 / P-M-3，2026-10-31】颜色快照走的是**另一份**编解码实现
            // （CursorPresets.parseColorSnapshot），它只判「两个键都在」，不校验 HEX；
            // 而动画快照那条路（SettingsField.decode 的 HEX 分支）有 isValidHexColor。
            // 同一类数据两条入口、一条设防一条不设防 —— 这里补上，且复用的就是那个函数。
            //
            // 失败时**不写半套颜色**，并按 P-H-3 已经建立好的范式处置：
            // 提示用户 + 抑制派生 + 把下拉拉回真实状态（否则「点了没反应」也算静默）。
            ColorSnapshotFailure colorError = applyColorSnapshot(pending, e);
            if (colorError != null) {
                LOG.warn("neovide-cursor: 颜色预设「" + e.name + "」"
                        + colorFailureLogReason(colorError) + "，本次切换已取消");
                showUserNotice(PRESET_BROKEN_TITLE,
                        NeovideCursorBundle.message("settings.dialog.colorPresetBroken.message",
                                e.name, colorFailureUserReason(colorError)), false);
                boolean prevSuppress = suppressDerive;
                suppressDerive = true;
                try {
                    refreshPresetDisplay();
                } finally {
                    suppressDerive = prevSuppress;
                }
                return;
            }
            pending.colorCustomName = e.name;
        }
        // 【0.9.88 删除：不再写 rgbGradient】
        // 用户的光标渐变开关不该被颜色预设改写（详见 CursorPresetApplier 同一处说明）。
        // 彩虹靠 resolveRgbWash() 从预设反推，不需要这个字段参与。
        syncAllControlsFromPending();
    }

    /**
     * ColorPanel 变更回调（t7 / R-02 的第 4 处入口）。
     *
     * <p>ColorPanel <b>不是</b> {@code DialogPanel} 的绑定控件 —— 用户选色时它只改自己的
     * 内部状态，{@code pending} 要等 {@code apply()} 才回读。因此这里要先把颜色同步进
     * {@code pending}（只同步这两个 HEX，不碰别的字段），再重算「当前预设」，
     * 否则用户换完颜色、下拉还显示原来的颜色预设。
     *
     * <p>{@link #refreshPresetDisplay()} 自身在 {@code syncingControls} 保护下，
     * 且 {@code setSelectedIndex} 触发的 actionPerformed 会被 {@code onColorPresetPicked()}
     * 的 {@code syncingControls} 早退挡住 —— 无回环。
     */
    private void onColorPanelChanged() {
        if (syncingControls) {
            return;
        }
        // 颜色面板：控件 → State（统一走 ColorPanelBinding）
        colorBindings.pushAll(pending);
        // 【2026-10-29】站在自定义颜色预设上改颜色 → 同步更新它的快照。
        // 与动画的 afterPendingEdited 分支 A 同构：编辑即保存，内置预设永远不被污染。
        if (!pending.colorCustomName.isEmpty()
                && CustomPresets.has(pending.customColorPresets, pending.colorCustomName)) {
            pending.customColorPresets = CustomPresets.put(pending.customColorPresets,
                    pending.colorCustomName,
                    CursorPresets.colorSnapshot(pending.tailColor, pending.shadowColor));
        } else {
            // 【2026-10-29 审查 M4】名字还在、条目没了（手改 XML / 状态不一致）→ 自愈。
            //
            // 不自愈的话会进入幽灵态：下拉空白，但 refreshCustomButtons 认为
            // 「在自定义预设上」，改名/删除按钮可点；此时改名会把一个不存在的名字
            // 永久写进配置。动画侧 afterPendingEdited 分支 A 早有这条自愈，颜色侧补齐。
            pending.colorCustomName = "";
        }
        refreshPresetDisplay();
    }

    /**
     * 键入路径专用的预设显示重算（t7 / R-02）。
     *
     * <p><b>为什么不直接调 refreshPresetDisplay()</b>：那条路径会走
     * {@code afterPendingEdited()}，在每一次按键上派生/更新「XX 副本」。
     * 键入是中间态（"1"→"12"→"125"），中途派生副本是用户没要求的副作用；
     * apply() 末尾本来就会调 {@code afterPendingEdited()}，最终状态一致。
     *
     * <p>【2026-11-01 更新】pending 现在会在量程内<b>立即写入</b>（BUG-A 的修法），
     * 所以本方法对量程内输入只是「用同一个值再算一遍」；它保留下来是为了
     * <b>越界输入</b>（不写 pending）也能给出正确的下拉显示。
     */
    private void refreshPresetDisplayForInput(SliderBinding b, int inputTick) {
        if (animPresetCombo == null || colorPresetCombo == null) {
            return;
        }
        // 复制一份 pending，把这一格换成用户输入值，再拿副本去匹配
        NeovideCursorSettings.State view = deepCopy(pending);
        b.spec.writeTick.accept(view, inputTick);
        CursorPresets.AnimPreset a = CursorPresetApplier.matchAnimPreset(view);
        boolean prevSync = syncingControls;      // 【P-M-9】保存前值
        syncingControls = true;
        try {
            // 无匹配 → -1（空白）。2026-10-28 之前这里借用「自定义（未保存）」占位项的下标，
            // 占位项删掉后必须改成 -1，否则会选中最后一个自定义预设（越界且语义错误）。
            animPresetCombo.setSelectedIndex(
                    a == null ? -1 : indexOfAnim(a));
        } finally {
            syncingControls = prevSync;
        }
    }

    /**
     * 重算两个下拉的当前项，并在需要时<b>自动派生/更新自定义预设</b>。
     *
     * <p><b>0.9.9 的两个关键变化</b>：
     * <ol>
     *   <li>先调 {@link #afterPendingEdited()} —— 用户改了参数就要有落脚点；</li>
     *   <li>下拉项 = 7 个内置 + N 个自定义，<b>没有任何「（已修改）」后缀</b>
     *       （内置预设不再被污染，这个后缀失去了存在理由）。</li>
     * </ol>
     */
    private void refreshPresetDisplay() {
        if (animPresetCombo == null || colorPresetCombo == null) {
            return;
        }
        // 1) 自动派生 / 更新自定义预设（必须先于重建下拉，否则新名字进不了列表）
        afterPendingEdited();

        // 2) 基准与颜色匹配
        animBaseIdx = CursorPresets.clampAnimPresetIndex(pending.animPresetBase);

        // 颜色（2026-10-29）：先看是否站在某个自定义颜色预设上，否则按 HEX 匹配内置。
        // 自定义优先 —— 与动画下拉的 selectedCustom 判据同构。
        java.util.List<CustomPresets.Entry> colorEntries =
                CustomPresets.parse(pending.customColorPresets);
        int selectedColorCustom = -1;
        for (int i = 0; i < colorEntries.size(); i++) {
            if (colorEntries.get(i).name.equals(pending.colorCustomName)) {
                selectedColorCustom = i;
            }
        }
        CursorPresets.ColorPreset c = CursorPresetApplier.matchColorPreset(pending);
        if (selectedColorCustom < 0 && c != null) {
            // 【2026-10-29 审查 H3】只更新显示态，绝不写 pending。
            //
            // 写 pending 会让「刷新显示」这个只读操作把 dirtyAnyField 弄脏
            // （它本次新加了 colorPresetBase 比较）→ 面板一打开就亮「应用」，
            // 用户点一下还会持久化一个他从来没选过的基准。动画侧从不这么做
            // （它只写局部 animBaseIdx），这里与它对齐。
            colorBaseIdx = indexOfColor(c);
        }

        // 3) 下拉项 = 内置 + 自定义
        java.util.List<String> names = new ArrayList<>(animPresetNames());
        java.util.List<CustomPresets.Entry> entries =
                CustomPresets
                        .parse(pending.customAnimPresets);
        int selectedCustom = -1;
        for (int i = 0; i < entries.size(); i++) {
            names.add(entries.get(i).name);
            if (entries.get(i).name.equals(pending.animCustomName)) {
                selectedCustom = i;
            }
        }
        // 2026-10-28：不再追加「自定义（未保存）」占位项 —— 无匹配时用 -1（空白）表达，
        // 理由见 CUSTOM_ANIM_PLACEHOLDER 删除处的注释。

        boolean prevSync = syncingControls;      // 【P-M-9】保存前值
        syncingControls = true;
        try {
            replaceModel(animPresetCombo, animPresetItems, names);
            rebuildColorItems();
            // 当前项：自定义优先（animCustomName 非空就是它），否则内置基准。
            //
            // 【第二轮审查 O-8/O-14/O-15：下拉不能"自称"它是某个预设】
            // 原来无条件用 animBaseIdx。于是用户在「基础」上手动关掉辉光后，
            // 下拉仍显示「基础」—— 而这个预设声明辉光=开。
            // 用户看到的是「已选中基础」，实际观感已经不是它了（显示层撒谎）。
            //
            // 正确判据：**当前值必须真的等于该预设的全部 13 个预设字段**，否则视为"自定义"。
            // 与 matchAnimPreset 同源（它现在比较 SettingsField.PRESET_FIELDS 的全部字段）。
            int sel;
            if (selectedCustom >= 0) {
                sel = CursorPresets.ANIM_PRESETS.length + selectedCustom;
            } else {
                CursorPresets.AnimPreset matched = CursorPresetApplier.matchAnimPreset(pending);
                // 无匹配 = 「自定义」状态。ComboBox 不接受 -1（会保留上一次选中项，
                // 于是下拉继续"自称"某个预设 —— O-8 实测过）。
                // 这里显式加一个末尾占位项「自定义（未保存）」，与自定义预设区分：
                // 它不是可选项（用户点到它不会写任何字段），只是一个显示态。
                // 0.9.38：无匹配时清空选中（-1），不再用「自定义（未保存）」假项。
                sel = matched != null ? indexOfAnim(matched) : -1;
            }
            // -1 = 无选中，ComboBox 渲染为空白 —— 比一个点不动的假项诚实
            animPresetCombo.setSelectedIndex(sel);
            // 颜色选中：自定义优先，其次内置匹配，都没有 = -1（空白）
            int colorSel;
            if (selectedColorCustom >= 0) {
                colorSel = CursorPresets.COLOR_PRESETS.length + selectedColorCustom;
            } else {
                colorSel = c == null ? -1 : indexOfColor(c);
            }
            colorPresetCombo.setSelectedIndex(colorSel);
            refreshRestoreButtonText();
            refreshCustomButtons();
        } finally {
            syncingControls = prevSync;
        }
    }

    /**
     * 三个自定义预设动作按钮的可用性。
     *
     * <p><b>为什么需要它</b>：内置预设<b>永久只读</b>，所以「重命名」「删除」必须置灰 ——
     * 否则用户点了会弹「内置预设不能改名」，那是在用报错代替禁用。
     * 「新建」在任何状态下都可用（把当前这套存下来是合法操作）。
     *
     * <p><b>这一条曾被漏掉</b>：VCustom 的 C-30 抓到「三个按钮全亮」，
     * 根因是 refreshCustomButtons() 只写了调用点、没写方法体。
     */
    private void refreshCustomButtons() {
        boolean onCustom = !pending.animCustomName.isEmpty();
        if (animNewBtn != null) {
            animNewBtn.setEnabled(CustomPresets.canAdd(pending.customAnimPresets));
        }
        if (animRenameBtn != null) {
            animRenameBtn.setEnabled(onCustom);
        }
        if (animDeleteBtn != null) {
            animDeleteBtn.setEnabled(onCustom);
        }
        // 颜色侧同构（2026-10-29）
        boolean onColorCustom = !pending.colorCustomName.isEmpty();
        if (colorNewBtn != null) {
            colorNewBtn.setEnabled(CustomPresets.canAdd(pending.customColorPresets));
        }
        if (colorRenameBtn != null) {
            colorRenameBtn.setEnabled(onColorCustom);
        }
        if (colorDeleteBtn != null) {
            colorDeleteBtn.setEnabled(onColorCustom);
        }
    }

    /**
     * 用户改动参数后的<b>落脚点</b>（0.9.9 的核心交互）。
     *
     * <p>规则（IntelliJ 配色方案 / GIMP 工具预设的模型）：
     * <ul>
     *   <li>当前选中<b>自定义预设</b> → 把它的快照更新成当前值（这就是「随便改」）；</li>
     *   <li>当前选中<b>内置预设</b> → 一旦当前值与
     *       {@code CursorPresetApplier.matchAnimPreset} 的 13 个预设字段不再完全一致，
     *       <b>立刻派生</b>一个「{内置名} 副本」并切过去，内置那份一位数都不动；</li>
     *   <li>没偏离 → 什么都不做（避免一打开面板就凭空多出一堆副本）。</li>
     * </ul>
     *
     * <p><b>为什么判据覆盖 13 个预设字段</b>：判据直接复用
     * {@code CursorPresetApplier.matchAnimPreset}（与 {@code SettingsField.PRESET_FIELDS}
     * 同源），所以预设域内的滑块与复选框改动都会派生副本（设备开关 / 颜色 / 平滑不在其中）。
     * 自定义预设的<b>快照也存这 13 项</b> —— 「存一份自定义预设」= 存下整套观感。
     *
     * <p>GIMP 官方文档的说法正好是这条规则的依据：编辑内置预设时自动创建副本，
     * 所以「Duplicate Tool Preset」命令永远是禁用的 —— 不需要。
     */
    private void afterPendingEdited() {
        if (syncingControls || suppressDerive) {
            return;
        }
        // 【实时预览：必须在这两个早退之前】
        // 后面 A/B 两条分支各自都有 return（预设同步 / 偏离判定），
        // 若把刷新放在末尾会被跳过 —— 表现是「拖滑块预览不动」。
        refreshPreviews();
        // A. 已在自定义预设上 → 持续同步快照
        if (!pending.animCustomName.isEmpty()) {
            if (CustomPresets
                    .has(pending.customAnimPresets, pending.animCustomName)) {
                pending.customAnimPresets = CustomPresets
                        .put(pending.customAnimPresets, pending.animCustomName,
                                SettingsField
                                        .snapshot(pending));
            } else {
                pending.animCustomName = "";     // 名字没了（被删/被手改坏）→ 退回内置
            }
            return;
        }
        // B. 在内置预设上 → 只在真的偏离时才派生
        int base = CursorPresets.clampAnimPresetIndex(pending.animPresetBase);
        // 【第二轮审查 F4，medium：偏离判据必须与预设字段域一致】
        // 原来只比 6 个动画值 → 用户在内置预设上【关掉辉光】时判为「没偏离」，
        // 于是不派生落脚点：滑块改动会派生副本，复选框改动不会 —— 同一类操作两种行为。
        // 现在把 useShadow / overlayFadeOut 也纳入判据（与 matchAnimPreset 同源）。
        // 【第三轮审查 ③，high：判据必须覆盖预设的全部字段】
        // 原来只比 8 项，漏了第 9 个 typingSmoothness —— 实测后果：
        //   改 useShadow 会派生副本、改 typingSmoothness【不会】
        //   → 下拉无自定义项、matchAnimPreset 返回 null，两头落空，改动无处可存。
        // 更根本的做法是直接复用 matchAnimPreset（它就是"当前值属于哪个预设"的唯一判据），
        // 这样以后加字段再也不会漏。
        if (CursorPresetApplier.matchAnimPreset(pending) == CursorPresets.ANIM_PRESETS[base]) {
            return;                              // 与基准预设完全一致，不派生
        }
        if (!CustomPresets
                .canAdd(pending.customAnimPresets)) {
            return;                              // 到上限了，不再派生（保护下拉可用性）
        }
        String name = CustomPresets
                .uniqueName(pending.customAnimPresets,
                        CursorPresets.ANIM_PRESETS[base].name() + " 副本");
        pending.animCustomName = name;
        // 【2026-10-29 父链】自动派生只发生在「当前站在内置预设上」的分支（A 已提前 return），
        // 所以父引用一定是 b<下标>。这一条必须写进去 —— 少了它，
        // 「恢复默认值」就不知道该回哪个预设（旧版靠一个全局指针，实测会指错。
        // 见 CustomPresets 类注释里的实测症状）。
        pending.customAnimPresets = CustomPresets
                .put(pending.customAnimPresets, name,
                        CustomPresets.builtinParent(base),
                        SettingsField
                                .snapshot(pending));
    }


    /**
     * 颜色下拉：内置 6 项 + 自定义 N 项 + 末项「自定义颜色」。
     *
     * <p>2026-10-29 从静态方法改成实例方法：自定义颜色预设表在 {@code pending} 里，
     * 静态版本拿不到。与动画下拉的 {@code names} 构建方式保持同构。
     */
    private void rebuildColorItems() {
        List<String> next = new ArrayList<>(colorPresetNames());
        for (CustomPresets.Entry e : CustomPresets.parse(pending.customColorPresets)) {
            next.add(e.name);
        }
        next.add(NeovideCursorBundle.message("settings.item.customColor"));
        replaceModel(colorPresetCombo, colorPresetItems, next);
    }

    /** 内容没变就不动模型（避免每次 refresh 都重置选中项与发事件）。 */
    private static void replaceModel(com.intellij.openapi.ui.ComboBox<String> combo,
                                     List<String> items, List<String> next) {
        if (items.equals(next)) {
            return;
        }
        items.clear();
        items.addAll(next);
        combo.setModel(new javax.swing.DefaultComboBoxModel<>(next.toArray(new String[0])));
    }

    /**
     * 当前动画预设的「恢复默认值」目标。
     *
     * <p>三种情况：
     * <ul>
     *   <li>站在<b>内置预设</b>上 → 目标就是它自己（{@link CustomPresets#builtinBase}）；</li>
     *   <li>站在<b>自定义预设</b>上 → 沿它记录的父链找最近一个还存在的祖先；</li>
     *   <li>找不到（旧数据没有父引用 / 成环 / 父被删且无祖父）→ 返回空 Base，
     *       调用方必须把按钮置灰 —— <b>绝不回退到某个内置预设</b>，那正是旧版的撒谎来源。</li>
     * </ul>
     */
    private CustomPresets.Base currentAnimBase() {
        if (!pending.animCustomName.isEmpty()) {
            return CustomPresets.resolveBase(pending.customAnimPresets, pending.animCustomName);
        }
        return CustomPresets.builtinBase(
                CursorPresets.clampAnimPresetIndex(pending.animPresetBase));
    }

    /** 解析出的目标名字；越界或不存在返回 {@code null}（调用方据此把按钮置灰）。 */
    private static String animBaseName(CustomPresets.Base b) {
        if (b == null || !b.exists()) {
            return null;
        }
        if (b.builtinIdx >= 0) {
            return b.builtinIdx < CursorPresets.ANIM_PRESETS.length
                    ? animPresetDisplayName(b.builtinIdx) : null;
        }
        return b.custom.name;
    }

    /** 刷新两个「恢复为「X」默认值」按钮的文案与可用性（目标可能刚变过）。 */
    private void refreshRestoreButtonText() {
        if (animRestoreBtn != null) {
            // 【2026-10-29 重构】文案直接来自 currentAnimBase()，与 restoreAnimPreset()
            // 读的是同一个函数 —— 文案与行为不可能再分家。
            //
            // 目标不存在时置灰而不是保留旧文案：一个永远写着「恢复为「缎带」」的按钮，
            // 在选中「我的旧副本」时只会误导。
            String target = animBaseName(currentAnimBase());
            if (target != null) {
                animRestoreBtn.setEnabled(true);
                animRestoreBtn.setText(NeovideCursorBundle.message(RESTORE_KEY, target));
            } else {
                animRestoreBtn.setEnabled(false);
                animRestoreBtn.setText(
                        NeovideCursorBundle.message("settings.button.restoreNoParent"));
            }
        }
        if (colorRestoreBtn != null) {
            // 2026-10-29：与动画侧同构 —— 文案与 restoreColorPreset() 读同一个函数，
            // 目标不存在时置灰而不是继续显示一个会骗人的预设名。
            String target = colorBaseName(currentColorBase());
            if (target != null) {
                colorRestoreBtn.setEnabled(true);
                colorRestoreBtn.setText(NeovideCursorBundle.message(RESTORE_KEY, target));
            } else {
                colorRestoreBtn.setEnabled(false);
                colorRestoreBtn.setText(
                        NeovideCursorBundle.message("settings.button.restoreNoParentColor"));
            }
        }
    }

    /**
     * 把<b>当前选中项</b>的值重新写进 pending。
     *
     * <p><b>2026-10-29 语义（P9-A 回归修复，docs/PROJECT-DECISIONS.md）</b>：
     * <ul>
     *   <li><b>内置预设</b> → 写该预设的常量；</li>
     *   <li><b>自定义副本</b> → 写它派生自的那个内置预设（{@code pending.animPresetBase}）的常量，
     *       但<b>留在副本上</b>：{@code animCustomName} 不清空，
     *       {@code customAnimPresets} 里那条快照<b>一个字节都不动</b>。</li>
     * </ul>
     *
     * <p><b>为什么副本条目不能改写</b>：2026-10-28 的 bd932b9 曾把副本快照改写成父预设值，
     * 后果是用户<b>在副本上手调的一切被永久抹掉</b>（用户原话「手调过的值全部丢失」）。
     * 点「恢复默认」只是想清掉面板里这一轮的值，<b>不是想销毁自己存下来的那份预设</b> ——
     * 预设条目是他的数据，恢复按钮不该有删数据的权力。
     *
     * <p><b>为什么不清 animCustomName</b>：清空会让下拉跳回内置预设。
     * 用户原话「跳回父预设」—— 恢复的是<b>值</b>，不是「你站在哪个预设上」这个身份。
     * 留在副本上，用户之后随时能从下拉重新选中它（副本里的手调值这时还在）。
     *
     * <p><b>「派生时的状态」为什么不作为基线</b>（2026-10-29 用户拍板）：
     * 它从来没有被持久化过 —— {@code afterPendingEdited} 的分支 A 在副本上每次编辑
     * 都把快照重写成当前值，分支 B 派生时写进去的又已经是「改偏之后」的值。
     * 要拿它必须新增存储（扩落地格式或加 State 字段），成本与收益不成比例；
     * 用户选择「回到父预设常量」，与 b47443b 的值语义一致。
     *
     * <p>历史沿革：0.9.9~0.9.67 在副本上 restore 自己的快照（空操作）→
     * b47443b 改为「值回父预设 + 清副本名」→ bd932b9 追加「改写副本条目」
     * → 本次去掉 bd932b9 的两个副作用，保留 b47443b 的值语义。
     */
    private void restoreAnimPreset() {
        // 【必须在抑制档里做】syncAllControlsFromPending() 会走到
        // refreshPresetDisplay() → afterPendingEdited()，而后者会把快照
        // 【重写成当前值】。不抑制的话，刚恢复出来的值立刻被覆写回去 —— M5-5 抓到过。
        boolean prev = suppressDerive;
        suppressDerive = true;
        try {
            // ==================== 2026-10-29 重构：沿父链求值 ====================
            //
            // 旧实现读一个全局可变指针 animPresetBase，而它会被「选内置预设」改写，
            // 于是选中「基础 副本」后按钮可能写着「恢复为「缎带」默认值」并真的回到缎带。
            // 现在目标来自条目自己记录的父链（CustomPresets.resolveBase），与选中顺序无关。
            CustomPresets.Base base = currentAnimBase();
            if (!base.exists()) {
                // 没有可恢复的祖先（旧数据 / 环 / 父被删且无祖父）。
                // 按钮本应已置灰；这里再挡一次，绝不在无目标时随便挑一个内置预设。
                return;
            }
            if (base.builtinIdx >= 0) {
                // 上界由调用方判（CustomPresets 不认识任何一张内置表）
                if (base.builtinIdx >= CursorPresets.ANIM_PRESETS.length) {
                    return;
                }
                applyAnimPresetFields(pending, CursorPresets.ANIM_PRESETS[base.builtinIdx]);
                pending.animPresetBase = base.builtinIdx;
                animBaseIdx = base.builtinIdx;
            } else {
                // 目标是另一个自定义预设 → 写它**当前**的快照（继承语义，用户 2026-10-29 拍板）。
                // 用 restoreSkipping：快照里的设备开关不该被恢复动作改写。
                SettingsField.RestoreReport report =
                        SettingsField.restoreSkippingReported(pending, base.custom.snapshot);
                int applied = report.applied;
                // 【P-H-3 同一缺陷的第二处】整条快照损坏时「恢复」其实什么都没做，
                // 但按钮与下拉仍然显示一切正常 —— 必须告诉用户，并保持原值不动。
                if (applied == 0) {
                    showUserNotice(PRESET_BROKEN_TITLE,
                            NeovideCursorBundle.message(
                                    "settings.dialog.presetRestoreBroken.message",
                                    base.custom.name,
                                    NeovideCursorBundle.message(
                                            "settings.dialog.presetBroken.noFields")), false);
                    return;
                }
                // 【P-M-5 / U-1，2026-10-31 校验下沉】与 onAnimPresetPicked 的自定义分支
                // 同一条判据：越界值由下沉层（SettingsField.decode）按字段区间夹回，
                // 这里只消费报告 —— 面板不再自己算第二遍。
                reportClampedNumerics(base.custom.name, report.clamped);
            }

            // 【不动 animCustomName、不动 customAnimPresets】
            // 恢复的是「值」，不是「你站在哪个预设上」这个身份；
            // 预设条目属于用户数据，恢复按钮没有改写它的权力。
            syncAllControlsFromPending();
        } finally {
            suppressDerive = prev;
        }
    }

    /**
     * 把颜色预设的默认值重新写进 pending（2026-10-29 改为沿父链求值）。
     *
     * <p>与 {@link #restoreAnimPreset()} 完全同构：站在内置上 → 它自己的常量；
     * 站在自定义上 → 沿父链找最近存在的祖先；找不到 → 什么都不做（按钮已置灰）。
     *
     * <p>旧实现读 {@code colorBaseIdx} —— 那个字段只在「匹配上某个内置预设」时更新，
     * 用户选「自定义颜色」后它<b>停在上一次的值</b>，按钮就一直在撒谎。
     */
    private void restoreColorPreset() {
        boolean prev = suppressDerive;
        suppressDerive = true;
        try {
            CustomPresets.Base b = currentColorBase();
            if (!b.exists()) {
                return;
            }
            if (b.builtinIdx >= 0) {
                if (b.builtinIdx >= CursorPresets.COLOR_PRESETS.length) {
                    return;
                }
                CursorPresets.ColorPreset p = CursorPresets.COLOR_PRESETS[b.builtinIdx];
                pending.tailColor = p.tailColor();
                pending.shadowColor = p.shadowColor();
                pending.colorPresetBase = b.builtinIdx;
            } else {
                // 【P-M-3 / P-M-6，2026-10-31】与 onColorPresetPicked 的自定义分支同一条判据。
                // 原来这里 `hex == null` 只 `return` —— 连刷新都没有，用户点了「恢复默认值」
                // 看到的是「什么都没发生」，且没有任何说明。
                ColorSnapshotFailure colorError = applyColorSnapshot(pending, b.custom);
                if (colorError != null) {
                    LOG.warn("neovide-cursor: 颜色预设「" + b.custom.name + "」"
                            + colorFailureLogReason(colorError) + "，恢复未执行");
                    showUserNotice(PRESET_BROKEN_TITLE,
                            NeovideCursorBundle.message(
                                    "settings.dialog.colorPresetRestoreBroken.message",
                                    b.custom.name,
                                    colorFailureUserReason(colorError)), false);
                    return;
                }
            }
            // 【0.9.88：不写 rgbGradient】与 onColorPresetPicked 一致，
            // 彩虹靠 resolveRgbWash() 反推，不占用用户的光标渐变开关。
            syncAllControlsFromPending();
        } finally {
            suppressDerive = prev;
        }
    }

    // ==================== 快照校验（P-M-5 / P-M-6 / P-M-3，2026-10-31）====================

    /**
     * 把「夹回」这件事告诉用户与日志（P-M-5）。
     *
     * <p><b>为什么不能只夹不报</b>：夹回本质上是「用户存的值被改了」。静默改值正是
     * 这条缺陷的原始症状（重启后值自己变了）。夹回当场提示，用户至少知道
     * 「这份预设里有坏值，我替你收到了合法范围」。
     *
     * <p>没有越界时<b>不提示、不打日志</b> —— 绝大多数还原都不该多出一个对话框。
     */
    private void reportClampedNumerics(String presetName, java.util.List<String> clamped) {
        if (clamped.isEmpty()) {
            return;
        }
        // 日志里写**字段 key**（排查时唯一能对上代码的东西）；
        // 用户看的提示里**不写 key** —— 那是英文标识符，纪律四-M 要求界面文案用中文，
        // 而给每个 key 配一份中文名就是又一张要手工同步的表（本项目的经典病根）。
        // 提示只报「几个参数」，细节留给 idea.log。
        LOG.warn("neovide-cursor: 预设「" + presetName + "」里有越界数值，已夹回合法区间："
                + String.join("、", clamped));
        showUserNotice(PRESET_CLAMPED_TITLE,
                NeovideCursorBundle.message("settings.dialog.presetClamped.message",
                        presetName, clamped.size()),
                false);
    }

    /** 颜色快照失败的两类原因（日志与界面各用一份文案，互不干扰）。 */
    private enum ColorSnapshotFailure { MISSING_FIELDS, BAD_FORMAT }

    /**
     * 把自定义颜色预设的快照写进 {@code s}。
     *
     * <p><b>校验已下沉（U-2，2026-10-31）</b>：真正的判据在
     * {@link SettingsField#restoreColorSnapshot}，与 Tools 菜单那条入口<b>同一个实现</b>。
     * 这里只做一件事：把下沉层的结果翻译成<b>给用户看的中文原因</b>
     * （设置层不该产出界面文案，界面层不该重复判定合法性）。
     *
     * <p>历史（保留作教材）：本方法曾经自己调 {@code isValidHexColor}，
     * 而 Tools 菜单的 {@code applyCustomColorPreset} 只判 {@code hex == null} ——
     * 同一份坏快照，面板拒绝、菜单照写，写入后绘制层解析失败 → 光标变黑。
     * 「校验写在调用方」的代价就是每多一个入口就多一个洞。
     *
     * @return {@code null} = 已成功写入；否则是失败类型（界面/日志各有一份文案）
     */
    private static ColorSnapshotFailure applyColorSnapshot(NeovideCursorSettings.State s,
                                                           CustomPresets.Entry e) {
        // 穷尽 switch 表达式：将来 ColorRestoreResult 加常量时编译期就报错。
        return switch (SettingsField.restoreColorSnapshot(s, e.snapshot)) {
            case OK -> null;
            case MISSING_FIELDS -> ColorSnapshotFailure.MISSING_FIELDS;
            case BAD_FORMAT -> ColorSnapshotFailure.BAD_FORMAT;
        };
    }

    /** 日志原因：固定中文，不随界面语言变化（排查时口径稳定）。 */
    private static String colorFailureLogReason(ColorSnapshotFailure failure) {
        // 用穷尽 switch 而不是三元式：将来加第三个枚举常量时编译期就报错，
        // 不会静默归到 BAD_FORMAT。
        return switch (failure) {
            case MISSING_FIELDS -> "的内容已损坏（缺少颜色字段）";
            case BAD_FORMAT -> "的颜色格式非法（不是 #RRGGBB / #RRGGBBAA）";
        };
    }

    /** 界面原因：跟随当前 locale。 */
    private static String colorFailureUserReason(ColorSnapshotFailure failure) {
        return NeovideCursorBundle.message(switch (failure) {
            case MISSING_FIELDS -> "settings.dialog.colorSnapshot.missingFields";
            case BAD_FORMAT -> "settings.dialog.colorSnapshot.badFormat";
        });
    }

    /** 当前颜色预设的「恢复默认值」目标（与 {@link #currentAnimBase()} 同构）。 */
    private CustomPresets.Base currentColorBase() {
        if (!pending.colorCustomName.isEmpty()) {
            return CustomPresets.resolveBase(pending.customColorPresets, pending.colorCustomName);
        }
        return CustomPresets.builtinBase(
                CursorPresets.clampColorPresetIndex(pending.colorPresetBase));
    }

    /** 解析出的颜色目标名字；越界或不存在返回 {@code null}（按钮置灰）。 */
    private static String colorBaseName(CustomPresets.Base b) {
        if (b == null || !b.exists()) {
            return null;
        }
        if (b.builtinIdx >= 0) {
            return b.builtinIdx < CursorPresets.COLOR_PRESETS.length
                    ? colorPresetDisplayName(b.builtinIdx) : null;
        }
        return b.custom.name;
    }

    // ==================== 自定义颜色预设动作（2026-10-29）====================
    //
    // 与下面的动画动作完全同构：默认名「<父名> 副本」、父引用写进条目、
    // 编辑实时保存、恢复默认沿父链。区别只有快照内容（2 个 HEX）。

    /** 新建自定义颜色预设，父 = 当前所在的内置或自定义颜色预设。 */
    private void createCustomColorPreset() {
        if (!CustomPresets.canAdd(pending.customColorPresets)) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.maxColorPresets",
                            CustomPresets.MAX_PRESETS),
                    NeovideCursorBundle.message("settings.dialog.cannotCreate.title"));
            return;
        }
        boolean fromCustom = !pending.colorCustomName.isEmpty();
        int baseIdx = CursorPresets.clampColorPresetIndex(pending.colorPresetBase);
        String base = fromCustom ? pending.colorCustomName
                : CursorPresets.COLOR_PRESETS[baseIdx].name();
        String parentRef = fromCustom
                ? CustomPresets.customParent(pending.colorCustomName)
                : CustomPresets.builtinParent(baseIdx);
        String suggested = CustomPresets.uniqueName(
                pending.customColorPresets, base + " 副本");
        java.awt.Component parent = suppressDerive ? null : createComponent();
        String name = Messages.showInputDialog(parent,
                NeovideCursorBundle.message("settings.dialog.newColorPreset.prompt"),
                NeovideCursorBundle.message("settings.dialog.newColorPreset.title"),
                null, suggested, null);
        if (name == null) {
            return;
        }
        String trimmed = name.trim();
        String err = CustomPresets.nameError(trimmed);
        if (err != null) {
            Messages.showWarningDialog(err + "。",
                    NeovideCursorBundle.message("settings.dialog.cannotCreate.title"));
            return;
        }
        if (CustomPresets.has(pending.customColorPresets, trimmed)) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.nameTaken", trimmed),
                    NeovideCursorBundle.message("settings.dialog.cannotCreate.title"));
            return;
        }
        pending.customColorPresets = CustomPresets.put(pending.customColorPresets, trimmed,
                parentRef, CursorPresets.colorSnapshot(pending.tailColor, pending.shadowColor));
        pending.colorCustomName = trimmed;
        syncAllControlsFromPending();
    }

    /** 重命名当前自定义颜色预设（子预设的父引用会由 rename 一并改掉）。 */
    private void renameCustomColorPreset() {
        if (pending.colorCustomName.isEmpty()) {
            Messages.showInfoMessage(
                    NeovideCursorBundle.message("settings.dialog.builtinColorReadonly.rename"),
                    NeovideCursorBundle.message("settings.dialog.rename.title"));
            return;
        }
        String from = pending.colorCustomName;
        String name = Messages.showInputDialog(createComponent(),
                NeovideCursorBundle.message("settings.dialog.renameColorPreset.prompt"),
                NeovideCursorBundle.message("settings.dialog.renameColorPreset.title"),
                null, from, null);
        if (name == null) {
            return;
        }
        String trimmed = name.trim();
        if (trimmed.equals(from)) {
            return;
        }
        String err = CustomPresets.nameError(trimmed);
        if (err != null) {
            Messages.showWarningDialog(err + "。",
                    NeovideCursorBundle.message("settings.dialog.cannotRename.title"));
            return;
        }
        if (CustomPresets.has(pending.customColorPresets, trimmed)) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.nameTaken", trimmed),
                    NeovideCursorBundle.message("settings.dialog.cannotRename.title"));
            return;
        }
        String next = CustomPresets.rename(pending.customColorPresets, from, trimmed);
        if (next == null) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.renameFailed"),
                    NeovideCursorBundle.message("settings.dialog.cannotRename.title"));
            return;
        }
        pending.customColorPresets = next;
        pending.colorCustomName = trimmed;
        syncAllControlsFromPending();
    }

    /** 删除当前自定义颜色预设（子预设由 remove 接管到祖父）。 */
    private void deleteCustomColorPreset() {
        if (pending.colorCustomName.isEmpty()) {
            Messages.showInfoMessage(
                    NeovideCursorBundle.message("settings.dialog.builtinColorReadonly.delete"),
                    NeovideCursorBundle.message("settings.dialog.delete.title"));
            return;
        }
        String name = pending.colorCustomName;
        int ok = Messages.showYesNoDialog(createComponent(),
                NeovideCursorBundle.message("settings.dialog.deleteColorPreset.message", name),
                NeovideCursorBundle.message("settings.dialog.deleteColorPreset.title"),
                Messages.getQuestionIcon());
        if (ok != Messages.YES) {
            return;
        }
        pending.customColorPresets = CustomPresets.remove(pending.customColorPresets, name);
        pending.colorCustomName = "";
        // 吸附回基准颜色预设，避免停在「谁都不属于」的中间态
        CursorPresets.ColorPreset p =
                CursorPresets.COLOR_PRESETS[
                        CursorPresets.clampColorPresetIndex(pending.colorPresetBase)];
        pending.tailColor = p.tailColor();
        pending.shadowColor = p.shadowColor();
        syncAllControlsFromPending();
    }

    // ==================== 自定义预设动作（0.9.9）====================

    /**
     * 把当前的全部参数存成一个新的自定义预设。
     *
     * <p>与「自动派生」互补：
     * <ul>
     *   <li>自动派生 — 用户<b>改动画字段</b>时自动发生，不需要点任何按钮；</li>
     *   <li>本方法 — 用户显式要「把现在这套存下来」（可能只改了颜色/拉伸强度等
     *       不在内置预设定义范围内的参数）。</li>
     * </ul>
     *
     * <p>名字默认取「{当前预设名} 副本」并自动去重。
     */
    private void createCustomPreset() {
        if (!CustomPresets
                .canAdd(pending.customAnimPresets)) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.maxAnimPresets",
                            CustomPresets.MAX_PRESETS),
                    NeovideCursorBundle.message("settings.dialog.cannotCreate.title"));
            return;
        }
        boolean fromCustom = !pending.animCustomName.isEmpty();
        String base = fromCustom
                ? pending.animCustomName
                : CursorPresets.ANIM_PRESETS[
                        CursorPresets.clampAnimPresetIndex(pending.animPresetBase)].name();
        // 【2026-10-29 父链】显式新建也要记父：
        //   · 站在内置预设上新建 → 父 = b<下标>
        //   · 站在自定义预设上新建 → 父 = c<当前名>（用户要求「个人自定义也能派生副本」）
        // 若为空，这个新预设的「恢复默认值」就没有目标，按钮会置灰。
        String parentRef = fromCustom
                ? CustomPresets.customParent(pending.animCustomName)
                : CustomPresets.builtinParent(
                        CursorPresets.clampAnimPresetIndex(pending.animPresetBase));
        String suggested = CustomPresets
                .uniqueName(pending.customAnimPresets, base + " 副本");
        java.awt.Component parent = suppressDerive ? null : createComponent();
        String name = Messages.showInputDialog(parent,
                NeovideCursorBundle.message("settings.dialog.newAnimPreset.prompt"),
                NeovideCursorBundle.message("settings.dialog.newAnimPreset.title"),
                null, suggested, null);
        if (name == null) {
            return;                                      // 用户取消
        }
        String trimmed = name.trim();
        // 【第二轮审查 F3：非法名必须给用户可显示的提示】
        // 之前 put 拒绝非法名时静默返回原串，面板无条件写 animCustomName，
        // 随后被 afterPendingEdited 清空 —— 用户点了「新建」什么都不发生、
        // 没有提示、应用按钮也不亮。nameError() 当时是死 API（零调用点）。
        String err = CustomPresets.nameError(trimmed);
        if (err != null) {
            Messages.showWarningDialog(err + "。",
                    NeovideCursorBundle.message("settings.dialog.cannotCreate.title"));
            return;
        }
        if (CustomPresets
                .has(pending.customAnimPresets, trimmed)) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.nameTaken", trimmed),
                    NeovideCursorBundle.message("settings.dialog.cannotCreate.title"));
            return;
        }
        pending.customAnimPresets = CustomPresets
                .put(pending.customAnimPresets, trimmed, parentRef,
                        SettingsField.snapshot(pending));
        pending.animCustomName = trimmed;
        syncAllControlsFromPending();
    }

    /** 重命名当前选中的自定义预设。内置预设只读，没有「改名」这个概念。 */
    private void renameCustomPreset() {
        if (pending.animCustomName.isEmpty()) {
            Messages.showInfoMessage(
                    NeovideCursorBundle.message("settings.dialog.builtinAnimReadonly.rename"),
                    NeovideCursorBundle.message("settings.dialog.rename.title"));
            return;
        }
        String from = pending.animCustomName;
        String name = Messages.showInputDialog(createComponent(),
                NeovideCursorBundle.message("settings.dialog.renameAnimPreset.prompt"),
                NeovideCursorBundle.message("settings.dialog.renameAnimPreset.title"),
                null, from, null);
        if (name == null) {
            return;
        }
        String trimmed = name.trim();
        if (trimmed.equals(from)) {
            return;
        }
        // 【F4：非法名与重名是两种不同的失败，提示不能混用】
        // rename 对两者都返回 null，之前一律弹「已有同名预设」——
        // 但非法名场景其实并不重名，那个提示是在骗用户。
        String err = CustomPresets.nameError(trimmed);
        if (err != null) {
            Messages.showWarningDialog(err + "。",
                    NeovideCursorBundle.message("settings.dialog.cannotRename.title"));
            return;
        }
        if (CustomPresets.has(pending.customAnimPresets, trimmed)) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.nameTaken", trimmed),
                    NeovideCursorBundle.message("settings.dialog.cannotRename.title"));
            return;
        }
        String next = CustomPresets
                .rename(pending.customAnimPresets, from, trimmed);
        if (next == null) {
            Messages.showWarningDialog(
                    NeovideCursorBundle.message("settings.dialog.renameFailed"),
                    NeovideCursorBundle.message("settings.dialog.cannotRename.title"));
            return;
        }
        pending.customAnimPresets = next;
        pending.animCustomName = trimmed;
        syncAllControlsFromPending();
    }

    /** 删除当前选中的自定义预设。内置预设不可删。 */
    private void deleteCustomPreset() {
        if (pending.animCustomName.isEmpty()) {
            Messages.showInfoMessage(
                    NeovideCursorBundle.message("settings.dialog.builtinAnimReadonly.delete"),
                    NeovideCursorBundle.message("settings.dialog.delete.title"));
            return;
        }
        String name = pending.animCustomName;
        int ok = Messages.showYesNoDialog(createComponent(),
                NeovideCursorBundle.message("settings.dialog.deleteAnimPreset.message", name),
                NeovideCursorBundle.message("settings.dialog.deleteAnimPreset.title"),
                Messages.getQuestionIcon());
        if (ok != Messages.YES) {
            return;
        }
        pending.customAnimPresets = CustomPresets
                .remove(pending.customAnimPresets, name);
        pending.animCustomName = "";

        // 【团队审查 T3-1 的连带：删除后不能立刻复活】
        // apply() 现在会在 super.apply() 之后调 afterPendingEdited()（那是修 T3-1 必需的）。
        // 而 afterPendingEdited() 看到「当前值 != 内置常量 且 animCustomName 为空」就会
        // 派生一个新副本 —— 于是用户刚删掉的预设在 apply 时又冒了出来。
        //
        // 【第三轮审查 F3，medium：一次性标志不够】
        // 最初用 skipDeriveOnce 挡一次，但它在 syncAllControlsFromPending() 里立刻被消耗，
        // 而 apply() 末尾还会再调一次 afterPendingEdited() → 删掉的预设照样复活并被持久化。
        //
        // 更彻底的做法：删除后【吸附回当前基准内置预设】。
        // 语义上也更对 —— 「删掉这个自定义预设」意味着「回到某个确定的状态」，
        // 而不是「留在一个谁都不属于的中间态，等着下次编辑随便派生一个副本」。
        int base = CursorPresets.clampAnimPresetIndex(pending.animPresetBase);
        applyAnimPresetFields(pending, CursorPresets.ANIM_PRESETS[base]);
        pending.animPresetBase = base;
        syncAllControlsFromPending();
    }

    private static int indexOfAnim(CursorPresets.AnimPreset p) {
        for (int i = 0; i < CursorPresets.ANIM_PRESETS.length; i++) {
            if (CursorPresets.ANIM_PRESETS[i] == p) {
                return i;
            }
        }
        return 0;
    }

    private static int indexOfColor(CursorPresets.ColorPreset p) {
        for (int i = 0; i < CursorPresets.COLOR_PRESETS.length; i++) {
            if (CursorPresets.COLOR_PRESETS[i] == p) {
                return i;
            }
        }
        return 0;
    }

    // ==================== 预设覆盖值（0.9.8）====================

    /**
     * 6 个动画标量的旧顺序表（0.9.8 覆盖值机制的遗留）。
     *
     * <p><b>已过期的契约（@stale 2026-12-02）</b>：{@code CursorPresets.parseOverride}
     * 已于 0.9.88 删除；{@code AnimPreset} 的构造参数也早已扩到 15 个，
     * 所以「与构造参数顺序逐位一致」不再成立。当前生产代码零调用，
     * 保留它只是为了避免动探针 / 历史引用 —— 不要据它推断字段顺序。
     * 当前预设域顺序以 {@code SettingsField.PRESET_FIELDS} 为准。
     */
    static float[] animValuesOf(NeovideCursorSettings.State s) {
        return new float[]{
                s.animationLength,
                s.shortAnimationLength,
                s.trailSize,
                s.glowLayers,
                s.shadowBlurFactor,
                s.glowOpacity
        };
    }

    /**
     * 把内置预设的<b>全部字段</b>写进 State。
     *
     * <p><b>为什么不能只写 6 个动画字段（团队审查 F-07 / 用户报的 B1）</b>：
     * 用户在某预设下关掉辉光 → {@code useShadow=false} 被持久化；
     * 之后切到任何别的预设，辉光<b>都不会回来</b>
     * （用户原话：「切换预设不能让辉光回来」「缎带没有扩散了，就是持久化了」）。
     *
     * <p>原实现只调 {@link #writeAnimValues}（6 项），所以恢复/切换预设对
     * {@code useShadow} / {@code overlayFadeOut} 完全无效 —— 也就是「恢复预设没用」。
     *
     * <p>「纯平滑输入」这个预设还<b>必须</b>能表达「关辉光」，所以这不是补丁，
     * 是预设字段域本身就该包含这两个开关。
     */
    public static void applyAnimPresetFields(NeovideCursorSettings.State s, CursorPresets.AnimPreset p) {
        writeAnimValues(s, new float[]{
                p.animationLength(), p.shortAnimationLength(), p.trailSize(),
                p.glowLayers(), p.shadowBlurFactor(), p.glowOpacity()});
        s.useShadow = p.useShadow();
        s.overlayFadeOut = p.overlayFadeOut();
        // 【拉伸强度必须进预设】2026-10-24 实测：只让 smooth 进、k 不进，
        // 则切任何预设 k 都保持用户上次拖的值 → 三个预设手感完全相同。
        s.stretchRatioK = p.stretchRatioK();
        // ==================== 0.9.67 补入的 4 项 ====================
        //
        // 【为什么必须补】用户实测：「拖尾透明度不随预设改变了，这触碰红线了」。
        // 根因不是改坏了，而是这 4 项【从来就不在预设里】—— 从 0.9.5 起
        // AnimPreset 只有 9 个字段，tailOpacity / 淡出两项 / 输入平滑
        // 一直是持久级配置。
        //
        // 这造成了「副本恢复默认值失效」：
        //   副本快照当时存 24 个字段（SettingsField.PRESET_FIELDS）→ 切到副本全被覆盖
        //   内置预设当时只写 9 个                                → 恢复只拉回 9 个
        //   当时剩下 15 个停在副本值 → 看起来「恢复没生效」。
        //
        // 【历史 · 0.9.67 的判断，已被 0.9.73 覆盖】用户 2026-10-23 实测：
        // smooth 拖到 100 后四角系数被压成 [1, 0.94, 0.87, 0.83]，梯度只剩 1.20×，
        // 切任何预设都是规整矩形 —— 当时据此判断它必须能被预设覆盖。
        // 0.9.73 用户澄清「平滑一直不参与预设」，所以本方法不写 typingSmoothness（见本节末尾）。
        s.tailOpacity = p.tailOpacity();
        s.cursorDisappearDelay = p.cursorDisappearDelay();
        s.cursorFadeOutDuration = p.cursorFadeOutDuration();
        // 【0.9.80 斜度进预设域】用户要求「这个参数进预设，改它会生成副本」。
        // 所以切内置预设时斜度会被**预设常量**覆盖，三个值分别是：
        //   基础 = 0、缎带 = 0、纯平滑输入 = 100
        // （权威定义在 CursorPresets.ANIM_PRESETS 每行最后一个参数）。
        //
        // 【2026-10-29 修正错误注释】原文写「三个内置预设都是 82…斜度会回落到 82」——
        // 那是 0.9.80 的旧值。0.9.87 起语义改成「只有纯平滑输入倾斜」，
        // 三个常量早已是 0/0/100。这条过期注释会直接误导排查：
        // 用户报「我配的斜度丢了，之前不是 100」，正确答案就是
        // 「你站在纯平滑输入上，它的斜度常量就是 100」。
        s.slopeTicks = p.slopeTicksValue();

        // 【0.9.73 修正：输入平滑不参与预设】
        //
        // 0.9.67 我误读了用户要求「其他持久化 比如平滑关闭」——
        // 那句话的意思是「平滑是持久化项、默认关闭」，**不是「平滑进预设」**。
        // 用户明确说过多次：「平滑一直不参与预设」。
        //
        // 现在恢复正确行为：本方法<b>不写</b> typingSmoothness。
        // 它是设备/习惯级的持久设置，切任何预设都保持不变。
        //
        // 连带影响：AnimPreset 里的 smoothTicks 与 typingSmoothness() 访问器
        // 保留但不使用（见 CursorPresets 里的说明），因为 VRegr2 / VPreset9
        // 等探针在做「预设字段域」比对时会读它 —— 删掉要改一串探针。
        // **它不再被任何生产代码读写**，这是明确记录的技术债。
        com.github.yyyolo7a79.neovidecursor.ui.CursorDiag.presetApplied(
                p.name(), s.stretchRatioK, s.animationLength, s.shortAnimationLength);
    }

    /** 把 6 个值写回 State（glowLayers 是整数：四舍五入，不截断）。 */
    static void writeAnimValues(NeovideCursorSettings.State s, float[] v) {
        s.animationLength = v[0];
        s.shortAnimationLength = v[1];
        s.trailSize = v[2];
        s.glowLayers = Math.round(v[3]);
        s.shadowBlurFactor = v[4];
        s.glowOpacity = v[5];
    }

    /** 第 {@code idx} 个动画预设的 6 个常量（与 {@link #animValuesOf} 同序）。 */
    static float[] animConstantsOf(int idx) {
        CursorPresets.AnimPreset p = CursorPresets.ANIM_PRESETS[CursorPresets.clampAnimPresetIndex(idx)];
        return new float[]{
                p.animationLength(),
                p.shortAnimationLength(),
                p.trailSize(),
                p.glowLayers(),
                p.shadowBlurFactor(),
                p.glowOpacity()
        };
    }

    /** 6 个值是否逐项相等（必须用 {@link CursorPresets#EPS}，不用 {@code ==}）。 */
    static boolean sameAnimValues(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) >= CursorPresets.EPS) {
                return false;
            }
        }
        return true;
    }

    // ==================== 派生提示（契约 §7.4：禁止写死数字）====================

    /**
     * 刷新两条动态耦合提示 + 拉伸强度那一行的派生时长。
     *
     * <p>公式与 {@code TrailCorner.jump()} 同源（契约 §7.4）：
     * <ul>
     *   <li><b>短跳分支</b>（同一行、≤3 字符）：{@code 时长 = shortAnimationLength × trailFactors[rank]}；</li>
     *   <li><b>跨行分支</b>：{@code leading = animationLength × (1 - trailSize)}、{@code trailing = animationLength}。</li>
     * </ul>
     * 这里只<b>显示</b>，绝不做第二套换算。
     */
    private void refreshDerivedHints() {
        if (singleMoveHint != null) {
            // 【P-H-1，2026-10-31 第 3 批审查】必须用【三参版】
            //
            // 运行期 NeovideCursorSettings.syncStateToConfig() 调的是
            // deriveTrailFactors(k, smooth, slopeTicks)。原来这里只传两参，而两参版
            // 等价于「沿用 k 推导的默认梯度」；默认 slopeTicks = 0 反而是【纯矩形】：
            //   slope=0  → [0.86, 0.86, 0.32, 0.32]（真实）
            //   两参版    → [1.00, 0.72, 0.42, 0.22]（面板自称）
            // 默认参数下面板写「后缘 110 ms / 前缘 46 ms」，真实是 95 / 35 ms ——
            // 同一页的预览早就在用三参，于是「预览」与「数字」互相矛盾。
            // rank2 口径不变：横向打字实际用到的档，理由见 stretchText。
            float[] f = NeovideCursorSettings
                    .deriveTrailFactors(pending.stretchRatioK, pending.typingSmoothness,
                            pending.slopeTicks);
            long trailing = Math.round(pending.shortAnimationLength * 1000f * f[0]);
            long leading = Math.round(pending.shortAnimationLength * 1000f * f[2]);
            // 【0.9.72：把 smooth 对系数的影响写出来】
            //
            // 原来只报「拉伸系数」，而那个系数是 deriveTrailFactors(k, smooth) 的结果 ——
            // 用户把 smooth 调高后再看这个数字会觉得「我没改拉伸强度啊，怎么系数变了」。
            // 现在直接标注当前 smooth 值，让两个参数的关系可见。
            singleMoveHint.setText("<html>" + NeovideCursorBundle.message(
                    "settings.hint.singleMove",
                    Long.toString(trailing), Long.toString(leading),
                    String.format(Locale.ROOT, "%.2f", f[2] > 0f ? f[0] / f[2] : 0f),
                    String.format(Locale.ROOT, "%.0f", pending.typingSmoothness * 100f))
                    + "</html>");
        }
        if (crossMoveHint != null) {
            long trailing = Math.round(pending.animationLength * 1000f);
            // 【Step C 恢复，2026-11-03】与 TrailCorner.jump() 的跨行分支逐字同源：
            // leading = animationLength × (1 - trailSize)。
            // 0.9.90~0.9.130 这里和生产代码同时加过「短动画时长 × 0.5」下限，
            // 结果真跨行前缘从 0ms 被抬到 55ms、三个预设的缎带全部变窄。
            // 下限已撤回，面板必须同步 —— 否则就是反向撒谎（文案说 55ms、实际 0ms），
            // VTextFacts 守的就是这一类。
            float rawLeading = pending.animationLength
                    * Math.max(0f, Math.min(1f, 1f - pending.trailSize));
            long leading = Math.round(rawLeading * 1000f);
            // t6 / t10-(R-19)：这里报的是 DampedSpring 的【时间常数】（= 参数值本身），
            // 不是「运动做完」的墙钟时长。
            //
            // 【为什么必须澄清口径】t10 用真实的 DampedSpring(dt=8ms) 量到：
            // 参数 0.35s → 实际运动 115 帧 / 920ms。面板若只写「350 ms」，
            // 用户按它判断会低报约 62%，看着困惑；而「单行动画时长」那条提示
            // 走的是 trailFactors 系数，口径与这条不同，两者并排会显得自相矛盾。
            //
            // 【为什么不直接乘一个系数】那是新的写死数字，需要在多处同步维护，
            // 下一轮审查必然再抓一次。改成「说明它是时间常数」既准确又零新常量。
            //
            // 【Step C 恢复】trailSize=1.0 时前缘 = 0 ms（时间常数口径）。
            // 实际运动并非 0 墙钟：DampedSpring.update() 首句 animationLength <= dt
            // 让它第一帧就位 —— 模板里的「前缘只剩 1 帧」说的就是这件事。
            String leadText = leading + " ms";
            // 【P11 面板重构 2026-10-31】这里的两个 hint 是**普通 JLabel**，
            // 不是 DslLabel：
            //   · 普通 JLabel 只有在字符串以 <html> 开头时才走 HTML 渲染，
            //     否则 <br/> 会原样显示（用户截图里列手感页那行字面量就是它）；
            //   · 普通 JLabel 也不换行，一条长文本会一直往右顶出面板边界。
            // 所以：整串包 <html>…</html> + 用 BR 显式分行。
            // 实测每行最宽 412px（原来单行 1160px），远小于用户已接受的 657px。
            // 【2026-11-05】开关 ON 时旧三档公式已被接管，不能再显示旧 leading/trailing
            // 数字（否则面板与真实行为分家）。OFF 时保持原提示逐字不变。
            String crossHint = pending.crossShapeExperiment
                    ? NeovideCursorBundle.message("settings.hint.crossShapeActive")
                    : NeovideCursorBundle.message(
                            "settings.hint.crossMove",
                            Long.toString(trailing), leadText,
                            String.format(Locale.ROOT, "%.2f", pending.trailSize));
            crossMoveHint.setText("<html>" + crossHint + "</html>");
        }
        // 拉伸强度那一行的数值标签里也带派生时长 → 一并刷新
        for (SliderBinding b : bindings) {
            if ("stretchRatioK".equals(b.spec.key)) {
                b.valueLabel.setText(b.spec.valueText.apply(this, b.spec.readTick.applyAsInt(pending)));
            }
        }
    }

    /**
     * 「拖尾拉伸强度」的派生显示：标称倍率 + 后缘/前缘绝对时长 + rank 方向。
     *
     * <p>时长 = <b>{@code pending.shortAnimationLength}</b> × {@code trailFactors[rank]}
     * （{@code TrailCorner.java:221}）。0.9.5 起短动画时长可调，因此这里
     * <b>必须读 pending</b>，不能用任何写死的镜像常量（契约 §10.2 的 N-2）。
     */
    /** 探针入口：{@link #stretchText} 的实际输出（验证面板口径与运行期一致）。 */
    public String stretchTextForProbe(float k) {
        return stretchText(k);
    }

    String stretchText(float k) {
        // 【第三轮审查 ⑤，medium：必须用双参版（含 typingSmoothness）】
        // 原来调单参 deriveTrailFactors(k)，而运行期用的是
        // deriveTrailFactors(k, typingSmoothness)。实测（smooth=1.0 时）：
        //   面板显示 前缘 18.2 ms / 7.692×      真实 前缘 116.2 ms / 1.205×
        // 差 6.4 倍 —— 这正是用户"横向拉伸变小了却在面板上看不出来"的直接原因。
        //
        // 而且前缘必须报 rank2（横向打字实际用到的档）：
        // 第三轮 VRank 实测，纯横向/纵向移动时四角 rank 恒为 {0,2}，rank3 不出现。
        // 报 f[3] 会把前缘时长低报约 1.9 倍。
        //
        // 【P-H-1，2026-10-31 第 3 批审查】再补第三参 slopeTicks —— 运行期就是三参版。
        // 少传 slope 时，默认值 0（纯矩形）被漏掉，面板会报出另一条梯度的数字
        // （默认参数下后缘 110/前缘 46 vs 真实 95/35）。两处提示必须同源。
        float[] f = NeovideCursorSettings
                .deriveTrailFactors(k, pending.typingSmoothness, pending.slopeTicks);
        long trailingMs = Math.round(pending.shortAnimationLength * 1000f * f[0]);
        long leadingMs = Math.round(pending.shortAnimationLength * 1000f * f[2]);
        float ratio = f[2] > 0f ? f[0] / f[2] : 0f;
        return NeovideCursorBundle.message("settings.hint.stretchValue",
                String.format(Locale.ROOT, "%.1f", k),
                Long.toString(trailingMs), Long.toString(leadingMs),
                String.format(Locale.ROOT, "%.2f", ratio));
    }

    // ==================== reset / apply / isModified ====================

    /**
     * 从 service 取当前值灌进控件（契约 §3.4 的 R1–R4）。
     *
     * <p><b>顺序：先换 pending + baseline，再 super.reset()。</b>{@code DialogPanel.reset()} 是把
     * {@code get()} 的结果写进控件——pending 还是旧的，控件就会被灌上一轮的值。
     *
     * <p><b>baseline 必须与 pending 同时拍</b>：此刻 state 就是「尚未改动」的基准（缺陷 3）。
     */
    @Override
    public void reset() {
        // 【P-C-1】重新装载配置 = 接受当前内存态为新基准，清掉落盘失败标记，
        // 否则 isModified() 会永远为真（用户改不动、关不掉）。
        persistFailed = false;
        // 【P-L-8】paintDiag 不走 bindCheck（它不是 State 字段），reset 也必须手工复位 ——
        // 否则「取消对话框再打开」时复选框显示的值与真实值可能不一致。
        paintDiag = NeovideCaretManager.isPaintDisabled();
        if (paintDiagCheck != null) {
            paintDiagCheck.setSelected(paintDiag);
        }
        // 打开/重开会话：pending 与 baseline 同源取当前 state（EditSession 保证同源）
        session.openAt(currentState());
        syncSessionViews();
        graphReset(pending);

        // 程序化回灌期间抑制监听器：否则吸附会把「精确值」改写成「刻度值」（B-2 变体）
        boolean prevSync = syncingControls;      // 【P-M-9】保存前值
        boolean prevDerive = suppressDerive;
        syncingControls = true;
        suppressDerive = true;      // 装载历史配置不是「用户编辑」，不派生副本
        try {
            super.reset();          // DialogPanel 按 pending 刷所有绑定控件
        } finally {
            syncingControls = prevSync;
            suppressDerive = prevDerive;
        }
        syncAllControlsFromPending();
    }

    /**
     * 把控件值写回 service 并生效（契约 §3.3 的 A1–A6）。
     *
     * <p><b>唯一的生效入口是 {@link NeovideCaretManager#applyConfig()}</b>：直接改
     * {@code CONFIG} 字段会让颜色 / 辉光 / 淡出这些被<b>缓存</b>的值停在旧状态。
     *
     * <p><b>缺陷 3 的修法</b>：逐字段比较 {@code pending} 与 {@code baseline}，
     * <b>只有用户真改过的字段才写</b>。原来的写法是无条件全量写 18 个字段，
     * 面板打开期间 Tools 菜单改的值会被冲掉。
     *
     * <p><b>【禁止】把它改成「任一字段不同就整份替换」</b>（{@code if (dirtyAnyField) target = pending}）——
     * 那正是缺陷 3 的原缺陷：用户没碰的字段也会被面板值覆盖掉 Tools 的改动。
     *
     * <p><b>已知语义边界（契约 §3.5，刻意保留，不是缺陷）</b>：用户把某字段改了又改回原值、
     * 期间 Tools 也改了它 → {@code pending == baseline} → 判为「没改过」→ <b>Tools 的值胜出</b>。
     * 用户最终值就是「原值」，行为上等于没改；而 Tools 的改动是更晚发生的真实事件。
     */
    @Override
    public void apply() {
        // A1：非绑定控件回读（DialogPanel 追踪不到 ColorPanel）—— 统一走 ColorPanelBinding
        colorBindings.pushAll(pending);

        // A2：DialogPanel 把绑定控件的值写进 pending（滑块先、输入框后 —— 见 addSlider 的注释）
        boolean prevSyncA2 = syncingControls;      // 【P-M-9】保存前值
        boolean prevDeriveA2 = suppressDerive;
        syncingControls = true;
        suppressDerive = true;
        try {
            super.apply();
        } finally {
            syncingControls = prevSyncA2;
            suppressDerive = prevDeriveA2;
        }

        // A2.5：复选框 / 下拉的改动也要有落脚点（团队审查 T3-1 / T3-3）。
        //
        // 【为什么必须放在这里，而不是写进 bindCheck 的 setter】
        // 复选框的 setter 只由 DialogPanel 的 applyCallbacks 调用，
        // 而那条路径一定在 syncingControls=true 之内（就是上面这个 try 块）。
        // 所以写在 setter 里的 "if (!syncingControls) afterPendingEdited()" 是**死代码** ——
        // T3-1 用探针在每条 apply 回调瞬间采样，syncingControls 100% 为 true、0 次 false。
        //
        // 放在 super.apply() 之后：pending 已经是"控件的最新值"，
        // 此时派生/更新快照才是对的。滑块路径不受影响（它的 ChangeListener 自己已经调过）。
        afterPendingEdited();

        NeovideCursorSettings svc = serviceOrNull();
        if (svc == null) {
            return;
        }
        // 【P-L-10】会话已关闭（dispose 后 baseline 置 null）时不该再 apply：
        // SettingsField.differs 没有空检查（dirtyAnyField 有），继续走会 NPE。
        if (baseline == null) {
            LOG.warn("neovide-cursor: apply() 在会话已关闭（baseline=null）时被调用，忽略");
            return;
        }
        NeovideCursorSettings.State target = svc.getState();

        // 【P-M-1，2026-10-31 第 3 批收尾】整份快照：A3..A5.5 任一处抛出都回滚到这里。
        //
        // 【为什么是整份快照而不是「已写字段清单」】
        // 逐字段清单是第二份要与 SettingsField.FIELDS 同步的清单 —— 正是本项目反复踩的
        // 「同一语义两处维护」病根（陷阱 7）。State.copyFrom 本来就要跟随字段表更新
        // （六层链路的要求），复用它不会多出一份会漏的清单。
        //
        // 【为什么不是「先写副本、成功后替换引用」】
        // NeovideCursorSettings.getState() 明确返回内部对象（不新建、不复制），
        // 换引用会让 Tools 菜单 / CONFIG 同步持有的旧引用全部失效。
        NeovideCursorSettings.State rollback = deepCopy(target);
        boolean paintDiagBefore = NeovideCaretManager.isPaintDisabled();
        // 落盘结果在 try 内赋值、在 try 外判定 —— 两种失败的语义在结构上分开（java-reviewer L-1）。
        NeovideCursorSettings.PersistResult persisted;

        try {
            // A3：逐字段脏标记合并（缺陷 3 的修法本体）—— 从 {@link SettingsField#FIELDS} 派生。
            //
            // 【0.9.9 / B2：为什么改成遍历表】
            // 这里原来是 20 段手写的 if，每段自己记得用哪种比较（float 用 Float.compare、
            // 颜色用 equalsIgnoreCase、其余用 !=）。它是「加一个参数要改 8 处」的第 6 处，
            // 而漏掉的后果是静默的：存了但读不到、改了但应用按钮不亮。
            // 现在比较语义由表项的 same 函数各自携带，遍历只负责「不同就拷」。
            //
            // 【语义一字未改】每个字段用的比较函数与旧代码逐条对应：
            //   float → Float.compare（NaN / -0.0f 两个边界都对）
            //   HEX   → equalsIgnoreCase（sanitizeColor 统一大写，手改 XML 可能留小写）
            //   其余  → 值比较
            for (SettingsField sf
                    : SettingsField.FIELDS) {
                if (sf.differs(pending, baseline)) {
                    sf.copy(pending, target);
                }
            }

            // 21（0.9.9 / 自定义预设）：内置预设【永久只读】，用户改动不污染它。
            //
            // 【模型对比】
            //   0.9.8：改动写进「该内置预设的覆盖值」→ 内置被污染 → 需要「（已修改）」后缀
            //          + 「恢复为默认值」按钮来收场。
            //   0.9.9：改动只落在<b>当前这个自定义预设</b>上；如果当前选的是内置预设，
            //          那么在拖动那一刻就已经派生出了一份副本（见 syncCustomPresetIfNeeded），
            //          内置那个一位数都不动。于是「已修改」概念消失。
            //
            // 这里只做「把 pending 里的自定义预设表/当前名同步到 target」这一件事。
            if (!SettingsField
                    .textSame(pending.customAnimPresets, baseline.customAnimPresets)) {
                target.customAnimPresets = pending.customAnimPresets;
            }
            if (!SettingsField
                    .textSame(pending.animCustomName, baseline.animCustomName)) {
                target.animCustomName = pending.animCustomName;
            }
            // 2026-10-29：颜色预设三件套（与动画同一套脏合并纪律）
            if (!SettingsField
                    .textSame(pending.customColorPresets, baseline.customColorPresets)) {
                target.customColorPresets = pending.customColorPresets;
            }
            if (!SettingsField
                    .textSame(pending.colorCustomName, baseline.colorCustomName)) {
                target.colorCustomName = pending.colorCustomName;
            }
            if (pending.colorPresetBase != baseline.colorPresetBase) {
                target.colorPresetBase = pending.colorPresetBase;
            }


            // A4：落盘（P-C-1：三态结果必须接住，不能丢）
            //
            // 【2026-10-31 第 3 批审查 P-C-1，CRITICAL】原来这行是 `svc.persistQuietly();`，
            // 返回值被丢弃。产生侧（NeovideCursorSettings.persistQuietly）明确区分
            // CONFIRMED / DEFERRED / FAILED，消费侧却当它不存在 —— 磁盘只读、
            // 序列化自检失败、saveSettings() 抛异常时，面板照常「应用成功」并关闭，
            // 重启后全部回滚，全程零提示。
            persisted = svc.persistQuietly();

            // A5：唯一生效入口（写字段 → 调 setter → 刷新三类缓存）
            NeovideCaretManager.applyConfig();

            // A5.5：性能诊断（高级区，唯一不持久化的项）。
            // 只在**变化时**下发：setPaintDisabled 会写一行日志并清屏，每次 apply 都调会刷屏。
            if (NeovideCaretManager.isPaintDisabled() != paintDiag) {
                NeovideCaretManager.setPaintDisabled(paintDiag);
            }

            // 探针注入点（P-M-1）：生产恒为 null，代价只是一次字段读。
            if (applyFaultForProbe != null) {
                applyFaultForProbe.run();
            }

        } catch (Throwable t) {
            // 【P-M-1】A3..A5.5 中途抛出：把内存态整体回滚到 apply 之前。
            //
            // 与 P-C-1 的 FAILED 严格分开：FAILED 是「已写进 State、磁盘没写成」，
            // 按用户拍板保留内存新值；这里是「连 State 都没写完」，必须撤销。
            try {
                target.copyFrom(rollback);
            } catch (Throwable ignored) {
                // 回滚本身失败：至少保留下面的提示与日志
            }
            try {
                NeovideCaretManager.applyConfig();      // 用回滚后的 State 重建 CONFIG / 缓存
            } catch (Throwable ignored) {
                // 同上
            }
            try {
                // 【code-reviewer L-5】与 A5.5 同一条纪律：只在变化时下发
                // （setPaintDisabled 会写一行日志并清屏）。
                if (NeovideCaretManager.isPaintDisabled() != paintDiagBefore) {
                    NeovideCaretManager.setPaintDisabled(paintDiagBefore);
                }
            } catch (Throwable ignored) {
                // 同上
            }
            // 【java-reviewer M-2 / code-reviewer L-4】回滚落盘的结果不能丢（P-C-1 的纪律）：
            // 若 A4 已把新值写进磁盘、这次补写又失败，磁盘会停在新值，
            // 而提示说「已回滚到应用前的状态」—— 重启后并不成立。必须如实告知。
            boolean diskRollbackUncertain = false;
            try {
                NeovideCursorSettings.PersistResult rb = svc.persistQuietly();
                if (rb != NeovideCursorSettings.PersistResult.CONFIRMED) {
                    diskRollbackUncertain = true;
                    try {
                        LOG.warn("neovide-cursor: 回滚落盘未确认（" + rb + "），磁盘可能仍是新值");
                    } catch (Throwable ignored) {
                        // 日志不可用：下面的提示仍会说明风险
                    }
                }
            } catch (Throwable ignored) {
                diskRollbackUncertain = true;
            }
            try {
                LOG.warn("neovide-cursor: 应用设置时抛出，已回滚内存态（baseline 未前移，可重试）", t);
            } catch (Throwable ignored) {
                // 日志子系统不可用：不能反过来连累提示
            }
            persistFailed = true;                       // 保持 isModified=true，允许重试
            showUserNotice(APPLY_FAILED_TITLE,
                    diskRollbackUncertain ? APPLY_FAILED_MESSAGE_DISK : APPLY_FAILED_MESSAGE, true);
            // 【java-reviewer M-3】回滚与提示已做完，但致命错误必须让平台看见：
            // 吞掉 OutOfMemoryError / StackOverflowError 会让 JVM 在不可用状态下继续跑。
            if (t instanceof VirtualMachineError) {
                throw (VirtualMachineError) t;
            }
            return;
        }

        // 【P-C-1】落盘失败：不推进 baseline，并明确告诉用户「现在能用，但活不过重启」。
        //
        // 【为什么必须不推进 baseline】
        // baseline 是「已经保存成功的那一版」的比较基准。若在 FAILED 后照样前移，
        // 之后任何一次 apply 的逐字段判据（pending vs baseline）都会认为这些字段
        // 「没改过」，即使平台再次调用 apply 也不会重新写它们 —— 重试链路就断了。
        //
        // 【为什么还要 persistentFailed 标志（审查 H-1）】
        // 光不前移 baseline 不够：平台先看 isModified()，而 A3 已把 pending 写进
        // 活 state，「pending vs state」判据此时为 false。于是平台根本不会再调 apply()。
        // 置标志后 isModified() 保持 true，应用/确定按钮可用，重试才真的存在。
        //
        // 【FAILED 时为什么不回滚内存态（与 P-M-1 的异常路径分开）】
        // target 已经写进 service 且 applyConfig() 已生效；用户拍板的是
        // 「不阻止关闭、给提示」，不是「落盘失败即撤销」。所以内存里继续可用，
        // 只是活不过重启 —— 文案正是这么写的。
        // 而 P-M-1 处理的是「连 State 都没写完」：那种半新半旧必须整体撤销。
        //
        // 【为什么这一段在 try 之外（java-reviewer L-1）】
        // 它若留在 try 内，showUserNotice 万一抛出（其内部 LOG.warn 在日志子系统
        // 被摘时可能抛）会被上面的 catch 误判成「连 State 都没写完」并回滚内存态 ——
        // 与用户拍板的「落盘 FAILED 时不回滚内存」相反。放在 try 外，两种失败的
        // 语义边界由代码结构本身保证，不靠「showUserNotice 不会抛」这条隐含前提。
        //
        // 【为什么 return 而不是继续走 A6–A8】
        // A6 会把 baseline 前移、A8 会把控件回灌成 target 值。两者都在宣称
        // 「这一版已经落地」，与事实相反。保持 pending / baseline / 控件原样，
        // 用户重试或关闭面板都由他自己决定（用户 2026-10-31 拍板：不阻止关闭）。
        if (persisted == NeovideCursorSettings.PersistResult.FAILED) {
            persistFailed = true;
            showUserNotice(PERSIST_FAILED_TITLE, PERSIST_FAILED_MESSAGE, true);
            return;
        }
        persistFailed = false;

        // A6+A7：pending 与 baseline 【同源前移】到 target。
        //
        // 【为什么合成一次调用】原来这里是两条独立语句：
        //     baseline = deepCopy(target);
        //     pending  = deepCopy(target);
        // R-01 那个 bug（第二次点「应用」把 Tools 的改动冲掉）就是漏了第二条。
        // 合成 EditSession.reloadFrom 之后，两者在方法体内一起做，结构上漏不掉。
        session.reloadFrom(target);
        syncSessionViews();
        // A7：pending 必须与 baseline 【同源】前移（0.9.5 t7 / R-01）。
        //
        // 【不这么做的实际后果 · 第二次点「应用」会冲掉 Tools 的改动】：
        //   1) 第 1 次 apply：用户没碰 X，pending.X == baseline.X → 不写 → Tools 的 X 保住；
        //   2) 但 pending.X 仍是【面板打开时的旧值】，而 target.X 已是 Tools 的新值
        //      → dirtyAnyField(pending, state) 仍为真 → 按钮保持点亮；
        //   3) 第 2 次 apply：baseline 已被前移成 Tools 的新值，
        //      于是 pending.X != baseline.X 成立 → 把【旧值】写回去 → Tools 被冲掉。
        // 两者同源前移后，第 2 次 apply 的判据全部为「没变」，不会再写任何字段。
        // A8：控件也必须跟着回灌到 target（t7 补强 —— 只前移 pending 是不够的）。
        //
        // 【为什么 A7 单独不够】：pending 前移之后，控件里<b>仍显示面板打开时的旧值</b>。
        // 第 2 次 apply 一开始就 {@code super.apply()}（把控件值写进 pending），
        // 于是 pending 又被<u>陈旧控件值</u>覆盖回去 → 判据重新变成「变脏」
        // → 把旧值写进 target → Tools 的改动第二次被冲掉。
        // 回灌控件后控件值与 target 一致，super.apply() 写回的也是同一组值，判据保持「没变」。
        //
        // 【为什么必须用 super.reset() 而不是只调 syncAllControlsFromPending()】：
        // 后者只回灌滑块 / 输入框 / ColorPanel / 数值标签 —— <b>复选框与下拉不在它的覆盖范围里</b>。
        // 而本例被 Tools 改掉的恰恰是复选框（overlayFadeOut）：控件仍显示 true，
        // 第 2 次 super.apply() 会把 true 写回 pending，再次冲掉 Tools 的 false。
        // {@code super.reset()} 走的是 DialogPanel 自己的 reset 回调表（全部绑定控件），
        // 正好补齐这一块；两者配合才完整。
        boolean prevSyncA8 = syncingControls;      // 【P-M-9】保存前值
        boolean prevDeriveA8 = suppressDerive;
        syncingControls = true;
        suppressDerive = true;
        try {
            super.reset();          // DialogPanel 把 pending 灌进【所有】绑定控件（含复选框/下拉）
        } finally {
            syncingControls = prevSyncA8;
            suppressDerive = prevDeriveA8;
        }
        syncAllControlsFromPending();
    }

    /**
     * 是否有未保存的改动。
     *
     * <p><b>两半都必须有</b>（契约 §1.3.1 的 C，缺一即踩 B-1 或 B-2）：
     * <ol>
     *   <li>{@code super.isModified()} —— 抓「控件值 vs getter()」的差异
     *       （复选框/下拉被点，或输入框里"键入但未 apply"的文字）；</li>
     *   <li>{@code dirtyAnyField(pending, state)} —— 抓「pending vs state」的差异
     *       （滑块拖动已写 pending，但组件值与 getter 一致，super 看不见）。</li>
     * </ol>
     *
     * <p><b>为什么 dirtyAnyField 不可省</b>：修法 3 让 getter 返回 {@code snap(pending)}，
     * 于是滑块组件值恒等于 {@code getter()}，super 对滑块<b>永远</b>返回 false（B-1：
     * 应用按钮变灰 → 拖动被静默丢弃）。而拖动已经把 pending 写成新值，故这一半能抓到。
     *
     * <p><b>为什么 super 不可省</b>：只比 pending vs state 时，
     * 「精确值 333 / 刻度 350」会让 isModified 恒真（B-2：OK 按钮永远亮着）。
     */
    @Override
    public boolean isModified() {
        // 【P-C-1 / 审查 H-1】落盘失败过 → 必须保持「有未保存改动」。
        //
        // 平台的 ConfigurableEditor.apply() 先检查 isModified()，为假就传 null、
        // 根本不调本页的 apply()。而失败时 A3 已经把 pending 写进活 state，
        // 下面两条判据都会是 false —— 不补这一条，用户点「应用」重试时平台会直接跳过，
        // 「不推进 baseline 以便重试」就成了空话。成功落盘 / reset() 会清零。
        if (persistFailed) {
            return true;
        }
        NeovideCursorSettings.State cur = currentState();
        return super.isModified()
                || colorPanelModified(cur)
                || dirtyAnyField(pending, cur);
    }

    /**
     * pending 与 state 是否有【任一】字段不同（{@code isModified()} 的第 3 半）。
     *
     * <p><b>0.9.9 / B3：委托给 {@link SettingsField#dirtyAnyField}（全项目唯一实现）。</b>
     *
     * <p>这里原来是 21 行手写的链式 {@code ||}，与 {@code apply()} 里的 20 段 if
     * <b>是同一套判据的两份手抄</b> —— 代码注释自己都写着「与 apply 的判据同源」。
     * 两份手抄的后果是实打实的两个已修复缺陷：
     * <ul>
     *   <li>M4 加 {@code typingSmoothness} 时只补了 apply 这边 → isModified() 恒 false
     *       → 用户实测「输入平滑拉不动应用」；</li>
     *   <li>0.9.8 加覆盖串时同样漏了 → 改了预设覆盖后点不了「应用」。</li>
     * </ul>
     *
     * <p>现在<b>只有一份实现</b>（在表类里），生产代码与探针调的是同一个函数 ——
     * 结构上不可能再出现「补了一边忘了另一边」，也不可能出现「探针测影子实现」。
     */
    static boolean dirtyAnyField(NeovideCursorSettings.State p, NeovideCursorSettings.State s) {
        return SettingsField.dirtyAnyField(p, s);
    }

    /** HEX 必须忽略大小写：{@code sanitizeColor} 统一成大写，用户手改 XML 可能留小写。 */
    static boolean eqHex(String a, String b) {
        return a == null ? b == null : a.equalsIgnoreCase(b);
    }

    /**
     * 字符串逐字相等，{@code null} 一律当 {@code ""}。
     *
     * <p>自定义预设串对 null 一律按空串处理（覆盖值机制已随 0.9.88 删除，
     * 这里只是防御），但 {@code State} 是可以被外部 new 出来并塞 null 的
     * （探针 / 手写测试），直接 {@code equals} 会 NPE —— 在 {@code isModified()}
     * 里 NPE 就是整页打不开。
     */
    static boolean eqText(String a, String b) {
        String x = (a == null) ? "" : a;
        String y = (b == null) ? "" : b;
        return x.equals(y);
    }

    /** ColorPanel 与 state 的颜色是否不同（不是 DialogPanel 的绑定控件，必须单独比）。 */
    private boolean colorPanelModified(NeovideCursorSettings.State cur) {
        return colorBindings.anyDiffers(cur);
    }

    @Override
    public void disposeUIResources() {
        super.disposeUIResources();
        tailColorPanel = null;
        shadowColorPanel = null;
        animPresetCombo = null;
        animNewBtn = null;
        animRenameBtn = null;
        animDeleteBtn = null;
        // 【2026-10-29 审查 M1】颜色三个新按钮也要释放 —— 漏掉会让已 dispose 的
        // Swing 组件仍被强引用，且延迟事件/探针调到 refreshCustomButtons() 时会
        // 对已释放组件 setEnabled。
        colorNewBtn = null;
        colorRenameBtn = null;
        colorDeleteBtn = null;
        colorPresetCombo = null;
        singleMoveHint = null;
        crossMoveHint = null;
        // ==================== 2026-10-31 / P-M-11：预览与 5 个非 DSL 控件 ====================
        //
        // 【为什么必须补这 8 个 null】
        // 上面已经逐个释放了颜色面板 / 下拉 / 按钮，判据是「已脱离组件树的对象不得被继续强引用」。
        // 同一个判据完全适用于下面 8 个字段，只是当初没做到底：
        //
        //   inlinePreview / crossPreview / glowPreview —— 每个 AnimationPreview 各持
        //       一整棵 Swing 组件树（面板 + 四个 TrailCorner + 两个 Timer）。不置 null，
        //       它们被 Configurable 强引用到应用退出。
        //   previewConfig —— **最关键的一个**：refreshPreviews() 的守卫就是
        //       `if (previewConfig == null) return;`。不置 null，dispose 之后任何一个
        //       排队到达的事件（ColorPanel 回调、延迟 repaint）仍会走进 refreshPreviews，
        //       把参数写进 previewConfig，再对三个已 dispose 的预览逐个
        //       onConfigChanged() + repaint()。组件不会炸（Swing 对不可见组件的 repaint
        //       会早退），但这正是「已释放对象仍在被写」——release 没做完。
        //   trailModeCombo / paintDiagCheck / animRestoreBtn / colorRestoreBtn ——
        //       都是非 DSL 绑定、由本类手工同步的控件，与上面已释放的那批同类。
        //
        // 【为什么是 8 个而不是更多】判据是「非 DSL 绑定 + 本类强引用 + dispose 后仍可达」。
        // bindings / animPresetItems / colorPresetItems 已经 clear()，session 已经 close()，
        // 它们不是「被漏掉的引用」，是「已清空的容器」，不在这 8 个之内。
        inlinePreview = null;
        crossPreview = null;
        glowPreview = null;
        previewConfig = null;
        trailModeCombo = null;
        paintDiagCheck = null;
        animRestoreBtn = null;
        colorRestoreBtn = null;
        bindings.clear();
        animPresetItems.clear();
        colorPresetItems.clear();
        session.close();
        syncSessionViews();
    }

    // ==================== 搜索定位（已摘除，2026-10-31 / P-M-2）====================

    // 这里原来覆写 SearchableConfigurable#enableSearch(String)，用一张手写关键字表
    // （SettingsSearchIndex）把焦点滚到对应字段。用户 2026-10-31 拍板「平时不用，去掉」，
    // 理由是那张表维护成本高、覆盖面还窄（多数项点了没反应，且「常驻/高帧」曾映射到
    // 辉光层数）。移除覆写后，接口的 default 实现返回 null，**平台自己的设置搜索接管**
    // —— 它索引的是面板上的真实文案与控件，不需要我们再维护一份映射。
    //
    // SettingsSearchIndex.java 暂时保留：它是零状态的独立类，断开注册后已是零引用。
    // 删除它要连带检查探针与历史文档，属于独立清理
    // （已登记 docs/archive/decisions/DECISIONS-PANEL-2026-10-31.md §10.2），不在本轮白名单的最小改动里做。

    // ==================== 小工具 ====================

    /**
     * 复选框（不带行内文字：DSL 的行首文字与行内控件是两列，
     * 契约 §2.4 要求「左侧是字段名、右侧是控件」）。
     *
     * <h2>为什么这里要挂显式 ActionListener（2026-10-29）</h2>
     *
     * <p>实测（{@code VPreviewParity} 的 8/9 两条）：DSL 的
     * {@code ButtonKt.bindSelected} 给出的 {@code MutableProperty.set()}
     * <b>只在 {@code DialogPanel.apply()} 时被调用</b>，用户点一下复选框时它<b>不</b>触发。
     * 也就是说：
     *
     * <pre>
     *   滑块   用户拖动 → ChangeListener → 立刻写 pending            （实时）
     *   复选框 用户勾选 → 只改 Swing 状态，pending 纹丝不动           （要等应用）
     * </pre>
     *
     * <p>同一张面板里两种控件两种语义，后果用户可见：
     * <ul>
     *   <li>勾「启用辉光」后预览毫无反应（预览读 pending → previewConfig）；</li>
     *   <li>要等点「应用 / 确定」甚至关掉设置页再打开才生效
     *       —— 用户原话「只有关闭设置回来才好」；</li>
     *   <li>{@code shadowOn} 联动属性也不会跟着变，三个辉光滑块该置灰时不置灰。</li>
     * </ul>
     *
     * <p><b>修法与当年修滑块完全一致</b>：不信 DSL 的隐式绑定，显式挂监听器
     * （见文件头「修法 1：显式 {@code slider.addChangeListener}」）。
     * 这里挂 {@code addActionListener} —— {@code JCheckBox} 的选中态变化通过
     * ActionEvent 上报；程序化 {@code setSelected()} <b>不会</b>触发它，
     * 这正是守门探针必须用 {@code doClick(0)} 而不是 {@code setSelected} 的原因。
     *
     * <p><b>为什么同时写 pending 和刷新预览</b>：pending 是「用户当前看到的值」，
     * 滑块就是这么做的。否则勾选后 {@code isModified()} 与「当前预设」下拉的
     * 判据都还停在旧值上。
     *
     * <p><b>为什么现在调 {@link #refreshPresetDisplay()}（滑块走的那一路）</b>：
     * 这里原来只调 {@code refreshPreviews()}，理由是「刷新预设显示会立刻派生副本，
     * 属于产品可见变更，先问用户」。用户 2026-10-31 明确拍板「复选框也生成副本」
     * （第 3 批审查 P-M-10）—— 同一张面板里，拖滑块会派生、勾复选框不派生，
     * 是两种语义，改动无处可存。现在两条路径共用同一条落脚链路：
     * {@code refreshPresetDisplay() → afterPendingEdited() → 派生/更新快照 → 重算下拉}。
     *
     * <p><b>怎么保证程序化回灌不派生</b>：{@code reset()} / 切预设 / {@code apply()}
     * 后的回填全程 {@code syncingControls = true}，本监听器第一行就 return；
     * {@code syncAllControlsFromPending()} 另有 {@code suppressDerive} 兜底。
     * 所以「装载历史配置凭空多出副本」不会复发，也不会无限派生。
     */
    private Cell<JBCheckBox> bindCheck(Row row,
                                       Function0<Boolean> getter,
                                       final java.util.function.Consumer<Boolean> setter) {
        Cell<JBCheckBox> cell = ButtonKt.bindSelected(row.checkBox(""),
                new MutableProperty<Boolean>() {
                    @Override public Boolean get() { return getter.invoke(); }
                    @Override public void set(Boolean v) {
                        // 这条路径只在 apply() 时走到 —— 保留，它是平台官方的回写通道。
                        setter.accept(v);
                    }
                });
        JBCheckBox box = cell.getComponent();
        if (box != null) {
            box.addActionListener(e -> {
                if (syncingControls) {
                    return;             // 程序化回灌（reset / 切预设）：不是用户编辑
                }
                setter.accept(box.isSelected());
                // 【P-M-10，2026-10-31 第 3 批审查：复选框也要有落脚点】
                //
                // 原来这里只调 refreshPreviews()：拖滑块会派生「X 副本」（滑块的
                // ChangeListener → refreshPresetDisplay → afterPendingEdited），
                // 而勾/取消一个预设域内的复选框（useShadow / overlayFadeOut）不会 ——
                // 同一类操作两种行为，改动无处可存。
                //
                // 改成与滑块同一条链路：refreshPresetDisplay() 内部先调
                // afterPendingEdited()（派生/更新快照），再重算两个下拉的显示态。
                //
                // 【两个抑制标志仍然有效】程序化回灌（reset / 切预设 / apply 后的回填）
                // 全程 syncingControls = true，本监听器第一行就 return；
                // syncAllControlsFromPending 另有 suppressDerive 兜底。所以不会出现
                //「装载历史配置凭空派生副本」，也不会无限派生。
                refreshPresetDisplay();
            });
        }
        return cell;
    }

    // 0.9.9 / Phase 2 第 2 步：纯函数已抽到 {@link SettingsUiUtil}
    private static String modeText(NeovideConfig.TrailMode mode) {
        return SettingsUiUtil.modeText(mode, MODE_SPRING_TEXT, MODE_AFTERIMAGE_TEXT);
    }

    private static NeovideConfig.TrailMode textToMode(String text) {
        return SettingsUiUtil.textToMode(text, MODE_AFTERIMAGE_TEXT);
    }

    /**
     * M6：锐度（0–100）⇄ 外扩幅度（0.60–0.05）的纯显示换算。
     *
     * <p>**不参与渲染**：真正写进 CONFIG 的仍然是 {@code shadowBlurFactor}（外扩幅度），
     * 而它是 {@code NeovideConfig} 的既有常量，本轮一个字节都没动。
     *
     * <p>映射（2026-10-31 / P-H-2 起）：<b>以出厂默认值为锚点的两段线性</b> ——
     * 0 = 外扩 0.60（最柔，原版 JS 的夸张光雾）、<b>73 = 外扩 0.20（= 默认值）</b>、
     * 100 = 外扩 0.05（最锐）。原实现是一条直线，但 0.2 不落在它的网格上，
     * 导致「点一下输入框再移开」就把 pending 写脏。完整推导见
     * {@link SettingsUiUtil} 的类注释，守门探针是 {@code VBatch3Fixes} 的 T-2。
     */
    public static float blurOfSharpness(int sharp) {
        return SettingsUiUtil.blurOfSharpness(sharp);
    }

    /** 外扩幅度 → 锐度（0–100）。M6 的显示层换算，见 {@link #blurOfSharpness(int)}。 */
    public static int sharpnessOf(float blur) {
        return SettingsUiUtil.sharpnessOf(blur);
    }

    private static boolean isSpringText(Object selected) {
        return SettingsUiUtil.isSpringText(selected, MODE_AFTERIMAGE_TEXT);
    }

    private static String fmt2(float v) {
        return SettingsUiUtil.fmt2(v);
    }

    private void graphReset(NeovideCursorSettings.State s) {
        springMode.set(s.trailMode == NeovideConfig.TrailMode.SPRING);
        shadowOn.set(s.useShadow);
        fadeOn.set(s.overlayFadeOut);
        crossTrailSizeEnabled.set(
                s.trailMode == NeovideConfig.TrailMode.SPRING
                        && !s.crossShapeExperiment && !s.leadingSnap);
    }

    /** 复选框点击后同步「拖尾密度」置灰；与 graphReset / 模式下拉共用同一判据。 */
    private void syncCrossTrailSizeEnabled() {
        crossTrailSizeEnabled.set(
                pending.trailMode == NeovideConfig.TrailMode.SPRING
                        && !pending.crossShapeExperiment && !pending.leadingSnap);
    }

    private static NeovideCursorSettings serviceOrNull() {
        try {
            return NeovideCursorSettings.getInstance();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 取当前持久化状态；服务不可用（无 Application 的离线探针）时退回默认值。 */
    private static NeovideCursorSettings.State currentState() {
        NeovideCursorSettings svc = serviceOrNull();
        if (svc != null) {
            return svc.getState();
        }
        return new NeovideCursorSettings.State();
    }


    /**
     * 把 {@link EditSession} 的两个 State 同步到本类的只读镜像字段。
     *
     * <p><b>这是本类里唯一给 {@code pending} / {@code baseline} 赋值的地方</b>
     * （RF-4 的判据就是 grep 这两个字段的赋值点 = 0）。
     *
     * <p>为什么不直接把数百处 {@code pending} 引用改成 {@code session.pending()}
     * （2026-10 重构时统计为 190 处，之后还在增长）：
     * 那样每处都变长，却不减少任何风险 —— 风险在于「谁能改变指向」，
     * 而这一点已经由「只有本方法能赋值 + 本方法只被 session 操作调用」保证。
     *
     * <p>为什么不做成「每次读都从 session 取」：{@code pending} 被当成值传给
     * {@code dirtyAnyField(pending, cur)} 之类的方法有很多次，每次都调方法没有收益。
     */
    private void syncSessionViews() {
        pending = session.pending();
        baseline = session.baseline();
    }

    private static NeovideCursorSettings.State deepCopy(NeovideCursorSettings.State from) {
        return SettingsUiUtil.deepCopy(from);
    }

    /** 供探针复用：{@code "#RRGGBB"} → Color。 */
    public static Color parseHex(String hex) {
        try {
            if (hex == null) {
                return Color.BLACK;
            }
            String h = hex.startsWith("#") ? hex.substring(1) : hex;
            return new Color(Integer.parseInt(h, 16));
        } catch (Throwable t) {
            return Color.BLACK;
        }
    }

    /** 供探针复用：Color → {@code "#RRGGBB"}。 */
    public static String toHex(Color c) {
        return String.format(Locale.ROOT, "#%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue());
    }

    private static List<String> animPresetNames() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < CursorPresets.ANIM_PRESETS.length; i++) {
            out.add(animPresetDisplayName(i));
        }
        return out;
    }

    private static List<String> colorPresetNames() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < CursorPresets.COLOR_PRESETS.length; i++) {
            out.add(colorPresetDisplayName(i));
        }
        return out;
    }

    /**
     * 内置动画预设的界面显示名（下拉、恢复按钮）。
     *
     * <p>数据层的 {@code CursorPresets.ANIM_PRESETS[i].name()} 仍是中文原名：
     * 它被写进自定义预设的父引用与「XX 副本」命名，属于用户数据，不能随界面语言漂移。
     * 没登记文案时回退到数据层名字 —— 新增内置预设不会因漏配 key 而显示 key。
     */
    static String animPresetDisplayName(int index) {
        String key = "settings.preset.anim." + index;
        return NeovideCursorBundle.containsKey(key)
                ? NeovideCursorBundle.message(key)
                : CursorPresets.ANIM_PRESETS[index].name();
    }

    /** 内置颜色预设的界面显示名；规则同 {@link #animPresetDisplayName(int)}。 */
    static String colorPresetDisplayName(int index) {
        String key = "settings.preset.color." + index;
        return NeovideCursorBundle.containsKey(key)
                ? NeovideCursorBundle.message(key)
                : CursorPresets.COLOR_PRESETS[index].name();
    }

    // ==================== 滑块绑定（滑块 + 输入框 + 标签）====================

    /** 滑块 + 输入框 + 数值标签三者一组。包私有以便 {@link SettingsSearchIndex} 读字段 key。 */
    static final class SliderBinding {
        final SliderSpec spec;
        JSlider slider;
        JBTextField textField;
        JLabel valueLabel;

        SliderBinding(SliderSpec spec) {
            this.spec = spec;
        }
    }

    // ==================== 用户可见提示 ====================

    /**
     * 把一条「用户必须知道」的消息记下来并弹给用户。
     *
     * <p><b>为什么要先判 headless</b>：离线探针（以及平台的 {@code buildSearchableOptions}
     * 之类无界面环境）里 {@code GraphicsEnvironment.isHeadless()} 为真，Swing 造对话框会抛
     * {@code HeadlessException}。那里没有用户可看，「记录」就是这次提示的全部意义；
     * 而真实 IDE 永远不是 headless，行为就是弹框。
     *
     * <p><b>为什么外层还要 try/catch</b>：提示框失败不能反过来把「落盘失败」这条更重要的
     * 信息吞掉（那正是 P-C-1 要修的病根）。弹框失败时至少留下日志与记录。
     *
     * @param title   对话框标题
     * @param message 正文（必须写清后果，不写「已保存」这类会误导的词）
     * @param error   {@code true} 用错误图标，{@code false} 用警告图标
     */
    private void showUserNotice(String title, String message, boolean error) {
        lastUserNotice = title + "：" + message;
        userNoticeCount++;
        if (isHeadlessEnvironment()) {
            LOG.info("neovide-cursor: [无界面环境] " + lastUserNotice);
            return;
        }
        try {
            // 【必须带 owner（审查 M-3）】无主模态框在设置窗内会被遮挡，
            // 或被平台拒绝嵌套模态 —— 然后被下面的 catch 降级成一条日志，
            // 用户零感知，正好回到 P-C-1 要消灭的病根。
            // createComponent() 是平台缓存的同一个 DialogPanel，不会重建 UI。
            JComponent owner = createComponent();
            if (error) {
                Messages.showErrorDialog(owner, message, title);
            } else {
                Messages.showWarningDialog(owner, message, title);
            }
        } catch (Throwable t) {
            LOG.warn("neovide-cursor: 提示框显示失败（提示已记录）：" + lastUserNotice, t);
        }
    }

    /**
     * 是否无界面（审查 M-4）。
     *
     * <p>两个判据取或：AWT 的 {@code java.awt.headless}（离线探针/桌面无显示）与平台的
     * {@code Application.isHeadlessEnvironment()}（{@code buildSearchableOptions}、
     * {@code @HeadlessTest}、远程开发等场景）。后者不保证同步设置 AWT 标志，
     * 只看 AWT 会漏判 —— 漏判的后果是去弹一个必然失败的模态框。
     */
    private static boolean isHeadlessEnvironment() {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return true;
        }
        try {
            com.intellij.openapi.application.Application app =
                    com.intellij.openapi.application.ApplicationManager.getApplication();
            return app != null && app.isHeadlessEnvironment();
        } catch (Throwable t) {
            return false;   // 判不出来就按「有界面」处理，由上面的 try/catch 兜底
        }
    }

    // ==================== 供探针读取的观测量 ====================

    /** 探针/调试用：当前预览副本（只读语义，不要改它）。 */
    public NeovideCursorSettings.State pendingForProbe() {
        return pending;
    }

    /**
     * 探针：预览窗当前拿到的辉光层数。
     *
     * <p><b>为什么需要它</b>（2026-11-01，BUG-A）：用户报告「数字输入没效果」，
     * 实际链路是「键入 → pending → refreshPreviews → previewConfig」。前两跳可以用
     * {@link #pendingForProbe()} 断言，但最后一跳只能通过预览配置本身观察。
     * 如果没有这个钩子，探针只能断言「pending 变了」，<b>无法发现
     * refreshPreviews() 没被调用</b> —— 而那正是用户看到「预览不动」的直接原因。
     *
     * @return 预览配置里的辉光层数；面板还没建预览时返回 -1
     */
    public int previewGlowLayersForProbe() {
        return previewConfig == null ? -1 : previewConfig.glowLayers;
    }

    /** 探针/调试用：面板打开那一刻的 state 快照（缺陷 3 的比较基准）。 */
    public NeovideCursorSettings.State baselineForProbe() {
        return baseline;
    }

    /** 探针/调试用：{@code syncingControls} 抑制标志的当前值。 */
    public boolean syncingForProbe() {
        return syncingControls;
    }

    /** 探针/调试用：{@code suppressDerive} 抑制标志的当前值。 */
    public boolean suppressDeriveForProbe() {
        return suppressDerive;
    }

    /**
     * 探针用（P-M-9 / 2026-10-31 第 3 批收尾）：验证两个抑制标志的<b>嵌套</b>语义。
     *
     * <p><b>为什么必须专门开一个入口</b>：嵌套错误在单层调用下<b>不可观察</b> ——
     * 外层 {@code finally} 无论如何都会把标志复位，最终值恒为 {@code false}。
     * 只有在「外层已置 true、内层跑完、外层还没结束」这个<b>中间态</b>，
     * 才能看出内层是否把外层的 true 误清成 false。
     *
     * <p>本方法<b>不复制任何业务逻辑</b>：它调用的 {@link #syncAllControlsFromPending()}
     * 就是 {@code reset()} / {@code apply()} 用的那条生产回灌路径，里面还会再进入
     * {@code super.reset()} 与 {@code refreshPresetDisplay()} 两层抑制块。
     *
     * @return {@code {syncingControls, suppressDerive}} 在调用结束后的值；
     *         修好后两者都必须仍是 {@code true}
     */
    public boolean[] suppressionNestingForProbe() {
        boolean prevSync = syncingControls;
        boolean prevDerive = suppressDerive;
        syncingControls = true;
        suppressDerive = true;
        try {
            syncAllControlsFromPending();
            return new boolean[]{syncingControls, suppressDerive};
        } finally {
            syncingControls = prevSync;
            suppressDerive = prevDerive;
        }
    }

    /** 探针用：最近一次「必须让用户知道」的提示（标题：正文）；{@code null} = 还没有过。 */
    public String lastUserNoticeForProbe() {
        return lastUserNotice;
    }

    /** 探针用：累计提示次数（用来判断「这一次确实新增了一条」）。 */
    public int userNoticeCountForProbe() {
        return userNoticeCount;
    }

    /**
     * 探针/调试用：按 <b>SPECS 声明顺序</b>返回滑块（一项一个）。
     *
     * <p>与 {@link #textFieldsForProbe()} / {@link #labelsForProbe()} 同序。
     * <b>注意顺序口径</b>：这是 SPECS 顺序，<b>不是</b>面板渲染顺序 ——
     * 面板顺序由 {@code VUi.KEYS} 表达（加控件后两者会分家）。
     */
    public List<JSlider> slidersForProbe() {
        List<JSlider> out = new ArrayList<>();
        for (SliderBinding b : bindings) {
            out.add(b.slider);
        }
        return out;
    }

    /** 探针/调试用：每个滑块的输入框（一项一个），与 {@link #slidersForProbe()} 同序。 */
    public List<JBTextField> textFieldsForProbe() {
        List<JBTextField> out = new ArrayList<>();
        for (SliderBinding b : bindings) {
            out.add(b.textField);
        }
        return out;
    }

    /** 探针/调试用：全部数值标签，与 {@link #slidersForProbe()} 同序（不写死数量，避免再次过期）。 */
    public List<JLabel> labelsForProbe() {
        List<JLabel> out = new ArrayList<>();
        for (SliderBinding b : bindings) {
            out.add(b.valueLabel);
        }
        return out;
    }

    /** 探针/调试用：每个滑块的字段名（一项一个），与 {@link #slidersForProbe()} 的滑块同序。 */
    public List<String> sliderKeysForProbe() {
        List<String> out = new ArrayList<>();
        for (SliderBinding b : bindings) {
            out.add(b.spec.key);
        }
        return out;
    }

    /**
     * 探针：某个滑块在 pending 里的【精确刻度值】（未吸附）。
     *
     * <p>供探针核对「控件显示值 vs 数据真值」时使用 ——
     * 必须走面板自己的 {@code spec.readTick}，否则口径会不一致
     * （例如 shadowBlurFactor 的 readTick 是 sharpnessOf 转换）。
     */
    public int sliderExactTickForProbe(int index) {
        SliderSpec s = bindings.get(index).spec;
        return s.readTick.applyAsInt(pending);
    }

    /** 探针/调试用：某个滑块的刻度表规格（min/max/step）。 */
    public int[] sliderRangeForProbe(int index) {
        SliderSpec s = bindings.get(index).spec;
        return new int[]{s.min, s.max, s.step};
    }

    /** 探针/调试用：动画预设下拉。 */
    public com.intellij.openapi.ui.ComboBox<String> animPresetComboForProbe() {
        return animPresetCombo;
    }

    /** 探针/调试用：动画预设「恢复为「X」默认值」按钮（0.9.6 / M5）。 */
    public javax.swing.JButton animRestoreButtonForProbe() {
        return animRestoreBtn;
    }

    /** 探针/调试用：颜色预设「恢复为「X」默认值」按钮（0.9.6 / M5）。 */
    public javax.swing.JButton colorRestoreButtonForProbe() {
        return colorRestoreBtn;
    }

    /** 探针/调试用：拖尾渲染模式下拉（M2 / U24）。 */
    public com.intellij.openapi.ui.ComboBox<String> trailModeComboForProbe() {
        return trailModeCombo;
    }

    public com.intellij.openapi.ui.ComboBox<String> colorPresetComboForProbe() {
        return colorPresetCombo;
    }

    /** 探针/调试用：自定义预设的三个动作按钮（0.9.9）。缺任何一个都说明没挂到界面上。 */
    // 【2026-10-29 审查 M2】颜色三个按钮的探针访问器。
    // 项目有过「方法写了、字段声明了，但 createPanel 里从没创建按钮」的历史，
    // 所以凡是要用户点的东西都要有一条断言证明它真的在组件树上。
    public javax.swing.JButton colorNewButtonForProbe() {
        return colorNewBtn;
    }

    public javax.swing.JButton colorRenameButtonForProbe() {
        return colorRenameBtn;
    }

    public javax.swing.JButton colorDeleteButtonForProbe() {
        return colorDeleteBtn;
    }

    public javax.swing.JButton animNewButtonForProbe() {
        return animNewBtn;
    }

    public javax.swing.JButton animRenameButtonForProbe() {
        return animRenameBtn;
    }

    public javax.swing.JButton animDeleteButtonForProbe() {
        return animDeleteBtn;
    }

    /** 探针/调试用：两条动态耦合提示。 */
    public JLabel[] couplingHintsForProbe() {
        return new JLabel[]{singleMoveHint, crossMoveHint};
    }

    public ColorPanel tailColorPanelForProbe() {
        return tailColorPanel;
    }

    public ColorPanel shadowColorPanelForProbe() {
        return shadowColorPanel;
    }

    /** 探针/调试用：强制重算预设显示（不经过下拉事件）。 */
    public void refreshPresetDisplayForProbe() {
        refreshPresetDisplay();
    }

    /**
     * 探针/调试用：直接驱动 ColorPanel 的变更回调体（t7 / R-02 的第 4 处入口）。
     *
     * <p>为什么需要它：{@code ColorPanel.setSelectedColor(...)} <b>不派发</b> ActionEvent，
     * 只有用户在弹出选择器里确认时才派发。探针要覆盖这条路径，
     * 就等价调用同一个回调体 —— 它驱动的正是生产代码里 {@code addActionListener} 指向的方法。
     */
    public void onColorPanelChangedForProbe() {
        onColorPanelChanged();
    }

    /** 探针/调试用：模拟用户在下拉里选了某个动画预设（下标 = 预设下标）。 */
    public void pickAnimPresetForProbe(int index) {
        animPresetCombo.setSelectedIndex(index);
    }

    /**
     * 探针/调试用：按<b>名字</b>选中预设。
     *
     * <p>比按下标可靠：下拉 = 7 个内置 + N 个自定义，自定义项的<b>顺序会随派生/删除变化</b>。
     * 探针按下标算位置时，一旦中途多派生了一个副本就会选错项
     * （M5-13 曾因此读到 10 而不是 3）。
     *
     * @return true = 找到并已选中；false = 没有这个名字
     */
    public boolean pickAnimPresetByNameForProbe(String name) {
        for (int i = 0; i < animPresetCombo.getItemCount(); i++) {
            if (name.equals(animPresetCombo.getItemAt(i))) {
                animPresetCombo.setSelectedIndex(i);
                return true;
            }
        }
        return false;
    }

    /** 探针/调试用：模拟用户在下拉里选了某个颜色预设。 */
    public void pickColorPresetForProbe(int index) {
        colorPresetCombo.setSelectedIndex(index);
    }

    /**
     * 探针用：直接调用 {@link #refreshPreviews()}。
     *
     * <p><b>为什么需要它</b>：dispose 之后必须验证「刷新预览」这条路真的被
     * {@code previewConfig == null} 挡住了。走 {@code refreshPresetDisplayForProbe()}
     * 验证不了 —— 它第一句就判两个下拉是否为 null，dispose 之后直接早退，
     * {@code refreshPreviews()} 一次都不会被调到（那会变成一条名不副实的断言）。
     */
    public void refreshPreviewsForProbe() {
        refreshPreviews();
    }

    /**
     * 探针用：{@code disposeUIResources()} 该释放的 8 个引用当前是否为 null。
     *
     * <p>顺序固定（与 {@link #disposeUIResources()} 里的释放顺序一致）：
     * <pre>
     *   [0] inlinePreview     [1] crossPreview      [2] glowPreview
     *   [3] previewConfig     [4] trailModeCombo    [5] paintDiagCheck
     *   [6] animRestoreBtn    [7] colorRestoreBtn
     * </pre>
     *
     * <p><b>为什么是 8 个</b>：3 个预览各持一棵完整组件树；{@code previewConfig} 是
     * {@code refreshPreviews()} 的<b>唯一门槛</b>（不置 null，dispose 之后的排队事件
     * 仍会把参数写进去、并对已脱离组件树的预览 repaint）；剩下 4 个是同样的
     * 「非 DSL 绑定、却一直被强引用」的控件引用。
     *
     * @return 长度 8 的布尔数组，{@code true} = 该引用已是 null
     */
    public boolean[] disposeNullFlagsForProbe() {
        return new boolean[]{
                inlinePreview == null,
                crossPreview == null,
                glowPreview == null,
                previewConfig == null,
                trailModeCombo == null,
                paintDiagCheck == null,
                animRestoreBtn == null,
                colorRestoreBtn == null,
        };
    }
}
