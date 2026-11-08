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
 * V-CADENCE —— 守门断言：42 固定步长（物理步长与真实帧间隔解耦）。
 *
 * <p><b>它抓什么 bug</b>：设置页的动画预览窗不卡、真实编辑器卡，而两边物理完全相同。
 * 差别之一是时间步长：
 * <ul>
 *   <li>预览 {@code AnimationPreview} 固定 {@code FRAME_MS / 1000 = 0.008s}；</li>
 *   <li>编辑器（41 及以前）{@code min(rawDt, MAX_DT)} —— 每帧推进真实间隔
 *       （实测 6.9ms / 15.57ms 交替，另有 20/30/47ms 迟到帧）。</li>
 * </ul>
 * 每帧推进量不等 ⇒ 即使 tick 节奏已很稳，形状变化仍是一顿一顿。
 *
 * <p>42 把物理步长固定为 <b>1/120 s（≈8.333ms，对应 120fps）</b>。本探针锁住三件事：
 * <ol>
 *   <li><b>任意 rawDt 都得到 1/120 s</b>（1 / 8 / 30 / 200ms，外加 2s 极端值）；</li>
 *   <li><b>recovery 分支语义未变</b>：阈值 100ms、分步上限 0.5s、两条步长表达式原样；</li>
 *   <li><b>调用点没被绕过</b>：{@code tick()} 仍调 helper，且 helper 直接返回常量。</li>
 * </ol>
 *
 * <p>所有数值都调 {@link CaretAnimatorProbe} 的<b>生产实现</b>，探针自己不复刻
 * 「固定 1/120 s」（CLAUDE.md 陷阱 3 / 纪律四-G）。
 *
 * <p><b>历史</b>：本探针 2026-11-07 建立时守的是 {@code MAX_DT = 1/60} 的上限语义
 * （迟到帧被截断、前缘不瞬移）。42 把步长固定后上限概念消失，{@code MAX_DT} 已从
 * 生产代码删除，旧 C-1…C-8 相应改写为 D 系列 —— 这是<b>契约变更，不是缺陷</b>。
 */
public final class VCadence {
    private static int pass = 0;
    private static int fail = 0;

    /**
     * 42 的契约值：物理步长恒为 {@code 1/120 s}（≈8.333ms，对应 120fps）。
     *
     * <p>2026-11-08 决策会话更正：最初实现误用 8ms，正确目标是 120fps。
     * 120fps 交付时动画实时；交付更慢（掉帧）时按 rawDt ÷ 8.333ms 等比例变慢。
     */
    static final double FIXED_STEP_S = 1.0 / 120.0;

    /** 与 {@link #FIXED_STEP_S} 对应的目标帧率（用于断言「这个步长就是 120fps」）。 */
    static final double TARGET_FPS = 120.0;

