package com.github.yyyolo7a79.neovidecursor.core;

import com.github.yyyolo7a79.neovidecursor.ui.CursorDiag;

/**
 * 拖尾角点 —— 光标矩形的四个角之一，每个角独立挂一组 X/Y 阻尼弹簧。
 *
 * <p><b>这是「拖尾」效果的核心机制。</b>光标移动时，按「运动方向与角点方向的夹角」
 * 给四个角分配不同的滞后系数：位于运动前方的角快速跟上，位于后方的角缓慢跟随。
 * 于是原本规整的矩形被"拉长"成不规则四边形，
 * 视觉上就形成了拖尾 —— 不是叠加残影，而是光标自身被拉伸变形。
 *
 * <p>移植自 VS Code 版 {@code neovide-cursor.js} 的 {@code Corner} 类。
 *
 * <p><b>与真上游 1.0.1 的差异（@verified 2026-11-14）</b>：真上游 {@code useHardSnap}
 * 默认开，对齐度 &gt; 0.5 的前缘角固定 {@code snapAnimationLength = 0.02}（<b>20ms</b>，
 * 不是 0ms），其余角乘固定四档系数 {@code {1.0, 0.72, 0.42, 0.22}[rank]}。
 * 本实现默认没有硬吸附 —— 0.9.83 试过「对齐度 &gt; 0.5 的 0ms」阈值方案，
 * 该方案在 4 角点模型下会同时命中同侧两角、把斜度抹平，已否决
 * （见 {@code docs/design/UPSTREAM-VSCODE-RESEARCH.md} §3.1）。
 *
 * <p><b>「前缘贴合（半边拖尾）」现状（@verified 2026-11-14）</b>：三版旧模型
 * （前缘 0ms 吸附 / 四角同长 + 固定尾巴 / 前缘 0ms + 短后缘）已于 2026-11-01
 * 按用户实机反馈全部回退；2026-11-08 重新接线为设备级开关 {@code leadingSnap}
 * （默认关），行为见 {@link #jump}：「短跳」开启时前缘两角固定 20ms；
 * 「非短跳且 A-like 实验关」开启时对齐度 &gt; 0.5 的前缘角固定 0ms。
 * 开关关闭时两条路径都走原公式，四角时长逐位不变。
 *
 * <p><b>2026-11-06 A-like 实验</b>：设备级开关 {@code crossShapeExperiment} 打开时，
 * <b>仅跨行 / 鼠标拖动 / 键盘大跨度分支</b>（即 {@link #jump} 里的非短跳分支）
 * 改用 VS Code 版 1.0.1 的形状：对齐度 &gt; 0.5 的前缘角固定 <b>20ms 正时长</b>，
 * 其余角取 {@code animationLength × {1.0, 0.72, 0.42, 0.22}[rank]}。
 * 20ms 不是 0ms —— 前缘仍走弹簧过渡，不会瞬移；单行短跳分支不读
 * {@code crossShapeExperiment}、不读对齐度（但仍读 {@code leadingSnap}）。
 */
public class TrailCorner {

    // 【曾有一个 MIN_ANIMATION_FRAMES = 6.0 的低帧率补偿，已移除】
    //
    // 它强制每个角的动画时长至少为 6×dt。本意是防止短动画被
    // DampedSpring.update() 开头的 `animationLength <= dt` 短路吃掉，
    // 但副作用是：短距离移动时四角的时长被抬到同一值（0.015~0.05s 全变成
    // 约 0.06s），梯度消失，光标只是整体平移、不再被拉伸。
    //
    // 原版在 60fps 下最短的角本就一帧到位，这是设计行为而非缺陷。
    // 上游 README 踩坑 #20 记录了同一个错误。

    /** 角点相对光标矩形的归一化位置，例如 (-0.5, -0.5) 表示左上角 */
    private final double relativeX;
    private final double relativeY;

    /** 角点方向的单位向量，用于计算方向对齐度 */
    private final double relativeNormX;
    private final double relativeNormY;

    /** 当前实际坐标 */
    private double currentX;
    private double currentY;

    /** 上一次的目标坐标（初始设为极远，保证首帧一定触发位移重算） */
    private double previousDestX = -1e5;
    private double previousDestY = -1e5;

    /** X / Y 两个方向各挂一个独立弹簧 */
    private final DampedSpring springX;
    private final DampedSpring springY;

    private final NeovideConfig config;

    /**
     * 本次移动的语义字符量（由 {@code SpringTrail.applyCharsMoved} 写入）。
     *
     * <p><b>当前主路径（@verified 2026-11-14）</b>：{@code SpringTrail.semanticCharsMoved()}
     * 只给两个值 —— 同一屏幕视觉行 → {@code 0}，视觉行变化 → {@code Integer.MAX_VALUE}
     * （A1，2026-11-06）。它<b>不是</b>实时 {@code getOffset()} 差值。
     *
     * <p>负数表示「调用方尚未提供」，此时 {@link #jump} 退回像素归一化兜底判定。
     *
     * <p><b>为什么历史上用字符偏移而不是像素</b>：偏移量是编辑器的原生坐标，
     * 直接给出「移动了几个字符」，与字体、字号、全角半角、连字全部无关 ——
     * 中/英/日/韩/阿拉伯/emoji 一视同仁。早期的像素反推方案在中文上反复失准，
     * 详见 {@link #jump} 的说明。A1 之后主路径改用视觉行语义；
     * 实时 {@code getOffset()} 字符差在本类已无调用点。
     */
    private int charsMoved = -1;

    /**
     * 上一帧的短跳判定（L-8）。
     *
     * <p>分母为零时用它兜底，而不是让 {@code NaN} 替我们「猜」成跨行。
     * 初值 {@code false} 与「今天 NaN 的比较结果」完全一致 —— 也就是首帧行为不变。
     */
    private boolean lastShortJump;

    /**
     * 跨行形状实验（设备级开关）：为 true 时，跨行/大跨度分支走独立四档形状公式，
     * 不再读 {@code trailSize}；默认 false 时旧三档公式逐字不变。
     *
     * <p>它不是 {@link NeovideConfig} 字段：该配置属于预设域且 D0 要求零 diff，
     * 设备开关由 {@code CaretAnimator} / {@code AnimationPreview} 显式下发。
     */
    private boolean crossShapeExperiment = false;

