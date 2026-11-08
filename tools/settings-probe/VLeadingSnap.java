import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.CursorPresets;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.github.yyyolo7a79.neovidecursor.ui.settings.AnimationPreview;
import com.github.yyyolo7a79.neovidecursor.ui.settings.NeovideCursorConfigurable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * V-LEADING-SNAP：前缘贴合（半边拖尾）开关。
 *
 * <p><b>契约变更（2026-11-08），非缺陷</b>：
 * 2026-11-01 曾因三版模型实机不可行而回退（见
 * {@code docs/archive/reports/LEADING-SNAP-ISSUES-2026-11-01.md} 与
 * {@code docs/archive/decisions/LEADING-SNAP-DECISION-2026-11-01.md}）。
 * 2026-11-08 重新接线为两条路径：
 * <ul>
 *   <li><b>短跳</b>（单行输入 / 删除）：开 → 前缘两角 20ms 锁定（原 C2，
 *       已去掉「间隔 &lt; 80ms」时间门控）；关 → 原梯度逐位不变；</li>
 *   <li><b>跨行</b>（{@code crossShapeExperiment=false}）：开 → 前缘角 0ms；
 *       关 → 原三档公式；</li>
 *   <li><b>A-like 实验路径</b>：两种取值逐位相同。</li>
 * </ul>
 *
 * <p>本探针守的契约：
 * <ol>
 *   <li><b>开关存在</b>：{@code SettingsField} 里有 {@code leadingSnap}，
 *       且 {@code runtimeSwitch == true}（L-4a/L-4d）；</li>
 *   <li><b>默认值 false</b>：全新安装与老配置升级都是关（L-7）；</li>
 *   <li><b>能持久化</b>：写 true → loadState → 还是 true（L-5/L-6）；</li>
 *   <li><b>接线后的行为</b>（L-21..L-27）：
 *       短跳开=true 时前缘两角 20ms、关=false 时原梯度；
 *       跨行开=true 时前缘两角 0ms、关=false 时原公式；
 *       A-like 路径两种取值逐位相同；trailSize 置灰联动；</li>
 *   <li><b>不进预设域</b>：{@code PRESET_FIELDS} 不含它、{@code AnimPreset}
 *       不含它、切预设不改它（L-8/L-9/L-20）。</li>
 * </ol>
 *
 * <p><b>L-22 的判据随之更新</b>：短跳分支现在<b>应当</b>读 leadingSnap（合法消费点），
 * A-like 分支仍然不得读它；同时四个下发点必须齐全。
 */
public final class VLeadingSnap {

    /** 单行右移一个字符的像素量（与原基准场景一致）。 */
    private static final double DX = 12.0;
    private static final double X0 = 100, Y0 = 100;

    private static int pass = 0, fail = 0;

