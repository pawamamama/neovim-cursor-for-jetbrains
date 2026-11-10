import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator;
import com.github.yyyolo7a79.neovidecursor.ui.settings.AnimationPreview;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * V-FOCUS-SNAP —— 焦点回来后的强制活跃档（吸附分支已删）。
 *
 * <p><b>契约变更（2026-11-10），非缺陷</b>：0.9.147 曾在「焦点回来后第一帧」把四角
 * 直接吸附到新目标（跳过动画）。用户实机报「鼠标点击第一次没有动画」——
 * 吸附的定义就是跳过动画，这正是它的根因。用户拍板「只删吸附」
 * （{@code docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md} §3），
 * 保留与吸附无关的「强制活跃档」（解决的是另一个问题：animator 停在空闲档时
 * 物理步长却按固定节奏推进，墙钟变慢）。
 *
 * <p>本探针随之删掉只测「吸附」的那些断言
 * （{@code snapPending} / {@code shouldSnap} / {@code lostSinceSnapForProbe} /
 * {@code SpringTrail.targetDiffers} / {@code SpringTrail.snapToTarget(double,...)}
 * 均已从生产代码删除），只保留「强制活跃档」与「正常动画路径」两组契约。
 *
 * <p>状态机是生产类 {@link CaretAnimator.FocusSnapState}（纯逻辑，探针直接驱动）。
 */
public final class VFocusSnap {
    private static int pass = 0;
    private static int fail = 0;

    private static final double W = 2.0;
    private static final double H = 32.0;

    public static void main(String[] args) throws Exception {
        System.out.println("=== V-FOCUS-SNAP：焦点归位（吸附已删，只留强制活跃档）===");
        V0Env.install();

        activeTier();
        trailBehavior();
        sourceWiring();
        previewResync();

        System.out.printf("%nRESULT: %d passed, %d failed%n", pass, fail);
        if (fail > 0) {
            System.exit(1);
        }
    }

    // ==================== A. 焦点回来后的强制活跃档 ====================

    private static void activeTier() {
        CaretAnimator.FocusSnapState s = new CaretAnimator.FocusSnapState();
        check("F-23 初始不强制活跃档", !s.wantsActiveTier(),
                "left=" + s.activeFramesLeftForProbe());

        s.onFocusLost();
        s.onFocusGained();
        check("F-24 focusGained 后进入强制活跃档（默认 "
                        + CaretAnimator.FocusSnapState.FOCUS_ACTIVE_FRAMES + " 帧）",
                s.wantsActiveTier()
                        && s.activeFramesLeftForProbe()
                        == CaretAnimator.FocusSnapState.FOCUS_ACTIVE_FRAMES,
                "left=" + s.activeFramesLeftForProbe());

        for (int i = 0; i < CaretAnimator.FocusSnapState.FOCUS_ACTIVE_FRAMES; i++) {
            s.endFrame();
        }
        check("F-25 强制活跃帧耗尽后回到按需调度", !s.wantsActiveTier(),
                "left=" + s.activeFramesLeftForProbe());

        s.onFocusLost();
        s.onFocusGained();
        s.onFocusLost();
        check("F-26 再次失焦立即取消强制活跃", !s.wantsActiveTier(),
                "left=" + s.activeFramesLeftForProbe());

        // 【2026-11-10 新增】focusGained 不依赖「先丢过焦点」——吸附删除后
        // onFocusGained() 不再读取任何「是否丢过焦点」的记忆，重复调用同样生效。
        CaretAnimator.FocusSnapState repeat = new CaretAnimator.FocusSnapState();
        repeat.onFocusGained();
        check("F-32（契约变更）：即使没调用过 onFocusLost，onFocusGained 仍进入强制活跃档"
                        + "（吸附删除前这条机会要求先丢焦点，现在只剩活跃档、无此前提）",
                repeat.wantsActiveTier(), "left=" + repeat.activeFramesLeftForProbe());
    }

    // ==================== B. 生产 SpringTrail：目标变化恒走动画路径 ====================

    private static void trailBehavior() throws Exception {
        // 【2026-11-10 契约变更】F-11~F-13（吸附四角到位/速度清零/不再动画）已删 ——
        // SpringTrail.snapToTarget(double,double,double,double) 四参重载随吸附分支
        // 一起删除，不再存在。F-14 改名为 F-33，断言升级为「唯一路径」而不是「仍走」。
        Object normal = newTrail();
        setTarget(normal, 100.0, 100.0);
        update(normal, 0.008);
        setTarget(normal, 900.0, 300.0);
        boolean animating = update(normal, 0.008);
        TrailCorner firstCorner = corners(normal)[0];
        double ex = (double) invoke(firstCorner, "destX", 900.0, W);
        check("F-33（契约变更）：目标变化恒播动画（吸附分支已删，不存在跳过动画的路径）",
                animating && Math.abs(firstCorner.getCurrentX() - ex) > 1e-6,
                "animating=" + animating + " dx=" + Math.abs(firstCorner.getCurrentX() - ex));
    }

