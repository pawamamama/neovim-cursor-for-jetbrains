package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

/**
 * 帧测量的定长缓冲区（C1 · 解决旧日志层 P2/P4）。
 *
 * <h2>为什么不用 List / 对象</h2>
 *
 * <p>旧 {@code CursorDiag} 每帧拼字符串、写文件，用户实测「开日志影响帧率」。C1 的热路径
 * （每 tick / 每 paint / 每次 repaint 请求）<b>只允许</b> {@code System.nanoTime()}、
 * 基本类型数组写入、int/long 自增。本类因此全部用预分配的基本类型数组，
 * 写入方法里没有 {@code new}、没有锁、没有 I/O、没有字符串、没有集合。
 *
 * <h2>容量与上限</h2>
 *
 * <p>tick / paint / caret 流默认 {@link #DEFAULT_CAPACITY}（32,768）；repaint 流为它的
 * 2 倍（{@code repaintCapacity}），未消费请求环 512 条、非 TARGET 汇总 64 条。
 * 120 秒 × 240 次/秒 = 28,800，留了余量。写满后<b>不回绕覆盖</b>：{@link #isFull()} 返回 true，由
 * {@code FrameTelemetry} 以 {@code buffer-full} 停下并出报告 —— 覆盖会让分布失真，
 * 且用户无从知道数据被截断过。
 *
 * <h2>单写者</h2>
 *
 * <p>所有写入都在 EDT 上发生（tick / paint / repaint 请求 / 光标事件都在 EDT），
 * 所以这里<b>没有 volatile、没有锁</b>。停止时把本对象整个交给后台线程，
 * 之后 EDT 不再碰它（见 {@code FrameTelemetry.stop}）。
 */
public final class TelemetryBuffers {

    /** tick / paint / caret 流的默认容量；repaint 流用它的 2 倍（见 {@link #repaintCapacity}）。 */
    public static final int DEFAULT_CAPACITY = 32_768;

    /** 尚未被 paint 消费的 repaint 请求上限。超过就丢最旧的（并计入 {@link #pendingDropped()}）。 */
    private static final int MAX_PENDING_REQUESTS = 512;

    /** 非 TARGET animator 汇总表的最大条目数（正常情况下 11 个左右）。 */
    private static final int MAX_NON_TARGET = 64;

    /** 单次 paint 参与并集计算的被覆盖请求上限；超过时区域扩大比记为未知（-1）。 */
    private static final int MAX_UNION_RECTS = 32;

    private final int capacity;

    /**
     * repaint 请求流的容量：tick 容量的 2 倍。
     *
     * <p><b>为什么不是 1 倍</b>：跨行移动时 {@code submitRepaint} 可能在一帧内
     * 调两次 {@code repaintRegion}（两个 dirty 区域不相交）。144fps × 2 = 288 条/秒，
     * 120 秒需要 34,560 条 —— 32,768 会在约 113.8 秒提前 {@code buffer-full}。
     * 翻倍后仍是有界数组，内存只多约 0.8 MB。
     */
    private final int repaintCapacity;

    // ==================== TARGET tick 流 ====================

    public final long[] tickStartNs;
    public final long[] tickEndNs;
    public final long[] tickDueNs;
    public final long[] tickPostedNs;
    public final long[] tickExpectedNs;
    public final int[] tickTraceId;
    /** 1 = 本帧有动画（与 {@code recordFrameStats(now, active)} 同一个 active 语义）。 */
    public final byte[] tickActive;
    private int tickCount;

    // ==================== repaint 请求流 ====================

    public final long[] repaintTimeNs;
    public final int[] repaintX;
    public final int[] repaintY;
    public final int[] repaintW;
    public final int[] repaintH;
    private int repaintCount;

    // ==================== 尚未被 paint 消费的请求（环形） ====================

    private final long[] pendTimeNs;
    private final int[] pendX;
    private final int[] pendY;
    private final int[] pendW;
    private final int[] pendH;
    /** C1.1：请求在本流里的稳定序号（= repaint 行号），供 paint 配对回溯。 */
    private final int[] pendSeq;
    private int pendHead;
    private int pendCount;
    private long pendDropped;

