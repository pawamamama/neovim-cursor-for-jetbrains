import com.github.yyyolo7a79.neovidecursor.core.DampedSpring;
import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * V-FOCUS-SNAP —— 切窗口回来后第一次目标变化直接归位。
 *
 * <p><b>它抓什么 bug</b>：实机日志显示「切到别的窗口 &gt;1s 再切回」时，平台会把光标
 * 恢复到新位置（vp 4:3 → 6:56，x 48 → 896）。四角仍停在旧位置，若按动画路径播放，
 * 拖尾会横扫约 130ms —— 用户报的「回来第一次回收变慢」。
 *
 * <p><b>契约</b>：
 * <ul>
 *   <li>焦点丢失 → 获得后，<b>第一次</b>目标变化直接吸附（四角到位、速度清零、不播动画）；</li>
 *   <li>没丢过焦点：任何目标变化都不吸附；</li>
 *   <li>归位机会只消费一次；目标没变时不消费；重复获得焦点不叠加；</li>
 *   <li>连续正常移动（无焦点事件）永不归位 —— 正常大跳仍播动画。</li>
 * </ul>
 *
 * <p>状态机是生产类 {@link CaretAnimator.FocusSnapState}（纯逻辑，探针直接驱动）；
 * 归位行为用生产 {@code SpringTrail.snapToTarget(...)} 实测，探针不复刻算法。
 */
public final class VFocusSnap {
    private static int pass = 0;
    private static int fail = 0;

    private static final double W = 2.0;
    private static final double H = 32.0;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-FOCUS-SNAP：焦点回来后首次目标变化直接归位 ===");
        V0Env.install();

        stateMachine();
        trailBehavior();
        sourceWiring();

