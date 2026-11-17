import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator;
import com.github.yyyolo7a79.neovidecursor.ui.settings.NeovideCursorConfigurable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 目标帧率（{@code targetFps}）的持久化 + 白名单诊断。
 *
 * <p><b>历史</b>：0.9.76 加字段时只有 5 条断言，验的是「144 能不能存下来」。
 * 0.9.164 加了 240 档，并把三处白名单收敛成
 * {@link NeovideCursorSettings#normalizeTargetFps}，于是补上：
 * <ul>
 *   <li><b>AC-1</b>：白名单函数本身（125/144/240 保留，其余回落 125）；</li>
 *   <li><b>AC-2</b>：240 经 {@code SettingsField} setter、{@code loadState}、
 *       {@code copyFrom} 三条链路都不丢；非法值经真实入口也被回落；</li>
 *   <li><b>AC-3</b>：真实设置页下拉三项、顺序、按值读写、reset 回已存值；</li>
 *   <li><b>AC-4</b>：源码里不再出现第二份白名单写法（{@code == 144 ? 144 : 125}）。</li>
 * </ul>
 *
 * <p><b>原有 1..5 的断言方向一字未改</b> —— 它们验的是 144 的既有契约，
 * 本轮只是在其后追加 240 与白名单的断言。
 */
public final class VFpsPersist {
    private static int pass = 0, fail = 0;

    public static void main(String[] a) throws Exception {
        V0Env.install();
        System.out.println("=== targetFps 持久化 / 白名单 / 下拉 诊断（0.9.164：加 240）===");

        // 1) State 默认
        NeovideCursorSettings.State def = new NeovideCursorSettings.State();
        check("1 State 默认 targetFps == 125", def.targetFps == 125, "实际=" + def.targetFps);

        // 2) FIELDS 里 targetFps 的写入器能否写 144
        NeovideCursorSettings.State s = new NeovideCursorSettings.State();
        SettingsField tf = null;
        for (SettingsField f : SettingsField.FIELDS) {
            if ("targetFps".equals(f.key)) tf = f;
        }
        check("2 FIELDS 里有 targetFps", tf != null, tf == null ? "缺失" : "找到");
        if (tf != null) {
            NeovideCursorSettings.State target = new NeovideCursorSettings.State();
            s.targetFps = 144;          // 模拟 pending
            tf.copy(s, target);         // 模拟 apply 时写进 target
            check("3 FIELDS.copy 能把 144 写进 target", target.targetFps == 144,
                    "实际=" + target.targetFps);
        }

        // 3) loadState 往返
        NeovideCursorSettings svc = new NeovideCursorSettings();
        NeovideCursorSettings.State from = new NeovideCursorSettings.State();
        from.targetFps = 144;
        svc.loadState(from);
        check("4 loadState 往返保持 144", svc.getState().targetFps == 144,
                "读回=" + svc.getState().targetFps);

        // 4) differs 能否发现变化
        if (tf != null) {
            NeovideCursorSettings.State base = new NeovideCursorSettings.State();
            base.targetFps = 125;
            NeovideCursorSettings.State pend = new NeovideCursorSettings.State();
            pend.targetFps = 144;
            check("5 differs 能发现 125->144 的变化", tf.differs(pend, base),
                    "differs=" + tf.differs(pend, base));
        }

        // ==================== AC-1 白名单函数 ====================
        check("AC-1a normalizeTargetFps(125) == 125",
                NeovideCursorSettings.normalizeTargetFps(125) == 125,
                "实际=" + NeovideCursorSettings.normalizeTargetFps(125));
        check("AC-1b normalizeTargetFps(144) == 144",
                NeovideCursorSettings.normalizeTargetFps(144) == 144,
                "实际=" + NeovideCursorSettings.normalizeTargetFps(144));
        check("AC-1c normalizeTargetFps(240) == 240",
                NeovideCursorSettings.normalizeTargetFps(240) == 240,
                "实际=" + NeovideCursorSettings.normalizeTargetFps(240));

        int[] illegal = {165, 120, 0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE, 60, 239, 241};
        StringBuilder bad = new StringBuilder();
        for (int v : illegal) {
            int got = NeovideCursorSettings.normalizeTargetFps(v);
            if (got != 125) {
                bad.append(v).append("->").append(got).append(' ');
            }
        }
        check("AC-1d 非法值（165/120/0/-1/MIN/MAX/60/239/241）全部回落 125",
                bad.length() == 0, bad.length() == 0 ? "全部 125" : bad.toString());

        // ==================== H1 240 是否真的落到生产调度间隔 ====================
        //
        // 【为什么必须新增】审查 H1：前面所有断言只证明「state 里存着 240」，
        // 没有任何一条调用生产代码证明「240 → 4.1667ms」。若以后有人在
        // activeDelayNsForTarget 里把 240 夹回 144，全部旧断言仍绿，用户选 240 静默无效
        // —— 与 0.9.76「字段通了但没消费」同型。
        try {
            long d125 = productionDelayNs(125);
            long d144 = productionDelayNs(144);
            long d240 = productionDelayNs(240);
            // 【为什么用字面量而不是 1_000_000_000L/144】审查 B：与生产共用同一算式，
            // 万一两边同时改错（例如都改成 1e9/120）断言仍绿。字面量是独立期望值。
            check("H1-a 生产间隔 125fps == 8_000_000ns", d125 == 8_000_000L, "实际=" + d125);
            check("H1-b 生产间隔 144fps == 6_944_444ns", d144 == 6_944_444L, "实际=" + d144);
            check("H1-c 生产间隔 240fps == 4_166_666ns", d240 == 4_166_666L, "实际=" + d240);
            check("H1-d 间隔随档位严格递减（125 > 144 > 240）",
                    d125 > d144 && d144 > d240,
                    d125 + " / " + d144 + " / " + d240);
        } catch (Throwable t) {
            check("H1 生产间隔可读（activeDelayNsForTarget）", false, "异常：" + t);
        }

        // ==================== AC-2 240 走三条真实链路 ====================
        if (tf != null) {
            NeovideCursorSettings.State pend = new NeovideCursorSettings.State();
            NeovideCursorSettings.State target = new NeovideCursorSettings.State();
            pend.targetFps = 240;
            tf.copy(pend, target);
            check("AC-2a FIELDS.copy 能把 240 写进 target", target.targetFps == 240,
                    "实际=" + target.targetFps);

            NeovideCursorSettings.State illegalState = new NeovideCursorSettings.State();
            NeovideCursorSettings.State illegalTarget = new NeovideCursorSettings.State();
            illegalState.targetFps = 165;
            tf.copy(illegalState, illegalTarget);
            check("AC-2b FIELDS.copy 把非法值 165 回落为 125", illegalTarget.targetFps == 125,
                    "实际=" + illegalTarget.targetFps);
        }

        NeovideCursorSettings svc240 = new NeovideCursorSettings();
        NeovideCursorSettings.State from240 = new NeovideCursorSettings.State();
        from240.targetFps = 240;
        svc240.loadState(from240);
        check("AC-2c loadState 往返保持 240（重启不丢）", svc240.getState().targetFps == 240,
                "读回=" + svc240.getState().targetFps);

        NeovideCursorSettings svcIllegal = new NeovideCursorSettings();
        NeovideCursorSettings.State fromIllegal = new NeovideCursorSettings.State();
        fromIllegal.targetFps = 165;
        svcIllegal.loadState(fromIllegal);
        check("AC-2d loadState 把非法值 165 回落为 125", svcIllegal.getState().targetFps == 125,
                "读回=" + svcIllegal.getState().targetFps);

        NeovideCursorSettings.State copySrc = new NeovideCursorSettings.State();
        NeovideCursorSettings.State copyDst = new NeovideCursorSettings.State();
        copySrc.targetFps = 240;
        copyDst.copyFrom(copySrc);
        check("AC-2e copyFrom 拷贝 240（面板回显链路）", copyDst.targetFps == 240,
                "copy 后=" + copyDst.targetFps);

        // ==================== AC-3 真实设置页下拉 ====================
        uiPath();

        // ==================== AC-4 白名单只有一份 ====================
        sourceCheck();

        System.out.println();
        System.out.printf("=== PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-FPS-PERSIST RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-FPS-PERSIST RESULT: ALL PASS");
    }

    /**
     * AC-3：走真实 {@code NeovideCursorConfigurable} 组件树。
     *
     * <p><b>为什么按「三项且文案含 125/144/240」找下拉，而不是 {@code ui.combos.get(n)}</b>：
     * 下标是面板渲染顺序的契约，加一个下拉就会整体错位（见 VUi.KEYS 上方的事故记录）。
     * 这里要验的是「这个下拉有几项、顺序如何」，所以先用内容定位，再断言顺序。
     */
    private static void uiPath() {
        try {
            NeovideCursorSettings svc = V0Env.svc;
            NeovideCursorConfigurable conf = new NeovideCursorConfigurable();
            VUi ui = VUi.build(conf);

            com.intellij.openapi.ui.ComboBox fps = null;
            for (com.intellij.openapi.ui.ComboBox c : ui.combos) {
                if (c.getItemCount() == 3
                        && text(c, 0).contains("125")
                        && text(c, 1).contains("144")
                        && text(c, 2).contains("240")) {
                    fps = c;
                    break;
                }
            }
            check("AC-3a 找到目标帧率下拉：3 项，顺序 125 / 144 / 240", fps != null,
                    fps == null ? describeCombos(ui) : describe(fps));
            if (fps == null) {
                return;
            }

            Object item125 = fps.getItemAt(0);
            Object item144 = fps.getItemAt(1);
            Object item240 = fps.getItemAt(2);

            // 已存 240：reset 后下拉必须显示 240（回显链路）
            svc.getState().targetFps = 240;
            conf.reset();
            check("AC-3b pending=240 → 下拉显示 240 项",
                    String.valueOf(fps.getSelectedItem()).contains("240"),
                    "选中=" + fps.getSelectedItem());

            // 已存 144：不得被 240 档挤掉（回归：老用户的 144 不变）
            svc.getState().targetFps = 144;
            conf.reset();
            check("AC-3c 已存 144 → 下拉显示 144 项（不回落 125）",
                    String.valueOf(fps.getSelectedItem()).contains("144"),
                    "选中=" + fps.getSelectedItem());

            // 【平台语义】下拉选中本身不写 pending —— setter 只在 DialogPanel 的 apply 里跑
            // （既有探针 VReset 的 R-12 记录的正是这件事）。所以这里必须走用户真实路径
            // 「选中 + 应用」，否则测的是不存在的即时写回。
            //
            // 选 240 → 应用 → pending 与 state 都必须是 240
            fps.setSelectedItem(item240);
            conf.apply();
            check("AC-3d 选 240 + 应用 → pending.targetFps == 240",
                    conf.pendingForProbe().targetFps == 240,
                    "pending=" + conf.pendingForProbe().targetFps);
            check("AC-3e 选 240 + 应用 → 已存 state.targetFps == 240",
                    svc.getState().targetFps == 240,
                    "state=" + svc.getState().targetFps);

            // 选 125 → 应用
            fps.setSelectedItem(item125);
            conf.apply();
            check("AC-3f 选 125 + 应用 → pending.targetFps == 125",
                    conf.pendingForProbe().targetFps == 125,
                    "pending=" + conf.pendingForProbe().targetFps);

            // 选 144 → 应用（已存 144 必须保持）
            fps.setSelectedItem(item144);
            conf.apply();
            check("AC-3g 选 144 + 应用 → pending.targetFps == 144",
                    conf.pendingForProbe().targetFps == 144,
                    "pending=" + conf.pendingForProbe().targetFps);

            // 未应用的 240 被 reset 丢弃 → pending 与下拉都回到已存值 144
            fps.setSelectedItem(item240);
            conf.reset();
            boolean pendingBack = conf.pendingForProbe().targetFps == 144;
            boolean comboBack = String.valueOf(fps.getSelectedItem()).contains("144");
            check("AC-3h reset 丢弃未应用的 240 → pending 与下拉都回到已存 144",
                    pendingBack && comboBack,
                    "pending=" + conf.pendingForProbe().targetFps
                            + " 选中=" + fps.getSelectedItem());
        } catch (Throwable t) {
            check("AC-3 真实设置页下拉链路可执行", false, "异常：" + t);
        }
    }

    private static String text(com.intellij.openapi.ui.ComboBox c, int i) {
        return String.valueOf(c.getItemAt(i));
    }

    private static String describe(com.intellij.openapi.ui.ComboBox c) {
        StringBuilder sb = new StringBuilder("items=[");
        for (int i = 0; i < c.getItemCount(); i++) {
            if (i > 0) {
                sb.append(" | ");
            }
            sb.append(c.getItemAt(i));
        }
        return sb.append(']').toString();
    }

    private static String describeCombos(VUi ui) {
        StringBuilder sb = new StringBuilder("未找到；共 " + ui.combos.size() + " 个下拉：");
        for (com.intellij.openapi.ui.ComboBox c : ui.combos) {
            sb.append(' ').append(describe(c));
        }
        return sb.toString();
    }

    /**
     * AC-4：三处白名单都必须调 {@code normalizeTargetFps}，且源码里不能再出现
     * {@code (v == 144) ? 144 : 125} 这类第二份定义。
     *
     * <p>读源码前先剥注释 —— 否则注释里引用旧写法也会被当成违规（VLeadingSnap 同款处理）。
     *
     * <p><b>定位</b>：这是<b>结构守门</b>，不是行为断言。它故意认「调用形状」，
     * 所以重命名参数或提取小函数可能让它假红；真正的行为保证在 AC-1/AC-2/AC-3/H1。
     * 这样分工是为了在「有人又写回第二份白名单」时尽早红，而不是用它替代行为测试。
     */
    private static void sourceCheck() {
        try {
            String settings = stripComments(read("settings/NeovideCursorSettings.java"));
            String field = stripComments(read("settings/SettingsField.java"));
            String ui = stripComments(read("ui/settings/NeovideCursorConfigurable.java"));

            // 【M3 修法】先把空白全部去掉再匹配：换行、缩进、空格重排都不该让断言假红；
            // 反过来，「同包短名」与「全限定名」两种写法都能命中。
            String settingsFlat = flatten(settings);
            String fieldFlat = flatten(field);
            String uiFlat = flatten(ui);

            boolean loaderUses = settingsFlat.contains(
                    "target.targetFps=normalizeTargetFps(from.targetFps);")
                    || settingsFlat.contains(
                    "target.targetFps=NeovideCursorSettings.normalizeTargetFps(from.targetFps);");
            boolean fieldUses = fieldFlat.contains("normalizeTargetFps(v)");
            boolean uiUses = uiFlat.contains("fpsItemFor(pending.targetFps)")
                    && uiFlat.contains("fpsValueOf(v)");
            check("AC-4a 三处入口都调用同一个 normalizeTargetFps",
                    loaderUses && fieldUses && uiUses,
                    "loadState=" + loaderUses + " FIELDS=" + fieldUses + " UI=" + uiUses);

            // 【M3 修法】旧写法改成「空白无关 + 覆盖变体」：
            // 只要出现「拿 125/144/240 做三元判断」或「对 targetFps 直接写三元」就算第二份白名单。
            String[] flatOldForms = {
                    "==144)?144:125",
                    "==144?144:125",
                    "targetFps==144?FPS_ITEMS",
                    "FPS_ITEMS.get(1).equals(v)?144:125",
                    "==240)?240:125",
            };
            StringBuilder found = new StringBuilder();
            String allFlat = settingsFlat + "\n" + fieldFlat + "\n" + uiFlat;
            for (String form : flatOldForms) {
                if (allFlat.contains(form)) {
                    found.append('[').append(form).append("] ");
                }
            }
            // 任何「targetFps = <同一行内含问号的三元表达式>;」都视为另写了一份判定。
            // 【为什么限定 [^;\n]】不限行会让匹配跨过整段代码、把后面的问号也算进来（假红）。
            java.util.regex.Matcher ternary = java.util.regex.Pattern
                    .compile("targetFps\\s*=\\s*[^;\\n]*\\?[^;\\n]*;")
                    .matcher(settings + "\n" + field + "\n" + ui);
            while (ternary.find()) {
                found.append("[ternary:").append(ternary.group().replaceAll("\\s+", " "))
                        .append("] ");
            }
            // 【M2/M3】UI 侧不得再用下标取项（加档时下标会静默错位）。
            if (uiFlat.contains("FPS_ITEMS.get(") || uiFlat.contains("FPS_VALUES.get(")) {
                found.append("[UI 仍按下标取 FPS 项] ");
            }
            check("AC-4b 源码里没有第二份白名单写法、也没有按 FPS 下标取项", found.length() == 0,
                    found.length() == 0 ? "未发现旧写法" : found.toString());
        } catch (Throwable t) {
            check("AC-4 源码可读", false, "异常：" + t);
        }
    }

    /** 去掉所有空白（含换行），用于「与格式无关」的源码匹配。 */
    private static String flatten(String text) {
        return text.replaceAll("\\s+", "");
    }

    /**
     * H1：调用生产 {@code CaretAnimator.activeDelayNsForTarget()}，返回它算出的纳秒间隔。
     *
     * <p><b>为什么不 new CaretAnimator</b>：它的构造器会把面板挂进编辑器内容区、
     * 注册监听器与 {@code RenderScheduler}，在离线探针里全是无用副作用。
     * 被测方法只读 {@code targetFps} 一个字段，所以用 {@code Unsafe.allocateInstance}
     * 拿一个未初始化实例、反射写入字段后直接调用 —— <b>算术仍由生产代码给出</b>，
     * 探针没有复刻 {@code 1_000_000_000L / fps}。
     */
    private static long productionDelayNs(int fps) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        Object unsafe = theUnsafe.get(null);
        Object animator = unsafeClass.getMethod("allocateInstance", Class.class)
                .invoke(unsafe, CaretAnimator.class);

        Field targetFpsField = CaretAnimator.class.getDeclaredField("targetFps");
        targetFpsField.setAccessible(true);
        targetFpsField.setInt(animator, fps);

        Method m = CaretAnimator.class.getDeclaredMethod("activeDelayNsForTarget");
        m.setAccessible(true);
        return (Long) m.invoke(animator);
    }

    private static String read(String rel) throws Exception {
        return Files.readString(
                repoRoot().resolve("src/main/java/com/github/yyyolo7a79/neovidecursor/" + rel),
                StandardCharsets.UTF_8);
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

    private static String stripComments(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    static void check(String n, boolean ok, String d) {
        if (ok) { pass++; System.out.println("  PASS  " + n + "   [" + d + "]"); }
        else { fail++; System.out.println("  FAIL  " + n + "   [" + d + "]"); }
    }
}
