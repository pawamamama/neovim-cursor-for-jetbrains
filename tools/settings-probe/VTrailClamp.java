import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * V-TRAIL-CLAMP —— 最大拉伸系数对齐上游 100 的守门（2026-11-17，阶段 D / X2）。
 *
 * <p><b>它抓什么 bug</b>：本项目钳制系数曾是 60（config.maxTrailDistanceFactor），
 * 真上游是 100（neovide-cursor.js:58）。超大跳（跨屏 / 大文件跳转）时本项目的
 * 拖尾被压到 max(w,h)×60，上游能到 ×100 —— L1 场景实测差 391px。
 *
 * <p>断言：
 * <ul>
 *   <li>TC-1 常量 = 100；</li>
 *   <li>TC-2 L1 大跳下弹簧位移上限 = max(w,h)×100 = 2000px（钳后位移精确 2000）；</li>
 *   <li>TC-3 config.maxTrailDistanceFactor 改成任何值都不影响钳制（字段已无消费者）；</li>
 *   <li>TC-4 普通 Enter（跨 1 行）与拖选（跨 20 行）不触发钳制：
 *       config 系数 60 与 100 两种取值下四角逐位相同；</li>
 *   <li>TC-5 paint 外推与 tick 用同一个上限（extrapolatedX 同样夹到 2000）。</li>
 * </ul>
 *
 * <p><b>变异测试</b>（REPORT 记录；审查 H-2 修正过措辞）：
 * <ul>
 *   <li>M3 常量改回 60 → TC-1/TC-2/TC-3 红（TC-5 不会红：tick 与外推读同一个
 *       lastMaxDistance，常量整体变化两侧一起变，恒等式仍成立 —— 这是数学事实）；</li>
 *   <li>M4 外推侧钳制单独改坏（clampPosition 不夹）→ <b>TC-5b</b> 红
 *       （速度向外构造原始外推位移 3920 > 2000，不夹则 extrapolatedX ≈ −3821）。
 *       注意 TC-5a（dt=0 恒等式）对 M4 同样恒真 —— tick 已把 position 夹过，
 *       dt=0 外推读的就是夹后的值；守 M4 的只有 TC-5b。</li>
 * </ul>
 * 探针驱动生产 SpringTrail / TrailCorner，不复刻弹簧与钳制算法。
 */
public final class VTrailClamp {

