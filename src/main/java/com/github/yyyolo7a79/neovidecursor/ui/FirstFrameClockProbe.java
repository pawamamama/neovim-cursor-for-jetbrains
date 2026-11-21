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

    /** 前缘贴合开关（与生产 {@code CaretAnimator} 同一入口；探针复制生产 trail 的开关状态用）。 */
    public static void setLeadingSnap(Object trail, boolean enabled) {
        ((SpringTrail) trail).setLeadingSnap(enabled);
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

    /**
     * 生产 tick 的一帧：{@code SpringTrail.updateClocked}（R1 / R2）。
     * <b>N1 / N2 恒启用</b>（0.9.166 语义）—— 保留给既有探针；
     * 要测阶段 D 判据（gate=false = 0.9.165 语义）用 {@link #clockedTickGated}。
     */
    public static boolean clockedTick(Object trail, double providedDtSeconds, long tickNanos,
                                      double nominalDtSeconds, double maxDtSeconds,
                                      boolean recovery) {
        return ((SpringTrail) trail).updateClocked(providedDtSeconds, tickNanos,
                nominalDtSeconds, maxDtSeconds, recovery);
    }

    /**
     * 生产 tick 的一帧，显式给出阶段 D 判据（该跨行跳变是否因文档行数变化而启用 N1 / N2）。
     * {@code docLinesChanged=false} 时 tick / paint 的步长上限退回 {@code maxDt}（0.9.165）。
     */
    public static boolean clockedTickGated(Object trail, double providedDtSeconds, long tickNanos,
                                           double nominalDtSeconds, double maxDtSeconds,
                                           boolean recovery, boolean docLinesChanged) {
        return ((SpringTrail) trail).updateClocked(providedDtSeconds, tickNanos,
                nominalDtSeconds, maxDtSeconds, recovery, docLinesChanged);
    }

    // ==================== 阶段 D：文档行数判据（2026-11-21） ====================

    /** 新建一个生产 {@code TrailClock.DocLineGate}（返回不透明句柄）。 */
    public static Object newDocLineGate() {
        return new TrailClock.DocLineGate();
    }

    /** 每个 tick 开头清空上一 tick 的结果。 */
    public static void docGateBeginTick(Object gate) {
        ((TrailClock.DocLineGate) gate).beginTick();
    }

    /** 文档修改戳是否变了（变了才需要读行数）。 */
    public static boolean docGateStampChanged(Object gate, long stamp) {
        return ((TrailClock.DocLineGate) gate).stampChanged(stamp);
    }

    /** 读到文档行数之后交给判据（首次读数只建基线）。 */
    public static void docGateObserve(Object gate, long stamp, int lineCount) {
        ((TrailClock.DocLineGate) gate).observe(stamp, lineCount);
    }

    /** 本帧行数读取失败：推进 stamp 并让行数基线失效（下一次成功读取只重建基线）。 */
    public static void docGateSkip(Object gate, long stamp) {
        ((TrailClock.DocLineGate) gate).skip(stamp);
    }

    /** 本 tick 文档行数是否变化。 */
    public static boolean docGateChangedThisTick(Object gate) {
        return ((TrailClock.DocLineGate) gate).changedThisTick();
    }

    /** 单个 trail 的判据（含 recheck 纠正帧继承）。 */
    public static boolean docLineN1Gate(boolean docLinesChangedNow, boolean previousTickChanged,
                                        boolean recheckedThisTick) {
        return TrailClock.DocLineGate.n1Gate(docLinesChangedNow, previousTickChanged,
                recheckedThisTick);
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
                                               java.awt.Rectangle paintable,
                                               double[] outX, double[] outY) {
        return ((SpringTrail) trail).resolvePaintGeometry(paintStartNanos, maxDtSeconds, pad,
                clip, paintable, outX, outY);
    }

    /**
     * 生产会请求重绘的矩形：{@code accumulateRepaintBounds} 之后套 {@code SpringTrail.repaintRect}
     * （与 {@code CaretAnimator.computeTrailBounds} 同一份公式）。单 trail。
     */
    public static java.awt.Rectangle repaintRectFor(Object trail, double maxDtSeconds, int pad) {
        double[] acc = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        ((SpringTrail) trail).accumulateRepaintBounds(acc, maxDtSeconds);
        java.awt.Rectangle r = new java.awt.Rectangle();
        SpringTrail.repaintRect(acc[0], acc[1], acc[2], acc[3], pad, r);
        return r;
    }

    /** 面板清空时 trail 是否「忘掉上一次画出的几何」（审查 L1）。 */
    public static void forgetPainted(Object trail) {
        ((SpringTrail) trail).forgetPainted();
    }

    /**
     * 探针用（只读）：本 trail 是否还记着「上一次完整画出的几何」。
     * L1 的机制断言：{@code CaretTrailPanel.clearCorners()} 之后它必须是 false，
     * 否则不完整 paint 会回退到清空前的旧几何。
     */
    public static boolean hasPainted(Object trail) {
        return ((SpringTrail) trail).hasPaintedForTelemetry();
    }

    /**
     * 经过真实面板验证 L1：先 {@code addTrailQuad} 登记，再 {@code clearCorners()}，
     * 再登记，然后用<b>不完整</b>的裁剪区 paint，读回槽位。
     * 面板清空时 trail 会忘掉旧几何，所以槽位应是新的候选几何，而不是清空前画过的那一份。
     */
    public static void paintAfterClear(NeovideConfig config, Object trail, double[] tickX,
                                       double[] tickY, int coveragePad, double maxDt,
                                       int panelW, int panelH, double[] outXY) {
        CaretTrailPanel panel = new CaretTrailPanel(config);
        panel.setBounds(0, 0, panelW, panelH);
        panel.setPaintCoverage(coveragePad, maxDt);
        panel.beginQuads();
        panel.addTrailQuad((SpringTrail) trail, tickX, tickY, 0f);
        panel.clearCorners();
        panel.beginQuads();
        panel.addTrailQuad((SpringTrail) trail, tickX, tickY, 0f);
        java.awt.Graphics2D g = scratchImage(panelW, panelH).createGraphics();
        try {
            g.setClip(new java.awt.Rectangle(0, 0, 10, 10));
            panel.paint(g);
        } finally {
            g.dispose();
        }
        System.arraycopy(panel.quadForProbe(0), 0, outXY, 0, 8);
    }

    /**
     * L1 的<b>端到端确定性</b>版本（2026-11-21 双审 M-1）：
     * 完整画一次旧几何 → 推进一个标称帧 → {@code clearCorners} → 不完整裁剪区 paint。
     * 正确实现画「新候选」；若 R4 条件忽略了 {@code hasPainted}（例如写成 {@code if (clocked)}），
     * 会画清空前的旧几何 —— 那一份在这里必然与新候选不同，所以本断言是确定性的。
     *
     * @param outOld 输出：清空前那次完整 paint 的槽位几何（8 坐标）
     * @param outPartial 输出：清空后不完整 paint 的槽位几何
     */
    public static void paintAdvanceClearThenPartial(NeovideConfig config, Object trail,
                                                    double[] tickX, double[] tickY,
                                                    double nominalDt, double maxDt,
                                                    int coveragePad, int panelW, int panelH,
                                                    double[] outOld, double[] outPartial) {
        SpringTrail t = (SpringTrail) trail;
        CaretTrailPanel panel = new CaretTrailPanel(config);
        panel.setBounds(0, 0, panelW, panelH);
        panel.setPaintCoverage(coveragePad, maxDt);
        java.awt.Graphics2D g = scratchImage(panelW, panelH).createGraphics();
        try {
            // 1) 完整 paint：画出旧几何（首次完整 paint 结束 R2，clock 锚到它）
            panel.beginQuads();
            panel.addTrailQuad(t, tickX, tickY, 0f);
            panel.paint(g);
            System.arraycopy(panel.quadForProbe(0), 0, outOld, 0, 8);
            // 2) 推进一个标称帧：clock 之后 +2 个标称帧 → 步长被截到一个标称帧
            long tickNs = t.clock.clockNanosForProbe() + Math.round(nominalDt * 2 * 1e9);
            t.updateClocked(nominalDt, tickNs, nominalDt, maxDt, false);
            // 3) 清空（forgetPainted 生效，paintedX/Y 数组仍在）
            panel.beginQuads();
            panel.addTrailQuad(t, tickX, tickY, 0f);
            panel.clearCorners();
            // 4) 不完整 paint：正确实现画新候选，忽略 hasPainted 的坏实现画旧几何
            panel.beginQuads();
            panel.addTrailQuad(t, tickX, tickY, 0f);
            g.setClip(new java.awt.Rectangle(0, 0, 10, 10));
            panel.paint(g);
            System.arraycopy(panel.quadForProbe(0), 0, outPartial, 0, 8);
        } finally {
            g.dispose();
        }
    }

    /**
     * R4：本 trail 的重绘范围累积（转发 {@code SpringTrail.accumulateRepaintBounds}）。
     *
     * @param acc 长度 4：{@code [minX, minY, maxX, maxY]}，调用方先初始化为 (+MAX, +MAX, −MAX, −MAX)
     */
    public static void accumulateRepaintBounds(Object trail, double maxDtSeconds, double[] acc) {
        ((SpringTrail) trail).accumulateRepaintBounds(acc, maxDtSeconds);
    }

    /**
     * 经过真实 {@code CaretTrailPanel.paintComponent} 走一遍 R3/R4 接线（headless，不显示）。
     *
     * <p>做的事与生产 tick 一致：{@code beginQuads → addTrailQuad(tick 几何)}（trail 非 null）
     * 或 {@code addQuad}（trail 为 null，旧接口），然后在 {@code clip} 之内调用 {@code paint}，
     * 最后读回槽位 0 的 8 个坐标。
     *
     * @param trail 登记来源的 trail；{@code null} = 走旧的 {@code addQuad}
     * @param outXY 长度 ≥ 8：x0,y0,…,x3,y3（画之后槽位里的几何）
     */
    public static void paintThroughPanel(NeovideConfig config, Object trail, double[] tickX,
                                         double[] tickY, int coveragePad, double maxDt,
                                         java.awt.Rectangle clip, int panelW, int panelH,
                                         double[] outXY) {
        CaretTrailPanel panel = new CaretTrailPanel(config);
        panel.setBounds(0, 0, panelW, panelH);
        panel.setPaintCoverage(coveragePad, maxDt);
        panel.beginQuads();
        if (trail == null) {
            panel.addQuad(tickX, tickY, 0f);
        } else {
            panel.addTrailQuad((SpringTrail) trail, tickX, tickY, 0f);
        }
        java.awt.Graphics2D g = scratchImage(panelW, panelH).createGraphics();
        try {
            if (clip != null) {
                g.setClip(clip);
            }
            panel.paint(g);
        } finally {
            g.dispose();
        }
        double[] q = panel.quadForProbe(0);
        System.arraycopy(q, 0, outXY, 0, 8);
    }

    private static java.awt.image.BufferedImage cachedImage;

    /** 复用同一张画布：每次新建几 MB 的图会把「两次 paint 之间的真实时间」拉得不可控。 */
    private static java.awt.image.BufferedImage scratchImage(int w, int h) {
        if (cachedImage == null || cachedImage.getWidth() != w || cachedImage.getHeight() != h) {
            cachedImage = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        }
        return cachedImage;
    }

    /** R2 兜底时长（纳秒）。 */
    public static long fallbackNanos() {
        return TrailClock.FALLBACK_NANOS;
    }
}
