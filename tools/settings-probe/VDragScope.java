import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator;
import com.github.yyyolo7a79.neovidecursor.ui.FirstFrameClockProbe;
import com.github.yyyolo7a79.neovidecursor.ui.NeovideCaretManager;
import com.intellij.openapi.editor.Caret;
import com.intellij.openapi.editor.CaretModel;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.InlayModel;
import com.intellij.openapi.editor.SelectionModel;
import com.intellij.openapi.editor.VisualPosition;

import javax.swing.JComponent;
import java.awt.Point;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * V-DRAG-SCOPE —— 阶段 D（2026-11-21）：N1 / N2 的启用判据 = <b>跳变那一刻文档行数是否变化</b>。
 *
 * <h2>它抓什么 bug</h2>
 * 0.9.166 的 N1 / N2 对所有跨行跳变生效：Enter / Backspace 修好了，但拖选、方向键、
 * 点击也被限速，实机表现是拖选绘制面积增大（{@code repaint.request.area} p99 7.6k → 57.2k）。
 * 本轮把判据收窄为可测事实「文档行数变化」（Enter / Backspace 插入 / 删除换行时必然变化），
 * 其它跨行跳变恢复 0.9.165 逐位行为。
 *
 * <h2>四层覆盖（避免假通过）</h2>
 * <ol>
 *   <li><b>G</b>：{@code TrailClock.DocLineGate} 状态机（基线 / stamp / 行数 / 每 tick 清零 /
 *       多编辑器隔离 / recheck 继承规则）；</li>
 *   <li><b>D</b>：{@code SpringTrail.updateClocked} 在 gate=true / false 下的时钟行为
 *       （N1 / N2 上限、R1 / R2 / R3 保留、上限不跨动画泄漏、短跳不变）；</li>
 *   <li><b>E</b>：<b>端到端</b>驱动真实 {@code CaretAnimator}（Editor / Caret / Document 代理桩）：
 *       Enter / Backspace / 拖选 / recheck 纠正帧分别走一遍，断言判据真的进了 TrailClock；
 *       并断言 {@code getLineCount()} 只在该读的时候读、且在 read action 内读；</li>
 *   <li><b>W</b>：源码接线守卫（生产 tick 调用点必须把 gate 传下去；行数来源必须是文档）。</li>
 * </ol>
 *
 * <p><b>探针不复刻算法</b>：弹簧 / rank / 跳变分配 / 时钟规则全部走生产类
 * （{@link FirstFrameClockProbe} 只是转发）。端到端桩只实现平台接口并返回可变状态，
 * 与 {@code VReadAction} 的桩同一写法。
 *
 * <h2>变异记录（改坏 → 哪条红，详见 REPORT）</h2>
 * <ul>
 *   <li>gate 恒真（忽略判据）→ D-3 / D-4 / D-8 / E-3 / E-5 / E-6 / E-14 红；</li>
 *   <li>gate 恒假（N1 永不启用）→ D-1 / D-9 / D-8 / E-2 / E-3 / E-6 / E-8 / E-11 红，
 *       且 VNominalStep 的 N1/N2 断言红；</li>
 *   <li>行数来源换成视觉行（vp.line）→ E-13（没读文档行数）、E-15 / E-15b（软换行误启用）红；</li>
 *   <li>行数基线不更新 → G-3 / G-5 / G-7 / E-1 / E-2 / E-3 / E-7 / E-8 / E-11 红；</li>
 *   <li>跳变时只在启用时写上限（不清零）→ D-8 / E-14 红；</li>
 *   <li>漏掉每 tick 的 beginTick → E-14 红；</li>
 *   <li>去掉 recheck 纠正帧继承 → G-10 / E-11 红；</li>
 *   <li>生产调用点把 gate 写死为 true → E-5 / E-6 / E-14 红。</li>
 * </ul>
 */
public final class VDragScope {

    private static int pass;
    private static int fail;

    private static final double W = 2.0;
    private static final double H = 20.0;

    /** 生产 240 Hz：{@code 1_000_000_000L / 240 = 4_166_666 ns} → 4.166666 ms。 */
    private static final double NOMINAL_DT = 1.0 / 240;
    private static final double MAX_DT = 1.0 / 30;

    private static final int PAD = 11;
    private static final long BASE_NS = 9_000_000_000_000L;
    private static final long MS = 1_000_000L;

    /** 外推与真实推进共用同一份闭式解，只差浮点舍入（VFirstFrameClock AC-5a ≤ 1e-6）。 */
    private static final double EPS_GEOM = 1e-6;

    private static final java.awt.Rectangle PAINTABLE =
            new java.awt.Rectangle(0, 0, 1920, 1200);

    // ==================== 端到端桩的常量（与 VReadAction 同一套） ====================

    private static final int BASE_Y = 120;
    private static final int LINE_HEIGHT = 19;
    private static final int CARET_OFFSET = 40;

    public static void main(String[] args) throws Exception {
        System.setProperty("neovide.cursor.diag.sample", "15");
        V0Env.install();
        // 与用户实机配置一致（240 Hz），让端到端夹具的标称帧 = 4.1667ms；
        // 断言本身只要求 cap == activeDelayNsForTarget()，不写死这个值。
        V0Env.svc.getState().targetFps = 240;

        System.out.println("=== V-DRAG-SCOPE：N1/N2 判据 = 文档行数变化（阶段 D，2026-11-21）===");

        docLineGateStateMachine();
        n1GateRule();
        clockGateBehavior();
        gateSwitchAndCapRefresh();
        gateFalseKeepsR4();
        endToEndAnimator();
        productionWiring();

        finish();
    }

    // ==================== G：判据状态机 ====================