    private static int pass;
    private static int fail;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-TRAIL-CLAMP：拉伸上限对齐上游 100（TC-1..TC-5）===");
        tc1();
        tc2();
        tc3();
        tc4();
        tc5();
        finish();
    }

    private static void tc1() {
        check("TC-1a 常量 = 100（上游 neovide-cursor.js:58）",
                TrailCorner.UPSTREAM_MAX_TRAIL_DISTANCE_FACTOR == 100.0,
                "factor=" + TrailCorner.UPSTREAM_MAX_TRAIL_DISTANCE_FACTOR);
    }

    /** L1：2×20 光标横向大跳，弹簧位移必然超过 2000px 上限。 */
    private static void tc2() {
        NeovideConfig cfg = config();
        TrailCorner corner = new TrailCorner(-0.5, -0.5, cfg);
        corner.placeAt(-5000, 100);
        corner.setCharsMoved(Integer.MAX_VALUE);
        corner.setCrossShapeExperiment(true);
        corner.jump(2, 20, 100, 110, 0);
        corner.update(2, 20, 100, 110, 1.0 / 240, false);
        // 目标 x = 100 − 1 = 99；钳后位移 ≤ 2000 → currentX ≥ 99 − 2000 = −1901
        double offset = 99 - corner.getCurrentX();
        check("TC-2a L1 钳制上限 = max(w,h)×100 = 2000px（位移精确夹到 2000）",
                Math.abs(offset - 2000.0) < 1e-6,
                "offset=" + offset + " currentX=" + corner.getCurrentX());
    }

    private static void tc3() {
        NeovideConfig cfg = config();
        cfg.maxTrailDistanceFactor = 1f;    // 若 update 还读 config，位移会被夹到 20px
        TrailCorner corner = new TrailCorner(-0.5, -0.5, cfg);
        corner.placeAt(-5000, 100);
        corner.setCharsMoved(Integer.MAX_VALUE);
        corner.setCrossShapeExperiment(true);
        corner.jump(2, 20, 100, 110, 0);
        corner.update(2, 20, 100, 110, 1.0 / 240, false);
        double offset = 99 - corner.getCurrentX();
        check("TC-3a config.maxTrailDistanceFactor=1 不影响钳制（字段已无行为消费者）",
                Math.abs(offset - 2000.0) < 1e-6,
                "offset=" + offset);
    }

    /**
     * 普通 Enter / 拖选不触发钳制。
     *
     * <p><b>审查修正（santa-method 复核 C，2026-11-17）</b>：原断言「config 系数
     * 60 vs 100 两臂逐位相同」是恒真 —— config.maxTrailDistanceFactor 已无消费者，
     * 两臂跑同一份代码，任何变异都抓不红。现改为直接断言<b>全程弹簧位移严格小于
     * 旧上限 1200px</b>：这才是「钳制系数 60→100 不改变这些场景」的真实前提。
     * 变异（常量改成 1 → 上限 20px）必红。
     */
    private static void tc4() throws Exception {
        // 位移上限断言：Enter/拖选的自然位移远小于旧上限 1200（钳制不触发的前提）。
        double maxCross = maxOffset(runCross(100f), 400, 300, 232, 320);
        check("TC-4a 跨 1 行 Enter：全程位移 < 旧上限 1200px（钳制不触发）",
                maxCross < 1200.0, "maxOffset=" + maxCross);
        double maxDrag = maxDragOffset();
        check("TC-4b 拖选跨 20 行：全程位移 < 旧上限 1200px（钳制不触发）",
                maxDrag < 1200.0, "maxOffset=" + maxDrag);
        // 金表比对（可证伪核心）：Enter/拖选的自然位移峰值必须显著大于光标尺寸
        // （20px）—— 这是「轨迹真的在拉伸」的证据。配合 TC-4a/b 的「峰值 < 1200」，
        // 得到 20 < 峰值 < 1200：钳制上限在 [1200, 2000] 区间内任何取值都不介入，
        // 而常量被改小（如 1 → 上限 20px）时峰值被压到 ≤ 20×√2 ≈ 28.3 以下……
        // 注意 28.3 > 20，所以阈值取 40px：正常 Enter 峰值 167 / 拖选 104 都远超 40，
        // 常量=1 时峰值 28.1/28.3 < 40 → 必红。
        check("TC-4c Enter 自然位移峰值 > 40px（钳制未把拉伸压扁）",
                maxCross > 40.0, "maxOffset=" + maxCross);
        check("TC-4d 拖选自然位移峰值 > 40px（钳制未把拉伸压扁）",
                maxDrag > 40.0, "maxOffset=" + maxDrag);
    }

    /** Enter 场景四角相对目标的最大偏移（目标取 jump 后的 232,320）。 */
    private static double maxOffset(double[] coords, double cx0, double cy0,
                                    double cx1, double cy1) {
        double max = 0;
        for (int i = 0; i < coords.length; i += 8) {
            for (int k = 0; k < 4; k++) {
                double relX = (k == 0 || k == 3) ? -0.5 : 0.5;
                double relY = (k < 2) ? -0.5 : 0.5;
                double dx = coords[i + k * 2] - (cx1 + relX * 2);
                double dy = coords[i + k * 2 + 1] - (cy1 + relY * 20);
                max = Math.max(max, Math.hypot(dx, dy));
            }
        }
        return max;
    }

    /** 拖选场景：逐帧读生产弹簧位移（getOffsetMagnitude），取全程最大。 */
    private static double maxDragOffset() throws Exception {
        Object trail = newTrail(100f);
        setTarget(trail, 400, 300, 2, 20);
        java.util.Random r = new java.util.Random(20261117L);
        double max = 0;
        for (int i = 0; i < 120; i++) {
            if (i < 72) {
                double line = (i + 1) * (20.0 / 72.0);
                double col = 20 + (r.nextInt(7) - 3);
                applyChars(trail, Integer.MAX_VALUE);
                setTarget(trail, 200 + col * 8 + 1, 200 + line * 20 + 10, 2, 20);
            }
            update(trail, 1.0 / 240);
            for (TrailCorner c : cornersOf(trail)) {
                max = Math.max(max, c.getOffsetMagnitude());
            }
        }
        return max;
    }

    private static TrailCorner[] cornersOf(Object trail) throws Exception {
        Field f = trail.getClass().getDeclaredField("corners");
        f.setAccessible(true);
        return (TrailCorner[]) f.get(trail);
    }

    private static void tc5() {
        NeovideConfig cfg = config();
        TrailCorner corner = new TrailCorner(-0.5, -0.5, cfg);
        corner.placeAt(-5000, 100);
        corner.setCharsMoved(Integer.MAX_VALUE);
        corner.setCrossShapeExperiment(true);
        corner.jump(2, 20, 100, 110, 0);
        corner.update(2, 20, 100, 110, 1.0 / 240, false);
        double ex = corner.extrapolatedX(0);
        check("TC-5a paint 外推与 tick 同一个钳制上限",
                Math.abs(ex - corner.getCurrentX()) < 1e-9,
                "extrapolatedX(0)=" + ex + " currentX=" + corner.getCurrentX());
        // TC-5b（审查 H-2 补强）：dt=0 的恒等式在「两侧一起不钳制」时也成立，
        // 单靠 TC-5a 抓不住；小 dt 外推又天然落在上限内。构造「速度向外」的弹簧：
        // 位移已夹在 2000、velocity 为负（远离目标）→ 短 dt 外推的原始位移 > 2000，
        // 外推侧必须仍夹在 2000（extrapolatedX = 99 − 2000 = −1901）。
        // 外推钳制被删时原始位移 ≈ 2000 + |v|×dt > 2000 → 本断言红。
        try {
            java.lang.reflect.Field sf = TrailCorner.class.getDeclaredField("springX");
            sf.setAccessible(true);
            com.github.yyyolo7a79.neovidecursor.core.DampedSpring sx =
                    (com.github.yyyolo7a79.neovidecursor.core.DampedSpring) sf.get(corner);
            // 闭式解 (a+b·dt)·e^(−o·dt)：a=2000、v=−2e6、o=4/0.1=40（jump 后时长 0.1）。
            // dt=0.001：b=2000×40−2e6=−1.92e6，(2000−1920)×e^−0.04≈76.9 —— 不行，
            // 必须让 a+b·dt 为正且放大：取 v=+2e6（速度指向目标反方向即位移增大方向），
            // b=80000+2e6=2.08e6，dt=0.001 → (2000+2080)×e^−0.04≈3920 > 2000。
            // 钳制必须夹回 2000（extrapolatedX = 99 − 2000 = −1901）。
            sx.setVelocityForProbe(2_000_000.0);
            double exOut = corner.extrapolatedX(0.001);
            check("TC-5b 外推原始位移超上限时仍夹在 2000（外推侧钳制独立守门）",
                    Math.abs(exOut - (-1901.0)) < 1e-6,
                    "extrapolatedX(0.001)=" + exOut);
        } catch (ReflectiveOperationException e) {
            check("TC-5b 反射取 springX 失败", false, e.toString());
        }
    }

    // ==================== 生产驱动 ====================

    private static NeovideConfig config() {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.13f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
        return cfg;
    }

    /** 跨 1 行 Enter（C1 形状），返回 60 帧四角坐标序列。 */
    private static double[] runCross(float factor) throws Exception {
        Object trail = newTrail(factor);
        setTarget(trail, 400, 300, 2, 20);
        applyChars(trail, Integer.MAX_VALUE);
        setTarget(trail, 232, 320, 2, 20);
        return sample(trail, 60);
    }

    /** 拖选：每帧向下 0.28 行 + 列抖动（G1 形状，确定性种子），返回坐标序列。 */
    private static double[] runDrag(float factor) throws Exception {
        Object trail = newTrail(factor);
        setTarget(trail, 400, 300, 2, 20);
        java.util.List<Double> all = new java.util.ArrayList<>();
        java.util.Random r = new java.util.Random(20261117L);
        for (int i = 0; i < 120; i++) {
            if (i < 72) {
                double line = (i + 1) * (20.0 / 72.0);
                double col = 20 + (r.nextInt(7) - 3);
                applyChars(trail, Integer.MAX_VALUE);
                setTarget(trail, 200 + col * 8 + 1, 200 + line * 20 + 10, 2, 20);
            }
            update(trail, 1.0 / 240);
            for (double v : coords(trail)) {
                all.add(v);
            }
        }
        double[] out = new double[all.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = all.get(i);
        }
        return out;
    }

    private static double[] sample(Object trail, int frames) throws Exception {
        double[] out = new double[frames * 8];
        for (int i = 0; i < frames; i++) {
            update(trail, 1.0 / 240);
            System.arraycopy(coords(trail), 0, out, i * 8, 8);
        }
        return out;
    }

    private static Object newTrail(float factor) throws Exception {
        NeovideConfig cfg = config();
        cfg.maxTrailDistanceFactor = factor;
        Class<?> st = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Constructor<?> ctor = st.getDeclaredConstructor(NeovideConfig.class);
        ctor.setAccessible(true);
        Object trail = ctor.newInstance(cfg);
        Method setExp = st.getDeclaredMethod("setCrossShapeExperiment", boolean.class);
        setExp.setAccessible(true);
        setExp.invoke(trail, true);
        return trail;
    }

    private static void setTarget(Object trail, double cx, double cy, double w, double h)
            throws Exception {
        Method m = trail.getClass().getDeclaredMethod("setTarget",
                double.class, double.class, double.class, double.class);
        m.setAccessible(true);
        m.invoke(trail, cx, cy, w, h);
    }

    private static void applyChars(Object trail, int chars) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("applyCharsMoved", int.class);
        m.setAccessible(true);
        m.invoke(trail, chars);
    }

    private static void update(Object trail, double dt) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("update", double.class);
        m.setAccessible(true);
        m.invoke(trail, dt);
    }

    private static double[] coords(Object trail) throws Exception {
        Field f = trail.getClass().getDeclaredField("corners");
        f.setAccessible(true);
        TrailCorner[] corners = (TrailCorner[]) f.get(trail);
        double[] out = new double[8];
        for (int i = 0; i < 4; i++) {
            out[i * 2] = corners[i].getCurrentX();
            out[i * 2 + 1] = corners[i].getCurrentY();
        }
        return out;
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("  PASS  " + name + "   [" + detail + "]");
        } else {
            fail++;
            System.out.println("  FAIL  " + name + "   [" + detail + "]");
        }
    }

    private static void finish() {
        System.out.printf(Locale.ROOT, "%n=== V-TRAIL-CLAMP 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-TRAIL-CLAMP RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-TRAIL-CLAMP RESULT: ALL PASS");
    }
}