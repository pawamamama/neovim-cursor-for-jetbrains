import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * V-SHORTSNAP —— 短跳前缘锁定（原 C2）改为由 {@code leadingSnap} 开关控制。
 *
 * <p><b>契约变更（2026-11-08），非缺陷</b>：原 C2 用「两次目标变化间隔 &lt; 80ms」
 * 的时间门控决定是否把短跳前缘两角改成 20ms，且不受 UI 控制。现在改为：
 * <ul>
 *   <li><b>开关开</b>：短跳<b>所有</b>输入（单字、慢速、连打）前缘两角都锁定 20ms，
 *       后缘两角保持原梯度；</li>
 *   <li><b>开关关（默认）</b>：短跳四角 = {@code shortAnimationLength × trailFactors}，
 *       逐位不变；</li>
 *   <li><b>跨行</b>：A-like 实验路径不受开关影响；实验关时仍走既有
 *       leadingSnap→前缘 0ms 接线。</li>
 * </ul>
 *
 * <p><b>它抓什么 bug</b>：
 * <ol>
 *   <li>时间门控死灰复燃（慢速输入不锁定）；</li>
 *   <li>开关关闭时仍出现 20ms（默认行为被改）；</li>
 *   <li>锁定漏到后缘 / 漏进 A-like 跨行路径；</li>
 *   <li>时间门控常量以「换个名字」的方式回来。</li>
 * </ol>
 *
 * <p>时长一律由生产 {@link TrailCorner#jump} 计算，探针不复刻公式；
 * 唯一硬编码的期望值是契约本身：{@code 20ms}。
 */
public final class VShortSnap {
    private static int pass = 0;
    private static int fail = 0;

    /** 四角相对位置，顺序与 rank 无关（rank 由调用方传入）。 */
    static final double[][] REL = {
            {-0.5, -0.5}, {0.5, -0.5}, {0.5, 0.5}, {-0.5, 0.5},
    };

    /** 契约值：前缘锁定 20ms（与 A-like 同一常量）。 */
    static final double LOCK_SECONDS = 0.02;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-SHORTSNAP：短跳前缘锁定（leadingSnap 控制，无时间门控）===");

        NeovideConfig cfg = shortCfg();
        double[] off = lengths(cfg, false, 1);
        double[] on = lengths(cfg, true, 1);
        print("关（默认）", off);
        print("开", on);

        double[] golden = new double[4];
        for (int rank = 0; rank < 4; rank++) {
            golden[rank] = cfg.shortAnimationLength * cfg.trailFactors[rank];
        }

        // ---- S-1 关：四角 = 原梯度 ----
        for (int rank = 0; rank < 4; rank++) {
            check(String.format(Locale.ROOT, "S-1 关：rank%d = %.1fms（原梯度）",
                            rank, golden[rank] * 1000),
                    near(off[rank], golden[rank]),
                    String.format(Locale.ROOT, "实际 %.3fms", off[rank] * 1000));
        }

        // ---- S-2 开：前缘两角 20ms，后缘两角原梯度 ----
        int locked = 0;
        boolean trailingSame = true;
        for (int rank = 0; rank < 4; rank++) {
            if (rank >= cfg.trailFactors.length - 2) {
                if (near(on[rank], LOCK_SECONDS)) {
                    locked++;
                }
            } else if (!near(on[rank], golden[rank])) {
                trailingSame = false;
            }
        }
        check("S-2 开：前缘两角 = 20ms，后缘两角保持原梯度",
                locked == 2 && trailingSame,
                "locked=" + locked + " trailingSame=" + trailingSame
                        + " on=" + java.util.Arrays.toString(on));

        // ---- S-3/S-4：慢速输入（间隔 120ms）也必须锁定；关时仍为原梯度 ----
        //
        // 这是「去掉时间门控」的直接证据：原 C2 在 120ms 间隔下必然判定 burst=false。
        double[] onSlow = lengthsWithGap(cfg, true, 1, 120, true);
        double[] offSlow = lengthsWithGap(cfg, false, 1, 120, true);
        int slowLocked = 0;
        for (int rank = cfg.trailFactors.length - 2; rank < 4; rank++) {
            if (near(onSlow[rank], LOCK_SECONDS)) {
                slowLocked++;
            }
        }
        check("S-3 开：慢速（间隔 120ms）前缘两角仍为 20ms（时间门控已删除）",
                slowLocked == 2,
                "onSlow=" + java.util.Arrays.toString(onSlow));
        boolean slowOffStable = true;
        for (int rank = 0; rank < 4; rank++) {
            if (!near(offSlow[rank], golden[rank])) {
                slowOffStable = false;
            }
        }
        check("S-4 关：慢速（间隔 120ms）四角仍为原梯度", slowOffStable,
                "offSlow=" + java.util.Arrays.toString(offSlow));

        // ---- S-5 A-like 跨行：开关不改变时长 ----
        NeovideConfig crossCfg = shortCfg();
        double[] aOff = crossLengths(crossCfg, false, true);
        double[] aOn = crossLengths(crossCfg, true, true);
        check("S-5 A-like 跨行：开 / 关四角时长逐位相同（A-like 不读 leadingSnap）",
                eqArray(aOff, aOn),
                "off=" + java.util.Arrays.toString(aOff)
                        + " on=" + java.util.Arrays.toString(aOn));

        // ---- S-6 实验关的跨行：仍是既有接线（开→前缘 0ms，关→原三档公式）----
        NeovideConfig crossOffCfg = crossCfg();
        crossOffCfg.trailSize = 0.5f;
        double[] plainOff = crossLengths(crossOffCfg, false, false);
        double[] plainOn = crossLengths(crossOffCfg, true, false);
        int zeroCount = 0;
        boolean plainTrailingSame = true;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(plainOn[i]) < 1e-9) {
                zeroCount++;
            } else if (!near(plainOn[i], plainOff[i])) {
                plainTrailingSame = false;
            }
        }
        check("S-6 跨行（实验关）：开→前缘 0ms、后缘不变；关→原公式",
                zeroCount == 2 && plainTrailingSame,
                "on=" + java.util.Arrays.toString(plainOn)
                        + " off=" + java.util.Arrays.toString(plainOff));

        // ---- S-7/S-8 源码：时间门控必须消失，短跳分支必须读 leadingSnap ----
        String spring = stripComments(src("ui/SpringTrail.java"));
        String trail = stripComments(src("core/TrailCorner.java"));
        boolean gateGone = !spring.contains("BURST_WINDOW_NS")
                && !spring.contains("BURST_SNAP_ENABLED")
                && !spring.contains("lastJumpNanos")
                && !spring.contains("setBurstSnap")
                && !trail.contains("burstSnap");
        check("S-7 时间门控常量与 burstSnap 接口已全部删除", gateGone,
                "SpringTrail/TrailCorner 中仍有残留");

        String shortBranch = slice(trail, "if (isShortJump) {",
                "} else if (crossShapeExperiment) {");
        boolean readsSwitch = !shortBranch.isEmpty()
                && shortBranch.contains("leadingSnap")
                && shortBranch.contains("A_LIKE_LEADING_ANIMATION_LENGTH");
        check("S-8 短跳分支读 leadingSnap 并用 20ms 常量", readsSwitch,
                shortBranch.isEmpty() ? "短跳分支切片失败" : "len=" + shortBranch.length());

        System.out.printf(Locale.ROOT, "%nRESULT: %d passed, %d failed%n", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    /**
     * 驱动一次「跨行 / 大跨度」移动：先把四角摆到起点，再做水平右移 12px。
     *
     * <p>水平移动让前缘两个角的对齐度为 ±0.707（&gt; 0.5），0ms 与 A-like 分支
     * 才有机会生效；直接用零位移的 jump 会因对齐度不足而永远走普通三档公式。
     */
    static double[] crossLengths(NeovideConfig cfg, boolean snap, boolean experiment) {
        double[] out = new double[4];
        for (int rank = 0; rank < 4; rank++) {
            TrailCorner corner = new TrailCorner(REL[rank][0], REL[rank][1], cfg);
            corner.setCrossShapeExperiment(experiment);
            corner.setLeadingSnap(snap);
            corner.setCharsMoved(Integer.MAX_VALUE);
            corner.snapTo(2.0, 32.0, 100.0, 100.0);
            corner.jump(2.0, 32.0, 112.0, 100.0, rank);
            out[rank] = corner.animationLengthForProbe();
        }
        return out;
    }

    private static NeovideConfig shortCfg() {
        NeovideConfig cfg = new NeovideConfig();
        cfg.shortAnimationLength = 0.11f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(2.0f, 0.2f, 100f);
        return cfg;
    }

    private static NeovideConfig crossCfg() {
        NeovideConfig cfg = shortCfg();
        cfg.animationLength = 0.1f;
        return cfg;
    }

    /**
     * 用生产 {@code jump} 读四角实际时长。
     *
     * <p>第一次 jump 只建立目标；{@code update()} 把 previousDest 同步到该目标
     * （生产里也是每帧 update 后同步）。第二次同位置 jump 的 delta=0，
     * 才会进入短跳判定。
     */
    static double[] lengths(NeovideConfig cfg, boolean snap, int charsMoved) {
        return lengthsWithGap(cfg, snap, charsMoved, 0, true);
    }

    /** 同上，但在两次 jump 之间真实等待 {@code gapMs}（用于证明无时间门控）。 */
    static double[] lengthsWithGap(NeovideConfig cfg, boolean snap, int charsMoved,
                                   long gapMs, boolean experiment) {
        double[] out = new double[4];
        for (int rank = 0; rank < 4; rank++) {
            TrailCorner corner = new TrailCorner(REL[rank][0], REL[rank][1], cfg);
            corner.setCrossShapeExperiment(experiment);
            corner.setCharsMoved(charsMoved);
            corner.setLeadingSnap(snap);
            corner.jump(2.0, 32.0, 0.0, 0.0, rank);
            corner.update(2.0, 32.0, 0.0, 0.0, 0.008, false);
            if (gapMs > 0) {
                try {
                    Thread.sleep(gapMs);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            corner.jump(2.0, 32.0, 0.0, 0.0, rank);
            out[rank] = corner.animationLengthForProbe();
        }
        return out;
    }

    private static boolean near(double a, double b) {
        // 生产时长由 float 常数派生（shortAnimationLength / trailFactors 都是 float），
        // 1e-9 会把 float→double 的舍入误差误判成差异；1e-6 与旧探针口径一致。
        return Math.abs(a - b) < 1e-6;
    }

    private static boolean eqArray(double[] a, double[] b) {
        if (a == null || b == null || a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (!near(a[i], b[i])) {
                return false;
            }
        }
        return true;
    }

    private static String slice(String text, String start, String end) {
        int i = text.indexOf(start);
        if (i < 0) {
            return "";
        }
        int j = text.indexOf(end, i + start.length());
        return j < 0 ? "" : text.substring(i, j);
    }

    private static String src(String rel) {
        try {
            Path root = repoRoot();
            return new String(Files.readAllBytes(root.resolve(
                    "src/main/java/com/github/yyyolo7a79/neovidecursor/" + rel)),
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

    private static String stripComments(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    private static void print(String label, double[] v) {
        System.out.printf(Locale.ROOT, "  %s：%.1f / %.1f / %.1f / %.1f ms%n",
                label, v[0] * 1000, v[1] * 1000, v[2] * 1000, v[3] * 1000);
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
