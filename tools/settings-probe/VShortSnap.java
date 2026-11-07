import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;

import java.lang.reflect.Field;
import java.util.Locale;

/**
 * V-SHORTSNAP —— C2 时间门控的守门断言。
 *
 * <p><b>抓什么 bug</b>：C2 只在「快速连发」时把短跳前缘两角改成 20ms。三类退化必须被抓到：
 * <ol>
 *   <li>慢速单键也被吸附（用户觉得舒服的 110/95/76/64 被改掉）；</li>
 *   <li>burst 时后缘角也被改（梯度丢失）；</li>
 *   <li>跨行分支被误改（A-like 20ms 与 C2 的 20ms 混线）。</li>
 * </ol>
 *
 * <p>用生产 {@link TrailCorner#jump} 与 {@link NeovideCursorSettings#deriveTrailFactors}
 * 计算期望，探针不复刻时长公式。
 */
public final class VShortSnap {
    private static int pass = 0;
    private static int fail = 0;

    /** 四角相对位置，顺序与 TrailCorner 的 rank 无关（rank 由调用方传入）。 */
    static final double[][] REL = {
            {-0.5, -0.5}, {0.5, -0.5}, {0.5, 0.5}, {-0.5, 0.5},
    };

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-SHORTSNAP：C2 时间门控 ===");

        NeovideConfig cfg = new NeovideConfig();
        cfg.shortAnimationLength = 0.11f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(2.0f, 0.2f, 100f);

        double[] slow = lengths(cfg, false, 1);
        double[] burst = lengths(cfg, true, 1);
        print("慢速（burst=false）", slow);
        print("burst（间隔 <80ms）", burst);

        // ---- Q-1 慢速：四角 = shortAnimationLength × trailFactors[rank] ----
        for (int rank = 0; rank < 4; rank++) {
            double expected = cfg.shortAnimationLength * cfg.trailFactors[rank];
            check(String.format(Locale.ROOT, "Q-1 慢速 rank%d = %.1fms（原梯度不变）", rank, expected * 1000),
                    Math.abs(slow[rank] - expected) < 1e-6,
                    String.format(Locale.ROOT, "实际 %.3fms", slow[rank] * 1000));
        }

        // ---- Q-2 burst：前缘两角 20ms，后缘两角不变 ----
        for (int rank = 0; rank < 2; rank++) {
            check(String.format(Locale.ROOT, "Q-2a burst 后缘 rank%d 不变", rank),
                    Math.abs(burst[rank] - slow[rank]) < 1e-6,
                    String.format(Locale.ROOT, "burst=%.3fms slow=%.3fms",
                            burst[rank] * 1000, slow[rank] * 1000));
        }
        for (int rank = 2; rank < 4; rank++) {
            check(String.format(Locale.ROOT, "Q-2b burst 前缘 rank%d = 20ms", rank),
                    Math.abs(burst[rank] - 0.02) < 1e-6,
                    String.format(Locale.ROOT, "实际 %.3fms", burst[rank] * 1000));
        }

        // ---- Q-3 跨行：burst 开关不改变时长 ----
        double[] crossOff = lengths(cfg, false, Integer.MAX_VALUE);
        double[] crossOn = lengths(cfg, true, Integer.MAX_VALUE);
        boolean crossSame = true;
        for (int rank = 0; rank < 4; rank++) {
            if (Math.abs(crossOff[rank] - crossOn[rank]) > 1e-6) {
                crossSame = false;
            }
        }
        print("跨行（burst=false）", crossOff);
        print("跨行（burst=true） ", crossOn);
        check("Q-3 跨行分支不受 burst 影响（四角逐位相同）", crossSame,
                crossSame ? "逐位相同" : "出现差异");

        // ---- Q-4 关闭时逐位等于慢速 ----
        boolean offSame = true;
        for (int rank = 0; rank < 4; rank++) {
            if (Math.abs(slow[rank] - cfg.shortAnimationLength * cfg.trailFactors[rank]) > 1e-6) {
                offSame = false;
            }
        }
        check("Q-4 burstSnap=false 时与改动前逐位相同", offSame, offSame ? "逐位相同" : "出现差异");

        // ---- Q-5 时间窗与总开关（SpringTrail 包内常量，反射读值） ----
        Class<?> st = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Field window = st.getDeclaredField("BURST_WINDOW_NS");
        window.setAccessible(true);
        long windowNs = window.getLong(null);
        check("Q-5a burst 窗口 = 80ms", windowNs == 80_000_000L,
                String.format(Locale.ROOT, "%.0f ms", windowNs / 1e6));

        Field enabled = st.getDeclaredField("BURST_SNAP_ENABLED");
        enabled.setAccessible(true);
        boolean defaultEnabled = enabled.getBoolean(null);
        check("Q-5b 默认开启（jar 里默认开，属性可关）", defaultEnabled,
                "BURST_SNAP_ENABLED=" + defaultEnabled);

        System.out.printf(Locale.ROOT, "%nRESULT: %d passed, %d failed%n", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    /** 用生产 jump 读四角实际时长；每次用新角点，避免历史状态污染。 */
    static double[] lengths(NeovideConfig cfg, boolean burst, int charsMoved) {
        double[] out = new double[4];
        for (int rank = 0; rank < 4; rank++) {
            TrailCorner corner = new TrailCorner(REL[rank][0], REL[rank][1], cfg);
            corner.setCrossShapeExperiment(true);
            corner.setCharsMoved(charsMoved);
            corner.setBurstSnap(burst);
            // 第一次 jump 只建立目标；update() 把 previousDest 同步到该目标
            // （生产里也是每帧 update 后同步）。第二次同位置 jump 的 delta=0，
            // 才会进入短跳判定。
            corner.jump(2.0, 32.0, 0.0, 0.0, rank);
            corner.update(2.0, 32.0, 0.0, 0.0, 0.008, false);
            corner.jump(2.0, 32.0, 0.0, 0.0, rank);
            out[rank] = corner.animationLengthForProbe();
        }
        return out;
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
