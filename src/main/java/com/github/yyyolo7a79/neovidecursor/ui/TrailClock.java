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
 *       不会在一拍里走完一大段（用户看到的「跳变」）。</li>
 *   <li><b>N2 paint 外推上限也是一个标称帧</b>：R3 的 {@code maxDt} 再与 {@code nominalDt}
 *       取小。这保证物理时间单调：paint 显示「时钟 + min(paintStart−时钟, 标称帧)」，
 *       下一个 tick 推进到「时钟 + min(tick−时钟, 标称帧)」；因 {@code tick ≥ paintStart}，
 *       后者 ≥ 前者，<b>不会画出去又缩回</b>。</li>
 * </ul>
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

    /** 最近一次跳变是跨行且本规则生效（静止 / 短跳 / 恢复分支 / 动画结束后为 false）。 */
    private boolean active;

    /** 跳变后尚未出现第一次完整覆盖的 paint（时钟暂停中）。 */
    private boolean awaitingFirstPaint;

    /** 物理时钟当前时刻（nanoTime）：当前弹簧状态在这一刻有效。暂停期间无意义。 */
    private long clockNanos;

    /**
     * 当前跨行动画的标称帧长（秒）= 1 / targetFps（生产整数除法，240 Hz 下
     * {@code 4_166_666 ns}）。由 {@link #onJump} 进入时钟时写入，是 N1 / N2 的单步上限。
     * 只在 {@link #active} 期间有意义；{@link #deactivate()} 清零。
     */
    private double nominalDt;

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
        nominalDt = 0.0;
    }

    /**
     * 本 tick 发生了跳变（{@code assignRanks → jump} 已执行）时调用。
     *
     * @param clocked 是否进入首帧时钟：跨行跳变且<b>不是</b>恢复检测帧
     * @param providedDt 调用方原本要喂给弹簧的 dt（秒）
     * @param nominalDt 标称帧长（秒）= 1 / targetFps
     * @return 跳变 tick 实际使用的物理步长（秒）
     */
    double onJump(boolean clocked, double providedDt, long tickNanos, double nominalDt) {
        if (!clocked) {
            deactivate();
            return providedDt;
        }
        active = true;
        awaitingFirstPaint = true;
        jumpTickNanos = tickNanos;
        clockNanos = tickNanos;
        // N1 / N2 的单步上限只属于本次动画：跳变时刷新，停用时清零。
        this.nominalDt = nominalDt;
        // R1：跳变帧最多推进一个标称帧，不预支「目标变化之前」的时间。
        return Math.min(providedDt, nominalDt);
    }

    /**
     * 非跳变 tick 的步长。
     *
     * <p><b>N1（2026-11-21）</b>：正常推进的这一支返回
     * {@code min(tickNanos − clockNanos, min(maxDt, nominalDt))}；墙钟照常对齐到
     * {@code tickNanos}，<b>超出一个标称帧的部分直接丢弃、不记账</b>。
     * 暂停（R2）与兜底两支保持原语义 —— 兜底是「不可见编辑器不能冻结」的逃生门，
     * 必须按调用方给的 {@code providedDt} 推进（它已先经 {@code min(rawDt, MAX_DT)}
     * 与 recovery 选择），不能被标称帧截断。
     *
     * @param providedDt 调用方原本要喂给弹簧的 dt（秒，已含 MAX_DT 钳制 / recovery 分支）
     * @param maxDt 调用方单步上限（秒）= MAX_DT；实际上限再与标称帧长取小（N1）
     * @param recovery 本帧是否走了恢复检测分支；是则沿用 {@code providedDt}（保持既有语义）
     */
    double tickDt(double providedDt, long tickNanos, double maxDt, boolean recovery) {
        if (!active) {
            return providedDt;
        }
        if (recovery) {
            // 长停顿 / 休眠恢复：既有语义（8ms 展开或一次性归位）优先，时钟对齐到现在。
            awaitingFirstPaint = false;
            clockNanos = tickNanos;
            return providedDt;
        }
        if (awaitingFirstPaint) {
            if (tickNanos - jumpTickNanos >= FALLBACK_NANOS) {
                // R2 兜底：不可见编辑器不能冻结。从这一 tick 起恢复，本 tick 沿用调用方的 dt。
                awaitingFirstPaint = false;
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
     * 暂停期间为 0；其余为 {@code paintStart − clock}，夹在 [0, min(maxDt, nominalDt)]。
     *
     * <p><b>N2（2026-11-21）</b>：上限从 MAX_DT 收紧到标称帧。paint 与下一个 tick 用同一上限，
     * 而 {@code tick ≥ paintStart}，所以下一次 tick 之后的显示状态不会比这次 paint 更旧。
     */
    double paintDelta(long paintStartNanos, double maxDt) {
        if (!active || awaitingFirstPaint) {
            return 0.0;
        }
        double d = (paintStartNanos - clockNanos) / NANOS_PER_SECOND;
        if (!(d > 0.0)) {
            return 0.0;
        }
        return Math.min(d, stepCap(maxDt));
    }

    /**
     * N1 / N2 的实际单步上限：调用方上限与标称帧长取小。
     * 标称帧非法（≤ 0，正常不会发生）时退回调用方上限，避免把动画冻住。
     */
    private double stepCap(double maxDt) {
        final double n = nominalDt;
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
}