    /**
     * 【D2c 2026-11-09】本角最近一次 A-like 分支实际用到的「前缘对齐度」。
     *
     * <p>由 {@link #crossShapeExperimentLength} 在计算时顺手记下 —— 只为日志复用，
     * <b>不新增任何对齐度计算</b>。非 A-like 路径不会读它。
     */
    private double lastCrossShapeLeadingAlignment = Double.NaN;

    /**
     * 【D2c 2026-11-09】[xshape] 的分组序号：SpringTrail 每次 jump 固定调用四角各一次，
     * 故 {@code seq / 4} 就是同一帧同一拖尾的四行共用的 jumpId。
     */
    private static final java.util.concurrent.atomic.AtomicLong XSHAPE_JUMP_SEQ =
            new java.util.concurrent.atomic.AtomicLong();

    /**
     * 跨行形状实验的四档时间系数（A-like，对应 VS Code 版 1.0.1 的 rank 系数）。
     *
     * <p>rank 0 = 后缘最慢，rank 3 = 前缘最快。系数只乘 {@code animationLength}，
     * 不读 {@code trailSize} / 单行参数。2026-11-06 由 {@code {1.0, 0.9, 0.5, 0.3}}
     * 改为 A 版的 {@code {1.0, 0.72, 0.42, 0.22}}：后缘与前缘拉开 4.5 倍梯度，
     * 但不像旧值那样让 rank 2/3 过于接近（那样前缘两角一快一慢，
     * 用户实机看到「右下角先到位、那一点拉伸很长」）。
     */
    private static final double[] A_LIKE_TRAIL_FACTORS = {1.0, 0.72, 0.42, 0.22};

    /**
     * A-like 前缘角的固定时长（秒）：<b>正 20ms，不是 0ms</b>。
     *
     * <p>只在 {@code crossShapeExperiment == true} 的跨行/大跨度分支生效。
     * 取自用户认可的 VS Code 版 1.0.1：{@code leadingSnapThreshold=0.5}、
     * {@code snapAnimationLength=0.02}（实际 {@code animationLength=0.1}）。
     */
    private static final double A_LIKE_LEADING_ANIMATION_LENGTH = 0.02;

    /** 判定「该角位于运动前方」的对齐度阈值；严格大于才吸附。 */
    private static final double A_LIKE_LEADING_ALIGNMENT_THRESHOLD = 0.5;

    /**
     * 【2026-11-17 X2 对齐】弹簧位移的最大拉伸系数 = <b>100</b>，逐字取自真上游
     * {@code neovide-cursor.js:58} 的 {@code maxTrailDistanceFactor = 100}
     * （行号是当前版本刻度，哈希见 docs/upstream/SOURCE.md）。
     *
     * <p><b>为什么不改 {@link NeovideConfig#maxTrailDistanceFactor}</b>：该字段现值 60，
     * 但 core/NeovideConfig.java 受 D0 零 diff 约束不能动。本常量成为唯一消费口径后，
     * <b>config.maxTrailDistanceFactor 已无行为消费者</b>（tools/TrailParityTest.java:91
     * 只打印它），受 D0 约束保留字段本身；删除需单独任务解除 D0 或迁移字段。
     *
     * <p>影响面：所有弹簧路径（生产 tick 与设置页预览共用本类）的钳制上限从
     * {@code max(w,h)×60} 变为 {@code max(w,h)×100}（2×20 光标：1200px → 2000px）。
     * 普通 Enter / 拖选的位移远小于该上限，行为逐位不变（守门探针 VTrailClamp 证明）。
     * paint 时刻外推用的 {@link #lastMaxDistance} 在 {@link #update} 里随本常量一并更新。
     */
    public static final double UPSTREAM_MAX_TRAIL_DISTANCE_FACTOR = 100.0;

    /**
     * A-like 实验路径的 velocity 复位阈值（秒），逐字取自 VS Code 1.0.1 的
     * {@code animationResetThreshold = 0.075}。
     *
     * <p>VS 的 {@code jump()} 结尾是「只有动画时长大于该阈值才清空旧动能」：
     * {@code if (len > animationResetThreshold) { ax.reset(); ay.reset(); }}。
     * 于是 100ms 的后缘角会清掉上一次运动的惯性，而 72/42/22ms 的前缘角
     * <b>保留</b> velocity、让连续跳转更连贯 —— 这是形状观感的一部分。
     *
     * <p><b>只用于实验路径</b>（{@code crossShapeExperiment == true} 且非短跳）。
     * 实验关与单行短跳仍是本文件自 0.9.88 起的无条件 {@code reset()}：
     * 那是修复「同行删除先停顿一下」的关键（见 {@code jump()} 结尾注释），
     * 本轮不许动。
     */
    private static final double A_LIKE_VELOCITY_RESET_THRESHOLD = 0.075;

    /** 零尺寸告警只报一次：每次 jump 固定四角各调用一次；连打时可能频繁触发，逐次记会把日志刷爆。 */
    private static final java.util.concurrent.atomic.AtomicBoolean ZERO_SIZE_WARNED =
            new java.util.concurrent.atomic.AtomicBoolean();

    /** 日志子系统故障只降级一次。 */
    private static volatile boolean logBroken;

    /** 打一条 warn；日志子系统不可用时降级到 stderr（只报一次）。 */
    private static void safeWarn(String msg) {
        try {
            com.intellij.openapi.diagnostic.Logger.getInstance(TrailCorner.class)
                    .warn("neovide-cursor: " + msg);
        } catch (Throwable t) {
            if (!logBroken) {
                logBroken = true;
                System.err.println("[neovide-cursor] 日志不可用（只报一次）: " + t);
            }
        }
    }

    public TrailCorner(double relativeX, double relativeY, NeovideConfig config) {
        this.relativeX = relativeX;
        this.relativeY = relativeY;
        this.config = config;

        // 归一化方向向量：长度为 1，只保留方向信息
        double len = Math.hypot(relativeX, relativeY);
        this.relativeNormX = len != 0 ? relativeX / len : 0;
        this.relativeNormY = len != 0 ? relativeY / len : 0;

        this.springX = new DampedSpring(config.animationLength);
        this.springY = new DampedSpring(config.animationLength);
    }

    /**
     * 设置本次移动跨越的字符个数（由 {@code CaretAnimator} 在 jump 前写入）。
     *
     * <p>传负数表示未知，判定会退回兼容分支。
     */
    public void setCharsMoved(int charsMoved) {
        this.charsMoved = charsMoved;
    }