    // ==================== paint 流 ====================

    public final long[] paintStartNs;
    public final long[] paintEndNs;
    /** 被本次 paint 覆盖的请求里最早的时刻；没有请求时为 -1。 */
    public final long[] paintEarliestNs;
    /** 光标事件 → 本次 paint 结束；没有待处理事件时为 -1。 */
    public final long[] paintCaretNs;
    /** 被覆盖请求的面积并集；请求数超过 {@link #MAX_UNION_RECTS} 时为 -1。 */
    public final long[] paintUnionArea;
    public final int[] paintClipArea;
    public final int[] paintCoalesced;
    /** 裁剪区面积 ÷ 请求面积并集 × 1000；未知时为 -1。 */
    public final int[] paintRegionExtMilli;
    private int paintCount;

    // ==================== 光标事件流 ====================

    public final long[] caretEventNs;
    private int caretCount;

    // ==================== 非 TARGET animator 汇总 ====================

    private final int[] ntTraceId;
    private final int[] ntKind;
    private final int[] ntCategory;
    private final long[] ntTicks;
    private final long[] ntTickNs;
    private final long[] ntPaints;
    private final long[] ntPaintNs;
    private int ntCount;
    private long ntDropped;

    // ==================== 钩子自身开销抽样 ====================

    private long hookCalls;
    private long sampledCalls;
    private long sampledNanos;

    // ==================== 复用的草稿区（零分配） ====================

    private final int[] ux = new int[MAX_UNION_RECTS * 2];
    private final int[] uyLo = new int[MAX_UNION_RECTS];
    private final int[] uyHi = new int[MAX_UNION_RECTS];
    private final int[] coverX = new int[MAX_UNION_RECTS];
    private final int[] coverY = new int[MAX_UNION_RECTS];
    private final int[] coverW = new int[MAX_UNION_RECTS];
    private final int[] coverH = new int[MAX_UNION_RECTS];
    private final long[] keepTime = new long[MAX_PENDING_REQUESTS];
    private final int[] keepX = new int[MAX_PENDING_REQUESTS];
    private final int[] keepY = new int[MAX_PENDING_REQUESTS];
    private final int[] keepW = new int[MAX_PENDING_REQUESTS];
    private final int[] keepH = new int[MAX_PENDING_REQUESTS];
    private final int[] keepSeq = new int[MAX_PENDING_REQUESTS];

    // 最近一次 beginPaint 的中间结果（endPaint 用）
    private long lastPaintStartNs;
    private int lastClipArea;
    private int lastCoalesced;
    private long lastEarliestNs;
    private int lastEarliestSeq;
    private long lastUnionArea;
    private int lastRegionExtMilli;
    private long lastCaretEventNs;

    public TelemetryBuffers(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity 必须 > 0: " + capacity);
        }
        this.capacity = capacity;
        this.repaintCapacity = capacity * 2;
        tickStartNs = new long[capacity];
        tickEndNs = new long[capacity];
        tickDueNs = new long[capacity];
        tickPostedNs = new long[capacity];
        tickExpectedNs = new long[capacity];
        tickTraceId = new int[capacity];
        tickActive = new byte[capacity];

        repaintTimeNs = new long[repaintCapacity];
        repaintX = new int[repaintCapacity];
        repaintY = new int[repaintCapacity];
        repaintW = new int[repaintCapacity];
        repaintH = new int[repaintCapacity];

        pendTimeNs = new long[MAX_PENDING_REQUESTS];
        pendX = new int[MAX_PENDING_REQUESTS];
        pendY = new int[MAX_PENDING_REQUESTS];
        pendW = new int[MAX_PENDING_REQUESTS];
        pendH = new int[MAX_PENDING_REQUESTS];
        pendSeq = new int[MAX_PENDING_REQUESTS];

