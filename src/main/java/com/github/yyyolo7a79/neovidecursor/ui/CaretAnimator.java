package com.github.yyyolo7a79.neovidecursor.ui;

import com.github.yyyolo7a79.neovidecursor.core.AfterimageTrail;
import com.github.yyyolo7a79.neovidecursor.core.GlowIntensity;
import com.github.yyyolo7a79.neovidecursor.core.NeovideConfig;
import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.FrameTelemetry;
import com.github.yyyolo7a79.neovidecursor.ui.telemetry.TelemetryDetailBuffers;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Caret;
import com.intellij.openapi.editor.CaretModel;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.editor.Inlay;
import com.intellij.openapi.editor.InlayModel;
import com.intellij.openapi.editor.SelectionModel;
import com.intellij.openapi.editor.colors.EditorFontType;
import com.intellij.openapi.editor.EditorKind;
import com.intellij.openapi.editor.VisualPosition;
import com.intellij.openapi.editor.event.CaretEvent;
import com.intellij.openapi.editor.event.CaretListener;
import com.intellij.openapi.util.Disposer;
import com.intellij.openapi.util.ThrowableComputable;
import org.jetbrains.annotations.NotNull;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.FontMetrics;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 单个编辑器的拖尾动画控制器。
 *
 * <p>职责有三：
 * <ol>
 *   <li>跟踪光标位置，维护动画目标点</li>
 *   <li>驱动物理模拟</li>
 *   <li>把角点坐标写入绘制面板并触发重绘</li>
 * </ol>
 *
 * <p><b>坐标系</b>：全程使用 contentComponent 坐标系。
 * {@code editor.visualPositionToXY()} 返回的正是该坐标系下的点，
 * 而绘制面板也挂在 contentComponent 上，因此<b>完全不需要坐标转换</b>。
 *
 * <p><b>为什么不依赖 caretPositionChanged</b>：实测发现删除文本等场景下，
 * 光标事件可能在 {@code visualPositionToXY()} 数据更新之前就触发 ——
 * 此时读到的仍是旧位置，而之后不会再有新事件，拖尾就会永久卡在旧位置。
 * 因此改为<b>每个 tick 都重新读取光标位置</b>，事件仅用于"唤醒"。
 *
 * <h3>性能设计（五项，缺一不可）</h3>
 *
 * <p><b>1. 高精度调度</b>：不用 {@code javax.swing.Timer}。
 * 项目内对计时器精度的历史记录<b>互相矛盾</b>，本轮未复核，也不构成跨环境保证：
 * <ul>
 *   <li>{@code docs/archive/reports/VERSION-0.9.126.md} 记录 Timer(8ms) 被钉在
 *       15.61ms（约 64fps），并把它归因到 {@code Object.wait}；</li>
 *   <li>但 {@code docs/archive/design/MEASURED-FACTS.md} §1 记录 sleep(1ms) 平均
 *       超时 1.71ms、sleep(8ms) 平均超时 0.47ms，{@code docs/COMPATIBILITY.md}
 *       也记录 sleep 约 1.56ms 精度；{@code docs/archive/ARCHIVE-AUDIT-C.md}
 *       更把「Thread.sleep 精度 15.6ms」判为错误归因（那是 Timer 的量）；
 *       {@code VSleep2} 探针说明里也写「两者都没有 15.6ms 台阶」。</li>
 * </ul>
 * 当前设计选择仍是「后台线程 sleep 调度 + {@code invokeLater} 切回 EDT 绘制」；
 * 真实的调度 / 绘制频率待 UI 调查（见
 * {@code docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md}）。
 *
 * <p><b>2. 局部重绘</b>：只重绘拖尾占据的包围盒（并合并上一帧区域以擦除残影），
 * 而不是重绘覆盖整个编辑器的面板。
 *
 * <p><b>3. 快速路径</b>：用轻量的 {@code getVisualPosition()} 先判断光标是否移动，
 * 避免每帧都做昂贵的 {@code visualPositionToXY()} 换算。
 *
 * <p><b>4. 零分配热路径</b>：复用 Rectangle 等对象，避免每帧产生垃圾触发 GC。
 *
 * <p><b>5. 积压保护</b>：若上一帧尚未渲染完成，本次调度直接跳过，
 * 避免 EDT 队列堆积导致动画越跑越滞后。
 */
public class CaretAnimator implements Disposable, CaretListener {

    /**
     * 运动时的调度间隔（毫秒）。
     *
     * <h2>为什么从 8 改成 5（第三轮审查 + 用户实测）</h2>
     *
     * <p>用户反馈：「横向拉伸变小了」「平滑没了，卡卡的」。查出两个独立原因：
     * <ol>
     *   <li>横向打字只用到 rank {0,2}（VRank 实测），real前缘时长 = short × f[2]；</li>
     *   <li>「平滑」的物理本质是<b>这次移动被拆成几帧</b>：
     *       {@code 帧数 = 前缘时长 ÷ 帧间隔}。前缘时长定了（要保拉伸与跟手），
     *       那么<b>只能降帧间隔</b>。</li>
     * </ol>
     *
     * <p>实测（k=8 / short=0.14 / smooth=0，横向前缘 49 ms）：
     * <pre>
     *   9.5ms(105fps) → 前缘 5.2 帧，单帧位移 1.74px  「略跳」
     *   8.0ms(125fps) → 前缘 6.1 帧，单帧位移 1.47px  「略跳」
     *   5.0ms(200fps) → 前缘 9.8 帧，单帧位移 0.92px  「可接受」  ← 本值
     *   4.0ms(250fps) → 前缘 12.3 帧，单帧位移 0.73px 「顺」
     * </pre>
     *
     * <p><b>关键性质：降帧间隔不影响稳态滞后</b>（滞后由前缘时长决定，不由帧率决定）。
     * 审查员实测 8→4ms：前缘帧数 12→25（翻倍），滞后 10.20→10.69px（+4.9%）。
     * 所以这是<b>纯收益</b>，代价只是 EDT 投递频率翻倍。
     *
     * <p><b>【2026-10-23 实测纠正：改回 8ms，5ms 是错的】</b>
     *
     * <p>上一版把它改成 5ms，理由是"帧数翻倍更平滑"。但那是<b>纸上推演</b>，漏了两件当时的事实：
     * <ol>
     *   <li>{@link RenderScheduler} 用的是 {@code Thread.sleep(ms)}。当时决策依据的
     *       「sleep 只有 15.6ms 粒度」与项目内其它实测记录<b>互相矛盾</b>
     *       （见类注释第 1 点；{@code MEASURED-FACTS.md} 与 {@code VSleep2} 的记录
     *       都不支持 15.6ms 台阶）。本轮未复核该前提，也不把它当作跨环境常量。</li>
     *   <li>设成 5ms 反而有害：调度线程每 5ms 醒一次却干不了活（还没到真实节拍），
     *       空转次数翻倍，还会让 {@code smoothedIntervalMs} 的自适应测量变得更不准。</li>
     * </ol>
     *
     * <p>用户当时实测反馈"帧率下降了"是这次回退的直接原因（当时名义 200fps、
     * 观测约 64fps，但多了无效唤醒）；该观测属历史记录，本轮未复测。
     *
     * <p>结论：<b>回到 8ms</b>。真正的平滑要靠"前缘时长 ÷ 实际帧间隔"这个比值，
     * 而不是把目标帧间隔设成一个 sleep 精度达不到的数字。
     *
     * <p><b>历史</b>：曾试过 12ms(83fps) 以减少 EDT 投递，用户反馈「不够跟手」而回退。
     * 那次是往<b>上</b>调，与 5ms 那次同为"改目标帧间隔"的思路，两次都没解决根本问题。
     */
    static final int ACTIVE_DELAY_MS = 8;

    /**
     * 高刷新率模式下的目标帧间隔（纳秒）。
     *
     * <p><b>为什么从「只能是整毫秒」改成纳秒</b>：
     * 原来 {@link #ACTIVE_DELAY_MS} 是 int 毫秒，调度线程按
     * {@code Thread.sleep(ms)} 睡 —— 这决定了**帧率上限被钉在整毫秒档位**：
     * 8ms=125fps、6ms=166fps、5ms=200fps、4ms=250fps。
     * 想在 165Hz 屏幕上跑满 6.06ms 是不可能的（只能取 6 或 5）。
     *
     * <p><b>实测数据</b>（tools/bench/BenchGranularity.java，本机 Windows）：
     * <pre>
     *   裸 sleep(4)      连续调用 221~223 fps   ← 说明 240fps 档位是可达的
     *   sleep4+nanoTime  223 fps
     *   deadline 循环     220 fps
     *   sleep(4)+忙等1ms  180 fps               ← 忙等反而更差
     * </pre>
     * 所以不需要 timeBeginPeriod，也不需要忙等；只要把「整毫秒 sleep」
     * 换成「睡到毫秒下界 + 剩余时间按 Δ 补齐」，就能突破整毫秒档位。
     *
     * <p><b>注意</b>：真正的上限仍受 EDT 与 AWT 合成链路约束 ——
     * 本常量只表达「我们打算多久投递一次」，不保证屏幕真的按这个频率刷新。
     */
    static final long ACTIVE_DELAY_NS = ACTIVE_DELAY_MS * 1_000_000L;

    /** 静止时的轮询间隔（低频看门狗） */
    private static final int IDLE_DELAY_MS = 120;

    /** 失焦且静止时的轮询间隔：编辑器没有焦点时光标不会动，无需高响应度 */
    private static final int IDLE_UNFOCUSED_DELAY_MS = 600;

    /** 自适应调度的间隔上限（毫秒） */
    private static final int MAX_ADAPTIVE_DELAY_MS = 40;

    /**
     * 单帧最大物理步长（秒）：本帧真实间隔与它取小。
     *
     * <p><b>@verified 2026-11-10 改为真上游值 {@code 1/30 ≈ 33.3ms}</b>
     * （{@code docs/design/UPSTREAM-TRUTH-VS-1.0.1.md} §二.2.3：
     * 真上游 {@code neovide-cursor.js:401} 就是
     * {@code Math.min((now - lastT) / 1000, 1 / 30)}）。
     * 历史：v0.9.127 用 50ms（{@code 1/20}）；0.9.140 降到 16.67ms（{@code 1/60}）；
     * 0.9.147 撤回固定步长后回到 50ms；0.9.154 用户授权恢复 16.67ms。
     * 本轮（0.9.160）在用户默认配置下用四个数值约束逐一核对，
     * {@code 1/30} 是唯一同时满足全部四条的值
     * （{@code UPSTREAM-TRUTH-VS-1.0.1.md} §五；
     * {@code docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md} §2.2）：
     * <pre>
     *   约束                                    1/20=50ms   1/30=33.3ms   1/60=16.67ms
     *   正常帧 15.6ms 不被钳（物理与墙钟同步）        ✅          ✅            ✅（勉强）
     *   掉一帧 31.2ms 不被钳（不黏）                 ✅          ✅            ❌ 钳掉 14.5ms/帧
     *   跨行 rank1=50ms 不被单帧吞（缎带活、形状稳）   ❌ 恰好相等   ✅            ✅
     *   开 leadingSnap 的 20ms 能真瞬移              ✅          ✅            ❌
     * </pre>
     * {@code 1/20} 与跨行 rank1 时长（{@code (0+animationLength)/2=0.05}）数值相撞，
     * {@code 0.05<=0.05} 为真 → 中间档被一帧归零；{@code 1/60} 把常见的 31.2ms
     * 掉帧钳到 16.67ms → 物理持续落后墙钟 → 手感黏。{@code 1/30} 两条都不中。
     *
     * <p>语义：{@code min(rawDt, MAX_DT)}。33.3ms 仍高于 144fps 的 6.94ms 与
     * 125fps 的 8ms，正常帧不被截断；比 16.67ms 档宽，掉一帧（31.2ms）也不被截断。
     *
     * <p>固定步长版与撤回的证据见
     * {@code docs/sessions/2026-11-08-fixed-dt/REPORT.md} 与
     * {@code docs/sessions/2026-11-08-revert-fixed-step/REPORT.md}；
     * 本轮验证过程见 {@code docs/sessions/2026-11-10-shape-golden/REPORT-0.9.160.md}。
     */
    private static final double MAX_DT = 1.0 / 30;

    /**
     * 本帧物理步长（秒）：真实间隔与 {@link #MAX_DT} 取小。
     *
     * <p>抽成包内静态方法，让守门探针 {@code VCadence} 调用<b>生产实现</b>，
     * 而不是复刻一遍 {@code Math.min(rawDt, MAX_DT)}
     * （CLAUDE.md 陷阱 3 / 纪律四-G：探针复刻算法 = 假通过的经典来源）。
     * {@link #tick()} 与探针走同一行代码。
     *
     * <p><b>注意</b>：{@code tick()} 在 {@code rawDt > RECOVERY_GAP_SECONDS} 时会
     * <b>覆盖</b>本函数的返回值：短停顿把本帧 {@code dt} 直接选为
     * {@code ACTIVE_DELAY_MS / 1000}（8ms），长停顿选为 {@code rawDt} 并触发弹簧
     * 短路一次性归位。两者都是一次赋值，<b>不在该分支内循环分步</b>。
     * 那是恢复检测分支，不属于常规动画帧，语义未变 ——
     * 见 {@link #RECOVERY_GAP_SECONDS}。
     *
     * @param rawDtSeconds 本帧真实间隔（秒）
     * @return 实际喂给弹簧的步长（秒），不超过 {@link #MAX_DT}
     */
    static double physicsStepSeconds(double rawDtSeconds) {
        return Math.min(rawDtSeconds, MAX_DT);
    }

    /** 探针用：单帧上限（秒）。转发同一个常量，不复刻。 */
    static double maxDtSeconds() {
        return MAX_DT;
    }

    /**
     * 「恢复检测」阈值（秒）：本帧真实间隔超过它，就认为刚从长时间停顿中恢复。
     *
     * <p>触发场景：切到别的窗口再切回、系统休眠唤醒、EDT 被长时间阻塞。
     * 这些情况下 AWT 会延迟派发 {@code invokeLater} 任务，{@code tick()} 整段不执行，
     * 于是下一帧的 rawDt 等于离开的整个时长：≤100ms 的停顿仍按常规帧
     * （{@code min(rawDt, MAX_DT)}，上限 33.3ms）推进一部分；>100ms 的停顿走
     * {@link #tick()} 的 recovery 分支（≤0.5s 时本帧 dt 取 8ms 单次推进；
     * >0.5s 时 dt 取 rawDt，一次性归位）。
     *
     * <p>阈值取 100ms 的依据：正常帧约 8ms，偶发卡顿 20~50ms，都远小于它；
     * 而真正的"离开"通常是几百毫秒到几分钟。是否误触发应以实机日志里的
     * rawDt 分布为准（本轮未测，不写成「绝不会误触发」的绝对保证）。
     */
    private static final double RECOVERY_GAP_SECONDS = 0.1;

    /**
     * 短停顿走「单帧 8ms 推进」的最大停顿时长（秒）。超过它就一次性归位。
     *
     * <p>见 {@link #tick()} 里 recovery 分支的说明：
     * <ul>
     *   <li>≤ 本值：本帧 dt 取 8ms（一次赋值，不在分支内循环）；后续帧按
     *       正常活跃档帧间隔推进（默认 targetFps=125 为 8ms，144 为 6.94ms，240 为 4.17ms），
     *       直到动画自然收拢 —— 观感与常驻刷新一致，
     *       这是「不开常驻刷新也别卡」要解决的区间</li>
     *   <li>&gt; 本值：dt 取 rawDt，弹簧首句直接短路归位，不补放拖尾
     *       —— 离开几秒后回来，用户期待「光标已在新位置」，
     *          而不是补放一段几秒的动画</li>
     * </ul>
     *
     * <p>取 0.5s 属历史调参值；常量名沿用旧实现，<b>当前实现没有 62 步循环</b>。
     */
    private static final double RECOVERY_STEP_CAP_SECONDS = 0.5;

    // 辉光强度区间（像素：0.5 → 0，2.5 → 1）的常量与曲线说明已搬进
    // {@code com.github.yyyolo7a79.neovidecursor.core.GlowIntensity}。
    //
    // 【2026-10-29 为什么要搬】原来这里是两个私有常量 GLOW_FADE_START/END，
    // 加上 6 行 clamp；而设置页预览窗（AnimationPreview）另有一套
    // {@code min(1, maxOffset/8)} 的独立曲线 —— 同一语义两份实现，正是纪律四-G
    // 的形态（陷阱 6：预览与生产必须同源）。现在唯一实现在 GlowIntensity，
    // 生产与预览都调它，任何曲线改动只有一个落点。

    /**
     * IME 组合中间态最多连续跳过的帧数（F1-c 的冻结上界）。
     *
     * <p><b>为什么必须有上界</b>：F1-c 判定「几何不一致」为中间态并跳过重算，
     * 且**不更新** {@code lastVisualColumn} —— 于是若该条件在正常场景下也持续成立，
     * 拦截会变成**无限期冻结**：坐标永远不更新，光标停在错误位置。
     *
     * <p><b>这不是假想</b>：批次2 的 F1-b（判据为「offset 不变但 column 变」）
     * 就被验证方用反射 harness 实测出这个问题 —— 连续 200 帧全被拦，
     * centerX 停在 101.0 而正确值 133.0（偏差 30px ≈ 1.5 个字符）。
     *
     * <p>取 15 帧（8ms × 15 ≈ 120ms）：足够覆盖一次 IME 组合的中间态，
     * 又短到肉眼无法察觉"冻结了 120ms"。超过即强制放行一次，避免永久卡死。
     *
     * <p><b>F1-c 起这个上界更重要了</b>：新判据是几何比较，理论上比「offset+column」
     * 更贴近目标，但任何几何 API 都可能在某些重排瞬间短暂不一致。上界保证
     * 最坏情况只是「120ms 后强制重算一次」，不会永久错位。
     */
    private static final int IME_MAX_SKIP_FRAMES = 15;


    // 【U-L-2】原来这里有一份 CORNER_RELATIVE（四角相对位置）—— 零读者。
    // 权威表在 SpringTrail.CORNER_RELATIVE（本类构造 SpringTrail 时用的就是那一份）。
    // 角点顺序是「错了就镜像」的不变量，同一语义存在两份时，改错的那一份不会报错，
    // 只会让某条路径画出来的形状悄悄镜像。删掉死的那份，只留一个来源。

    private final Editor editor;
    private final JComponent content;
    private final CaretTrailPanel panel;

    /**
     * 【BUG-007】诊断追踪 id。
     *
     * <p>用 {@code identityHashCode} 而不是静态自增：多编辑器时各 animator 的日志
     * 在同一份文件里交错，必须有个能区分它们的键。与既有 {@code CursorDiag.SAMPLE_STATE}
     * 用同一个口径（那边也是按 identityHashCode 隔离）。
     */
    private final int traceId = System.identityHashCode(this);

    /** 多光标不辉光（全局设置，来自 State，不随预设变化） */
    private boolean multiCursorNoGlow;

    /** 跨行形状实验（设备级，来自 State，不随预设变化） */
    private boolean crossShapeExperiment;

    /**
     * 前缘贴合（设备级，来自 State，不随预设变化）。
     *
     * <p>短跳分支（前缘两角固定 20ms）与「非短跳且非 A-like」分支（对齐度 &gt; 0.5 的前缘角
     * 固定 0ms）读它；A-like 实验分支<b>不读</b>（见 {@code TrailCorner.jump}）。
     */
    private boolean leadingSnap;


    /** 光标宽度像素（1–5）；来自 State，不随预设变化 */
    private int cursorWidthPx = 2;

    /** 光标高度占行高比例（1.0 = 顶格）；来自 State，不随预设变化 */
    private float cursorHeightRatio = 1.0f;

    /** RGB 渐变开关（来自 State） */
    private boolean rgbGradient;

    /** 是否走彩虹色相循环（0.9.86）。与 {@link #rgbGradient}（双拼）互斥。 */
    private boolean cursorRgbWash;
    private final NeovideConfig config;
    /**
     * 每个光标一份拖尾状态。
     *
     * <p><b>key 有两种，必须用 HashMap 而不是 IdentityHashMap</b>（U-L-11①：这里原来
     * 挂着两块<b>互相矛盾</b>的 javadoc —— 一块说必须 IdentityHashMap、一块说必须 HashMap，
     * 现实是 HashMap。读第一块的人会把它「改回去」，并把 U-M-8 那个 bug 重新引入）：
     * <ul>
     *   <li><b>主路径（261 平台）→ {@code Caret} 对象</b>。{@code Caret} 没有重写
     *       {@code equals/hashCode}，因此 HashMap 下天然是<b>引用判等</b>，
     *       与 IdentityHashMap 行为一致。2026-11-02 起多光标/块选区的每个槽位都走这条，
     *       不再用行号 —— 两个 caret 同行时行号 key 会塌成一个（现象 A/B/C，见
     *       {@link #blockTrailKey} 的说明）。</li>
     *   <li><b>旧平台兜底 → {@code Integer}</b>：只有当 {@code getBlockSelectionStarts()}
     *       返回的数组比 caret 多（真的「1 caret + N 行」）时才会出现。
     *       <b>这里曾用 IdentityHashMap 出过 bug</b>：旧实现按 offset 当 key，
     *       而 {@code Integer.valueOf()} 只在 -128~127 有缓存，offset 超过就每次装成
     *       新对象 —— IdentityHashMap 按引用判等会认为"新 key"，于是每帧新建
     *       SpringTrail，旧条目永远清不掉（内存泄漏 + 拖尾重复）。
     *       <b>这就是必须 HashMap 的原因，别改回去。</b></li>
     * </ul>
     *
     * <p><b>为什么还需要帧号清理</b>：官方文档明确「两个 caret 落到同一视觉位置时
     * 平台会合并成一个」。合并后旧 {@code Caret} 对象不再出现在
     * {@code getAllCarets()} 里，而按引用判等的 Map 不会自动回收它 ——
     * 旧条目永远不会再被访问到。因此每帧遍历时打 {@code lastSeenFrame}，
     * 回收时删掉「帧号 ≠ 当前帧」的条目（不依赖数量比较，
     * 因为合并是一增一减、数量可能不变）。
     */
    private final Map<Object, SpringTrail> trails = new java.util.HashMap<>();

    /** 每帧复用的活跃列表（避免每帧新建） */
    private final List<SpringTrail> activeTrails = new java.util.ArrayList<>();

    /**
     * 拖尾代数：每进入一次<b>慢路径</b>（快速路径未命中）递增 1，用于帧号标记-清除。
     *
     * <p><b>它不是一个「显示帧号」（U-L-12）</b>：光标静止时快速路径命中，
     * 这个值根本不涨。诊断日志里 {@code [frame] #N} 与 {@code shouldSample(frameSeq)}
     * 的口径都是<b>每 15 次慢路径采样一次</b>，不是每秒 125/144 帧。
     * 按「帧号」去反推采样率会算错一个数量级 —— 所以这里把口径写在声明处。
     */
    private long frameSeq = 0L;

    /**
     * 【D2a 2026-11-09 · 删除时拖尾跟不上取证】[dlag] 专用帧序号。
     *
     * <p><b>为什么不复用 {@link #frameSeq}</b>：那个只在<b>慢路径</b>递增
     * （见它的声明处），快速路径帧根本不动。本取证要回答的是
     * 「按键后第<b>几</b>帧 px 才更新」—— 必须每 tick 都递增，
     * 否则连续快速路径帧会打出一串相同的 f，数不出帧数。
     *
     * <p>只在诊断开启时才有观测意义；关闭时它仍然递增（一次 long 自增，
     * 与 {@code frameSeq} 同量级的成本），保证开启后的第一行 f 也是连续的。
     */
    private long dlagFrame = 0L;

    /**
     * 主光标对应的拖尾（残影模式 / 日志 / 探针需要"一个代表"）。
     *
     * <p>为什么保留单数语义：残影模型 {@link AfterimageTrail} 目前只记一条轨迹，
     * 多光标残影是后续工作。这里先让单光标行为与改造前完全一致。
     */
    private SpringTrail cameraTrail;

    // 【0.9.88 删除两个块选区死字段】
    //
    //     private static final Object BLOCK_SELECTION_KEY = new Object();
    //     private int lastBlockOffset = -1;
    //
    // BLOCK_SELECTION_KEY 是「块选区整块共用一个拖尾」时代的常量 key。
    // 后来块选区改成【每行一条线 + 行号 key】（见 refreshTarget 里与 multiCaret 相关的
    // 循环），key 变成 Integer.valueOf(-1000000 - lineNo)，这个常量再没有读者。
    //
    // lastBlockOffset 只在 updateBlockCharsMoved 里被写一次，注释写着「只为诊断保留」，
    // 但全仓没有任何读者 —— 诊断日志读的是 SpringTrail 的 maxOffset，不是它。
    // （updateBlockCharsMoved 本身也已在 A1 2026-11-06 删除，见下方说明。）
    //
    // 核实方法（全仓 src + tools 逐个符号计数，见提交说明）。

    // 【A1 2026-11-06 删除 updateBlockCharsMoved()】
    //
    // 旧实现恒返回 -1，让多光标走 TrailCorner 的像素兜底（16px 阈值）；
    // 320 条实机日志里 93/100 的多光标 CROSS 是同一视觉行被该阈值误判。
    // A1 统一为「同一屏幕视觉行 → 0，视觉行变化 → MAX」，单/多光标共用
    // SpringTrail.semanticCharsMoved(...)，不再需要这个方法。


    /** 诊断用：数组前若干个元素 → "[a,b,c...]" */
    private static String head(int[] arr) {
        if (arr == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("[");
        int n = Math.min(arr.length, 6);
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(arr[i]);
        }
        if (arr.length > n) {
            sb.append(",...(").append(arr.length).append(')');
        }
        return sb.append(']').toString();
    }

    /** 诊断用：VisualPosition → "line:column" */
    private static String fmtVp(VisualPosition vp) {
        return vp == null ? "null" : (vp.line + ":" + vp.column);
    }

    /** 多光标上限：防止「全选文件」时创建上万条拖尾 */
    private static final int MAX_TRAILS = 64;

    /**
     * 上一帧每个块选区槽位的 trail key（U-M-8）。
     *
     * <p>行号查询<b>瞬时失败</b>时沿用它：否则 key 会从「行号 key」抖成「offset key」，
     * 下一帧 {@code trails.get(key)} 未命中 → 新建 SpringTrail（视觉上「闪一下」），
     * 连续失败时每帧重建、每帧分配。行号恢复后 key 也自然回到行号 key。
     */
    private final Object[] prevBlockKeys = new Object[MAX_TRAILS];

    /** 上一帧块选区的行数；变化时清空 {@link #prevBlockKeys}（槽位↔行 的对应关系已变）。 */
    private int prevBlockCount = -1;