    /**
     * 【2026-11-08】前缘贴合（半边拖尾）开关。
     *
     * <p>两条路径读它，语义不同：
     * <ul>
     *   <li><b>短跳</b>（单行输入 / 删除）：rank 最高的两个角（前缘）固定
     *       {@link #A_LIKE_LEADING_ANIMATION_LENGTH}（20ms，正时长、走弹簧），
     *       其余角仍按 {@code shortAnimationLength × trailFactors}；</li>
     *   <li><b>非短跳且 {@code crossShapeExperiment=false}</b>（跨行 / 大跨度）：
     *       对齐度 &gt; 0.5 的前缘角固定 <b>0ms</b>（独立于 {@code trailSize}），
     *       让 {@code DampedSpring.update()} 首句 {@code animationLength <= dt} 直接归零。</li>
     * </ul>
     *
     * <p>A-like 实验分支<b>不读</b>它；{@code leadingSnap=false} 时两条路径都走原公式，
     * 四角时长逐位不变。
     *
     * <p><b>2026-11-08 变更</b>：短跳的 20ms 锁定原先由 C2 的「两次输入间隔 &lt; 80ms」
     * 时间门控决定（{@code burstSnap}），现改为直接由本开关控制 —— 去掉时间门控，
     * 单字 / 慢速输入只要勾选就同样锁定前缘。
     */
    private boolean leadingSnap;

    /** 下发前缘贴合开关（由 {@code SpringTrail} / {@code AnimationPreview} 每次推进前调用）。 */
    public void setLeadingSnap(boolean leadingSnap) {
        this.leadingSnap = leadingSnap;
    }

    /**
     * 设备级「跨行形状实验」开关。默认 false；只影响跨行/大跨度分支。
     *
     * <p>由 {@code SpringTrail} / {@code AnimationPreview} 在每次推进前下发，
     * 不经过 {@code NeovideConfig}（那是预设域，且 D0 零 diff）。
     */
    public void setCrossShapeExperiment(boolean enabled) {
        this.crossShapeExperiment = enabled;
    }

    /** 供守门探针确认开关已下发到本角点。 */
    public boolean crossShapeExperimentForProbe() {
        return crossShapeExperiment;
    }

    /**
     * 探针专用：读本角点<b>最近一次 {@link #jump} 实际分配到的动画时长</b>。
     *
     * <p>{@code animationLength} 是 {@code jump} 里的局部变量，落到 {@code springX/springY}
     * 之后就再也读不出来（{@code DampedSpring} 那份是私有的）。没有这个访问器，
     * 守门探针就无法区分「走了短跳分支」和「走了跨行分支」——
     * 而那正是 L-8（兜底分支分母为零导致静默退化）唯一的可观测后果。
     */
    public double animationLengthForProbe() {
        return springX.getAnimationLengthForProbe();
    }

    // ==================== 目标位置计算 ====================

    private double destX(double centerX, double width) {
        return centerX + relativeX * width;
    }

    private double destY(double centerY, double height) {
        return centerY + relativeY * height;
    }

    /**
     * 计算「角点运动方向」与「角点相对方向」的对齐度。
     *
     * @return 范围 -1 ~ 1：接近 1 表示该角正位于运动前方，接近 -1 表示位于后方
     */
    public double calculateDirectionAlignment(double width, double height,
                                              double centerX, double centerY) {
        double dx = destX(centerX, width) - currentX;
        double dy = destY(centerY, height) - currentY;
        double len = Math.hypot(dx, dy);
        if (len == 0) {
            return 0;
        }
        return (dx / len) * relativeNormX + (dy / len) * relativeNormY;
    }

    // ==================== 弹簧参数分配 ====================

