import com.github.yyyolo7a79.neovidecursor.ui.RenderSchedulerProbe;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * V-SCHEDULER —— A1 的守门断言。
 *
 * <p><b>抓什么 bug</b>：A1 把等待改成「粗睡留 2ms + 自旋到点」。三类退化必须被抓到：
 * <ol>
 *   <li>刷新率因数算错（144→不是 120），导致目标间隔与面板不同步；</li>
 *   <li>等待方法本身没兑现（粗睡被 15.6ms 粒度吞掉），误差 p90 超标；</li>
 *   <li>精确等待被错误地用到静止/空闲路径（会常驻自旋）。</li>
 * </ol>
 *
 * <p>全部调用 {@link RenderSchedulerProbe} 转发的生产实现，探针不复刻。
 */
public final class VScheduler {
    private static int pass = 0;
    private static int fail = 0;

    /** A1 的目标：120fps（240Hz 的整数因数）对应的间隔。 */
    static final long TARGET_NS = 8_330_000L;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-SCHEDULER：A1 精确等待与刷新率因数 ===");

        // ---------------- S-1 因数纯函数 ----------------
        check("S-1a 144fps / 240Hz → 120", RenderSchedulerProbe.fpsAlignedToRefresh(144, 240) == 120,
                "得到 " + RenderSchedulerProbe.fpsAlignedToRefresh(144, 240));
        check("S-1b 125fps / 240Hz → 120", RenderSchedulerProbe.fpsAlignedToRefresh(125, 240) == 120,
                "得到 " + RenderSchedulerProbe.fpsAlignedToRefresh(125, 240));
        check("S-1c 60fps / 60Hz → 60", RenderSchedulerProbe.fpsAlignedToRefresh(60, 60) == 60,
                "得到 " + RenderSchedulerProbe.fpsAlignedToRefresh(60, 60));
        check("S-1d 144fps / 刷新率未知 → 原值 144", RenderSchedulerProbe.fpsAlignedToRefresh(144, 0) == 144,
                "得到 " + RenderSchedulerProbe.fpsAlignedToRefresh(144, 0));
        check("S-1e 120fps / 240Hz → 120", RenderSchedulerProbe.fpsAlignedToRefresh(120, 240) == 120,
                "得到 " + RenderSchedulerProbe.fpsAlignedToRefresh(120, 240));