    // ==================== C. 源码接线 ====================

    private static void sourceWiring() {
        String anim = stripComments(src("ui/CaretAnimator.java"));
        check("F-15 content 已挂 FocusListener",
                anim.contains("addFocusListener(focusListener)"), "未找到注册调用");
        check("F-18 强制活跃档每帧结束无条件 endFrame()（tick 里）",
                anim.contains("\n        focusSnap.endFrame();"),
                "未找到无条件的 endFrame 调用");
        check("F-19（契约变更）生产不再有任何吸附消费点"
                        + "（shouldSnap / snapThisTrail / targetDiffers(cx 均已删除）",
                !anim.contains("focusSnap.shouldSnap(")
                        && !anim.contains("snapThisTrail")
                        && !anim.contains("trail.targetDiffers(cx"),
                "仍存在吸附消费点 —— 0.9.147 的「跳过动画」会回来");
        check("F-22 状态机提供无条件 endFrame()",
                anim.contains("public void endFrame()"), "未找到 endFrame() 实现");

        String springTrail = stripComments(src("ui/SpringTrail.java"));
        check("F-20（契约变更）SpringTrail 不再提供 targetDiffers / 四参 snapToTarget"
                        + "（随吸附分支一起删干净，不留死代码）",
                !springTrail.contains("boolean targetDiffers(")
                        && !springTrail.contains("void snapToTarget(double cx"),
                "仍残留 targetDiffers / snapToTarget(double cx —— 应已删干净");

        String focusGainedBody = slice(anim,
                "public void focusGained(java.awt.event.FocusEvent e) {", "}");
        check("F-27 focusGained 分支调用 wakeUp()（只作用于本 animator，不广播）",
                !focusGainedBody.isEmpty()
                        && focusGainedBody.contains("wakeUp();")
                        && !focusGainedBody.contains("RenderScheduler"),
                "body=" + oneLine(focusGainedBody));
        check("F-28 调度读取强制活跃档（wantsActiveTier）",
                anim.contains("focusSnap.wantsActiveTier()"),
                "未找到 wantsActiveTier 接线");
    }

    // ==================== D. 设置页预览的窗口焦点归位（与吸附分支无关，不受影响）====================

    private static void previewResync() throws Exception {
        AnimationPreview p = AnimationPreview.inline(new NeovideConfig());
        setDouble(p, "cursorW", 2.0);
        setDouble(p, "cursorH", 32.0);
        setDouble(p, "centerX", 300.0);
        setDouble(p, "centerY", 200.0);

        Method resync = p.getClass().getDeclaredMethod("resync");
        resync.setAccessible(true);
        resync.invoke(p);

        TrailCorner[] corners = (TrailCorner[]) getField(p, "corners");
        double maxDelta = 0.0;
        double maxVelocity = 0.0;
        for (TrailCorner c : corners) {
            double ex = (double) invoke(c, "destX", 300.0, 2.0);
            double ey = (double) invoke(c, "destY", 200.0, 32.0);
            maxDelta = Math.max(maxDelta, Math.max(
                    Math.abs(c.getCurrentX() - ex), Math.abs(c.getCurrentY() - ey)));
            maxVelocity = Math.max(maxVelocity, Math.max(
                    Math.abs(springVelocity(c, "springX")),
                    Math.abs(springVelocity(c, "springY"))));
        }
        check("F-29 预览 resync 后四角逐位在目标、速度清零",
                maxDelta < 1e-9 && maxVelocity < 1e-9,
                "maxDelta=" + maxDelta + " maxVelocity=" + maxVelocity);

        String preview = stripComments(src("ui/settings/AnimationPreview.java"));
        String gained = slice(preview,
                "public void windowGainedFocus(java.awt.event.WindowEvent e) {", "}");
        check("F-30 预览监听窗口获得焦点并调用 resync()",
                preview.contains("addWindowFocusListener")
                        && !gained.isEmpty() && gained.contains("resync();"),
                "gained=" + oneLine(gained));
        check("F-31 resync 开四角吸附并确保计时器运行",
                preview.contains("corner.snapTo(cursorW, cursorH, centerX, centerY)")
                        && preview.contains("ensureTimersRunning();"),
                "未找到 snapTo / ensureTimersRunning");
    }

    private static void setDouble(Object o, String name, double v) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.setDouble(o, v);
    }

    private static Object getField(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static String slice(String text, String start, String end) {
        int i = text.indexOf(start);
        if (i < 0) {
            return "";
        }
        int j = text.indexOf(end, i + start.length());
        return j < 0 ? "" : text.substring(i + start.length(), j);
    }

    private static String oneLine(String s) {
        return s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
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
        com.github.yyyolo7a79.neovidecursor.core.DampedSpring spring =
                (com.github.yyyolo7a79.neovidecursor.core.DampedSpring) f.get(corner);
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