    private static void docLineGateStateMachine() {
        Object g = FirstFrameClockProbe.newDocLineGate();
        check("G-1 首次读数只建基线（没有上一次读数，不算「行数变化」）",
                !gateTick(g, 1L, 100), "");

        check("G-2 同一 stamp 直接 observe 两次：changed 保持 false（observe 自带 no-op guard）",
                !directObserveTwiceChanged(), "");

        Object freshGate = FirstFrameClockProbe.newDocLineGate();
        FirstFrameClockProbe.docGateObserve(freshGate, 5L, 100);
        check("G-2b observe 只建基线：首次直接 observe 不算变化",
                !FirstFrameClockProbe.docGateChangedThisTick(freshGate), "");

        check("G-3 Enter（stamp+1，行数 100→101）→ 变化",
                gateTick(g, 2L, 101), "");

        check("G-4 行内打字（stamp+1，行数不变）→ 不变化",
                !gateTick(g, 3L, 101), "");

        // 这一条同时抓「observe 忘记更新 lastLineCount」：若基线停在 100，
        // Backspace 回到 100 会被判成「没变化」。
        check("G-5 Backspace（stamp+1，行数 101→100）→ 变化（证明基线已更新）",
                gateTick(g, 4L, 100), "");

        FirstFrameClockProbe.docGateBeginTick(g);
        check("G-6 beginTick 清掉上一 tick 的 true（不泄漏到下一 tick）",
                !FirstFrameClockProbe.docGateChangedThisTick(g), "");

        Object a = FirstFrameClockProbe.newDocLineGate();
        Object b = FirstFrameClockProbe.newDocLineGate();
        gateTick(a, 1L, 100);
        gateTick(b, 1L, 100);
        check("G-7 两个 gate 互不影响（多编辑器各读各的文档）",
                gateTick(a, 2L, 101) && !gateTick(b, 1L, 100), "");

        Object fresh = FirstFrameClockProbe.newDocLineGate();
        check("G-8 新 gate 第一次就遇到「已经在变化的文档」也不算变化（没有基线）",
                !gateTick(fresh, 9L, 50), "");

        Object fail = FirstFrameClockProbe.newDocLineGate();
        gateTick(fail, 1L, 100);                 // 建基线
        FirstFrameClockProbe.docGateBeginTick(fail);
        FirstFrameClockProbe.docGateSkip(fail, 2L);
        check("G-13 读取失败 skip：本 tick 不启用且 stamp 已推进（不每帧重试）",
                !FirstFrameClockProbe.docGateChangedThisTick(fail)
                        && !FirstFrameClockProbe.docGateStampChanged(fail, 2L), "");
        FirstFrameClockProbe.docGateBeginTick(fail);
        check("G-14 skip 后下一次成功读取只重建基线（不拿失败前的旧基线比较）",
                !gateTick(fail, 3L, 101), "");
    }

    private static void n1GateRule() {
        check("G-9 本 tick 行数变化 → 启用 N1/N2",
                FirstFrameClockProbe.docLineN1Gate(true, false, false), "");
        check("G-10 上一 tick 变化 + 本 tick 是 recheck 纠正帧 → 沿用 N1/N2",
                FirstFrameClockProbe.docLineN1Gate(false, true, true), "");
        check("G-11 上一 tick 变化但本 tick 不是 recheck → 不启用（拖选不被上一次 Enter 污染）",
                !FirstFrameClockProbe.docLineN1Gate(false, true, false), "");
        check("G-12 本 tick 未变化、上一 tick 也未变化 → 不启用（即使进了 recheck 集合）",
                !FirstFrameClockProbe.docLineN1Gate(false, false, true), "");
    }

    private static boolean gateTick(Object gate, long stamp, int lineCount) {
        FirstFrameClockProbe.docGateBeginTick(gate);
        if (FirstFrameClockProbe.docGateStampChanged(gate, stamp)) {
            FirstFrameClockProbe.docGateObserve(gate, stamp, lineCount);
        }
        return FirstFrameClockProbe.docGateChangedThisTick(gate);
    }

    /** 直接驱动 observe（绕过 stampChanged），验证 DocLineGate 自己的同戳 guard。 */
    private static boolean directObserveTwiceChanged() {
        Object gate = FirstFrameClockProbe.newDocLineGate();
        FirstFrameClockProbe.docGateBeginTick(gate);
        FirstFrameClockProbe.docGateObserve(gate, 1L, 100);
        FirstFrameClockProbe.docGateObserve(gate, 1L, 200);
        return FirstFrameClockProbe.docGateChangedThisTick(gate);
    }

    // ==================== D：TrailClock 的 gate 行为 ====================

    private static void clockGateBehavior() {
        // ---- D-1：gate=true 仍是一个标称帧（N1 没有被改坏）----
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTickGated(t, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, true);
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 300_000L);
        long t1 = BASE_NS + 25 * MS;
        FirstFrameClockProbe.clockedTickGated(t, 0.025, t1, NOMINAL_DT, MAX_DT, false, true);
        double[] gotN1 = geometry(t);

        Object refNominal = crossJumped();
        FirstFrameClockProbe.legacyTick(refNominal, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refNominal, NOMINAL_DT);
        Object refWall = crossJumped();
        FirstFrameClockProbe.legacyTick(refWall, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refWall, 0.0247);
        check("D-1 gate=true：25ms 墙钟间隔仍只推进一个标称帧（Enter 路径不退化）",
                same(gotN1, geometry(refNominal)),
                "got=" + fmt(gotN1) + " ref=" + fmt(geometry(refNominal)));
        check("D-1' gate=true 的步长 ≠ 墙钟 24.7ms",
                !same(gotN1, geometry(refWall)), "");

