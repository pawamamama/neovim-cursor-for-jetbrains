package com.github.yyyolo7a79.neovidecursor.ui;

import com.github.yyyolo7a79.neovidecursor.settings.CursorPresets;
import com.github.yyyolo7a79.neovidecursor.settings.CustomPresets;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.intellij.openapi.diagnostic.Logger;

/**
 * 预设的<b>唯一写入路径</b>（契约 §8.6）。
 *
 * <p><b>为什么单独一个类</b>：{@link CursorPresets} 是纯常量表，契约 §5.8 要求它
 * 既<b>不</b>{@code new NeovideConfig()}、也<b>不</b>出现 {@code NeovideCaretManager} ——
 * 否则预设表就变成第四个真相源。写入职责因此放在这里。
 *
 * <p><b>为什么预设是「全量替换」而面板是「脏字段合并」</b>（契约 §8.6）：
 * 预设是<b>用户明确要求的整套替换</b>（用户知道它会改一整套预设字段，当前 13 项）；
 * 面板 apply 是<b>用户可能只改了 1 个字段</b>。两者语义不同，不能合并成一个方法。
 *
 * <p><b>正交性是硬判据</b>（方案 §4 与契约 §5.3）：
 * {@link #applyAnimPreset} 只碰 {@code SettingsField.PRESET_FIELDS} 的 13 项，
 * <b>绝不</b>碰 {@code tailColor} / {@code shadowColor}；
 * {@link #applyColorPreset} 只碰 2 个 HEX，<b>绝不</b>碰任何动画字段
 * （含 {@code stretchRatioK}）。
 */
public final class CursorPresetApplier {

    private static final Logger LOG = Logger.getInstance(CursorPresetApplier.class);

    private CursorPresetApplier() {
    }

    /**
     * Tools 菜单专用：对<b>内置预设</b>做全量替换（与面板的「脏字段合并」语义不同，不可合并）。
     *
     * <p><b>不碰</b>：{@code tailColor} / {@code shadowColor}（颜色正交）、
     * {@code trailMode}（独立开关）。
     * 【0.9.46 起 {@code stretchRatioK} 已在预设域】它由
     * {@code AnimPreset.stretchTicks} 写入，不再是「一律沿用 4.5×」；
     * {@code trailFactors} 仍不直接写 —— 它由 {@code stretchRatioK /
     * typingSmoothness / slopeTicks} 派生。
     *
     * <p><b>0.9.9 起不再读覆盖表</b>：内置预设<b>永久只读</b>，用户改动一律落在
     * 自定义预设上（见 {@code CustomPresets}）。本方法写
     * {@code applyAnimPresetFields} 的全部 13 个预设字段（当前口径），
     * 不存在「冲掉用户改动」的可能 —— 0.9.8 的 F7 那条数据销毁路径随模型一起消失。
     *
     * <p>同时把 {@code animCustomName} 清空：从 Tools 选内置预设 = 明确「我要回到这个内置预设」。
     *
     * @return 实际被应用的预设；{@code null} 输入时不做任何事并返回 {@code null}
     */
    public static CursorPresets.AnimPreset applyAnimPreset(CursorPresets.AnimPreset p) {
        if (p == null) {
            return null;
        }
        NeovideCursorSettings svc = NeovideCursorSettings.getInstance();
        if (svc == null) {
            return null;
        }
        NeovideCursorSettings.State s = svc.getState();

        // 写【全部】预设字段（含辉光/淡出开关）。
        //
        // 【为什么不能只写 8 个预设字段（团队审查 F-05 / 用户报的 B3）】
        // 用户在某预设下关掉辉光 → useShadow=false 被持久化；之后从 Tools 切到
        // 任何别的预设，辉光【都不会回来】（用户原话：「切换预设不能让辉光回来」
        // 「缎带没有扩散了，就是持久化了」）。
        //
        // 而「纯平滑输入」这个预设必须能表达「关辉光」—— 6 字段模型写不出来，
        // 所以这不是补丁，是预设字段域本身就该包含这两个开关。
        com.github.yyyolo7a79.neovidecursor.ui.settings.NeovideCursorConfigurable
                .applyAnimPresetFields(s, p);

        int idx = indexOf(p);
        if (idx >= 0) {
            s.animPresetBase = idx;
        }
        // 内置预设只读：清掉「当前在用自定义预设」的指针
        s.animCustomName = "";

        svc.persistQuietly();
        NeovideCaretManager.applyConfig();
        LOG.info("neovide-cursor: 已应用内置动画预设 " + p.name());
        return p;
    }