    /**
     * 光标跳动时调用：根据位移大小与运动方向，为该角点选择合适的弹簧时长。
     *
     * <p><b>当前的三条策略（@verified 2026-11-14）</b>：
     * <ol>
     *   <li><b>短跳</b>（判据见下方的「短跳判定」）：默认
     *       {@code shortAnimationLength × trailFactors[rank]}；{@code leadingSnap}
     *       开启且本角为 rank 最高的两个角（前缘）时，固定
     *       {@link #A_LIKE_LEADING_ANIMATION_LENGTH}（20ms 正时长）。</li>
     *   <li><b>非短跳且 {@code crossShapeExperiment == true}</b>（A-like）：
     *       对齐度（{@link #crossShapeLeadingAlignment}，方向基准 = 新目标 − 上一目标）
     *       &gt; 0.5 的前缘角固定 20ms，其余角
     *       {@code animationLength × {1.0, 0.72, 0.42, 0.22}[rank]}。</li>
     *   <li><b>非短跳且实验关</b>：{@code leading = animationLength × (1 - trailSize)}，
     *       {@code trailing = animationLength}；
     *       rank ≥ 2 → leading，rank = 1 → (leading + trailing) / 2，
     *       rank = 0 → trailing；{@code leadingSnap} 开启且对齐度
     *       （{@link #calculateDirectionAlignment}，方向基准 = 新目标 − 当前位置）
     *       &gt; 0.5 时前缘角为 0ms。</li>
     * </ol>
     *
     * <p><b>历史来源（不是真上游 1.0.1 的公式）</b>：上面第 3 条的跨行三档
     * 是本项目保留的另一套策略（版本 B 的三档公式）。真上游 1.0.1 的
     * {@code Corner.jump()}（该文件 {@code :225-267}，当前版本刻度）只有一套公式：
     * 短跳与跨行只切换 {@code baseTime}（{@code 0.11} / {@code 0.1}），之后都乘
     * 同一组固定系数 {@code {1.0, .72, .42, .22}[rank]}；{@code useHardSnap}
     * 默认开，对齐度 &gt; 0.5 时取 {@code snapAnimationLength = 0.02}。
     * 真上游没有「跨行三档」，也没有 {@code trailSize} 概念。
     * 逐条对照见 {@code docs/upstream/BEHAVIOR.md} §2 与
     * {@code docs/upstream/DEVIATIONS.md}（D-01 / D-03 / D-09）。
     *
     * <p>{@code trailFactors} 也不是本插件凭空自创：真上游有固定的 rank 四档系数
     * {@code {1.0, .72, .42, .22}}，本项目把它改成由
     * {@code slopeTicks / stretchRatioK / typingSmoothness} 派生
     * （{@code NeovideCursorSettings.deriveTrailFactors}）。
     *
     * <p>短跳分支的 {@code leadingSnap} 历史：「前缘贴合（半边拖尾）」曾在 2026-10-31
     * 通过 {@code SpringTrail.assignRanks()} 在 jump 之后改写时长，2026-11-01 全部回退；
     * 2026-11-08 改为在 jump 内部直接读开关（现状）。
     *
     * <p>0.9.83 试过的「对齐度 &gt; 0.5」0ms 阈值方案已否决：纯轴向移动时同侧两角的
     * 对齐度完全相等，阈值会同时命中两个角、把时长差抹平，反而让斜度变小。
     * 完整数据见 {@code docs/design/UPSTREAM-VSCODE-RESEARCH.md} §3.1。
     * 注意这与 2026-11-06 的 A-like 实验不矛盾：实验用的是 <b>20ms 正时长</b>，
     * 前缘两角被拉成同速是<b>预期形状</b>（前缘成对咬住），且只作用于跨行/大跨度分支。
     *
     * <p>真上游<b>没有</b>「至少跨 N 帧」的低帧率补偿，本项目也没有 —— 保持不加。
     *
     * @param rank 按对齐度<b>升序</b>的名次：0 = 最靠后（最长动画、最慢），
     *             3 = 最靠前（最短动画、最跟手）。与原版一致
     */
    public void jump(double width, double height, double centerX, double centerY, int rank) {
        double destX = destX(centerX, width);
        double destY = destY(centerY, height);

        // 归一化位移（以「光标自身尺寸」为单位）—— 保留供排版调试参考
        double deltaXpx = destX - previousDestX;
        double deltaYpx = destY - previousDestY;

        // 【D2c 2026-11-09】诊断分组序号。diagLogging 关闭时只付一次 enabled() 判断。
        long xshapeJumpId = -1L;
        if (CursorDiag.enabled()) {
            xshapeJumpId = XSHAPE_JUMP_SEQ.getAndIncrement() / 4L;
        }

        double animationLength;

        // 【2026-11-07 VS 1.0.1 语义对齐】是否清空弹簧旧动能。
        //
        // 默认 true = 本插件自 0.9.88 起的无条件复位，实验关与单行短跳逐位不变。
        // 只有实验路径（crossShapeExperiment && 非短跳）会把它改成
        // `animationLength > A_LIKE_VELOCITY_RESET_THRESHOLD`（VS 1.0.1 的语义）。
        boolean resetVelocity = true;

        // ==================== 短跳判定 ====================
        //
        // 【语义】「同一行内、移动不超过 N 个字符」→ 走短动画（有拉伸、连续）。
        //        否则走跨行分支（前缘瞬时吸附的大幅拖尾）。
        //
        // 【为什么最终用「字符偏移差」，而不是像素或字体度量】
        //
        // 这是 IntelliJ 平台的标准做法：编辑器本来就用字符偏移（offset）
        // 定位，判断「移动了几个字符」应该直接比较偏移量，而不是反推像素。
        // 前三种尝试都失败过，记录于此避免重犯：
        //
        //   1. 用光标宽归一化（原版 JS 的 |jumpX| ≤ 2.001）
        //      原版光标 8px、本插件 2px，同样移动 1 个字符 jumpX 差 4 倍，
        //      本插件永远超不过阈值 → shortAnimationLength 永不生效。
        //
        //   2. 写死像素阈值（16px）
        //      与字号强耦合。字号 20px 时中文全角约 20px，
        //      删一个中文就超出 → 误判成跳转 → 前缘时长 0 → 硬切。
        //      这是「英文不卡、删中文卡」的第一版成因。
        //
        //   3. 像素 ÷ FontMetrics.charWidth('m')
        //      'm' 是西文推进量，中文是它的 2 倍，再乘经验倍数
        //      只是把魔数换个位置，且取样位置错（取行首字符而非光标处字符）。
        //
        //   4. 像素 ÷「第0列到第1列实测宽度」
        //      取的是<b>行首</b>字符宽度。行首是窄英文、光标在中文区时，
        //      比值仍会翻倍 → 中文依旧误判。这是「中文卡、英文丝滑」的第二版成因。
        //
        // 【现方案】charsMoved 由 CaretAnimator 用
        //   |editor.getCaretModel().getOffset() - 上一帧 offset|
        // 直接给出，是<b>精确的字符个数</b>：
        //   · 中/英/日/韩/阿拉伯/emoji（代理对按 2 计）全部正确
        //   · 与字体、字号、全角半角、连字完全无关
        //   · 整数，无测量误差；getOffset() 也比两次 visualPositionToXY 便宜
        //
        // 【缺陷 2 —— 历史问题；「同一方向持续推进」的修法未落地】
        //
        // 问题：这个差值是「自上一帧以来的<b>累计</b>量」。而帧率是会变的：
        //   · 常驻刷新：每 8ms 一帧 → 每次击键都被单独看到，charsMoved = 1
        //   · 空闲降频：每 120~600ms 一帧 → 一帧内可能累积 3~5 次击键
        // 后者会算出 charsMoved = 4 之类，越过 typingMaxChars(3) → 切跨行分支
        // → 前缘时长为 0 被短路 → 拉伸暴涨约 4.5 倍。
        // 这正是「开了常驻刷新可用、不开就卡得更厉害」的机制：
        // 同一个操作，常驻时 charsMoved=1，降频时可能是 4。
        //
        // 【当前实际（@verified 2026-11-14）】生产主路径已不传实时字符差：
        // {@code SpringTrail.semanticCharsMoved()} 只给两个值 —— 同一屏幕视觉行 → 0，
        // 视觉行变化 → {@code Integer.MAX_VALUE}（A1，2026-11-06）。
        // 本方法再用「纵向像素差 <= height × 0.5」与「charsMoved <= typingMaxChars」
        // 组合出最终判定。TrailCorner 里已没有实时 getOffset 调用；调用方
        // 未提供 charsMoved（< 0）时走的是像素归一化兜底，不是字符差。
        // 注释里曾写的「按同一方向持续推进」替代判据<b>并未实现</b>，
        // 不要把它当成已完成的设计。
        boolean isShortJump;
        boolean decided = true;
        if (charsMoved >= 0) {
            boolean sameLine = Math.abs(deltaYpx) <= height * 0.5;
            isShortJump = sameLine && charsMoved <= config.typingMaxChars;
        } else if (!(width > 0) || !(height > 0)) {
            // 【L-8，2026-10-30】分母为零/非有限时不做除法。
            //
            // 原写法 `deltaXpx / width`：width=0 时 0/0 得 NaN、x/0 得 ±Infinity，
            // 而下面两个 `<=` 比较对它们都为 false → isShortJump 静默变成 false
            // → 退化成跨行分支（时长与短跳差一个量级），零日志。
            //
            // 用 `!(w > 0)` 而不是 `w == 0`：顺手把 NaN 尺寸也挡住（NaN 同样让
            // 两个比较都 false，后果一样）。
            //
            // 为什么「保持上一帧判定」比「让 NaN 猜」正确：这个兜底分支只在调用方
            // 还没给出 charsMoved 时走（预览的早期帧），用户眼前正在发生的事
            // 大概率与上一帧同类；而 NaN 的结果永远是「跨行」。
            isShortJump = lastShortJump;
            decided = false;
            if (!ZERO_SIZE_WARNED.getAndSet(true)) {
                safeWarn("jump 收到零尺寸（width=" + width + ", height=" + height
                        + "），退回上一帧判定；后续不再重复记录");
            }
        } else {
            // 兜底：调用方尚未提供字符偏移时，退回按归一化长度判定
            double jumpX = deltaXpx / width;
            double jumpY = deltaYpx / height;
            isShortJump = Math.abs(jumpX) <= config.shortMoveThreshold && Math.abs(jumpY) <= 0.001;
        }
        if (decided) {
            // 只有真的做出了判定才更新 —— 兜底那一帧的「保持上一帧」不能覆盖记忆，
            // 否则连续两帧零尺寸之后就没有「上一帧」可保持了。
            lastShortJump = isShortJump;
        }

        if (isShortJump) {
            // ---- 【关键修正】短跳也必须保留 rank 梯度 ----
            //
            // 【本项目早期实现】短跳四角曾用同一时长（min(animationLength,
            // shortAnimationLength)），四角等速 → 形状变化只由起点差异决定 →
            // 拉伸几乎看不见。用户实测反馈：「单行输入光标快到拉伸没有表现，
            // 看着像卡了一下」—— 当时 40ms（约 5 帧）且四角完全同速。
            //
            // 【不是真上游行为（@verified 2026-11-14）】VS Code 1.0.1 的短跳同样乘
            // factors[rank]（baseTime = shortAnimationLength，系数 {1.0, .72, .42, .22}；
            // hardSnap 命中时取 20ms）。本项目的差异是：系数改由
            // slopeTicks / stretchRatioK / typingSmoothness 派生的 trailFactors，
            // 并可选 leadingSnap。
            //
            // 于是仍然乘 trailFactors，让后缘慢、前缘快；例：shortAnimationLength=0.11
            // （当前默认）、slope=100 档（{1.00, 0.72, 0.42, 0.22}）时四角为
            // 110 / 79.2 / 46.2 / 24.2ms。
            double factor = (rank < config.trailFactors.length ? config.trailFactors[rank] : 1.0f);
            if (leadingSnap && rank >= config.trailFactors.length - 2) {
                // 【2026-11-08】前缘贴合（原 C2）：前缘两角取 20ms（与跨行 A-like
                // 同一常量），其余角保持原梯度。开关关闭时走下面的原式，逐位不变。
                // 这里<b>没有</b>时间门控：单字 / 慢速输入只要开关勾选就锁定前缘。
                animationLength = A_LIKE_LEADING_ANIMATION_LENGTH;
            } else {
                animationLength = config.shortAnimationLength * clamp(factor, 0, 1);
            }

            // ============ 0.9.83：硬吸附（「左半边」观感）============
            //
            // 【要解决的问题】用户观察 vs 上游：
            //   「单行输入拉伸的像是左半边，删除相反，而且斜度很长」
            //
            // 上游 neocursor-fix 有个 useHardSnap 机制：对齐度 > 0.5 的角点
            // 时长设成 0（snapAnimationLength = 0）。配合 DampedSpring.update() 开头的
            //   if (animationLength <= dt) { position = 0; return false; }
            // 该角点**每帧瞬移到位**。于是整条形变体全堆在光标的另一侧 ——
            // 这就是「左半边」：前缘咬死真光标，只有后缘拖出去。
            //
            // 【为什么我们之前没有】全仓 grep useHardSnap = 0 命中。
            // 我们的前缘时长是 0.11 × trailFactors[2] = 46ms，46 > 8ms，
            // 永远进不了那个短路，所以前缘也跟着拖 → 从两侧一起收的胖矩形。
            //
            // 【阈值 0.5 的依据】实测各方向的对齐度（tools/bench/ZzAlign）：
            //   打字 →    TL=-0.707 TR=+0.707 BR=+0.707 BL=-0.707   >0.5: 2 个
            //   删除 ←    TL=+0.707 TR=-0.707 BR=-0.707 BL=+0.707   >0.5: 2 个
            //   斜跳 ↘    TL=-0.910 TR=-0.414 BR=+0.910 BL=+0.414   >0.5: 1 个
            // 纯轴向移动恰好有「同侧上下两角」超过 0.5 → 整条边吸附 → 左/右半边。
            // 斜跳只有 1 个角吸附，与上游行为一致。
            //
            // 【为什么用 alignment 而不是 rank】
            // rank 只表示「排序位置」，不表示「是否正处运动前方」。
            // rank=3 只说明它是最靠前的角，但在斜跳里最靠前的角可能只有 0.41 对齐度，
            // 那时不该吸附。alignment > 0.5 才是「确实在朝运动方向前进」的判据。
            // ============ 【0.9.83 结论：hardSnap 不做】============
            //
            // 本想移植上游 neocursor-fix 的 useHardSnap 来产生「左半边」观感
            // （前缘瞬移到位、形变体全堆一侧）。实测后**放弃**，原因：
            //
            // 【实测数据】tools/bench/ZzSnapScan，打字右移一字符：
            //   阈值      吸附角数   拉伸px   斜度px
            //   关闭        0         8.26     4.06
            //   0.3~0.707   2        11.58     2.11   ← 斜度反而变小
            //   >0.707     0         8.26     4.06   ← 完全不触发
            //
            // 【两个致命问题】
            //
            // 1. 对齐度是**离散的**（纯轴向移动恒为 ±0.707），没有可调区间。
            //    阈值只能一刀切：≤0.707 → 2 个角吸附；>0.707 → 一个都不吸附。
            //    想「只吸附 1 个角」在纯轴向移动下**不可能实现**。
            //
            // 2. 「2 个角同时吸附」会把斜度**压小**（4.06 → 2.11）。
            //    因为吸附消除了同侧两角原本的时长差 ——
            //    而「斜」正是由那个差产生的。所以效果与目标相反。
            //
            // 【为什么上游能出半边效果】neocursor-fix 的 rank 体系与 align 判据是
            // 同一套（用移动向量算 alignment，只判前缘一个点）；我们的 4 档 rank
            // 已经把四角差分配好了，再加一层吸附就是两套机制打架。
            //
            // 【2026-10-31 曾实现，2026-11-01 已回退】当时没有走「改 rank 体系」
            // 那条路，而是直接用已经稳定的 rank 排序：rank 最高的两个角就是前缘，
            // 由 SpringTrail 在 jump 之后改写时长。三版模型（前缘 0ms 吸附 /
            // 四角同长 + 绘制层固定尾巴 / 前缘 0ms + 短后缘）实机验收全部不可行，
            // 2026-11-01 用户决定回退，只留设置页开关（不影响任何行为）。
            // 决策依据见 docs/archive/reports/LEADING-SNAP-ISSUES-2026-11-01.md 与
            // docs/archive/decisions/LEADING-SNAP-DECISION-2026-11-01.md。
            //
            // 保留此段注释，避免下次又从头试一遍（阈值方案仍然不可行）。
        } else if (crossShapeExperiment) {
            // ---- 2026-11-06 A-like：跨行/鼠标拖动/键盘大跨度分支 ----
            //
            // 只影响这一条「非短跳」路径；上面的单行短跳分支已经 return 掉，
            // 所以 slopeTicks / stretchRatioK / typingSmoothness / shortAnimationLength
            // 的派生结果不会因为本开关改变。
            //
            // 形状取自用户认可的 VS Code 版 1.0.1：
            //   对齐度 > 0.5 的前缘角 → 固定 20ms（正时长，走弹簧，不瞬移）
            //   其余角              → animationLength × {1.0, 0.72, 0.42, 0.22}[rank]
            //
            // 为什么对齐度用生产方法 calculateDirectionAlignment：
            // 它正是 SpringTrail.assignRanks() 给本角定 rank 时用的同一份对齐度。
            // 用它判断「是不是前缘」保证吸附角与最高 rank 角一致，
            // 不会出现「rank 说它最靠前、吸附判据说它不是」的两套判据打架。
            animationLength = crossShapeExperimentLength(width, height, centerX, centerY, rank);

            // 【D2c 2026-11-09】四角各一行，按 jumpId 聚组。
            // leadAlign 复用上面刚算出的值；dirAlign 在 TrailCorner 里拿不到
            // （它由 SpringTrail.assignRanks 计算，本轮不许改 SpringTrail），输出 "-"。
            if (xshapeJumpId >= 0) {
                CursorDiag.crossShapeTrace(xshapeJumpId, relativeX, relativeY, rank,
                        lastCrossShapeLeadingAlignment, Double.NaN,
                        lastCrossShapeLeadingAlignment > A_LIKE_LEADING_ALIGNMENT_THRESHOLD,
                        animationLength, deltaXpx, deltaYpx);
            }

            // 【VS 1.0.1 的复位语义】len > animationResetThreshold(0.075) 才清旧动能。
            // 20/42/72ms 角保留 velocity，100ms 角复位 —— 与 VS 的 jump() 结尾一致。
            resetVelocity = animationLength > A_LIKE_VELOCITY_RESET_THRESHOLD;
        } else {
            // ---- 原版三档分配（跨行 / 大跨度）----
            //
            // 实测确认这一档效果「比认可的那版更好，因为是不规则矩形」，
            // 故严格保持原版逻辑不动。
            double leading = config.animationLength * clamp(1f - config.trailSize, 0f, 1f);

            // 【跨行前缘的固定下限：2026-11-03 已撤回（Step C）】
            //
            // 0.9.90 曾在这里加 `leading = max(leading, shortAnimationLength × 0.5)`，
            // 想修「同一行连打时 charsMoved 偶尔累计到 4、越过 typingMaxChars(3)
            // 误切跨行分支 → 前缘 0ms 每帧瞬移 → 拖尾忽有忽无」。
            //
            // 为什么撤回：这一支同时服务【真跨行】与【同行误判】两种移动，而三个内置
            // 预设 trailSize 都是 1.0 —— 原公式的 leading 精确为 0，那不是 bug，
            // 是缎带形状的来源（前缘第一帧咬住新位置、后缘慢慢拖出）。
            // 下限把它抬到 55ms，真跨行的前缘也一起变慢：
            // 基础/纯平滑占后缘 55%、缎带占 20%，用户实机确认「跨行密度像没有了」。
            // 证据与决策：docs/BUG-LOG.md §BUG-016、docs/archive/handoffs/HANDOFF-2026-11-03-BUG-016.md。
            //
            // 同行连打被误判成跨行的问题【仍然存在】。2026-11-04 Step B 曾按方案 A
            // 拆出「同行 burst」分支，实机后用户反馈：连打偶发无拖尾的症状从未感受到，
            // 而选词 / End / 鼠标拖选等同行大跳的观感变化可见 —— 收益不可感知、副作用可见，
            // 因此当天撤回。详见 docs/archive/reports/STEP-B-REVERT-REPORT-2026-11-04.md。
            // 判据保持不动；这一支走同一个公式，前缘同样是 0 —— 已知行为。
            // 面板的「跨行动画时长」提示必须与本行同源：leading = animationLength × (1 - trailSize)。
            double trailing = config.animationLength;
            if (leadingSnap
                    && calculateDirectionAlignment(width, height, centerX, centerY)
                            > A_LIKE_LEADING_ALIGNMENT_THRESHOLD) {
                // 【2026-11-08 前缘贴合】对齐度 > 0.5 的前缘角固定 0ms，
                // 独立于 trailSize；DampedSpring 首句会把它当「已到位」直接归零。
                // 只在这一条 else 分支（非短跳、非 A-like）生效。
                animationLength = 0.0;
            } else if (rank >= 2) {
                animationLength = leading;
            } else if (rank == 1) {
                animationLength = (leading + trailing) / 2.0;
            } else {
                animationLength = trailing;
            }
        }

        // 【不做低帧率时长补偿】
        // 原版没有「至少跨 N 帧」的逻辑。曾加过（MIN_ANIMATION_FRAMES），
        // 结果短距离移动时四角时长被抬到同一值、梯度消失、光标只平移不拉伸。
        // 上游 README 踩坑 #20 也记录了同一个错误。忠实还原 = 不加。

        springX.setAnimationLength(animationLength);
        springY.setAnimationLength(animationLength);

        // ==================== 速度归零（关键修复） ====================
        //
        // 【问题】同一行内「删除一个字符」会先停顿一下才跟上，而「输入」很顺。
        //
        // 根因是 velocity 残留方向相反：
        //   - 输入：光标右移，残留速度也是向右 → 帮了忙，顺滑
        //   - 删除：光标左移，残留速度仍向右 → 第一帧逆着走、几乎不动，
        //           随后才被拉回来 → 用户感知为「停顿一下」
        //
        // 用闭式解模拟（animationLength=0.08、残留 vel=+500、目标位移 -8）：
        //   帧1: pos -8.000 → -4.826（实际只走了 3.2px，且方向被拽回）
        //   帧2: -2.876   帧3: -1.687  —— 前两帧明显发滞
        //
        // 而原来的守卫是 `animationLength > animationResetThreshold(90ms)` 才 reset。
        // 短跳四角时长为 80/72/40/24ms，【没有一个超过 90ms】→ 四角全都不 reset
        // → velocity 一路带着上一次移动的残余。
        //
        // 【修复】只要弹簧当前还有残余速度/位移，就归零 ——
        // 不再用「动画时长」这个与速度无关的量来当判据。
        //
        // 【@verified 2026-11-14】恒复位是本项目刻意保留的产品/缺陷修正选择，
        // <b>不是真上游的无条件行为</b>：VS Code 1.0.1 的 Corner.jump() 结尾是
        //   if (len > animationResetThreshold(0.075)) { ax.reset(); ay.reset(); }
        // 即只有时长 > 75ms 的角才清旧动能（20ms 吸附角与 72/42/22ms 系数角保留 velocity）。
        // 本插件早期照抄过阈值守卫（当时是 90ms），但短跳四角 80/72/40/24ms
        // 没有一个超过它 → velocity 残留 → 「同行删除先停顿」。
        // 0.9.88 因此改为恒复位；这与真上游的行为不同，不要写成「原版也是无条件」。
        // 【2026-11-07 补充：实验路径按 VS 1.0.1 条件复位】
        //
        // 上面这段「无条件归零」是 0.9.88 修「同行删除先停顿」的结论，继续保持；
        // 但 VS 1.0.1 的 jump() 是按 `len > 0.075` 条件复位。
        // 既然本开关的目的就是复刻 VS 1.0.1 的 A-like，实验路径必须同语义，
        // 否则连续跳转的形状对不上。
        // 实验关 / 单行短跳的 resetVelocity 恒为 true，与修复前逐位一致。
        if (resetVelocity) {
            springX.reset();
            springY.reset();
        }
    }

