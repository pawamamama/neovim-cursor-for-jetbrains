package com.github.yyyolo7a79.neovidecursor.ui;

/**
 * 单个拖尾的「首帧时钟」—— 只对<b>跨行</b>动画生效的物理时钟规则（不依赖 Swing，探针可直接驱动）。
 *
 * <h2>要解决的问题（E01，2026-11-16）</h2>
 * 跨行（Enter / 行合并）时，IDE 在按键前后常常卡一下（EDT 被占 10~30ms）。
 * 旧逻辑把「跳变 tick 的 dt」原样喂给弹簧，而这个 dt 包含了<b>目标变化之前</b>的时间；
 * 新文字第一次上屏时缎带已经「老了」。更糟的是前缘 20ms 的角在首帧就被
 * {@code animationLength <= dt} 短路归位，伸出阶段一帧都没画出来。
 *
 * <h2>规则</h2>
 * <ul>
 *   <li><b>R1 跳变帧不预支时间</b>：跳变 tick 的步长 = {@code min(dt, 标称帧长)}。</li>
 *   <li><b>R2 首次上屏前时钟暂停</b>：跳变 tick 之后，到该 trail 第一次<b>完整覆盖</b>它的
 *       paint 为止，tick 对它的 dt = 0。兜底：{@link #FALLBACK_NANOS} 内仍无完整 paint，
 *       就从那一 tick 起恢复按真实时间推进（防止不可见编辑器冻结）。
 *       首次完整 paint 之后，时钟从那次 paint 的开始时刻起按真实时间走。</li>
 *   <li><b>R3 的时钟部分</b>：每次 paint 外推的时间量 = {@code paintStart − 物理时钟当前时刻}，
 *       上限见 N2；暂停期间为 0。几何本身由 {@code SpringTrail} 用
 *       {@code DampedSpring} 的同一份闭式解算出，本类只管「时间」。</li>
 *   <li><b>N1 每拍最多一个标称帧，不记账</b>（2026-11-21）：动画进行中、非暂停 /
 *       非 recovery / 非兜底的 tick，物理步长 = {@code min(tickNanos − clockNanos, nominalDt)}。
 *       超出一个标称帧的部分<b>丢弃</b>，之后不补。卡顿结束后拖尾按标称帧一帧一帧播完，
 *       不会在一拍里走完一大段（用户看到的「跳变」）。
 *       <b>仅当本次跳变的阶段 D 判据通过且标称帧有效（{@code 0 < capDt < maxDt}，
 *       见 {@link #stepCap}）时生效。</b></li>
 *   <li><b>N2 paint 不外推</b>（2026-11-22 起）：N1 生效（阶段 D 判据通过、
 *       {@code 0 < capDt < maxDt}）且本张 paint 不属于 recovery / 50ms 兜底拍时，
 *       完整 paint <b>只画最近一次 tick 的几何</b>，{@link #paintDelta} 恒为 0，不再额外外推。
 *       旧行为（公式为「时钟 + min(paintStart−时钟, 标称帧)」）会让卡顿后连续两张完整
 *       paint 累计推进接近两个标称帧；改为不外推后，paint 与 tick 的几何严格同源，
 *       不会画出去又缩回。判据不通过（{@code capDt == 0}）时仍按旧逻辑外推，
 *       上限是 {@code stepCap(maxDt)} = {@code maxDt}；上限非法（NaN / ≤0 / ≥ {@code maxDt}）
 *       同样退回 {@code maxDt}，与 0.9.165 逐位一致。
 *       <b>recovery / 50ms 兜底</b>会把 {@code bypassPaintExtrapolation} 置 true，
 *       它只在<b>下一次正常正步长 tick</b> 才清零（{@link #onFullPaint} 不清零），
 *       所以其后<b>每一张</b> paint 都保留旧外推，不是只第一张；外推量仍走
 *       {@code stepCap}：有效 cap 下按标称帧限幅，只有非 gate / 非法 cap 才退回
 *       {@code MAX_DT}。</li>
 * </ul>
 *
 * <h2>阶段 D（2026-11-21）：N1 / N2 只对「行数变化」的跨行跳变启用</h2>
 * N1 / N2 的初衷是 Enter / Backspace 后 EDT 被占导致的「一拍走一大段」。
 * 但拖选、方向键、点击等跨行跳变也会走同一条时钟规则，卡顿一拍就被同样限速，
 * 实机表现为拖选绘制面积增大（{@code repaint.request.area} p99 7.6k → 57.2k）。
 *
 * <p>因此 N1 / N2 的启用判据收窄为一个<b>可测事实</b>：跳变那一刻<b>文档行数是否变化</b>
 * （{@link DocLineGate}）。Enter / Backspace 插入 / 删除换行时必然变化；拖选 / 方向键 /
 * 点击只移动光标。<b>不用时间阈值、按键间隔或字符数去猜。</b>
 * 判据不通过时：R1 / R2 / R3 / R4 原样保留（0.9.165 语义），只有 N1 / N2 的单步上限
 * 退回 {@code MAX_DT} —— 与 0.9.165 逐位一致。
 *
 * <h2>N1 / N2 的代价（定义性质，不是缺陷）</h2>
 * 跨行动画整体推后「被丢弃的时间」：拖尾在卡顿后会比文字慢一点。
 * 这是「不记账」的直接后果 —— 记账（rate-cap）会让欠下的时间要还，实测追不上墙钟。
 *
 * <h2>不管什么</h2>
 * 短跳（打字 / 删除）、恢复检测（recovery）分支、辉光 / 淡出一律不进入本类的规则：
 * 它们调用 {@link #onJump} / {@link #tickDt} 时本类原样返回传入的 dt。
 *
 * <p><b>线程</b>：只在 EDT 上使用（tick 与 paintComponent 同线程）。时间基准是
 * {@link System#nanoTime()}，与 {@code CaretAnimator.tick()} 的 {@code now}、
 * {@code CaretTrailPanel.paintComponent} 的 {@code paintStart} 同一个时钟。
 */