    public static void main(String[] a) throws Exception {
        System.out.println("=== V-LEADING-SNAP：前缘贴合（半边拖尾）—— 2026-11-08 接线 ===");
        V0Env.install();

        // ---------- A. 开关存在（契约 1） ----------
        SettingsField f = null;
        for (SettingsField x : SettingsField.FIELDS) {
            if ("leadingSnap".equals(x.key)) {
                f = x;
                break;
            }
        }
        check("L-4a SettingsField.FIELDS 已注册 leadingSnap", f != null,
                f == null ? "缺失 → apply 会丢" : "已注册");
        if (f != null) {
            check("L-4b 设备级：不进 CONFIG（syncsToConfig=false）", !f.syncsToConfig,
                    "syncsToConfig=" + f.syncsToConfig);
            check("L-4c 设备级：不进预设快照（inPreset=false）", !f.inPreset,
                    "inPreset=" + f.inPreset);
            check("L-4d 设备级：runtimeSwitch=true", f.runtimeSwitch,
                    "runtimeSwitch=" + f.runtimeSwitch);
        }

        // ---------- B. 默认值 false（契约 2） ----------
        check("L-7 默认值为 false（全新安装 / 老配置升级都是关）",
                !new NeovideCursorSettings.State().leadingSnap,
                "default=" + new NeovideCursorSettings.State().leadingSnap);

        // ---------- C. 能持久化（契约 3） ----------
        NeovideCursorSettings.State from = new NeovideCursorSettings.State();
        from.leadingSnap = true;
        NeovideCursorSettings.State to = new NeovideCursorSettings.State();
        to.copyFrom(from);
        check("L-5 copyFrom 会带上 leadingSnap（六层③）", to.leadingSnap,
                "copy 后 = " + to.leadingSnap);

        NeovideCursorSettings svc = new NeovideCursorSettings();
        NeovideCursorSettings.State persisted = new NeovideCursorSettings.State();
        persisted.leadingSnap = true;
        svc.loadState(persisted);
        check("L-6 写 true → loadState → 还是 true（六层④，重启不丢）",
                svc.getState().leadingSnap,
                "读回 = " + svc.getState().leadingSnap);

        // ---------- D. 不进预设域（契约 5） ----------
        NeovideCursorSettings.State s = new NeovideCursorSettings.State();
        s.leadingSnap = true;
        boolean changed = false;
        for (int i = 0; i < CursorPresets.ANIM_PRESETS.length; i++) {
            NeovideCursorConfigurable.applyAnimPresetFields(s, CursorPresets.ANIM_PRESETS[i]);
            if (!s.leadingSnap) {
                changed = true;
                System.out.println("    切到预设 " + i + " 后 leadingSnap 变成 false");
                break;
            }
        }
        check("L-8 切任何动画预设都不改 leadingSnap", !changed,
                changed ? "被预设覆盖了"
                        : "全部 " + CursorPresets.ANIM_PRESETS.length + " 个预设都不动它");

        boolean inPreset = false;
        try {
            CursorPresets.AnimPreset.class.getMethod("leadingSnap");
            inPreset = true;
        } catch (NoSuchMethodException expected) {
            // 期望走这里
        }
        check("L-9 AnimPreset 不含该字段（确认不进预设域）", !inPreset,
                inPreset ? "被误加进预设了" : "不在预设里");

        boolean inPresetFields = false;
        for (SettingsField x : SettingsField.PRESET_FIELDS) {
            if ("leadingSnap".equals(x.key)) {
                inPresetFields = true;
                break;
            }
        }
        check("L-20 PRESET_FIELDS 不含 leadingSnap（不进自定义预设快照）", !inPresetFields,
                inPresetFields ? "被误加进 PRESET_FIELDS 了" : "不在 PRESET_FIELDS 里");

        // ---------- E. 接线后的行为契约（2026-11-08 变更） ----------
        // L-21（契约变更）：短跳分支现在受开关控制。
        //   开 → 前缘两角 20ms，后缘与关逐位相同；
        //   关 → 四角不含 20ms（原梯度）。
        double[] offDur = uiPathDurations(false);
        double[] onDur = uiPathDurations(true);
        int shortLocked = 0;
        boolean shortTrailingSame = true;
        boolean offHasNoLock = true;
        if (offDur != null && onDur != null) {
            for (int i = 0; i < onDur.length; i++) {
                if (Math.abs(onDur[i] - 0.02) < 1e-9) {
                    shortLocked++;
                } else if (Math.abs(onDur[i] - offDur[i]) > 1e-6) {
                    shortTrailingSame = false;
                }
            }
            for (double d : offDur) {
                if (Math.abs(d - 0.02) < 1e-9) {
                    offHasNoLock = false;
                }
            }
        }
        check("L-21 短跳：开→前缘两角 20ms、后缘与关逐位相同；关→无 20ms（原梯度）",
                offDur != null && onDur != null
                        && shortLocked == 2 && shortTrailingSame && offHasNoLock,
                "false=" + java.util.Arrays.toString(offDur)
                        + " true=" + java.util.Arrays.toString(onDur)
                        + " locked=" + shortLocked);

        // ---- L-23/L-24：跨行（非短跳、非 A-like）----
        // trailSize=0.5，原公式：rank0=100ms、rank1=75ms、rank2/3=50ms。
        double[] crossOff = crossDurations(false, false);
        double[] crossOn = crossDurations(true, false);
        int zeroCount = 0;
        boolean trailingSame = true;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(crossOn[i]) < 1e-9) {
                zeroCount++;
            } else if (Math.abs(crossOn[i] - crossOff[i]) > 1e-6) {
                trailingSame = false;
            }
        }
        check("L-23 跨行开=true：前缘两角 0ms、后缘与原公式逐位相同",
                zeroCount == 2 && trailingSame,
                "on=" + java.util.Arrays.toString(crossOn)
                        + " off=" + java.util.Arrays.toString(crossOff));
        check("L-24 跨行关=false：与原三档公式逐位相同（rank0=100 / rank1=75 / rank2,3=50ms）",
                near(crossOff[0], 0.100) && near(crossOff[1], 0.075)
                        && near(crossOff[2], 0.050) && near(crossOff[3], 0.050),
                java.util.Arrays.toString(crossOff));

        // ---- L-25：A-like 路径不受影响 ----
        double[] aOff = crossDurations(false, true);
        double[] aOn = crossDurations(true, true);
        check("L-25 A-like 路径：开关 true / false 四角时长逐位相同（A-like 不读 leadingSnap）",
                eqArray(aOff, aOn),
                "off=" + java.util.Arrays.toString(aOff)
                        + " on=" + java.util.Arrays.toString(aOn));

        // ---- L-26：trailSize 置灰联动（GraphProperty 是 addSlider enabledIf 的输入）----
        boolean greyed = trailSizeGreyedWhenSnap(true);
        check("L-26 勾选 leadingSnap 时 trailSize 置灰条件为 false（值保留）",
                greyed, "crossTrailSizeEnabled=" + !greyed);

        // ---- L-22：接线落点守门（2026-11-08：短跳是合法消费点）----
        String trail = stripComments(src("core/TrailCorner.java"));
        String shortBranch = slice(trail, "if (isShortJump) {", "} else if (crossShapeExperiment) {");
        String aLikeBranch = slice(trail, "} else if (crossShapeExperiment) {", "} else {");
        boolean shortConsumes = !shortBranch.isEmpty()
                && shortBranch.contains("leadingSnap")
                && shortBranch.contains("A_LIKE_LEADING_ANIMATION_LENGTH");
        boolean aLikeClean = !aLikeBranch.isEmpty() && !aLikeBranch.contains("leadingSnap");
        boolean wired = trail.contains("setLeadingSnap")
                && trail.contains("leadingSnap")
                && trail.contains("A_LIKE_LEADING_ALIGNMENT_THRESHOLD")
                && stripComments(src("ui/SpringTrail.java")).contains("setLeadingSnap")
                && stripComments(src("ui/CaretAnimator.java")).contains("setLeadingSnap")
                && stripComments(src("ui/settings/AnimationPreview.java")).contains("setLeadingSnap");
        check("L-22 接线落点：短跳与跨行读它、A-like 不读；四个下发点齐全",
                shortConsumes && aLikeClean && wired,
                "short=" + shortConsumes + " aLikeClean=" + aLikeClean
                        + " wired=" + wired
                        + " shortLen=" + shortBranch.length() + " aLikeLen=" + aLikeBranch.length());

        System.out.println();
        System.out.printf("=== V-LEADING-SNAP 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-LEADING-SNAP RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-LEADING-SNAP RESULT: ALL PASS");
    }

    // ==================== 跨行路径（L-23..L-25） ====================

    private static final double[][] REL = {
            {-0.5, -0.5}, {0.5, -0.5}, {0.5, 0.5}, {-0.5, 0.5},
    };

    /**
     * 用生产 {@link TrailCorner#jump} 驱动一次「跨行」移动。
     *
     * <p>{@code charsMoved = Integer.MAX_VALUE} 强制走非短跳分支；水平右移
     * 让前缘两个角的对齐度为 ±0.707（&gt; 0.5）。trailSize=0.5 才能看出
     * 「0ms 覆盖原公式」的差异（默认 1.0 时原公式前缘本来就是 0）。
     */
    private static double[] crossDurations(boolean snap, boolean experiment) {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.trailSize = 0.5f;
        double[] out = new double[4];
        for (int rank = 0; rank < 4; rank++) {
            TrailCorner c = new TrailCorner(REL[rank][0], REL[rank][1], cfg);
            c.setCrossShapeExperiment(experiment);
            c.setLeadingSnap(snap);
            c.setCharsMoved(Integer.MAX_VALUE);
            c.snapTo(2.0, 32.0, X0, Y0);
            c.jump(2.0, 32.0, X0 + DX, Y0, rank);
            out[rank] = c.animationLengthForProbe();
        }
        return out;
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    /** 反射切片：从 start 到其后第一次出现的 end（不含 end）。 */
    private static String slice(String text, String start, String end) {
        int i = text.indexOf(start);
        if (i < 0) {
            return "";
        }
        int j = text.indexOf(end, i + start.length());
        return j < 0 ? "" : text.substring(i, j);
    }

    // ==================== trailSize 置灰联动（L-26） ====================

    private static boolean trailSizeGreyedWhenSnap(boolean snap) {
        try {
            NeovideCursorConfigurable conf = new NeovideCursorConfigurable();
            VUi.build(conf);
            conf.pendingForProbe().leadingSnap = snap;
            Method m = NeovideCursorConfigurable.class
                    .getDeclaredMethod("syncCrossTrailSizeEnabled");
            m.setAccessible(true);
            m.invoke(conf);
            Field f = NeovideCursorConfigurable.class
                    .getDeclaredField("crossTrailSizeEnabled");
            f.setAccessible(true);
            Object prop = f.get(conf);
            Method get = prop.getClass().getMethod("get");
            return !((Boolean) get.invoke(prop));
        } catch (Throwable t) {
            System.out.println("    [L-26 失败] " + t);
            return false;
        }
    }

    // ==================== 真实 UI 链路 ====================

    /**
     * 走真实的设置页链路驱动一次单行移动，返回四角动画时长。
     *
     * <p>链路：建 {@code NeovideCursorConfigurable} → VUi.build → 写
     * {@code pending.leadingSnap} → {@code refreshPreviewsForProbe()} → 反射取
     * {@code inlinePreview} → 驱动「首次定位 + 摆位 + 单行短跳」→ 读四角时长。
     *
     * <p>【为什么要真实链路而不是直接 new AnimationPreview】契约 4 的判定对象是
     * 「开关状态」，开关只在 pending/State 层存在；只有走 refreshPreviews 这条
     * 推送链，true/false 两个状态才真的经过设置页到达预览。
     *
     * <p>【snapTo 的作用】两次 pushTarget 之间没有 {@code update()}，
     * {@code previousDest} 仍是初值 → 第一次会走跨行分支；把四角摆到上一目标
     * （同时落定 previousDest）后，第二次移动走短跳，与用户看到的路径一致。
     */
    private static double[] uiPathDurations(boolean snap) {
        try {
            NeovideCursorConfigurable conf = new NeovideCursorConfigurable();
            VUi.build(conf);
            conf.pendingForProbe().leadingSnap = snap;
            conf.refreshPreviewsForProbe();
            Field f = NeovideCursorConfigurable.class.getDeclaredField("inlinePreview");
            f.setAccessible(true);
            AnimationPreview p = (AnimationPreview) f.get(conf);
            if (p == null) {
                System.out.println("    [L-21] inlinePreview 尚未创建");
                return null;
            }
            setField(p, "cursorW", 2.0);
            setField(p, "cursorH", 32.0);
            setField(p, "centerX", X0);
            setField(p, "centerY", Y0);
            invoke(p, "pushTarget");                 // 首次定位
            TrailCorner[] cs = (TrailCorner[]) getField(p, "corners");
            for (TrailCorner c : cs) {
                c.snapTo(2.0, 32.0, X0, Y0);         // 摆到 A，previousDest 落定
            }
            setField(p, "centerX", X0 + DX);
            invoke(p, "pushTarget");                 // 真正的跳动（短跳分支）
            double[] out = new double[cs.length];
            for (int i = 0; i < cs.length; i++) {
                out[i] = cs[i].animationLengthForProbe();
            }
            return out;
        } catch (Throwable t) {
            System.out.println("    [L-21 失败 snap=" + snap + "] " + t);
            return null;
        }
    }

    private static void setField(Object o, String name, double v) throws Exception {
        Field fld = o.getClass().getDeclaredField(name);
        fld.setAccessible(true);
        fld.setDouble(o, v);
    }

    private static Object getField(Object o, String name) throws Exception {
        Field fld = o.getClass().getDeclaredField(name);
        fld.setAccessible(true);
        return fld.get(o);
    }

    private static void invoke(Object o, String name) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(o);
    }

    private static boolean eq(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    private static boolean eqArray(double[] a, double[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (!eq(a[i], b[i])) {
                return false;
            }
        }
        return true;
    }

    // ==================== 源码读取 ====================

    /** 优先用门禁传入的 {@code neovide.repo}，避免从别处启动时路径落空。 */
    private static String src(String rel) {
        try {
            Path root = repoRoot();
            return new String(Files.readAllBytes(
                    root.resolve("src/main/java/com/github/yyyolo7a79/neovidecursor/" + rel)),
                    StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private static Path repoRoot() {
        String prop = System.getProperty("neovide.repo");
        if (prop != null && !prop.isEmpty()) {
            Path p = Paths.get(prop);
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p;
            }
        }
        Path p = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath();
        for (int i = 0; i < 5 && p != null; i++) {
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p;
            }
            p = p.getParent();
        }
        return Paths.get(".");
    }

    /** 剥掉 {@code //} 与 {@code /* *}{@code /} 注释，防止「注释里写了就算违规」。 */
    private static String stripComments(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    private static void check(String n, boolean ok, String d) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + n + "   [" + d + "]");
        } else {
            fail++;
            System.out.println("  FAIL  " + n + "   [" + d + "]");
        }
    }
}