    /**
     * 跨行形状实验的独立四角时长（A-like）。
     *
     * <p>两条规则：
     * <ol>
     *   <li>对齐度 &gt; 0.5 → 固定 20ms 正时长（前缘吸附；<b>不是</b> 0ms）；</li>
     *   <li>其余角 → {@code animationLength × {1.0, 0.72, 0.42, 0.22}[rank]}。</li>
     * </ol>
     *
     * <p>这里刻意不读 {@code trailSize}，也不读单行参数；因此同一路径改变拖尾密度
     * 时四角时长不变，而关闭开关时仍走旧三档公式。
     *
     * <p><b>对齐度的含义</b>：返回「归一化后的运动方向」与「角点相对方向」的点积，
     * 取值 -1~1。<b>2026-11-07 起实验路径的方向基准换成
     * {@link #crossShapeLeadingAlignment}（新目标 − 上一目标）</b>，
     * 与 VS Code 1.0.1 的 {@code jump()} 一致；不再使用
     * {@link #calculateDirectionAlignment}（新目标 − 当前位置）。
     * 后者仍是 rank 排序与单行路径的判据，语义不动。
     *
     * <p>纯水平右移时右侧两角同为 +0.707 &gt; 0.5 → 两只前缘角都拿 20ms（前缘成对）；
     * 斜跳时通常只有一只角超过阈值 —— 与上游一致。
     */
    private double crossShapeExperimentLength(double width, double height,
                                              double centerX, double centerY, int rank) {
        double leadingAlignment = crossShapeLeadingAlignment(width, height, centerX, centerY);
        lastCrossShapeLeadingAlignment = leadingAlignment;
        if (leadingAlignment > A_LIKE_LEADING_ALIGNMENT_THRESHOLD) {
            return A_LIKE_LEADING_ANIMATION_LENGTH;
        }
        int i = Math.max(0, Math.min(rank, A_LIKE_TRAIL_FACTORS.length - 1));
        return config.animationLength * A_LIKE_TRAIL_FACTORS[i];
    }