final class TrailClock {

    /** R2 兜底：跳变后这么久仍没有完整 paint，就恢复推进（50 ms）。 */
    static final long FALLBACK_NANOS = 50_000_000L;

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    /** 最近一次跳变进入了首帧时钟（跨行且非 recovery）；N1/N2 是否启用另看 {@link #capDt}。 */
    private boolean active;

    /** 跳变后尚未出现第一次完整覆盖的 paint（时钟暂停中）。 */
    private boolean awaitingFirstPaint;

    /** 物理时钟当前时刻（nanoTime）：当前弹簧状态在这一刻有效。暂停期间无意义。 */
    private long clockNanos;

    /**
     * 本次跨行动画 N1 / N2 的单步上限（秒）。由 {@link #onJump} 写入：
     * <ul>
     *   <li><b>&gt; 0</b>：正常值 = 标称帧长（1 / targetFps，240 Hz 下 4.166666 ms）；</li>
     *   <li><b>0</b>：本次动画<b>不启用</b> N1 / N2（阶段 D 判据未通过：跳变那一刻
     *       文档行数没变，例如拖选 / 方向键 / 点击）。{@link #stepCap} 退回调用方的
     *       {@code maxDt}，{@link #tickDt} / {@link #paintDelta} 与 0.9.165 逐位一致；
     *       R1 / R2 / R3 / R4 不受影响。</li>
     * </ul>
     * 只在 {@link #active} 期间有意义；{@link #deactivate()} 清零。
     * <p>注意 {@link #stepCap} 还会与 {@code maxDt} 取小：标称帧 ≥ {@code maxDt} 时
     * 退回 {@code maxDt}（非法上限边界），不会因为「启用」反而把动画冻住。
     */
    private double capDt;

    /**
     * 本次 tick 是否走 recovery 或 R2 兜底。两者按既有语义一次性推进 providedDt，
     * 其后的 paint 必须保留旧的外推行为；下一个正常正步长 tick 清除。
     */
    private boolean bypassPaintExtrapolation;

    /** 跳变 tick 的开始时刻，只用于 R2 兜底计时。 */
    private long jumpTickNanos;

    boolean isActive() {
        return active;
    }

    boolean isAwaitingFirstPaint() {
        return awaitingFirstPaint;
    }

    long clockNanosForProbe() {
        return clockNanos;
    }

    /** 完全停用（吸附 / 起飞 / 重置时调用）；之后行为与旧逻辑逐位一致。 */
    void deactivate() {
        active = false;
        awaitingFirstPaint = false;
        capDt = 0.0;
        bypassPaintExtrapolation = false;
    }