    /**
     * Tools 菜单专用：应用一个<b>自定义预设</b>（全参数快照）。
     *
     * <p><b>与 {@link #applyAnimPreset} 的区别</b>：内置预设只定义固定几个字段；
     * 自定义预设是<b>全部预设域字段的快照</b>（当前 {@code SettingsField.PRESET_FIELDS}
     * 13 项），所以整份还原。
     *
     * <p><b>为什么 Tools 必须有这个入口</b>：用户既然能在面板里存自定义预设，
     * 就应该能在 Tools 里一键切换 —— 否则「快捷切换」对自建预设是残废的
     * （用户多次反馈："保存了自定义设置但是 tools 依旧没有"）。
     *
     * @param name 预设名；不存在时什么都不做并返回 {@code false}
     * @return true = 真的应用了
     */
    public static boolean applyCustomAnimPreset(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        NeovideCursorSettings svc = NeovideCursorSettings.getInstance();
        if (svc == null) {
            return false;
        }
        NeovideCursorSettings.State s = svc.getState();
        String snap = CustomPresets.get(s.customAnimPresets, name);
        if (snap == null) {
            return false;                       // 名字不存在（可能在别处被删了）
        }
        // 【第三轮审查 ②，high：恢复预设不能把插件关掉】
        // 原实现直接 SettingsField.restore(s, snap) 整份快照还原（当时 19 个字段），其中包含
        // enabled / hideNativeCaret / trailMode / alwaysHighFps ——
        // 实测：快照里 enabled=false 时点该预设会把插件整体关掉；
        // 反向会把已经关掉的插件打开；hideNativeCaret 还会触发配色方案的不可逆写入。
        //
        // 内置预设路径（applyAnimPreset）从不碰这些字段，所以自定义路径也必须一致。
        // 这四个是「运行环境开关」，不是「观感参数」—— 不该被预设快照带走。
        // 【runtimeSwitch 重构】跳过清单已搬进字段自身（f.runtimeSwitch），
        // 调用方不再传数组 —— 判定标准见 SettingsField.runtimeSwitch 的 javadoc。
        //
        // 【U-1，2026-10-31 校验下沉】这里以前只拿到一个 applied 数字，而且**不 clamp**：
        // 菜单选中一条 glowLayers=99 的预设 → 99 直接进 State 并落盘 → 重启被 loadState
        // 夹回 12 →「值自己变了」。现在量程校验在 SettingsField.decode 里，与面板入口
        // 走同一个实现；这里只消费它返回的报告（夹回了几项 / 拒绝了几项）。
        SettingsField.RestoreReport report = SettingsField.restoreSkippingReported(s, snap);
        int applied = report.applied;
        // 【H-2，2026-10-30】返回值以前被直接丢弃，于是「整条快照全坏」与「全部应用成功」
        // 在调用方看起来完全一样：都写名字、都落盘、都打「已应用」、都返回 true。
        // 用户看到的是「下拉说切成功了、日志说成功了，实际一个参数都没变」。
        int total = SettingsField.PRESET_FIELDS.size();
        if (applied == 0) {
            LOG.warn("neovide-cursor: 自定义预设 " + name
                    + " 里没有任何可应用的字段（快照可能已损坏），"
                    + "本次不应用、不写名字、不落盘");
            return false;
        }
        if (applied < total) {
            // 【措辞必须同时覆盖两种原因】`applied` 只数「写成功了几项」，分不清
            // 「这个键不在快照里」（旧版本存的预设，新增字段自然缺键 —— 那是
            // snapshot/restore 文档化的兼容行为）与「这个键在、但值非法」。
            // 只写「值非法」会把正常的向后兼容报成故障，维护者会去查不存在的问题。
            LOG.warn("neovide-cursor: 自定义预设 " + name + " 只应用了 "
                    + applied + "/" + total + " 项（缺失的键与非法值都保持当前值）");
        }
        if (!report.clamped.isEmpty()) {
            // 夹回是「用户存的值被改了」，必须留痕 —— 否则就是这条缺陷的原始症状
            // （重启后值自己变了，而日志里一个字都没有）。
            LOG.warn("neovide-cursor: 自定义预设 " + name + " 里有 " + report.clamped.size()
                    + " 个参数越界，已按合法区间夹回：" + String.join("、", report.clamped));
        }
        if (!report.rejected.isEmpty()) {
            LOG.warn("neovide-cursor: 自定义预设 " + name + " 里有 " + report.rejected.size()
                    + " 个参数类型非法，已保持当前值：" + String.join("、", report.rejected));
        }
        s.animCustomName = name;
        svc.persistQuietly();
        NeovideCaretManager.applyConfig();
        LOG.info("neovide-cursor: 已应用自定义预设 " + name
                + "（" + applied + "/" + total + " 项）");
        return true;
    }