    /**
     * 本帧该建几条拖尾 —— <b>生产路径真正在用的判据</b>。
     *
     * <p><b>平台契约（261 字节码核实，2026-11-02）</b>：
     * {@code SelectionModel.getBlockSelectionStarts()} 的数组长度 = {@code getAllCarets().size()}，
     * 每项是该 caret 的 selectionStart（官方 javadoc 原文：array size is equal to the number of
     * carets existing in the editor currently）。所以在本平台 {@code blockStartCount} 与
     * {@code caretCount} 恒等，条数就是 caret 数。
     *
     * <p>保留 {@code perLineStarts} 分支是为了兼容「1 个 caret + N 行 starts」的旧平台：
     * 只有那里 starts 会比 caret 多，必须按行数画。生产调用点传入的正是
     * {@code blockStartCount > caretCount}（见 {@code refreshTarget} 的 blockCount）。
     * 两者都截断到 {@link #MAX_TRAILS}。
     */
    public static int trailSlotCount(boolean perLineStarts, int blockStartCount, int caretCount) {
        return perLineStarts
                ? Math.min(blockStartCount, MAX_TRAILS)
                : Math.min(caretCount, MAX_TRAILS);
    }

    /**
     * 【旧平台兜底】按行号生成 trail key —— <b>生产在 caret 可用时不再调它</b>。
     *
     * <p>生产路径现在按 caret 对象身份做 key（见 {@code refreshTargetInReadAction} 的
     * 「2026-11-02 根因修复」段落）。只有该平台真的按「行」返回 block selection starts
     * （数组比 caret 多）时才走到这里。
     *
     * <p><b>为什么当时用行号</b>：输入中文后每行 offset 都会变，offset key 会被当成新光标、
     * 每帧重建 SpringTrail（用户报的「多光标不支持中文，最后一行输出、其他不动」）。
     * 行号在行内编辑时不变，所以是那版实现的正确选择。
     *
     * <p><b>为什么它不能当唯一规则</b>（2026-11-02 用户现象 A/B/C 的根因）：
     * 两个 caret 落在同一行时（virtual space 关闭时行尾按 → 会回绕到下一行行首），
     * 行号 key 会塌成一个，两个槽位共用同一条 trail —— 一行光标消失、
     * 另一行卡住且辉光常亮。
     *
     * @param lineNo      该行行号；{@code < 0} 表示文档查询失败
     * @param blockStart  该行的块选区起点 offset（行号取不到时的退路）
     */
    public static Object blockTrailKey(int lineNo, int blockStart) {
        return (lineNo >= 0)
                ? Integer.valueOf(-1000000 - lineNo)
                : Integer.valueOf(blockStart);
    }

    /**
     * 【旧平台兜底】本帧该槽位的块选区 key（U-M-8）：行号可用 → 行号 key；
     * 行号查询失败 → 沿用上一帧该槽位的 key；首见 → offset 兜底。
     *
     * <p>生产在 caret 可用的路径上不调用它；理由与风险见 {@link #blockTrailKey}。
     *
     * <p><b>为什么需要 prevKey</b>：{@link #blockTrailKey} 在 {@code lineNo < 0} 时会退化成
     * offset key，而下一帧行号恢复后 key 又变回行号 key —— 两帧的 key 不同，
     * {@code trails.get()} 未命中就新建 SpringTrail，用户看到拖尾「闪一下」，
     * 连续失败时每帧重建一次。沿用上一帧的 key 把这个抖动消掉。
     *
     * @param lineNo     该行行号；{@code < 0} 表示文档查询失败
     * @param blockStart 该行的块选区起点 offset
     * @param prevKey    上一帧同槽位的 key；{@code null} 表示首见
     */
    static Object resolveBlockKey(int lineNo, int blockStart, Object prevKey) {
        if (lineNo >= 0) {
            return blockTrailKey(lineNo, blockStart);
        }
        return prevKey != null ? prevKey : blockTrailKey(lineNo, blockStart);
    }

    /**
     * 是否为「静态光标」模式 —— 用于控制台类编辑器（{@link EditorKind#CONSOLE}）。
     *
     * <p><b>为什么必须处理它们</b>：原生光标是通过全局配色方案
     * （把 {@code CARET_COLOR} 置为全透明）隐藏的，而这个操作<b>无法按编辑器区分</b> ——
     * {@code Editor} / {@code CaretModel} / {@code Caret} 三个接口均已确认不存在
     * per-editor 的光标隐藏 API。因此 Build / Run / Services / Problems 等工具窗口的
     * 输出区一旦被全局隐藏，若不补画光标，<b>那些位置的光标就会彻底消失</b>。
     *
     * <p>这类编辑器只需要一个静止的光标，不需要拖尾，因此走静态分支：
     * 每帧把四角直接吸附到目标位置（等价于画一个矩形），且不绘制辉光。
     */
    private final boolean staticCaret;

    /**
     * 测量层用的编辑器种类序号（{@code EditorKind.ordinal()}）。
     *
     * <p>-1 = 尚未读取；-2 = 读取失败（避免每帧重试平台读取）。
     * 只在测量开启时由 {@link #telemetryKindOrdinal()} 懒加载；
     * 测量关闭时这个字段永远不被读写 —— C1 要求关闭时热路径零平台读取。
     */
    private int telemetryKind = -1;

    // ===== 残影模型（trailMode = AFTERIMAGE 时使用）=====

    private final AfterimageTrail afterimageTrail;

    /** 残影绘制数据缓冲（每项 [x, y, w, h, alpha]），避免每帧重建列表 */
    private final List<float[]> ghostBuffer = new ArrayList<>(32);

    /** 辉光最大外扩量，用于计算重绘区域需要留出的余量（随光标尺寸动态更新） */
    private int glowPadding;

    // ===== 每帧绘制数据的中转数组（U-M-2：热路径零分配）=====
    //
    // 【原来怎么写的】每帧每个光标 addQuad(new double[]{...}, new double[]{...})。
    // 量化：单光标 @144fps → 288 个 double[4]/秒 ≈ 13.8 KB/s；8 光标 → 110 KB/s。
    // 单独看不足以掉帧（TLAB 分配很便宜），但它直接违反本类开头写下的
    // 「零分配热路径」承诺 —— 而 addQuad 是**立即拷贝**语义（见 CaretTrailPanel.addQuad），
    // 调用方完全可以复用自己的数组，没有任何生命周期问题。
    //
    // 【为什么是实例字段而不是静态】一个 animator 一个编辑器，多编辑器各自在 EDT
    // 上交替跑；静态数组会让 A 的角点出现在 B 的四边形里（串台），
    // 这正是 U-M-23 那类「全局字段被多个实例写」事故的形态。

    /** 当前光标四角的 X / Y 中转（长度固定 4，与四角约定一致） */
    private final double[] quadScratchX = new double[4];
    private final double[] quadScratchY = new double[4];

    /** 每个分组的当前辉光亮度（0~1，复用数组，容量 &gt;= 组数）。 */
    private float[] groupBrightnessScratch = new float[0];

    /**
     * 每个拖尾的辉光亮度状态（B 方案，0.9.126）。
     *
     * <p>用 {@link java.util.IdentityHashMap} 而不是给 {@code SpringTrail} 加字段：
     * trail 对象在帧之间稳定复用（按 caret / 块选区行号缓存），身份键足够。
     * spring 模式下每帧用 {@code retainAll(activeTrails)} 清理；afterimage / 静态模式
     * 不经过 {@code tickSpring}，旧条目随 animator 回收（有界，不是持续泄漏）。
     * 注意 {@code retainAll} 走 {@code List.contains} → {@code SpringTrail.equals}；
     * 今天没有重写 equals，所以等价于身份判定。若将来重写 equals，这里要同步改。
     */
    private final java.util.IdentityHashMap<SpringTrail, GlowState> glowStates =
            new java.util.IdentityHashMap<>();

    /**
     * 【BUG-016-2】本帧强制走一次慢路径的 trail —— 用来纠正「文档刚改过、
     * 平台像素坐标还没更新」的那一帧。
     *
     * <p>问题：{@code refreshTarget} 在同一个慢路径里先 {@code visualPositionToXY(cvp)}
     * 读像素、再 {@code markAt(line, column, stamp)} 记账。若平台在文档修改后的
     * 第一帧仍返回**旧像素**，缓存就会记住「新行列 + 新戳」，下一帧走快速路径
     * 直接早退 —— 覆盖层停在旧位置，直到下一次编辑（删除时表现为
     * 「字先消失，光标随后才跟上，甚至要等下一个按键」）。
     *
     * <p>修法：文档戳在本帧变过 → 记进 {@link #recheckNextFrame}，下一帧无条件
     * 再走一次慢路径。第二帧戳已相等，不会重复登记，最多多算一帧。
     *
     * <p>{@code recheckThisFrame} 是「本帧生效」的那一份：tick 开头把上一帧的
     * pending 集合搬过来再清空；只在 EDT 上访问，无需并发容器。
     */
    private final Set<SpringTrail> recheckThisFrame =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<SpringTrail> recheckNextFrame =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /** 一个拖尾的辉光状态：当前亮度 + 最后一次移动的时刻。 */
    private static final class GlowState {
        float brightness;
        long lastMoveNanos;
    }

    /**
     * 【2026-11-10 只保留强制活跃档，吸附已删】切窗口回来后短暂强制走活跃调度档。
     *
     * <p><b>删了什么、为什么删</b>：0.9.147 曾在「焦点回来后第一帧」直接把四角吸附到
     * 新目标（跳过动画）。注释自认 0.9.146 吃掉了用户第一次按键、0.9.147 只是把窗口
     * 缩成一帧——用户实机报「鼠标点击第一次没有动画」，根因就是它：
     * **吸附的定义就是跳过动画**。2026-11-10 用户拍板「只删吸附」
     * （{@code docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md} §3），
     * 删除 {@code lostSinceSnap} / {@code pending} / {@code shouldSnap()} 及其
     * 在 {@code tick()} 里的消费点（曾经的 {@code targetDiffers} + {@code snapThisTrail}
     * 分支），现在目标变化恒走 {@code SpringTrail.setTarget(...)} 的正常动画路径。
     *
     * <p><b>留了什么、为什么留</b>：{@link #FOCUS_ACTIVE_FRAMES} 这条强制活跃档与
     * 「要不要吸附」是两件不相关的事——它解决的是「animator 还停在空闲档
     * （delayMs=120）时物理步长却固定在活跃档节奏，墙钟慢 2.6~11 倍」，
     * 与是否跳过动画无关，继续保留。
     */
    public static final class FocusSnapState {
        /**
         * 焦点回来后强制活跃档的帧数（约 1 秒；活跃档约 8ms/帧）。
         *
         * <p><b>为什么需要</b>：切窗口回来时，animator 可能还停在空闲档
         * （`delayMs=120`）。若此时光标被平台恢复到新位置，接下来的帧以 120ms
         * 间隔推进、而物理步长固定 8.33ms → 墙钟慢 2.6~11 倍，表现为
         * 「回来动画变慢、几秒后才准」。强制活跃帧覆盖「回来但还没按键」的窗口。
         */
        public static final int FOCUS_ACTIVE_FRAMES = 120;

        private int activeFramesLeft;

        /** 焦点丢失：取消强制活跃档（吸附逻辑已删，这里不再记录「丢过焦点」的事实）。 */
        public void onFocusLost() {
            activeFramesLeft = 0;
        }

        /** 焦点获得：进入强制活跃档。 */
        public void onFocusGained() {
            activeFramesLeft = FOCUS_ACTIVE_FRAMES;
        }

        /** 本帧是否应强制活跃档（焦点回来后的前若干帧）。 */
        public boolean wantsActiveTier() {
            return activeFramesLeft > 0;
        }

        /** 供探针观察剩余强制活跃帧数。 */
        public int activeFramesLeftForProbe() {
            return activeFramesLeft;
        }

        /** 一帧结束：强制活跃档的帧数按帧递减（{@code tick()} 每帧都会调）。 */
        public void endFrame() {
            if (activeFramesLeft > 0) {
                activeFramesLeft--;
            }
        }
    }

    /** 焦点后的强制活跃调度状态；吸附已删（只在 EDT 上访问；见 {@link FocusSnapState}）。 */
    private final FocusSnapState focusSnap = new FocusSnapState();

    /**
     * 焦点监听：<b>只在 content 组件上</b>，不回退到全局 KeyboardFocusManager。
     *
     * <p>content 就是编辑器的内容组件，窗口激活时 AWT 会把焦点还给此前拥有焦点的
     * 组件，因此一次切窗口会稳定产生 lost → gained 一对事件。
     */
    private final java.awt.event.FocusListener focusListener = new java.awt.event.FocusAdapter() {
        @Override
        public void focusLost(java.awt.event.FocusEvent e) {
            focusSnap.onFocusLost();
        }

        @Override
        public void focusGained(java.awt.event.FocusEvent e) {
            focusSnap.onFocusGained();
            // 【2026-11-08 0.9.147】立即回到活跃档：切窗口回来时 animator 可能还停在
            // 空闲档（delayMs=120），此时若目标变化，帧按 120ms 间隔推进、物理步长却是
            // 固定 8.33ms → 墙钟慢 2.6~11 倍。wakeUp 只作用于**本** animator
            // （RenderScheduler.wakeUp(this)），不会广播到其它编辑器。
            if (!disposed) {
                wakeUp();
            }
        }
    };

    /**
     * 把四个角点当前的 X 写进 {@code out}（原地填充，不分配）。
     *
     * <p><b>为什么拆成静态方法</b>：探针要能直接调用它断言「写出来的值 = 四角真实坐标」——
     * 只靠「源码里没有 new」这种文本断言，按陷阱 4 是弱判据；有了这个方法，
     * 观感零变化就有了逐位证据（G1-e）。
     */
    static void fillQuadXs(double[] out, TrailCorner[] corners) {
        for (int i = 0; i < 4; i++) {
            out[i] = corners[i].getCurrentX();
        }
    }

    /** @see #fillQuadXs */
    static void fillQuadYs(double[] out, TrailCorner[] corners) {
        for (int i = 0; i < 4; i++) {
            out[i] = corners[i].getCurrentY();
        }
    }

    // ===== 渲染调度 =====

    /**
     * 是否有尚未执行的渲染任务（用于跳过积压帧）。
     *
     * <p><b>每个 animator 各自一个</b>：投递前由 {@link RenderScheduler} 的调度线程
     * {@code compareAndSet(false, true)}，EDT 任务一开始就复位。绝不能换成全局单一标志 ——
     * 那会让"一个 animator 还没画完"连带拖住其它 animator 的投递（契约 T1-1 红线）。
     */
    final AtomicBoolean framePending = new AtomicBoolean(false);

    /**
     * 当前调度间隔（纳秒）：EDT 侧更新，调度线程读取。
     *
     * <p><b>0.9.76：从 int 毫秒改为 long 纳秒</b> —— 毫秒取值把帧率钉在整毫秒档位，
     * 165Hz（6.06ms）/240Hz（4.17ms）都表达不出来。详见
     * {@link #computeNextDelayNs(boolean)}。
     */
    private volatile long currentDelayNs = IDLE_DELAY_MS * 1_000_000L;

    /** 供诊断日志读的毫秒近似值（由 currentDelayNs 换算，不参与调度） */
    private volatile int currentDelayMs = IDLE_DELAY_MS;

    /**
     * 用户选择的目标帧率（125 / 144 / 240，白名单见
     * {@code NeovideCursorSettings.normalizeTargetFps}）。
     *
     * <p><b>【审查发现：0.9.76 加了这个字段却没接进调度】</b>
     * 它被声明、被持久化、被 SettingsField 白名单校验，但 {@link #computeNextDelayNs}
     * 读的是常量 {@link #ACTIVE_DELAY_NS} —— 用户选 144 完全没有效果，
     * 是纯死字段。探针 VLoadState 只验「往返不丢」，查不出「没人读」。
     *
     * <p>现在接进 {@code computeNextDelayNs}：125 → 8.00ms，144 → 6.94ms，240 → 4.17ms。
     */
    private volatile int targetFps = 125;

    /** 由 targetFps 换算的活跃档间隔（纳秒）。125fps=8ms / 144fps=6.944ms / 240fps=4.167ms。 */
    private long activeDelayNsForTarget() {
        int fps = targetFps;
        if (fps <= 0) {
            return ACTIVE_DELAY_NS;
        }
        return 1_000_000_000L / fps;
    }

    /**
     * 下一次希望被 tick 的时刻（{@code System.nanoTime()}）：<b>EDT 写、调度线程读</b>。
     *
     * <p><b>T1-1</b>：原来是"每个 animator 一条调度线程，各自 sleep 到自己的下一个到期
     * 时刻"，现在由全局唯一的 {@link RenderScheduler} 线程按本字段统一排程。
     *
     * <p>初值 = 现在 + {@link #IDLE_DELAY_MS}：与基线的首帧时机对齐 —— 基线新线程先
     * {@code sleep(currentDelayMs)} 再投递，而 {@code currentDelayMs} 的初值就是
     * {@link #IDLE_DELAY_MS}。**不得**初始化成 {@code System.nanoTime()}（那会让注册瞬间
     * 就多投一帧，早于基线的首次 tick）。
     */
    volatile long nextDueNanos = System.nanoTime() + IDLE_DELAY_MS * 1_000_000L;

    /**
     * 最近一次投递时 {@link #nextDueNanos} 的值（仅 {@link RenderScheduler} 的调度线程读写）。
     *
     * <p>用途：到期时刻由 EDT 在 tick <b>结束</b>时改写，而 {@link #framePending} 在 EDT
     * 任务<b>开始</b>时就复位了 —— 于是"tick 正在执行"的这段时间里，调度线程会读到
     * 「已经过期、且没有在途任务」的假象。只靠 framePending 的话，一次耗时超过 1ms 的 tick
     * 会被反复投递（调度线程 1ms 一轮），在 EDT 本就繁忙时形成恶性堆积。
     * 本字段记住"这个到期值已经投递过了"：值没变 = 上一帧尚未落地，直接跳过，
     * 从而保证每个到期周期 ≤1 次 {@code invokeLater}。
     */
    volatile long lastDispatchedDueNanos = Long.MIN_VALUE;

    /**
     * 【A0 2026-11-07】调度线程调用 {@code invokeLater} 时的 {@code nanoTime}。
     *
     * <p>用途：把 {@code dispatchLag = run - due} 拆成两段，判断卡顿到底是
     * 「调度线程睡过头」还是「EDT 排队」：
     * <ul>
     *   <li>{@code sleepLate = posted - due}：调度线程睡过头多少；</li>
     *   <li>{@code edtWait = run - posted}：投递后 EDT 排队多久才轮到我们。</li>
     * </ul>
     * 只在 {@code diagLogging=true} 时被写进 {@code [tick]} 行；不参与任何调度决策。
     * 调度线程写、EDT 读，故 volatile。
     */
    volatile long lastPostedNanos = Long.MIN_VALUE;

    /**
     * 【A1 2026-11-07】下一次到期是否希望调度线程使用精确等待。
     *
     * <p>只在「本帧有动画」时为 true —— 静止/空闲仍走原来的粗睡眠，避免常驻自旋。
     * 由 {@link #scheduleNextDue()} 写入，{@link RenderScheduler} 读取。
     */
    volatile boolean preciseWait = false;

    /** 本帧是否处于动画/移动状态；{@link #scheduleNextDue()} 用它刷新 {@link #preciseWait}。 */
    private boolean lastFrameActive;

    // 【0.9.126】原 lastAnimatingNanos / lastGlowStrength 已删除。
    // 辉光状态改为逐拖尾的 GlowState（见 glowStates），保持期从「最后一次移动」
    // 起算而不是「最后一次可见」，因此不再需要这两个全局计时字段。

    /**
     * IME 组合态连续跳过的帧数（F1-c）。
     *
     * <p>与 {@link #IME_MAX_SKIP_FRAMES} 配合使用：连续跳过达到上界后强制放行一次，
     * 防止几何不一致长期成立时坐标被无限期冻结。
     */
    private int imeSkipFrames = 0;

    /** 是否已销毁 */
    private volatile boolean disposed = false;

    // ===== 性能统计（每秒输出一次，用于客观定位卡顿来源）=====

    private static final Logger LOG = Logger.getInstance(CaretAnimator.class);

    /**
     * fps 统计窗口（纳秒）。
     *
     * <p><b>T0-1（零观感优化·批次1）</b>：原为 {@code 1_000_000_000L}（1s），现取 5s。
     * 常驻刷新下约 125fps，1s 窗口每秒都往 idea.log 写一行（实测占日志 7.24%）；
     * 5s 窗口把写入频率降到约 1/5，而统计口径
     * （{@code frameCount / maxGapNanos / peakRepaintArea} 的计算与重置时机）一字未改 ——
     * 变的只是窗口长度，不是算法。
     *
     * <p>口径提醒：窗口变长后单行 {@code fps} 是 5s 均值，不可与旧的 1s 窗口数据直接比较。
     */
    private static final long STATS_WINDOW_NANOS = 5_000_000_000L;

    private int frameCount = 0;

    /**
     * 最近一次由<b>本 animator 自己</b>测得的帧率（帧/秒），供诊断日志打印。
     *
     * <p><b>这是 tick 记账，不是屏幕 present 帧率</b>：{@code recordFrameStats} 每
     * {@code runTick} 一次，统计的是本 animator 的 tick 频率；tick 不等于 paint，
     * paint 调用也不等于屏幕真正呈现。没有屏幕级测量时不得把它写成「实际显示帧率」。
     *
     * <p><b>为什么不用 {@code CursorDiag} 里的全局计数器</b>：那个是 static 的，
     * 多个编辑器各自的 animator 会往同一个计数器里累加 —— 开两个编辑器时
     * 帧率表观翻倍。而这里统计的是本 animator 的 {@code recordFrameStats}
     * 记账，每帧一次，口径干净。
     *
     * <p>窗口不满 1 秒前保持 -1，让诊断行显示 {@code fps=?} 而不是编一个数。
     */
    private double measuredFps = -1;
    private int peakRepaintArea = 0;
    private long fpsWindowStart = 0L;

    /** 上一次记账的时刻；0 表示本窗口还没有过第二帧 */
    private long lastStatsNanos = 0L;

    /** 本窗口内相邻两帧的最大间隔（纳秒）—— 用于区分"持续阻塞"与"统计口径失真" */
    private long maxGapNanos = 0L;

    // ===== 重绘区域复用对象（避免每帧分配）=====

    private final Rectangle lastDirtyRegion = new Rectangle();
    private final Rectangle currentBounds = new Rectangle();

    /** 合并两个重绘区域时的复用对象，避免每帧分配 */
    private final Rectangle scratchUnion = new Rectangle();

    /** 上一次 tick 的时间戳（纳秒） */
    private long lastNanos;

    /** 上一次 tick 的绝对时刻，用于测量真实帧间隔 */
    private long lastTickNanos = 0L;

    /** 实测帧间隔的平滑值（毫秒），供自适应调度使用 */
    private double smoothedIntervalMs = ACTIVE_DELAY_MS;

    /**
     * 是否需要丢弃下一帧的帧间隔测量（仅 EDT 访问）。
     *
     * <p>从低频空闲档被 {@link #wakeUp()} 拉回高帧率时置位：那一刻的"帧间隔"
     * 实际是整个空闲期的长度，并非真实帧间隔，喂给平滑器会再次污染估计量。
     */
    private boolean skipNextIntervalMeasurement = false;

    // 【0.9.88 删除两个遗留字段】
    //
    // 原本这里有：
    //     private int __unusedLastVisualLine = Integer.MIN_VALUE;
    //     private int lastVisualColumn = Integer.MIN_VALUE;
    //
    // 它们记录的「上次视觉位置」早已下沉到 SpringTrail（见 isAt / markAt），
    // 生产代码零读写 —— 字段名前面的 __unused 就是当时留下的标记，
    // 但一直没删。留着会让读代码的人以为「这里还有一套位置缓存」。
    //
    // 删除前的核实：全仓 src 只有这两行声明，无任何读写；
    // 唯一的外部引用在 tools/ImeGeomCriterionTest.java，那是已废弃的旧测试，
    // 不在构建与探针门禁范围内。

    // 【A1 2026-11-06】上一帧字符偏移（lastCaretOffset）已随旧字符数判据删除。
    // 分支判据改为屏幕视觉行：同一视觉行 → 0，视觉行变化 → MAX；
    // 判据唯一来源是 SpringTrail.semanticCharsMoved(...)。
    //
    // 历史：字符偏移曾用于「本次移动几个字符」，优势是与字体 / 全角半角无关；
    // 但它无法区分「同行大跳」与「真实换行」—— Tab/End/Ctrl+方向/鼠标同行
    // 都会被字符数判成跨行，而多光标恒传 -1 又退回 16px 像素兜底。A1 因此取代它。

    // ===== 动画目标状态 =====

    /** 光标矩形中心点（contentComponent 坐标系） */
    // centerX/centerY 已下沉到 SpringTrail

    private double cursorWidth;
    private double cursorHeight;

    /** 标记目标点刚发生变化，下一帧需要重新分配角点 rank */
    // jumped 已下沉到 SpringTrail

    /** 是否已完成初始化（首帧直接吸附到位，不做入场动画） */
    // initialized 已下沉到 SpringTrail

    /**
     * 强制重新同步标记：布局刚发生变化时置位。
     * 此时视觉位置可能没变，但像素坐标已失效，必须绕过快速路径重算 ——
     * 否则会留下一个停在错误位置的「悬浮光标」。
     */
    private boolean forceResync = false;

    /**
     * 【BUG-007】上一次 tick 时编辑器是否不可见 —— 用于"切回可见就立刻补帧"。
     *
     * <p>只服务一件事：不可见时我们把调度降到空闲档（120ms），若切回可见时不主动
     * 唤醒，最坏会有 120ms 的画面停在旧光标位置。
     */
    private boolean wasHidden;

    /**
     * 【BUG-007】编辑器「重新可见」时立刻补帧（在 {@code tick()} 里发现太晚）。
     *
     * <p><b>为什么必须有它</b>：隐藏期间 `clearCorners()` 会把 `quadCount` 清零；
     * 而切回可见时<b>平台会立刻重绘一次</b>，那一帧我们什么都没有。
     * 0.9.100 的首用日志实测（id=887907989）：
     *
     * <pre>
     *   19:57:15.026 [paint] quads=0 earlyReturn=true      ← 切到该标签页，画出空面板
     *   19:57:15.142 [paint] quads=1 cost=4641us           ← 116ms 后才画出光标
     * </pre>
     *
     * 原实现在 `tick()` 里发现 {@link #wasHidden} 才唤醒，本身就滞后最多一个空闲周期
     * （120ms）—— 观感就是「切标签页后光标迟到」。改成监听层级变化后，唤醒发生在
     * 显示状态改变的那一刻，下一帧 ≈ 立即。
     */
    private final java.awt.event.HierarchyListener showListener;

    /**
     * 上一次 refreshTarget 看到的行高；{@code -1} = 尚未测量。
     *
     * <p><b>为什么需要单独记它（Ctrl+滚轮缩放导致光标纵向漂移）</b>：
     * 快速路径的判据是「行号 + 列号 + 文档修改戳都没变 → 这一帧不用重算」。
     * 但 <b>Ctrl+滚轮改字号</b>时这三个一样都没变（光标还在同一行同一列，文档也没改），
     * 快速路径于是早退，后面的 {@code editor.getLineHeight()} 与
     * {@code cy = cp.y + lineHeight / 2.0} 全都不重读 —— 覆盖层仍按<b>旧行高</b>
     * 的旧坐标绘制，视觉上就是「光标纵向漂移」。
     *
     * <p>为什么只漂纵向：{@code cy} 的两个加数（{@code cp.y} 与 {@code lineHeight}）
     * 都由行高直接决定，行高一变误差立刻按比例放大；而 {@code cx} 由字符宽度决定，
     * 相对误差小得多。
     *
     * <p>为什么窗口缩放那条（{@code refreshTarget()} 里的面板尺寸比对）覆盖不到它：
     * 那条比的是 {@code panel} 的宽高。改字号只改行高，面板尺寸可能分毫未动，
     * 于是判据为假 —— 这正是本字段要补的缺口。
     */
    private int lastLineHeight = -1;

