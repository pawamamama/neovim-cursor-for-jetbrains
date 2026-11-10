import com.github.yyyolo7a79.neovidecursor.core.DampedSpring;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimatorProbe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * V-CADENCE —— 守门断言：单帧物理步长 = {@code min(rawDt, MAX_DT)}，上限 1/30≈33.3ms。
 *
 * <p><b>契约变更（2026-11-10），非缺陷</b>：{@code MAX_DT} 从 {@code 1/60 ≈ 16.67ms}
 * 改为真上游值 {@code 1/30 ≈ 33.3ms}（{@code docs/design/UPSTREAM-TRUTH-VS-1.0.1.md} §二.2.3；
 * {@code docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md} §2）。
 * 本探针随之改动三处契约，每条都写清为什么：
 * <ol>
 *   <li><b>E-1 / 边界映射</b>：上限常量本身变了，所有「会被钳制」的用例都要用新值重算 ——
 *       30ms 这个用例在 1/60 档下会被钳（30&gt;16.67），在 1/30 档下<b>不再被钳</b>
 *       （30&lt;33.3），必须换成真正超过 33.3ms 的用例（见 {@link #BOUNDARIES}）。</li>
 *   <li><b>E-8 / E-8b</b>：旧断言「16.67ms 上限下 20ms 前缘不得一帧归零」在 1/30 档下
 *       <b>反过来成立</b>——{@code DampedSpring.update()} 的短路判据是
 *       {@code animationLength <= dt}，{@code animationLength=0.02}（A-like 前缘）、
 *       {@code dt} 现在可达 {@code 0.0333 ≥ 0.02}，短路条件满足，前缘<b>会</b>一帧归零。
 *       这不是回归，是 {@code UPSTREAM-TRUTH-VS-1.0.1.md} §五.5.3 / 本任务书 §9
 *       明确指出的设计目标：{@code leadingSnap} 在 1/30 下才真正变成「瞬移」，
 *       在 1/60 下只是「缩短但仍走弹簧」（观感黏稠）。</li>
 * </ol>
 *
 * <p>本探针继续锁住：recovery 分支语义未变、{@code tick()} 仍调 helper 无内联钳制、
 * 8ms 正常帧步长与设置页预览 {@code FRAME_MS} 一致——这些与 {@code MAX_DT} 的具体取值无关，
 * 不受本轮契约变更影响。
 *
 * <p>所有步长都调 {@link CaretAnimatorProbe} 的<b>生产实现</b>，探针不复刻
 * {@code Math.min(rawDt, MAX_DT)}（CLAUDE.md 陷阱 3 / 纪律四-G）。
 */
public final class VCadence {
    private static int pass = 0;
    private static int fail = 0;

    /** 契约值：单帧上限 = 1/30 s ≈ 33.3ms（2026-11-10 改为真上游值）。 */
    static final double MAX_DT_S = 1.0 / 30.0;

    /**
     * 边界用例：rawDt（秒）与期望步长（秒）一一对应。
     *
     * <p>【2026-11-10 契约变更】30ms 这个历史用例在 1/30 档下不再被钳（30&lt;33.3），
     * 换成 40ms（真正超过上限）；新增 31.2ms —— 这正是
     * {@code UPSTREAM-TRUTH-VS-1.0.1.md} §五「本机 Windows 定时器粒度
     * 15.625ms 的两倍」那个「掉一帧」的真实数值，1/30 下<b>不被钳</b>，
     * 这正是改用 1/30 要解决的「物理持续落后墙钟」问题的直接证据。
     */
    static final double[][] BOUNDARIES = {
            {0.001, 0.001},            // 1ms   → 1ms
            {0.008, 0.008},             // 8ms   → 8ms
            {0.0312, 0.0312},           // 31.2ms（掉一帧）→ 不被钳（核心收益）
            {0.040, 1.0 / 30.0},        // 40ms  → 33.3ms（钳制）
            {0.200, 1.0 / 30.0},        // 200ms → 33.3ms（钳制）
            {2.000, 1.0 / 30.0},        // 2s    → 33.3ms（钳制）
    };

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-CADENCE：步长 = min(rawDt, MAX_DT=33.3ms) ===");

        double maxDt = CaretAnimatorProbe.maxDtSeconds();
        double leading = readStaticDouble(
                "com.github.yyyolo7a79.neovidecursor.core.TrailCorner",
                "A_LIKE_LEADING_ANIMATION_LENGTH");
        double recoveryGap = readStaticDouble(
                "com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator",
                "RECOVERY_GAP_SECONDS");
        double recoveryCap = readStaticDouble(
                "com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator",
                "RECOVERY_STEP_CAP_SECONDS");

        System.out.printf(Locale.ROOT,
                "  MAX_DT = %.1f ms ｜ 跨行前缘 = %.1f ms ｜ recovery 阈值 = %.0f ms"
                        + " ｜ recovery 上限 = %.1f s%n",
                maxDt * 1000, leading * 1000, recoveryGap * 1000, recoveryCap);

        check("E-1 单帧上限 = 1/30 ≈ 33.3ms（2026-11-10 改为真上游值，契约变更）",
                Math.abs(maxDt - MAX_DT_S) < 1e-12,
                String.format(Locale.ROOT, "%.3f ms", maxDt * 1000));

        // ---- E-2…E-6：边界映射 ----
        for (double[] row : BOUNDARIES) {
            double rawDt = row[0];
            double expected = row[1];
            double step = CaretAnimatorProbe.physicsStepSeconds(rawDt);
            check(String.format(Locale.ROOT,
                            "E-2 rawDt=%.1fms → 步长 %.1fms", rawDt * 1000, expected * 1000),
                    Math.abs(step - expected) < 1e-12,
                    String.format(Locale.ROOT, "step=%.3fms", step * 1000));
        }

        // ---- E-7：上限内的帧必须原样通过（不被截断） ----
        boolean passthrough = true;
        for (double rawDt : new double[]{1.0 / 144, 1.0 / 125, 0.01557}) {
            if (Math.abs(CaretAnimatorProbe.physicsStepSeconds(rawDt) - rawDt) > 1e-12) {
                passthrough = false;
            }
        }
        check("E-7 上限内的常规帧原样通过（6.9 / 8 / 15.57ms）", passthrough,
                "任一帧被截断即为 false");

        // ---- E-8：1/30 上限下，20ms（A-like）前缘必须一帧归零（契约变更，非缺陷） ----
        //
        // 2026-11-10 MAX_DT 从 1/60≈16.67ms 改为 1/30≈33.3ms。
        // DampedSpring.update() 的短路判据是 animationLength <= dt：
        // leading=0.02（A-like 前缘）、dt 现在可达 maxDt=0.0333 ≥ 0.02，短路成立。
        // 旧版 E-8 断言「16.67ms 上限下 20ms 前缘不得一帧归零」——那时 0.02 > 0.01667，
        // 短路从不成立，与本轮无矛盾，只是上限换了档所以数值结论反过来了。
        // 这正是 leadingSnap 在 1/30 下才真正「瞬移」的机制（UPSTREAM-TRUTH-VS-1.0.1.md
        // §五.5.3；MERGE-PLAN-0.9.160.md §9），不是缺陷。
        DampedSpring leadAtCap = new DampedSpring(leading);
        leadAtCap.setPosition(-8.0);
        boolean movedAtCap = leadAtCap.update(maxDt);
        check("E-8 契约变更：dt=33.3ms（MAX_DT）时 20ms 前缘一帧归零（1/30 下 leadingSnap 真正瞬移）",
                !movedAtCap, "moved=" + movedAtCap);
        // 直接按「20ms 的迟到帧」走生产步长函数：1/30 下 20ms < 33.3ms，不被钳，
        // 有效步长就是原始的 20ms；而 20ms 恰好等于前缘自身的 animationLength，
        // animationLength <= dt（0.02<=0.02）仍短路为真 → 同样一帧归零。
        double step20 = CaretAnimatorProbe.physicsStepSeconds(0.020);
        DampedSpring leadRaw20 = new DampedSpring(leading);
        leadRaw20.setPosition(-8.0);
        boolean movedRaw20 = leadRaw20.update(step20);
        check("E-8b 原始间隔 20ms 时有效步长不被钳（1/30 > 20ms），前缘仍一帧归零",
                Math.abs(step20 - 0.020) < 1e-12 && !movedRaw20,
                String.format(Locale.ROOT, "step=%.3fms moved=%b", step20 * 1000, movedRaw20));

        DampedSpring leadNormal = new DampedSpring(leading);
        leadNormal.setPosition(-8.0);
        boolean movedNormal = leadNormal.update(0.008);
        check("E-9 对照：dt=8ms 时同一前缘不会归零", movedNormal,
                String.format(Locale.ROOT, "remaining=%.3fpx", Math.abs(leadNormal.getPosition())));

        DampedSpring tail = new DampedSpring(0.10);
        tail.setPosition(-100.0);
        tail.update(0.008);
        double remainRatio = Math.abs(tail.getPosition()) / 100.0;
        check("E-10 后缘角（100ms）在 8ms 步长下仍保留 >70% 位移",
                remainRatio > 0.70,
                String.format(Locale.ROOT, "%.1f%%", remainRatio * 100));

        // ---- E-11 / E-12：recovery 语义不变 ----
        check("E-11 recovery 阈值保持 100ms",
                Math.abs(recoveryGap - 0.1) < 1e-12,
                String.format(Locale.ROOT, "%.0f ms", recoveryGap * 1000));
        check("E-12 recovery 分步上限保持 0.5s",
                Math.abs(recoveryCap - 0.5) < 1e-12,
                String.format(Locale.ROOT, "%.1f s", recoveryCap));

        // ---- E-13…E-16：源码接线 ----
        Path repo = locateRepoRoot();
        check("E-13 能找到仓库根（找不到 = 门禁 cwd 不对，不能静默跳过）",
                repo != null, String.valueOf(repo));
        if (repo != null) {
            Path animator = repo.resolve("src/main/java/com/github/yyyolo7a79/"
                    + "neovidecursor/ui/CaretAnimator.java");
            String code = stripComments(Files.readString(animator, StandardCharsets.UTF_8));
            check("E-14 tick() 必须调用 physicsStepSeconds(rawDt)，不得绕过",
                    code.contains("double dt = physicsStepSeconds(rawDt);"),
                    "源码中未找到该调用");
            check("E-15 tick() 不得出现 Math.min(rawDt, …) 的内联钳制",
                    !code.contains("Math.min(rawDt,"),
                    "源码中仍有内联 Math.min(rawDt, …)");
            check("E-16 helper 必须实现 min(rawDt, MAX_DT)（不得退回固定步长）",
                    code.contains("return Math.min(rawDtSeconds, MAX_DT);")
                            && !code.contains("PHYSICS_STEP_SECONDS"),
                    "未找到 min(rawDtSeconds, MAX_DT) 或仍存在固定步长常量");
            check("E-17 recovery 分支的两条步长表达式保持原样",
                    code.contains("boolean recovery = rawDt > RECOVERY_GAP_SECONDS;")
                            && code.contains("? ACTIVE_DELAY_MS / 1000.0")
                            && code.contains(": rawDt;"),
                    "recovery 判据或步长选择被改动");

            // ---- E-18：8ms 正常帧与设置页预览同步（陷阱 6） ----
            Path preview = repo.resolve("src/main/java/com/github/yyyolo7a79/"
                    + "neovidecursor/ui/settings/AnimationPreview.java");
            String previewCode = stripComments(Files.readString(preview, StandardCharsets.UTF_8));
            Matcher fm = Pattern.compile("int\\s+FRAME_MS\\s*=\\s*(\\d+)\\s*;").matcher(previewCode);
            boolean found = fm.find();
            double previewStepS = found ? Double.parseDouble(fm.group(1)) / 1000.0 : Double.NaN;
            double prodAtPreview = found
                    ? CaretAnimatorProbe.physicsStepSeconds(previewStepS) : Double.NaN;
            check("E-18 预览 FRAME_MS 的帧在编辑器里步长相同（同源）",
                    found && Math.abs(prodAtPreview - previewStepS) < 1e-12,
                    found
                            ? String.format(Locale.ROOT, "FRAME_MS=%.0fms → step=%.3fms",
                                    previewStepS * 1000, prodAtPreview * 1000)
                            : "AnimationPreview 中未找到 FRAME_MS 声明");
        }

        System.out.printf(Locale.ROOT, "%nRESULT: %d passed, %d failed%n", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    /** 读生产类的私有静态常量；探针读值，不复刻。 */
    private static double readStaticDouble(String className, String fieldName) throws Exception {
        Class<?> cls = Class.forName(className);
        Field f = cls.getDeclaredField(fieldName);
        f.setAccessible(true);
        return f.getDouble(null);
    }

    /**
     * 定位仓库根：优先读门禁脚本传入的 {@code neovide.repo}，否则用 {@code user.dir}。
     *
     * <p>找不到就返回 {@code null} 并让断言变红 —— 「探针没跑到」和「探针通过」必须能区分。
     */
    private static Path locateRepoRoot() {
        String prop = System.getProperty("neovide.repo");
        Path candidate = Path.of(prop != null ? prop : System.getProperty("user.dir"));
        for (int i = 0; i < 5 && candidate != null; i++) {
            if (Files.isRegularFile(candidate.resolve("CLAUDE.md"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        return null;
    }

    /**
     * 去掉 Java 源码里的行注释与块注释（保留字符串字面量内容）。
     *
     * <p>只用于源码文本断言：生产源码的 javadoc 里也会出现
     * {@code Math.min(rawDt, MAX_DT)} / {@code rawDt} 等字样，不剥注释会误判。
     */
    private static String stripComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        boolean inLine = false;
        boolean inBlock = false;
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            char n = (i + 1 < src.length()) ? src.charAt(i + 1) : '\0';
            if (inLine) {
                if (c == '\n') {
                    inLine = false;
                    out.append(c);
                }
                continue;
            }
            if (inBlock) {
                if (c == '*' && n == '/') {
                    inBlock = false;
                    i++;
                }
                continue;
            }
            if (inString) {
                out.append(c);
                if (c == '\\') {
                    if (i + 1 < src.length()) {
                        out.append(n);
                        i++;
                    }
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (inChar) {
                out.append(c);
                if (c == '\\') {
                    if (i + 1 < src.length()) {
                        out.append(n);
                        i++;
                    }
                } else if (c == '\'') {
                    inChar = false;
                }
                continue;
            }
            if (c == '/' && n == '/') {
                inLine = true;
                i++;
                continue;
            }
            if (c == '/' && n == '*') {
                inBlock = true;
                i++;
                continue;
            }
            if (c == '"') {
                inString = true;
                out.append(c);
                continue;
            }
            if (c == '\'') {
                inChar = true;
                out.append(c);
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + "  [" + detail + "]");
        } else {
            fail++;
            System.out.println("  FAIL  " + name + "  [" + detail + "]");
        }
    }
}
