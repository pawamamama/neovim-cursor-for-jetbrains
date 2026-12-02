package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.ui.CaretTrailPanel;
import com.intellij.openapi.diagnostic.Logger;

import javax.swing.JComponent;

/**
 * C1.1 E01 逐帧取证层的门面（schema=2；只测不改）。
 *
 * <h2>职责边界</h2>
 *
 * <p>它只在 C1 测量窗口内工作（{@code FrameTelemetry.start} 创建、
 * {@code stop} 摘走）。关闭时每个钩子先读一次 static boolean 后返回，
 * 不读几何、焦点、动画时长或 Graphics。
 *
 * <h2>零分配热路径</h2>
 *
 * <p>所有钩子只做基本类型数组写入与 {@code System.nanoTime()}；唯一的
 * 引用类型参数是生产对象（{@code TrailCorner[]} / {@code CaretTrailPanel}），
 * 只读取它们的公开只读访问器，不复制算法、不分配临时对象。
 *
 * <h2>异常保护</h2>
 *
 * <p>测量层不允许卡死生产调度或绘制：每个 public 钩子内部 catch(Throwable)，
 * 只做限流 warn，调用方（{@code CaretAnimator} / {@code CaretTrailPanel}）看到的
 * 是「本帧少一行数据」，而不是异常向上传播。
 */
public final class FrameDetailTelemetry {

    private static final Logger LOG = Logger.getInstance(FrameDetailTelemetry.class);

    /** 角序固定 TL/TR/BR/BL（与 {@code SpringTrail.CORNER_RELATIVE} 的声明顺序一致）。 */
    private static final double[] REL_X = {-0.5, 0.5, 0.5, -0.5};
    private static final double[] REL_Y = {-0.5, -0.5, 0.5, 0.5};

    private static final int KIND_CARET = 0;
    private static final int KIND_MANUAL_E01 = 1;

    private static final int CLEAR_NOT_SHOWING = 1;
    private static final int CLEAR_MODE_CHANGE = 2;
    private static final int CLEAR_CLEAR_TRAIL = 4;
    private static final int CLEAR_OTHER = 8;

    /** 复用的 quad 快照（9 个槽位：x0,y0…x3,y3,glow）。 */
    private static final double[] QUAD_SCRATCH = new double[9];
    /** 复用的 trail 后置坐标/时长（避免 writeTrailRow 每行 new double[]）。 */
    private static final double[] POST_XY = new double[8];
    private static final double[] POST_DUR = new double[4];

    private static volatile boolean enabled;
    private static TelemetryDetailBuffers buffers;
    private static TelemetryBuffers c1Buffers;

    // ==================== 当前 tick 的暂存（EDT 单写者） ====================

    private static int currentTick = -1;
    /** 最近一个 TARGET tick 的行号（endTick 后仍保留，供 paint/caret 事件关联）。 */
    private static int lastTickRow = -1;
    private static int currentTraceId;
    private static long currentDtNs;
    private static boolean currentRecovery;
    private static int currentRecoveryCode;
    private static long currentTargetReadNs = -1L;
    private static boolean currentTargetChanged;
    private static int tickTrailCount;
    private static int tickQuadBefore;
    private static int tickQuadAfter;
    private static int tickClearCount;
    private static int tickClearMask;
    private static int tickSpringTicks;
    private static int tickJumpCount;
    private static int tickFlagsScratch;

    // ==================== 单次 trail update 的前后暂存 ====================

    private static final double[] PRE_X = new double[TelemetryDetailBuffers.MAX_TRAILS_PER_TICK];
    private static final double[] PRE_Y = new double[TelemetryDetailBuffers.MAX_TRAILS_PER_TICK];
    private static TrailCorner[] preCorners;
    private static int preOrdinal;
    private static int preTrailId;
    private static int maskShortScratch;
    private static int maskUnresolvedScratch;
    private static int preLine;
    private static double preCx;
    private static double preCy;
    private static double preW;
    private static double preH;
    private static boolean preJumped;
    private static boolean preValid;

    // ==================== 最近 TARGET（MarkE01 用） ====================

    private static int latestTargetTraceId;
    private static int latestTargetTickSeq;
    private static JComponent latestTargetContent;

    // ==================== 事件与 paint 暂存 ====================

    private static int pendingCaretEventSeq = -1;
    private static long pendingCaretEventNs;
    private static int paintRow = -1;

