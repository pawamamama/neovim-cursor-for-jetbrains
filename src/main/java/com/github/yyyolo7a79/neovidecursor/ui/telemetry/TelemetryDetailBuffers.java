package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

/**
 * C1.1 E01 逐帧取证的定长缓冲区（schema=2）。
 *
 * <h2>与 C1 的关系</h2>
 *
 * <p>C1 的 {@link TelemetryBuffers} 保持 schema=1 的 tick 流不变；本类只装
 * {@code detail-*} 七条新流（ticks / trails / quads / repaints / paints / events /
 * painted；painted 为 2026-11-17 新增，见 docs/E01-FRAME-EVIDENCE.md §4.7）。
 * 两者同一生命周期：{@code FrameTelemetry.start} 时一起创建，
 * {@code stop} 时一起摘给后台线程。
 *
 * <h2>为什么全部是预分配基本类型数组</h2>
 *
 * <p>与 C1 相同：热路径（每 tick / 每 trail / 每 quad / 每 repaint / 每 paint /
 * 每 painted 四边形 / 每光标事件）只允许 {@code System.nanoTime()} 与数组写入。这里没有
 * {@code List}、没有字符串、没有锁、没有 I/O。
 *
 * <h2>容量与内存</h2>
 *
 * <p>tick / paint / event 默认 32,768 行；trail / quad / repaint / painted 默认 65,536 行
 * （一帧可多个光标、可两个 repaint）。写满不回绕：{@link #isFull()} 为 true，
 * 由 C1 的 {@code buffer-full} 停止流程处理。详细内存估算见 {@link #estimatedBytes()}，
 * 那是按数组容量与元素宽度的<b>数组口径估算</b>，不是实际堆 / 进程内存实测；
 * 报告不得把它写成「实测内存」。逐帧四角几何是主要内存项，也是 C1.1 超过 C1 约 8MB
 * 目标的主要原因，已在 {@code docs/E01-FRAME-EVIDENCE.md} 写明。
 */
public final class TelemetryDetailBuffers {

    /** tick 流默认容量（120 秒 × 273 次/秒足够）。 */
    public static final int DEFAULT_TICK_CAPACITY = 32_768;
    /** trail / quad / repaint / painted 流默认容量（单光标 120 秒的 2 倍余量）。 */
    public static final int DEFAULT_ROW_CAPACITY = 65_536;
    /** 每 tick 最多观测的 trail 数；超过时该 tick 标 ordinal-overflow，不伪造行。 */
    public static final int MAX_TRAILS_PER_TICK = 64;

    // ==================== detail-ticks ====================

    public final long[] tickStartNs;
    public final long[] tickEndNs;
    public final long[] tickRawDtNs;
    public final long[] tickDtNs;
    public final long[] tickDueNs;
    public final long[] tickPostedNs;
    public final long[] tickTargetReadNs;
    public final int[] tickTraceId;
    public final int[] tickTrailCount;
    public final int[] tickQuadBefore;
    public final int[] tickQuadAfter;
    public final int[] tickClearCount;
    public final int[] tickClearMask;
    public final int[] tickSpringTicks;
    public final int[] tickJumpCount;
    public final int[] tickFlags;
    public final byte[] tickRecovery;
    public final byte[] tickRecoveryCode;
    public final byte[] tickTargetChanged;
    private int tickCount;

    // ==================== detail-trails ====================

    public final int[] trailTickSeq;
    public final int[] trailOrdinal;
    public final int[] trailId;
    public final int[] trailCurrentLine;
    public final double[] trailTargetCx;
    public final double[] trailTargetCy;
    public final double[] trailTargetW;
    public final double[] trailTargetH;
    public final byte[] trailTargetChanged;
    public final double[] trailX0;
    public final double[] trailY0;
    public final double[] trailX1;
    public final double[] trailY1;
    public final double[] trailX2;
    public final double[] trailY2;
    public final double[] trailX3;
    public final double[] trailY3;
    public final double[] trailDurationMs0;
    public final double[] trailDurationMs1;
    public final double[] trailDurationMs2;
    public final double[] trailDurationMs3;
    public final int[] trailLengthShortMask;
    public final int[] trailUnresolvedMask;
    public final int[] trailClampMask;
    public final int[] trailJumpMask;
    public final int[] trailFlags;
    private int trailCount;

    // ==================== detail-quads ====================

    public final int[] quadTickSeq;
    public final int[] quadOrdinal;
    public final double[] quadX0;
    public final double[] quadY0;
    public final double[] quadX1;
    public final double[] quadY1;
    public final double[] quadX2;
    public final double[] quadY2;
    public final double[] quadX3;
    public final double[] quadY3;
    public final float[] quadGlow;
    private int quadCount;