    /**
     * 本 tick 发生了跳变（{@code assignRanks → jump} 已执行）时调用。
     *
     * @param clocked 是否进入首帧时钟：跨行跳变且<b>不是</b>恢复检测帧
     * @param n1CapEnabled 阶段 D 判据（{@link DocLineGate}）：跳变那一刻文档行数是否变化。
     *        {@code false} 时本次动画不启用 N1 / N2，后续 tick / paint 的上限退回
     *        {@code maxDt}（0.9.165 语义）；<b>R1 不受影响</b> —— 它在 0.9.165 里
     *        本来就用标称帧。
     * @param providedDt 调用方原本要喂给弹簧的 dt（秒）
     * @param nominalDt 标称帧长（秒）= 1 / targetFps
     * @return 跳变 tick 实际使用的物理步长（秒）
     */
    double onJump(boolean clocked, boolean n1CapEnabled, double providedDt, long tickNanos,
                  double nominalDt) {
        if (!clocked) {
            deactivate();
            return providedDt;
        }
        active = true;
        awaitingFirstPaint = true;
        bypassPaintExtrapolation = false;
        jumpTickNanos = tickNanos;
        clockNanos = tickNanos;
        // N1 / N2 的单步上限只属于本次动画：跳变时刷新（判据未通过时写 0 = 不启用），
        // 停用时清零。必须无条件赋值 —— 只在上限启用时写会让上一次 Enter 的标称帧
        // 泄漏到紧接着的拖选动画里。
        this.capDt = n1CapEnabled ? nominalDt : 0.0;
        // R1：跳变帧最多推进一个标称帧，不预支「目标变化之前」的时间（0.9.165 原样）。
        return Math.min(providedDt, nominalDt);
    }

    /**
     * 非跳变 tick 的步长。
     *
     * <p><b>N1（2026-11-21）</b>：正常推进的这一支返回
     * {@code min(tickNanos − clockNanos, min(maxDt, capDt))}；墙钟照常对齐到
     * {@code tickNanos}，<b>超出一个标称帧的部分直接丢弃、不记账</b>。
     * 暂停（R2）与兜底两支保持原语义 —— 兜底是「不可见编辑器不能冻结」的逃生门，
     * 必须按调用方给的 {@code providedDt} 推进（它已先经 {@code min(rawDt, MAX_DT)}
     * 与 recovery 选择），不能被标称帧截断。
     *
     * @param providedDt 调用方原本要喂给弹簧的 dt（秒，已含 MAX_DT 钳制 / recovery 分支）
     * @param maxDt 调用方单步上限（秒）= MAX_DT；实际上限再与 {@link #capDt} 取小
     * @param recovery 本帧是否走了恢复检测分支；是则沿用 {@code providedDt}（保持既有语义）
     */
    double tickDt(double providedDt, long tickNanos, double maxDt, boolean recovery) {
        if (!active) {
            return providedDt;
        }
        if (recovery) {
            // 长停顿 / 休眠恢复：既有语义（8ms 展开或一次性归位）优先，时钟对齐到现在。
            // 这一次 recovery 之后的 paint 也保留旧外推，避免 N2-zero 改变 recovery 语义。
            awaitingFirstPaint = false;
            bypassPaintExtrapolation = true;
            clockNanos = tickNanos;
            return providedDt;
        }
        if (awaitingFirstPaint) {
            if (tickNanos - jumpTickNanos >= FALLBACK_NANOS) {
                // R2 兜底：不可见编辑器不能冻结。从这一 tick 起恢复，本 tick 沿用调用方的 dt。
                awaitingFirstPaint = false;
                bypassPaintExtrapolation = true;
                clockNanos = tickNanos;
                return providedDt;
            }
            return 0.0;     // R2：时钟暂停，照常提交重绘（由调用方负责）
        }
        double dt = (tickNanos - clockNanos) / NANOS_PER_SECOND;
        // N1：墙钟照常对齐到 tickNanos；超出一个标称帧的部分丢弃，之后不补。
        clockNanos = tickNanos;
        if (!(dt > 0.0)) {
            return 0.0;
        }
        // 正常正步长 tick 之后恢复 N2-zero；recovery / 兜底只影响它们自己的下一次 paint。
        bypassPaintExtrapolation = false;
        return Math.min(dt, stepCap(maxDt));
    }