    /**
     * {@code InlayModel} 监听器的生命期句柄。
     *
     * <p><b>为什么需要它（BUG-006）</b>：IDEA 会在方法签名上方显示一行灰色的
     * {@code @Contract(pure = true)}，这类东西是 <b>block inlay</b> ——
     * 它只参与渲染、不是文件内容，所以
     * <ul>
     *   <li><b>不改文档</b> → {@code getModificationStamp()} 不变；</li>
     *   <li><b>不占视觉行号</b> → {@code VisualPosition.line} 不变
     *       （平台 {@code EditorCoordinateMapper.logToVisWithInlays()} 只加
     *       after-line-end 元素的个数）；</li>
     *   <li><b>但会把下方所有文本的 y 往下推</b>（{@code visualLineToYRange()} 里加了
     *       {@code getHeightOfBlockElementsBeforeVisualLine()}）。</li>
     * </ul>
     * 也就是说这是「行号没变、像素变了」的情形 —— {@code SpringTrail.isAt(line, column, stamp)}
     * 三个分量全不变，快速路径判定「光标没动」直接早退，覆盖层就冻在了旧的 y 上，
     * 用户看到的就是「光标跳到上一行 / 该在 21 行却画在 20 行」。
     *
     * <p>平台没有提供 {@code removeListener}，只能靠 {@code addListener(listener, parentDisposable)}
     * 的第二参数回收。本类的 {@link #dispose()} 是自定义方法（不经过 {@code Disposer} 管理
     * 本对象），所以这里单独拿一个句柄，在 dispose 时 {@code Disposer.dispose(handle)} ——
     * 否则监听器会一直挂在编辑器的 InlayModel 上。
     */
    private final Disposable inlayListenerHandle = () -> { };

    /**
     * 「inlay 刚变过，像素几何可能已失效」的单次标志，由 {@link #onInlayGeometryChanged()}
     * 置位、由下一帧 {@code refreshTarget()} 消费。
     *
     * <p><b>为什么不能复用 {@code forceResync}</b>（这是第一版修法失败的地方，值得写下来）：
     * {@code forceResync} 在 {@code refreshTarget()} 中段有一句
     * {@code forceResync = false;}（「已进入慢路径，标志使命完成」），它在逐光标
     * {@code needsUpdate} 判定<b>之前</b>执行 —— 所以 {@code forceResync} 实际只能
     * 绕过<b>顶层</b>早退，管不到逐光标那一道门。
     *
     * <p>而 inlay 撑高行时，逐光标那一道门 {@code trail.isAt(cvp.line, cvp.column, stamp)}
     * 的三个分量同样全都不变，于是照样判定「这个光标没动」→ 不重算。
     * 第一版只置 {@code forceResync} 时，探针 I-1 实测位移 0.0px（应为 1 个行高），
     * 就是这么被漏掉的。<b>所以必须有一个能活到 needsUpdate 处的标志。</b>
     */
    private boolean inlayGeometryDirty = false;

    /**
     * 探针钩子：慢路径「已经给光标 {@code markAt}、还没算出目标几何」的那一刻。
     *
     * <p>只有 {@code VCatchRollback} 会设置它（经 {@link CaretAnimatorProbe#setAfterMarkHook}），
     * 生产环境恒为 {@code null}，代价是一次静态字段读。
     *
     * <p><b>为什么需要这个缝</b>：U-M-7 的失败形态是「慢路径中途抛出」，
     * 而这个抛出点必须落在 {@code markAt} <b>之后</b> —— 落在之前的话，
     * {@code isAt(...)} 仍为假，下一帧自然就会重算，根本测不到「标志已清 + 戳已标」这个组合。
     * 探针不能为了制造这个时机去复刻算法（陷阱 3），所以由生产代码提供这个时刻。
     */
    static volatile Runnable afterMarkHookForProbe;

    public CaretAnimator(@NotNull Editor editor, @NotNull NeovideConfig config) {
        this.editor = editor;
        this.config = config;
        // 【平台 252】构造函数里也在读编辑器，必须进 read action（详见 readEditor 的注释）。
        //
        // 为什么构造函数也要：首次定位就是构造函数末尾那次 refreshTarget() 做的，
        // 而在此之前 getContentComponent() / getEditorKind() 已经是编辑器读取。
        // 252 的断言（EditorThreading.assertInteractionAllowed）只看「是否在 read action 内」，
        // 不看调用者是构造函数还是循环体 —— 少包一处就是一个冻结的光标。
        this.content = readEditor(() -> editor.getContentComponent());
        this.panel = new CaretTrailPanel(config);

        // 控制台类编辑器（Build / Run / Services / Problems 的输出区）只补画静止光标，
        // 不做拖尾 —— 它们的光标被全局隐藏了，必须有人补上，原因见 staticCaret 字段说明。
        this.staticCaret = readEditor(() -> editor.getEditorKind() == EditorKind.CONSOLE);

        // 【新编辑器必须立刻同步一次全局设置】
        //
        // 用户实测 Bug（0.9.61）：「勾选 RGB 之后，新打开的文件光标坍缩回没 RGB 的时候了」。
        //
        // 根因：global 三项（宽度 / 高度比例 / RGB）此前**只在 onModeChanged() 里读**，
        // 而 onModeChanged() 只由 applyConfig() / setTrailMode() 触发 ——
        // 都是「用户点完设置面板」这条路径。新打开的编辑器直接 new CaretAnimator，
        // 一个字段都没读过，于是停在 Java 默认值：cursorWidthPx = 0、
        // cursorHeightRatio = 0f、rgbGradient = false。
        //
        // 后果正是用户看到的样子：高度比例 0 → clamp 到 0.3 → 光标只剩 30% 高的短棒；
        // 宽度 0 → clamp 到 1px；RGB 没开。整体看起来就是「坍缩」。
        syncGlobalSettings();

        // 多光标：四角不再在这里创建，而是每个 Caret 各自一个 SpringTrail
        // （见 refreshTarget）。这里只保留 panel 与调度初始化。

        this.afterimageTrail = new AfterimageTrail(config);
        afterimageTrail.setLifetime(config.afterimageLifetime);

        // 重绘区域必须覆盖辉光的外扩部分，否则光晕边缘会残留脏像素。
        // 辉光半径 = shadowBlurFactor × 光标较长边，这里先用典型行高 32 估算，
        // 之后 refreshTarget 拿到真实光标尺寸时会修正。
        this.glowPadding = (int) Math.ceil(Math.max(3f, config.shadowBlurFactor * 32f)) + 4;

        // ==================== 【U-M-22】以下开始有外部副作用 ====================
        //
        // 构造器从这一行起把 this / panel 交给外部持有者（Swing 容器、CaretModel、
        // InlayModel、RenderScheduler）。任何一步抛异常，都必须把【已经交出去的】
        // 按逆序摘掉 —— 否则后果是：该编辑器永久没有覆盖层（U-H-5 的现场）、
        // 监听器与面板泄漏（对象不可回收）、调度线程因集合非空永不退出。
        //
        // 【为什么 try 块内的代码不额外缩进】与 refreshTarget 拆两层同一个理由：
        // 缩进一层会让整份构造器的 diff 变成「全文重排」，review 时看不出改了哪几行。
        // 这里只增删边界行与 undoOnFail.push 行，其余逐字节不变。
        java.util.ArrayDeque<Runnable> undoOnFail = new java.util.ArrayDeque<>();
        try {
        // 面板覆盖整个内容区（拖尾可能延伸到光标之外）
        //
        // 【撤销先登记、再执行】remove 对「还没加进去」的组件是无害的；
        // 而 add 自己抛时若不登记，就永远没有机会摘。两个方向都安全。
        undoOnFail.push(() -> {
            try {
                content.remove(panel);
                content.repaint();
            } catch (Throwable ignored) {
                // 卸载路径上再失败不能挡住后面的撤销步骤
            }
        });
        panel.setBounds(0, 0, Math.max(content.getWidth(), 1), Math.max(content.getHeight(), 1));
        content.add(panel);

        // 【BUG-007】显示状态一变就立刻唤醒 —— 见 showListener 字段注释里的实测证据。
        // 挂在 panel 上而不是 content 上：panel 是我们自己 new 的，dispose 时能干净摘掉。
        this.showListener = e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0
                    && content.isShowing()) {
                forceResync = true;
                RenderScheduler.wakeUp(this);
            }
        };
        undoOnFail.push(() -> {
            try {
                panel.removeHierarchyListener(showListener);
            } catch (Throwable ignored) {
            }
        });
        panel.addHierarchyListener(showListener);

        // 【2026-11-08】焦点归位：见 FocusSnapState 的类注释。
        // 先登记撤销、再注册（对未注册的监听器 remove 无害）。
        undoOnFail.push(() -> {
            try {
                content.removeFocusListener(focusListener);
            } catch (Throwable ignored) {
                // 卸载路径上再失败不能挡住后面的撤销步骤
            }
        });
        content.addFocusListener(focusListener);

        // 【平台 252】getCaretModel() 本身是编辑器读取，注册动作也放进同一个 read action。
        //
        // 【U-M-22】先登记撤销、再注册：add 自己抛时也要尝试 remove
        // （对未注册的监听器无害），否则「注册到一半失败」会留下一个谁都不知道的监听器。
        undoOnFail.push(() -> {
            try {
                readEditor(() -> {
                    editor.getCaretModel().removeCaretListener(CaretAnimator.this);
                    return null;
                });
            } catch (Throwable ignored) {
                // 卸载路径上再失败不能挡住后面的撤销步骤
            }
        });
        readEditor(() -> {
            editor.getCaretModel().addCaretListener(this);
            return null;
        });

        // 【BUG-006】inlay 也会改变绘制几何，但它既不改文档也不改视觉行号，
        // 快速路径完全看不见 —— 必须靠平台事件补一个「几何可能变了」的信号。
        // 详见 inlayListenerHandle 的字段注释。
        //
        // 不按 placement 过滤：ABOVE_LINE / BELOW_LINE 撑高行（y 变），
        // INLINE 推后文本（x 变），AFTER_LINE_END 两者都占 —— 四者对绘制几何都有影响。
        // 过滤器只会让我们在某一类上重新踩同一个坑。
        try {
            // 【平台 252】getInlayModel() + addListener 都是编辑器访问，统一进 read action。
            readEditor(() -> {
                editor.getInlayModel().addListener(new InlayModel.Listener() {
                    @Override
                    public void onAdded(@NotNull Inlay<?> inlay) {
                        onInlayGeometryChanged();
                    }

                    @Override
                    public void onRemoved(@NotNull Inlay<?> inlay) {
                        onInlayGeometryChanged();
                    }

                    @Override
                    public void onUpdated(@NotNull Inlay<?> inlay) {
                        onInlayGeometryChanged();
                    }

                    @Override
                    public void onUpdated(@NotNull Inlay<?> inlay, int changeFlags) {
                        onInlayGeometryChanged();
                    }
                }, inlayListenerHandle);
                return null;
            });
        } catch (Throwable ignored) {
            // 有些编辑器实现（例如只读的命令行视图）可能没有 InlayModel：
            // 取不到就退化为旧行为（inlay 变化后等下一次光标事件自愈），不要因此让动画整个挂掉。
        }
        // 平台没有 removeListener，只能靠注册时给的生命期句柄回收（同 dispose 的做法）。
        undoOnFail.push(() -> {
            try {
                Disposer.dispose(inlayListenerHandle);
            } catch (Throwable ignored) {
            }
        });

        // 首次定位（初始定位没有动画，时间戳只用于状态初始化）
        refreshTarget();

        // 【U-M-22】register 把 this 放进全局静态表并可能起线程 —— 失败时必须摘掉，
        // 否则调度线程因集合非空永不退出（U-H-3 的「全体停摆」反过来变成「永不退场」）。
        undoOnFail.push(() -> {
            try {
                RenderScheduler.unregister(CaretAnimator.this);
            } catch (Throwable ignored) {
            }
        });
        startScheduler();

        // 【BUG-007】诊断：记录这个 animator 诞生时的环境。
        // 关着 diagLogging 时 bootTrace 第一句就返回 —— 生产路径零变化。
        panel.setTraceId(traceId);
        CursorDiag.bootTrace(traceId, safeEditorKind(),
                content.getWidth(), content.getHeight(), content.isShowing(),
                config.hideNativeCaret, config.alwaysHighFps, targetFps,
                String.valueOf(config.trailMode));