    /**
     * 实验路径专用的「前缘对齐度」：方向基准是<b>新目标 − 上一目标</b>，
     * 且先按 {@code width/height} 归一再取单位向量 —— 逐行对应 VS Code 1.0.1：
     *
     * <pre>
     *   const t  = this.getDest(c, dim);
     *   const jv = { x: (t.x - this.pd.x) / dim.width,
     *                y: (t.y - this.pd.y) / dim.height };
     *   const leadingAlignment = normalize(jv).x * normalize(this.rp).x +
     *                            normalize(jv).y * normalize(this.rp).y;
     * </pre>
     *
     * <p><b>为什么不能复用 {@link #calculateDirectionAlignment}</b>：那个方法内部是
     * {@code dest - current}（当前位置），而鼠标拖动 / 连续跳转时当前位置天然滞后
     * 于上一目标，方向会被「残余位移」带偏；且它直接用像素差归一，不先除以
     * 光标宽高，宽高差别大时斜向移动的方向与 VS 不同。这两点都会让吸附角集合
     * 与 VS 对不上，形状自然对不上。{@code calculateDirectionAlignment} 仍服务
     * {@code SpringTrail.assignRanks()} 的 rank 排序（VS 的 rank 也用当前位置基准，
     * 见其 {@code updateLoop}），所以<b>不能改它</b>。
     *
     * <p>{@code previousDestX/Y} 与 VS 的 {@code pd} 同义、更新时机也相同：
     * 二者都只在「目标变化」的 {@code update()} 里写入，而 {@code jump()} 发生在其之前，
     * 因此 jump 读到的正是「上一帧锁定的目标」。
     *
     * @return -1~1 的对齐度；零尺寸或零位移时返回 0（不吸附），不产生 NaN
     */
    private double crossShapeLeadingAlignment(double width, double height,
                                              double centerX, double centerY) {
        // 零/NaN 尺寸不除法：与 jump() 里 L-8 的守卫同一原则，
        // 退回旧判据也不影响「零尺寸时本就不该产生新吸附」。
        if (!(width > 0) || !(height > 0)) {
            return calculateDirectionAlignment(width, height, centerX, centerY);
        }
        double destX = destX(centerX, width);
        double destY = destY(centerY, height);
        double jumpX = (destX - previousDestX) / width;
        double jumpY = (destY - previousDestY) / height;
        double len = Math.hypot(jumpX, jumpY);
        // `!(len > 0)` 同时挡住 0 与 NaN：此时没有方向可言，判为不吸附。
        if (!(len > 0)) {
            return 0;
        }
        return (jumpX / len) * relativeNormX + (jumpY / len) * relativeNormY;
    }

