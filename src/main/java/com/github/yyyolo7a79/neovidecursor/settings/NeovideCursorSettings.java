package com.github.yyyolo7a79.neovidecursor.settings;

import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.RoamingType;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.diagnostic.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * 拖尾光标的持久化服务（application 级）。
 *
 * <p><b>为什么需要它</b>：设置界面出现之前，本插件有两套互不相干的持久化 ——
 * {@link NeovideConfig} 的字段默认值（代码里的编译期常量），以及两个开关各自的
 * {@code PropertiesComponent} 键（见下方 {@code OLD_KEY_*} 常量）。一旦设置面板可以改全部 16 项，
 * 这三处就会变成三个真相源：面板里是 A、Tools 菜单里是 B、重启后是 C。
 *
 * <p>本类把「持久化真相」收敛到一处：{@link State}。数据流是单向的
 *
 * <pre>
 *   平台 XML ──loadState/noStateLoaded──▶ State ──syncStateToConfig()──▶ NeovideConfig CONFIG
 *                                          ▲                                     │
 *                                          └──── 面板 apply() / 单点 setter ◀─────┘
 * </pre>
 *
 * <p><b>为什么 {@link NeovideConfig} 不被取代</b>（三条独立理由，任一成立即足）：
 * <ol>
 *   <li><b>热路径零改动</b>：{@code CaretAnimator} / {@code TrailCorner} /
 *       {@code CaretTrailPanel} / {@code AfterimageTrail} 都持有同一份 config 引用并
 *       <b>每帧</b>读字段。改成"每次读都问 service"会把每帧几十次字段读变成服务调用。</li>
 *   <li><b>parity harness 完全依赖它</b>：{@code tools/parity/PhysicsParity.java:73}、
 *       {@code GeometryParity.java:45}、{@code TrailParityTest.java:75}、
 *       {@code tools/ime-probe/ImeGeomCriterionTest.java:203} 全部 {@code new NeovideConfig()}
 *       并依赖其默认值。取代它就是让三件套失效。</li>
 *   <li><b>审计脚本只认这个文件</b>：{@code tools/parity/run-audit.ps1} 的 19 项字面量检查
 *       全部指向 {@code core/NeovideConfig.java}。把默认值搬走等于让审计变成瞎子。</li>
 * </ol>
 * 因此 {@code NeovideConfig} 保持「运行期快照 + 默认值来源」的纯 POJO 身份，本类只做
 * <b>拷贝</b>，绝不复制一份默认值出来。
 *
 * <p><b>roaming 关闭（{@link RoamingType#DISABLED}）</b>：这批字段里
 * {@code alwaysHighFps} / {@code glowLayers} / {@code shadowBlurFactor} 是<b>性能相关</b>的
 * （弱机器上该关），平台文档也建议「特定于机器的设置不要同步」。
 */
@State(name = "NeovideCursorSettings",
       storages = @Storage(value = "NeovideCursorSettings.xml",
                           roamingType = RoamingType.DISABLED))
public final class NeovideCursorSettings implements PersistentStateComponent<NeovideCursorSettings.State> {

    private static final Logger LOG = Logger.getInstance(NeovideCursorSettings.class);

    // ==================== 旧键（迁移用，迁移完成后这两个常量会被删除）====================

    /**
     * 旧键 1：「常驻刷新」。
     *
     * <p>0.9.0 ~ 0.9.3 期间由 {@code NeovideCaretManager} 直接读写
     * {@link PropertiesComponent}。历史上这里有个 bug：读不到时的兜底值是 {@code false}，
     * 而 {@link NeovideConfig#alwaysHighFps} 的字段默认值是 {@code true} ——
     * 干净安装的用户实际拿到 {@code false}，与文档宣称相反。
     * 本类的迁移按 {@link PropertiesComponent#isValueSet} 分两支，把「从没存过」与
     * 「明确存过 false」区分开，见 {@link #migrateIfNeeded()}。
     */
    private static final String OLD_KEY_ALWAYS_HIGH_FPS = "neovide.cursor.alwaysHighFps";

    /** 旧键 2：「辉光淡出」。迁移策略同 {@link #OLD_KEY_ALWAYS_HIGH_FPS}。 */
    private static final String OLD_KEY_OVERLAY_FADE_OUT = "neovide.cursor.overlayFadeOut";

    /** 迁移版本号。{@code 1} = 旧键已迁移完毕；{@code 0} = 尚未迁移（或本轮迁移未成功落盘）。 */
    public static final int STATE_VERSION_MIGRATED = 1;

    // ==================== 目标帧率白名单（0.9.164 起：125 / 144 / 240）====================

    /** 默认档位，也是所有非法输入的回落值。 */
    public static final int TARGET_FPS_125 = 125;

    /** 144 Hz 显示器档位。 */
    public static final int TARGET_FPS_144 = 144;

    /** 240 Hz 显示器档位（0.9.164 新增）。 */
    public static final int TARGET_FPS_240 = 240;

    /**
     * 把任意输入收敛到合法档位：{@code 125 / 144 / 240}，其它一律 {@code 125}。
     *
     * <p><b>为什么必须是一个函数，而不是三处各写一遍三元表达式</b>：
     * 这个白名单有三个写入入口 —— {@link SettingsField} 里 {@code targetFps} 的 setter
     * （面板 apply / 预设还原 / Tools 菜单都走它）、{@link #loadState}
     * （启动读盘，XML 可能是手改的）、设置页下拉的读写映射。0.9.76 起这三处各写了一份
     * {@code (v == 144) ? 144 : 125}，加 240 时必须同时改三处，漏一处就出现
     * 「面板能选 240、重启回 144」或反过来的静默不一致。
     *
     * <p><b>为什么非法值回落到 125 而不是夹到最近端点</b>：档位不是连续区间。
     * 165 既不是「144 的近似」也不是「240 的近似」—— 它是这套调度没验证过的值。
     * 回落到稳定的默认档比猜一个更安全（与 {@code slopeTicks} 这类连续量的夹取规则不同）。
     *
     * @param value 任意输入（可能来自手改 XML / 旧版本残留 / 负数）
     * @return {@code 125}、{@code 144} 或 {@code 240}
     */
    public static int normalizeTargetFps(int value) {
        if (value == TARGET_FPS_144) {
            return TARGET_FPS_144;
        }
        if (value == TARGET_FPS_240) {
            return TARGET_FPS_240;
        }
        return TARGET_FPS_125;
    }

    // ==================== 动画时序的取值范围（契约 §7.1 / §7.2）====================

    /**
     * 跨行动画时长下限（秒）。
     *
     * <p><b>2026-11-07 更正</b>：旧注释「= {@code MAX_DT}，等于它会被一帧短路成瞬移」已不成立。
     * {@code MAX_DT}（{@code CaretAnimator.MAX_DT}）2026-11-10 起为 {@code 1/30 ≈ 33.3ms}，
     * 0.05s 的动画可跨约 1.5 帧推进，不再是一帧瞬移。保留 0.05 是既定量程（契约 §7.1），
     * 不是物理硬边界。
     */
    public static final float ANIM_LENGTH_MIN = 0.05f;

    /** 跨行动画时长上限（秒）。0.35 的量化依据见 {@code State#animationLength} 的 javadoc。 */
    public static final float ANIM_LENGTH_MAX = 0.35f;

    /** 短动画时长下限（秒）。 */
    public static final float SHORT_LENGTH_MIN = 0.02f;

    /** 短动画时长上限（秒）。 */
    public static final float SHORT_LENGTH_MAX = 0.25f;

    private State state = new State();

    public static NeovideCursorSettings getInstance() {
        return ApplicationManager.getApplication().getService(NeovideCursorSettings.class);
    }

    // ==================== PersistentStateComponent ====================

    /**
     * 返回内部 {@code state} 对象本身 —— <b>不新建、不复制</b>。
     *
     * <p>它是唯一持久化真相；拷贝会立刻制造第二个真相源。平台只在保存时才读它。
     */
    @Override
    public State getState() {
        return state;
    }

    @Override
    public void loadState(@NotNull State from) {
        State target = new State();

        // ---- 逐字段落地：每个字段都必须容忍缺省与越界 ----
        // XML 可能是旧版本、也可能是用户手改过的。任何一项解析失败都不该
        // 让整个 State 变成 null（那会让下一帧读到 null 字符串而崩溃）。

        target.stateVersion = Math.max(0, from.stateVersion);

        target.enabled = from.enabled;
        target.trailMode = (from.trailMode == null) ? NeovideConfig.TrailMode.SPRING : from.trailMode;

        target.hideNativeCaret = from.hideNativeCaret;
        target.alwaysHighFps = from.alwaysHighFps;
        target.overlayFadeOut = from.overlayFadeOut;

        // 【2026-10-31 校验下沉】数值字段一律**原样拷贝**，区间夹取统一放在本方法末尾
        // 的字段表遍历里（见「统一夹取」段）。原来这里每个字段各写一行
        // `clamp(from.x, lo, hi)`，与字段表是两份数字 —— 正是「补了 4 项忘了 5 项」的病根。
        target.cursorDisappearDelay = from.cursorDisappearDelay;
        target.cursorFadeOutDuration = from.cursorFadeOutDuration;

        target.tailColor = sanitizeColor(from.tailColor, new NeovideConfig().tailColor);
        target.tailOpacity = from.tailOpacity;

        target.useShadow = from.useShadow;
        target.shadowColor = sanitizeColor(from.shadowColor, new NeovideConfig().shadowColor);

        target.glowOpacity = from.glowOpacity;
        target.glowLayers = from.glowLayers;
        target.shadowBlurFactor = from.shadowBlurFactor;

        target.trailSize = from.trailSize;
        target.stretchRatioK = from.stretchRatioK;

        // 17/18：0.9.5 新增的两个「动画时序」字段（契约 §7.1）—— 也必须容忍缺省与越界。
        // 老 XML 里没有这两项 → 平台按字段初值（= NeovideConfig 现值）填充，行为不变。
        target.animationLength = from.animationLength;
        target.shortAnimationLength = from.shortAnimationLength;

        // 19（0.9.6 / M4）：输入平滑。老 XML 没有这一项 → 平台填字段初值 0f = 行为不变。
        target.typingSmoothness = from.typingSmoothness;
        // 【第二轮审查 F1，blocker】老用户的 animPresetBase 可能是 0..6（旧版有 7 个预设）。
        // 0.9.10 精简到 3 个后，如果只把上界改成 2，老下标 3..6 会被 clamp 成 2 = 「纯平滑输入」
        // —— 那是**关辉光**的预设。用户会莫名其妙失去辉光，下拉还自称他选的就是这个。
        //
        // 正确做法是**显式重映射**：只有 0/1（基础/缎带）能一对一保留，
        // 其余（3..6 的「社区·快/平滑/柔和/高对比」）一律回落到默认预设 0（基础，辉光开）。
        // 宁可让用户回到默认，也不能把他静默丢进一个关了辉光的预设。
        // 【0.9.72 修复：上界写死 1 把合法的「纯平滑输入」(2) 踢回「基础」(0)】
        //
        // 这段重映射是 0.9.10「七个预设精简到三个」时写的，上界写成 <= 1。
        // 但精简后数组就是 3 项（0=基础 / 1=缎带 / 2=纯平滑输入），
        // 上界 1 会把 2 也当成旧下标 —— 用户每次重启从「纯平滑输入」被踹回「基础」。
        //
        // 【为什么不做 stateVersion 分支迁移】
        // 本来正确做法是「依据 stateVersion 区分旧下标 2 与新合法值 2」，但：
        //   · 本插件实际只有单一用户（作者本人），没有需要保护的历史存量数据；
        //   · 加一次迁移意味着 STATE_VERSION 1→2 + 一套双分支断言，
        //     为一个不存在的人群付复杂度成本。
        // 所以直接按当前数组长度做校验 —— 越界回落默认，合法值原样保留。
        // 将来若真有外部用户，再按 stateVersion 补迁移。
        int oldBase = from.animPresetBase;
        int lastValid = CursorPresets.ANIM_PRESETS.length - 1;
        target.animPresetBase = (oldBase >= 0 && oldBase <= lastValid)
                ? oldBase
                : CursorPresets.ANIM_PRESET_DEFAULT_INDEX;

        // 21/22（0.9.9）：自定义预设表 + 当前选中名。老 XML 没有这两项 → 平台给 null
        // → 必须落成 ""。【为什么不能留 null】面板/探针里的 String.equals 会 NPE；
        // 空串才是「没有自建预设」/「选中内置」的唯一表示。
        target.customAnimPresets =
                (from.customAnimPresets == null) ? "" : from.customAnimPresets;
        target.animCustomName =
                (from.animCustomName == null) ? "" : from.animCustomName;

        // ==================== 2026-10-29：颜色预设三件套（与动画对称）====================
        // 同样的 null → "" 约定（见上面两行）：空串是「没有自建预设」的唯一表示。
        // 越界的 colorPresetBase 回落默认下标，理由与 animPresetBase 相同 ——
        // 手改 XML 塞进 99 不该让面板打不开。
        target.colorPresetBase =
                (from.colorPresetBase >= 0
                        && from.colorPresetBase < CursorPresets.COLOR_PRESETS.length)
                        ? from.colorPresetBase
                        : CursorPresets.COLOR_PRESET_DEFAULT_INDEX;
        target.customColorPresets =
                (from.customColorPresets == null) ? "" : from.customColorPresets;
        target.colorCustomName =
                (from.colorCustomName == null) ? "" : from.colorCustomName;

        // ==================== 0.9.72：补上漏拷的 5 个字段 ====================
        //
        // 【这是 BLOCKER：它们是「重启即失效」的根因】
        //
        // 本方法手写逐字段赋值（不是整份拷贝），当时 State 有 28 个字段，
        // 原来只写了 23 个 —— 漏的 5 个是：
        //   diagLogging / multiCursorNoGlow / cursorWidthPx / cursorHeightRatio / rgbGradient
        //
        // 后果：XmlSerializer 会把它们写进 XML（含 cursorWidthPx=5），
        // 但**每次启动读回时被丢弃**（target 里保持 State 的声明初值），
        // 于是用户设的光标宽度 / 高度比例 / RGB / 多光标不辉光 / 诊断日志
        // 重启即回默认，零提示。用户实测反馈「RGB 勾了重启又没了」就是这个。
        //
        // 【为什么这是第四处拷贝】项目里「同一个 State 字段要同步几处」已经有：
        //   ① 字段声明  ② SettingsField.FIELDS  ③ State.copyFrom()  ④ 本方法 loadState
        // copyFrom 在 0.9.51 补过 diagLogging，而 loadState 从来没补过。
        // 探针 VDefaultFreeze 的 F-2 只查了 FIELDS 覆盖度，查不到这里 —— 现已补 VLoadState。
        // 0.9.76 新增：目标帧率。0.9.164 起白名单 = {125, 144, 240}，其它值回落 125。
        // 判定只在这里调用一次 —— 白名单本体在 normalizeTargetFps，不在此处重复书写。
        target.targetFps = normalizeTargetFps(from.targetFps);
        // ==================== 斜度迁移（0.9.80 → 0.9.81 → 0.9.91）====================
        //
        // 【历史】0.9.80 默认 82，0.9.81 公式变了后 100 才等于上游，故曾把 82 归到 100。
        //
        // 【0.9.91 改归到 0】用户 2026-10-26/27 两次明确要求「不要单行斜拉伸」，
        // 且按纪律四-K「只有用户一个、没有老用户」—— 不存在需要「对齐上游」的
        // 陌生用户群体。所以 82（0.9.80 的出厂遗留）统一归到新默认 0。
        //
        // 用户自己机器上若存着 82，归到 0 正是他要的（他一直说不要斜）。
        // 用户真正手动调过的其它值（0-81、83-100）保持原样 —— 那是他的选择。
        //
        // 【2026-10-31】越界值的处置交给末尾的「统一夹取」：它按字段表的区间夹到**最近端点**
        // （-1 → 0、999 → 100）。原来这里是「越界一律回落 0」，是所有数值字段里唯一的例外；
        // 面板侧的预设夹回一直是「夹到端点」，两条入口因此对 999 给出不同结果。
        target.slopeTicks = (from.slopeTicks == 82) ? 0 : from.slopeTicks;

        target.diagLogging = from.diagLogging;
        target.multiCursorNoGlow = from.multiCursorNoGlow;
        // 【2026-10-31】前缘贴合（设备级）。漏这一行 = 重启即失效。
        // 布尔无需 clamp，也不参与区间夹取（见本方法末尾的字段表遍历）。
        target.leadingSnap = from.leadingSnap;
        // 【2026-11-05】跨行形状实验（设备级）。漏这一行 = 重启即失效。
        target.crossShapeExperiment = from.crossShapeExperiment;
        target.cursorWidthPx = from.cursorWidthPx;
        target.cursorHeightRatio = from.cursorHeightRatio;
        target.rgbGradient = from.rgbGradient;

        // ==================== 统一夹取（区间只来自字段表）====================
        //
        // 【为什么放在最后、为什么遍历字段表】区间是「这个字段的合法取值范围」这一数据契约，
        // 唯一来源是 SettingsField 每个字段自己的 .range(lo, hi)。本方法不再出现任何
        // (lo, hi) 字面量 —— 否则就是同一语义的第二份定义（纪律四-J 第 2 条）。
        //
        // 保留在上面、<b>不属于区间</b>的几处特殊语义：
        //   · trailMode 的 null 回落、两个预设下标越界回落（依赖数组长度，不是数值量程）；
        //   · slopeTicks == 82 的一次性迁移（历史常量）；
        //   · targetFps 的白名单（setter / loadState 都调 normalizeTargetFps，不是连续区间）。
        for (SettingsField f : SettingsField.FIELDS) {
            f.clampStateToRange(target);
        }

        state = target;

        // 先逐字段落地，再迁移 —— 迁移只在 stateVersion < 1 时才会覆盖两个布尔。
        migrateIfNeeded();
    }

    /**
     * 首次安装 / XML 不存在时由平台调用。
     *
     * <p>此时 {@code state} 仍是构造初值（= {@link NeovideConfig} 的默认值），
     * 但老用户的偏好可能正躺在旧键里 —— 所以这里也要跑一次迁移。
     */
    @Override
    public void noStateLoaded() {
        migrateIfNeeded();
    }

    // ==================== 迁移 ====================

    /**
     * 一次性把 {@link PropertiesComponent} 的两个旧键搬进 {@link State}，然后删掉旧键。
     *
     * <p>三个分支（缺一即会出现「升级后设置被重置」或「旧键复活」）：
     * <table border="1">
     *   <tr><th>分支</th><th>条件</th><th>行为</th></tr>
     *   <tr><td>A-1</td><td>旧键存在</td><td>旧键的值优先，覆盖 state 里对应的两个布尔</td></tr>
     *   <tr><td>A-2</td><td>旧键不存在</td><td>state 保留 loadState / 构造给出的值（干净安装 = 默认 true）</td></tr>
     *   <tr><td>B</td><td>{@code stateVersion >= 1}</td><td>旧键一律<b>不读</b>，只删（防止降级后再升级让旧键复活）</td></tr>
     * </table>
     *
     * <p><b>为什么必须用 isValueSet</b>：老用户若点过菜单把「常驻刷新」关掉，
     * 旧键里存的是 {@code false}；而「从未存过」也读得出 {@code false}。
     * 仅凭 {@code getBoolean(KEY, false)} 无法区分这两种情况，
     * 前者必须搬 {@code false}，后者必须落到默认 {@code true}。
     *
     * <p><b>落盘成功才删旧键</b>：迁移失败时既不删旧键、也不置版本号，
     * 下次启动重试。宁可多迁移一次，不可丢值。
     */
    void migrateIfNeeded() {
        // ---- 分支 B：新 state 已存在且已迁移过 ----
        if (state.stateVersion >= STATE_VERSION_MIGRATED) {
            deleteOldKeysIfPresent();
            return;
        }

        boolean changed = false;
        // 【H-3，2026-10-30】读旧键失败时置位。为什么要单独一个标志而不是在 catch 里直接
        // return：后面还有「落盘 → 删键」两段共用逻辑，早退判定必须发生在它们之前，
        // 而 catch 位于更里层的 try 里。
        boolean readFailed = false;
        PropertiesComponent pc = tryGetPropertiesComponent();
        if (pc != null) {
            try {
                // ---- 分支 A-1：旧键存在 → 旧键优先 ----
                // 注意默认值传 true：与 NeovideConfig.alwaysHighFps 的字段默认值一致，
                // 绝不能再传 false（那正是被修掉的那个 bug）。
                if (pc.isValueSet(OLD_KEY_ALWAYS_HIGH_FPS)) {
                    state.alwaysHighFps = pc.getBoolean(OLD_KEY_ALWAYS_HIGH_FPS, true);
                    changed = true;
                    LOG.info("neovide-cursor: 迁移 alwaysHighFps = " + state.alwaysHighFps
                            + "（来源：旧键 " + OLD_KEY_ALWAYS_HIGH_FPS + "）");
                }
                // ---- 分支 A-2：旧键不存在 → 保留 state 现值（干净安装即默认 true）----
                else {
                    LOG.info("neovide-cursor: 旧键 " + OLD_KEY_ALWAYS_HIGH_FPS
                            + " 不存在，alwaysHighFps 取默认 " + state.alwaysHighFps);
                }

                if (pc.isValueSet(OLD_KEY_OVERLAY_FADE_OUT)) {
                    state.overlayFadeOut = pc.getBoolean(OLD_KEY_OVERLAY_FADE_OUT, true);
                    changed = true;
                    LOG.info("neovide-cursor: 迁移 overlayFadeOut = " + state.overlayFadeOut
                            + "（来源：旧键 " + OLD_KEY_OVERLAY_FADE_OUT + "）");
                } else {
                    LOG.info("neovide-cursor: 旧键 " + OLD_KEY_OVERLAY_FADE_OUT
                            + " 不存在，overlayFadeOut 取默认 " + state.overlayFadeOut);
                }
            } catch (Throwable t) {
                // 【H-3，2026-10-30 修】原实现只打一行 warn，然后**照常**推进版本号并删旧键 ——
                // 一次瞬时读异常就让用户「常驻刷新 = 关」永久变回默认 true，且此后分支 B
                // 只删不读，永远无法恢复。这与同方法 FAILED 分支「绝不半途而废」的承诺相反。
                // 现在：读不到值 = 没成功 → 标记未完成，下面早退，下次启动重试。
                readFailed = true;
                LOG.warn("neovide-cursor: 读取旧键失败，本次迁移未完成"
                        + "（stateVersion 保持 0、旧键保留、不落盘、下次启动重试）", t);
            }
        } else {
            // 【为什么这里**不**算「迁移未完成」】（2026-10-30 决策点，别顺手改成 readFailed）
            // 「服务拿不到」与「读键抛异常」是两件事：
            //   · 服务拿不到 ⇒ 根本没有旧键可读，检查也检查不了；干净安装走的正是这条路径
            //     （VerifyPersistence 的 P2b 断言的就是「无 Application → 版本 0」）。
            //     deleteOldKeysIfPresent 在这条路径上本来也什么都不做（同样拿不到服务）。
            //   · 若把它也判为失败，任何一次服务竞态都会把迁移永久卡在未完成态，
            //     而「下次启动重试」永远重试不到一个不存在的服务。
            LOG.info("neovide-cursor: PropertiesComponent 不可用，跳过旧键迁移（按旧键不存在处理）");
        }

        if (readFailed) {
            // 与下面的 FAILED 分支同路：没读到值 = 没成功。
            // 特别是【不能删旧键】—— 删键不可逆，而这次我们连「旧键是否存在」都不知道。
            // 也不落盘：把一份「旧键还没搬过来」的 state 写下去，等于用默认值覆盖用户配置。
            state.stateVersion = 0;
            LOG.info("neovide-cursor: 旧键迁移中止，changed=" + changed
                    + "，stateVersion=0，未落盘、未删键");
            return;
        }

        state.stateVersion = STATE_VERSION_MIGRATED;
        PersistResult persisted = persistQuietly();
        switch (persisted) {
            case CONFIRMED:
                // 已确认落盘 → 唯一允许删旧键的分支
                deleteOldKeysIfPresent();
                break;
            case DEFERRED:
                // 排队中：版本号保持 1（内存值是对的，回退会导致永不收敛），
                // 但【不删旧键】—— 删键是不可逆动作，必须等真正确认写入。
                // 真正删键的动作在 persistQuietly 的延迟回调里、saveSettings 成功之后。
                LOG.info("neovide-cursor: 迁移落盘已排队（DEFERRED），stateVersion=1，旧键待确认后删除");
                break;
            case FAILED:
            default:
                // 真失败 → 回退版本号，保留旧键，下次启动重试。绝不半途而废。
                state.stateVersion = 0;
                LOG.warn("neovide-cursor: 迁移落盘失败（FAILED），stateVersion 回退为 0，下次启动重试；旧键保留");
                break;
        }
        LOG.info("neovide-cursor: 旧键迁移结束，changed=" + changed + "，persist=" + persisted);
    }

    /**
     * 删掉两个旧键（幂等）。
     *
     * <p>与迁移分开是有意的：分支 B（已经迁移过的老 state）也要调它 ——
     * 否则用户「降级到 0.9.3 → 在不含本服务的旧版里点菜单写回旧键 → 再升级」
     * 时旧键会复活，与 state 打架。
     */
    private void deleteOldKeysIfPresent() {
        PropertiesComponent pc = tryGetPropertiesComponent();
        if (pc == null) {
            return;
        }
        try {
            if (pc.isValueSet(OLD_KEY_ALWAYS_HIGH_FPS)) {
                pc.unsetValue(OLD_KEY_ALWAYS_HIGH_FPS);
                LOG.info("neovide-cursor: 已删除旧键 " + OLD_KEY_ALWAYS_HIGH_FPS);
            }
            if (pc.isValueSet(OLD_KEY_OVERLAY_FADE_OUT)) {
                pc.unsetValue(OLD_KEY_OVERLAY_FADE_OUT);
                LOG.info("neovide-cursor: 已删除旧键 " + OLD_KEY_OVERLAY_FADE_OUT);
            }
        } catch (Throwable t) {
            LOG.warn("neovide-cursor: 删除旧键失败（不影响本次运行）", t);
        }
    }

    private static PropertiesComponent tryGetPropertiesComponent() {
        try {
            if (ApplicationManager.getApplication() == null) {
                return null;
            }
            return ApplicationManager.getApplication().getService(PropertiesComponent.class);
        } catch (Throwable t) {
            // 【L-5，2026-10-30】原来是 `catch (Throwable) { return null; }` —— 本批唯一一个
            // 「既不记日志也不走 CursorDiag」的 Throwable。上层把 null 解释成「服务不可用 /
            // 没有旧键」，与真正异常完全无法区分，而 H-3 的不可逆删键就发生在这之后。
            //
            // 为什么不用 CursorDiag.swallowed：它在 ui 包里，settings→ui 的包环（M-8）
            // 正在待修，不该在这一批加深它。
            LOG.warn("neovide-cursor: 获取 PropertiesComponent 失败，按「服务不可用」处理", t);
            return null;
        }
    }

    // ==================== 持久化 → 运行期 ====================

    /**
     * 把 {@link State} 的字段写进 {@link NeovideConfig}（运行期唯一快照）。
     *
     * <p><b>它是纯字段拷贝，没有任何副作用</b> —— 不调 setter、不碰配色方案、
     * 不触发重绘。原因：它会在「首次 editorCreated」这个非常早的时间点被调用，
     * 此时 {@code savedCaretColor} 等副作用状态还不该动（那要由
     * {@code applyConfig()} 的 S2~S6 按严格顺序完成）。
     *
     * <p>{@code trailFactors} 由标量 {@code stretchRatioK} 派生，且<b>必须新建数组</b> ——
     * 把 State 里的引用直接交出去等于让两个真相源共享同一份可变数组。
     */
    public void syncStateToConfig() {
        NeovideConfig c = com.github.yyyolo7a79.neovidecursor.ui.NeovideCaretManager.getConfig();
        State s = state;

        // 【0.9.88】这里接 CursorDiag.configChanged —— 它原本零调用，
        // 于是 WORK-DISCIPLINE 四-C 表里承诺的 [config] 前缀从来没输出过一行。
        //
        // 判据（为什么接在这里、而不是每帧路径）：
        //   · 本方法是「State → CONFIG」的唯一入口，用户点一次应用才跑一次，
        //     不在 125fps 的热路径上 —— 逐字段打印不会刷屏；
        //   · 它正是「改了却没生效」这类投诉的第一现场：只要 [config] 里
        //     那个字段的 旧值→新值 是真的，问题就在消费侧而不在同步侧。
        //
        // 只打【真的变了】的字段：把整张表原样打一遍等于制造噪声，
        // 而"值没变"本身不是信息（syncStateToConfig 会被 applyConfig 无条件调用）。
        // 【必须先用 hasConfigMapping() 过滤】不参与 CONFIG 的字段没有 CONFIG 侧读值，
        // 拿它们去比较会让 same.test 在 boolean/float 上抛 ClassCastException ——
        // 等于把一个诊断功能变成同步路径的崩溃点。诊断关闭时整段短路，零开销。
        boolean diag = com.github.yyyolo7a79.neovidecursor.ui.CursorDiag.enabled();
        for (SettingsField f : SettingsField.FIELDS) {
            if (diag && f.hasConfigMapping()) {
                Object before = f.readStateFromConfig(c);
                f.stateToConfig(s, c);
                Object after = f.readStateFromConfig(c);
                if (!f.sameValue(before, after)) {
                    com.github.yyyolo7a79.neovidecursor.ui.CursorDiag
                            .configChanged(f.key, before, after);
                }
            } else {
                f.stateToConfig(s, c);
            }
        }

        // 派生量：新建数组，绝不复用 State 的对象引用
        // 输入平滑（M4）也在这里落地：它只改这四档系数，而 trailFactors 只在短跳分支被读
        // （TrailCorner.jump():220），因此对跨行分支零影响。
        // 三参版本：slopeTicks >= 0 时用斜度，否则沿用 k 推导（默认 -1 = 旧行为）
                c.trailFactors = deriveTrailFactors(
                        s.stretchRatioK, s.typingSmoothness, s.slopeTicks);
    }

    /**
     * 运行期 → 持久化：把 CONFIG 里能持久化的字段回写进 State（不含 stateVersion）。
     *
     * <p><b>0.9.9 / B3：从 {@link SettingsField} 表派生</b>（原来是 17 行手写赋值）。
     */
    public void syncConfigToState() {
        NeovideConfig c = com.github.yyyolo7a79.neovidecursor.ui.NeovideCaretManager.getConfig();
        State s = state;

        for (SettingsField f : SettingsField.FIELDS) {
            f.configToState(c, s);
        }

        // stretchRatioK 不在这里回写：它是 trailFactors 的「派生源」而不是派生值。
        // 若从 trailFactors 反推 k，round2 会把 4.5 变回 4.545，面板滑块就会自己漂移。
        // 反推逻辑第一期【不做】（见 SETTINGS-CONTRACT.md v2 §2.5 的裁决），
        // 只有面板 apply() 会显式写这个字段。
        if (state.stretchRatioK < 1.0f || state.stretchRatioK > 8.0f
                || Float.isNaN(state.stretchRatioK)) {
            state.stretchRatioK = 4.5f;
        }
    }

    // ==================== trailFactors 派生（契约 §2.5 的精确公式）====================

    /**
     * 由「拖尾拉伸强度」标量 {@code k} 派生四角滞后系数。
     *
     * <p><b>为什么不是「四个系数同乘一个常数」</b>：那样会同时改变 rank0 的<b>绝对时长</b>
     * （{@code shortAnimationLength × 1.0 = 110ms} 是实测调出来的观感），
     * 而用户拖「拉伸强度」时想要的只是<b>比值</b>变化。下面的公式保持 {@code f0 = 1}
     * （后缘绝对时长恒 110ms），只压缩前三档滞后量 —— 这才是「等比缩放」在 lag 域的正确实现。
     *
     * <p>基准形状取 {@code L = {0.0, 0.28, 0.58, 0.78}}（即 {@code 1 - {1.0, 0.72, 0.42, 0.22}}，
     * 与 {@code TrailCorner.jump()} 现有的梯度一致），则
     * <pre>
     *   m  = (1 - 1/k) / 0.78
     *   f0 = 1.0
     *   f1 = round2(1 - 0.28*m)
     *   f2 = round2(1 - 0.58*m)
     *   f3 = round2(1 - 0.78*m)      // 恒等于 round2(1/k)
     * </pre>
     *
     * <p><b>默认刻度必须精确复现现有数组</b>：{@code k = 4.5} ⇒
     * {@code m = 0.997150997...} ⇒ {@code {1.00, 0.72, 0.42, 0.22}}。
     * 这里对 {@code k == 4.5f} 做了一次显式特例直接返回规范常量数组 ——
     * 这是契约允许的<b>唯一</b>特例（避免 1 ulp 级差异让 parity/审计判成 DIFF），
     * 不是"为了凑值改 round2 的语义"。
     *
     * <p>自检表（端点与中段）：
     * <pre>
     *   t=10 (k=1.0) → {1.00, 1.00, 1.00, 1.00}  实际比值 1.000
     *   t=20 (k=2.0) → {1.00, 0.82, 0.63, 0.50}  实际比值 2.000
     *   t=45 (k=4.5) → {1.00, 0.72, 0.42, 0.22}  实际比值 4.545  ← 默认
     *   t=80 (k=8.0) → {1.00, 0.69, 0.35, 0.13}  实际比值 7.692
     * </pre>
     * 刻度标注用<b>标称值</b>（4.5×）：{@code round2} 把 {@code f3} 从 0.2222 取整到 0.22，
     * 实际比值必然落在标称值的 ±1.5% 内，这是公式本身的性质，不是缺陷。
     */
    public static float[] deriveTrailFactors(float k) {
        float kk = clamp(k, 1.0f, 8.0f);
        if (kk == 4.5f) {
            // 唯一允许的特例：默认刻度必须与 NeovideConfig.trailFactors 逐位相等
            return new float[]{1.0f, 0.72f, 0.42f, 0.22f};
        }
        double m = (1.0 - 1.0 / kk) / 0.78;
        return new float[]{
                1.0f,
                round2(1.0 - 0.28 * m),
                round2(1.0 - 0.58 * m),
                round2(1.0 - 0.78 * m)
        };
    }


    /**
     * 输入平滑（0.9.6 / M4）：把四角梯度朝「四角同长」压平，**总时长不变**。
     *
     * <p>{@code f'[i] = round2(f[i] + (1 - f[i]) × smooth × 0.8)}，rank0 恒为 1 ⇒
     * 后缘（最长的那一角）时长完全不动，改的只是前三档滞后量 —— 这正是「只调短跳梯度」。
     *
     * <p><b>smooth ≤ 0 时必须原样返回</b>：parity 的逐字节比对、audit 的常量审计、
     * 以及预设匹配（{@code CursorPresetApplier} 逐项比较）都依赖「默认值下数组与旧版完全一致」。
     *
     * @param smooth 0–1（面板 0–100）；0 = 关闭
     */
    /**
     * 「斜度」直接控制四角梯度差（0–100）。
     *
     * <p><b>为什么要有它（0.9.79 用户要求拆职责）</b>
     *
     * <p>{@code stretchRatioK} 现在同时表达两件事：
     * <ol>
     *   <li>四角梯度差 → 决定「斜度」（单行打字时平行四边形的倾角）</li>
     *   <li>标称倍率 → 面板显示「4.5×」之类的数字</li>
     * </ol>
     * 用户想更斜就只能把 k 拉到 8，而 k 的标签含义会让用户以为在改别的东西。
     * 这正是纪律四-D「一个字段承担两个职责 = 定时炸弹」。
     *
     * <p><b>实测各档位能到多斜</b>（2×32 光标，单行右移一字符，tools/bench/BenchSlopeRange）：
     * <pre>
     *   slope=0   → 1.00/1.00/1.00/1.00  斜度 0.00px  0.0°  纯矩形
     *   slope=25  → 1.00/0.91/0.82/0.76  斜度 0.58px  1.0°  轻微
     *   slope=50  → 1.00/0.83/0.65/0.52  斜度 1.35px  2.4°  明显
     *   slope=75  → 1.00/0.74/0.47/0.29  斜度 3.03px  5.4°  很斜
     *   slope=100 → 1.00/0.66/0.29/0.05  斜度 8.87px 15.5°  极端
     *   默认 k=4.5 →                      4.06px  7.2°   （参照）
     * </pre>
     *
     * @param slope 0–100；{@code < 0} 表示「用 k 推导」（旧值兼容，0.9.80 起不再默认走这条）
     */
    /**
     * 「斜度」：从「纯矩形」到「完全斜」的连续插值。
     *
     * <p><b>语义（用户 0.9.81 明确）</b>：
     * <ul>
     *   <li>{@code slope = 0} → <b>纯矩形拉伸</b>：同侧上下两角取平均（等速），
     *       四边形只上下伸缩、左右边缘垂直，<b>没有任何倾斜</b></li>
     *   <li>{@code slope = 100} → <b>完全斜</b>：等于 {@code k} 推导出的原值（上游原版）</li>
     * </ul>
     *
     * <p><b>关键：0 不是「取消拉伸」，是「取消倾斜」</b>。
     * 之前一版我做成「用 slope 直接生成整套系数」，slope=0 时四角全变 1.0（四角同速），
     * 连拉伸都没了 —— 那不符合用户要的「纯矩形拉伸」。
     *
     * <p><b>为什么「同侧两角取平均」就是纯矩形</b>：
     * 打字右移时 rank = {0,2,3,1}（TL/TR/BR/BL），倾斜来自：
     * <ul>
     *   <li>左边缘 = rank0(TL) 与 rank1(BL) 的时长差</li>
     *   <li>右边缘 = rank2(TR) 与 rank3(BR) 的时长差</li>
     * </ul>
     * 把这两对各自取平均 → 同侧等速 → 左右边缘都垂直 → 纯矩形。
     * 而 rank0 与 rank2 之间仍有差 → 上下伸缩 → <b>拉伸保留</b>。
     *
     * <p>实测（k=4.5、单行右移一字符、光标 2x32）：
     * <pre>
     *   slope=0   → 0.86/0.86/0.32/0.32  拉伸 5.84px  斜 0.00px  ★纯矩形
     *   slope=25  → 0.89/0.83/0.34/0.29  拉伸 6.47px  斜 1.01px
     *   slope=50  → 0.93/0.79/0.37/0.27  拉伸 7.10px  斜 2.02px
     *   slope=75  → 0.97/0.75/0.39/0.25  拉伸 7.70px  斜 3.04px
     *   slope=100 → 1.00/0.72/0.42/0.22  拉伸 8.26px  斜 4.06px  = 上游原版
     * </pre>
     *
     * @param base  由 {@code k} + {@code smooth} 推导出的基础四角系数
     * @param slope 0–100；0 = 纯矩形（无斜），100 = 完全斜（k 原值）
     * @return 插值后的四角系数（新数组）
     */
    public static float[] applySlopeOverlay(float[] base, float slope) {
        if (base == null || base.length < 4) {
            return base;
        }
        float t = clamp(slope, 0f, 100f) / 100f;
        if (t >= 1f) {
            return base;                  // 100 = 原值，无需插值
        }
        // 先构造「纯矩形」目标：rank 空间同侧配对取平均
        float[] rect = base.clone();
        for (int[] pair : new int[][]{{0, 1}, {2, 3}}) {
            float avg = (base[pair[0]] + base[pair[1]]) / 2f;
            rect[pair[0]] = avg;
            rect[pair[1]] = avg;
        }
        // 从纯矩形线性插值到原值
        float[] out = new float[4];
        for (int i = 0; i < 4; i++) {
            out[i] = round2(rect[i] + (base[i] - rect[i]) * t);
        }
        return out;
    }

    /**
     * 合成四角系数：优先用「斜度」参数，否则用 k 推导，最后叠加输入平滑。
     *
     * @param k      拉伸强度（1–8），slope &lt; 0 时才生效
     * @param smooth 输入平滑（0–1）
     * @param slope  斜度（0–100），&lt; 0 = 用 k
     */
    public static float[] deriveTrailFactors(float k, float smooth, float slope) {
        // 先由 k 定基础梯度，再叠 smooth（压平），最后叠 slope（额外倾斜）。
        //
        // 【顺序不能反】slope 的作用是「在已有梯度上放大同侧差」，
        // 若先叠 slope 再叠 smooth，smooth 会把 slope 的成果压平 ——
        // 两者互相抵消，用户拉斜度看不到效果。
        float[] base = deriveTrailFactors(k, smooth);
        return applySlopeOverlay(base, slope);
    }

    public static float[] deriveTrailFactors(float k, float smooth) {
        float[] base = deriveTrailFactors(k);
        float s = clamp(smooth, 0f, 1f) * 0.8f;
        if (s <= 0f) {
            return base;
        }
        float[] out = new float[base.length];
        for (int i = 0; i < base.length; i++) {
            out[i] = round2(base[i] + (1.0 - base[i]) * s);
        }
        return out;
    }

    private static float round2(double x) {
        return (float) (Math.round(x * 100) / 100.0);
    }

    // ==================== 落盘 ====================

    /**
     * 立刻把当前 {@code State} 写进 XML（平台负责真正落盘）。
     *
     * <p>不手写 XML —— 序列化格式由平台决定，手写必然与升级后的平台不一致。
     *
     * <p><b>为什么需要显式落盘</b>：平台通常在关闭工程 / IDE 退出时才刷盘。
     * 迁移需要「确认写成功后才能删旧键」，否则会出现「旧键删了、新 state 没写」的丢值窗口。
     * 这里用 {@code XmlSerializer} 做一次同一份序列化链路的往返（能证明格式正确），
     * 再请平台刷盘。
     *
     * @return 三态结果，见 {@link PersistResult}。
     *         <b>只有 {@link PersistResult#CONFIRMED} 才能删旧键</b> —— 这是
     *         「旧键只在新 state 确认落盘后才删」的机械保证。
     *
     *         <p><b>{@code CONFIRMED} 的确切含义（L-6，2026-10-30 补）</b>：
     *         它只表示 {@code saveSettings()} 返回了且<b>未抛异常</b>，
     *         <b>不代表磁盘已经被写入</b> —— 平台内部保存失败时不抛异常。
     *         所以它是「当前能拿到的最强证据」，不是「保证」。
     *         由此还有一个局限必须写明：若平台静默失败，旧键会被删、新 state 没落盘，
     *         迁移值两端都没有。更强的证据（删键前把磁盘文件再读回来往返一次）
     *         不在本批范围内。
     */
    public PersistResult persistQuietly() {
        try {
            // 自检：同一份 State 必须能被平台的 XmlSerializer 完整往返。
            //
            // 【为什么用 com.intellij.util.xmlb.XmlSerializer 而不是 configurationStore 那个】
            // 后者的 serialize() 带「跳过默认值」优化：当 State 恰好等于默认实例时它返回 null
            // （实测：干净安装 + 无旧键的迁移正是这种情况）。若把 null 当成失败，
            // 迁移就会永远"落盘失败"→ 版本号反复回退 → 旧键永远删不掉。
            // util.xmlb 版不带该优化，永远返回完整文档，才是合适的格式校验器。
            org.jdom.Element element = com.intellij.util.xmlb.XmlSerializer.serialize(state);
            if (element == null) {
                LOG.warn("neovide-cursor: XmlSerializer 返回 null，放弃落盘");
                return PersistResult.FAILED;
            }
            State probe = com.intellij.util.xmlb.XmlSerializer.deserialize(element, State.class);
            if (probe == null) {
                LOG.warn("neovide-cursor: XmlSerializer 往返失败，放弃落盘");
                return PersistResult.FAILED;
            }
        } catch (Throwable t) {
            LOG.warn("neovide-cursor: State 序列化自检失败，放弃落盘", t);
            return PersistResult.FAILED;
        }

        try {
            com.intellij.openapi.application.Application app = ApplicationManager.getApplication();
            if (app == null) {
                // 没有 Application（单元探针 / 早期启动）：无法确认写入，如实报 FAILED
                return PersistResult.FAILED;
            }
            if (app.isDispatchThread()) {
                // 在 EDT 上：同步刷盘。注意 saveSettings() 是 void —— 这里能确认的只有
                // 「没有抛异常」，不代表磁盘真的写进去了（见方法 javadoc 的 L-6 说明）。
                app.saveSettings();
                return PersistResult.CONFIRMED;
            }
            // ---------- 不在 EDT 上：DEFERRED（排队中，未确认）----------
            // 【这里曾经有个自相矛盾的 bug】原来它排队一次 saveSettings，然后在回调里
            // **无条件** deleteOldKeysIfPresent()，同时对外返回 false。于是：
            //   · migrateIfNeeded 收到 false → 把 stateVersion 回退成 0 并记日志
            //     「旧键保留」（NeovideCursorSettings:214）；
            //   · 但几毫秒后回调跑起来，把旧键**删了**。
            // 日志说保留、行为是删除；而且版本号永远停在 0，永不收敛 —— 下次启动又迁移一遍。
            //
            // 现在删键只挂在「确认写入」之后，并且 DEFERRED 不会让调用方回退版本号：
            // 内存里的 state 已经是新值，版本号理应前进；只是"删旧键"这个不可逆动作
            // 要等真正落盘确认。
            app.invokeLater(() -> {
                try {
                    app.saveSettings();
                    LOG.info("neovide-cursor: 延迟刷盘完成（CONFIRMED），现在可以删旧键");
                    deleteOldKeysIfPresent();
                } catch (Throwable t) {
                    LOG.warn("neovide-cursor: 延迟刷盘失败，旧键保留，下次启动重试迁移", t);
                }
            });
            return PersistResult.DEFERRED;
        } catch (Throwable t) {
            LOG.warn("neovide-cursor: 落盘失败", t);
            return PersistResult.FAILED;
        }
    }

    /**
     * {@link #persistQuietly()} 的三态结果。
     *
     * <p><b>为什么不能再用 boolean</b>：「排队中」与「真失败」对是否删旧键的处理
     * <b>正好相反</b> ——
     * <ul>
     *   <li>排队中：写盘大概率会成功，<b>不该</b>删旧键（还没确认），
     *       但<b>也不该</b>回退 stateVersion（内存值是对的，回退会导致永不收敛）；</li>
     *   <li>真失败：<b>必须</b>回退 stateVersion 并保留旧键，下次启动重试。</li>
     * </ul>
     * 一个 boolean 装不下这两种语义，这正是 R-03 那个 bug 的来源。
     */
    public enum PersistResult {
        /**
         * 已在本线程确认写入磁盘 —— 唯一允许删旧键的状态。
         *
         * <p><b>局限（L-6，2026-10-30）</b>：见 {@link #persistQuietly()} ——
         * 本状态只证明平台<b>没有抛异常</b>，不证明磁盘真的写入了。若平台静默失败，
         * 旧键会被删而新 state 未落盘（两端都丢）。更强的证据留给后续批次。
         */
        CONFIRMED,
        /** 已排队到 EDT 待刷盘，尚未确认 —— 不删旧键，但版本号可前进。 */
        DEFERRED,
        /** 确认失败 —— 保留旧键，调用方应回退 stateVersion 以便下次重试。 */
        FAILED
    }

    // ==================== 小工具 ====================

    private static float clamp(float v, float lo, float hi) {
        // NaN 会同时绕过两个比较，必须单独处理：否则 NaN 会进绘制路径
        if (Float.isNaN(v)) {
            return lo;
        }
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /**
     * 颜色串校验：不合法的颜色串一律退回 {@link NeovideConfig} 里的默认值。
     *
     * <p>为什么不能放过坏值：{@code NeovideColors.parse} 对非法串<b>静默返回黑色</b> ——
     * 用户的拖尾会毫无提示地变黑，比"用回默认色"难排查得多。
     *
     * <p><b>合法性判据只有一份（U-3，2026-10-31）</b>：直接复用
     * {@link SettingsField#isValidHexColor(String)}，接受 {@code #RRGGBB} <b>与</b>
     * {@code #RRGGBBAA}。原来这里自带一套「只收 7 位」的规则，与字段表那条
     * （收 7/9 位）分家 —— 后果是 9 位 {@code #RRGGBBAA} <b>应用后能生效、重启被打回默认色</b>，
     * 用户看到的是「颜色自己变回去了」，而两条校验各自都「没错」。
     *
     * <p><b>9 位的语义</b>（用户 2026-10-30 拍板）：按 {@code #RRGGBBAA} 解释，末两位是 alpha，
     * 由 {@code NeovideColors.parse} 与 {@code tailOpacity} 相乘 —— 那条解析本来就按
     * {@code RR GG BB AA} 读，所以这里只需放开入口，<b>不动绘制语义</b>。
     */
    private static String sanitizeColor(String value, String fallback) {
        if (!SettingsField.isValidHexColor(value)) {
            return fallback;
        }
        String v = value.trim();
        return "#" + v.substring(1).toUpperCase(java.util.Locale.ROOT);
    }

    /** 供面板 {@code reset()} 做深拷贝（面板持有预览副本，绝不能直接改 state）。 */
    public static State deepCopy(@NotNull State from) {
        State s = new State();
        s.copyFrom(from);
        return s;
    }

    // ==================== 状态类 ====================

    /**
     * 持久化形态：第一期 16 项 + 1 个迁移版本号。
     *
     * <p><b>0.9.5 起有 18 项可调</b>：第一期没有任何 UI 通路能改 {@code animationLength} /
     * {@code shortAnimationLength}，故未持久化；0.9.5 把这两个做成「动画时序」折叠组后，
     * 它们成为可调字段（契约 §7.1），必须持久化，否则重启就丢。
     * <b>除此之外不新增任何字段</b> —— 预设名<b>刻意不持久化</b>（契约 §5.2 的 P-1：
     * 预设是纯动作不是状态，记「上次选了哪个」就是第四个真相源）。
     *
     * <p><b>平台约束</b>：必须有公开无参构造器，字段必须 {@code public}
     * （{@code XmlSerializer} 默认按字段名序列化）。
     * <b>不得</b>出现 {@code float[] trailFactors} —— {@code float[]} 不在平台的
     * 序列化白名单里，而标量 {@code stretchRatioK} 彻底规避了它（{@link #deriveTrailFactors}）。
     *
     * <p><b>初值必须 = {@link NeovideConfig} 的现值（逐字一致）</b>：
     * 干净安装的用户走 {@link #noStateLoaded()}，此时 state 保持这些初值，
     * 于是"默认值"依然只有一处来源 —— 只是这里写的是副本。
     * 任何改动都必须与 {@code NeovideConfig} 同步，否则就是新的 bug 源。
     */
    public static final class State {

        /** 迁移闸门：0 = 待迁移，1 = 已迁移（见 {@link #migrateIfNeeded()}） */
        public int stateVersion = 0;

        /** 1. 总开关（与运行期 {@code CONFIG.enabled} 统一后唯一的那一个布尔） */
        public boolean enabled = true;

    /**
     * 光标诊断日志开关（默认关闭）。
     *
     * <p>开启后每 15 帧往 idea.log 打一条 {@code [caret] / [draw] / [block]} 记录，
     * 用于定位「多光标不跟手」「块选区行为异常」这类问题。
     *
     * <p><b>为什么做成设置项而不是 JVM 参数</b>：
     * {@code -Dneovide.cursor.diag=true} 需要用户改 idea64.exe.vmoptions 再重启，
     * 对普通用户门槛太高。放在设置面板里勾一下就行。
     *
     * <p>性能影响：每 15 帧一次字符串拼接 + 一行日志，可忽略。
     * 长期开着会撑大 idea.log，排查完建议关掉。
     */
    public boolean diagLogging = false;

    /**
     * 多光标时关闭辉光（全局开关，<b>不随预设变化</b>）。
     *
     * <p><b>为什么做成全局</b>：用户明确要求「全局生效的改预设不该动这个」。
     * 它属于性能/设备级设置，不是观感风格。
     *
     * <p><b>语义</b>：光标数 ≥ 2 时把辉光层数强制归零，只保留拖尾拉伸形状。
     * 单光标不受影响。
     */
    public boolean multiCursorNoGlow = false;

    /**
     * 前缘贴合（半边拖尾）—— 默认关，<b>设备级</b>，不随动画预设变化。
     *
     * <p><b>为什么是设备级</b>：它改变整体观感，用户明确要求做成可选开关，
     * 且不应被「切动画预设」顺带改掉（与 {@link #multiCursorNoGlow} 同一判据：
     * 设备/环境开关不进预设域）。
     *
     * <p><b>当前行为（@verified 2026-12-02）</b>：2026-11-01 三版实现实机验收均不可行后
     * 曾整体回退；<b>2026-11-08 已重新接线</b>，由 {@code CaretAnimator.syncGlobalSettings()}
     * 读本字段 → {@code SpringTrail.setLeadingSnap()} → {@code TrailCorner.jump()}：
     * <ul>
     *   <li><b>短跳</b>（同一视觉行打字 / 删除）：开 → 前缘两角（rank 最高的两个）固定
     *       {@code A_LIKE_LEADING_ANIMATION_LENGTH}（20ms），其余角保持原梯度；
     *       <b>没有</b>「两次输入间隔 &lt; 80ms」的时间门控。</li>
     *   <li><b>跨行且 {@code crossShapeExperiment=false}</b>：开 → 对齐度 &gt; 0.5 的前缘角
     *       固定 0ms（瞬时贴合），独立于 {@code trailSize}；其余角仍走原三档公式。</li>
     *   <li><b>A-like 实验分支（{@code crossShapeExperiment=true}）不读它</b>。</li>
     * </ul>
     * 守门探针：{@code VLeadingSnap} 的 L-21 / L-22 / L-23。
     * 历史决策：docs/archive/reports/LEADING-SNAP-ISSUES-2026-11-01.md。
     */
    public boolean leadingSnap = false;

    /**
     * 跨行形状实验（设备级）—— 默认关，不随动画预设变化。
     *
     * <p><b>作用范围</b>：只在「跨行 / 鼠标拖动」这类大跨度路径上，由
     * {@code TrailCorner} 的独立四档形状公式完全接管；单行短跳、斜度、拉伸、
     * 平滑、辉光、颜色、淡出、帧调度都不读它。
     *
     * <p><b>为什么是设备级</b>：它改变的是跨行路径的观感形状，不是某个动画预设的
     * 数值；用 {@code runtimeSwitch=true} 自动排除在预设快照与恢复跳过逻辑之外。
     */
    public boolean crossShapeExperiment = false;

    /**
     * 光标宽度（像素，<b>1–5</b>）。
     *
     * <p><b>用户需求（2026-10-24）</b>：「光标自由大小…宽度最大 5px
     * 应该是 idea 原光标宽度…记住是静止的时候也这么大」。
     *
     * <p><b>0 档已于 0.9.59 取消</b>（用户说看不出区别）：字段表区间是
     * {@code .range(1, 5)}，消费者 {@code CaretAnimator} 也把宽度夹在
     * {@code Math.max(1.0, Math.min(5.0, cursorWidthPx))}。所以「0 = 跟随 IDEA 原生宽度」
     * 是旧行为，不要按它写迁移或 UI 文案（@verified 2026-12-02）。
     *
     * <p><b>为什么不进预设</b>：它是设备级设置（和屏幕/字体相关），
     * 不是观感风格 —— 与输入平滑同理。
     */
    public int cursorWidthPx = 2;   // 0.9.59: 0 档取消（用户说看不出区别），改成 1-5

    /**
     * 光标高度占行高的比例（0.3–1.0）。<b>1.0 = 顶格（当前行为）</b>。
     *
     * <p><b>用户需求</b>：「最大长度不能超过我们目前的长度就是顶格」。
     */
    public float cursorHeightRatio = 1.0f;

    /**
     * RGB 纵向渐变（实验性，默认关）。
     *
     * <p>用户要求：「rgb没见开关」——原来只有启动参数，现在做成界面开关。
     */
    public boolean rgbGradient = false;

        /** 2. 拖尾渲染模式 */
        public NeovideConfig.TrailMode trailMode = NeovideConfig.TrailMode.SPRING;

        /** 3. 隐藏原生光标（覆盖层充当光标） */
        public boolean hideNativeCaret = true;

        /** 4. 常驻刷新（永远走活跃档调度，不停手降频） */
        public boolean alwaysHighFps = true;

        /**
         * 4b. 目标帧率（仅「常驻刷新」开启时生效）。
         *
         * <p><b>合法值 = {@link NeovideCursorSettings#normalizeTargetFps} 的白名单</b>：
         * {@code 125 / 144 / 240}，其它一律回落 {@code 125}。三个写入入口
         * （{@link SettingsField} 的 setter、{@code NeovideCursorSettings.loadState}、
         * 设置页下拉）都调用同一个函数 —— 白名单只有一份定义。
         *
         * <p><b>为什么 0.9.164 加了 240</b>：上一轮 C1.1 录制显示 144 档已基本吃满
         * 144 Hz 能给的帧（144 Hz 理想上限 5/5/8/8，实测 5/5/8/7）；240 Hz 显示器
         * 要更多中间帧，只能提高刷新档。
         *
         * <p><b>旧的「240 实测 91.7fps」为什么不再作为拒绝理由</b>：那是 0.9.76 时代
         * 在旧调度实现下测的（{@code docs/PERFORMANCE-FPS.md} §五）。0.9.141 起动画帧
         * 走精确等待（{@code RenderScheduler.awaitUntil}），前提已变，必须重测。
         * 240 档的实际表现以 {@code docs/sessions/2026-11-16-fps-240-tier/REPORT.md}
         * 的实机对照为准，本轮不在这里写未测的数字。
         *
         * <p><b>默认 125</b>：与改动前的行为完全一致（8ms），升级不掉观感。
         */
        public int targetFps = 125;

        /**
         * 5b. 斜度（0–100，-1 = 用 {@code stretchRatioK} 推导）。
         *
         * <p><b>为什么加它</b>（用户要求拆职责；原注释记的「2026-09-79」不是有效日期，
         * 具体来源日期未核）：{@code stretchRatioK}
         * 同时表达「四角梯度差（=斜度）」与「标称倍率」两件事，
         * 想更斜只能把它拉到 8，而它的标签是「拉伸强度」，容易误解。
         *
         * <p><b>语义（0.9.81 定稿）</b>：</p>
         * <ul>
         *   <li>{@code 0} → <b>纯矩形拉伸</b>（有拉伸、无倾斜）</li>
         *   <li>{@code 100} → <b>完全斜</b>（= {@code k} 推导的原值 = 上游原版）</li>
         * </ul>
         *
         * <p><b>默认 0 = 纯矩形拉伸（不斜）</b>。
         * 用户 2026-10-26 明确要求「只有纯平滑输入会单行倾斜，其他两个都是零只拉伸」，
         * 2026-10-27 进一步确认「明确说过不要单行斜拉伸」。</p>
         *
         * <p><b>为什么默认必须是 0，不能是 100</b>（0.9.90 的真实 bug）：
         * 三个内置预设里「基础」和「缎带」声明的 slope 早就是 0，
         * 但本字段的<b>初值</b>还停在 100 —— 而 {@code syncStateToConfig()}
         * 读的是本字段（State），不是预设。预设的值只有用户点它时
         * 才经 {@code applyAnimPresetFields()} 写进来。
         * 于是<b>全新安装</b>直接吃 100 → 会斜；点过一次预设的用户反而不斜。
         * 这个不一致由 {@code VDefaultFreeze} 的 F-5 漏比 slope 而长期未被发现。</p>
         *
         * <p>进预设域：改它会派生成副本，切预设会回到该预设的值。</p>
         *
         * <p><b>历史</b>：0.9.80 曾用 82（当时公式不同，82 恰好等于上游）；
         * 0.9.81 改成「从纯矩形插值到原值」后，100 才等于上游，故默认改为 100；
         * 0.9.91 按用户「不要斜」的要求改为 0。</p>
         */
        public int slopeTicks = 0;

        /** 5. 辉光淡出（停止后柔和熄灭） */
        public boolean overlayFadeOut = true;

        /** 6. 淡出前保持时长（毫秒） */
        public int cursorDisappearDelay = 50;

        /** 7. 淡出时长（秒） */
        public float cursorFadeOutDuration = 0.075f;

        /** 8. 拖尾颜色（HEX）。仍存 String 而不转 int：见契约 D-2 裁决 */
        public String tailColor = "#FFC0CB";

        /** 9. 拖尾不透明度（0~1） */
        public float tailOpacity = 1.0f;

        /** 10. 是否启用辉光 */
        public boolean useShadow = true;

        /** 11. 辉光颜色（HEX） */
        public String shadowColor = "#FFC0CB";

        /** 12. 辉光峰值不透明度（0~1） */
        public float glowOpacity = 0.55f;

        /** 13. 辉光层数（1~12） */
        public int glowLayers = 8;

        /** 14. 辉光外扩幅度（0.05~0.60） */
        public float shadowBlurFactor = 0.2f;

        /** 15. 拖尾密度（0~1） */
        public float trailSize = 1f;

        /**
         * 16. 拖尾拉伸强度（标称 1.0× ~ 8.0×）。
         *
         * <p>它是<b>派生源</b>：{@code trailFactors} 由 {@link #deriveTrailFactors(float)}
         * 算出来，不单独持久化。
         */
        public float stretchRatioK = 4.5f;

        /**
         * 17. 跨行动画时长（秒）。0.9.5 新增可调（契约 §7.1）。
         *
         * <p>范围 {@code [0.05, 0.35]}，滑块步长 0.01。
         * <b>初值必须 = {@code NeovideConfig.animationLength}（0.1f）的字面量</b> ——
         * 干净安装的用户走 {@code noStateLoaded()}，此时 state 保持这些初值。
         * 契约 §10.2 的 N-3 允许 {@code 0.1f} / {@code 0.11f} 只出现在这两处声明。
         *
         * <p><b>上限 0.35s 的量化依据</b>（契约 §7.2，驱动真实 DampedSpring、dt=8ms）：
         * 0.35 → 跨行拖尾持续 115 帧 / 920ms，已接近 1 秒心理阈值；
         * 0.50 → 164 帧 / 1312ms，切屏回来会看到「上一个位置还在拖」。
         * 下限 0.05s 曾是硬边界：当时 {@code MAX_DT = 0.05s}，animationLength = 0.05
         * 在最长一帧 dt 下会命中 {@code DampedSpring.update()} 首句
         * {@code animationLength <= dt} 而直接归零。2026-11-10 起
         * {@code MAX_DT = 1/30 ≈ 33.3ms}，0.05s 可跨约 1.5 帧推进，此下限不再是物理边界。
         */
        public float animationLength = 0.1f;

        /**
         * 18. 短动画时长（秒）。0.9.5 新增可调（契约 §7.1）。
         *
         * <p>范围 {@code [0.02, 0.25]}，滑块步长 0.01。初值 = {@code NeovideConfig.shortAnimationLength}。
         *
         * <p>它只在<b>短跳分支</b>（同一行、≤3 字符）生效：
         * 时长 = {@code shortAnimationLength × trailFactors[rank]}（{@code TrailCorner.jump() :221}）。
         */
        public float shortAnimationLength = 0.11f;

        /**
         * 19. 输入平滑（0.9.6 / M4 新增）。内部存 0–1，面板刻度 0–100。
         *
         * <p><b>它只压平「四角梯度」，不改任何总时长</b>：短跳每个角的有效时长 =
         * {@code shortAnimationLength × trailFactors[rank]}（{@code TrailCorner.jump():221}），
         * 而这里把 {@code trailFactors} 朝 1 靠：
         * <pre>
         *   f'[i] = f[i] + (1 - f[i]) × smooth × 0.8        // rank0 恒为 1 → 总时长不变
         * </pre>
         * 于是前缘（rank3，默认 0.22）被抬起来，单行打字不会「前缘一帧到位」。
         *
         * <p><b>默认 0 = 逐位不变</b>：parity / audit / 预设匹配都依赖「smooth=0 时数组与旧版完全一致」。
         */
        public float typingSmoothness = 0f;

        /**
         * 20. 当前动画预设的「基准」下标（0.9.6 / M5-fix 起持久化）。
         *
         * <p><b>只存「基准是谁」，不存「有没有改过」</b>：已修改是算出来的
         * （{@code CursorPresetApplier.matchAnimPreset} 拿当前值与 13 个预设字段逐项比对，
         * 与 {@code SettingsField.PRESET_FIELDS} 同源）。存布尔会撒谎 —— 值改回去它还是 true。
         * @verified 2026-12-02
         */
        public int animPresetBase = 0;

        /**
         * 21（0.9.9 / 自定义预设）：<b>用户自建的预设表</b>（持久化）。
         *
         * <p>格式：{@code 名称[U+0001]快照;名称[U+0001]快照;...}，其中「快照」是
         * {@link SettingsField#snapshot} 产出的 {@code key=value;key=value;...}。
         * 空串 = 用户还没有自建预设。
         *
         * <p><b>为什么是「全参数快照」而不是 0.9.8 的「6 字段覆盖」</b>：
         * 0.9.8 的模型是「覆盖某个内置预设的值」，于是内置预设会被用户改动<b>污染</b>，
         * 需要「（已修改）」后缀 + 「恢复为默认值」按钮来收场。
         * 0.9.9 改用 IntelliJ 配色方案 / GIMP 工具预设的模型：
         * <b>内置预设永久只读</b>，用户一旦改动任何参数就<b>自动派生</b>
         * 一个自定义预设，内置那份一位数都不动。
         * 于是「已修改」这个概念连同它的后缀一起消失。
         *
         * <p><b>名称允许出现任何字符</b>（含 {@code ;} {@code =} 与中文）：
         * 分隔符用 {@code U+0001}（ASCII 1，用户不可能从面板键入），
         * 名称本身不转义也不编码，所以「原版粉色 副本」这类名字原样保存。
         * 解析时缺分隔符的条目整条忽略（宁可丢一个坏条目，不能让整页打不开）。
         *
         * <p>解析与序列化是纯函数（{@link CustomPresets}），非法内容一律当「无此预设」，
         * <b>绝不抛异常</b>。
         */
        public String customAnimPresets = "";

        /**
         * 22（0.9.9）：当前选中的<b>自定义预设名</b>；空串 = 当前选中内置预设。
         */
        public String animCustomName = "";

        /**
         * 23（2026-10-29）：当前<b>颜色</b>预设的「基准」内置下标。
         *
         * <p>与 {@link #animPresetBase} 对称。颜色以前没有基准字段 ——
         * 面板靠 {@code colorBaseIdx} 这个局部变量猜，匹配不上任何预设时它<b>停在上一次的值</b>，
         * 于是「恢复为「冰蓝」默认值」会在一段自定义颜色上继续显示并生效（文案撒谎）。
         */
        public int colorPresetBase = 0;

        /**
         * 24（2026-10-29）：<b>自定义颜色预设表</b>。
         *
         * <p>与 {@link #customAnimPresets} <b>完全同构</b>（同一套 {@link CustomPresets}
         * 序列化与父链语义），只是快照里只有两个 HEX。
         * 空串 = 用户还没有自建颜色预设。
         */
        public String customColorPresets = "";

        /**
         * 25（2026-10-29）：当前选中的<b>自定义颜色预设名</b>；空串 = 在内置颜色预设上。
         */
        public String colorCustomName = "";

        public State() {
        }

        /** 逐字段拷贝（可空容忍：{@code from == null} 时保持不变）。 */
        public void copyFrom(State from) {
            if (from == null) {
                return;
            }
            stateVersion = from.stateVersion;
            enabled = from.enabled;
            trailMode = from.trailMode;
            hideNativeCaret = from.hideNativeCaret;
            alwaysHighFps = from.alwaysHighFps;
            targetFps = from.targetFps;
            slopeTicks = from.slopeTicks;
            overlayFadeOut = from.overlayFadeOut;
            cursorDisappearDelay = from.cursorDisappearDelay;
            cursorFadeOutDuration = from.cursorFadeOutDuration;
            tailColor = from.tailColor;
            tailOpacity = from.tailOpacity;
            useShadow = from.useShadow;
            shadowColor = from.shadowColor;
            glowOpacity = from.glowOpacity;
            glowLayers = from.glowLayers;
            shadowBlurFactor = from.shadowBlurFactor;
            trailSize = from.trailSize;
            stretchRatioK = from.stretchRatioK;
            animationLength = from.animationLength;
            shortAnimationLength = from.shortAnimationLength;
            typingSmoothness = from.typingSmoothness;
            animPresetBase = from.animPresetBase;
            customAnimPresets = from.customAnimPresets;
            animCustomName = from.animCustomName;
            // 2026-10-29：颜色预设三件套（与动画同一套拷贝纪律，漏一个就是「重启即失效」）
            colorPresetBase = from.colorPresetBase;
            customColorPresets = from.customColorPresets;
            colorCustomName = from.colorCustomName;
        // 【0.9.51 修复：copyFrom 漏了 diagLogging】
        //
        // 「勾选诊断日志 → 应用 → 消失」的第二层原因。
        // copyFrom 是 State 深拷贝，pending = deepCopy(state) 走这里。
        // 漏了它 → 面板打开时 pending.diagLogging 恒为 false → 复选框永远不勾。
        // （第一层原因是它不在 SettingsField.FIELDS 里，apply 时不拷贝。）
        diagLogging = from.diagLogging;
        multiCursorNoGlow = from.multiCursorNoGlow;
        // 【2026-10-31】前缘贴合（设备级）。漏这一行 = 面板打开时复选框永远不勾。
        leadingSnap = from.leadingSnap;
        // 【2026-11-05】跨行形状实验（设备级）。同一条拷贝纪律。
        crossShapeExperiment = from.crossShapeExperiment;
        cursorWidthPx = from.cursorWidthPx;
        cursorHeightRatio = from.cursorHeightRatio;
        rgbGradient = from.rgbGradient;
        }

        /** 调试/探针用：一行显示主要字段 + 版本号（不是逐字段穷举，加字段时按需补）。 */
        @Override
        public String toString() {
            return "State{stateVersion=" + stateVersion
                    + ", enabled=" + enabled
                    + ", trailMode=" + trailMode
                    + ", hideNativeCaret=" + hideNativeCaret
                    + ", alwaysHighFps=" + alwaysHighFps
                    + ", overlayFadeOut=" + overlayFadeOut
                    + ", cursorDisappearDelay=" + cursorDisappearDelay
                    + ", cursorFadeOutDuration=" + cursorFadeOutDuration
                    + ", tailColor=" + tailColor
                    + ", tailOpacity=" + tailOpacity
                    + ", useShadow=" + useShadow
                    + ", shadowColor=" + shadowColor
                    + ", glowOpacity=" + glowOpacity
                    + ", glowLayers=" + glowLayers
                    + ", shadowBlurFactor=" + shadowBlurFactor
                    + ", trailSize=" + trailSize
                    + ", stretchRatioK=" + stretchRatioK
                    + ", animationLength=" + animationLength
                    + ", shortAnimationLength=" + shortAnimationLength
                    + ", typingSmoothness=" + typingSmoothness
                    + ", animPresetBase=" + animPresetBase
                    + ", customAnimPresets=" + customAnimPresets
                    + ", animCustomName=" + animCustomName
                    + "}";
        }
    }
}