    // ==================== detail-repaints ====================

    public final int[] repaintTickSeq;
    public final int[] repaintSeq;
    public final int[] repaintTraceId;
    public final long[] repaintStartNs;
    public final long[] repaintEndNs;
    public final int[] repaintX;
    public final int[] repaintY;
    public final int[] repaintW;
    public final int[] repaintH;
    public final int[] repaintFlags;
    private int repaintCount;

    // ==================== detail-paints ====================

    public final int[] paintSeq;
    public final int[] paintTraceId;
    public final long[] paintStartNs;
    public final long[] paintEndNs;
    public final int[] paintClipX;
    public final int[] paintClipY;
    public final int[] paintClipW;
    public final int[] paintClipH;
    public final int[] paintCoalesced;
    public final int[] paintEarliestSeq;
    public final long[] paintEarliestNs;
    public final long[] paintUnionArea;
    public final int[] paintCaretEventSeq;
    public final long[] paintCaretEventNs;
    public final int[] paintFlags;
    private int paintCount;

    // ==================== detail-painted（2026-11-17 第七条流） ====================
    //
    // 「paint 实际画了哪个四边形」：在 CaretTrailPanel 主体 fill 完成处记录。
    // 与 detail-paints 用 paint_seq 关联；与 detail-quads 用 (tick 行号, trail_ordinal) 关联。
    // geometry_source：0=tick / 1=extrapolated / 2=fallback-old / 3=fixed（旧接口写入的固定几何）。

    public final int[] paintedPaintSeq;
    public final int[] paintedTickSeq;
    public final int[] paintedTrailOrdinal;
    public final double[] paintedX0;
    public final double[] paintedY0;
    public final double[] paintedX1;
    public final double[] paintedY1;
    public final double[] paintedX2;
    public final double[] paintedY2;
    public final double[] paintedX3;
    public final double[] paintedY3;
    public final byte[] paintedSource;
    public final long[] paintedExtrapolateDtNs;
    public final int[] paintedGlowLayers;
    public final float[] paintedGlowWidthPx;
    public final double[] paintedMinX;
    public final double[] paintedMinY;
    public final double[] paintedMaxX;
    public final double[] paintedMaxY;
    public final long[] paintedQuadPaintNs;
    public final int[] paintedFlags;
    private int paintedCount;

    // ==================== detail-events ====================

    public final int[] eventSeq;
    public final int[] eventTraceId;
    public final long[] eventNs;
    public final byte[] eventKind;
    public final int[] eventTickSeq;
    public final int[] eventFlags;
    private int eventCount;

    // ==================== 容量与统计 ====================

    private final int tickCapacity;
    private final int rowCapacity;
    private long pendingDropped;

