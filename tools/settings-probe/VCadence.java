import com.github.yyyolo7a79.neovidecursor.core.DampedSpring;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimatorProbe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * V-CADENCE —— 守门断言：单帧物理步长上限必须让迟到帧「慢而不跳」。
 *
 * <p><b>它抓什么 bug</b>：2026-11-07 用户报「跨行 Enter/Backspace 断带、中间闪一下」。
 * 诊断笔记 §7 / §9 的逐帧证据把根因定位到两个数字的乘积：
 * <ol>
 *   <li>调度线程实际交付的帧间隔是双峰的（6.9ms 与 15.57ms），另有 20/30/47ms 迟到帧；</li>
 *   <li>旧 {@code MAX_DT = 50ms} 让这些迟到帧被完整喂给弹簧 —— 跨行前缘角固定 20ms，
 *       任何 dt ≥ 20ms 都会命中 {@code DampedSpring.update()} 首句
 *       {@code animationLength <= dt} 而一帧瞬移。</li>
 * </ol>
 *
 * <p>本探针把「上限」与「前缘时长」「实测正常交付间隔」放在一起断言，
 * 并直接用生产 {@link DampedSpring} 复现两种步长下的差异：
 * 上限内的步长前缘不归零，47ms 的迟到帧则一帧短路。后者就是用户看到的「断带」。
 *
 * <p>所有数值都调 {@link CaretAnimatorProbe} 的<b>生产实现</b>，探针自己不复刻
 * {@code Math.min(rawDt, MAX_DT)}（CLAUDE.md 陷阱 3 / 纪律四-G）。
 */
public final class VCadence {
    private static int pass = 0;
    private static int fail = 0;

    /**
     * 诊断 §7.2：240Hz 会话 rawDt 直方图里 15ms 桶的中位数。
     *
     * <p>单帧上限若低于它，正常交付的帧也会被截断 → 整个动画在墙钟上变慢。
     */
    static final double OBSERVED_DELIVERY_MEDIAN_S = 0.015570;

    /** 诊断 §7.2 实测的迟到帧档位（20/30/47ms）+ 一次 100ms 卡顿。 */
    static final double[] LATE_FRAMES_S = {0.020, 0.030, 0.047, 0.100};

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-CADENCE：单帧步长上限（MAX_DT）与迟到帧 ===");

        double maxDt = CaretAnimatorProbe.maxDtSeconds();
        double leading = readStaticDouble(
                "com.github.yyyolo7a79.neovidecursor.core.TrailCorner",
                "A_LIKE_LEADING_ANIMATION_LENGTH");
        double recovery = readStaticDouble(
                "com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator",
                "RECOVERY_GAP_SECONDS");

        System.out.printf(Locale.ROOT,
                "  MAX_DT = %.3f ms ｜ 跨行前缘吸附 = %.1f ms ｜ recovery = %.0f ms%n",
                maxDt * 1000, leading * 1000, recovery * 1000);

        check("C-1 单帧上限落在 10–16.67 ms（2026-11-07 方向 B 的授权区间）",
                maxDt >= 0.010 && maxDt <= 0.0167 + 1e-9,
                String.format(Locale.ROOT, "%.3f ms", maxDt * 1000));

        check("C-2 单帧上限 < 跨行前缘 20ms（否则前缘会因 animationLength<=dt 一帧瞬移）",
                maxDt < leading,
                String.format(Locale.ROOT, "%.3f ms < %.1f ms", maxDt * 1000, leading * 1000));

        check("C-3 单帧上限 >= 实测正常交付中位 15.570ms（否则正常帧也被截断→整体慢放）",
                maxDt >= OBSERVED_DELIVERY_MEDIAN_S - 1e-9,
                String.format(Locale.ROOT, "%.3f ms >= %.3f ms",
                        maxDt * 1000, OBSERVED_DELIVERY_MEDIAN_S * 1000));

