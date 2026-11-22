import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.ui.FirstFrameClockProbe;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * V-NOMINAL-STEP —— 跨行动画「每拍最多一个标称帧、欠账不补」守门（N1/N2，2026-11-21）。
 *
 * <p><b>它抓什么 bug</b>：Enter / Backspace 后 EDT 被占（{@code 实机直接}），卡顿结束后
 * {@code TrailClock.tickDt} 按真实流逝时间喂弹簧（录制里 tick 1251 墙钟 25.29ms，
 * 实际喂约 12ms），同一个角在一拍里走一大段 —— 用户看到的「跳变」。
 * N1 把非暂停 / 非 recovery / 非兜底 tick 的步长截到标称帧（240 Hz = 4.17ms）
 * 并<b>丢弃</b>超出部分。
 *
 * <p><b>2026-11-22 N2-zero 契约变更，非缺陷</b>：gate=true 的完整 paint 不再外推
 * （{@code TrailClock.paintDelta} 在上限有效时直接返回 0），画的就是最近一次 tick 的几何。
 * 原来「N2 = 外推上限一个标称帧」的断言方向已改为「外推量 = 0」；gate=false 时仍按
 * {@code MAX_DT} 外推（见 {@code VDragScope} D-4）。
 *
 * <p><b>探针不复刻算法</b>：弹簧、rank、跳变分配、时钟规则全部走生产类
 * （{@link FirstFrameClockProbe} 只是一行转发，见 CLAUDE.md 陷阱 3）。
 * 探针自己只做「与一个按已知步长推进的参照 trail 逐位比对」和源码结构检查。
 *
 * <p><b>变异测试记录</b>（改坏 → 哪条红，详见 REPORT）：
 * <ul>
 *   <li>tickDt 上限改回 {@code maxDt} → N1-a 红；</li>
 *   <li>时钟改成「记账」（只推进已用步长）→ N1-b 红；</li>
 *   <li>删掉 gate=true 的 paint 早退 → N2-c1 红；</li>
 *   <li>{@code !active} 分支也截断 → N1-d / N1-e 红；</li>
 *   <li>R2 兜底分支也截断 → N1-f2 红。</li>
 * </ul>
 */
public final class VNominalStep {

    private static int pass;
    private static int fail;

    private static final double W = 2.0;
    private static final double H = 20.0;

    /** 生产 240 Hz：{@code 1_000_000_000L / 240 = 4_166_666 ns}（整数除法）→ 4.166666 ms。 */
    private static final double NOMINAL_DT = 1.0 / 240;
    private static final double MAX_DT = 1.0 / 30;

    private static final int PAD = 11;
    private static final long BASE_NS = 7_000_000_000_000L;
    private static final long MS = 1_000_000L;

    /** 外推与真实推进共用同一份闭式解，只差浮点舍入（VFirstFrameClock AC-5a 实测 ≤ 1e-6）。 */
    private static final double EPS_GEOM = 1e-6;

    private static final java.awt.Rectangle PAINTABLE =
            new java.awt.Rectangle(0, 0, 1920, 1200);

    public static void main(String[] args) {
        System.out.println("=== V-NOMINAL-STEP：跨行动画每拍一个标称帧（N1/N2，2026-11-21）===");

        n1Cap();
        nominalSource();
        wallGapVsProvided();
        n1NoRepayment();
        n2PaintCapAndNoShrink();
        shortJumpBitIdentical();
        inactiveTickPassthrough();
        r2PauseAndFallbackUnchanged();
        recoveryPassthrough();
        productionWiring();

        System.out.println();
        System.out.printf("=== V-NOMINAL-STEP 结果：PASS %d，FAIL %d ===%n", pass, fail);
        if (fail > 0) {
            System.out.println("V-NOMINAL-STEP RESULT: FAILED");
            System.exit(1);
        }
        System.out.println("V-NOMINAL-STEP RESULT: ALL PASS");
    }

    // ==================== N1-a：25ms 墙钟间隔只推进一个标称帧 ====================