    public TelemetryDetailBuffers(int tickCapacity, int rowCapacity) {
        if (tickCapacity <= 0 || rowCapacity <= 0) {
            throw new IllegalArgumentException("容量必须 > 0: tick=" + tickCapacity
                    + " row=" + rowCapacity);
        }
        this.tickCapacity = tickCapacity;
        this.rowCapacity = rowCapacity;

        tickStartNs = new long[tickCapacity];
        tickEndNs = new long[tickCapacity];
        tickRawDtNs = new long[tickCapacity];
        tickDtNs = new long[tickCapacity];
        tickDueNs = new long[tickCapacity];
        tickPostedNs = new long[tickCapacity];
        tickTargetReadNs = new long[tickCapacity];
        tickTraceId = new int[tickCapacity];
        tickTrailCount = new int[tickCapacity];
        tickQuadBefore = new int[tickCapacity];
        tickQuadAfter = new int[tickCapacity];
        tickClearCount = new int[tickCapacity];
        tickClearMask = new int[tickCapacity];
        tickSpringTicks = new int[tickCapacity];
        tickJumpCount = new int[tickCapacity];
        tickFlags = new int[tickCapacity];
        tickRecovery = new byte[tickCapacity];
        tickRecoveryCode = new byte[tickCapacity];
        tickTargetChanged = new byte[tickCapacity];

        trailTickSeq = new int[rowCapacity];
        trailOrdinal = new int[rowCapacity];
        trailId = new int[rowCapacity];
        trailCurrentLine = new int[rowCapacity];
        trailTargetCx = new double[rowCapacity];
        trailTargetCy = new double[rowCapacity];
        trailTargetW = new double[rowCapacity];
        trailTargetH = new double[rowCapacity];
        trailTargetChanged = new byte[rowCapacity];
        trailX0 = new double[rowCapacity];
        trailY0 = new double[rowCapacity];
        trailX1 = new double[rowCapacity];
        trailY1 = new double[rowCapacity];
        trailX2 = new double[rowCapacity];
        trailY2 = new double[rowCapacity];
        trailX3 = new double[rowCapacity];
        trailY3 = new double[rowCapacity];
        trailDurationMs0 = new double[rowCapacity];
        trailDurationMs1 = new double[rowCapacity];
        trailDurationMs2 = new double[rowCapacity];
        trailDurationMs3 = new double[rowCapacity];
        trailLengthShortMask = new int[rowCapacity];
        trailUnresolvedMask = new int[rowCapacity];
        trailClampMask = new int[rowCapacity];
        trailJumpMask = new int[rowCapacity];
        trailFlags = new int[rowCapacity];

        quadTickSeq = new int[rowCapacity];
        quadOrdinal = new int[rowCapacity];
        quadX0 = new double[rowCapacity];
        quadY0 = new double[rowCapacity];
        quadX1 = new double[rowCapacity];
        quadY1 = new double[rowCapacity];
        quadX2 = new double[rowCapacity];
        quadY2 = new double[rowCapacity];
        quadX3 = new double[rowCapacity];
        quadY3 = new double[rowCapacity];
        quadGlow = new float[rowCapacity];

        repaintTickSeq = new int[rowCapacity];
        repaintSeq = new int[rowCapacity];
        repaintTraceId = new int[rowCapacity];
        repaintStartNs = new long[rowCapacity];
        repaintEndNs = new long[rowCapacity];
        repaintX = new int[rowCapacity];
        repaintY = new int[rowCapacity];
        repaintW = new int[rowCapacity];
        repaintH = new int[rowCapacity];
        repaintFlags = new int[rowCapacity];

        paintSeq = new int[tickCapacity];
        paintTraceId = new int[tickCapacity];
        paintStartNs = new long[tickCapacity];
        paintEndNs = new long[tickCapacity];
        paintClipX = new int[tickCapacity];
        paintClipY = new int[tickCapacity];
        paintClipW = new int[tickCapacity];
        paintClipH = new int[tickCapacity];
        paintCoalesced = new int[tickCapacity];
        paintEarliestSeq = new int[tickCapacity];
        paintEarliestNs = new long[tickCapacity];
        paintUnionArea = new long[tickCapacity];
        paintCaretEventSeq = new int[tickCapacity];
        paintCaretEventNs = new long[tickCapacity];
        paintFlags = new int[tickCapacity];

        eventSeq = new int[tickCapacity];
        eventTraceId = new int[tickCapacity];
        eventNs = new long[tickCapacity];
        eventKind = new byte[tickCapacity];
        eventTickSeq = new int[tickCapacity];
        eventFlags = new int[tickCapacity];

        paintedPaintSeq = new int[rowCapacity];
        paintedTickSeq = new int[rowCapacity];
        paintedTrailOrdinal = new int[rowCapacity];
        paintedX0 = new double[rowCapacity];
        paintedY0 = new double[rowCapacity];
        paintedX1 = new double[rowCapacity];
        paintedY1 = new double[rowCapacity];
        paintedX2 = new double[rowCapacity];
        paintedY2 = new double[rowCapacity];
        paintedX3 = new double[rowCapacity];
        paintedY3 = new double[rowCapacity];
        paintedSource = new byte[rowCapacity];
        paintedExtrapolateDtNs = new long[rowCapacity];
        paintedGlowLayers = new int[rowCapacity];
        paintedGlowWidthPx = new float[rowCapacity];
        paintedMinX = new double[rowCapacity];
        paintedMinY = new double[rowCapacity];
        paintedMaxX = new double[rowCapacity];
        paintedMaxY = new double[rowCapacity];
        paintedQuadPaintNs = new long[rowCapacity];
        paintedFlags = new int[rowCapacity];
    }

    // ==================== tick 行 ====================

    /**
     * 分配一行 detail-tick。
     *
     * @return 行号；容量已满返回 -1（该 tick 的 trail/quad 也不再记录）
     */
    public int beginTick(int traceId, long startNs, long dueNs, long postedNs) {
        if (tickCount >= tickCapacity) {
            return -1;
        }
        int i = tickCount;
        tickCount = i + 1;
        tickTraceId[i] = traceId;
        tickStartNs[i] = startNs;
        tickDueNs[i] = dueNs;
        tickPostedNs[i] = postedNs;
        tickTargetReadNs[i] = -1L;
        tickFlags[i] = DetailFlags.UNFINISHED;
        return i;
    }

    public void endTick(int i, long endNs) {
        if (i < 0 || i >= tickCount) {
            return;
        }
        tickEndNs[i] = endNs;
        tickFlags[i] &= ~DetailFlags.UNFINISHED;
    }

    public void markPendingDropped() {
        pendingDropped++;
    }