        // 【BUG-007】诊断开启时再起 EDT 看门狗（幂等，每个 JVM 一条）。
        // 它回答的是「EDT 被谁占住」—— 这是 [tick] 的 dispatchLag 回答不了的问题。
        if (CursorDiag.enabled()) {
            EdtWatchdog.start();
        }
        } catch (Throwable t) {
            // 【复查 L-4】先置 disposed：startScheduler 可能已经注册过，调度线程也许
            // 已投递一次 runTick —— 不置位它会真的 tick 一个构造失败的对象。
            disposed = true;
            // 【U-M-22】逆序摘除已交给外部的资源（LIFO：先摘最后登记的调度器，
            // 再摘 inlay 句柄、caret 监听器、层级监听器、面板）。
            // 每一步单独 try：卸载路径上本来就可能再抛，一步失败不能挡住后面几步。
            while (!undoOnFail.isEmpty()) {
                try {
                    undoOnFail.pop().run();
                } catch (Throwable ignored) {
                    // 卸载失败不改变「构造失败」这个结论
                }
            }
            throw rethrowInit(t);
        }
    }

    /**
     * 【U-M-22】构造失败时原样抛出 {@link RuntimeException} / {@link Error}，其余包一层。
     *
     * <p>为什么不一律包成 RuntimeException：调用方（{@code install}）的 catch 是
     * {@code Throwable}，包不包它都吞得住；但 {@link Error} 被包成 Exception 会误导
     * 排查（看起来像普通失败而不是 OOM/断言）。
     */
    private static RuntimeException rethrowInit(Throwable t) {
        if (t instanceof Error) {
            throw (Error) t;
        }
        if (t instanceof RuntimeException) {
            return (RuntimeException) t;
        }
        return new IllegalStateException("CaretAnimator 初始化失败（已逆序摘除已登记的资源）", t);
    }

    /**
     * 测量层用的编辑器种类序号（缓存一次）。
     *
     * <p>只在 {@code FrameTelemetry.isEnabled()} 为真时被调用，因此关闭测量时
     * 不产生任何平台读取。读不到时返回 -1，报告里记为 UNKNOWN。
     */
    private int telemetryKindOrdinal() {
        if (telemetryKind == -1) {
            try {
                // 平台 252：getEditorKind() 是编辑器读取，必须在 read action 内（同 safeEditorKind）。
                EditorKind kind = readEditor(() -> editor.getEditorKind());
                telemetryKind = kind == null ? -2 : kind.ordinal();
            } catch (Throwable t) {
                telemetryKind = -2;
                LOG.warn("neovide-cursor telemetry: 读取编辑器种类失败，报告记为 UNKNOWN", t);
            }
        }
        return telemetryKind >= 0 ? telemetryKind : -1;
    }

    /** 编辑器类型名；取不到时退化为 UNKNOWN（诊断代码绝不允许自己抛异常）。 */
    private String safeEditorKind() {
        try {
            // 【平台 252】getEditorKind() 是编辑器读取，必须在 read action 内。
            EditorKind kind = readEditor(() -> editor.getEditorKind());
            return kind == null ? "null" : kind.name();
        } catch (Throwable t) {
            return "UNKNOWN";
        }
    }

    /**
     * 【BUG-007】诊断：记一次光标事件（含「这次改了文档吗」）。
     *
     * <p>为什么要把 stamp 一起记：用户实测「用鼠标把光标从 17 引到 20 不卡、
     * 第一次按键才卡」。两者的差别只在「文档改没改」，所以 {@code stampChanged}
     * 是整份日志里最重要的一个布尔值 —— 它把「哪一帧才是正片」标出来。
     */
    private void traceCaretEvent(String kind) {
        if (!CursorDiag.enabled()) {
            return;
        }
        // 【平台 252】caret 事件回调不保证持有读锁，这四次读必须包进 read action。
        //
        // 为什么用 long[] 而不是「在外层声明 int 变量再在 lambda 里赋值」：
        // Java 的 lambda 只能捕获 effectively final 的局部变量，直接赋值编译不过。
        // 数组是一次「读 → 返回」，语义与原来的 try 块一一对应，且失败时仍保持 -1。
        long[] v = {-1L, -1L, -1L, -1L};
        try {
            v = readEditor(() -> {
                VisualPosition vp = editor.getCaretModel().getVisualPosition();
                return new long[]{
                        vp.line,
                        vp.column,
                        editor.getCaretModel().getOffset(),
                        editor.getDocument().getModificationStamp()
                };
            });
        } catch (Throwable ignored) {
            // 编辑器正在销毁：字段保持 -1，日志里看得出来
        }
        CursorDiag.caretEventTrace(traceId, kind, (int) v[0], (int) v[1], (int) v[2], v[3]);
    }

    /**
     * 【BUG-007】诊断：每帧一行（限量规则在 CursorDiag 里）。
     *
     * @param rawDtNs 本帧真实间隔（首帧是 {@code nanoTime} 本身，极大 —— 正是要看的东西）
     * @param note    出口原因：ok / no-trail / not-showing
     */
    private void traceTick(long rawDtNs, double dt, boolean recovery, boolean showing,
                           int trails, int quads, long dispatchLagNs,
                           long sleepLateNs, long edtWaitNs, long costNs,
                           String note) {
        CursorDiag.tickTrace(traceId, rawDtNs, dt, recovery, showing, trails, quads,
                panel.getWidth(), panel.getHeight(),
                content.getWidth(), content.getHeight(),
                currentDelayMs, dispatchLagNs, sleepLateNs, edtWaitNs, costNs, note);
    }

    // ==================== 渲染调度 ====================

    /**
     * 启动渲染调度：注册到<b>全局唯一</b>的 {@link RenderScheduler} 线程。
     *
     * <p><b>T1-1</b>：原来是"每个 animator 一条 {@code Thread.sleep} 线程"，现在是
     * "全局一条共享线程按 {@link #nextDueNanos} 统一排程" —— 空闲线程数从 N 降到 1。
     * 但 EDT 任务粒度<b>不变</b>：每个到期 animator 仍由调度线程<b>各自</b>投递一次
     * {@code invokeLater}（见 {@link RenderScheduler} 的类注释）。
     */
    private void startScheduler() {
        RenderScheduler.register(this);
    }

    /**
     * 共享调度线程投递到 EDT 的单帧任务（由 {@link RenderScheduler} 调用）。
     *
     * <p><b>EDT 任务粒度</b>：一个 EDT 任务只服务<b>一个</b> animator。严禁把它改成
     * "批量 tick 多个 animator"的那种任务（契约 P0-1）。
     */
    void runTick() {
        // 复位时机与基线一致：EDT 任务开始即复位（置位由调度线程在投递前完成）
        framePending.set(false);
        if (disposed) {
            return;
        }
        // 【C1 帧测量】关闭时只多一次 static boolean 读取；开启时由 FrameTelemetry
        // 记录本帧的开始时刻、到期时刻与投递两段延迟。不改变任何既有分支。
        final boolean telemetryOn = FrameTelemetry.isEnabled();
        final long telemetryStartNs = telemetryOn ? System.nanoTime() : 0L;
        try {
            if (telemetryOn) {
                telemetryBeginTick(telemetryStartNs);
            }
            tick();
            // 【M-2】成功一次就打平：计数反映「当前是否还坏着」，不是终身累计。
            // 与 refreshFailureCount 同一语义（四-J 判据 2）——否则偶发 tick 异常
            // 在第 2..1000 次会被限流静默掉，排查者看到「零日志」会以为没异常。
            tickFailureCount = 0;
        } catch (Throwable t) {
            // 【U-M-25】原来这里只有 finally 没有 catch：tick 链上任何一步持续抛，
            // 异常就每帧冲进 IDE 错误记录（125~144 次/秒），而插件自己一行不记 ——
            // 与 refreshTarget 的待遇不对等（它有计数 + 限流）。
            // 节流判据与 refreshTarget 共用 shouldLogFailure（纪律四-J 判据 2：
            // 同一语义只许有一处实现）。
            tickFailureCount++;
            if (shouldLogFailure(tickFailureCount)) {
                try {
                    LOG.warn("neovide-cursor: tick 抛异常（累计 " + tickFailureCount
                            + " 次）；若是确定性异常拖尾会永久冻结", t);
                } catch (Throwable ignored) {
                    // 日志子系统不可用时不能反过来连累调度（同 RenderScheduler 的 catch 体）
                }
            }
        } finally {
            // 【C1 帧测量】tick 结束时刻在这里取，覆盖 tick() 的所有提前 return；
            // 关闭测量时 endTick 首句即返回。测量层抛异常也必须继续 scheduleNextDue，
            // 否则会落入「framePending=false 且 lastDispatchedDueNanos==nextDue」的活锁。
            if (telemetryOn) {
                telemetryEndTick(System.nanoTime());
            }
            scheduleNextDue();
        }
    }

    /**
     * C1 测量层：beginTick 的保护壳。
     *
     * <p>只测不改的层不允许有能力卡死生产调度（陷阱 9 同类）。任何异常都只 warn，
     * 不向外抛；本帧测量丢弃，动画与调度照常。
     */
    private void telemetryBeginTick(long startNs) {
        try {
            FrameTelemetry.beginTick(traceId, telemetryKindOrdinal(), content.isShowing(),
                    isEditorFocused(), staticCaret, lastDispatchedDueNanos,
                    lastPostedNanos, startNs, content);
        } catch (Throwable t) {
            LOG.warn("neovide-cursor telemetry: beginTick 失败（本帧测量丢弃）", t);
        }
    }

    /** C1 测量层：endTick 的保护壳（同上）。 */
    private void telemetryEndTick(long endNs) {
        try {
            FrameTelemetry.endTick(traceId, endNs, currentDelayNs);
        } catch (Throwable t) {
            LOG.warn("neovide-cursor telemetry: endTick 失败（本帧测量丢弃）", t);
        }
    }

    /**
     * 登记下一次到期时刻（tick 结束时调用）。
     *
     * <p><b>为什么不能写成 {@code now + currentDelayMs}</b>（本批 r2 修复的核心）：
     * 基线是「<i>先 sleep(currentDelayMs)，再 invokeLater</i>」，节拍由 sleep 主导 ——
     * 当单帧 EDT 耗时（例如卡顿时 25ms）<b>大于</b> delay 时，基线不会再多等一个 delay，
     * 有效周期就是单帧耗时本身（EDT 极限）。
     *
     * <p>若从「tick 结束的 now」起算，有效周期会变成 {@code 单帧耗时 + delay}，
     * 比基线多等整整一个 delay。实测（1500ms 窗口，单帧 25ms）：
     * <pre>
     *   R2 常驻刷新     基线 59 帧 → 旧写法 44 帧（−25%）
     *   R4 自适应       基线 59 帧 → 旧写法 37 帧（−37%）
     *   R5/R6 打字场景  基线 59/58  → 旧写法 48/48（−19%/−17%）
     * </pre>
     * 而 tick=0ms 的常态场景反而是新版略高（171→178），说明差异只出在"单帧超过 delay"。
     *
     * <p><b>修法</b>：从「本次 tick 的<b>应到期时刻</b>」往后累加 delay，即
     * {@code lastDispatchedDueNanos + currentDelayMs}；若该时刻已经过去（单帧超时），
     * 取 {@code max(·, now)} 使其"立即到期"，EDT 一空就接着投递 —— 与基线「不再多等
     * 一个 delay」的语义一致。这样稳态下周期恒为 delay（与基线相同），
     * 超时下自动退化为 EDT 极限（也与基线相同）。
     */
    private void scheduleNextDue() {
        long now = System.nanoTime();
        long dispatched = lastDispatchedDueNanos;
        long next;
        if (dispatched == Long.MIN_VALUE) {
            // 从未被调度线程投递过（理论上 runTick 只由投递触发，这里仅防御）：
            // 不能拿 MIN_VALUE 去加，否则溢出成极大负数 → 立刻疯狂投递。
            next = now + currentDelayNs;
        } else {
            next = dispatched + currentDelayNs;
        }
        // 单帧耗时已超过 delay：立即到期（追赶），不额外等一个 delay —— 对齐基线
        nextDueNanos = Math.max(next, now);
        // 【A1 2026-11-07】只有动画中的到期才启用精确等待；静止/空闲保持粗睡眠。
        preciseWait = lastFrameActive;
    }

    /** 供 {@link RenderScheduler} 在投递前判断是否已销毁（{@code dispose()} 与本字段置位之间只有极短窗口） */
    boolean isDisposed() {
        return disposed;
    }

    /**
     * 立即切到高帧率并唤醒调度线程（否则最长要等一个 IDLE 周期才响应）。
     *
     * <p>本方法在<b>每次光标事件</b>（含每次击键）时都会被调用，因此这里只做
     * 「从空闲档回到活跃档」时的必要修整，不能无条件重置状态 —— 原因见下。
     */
    private void wakeUp() {
        // 必须在覆盖 currentDelayMs 之前取：它记录的是"刚才所处的档位"。
        //   true  → 刚才在空闲档（IDLE_DELAY_MS / IDLE_UNFOCUSED_DELAY_MS）
        //   false → 刚才已在活跃档，说明这是打字／移动光标过程中的普通唤醒
        final boolean fromIdleTier = currentDelayNs > MAX_ADAPTIVE_DELAY_MS * 1_000_000L;

        currentDelayNs = activeDelayNsForTarget();
        currentDelayMs = (int) (currentDelayNs / 1_000_000L);

        // 从空闲档唤醒时，{@link #smoothedIntervalMs} 已被空闲间隔喂大
        // （最坏接近 IDLE_UNFOCUSED_DELAY_MS = 600），而它只在 tick() 内更新。
        // 若不一并归位，tick() 末尾的 computeNextDelay() 会用它算出被
        // MAX_ADAPTIVE_DELAY_MS 截断的间隔，之后要几十帧才收敛回满帧率 ——
        // 实测：失焦 600ms 档切回后需 715ms / 26 帧才恢复，
        // 正是"切回界面动光标卡一下"的成因。
        //
        // 但绝不能无条件重置：活跃档下的 smoothedIntervalMs 反映的是真实帧间隔
        // （编辑器繁忙所致，可达 30~40ms），那正是自适应调度赖以工作的输入。
        // 若在每次击键时都把它按回 8ms，调度器会以编辑器实际交付不了的频率提交，
        // 绝大多数任务随即被 framePending 丢弃，反而白白占用 EDT —— 打字手感变差。
        if (fromIdleTier) {
            smoothedIntervalMs = ACTIVE_DELAY_MS;
            // 紧随其后的那次测量跨越了整个空闲期，不是真实帧间隔，丢弃
            skipNextIntervalMeasurement = true;

            // 【同样必须重置 lastNanos —— 42 之后原因变了，但这一行仍然必须保留】
            //
            // 42 之前：dt = min(rawDt, MAX_DT)，空闲期结束后的第一帧会拿到一个
            // 大 dt，把弹簧一步推到位 —— 观感就是「停几秒后第一次删除到上一行、
            // 下方文本并入原行时卡一下」。重置 lastNanos 是为了挡住这个。
            //
            // 2026-11-08 撤回固定步长后：dt = min(rawDt, MAX_DT)，rawDt 又会
            // 影响 dt —— 空闲期结束后的第一帧若 lastNanos 未重置，会拿到一个大 dt
            // （最多被 MAX_DT 截断，2026-11-10 起为 33.3ms），弹簧一帧走掉大半。重置同时挡住这个。
            //
            // 它还驱动 tick() 开头的 `recovery` 判据
            // （rawDt > RECOVERY_GAP_SECONDS）—— 若不重置，整个空闲期会被当成一次
            // 「>100ms 的停顿」，走 recovery 分支（重置 smoothedIntervalMs、
            // 丢弃下一次间隔测量）。那是给「停顿恢复」设计的语义，不是给
            // 「空闲档唤醒」用的。保留重置，让两条路径各司其职。
            //
            // 注意 skipNextIntervalMeasurement 只丢弃了「统计测量」；
            // 它与本行负责的是两件不同的事。
            lastNanos = System.nanoTime();
        }

        // 【T1-1】把本 animator 置为"立即到期"并打断共享调度线程的睡眠。
        // 顺序由 RenderScheduler#wakeUp 内部保证（先置到期、后打断），调用点写不反：
        // 只打断而不置到期，会让"停手后第一次操作"重新多等一个空闲周期（最长 600ms）。
        RenderScheduler.wakeUp(this);
    }

    /**
     * 外部要求立即重排下一帧（切换「常驻刷新」开关时用）。
     *
     * <p>只打断调度线程的 sleep，让它按最新的 {@code currentDelayMs} 重新排程，
     * 不改动任何动画状态 —— 因此不会引起视觉跳变。
     *
     * <p><b>T1-1</b>：与 {@link #wakeUp()} 同样先把该 animator 的
     * {@link #nextDueNanos} 置为"现在"再打断共享线程 —— 与基线"interrupt 醒来后
     * 直接落到投递"的时序等价；不涉及任何动画状态。
     */
    public void requestWakeUp() {
        RenderScheduler.wakeUp(this);
    }

    // ==================== 光标监听 ====================

    // 光标事件只用于"唤醒"高帧率。真正的目标点更新在 tick() 中每帧进行，
    // 避免事件时序问题。
    /**
     * 多光标新增（Alt+拖拽列选、Alt+Shift+点击等）。
     *
     * <p><b>只唤醒，不直接改状态</b> —— 与 {@link #caretPositionChanged} 同一原则：
     * 平台事件的时序不可靠（光标事件可能在坐标数据更新之前触发），
     * 真正的目标点更新统一在 {@code tick()} 里做。
     *
     * <p>仍需置 {@code forceResync}：新光标若恰好落在与旧光标相同的视觉位置，
     * 快速路径会误判"没动"，导致它不从邻居起飞而是直接吸附。
     */
    @Override
    public void caretAdded(@NotNull CaretEvent event) {
        forceResync = true;
        wakeUp();
        // 【平台 252 + U-M-9】一次取值、两处用。
        //
        // 原实现调了两次 getAllCarets()，而两次都在事件之后读 —— 返回值必然相同，
        // 白付一次整表复制 + 排序（平台实现内部 List.sort，java-reviewer javap 实证）。
        // 「变化前数量 = 现在数量 - 1」这个语义不需要两次读取：用同一个读数减 1 即可。
        //
        // 外面这层 try 是必需的：caretAdded 跑在平台 CaretListener 多播器里，
        // 编辑器销毁瞬间 getCaretModel() 抛出会穿出多播器，可能连带中断后续监听器
        // 与该次编辑操作（同文件的 traceCaretEvent 早就这么做了）。
        try {
            int caretCount = readEditor(() -> editor.getCaretModel().getAllCarets().size());
            CursorDiag.caretCountChanged(caretCount - 1, caretCount, "added");
        } catch (Throwable t) {
            swallowedQuietly("caretAdded", t);
        }
        traceCaretEvent("added");
    }

    /**
     * 多光标移除（含平台<b>自动合并</b>：两个 caret 落到同一视觉位置时会合并成一个）。
     *
     * <p>移除后对应的 {@code SpringTrail} 会由帧号标记-清除回收，
     * 这里只需唤醒重绘，让画面立刻少一条拖尾。
     */
    @Override
    public void caretRemoved(@NotNull CaretEvent event) {
        forceResync = true;
        wakeUp();
        // 【平台 252 + U-M-9】同 caretAdded：一次取值、两处用（「变化前 = 现在 + 1」）。
        try {
            int caretCount = readEditor(() -> editor.getCaretModel().getAllCarets().size());
            CursorDiag.caretCountChanged(caretCount + 1, caretCount, "removed/merged");
        } catch (Throwable t) {
            swallowedQuietly("caretRemoved", t);
        }
        traceCaretEvent("removed");
    }

    @Override
    public void caretPositionChanged(@NotNull CaretEvent event) {
        // 【C1 帧测量】记下事件时刻，供「事件 → 第一次 paint 结束」的跟手指标使用。
        // 只记 TARGET 编辑器；关闭测量时首句即返回。
        FrameTelemetry.onCaretPositionChanged(traceId);
        // 【F1-a / 批次2】让坐标缓存立即失效。
        //
        // 为什么需要：CaretAnimator 依赖「每帧主动读光标位置」，但 refreshTarget()
        // 有快速路径 —— 视觉位置（line, column）没变就直接跳过 visualPositionToXY。
        // 于是当平台给的列值停在某个中间态时，插件会认定「光标没动」，永久沿用
        // 可能错误的像素坐标。实测触发场景：中文输入法组合态（详见 FIX-BATCH2.md F1）。
        //
        // 加这一行后，滚动 / 切换标签页 / 点击等任何引发 caret 事件的操作都会
        // 强制重算一次坐标，不必再等「下一次输入」才自愈。
        //
        // 代价：只在光标事件时多做一次 visualPositionToXY，不在每帧热路径上。
        forceResync = true;
        wakeUp();
        traceCaretEvent("pos");
    }

    /**
     * 编辑器的 inlay（嵌入提示）发生了增 / 删 / 改 —— 绘制几何可能已经变了，强制重算。
     *
     * <p><b>为什么不能靠快速路径（BUG-006 的根因）</b>：快速路径的判据是
     * 「视觉行号 + 视觉列号 + 文档修改戳都没变」。而 block inlay
     * （例如 IDEA 自动给方法加的 {@code @Contract(pure = true)} 那一行）
     * <b>三个分量一个都不动</b>：它不是文件内容（文档戳不变）、
     * 也不占视觉行号（平台只把 after-line-end 元素算进行号），
     * 却实实在在把下方文本的 y 往下撑了一个 inlay 高度。
     *
     * <p>结果就是覆盖层停在旧 y 上，用户看到「光标跳到上一行」。
     * 本方法与 {@link #caretPositionChanged} 是同一类兜底：事件发生时置位，
     * 由下一帧的 {@code refreshTarget()} 消费掉 —— 不在事件里做重算，
     * 因为事件回调的时刻布局未必已经更新完。
     */
    private void onInlayGeometryChanged() {
        inlayGeometryDirty = true;
        wakeUp();
    }

    /**
     * 成功收尾：把本帧消费掉的重算请求清零。
     *
     * <p><b>为什么只能在「活干完」之后调（U-M-7）</b>：这两个标志的语义是
     * 「下一帧必须重算」。在慢路径正文之前就清零，等于在活还没干的时候宣布它干完了 ——
     * 中途一旦抛出，标志没了、戳却已经标上（{@code markAt}），下一帧顶层判据认为
     * 「光标没动」直接走快速路径，拖尾就永久停错位置。
     *
     * <p>传入的是<b>本帧开头拍下的快照</b>，不是字段现值：慢路径执行期间没有别的线程
     * 能改它们（EDT 单线程，事件不会插进本方法），所以只清掉「本帧确实消费过的那几个」，
     * 不会把期间新置位的请求一起清掉。
     */
    private void commitResync(boolean resyncRequested, boolean inlayConsumed) {
        if (resyncRequested) {
            forceResync = false;
        }
        if (inlayConsumed) {
            inlayGeometryDirty = false;
        }
    }

    // ==================== 动画循环 ====================

    /** 每帧：重新读取光标位置 → 推进物理 → 局部重绘 */
    private void tick() {
        long now = System.nanoTime();
        long tickStart = now;
        // 【BUG-007】诊断：投递延迟 = 本帧真正开始执行 - 调度线程登记的到期时刻。
        // 它把「我们慢」与「EDT 被别人占住」分开：tick 自身耗时看 cost，等不到 EDT 看 dispatchLag。
        long dispatchedDue = lastDispatchedDueNanos;
        long dispatchLagNs = (dispatchedDue == Long.MIN_VALUE) ? -1L : now - dispatchedDue;
        // 【A0 2026-11-07】把 dispatchLag 拆成两段（详见 lastPostedNanos 的 javadoc）：
        //   sleepLate = 调度线程投递时已经比目标到期时刻晚了多少
        //   edtWait   = 投递后到 tick 真正开始之间，EDT 排队了多久
        // 只有诊断开启时才读 / 计算这两个量；关闭时保持 -1，零额外开销。
        long posted = CursorDiag.enabled() ? lastPostedNanos : Long.MIN_VALUE;
        long sleepLateNs = (posted == Long.MIN_VALUE || dispatchedDue == Long.MIN_VALUE)
                ? -1L : posted - dispatchedDue;
        long edtWaitNs = (posted == Long.MIN_VALUE) ? -1L : now - posted;
        // 保留原始间隔：诊断要用它（lastNanos 下一行就被覆盖了）
        long rawDtNs = now - lastNanos;
        double rawDt = rawDtNs / 1_000_000_000.0;
        double dt = physicsStepSeconds(rawDt);
        boolean recovery = rawDt > RECOVERY_GAP_SECONDS;
        // 【C1.1】recovery 分支码：0=none / 1=short-8ms / 2=long-raw-dt。
        int recoveryDtCode = 0;
        lastNanos = now;

        // 【恢复检测：这一帧跨过了很长的时间】
        //
        // 与 wakeUp() 里的 fromIdleTier 是同一类问题的另一个入口。
        // 那个判据看的是「刚才是否在空闲调度档」，但有两种情况它抓不到：
        //
        //   ① 开启常驻刷新（alwaysHighFps）时 currentDelayMs 恒为目标档
        //      （默认 8ms，144/240 档更短），fromIdleTier 永远 false —— 切屏回来时三个修复全被跳过；
        //   ② 即使不开常驻刷新，窗口失去前台焦点 / 系统休眠期间
        //      AWT 会延迟派发 invokeLater 任务，tick() 整段不执行，
        //      而 currentDelayMs 可能仍停在活跃档，判据同样是 false。
        //
        // ==================== 空闲唤醒：按「一帧」推进，而不是整段 ====================
        //
        // 【历史与实测结论】
        //   版本 A：dt = ACTIVE_DELAY_MS(8ms)
        //     → 唤醒后拖尾正常展开（15 帧、峰值拉伸 5.51px），观感最好
        //     → 唯一顾虑：停顿期间拖尾「定格」在旧偏移上
        //   版本 B：dt = rawDt（真实间隔，0.7.0 起）
        //     → 一帧就走完几乎全部位移（因 dt >= animationLength 直接短路归零）
        //     → 用户感知「不开常驻刷新就卡爆」
        //   版本 C：分步推进（0.7.3，已废弃）
        //     → 【实测证明无效】闭式解对时间可加：一次 update(0.12) 与
        //        update(0.008)×15 结果差 8.88e-16（完全等价）。
        //        而 updateCorners / submitRepaint 在循环之外，
        //        中间状态根本不渲染 —— 所以「分步」不产生任何中间帧，
        //        只是绕开了短路。等效于版本 B，救不回拉伸。
        //
        // 【本版】采用版本 A 的做法，并区分两种停顿：
        //
        //   · 短停顿（≤ RECOVERY_STEP_CAP_SECONDS）：dt 取「一帧」= 8ms
        //     → 拖尾从当前位置平滑展开 15 帧，与常驻刷新观感一致
        //     → 停顿期间残留的偏移会在 ~120ms 内自然收拢，不是永久卡住
        //
        //   · 长停顿（> 上限）：dt 取真实间隔，触发短路一次性归位
        //     → 离开几秒后回来，用户期待「光标已在新位置」，
        //        而不是补放一段几秒钟的拖尾动画
        if (recovery) {
            boolean shortRecovery = rawDt <= RECOVERY_STEP_CAP_SECONDS;
            dt = shortRecovery
                    ? ACTIVE_DELAY_MS / 1000.0     // 短停顿：按一帧推进 → 平滑展开
                    : rawDt;                       // 长停顿：一次性归位
            recoveryDtCode = shortRecovery ? 1 : 2;
            smoothedIntervalMs = ACTIVE_DELAY_MS;
            // 紧随其后的那次"帧间隔测量"跨越了整段离开时间，不是真实帧间隔
            skipNextIntervalMeasurement = true;

            // 【诊断】确认缺陷 4：空闲唤醒那一拍是否读到旧坐标。
            // 若这里有日志但紧接着没有动画帧，说明首拍扑空、掉回 120ms。
            if (LOG.isDebugEnabled()) {
                LOG.debug(String.format(
                        "neovide-cursor: recovery rawDt=%.0fms → dt=%.0fms", rawDt * 1000, dt * 1000));
            }
        }

        // 测量真实帧间隔（指数平滑）。变快时快速跟随、变慢时缓慢跟随，
        // 避免偶发的一次卡顿把调度频率长期压低。
        if (lastTickNanos != 0L) {
            if (skipNextIntervalMeasurement) {
                // 该测量跨越了整个空闲期，不代表真实帧间隔，丢弃
                skipNextIntervalMeasurement = false;
            } else {
                double actualMs = (now - lastTickNanos) / 1_000_000.0;
                double weight = actualMs < smoothedIntervalMs ? 0.4 : 0.1;
                smoothedIntervalMs += (actualMs - smoothedIntervalMs) * weight;
            }
        }
        lastTickNanos = now;

        // 【C1.1】记录真实 rawDt、recovery 分支之后真正喂给 tickSpring 的 dt。
        // 关闭测量时 detailTickTiming 首句返回（一次 static boolean 读取）。
        FrameTelemetry.detailTickTiming(rawDtNs, dt, recovery, recoveryDtCode);

        // 【BUG-016-2】把上一帧登记的「需要复查」搬进本帧生效集合，再清空 pending。
        // 必须在 refreshTarget 之前做。
        recheckThisFrame.clear();
        recheckThisFrame.addAll(recheckNextFrame);
        recheckNextFrame.clear();
        // 【阶段 D】纠正帧集合每 tick 由慢路径重新登记（只收「视觉位置没变」的 recheck）。
        recheckCorrectionThisFrame.clear();
        long detailTargetReadStart = FrameTelemetry.detailTargetReadStart();
        boolean moved = refreshTarget(now);
        FrameTelemetry.detailTargetReadEnd(detailTargetReadStart, moved);
        // 【2026-11-08 焦点归位 · 0.9.147】机会只对「焦点获得后的第一帧」有效：
        // 无论本帧是否归位、目标是否变化，都在这里无条件清掉。
        // 0.9.146 只在「目标变化时」消费，结果焦点回来后的第一次按键本身就是
        // 第一次目标变化 —— 那一下被吸附、没有拖尾（用户实测：第一次按键像原生
        // 光标，第二下才正常）。见 FocusSnapState.endFrame()。
        focusSnap.endFrame();

        // 多光标：只要没有任何活跃拖尾就退出（等价于旧的 !initialized）
        if (activeTrails.isEmpty()) {
            // 【U-L-4】这条分支原来直接 return，于是绕过了下面的「不可见降频」。
            // 0.9.100 修的是 not-showing 分支（每个隐藏编辑器按 144fps 刷 EDT 空任务），
            // 而「编辑器不可见 + 当前没有活跃拖尾」同样会以高帧率空转 ——
            // 两个条件一起出现时（后台标签页、控制台刚加载、光标被暂时移出），
            // 降频逻辑根本没机会跑。这里是同一形态的第二扇门。
            if (!content.isShowing()) {
                currentDelayNs = hiddenTierDelayNs(false);
                currentDelayMs = (int) (currentDelayNs / 1_000_000L);
                wasHidden = true;
            } else if (wasHidden) {
                // 重新可见但这一帧还没有拖尾：清标志并补一次强制重算，
                // 否则真正的第一帧拖尾会沿用隐藏期间留下的旧坐标。
                wasHidden = false;
                forceResync = true;
            }
            FrameTelemetry.detailTickNoGeometry(
                    TelemetryDetailBuffers.DetailFlags.MISSING_NO_TRAIL, panel.quadCount());
            traceTick(rawDtNs, dt, recovery, content.isShowing(), 0, panel.quadCount(),
                    dispatchLagNs, sleepLateNs, edtWaitNs, System.nanoTime() - tickStart, "no-trail");
            return;
        }

        // 编辑器不可见（后台标签页、尚未完成初始化）时不绘制。
        // 否则拖尾会停在一个错误的位置，看起来就是"光标莫名悬浮"。
        if (!content.isShowing()) {
            panel.clearCorners("not-showing");
            // 【BUG-007 实测发现的真缺陷】这里原来直接 return，currentDelayNs 停在
            // 上一次算出的值 —— 而 alwaysHighFps 默认开启时那就是 6.94ms。
            // 于是【每个不可见的编辑器也继续按 144fps 投递 EDT 任务】。
            // 2026-10-28 的诊断日志实测：5 个从未显示的编辑器各自刷了约 4880 次
            // not-showing，等于 720 次/秒的纯空转，全部压在 EDT 上。
            // 不可见 = 屏幕上看不到它，任何一帧都没有意义，直接降到空闲档。
            currentDelayNs = hiddenTierDelayNs(false);
            currentDelayMs = (int) (currentDelayNs / 1_000_000L);
            wasHidden = true;
            // 【C1.1】非 TARGET tick 没有 detail 行；不在这里伪造 MISSING_NOT_SHOWING。
            traceTick(rawDtNs, dt, recovery, false, activeTrails.size(), panel.quadCount(),
                    dispatchLagNs, sleepLateNs, edtWaitNs, System.nanoTime() - tickStart, "not-showing");
            return;
        }

        // 【从隐藏切回可见】必须立刻补一帧，否则最多要等一个空闲周期（120ms），
        // 期间画面上的光标停在旧位置 —— 那正是本类一开始要避免的"光标莫名悬浮"。
        if (wasHidden) {
            wasHidden = false;
            forceResync = true;
            RenderScheduler.wakeUp(this);
        }

        // 内容区尺寸变化时同步面板大小（窗口缩放、分屏调整等）。
        // 同时置位 forceResync：布局刚变过，此前缓存的像素坐标可能已失效。
        if (panel.getWidth() != content.getWidth() || panel.getHeight() != content.getHeight()) {
            panel.setBounds(0, 0, Math.max(content.getWidth(), 1), Math.max(content.getHeight(), 1));
            lastDirtyRegion.setBounds(0, 0, 0, 0);
            forceResync = true;
        }

        boolean anyAnimating;
        if (staticCaret) {
            // 控制台编辑器：只补画静止光标，不参与拖尾。
            // 【C1.1】STATIC 不是 TARGET，没有 detail 行；不伪造 MISSING_STATIC。
            anyAnimating = tickStaticCaret();
        } else if (config.trailMode == NeovideConfig.TrailMode.AFTERIMAGE) {
            if (FrameTelemetry.isEnabled()) {
                FrameTelemetry.detailTickNoGeometry(
                        TelemetryDetailBuffers.DetailFlags.MISSING_AFTERIMAGE,
                        panel.quadCount());
            }
            anyAnimating = tickAfterimage(now, moved);
        } else {
            if (FrameTelemetry.isEnabled()) {
                FrameTelemetry.detailTickSpringBegin(activeTrails.size(), panel.quadCount());
            }
            // 【2026-11-16 首帧时钟】把「本帧是否走了恢复检测分支」交给 tickSpring：
            // 恢复帧沿用既有 dt 语义（8ms 展开 / 一次性归位），不进入首帧时钟规则。
            tickRecovery = recovery;
            anyAnimating = tickSpring(dt, now);
        }

        final boolean frameActive = moved || anyAnimating;
        currentDelayNs = computeNextDelayNs(frameActive);
        currentDelayMs = (int) (currentDelayNs / 1_000_000L);
        lastFrameActive = frameActive;

        // 【C1 帧测量】把与 recordFrameStats 完全相同的 active 值交给测量层。
        // 关闭测量时 markFrameActive 首句即返回（一次 static boolean 读取）。
        FrameTelemetry.markFrameActive(frameActive);
        recordFrameStats(now, frameActive);

        traceTick(rawDtNs, dt, recovery, true, activeTrails.size(), panel.quadCount(),
                dispatchLagNs, sleepLateNs, edtWaitNs, System.nanoTime() - tickStart, "ok");
    }

    /**
     * 【BUG-007】不可见编辑器的调度间隔 —— 纯函数，探针直接调用。
     *
     * @return 不可见时返回空闲档间隔（纳秒）；可见时返回 {@code -1}，表示"交给原逻辑"
     *
     * <p><b>为什么必须单独立出来</b>：这个决定写死在 {@code tick()} 的早退分支里，
     * 而那条分支在离线探针里极难触发（要造一个 isShowing=false 的真实编辑器）。
     * 抽成纯函数后，探针断言的是【生产用的同一个函数】，不是复刻一份逻辑
     * （CLAUDE.md 陷阱 3：探针复刻算法是假通过的经典来源）。
     *
     * <p><b>为什么不可见就必须降频</b>：{@code alwaysHighFps} 的语义是"编辑器可见时
     * 不要因空闲而降帧"，不是"看不见的编辑器也要 144fps"。实测（V-BOOT 采集的
     * 2026-10-28 日志）5 个隐藏标签页各刷 4880 次 not-showing ≈ 720 次 EDT 任务/秒，
     * 全部是空转。
     */
    static long hiddenTierDelayNs(boolean showing) {
        return showing ? -1L : IDLE_DELAY_MS * 1_000_000L;
    }

    /**
     * 计算下一次调度间隔（纳秒）。
     *
     * <p>三项策略叠加：
     * <ol>
     *   <li><b>常驻刷新（alwaysHighFps）</b>：返回 {@link #activeDelayNsForTarget()}
     *       —— 用户选的目标档（默认 125fps ≈ 8ms；144 / 240 档约 6.94 / 4.17ms）。
     *       它<b>与下面的自适应分支互斥</b>：开了常驻刷新就不再跟随实测间隔。</li>
     *   <li><b>自适应</b>：AWT 的 EventQueue 中，原生输入事件（键盘/鼠标）的优先级
     *       高于 {@code invokeLater} 提交的任务 —— 编辑器繁忙时我们的渲染任务会被排到后面，
     *       实测帧间隔远大于设定的 8ms。此时若继续按 8ms 提交，绝大多数任务会因
     *       framePending 被直接丢弃，纯粹浪费 EDT 时间。改为跟随实测间隔，减少无效提交。</li>
     *   <li><b>失焦降频</b>：编辑器没有焦点时光标不会移动，无需高响应度。</li>
     *   <li><b>静止降频</b>：完全没有动画时只做低频看门狗轮询。</li>
     * </ol>
     *
     * <p><b>可见性门控不在本方法</b>：不可见编辑器由 {@link #hiddenTierDelayNs(boolean)}
     * 在 {@code tick()} 的早退分支里降到空闲档；常驻刷新只承诺「可见且未被门控时的
     * 调度目标」，不保证恒定投递、零延迟或屏幕呈现频率。
     *
     * <p><b>0.9.76：返回类型从 int 毫秒改为 long 纳秒</b>。
     * 原来帧率被钉在整毫秒档位（8ms=125 / 6ms=166 / 5ms=200 / 4ms=250），
     * 165Hz 屏想要的 6.06ms 表达不出来。实测连续 sleep(4) 能到 221~223fps，
     * 说明系统粒度足够 —— 限制来自我们自己用整毫秒取值。
     */
    private long computeNextDelayNs(boolean active) {
        // 常驻刷新：不区分有无动画，永远走活跃档。
        // 这样停手后第一次操作也不会"冷启动"—— 调度目标最多一个活跃档间隔
        // （默认 8ms；144/240 档更短）。这是调度目标，不保证实际投递间隔或屏幕帧率。
        if (config.alwaysHighFps) {
            // 0.9.78：跟随用户选的目标帧率（原来恒返回 ACTIVE_DELAY_NS，
            // 导致 targetFps 字段完全没被读取 —— 审查抓到的死字段）
            return activeDelayNsForTarget();
        }

        // 【2026-11-08】焦点回来后前 FOCUS_ACTIVE_FRAMES 帧强制走活跃档：
        // 否则「回来但光标还没动」的那一帧会把调度重新设回空闲档 120ms，
        // 把平台恢复光标/第一段动画拖慢。
        if (active || focusSnap.wantsActiveTier()) {
            // 自适应：跟随实测间隔的 85%。仍以毫秒为语义单位（smoothedIntervalMs
            // 是实测均值），但换算成纳秒返回，避免二次取整。
            long adaptiveMs = Math.round(smoothedIntervalMs * 0.85);
            long clamped = Math.max(ACTIVE_DELAY_MS,
                    Math.min(adaptiveMs, MAX_ADAPTIVE_DELAY_MS));
            return clamped * 1_000_000L;
        }
        return (isEditorFocused() ? IDLE_DELAY_MS : IDLE_UNFOCUSED_DELAY_MS) * 1_000_000L;
    }

    /** 编辑器当前是否持有键盘焦点 */
    private boolean isEditorFocused() {
        try {
            Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            return owner != null && SwingUtilities.isDescendingFrom(owner, content);
        } catch (Throwable t) {
            // 判断失败时按「有焦点」处理，确保功能不因此丢失
            return true;
        }
    }

    /**
     * 帧率与重绘面积的统计（运动期间每 5 秒窗口输出一次到 IDE 日志）。
     *
     * <p><b>口径</b>：每 tick 记一次账，{@code fps} 是 tick 频率，<b>不是屏幕 present
     * 帧率</b>；{@code peakRepaintArea} 是请求重绘的面积，也不等于实际呈现。没有屏幕级
     * 测量时不要把它当「实际显示帧率」引用。
     *
     * <p>用于客观区分两类卡顿：
     * <ul>
     *   <li>fps 低但重绘面积小 → 瓶颈在调度或 EDT 负载</li>
     *   <li>重绘面积大 → 瓶颈在重绘区域（拖尾过长或跨度过大）</li>
     * </ul>
     */
    private void recordFrameStats(long now, boolean active) {
        if (!active) {
            return;
        }
        if (fpsWindowStart == 0L) {
            fpsWindowStart = now;
        }
        frameCount++;

        int area = currentBounds.width * currentBounds.height;
        if (area > peakRepaintArea) {
            peakRepaintArea = area;
        }

        // 【诊断：相邻两次记账的最大间隔】
        //
        // 起因：日志里出现过 fps=0.5 / delay=8ms 的组合，它有两种截然不同的含义，
        // 必须区分，否则会朝错的方向优化：
        //   (a) 真的 2 秒才画出一帧 → EDT 被占满，任务投递出去轮不到执行
        //   (b) 统计口径失真        → 窗口起点久未重置，把空闲时间算进了分母
        //                            （README 踩坑 #21 记录过同样的 bug）
        //
        // 判据：maxGap 远小于 window ⇒ fps 低是因为窗口里只有零星几帧、
        // 其余时间是空的（属 b 或间歇性停顿）；
        // maxGap 本身就达数百毫秒 ⇒ 属 (a)，是持续阻塞。
        long gap = lastStatsNanos == 0L ? 0L : now - lastStatsNanos;
        if (gap > maxGapNanos) {
            maxGapNanos = gap;
        }
        lastStatsNanos = now;

        long elapsed = now - fpsWindowStart;
        if (elapsed >= STATS_WINDOW_NANOS) {
            // 帧率读数必须在【重置之前】算：下面那段会把 frameCount 归零，
            // 之后再算就只能得到 0。窗口满 1 秒才锁定一次，其余时间沿用上次读数 ——
            // 用瞬时值会让日志里的 fps 上下乱跳，看不出趋势。
            measuredFps = frameCount * 1_000_000_000.0 / elapsed;
            // 【T0-1】日志门控：Debug Log 未开时连 String.format 都不求值。
            // 编辑器标识只在"窗口到期 + Debug 开启"时才计算（每帧绝不计算），
            // 且必须追加在行尾 —— build/analyze-log.ps1:8 与 diag/extract.py:6
            // 用固定顺序的正则解析前面六个字段，中间插字段会让既有证据链失效。
            if (LOG.isDebugEnabled()) {
                String editorTag;
                try {
                    // 【平台 252】读编辑器必须进 read action（仅 Debug 窗口到期时执行，非每帧）。
                    editorTag = readEditor(() -> editor.getEditorKind().name());
                } catch (Throwable t) {
                    // 编辑器正在销毁时取不到 kind，退化为 UNKNOWN（不得影响统计口径）
                    editorTag = "UNKNOWN";
                }
                LOG.debug(String.format(
                        "neovide-cursor: fps=%.1f  frames=%d  window=%.0fms  maxGap=%.0fms  "
                                + "peakRepaintArea=%dpx  delay=%dms  editor=%s#%d",
                        frameCount * 1_000_000_000.0 / elapsed,
                        frameCount,
                        elapsed / 1_000_000.0,
                        maxGapNanos / 1_000_000.0,
                        peakRepaintArea,
                        currentDelayMs,
                        editorTag,
                        System.identityHashCode(editor)));
            }
            frameCount = 0;
            peakRepaintArea = 0;
            maxGapNanos = 0L;
            fpsWindowStart = now;
        }
    }

    /** 把区域裁剪到面板范围内后提交重绘，越界部分直接丢弃 */
    private void repaintRegion(Rectangle region) {
        int x1 = Math.max(0, region.x);
        int y1 = Math.max(0, region.y);
        int x2 = Math.min(panel.getWidth(), region.x + region.width);
        int y2 = Math.min(panel.getHeight(), region.y + region.height);

        if (x2 > x1 && y2 > y1) {
            // 【必须用 repaint（异步），不要改成 paintImmediately（同步）】
            //
            // 曾试过 paintImmediately，理由是想省掉一次 EDT 调度往返，结果适得其反：
            // 它除了同步绘制本区域，还会顺带把 RepaintManager 中所有已排队的脏区
            // 一次性处理掉 —— 删除文本等操作会产生大量脏区，于是一次全被同步执行，
            // EDT 被长时间阻塞。
            //
            // 实测对比（同机同场景）：
            //   repaint           → 峰值 105.6 fps
            //   paintImmediately  → 峰值仅 36.9 fps，且重绘面积只有 1680px 时仍低至 8.9 fps
            // 【C1.1】请求时刻在调用前记录，调用完成时刻在调用后记录；
            // repaint() 调用本身与参数完全不变。
            long detailRepaintStart = FrameTelemetry.detailBeforeRepaint();
            panel.repaint(x1, y1, x2 - x1, y2 - y1);
            // 【C1 帧测量】记录真实发出的 repaint 请求（时刻 / 面积 / 序号）。
            // 只记 TARGET 面板；关闭测量时首句即返回。
            FrameTelemetry.onRepaintRequest(traceId, x1, y1, x2 - x1, y2 - y1);
            FrameTelemetry.detailAfterRepaint(detailRepaintStart, x1, y1, x2 - x1, y2 - y1);
        }
    }

    /**
     * 计算【全部光标】所有角点的包围盒（含辉光余量），结果写入 out 以避免分配。
     *
     * <p>多光标：必须遍历 activeTrails 里的每一个拖尾，否则重绘区域会漏掉
     * 非主光标的拖尾，表现为「其他光标留下残影」。
     */
    private void computeTrailBounds(Rectangle out) {
        // 【2026-11-16 R4】按 trail 累积：不在首帧时钟里的 trail 只并入当前四角（与旧逻辑
        // 逐位一致）；跨行动画期间再并入「目标四角」与「外推 MAX_DT 之后的四角」，
        // 保证 paint 时刻外推出的几何一定落在我们自己请求的重绘区内。
        final double[] acc = boundsScratch;
        acc[0] = Double.MAX_VALUE;
        acc[1] = Double.MAX_VALUE;
        acc[2] = -Double.MAX_VALUE;
        acc[3] = -Double.MAX_VALUE;
        for (SpringTrail trail : activeTrails) {
            trail.accumulateRepaintBounds(acc, MAX_DT);
        }
        final double minX = acc[0];
        final double minY = acc[1];
        final double maxX = acc[2];
        final double maxY = acc[3];

        // 算式与改动前逐字相同，抽成 SpringTrail.repaintRect 只是为了让探针与生产共用同一份。
        SpringTrail.repaintRect(minX, minY, maxX, maxY, glowPadding, out);
    }

    /**
     * {@link #refreshTarget()} 耗时埋点阈值（纳秒）= 2ms。
     *
     * <p><b>T0-5（零观感优化·批次1）</b>：用于确认/排除「软换行的
     * {@code visualPositionToXY} 换算是否昂贵」。2ms 是正常帧预算（8ms）的 1/4，
     * 越过它才值得记一行 —— 只决定是否写 debug 日志，<b>不参与任何行为分支</b>。
     */
    private static final long REFRESH_TARGET_SLOW_NANOS = 2_000_000L;

    /**
     * 在平台 <b>read action</b> 内执行一段「只读编辑器 / 光标 / 文档」的代码。
     *
     * <h3>为什么需要这一层（根因）</h3>
     *
     * <p><b>实测缺陷（2026-10-28，PyCharm 2025.2 / PY-252.23892.515）</b>：
     * 覆盖层光标冻结在第一行第一字符，移动与打字都不动。栈是
     * <pre>
     *   CaretAnimator.refreshTarget
     *     → CaretImpl.getOffset
     *       → EditorThreading.assertInteractionAllowed
     *         "Read access is allowed from inside read-action only"
     * </pre>
     * 同一份 jar 在 IDEA 2026.1（build 261）不触发 ——
     * <b>这是平台版本差异，不是产品差异</b>：261 放宽了 EDT 上的读访问判定，
     * 252 仍然要求「读 Editor/Caret/Document 必须在 read action 内」。
     * 我们的 tick 全部由 {@code invokeLater} 投递到 EDT，所以每次读都在 EDT 上发生，
     * 但「在 EDT 上」不等于「持有读锁」。
     *
     * <h3>为什么用 {@code ReadAction.compute} 而不是 {@code runReadAction(Runnable)}</h3>
     *
     * <p>{@link #refreshTarget()} 必须把 {@code changed} 返回给调度器；Runnable 版拿不到返回值，
     * 只能靠字段绕 —— 那会把「一次读取」变成「一次读取 + 一次字段写读」，
     * 破坏 P0-5 的调用次数契约（非快速路径帧 {@code getOffset} 恰好 1 次）。
     * 查阅平台字节码确认：{@code ReadAction.compute} 就是
     * {@code computeBlocking → Application.runReadAction(ThrowableComputable)}，
     * 与 Runnable 版是同一实现，只是带返回值。
     *
     * <h3>其它约定</h3>
     *
     * <ul>
     *   <li><b>无条件包装</b>，不判断线程：断言恰恰发生在 EDT 上，判断线程会把它放过去。</li>
     *   <li><b>开销</b>：平台侧只是 ThreadLocal 深度 +1/-1（纳秒级），
     *       相对每帧 8ms 预算可忽略；嵌套调用由平台自己去重。</li>
     *   <li><b>不要在 read action 里做写操作</b>（改文档、改 PSI、改编辑器状态）——
     *       本方法只用于读取；<b>注册 / 注销监听器</b>属于平台允许在 read action 内完成的操作
     *       （U-M-19 起注销也走这里，与注册对称）。</li>
     * </ul>
     */
    private static <T> T readEditor(@NotNull ThrowableComputable<T, RuntimeException> body) {
        return ReadAction.compute(body);
    }

    /** 诊断：只把本帧现成只读量放进 pending 快照，不改任何赋值与判据。 */
    private void noteBranchDecision(int animatorId, SpringTrail trail, long frameSeq,
                                    int slot, boolean multiCaret,
                                    VisualPosition cvp, double deltaXpx, double deltaYpx,
                                    double width, double height, int charsMoved,
                                    int prevVisualLine, int slopeTicks, boolean aLike) {
        try {
            boolean visualLineChanged = prevVisualLine != Integer.MIN_VALUE
                    && prevVisualLine != cvp.line;
            boolean sameLine = !visualLineChanged;
            CursorDiag.noteBranchSnapshot(animatorId, System.identityHashCode(trail),
                    frameSeq, slot, multiCaret, cvp.line, cvp.column,
                    deltaXpx, deltaYpx, width, height, charsMoved, prevVisualLine,
                    sameLine, visualLineChanged, aLike,
                    slopeTicks, (int) config.shortMoveThreshold,
                    config.typingMaxChars, false);
        } catch (Throwable t) {
            // 诊断失败不得影响动画；enabled() 已保证关闭时不会走到这里。
            swallowedQuietly("branchDiag.snapshot", t);
        }
    }

    /** 诊断只读：取当前 State 的斜度字段，读不到记 -1，不写回设置。 */
    private static int readSlopeTicksForDiag() {
        try {
            return com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings
                    .getInstance().getState().slopeTicks;
        } catch (Throwable t) {
            swallowedQuietly("branchDiag.slopeTicks", t);
            return -1;
        }
    }

    /**
     * 无参重载：首次定位与反射探针用当前时刻。
     *
     * <p>保留这个签名是有意的：{@code VerifyApplyConfig} / {@code VFontScale} /
     * {@code VInlay} / {@code VReadAction} / {@code VCatchRollback} 通过反射
     * 精确查找 {@code refreshTarget()}；直接把签名改成 {@code refreshTarget(long)}
     * 会让它们全部 {@code NoSuchMethodException}（2026-11-02 门禁实测）。
     */
    private boolean refreshTarget() {
        return refreshTarget(System.nanoTime());
    }

    /** 诊断只读：活跃拖尾在当前帧的下标；找不到返回 -1，不参与输出配对。 */
    private int branchSlotOf(SpringTrail trail) {
        for (int i = 0; i < activeTrails.size(); i++) {
            if (activeTrails.get(i) == trail) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 重新读取光标位置并更新动画目标点（read action 包装）。
     *
     * <p>真正的实现见 {@link #refreshTargetInReadAction(long)}；这里只做包装，
     * 避免把近 500 行的实现体缩进一层导致 diff 全文重排。
     *
     * @return true 表示位置确实发生了变化
     */
    private boolean refreshTarget(long now) {
        return readEditor(() -> refreshTargetInReadAction(now));
    }

    /**
     * 无参重载：反射探针用当前时刻。
     *
     * <p>{@code VReadAction} 的 R-10 通过反射精确查找
     * {@code refreshTargetInReadAction()} 来绕过包装层自证；改签名会让它拿到 null，
     * R-10 / R-11 一起变红（2026-11-02 门禁实测）。
     */
    private boolean refreshTargetInReadAction() {
        return refreshTargetInReadAction(System.nanoTime());
    }

    /**
     * {@link #refreshTarget(long)} 的实现体 —— <b>必须在 read action 内执行</b>，
     * 不要直接调用。
     *
     * @return true 表示位置确实发生了变化
     */
    private boolean refreshTargetInReadAction(long now) {
        // 【D2a 2026-11-09】[dlag] 帧序号：每 tick 一次（含快速路径帧）。
        // 放在方法入口而不是慢路径里 —— 快速路径帧也要能数「第几帧」。
        dlagFrame++;
        // 【阶段 D 2026-11-21】判据按 tick 求值：先保存上一 tick 的结果（供 recheck
        // 纠正帧继承），再清空本 tick 的结果。放在方法入口而不是慢路径里 ——
        // 快速路径帧也必须有确定的「本 tick 没变化」。
        lastTickDocLinesChanged = docLineGate.changedThisTick();
        docLineGate.beginTick();
        // 【MEDIUM-2】「这一次没抛异常」就打平连续失败计数。
        //
        // 原来只在方法末尾（慢路径走到底）归零，但快速路径 / IME skip / 无拖尾
        // 这三条早退分支同样是**正常成功帧**。一次偶发异常后只要后续都是快速路径，
        // count 就卡在 1；下一次真异常变成 2 → 被 `% 1000 == 1` 判据静默掉 ——
        // 正是 U-M-4 要消灭的「只见第一行」换了个位置复发。
        // 用 finally 统一处理，避免四处手写漏一处。
        boolean success = false;
        try {
            // 【跟随点：有选区时用选区活动端（lead），否则用 caret 本身】
            //
            // 用户反馈（2026-10-24）：「ctrl+shift 左方向键覆盖右边的字符和继续按右边
            // 回来有动画效果，但如果开头就按右边就完全没有动画 —— 光标不会随着
            // 选择覆盖，而是留在原地」。
            //
            // 根因：我们用 getVisualPosition()，那是 caret 本身的位置。
            // 按 Shift+→ 扩展选区时，caret 停在选区【起点】不动，
            // 移动的是 getLeadSelectionPosition()（选区活动端）。
            // 所以「行首按 Shift+→」时 caret 不动 → 拖尾不动 → 没动画；
            // 而「按 Shift+←」时 caret 侧会动，于是看起来有动画 —— 正好对上描述。
            //
            // 修正：有选区时跟 lead，无选区时跟 caret。
            // 【自检修正】这里不能调 leadOrCaretPosition() —— 它内部会 getPrimaryCaret()，
            // 而 P0-5 契约要求「非快速路径帧每帧 getOffset 恰好 1 次」，
            // 多调一次主光标会让快速路径的判定基准错位。
            //

            // 【快速路径：恢复为顶层早退】
            //
            // 为什么必须保留（而不是像第一版重构那样下沉到循环内）：
            // 单光标是绝对多数场景，而这一层跳过的是每帧三次昂贵调用 ——
            //   getOffset() / visualPositionToXY() / offsetToXY()
            // 实测契约 P0-5 要求「非快速路径帧每帧 getOffset 恰好 1 次」，
            // 下沉后变成 2 次（IME 判据 1 次 + charsMoved 1 次），直接违反。
            //
            // 多光标的正确性：只有当【所有】光标都没变时才早退。
            // 判断依据是主光标的缓存 + 光标数量 —— 数量变化（新增/移除/合并）
            // 会让 changed 为 true，不会漏掉。个别非主光标微妙移动的场景，
            // 由 caret 事件（caretPositionChanged / Added / Removed）置 forceResync 兜住。
            // 【实测修正：getVisualPosition() 才是活动端】
            //
            // 2026-10-24 用 20193 条诊断日志证实：
            //   vp=29:17 → 29:23 → 29:38   （在变）← getVisualPosition()
            //   lead=29:12 恒定              （不动）← getLeadSelectionPosition()
            //
            // 也就是说：**caret 自己跟着选区活动端走，lead 是固定锚点**。
            // 我前两轮（0.9.22 / 0.9.24）把它理解反了，改成跟 lead 反而冻结了拖尾
            // —— 这正是「单行没有跟随」的真正原因。
            //
            // 这里恢复为 getVisualPosition()（与 0.9.21 一致）。
            // 【Ctrl+滚轮改字号 → 光标纵向漂移】几何指纹校验，必须在快速路径判定【之前】。
            //
            // 快速路径只看「行号 + 列号 + 文档修改戳」。Ctrl+滚轮缩放时这三样
            // 一样都没变，于是它判定「没动」并早退 —— 但行高变了，光标本该在
            // 屏幕上重新落位。早退后 cp.y 与 lineHeight 都不重读，覆盖层继续按
            // 旧行高的旧坐标画，用户看到的就是「光标纵向漂移」。
            //
            // 【为什么用局部变量而不是直接置 forceResync】
            // 慢路径里有一句 `forceResync = false;`（「已进入慢路径，标志使命完成」），
            // 它会把这里置位一笔勾销 —— 实测过，那样改完全无效（VFontScale 三红）。
            // 字号判据只关心「本帧要不要走快速路径」，不该跟 forceResync 的生命周期纠缠。
            //
            // 放在这里而不是循环内：它只读一个 int，且 getLineHeight() 不在
            // P0-5 / A9b~A9d 的昂贵调用名单上（那几条只管 getOffset /
            // visualPositionToXY / offsetToXY），满足快速路径帧的调用约束。
            int currentLineHeight = editor.getLineHeight();
            boolean fontScaleChanged = lastLineHeight != -1 && currentLineHeight != lastLineHeight;
            if (fontScaleChanged) {
                CursorDiag.fontScaleResync(lastLineHeight, currentLineHeight);
            }
            lastLineHeight = currentLineHeight;

            // 【BUG-006】inlay 变过 → 视觉行号 / 列号 / 文档戳都不会变，
            // 但像素几何已经失效（block inlay 把下方文本撑低了）。
            // 本帧读进局部变量；字段本身的清零延到成功收尾（commitResync），
            // 这样中途抛出时它仍然挂着，下一帧会重来（U-M-7）。
            boolean inlayChanged = inlayGeometryDirty;
            // 【U-M-7，2026-10-31】本帧要消费的重算请求先记在**局部变量**里，
            // 真正清零放在成功收尾（见 commitResync）。原来的写法是在进入慢路径正文之前就
            //     forceResync = false;  inlayGeometryDirty = false;
            // —— 一旦后面这 500 行里任何一句抛出，就变成「标志已清、活没干完、戳已标」：
            // 下一帧顶层判据命中 isAt(...) 直接早退，分组号 / glowPadding / 光标尺寸
            // 永久停在不该停的值上，且此后连异常都不再有（不再进慢路径）。
            // 唯一的重试源是下一次光标事件 —— 用户静止查看时永不存在。
            boolean resyncRequested = forceResync;

            VisualPosition vp = editor.getCaretModel().getVisualPosition();
            // 【D2a 2026-11-09】文档戳提前到快速路径判据之前读一次：
            // ① 判据读的就是这一个值（与 [dlag] 打的 stamp 必然同源）；
            // ② 慢路径里原来还会再读一次，提前后全帧只读一次。
            // getModificationStamp 不在 P0-5 的昂贵调用名单上（名单只管
            // getOffset / visualPositionToXY / offsetToXY），不破坏快速路径契约。
            long stamp = editor.getDocument().getModificationStamp();
            if (!forceResync && !fontScaleChanged && !inlayChanged
                    && cameraTrail != null && cameraTrail.isInitialized()
                    && cameraTrail.isAt(vp.line, vp.column, stamp)) {
                // 【多光标补充】主光标没变，但光标集合可能变了（Alt+拖拽新增、
                // 平台合并、Alt+点击移除）。这些情况由 caretAdded/Removed 事件
                // 置 forceResync 兜住 —— 那三个监听器已经实现了。
                //
                // 这里【不能】调 getAllCarets() 检查数量：那会破坏单光标的
                // 快速路径契约（A9b/A9c/A9d 要求这一帧零昂贵调用）。
                // 数量变化一定伴随 caret 事件，事件会先置 forceResync，
                // 下一帧就走不到这里。
                CursorDiag.tickPathTrace(traceId, "fast");
                // 【D2a 2026-11-09】快速路径帧也必须留一行（fast=1），否则数不出
                // 「按键后第几帧 px 才更新」。这里只用已经取到的 vp + stamp，
                // 绝不为了打日志新增 getOffset / visualPositionToXY / offsetToXY。
                if (CursorDiag.enabled()) {
                    CursorDiag.deleteLagFast(traceId, dlagFrame, stamp,
                            vp.line, vp.column);
                }
                success = true;
                return false;
            }

            // 【阶段 D 2026-11-21】N1 / N2 的启用判据：跳变那一刻文档行数是否变化。
            //
            // stamp 在上面已读（每帧一次，P0-5 契约不变）；只有文档真的改过（戳变化）
            // 才读 getLineCount() —— 拖选 / 方向键 / 点击这类纯移动帧零额外调用。
            // getLineCount() 是 O(1) 且不在 P0-5 的昂贵调用名单（名单只管 getOffset /
            // visualPositionToXY / offsetToXY）。本方法整体在 read action 内（readEditor）。
            //
            // 抛异常时 keep changed=false（退回 0.9.165 行为），但不静默：记诊断。
            if (docLineGate.stampChanged(stamp)) {
                try {
                    docLineGate.observe(stamp, editor.getDocument().getLineCount());
                } catch (Throwable t) {
                    // 文档不可读（销毁中 / 特殊实现）：本帧不启用 N1/N2，并把 stamp 记为
                    // 已处理、行数基线失效 —— 否则纯移动帧会每帧重试，或拿失败前的旧基线
                    // 与之后的读数比较（假阳性/假阴性）。
                    docLineGate.skip(stamp);
                    if (!docLineReadWarned) {
                        docLineReadWarned = true;
                        try {
                            // 文案：不是「永久退回」——读取恢复后 gate 会恢复。
                            LOG.warn("neovide-cursor: getLineCount 失败，N1/N2 在该编辑器上"
                                    + "读取恢复前退回 0.9.165（只报一次）", t);
                        } catch (Throwable ignored) {
                            // 卸载期日志工厂不可用：不能反过来连累调用方；诊断通道仍会记录
                        }
                    }
                    swallowedQuietly("docLineGate.getLineCount", t);
                }
            }

            // 【F1-c / 批次3】IME 组合态识别 —— **几何判据**。
            //
            // ============ 为什么要换掉批次2 的判据（F1-b） ============
            //
            // F1-b 的判据是「getOffset() 没变（lastCaretOffset），但 vp.column 变了」。
            // 用户实测反馈这个判据对本 bug **无效** —— 因为水杉输入法组合期间
            // 光标会移动进「拼音音节内部」：offset 和 column **都变了**，
            // 判据的前提根本不成立，于是中间态被当成正常移动画了出去。
            //
            // ============ 为什么几何判据能治它 ============
            //
            // 平台的两个坐标 API 走**不同的换算路径**（已在 IDEA 261 字节码里核实）：
            //
            //   visualPositionToXY(vp)
            //       → EditorCoordinateMapper.visualPositionToXY
            //       → 按 **vp.column（视觉列）** 迭代 fragment，调 Fragment.visualColumnToX
            //
            //   offsetToXY(offset)
            //       → EditorCoordinateMapper.offsetToXY
            //       → 先把 offset 钳进 [0, textLength] 并 alignToCodePointBoundary，
            //         再按 **offset** 迭代 fragment，调 Fragment.offsetToX
            //
            // 正常状态下（vp 确实对应 offset 所在的那个字符边界）两者给出**同一个 x**。
            // 但 IME 组合期间，平台给的 vp 是按「组合串」的临时字符宽度算的，
            // 而组合串（拼音/候选）与最终汉字的宽度不同 —— 于是 vp 对应的视觉列
            // 与 offset 真实所在的字符边界**不是同一个位置**，两个 x 就分岔了，
            // 差值正好是「半个字宽」。这与用户观察到的「卡在『中』的竖笔画上」一致。
            //
            // 因此：**x 不一致 ⇔ 这一帧的 vp 不可信**。这不是猜 vp 是否"合理"，
            // 而是直接检查我们即将画出去的那个点与"按真实 offset 应处的点"是否重合。
            // 这个判据对「offset 和 column 都变了」的中间态同样有效 —— 正是它要解决的。
            //
            // ============ 边界（逐条满足，验证方要专门测） ============
            //   · forceResync 优先：布局变化必须重算，不被本判据拦截
            //   · 首次调用（还没定过位）不得误判：必须正常走完首次定位
            //   · offset 取不到（-1）时判据不介入，退回正常路径
            //   · 正常移动：vp 与 offset 指向同一个字符边界 → x 相等 → 放行
            //   · 连续不一致达到 IME_MAX_SKIP_FRAMES 后强制放行一次（保留冻结上界）
            //
            // 注意：offset 只读一次，供本判据与几何诊断共用（契约 P0-5）。
            // A1 起分支判据不再读它（改读视觉行），但 IME 几何判据仍必须读。
            int caretOffset = -1;
            try {
                caretOffset = editor.getCaretModel().getOffset();
            } catch (Throwable ignored) {
                // 取不到就保持 -1：本判据不介入
            }

            // 【T0-5】耗时埋点起点：必须在快速路径提前返回"之后" ——
            // 否则等于给 125fps 的每帧路径加两次 nanoTime，与本批目标相反。
            //
            // 【位置注意】它必须在几何判据之前开始计时：判据里的 offsetToXY 也是
            // 被计量的换算成本的一部分，漏掉它会让 T0-5 的读数偏乐观。
            long startedNanos = System.nanoTime();

            // vp 的像素坐标：本帧只算这一次，几何判据与后续定位共用同一个 p。
            Point p = editor.visualPositionToXY(vp);

            // 【冻结上界】没有它，一旦几何不一致在正常场景下持续成立
            // （inlay 提示、折叠展开、重排瞬间等），拦截会变成**无限期冻结**。
            // 批次2 的 F1-b 就被验证方实测出这个缺陷：连续 200 帧全被拦、偏差 30px。
            // 这里保留同一个上界：超过即强制放行一次，最坏只是「120ms 后自愈」。
            if (!forceResync
                    && cameraTrail != null
                    && cameraTrail.isInitialized()
                    && caretOffset >= 0
                    && imeSkipFrames < IME_MAX_SKIP_FRAMES) {
                // 只有当两个 API 都成功给出坐标时才做比较；任一抛异常就放行，
                // 绝不让"取不到坐标"变成"永远不重算"。
                boolean midComposition = false;
                // 【U-M-10】上面那次坐标换算的结果在这里留下 x，供诊断复用。
                // 原来日志实参又换算了一次（同一个昂贵调用）：
                //   · 诊断关着也照算（本类点名的三大昂贵调用之一，IME 组合期每帧白做）；
                //   · 那一次求值在 try 之外，一旦抛出就落到外层 catch → 慢路径 return false
                //     —— 一条诊断日志把动画打停。
                int byOffsetX = 0;
                try {
                    Point byOffset = editor.offsetToXY(caretOffset);
                    // 只比较 x：本项目只画竖条光标，横向错位才是本 bug 的表现；
                    // 纵向差异属于换行/软换行重排，交给下方正常路径重算，不在此拦截。
                    //
                    // 【必须先排除虚拟空间】光标越过行尾时（IntelliJ 默认开启 virtual space，
                    // 按 → 键可以把光标推到行尾之后），两个 API **本就应当**给出不同的 x：
                    //   visualPositionToXY → 行尾 x + 空格宽 × 越界列数
                    //   offsetToXY         → 被钳到行尾 offset，返回行尾 x
                    // 这是设计如此，不是中间态。不排除的话，用户每次把光标推到行尾之后，
                    // 覆盖层就会被误判成组合态而冻结 —— 一个比原 bug 更显眼的新缺陷。
                    // 判据见 isInVirtualSpace()：offset 已在该行行尾，
                    // 而 vp.column 超出该行真实存在的字符数。
                    midComposition = byOffset.x != p.x && !isInVirtualSpace(caretOffset, vp);
                    byOffsetX = byOffset.x;
                } catch (Throwable ignored) {
                    // 坐标 API 不可用：不判定为中间态，走正常路径
                }

                if (midComposition) {
                    // 平台给的 vp 与真实插入点的几何位置不一致 ⇒ 组合中间态。
                    // 本帧不重算坐标，也【不更新】lastVisualLine/lastVisualColumn ——
                    // 这样下一帧若几何重新一致，仍能正常重算。
                    imeSkipFrames++;
                    // 【0.9.79 新增诊断】原来这里完全没有输出，用户报「f;f; 掉帧」
                    // 时无法判断是不是本判据在拦截。现在记下来：
                    //   · skip=N  连续跳过第几帧
                    //   · vpX/offX 两个 API 给出的 x 差多少
                    // 如果用户报掉帧时日志出现大量 ime-skip，说明本判据误判；
                    // 若完全没出现，问题在别处（EDT 负载 / 重绘面积）。
                    // 诊断关着时连实参求值都不做（同一文件 geometryWanted 先例）。
                    if (CursorDiag.enabled()) {
                        CursorDiag.imeSkipPicked(imeSkipFrames, p.x, caretOffset, byOffsetX);
                    }
                    CursorDiag.tickPathTrace(traceId, "ime-skip");
                    success = true;
                    return false;
                }
            }
            imeSkipFrames = 0;

            // 【U-M-7】两个标志**不在这里清**：本帧要消费请求已经记进 resyncRequested /
            // inlayChanged，清零挪到成功收尾的 commitResync(...)。中途抛出时它们保持置位，
            // 下一帧会重新走慢路径 —— 这才是本方法注释里一直声称的「下一帧会自动重试」。

            // 多光标：视觉位置缓存下沉到每个 SpringTrail（isAt / markAt）

            // 【T1/T2 光标尺寸】用户设置优先，未设时用 IDEA 默认
            //
            // height：行高 × 高度比例（1.0 = 顶格，用户要求「不能超过顶格」）
            // width ：见下方 resolveCursorWidth（加 cursorWidthPx 分支）
            double lineHeight = editor.getLineHeight();
            double height = lineHeight * Math.max(0.3, Math.min(1.0, cursorHeightRatio));

            // 【P0 修复：光标宽度对齐】
            //
            // 原来直接用 config.cursorWidth(2px)，而 IDEA 原生光标宽度由
            // EditorSettings.getLineCursorWidth() 决定（实测约 5px）。
            //
            // 后果（用户实测反馈"两个光标"）：
            //   · hideNativeCaret=false（保留原生）→ 原生 5px 与覆盖层 2px 叠加，
            //     两条边都露出来
            //   · hideNativeCaret=true（常驻绘制）→ 覆盖层比用户惯用光标细
            //
            // 策略见本类静态方法 resolveCursorWidth（刻意放在 UI 层而不放 core/NeovideConfig：
            // D0 门禁把 core/NeovideConfig.java 冻结了，任何改动都会让 D0 变红）：
            //   常驻绘制 → 用 config 值（用户可调）
            //   保留原生 → 跟随真实宽度（否则叠加错位）
            //   读不到   → 回退 config 值（不能因为取不到就让功能失效）
            // 【宽度来源：必须用 EditorUtil.getDefaultCaretWidth()】
            //
            // 用户实测（2026-10-24）：「关闭隐藏原生发现我们绘制出来的
            // 还是不和 idea 的一样（2px 5px），怀疑我设置成了粗光标」。
            //
            // 根因：EditorSettings.getLineCursorWidth() 返回的是【相对倍率】
            // （IDEA 默认 1，用户设「粗」时 2 或 3），不是像素。
            // 直接当像素用 → 用户设成粗光标时，我们画出 2px 而 IDEA 画 10px。
            //
            // ==================== 0.9.74：删掉被覆盖的死代码 ====================
            //
            // 【审查发现】这里原本有约 25 行代码去读 IDEA 的原生光标宽度
            // （EditorUtil.getDefaultCaretWidth + getLineCursorWidth 兜底），
            // 再交给 resolveCursorWidth() 做决策 —— 然后**下一行无条件覆盖它**：
            //
            //     double width = resolveCursorWidth(...);   // ← 算出来的值
            //     width = Math.max(1.0, Math.min(5.0, cursorWidthPx));  // ← 立刻丢掉
            //
            // 后果有两条：
            //   · 每次 refreshTarget 白做两次 EditorUtil 调用 + 两次 try/catch；
            //   · 那 25 行注释详细解释了「为什么要跟随 IDEA 宽度」，
            //     而实际行为是「完全不跟随」——**注释与行为相反**，误导后来者。
            //
            // 【为什么现在确实是「不跟随」】0.9.59 用户明确要求：
            // 「宽度最大 5px 应该是 idea 原光标宽度…记住是静止的时候也这么大」，
            // 并取消了「0 = 跟随 IDEA」这一档。所以宽度就是纯用户设置。
            //
            // 【保留 resolveCursorWidth 静态方法】探针 VWidth 在直接调它验证
            // 它的决策逻辑（那是纯函数、有测试价值），但生产路径不再使用。
            // 这是**明确记录的技术债**，不是遗漏。
            double width = Math.max(1.0, Math.min(5.0, cursorWidthPx));

            // ==================== 多光标：逐 Caret 更新 ====================
            //
            // 【与单光标版本的关键差异】
            // 1. 字符移动量必须【逐光标独立】—— 每个 Caret 有独立 offset。
            //    若共用一份，光标 A 的读数会与 B 交错，算出荒谬的移动量。
            //    注意：<b>当前短跳 / 跨行的分类判据是视觉行，不是 offset 差</b>
            //    （见下方 A1 说明；旧的 |offset 差| 比 typingMaxChars 已删除）。
            // 2. 新光标从【离原点最近】的已初始化光标起飞（{@link #nearestInitializedTrail}
            //    的稳定排序口径；新光标此刻还没有目标点，所以是近似距离，不是「离新光标最近」），
            //    而不是遍历顺序的前一个（上游做法，Alt+散点选会从远处飞入）。
            // 3. 缓存键复用 hasCaretChanged() —— 见该方法的 IME 与时序说明。

            // 【BUG-007】诊断：这个 stamp 本来就要读，顺手判定「第一次改文档」
            // 【D2a 2026-11-09】stamp 已在快速路径判据之前读过（同帧同一个值）。
            CursorDiag.noteStampTrace(traceId, stamp);
            frameSeq++;
            boolean branchDiagWanted = CursorDiag.branchTraceWanted(frameSeq);
            int branchSlopeTicks = branchDiagWanted ? readSlopeTicksForDiag() : -1;

            CaretModel caretModel = editor.getCaretModel();
            List<Caret> carets = caretModel.getAllCarets();
            Caret primaryCaret = caretModel.getPrimaryCaret();

            // 【多光标 / 块选区的识别 —— 261 平台契约（2026-11-02 核实）】
            //
            // 旧注释写的是「块选区只产生 1 个 Caret」——那是更早的平台模型。
            // 261 的 {@code SelectionModelImpl.getBlockSelectionStarts()} 直接遍历
            // {@code getAllCarets()}，返回数组长度 = caret 数，每项是该 caret 的
            // selectionStart。因此：
            //   · {@code bs.length > 1} 的真实含义是「<b>光标数 &gt; 1</b>」，
            //     普通多光标（Alt+点击）也会命中；
            //   · {@code blockStarts[i]} 与 {@code carets.get(i)} 是同一个光标。
            // key 的选择见下方循环里的「2026-11-02 根因修复」。
            int[] blockStarts = null;
            int[] blockEnds = null;
            try {
                // SelectionModel 没有 hasBlockSelection()；
                // 无选区/单光标时返回空数组（不是 null）。直接取即可。
                SelectionModel sel = editor.getSelectionModel();
                int[] bs = sel.getBlockSelectionStarts();
                if (bs != null && bs.length > 1) {
                    blockStarts = bs;
                    blockEnds = sel.getBlockSelectionEnds();
                }
            } catch (Throwable ignored) {
                // 取不到就当单光标
            }

            // 【槽位数与「多光标」判据 —— 2026-11-02 审查 M-1】
            //
            // 不能用「blockStarts 是否取到」当多光标判据：getSelectionModel() 或
            // getBlockSelectionStarts() 抛异常时 blockStarts 为 null，而 getAllCarets()
            // 仍可能返回 N>1 —— 旧写法会把 N 个光标当单光标处理（startFrom 打开、
            // charsMoved 改逐光标、动画档位变化），手感静默变化且零日志。
            //
            // 平台契约：261 的 starts 数组长度 == caret 数；只有旧平台会出现
            // 「starts 比 caret 多」（1 caret + N 行）。因此：
            //   count = max(caret 数, starts 数)，截断到 MAX_TRAILS
            //   perLineStarts = starts 比 caret 多（决定是否走行号 key 的旧模型）
            int blockCount = (blockStarts == null) ? 0 : blockStarts.length;
            boolean perLineStarts = blockCount > carets.size();
            int count = trailSlotCount(perLineStarts, blockCount, carets.size());
            boolean multiCaret = count > 1;

            // 【块选区 = 每行一条独立的线，不是整块矩形】
            //
            // 已查阅 VS Code 版 neovide-cursor 源码（30d98f9b2/Neovide-Cursor）：
            //   const els = document.querySelectorAll(".monaco-editor .cursor");
            //   els.forEach((el) => {
            //       const inst = createNeovideCursor({ canvas });
            //       inst.updateSize(r.width, r.height);   // ← 单个光标尺寸
            //       this.cursors.set(id, { instance: inst, target: el });
            //   });
            // 也就是说：**每个 DOM 光标一个独立实例，尺寸是单个光标**。
            // 6 行 = 6 条独立的线，回退到 1 行就只剩 1 条。
            //
            // 中途我曾改成「整块一个矩形」—— 那是错的：
            //   · 多光标一开变成一整块矩形，不是线
            //   · 从 6 行退回 1 行不会坍缩（仍是 6 行高度的矩形）
            // 已恢复为「每行一条线」。
            //
            // 第二轮的「前三个慢后三个快」是 startFrom 造成的（已修：块选区不 startFrom）。
            //
            // 【NPE 防守】blockStarts 在 try/catch 里可能停在 null（getSelectionModel()
            // 返回 null 或 getBlockSelectionStarts() 抛异常）。上面的 blockCount 已统一
            // 折算成 0，任何地方都不再直接解引用它。
            boolean changed = count != activeTrails.size();

            // 【U-M-8】块选区槽位缓存：退出块选区、或行数变化时清空
            // （槽位↔行的对应关系已变，沿用旧 key 会错位）。
            if (!multiCaret) {
                prevBlockCount = -1;
            } else if (count != prevBlockCount) {
                java.util.Arrays.fill(prevBlockKeys, null);
                prevBlockCount = count;
            }

            activeTrails.clear();
            // 【2026-11-10】吸附分支已删；focusSnap 现在只管强制活跃档
            // （wantsActiveTier），由 tick() 在 refreshTarget() 之后无条件 endFrame()。
            for (int i = 0; i < count; i++) {
                // 【历史：2026-10-24 用 offset 当 key 会随中文输入抖动】
                //
                // 用户实测（2026-10-24）：「多光标不支持中文，表现为最后一行输出、
                // 其他不动，按 tab 时候感觉光标要重定位」。
                //
                // 根因：第一版用 blockStarts[i]（offset）当 key。输入中文后
                // 每一行的 offset 都会变（多了一个字符），key 随之变化 →
                // 被当成「新光标」→ 每帧重建 SpringTrail →
                //   · 旧拖尾被丢弃（其他行"不动"）
                //   · 新拖尾走 startFrom（"重定位"的观感）
                //   · 只有最后一行（offset 恰好没变或重建后位置对）看起来正常
                //
                // 当时改成了「行号」key —— 行内编辑不变，确实治好了 offset 抖动；
                // 但它引入了「两个 caret 同行就塌成一个 key」的新问题，
                // 所以 2026-11-02 又改成 caret 身份（见下一段）。
                // ==================== 【2026-11-02 根因修复：key 必须按 caret 身份】====================
                //
                // 平台契约：{@code SelectionModel.getBlockSelectionStarts()} 的数组长度
                // = **caret 数**，每项是该 caret 的 selectionStart（261 的
                // {@code SelectionModelImpl} 字节码就是遍历 {@code getAllCarets()}）。
                // 所以槽位 i 就是 {@code carets.get(i)}，与块选区「第几行」无关。
                //
                // 旧实现把「行号」当 key（{@link #blockTrailKey}）。只要**两个 caret
                // 落在同一行**，key 就塌成一个：
                //   · 两个槽位共用同一条 SpringTrail → 先处理的槽位抢走它，
                //     另一行没有 trail → 该行光标消失（用户现象 A）；
                //   · 共享 trail 每帧被两个槽位先后 setTarget 到两个不同位置 →
                //     maxOffset 永不收敛、lastMoveNanos 每帧刷新 → 卡住 + 辉光常亮（现象 B/C）。
                //
                // 同一行出现两个 caret 不是异常，而是平台正常行为：
                // virtual space 关闭时（本机默认），行尾按 → 会把 caret 移到**下一行行首**
                // （{@code CaretImpl.moveCaretRelatively}），于是最短的行先回绕、
                // 与下一行原光标同行。
                //
                // 修法：用 caret 对象本身当 key —— 唯一、跨帧稳定（Caret 不重写
                // equals/hashCode，HashMap 天然按引用判等），且中文编辑导致 offset 变化
                // 时 key 也不变（这正是当年行号 key 想解决的问题，对象身份同样解决）。
                //
                // 【平台假设，换实现要复核】① 261 的 CaretImpl（及父类 UserDataHolderBase）
                // 未重写 equals/hashCode；② 平台按 myCarets 列表顺序复用 Caret 对象
                // （setCaretsAndSelections 逐项复用），所以「对象身份 ↔ 槽位」在同一次
                // 拖拽内稳定。若将来某动作以不同顺序重设 carets，trail 会跟着对象迁移
                // （表现为一次跨行扫动）——当前 261 没有这种路径。
                Object key;
                Caret slotCaret = (i < carets.size()) ? carets.get(i) : null;
                if (slotCaret != null) {
                    key = slotCaret;
                    // 旧平台兜底（1 caret + N 行 starts）留下的槽位 key 一并清掉，
                    // 防止它在将来某帧行号查询失败时复活。
                    if (i < prevBlockKeys.length) {
                        prevBlockKeys[i] = null;
                    }
                } else {
                    // 【仅旧平台兜底】走到这里必然满足「starts 数组比 caret 多」
                    // （slotCaret == null ⇒ i ≥ carets.size()，而 count 取的是
                    // max(caret 数, starts 数)）。也就是说该平台真的按「行」返回
                    // block selection starts。保留原来的行号 key 逻辑，行为与修复前一致。
                    int lineNo = -1;
                    try {
                        lineNo = editor.getDocument().getLineNumber(blockStarts[i]);
                    } catch (Throwable t) {
                        // 【U-M-8】原来这里是空 catch：行号查询失败被完全吞掉，
                        // 且 key 退化成 offset → 下一帧行号恢复后 key 又变回行号 key，
                        // trails.get() 未命中 → 每帧重建 SpringTrail。
                        swallowedQuietly("块选区行号", t);
                    }
                    Object prev = (i < prevBlockKeys.length) ? prevBlockKeys[i] : null;
                    key = resolveBlockKey(lineNo, blockStarts[i], prev);
                    if (i < prevBlockKeys.length) {
                        prevBlockKeys[i] = key;
                    }
                }
                SpringTrail trail = trails.get(key);
                if (trail == null) {
                    trail = new SpringTrail(config);
                    trail.setCrossShapeExperiment(crossShapeExperiment);
            trail.setLeadingSnap(leadingSnap);
                    // 【块选区不做出场动画，直接各自吸附】
                    //
                    // 用户反馈：「第一行拖尾长，最后一行短」。
                    //
                    // 根因：块选区第一版让所有新光标都 startFrom(最近的光标)，
                    // 而 startFrom 是「复制源的当前形状」—— 源在 (x0,y0)、
                    // 新光标在 (x0,y1)，复制过来的四角相对自己目标点是错的，
                    // 于是各行的初始拖尾长度不一致（第一行先建、状态最新，
                    // 后面几个复制到的是"陈旧形状"）。
                    //
                    // 正确做法：块选区的每行光标是【同时出现】的，
                    // 不该有先来后到。让它们各自吸附到目标位置即可。
                    //
                    // 【2026-11-02 注释修正】261 契约下 multiCaret 就是「光标数 > 1」，
                    // 所以列选与 Alt+点击的多光标新光标**都不走** startFrom（各自吸附）。
                    // 只有「单槽位且它还没有自己的 trail」（例如块选区塌缩回 1 个光标）
                    // 才复制最近一条已初始化 trail 的形状，避免新 trail 从 (0,0) 飞入。
                    if (!multiCaret) {
                        SpringTrail source = nearestInitializedTrail(trails);
                        if (source != null) {
                            trail.startFrom(source);
                        }
                    }
                    trails.put(key, trail);
                    changed = true;
                }
                trail.lastSeenFrame = frameSeq;
                activeTrails.add(trail);

                // 定位：每个槽位都用自己的 caret 的活动端（单光标也走这一支）。
                int caretOff;
                VisualPosition cvp;
                int blockLine = -1;

                if (slotCaret != null) {
                    // 【2026-11-02】多光标 / 块选区的每个槽位都对应一个真实 caret：
                    // 目标点就取该 caret 自己的活动端。
                    //
                    // 不再用 blockStarts/blockEnds +「主光标方向」猜整组位置，原因有二：
                    //   ① 同一行有多个 caret 时，这个启发式无法区分槽位（旧版直接共享 key）；
                    //   ② 向左扩选时 selectionEnd 是锚点、不是活动端，光标会落在错的一侧。
                    // caret.getVisualPosition() / getOffset() 本身就是活动端 ——
                    // 与修复前单光标 `else` 分支的语义逐字段相同（2026-10-24 日志已证实）。
                    cvp = slotCaret.getVisualPosition();
                    caretOff = slotCaret.getOffset();
                    blockLine = cvp.line;
                    if (CursorDiag.shouldSample(frameSeq)) {
                        VisualPosition dLead = null;
                        try {
                            dLead = slotCaret.getLeadSelectionPosition();
                        } catch (Throwable ignored) { }
                        CursorDiag.caretFollow(multiCaret ? "multi" : "single",
                                slotCaret.hasSelection(), fmtVp(cvp), fmtVp(dLead), "VP");
                        // 【L-3，审查】保留块选区的数组原值诊断：261 的块选区也走这一支，
                        // 否则现场只剩 [caret] multi，少了一组 offset 对照。
                        if (multiCaret && i == 0) {
                            CursorDiag.blockArrays(blockCount,
                                    head(blockStarts), head(blockEnds));
                        }
                    }
                } else {
                    // 【仅旧平台兜底】block selection starts 比 caret 多（1 caret + N 行）。
                    // 保留修复前的行号/方向启发式，行为与当时一致。
                    //
                    // 与 VS Code 一致（查过源码：每个 DOM .cursor 一个实例，
                    // 尺寸是单个光标）。这里取该行选区起点的像素坐标，
                    // 尺寸用单字符 (width, height) —— 不合并成整块。
                    //
                    // 块选区是个矩形：blockStarts[] = 固定左边界，
                    // blockEnds[] = 活动右边界。向左扩时活动的变成左边界，
                    // 所以必须按方向选。
                    int blockChosenOffset;
                    boolean useEnd = true;
                    try {
                        Caret pc = editor.getCaretModel().getPrimaryCaret();
                        if (pc != null && pc.hasSelection()) {
                            useEnd = pc.getOffset() >= pc.getLeadSelectionOffset();
                        }
                    } catch (Throwable ignored) {
                        useEnd = true;
                    }
                    blockChosenOffset = (useEnd && blockEnds != null && i < blockEnds.length)
                            ? blockEnds[i]
                            : blockStarts[i];
                    caretOff = blockChosenOffset;
                    try {
                        blockLine = editor.getDocument().getLineNumber(blockStarts[i]);
                        cvp = editor.offsetToVisualPosition(caretOff);
                    } catch (Throwable t) {
                        // 【U-M-8 顺带】与 key 那处同一个纪律：吞了要留痕（原来零日志）。
                        swallowedQuietly("块选区行号(视觉位置)", t);
                        cvp = editor.getCaretModel().getVisualPosition();
                    }
                    if (CursorDiag.shouldSample(frameSeq) && i == 0) {
                        CursorDiag.blockArrays(blockStarts.length,
                                head(blockStarts), head(blockEnds));
                        Caret pc = editor.getCaretModel().getPrimaryCaret();
                        if (pc != null) {
                            CursorDiag.blockPick(pc.getOffset(), pc.getLeadSelectionOffset(),
                                    useEnd ? "ENDS" : "STARTS", blockChosenOffset);
                        }
                    }
                }
                trail.currentLine = (multiCaret && blockLine >= 0) ? blockLine : cvp.line;

                // 快速路径：视觉位置 + 文档修改戳都没变就跳过坐标换算。
                // resync / forceResync 时强制重算全部光标。
                //
                // 【字号变化也必须算进来】Ctrl+滚轮缩放时 line/column/stamp 全不变，
                // 但行高变了 —— cp.y 与 height 都得重算。详见 fontScaleChanged 的说明。
                // 【inlayChanged 必须在这里出现】逐光标的这道门与顶层早退是两道独立判据：
                // 只绕开顶层、不带上这一条时，isAt(line, column, stamp) 仍会判定
                // 「这个光标没动」，像素坐标根本不会重算（VInlay 的 I-1 就是这么红的）。
                boolean needsUpdate = resyncRequested
                        || fontScaleChanged
                        || inlayChanged
                        || !trail.isInitialized()
                        || !trail.isAt(cvp.line, cvp.column, stamp)
                        // 【BUG-016-2】上一帧文档刚改过：像素可能是旧的，强制复查一次
                        || recheckThisFrame.contains(trail);

                if (needsUpdate) {
                    // 【A1 2026-11-06】分支判据必须在 markAt 覆盖 lastLine 之前读取：
                    // 上一帧视觉行 + 本帧视觉行共同决定 SHORT / CROSS。
                    int previousVisualLine = trail.lastVisualLine();
                    boolean wasInitialized = trail.isInitialized();
                    int branchPrevLine = branchDiagWanted
                            ? previousVisualLine : Integer.MIN_VALUE;
                    double branchPrevCenterX = branchDiagWanted ? trail.centerX : 0.0;
                    double branchPrevCenterY = branchDiagWanted ? trail.centerY : 0.0;
                    // 新 trail 首帧只 snapToTarget，不会执行 jump()，不能产出伪 branch。
                    boolean branchWasInitialized = !branchDiagWanted || wasInitialized;
                    long stampBefore = trail.lastStamp();
                    // 【阶段 D 2026-11-21】recheck 纠正帧的判定：视觉位置/戳都没变，
                    // 只是像素被平台晚一帧纠正 —— 这才是「同一个跳变的第二次 setTarget」。
                    // 若视觉位置变了（方向键/拖选），那是新跳变，N1 判据不继承。
                    boolean sameVpAndStamp = trail.isAt(cvp.line, cvp.column, stamp);
                    Point cp = editor.visualPositionToXY(cvp);
                    trail.markAt(cvp.line, cvp.column, stamp);
                    if (recheckThisFrame.contains(trail) && sameVpAndStamp) {
                        recheckCorrectionThisFrame.add(trail);
                    }
                    // 【U-M-7 守门】探针在「戳已标、目标几何还没算」的这一刻注入一次异常。
                    // 生产环境恒为 null，代价只是一次静态字段读。
                    Runnable markHook = afterMarkHookForProbe;
                    if (markHook != null) {
                        markHook.run();
                    }

                    // 【A1 2026-11-06】统一分支判据：同一屏幕视觉行 → SHORT(0)，
                    // 视觉行变化 → CROSS(Integer.MAX_VALUE)。单光标与多光标共用。
                    //
                    // 旧判据已删除：单光标用 |offset 差| 比 typingMaxChars，
                    // 多光标恒传 -1 走 16px 像素兜底。320 条实机日志里，
                    // 单光标 24 条无 反例；多光标 93/100 的 CROSS 是同一视觉行被误判
                    // （其中 49 条只是 dx=17px 刚过 16px 阈值）。
                    //
                    // 每个 trail 用自己的上一帧视觉行，不共享 0/MAX ——
                    // 同一帧里一个光标真实换行、另一个同行时，只有换行者走 CROSS。
                    int semanticChars = SpringTrail.semanticCharsMoved(
                            wasInitialized, previousVisualLine, cvp.line);
                    trail.applyCharsMoved(semanticChars);

                    // 【每个光标都是单字符尺寸的线】（与 VS Code 一致）
                    //
                    // 曾改成整块包围盒 → 多光标变成一整块矩形、退回 1 行不坍缩。
                    // 恢复为每行一条线。
                    // 【垂直锚点必须用整行高的中心，不能用光标自身高度的中心】
                    //
                    // 用户实测（0.9.61）：「光标长度变小后不在中间，很怪，
                    // 不是上下缩减的」。
                    //
                    // 原本写的是 cy = cp.y + height / 2.0。height 缩小后这个中心
                    // 跟着往上跑，而 cp.y（行顶）不动 —— 于是四角算出来的矩形
                    // 上边界恒在 cp.y、下边界随高度上移，看起来就是
                    // 「顶在行首、从下往上被砍掉」，不是以行中线对称收缩。
                    //
                    // 正确锚点：整行的垂直中心 cp.y + lineHeight / 2.0。
                    // 这样 height 变化时上下各让一半，视觉上是「从中间往两头缩」。
                    // 水平方向仍锚在 cp.x（左边缘），与 IDEA 原生光标对齐
                    // —— 宽度缩小时靠左，这是正确的，不能改成居中。
                    double cx = cp.x + width / 2.0;
                    double cy = cp.y + lineHeight / 2.0;
                    double w = width;
                    double h = height;
                    // 【BUG-007】诊断：只在追踪窗口内多付一次 offsetToXY，
                    // 用来判定「两个坐标 API 分岔了半个字符」这件事是否真的发生。
                    if (CursorDiag.geometryWanted(traceId)) {
                        int offsetX = Integer.MIN_VALUE;
                        try {
                            offsetX = editor.offsetToXY(caretOff).x;
                        } catch (Throwable ignored) {
                            // 取不到就记 ?（不影响判定，只是少一个对照值）
                        }
                        CursorDiag.geometryTrace(traceId, cvp.line, cvp.column, cp.x, cp.y,
                                (float) lineHeight, offsetX, cx, cy, w, h);
                    }
                    // 【2026-11-10】焦点归位的吸附分支已删（只删吸附，见 FocusSnapState
                    // 类注释）；目标变化恒走正常动画路径。
                    boolean targetChanged = trail.setTarget(cx, cy, w, h);
                    if (targetChanged) {
                        // 【0.9.126】逐 trail 记录最后一次移动：辉光保持期从这里起算，
                        // 而不是从「拖尾收拢」起算（那是 0.9.125「停下才暗」的根因）。
                        glowStates.computeIfAbsent(trail, k -> new GlowState()).lastMoveNanos = now;
                        changed = true;
                        if (branchDiagWanted && branchWasInitialized) {
                            noteBranchDecision(traceId, trail, frameSeq, i, multiCaret, cvp,
                                    cx - branchPrevCenterX, cy - branchPrevCenterY,
                                    w, h, semanticChars, branchPrevLine,
                                    branchSlopeTicks, crossShapeExperiment);
                        }
                    }
                    // 【D2a 2026-11-09】慢路径证据：px 是本帧 visualPositionToXY
                    // 的真实返回值（复用上面已算好的 cp，不新增调用），
                    // dest 是本帧真正喂给拖尾的目标中心。recheck=1 表示本帧是
                    // 被 recheckThisFrame 强制拉进慢路径的（BUG-016-2 的补帧机制）。
                    if (CursorDiag.enabled()) {
                        CursorDiag.deleteLagSlow(traceId, dlagFrame, stamp,
                                cvp.line, cvp.column, cp.x, cp.y,
                                recheckThisFrame.contains(trail), cx, cy);
                    }
                    // 【BUG-016-2】本帧的像素是在文档刚改过之后读的：平台布局可能
                    // 晚一帧，visualPositionToXY 仍返回旧坐标。本帧照常记账，
                    // 下一帧强制再走一次慢路径把目标点纠正过来。
                    if (stampBefore != stamp) {
                        recheckNextFrame.add(trail);
                    }
                } else {
                    // 目标没变，不会执行 jump；这里只把四角的上次移动量清零。
                    // A1：用 0（同一视觉行 / 短跳语义）而不是 -1（旧的像素兜底），
                    // 保证「16px 像素阈值」不再有任何可达路径。
                    trail.applyCharsMoved(0);
                    // 【D2a 2026-11-09】逐光标的快速路径同样留一行（fast=1、px=-,-）。
                    // 本分支没有坐标换算，正是「没更新」要抓的帧。
                    if (CursorDiag.enabled()) {
                        CursorDiag.deleteLagFast(traceId, dlagFrame, stamp,
                                cvp.line, cvp.column);
                    }
                }

                // 主光标的那份用于残影 / 日志 / 探针（保持旧语义）。
                //
                // 【2026-11-02】key 变成 caret 身份后，直接按「是不是主光标的 key」判定；
                // 旧平台兜底（slotCaret == null）仍沿用原来的「块选区取第 0 个」规则。
                if (slotCaret != null) {
                    if (primaryCaret == null || key == primaryCaret) {
                        cameraTrail = trail;
                    }
                } else if (i == 0) {
                    // 旧平台兜底没有 caret 身份可比：沿用「取第 0 个当代表」。
                    cameraTrail = trail;
                }
            }

            // 【帧号标记-清除：无条件执行】
            //
            // 第一版写成 `if (trails.size() > activeTrails.size())` —— 有缺陷：
            //   · 平台合并光标时一增一减、数量不变 → 永远不进清理分支
            //   · 块选区行数不变但内容换了 → 同样不进
            // 现在无条件跑：代价是一次 O(n) 遍历（n ≤ 64），
            // 换来的是「死条目一定被清」。
            int beforeSize = trails.size();
            trails.entrySet().removeIf(e -> e.getValue().lastSeenFrame != frameSeq);
            if (trails.size() != beforeSize) {
                changed = true;
            }

            // 【M-4，2026-11-02 审查】cameraTrail 必须指向本帧真实存在的 trail。
            //
            // 触发场景：Alt+拖拽列选超过 MAX_TRAILS(64) 行时，平台会把主光标设为
            // 新建的那个 caret（排序列表的最后一项），它的下标 ≥ 64、不在本帧槽位内。
            // 于是 `key == primaryCaret` 永不成立，cameraTrail 停在上一个 lead 的
            // 旧 trail 上：残影锚点偏一行，且顶层快速路径永远不命中（每帧全量慢路径）。
            // 旧实现用 `i == 0` 无条件赋值，至少保证它有效 —— 这里把这条保证补回来。
            if (!activeTrails.isEmpty()
                    && (cameraTrail == null || !activeTrails.contains(cameraTrail))) {
                cameraTrail = activeTrails.get(0);
            }

            if (activeTrails.isEmpty()) {
                logSlowRefresh(startedNanos, false);
                // 没有任何拖尾 = 本帧的工作已经做完，可以消费请求了。
                commitResync(resyncRequested, inlayChanged);
                success = true;
                return false;
            }

            // 【视觉分组：相邻行归为一组】
            //
            // 用户需求：「假如 123 行是在一起的，5 行独立一个，这样可以避免串扰」。
            //
            // 同组内共用一个辉光强度（取组内最大），组间互不影响。
            // 这样相邻行的辉光不会被"拆成几个独立光晕"，而是呈现为一个整体。
            int n = activeTrails.size();
            int[] lines = new int[n];
            for (int i = 0; i < n; i++) {
                lines[i] = activeTrails.get(i).currentLine;
            }
            int[] groups = groupAdjacentLines(lines);
            for (int i = 0; i < n; i++) {
                activeTrails.get(i).groupId = groups[i];
            }

            // 辉光半径与重绘余量随光标尺寸同步更新
            //
            // 【审查修正】这里原本写成「仅当宽高变化时更新」——那是错的。
            // refreshGlowPadding()（面板改 shadowBlurFactor 后调用）读的是
            // cursorWidth/cursorHeight 这两个字段；若只在新旧不同时才赋值，
            // 首次或某些路径下它们可能还是旧值，导致 glowPadding 不刷新。
            // 实测后果：shadowBlurFactor 0.2→0.6 时 glowPadding 应为 24，实际停在 4。
            // 无条件更新，代价只是两次赋值。
            cursorWidth = width;
            cursorHeight = height;
            panel.updateGlowRadius(width, height);
            glowPadding = (int) Math.ceil(panel.getGlowWidth()) + 4;

            // 【U-M-7】走到这里才算「这一帧的活干完了」—— 只有此刻才允许消费重算请求。
            // 中途抛出（见下方 catch）时两个标志保持置位，下一帧会重新走慢路径。
            commitResync(resyncRequested, inlayChanged);
            logSlowRefresh(startedNanos, changed);
            success = true;
            return changed;

        } catch (Throwable t) {
            // 【0.9.73：不能静默吞掉 —— 否则拖尾永久冻结且零线索】
            //
            // 原实现只有一行注释「编辑器正在销毁或重绘中：本次跳过，下一帧会自动重试」。
            // 问题在于它假设异常是**暂时性**的。但这段包住了整个 500 行方法体，
            // 含 carets.get(i) / activeTrails.get(i) 这类索引访问 ——
            // 一旦出现**确定性**异常（例如某个 Caret 被回收后仍在列表里），
            // 每一帧都会在同一处炸，于是：
            //   · 拖尾永久冻结在最后位置
            //   · 日志里一个字都没有
            //   · 用户报「光标不动了」，我无从下手
            //
            // 现在：首次异常打 warn，之后按 1000 帧限流打一次（避免刷爆日志）。
            // 同时计数，供诊断日志与探针观察。
            refreshFailureCount++;
            // 【U-M-4】原来这里的判据是 `refreshFailureCount == 1 || refreshFrameGap >= FAILURE_LOG_EVERY`，
            // 而 refreshFrameGap 全仓没有一处 +1 —— 恒为 0，`>= 1000` 恒假。
            // 于是「每 1000 次再报一次」的意图从未生效，确定性异常时只看得见第一行。
            // 现在改成按失败计数取模，判据抽成 shouldLogFailure（runTick 的 catch 共用）。
            if (shouldLogFailure(refreshFailureCount)) {
                LOG.warn("neovide-cursor: refreshTarget 抛异常（累计 "
                        + refreshFailureCount + " 次）；若是确定性异常拖尾会永久冻结",
                        t);
            }
            return false;
        } finally {
            // 任何一次「没抛异常」的返回都算成功 —— 包括快速路径 / IME skip / 无拖尾
            // 这三条早退分支（它们原来都不归零，见方法开头的 MEDIUM-2 说明）。
            if (success) {
                refreshFailureCount = 0;
            }
        }
    }

    /**
     * 失败日志节流判据：首次必打，之后每 {@link #FAILURE_LOG_EVERY} 次再打一次。
     *
     * <p><b>为什么单独成一个方法</b>（而不是在两处 catch 里各写一遍取模）：
     * <ul>
     *   <li>纪律四-J 判据 2「同一语义存在于两处 → 先统一」——{@code refreshTarget} 与
     *       {@code runTick} 两处失败限流必须同节奏，否则排查时无法用「日志间隔」推断失败率；</li>
     *   <li>探针能直接调用生产判据做行为断言（{@code VReviewFixes} 的 A-1），
     *       而不是去源码里搜 token —— 后者正是 U-M-4 之所以能长期躲过门禁的原因。</li>
     * </ul>
     *
     * <p>为什么是 {@code % N == 1} 而不是 {@code % N == 0}：第 1 次由单独的 {@code == 1}
     * 命中，取模分支要从 1001 起才与首次同节奏；写成 {@code == 0} 会让第 1000 次
     * （与首发相隔 999 次）提前触发，间隔不一致。
     *
     * @param failureCount 累计失败次数（从 1 开始）
     */
    static boolean shouldLogFailure(long failureCount) {
        return failureCount == 1 || failureCount % FAILURE_LOG_EVERY == 1;
    }

    /**
     * 把异常交给诊断通道记录，但**绝不让诊断通道自己再抛**。
     *
     * <p><b>为什么需要这一层</b>（L-5）：{@code CursorDiag.swallowed} → {@code emit}，
     * 而 {@code emit} 里的 {@code LOG.info(...)} 不设防（整条链只有「开文件」那一步有 try）；
     * {@code PrintWriter} 自身会吞 {@code IOException}，但日志工厂在 IDE shutdown /
     * 被摘掉时 {@code LOG.info} 会抛。而本方法的调用点全在平台回调
     * （{@code CaretListener} 多播器）与 catch 块里 —— 在那里再抛一次，
     * 就等于把「恢复路径」变成了新的异常源，正是这批 try 要堵的那条路。
     *
     * <p>与 {@code RenderScheduler} 的「catch 体必须自己也不抛」是同一条原则。
     *
     * @param where 调用点标识（诊断文件里用于定位）
     */
    private static void swallowedQuietly(String where, Throwable t) {
        try {
            CursorDiag.swallowed(where, t);
        } catch (Throwable ignored) {
            // 诊断通道自身不可用：不能反过来连累调用方。
        }
    }

    /** refreshTarget 连续失败次数（诊断用；任何一次成功都会归零） */
    private long refreshFailureCount;

    /** tick 连续失败次数（U-M-25；tick 成功一次即归零，与 {@link #refreshFailureCount} 同语义） */
    private long tickFailureCount;

    /**
     * {@link RenderScheduler#dispatchDue()} 对该 animator 投递失败（invokeLater 抛）的次数。
     *
     * <p><b>U-M-5</b>：原来那里每次都无条件 {@code LOG.warn}，B 反复抛时约 1000 行/秒进 idea.log。
     * 计数放在 animator 身上而不是调度器的 Map 里：后者会随编辑器开合无界增长
     * （see U-M-13 同类事故）。
     *
     * <p><b>成功投递一次即归零</b>（M-2）—— 与 {@link #refreshFailureCount} / {@link #tickFailureCount}
     * 的「连续失败」语义一致。否则偶发失败会在第 2..1000 次被静默掉。
     */
    long invokeLaterFailureCount;

    /** 失败日志限流间隔（次） */
    private static final int FAILURE_LOG_EVERY = 1000;

    /**
     * 找「像素距离最近、且已初始化」的拖尾，作为新光标的起飞源。
     *
     * <p><b>为什么不照抄上游</b>：上游用 {@code previous}（遍历顺序的前一个）。
     * Alt+向下拖列选时 carets 按 offset 排序，碰巧正确；但 <b>Alt+点击散点选</b> 时，
     * 新光标会从「offset 更小的任意光标」复制形状 —— 视觉上是「从别处飞来」。
     *
     * <p>按像素距离选源能让新光标<b>从空间上最近的邻居滑出</b>，符合直觉。
     *
     * @param self  新光标（尚未放入 trails）
     * @param carets 全部 caret（用于取新光标自己的目标位置）
     * @param map   已存在的拖尾
     * @return 最近的已初始化拖尾；没有就返回 null（调用方会走首次吸附）
     */
    private SpringTrail nearestInitializedTrail(Map<Object, SpringTrail> map) {
        SpringTrail best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (SpringTrail candidate : map.values()) {
            if (!candidate.isInitialized()) {
                continue;
            }
            // 距离用「离原点最近」代替「离新光标最近」：
            // 新光标此刻还没有目标点，用已有拖尾的中心距原点距离做稳定排序即可
            // （列选时各光标纵向排列，取首个已初始化拖尾的效果等价）。
            double distSq = candidate.centerX * candidate.centerX
                    + candidate.centerY * candidate.centerY;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * 光标是否停在「虚拟空间」里（即行尾之后）。
     *
     * <p><b>为什么这个排除是必需的</b>：IntelliJ 默认开启 virtual space，
     * 用户按 → 键可以把光标推到行尾<b>之后</b>。此时平台的两个坐标 API
     * <b>本来就应当给出不同的 x</b>：
     *
     * <ul>
     *   <li>{@code visualPositionToXY(vp)} → 行尾 x + 空格宽 × 越界列数（越界多远画多远）</li>
     *   <li>{@code offsetToXY(offset)} → offset 被钳到 {@code [0, textLength]}，
     *       所以永远返回行尾 x</li>
     * </ul>
     *
     * <p>这是设计如此，<b>不是</b> IME 中间态。若不排除，用户每次把光标推到行尾之后，
     * 几何判据都会误判为组合态、把覆盖层冻在旧位置 —— 这会是一个比原 bug
     * 更显眼的新缺陷（原 bug 只在第三方输入法组合期出现，这个则是每次按 → 都出现）。
     *
     * <p>判据（两条同时成立才算虚拟空间）：
     * <ol>
     *   <li>{@code offset == 该行行尾}（即插入点已经在最后一个字符之后），且</li>
     *   <li>{@code vp.column > 该行的可见列数}（vp 超出了这一行真实存在的列）。</li>
     * </ol>
     *
     * <p>任一取不到数据就返回 {@code false}（保守：宁可让它走正常重算路径，
     * 也不要把真实中间态放过去）。
     */
    private boolean isInVirtualSpace(int caretOffset, VisualPosition vp) {
        try {
            Document doc = editor.getDocument();
            int line = doc.getLineNumber(caretOffset);
            int lineEnd = doc.getLineEndOffset(line);
            if (caretOffset != lineEnd) {
                return false;           // 插入点不在行尾 → 不可能是虚拟空间
            }
            // 该行真实存在的字符数。getLineEndOffset 已不含行分隔符，
            // 所以这个差值就是行内字符数。
            // 注意 tab 会让「视觉列」大于「字符数」（一个 \t 可能占 4 列），
            // 但那只会让 vp.column 更大、更可能被判为虚拟空间 —— 所以这里
            // 用「字符数」是**保守**的：真正的虚拟空间一定满足 vp.column > 字符数。
            int lineLength = lineEnd - doc.getLineStartOffset(line);
            return vp.column > lineLength;
        } catch (Throwable t) {
            // 取不到就按「不是虚拟空间」处理：宁可多走一次正常重算
            return false;
        }
    }

    /**
     * T0-5 埋点：仅当本次坐标换算耗时超过 {@link #REFRESH_TARGET_SLOW_NANOS} 才写一行 debug。
     *
     * <p>只在未命中快速路径的那一次 {@link #refreshTarget()} 调用上执行，且日志文本被
     * {@code LOG.isDebugEnabled()} 短路 —— Debug Log 关闭时没有任何字符串拼接。
     * 两种「未命中快速路径」的返回（中心点未变 / 已更新）各调用一次，单次调用最多一行。
     */
    private void logSlowRefresh(long startedNanos, boolean moved) {
        long costNanos = System.nanoTime() - startedNanos;
        if (LOG.isDebugEnabled() && costNanos > REFRESH_TARGET_SLOW_NANOS) {
            LOG.debug(String.format(
                    "neovide-cursor: refreshTarget %.1fms  moved=%b  vp=%d:%d",
                    costNanos / 1_000_000.0, moved,
                    activeTrails.size(), trails.size()));
        }
    }

    // ==================== 两种渲染模式 ====================

    /**
     * 静态光标模式的一帧：把四角直接吸附到目标位置，不产生任何拖尾。
     *
     * <p>仅用于控制台类编辑器（Build / Run / Services / Problems 等输出区）——
     * 它们的光标被全局隐藏了，必须有人补画，详见 {@link #staticCaret}。
     *
     * <p>返回值恒为 false，让调度器保持在空闲频率：控制台光标不需要高帧率，
     * 仅在 caret 事件唤醒时才会短暂提速。
     */
    private boolean tickStaticCaret() {
        // 多光标：每个光标都要补画（原生光标被全局隐藏，不补画就彻底不可见）
        // RGB 开关与弹簧路径保持同一语义：控制台光标也是我们画的，配色要一致
        panel.setRgbEnabled(rgbGradient);
        panel.setCursorRgbWash(cursorRgbWash);
        panel.beginQuads();
        for (SpringTrail trail : activeTrails) {
            trail.snapToTarget();
            // 【U-M-2】复用中转数组，不再每帧新建两个角点数组
            fillQuadXs(quadScratchX, trail.corners);
            fillQuadYs(quadScratchY, trail.corners);
            panel.addQuad(quadScratchX, quadScratchY,
                    0f);    // 不绘制辉光：控制台不需要，也省掉这部分重绘开销
        }

        // 静态光标路径不参与自适应降级：它的 quadGlow 恒为 0（见上面的 addQuad 实参），
        // 本来就不画辉光。辉光层数与 frameSummary 只在弹簧路径（tickSpring）里处理。
        // 【U-M-14】不再写 CursorDiag 的 static 字段：多 animator 的 layers 不会串台。

        computeTrailBounds(currentBounds);
        submitRepaint();
        return false;
    }

    /** 本帧是否走了恢复检测分支（{@link #tick()} 在调用 {@link #tickSpring} 前写入；仅 EDT）。 */
    private boolean tickRecovery;

    /**
     * 【阶段 D 2026-11-21】N1 / N2 的启用判据：跳变那一刻文档行数是否变化。
     *
     * <p>Enter / Backspace 插入 / 删除换行时文档行数必然变化；拖选 / 方向键 / 点击只移动
     * 光标。这是可测事实，<b>不用时间阈值、按键间隔或 charsMoved 去猜</b>。
     * <b>每个 animator（每个编辑器）一份</b>：多光标共享同一文档，多编辑器互不污染。
     *
     * <p>读取在 {@link #refreshTargetInReadAction(long)} 里完成（与其它编辑器读取同一个
     * read action）；只有文档修改戳变化时才真的调 {@code getLineCount()}，纯移动帧零额外调用。
     */
    private final TrailClock.DocLineGate docLineGate = new TrailClock.DocLineGate();

    /**
     * 上一 tick 的 {@link TrailClock.DocLineGate#changedThisTick()}。
     * 只用于 recheck 纠正帧继承判据（平台布局晚一帧时，第二次 {@code setTarget} 属于
     * 同一个 Enter / Backspace 跳变，不能因为文档没再改一次就把 N1 / N2 关掉）。
     */
    private boolean lastTickDocLinesChanged;

    /**
     * 本 tick 的 recheck 中「视觉位置与文档戳都没变、只是像素被纠正」的<b>候选</b>纠正 trail。
     *
     * <p>阶段 D 的 N1 判据<b>只对这类纠正帧继承</b>：它是同一跳变的第二次
     * {@code setTarget}。若 recheck 帧里视觉位置变了（用户在下一 tick 按了方向键 /
     * 拖选 / 点击），那是<b>新跳变</b>，不继承 —— 否则 Enter 后一个标称帧内的拖选
     * 会被误限速一个动画。
     *
     * <p><b>可达性</b>：单光标下顶层快速路径通常先早退（它只看 vp/stamp），所以本集合
     * 只在「本帧本来就要走慢路径」时才有成员（forceResync / 字号 / inlay / 面板尺寸 /
     * 多光标主 trail 移动）。没有成员时不会发生纠正跳变，也就不需要继承 —— 二者自洽。
     * <b>每 tick 必须清零</b>（{@code tick()} 开头），否则陈旧成员会让后续拖选误继承。
     */
    private final Set<SpringTrail> recheckCorrectionThisFrame =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /** getLineCount 失败只 warn 一次（诊断默认关闭，不能让 N1/N2 静默退回）。 */
    private boolean docLineReadWarned;

    /** 弹簧模式的一帧：推动物理模拟并绘制四边形 */
    private boolean tickSpring(double dt, long now) {
        // 多光标：逐光标推进物理
        boolean anyAnimating = false;
        boolean diagFrame = CursorDiag.shouldSample(frameSeq);
        // 【C1.1】关闭测量时连实参都不求值：不在默认路径读几何/identityHashCode。
        final boolean detailOn = FrameTelemetry.isEnabled();
        // 【阶段 D 2026-11-21】本 tick 的 N1 / N2 判据：
        //   · docLinesChangedNow：本 tick 文档行数变化（Enter / Backspace 那一刻）；
        //   · 上一 tick 变化过、且本 tick 是某 trail 的 recheck 纠正帧 → 同一个跳变的
        //     第二次 setTarget（平台布局晚一帧），沿用判据，否则 Enter 动画会被腰斩。
        final boolean docLinesChangedNow = docLineGate.changedThisTick();
        final boolean inheritForRecheck = lastTickDocLinesChanged;
        int detailTrailOrdinal = 0;
        for (SpringTrail trail : activeTrails) {
            // 【C1.1】update 前后各读一次生产四角；只观测，不改 update 的任何判断。
            if (detailOn) {
                FrameTelemetry.detailTrailBegin(detailTrailOrdinal,
                        System.identityHashCode(trail), trail.currentLine,
                        trail.centerX, trail.centerY, trail.width, trail.height,
                        trail.cornersForTelemetry(), trail.isJumpedForTelemetry());
            }
            try {
                // 【2026-11-16 首帧时钟 R1/R2】跨行跳变的 tick：步长由 TrailClock 决定
                // （跳变帧最多一个标称帧；首次完整 paint 之前 dt = 0）。
                // 短跳与恢复帧：updateClocked 与 update(dt) 逐位等价。
                // 【阶段 D 2026-11-21】N1 / N2 只对「文档行数变化」的跨行跳变启用；
                // 判据不通过时 R1 / R2 / R3 / R4 不变，步长上限退回 MAX_DT（0.9.165）。
                // recheck 继承只认「视觉位置/戳都没变」的纠正帧；视觉位置变了的
                // recheck 是用户的新跳变（方向键/拖选），不继承。
                final boolean n1Gate = TrailClock.DocLineGate.n1Gate(
                        docLinesChangedNow, inheritForRecheck,
                        recheckCorrectionThisFrame.contains(trail));
                if (trail.updateClocked(dt, now, activeDelayNsForTarget() / 1_000_000_000.0,
                        MAX_DT, tickRecovery, n1Gate)) {
                    anyAnimating = true;
                }
            } finally {
                if (detailOn) {
                    FrameTelemetry.detailTrailEnd();
                }
            }
            if (diagFrame) {
                int branchTrailId = System.identityHashCode(trail);
                // 先判待配对快照，避免快速帧上没有 branch 记录时白做槽位查找/反射。
                if (CursorDiag.hasPendingBranch(traceId, branchTrailId)) {
                    Boolean branchShort = trail.lastBranchShortForProbe();
                    if (branchShort != null) {
                        try {
                            CursorDiag.branchTrace(traceId, frameSeq, branchTrailId,
                                    branchSlotOf(trail), branchShort,
                                    crossShapeExperiment);
                        } catch (Throwable t) {
                            swallowedQuietly("branchDiag.emit", t);
                        }
                    }
                }
            }
            detailTrailOrdinal++;
        }

        // 【0.9.126】清理已消失的 trail 的辉光状态，避免旧状态串到新光标。
        glowStates.keySet().retainAll(activeTrails);

        // 【0.9.126 B 方案】逐 trail 推进亮度，组内只共享「本帧显示亮度」。
        //
        // 为什么状态必须逐 trail（2026-11-02 审查 H-1 / M-1）：初版把组亮度写回
        // 每个 trail，拆组或移除活跃光标后，从未移动的 trail 会带着组亮度单独发光。
        // 现在每个 trail 只按自己的 offset / lastMove 推进；组内显示取 max，
        // 相邻行仍然看起来是一个整体，拆组后静止成员回到 0。
        int maxGroup = -1;
        for (SpringTrail trail : activeTrails) {
            if (trail.groupId > maxGroup) {
                maxGroup = trail.groupId;
            }
        }
        int groupCount = maxGroup + 1;
        if (groupBrightnessScratch.length < groupCount) {
            groupBrightnessScratch = new float[groupCount];
        } else {
            java.util.Arrays.fill(groupBrightnessScratch, 0, groupCount, 0f);
        }
        float[] groupBrightness = groupBrightnessScratch;

        boolean needFrames = false;
        for (SpringTrail trail : activeTrails) {
            GlowState st = glowStates.computeIfAbsent(trail, k -> new GlowState());
            // 注意：advanceTrailGlow 内部也会算一遍 target/hold。两份公式必须同步；
            // 阶段 2 会合并为一个返回结果，避免漂移（审查 M-4）。
            float target = GlowIntensity.strengthFor(trail.maxOffset());
            long holdRemainingMs = GlowIntensity.holdRemainingMs(
                    st.lastMoveNanos, now, config.cursorDisappearDelay);
            boolean holdActive = config.overlayFadeOut && st.lastMoveNanos != 0L
                    && holdRemainingMs > 0;
            st.brightness = GlowIntensity.advanceTrailGlow(config.overlayFadeOut,
                    st.brightness, trail.maxOffset(), st.lastMoveNanos, now, dt,
                    config.cursorDisappearDelay, config.cursorFadeOutDuration);
            if (st.brightness > groupBrightness[trail.groupId]) {
                groupBrightness[trail.groupId] = st.brightness;
            }
            if (!needFrames && GlowIntensity.needsMoreFrames(config.overlayFadeOut,
                    st.brightness, target, holdActive, holdRemainingMs, IDLE_DELAY_MS)) {
                needFrames = true;
            }
        }

        // 面板的全局 fade 乘子固定为 1：最终亮度由每个四边形的 quadGlow 携带。
        panel.setGlowFade(1f);

        // 调度：needFrames 已在上面逐 trail 求 OR（保持期最后一段 + 下降期逐帧）。
        // 这里不再有全局 fade 乘子，也不再需要 lastAnimatingNanos 计时。

        // 多光标：每个光标一个四边形，辉光强度逐光标独立
        // 【多光标不辉光：全局开关】
        //
        // 用户要求：「做在总开关吧，这个算是性能优化了，记住是全局生效的，
        //            改预设不该动这个」。
        //
        // 生效方式：光标数 ≥ 2 时把辉光层数临时设为 0。
        // CaretTrailPanel.drawQuadGlow() 已有 `glowLayers <= 0` 的早退分支，
        // 所以只需改这一个值，绘制侧零改动。
        //
        // 【注意】不改 config.glowLayers 本身 —— 那是用户设的持久值。
        // 这里只影响「本帧的绘制」，关掉开关后立刻恢复。
        // 【0.9.64：自适应降级已删除】
        //
        // 曾加过一套「按光标数摊薄辉光层数」的自动降级（8 光标 8→3 层）。
        // 用户否决，理由成立，记下来避免重犯：
        //
        //   1) 与已有的「多光标时关闭辉光（只保留拉伸）」开关**语义重复**。
        //      更糟的是它写在那个开关的 else 分支里 —— 用户一勾开关，
        //      自适应永远不生效，等于给『需要救帧的人』提供的路直接失效。
        //   2) 自动降级是**隐式行为**：用户不知道辉光为什么变淡，也不会被告知。
        //      显式开关才是可预期的。
        //   3) 真要救帧，「关掉」的收益（0µs）远大于「降 3 层」（727µs）。
        //
        // 现在只有一条路径：开关开 → 多光标时层数 0；开关关 → 用用户设定的层数。
        int effectiveGlowLayers = config.glowLayers;
        if (multiCursorNoGlow && activeTrails.size() >= 2) {
            effectiveGlowLayers = 0;
        }
        panel.setEffectiveGlowLayers(effectiveGlowLayers);
        panel.setRgbEnabled(rgbGradient);
        panel.setCursorRgbWash(cursorRgbWash);
        // 【诊断必须报告本帧真正生效的层数】
        //
        // 这个字段原来只在 tickStaticCaret 里被赋值，弹簧路径从不写 ——
        // 于是日志里的 layers 恒为 0，看起来像"辉光根本没画"。
        // 用户和我都被它误导过一次（以为辉光关着）。现在按本帧实际值写。
        // 【U-M-14】本帧生效的辉光层数只在本方法内传递，最后传给 frameSummary；
        // 不再写 static 字段（那会让多个 animator 的 layers= 串台）。

        panel.beginQuads();
        // 【2026-11-16 R4】面板判断「裁剪区是否完整覆盖」要用与 computeTrailBounds 同一个余量。
        panel.setPaintCoverage(glowPadding, MAX_DT);
        // [trail] 的行数上限按 animator 分桶（见 CursorDiag.TRAIL_MAX_LINES）。
        // 键与下面 frameSummary 用的完全相同：identityHashCode(this)，
        // 这样多编辑器各算各的额度，不会互相吃掉。
        // 【U-L-3】统一用 traceId：它与 forget(traceId) 必须是同一个键，否则 dispose 清不到。
        int diagAnimatorId = traceId;
        int diagIdx = 0;
        int diagTotal = activeTrails.size();
        // 块选区各行目标 x 的最大差值（I4 用）
        double diagMinX = Double.MAX_VALUE;
        double diagMaxX = -Double.MAX_VALUE;

        for (SpringTrail trail : activeTrails) {
            // 【0.9.126】组亮度已在上面的循环里推进；同组共享同一个值。
            float trailGlow = groupBrightness[trail.groupId];
            // 【U-M-2】复用中转数组（addQuad 立即拷贝，调用方不保留引用）
            fillQuadXs(quadScratchX, trail.corners);
            fillQuadYs(quadScratchY, trail.corners);
            // 【2026-11-16 R3】弹簧模式的四边形带上它的 SpringTrail：面板在 paint 时刻
            // 向它要「这一刻该画的几何」。面板里存的坐标仍是 tick 时刻几何（遥测读的就是它）。
            panel.addTrailQuad(trail, quadScratchX, quadScratchY, trailGlow);
            // 【C1.1】读完面板实际槽位再算「本帧画了什么」，不重读 SpringTrail。
            if (detailOn) {
                FrameTelemetry.detailQuadAdded(diagIdx, panel);
            }

            if (diagFrame) {
                // I2 / I3：单光标的偏移合理性
                CursorDiag.trailSnapshot(diagAnimatorId, diagIdx, diagTotal,
                        staticCaret ? "static" : (config.trailMode == NeovideConfig.TrailMode.AFTERIMAGE
                                ? "afterimage" : "spring"),
                        trail.currentLine,
                        trail.centerX, trail.centerY,
                        trail.corners[0].getCurrentX(), trail.corners[0].getCurrentY(),
                        trail.maxOffset(), trail.width, trail.height,
                        trail.isInitialized(), dt * 1000.0);
            }
            if (trail.centerX < diagMinX) {
                diagMinX = trail.centerX;
            }
            if (trail.centerX > diagMaxX) {
                diagMaxX = trail.centerX;
            }
            diagIdx++;
        }

        if (diagFrame) {
            // I1 / I4 / I5：帧级
            double spread = (diagTotal > 1 && diagMaxX > diagMinX)
                    ? (diagMaxX - diagMinX) : -1;
            // 块选区时中心 x 应当一致（同一列），spread 接近 0
            //
            // 【平台 252 · U-H-2】getAllCarets() 是编辑器读取，必须与 refreshTarget
            // 走同一个包装。不能因为「tick 由 invokeLater 投递到 EDT」就省略 ——
            // 在 EDT 上 ≠ 持有读锁，252 类平台会在 getAllCarets() 内部排序时抛
            // "Read access is allowed from inside read-action only"，
            // 而 runTick 当时只有 finally 没有 catch → 异常穿出 → 丢一帧 + 每秒约 8 条堆栈。
            // 本行只在「诊断开启 且 命中采样帧」时执行，正常路径不进这个分支。
            int caretCount = readEditor(() -> editor.getCaretModel().getAllCarets().size());
            // 【U-M-14】辉光层数作为参数传入（原来是 static 字段，跨 animator 串台）。
            // 【U-L-3】用已有的 traceId，不再重复算 identityHashCode。
            CursorDiag.frameSummary(traceId, frameSeq,
                    caretCount, diagTotal, effectiveGlowLayers,
                    false, anyAnimating, spread, measuredFps);
        }

        // 【2026-10-31 决定：静止时仍然提交重绘（U-M-3 保持现状，不修）】
        //
        // 审计指出这里是「无条件提交」，静止后仍每帧 computeTrailBounds + submitRepaint，
        // 估算 0.3%~3% 单核持续占用（按面积折算，非采样）。用户 2026-10-31 拍板：
        // 「这个属于硬性规定先保证观感后续有更好方案再优化」。
        //
        // 为什么加一条门有风险：静止跳过之后，「滚动 / 几何变化 / 样式变化」必须有
        // 别的路径把脏区置上，否则最后一次残影会留在屏幕上。行高与 inlay 有专门的
        // 失效标志，但这条链路没有全覆盖的守门探针 —— 改了它是拿观感换 CPU。
        // 后续要优化，前提是先把「静止帧不出残影」变成可断言的事实。
        computeTrailBounds(currentBounds);
        submitRepaint();
        // 【2026-11-01】调度用 needFrames，不再用 fading（后者只管渲染取值来源）。
        return anyAnimating || needFrames;
    }

    // 【0.9.126】glowFade(now) 已删除：淡出不再是「到点乘 0」的全局乘子，
    // 而是逐组 advanceGlow 的限速下降（见 tickSpring）。

    /**
     * 残影模式的一帧：记录当前位置并绘制历史残影。
     *
     * <p>不涉及任何物理模拟或帧间插值 —— 位置直接来自每帧的真实采样，
     * 因此掉帧只会让残影稀疏，轨迹本身绝不失真。
     * 这正是它比弹簧模型更适合低帧率环境的原因。
     */
    private boolean tickAfterimage(long now, boolean moved) {
        // 多光标：残影模型目前只跟主光标。
        //
        // 为什么先这样：AfterimageTrail 是"单条历史轨迹"模型，
        // 要支持多光标需要为每个 caret 各建一条轨迹 + 各自淘汰。
        // 这属于后续工作，先保证单光标残影行为与改造前完全一致。
        if (cameraTrail == null) {
            return false;
        }
        double cx = cameraTrail.centerX;
        double cy = cameraTrail.centerY;
        afterimageTrail.record(cx, cy, cursorWidth, cursorHeight, now);

        List<AfterimageTrail.Ghost> visible = afterimageTrail.collectVisible(now);

        ghostBuffer.clear();

        // ---- 第一部分：残影尾巴 ----
        // 跳过与当前光标位置重合的采样点，否则会和下面那个常驻光标叠在一起、
        // 半透明颜色叠加导致该处明显偏深。
        for (AfterimageTrail.Ghost ghost : visible) {
            if (ghost.centerX == cx && ghost.centerY == cy) {
                continue;
            }
            float alpha = afterimageTrail.alphaOf(ghost, now);
            if (alpha <= 0.02f) {
                continue;
            }
            ghostBuffer.add(new float[]{
                    (float) (ghost.centerX - ghost.width / 2.0),
                    (float) (ghost.centerY - ghost.height / 2.0),
                    (float) ghost.width,
                    (float) ghost.height,
                    alpha
            });
        }

        boolean hasTail = !ghostBuffer.isEmpty();

        // ---- 第二部分：常驻光标 ----
        // 残影会在 lifetime 到期后淡出，若只画残影，光标静止一会儿画面就空了。
        // 因此额外绘制一个始终完全不透明的"光标本体"。
        ghostBuffer.add(new float[]{
                (float) (cx - cursorWidth / 2.0),
                (float) (cy - cursorHeight / 2.0),
                (float) cursorWidth,
                (float) cursorHeight,
                1.0f
        });

        if (moved || hasTail) {
            panel.updateGhosts(ghostBuffer);
            computeGhostBounds(currentBounds);
            submitRepaint();
        }

        // 只有尾巴还在渐隐时才需要持续高帧率；只剩常驻光标时无需空转
        return hasTail;
    }

    /** 提交重绘：本帧区域 + 上一帧区域（后者用于擦除残影） */
    private void submitRepaint() {
        // 性能诊断模式：跳过全部重绘，只跑计算
        if (NeovideCaretManager.isPaintDisabled()) {
            return;
        }

        // 【两个区域相交时合并成一次 repaint】
        //
        // 原来无条件提交两次（上一帧区域用于擦除 + 当前帧区域）。
        // 但小位移时这两个矩形几乎完全重合 —— 同一块像素被交给 RepaintManager 两次，
        // 而 addDirtyRegion 本身要向上遍历组件树，白白多付一次代价。
        // 连续输入（每次只挪一个字符宽）正是这种"几乎重合"的典型场景。
        //
        // 大步跳转（删除到上一行、翻页）时两区域不相交，此时必须分开提交：
        // 合并成并集会把中间那片从未画过内容的区域一起重绘（README 踩坑 #7）。
        if (lastDirtyRegion.isEmpty() || currentBounds.isEmpty()
                || lastDirtyRegion.intersects(currentBounds)) {
            scratchUnion.setBounds(lastDirtyRegion);
            scratchUnion.add(currentBounds);
            repaintRegion(scratchUnion);
        } else {
            repaintRegion(lastDirtyRegion);
            repaintRegion(currentBounds);
        }
        lastDirtyRegion.setBounds(currentBounds);
    }

    /** 计算残影列表的包围盒（含辉光余量），结果写入 out 以避免分配 */
    private void computeGhostBounds(Rectangle out) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;

        for (float[] shape : ghostBuffer) {
            if (shape[0] < minX) {
                minX = shape[0];
            }
            if (shape[1] < minY) {
                minY = shape[1];
            }
            if (shape[0] + shape[2] > maxX) {
                maxX = shape[0] + shape[2];
            }
            if (shape[1] + shape[3] > maxY) {
                maxY = shape[1] + shape[3];
            }
        }

        int pad = glowPadding;
        out.setBounds(
                (int) Math.floor(minX) - pad,
                (int) Math.floor(minY) - pad,
                (int) Math.ceil(maxX - minX) + pad * 2,
                (int) Math.ceil(maxY - minY) + pad * 2);
    }

    /**
     * 从持久化 State 读取「全局生效」的设备级设置
     * （多光标不辉光 / 光标宽高 / RGB 渐变 / 目标帧率 / 彩虹反推）。
     *
     * <p><b>为什么单独抽一个方法</b>：这些设备级设置此前只写在 {@link #onModeChanged()} 里，
     * 而那是「用户点完设置面板」的路径。新打开的编辑器走构造函数，
     * 一条都没读 —— 于是 RGB / 宽度 / 高度比例在新文件里全部退回 Java 默认值。
     * 构造函数与 onModeChanged 现在都调这里，只有一份读取逻辑。
     *
     * <p><b>为什么用 getState() 而不是 CONFIG</b>：这些设置是持久级配置，
     * 不属于任何动画预设（用户明确要求「改预设不该动这些」），
     * 所以运行期直接从 State 取，不经过 {@code NeovideConfig} 这个预设快照。
     *
     * <p>失败时退回一组明确的默认值 —— 不能留 0：高度比例 0 会被 clamp 到 0.3，
     * 光标只剩 30% 高的短棒；宽度 0 会被 clamp 到 1px。
     */
    private void syncGlobalSettings() {
        try {
            com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings.State s =
                    com.intellij.openapi.application.ApplicationManager
                            .getApplication()
                            .getService(com.github.yyyolo7a79.neovidecursor.settings
                                    .NeovideCursorSettings.class)
                            .getState();
            multiCursorNoGlow = s.multiCursorNoGlow;
            cursorWidthPx = s.cursorWidthPx;
            cursorHeightRatio = s.cursorHeightRatio;
            rgbGradient = s.rgbGradient;
            targetFps = s.targetFps;
            crossShapeExperiment = s.crossShapeExperiment;
            leadingSnap = s.leadingSnap;
            // 【0.9.86】彩虹与双拼互斥：从「当前颜色匹配哪个预设」反推
            cursorRgbWash = resolveRgbWash(s);
        } catch (Throwable t) {
            // 【0.9.88】这里原来叫 ignored，但它是「改了设置却没生效」的头号可疑点 ——
            // 这些全局设置读不到时会静默退回默认值，用户看到的是「我调了宽度它自己变回去」。
            // 接进诊断通道：诊断开启时留一行 [error]，关着就是零成本。
            // 用 swallowedQuietly 而不是裸调 CursorDiag.swallowed —— 本 catch 后面还要
            // 重置这些默认值，诊断通道自己抛会把这几个赋值跳过。
            swallowedQuietly("syncGlobalSettings", t);
            multiCursorNoGlow = false;
            cursorWidthPx = 2;
            cursorHeightRatio = 1.0f;
            rgbGradient = false;
            targetFps = 125;
            crossShapeExperiment = false;
            leadingSnap = false;
            cursorRgbWash = false;
        }
        for (SpringTrail trail : trails.values()) {
            trail.setCrossShapeExperiment(crossShapeExperiment);
            trail.setLeadingSnap(leadingSnap);
        }
    }

    /**
     * 从当前 State 反推「是否走彩虹」。
     *
     * <p>判据：当前颜色匹配到的预设是否带 {@code rgbWash} 标记。
     * 匹配不上任何预设时返回 {@code false}（走双拼/纯色，不会误触发彩虹）。
     */
    private static boolean resolveRgbWash(
            com.github.yyyolo7a79.neovidecursor.settings
                    .NeovideCursorSettings.State s) {
        try {
            com.github.yyyolo7a79.neovidecursor.settings.CursorPresets.ColorPreset p =
                    com.github.yyyolo7a79.neovidecursor.ui.CursorPresetApplier
                            .matchColorPreset(s);
            return p != null && p.rgbWash();
        } catch (Throwable t) {
            // 【0.9.88】这里也接进 swallowed：取预设失败会让「彩虹」静默变成双拼/纯色，
            // 用户看到的是「选了彩虹但颜色不对」，而日志里一个字都没有。
            swallowedQuietly("resolveRgbWash", t);
            return false;
        }
    }

    /** 渲染模式切换后调用：清空两种模型的内部状态，避免残留 */
    public void onModeChanged() {
        // 【同步全局设置】宽度 / 高度比例 / RGB / 多光标不辉光 —— 从 State 读，不随预设变化
        syncGlobalSettings();

        afterimageTrail.clear();
        afterimageTrail.setLifetime(config.afterimageLifetime);

        for (SpringTrail trail : trails.values()) {
            trail.snapToTarget();
        }

        panel.clearCorners("mode-change");
        panel.refreshStyles();

        // 让下一帧强制重算位置，避免快速路径把旧状态固化
        forceResync = true;
        lastDirtyRegion.setBounds(0, 0, 0, 0);
        wakeUp();
    }

    /**
     * {@link #computeTrailBounds} 的累积暂存 {@code [minX, minY, maxX, maxY]}（复用，零分配）。
     *
     * <p>【2026-11-16】取代原来的 {@code allCorners()} 复用列表：包围盒现在按 trail 累积
     * （见 {@code SpringTrail.accumulateRepaintBounds}），那个列表随之无调用方，已删除。
     */
    private final double[] boundsScratch = new double[4];

    // 【0.9.88 删除 glowStrengthFor(SpringTrail, float, float, boolean)】
    //
    // 它曾是「每个光标按自己的 maxOffset 算辉光」的实现，参数里还带一个
    // {@code globalStrength} —— 但方法体内一次都没用过那个参数。
    // 多光标分组落地后，tickSpring 曾改成先算组内最大偏移、再统一走
    // glowStrengthForValue(offset, effectiveGlow, fading)；该 helper 后来也由
    // core/GlowIntensity 取代（当前 tickSpring 走 GlowIntensity.advanceTrailGlow）。
    // 本方法（glowStrengthFor）从分组落地起零调用。
    //
    // 核实方法：全仓 src 里 "glowStrengthFor(" 的调用点数为 0（只剩
    // glowStrengthForValue 这个同名前缀的另一个方法）；tools 下唯一提到它的是
    // VMCDiff，而那是用反射 getDeclaredMethods() 遍历"名字碰巧相同"，
    // 从不调用（它的 D-5 断言只看存在性，见该探针第 81-83 行的 INFO 分支）。
    // 由于该探针在找不到时只打 INFO 不打 FAIL，删除不会改变它的断言结果。

    /**
     * 立刻按当前 {@code shadowBlurFactor} 重算辉光外扩量 {@code glowPadding}。
     *
     * <p><b>为什么只靠 onModeChanged() 不够</b>：它只置 {@code forceResync}，
     * 指望下一次 {@link #refreshTarget()} 真的走进慢路径去更新 padding。
     * 而慢路径有一个前提 —— <b>快速路径没命中</b>。快速路径的判据是
     * 「视觉行号 + 视觉列号 + 文档修改戳都没变」，用户只改了
     * {@code shadowBlurFactor} 而光标没动时，这三样一个都没变，
     * 于是刷新一次之后 padding 再也不更新。设置面板 apply() 之后用户会立刻盯着
     * 画面看，所以这里选择<b>主动算一次</b>，而不是等下一次光标移动。
     *
     * <p>padding 偏小会让重绘包围盒切掉光晕边缘（脏像素残留），偏大只是多画一点。
     *
     * <p><b>为什么静态光标（控制台）直接跳过</b>：那条路径的四边形辉光实参恒为 0
     * （见 {@link #tickStaticCaret()}），根本不画光晕，也就不需要光晕半径。
     * 【U-L-11④】原注释在这里声称「控制台编辑器连慢路径都进不去、只能靠本方法」——
     * 与代码正好相反：控制台编辑器<b>会</b>走 {@code refreshTarget}，
     * 跳过它的是本方法自己，而跳过是安全的（原因如上）。
     */
    void refreshGlowPadding() {
        if (disposed || staticCaret) {
            return;
        }
        panel.updateGlowRadius(cursorWidth, cursorHeight);
        glowPadding = (int) Math.ceil(panel.getGlowWidth()) + 4;
    }

    // assignRanks 已移入 SpringTrail（每个光标各自排名，见该类注释）

    /** 清除已绘制的拖尾并刷新一次（切到诊断模式时调用） */
    public void clearTrail() {
        panel.clearCorners("clear-trail");
        try {
            content.repaint();
        } catch (Throwable ignored) {
            // 忽略
        }
    }

    // ==================== 清理 ====================

    @Override
    public void dispose() {
        disposed = true;

        // 【T1-1】从共享调度器注销：集合空了调度线程自行退出。
        // 必须在 disposed 置位之后 —— 已经投递、还没执行的 EDT 任务会先看到 disposed
        // 直接返回（基线的 dispose 保护语义不变）。
        RenderScheduler.unregister(this);

        // 【BUG-007】摘掉显示状态监听，避免编辑器已销毁后还被回调
        try {
            panel.removeHierarchyListener(showListener);
        } catch (Throwable ignored) {
            // 面板可能已不可用；摘不掉也不影响正确性（panel 会随编辑器一起回收）
        }

        // 【2026-11-08】摘掉焦点监听（与注册侧对称），避免编辑器销毁后仍被回调
        try {
            content.removeFocusListener(focusListener);
        } catch (Throwable ignored) {
            // content 可能已不可用；摘不掉不影响正确性（随编辑器一起回收）
        }

        try {
            // 【平台 252 · U-M-19】与注册侧（见构造器里 addCaretListener 那段）同一口径：
            // getCaretModel() 本身是编辑器读取，注销动作也要放进同一个 read action。
            // 原来这里裸调：252 类平台关闭编辑器时 getCaretModel() 抛断言 → 被下面的
            // catch 吞掉 → CaretListener 永久挂在正在销毁的 CaretModel 上，
            // animator / panel 连带不可回收，且全程无痕（"漏摘"不是"报错"）。
            readEditor(() -> {
                editor.getCaretModel().removeCaretListener(this);
                return null;
            });
        } catch (Throwable t) {
            // 【L-6】不再空吞：U-M-19 的问题正是「漏摘不留痕」。
            // 走与 caret 事件同一个安静通道（诊断关闭时零成本）。
            swallowedQuietly("dispose.removeCaretListener", t);
        }
        // 平台没有 removeListener，只能 dispose 注册时给的生命期句柄（见字段注释）
        try {
            Disposer.dispose(inlayListenerHandle);
        } catch (Throwable ignored) {
            // 编辑器可能已关闭 / 句柄已释放
        }
        try {
            content.remove(panel);
            // 只 repaint，不 revalidate：避免触发 contentComponent 之外容器的重新布局
            content.repaint();
        } catch (Throwable ignored) {
            // 忽略
        }

        // 【U-M-13】最后一步：注销诊断分桶。
        // 放在最后是因为 unregister 之后仍可能有已投递的 runTick（它首句看 disposed 早退，
        // 不会重建条目）；若在中间清，晚到的诊断回调会让 computeIfAbsent 重新建条目。
        CursorDiag.forget(traceId);
    }

    /**
     * 解析「覆盖层该用多宽的光标」。
     *
     * <p><b>当前生产路径不调用本方法</b>：宽度由 State 的 {@code cursorWidthPx} 决定
     * （见 {@code refreshTarget} 里的 {@code width = clamp(cursorWidthPx)}）；只有探针
     * {@code VWidth} 直接调用它验证这个纯函数的决策。这里保留的是历史决策记录与测试入口。
     *
     * <p><b>为什么放在这里而不是 {@link NeovideConfig}</b>：
     * D0 门禁对 {@code core/NeovideConfig.java} 做 {@code git diff --exit-code}，
     * <b>任何改动都会让 D0 变红</b>（该文件是冻结的默认值契约）。而这个函数是
     * 纯 UI 层的宽度决策，不属于配置默认值，因此放在这里。
     *
     * <p><b>要解决的问题</b>：{@code NeovideConfig.cursorWidth} 默认 2px 是写死的，
     * 而 IDEA 原生光标宽度由 {@code EditorSettings.getLineCursorWidth()} 决定
     * （实测约 5px）。两者不一致时：
     * <ul>
     *   <li>保留原生光标 → 原生 5px 与覆盖层 2px 叠加，<b>两条边都露出来，像两个光标</b></li>
     *   <li>常驻绘制 → 覆盖层比用户惯用光标细，显得「光标变窄了」</li>
     * </ul>
     *
     * <p><b>策略</b>：
     * <ul>
     *   <li>{@code hideNativeCaret = true}（我们自己画）→ 用 {@code cursorWidth}，
     *       保留用户可调的自由度</li>
     *   <li>{@code hideNativeCaret = false}（保留原生）→ <b>必须跟随真实宽度</b></li>
     *   <li>真实宽度读不到（≤ 0，编辑器正在销毁）→ 回退 {@code cursorWidth}</li>
     * </ul>
     *
     * <p>结果至少为 1.0：零宽会画出不可见的四边形，等于拖尾消失。
     *
     * @param hideNativeCaret 是否隐藏原生光标
     * @param realWidth       IDEA 报告的光标宽度（像素），≤ 0 表示读取失败
     * @param cursorWidth     用户配置的宽度
     * @return 覆盖层应使用的宽度（像素）
     */
    public static double resolveCursorWidth(boolean hideNativeCaret, int realWidth, float cursorWidth) {
        double w;
        if (hideNativeCaret) {
            w = cursorWidth;
        } else if (realWidth > 0) {
            w = realWidth;
        } else {
            w = cursorWidth;
        }
        return Math.max(w, 1.0);
    }

    // 【0.9.88 删除 collectTrailTargets】
    //
    // 它是「本帧该画几个光标、各自在哪」的纯函数抽象，但**生产路径从来没调过它** ——
    // 真正的实现在 refreshTarget() 里内联展开（见该方法中 multiCaret 相关的整段：
    // 2026-11-02 起每个槽位都按 caret 对象身份建 trail；只有旧平台
    // （starts 数组比 caret 多）才退回行号 key）。
    //
    // 为什么必须删掉而不是留着：探针 VBlock 当时调的就是这个并行实现，
    // 于是 7 条断言全绿，却证明不了生产路径任何事 —— 这正是
    // docs/WORK-DISCIPLINE.md 四-G 说的「探针验收生产不用的平行实现」。
    // 按纪律二.6「改方向不删断言」：VBlock 的断言改成验证真实路径
    // （CaretAnimator.blockTrailKey 与 trailSlotCount），不再依赖本方法。

    /**
     * 把「行号数组」分组：相邻行（差 ≤ 1）归为一组。
     *
     * <p><b>用户需求</b>：「相邻行感觉绘制成一个大光标可以做吗？但是假如 123 行
     * 是在一起的，5 行独立一个，这样可以避免串扰」。
     *
     * <p>返回与输入等长的数组，元素是组号（从 0 开始）。
     * 组号按最小行号排序分配，保证「行号小的组组号小」。
     *
     * @param lines 每行光标的行号；空数组返回空数组
     * @return 每项对应的组号
     */
    public static int[] groupAdjacentLines(int[] lines) {
        int n = lines.length;
        int[] out = new int[n];
        if (n == 0) {
            return out;
        }
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) {
            idx[i] = i;
        }
        java.util.Arrays.sort(idx, (x, y) -> Integer.compare(lines[x], lines[y]));

        int group = -1;
        int prevLine = Integer.MIN_VALUE;
        for (int k = 0; k < n; k++) {
            int i = idx[k];
            int line = lines[i];
            if (prevLine == Integer.MIN_VALUE || line - prevLine > 1) {
                group++;
            }
            out[i] = group;
            prevLine = line;
        }
        return out;
    }

}