    // ==================== 物理推进 ====================

    /**
     * 推进该角点的物理状态。
     *
     * @param immediate true = 立即到位（用于滚动等需要"贴死"的场景）
     * @return true 表示仍在运动，需要继续重绘
     */
    public boolean update(double width, double height, double centerX, double centerY,
                          double dt, boolean immediate) {
        double destX = destX(centerX, width);
        double destY = destY(centerY, height);

        // 目标变化时，用「目标 - 当前实际」重算弹簧的偏移基准
        if (destX != previousDestX || destY != previousDestY) {
            springX.setPosition(destX - currentX);
            springY.setPosition(destY - currentY);
            previousDestX = destX;
            previousDestY = destY;
        }

        if (immediate) {
            currentX = destX;
            currentY = destY;
            springX.reset();
            springY.reset();
            return false;
        }

        springX.update(dt);
        springY.update(dt);

        // 限制最大偏移，防止跨屏跳转等极端情况产生夸张拉伸。
        // 【2026-11-17 X2】系数对齐真上游 100（原 config.maxTrailDistanceFactor=60）；
        // 该 config 字段因此失去行为消费者，受 D0 约束保留，见常量 javadoc。
        double maxDistance = Math.max(width, height) * UPSTREAM_MAX_TRAIL_DISTANCE_FACTOR;
        // 【2026-11-16】记下本次用的上限，paint 时刻外推要套同一个钳制（见 extrapolatedX）。
        lastMaxDistance = maxDistance;
        clampSpring(springX, maxDistance);
        clampSpring(springY, maxDistance);

        currentX = destX - springX.getPosition();
        currentY = destY - springY.getPosition();

        return Math.abs(springX.getPosition()) > 0.5 || Math.abs(springY.getPosition()) > 0.5;
    }