    /** 预设对象在 {@link CursorPresets#ANIM_PRESETS} 里的下标；找不到返回 -1。 */
    static int indexOf(CursorPresets.AnimPreset p) {
        for (int i = 0; i < CursorPresets.ANIM_PRESETS.length; i++) {
            if (CursorPresets.ANIM_PRESETS[i] == p) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Tools 菜单专用：全量替换 2 个颜色字段。
     *
     * <p><b>不碰</b>任何动画预设字段（当前 13 项，含 {@code stretchRatioK}）与 {@code trailMode}。
     *
     * @return 实际被应用的颜色预设；{@code null} 输入时不做任何事并返回 {@code null}
     */
    public static CursorPresets.ColorPreset applyColorPreset(CursorPresets.ColorPreset p) {
        if (p == null) {
            return null;
        }
        NeovideCursorSettings svc = NeovideCursorSettings.getInstance();
        if (svc == null) {
            return null;
        }
        NeovideCursorSettings.State s = svc.getState();
        s.tailColor = p.tailColor();
        s.shadowColor = p.shadowColor();
        // 【2026-10-29 审查 H2】与 applyAnimPreset 对称：记基准 + 清自定义名。
        //
        // 不清 colorCustomName 的后果是一条完整的数据丢失链：
        //   ① 用户站在自定义颜色预设「我的蓝」上，从 Tools 选「冰蓝」；
        //   ② 两个 HEX 变成冰蓝的，但 colorCustomName 仍是「我的蓝」；
        //   ③ 面板按「自定义优先」显示「我的蓝」—— 显示层撒谎；
        //   ④ 用户接着在取色器里拖一下，onColorPanelChanged 看到名字非空，
        //      就把冰蓝的颜色写进「我的蓝」的快照 → 用户手调的颜色被永久覆盖。
        for (int i = 0; i < CursorPresets.COLOR_PRESETS.length; i++) {
            if (CursorPresets.COLOR_PRESETS[i] == p) {
                s.colorPresetBase = i;
                break;
            }
        }
        s.colorCustomName = "";
        // 【0.9.88 删除：不再写 rgbGradient】
        //
        // 这里原来有一行 `s.rgbGradient = p.rgbWash();`（0.9.79 加的）。
        // 当时 rgbGradient 表示「走不走色相循环」，所以选颜色预设时同步它是对的。
        //
        // 但 0.9.85 起 rgbGradient 改成「用户的光标渐变开关」，语义变了：
        //   用户手动开渐变 → 点「冰蓝」→ 这行把 rgbGradient 改成 false
        //   → **双拼被静默关掉**。用户视角是「明明开了渐变，点个颜色就没了」。
        //
        // 现在彩虹的判定完全靠**读路径反推**：
        //   CaretAnimator.resolveRgbWash() → matchColorPreset(s) → p.rgbWash()
        // 彩虹有独有 HEX（#4FC3F7 / #FFFFFF；0.9.105 把辉光色从 #B388FF 改成中性白），
        // 唯一性由 tailColor 保证，不需要写 rgbGradient。
        svc.persistQuietly();
        NeovideCaretManager.applyConfig();
        LOG.info("neovide-cursor: 已应用颜色预设 " + p.name()
                + " rgbWash=" + p.rgbWash());
        return p;
    }

    /**
     * Tools 菜单专用：应用一个<b>自定义颜色预设</b>（2026-10-29）。
     *
     * <p>与 {@code applyCustomAnimPreset} 同构：只写两个 HEX 与「当前选中的自定义名」，
     * 快照坏了就返回 false（绝不写半套颜色）。
     */
    public static boolean applyCustomColorPreset(String name) {
        NeovideCursorSettings svc = NeovideCursorSettings.getInstance();
        if (svc == null || name == null || name.isEmpty()) {
            return false;
        }
        NeovideCursorSettings.State s = svc.getState();
        // 【U-2，2026-10-31 校验下沉】原来这里只判 `hex == null`，**不校验 HEX**：
        // 菜单选中一条 tailColor=not-a-color 的预设 → 原样写进 State →
        // 绘制层 NeovideColors.parse 解析失败 → **光标变黑**，零提示。
        // 面板那条入口早就调 isValidHexColor 了 —— 同一份坏快照两条入口两种结果。
        // 现在两边都走 SettingsField.restoreColorSnapshot（唯一判据）。
        // 【L-1，2026-10-31 审查】「名字不存在」与「快照损坏」必须分开报：
        // 前者是「这条预设可能在别处被删了」，后者是「你的数据坏了」。
        // 合并成一句「内容已损坏」会让用户去重建一份其实完好、只是被删掉的数据 ——
        // 动画那条入口（applyCustomAnimPreset）早就有独立分支，两条要一致。
        String snap = CustomPresets.get(s.customColorPresets, name);
        if (snap == null) {
            LOG.warn("neovide-cursor: 自定义颜色预设 " + name
                    + " 不存在（可能在别处被删了），本次不应用");
            return false;
        }
        switch (SettingsField.restoreColorSnapshot(s, snap)) {
            case OK:
                break;
            case MISSING_FIELDS:
                LOG.warn("neovide-cursor: 自定义颜色预设 " + name
                        + " 的内容已损坏（缺少颜色字段），本次不应用、不写名字、不落盘");
                return false;
            case BAD_FORMAT:
            default:
                LOG.warn("neovide-cursor: 自定义颜色预设 " + name
                        + " 的颜色格式非法（不是 #RRGGBB / #RRGGBBAA），"
                        + "本次不应用、不写名字、不落盘");
                return false;
        }
        s.colorCustomName = name;
        svc.persistQuietly();
        NeovideCaretManager.applyConfig();
        LOG.info("neovide-cursor: 已应用自定义颜色预设 " + name);
        return true;
    }

    // ==================== 匹配判据（界面「当前是哪个预设」用）====================

    /**
     * 逐字段比对找出「当前值属于哪个动画预设」，匹配失败返回 {@code null}（= 界面显示「自定义」）。
     *
     * <p><b>不看历史</b>（契约 §5.3）：任何「记住上次选了哪个」的做法都是第四个真相源。
     * 这也让 Tools 的 {@code ToggleAction} 天然单选 —— 最多只有一个预设能匹配上。
     *
     * <p><b>必须用 {@link CursorPresets#EPS} 而不是 {@code ==}</b>：见该常量的 javadoc。
     */
    public static CursorPresets.AnimPreset matchAnimPreset(NeovideCursorSettings.State s) {
        if (s == null) {
            return null;
        }
        for (CursorPresets.AnimPreset p : CursorPresets.ANIM_PRESETS) {
            // 【第二轮审查 F3，high：判据必须与写入字段域一致】
            // F3 当时 applyAnimPreset 写 8 个字段（6 动画 + useShadow + overlayFadeOut），
            // 但 match 只比 6 个 → 三个已实测的撒谎（当前写入 / 比较都是 13 项）：
            //   ① Tools 勾选态：用户关了辉光，preset 仍被 match 上 → 菜单显示「已选中」，
            //      但实际观感已经不是它了；
            //   ② 点已勾选项的「取消」语义被吃掉（isSelected 为 true 时平台回调 false，
            //      我们忽略它，用户以为取消成功）；
            //   ③ 点「缎带」时如果当时辉光是关的，会静默把辉光打开而下拉没变化。
            // （③ 现在是期望行为 —— 预设就该带辉光，但判据必须能反映它。）
            if (Math.abs(s.animationLength - p.animationLength()) < CursorPresets.EPS
                    && Math.abs(s.shortAnimationLength - p.shortAnimationLength()) < CursorPresets.EPS
                    && Math.abs(s.trailSize - p.trailSize()) < CursorPresets.EPS
                    && s.glowLayers == p.glowLayers()
                    && Math.abs(s.shadowBlurFactor - p.shadowBlurFactor()) < CursorPresets.EPS
                    && Math.abs(s.glowOpacity - p.glowOpacity()) < CursorPresets.EPS
                    && s.useShadow == p.useShadow()
                    && s.overlayFadeOut == p.overlayFadeOut()
                    // 【0.9.47：输入平滑不再参与预设匹配】
                    // 它已改为全局设置（不随预设变），若还比对它，
                    // 用户把平滑拖到 40 后所有预设都会「匹配不上」→ 下拉显示空白。
                    //
                    // 【0.9.46 补充：拉伸强度必须参与匹配】
                    // 上一轮把 stretchRatioK 加进了预设，却漏了这个判据 ——
                    // 会导致「k 不同但其他相同」的两个预设被判为同一个。
                    && Math.abs(s.stretchRatioK - p.stretchRatioK())
                            < CursorPresets.EPS
                    // 【2026-10-28 补齐：这 4 项 applyAnimPresetFields 会写，match 原来不比】
                    //
                    // 不一致的实测后果（用户在面板上能感知）：
                    //   改「拉伸强度」→ 派生副本；改「斜度 / 拖尾不透明度 / 淡出两项」→ 不派生。
                    // 同一类操作两种结果，而且后四种改动会「无处可存」——
                    // 下拉里没有对应项、matchAnimPreset 返回 null，看起来像没改。
                    && s.slopeTicks == p.slopeTicksValue()
                    && Math.abs(s.tailOpacity - p.tailOpacity()) < CursorPresets.EPS
                    && s.cursorDisappearDelay == p.cursorDisappearDelay()
                    && Math.abs(s.cursorFadeOutDuration - p.cursorFadeOutDuration())
                            < CursorPresets.EPS) {
                return p;
            }
        }
        return null;
    }

    /**
     * 逐字段比对找出「当前值属于哪个颜色预设」，匹配失败返回 {@code null}。
     *
     * <p>HEX 用 {@code equalsIgnoreCase}：{@code sanitizeColor} 统一成大写，
     * 但用户手改 XML 可能留小写。
     */
    public static CursorPresets.ColorPreset matchColorPreset(NeovideCursorSettings.State s) {
        if (s == null || s.tailColor == null || s.shadowColor == null) {
            return null;
        }
        // ==================== 0.9.88 修复：判据失效 ====================
        //
        // 【原判据】
        //     p.rgbWash() == s.rgbGradient
        //
        // 「彩虹」与「原版粉色」两个 HEX 完全相同（都是 #FFC0CB），
        // 0.9.79 加这个判据是为了区分它们 —— 当时 rgbGradient 就表示「走不走色相循环」。
        //
        // 【为什么失效】0.9.85 起 rgbGradient 改了语义：
        //   旧：「走色相循环」
        //   新：「光标渐变（双拼）开关」
        // 于是它不再等于 rgbWash，判据变成掷硬币。实测两条都错：
        //   粉色 + 光标渐变开 → 误匹配成「彩虹」
        //   彩虹 + 光标渐变关 → 误匹配成「原版粉色」
        // 守门探针 VColorMatchBug 复现了这两条。
        //
        // 【新判据：纯 HEX 比对】
        //
        // 0.9.88 给彩虹换成了独有的 HEX（当前是 #4FC3F7 / #FFFFFF；
        // 辉光色在 0.9.105 由 #B388FF 改为中性白），
        // 与任何纯色预设都不再重叠 —— 所以不需要额外维度，比 HEX 就够。
        //
        // 为什么不比 rgbWash / rgbGradient：那个字段的语义已被
        // 「光标渐变开关」占用，拿它做判据就是纪律四-D 说的
        // 「一个字段承担两个职责」。判据必须建立在**不会被复用**的信息上。
        for (CursorPresets.ColorPreset p : CursorPresets.COLOR_PRESETS) {
            if (p.tailColor().equalsIgnoreCase(s.tailColor)
                    && p.shadowColor().equalsIgnoreCase(s.shadowColor)) {
                return p;
            }
        }
        return null;
    }
}