        paintStartNs = new long[capacity];
        paintEndNs = new long[capacity];
        paintEarliestNs = new long[capacity];
        paintCaretNs = new long[capacity];
        paintUnionArea = new long[capacity];
        paintClipArea = new int[capacity];
        paintCoalesced = new int[capacity];
        paintRegionExtMilli = new int[capacity];

        caretEventNs = new long[capacity];

        ntTraceId = new int[MAX_NON_TARGET];
        ntKind = new int[MAX_NON_TARGET];
        ntCategory = new int[MAX_NON_TARGET];
        ntTicks = new long[MAX_NON_TARGET];
        ntTickNs = new long[MAX_NON_TARGET];
        ntPaints = new long[MAX_NON_TARGET];
        ntPaintNs = new long[MAX_NON_TARGET];
    }

    // ==================== 钩子开销抽样 ====================

    /**
     * 每 256 次钩子调用抽 1 次，返回这次抽样的起始 {@code nanoTime}；不抽的调用返回 0。
     *
     * <p>抽样本身也会增加开销，所以报告里写的是「估算」。它的用途是回答
     * 「测量层自己是不是把帧率拖慢了」，不是精确计时。
     */
    public long enterHook() {
        long c = hookCalls;
        hookCalls = c + 1L;
        return ((c & 255L) == 0L) ? System.nanoTime() : 0L;
    }

    /** 与 {@link #enterHook()} 配对；{@code sampleStartNs == 0} 时什么都不做。 */
    public void exitHook(long sampleStartNs) {
        if (sampleStartNs != 0L) {
            sampledNanos += System.nanoTime() - sampleStartNs;
            sampledCalls++;
        }
    }

    // ==================== TARGET tick ====================

    public boolean appendTick(long startNs, long endNs, long dueNs, long postedNs,
                              long expectedNs, int traceId, boolean active) {
        if (tickCount >= capacity) {
            return false;
        }
        int i = tickCount;
        tickStartNs[i] = startNs;
        tickEndNs[i] = endNs;
        tickDueNs[i] = dueNs;
        tickPostedNs[i] = postedNs;
        tickExpectedNs[i] = expectedNs;
        tickTraceId[i] = traceId;
        tickActive[i] = active ? (byte) 1 : (byte) 0;
        tickCount = i + 1;
        return true;
    }

    // ==================== repaint 请求 ====================

    /**
     * 记录一次实际发出的 {@code panel.repaint(x,y,w,h)}，并放进「尚未被画」的队列。
     *
     * @return false 表示 repaint 原始流已满（触发自动停止）；未画队列仍会收到它。
     */
    public boolean addRepaintRequest(long nowNs, int x, int y, int w, int h) {
        boolean streamOk = true;
        int seq = repaintCount;
        if (repaintCount >= repaintCapacity) {
            streamOk = false;
        } else {
            int i = repaintCount;
            repaintTimeNs[i] = nowNs;
            repaintX[i] = x;
            repaintY[i] = y;
            repaintW[i] = w;
            repaintH[i] = h;
            repaintCount = i + 1;
        }
        addPending(seq, nowNs, x, y, w, h);
        return streamOk;
    }

    private void addPending(int seq, long nowNs, int x, int y, int w, int h) {
        if (pendCount == MAX_PENDING_REQUESTS) {
            pendHead = (pendHead + 1) % MAX_PENDING_REQUESTS;
            pendCount--;
            pendDropped++;
        }
        int idx = (pendHead + pendCount) % MAX_PENDING_REQUESTS;
        pendTimeNs[idx] = nowNs;
        pendX[idx] = x;
        pendY[idx] = y;
        pendW[idx] = w;
        pendH[idx] = h;
        pendSeq[idx] = seq;
        pendCount++;
    }

    // ==================== paint ====================

    /**
     * 一次 {@code paintComponent} 开始：用本次裁剪区消费「尚未被画」的请求。
     *
     * <p>只消费与裁剪区相交的请求；不相交的留到下一次 paint（Swing 可能分多次画）。
     * 被消费请求的个数、最早时刻、面积并集、区域扩大比都写进复用的中间字段，
     * 由 {@link #endPaint(long)} 落进 paint 流。
     *
     * @param caretEventNs 待处理的光标事件时刻（0 = 没有）
     */
    public void beginPaint(long startNs, int clipX, int clipY, int clipW, int clipH,
                           long caretEventNs) {
        lastPaintStartNs = startNs;
        lastCaretEventNs = caretEventNs;
        lastCoalesced = 0;
        lastEarliestNs = -1L;
        lastEarliestSeq = -1;
        lastUnionArea = -1L;
        lastRegionExtMilli = -1;
        lastClipArea = (clipW > 0 && clipH > 0) ? clipW * clipH : 0;
        if (clipW <= 0 || clipH <= 0) {
            return;
        }
        int covered = consumeCovered(clipX, clipY, clipW, clipH);
        lastCoalesced = covered;
        applyUnion(covered);
    }

    /** 消费与裁剪区相交的请求；返回被覆盖个数（并集最多统计 {@link #MAX_UNION_RECTS} 个）。 */
    private int consumeCovered(int clipX, int clipY, int clipW, int clipH) {
        int covered = 0;
        int kept = 0;
        for (int k = 0; k < pendCount; k++) {
            int idx = (pendHead + k) % MAX_PENDING_REQUESTS;
            int x = pendX[idx];
            int y = pendY[idx];
            int w = pendW[idx];
            int h = pendH[idx];
            if (intersects(x, y, w, h, clipX, clipY, clipW, clipH)) {
                if (covered < MAX_UNION_RECTS) {
                    coverX[covered] = x;
                    coverY[covered] = y;
                    coverW[covered] = w;
                    coverH[covered] = h;
                }
                covered++;
                long t = pendTimeNs[idx];
                if (lastEarliestNs < 0L || t < lastEarliestNs) {
                    lastEarliestNs = t;
                    lastEarliestSeq = pendSeq[idx];
                }
            } else {
                keepTime[kept] = pendTimeNs[idx];
                keepX[kept] = x;
                keepY[kept] = y;
                keepW[kept] = w;
                keepH[kept] = h;
                keepSeq[kept] = pendSeq[idx];
                kept++;
            }
        }
        // 把未覆盖的请求压回队首（原地写回复用数组，无分配）
        for (int k = 0; k < kept; k++) {
            pendTimeNs[k] = keepTime[k];
            pendX[k] = keepX[k];
            pendY[k] = keepY[k];
            pendW[k] = keepW[k];
            pendH[k] = keepH[k];
            pendSeq[k] = keepSeq[k];
        }
        pendHead = 0;
        pendCount = kept;
        return covered;
    }

    private void applyUnion(int covered) {
        if (covered <= 0 || covered > MAX_UNION_RECTS) {
            return;
        }
        long union = unionArea(covered);
        lastUnionArea = union;
        if (union > 0L) {
            long milli = lastClipArea * 1000L / union;
            lastRegionExtMilli = (int) Math.min((long) Integer.MAX_VALUE, milli);
        }
    }

    /** 一次 {@code paintComponent} 结束：把中间结果追加进 paint 流。 */
    public boolean endPaint(long endNs) {
        if (paintCount >= capacity) {
            return false;
        }
        int i = paintCount;
        paintStartNs[i] = lastPaintStartNs;
        paintEndNs[i] = endNs;
        paintEarliestNs[i] = lastEarliestNs;
        paintUnionArea[i] = lastUnionArea;
        paintClipArea[i] = lastClipArea;
        paintCoalesced[i] = lastCoalesced;
        paintRegionExtMilli[i] = lastRegionExtMilli;
        // nanoTime 的原点任意、可以为负，所以用 != 0 判断「有没有事件」，不能用 > 0。
        paintCaretNs[i] = (lastCaretEventNs != 0L && endNs >= lastCaretEventNs)
                ? endNs - lastCaretEventNs : -1L;
        paintCount = i + 1;
        return true;
    }

    private static boolean intersects(int x, int y, int w, int h,
                                      int cx, int cy, int cw, int ch) {
        return x < cx + cw && x + w > cx && y < cy + ch && y + h > cy;
    }

    /**
     * 被覆盖请求的面积并集（精确值，最多 {@link #MAX_UNION_RECTS} 个矩形）。
     *
     * <p>做法：把所有矩形的左右边界排序，按 x 切片；每个切片内对 y 区间求并。
     * 全部使用预分配数组，无分配。矩形很少（通常 1~3 个），开销可忽略。
     */
    private long unionArea(int n) {
        int m = 0;
        for (int i = 0; i < n; i++) {
            ux[m++] = coverX[i];
            ux[m++] = coverX[i] + coverW[i];
        }
        insertionSort(ux, m);

        long area = 0L;
        for (int k = 0; k + 1 < m; k++) {
            int x0 = ux[k];
            int x1 = ux[k + 1];
            if (x1 <= x0) {
                continue;
            }
            int intervals = 0;
            for (int i = 0; i < n; i++) {
                int rx0 = coverX[i];
                int rx1 = coverX[i] + coverW[i];
                if (rx0 <= x0 && rx1 >= x1) {
                    uyLo[intervals] = coverY[i];
                    uyHi[intervals] = coverY[i] + coverH[i];
                    intervals++;
                }
            }
            if (intervals == 0) {
                continue;
            }
            insertionSortPairs(uyLo, uyHi, intervals);
            long covered = 0L;
            int lo = uyLo[0];
            int hi = uyHi[0];
            for (int i = 1; i < intervals; i++) {
                if (uyLo[i] > hi) {
                    covered += (long) hi - lo;
                    lo = uyLo[i];
                    hi = uyHi[i];
                } else if (uyHi[i] > hi) {
                    hi = uyHi[i];
                }
            }
            covered += (long) hi - lo;
            area += (long) (x1 - x0) * covered;
        }
        return area;
    }

    private static void insertionSort(int[] a, int n) {
        for (int i = 1; i < n; i++) {
            int v = a[i];
            int j = i - 1;
            while (j >= 0 && a[j] > v) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = v;
        }
    }

    private static void insertionSortPairs(int[] lo, int[] hi, int n) {
        for (int i = 1; i < n; i++) {
            int loV = lo[i];
            int hiV = hi[i];
            int j = i - 1;
            while (j >= 0 && lo[j] > loV) {
                lo[j + 1] = lo[j];
                hi[j + 1] = hi[j];
                j--;
            }
            lo[j + 1] = loV;
            hi[j + 1] = hiV;
        }
    }

    // ==================== 光标事件 ====================

    public boolean addCaretEvent(long nowNs) {
        if (caretCount >= capacity) {
            return false;
        }
        caretEventNs[caretCount] = nowNs;
        caretCount++;
        return true;
    }

    // ==================== 非 TARGET 汇总 ====================

    public void addNonTargetTick(int traceId, int kind, int category, long costNs) {
        int i = nonTargetIndex(traceId, kind, category);
        if (i < 0) {
            return;
        }
        ntCategory[i] = category;
        ntTicks[i]++;
        ntTickNs[i] += costNs;
    }

    public void addNonTargetPaint(int traceId, int kind, int category, long costNs) {
        int i = nonTargetIndex(traceId, kind, category);
        if (i < 0) {
            return;
        }
        ntCategory[i] = category;
        ntPaints[i]++;
        ntPaintNs[i] += costNs;
    }

    private int nonTargetIndex(int traceId, int kind, int category) {
        for (int i = 0; i < ntCount; i++) {
            if (ntTraceId[i] == traceId) {
                if (ntKind[i] < 0 && kind >= 0) {
                    ntKind[i] = kind;
                }
                return i;
            }
        }
        if (ntCount >= MAX_NON_TARGET) {
            ntDropped++;
            return -1;
        }
        int i = ntCount;
        ntCount = i + 1;
        ntTraceId[i] = traceId;
        ntKind[i] = kind;
        ntCategory[i] = category;
        return i;
    }

    /** 查非 TARGET 条目的编辑器种类（-1 = 尚未见过）。 */
    public int nonTargetKindOf(int traceId) {
        for (int i = 0; i < ntCount; i++) {
            if (ntTraceId[i] == traceId) {
                return ntKind[i];
            }
        }
        return -1;
    }

    /** 查非 TARGET 条目的类别序号（{@link TelemetryCategory#UNKNOWN} 的 ordinal 为未知）。 */
    public int nonTargetCategoryOf(int traceId) {
        for (int i = 0; i < ntCount; i++) {
            if (ntTraceId[i] == traceId) {
                return ntCategory[i];
            }
        }
        return TelemetryCategory.UNKNOWN.ordinal();
    }

    // ==================== 只读查询 ====================

    public int capacity() {
        return capacity;
    }

    public int tickCount() {
        return tickCount;
    }

    public int repaintCount() {
        return repaintCount;
    }

    public int paintCount() {
        return paintCount;
    }

    public int caretCount() {
        return caretCount;
    }

    public int nonTargetCount() {
        return ntCount;
    }

    public int nonTargetTraceId(int i) {
        return ntTraceId[i];
    }

    public int nonTargetKind(int i) {
        return ntKind[i];
    }

    public int nonTargetCategory(int i) {
        return ntCategory[i];
    }

    public long nonTargetTicks(int i) {
        return ntTicks[i];
    }

    public long nonTargetTickNs(int i) {
        return ntTickNs[i];
    }

    public long nonTargetPaints(int i) {
        return ntPaints[i];
    }

    public long nonTargetPaintNs(int i) {
        return ntPaintNs[i];
    }

    public long hookCalls() {
        return hookCalls;
    }

    public long sampledCalls() {
        return sampledCalls;
    }

    public long sampledNanos() {
        return sampledNanos;
    }

    public long pendingDropped() {
        return pendDropped;
    }

    // ==================== C1.1 detail 只读访问器 ====================

    /** 本 paint 覆盖的未消费请求数（{@code beginPaint} 刚算出的值）。 */
    public int lastCoalesced() {
        return lastCoalesced;
    }

    /** 被覆盖请求里最早的时刻；-1 = 无。 */
    public long lastEarliestRequestNs() {
        return lastEarliestNs;
    }

    /** 被覆盖请求里最早那个的稳定序号；-1 = 无。 */
    public int lastEarliestRequestSeq() {
        return lastEarliestSeq;
    }

    /** 被覆盖请求的面积并集；-1 = 未知。 */
    public long lastUnionArea() {
        return lastUnionArea;
    }

    public long nonTargetDropped() {
        return ntDropped;
    }

    /** 任一缓冲区写满（含未消费请求被丢弃）即为 true —— 触发 {@code buffer-full} 停止。 */
    public boolean isFull() {
        return tickCount >= capacity
                || repaintCount >= repaintCapacity
                || paintCount >= capacity
                || caretCount >= capacity
                || pendDropped > 0L;
    }

    /**
     * 粗略内存估算（字节）。报告里写给用户看，避免「测量层自己吃掉几百 MB」。
     */
    public long estimatedBytes() {
        long tick = (long) capacity * (8L * 5 + 4 + 1);
        long repaint = (long) repaintCapacity * (8L + 4L * 4);
        long paint = (long) capacity * (8L * 5 + 4L * 3);
        long caret = (long) capacity * 8L;
        long pending = (long) MAX_PENDING_REQUESTS * (8L + 4L * 5);
        long nonTarget = (long) MAX_NON_TARGET * (4L * 3 + 8L * 4);
        long scratch = (long) MAX_UNION_RECTS * 16L + (long) MAX_PENDING_REQUESTS * 28L;
        return tick + repaint + paint + caret + pending + nonTarget + scratch;
    }
}