    /**
     * 任意真实间隔都必须得到同一个步长。
     *
     * <p>前三项是任务书点名的场景；0.200s 已越过 recovery 阈值（函数层仍须恒定，
     * 覆盖发生在 {@code tick()}）；2.000s 是极端值，用于证明该函数<b>无条件</b>。
     */
    static final double[] RAW_DTS_S = {0.001, 0.008, 0.030, 0.200, 2.000};

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-CADENCE：42 固定步长（物理步长恒为 8ms）===");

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
                "  固定步长 = %.3f ms ｜ 跨行前缘吸附 = %.1f ms ｜ recovery 阈值 = %.0f ms"
                        + " ｜ recovery 分步上限 = %.0f ms%n",
                FIXED_STEP_S * 1000, leading * 1000, recoveryGap * 1000, recoveryCap * 1000);

        // ---- D-1…D-5：任意 rawDt 都返回固定 1/120 s ----
        for (double rawDt : RAW_DTS_S) {
            double step = CaretAnimatorProbe.physicsStepSeconds(rawDt);
            check(String.format(Locale.ROOT, "D-1 原始间隔 %.3fms 时步长仍为 %.4fms",
                            rawDt * 1000, FIXED_STEP_S * 1000),
                    step == FIXED_STEP_S,
                    String.format(Locale.ROOT, "step=%.6fms", step * 1000));
        }

        // ---- D-2：取值语义 = 120fps；且结构上保证前缘不会一帧归零 ----
        check("D-2 固定步长的倒数等于 120fps（取值语义就是 120fps 目标）",
                Math.abs(1.0 / FIXED_STEP_S - TARGET_FPS) < 1e-9,
                String.format(Locale.ROOT, "1/step = %.3f fps", 1.0 / FIXED_STEP_S));
        check("D-2b 固定步长 < 跨行前缘 20ms（不会命中 DampedSpring 的 animationLength<=dt）",
                FIXED_STEP_S < leading,
                String.format(Locale.ROOT, "%.3f ms < %.1f ms", FIXED_STEP_S * 1000, leading * 1000));

        // ---- D-3 / D-4 / D-5：机制实证（用生产 DampedSpring，不复刻物理） ----
        DampedSpring leadFixed = new DampedSpring(leading);
        leadFixed.setPosition(-8.0);
        boolean movedAtFixedStep = leadFixed.update(FIXED_STEP_S);
        check("D-3 跨行前缘（20ms）在 1/120 s 固定步长下第一帧不会归零",
                movedAtFixedStep,
                String.format(Locale.ROOT, "remaining=%.3fpx", Math.abs(leadFixed.getPosition())));

        DampedSpring leadLate = new DampedSpring(leading);
        leadLate.setPosition(-8.0);
        boolean movedAtLateStep = leadLate.update(0.047);
        check("D-4 对照：同一前缘在 47ms 步长下被一帧短路（42 之前迟到帧的「断带」机制）",
                !movedAtLateStep,
                "moved=" + movedAtLateStep);

        DampedSpring tail = new DampedSpring(0.10);
        tail.setPosition(-100.0);
        tail.update(FIXED_STEP_S);
        double remainRatio = Math.abs(tail.getPosition()) / 100.0;
        check("D-5 后缘角（100ms）在 1/120 s 步长下仍保留 >70% 位移",
                remainRatio > 0.70,
                String.format(Locale.ROOT, "%.1f%%", remainRatio * 100));

        // ---- D-6 / D-7：recovery 语义不变（阈值与分步上限） ----
        check("D-6 recovery 阈值保持 100ms（rawDt > 该值走恢复分支）",
                Math.abs(recoveryGap - 0.1) < 1e-12,
                String.format(Locale.ROOT, "%.0f ms", recoveryGap * 1000));
        check("D-7 recovery 分步上限保持 0.5s（超过它一次性归位）",
                Math.abs(recoveryCap - 0.5) < 1e-12,
                String.format(Locale.ROOT, "%.1f s", recoveryCap));

        // ---- D-8…D-13：源码文本守门（helper 被绕过时上面的断言抓不到） ----
        //
        // 理由与旧版 C-9/C-10 相同：D-1…D-7 只证明 helper 的行为。若有人把 tick()
        // 改回内联钳制，helper 不变、断言全绿，运行时却回到旧行为。
        Path repo = locateRepoRoot();
        check("D-8 能找到仓库根（找不到 = 门禁 cwd 不对，不能静默跳过）",
                repo != null, String.valueOf(repo));
        if (repo != null) {
            Path animator = repo.resolve("src/main/java/com/github/yyyolo7a79/"
                    + "neovidecursor/ui/CaretAnimator.java");
            String code = stripComments(Files.readString(animator, StandardCharsets.UTF_8));
            check("D-9 tick() 必须调用 physicsStepSeconds(rawDt)，不得绕过",
                    code.contains("double dt = physicsStepSeconds(rawDt);"),
                    "源码中未找到该调用");
            check("D-10 tick() 不得再出现 Math.min(rawDt, …) 的内联钳制",
                    !code.contains("Math.min(rawDt,"),
                    "源码中仍有内联 Math.min(rawDt, …)");
            check("D-11 physicsStepSeconds 必须直接返回固定常量（不得重新依赖 rawDt）",
                    code.contains("return PHYSICS_STEP_SECONDS;"),
                    "源码中未找到 `return PHYSICS_STEP_SECONDS;`");
            check("D-12 recovery 分支的两条步长表达式保持原样",
                    code.contains("boolean recovery = rawDt > RECOVERY_GAP_SECONDS;")
                            && code.contains("? ACTIVE_DELAY_MS / 1000.0")
                            && code.contains(": rawDt;"),
                    "recovery 判据或步长选择被改动");

            // ---- D-13：预览与生产仍在同一量级（陷阱 6） ----
            //
            // 42 的步长由 120fps 目标决定（1/120 ≈ 8.333ms），预览窗仍用
            // FRAME_MS = 8（125fps 的近似）。两者允许不同，但不能分家 ——
            // 差值超过 0.5ms 就说明某一侧被单独改了，需要人重新确认。
            Path preview = repo.resolve("src/main/java/com/github/yyyolo7a79/"
                    + "neovidecursor/ui/settings/AnimationPreview.java");
            String previewCode = stripComments(Files.readString(preview, StandardCharsets.UTF_8));
            Matcher frameMsMatcher = Pattern.compile("int\\s+FRAME_MS\\s*=\\s*(\\d+)\\s*;")
                    .matcher(previewCode);
            boolean foundFrameMs = frameMsMatcher.find();
            double previewStepMs = foundFrameMs
                    ? Double.parseDouble(frameMsMatcher.group(1)) : Double.NaN;
            double deltaMs = Math.abs(previewStepMs - FIXED_STEP_S * 1000);
            check("D-13 设置页预览步长与生产步长相差 < 0.5ms（预览 8ms / 生产 8.333ms）",
                    foundFrameMs && deltaMs < 0.5,
                    foundFrameMs
                            ? String.format(Locale.ROOT, "preview=%.0fms, prod=%.4fms, Δ=%.3fms",
                                    previewStepMs, FIXED_STEP_S * 1000, deltaMs)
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
     * {@code PHYSICS_STEP_SECONDS} / {@code rawDt} 等字样，不剥注释会误判。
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