    /** 一个 tick 推进完之后：弹簧已静止就停用本规则（回到旧逻辑，静态光标零影响）。 */
    void afterTick(boolean animating) {
        if (!animating) {
            deactivate();
        }
    }

    /**
     * R3：本次 paint 应当在「最近一次 tick 后的弹簧状态」上再外推多久（秒）。
     *
     * <p><b>gate=true（N1 生效，{@code 0 < capDt < maxDt}）且未处于 bypass 期间</b>：
     * 正常动画恒返回 0 —— 完整 paint 只画最近一次 tick 的几何，不再额外外推
     * （2026-11-22 N2-zero 契约）。暂停期间（R2）同样为 0。
     *
     * <p><b>recovery / 50 ms 兜底</b>：这两个 tick 的既有语义是一次性推进 providedDt，
     * 并把 {@link #bypassPaintExtrapolation} 置 true；它<b>只在下一个正常正步长 tick
     * 才清零</b>（{@link #onFullPaint} 不清零）。因此其后<b>每一张</b> paint 都保留旧外推，
     * 不是只第一张。外推量仍走 {@link #stepCap}：cap 有效时按标称帧限幅，
     * 只有非 gate / 非法 cap 才退回 {@code maxDt}。
     *
     * <p><b>gate=false（{@code capDt == 0}，拖选 / 方向键 / 点击）</b>：保持 0.9.165 语义，
     * 外推 {@code paintStart − clock}，夹在 {@code [0, maxDt]}。{@code capDt} 非法
     * （NaN / ≤ 0 / ≥ maxDt）时同样退回这一支，绝不冻结动画。
     */
    double paintDelta(long paintStartNanos, double maxDt) {
        if (!active || awaitingFirstPaint) {
            return 0.0;
        }
        if (capDt > 0.0 && capDt < maxDt && !bypassPaintExtrapolation) {
            // gate=true：完整 paint 只画最近 tick 的几何（N2-zero，2026-11-22）。
            return 0.0;
        }
        double d = (paintStartNanos - clockNanos) / NANOS_PER_SECOND;
        if (!(d > 0.0)) {
            return 0.0;
        }
        return Math.min(d, stepCap(maxDt));
    }

    /**
     * N1 / N2 的实际单步上限：调用方上限与 {@link #capDt} 取小。
     *
     * <p><b>{@code capDt <= 0} 表示不启用 N1 / N2</b>（阶段 D 判据未通过的跨行跳变，
     * 例如拖选 / 方向键 / 点击；以及 {@link #deactivate()} 之后）：退回调用方上限
     * {@code maxDt}，与 0.9.165 逐位一致。标称帧本身非法（≤ 0）时同样退回，
     * 避免把动画冻住。
     */
    private double stepCap(double maxDt) {
        final double n = capDt;
        return (n > 0.0 && n < maxDt) ? n : maxDt;
    }

    /**
     * 一次<b>完整覆盖</b>本 trail 的 paint 画完几何之后调用。
     * 第一次调用结束暂停，并把时钟对齐到这次 paint 的开始时刻。
     */
    void onFullPaint(long paintStartNanos) {
        if (active && awaitingFirstPaint) {
            awaitingFirstPaint = false;
            clockNanos = paintStartNanos;
        }
    }

    /**
     * 阶段 D（2026-11-21）判据状态机：<b>跳变那一刻文档行数是否变化</b>。
     *
     * <p>这是 Enter / Backspace 的可测事实 —— 它们插入 / 删除换行时必然改变文档行数；
     * 拖选、方向键、点击、滚动只移动光标，不改行数。<b>判据不看时间、不看按键、不看
     * 字符数</b>。<b>每个 animator（每个编辑器）一个实例</b>：同一编辑器的多个光标共享
     * 一个文档，不同编辑器各读各的文档，互不污染。
     *
     * <p><b>为什么要 stamp</b>：行数只可能在文档被修改时变化，而修改戳每帧反正要读
     * （快速路径判据用）。调用方先用 {@link #stampChanged(long)} 判断，只有戳变了才
     * 真的调 {@code Document.getLineCount()} —— 拖选 / 方向键这类纯移动帧零额外调用。
     *
     * <p><b>已知边界</b>：两帧之间发生多次修改（例如快速连按 Enter + Backspace）只看
     * <b>净</b>行数变化；净行数不变就不算「行数变化」，该次跳变按 0.9.165 处理。
     * 正常按键节奏下一次修改落在一个 tick 里。
     *
     * <p><b>线程</b>：只在 EDT 的 read action 内驱动（调用方负责）。
     */
    static final class DocLineGate {
        /** 上一次读到的文档修改戳；{@link Long#MIN_VALUE} = 还没读过。 */
        private long lastStamp = Long.MIN_VALUE;
        /** 上一次读到的文档行数；-1 = 还没有基线（首次读数不构成「变化」）。 */
        private int lastLineCount = -1;
        /** 本 tick 的判据结果（{@link #beginTick()} 清零）。 */
        private boolean changed;