        // ---------------- S-2 等待误差（真实时钟） ----------------
        for (int i = 0; i < 20; i++) {
            RenderSchedulerProbe.awaitUntil(System.nanoTime() + TARGET_NS);
        }
        final int n = 200;
        long[] err = new long[n];
        ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        long cpu0 = mx.getCurrentThreadCpuTime();
        long wall0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            long due = System.nanoTime() + TARGET_NS;
            RenderSchedulerProbe.awaitUntil(due);
            err[i] = System.nanoTime() - due;
        }
        long wallNs = System.nanoTime() - wall0;
        long cpuNs = mx.getCurrentThreadCpuTime() - cpu0;
        long[] sorted = err.clone();
        Arrays.sort(sorted);
        long p50 = sorted[(int) (n * 0.50)];
        long p90 = sorted[(int) (n * 0.90)];
        long p99 = sorted[Math.min(n - 1, (int) (n * 0.99))];
        long max = sorted[n - 1];

        check("S-2 等待误差 p90 < 1.5ms", p90 < 1_500_000L,
                String.format(Locale.ROOT, "p90=%.3fms p99=%.3fms max=%.3fms",
                        p90 / 1e6, p99 / 1e6, max / 1e6));
        System.out.printf(Locale.ROOT,
                "  等待误差：p50=%.3fms p90=%.3fms p99=%.3fms max=%.3fms（目标 %.2fms）%n",
                p50 / 1e6, p90 / 1e6, p99 / 1e6, max / 1e6, TARGET_NS / 1e6);
        System.out.printf(Locale.ROOT,
                "  等待期间 CPU：%.1f%% 单核（cpu=%.0fms / wall=%.0fms）%n",
                cpuNs * 100.0 / Math.max(1, wallNs), cpuNs / 1e6, wallNs / 1e6);

        // ---------------- S-4：144fps / 240fps 档的等待误差与 CPU —— 只打印，不断言 ----------------
        //
        // 【为什么只打印】2026-11-16-fps-240-tier §6 AC-6：4.17ms 已经贴近本机
        // sleep 粒度与环境抖动的量级（VSleep/VSleep2 就是为此时红时绿），
        // 在这里加断言等于让门禁随机变红。本档的取舍由实机对照 + 用户裁决。
        //
        // 【为什么有 6.944ms 这一组】AC-6 原文写「与现有 6.944 ms 那组并排」，
        // 但既有 S-2 用的是 8.333ms（120fps，见 TARGET_NS），并没有 6.944ms 那一组。
        // 为了让 144 / 240 两档真的并排，这里补测 6.944ms。
        //
        // 【测法与 S-2 完全相同】同一生产实现 RenderSchedulerProbe.awaitUntil；
        // 20 次预热 + 200 次采样，误差 = 实际返回时刻 − 目标时刻。
        printWaitStats("144fps 档", 1_000_000_000L / 144, n, mx);
        printWaitStats("240fps 档", 1_000_000_000L / 240, n, mx);

        // ---------------- S-3 非动画路径不得进入精确等待 ----------------
        Path repo = locateRepoRoot();
        check("S-3a 能找到仓库根", repo != null, String.valueOf(repo));
        if (repo != null) {
            String rs = stripComments(Files.readString(
                    repo.resolve("src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java"),
                    StandardCharsets.UTF_8));
            String ca = stripComments(Files.readString(
                    repo.resolve("src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java"),
                    StandardCharsets.UTF_8));
            check("S-3b preciseWait 默认 false（静止/空闲不精确等待）",
                    ca.contains("volatile boolean preciseWait = false;"),
                    "未找到默认 false 的声明");
            check("S-3c RenderScheduler 的精确分支由 precise 控制",
                    rs.contains("if (precise)") && rs.contains("awaitUntil(due)"),
                    "未找到 if (precise) / awaitUntil(due)");
            check("S-3d 精确等待只由动画帧置位（lastFrameActive）",
                    ca.contains("preciseWait = lastFrameActive;"),
                    "未找到 preciseWait = lastFrameActive");
        }

        System.out.printf(Locale.ROOT, "%nRESULT: %d passed, %d failed%n", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    /**
     * 打印某一目标间隔下的等待误差分位与线程 CPU 占比（<b>不做断言</b>）。
     *
     * <p>测法与 S-2 逐字相同：20 次预热吞掉首次调用的类加载/JIT，再采 {@code n} 次，
     * 每次 {@code due = now + targetNs}，误差 = 实际返回时刻 − due。
     * CPU 占比 = 本线程 CPU 时间 ÷ 墙钟时间（单核百分比）。
     *
     * @param label    打印用的档位名（如「240fps 档」）
     * @param targetNs 目标间隔（纳秒）
     * @param n        采样次数
     * @param mx       ThreadMXBean（复用调用方的实例）
     */
    private static void printWaitStats(String label, long targetNs, int n, ThreadMXBean mx)
            throws InterruptedException {
        for (int i = 0; i < 20; i++) {
            RenderSchedulerProbe.awaitUntil(System.nanoTime() + targetNs);
        }
        long[] err = new long[n];
        long cpu0 = mx.getCurrentThreadCpuTime();
        long wall0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            long due = System.nanoTime() + targetNs;
            RenderSchedulerProbe.awaitUntil(due);
            err[i] = System.nanoTime() - due;
        }
        long wallNs = System.nanoTime() - wall0;
        long cpuNs = mx.getCurrentThreadCpuTime() - cpu0;
        long[] sorted = err.clone();
        Arrays.sort(sorted);
        long p50 = sorted[(int) (n * 0.50)];
        long p90 = sorted[(int) (n * 0.90)];
        long p99 = sorted[Math.min(n - 1, (int) (n * 0.99))];
        long max = sorted[n - 1];
        System.out.printf(Locale.ROOT,
                "  %s等待误差：p50=%.3fms p90=%.3fms p99=%.3fms max=%.3fms（目标 %.3fms）%n",
                label, p50 / 1e6, p90 / 1e6, p99 / 1e6, max / 1e6, targetNs / 1e6);
        System.out.printf(Locale.ROOT,
                "  %s等待期间 CPU：%.1f%% 单核（cpu=%.0fms / wall=%.0fms）%n",
                label, cpuNs * 100.0 / Math.max(1, wallNs), cpuNs / 1e6, wallNs / 1e6);
    }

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

    private static String stripComments(String src) {
        StringBuilder out = new StringBuilder(src.length());
        boolean inLine = false;
        boolean inBlock = false;
        boolean inString = false;
        boolean inChar = false;
        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            char nx = (i + 1 < src.length()) ? src.charAt(i + 1) : '\0';
            if (inLine) {
                if (c == '\n') {
                    inLine = false;
                    out.append(c);
                }
                continue;
            }
            if (inBlock) {
                if (c == '*' && nx == '/') {
                    inBlock = false;
                    i++;
                }
                continue;
            }
            if (inString) {
                out.append(c);
                if (c == '\\') {
                    if (i + 1 < src.length()) {
                        out.append(nx);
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
                        out.append(nx);
                        i++;
                    }
                } else if (c == '\'') {
                    inChar = false;
                }
                continue;
            }
            if (c == '/' && nx == '/') {
                inLine = true;
                i++;
                continue;
            }
            if (c == '/' && nx == '*') {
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