        // ---- D-2 / D-3：gate=false 恢复 0.9.165（tick 墙钟步长），R1 不变 ----
        Object d = crossJumped();
        FirstFrameClockProbe.clockedTickGated(d, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        double[] afterJump = geometry(d);
        Object refJump = crossJumped();
        FirstFrameClockProbe.legacyTick(refJump, NOMINAL_DT);
        check("D-2 gate=false：跳变帧 R1 仍 = min(providedDt, 标称帧)（0.9.165 原样）",
                same(afterJump, geometry(refJump)),
                "got=" + fmt(afterJump) + " ref=" + fmt(geometry(refJump)));

        FirstFrameClockProbe.markFullPaint(d, BASE_NS + 300_000L);
        FirstFrameClockProbe.clockedTickGated(d, 0.025, BASE_NS + 25 * MS,
                NOMINAL_DT, MAX_DT, false, false);
        double[] gotLegacy = geometry(d);
        Object refLegacy = crossJumped();
        FirstFrameClockProbe.legacyTick(refLegacy, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refLegacy, 0.0247);
        check("D-3 gate=false：拖选第二拍按墙钟差推进 24.7ms（与 0.9.165 逐位一致）",
                same(gotLegacy, geometry(refLegacy)),
                "got=" + fmt(gotLegacy) + " ref=" + fmt(geometry(refLegacy)));
        check("D-3' gate=false 不等于 N1（没有被标称帧截断）",
                !same(gotLegacy, geometry(refNominal)), "");

        // ---- D-4：gate=false 的 paint 外推上限 = MAX_DT ----
        Object p = crossJumped();
        FirstFrameClockProbe.clockedTickGated(p, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.markFullPaint(p, BASE_NS + 300_000L);
        long tickNs = BASE_NS + 25 * MS;
        FirstFrameClockProbe.clockedTickGated(p, 0.025, tickNs,
                NOMINAL_DT, MAX_DT, false, false);
        long paintNs = tickNs + 25 * MS;
        double[] x = new double[4];
        double[] y = new double[4];
        double[] d4TickX = new double[4];
        double[] d4TickY = new double[4];
        FirstFrameClockProbe.tickGeometry(p, d4TickX, d4TickY);
        boolean full = FirstFrameClockProbe.resolvePaintGeometry(p, paintNs, MAX_DT, PAD,
                null, PAINTABLE, x, y);
        double[] painted = xy(x, y);

        Object refPaintLegacy = crossJumped();
        FirstFrameClockProbe.legacyTick(refPaintLegacy, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refPaintLegacy, 0.0247);
        FirstFrameClockProbe.legacyTick(refPaintLegacy, 0.025);
        Object refPaintN1 = crossJumped();
        FirstFrameClockProbe.legacyTick(refPaintN1, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refPaintN1, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refPaintN1, NOMINAL_DT);

        check("D-4 gate=false：paint 外推 25ms 原样使用（上限 MAX_DT，不是标称帧）",
                full && sameApprox(painted, geometry(refPaintLegacy)),
                "painted=" + fmt(painted) + " ref=" + fmt(geometry(refPaintLegacy)));
        check("D-4' gate=false 的 paint 外推 ≠ 标称帧",
                !sameApprox(painted, geometry(refPaintN1)), "");
        // 加强（2026-11-22）：外推量必须 > 0 —— 若早退误伤 gate=false，painted 会退化成 tick 几何。
        check("D-4'' gate=false paint 外推 25ms 的几何 ≠ 最近 tick 几何（没有退化成 0）",
                full && !sameApprox(painted, xy(d4TickX, d4TickY)),
                "painted=" + fmt(painted) + " tick=" + fmt(xy(d4TickX, d4TickY)));

        // ---- D-5：gate=false 仍保留 R2 暂停 ----
        Object r2 = crossJumped();
        FirstFrameClockProbe.clockedTickGated(r2, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        double[] before = geometry(r2);
        FirstFrameClockProbe.clockedTickGated(r2, 0.025, BASE_NS + 10 * MS,
                NOMINAL_DT, MAX_DT, false, false);
        check("D-5 gate=false 仍保留 R2：首次完整 paint 前 25ms 的 tick 推进 0",
                same(geometry(r2), before) && FirstFrameClockProbe.clockAwaiting(r2), "");

        // ---- D-6：gate=false 不绕过时钟（步长来自墙钟差，不是 providedDt）----
        Object a3 = crossJumped();
        FirstFrameClockProbe.clockedTickGated(a3, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.markFullPaint(a3, BASE_NS + 20 * MS);
        FirstFrameClockProbe.clockedTickGated(a3, 0.021, BASE_NS + 21 * MS,
                NOMINAL_DT, MAX_DT, false, false);
        double[] gotA3 = geometry(a3);

        Object refA3 = crossJumped();
        FirstFrameClockProbe.legacyTick(refA3, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refA3, 0.001);
        Object refProvided = crossJumped();
        FirstFrameClockProbe.legacyTick(refProvided, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refProvided, 0.021);

        check("D-6 gate=false 不绕过首帧时钟：步长 = 墙钟差 1ms（不是 providedDt 21ms）",
                same(gotA3, geometry(refA3)) && !same(gotA3, geometry(refProvided)),
                "got=" + fmt(gotA3) + " ref=" + fmt(geometry(refA3)));

        // ---- D-7：短跳与 gate 无关 ----
        Object s1 = shortJumped();
        Object s2 = shortJumped();
        long tNow = BASE_NS;
        boolean identical = true;
        double[] dts = {0.025, 0.0069, 0.0069, 0.0123, 0.0069, 0.0069};
        for (double dt : dts) {
            tNow += Math.round(dt * 1e9);
            FirstFrameClockProbe.clockedTickGated(s1, dt, tNow, NOMINAL_DT, MAX_DT, false, false);
            FirstFrameClockProbe.legacyTick(s2, dt);
            identical &= same(geometry(s1), geometry(s2));
        }
        check("D-7 短跳（打字 / 删字）与 gate 无关：逐位等价 update(dt)，时钟不激活",
                identical && !FirstFrameClockProbe.clockActive(s1), "");

        // ---- D-9：gate=true 的完整 paint 不再外推（2026-11-22 N2-zero 契约变更，非缺陷）----
        // 旧契约是「上限 = 标称帧」；新契约是「外推量 = 0，画最近一次 tick 的几何」。
        Object n2 = crossJumped();
        FirstFrameClockProbe.clockedTickGated(n2, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, true);
        FirstFrameClockProbe.markFullPaint(n2, BASE_NS + 300_000L);
        long n2Tick = BASE_NS + 25 * MS;
        FirstFrameClockProbe.clockedTickGated(n2, 0.025, n2Tick,
                NOMINAL_DT, MAX_DT, false, true);
        double[] n2TickX = new double[4];
        double[] n2TickY = new double[4];
        FirstFrameClockProbe.tickGeometry(n2, n2TickX, n2TickY);
        boolean fullN2 = FirstFrameClockProbe.resolvePaintGeometry(n2, n2Tick + 25 * MS,
                MAX_DT, PAD, null, PAINTABLE, x, y);
        // 最近一次 tick 的参照（跳变帧 + t1 两拍）；旧 N2 形状是再加一个标称帧。
        Object refTickNow = crossJumped();
        FirstFrameClockProbe.legacyTick(refTickNow, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refTickNow, NOMINAL_DT);
        check("D-9 gate=true：paint 不外推，画最近一次 tick 的几何（外推量 0）",
                fullN2 && sameApprox(x, n2TickX) && sameApprox(y, n2TickY)
                        && sameApprox(xy(x, y), geometry(refTickNow)),
                "painted=" + fmt(xy(x, y)) + " ref=" + fmt(geometry(refTickNow)));
        check("D-9' gate=true 的 paint 不再外推一个标称帧（旧契约形状）",
                !sameApprox(xy(x, y), geometry(refPaintN1)),
                "painted=" + fmt(xy(x, y)) + " old=" + fmt(geometry(refPaintN1)));
    }

    /**
     * D-8：上一次 Enter 的标称帧上限<b>不许泄漏</b>到下一次拖选。
     * 抓的坏法：{@code onJump} 写成 {@code if (gate) capDt = nominal;}（只在启用时写）。
     */
    private static void gateSwitchAndCapRefresh() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTickGated(t, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, true);
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 300_000L);
        FirstFrameClockProbe.clockedTickGated(t, 0.025, BASE_NS + 25 * MS,
                NOMINAL_DT, MAX_DT, false, true);

        FirstFrameClockProbe.moveTo(t, Integer.MAX_VALUE, 240.0, 200.0, W, H);
        long t2 = BASE_NS + 30 * MS;
        FirstFrameClockProbe.clockedTickGated(t, 0.025, t2, NOMINAL_DT, MAX_DT, false, false);
        FirstFrameClockProbe.markFullPaint(t, t2 + 300_000L);
        long t3 = t2 + 20 * MS + 300_000L;
        FirstFrameClockProbe.clockedTickGated(t, 0.020, t3, NOMINAL_DT, MAX_DT, false, false);
        double[] got = geometry(t);

        Object ref = crossJumped();
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);       // Enter 跳变帧
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);       // Enter 后第一拍（N1）
        FirstFrameClockProbe.moveTo(ref, Integer.MAX_VALUE, 240.0, 200.0, W, H);
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);       // 拖选跳变帧（R1）
        FirstFrameClockProbe.legacyTick(ref, 0.020);            // 拖选第二拍 = 20ms
        double[] refLeak = geometry(ref);

        Object leak = crossJumped();
        FirstFrameClockProbe.legacyTick(leak, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(leak, NOMINAL_DT);
        FirstFrameClockProbe.moveTo(leak, Integer.MAX_VALUE, 240.0, 200.0, W, H);
        FirstFrameClockProbe.legacyTick(leak, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(leak, NOMINAL_DT);      // 上限泄漏时的形状

        check("D-8 gate 从 true 切到 false：拖选第二拍按 20ms 推进（上一次 Enter 的上限未泄漏）",
                same(got, refLeak) && !same(got, geometry(leak)),
                "got=" + fmt(got) + " ref=" + fmt(refLeak));
    }

    /**
     * D-10：gate=false 时 <b>R4（不完整裁剪区回退旧几何）仍然保留</b>。
     * 抓的坏法：把 R4 的条件从 {@code clocked && hasPainted} 改成 {@code capDt > 0 && hasPainted}
     * —— 那样拖选在局部重绘时会画候选几何，出现撕裂。
     */
    private static void gateFalseKeepsR4() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTickGated(t, NOMINAL_DT, BASE_NS,
                NOMINAL_DT, MAX_DT, false, false);
        double[] x = new double[4];
        double[] y = new double[4];
        // 第一次完整 paint（clip=null）：结束 R2，记住 painted 几何
        boolean firstFull = FirstFrameClockProbe.resolvePaintGeometry(t, BASE_NS + 300_000L,
                MAX_DT, PAD, null, PAINTABLE, x, y);
        double[] painted = xy(x, y);
        // 推进一小步，让候选几何与 painted 不同
        FirstFrameClockProbe.clockedTickGated(t, 0.004, BASE_NS + 2 * MS,
                NOMINAL_DT, MAX_DT, false, false);
        double[] tx = new double[4];
        double[] ty = new double[4];
        FirstFrameClockProbe.tickGeometry(t, tx, ty);
        check("D-10a 夹具自检：推进后的候选几何 ≠ 上一次完整几何（否则 R4 断言空转）",
                !sameApprox(xy(tx, ty), painted), "");
        // 不完整裁剪区 → 必须回退到上一次完整几何
        java.awt.Rectangle clip = new java.awt.Rectangle(0, 0, 10, 10);
        boolean secondFull = FirstFrameClockProbe.resolvePaintGeometry(t, BASE_NS + 3 * MS,
                MAX_DT, PAD, clip, PAINTABLE, x, y);
        check("D-10 gate=false 仍保留 R4：不完整裁剪区画上一次完整几何（不撕裂）",
                firstFull && !secondFull && sameApprox(xy(x, y), painted),
                "painted=" + fmt(painted) + " got=" + fmt(xy(x, y)));
    }

    // ==================== E：端到端驱动真实 CaretAnimator ====================

    private static void endToEndAnimator() throws Exception {
        // ---- Enter：行数变化 → N1；第二拍几何 = gate=true 参照 ----
        Harness h = new Harness();
        try {
            Object trail = h.trail();
            double[] start = h.center(trail);
            double w = h.width(trail);
            double height = h.height(trail);
            int readsBeforeEnter = h.lineCountReads;
            h.enterLine(1);
            int readsAfterEnter = h.lineCountReads;
            check("E-1 Enter 刷新后判据 = 文档行数变化", h.gateChanged(), "");
            check("E-13b Enter 改动后的行数读取在 read action 内且确实发生",
                    readsAfterEnter > readsBeforeEnter && h.lineCountReadsOutsideReadAction == 0,
                    "reads=" + readsAfterEnter + "/" + readsBeforeEnter
                            + " outside=" + h.lineCountReadsOutsideReadAction);
            h.tick(0.02, BASE_NS);
            check("E-2 Enter 跳变 tick 的 N1/N2 上限 = 标称帧（判据已接到 TrailClock）",
                    approx(h.capDt(trail), h.nominal(), 1e-9),
                    "cap=" + h.capDt(trail) + " nominal=" + h.nominal());

            FirstFrameClockProbe.markFullPaint(trail, BASE_NS + MS);
            long second = BASE_NS + MS + 20 * MS;
            h.tick(0.020, second);
            double[] got = geometry(trail);
            double[] refN1 = referenceAfterJump(h, start, h.center(trail), w, height, true);
            double[] refLegacy = referenceAfterJump(h, start, h.center(trail), w, height, false);
            check("E-3a 夹具自检：refN1 与 refLegacy 必须不同（否则区分力失效）",
                    !sameApprox(refN1, refLegacy), "");
            check("E-3 Enter 第二拍几何 = gate=true 参照（N1），且 ≠ gate=false 参照",
                    sameApprox(got, refN1) && !sameApprox(got, refLegacy),
                    "got=" + fmt(got) + " refN1=" + fmt(refN1));
        } finally {
            h.dispose();
        }

        // ---- 拖选：行数不变 → 0.9.165 ----
        Harness d = new Harness();
        try {
            Object trail = d.trail();
            double[] start = d.center(trail);
            double w = d.width(trail);
            double height = d.height(trail);
            int readsBeforeDrag = d.lineCountReads;
            double[] beforeCenter = d.center(trail);
            d.moveToLine(1);              // 只移动光标，不改文档
            check("E-4 拖选（跨视觉行、文档未改）判据 = 不变化", !d.gateChanged(), "");
            check("E-4a 拖选确实改变了目标（本帧走慢路径）",
                    !same(beforeCenter, d.center(trail)), "");
            check("E-4b 慢路径纯移动帧不读 getLineCount（stamp 未变）",
                    d.lineCountReads == readsBeforeDrag,
                    "reads=" + d.lineCountReads + " before=" + readsBeforeDrag);
            d.tick(0.02, BASE_NS);
            check("E-5 拖选跳变 tick 的 N1/N2 上限 = 0（不启用，退回 MAX_DT）",
                    d.capDt(trail) == 0.0, "cap=" + d.capDt(trail));
            check("E-5a 拖选走的是跨行首帧时钟（短跳会 deactivate）",
                    FirstFrameClockProbe.clockActive(trail), "");

            FirstFrameClockProbe.markFullPaint(trail, BASE_NS + MS);
            long second = BASE_NS + MS + 20 * MS;
            d.tick(0.020, second);
            double[] got = geometry(trail);
            double[] refLegacy = referenceAfterJump(d, start, d.center(trail), w, height, false);
            double[] refN1 = referenceAfterJump(d, start, d.center(trail), w, height, true);
            check("E-6 拖选第二拍几何 = gate=false 参照（0.9.165），且 ≠ N1 参照",
                    sameApprox(got, refLegacy) && !sameApprox(got, refN1),
                    "got=" + fmt(got) + " refLegacy=" + fmt(refLegacy));
        } finally {
            d.dispose();
        }

        // ---- Backspace：行数 −1 → 再次启用 ----
        Harness b = new Harness();
        try {
            Object trail = b.trail();
            b.enterLine(1);
            b.tick(0.02, BASE_NS);
            b.backspaceTo(0);
            check("E-7 Backspace（行数 −1）判据 = 变化（基线随每次修改更新）",
                    b.gateChanged(), "");
            b.tick(0.02, BASE_NS + 5 * MS);
            check("E-8 Backspace 跳变 tick 的 N1/N2 上限 = 标称帧",
                    approx(b.capDt(trail), b.nominal(), 1e-9), "cap=" + b.capDt(trail));
        } finally {
            b.dispose();
        }

        // ---- Enter 之后的下一 tick 是**新**跨行跳变：不继承 ----
        Harness m = new Harness();
        try {
            Object trail = m.trail();
            m.enterLine(1);
            check("E-14a Enter 确实产生跳变", m.jumped(trail), "");
            m.tick(0.02, BASE_NS);        // Enter 跳变：判据 true
            m.moveRecheckSet();           // 复刻生产 tick() 的 recheck 搬运（Enter 已登记）
            m.moveToLine(2);              // 新跳变：视觉位置变了，不是纠正帧
            check("E-14b 新跨行跳变确实产生", m.jumped(trail), "");
            m.tick(0.02, BASE_NS + 5 * MS);
            check("E-14c 走的是跨行首帧时钟（短跳会 deactivate）",
                    FirstFrameClockProbe.clockActive(trail), "");
            check("E-14 Enter 后一 tick 的新跨行跳变（视觉位置变了）不继承 N1/N2",
                    m.capDt(trail) == 0.0, "cap=" + m.capDt(trail));
        } finally {
            m.dispose();
        }

        // ---- 软换行：stamp 变、文档行数不变、视觉行变 —— 判据必须是「文档行数」 ----
        //
        // 长行在软换行处打字时，VisualPosition.line（视觉行）会 +1，但 Document 的逻辑行数
        // 不变。若判据把「视觉行」当行数（变异 M3），这里会误启用 N1/N2。
        Harness w = new Harness();
        try {
            Object trail = w.trail();
            w.softWrapTo(1);              // 只改视觉行；文档行数不变
            check("E-15 软换行（stamp+1、逻辑行数不变、视觉行 +1）判据 = 不变化",
                    !w.gateChanged(), "");
            check("E-15a 软换行确实产生了跨行跳变（防止下一条空转）", w.jumped(trail), "");
            w.tick(0.02, BASE_NS);
            check("E-15b 软换行跳变 tick 的上限 = 0（没有误启用 N1/N2）",
                    w.capDt(trail) == 0.0, "cap=" + w.capDt(trail));
        } finally {
            w.dispose();
        }

        // ---- 平台布局晚一帧：recheck 纠正帧必须继承判据 ----
        //
        // 【既有事实，不在本轮修】单光标下顶层快速路径（cameraTrail.isAt）会先把
        // recheck 帧吞掉：vp / stamp 都没变 → 在到达逐 trail 的 recheck 判据前就早退。
        // 因此 recheck 只在「本帧本来就要走慢路径」时才生效（forceResync / 字号 / inlay /
        // 多光标等）。这里用 forceResync 模拟那个场景 —— 断言的是 recheck 集合里的纠正帧
        // 继承判据（G-10），不是「recheck 一定能被触发」。
        Harness r = new Harness();
        try {
            Object trail = r.trail();
            r.yShiftRows = -1;            // Enter 后第一次读到的 y 还在旧行
            r.enterLine(1);
            check("E-9 布局晚一帧：Enter 那一帧没有跳变（目标几何未变）",
                    !r.jumped(trail), "");
            r.tick(0.02, BASE_NS);        // 没有跳变 → 不进时钟
            r.yShiftRows = 0;             // 平台布局就位
            r.forceResync();              // 让本帧走慢路径（顶层快速路径会吞掉 recheck）
            r.moveRecheckSet();           // 复刻 tick() 里 recheckNext → This 的搬运
            r.refresh();
            check("E-10 recheck 帧确实产生了跳变（纠正目标点）", r.jumped(trail), "");
            r.tick(0.02, BASE_NS + 10 * MS);
            check("E-11 recheck 纠正帧继承判据：上限 = 标称帧（Enter 动画不被腰斩）",
                    approx(r.capDt(trail), r.nominal(), 1e-9), "cap=" + r.capDt(trail));
        } finally {
            r.dispose();
        }

        // ---- 快速路径零额外读取 + read action 契约 ----
        Harness f = new Harness();
        try {
            int before = f.lineCountReads;
            f.refresh();                  // 位置 / 戳都没变 → 快速路径
            check("E-12 快速路径帧不读 getLineCount（stamp 未变 → 零额外调用）",
                    f.lineCountReads == before,
                    "reads=" + f.lineCountReads + " before=" + before);
            int beforeSlow = f.lineCountReads;
            f.forceResync();
            f.refresh();                  // 慢路径，但 stamp 未变
            check("E-12b-0 forceResync 确实被慢路径消费（证明走的是慢路径）",
                    !f.forceResyncPending(), "");
            check("E-12b 慢路径但 stamp 未变（forceResync）也不读 getLineCount",
                    f.lineCountReads == beforeSlow,
                    "reads=" + f.lineCountReads + " before=" + beforeSlow);
            check("E-13 判据读文档行数发生在 read action 内（平台 252 契约）",
                    f.lineCountReads > 0 && f.lineCountReadsOutsideReadAction == 0,
                    "reads=" + f.lineCountReads + " outside=" + f.lineCountReadsOutsideReadAction);
        } finally {
            f.dispose();
        }
    }

    /**
     * 与生产同一条跳变 + 同一条时间线，用独立 {@code SpringTrail} 驱动出参照几何。
     * gate=true → N1；gate=false → 0.9.165。
     *
     * <p><b>参照的独立性</b>：E 组参照走的是同一条 {@code updateClocked}，因此它对「判据传参 /
     * 接线」敏感，但对「时钟规则本身被改坏」不独立；后者由 D 组的 {@code legacyTick}
     * 参照（不经过时钟）守门。两组互为补充。
     */
    private static double[] referenceAfterJump(Harness h, double[] start, double[] end,
                                               double w, double height, boolean gate)
            throws Exception {
        Object ref = FirstFrameClockProbe.newTrail(h.cfg);
        FirstFrameClockProbe.setCrossShapeExperiment(ref, h.crossShapeExperiment);
        FirstFrameClockProbe.setLeadingSnap(ref, h.leadingSnap);
        FirstFrameClockProbe.place(ref, start[0], start[1], w, height);
        FirstFrameClockProbe.moveTo(ref, Integer.MAX_VALUE, end[0], end[1], w, height);
        FirstFrameClockProbe.clockedTickGated(ref, 0.02, BASE_NS,
                h.nominal(), MAX_DT, false, gate);
        FirstFrameClockProbe.markFullPaint(ref, BASE_NS + MS);
        FirstFrameClockProbe.clockedTickGated(ref, 0.020, BASE_NS + MS + 20 * MS,
                h.nominal(), MAX_DT, false, gate);
        return geometry(ref);
    }

    // ==================== W：源码接线守卫 ====================

    private static final Pattern LINE_COUNT_READ = Pattern.compile(
            "docLineGate\\.observe\\(\\s*stamp\\s*,\\s*"
                    + "editor\\.getDocument\\(\\)\\.getLineCount\\(\\)\\s*\\)",
            Pattern.DOTALL);

    private static final Pattern TICK_GATE = Pattern.compile(
            "updateClocked\\(\\s*dt\\s*,\\s*now\\s*,\\s*"
                    + "activeDelayNsForTarget\\(\\)\\s*/\\s*1_000_000_000\\.0\\s*,"
                    + "\\s*MAX_DT\\s*,\\s*tickRecovery\\s*,\\s*n1Gate\\s*\\)",
            Pattern.DOTALL);

    private static final Pattern GATE_BLOCK = Pattern.compile(
            "docLineGate\\.stampChanged\\(stamp\\)\\)\\s*\\{([^}]*)\\}", Pattern.DOTALL);

    private static void productionWiring() throws Exception {
        Path root = locateRepoRoot();
        if (root == null) {
            check("W-0 必须能定位仓库根（找不到说明门禁的 -Dneovide.repo 没传）",
                    false, "未找到 CLAUDE.md");
            return;
        }
        String text;
        try {
            text = new String(Files.readAllBytes(root.resolve(
                    "src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java")),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            check("W-0 读取 CaretAnimator.java 失败", false, e.toString());
            return;
        }
        check("W-1 行数来源必须是文档（Document.getLineCount），由 stamp 门控",
                LINE_COUNT_READ.matcher(text).find(),
                "模式：" + LINE_COUNT_READ.pattern());
        check("W-2 每 tick 开头必须 beginTick，且在顶层快速路径早退之前",
                text.contains("docLineGate.beginTick()")
                        && text.indexOf("docLineGate.beginTick()")
                        < text.indexOf("tickPathTrace(traceId, \"fast\")"), "");
        check("W-5 tick() 必须把 recheckNextFrame 搬到 recheckThisFrame（行首锚定，排除注释）",
                Pattern.compile("(?m)^\\s*recheckThisFrame\\.addAll\\(recheckNextFrame\\);")
                        .matcher(text).find(), "");
        check("W-3 生产 tick 调用点必须把 n1Gate 传给 updateClocked",
                TICK_GATE.matcher(text).find(),
                "模式：" + TICK_GATE.pattern());
        java.util.regex.Matcher gm = GATE_BLOCK.matcher(text);
        String block = gm.find() ? gm.group(1) : "";
        check("W-4 判据 try 体内不含时间阈值 / 按键计时（只读文档行数）",
                block.contains("getLineCount()")
                        && !block.contains("nanoTime") && !block.contains("currentTimeMillis"),
                "块=" + block.trim());
        String[] instanceFields = {"docLineGate", "lastTickDocLinesChanged",
                "recheckCorrectionThisFrame", "docLineReadWarned"};
        boolean w6 = true;
        try {
            for (String f : instanceFields) {
                if (java.lang.reflect.Modifier.isStatic(modifiers(CaretAnimator.class, f))) {
                    w6 = false;
                }
            }
            if (!java.lang.reflect.Modifier.isFinal(modifiers(CaretAnimator.class, "docLineGate"))) {
                w6 = false;
            }
        } catch (NoSuchFieldException e) {
            w6 = false;
        }
        check("W-6 判据状态必须是实例字段（static 会让多编辑器互相污染）", w6, "");
        check("W-7 CaretAnimator 的 tick 调用点不得出现 5 参 updateClocked( 调用（只允许 6 参）",
                !Pattern.compile("updateClocked\\([^;]*tickRecovery\\s*\\)")
                        .matcher(text).find(), "");
        check("W-8 纠正帧集合必须每 tick 清零，且在 refreshTarget 之前",
                text.contains("recheckCorrectionThisFrame.clear()")
                        && text.indexOf("recheckCorrectionThisFrame.clear()")
                        < text.indexOf("boolean moved = refreshTarget(now)"), "");
    }

    private static int modifiers(Class<?> c, String field) throws Exception {
        return c.getDeclaredField(field).getModifiers();
    }

    private static Path locateRepoRoot() {
        String prop = System.getProperty("neovide.repo");
        if (prop != null && !prop.isEmpty()) {
            Path p = Paths.get(prop);
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p.toAbsolutePath().normalize();
            }
        }
        Path p = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        for (int i = 0; i < 5 && p != null; i++) {
            if (Files.isRegularFile(p.resolve("CLAUDE.md"))) {
                return p;
            }
            p = p.getParent();
        }
        return null;
    }

    // ==================== 端到端桩 ====================

    /**
     * 驱动真实 {@code CaretAnimator}：Editor / CaretModel / Caret / Document / SelectionModel /
     * InlayModel 全部是动态代理桩（与 VReadAction 同一写法）。
     *
     * <p>可变状态：{@link #vp}（视觉位置）、{@link #stamp}（文档修改戳）、
     * {@link #lineCount}（文档行数）、{@link #yShiftRows}（模拟平台布局晚一帧）。
     */
    private static final class Harness {
        final NeovideConfig cfg = NeovideCaretManager.getConfig();
        VisualPosition vp = new VisualPosition(0, 0);
        long stamp = 1L;
        int lineCount = 100;
        int yShiftRows = 0;
        int lineCountReads;
        int lineCountReadsOutsideReadAction;

        final CaretAnimator animator;
        final boolean crossShapeExperiment;
        final boolean leadingSnap;
        private final Method refresh;
        private final Method tickSpring;
        private final Method activeDelayNs;
        private final Field activeTrailsField;
        private final Field recheckNextField;
        private final Field recheckThisField;
        private final Field recheckCorrectionField;
        private final Field forceResyncField;
        private final Field docLineGateField;

        Harness() throws Exception {
            // 与 D 组同一份时长，避免默认值变化让 E 组的区分力漂移。
            cfg.animationLength = 0.1f;
            cfg.shortAnimationLength = 0.11f;
            Caret primaryCaret = (Caret) Proxy.newProxyInstance(
                    VDragScope.class.getClassLoader(),
                    new Class<?>[]{Caret.class},
                    (p, m, args) -> {
                        switch (m.getName()) {
                            case "getVisualPosition":
                                return vp;
                            case "getOffset":
                                return CARET_OFFSET;
                            case "getLogicalPosition":
                                return new com.intellij.openapi.editor.LogicalPosition(
                                        vp.line, vp.column);
                            case "hasSelection":
                                return false;
                            case "getLeadSelectionPosition":
                                return vp;
                            case "getLeadSelectionOffset":
                                return CARET_OFFSET;
                            case "toString":
                                return "FakeCaret";
                            case "hashCode":
                                return 99;
                            case "equals":
                                return p == args[0];
                            default:
                                return V0Env.defaultValue(m.getReturnType());
                        }
                    });

            List<Caret> carets = new ArrayList<>();
            carets.add(primaryCaret);

            CaretModel model = (CaretModel) Proxy.newProxyInstance(
                    VDragScope.class.getClassLoader(),
                    new Class<?>[]{CaretModel.class},
                    (p, m, args) -> {
                        switch (m.getName()) {
                            case "getVisualPosition":
                                return vp;
                            case "getOffset":
                                return CARET_OFFSET;
                            case "getPrimaryCaret":
                                return primaryCaret;
                            case "getAllCarets":
                                return carets;
                            case "addCaretListener":
                            case "removeCaretListener":
                                return null;
                            default:
                                return V0Env.defaultValue(m.getReturnType());
                        }
                    });

            JComponent content = new JComponent() {
                @Override
                public boolean isShowing() {
                    return true;
                }
            };
            content.setSize(900, 700);

            Document doc = (Document) Proxy.newProxyInstance(
                    VDragScope.class.getClassLoader(),
                    new Class<?>[]{Document.class},
                    (p, m, args) -> {
                        switch (m.getName()) {
                            case "getLineNumber":
                                return vp.line;
                            case "getLineStartOffset":
                                return 0;
                            case "getLineEndOffset":
                            case "getTextLength":
                                return 100000;
                            case "getModificationStamp":
                                return stamp;
                            case "getLineCount":
                                lineCountReads++;
                                if (!V0Env.inReadAction()) {
                                    lineCountReadsOutsideReadAction++;
                                }
                                return lineCount;
                            default:
                                return V0Env.defaultValue(m.getReturnType());
                        }
                    });

            InlayModel inlayModel = (InlayModel) Proxy.newProxyInstance(
                    VDragScope.class.getClassLoader(),
                    new Class<?>[]{InlayModel.class},
                    (p, m, args) -> {
                        switch (m.getName()) {
                            case "addListener":
                                return null;
                            case "hasBlockElements":
                                return false;
                            case "getBlockElementsInRange":
                                return new ArrayList<>();
                            default:
                                return V0Env.defaultValue(m.getReturnType());
                        }
                    });

            SelectionModel selection = (SelectionModel) Proxy.newProxyInstance(
                    VDragScope.class.getClassLoader(),
                    new Class<?>[]{SelectionModel.class},
                    (p, m, args) -> {
                        switch (m.getName()) {
                            case "getBlockSelectionStarts":
                            case "getBlockSelectionEnds":
                                return new int[0];
                            default:
                                return V0Env.defaultValue(m.getReturnType());
                        }
                    });

            Editor editor = (Editor) Proxy.newProxyInstance(
                    VDragScope.class.getClassLoader(),
                    new Class<?>[]{Editor.class},
                    (p, m, args) -> {
                        switch (m.getName()) {
                            case "getCaretModel":
                                return model;
                            case "visualPositionToXY":
                            case "offsetToXY":
                                return new Point(200,
                                        BASE_Y + (vp.line + yShiftRows) * LINE_HEIGHT);
                            case "offsetToVisualPosition":
                                return vp;
                            case "getDocument":
                                return doc;
                            case "getSelectionModel":
                                return selection;
                            case "getInlayModel":
                                return inlayModel;
                            case "getLineHeight":
                                return LINE_HEIGHT;
                            case "getContentComponent":
                                return content;
                            case "getEditorKind":
                                return EditorKind.MAIN_EDITOR;
                            case "isDisposed":
                                return false;
                            case "getProject":
                                return null;
                            case "toString":
                                return "FakeEditor";
                            case "hashCode":
                                return 7;
                            case "equals":
                                return p == args[0];
                            default:
                                return V0Env.defaultValue(m.getReturnType());
                        }
                    });

            Constructor<?> ctor = CaretAnimator.class.getDeclaredConstructor(
                    Editor.class, NeovideConfig.class);
            ctor.setAccessible(true);
            animator = (CaretAnimator) ctor.newInstance(editor, cfg);
            detachFromScheduler();

            refresh = CaretAnimator.class.getDeclaredMethod("refreshTarget");
            refresh.setAccessible(true);
            tickSpring = CaretAnimator.class.getDeclaredMethod("tickSpring",
                    double.class, long.class);
            tickSpring.setAccessible(true);
            activeDelayNs = CaretAnimator.class.getDeclaredMethod("activeDelayNsForTarget");
            activeDelayNs.setAccessible(true);
            activeTrailsField = CaretAnimator.class.getDeclaredField("activeTrails");
            activeTrailsField.setAccessible(true);
            recheckNextField = CaretAnimator.class.getDeclaredField("recheckNextFrame");
            recheckNextField.setAccessible(true);
            recheckThisField = CaretAnimator.class.getDeclaredField("recheckThisFrame");
            recheckThisField.setAccessible(true);
            recheckCorrectionField = CaretAnimator.class.getDeclaredField(
                    "recheckCorrectionThisFrame");
            recheckCorrectionField.setAccessible(true);
            forceResyncField = CaretAnimator.class.getDeclaredField("forceResync");
            forceResyncField.setAccessible(true);
            docLineGateField = CaretAnimator.class.getDeclaredField("docLineGate");
            docLineGateField.setAccessible(true);
            crossShapeExperiment = readBoolean(animator, "crossShapeExperiment");
            leadingSnap = readBoolean(animator, "leadingSnap");
        }

        /** Enter / 换行：文档行数 +1，stamp +1，视觉行 +1。 */
        void enterLine(int line) throws Exception {
            vp = new VisualPosition(line, 0);
            stamp++;
            lineCount++;
            refresh();
        }

        /** Backspace 合并行：文档行数 −1，stamp +1，视觉行 −1。 */
        void backspaceTo(int line) throws Exception {
            vp = new VisualPosition(line, 0);
            stamp++;
            lineCount--;
            refresh();
        }

        /** 拖选 / 方向键：只移动光标，文档不动。 */
        void moveToLine(int line) throws Exception {
            vp = new VisualPosition(line, 0);
            refresh();
        }

        /**
         * 软换行打字：文档被修改（stamp+1）、<b>逻辑行数不变</b>，只有视觉行 +1。
         * 用于证明判据来源必须是 {@code Document.getLineCount()}，不是视觉行号。
         */
        void softWrapTo(int line) throws Exception {
            vp = new VisualPosition(line, 0);
            stamp++;
            refresh();
        }

        void refresh() throws Exception {
            refresh.invoke(animator);
        }

        /** 让下一帧走慢路径（复刻字号 / inlay / 模式切换等既有触发源）。 */
        void forceResync() throws Exception {
            Field f = CaretAnimator.class.getDeclaredField("forceResync");
            f.setAccessible(true);
            f.setBoolean(animator, true);
        }

        void tick(double dtSeconds, long nowNanos) throws Exception {
            tickSpring.invoke(animator, dtSeconds, nowNanos);
        }

        double nominal() throws Exception {
            return ((Long) activeDelayNs.invoke(animator)) / 1e9;
        }

        Object trail() throws Exception {
            List<?> list = (List<?>) activeTrailsField.get(animator);
            return list.get(0);
        }

        boolean gateChanged() throws Exception {
            Object gate = docLineGateField.get(animator);
            return FirstFrameClockProbe.docGateChangedThisTick(gate);
        }

        /**
         * 复刻 {@code tick()} 开头对 recheck 集合的搬运（下一帧生效集合 = 上一帧登记的 pending）。
         * 探针直接调 {@code refreshTarget}，不会经过 tick()，所以必须手动搬一次。
         */
        @SuppressWarnings("unchecked")
        void moveRecheckSet() throws Exception {
            Set<Object> next = (Set<Object>) recheckNextField.get(animator);
            Set<Object> cur = (Set<Object>) recheckThisField.get(animator);
            Set<Object> correction = (Set<Object>) recheckCorrectionField.get(animator);
            cur.clear();
            cur.addAll(next);
            next.clear();
            // 生产 tick() 同时清纠正集；不复刻会让陈旧成员跨 tick 残留。
            correction.clear();
        }

        /** 慢路径是否真的走到底并消费了 forceResync（证明 E-12b 的「慢路径」成立）。 */
        boolean forceResyncPending() throws Exception {
            return forceResyncField.getBoolean(animator);
        }

        double[] center(Object trail) throws Exception {
            return new double[]{readDouble(trail, "centerX"), readDouble(trail, "centerY")};
        }

        double width(Object trail) throws Exception {
            return readDouble(trail, "width");
        }

        double height(Object trail) throws Exception {
            return readDouble(trail, "height");
        }

        boolean jumped(Object trail) throws Exception {
            Field f = trail.getClass().getDeclaredField("jumped");
            f.setAccessible(true);
            return f.getBoolean(trail);
        }

        double capDt(Object trail) throws Exception {
            Field clockField = trail.getClass().getDeclaredField("clock");
            clockField.setAccessible(true);
            Object clock = clockField.get(trail);
            Field cap = clock.getClass().getDeclaredField("capDt");
            cap.setAccessible(true);
            return cap.getDouble(clock);
        }

        void dispose() {
            try {
                animator.dispose();
            } catch (Throwable ignored) {
                // 探针收尾：dispose 失败不改变已得到的断言结论
            }
        }

        private static boolean readBoolean(Object target, String field) throws Exception {
            Field f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.getBoolean(target);
        }

        private static double readDouble(Object target, String field) throws Exception {
            Field f = target.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.getDouble(target);
        }

        private void detachFromScheduler() throws Exception {
            Class<?> rs = Class.forName(
                    "com.github.yyyolo7a79.neovidecursor.ui.RenderScheduler");
            Method unreg = rs.getDeclaredMethod("unregister", CaretAnimator.class);
            unreg.setAccessible(true);
            unreg.invoke(null, animator);
        }
    }

    // ==================== 夹具 / 工具 ====================

    private static NeovideConfig config() {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.11f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
        return cfg;
    }

    /** 跨行跳变：新目标在下方 60px、右方 70px。 */
    private static Object crossJumped() {
        Object t = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.setCrossShapeExperiment(t, false);
        FirstFrameClockProbe.place(t, 100.0, 100.0, W, H);
        FirstFrameClockProbe.moveTo(t, Integer.MAX_VALUE, 170.0, 160.0, W, H);
        return t;
    }

    /** 短跳（打字 / 删字）：同一行右移 12px，charsMoved = 0。 */
    private static Object shortJumped() {
        Object t = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.setCrossShapeExperiment(t, false);
        FirstFrameClockProbe.place(t, 100.0, 100.0, W, H);
        FirstFrameClockProbe.moveTo(t, 0, 112.0, 100.0, W, H);
        return t;
    }

    private static double[] geometry(Object trail) {
        double[] x = new double[4];
        double[] y = new double[4];
        FirstFrameClockProbe.tickGeometry(trail, x, y);
        return xy(x, y);
    }

    private static double[] xy(double[] x, double[] y) {
        double[] out = new double[8];
        for (int i = 0; i < 4; i++) {
            out[i * 2] = x[i];
            out[i * 2 + 1] = y[i];
        }
        return out;
    }

    private static boolean same(double[] a, double[] b) {
        return Arrays.equals(a, b);
    }

    private static boolean sameApprox(double[] a, double[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            if (Math.abs(a[i] - b[i]) > EPS_GEOM) {
                return false;
            }
        }
        return true;
    }

    private static boolean approx(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    private static String fmt(double[] a) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < a.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.3f", a[i]));
        }
        return sb.append(']').toString();
    }

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            pass++;
            System.out.println("PASS " + name);
        } else {
            fail++;
            System.out.println("FAIL " + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
        }
    }

    private static void finish() {
        System.out.println();
        System.out.printf("=== V-DRAG-SCOPE 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-DRAG-SCOPE RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-DRAG-SCOPE RESULT: ALL PASS");
        // AWT 的 EventQueue 线程不是守护线程（与 VReadAction / VInlay 同理）。
        System.exit(0);
    }

    private VDragScope() {
    }
}