    private static void n1Cap() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        // R2 在 0.3ms 后的首次完整 paint 结束，clock 锚到 BASE+0.3ms。
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 300_000L);
        // 卡顿：tick 墙钟间隔 24.7ms（远大于标称帧，也小于 MAX_DT）。
        long t1 = BASE_NS + 25 * MS;
        FirstFrameClockProbe.clockedTick(t, 0.025, t1, NOMINAL_DT, MAX_DT, false);
        double[] got = geometry(t);

        // 参照 1：物理上正好推进一个标称帧（第二个 tick 也只推进标称帧）。
        Object refNominal = crossJumped();
        FirstFrameClockProbe.legacyTick(refNominal, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refNominal, NOMINAL_DT);

        // 参照 2：改造前行为 —— 按墙钟 25ms 喂。
        Object refWall = crossJumped();
        FirstFrameClockProbe.legacyTick(refWall, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refWall, 0.025);

        // 参照 3：误用 MAX_DT（33.3ms）喂。
        Object refMax = crossJumped();
        FirstFrameClockProbe.legacyTick(refMax, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refMax, MAX_DT);

        check("N1-a 25ms 墙钟间隔的非跳变 tick：步长 = 标称帧（4.17ms），几何与参照逐位相同",
                same(got, geometry(refNominal)),
                "got=" + fmt(got) + " ref=" + fmt(geometry(refNominal)));
        check("N1-a' 步长 ≠ 墙钟 25ms（改造前行为）",
                !same(got, geometry(refWall)), "");
        check("N1-a'' 步长 ≠ MAX_DT 33.3ms",
                !same(got, geometry(refMax)), "");
    }

    // ==================== N1-a2：标称帧来源 & R1 的参数 ====================

    /**
     * 审查 M2：所有跳变夹具若都传 {@code providedDt == nominalDt}，
     * 把 {@code onJump} 写成 {@code this.nominalDt = providedDt} 或让 R1 用 providedDt
     * 都无法被抓到。这里让两者不同（25ms vs 4.17ms）。
     */
    private static void nominalSource() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, 0.025, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 300_000L);
        FirstFrameClockProbe.clockedTick(t, 0.010, BASE_NS + 10 * MS,
                NOMINAL_DT, MAX_DT, false);
        double[] got = geometry(t);

        Object ref = crossJumped();
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);   // R1 = 标称帧，不是 25ms
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);   // 9.7ms 墙钟差被截到 4.17ms

        check("N1-a2 跳变 providedDt(25ms)≠nominal(4.17ms)：R1 与后续上限都用 nominal",
                same(got, geometry(ref)),
                "got=" + fmt(got) + " ref=" + fmt(geometry(ref)));
    }

    // ==================== N1-a3：步长来自墙钟差，不是 providedDt ====================

    /**
     * 审查 LOW-4：N1-a 里 providedDt 与墙钟差都超过上限，区分不了两种实现。
     * 这里 R2 锚点之后墙钟只差 1ms，而调用方给的 providedDt 是 21ms。
     */
    private static void wallGapVsProvided() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 20 * MS);   // clock 锚到 +20ms
        FirstFrameClockProbe.clockedTick(t, 0.021, BASE_NS + 21 * MS,
                NOMINAL_DT, MAX_DT, false);
        double[] got = geometry(t);

        Object ref = crossJumped();
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(ref, 0.001);          // 正确的墙钟差 = 1ms

        Object providedRef = crossJumped();
        FirstFrameClockProbe.legacyTick(providedRef, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(providedRef, NOMINAL_DT);   // 误用 providedDt → 被截到 4.17ms

        check("N1-a3 步长 = tickNanos−clockNanos（1ms），不是调用方的 providedDt（21ms）",
                same(got, geometry(ref)) && !same(got, geometry(providedRef)),
                "got=" + fmt(got) + " ref=" + fmt(geometry(ref)));
    }

    // ==================== N1-b：欠账不补 ====================

    private static void n1NoRepayment() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 300_000L);
        // 卡顿拍：丢掉了约 20.5ms。
        FirstFrameClockProbe.clockedTick(t, 0.025, BASE_NS + 25 * MS,
                NOMINAL_DT, MAX_DT, false);
        // 下一个正常帧（4.0ms，严格小于标称帧，避免撞上「略超会被截」的边界）：
        // 只应推进 4.0ms，不能把丢掉的时间补回来。
        long t2 = BASE_NS + 25 * MS + 4 * MS;
        FirstFrameClockProbe.clockedTick(t, 0.004, t2, NOMINAL_DT, MAX_DT, false);
        double[] got = geometry(t);

        Object ref = crossJumped();
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(ref, 0.004);

        // 记账实现的形状：下一拍再吃一个标称帧（欠账要还）。
        Object repay = crossJumped();
        FirstFrameClockProbe.legacyTick(repay, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(repay, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(repay, NOMINAL_DT);

        check("N1-b 欠账不补：卡顿后的第一个正常帧只推进 4.0ms",
                same(got, geometry(ref)),
                "got=" + fmt(got) + " ref=" + fmt(geometry(ref)));
        check("N1-b' 不是「记账后还债」的结果（不等于再推进一个标称帧）",
                !same(got, geometry(repay)), "");

        // 抖动略超标称帧（4.2ms）：N1 也会截到 4.17ms —— 这是定义代价，不是缺陷。
        Object jitter = crossJumped();
        FirstFrameClockProbe.clockedTick(jitter, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.markFullPaint(jitter, BASE_NS + 300_000L);
        FirstFrameClockProbe.clockedTick(jitter, 0.025, BASE_NS + 25 * MS,
                NOMINAL_DT, MAX_DT, false);
        long tj = BASE_NS + 25 * MS + Math.round(0.0042 * 1e9);
        FirstFrameClockProbe.clockedTick(jitter, 0.0042, tj, NOMINAL_DT, MAX_DT, false);

        Object refJitter = crossJumped();
        FirstFrameClockProbe.legacyTick(refJitter, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refJitter, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refJitter, NOMINAL_DT);
        Object refUncapped = crossJumped();
        FirstFrameClockProbe.legacyTick(refUncapped, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refUncapped, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refUncapped, 0.0042);

        check("N1-b2 抖动略超标称帧（4.2ms）也被截到 4.17ms（N1 的定义代价）",
                same(geometry(jitter), geometry(refJitter))
                        && !same(geometry(jitter), geometry(refUncapped)), "");
    }

    // ==================== N2-c：gate=true 的完整 paint 不外推 ====================
    // 【2026-11-22 N2-zero 契约变更，非缺陷】旧契约是「paint 外推上限 = 一个标称帧」；
    // 新契约是「gate=true 的完整 paint 只画最近一次 tick 的几何，外推量 = 0」。
    // 断言方向随之变更，断言没有删除：仍然逐位对照生产 tick 几何。

    private static void n2PaintCapAndNoShrink() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.markFullPaint(t, BASE_NS + 300_000L);
        long t1 = BASE_NS + 25 * MS;
        FirstFrameClockProbe.clockedTick(t, 0.025, t1, NOMINAL_DT, MAX_DT, false);   // 状态 S1

        // ---- c1：paint 在 t1+25ms。gate=true：不外推，几何 = 最近 tick 的几何 ----
        long p1 = t1 + 25 * MS;
        double[] x = new double[4];
        double[] y = new double[4];
        boolean full1 = FirstFrameClockProbe.resolvePaintGeometry(t, p1, MAX_DT, PAD, null,
                PAINTABLE, x, y);
        double[] early = xy(x, y);

        Object refTick = crossJumped();
        FirstFrameClockProbe.legacyTick(refTick, NOMINAL_DT);   // 跳变帧
        FirstFrameClockProbe.legacyTick(refTick, NOMINAL_DT);   // t1 的 tick

        // 旧契约的形状（再外推一个标称帧）：本探针要证明它已不再发生。
        Object refOldExtrapolate = crossJumped();
        FirstFrameClockProbe.legacyTick(refOldExtrapolate, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refOldExtrapolate, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refOldExtrapolate, NOMINAL_DT);

        // 误放行的两种形状：按墙钟 25ms / 按 MAX_DT 外推。
        Object refWall = crossJumped();
        FirstFrameClockProbe.legacyTick(refWall, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refWall, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refWall, 0.025);

        Object refMax = crossJumped();
        FirstFrameClockProbe.legacyTick(refMax, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refMax, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refMax, MAX_DT);

        check("N2-c1 gate=true paint 距上一 tick 25ms：几何 = 最近 tick 几何（外推量 0）",
                full1 && sameApprox(early, geometry(refTick)),
                "early=" + fmt(early) + " ref=" + fmt(geometry(refTick)));
        check("N2-c1' 不再外推一个标称帧（旧契约形状）",
                !sameApprox(early, geometry(refOldExtrapolate)), "");
        check("N2-c1'' 外推 ≠ 墙钟 25ms", !sameApprox(early, geometry(refWall)), "");
        check("N2-c1''' 外推 ≠ MAX_DT 33.3ms", !sameApprox(early, geometry(refMax)), "");

        // ---- c2：下一次 tick 在 p1+1ms（距上一个 tick 26ms，N1 仍截到标称帧）；
        //      之后 0.1ms 的 paint 必须等于这次 tick 的几何（gate=true 不外推）----
        long t2 = p1 + MS;
        FirstFrameClockProbe.clockedTick(t, 0.001, t2, NOMINAL_DT, MAX_DT, false);
        long p2 = t2 + 100_000L;
        boolean full2 = FirstFrameClockProbe.resolvePaintGeometry(t, p2, MAX_DT, PAD, null,
                PAINTABLE, x, y);
        double[] late = xy(x, y);

        double[] target = settledGeometry();
        double earlyDist = distanceTo(early, target);
        double lateDist = distanceTo(late, target);
        check("N2-c2 下一 tick 后的 paint 不比上一次 paint 更远离目标（不缩回）",
                full2 && lateDist <= earlyDist + EPS_GEOM,
                "earlyDist=" + fmt(earlyDist) + " lateDist=" + fmt(lateDist));

        // 【2026-11-22 N2-zero 契约变更，非缺陷】t2 的 tick 与 clock（t1）相差 26ms，
        // N1 把它截到标称帧，所以参照是「跳变帧 + t1 + t2」三个标称帧；
        // 旧契约还会在 p2 再外推 0.1ms，新契约不外推。
        Object refAdvance = crossJumped();
        FirstFrameClockProbe.legacyTick(refAdvance, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refAdvance, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refAdvance, NOMINAL_DT);
        check("N2-c2' 该 paint 的几何 = 后续 tick 几何（不再要求「标称帧 + 0.1ms」）",
                sameApprox(late, geometry(refAdvance)),
                "late=" + fmt(late) + " ref=" + fmt(geometry(refAdvance)));
        // 旧契约的形状（再多外推 0.1ms）：本探针要证明它已不再发生。
        Object refOldP2 = crossJumped();
        FirstFrameClockProbe.legacyTick(refOldP2, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refOldP2, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refOldP2, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refOldP2, 0.0001);
        check("N2-c2'' gate=true 的 paint 不再多外推 0.1ms（旧契约形状）",
                !sameApprox(late, geometry(refOldP2)), "");
    }

    // ==================== N1-d：短跳（打字 / 删字）逐位不变 ====================

    private static void shortJumpBitIdentical() {
        Object a = shortJumped();
        Object b = shortJumped();
        long t = BASE_NS;
        boolean identical = true;
        double[] dts = {0.025, 0.0069, 0.0069, 0.0123, 0.0069, 0.0069};
        for (double dt : dts) {
            t += Math.round(dt * 1e9);
            FirstFrameClockProbe.clockedTick(a, dt, t, NOMINAL_DT, MAX_DT, false);
            FirstFrameClockProbe.legacyTick(b, dt);
            identical &= same(geometry(a), geometry(b));
        }
        check("N1-d 短跳：25ms / 12.3ms 墙钟原样喂弹簧，与旧 update 逐位相同",
                identical, "");
        check("N1-d' 短跳全程首帧时钟不激活",
                !FirstFrameClockProbe.clockActive(a), "");
    }

    // ==================== N1-e：时钟未激活时原样返回 providedDt ====================

    private static void inactiveTickPassthrough() {
        // 短跳先让弹簧动起来（首帧时钟保持未激活），再喂一个 25ms 的 tick：
        // 必须原样推进 25ms。若有人在 !active 分支也套标称帧，几何会不同。
        Object a = shortJumped();
        Object b = shortJumped();
        FirstFrameClockProbe.clockedTick(a, 0.005, BASE_NS, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.legacyTick(b, 0.005);
        long t1 = BASE_NS + 25 * MS;
        FirstFrameClockProbe.clockedTick(a, 0.025, t1, NOMINAL_DT, MAX_DT, false);
        FirstFrameClockProbe.legacyTick(b, 0.025);
        check("N1-e 静止 / 非跨行（active=false）：tickDt 原样返回 25ms",
                same(geometry(a), geometry(b)), "");

        // 补充：全新的静止 trail 也验证一次「没有跳变时时钟不激活」。
        Object c = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.place(c, 100.0, 100.0, W, H);
        check("N1-e' 首次定位不激活首帧时钟", !FirstFrameClockProbe.clockActive(c), "");
    }

    // ==================== N1-f：R2 暂停与 50ms 兜底不变 ====================

    private static void r2PauseAndFallbackUnchanged() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        double[] before = geometry(t);
        FirstFrameClockProbe.clockedTick(t, 0.025, BASE_NS + 10 * MS,
                NOMINAL_DT, MAX_DT, false);
        check("N1-f1 R2 暂停：25ms 的 tick 仍推进 0（不被 N1 改成标称帧）",
                same(geometry(t), before) && FirstFrameClockProbe.clockAwaiting(t), "");

        Object f = crossJumped();
        FirstFrameClockProbe.clockedTick(f, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        long late = BASE_NS + FirstFrameClockProbe.fallbackNanos() + 1;
        FirstFrameClockProbe.clockedTick(f, 0.025, late, NOMINAL_DT, MAX_DT, false);

        Object ref = crossJumped();
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(ref, 0.025);

        check("N1-f2 50ms 兜底：原样使用 providedDt（25ms），不被 N1 截成标称帧",
                same(geometry(f), geometry(ref))
                        && !FirstFrameClockProbe.clockAwaiting(f), "");

        // 【2026-11-22 审查修复】兜底拍之后的 paint 仍按旧语义外推：
        // N2-zero 只作用于正常 gate=true 动画，不得改变 recovery / 兜底路径。
        double[] fx = new double[4];
        double[] fy = new double[4];
        boolean fullFallbackPaint = FirstFrameClockProbe.resolvePaintGeometry(
                f, late + 3 * MS, MAX_DT, PAD, null, PAINTABLE, fx, fy);
        Object refFallbackPaint = crossJumped();
        FirstFrameClockProbe.legacyTick(refFallbackPaint, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refFallbackPaint, 0.025);
        FirstFrameClockProbe.legacyTick(refFallbackPaint, 0.003);
        check("N1-f2b 50ms 兜底后的 paint 仍外推 3ms（不套用 N2-zero）",
                fullFallbackPaint && sameApprox(xy(fx, fy), geometry(refFallbackPaint)),
                "painted=" + fmt(xy(fx, fy)) + " ref=" + fmt(geometry(refFallbackPaint)));
    }

    // ==================== N1-f3：recovery 分支原样返回 providedDt ====================

    private static void recoveryPassthrough() {
        Object t = crossJumped();
        FirstFrameClockProbe.clockedTick(t, NOMINAL_DT, BASE_NS, NOMINAL_DT, MAX_DT, false);
        // 跳变后 30ms 来了一拍 recovery：应原样推进 20ms，不被 N1 截断。
        FirstFrameClockProbe.clockedTick(t, 0.02, BASE_NS + 30 * MS, NOMINAL_DT, MAX_DT, true);
        double[] got = geometry(t);

        Object ref = crossJumped();
        FirstFrameClockProbe.legacyTick(ref, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(ref, 0.02);

        check("N1-f3 recovery 帧：原样使用 providedDt（20ms），不被 N1 截成标称帧",
                same(got, geometry(ref)), "");

        // 【2026-11-22 审查修复】recovery 拍之后的 paint 仍按旧语义外推。
        double[] rx = new double[4];
        double[] ry = new double[4];
        boolean fullRecoveryPaint = FirstFrameClockProbe.resolvePaintGeometry(
                t, BASE_NS + 33 * MS, MAX_DT, PAD, null, PAINTABLE, rx, ry);
        Object refRecoveryPaint = crossJumped();
        FirstFrameClockProbe.legacyTick(refRecoveryPaint, NOMINAL_DT);
        FirstFrameClockProbe.legacyTick(refRecoveryPaint, 0.02);
        FirstFrameClockProbe.legacyTick(refRecoveryPaint, 0.003);
        check("N1-f3b recovery 后的 paint 仍外推 3ms（不套用 N2-zero）",
                fullRecoveryPaint && sameApprox(xy(rx, ry), geometry(refRecoveryPaint)),
                "painted=" + fmt(xy(rx, ry)) + " ref=" + fmt(geometry(refRecoveryPaint)));
    }

    // ==================== N1-g：生产接线（标称帧来源） ====================

    /**
     * N1-g 的契约在阶段 D（2026-11-21）变更：生产 tick 调用点新增第 6 个实参
     * {@code n1Gate}（文档行数判据，见 {@code VDragScope} W-3）。
     * <b>断言目的不变</b>：标称帧仍必须来自 {@code activeDelayNsForTarget()/1e9}；
     * 只跟随调用形状增加一个参数。这是契约变更，不是缺陷。
     */
    private static final Pattern TICK_CALL = Pattern.compile(
            "updateClocked\\(\\s*dt\\s*,\\s*now\\s*,\\s*"
                    + "activeDelayNsForTarget\\(\\)\\s*/\\s*1_000_000_000\\.0\\s*,"
                    + "\\s*MAX_DT\\s*,\\s*tickRecovery\\s*(?:,\\s*[^)]*)?\\)",
            Pattern.DOTALL);

    private static void productionWiring() {
        Path root = locateRepoRoot();
        if (root == null) {
            check("N1-g 必须能定位仓库根（找不到说明门禁的 -Dneovide.repo 没传）",
                    false, "未找到 CLAUDE.md");
            return;
        }
        Path animator = root.resolve(
                "src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java");
        String text;
        try {
            text = new String(Files.readAllBytes(animator), StandardCharsets.UTF_8);
        } catch (IOException e) {
            check("N1-g 读取 CaretAnimator.java 失败", false, e.toString());
            return;
        }
        check("N1-g 生产 tick 调用点把 activeDelayNsForTarget()/1e9 作为标称帧传入",
                TICK_CALL.matcher(text).find(),
                "模式：" + TICK_CALL.pattern());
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

    // ==================== 夹具 ====================

    private static NeovideConfig config() {
        NeovideConfig cfg = new NeovideConfig();
        cfg.animationLength = 0.1f;
        cfg.shortAnimationLength = 0.11f;
        cfg.trailSize = 1.0f;
        cfg.typingMaxChars = 3f;
        cfg.trailFactors = NeovideCursorSettings.deriveTrailFactors(4.5f, 0f, 0f);
        return cfg;
    }

    /** 跨行跳变（Enter / Backspace 一类）：新目标在下方 60px、右方 70px。 */
    private static Object crossJumped() {
        Object t = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.setCrossShapeExperiment(t, false);
        FirstFrameClockProbe.place(t, 100.0, 100.0, W, H);
        FirstFrameClockProbe.moveTo(t, Integer.MAX_VALUE, 170.0, 160.0, W, H);
        return t;
    }

    /** 短跳（打字 / 删字一类）：同一行右移 12px，charsMoved = 0。 */
    private static Object shortJumped() {
        Object t = FirstFrameClockProbe.newTrail(config());
        FirstFrameClockProbe.setCrossShapeExperiment(t, false);
        FirstFrameClockProbe.place(t, 100.0, 100.0, W, H);
        FirstFrameClockProbe.moveTo(t, 0, 112.0, 100.0, W, H);
        return t;
    }

    /** 终态几何：一帧 1s 必然超过任何 animationLength，弹簧直接归位。 */
    private static double[] settledGeometry() {
        Object t = crossJumped();
        FirstFrameClockProbe.legacyTick(t, 1.0);
        return geometry(t);
    }

    // ==================== 工具 ====================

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

    private static double distanceTo(double[] g, double[] target) {
        double sum = 0;
        for (int i = 0; i < g.length; i++) {
            sum += Math.abs(g[i] - target[i]);
        }
        return sum;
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

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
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

    private VNominalStep() {
    }
}