    // ==================== 只读查询 ====================

    public int tickCount() {
        return tickCount;
    }

    public int trailCount() {
        return trailCount;
    }

    public int quadCount() {
        return quadCount;
    }

    public int repaintCount() {
        return repaintCount;
    }

    public int paintCount() {
        return paintCount;
    }

    public int eventCount() {
        return eventCount;
    }

    public int tickCapacity() {
        return tickCapacity;
    }

    public int rowCapacity() {
        return rowCapacity;
    }

    public long pendingDropped() {
        return pendingDropped;
    }

    public int appendTrailRow() {
        if (trailCount >= rowCapacity) {
            return -1;
        }
        int i = trailCount;
        trailCount = i + 1;
        return i;
    }

    public int appendQuadRow() {
        if (quadCount >= rowCapacity) {
            return -1;
        }
        int i = quadCount;
        quadCount = i + 1;
        return i;
    }

    public int appendRepaintRow() {
        if (repaintCount >= rowCapacity) {
            return -1;
        }
        int i = repaintCount;
        repaintCount = i + 1;
        return i;
    }

    public int appendPaintRow() {
        if (paintCount >= tickCapacity) {
            return -1;
        }
        int i = paintCount;
        paintCount = i + 1;
        return i;
    }

    public int paintedCount() {
        return paintedCount;
    }

    public int appendPaintedRow() {
        if (paintedCount >= rowCapacity) {
            return -1;
        }
        int i = paintedCount;
        paintedCount = i + 1;
        return i;
    }

    public int appendEventRow() {
        if (eventCount >= tickCapacity) {
            return -1;
        }
        int i = eventCount;
        eventCount = i + 1;
        return i;
    }

    /** 任一流写满（含配对溢出）即为 true —— 与 C1 一起触发 {@code buffer-full}。 */
    public boolean isFull() {
        return tickCount >= tickCapacity
                || trailCount >= rowCapacity
                || quadCount >= rowCapacity
                || repaintCount >= rowCapacity
                || paintCount >= tickCapacity
                || eventCount >= tickCapacity
                || paintedCount >= rowCapacity
                || pendingDropped > 0L;
    }

    /**
     * 粗略内存估算（字节）。按各定长数组的容量 × 元素宽度累加，
     * <b>不是实际堆 / 进程内存测量</b>；报告引用时必须标明是估算口径。
     * 逐帧四角几何是主要项。
     */
    public long estimatedBytes() {
        long tick = (long) tickCapacity * (8L * 7 + 4L * 9 + 3L);
        // 16 个 double：target 4 + 四角 8 + 时长 4。
        long trail = (long) rowCapacity * (4L * 4 + 8L * 16 + 4L * 5 + 1L);
        long quad = (long) rowCapacity * (4L * 2 + 8L * 8 + 4L);
        long repaint = (long) rowCapacity * (4L * 3 + 8L * 2 + 4L * 5);
        long paint = (long) tickCapacity * (4L * 8 + 8L * 6);
        long event = (long) tickCapacity * (4L * 4 + 8L + 1L);
        // painted：12 个 double（四角 8 + 包围盒 4）+ 2 个 long（extrapolateDtNs/quadPaintNs）
        // + 5 个 int + 1 个 float + 1 个 byte。（审查修正：原写 3 个 long，高估 8B/行。）
        long painted = (long) rowCapacity * (8L * 12 + 8L * 2 + 4L * 5 + 4L + 1L);
        return tick + trail + quad + repaint + paint + event + painted;
    }

    /** data_flags 位定义（与 docs/E01-FRAME-EVIDENCE.md 逐位一致）。 */
    public static final class DetailFlags {
        public static final int NON_FINITE = 1;
        public static final int TARGET_UNKNOWN = 1 << 1;
        public static final int ORDINAL_OVERFLOW = 1 << 2;
        public static final int CLAMP_UNOBSERVABLE = 1 << 3;
        public static final int TRAIL_BUFFER_FULL = 1 << 4;
        public static final int MISSING_NO_TRAIL = 1 << 5;
        public static final int MISSING_NOT_SHOWING = 1 << 6;
        public static final int MISSING_STATIC = 1 << 7;
        public static final int MISSING_AFTERIMAGE = 1 << 8;
        public static final int DT_UNKNOWN = 1 << 9;
        public static final int FOCUS_IN_ACTION = 1 << 10;
        public static final int REQUEST_SEQ_UNKNOWN = 1 << 11;
        public static final int BUFFER_FULL = 1 << 12;
        public static final int CLIP_UNKNOWN = 1 << 13;
        public static final int UNFINISHED = 1 << 14;

        private DetailFlags() {
        }
    }
}