    // ==================== detail-painted 暂存（2026-11-17，EDT 单写者） ====================

    /**
     * 本次 paint 期间「槽位 i → detail-quads 行号」的映射（-1 = 该槽位没有 quad 行）。
     * 由 {@link #quadAdded} 写入；painted 行经它找到 tick 行号与 trail_ordinal，
     * 与 detail-quads / detail-trails 三方对齐。paint 是独立 EDT 事件，映射跨 tick 保留。
     */
    private static final int[] PAINTED_QUAD_ROW =
            new int[TelemetryDetailBuffers.MAX_TRAILS_PER_TICK];

    /**
     * 映射的归属面板（santa-method 复核 B/C 共同建议，2026-11-17）：
     * PAINTED_QUAD_ROW 是全局单表，多编辑器同开时非目标面板的 beginQuads
     * 也会清表，把目标面板本可关联的 painted 行打成空。记录归属后，
     * 只有同一面板的 beginQuads 才清表；quadPainted 查表前也核对归属，
     * 别的面板的槽位号绝不许查到本面板的映射。
     */
    private static CaretTrailPanel paintedMapOwner;

    private static long hookErrors;

    private FrameDetailTelemetry() {
    }

    // ==================== 生命周期 ====================

    /** 由 {@code FrameTelemetry.start} 调用（EDT）。 */
    public static void start(TelemetryBuffers c1, int tickCapacity, int rowCapacity) {
        c1Buffers = c1;
        buffers = new TelemetryDetailBuffers(tickCapacity, rowCapacity);
        resetState();
        enabled = true;
    }

    /** 由 {@code FrameTelemetry.stop} 调用：移交缓冲区，EDT 侧立即置空。 */
    public static TelemetryDetailBuffers detach() {
        enabled = false;
        TelemetryDetailBuffers detached = buffers;
        buffers = null;
        c1Buffers = null;
        resetState();
        return detached;
    }

