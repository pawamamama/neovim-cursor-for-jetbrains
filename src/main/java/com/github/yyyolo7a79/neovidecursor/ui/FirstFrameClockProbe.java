package com.github.yyyolo7a79.neovidecursor.ui;

import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;

/**
 * 探针用：把包私有的 {@code SpringTrail} / {@code TrailClock} 以「不透明句柄」形式转发给
 * {@code VFirstFrameClock}（照 {@link CaretAnimatorProbe} 的写法）。
 *
 * <p><b>只转发，不复刻任何算法</b>：每个方法都是生产方法的一行调用。
 * 探针断言的就是生产行为（CLAUDE.md 陷阱 3：探针复刻算法 = 假通过）。
 * 生产代码恒不调用本类。
 */
public final class FirstFrameClockProbe {
    private FirstFrameClockProbe() {
    }

    /** 新建一个生产 {@code SpringTrail}（返回不透明句柄）。 */
    public static Object newTrail(NeovideConfig config) {
        return new SpringTrail(config);
    }

    /** 跨行形状实验开关（与生产 {@code CaretAnimator} 同一入口）。 */
    public static void setCrossShapeExperiment(Object trail, boolean enabled) {
        ((SpringTrail) trail).setCrossShapeExperiment(enabled);
    }

    /** 首次定位（吸附，不触发 jump）。 */
    public static void place(Object trail, double cx, double cy, double w, double h) {
        SpringTrail t = (SpringTrail) trail;
        t.setTarget(cx, cy, w, h);
    }

    /** 一次目标变化：先写入 charsMoved（0=同行 / MAX=跨行），再 setTarget（与生产顺序一致）。 */
    public static void moveTo(Object trail, int charsMoved, double cx, double cy, double w, double h) {
        SpringTrail t = (SpringTrail) trail;
        t.applyCharsMoved(charsMoved);
        t.setTarget(cx, cy, w, h);
    }

    /** 旧语义的一帧：{@code SpringTrail.update(dt)}（不经过首帧时钟）。 */
    public static boolean legacyTick(Object trail, double dtSeconds) {
        return ((SpringTrail) trail).update(dtSeconds);
    }

    /** 生产 tick 的一帧：{@code SpringTrail.updateClocked}（R1 / R2）。 */
    public static boolean clockedTick(Object trail, double providedDtSeconds, long tickNanos,
                                      double nominalDtSeconds, double maxDtSeconds,
                                      boolean recovery) {
        return ((SpringTrail) trail).updateClocked(providedDtSeconds, tickNanos,
                nominalDtSeconds, maxDtSeconds, recovery);
    }

    /** 本 tick 的四角几何（TL,TR,BR,BL），写入 outX / outY。 */
    public static void tickGeometry(Object trail, double[] outX, double[] outY) {
        TrailCorner[] c = ((SpringTrail) trail).corners;
        for (int i = 0; i < 4; i++) {
            outX[i] = c[i].getCurrentX();
            outY[i] = c[i].getCurrentY();
        }
    }

    /** 最近一次 jump 分配到的四角时长（毫秒，TL,TR,BR,BL）。 */
    public static void durationsMs(Object trail, double[] out) {
        TrailCorner[] c = ((SpringTrail) trail).corners;
        for (int i = 0; i < 4; i++) {
            out[i] = c[i].animationLengthForProbe() * 1000.0;
        }
    }

    /** 首帧时钟是否生效中。 */
    public static boolean clockActive(Object trail) {
        return ((SpringTrail) trail).clock.isActive();
    }

    /** 是否仍在等第一次完整 paint（时钟暂停中）。 */
    public static boolean clockAwaiting(Object trail) {
        return ((SpringTrail) trail).clock.isAwaitingFirstPaint();
    }

    /** 一次完整覆盖本 trail 的 paint 画完之后：结束 R2 暂停，时钟对齐到 paint 开始时刻。 */
    public static void markFullPaint(Object trail, long paintStartNanos) {
        ((SpringTrail) trail).clock.onFullPaint(paintStartNanos);
    }

    /**
     * R3 / R4：paint 时刻应当画哪一组四角（转发 {@code SpringTrail.resolvePaintGeometry}）。
     * 不修改弹簧状态；返回 true = 本次画出的是完整覆盖的新几何。
     *
     * @param clip 本次 paint 的裁剪区；{@code null} = 无裁剪（视为完整覆盖）
     */
    public static boolean resolvePaintGeometry(Object trail, long paintStartNanos, double maxDtSeconds,
                                               int pad, java.awt.Rectangle clip,
                                               int panelWidth, int panelHeight,
                                               double[] outX, double[] outY) {
        return ((SpringTrail) trail).resolvePaintGeometry(paintStartNanos, maxDtSeconds, pad,
                clip, panelWidth, panelHeight, outX, outY);
    }

    /**
     * R4：本 trail 的重绘范围累积（转发 {@code SpringTrail.accumulateRepaintBounds}）。
     *
     * @param acc 长度 4：{@code [minX, minY, maxX, maxY]}，调用方先初始化为 (+MAX, +MAX, −MAX, −MAX)
     */
    public static void accumulateRepaintBounds(Object trail, double maxDtSeconds, double[] acc) {
        ((SpringTrail) trail).accumulateRepaintBounds(acc, maxDtSeconds);
    }

    /** R2 兜底时长（纳秒）。 */
    public static long fallbackNanos() {
        return TrailClock.FALLBACK_NANOS;
    }
}