        /** 每个 tick 开头调用一次：上一 tick 的 true 不许泄漏到本 tick。 */
        void beginTick() {
            changed = false;
        }

        /** 文档修改戳是否变了 —— 变了才需要真的读行数。 */
        boolean stampChanged(long stamp) {
            return stamp != lastStamp;
        }

        /**
         * 读到文档行数之后调用。首次读数只建基线（不构成「变化」）；
         * 之后每次修改戳变化都与上一次读数比较。
         *
         * <p>同一 stamp 重复调用是 no-op（调用方用 {@link #stampChanged} 门控，
         * 这里再守一道，避免误用把结果刷成 false）。
         */
        void observe(long stamp, int lineCount) {
            if (stamp == lastStamp) {
                return;
            }
            lastStamp = stamp;
            changed = lastLineCount >= 0 && lineCount != lastLineCount;
            lastLineCount = lineCount;
        }

        /** 本 tick 文档行数是否变化（= 该跨行跳变是否启用 N1 / N2）。 */
        boolean changedThisTick() {
            return changed;
        }

        /**
         * 本帧行数读取失败（文档不可读）：把 stamp 记为已处理，并让行数基线失效。
         *
         * <p>为什么基线也要失效：失败时行数未知。若保留旧基线，失败后的下一次成功读取
         * 会与「失败前的行数」比较 —— 期间发生的修改可能造成假阳性（例如 Enter 读失败
         * 100→101，之后软换行读到 101 被判成变化）或假阴性（Enter 失败后 Backspace 回到 100）。
         * 失效后下一次成功读取只重建基线（<b>不启用 N1/N2</b>），是保守方向：
         * 宁可退回 0.9.165，也不误限速拖选。
         */
        void skip(long stamp) {
            lastStamp = stamp;
            lastLineCount = -1;
            changed = false;
        }

        /**
         * 单个 trail 本 tick 的 N1 / N2 启用判据。
         *
         * <p>除了「本 tick 行数变了」，还有一种必须继承的情况：<b>recheck 纠正帧</b>。
         * 平台布局可能晚一帧（{@code BUG-016-2}）：Enter 后的第一帧用旧像素位置设了目标，
         * 下一帧强制重走慢路径把目标点纠正过来 —— 那是<b>同一个跳变</b>的第二次
         * {@code setTarget}，文档不会再改一次。若按「本 tick 行数没变」处理，
         * Enter 动画会被腰斩回 0.9.165 的中段大步。
         *
         * <p><b>只认「视觉位置/戳都没变」的纠正帧</b>：若 recheck 帧里视觉位置变了
         * （用户在下一 tick 按了方向键 / 拖选），那是<b>新跳变</b>，不继承 —— 否则
         * Enter 后一个标称帧内的拖选会被误限速一个动画。调用方负责只把这种纠正帧
         * 传进来（{@code CaretAnimator.recheckCorrectionThisFrame}）。
         *
         * @param docLinesChangedNow 本 tick 读到的文档行数是否变化
         * @param previousTickChanged 上一 tick 的 {@link #changedThisTick()} 值
         * @param correctionRecheckThisTick 本 tick 该 trail 是否是「视觉位置/戳未变」的
         *        recheck 纠正帧
         */
        static boolean n1Gate(boolean docLinesChangedNow, boolean previousTickChanged,
                              boolean correctionRecheckThisTick) {
            return docLinesChangedNow || (previousTickChanged && correctionRecheckThisTick);
        }
    }
}