        // ---- C-4 正常帧必须原样通过：144fps / 125fps / 实测 15ms 桶中位 ----
        for (double normal : new double[]{1.0 / 144, 1.0 / 125, OBSERVED_DELIVERY_MEDIAN_S}) {
            double step = CaretAnimatorProbe.physicsStepSeconds(normal);
            check(String.format(Locale.ROOT, "C-4 正常帧 %.3fms 不被截断", normal * 1000),
                    step == normal,
                    String.format(Locale.ROOT, "step=%.6fms", step * 1000));
        }

        // ---- C-5 迟到帧必须被截到上限，且确实变小 ----
        for (double late : LATE_FRAMES_S) {
            double step = CaretAnimatorProbe.physicsStepSeconds(late);
            check(String.format(Locale.ROOT, "C-5 %.0fms 迟到帧被截到上限", late * 1000),
                    step == maxDt && step < late,
                    String.format(Locale.ROOT, "step=%.3fms（原 %.0fms）", step * 1000, late * 1000));
        }

        // ---- C-6 机制实证：用生产 DampedSpring 复现「前缘一帧瞬移」 ----
        DampedSpring leadNew = new DampedSpring(leading);
        leadNew.setPosition(-8.0);
        boolean movingNew = leadNew.update(maxDt);
        check("C-6a 跨行前缘（20ms）在单帧上限下第一帧不会归零",
                movingNew,
                String.format(Locale.ROOT, "remaining=%.3fpx",
                        Math.abs(leadNew.getPosition())));

        DampedSpring leadOld = new DampedSpring(leading);
        leadOld.setPosition(-8.0);
        boolean movingOld = leadOld.update(0.047);
        check("C-6b 对照：同一前缘在 47ms 迟到帧下被一帧短路（旧上限下的「断带」）",
                !movingOld,
                "moved=" + movingOld);

        // ---- C-7 后缘角不会一帧塌缩：100ms 时长在单帧上限下仍保留大部分位移 ----
        DampedSpring trail = new DampedSpring(0.10);
        trail.setPosition(-100.0);
        trail.update(maxDt);
        double remainRatio = Math.abs(trail.getPosition()) / 100.0;
        check("C-7 后缘角（100ms）在单帧上限下仍保留 >70% 位移（47ms 时会掉到约 44%）",
                remainRatio > 0.70,
                String.format(Locale.ROOT, "%.1f%%", remainRatio * 100));

        check("C-8 recovery 阈值保持 100ms（2026-11-07 用户决定：不降到 50ms）",
                Math.abs(recovery - 0.1) < 1e-12,
                String.format(Locale.ROOT, "%.0f ms", recovery * 1000));

        // ---- C-9 / C-10：锁住 tick() 的调用点 ----
        //
        // 【为什么必须有】上面所有断言都只调 physicsStepSeconds() 这个 helper。
        // 如果有人把 tick() 里的调用改回内联钳制（例如 Math.min(rawDt, 1.0/20)），
        // helper 本身没变，C-1…C-8 仍会全绿，运行时却回到 50ms —— 探针完全抓不到。
        // 这是 code-reviewer 2026-11-07 指出的 HIGH 守门缺口，用源码文本断言补上
        // （与 VLeadingSnap L-22 同一手法）。
        Path repo = locateRepoRoot();
        check("C-9 能找到仓库根（找不到 = 门禁 cwd 不对，不能静默跳过）",
                repo != null, String.valueOf(repo));
        if (repo != null) {
            Path animator = repo.resolve("src/main/java/com/github/yyyolo7a79/"
                    + "neovidecursor/ui/CaretAnimator.java");
            String code = stripComments(Files.readString(animator, StandardCharsets.UTF_8));
            check("C-10 tick() 必须调用 physicsStepSeconds(rawDt)，不得内联钳制",
                    code.contains("double dt = physicsStepSeconds(rawDt);"),
                    "源码中未找到该调用");
            check("C-11 tick() 不得再出现 Math.min(rawDt, …) 的内联钳制",
                    !code.contains("Math.min(rawDt,"),
                    "源码中仍有内联 Math.min(rawDt, …)");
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
     * <p>只用于 C-10 / C-11 的文本断言：生产源码的 javadoc 里也出现过
     * {@code Math.min(rawDt, MAX_DT)} 字样，不剥注释会误判。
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