    // ==================== 【2026-11-16】只读外推（paint 时刻取状态）====================

    /**
     * 最近一次 {@link #update} 用的弹簧位移上限（像素）。外推要套同一个钳制，
     * 否则「paint 画出的」会比「下一个 tick 算出的」多走一段。初值 = 不钳制。
     */
    private double lastMaxDistance = Double.MAX_VALUE;

    /**
     * 最近一次 {@link #jump} 是否判成短跳（打字 / 删除）。
     *
     * <p>就是 {@code jump()} 里 {@code decided=true} 时写入的 {@code lastShortJump}，
     * 不另写判据。零尺寸兜底那一帧保持上一帧值（见该字段说明）。
     */
    public boolean lastJumpWasShort() {
        return lastShortJump;
    }

    /**
     * 「再过 dt 秒」时本角点的 x。<b>纯读取，不改弹簧、不改 currentX。</b>
     *
     * <p>公式 = 目标 x − 钳制后的 {@link DampedSpring#extrapolatedPosition}，
     * 与 {@link #update} 里「推进弹簧 → 钳制 → 目标 − 位移」同一条路径；
     * {@code dt = 0} 时在弹簧未被钳制的常规情况下等于 {@link #getCurrentX}。
     */
    public double extrapolatedX(double dt) {
        return previousDestX - clampPosition(springX.extrapolatedPosition(dt));
    }

    /** @see #extrapolatedX */
    public double extrapolatedY(double dt) {
        return previousDestY - clampPosition(springY.extrapolatedPosition(dt));
    }

    /** 本角点当前锁定的目标 x（= 最近一次 {@link #update} 用的目标；首次 update 之前无意义）。 */
    public double getTargetX() {
        return previousDestX;
    }

    /** @see #getTargetX */
    public double getTargetY() {
        return previousDestY;
    }

    private double clampPosition(double p) {
        double max = lastMaxDistance;
        return p > max ? max : (p < -max ? -max : p);
    }

    /** 立即把角点摆到目标位置（初始化用） */
    public void snapTo(double width, double height, double centerX, double centerY) {
        double destX = destX(centerX, width);
        double destY = destY(centerY, height);
        currentX = destX;
        currentY = destY;
        previousDestX = destX;
        previousDestY = destY;
        springX.reset();
        springY.reset();
    }

    /**
     * 直接把角点摆到【任意绝对坐标】（多光标：新光标从相邻光标起飞时用）。
     *
     * <p>与 {@link #snapTo} 的区别：那个算的是「目标点 + 相对偏移」，
     * 这个接收的是已经算好的绝对坐标 —— 因为起飞时要复制的是
     * <b>别的光标的当前形状</b>，不是自己的目标点。
     *
     * <p>弹簧位移与速度一并归零：起飞是「从那个形状开始动」，
     * 不是「带着别人的速度继续冲」。
     *
     * @param x 绝对 x（contentComponent 坐标系）
     * @param y 绝对 y
     */
    public void placeAt(double x, double y) {
        currentX = x;
        currentY = y;
        // previousDest 用于下一帧算「移动方向」，起飞时没有上一帧，置成当前值
        previousDestX = x;
        previousDestY = y;
        springX.reset();
        springY.reset();
    }

    private static void clampSpring(DampedSpring spring, double max) {
        double p = spring.getPosition();
        if (p > max) {
            spring.setPosition(max);
        } else if (p < -max) {
            spring.setPosition(-max);
        }
    }

    private static double clamp(double v, double min, double max) {
        return v < min ? min : (v > max ? max : v);
    }

    // ==================== 访问器 ====================

    public double getCurrentX() {
        return currentX;
    }

    public double getCurrentY() {
        return currentY;
    }

    /**
     * 当前角点相对目标的偏移量（像素）——即拖尾的"展开程度"。
     *
     * <p>完全静止时四角归位，偏移为 0；只要光标在动，偏移至少是一个字符宽或一行高。
     * 绘制辉光时据此淡入淡出：辉光是"运动中的光标"才有的效果，
     * 静止的光标不该顶着一圈光。
     */
    public double getOffsetMagnitude() {
        return Math.hypot(springX.getPosition(), springY.getPosition());
    }
}