        System.out.printf("%nRESULT: %d passed, %d failed%n", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    // ==================== A. 状态机 ====================

    private static void stateMachine() {
        CaretAnimator.FocusSnapState s = new CaretAnimator.FocusSnapState();
        check("F-1 初始状态：无待归位、不吸附", !s.snapPending() && !s.shouldSnap(true),
                "pending=" + s.snapPending());

        s.onFocusGained();
        check("F-2 只获得焦点（没丢过）→ 不归位",
                !s.snapPending() && !s.shouldSnap(true),
                "pending=" + s.snapPending());

        s.onFocusLost();
        s.onFocusGained();
        check("F-3 丢焦点 → 获得 → 有待归位机会", s.snapPending(),
                "pending=" + s.snapPending());

        check("F-4 目标没变时不消费机会（shouldSnap(false)=false 且 pending 保留）",
                !s.shouldSnap(false) && s.snapPending(),
                "shouldSnap(false)=" + s.shouldSnap(false) + " pending=" + s.snapPending());

        check("F-5 目标变了 → 应归位", s.shouldSnap(true),
                "shouldSnap(true)=" + s.shouldSnap(true));

        boolean first = s.consume();
        boolean second = s.consume();
        check("F-6 只归位一次：consume 第二次返回 false", first && !second && !s.snapPending(),
                "first=" + first + " second=" + second);

        s.onFocusLost();
        s.onFocusGained();
        check("F-7 再次丢焦点 → 获得，可以再次归位", s.snapPending(),
                "pending=" + s.snapPending());
        s.consume();

        s.onFocusGained();
        check("F-8 重复 focusGained 不叠加（一次消费后即空）",
                !s.snapPending(), "pending=" + s.snapPending());

        CaretAnimator.FocusSnapState normal = new CaretAnimator.FocusSnapState();
        boolean everSnap = false;
        for (int i = 0; i < 30; i++) {
            everSnap |= normal.shouldSnap(true);
        }
        check("F-9 无焦点事件时连续 30 次目标变化都不归位", !everSnap,
                "everSnap=" + everSnap);

        CaretAnimator.FocusSnapState stuck = new CaretAnimator.FocusSnapState();
        stuck.onFocusLost();
        stuck.onFocusGained();
        boolean consumedOnNoChange = stuck.shouldSnap(false);
        check("F-10 目标一直不变时机会不被空帧吃掉（仍待命）",
                !consumedOnNoChange && stuck.snapPending(),
                "pending=" + stuck.snapPending());
    }

    // ==================== B. 生产 SpringTrail 的归位行为 ====================

    private static void trailBehavior() throws Exception {
        // ---- F-11/12/13：归位 = 四角到位 + 速度清零 + 不再动画 ----
        Object trail = newTrail();
        setTarget(trail, 100.0, 100.0);
        update(trail, 0.008);
        snapTo(trail, 900.0, 300.0);

        TrailCorner[] corners = corners(trail);
        double maxDelta = 0.0;
        double maxVelocity = 0.0;
        for (TrailCorner c : corners) {
            double ex = (double) invoke(c, "destX", 900.0, W);
            double ey = (double) invoke(c, "destY", 300.0, H);
            maxDelta = Math.max(maxDelta, Math.max(
                    Math.abs(c.getCurrentX() - ex), Math.abs(c.getCurrentY() - ey)));
            maxVelocity = Math.max(maxVelocity, Math.max(
                    Math.abs(springVelocity(c, "springX")),
                    Math.abs(springVelocity(c, "springY"))));
        }
        check("F-11 归位后四角逐位在目标位置", maxDelta < 1e-9,
                "maxDelta=" + maxDelta);
        check("F-12 归位后弹簧速度清零", maxVelocity < 1e-9,
                "maxVelocity=" + maxVelocity);
        check("F-13 归位后不再有动画（update 返回 false）", !update(trail, 0.008),
                "update=true 表示还在动");

        // ---- F-14：没有焦点事件时，大跳仍播动画 ----
        Object normal = newTrail();
        setTarget(normal, 100.0, 100.0);
        update(normal, 0.008);
        setTarget(normal, 900.0, 300.0);
        boolean animating = update(normal, 0.008);
        TrailCorner firstCorner = corners(normal)[0];
        double ex = (double) invoke(firstCorner, "destX", 900.0, W);
        check("F-14 正常大跳仍播动画（update=true 且未到目标）",
                animating && Math.abs(firstCorner.getCurrentX() - ex) > 1e-6,
                "animating=" + animating + " dx=" + Math.abs(firstCorner.getCurrentX() - ex));
    }

    // ==================== C. 源码接线 ====================

    private static void sourceWiring() {
        String anim = stripComments(src("ui/CaretAnimator.java"));
        check("F-15 content 已挂 FocusListener",
                anim.contains("addFocusListener(focusListener)"), "未找到注册调用");
        check("F-16 目标下发点接上状态机（shouldSnap + targetDiffers）",
                anim.contains("focusSnap.shouldSnap(targetDiffers)")
                        && anim.contains("trail.targetDiffers(cx, cy, w, h)"),
                "未找到 shouldSnap/targetDiffers 接线");
        check("F-17 归位调用存在（trail.snapToTarget(cx, cy, w, h)）",
                anim.contains("trail.snapToTarget(cx, cy, w, h)"),
                "未找到归位调用 —— 删掉它本轮修复就失效");
        check("F-18 消费只在确实归位后发生（snappedAny → consume）",
                anim.contains("if (snappedAny)") && anim.contains("focusSnap.consume()"),
                "未找到一次性消费");

        String springTrail = stripComments(src("ui/SpringTrail.java"));
        check("F-19 SpringTrail 提供 targetDiffers 与归位重载",
                springTrail.contains("boolean targetDiffers(")
                        && springTrail.contains("void snapToTarget(double cx"),
                "未找到 targetDiffers / snapToTarget(double…)");
        check("F-20 归位重载会更新目标并置 initialized",
                springTrail.contains("void snapToTarget(double cx")
                        && springTrail.contains("initialized = true;"),
                "归位重载实现缺失");
    }

    // ==================== 生产反射驱动 ====================

    private static Object newTrail() throws Exception {
        Class<?> c = Class.forName("com.github.yyyolo7a79.neovidecursor.ui.SpringTrail");
        Constructor<?> ctor = c.getDeclaredConstructor(NeovideConfig.class);
        ctor.setAccessible(true);
        return ctor.newInstance(new NeovideConfig());
    }

    private static void setTarget(Object trail, double cx, double cy) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("setTarget",
                double.class, double.class, double.class, double.class);
        m.setAccessible(true);
        m.invoke(trail, cx, cy, W, H);
    }

    private static void snapTo(Object trail, double cx, double cy) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("snapToTarget",
                double.class, double.class, double.class, double.class);
        m.setAccessible(true);
        m.invoke(trail, cx, cy, W, H);
    }

    private static boolean update(Object trail, double dt) throws Exception {
        Method m = trail.getClass().getDeclaredMethod("update", double.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(trail, dt);
    }

    private static TrailCorner[] corners(Object trail) throws Exception {
        Field f = trail.getClass().getDeclaredField("corners");
        f.setAccessible(true);
        return (TrailCorner[]) f.get(trail);
    }

    private static Object invoke(Object target, String name, double a, double b) throws Exception {
        Method m = target.getClass().getDeclaredMethod(name, double.class, double.class);
        m.setAccessible(true);
        return m.invoke(target, a, b);
    }

    private static double springVelocity(TrailCorner corner, String field) throws Exception {
        Field f = TrailCorner.class.getDeclaredField(field);
        f.setAccessible(true);
        DampedSpring spring = (DampedSpring) f.get(corner);
        return spring.getVelocityForProbe();
    }

    // ==================== 源码读取 ====================

    private static String src(String rel) {
        try {
            return new String(Files.readAllBytes(repoRoot().resolve(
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