    public static void stopForProbe() {
        detach();
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean isFull() {
        TelemetryDetailBuffers b = buffers;
        return b != null && b.isFull();
    }

    public static long estimatedBytes() {
        TelemetryDetailBuffers b = buffers;
        return b == null ? 0L : b.estimatedBytes();
    }

    /** 探针用：绕过 C1 生命周期直接挂一个缓冲区。 */
    public static void attachForProbe(TelemetryDetailBuffers b) {
        buffers = b;
        c1Buffers = null;
        resetState();
        enabled = b != null;
    }

    public static TelemetryDetailBuffers buffersForProbe() {
        return buffers;
    }

    public static JComponent latestTargetContentForProbe() {
        return latestTargetContent;
    }

    private static void resetState() {
        currentTick = -1;
        lastTickRow = -1;
        currentTraceId = 0;
        currentDtNs = 0L;
        currentRecovery = false;
        currentRecoveryCode = 0;
        currentTargetReadNs = -1L;
        currentTargetChanged = false;
        tickTrailCount = 0;
        tickQuadBefore = 0;
        tickQuadAfter = 0;
        tickClearCount = 0;
        tickClearMask = 0;
        tickSpringTicks = 0;
        tickJumpCount = 0;
        tickFlagsScratch = 0;
        preValid = false;
        preCorners = null;
        latestTargetTraceId = 0;
        latestTargetTickSeq = -1;
        latestTargetContent = null;
        pendingCaretEventSeq = -1;
        pendingCaretEventNs = 0L;
        paintRow = -1;
        java.util.Arrays.fill(PAINTED_QUAD_ROW, -1);
        paintedMapOwner = null;
    }

    private static void warnHook(String hook, Throwable t) {
        hookErrors++;
        if (hookErrors <= 3 || (hookErrors % 1000L) == 0L) {
            LOG.warn("neovide-cursor telemetry: detail 钩子 " + hook
                    + " 失败（累计 " + hookErrors + " 次；本帧测量丢弃）", t);
        }
    }

    // ==================== tick ====================

    /** 一次 TARGET tick 开始（EDT，由 {@code FrameTelemetry.beginTick} 调用）。 */
    public static void beginTick(int traceId, int c1TickSeq, long startNs,
                                 long dueNs, long postedNs, JComponent content) {
        if (!enabled) {
            return;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            if (b == null) {
                return;
            }
            currentTick = b.beginTick(traceId, startNs, dueNs, postedNs);
            lastTickRow = currentTick;
            currentTraceId = traceId;
            currentDtNs = 0L;
            currentRecovery = false;
            currentRecoveryCode = 0;
            currentTargetReadNs = -1L;
            currentTargetChanged = false;
            tickTrailCount = 0;
            tickQuadBefore = 0;
            tickQuadAfter = 0;
            tickClearCount = 0;
            tickClearMask = 0;
            tickSpringTicks = 0;
            tickJumpCount = 0;
            tickFlagsScratch = 0;
            // pendingCaretEventSeq 跨 tick 保留，直到被 paint 消费。
            paintRow = -1;
            latestTargetTraceId = traceId;
            latestTargetTickSeq = c1TickSeq;
            latestTargetContent = content;
        } catch (Throwable t) {
            warnHook("beginTick", t);
        }
    }

    /** 非 TARGET tick：断开当前 tick 的关联，但保留最近 TARGET 与未消费事件。 */
    public static void beginNonTargetTick() {
        try {
            currentTick = -1;
            paintRow = -1;
        } catch (Throwable t) {
            warnHook("beginNonTargetTick", t);
        }
    }

    /** rawDt / 实际 dt / recovery 与 recovery 分支码（0=none，1=short-8ms，2=long-raw-dt）。 */
    public static void tickTiming(long rawDtNs, long dtNs, boolean recovery, int recoveryCode) {
        if (!enabled) {
            return;
        }
        try {
            currentDtNs = dtNs;
            currentRecovery = recovery;
            currentRecoveryCode = recoveryCode;
            TelemetryDetailBuffers b = buffers;
            if (b != null && currentTick >= 0) {
                b.tickRawDtNs[currentTick] = rawDtNs;
                b.tickDtNs[currentTick] = dtNs;
                b.tickRecovery[currentTick] = recovery ? (byte) 1 : (byte) 0;
                b.tickRecoveryCode[currentTick] = (byte) recoveryCode;
            }
        } catch (Throwable t) {
            warnHook("tickTiming", t);
        }
    }

    /** 包住 {@code refreshTarget(now)} 的计时起点；关闭时返回 0。 */
    public static long targetReadStart() {
        return enabled ? System.nanoTime() : 0L;
    }

    /** {@code refreshTarget} 返回后写耗时与目标变化。 */
    public static void targetReadEnd(long startNs, boolean changed) {
        if (!enabled) {
            return;
        }
        try {
            currentTargetChanged = changed;
            if (startNs != 0L) {
                currentTargetReadNs = System.nanoTime() - startNs;
            }
            TelemetryDetailBuffers b = buffers;
            if (b != null && currentTick >= 0) {
                b.tickTargetReadNs[currentTick] = currentTargetReadNs;
                b.tickTargetChanged[currentTick] = changed ? (byte) 1 : (byte) 0;
            }
        } catch (Throwable t) {
            warnHook("targetReadEnd", t);
        }
    }

    /**
     * 没有弹簧几何的 tick（no-trail / not-showing / static / afterimage）。
     *
     * @param missingFlag 见 {@link TelemetryDetailBuffers.DetailFlags}
     * @param quadAfter   本 tick 结束时面板真实 quad 数
     */
    public static void tickNoGeometry(int missingFlag, int quadAfter) {
        if (!enabled) {
            return;
        }
        try {
            tickFlagsScratch |= missingFlag;
            tickQuadAfter = quadAfter;
            tickTrailCount = 0;
        } catch (Throwable t) {
            warnHook("tickNoGeometry", t);
        }
    }

    /** {@code tickSpring} 开始前：记录本帧 trail 数与面板 quad 数。 */
    public static void tickSpringBegin(int trailCount, int quadBefore) {
        if (!enabled) {
            return;
        }
        try {
            tickTrailCount = trailCount;
            tickQuadBefore = quadBefore;
            tickQuadAfter = quadBefore;
            tickSpringTicks = 0;
            tickJumpCount = 0;
        } catch (Throwable t) {
            warnHook("tickSpringBegin", t);
        }
    }

    /** 一次 TARGET tick 结束（由 {@code FrameTelemetry.endTick} 调用）。 */
    public static void endTick(long endNs) {
        if (!enabled) {
            return;
        }
        try {
            int row = currentTick;
            TelemetryDetailBuffers b = buffers;
            if (b != null && row >= 0 && row < b.tickCount()) {
                if (currentDtNs == 0L) {
                    tickFlagsScratch |= TelemetryDetailBuffers.DetailFlags.DT_UNKNOWN;
                }
                if (b.isFull()) {
                    tickFlagsScratch |= TelemetryDetailBuffers.DetailFlags.BUFFER_FULL;
                }
                b.endTick(row, endNs);
                b.tickTrailCount[row] = tickTrailCount;
                b.tickQuadBefore[row] = tickQuadBefore;
                b.tickQuadAfter[row] = tickQuadAfter;
                b.tickClearCount[row] = tickClearCount;
                b.tickClearMask[row] = tickClearMask;
                b.tickSpringTicks[row] = tickSpringTicks;
                b.tickJumpCount[row] = tickJumpCount;
                b.tickFlags[row] |= tickFlagsScratch;
            }
            currentTick = -1;
        } catch (Throwable t) {
            warnHook("endTick", t);
        }
    }

    // ==================== trail ====================

    /**
     * 一次 {@code trail.update(dt)} 之前：读取四角目标/当前坐标/时长。
     *
     * <p>只读生产 {@code TrailCorner} 的公开访问器与 {@code SpringTrail} 的目标矩形；
     * 不复制弹簧或 rank 算法。
     */
    public static void trailBegin(int ordinal, int trailId, int currentLine,
                                  double cx, double cy, double w, double h,
                                  TrailCorner[] corners, boolean jumped) {
        if (!enabled) {
            return;
        }
        try {
            preValid = false;
            if (currentTick < 0 || corners == null || corners.length != 4) {
                return;
            }
            if (ordinal < 0 || ordinal >= TelemetryDetailBuffers.MAX_TRAILS_PER_TICK) {
                tickFlagsScratch |= TelemetryDetailBuffers.DetailFlags.ORDINAL_OVERFLOW;
                return;
            }
            preOrdinal = ordinal;
            preTrailId = trailId;
            preLine = currentLine;
            preCx = cx;
            preCy = cy;
            preW = w;
            preH = h;
            preJumped = jumped;
            preCorners = corners;
            for (int i = 0; i < 4; i++) {
                PRE_X[i] = corners[i].getCurrentX();
                PRE_Y[i] = corners[i].getCurrentY();
            }
            preValid = true;
            tickSpringTicks++;
            if (jumped) {
                tickJumpCount++;
            }
        } catch (Throwable t) {
            preValid = false;
            warnHook("trailBegin", t);
        }
    }

    /** 一次 {@code trail.update(dt)} 之后：计算归零/短路位图并追加一行。 */
    public static void trailEnd() {
        if (!enabled) {
            return;
        }
        try {
            if (!preValid) {
                return;
            }
            preValid = false;
            TelemetryDetailBuffers b = buffers;
            if (b == null || currentTick < 0) {
                return;
            }
            int row = b.appendTrailRow();
            if (row < 0) {
                b.markPendingDropped();
                tickFlagsScratch |= TelemetryDetailBuffers.DetailFlags.TRAIL_BUFFER_FULL;
                return;
            }
            writeTrailRow(b, row, preCorners);
        } catch (Throwable t) {
            warnHook("trailEnd", t);
        }
    }

    private static void writeTrailRow(TelemetryDetailBuffers b, int row, TrailCorner[] corners) {
        double x0 = corners[0].getCurrentX();
        double y0 = corners[0].getCurrentY();
        double x1 = corners[1].getCurrentX();
        double y1 = corners[1].getCurrentY();
        double x2 = corners[2].getCurrentX();
        double y2 = corners[2].getCurrentY();
        double x3 = corners[3].getCurrentX();
        double y3 = corners[3].getCurrentY();
        double d0 = corners[0].animationLengthForProbe();
        double d1 = corners[1].animationLengthForProbe();
        double d2 = corners[2].animationLengthForProbe();
        double d3 = corners[3].animationLengthForProbe();
        int flags = TelemetryDetailBuffers.DetailFlags.CLAMP_UNOBSERVABLE;
        if (!finite(x0) || !finite(y0) || !finite(x1) || !finite(y1)
                || !finite(x2) || !finite(y2) || !finite(x3) || !finite(y3)
                || !finite(d0) || !finite(d1) || !finite(d2) || !finite(d3)) {
            flags |= TelemetryDetailBuffers.DetailFlags.NON_FINITE;
        }
        POST_XY[0] = x0;
        POST_XY[1] = y0;
        POST_XY[2] = x1;
        POST_XY[3] = y1;
        POST_XY[4] = x2;
        POST_XY[5] = y2;
        POST_XY[6] = x3;
        POST_XY[7] = y3;
        POST_DUR[0] = d0;
        POST_DUR[1] = d1;
        POST_DUR[2] = d2;
        POST_DUR[3] = d3;
        computeMasks();

        b.trailTickSeq[row] = currentTick;
        b.trailOrdinal[row] = preOrdinal;
        b.trailId[row] = preTrailId;
        b.trailCurrentLine[row] = preLine;
        b.trailTargetCx[row] = preCx;
        b.trailTargetCy[row] = preCy;
        b.trailTargetW[row] = preW;
        b.trailTargetH[row] = preH;
        b.trailTargetChanged[row] = currentTargetChanged ? (byte) 1 : (byte) 0;
        b.trailX0[row] = x0;
        b.trailY0[row] = y0;
        b.trailX1[row] = x1;
        b.trailY1[row] = y1;
        b.trailX2[row] = x2;
        b.trailY2[row] = y2;
        b.trailX3[row] = x3;
        b.trailY3[row] = y3;
        b.trailDurationMs0[row] = d0 * 1000.0;
        b.trailDurationMs1[row] = d1 * 1000.0;
        b.trailDurationMs2[row] = d2 * 1000.0;
        b.trailDurationMs3[row] = d3 * 1000.0;
        b.trailLengthShortMask[row] = maskShortScratch;
        b.trailUnresolvedMask[row] = maskUnresolvedScratch;
        b.trailClampMask[row] = 0;
        b.trailJumpMask[row] = preJumped ? 0xF : 0;
        b.trailFlags[row] = flags;
    }

    /** 逐角、逐轴判定「时长短路」与「无法解释的归零」；结果写入两个 scratch 字段。 */
    private static void computeMasks() {
        int shortMask = 0;
        int unresolvedMask = 0;
        for (int i = 0; i < 4; i++) {
            double destX = preCx + REL_X[i] * preW;
            double destY = preCy + REL_Y[i] * preH;
            double preOffX = PRE_X[i] - destX;
            double preOffY = PRE_Y[i] - destY;
            double postOffX = POST_XY[i * 2] - destX;
            double postOffY = POST_XY[i * 2 + 1] - destY;
            if (postOffX == 0.0 && preOffX != 0.0) {
                if (currentDtNs != 0L && POST_DUR[i] * 1_000_000_000.0 <= currentDtNs) {
                    shortMask |= 1 << (i * 2);
                } else {
                    unresolvedMask |= 1 << (i * 2);
                }
            }
            if (postOffY == 0.0 && preOffY != 0.0) {
                if (currentDtNs != 0L && POST_DUR[i] * 1_000_000_000.0 <= currentDtNs) {
                    shortMask |= 1 << (i * 2 + 1);
                } else {
                    unresolvedMask |= 1 << (i * 2 + 1);
                }
            }
        }
        maskShortScratch = shortMask;
        maskUnresolvedScratch = unresolvedMask;
    }

    private static boolean finite(double v) {
        return Double.isFinite(v);
    }

    // ==================== quad ====================

    /** 一次真实 {@code panel.addQuad(...)} / {@code addTrailQuad(...)} 之后：读取面板实际槽位。 */
    public static void quadAdded(int ordinal, CaretTrailPanel panel) {
        if (!enabled) {
            return;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            if (b == null || currentTick < 0 || panel == null) {
                return;
            }
            int idx = panel.quadCount() - 1;
            if (idx < 0) {
                return;
            }
            int row = b.appendQuadRow();
            if (row < 0) {
                b.markPendingDropped();
                return;
            }
            panel.copyQuadForTelemetry(idx, QUAD_SCRATCH);
            b.quadTickSeq[row] = currentTick;
            b.quadOrdinal[row] = ordinal;
            b.quadX0[row] = QUAD_SCRATCH[0];
            b.quadY0[row] = QUAD_SCRATCH[1];
            b.quadX1[row] = QUAD_SCRATCH[2];
            b.quadY1[row] = QUAD_SCRATCH[3];
            b.quadX2[row] = QUAD_SCRATCH[4];
            b.quadY2[row] = QUAD_SCRATCH[5];
            b.quadX3[row] = QUAD_SCRATCH[6];
            b.quadY3[row] = QUAD_SCRATCH[7];
            b.quadGlow[row] = (float) QUAD_SCRATCH[8];
            tickQuadAfter = idx + 1;
            // 【detail-painted】记住「槽位 → quad 行」，paint 时用它对齐三方流。
            // quadAdded 只发生在 TARGET tick（currentTick >= 0），此刻的面板就是
            // 目标面板；登记归属，跨面板的 beginQuads / quadPainted 都不许动本表。
            if (idx >= 0 && idx < PAINTED_QUAD_ROW.length) {
                if (paintedMapOwner != panel) {
                    java.util.Arrays.fill(PAINTED_QUAD_ROW, -1);
                    paintedMapOwner = panel;
                }
                PAINTED_QUAD_ROW[idx] = row;
            }
        } catch (Throwable t) {
            warnHook("quadAdded", t);
        }
    }

    // ==================== repaint ====================

    /** 真实 {@code panel.repaint(...)} 之前取时刻；关闭时返回 0。 */
    public static long beforeRepaint() {
        return enabled ? System.nanoTime() : 0L;
    }

    /** 真实 {@code panel.repaint(...)} 之后：写请求前后配对与原始矩形。 */
    public static void afterRepaint(long startNs, int x, int y, int w, int h) {
        if (!enabled || startNs == 0L) {
            return;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            if (b == null || currentTick < 0) {
                return;
            }
            int row = b.appendRepaintRow();
            if (row < 0) {
                b.markPendingDropped();
                return;
            }
            long endNs = System.nanoTime();
            b.repaintTickSeq[row] = currentTick;
            b.repaintSeq[row] = row;
            b.repaintTraceId[row] = currentTraceId;
            b.repaintStartNs[row] = startNs;
            b.repaintEndNs[row] = endNs;
            b.repaintX[row] = x;
            b.repaintY[row] = y;
            b.repaintW[row] = w;
            b.repaintH[row] = h;
            b.repaintFlags[row] = 0;
        } catch (Throwable t) {
            warnHook("afterRepaint", t);
        }
    }

    // ==================== paint ====================

    /** 一次 TARGET {@code paintComponent} 开始（由 {@code FrameTelemetry.onPaintStart} 调用）。 */
    public static void paintStart(int traceId, long startNs,
                                  int clipX, int clipY, int clipW, int clipH,
                                  int coalesced, int earliestSeq, long earliestNs,
                                  long unionArea) {
        if (!enabled) {
            return;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            // paint 是 repaint 之后的独立 EDT 事件：此时上一次 endTick 已把
            // currentTick 置为 -1，但 pendingCaretEvent 与 C1 的请求配对仍然有效。
            if (b == null) {
                return;
            }
            int row = b.appendPaintRow();
            if (row < 0) {
                b.markPendingDropped();
                return;
            }
            int flags = TelemetryDetailBuffers.DetailFlags.UNFINISHED;
            if (clipW <= 0 || clipH <= 0) {
                flags |= TelemetryDetailBuffers.DetailFlags.CLIP_UNKNOWN;
            }
            if (earliestSeq < 0) {
                flags |= TelemetryDetailBuffers.DetailFlags.REQUEST_SEQ_UNKNOWN;
            }
            b.paintSeq[row] = row;
            b.paintTraceId[row] = traceId;
            b.paintStartNs[row] = startNs;
            b.paintEndNs[row] = 0L;
            b.paintClipX[row] = clipX;
            b.paintClipY[row] = clipY;
            b.paintClipW[row] = clipW;
            b.paintClipH[row] = clipH;
            b.paintCoalesced[row] = coalesced;
            b.paintEarliestSeq[row] = earliestSeq;
            b.paintEarliestNs[row] = earliestNs;
            b.paintUnionArea[row] = unionArea;
            b.paintCaretEventSeq[row] = pendingCaretEventSeq;
            b.paintCaretEventNs[row] = pendingCaretEventNs;
            b.paintFlags[row] = flags;
            paintRow = row;
            pendingCaretEventSeq = -1;
            pendingCaretEventNs = 0L;
        } catch (Throwable t) {
            warnHook("paintStart", t);
        }
    }

    public static void paintEnd(long endNs) {
        if (!enabled) {
            return;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            int row = paintRow;
            paintRow = -1;
            if (b != null && row >= 0 && row < b.paintCount()) {
                b.paintEndNs[row] = endNs;
                b.paintFlags[row] &= ~TelemetryDetailBuffers.DetailFlags.UNFINISHED;
            }
        } catch (Throwable t) {
            warnHook("paintEnd", t);
        }
    }

    // ==================== painted（2026-11-17 第七条流） ====================

    /**
     * 一次 {@code panel.beginQuads()}（新 tick 的几何写入开始）：把「槽位 → quad 行」
     * 映射整表作废。
     *
     * <p><b>为什么必须清</b>（java-reviewer H-1，2026-11-17）：paint 是独立 EDT 事件，
     * 与 tick 不一一对应。不清的话，非 TARGET tick / 收缩后的槽位会留着旧映射，
     * 之后的 paint 行会<b>静默</b>关联到几个 tick 之前的 quad 行 —— 恰好污染
     * EDT 卡顿 + 多光标这些最需要可信数据的场景。清掉后，只有「本 tick 真的
     * quadAdded 过」的槽位才有映射；关联不上的 painted 行 tick_seq 写空单元格，
     * 错误从静默变显式。成本 O(64) 数组填充，只在测量开启时执行。
     */
    public static void paintedFrameBegin(CaretTrailPanel panel) {
        if (!enabled) {
            return;
        }
        try {
            // 只有映射归属面板（或首次登记）才清表；别的面板 beginQuads 不影响本表。
            if (paintedMapOwner == null || paintedMapOwner == panel) {
                java.util.Arrays.fill(PAINTED_QUAD_ROW, -1);
                paintedMapOwner = panel;
            }
        } catch (Throwable t) {
            warnHook("paintedFrameBegin", t);
        }
    }

    /**
     * 一次主体四边形 {@code fill} 完成（含辉光耗时）后由 {@code CaretTrailPanel.paintQuad}
     * 调用：记录「实际画出去的四角」与含辉光外扩的涂色包围盒。
     *
     * <p>坐标语义：{@code qx/qy} 是本次 paint 真正喂给 {@code Path2D} 的四角
     * （R3 外推 / R4 回退之后），不是 tick 时刻的影子副本；包围盒 = 四角 ± 辉光实际外扩
     * （外扩方向由调用方复用生产 {@code computeOffsetDirections} 算出，不另写外扩算法）。
     * 关闭时首句返回，零分配。
     *
     * @param ordinal      槽位号（= detail-quads.quad_ordinal / detail-trails.trail_ordinal）
     * @param source       几何来源（0=tick / 1=extrapolated / 2=fallback-old / 3=fixed）
     * @param extrapolateNs 外推时长（纳秒；tick / fixed 为 0）
     * @param glowLayers   本帧生效辉光层数（未画辉光时应传 0）
     * @param glowWidthPx  辉光半径（未画辉光时应传 0）
     * @param minX..maxY   含辉光外扩后的实际涂色包围盒
     * @param quadPaintNs  本四边形「辉光 + 主体」的绘制耗时
     */
    public static void quadPainted(int ordinal, CaretTrailPanel panel,
                                   double x0, double y0, double x1, double y1,
                                   double x2, double y2, double x3, double y3,
                                   byte source, long extrapolateNs,
                                   int glowLayers, float glowWidthPx,
                                   double minX, double minY, double maxX, double maxY,
                                   long quadPaintNs) {
        if (!enabled) {
            return;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            // paint 与 tick 是独立 EDT 事件：不要求 currentTick，用 paintRow 关联 detail-paints。
            if (b == null || paintRow < 0 || panel == null) {
                return;
            }
            int row = b.appendPaintedRow();
            if (row < 0) {
                b.markPendingDropped();
                return;
            }
            int flags = 0;
            if (!finite(x0) || !finite(y0) || !finite(x1) || !finite(y1)
                    || !finite(x2) || !finite(y2) || !finite(x3) || !finite(y3)
                    || !finite(minX) || !finite(minY) || !finite(maxX) || !finite(maxY)) {
                flags |= TelemetryDetailBuffers.DetailFlags.NON_FINITE;
            }
            int tickSeq = -1;
            if (paintedMapOwner == panel && ordinal >= 0 && ordinal < PAINTED_QUAD_ROW.length) {
                int quadRow = PAINTED_QUAD_ROW[ordinal];
                if (quadRow >= 0 && quadRow < b.quadCount()) {
                    tickSeq = b.quadTickSeq[quadRow];
                }
            }
            b.paintedPaintSeq[row] = paintRow;
            b.paintedTickSeq[row] = tickSeq;
            b.paintedTrailOrdinal[row] = ordinal;
            b.paintedX0[row] = x0;
            b.paintedY0[row] = y0;
            b.paintedX1[row] = x1;
            b.paintedY1[row] = y1;
            b.paintedX2[row] = x2;
            b.paintedY2[row] = y2;
            b.paintedX3[row] = x3;
            b.paintedY3[row] = y3;
            b.paintedSource[row] = source;
            b.paintedExtrapolateDtNs[row] = extrapolateNs;
            b.paintedGlowLayers[row] = glowLayers;
            b.paintedGlowWidthPx[row] = glowWidthPx;
            b.paintedMinX[row] = minX;
            b.paintedMinY[row] = minY;
            b.paintedMaxX[row] = maxX;
            b.paintedMaxY[row] = maxY;
            b.paintedQuadPaintNs[row] = quadPaintNs;
            b.paintedFlags[row] = flags;
        } catch (Throwable t) {
            warnHook("quadPainted", t);
        }
    }

    // ==================== clear / 事件 ====================

    /** 真实 {@code panel.clearCorners(reason)} 调用处记录原因位图。 */
    public static void onClear(String reason) {
        if (!enabled) {
            return;
        }
        try {
            if (currentTick < 0) {
                return;
            }
            tickClearCount++;
            tickClearMask |= clearBit(reason);
        } catch (Throwable t) {
            warnHook("onClear", t);
        }
    }

    private static int clearBit(String reason) {
        if ("not-showing".equals(reason)) {
            return CLEAR_NOT_SHOWING;
        }
        if ("mode-change".equals(reason)) {
            return CLEAR_MODE_CHANGE;
        }
        if ("clear-trail".equals(reason)) {
            return CLEAR_CLEAR_TRAIL;
        }
        return CLEAR_OTHER;
    }

    /** 光标位置事件（EDT）；返回 detail 事件序号，-1 表示未记录。 */
    public static int onCaretEvent(int traceId, long eventNs) {
        if (!enabled) {
            return -1;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            // caret 事件发生在 tick 之外，用「最近一个 TARGET」关联，不要求 currentTick。
            if (b == null || traceId != latestTargetTraceId) {
                return -1;
            }
            int row = b.appendEventRow();
            if (row < 0) {
                b.markPendingDropped();
                return -1;
            }
            b.eventSeq[row] = row;
            b.eventTraceId[row] = traceId;
            b.eventNs[row] = eventNs;
            b.eventKind[row] = KIND_CARET;
            b.eventTickSeq[row] = latestTargetTickSeq;
            b.eventFlags[row] = 0;
            // 与 C1 的 caret.toPaint 同口径：只保留「第一个尚未被 paint 消费」的事件。
            if (pendingCaretEventSeq < 0) {
                pendingCaretEventSeq = row;
                pendingCaretEventNs = eventNs;
            }
            return row;
        } catch (Throwable t) {
            warnHook("onCaretEvent", t);
            return -1;
        }
    }

    /** MarkE01：写 manual-e01 事件；关联最近一个 TARGET 的 trace 与 tick。 */
    public static int markE01(long eventNs, boolean focusInAction) {
        if (!enabled) {
            return -1;
        }
        try {
            TelemetryDetailBuffers b = buffers;
            if (b == null) {
                return -1;
            }
            int row = b.appendEventRow();
            if (row < 0) {
                b.markPendingDropped();
                return -1;
            }
            int flags = focusInAction ? TelemetryDetailBuffers.DetailFlags.FOCUS_IN_ACTION : 0;
            if (latestTargetTraceId == 0) {
                flags |= TelemetryDetailBuffers.DetailFlags.TARGET_UNKNOWN;
            }
            b.eventSeq[row] = row;
            b.eventTraceId[row] = latestTargetTraceId;
            b.eventNs[row] = eventNs;
            b.eventKind[row] = KIND_MANUAL_E01;
            b.eventTickSeq[row] = latestTargetTickSeq;
            b.eventFlags[row] = flags;
            return row;
        } catch (Throwable t) {
            warnHook("markE01", t);
            return -1;
        }
    }

    /** 探针用：C1 缓冲区引用（只在 attach 后非 null）。 */
    public static TelemetryBuffers c1BuffersForProbe() {
        return c1Buffers;
    }
}
