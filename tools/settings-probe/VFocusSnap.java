import com.github.yyyolo7a79.neovidecursor.core.DampedSpring;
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
 * V-FOCUS-SNAP —— 切窗口回来后第一次目标变化直接归位。
 *
 * <p><b>它抓什么 bug</b>：实机日志显示「切到别的窗口 &gt;1s 再切回」时，平台会把光标
 * 恢复到新位置（vp 4:3 → 6:56，x 48 → 896）。四角仍停在旧位置，若按动画路径播放，
 * 拖尾会横扫约 130ms —— 用户报的「回来第一次回收变慢」。
 *
 * <p><b>契约（0.9.147）</b>：
 * <ul>
 *   <li>焦点丢失 → 获得后，<b>第一帧</b>若目标已变则直接吸附（四角到位、速度清零、不播动画）；</li>
 *   <li>该帧目标没变：不吸附，但机会<b>作废</b>（不会留到下一次按键）；</li>
 *   <li>没丢过焦点：任何目标变化都不吸附；重复获得焦点不叠加；</li>
 *   <li>连续正常移动（无焦点事件）永不归位 —— 正常大跳仍播动画。</li>
 * </ul>
 *
 * <p><b>为什么不是「下一次目标变化」（0.9.146 的缺陷）</b>：焦点回来后的第一次
 * 目标变化往往就是用户的第一次按键；按「下一次变化」消费会把那一下吸附掉，
 * 表现为「第一次按键没有拖尾，第二次才正常」。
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
        activeTier();
        trailBehavior();
        sourceWiring();
        previewResync();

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

        // ---- 0.9.147 核心：机会只对「焦点获得后的第一帧」有效 ----
        // 第一帧目标没变 → 不归位，但机会必须作废（0.9.146 缺陷就是把它留给第一次按键）
        boolean snapNoChange = s.shouldSnap(false);
        s.endFrame();
        check("F-4 第一帧目标未变：不归位，且 pending 被清",
                !snapNoChange && !s.snapPending(),
                "snap=" + snapNoChange + " pending=" + s.snapPending());
        check("F-5 机会不会留到下一次按键：随后的目标变化必须播动画",
                !s.shouldSnap(true),
                "shouldSnap(true)=" + s.shouldSnap(true));

        // 第一帧目标已变 → 归位一次，随后必须播动画
        CaretAnimator.FocusSnapState changed = new CaretAnimator.FocusSnapState();
        changed.onFocusLost();
        changed.onFocusGained();
        boolean snapOnChange = changed.shouldSnap(true);
        changed.endFrame();
        check("F-6 第一帧目标已变：归位一次且机会被清",
                snapOnChange && !changed.snapPending(),
                "snap=" + snapOnChange + " pending=" + changed.snapPending());
        check("F-7 紧随其后的下一次目标变化必须播动画（不被归位）",
                !changed.shouldSnap(true),
                "shouldSnap(true)=" + changed.shouldSnap(true));

        // 重复获得不叠加 / 可重复布置
        CaretAnimator.FocusSnapState repeat = new CaretAnimator.FocusSnapState();
        repeat.onFocusLost();
        repeat.onFocusGained();
        repeat.onFocusGained();
        check("F-8 重复 focusGained 不叠加（仍只是一次机会）", repeat.snapPending(),
                "pending=" + repeat.snapPending());
        repeat.endFrame();
        repeat.onFocusLost();
        repeat.onFocusGained();
        check("F-9 再次丢焦点 → 获得，可以再次布置归位", repeat.snapPending(),
                "pending=" + repeat.snapPending());
        repeat.endFrame();

        CaretAnimator.FocusSnapState normal = new CaretAnimator.FocusSnapState();
        boolean everSnap = false;
        for (int i = 0; i < 30; i++) {
            everSnap |= normal.shouldSnap(true);
            normal.endFrame();
        }
        check("F-10 无焦点事件时连续 30 帧目标变化都不归位", !everSnap,
                "everSnap=" + everSnap);
    }

    // ==================== A2. 焦点回来后的强制活跃档 ====================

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
        check("F-18 归位机会在每帧结束无条件清除（tick 里 focusSnap.endFrame()）",
                anim.contains("\n        focusSnap.endFrame();"),
                "未找到无条件的 endFrame 调用");
        check("F-19 生产不再按条件消费（consume / snappedAny 已删除）",
                !anim.contains("focusSnap.consume(") && !anim.contains("snappedAny"),
                "仍存在条件消费 —— 0.9.146 的「第一次按键无拖尾」会回来");

        String springTrail = stripComments(src("ui/SpringTrail.java"));
        check("F-20 SpringTrail 提供 targetDiffers 与归位重载",
                springTrail.contains("boolean targetDiffers(")
                        && springTrail.contains("void snapToTarget(double cx"),
                "未找到 targetDiffers / snapToTarget(double…)");
        check("F-21 归位重载会更新目标并置 initialized",
                springTrail.contains("void snapToTarget(double cx")
                        && springTrail.contains("initialized = true;"),
                "归位重载实现缺失");
        check("F-22 状态机提供无条件 endFrame()",
                anim.contains("public void endFrame()") && anim.contains("pending = false;"),
                "未找到 endFrame() 实现");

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

    // ==================== D. 设置页预览的窗口焦点归位 ====================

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
