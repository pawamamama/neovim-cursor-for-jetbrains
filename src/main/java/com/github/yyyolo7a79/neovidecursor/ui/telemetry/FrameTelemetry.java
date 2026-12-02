package com.github.yyyolo7a79.neovidecursor.ui.telemetry;

import com.github.yyyolo7a79.neovidecursor.core.TrailCorner;
import com.github.yyyolo7a79.neovidecursor.settings.NeovideCursorSettings;
import com.github.yyyolo7a79.neovidecursor.settings.SettingsField;
import com.github.yyyolo7a79.neovidecursor.ui.CaretTrailPanel;
import com.intellij.ide.plugins.IdeaPluginDescriptor;
import com.intellij.ide.plugins.PluginManagerCore;
import com.intellij.openapi.application.Application;
import com.intellij.openapi.application.ApplicationInfo;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.extensions.PluginId;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.DisplayMode;
import java.awt.Graphics;
import java.awt.GraphicsConfiguration;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * C1 帧测量层的门面：开关 + 热路径钩子 + 后台统计提交。
 *
 * <h2>默认关闭，只测不改</h2>
 *
 * <p>测量只在用户从「查找操作」里执行「Neovide 光标：开始帧测量」后才工作。
 * 它<b>不保存任何状态</b>：每次 IDE 启动都是关闭；不加 State 字段、不进设置面板、
 * 不进 Tools 菜单。关闭时每个钩子只多一次 static boolean 读取。
 *
 * <h2>线程模型</h2>
 *
 * <p><b>常规热路径钩子</b>（tick / paint / repaint 请求 / 光标事件）都在 EDT 上，
 * 开关动作也在 EDT 执行。因此热路径没有锁；唯一的 volatile 是 {@code enabled}
 * —— 例外是<b>收尾边界</b>：{@code shutdownCleanup} 可能不在 EDT 上，所以它只读
 * {@code enabled} 并转投 EDT 停止测量，不直接摘缓冲区（见字段注释与方法注释）。
 * 停止时把 {@link TelemetryBuffers} 整个交给后台线程，EDT 侧立刻置空 —— 之后两边不再共享写入。
 *
 * <h2>热路径白名单</h2>
 *
 * <p>{@link #beginTick} / {@link #endTick} / {@link #onRepaintRequest} /
 * {@link #onCaretPositionChanged} / {@link #onPaintStart} / {@link #onPaintEnd}
 * 的方法体只允许：{@code System.nanoTime()}、基本类型字段读写、基本类型数组写入。
 * 唯一的例外是 {@link #captureDisplay}（每次测量只执行一次，读显示器刷新率）。
 * 探针 T-2 用 {@code com.sun.management.ThreadMXBean} 断言零分配。
 * C1.1 的 {@code detail*} 门面包装（转发到 {@link FrameDetailTelemetry}）同样遵守这一白名单。
 */
public final class FrameTelemetry {

    private static final Logger LOG = Logger.getInstance(FrameTelemetry.class);

    /** 测量窗口上限：120 秒。超出自动停止并照常出报告。 */
    public static final long MAX_WINDOW_NS = 120_000_000_000L;

    private static final String PLUGIN_ID = "com.pawamamama.neovidecursor";
    private static final String OUTPUT_DIR = "neovide-cursor-telemetry";

    // ==================== 会话状态（EDT 单写者） ====================

    /**
     * 是否在测量。**volatile**：收尾钩子可能不在 EDT 上，需要跨线程看到最新值。
     * 热路径只读这个布尔量，不加锁、不分配。
     */
    private static volatile boolean enabled;
    private static TelemetryBuffers buffers;
    /** 120 秒自动停止定时器（EDT）。没有 animator tick 时也能停。 */
    private static javax.swing.Timer autoStopTimer;
    private static TelemetryScenario scenario;
    private static long windowStartNs;
    private static long wallStartMs;

    // 开始时的环境快照（停止时不再读平台，避免收尾期平台不可用）
    private static String pluginVersion = "unknown";
    private static String ideNameBuild = "unknown";
    private static String javaVersion = "unknown";
    private static String osName = "unknown";
    private static String settingsDump = "";
    private static boolean settingsAvailable;
    private static boolean diagLogging;
    private static String settingsError;

    private static int displayRefreshHz = -1;
    private static float displayScale = -1f;
    private static boolean displayCaptured;

    // ==================== 单帧临时状态（EDT 单写者） ====================

    private static int currentTargetTraceId;
    private static int tickTraceId;
    private static int tickKind = -1;
    private static TelemetryCategory tickCategory = TelemetryCategory.UNKNOWN;
    private static long tickStartNs;
    private static long tickDueNs;
    private static long tickPostedNs;
    private static boolean frameActive;
    private static long pendingCaretEventNs;
    private static boolean paintIsTarget;
    private static long paintStartNs;

    /** 复用的裁剪区（{@code getClipBounds(Rectangle)} 不分配）。 */
    private static final Rectangle CLIP_SCRATCH = new Rectangle();

    private static TelemetryNotifier notifier = new PlatformTelemetryNotifier();

    private FrameTelemetry() {
    }

    // ==================== 开关 ====================

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * 【2026-11-17 detail-painted】绘制侧观测是否开启。
     *
     * <p>两层与门：C1 总开关 + detail 层已挂缓冲。TARGET 过滤不在这里做 ——
     * 由 {@code FrameDetailTelemetry.quadPainted} 内部的 {@code paintRow >= 0}
     * 保证（只有 TARGET paint 才会有 paintRow）。关闭状态零额外工作；
     * 测量开启时预览面板仍会走一遍只读观测，最终因 {@code paintRow < 0} 丢弃，
     * 不写遥测。两次 static boolean 读取，无分配。
     */
    public static boolean isPaintedTelemetryEnabled() {
        return enabled && FrameDetailTelemetry.isEnabled();
    }

    /**
     * 开始一次测量（EDT）。
     *
     * @return false 表示已经在测量中（不重开）。
     */
    public static boolean start(TelemetryScenario selected) {
        if (enabled) {
            notifier.info("帧测量", "已在测量中。先执行「Neovide 光标：停止帧测量」。");
            return false;
        }
        if (selected == null) {
            return false;
        }
        windowStartNs = System.nanoTime();
        wallStartMs = System.currentTimeMillis();
        scenario = selected;
        captureEnvironment();
        resetTickScratch();
        displayRefreshHz = -1;
        displayScale = -1f;
        displayCaptured = false;
        buffers = new TelemetryBuffers(TelemetryBuffers.DEFAULT_CAPACITY);
        // C1.1：detail 层与 C1 同生命周期；不加设置项、不单独开停。
        FrameDetailTelemetry.start(buffers,
                TelemetryDetailBuffers.DEFAULT_TICK_CAPACITY,
                TelemetryDetailBuffers.DEFAULT_ROW_CAPACITY);
        enabled = true;
        startAutoStopTimer();
        LOG.info("neovide-cursor telemetry: 开始测量 scenario=" + selected.id);
        notifier.info("帧测量已开始",
                selected.label + "；最长 " + (MAX_WINDOW_NS / 1_000_000_000L)
                        + " 秒。再执行「Neovide 光标：停止帧测量」结束。");
        return true;
    }

    /**
     * 停止测量并把统计/写文件交给后台线程（EDT）。
     *
     * @return false 表示当时没有在测量。
     */
    public static boolean stop(String reason) {
        if (!enabled) {
            return false;
        }
        enabled = false;
        stopAutoStopTimer();
        TelemetryDetailBuffers detachedDetail = FrameDetailTelemetry.detach();
        TelemetryBuffers detached = buffers;
        buffers = null;
        long endNs = System.nanoTime();
        long endMs = System.currentTimeMillis();
        currentTargetTraceId = 0;
        pendingCaretEventNs = 0L;
        frameActive = false;
        paintIsTarget = false;
        if (detached == null) {
            return false;
        }
        TelemetrySnapshot snapshot = new TelemetrySnapshot(
                detached, detachedDetail, scenario, reason, windowStartNs, endNs,
                wallStartMs, endMs,
                pluginVersion, ideNameBuild, javaVersion, osName,
                settingsDump, settingsAvailable, diagLogging,
                displayRefreshHz, displayScale, settingsError);
        LOG.info("neovide-cursor telemetry: 停止测量 reason=" + reason
                + " ticks=" + detached.tickCount() + " paints=" + detached.paintCount());
        submit(snapshot);
        return true;
    }

    /**
     * 插件收尾路径（{@code NeovideCaretManager.shutdownCleanup}）。
     *
     * <p>尽力出报告：停止并提交后台任务。IDE 关机时线程池可能已经拒绝任务，
     * 那时 {@link #submit} 会 {@code LOG.warn} —— <b>不静默丢弃</b>。
     */
    public static void stopOnDispose() {
        if (!enabled) {
            return;
        }
        try {
            Application app = ApplicationManager.getApplication();
            if (app != null && !app.isDispatchThread()) {
                // 缓冲区是 EDT 单写者：收尾钩子若不在 EDT，不能在这里直接摘（会与 tick 并发）。
                // 转投 EDT；IDE 事件循环已停止时任务不会执行 —— 那一帧数据丢弃，但下面留了 warn。
                LOG.warn("neovide-cursor telemetry: 收尾不在 EDT，转投 EDT 停止测量；"
                        + "若事件循环已停止则本帧数据丢弃");
                app.invokeLater(() -> stop("dispose"));
                return;
            }
            stop("dispose");
        } catch (Throwable t) {
            LOG.warn("neovide-cursor telemetry: 收尾时停止测量失败，数据可能丢弃", t);
        }
    }

    /** 探针用：关闭时缓冲区必须为 null（T-1d）。 */
    public static boolean hasActiveBuffersForProbe() {
        return buffers != null;
    }

    /**
     * 120 秒自动停止定时器。
     *
     * <p><b>为什么必须有它</b>：只在 {@code endTick} 里检查「是否满 120 秒」是不够的 ——
     * 在欢迎页开始测量、或开始后关掉所有编辑器时没有 animator tick，定时器不存在就永远
     * 不会停，开始通知承诺的「最长 120 秒」失效。定时器在 EDT 上触发，与 tick 同一线程。
     */
    private static void startAutoStopTimer() {
        stopAutoStopTimer();
        try {
            javax.swing.Timer timer = new javax.swing.Timer(
                    (int) (MAX_WINDOW_NS / 1_000_000L), e -> stop("auto-120s"));
            timer.setRepeats(false);
            timer.start();
            autoStopTimer = timer;
        } catch (Throwable t) {
            LOG.warn("neovide-cursor telemetry: 自动停止定时器创建失败，仍由 endTick 兜底", t);
        }
    }

    private static void stopAutoStopTimer() {
        if (autoStopTimer != null) {
            autoStopTimer.stop();
            autoStopTimer = null;
        }
    }

    /**
     * 探针用：不读平台环境、不建定时器、不发通知，直接开一个会话。
     *
     * <p>生产路径不调用。T-2b 用它验证 {@link #beginTick}/{@link #endTick} 等
     * 真实门面钩子在开启状态下也是零分配 —— 只测 {@code TelemetryBuffers}
     * 会漏掉「门面里加了一次 new」的情况。
     */
    public static boolean startForProbe(int capacity) {
        if (enabled) {
            return false;
        }
        windowStartNs = System.nanoTime();
        wallStartMs = System.currentTimeMillis();
        scenario = TelemetryScenario.FREE;
        pluginVersion = "probe";
        ideNameBuild = "probe";
        javaVersion = "probe";
        osName = "probe";
        settingsDump = "";
        settingsAvailable = true;
        diagLogging = false;
        settingsError = null;
        displayRefreshHz = -1;
        displayScale = -1f;
        // 不让 beginTick 走 captureDisplay（那是每次测量只做一次的平台读取）。
        displayCaptured = true;
        resetTickScratch();
        buffers = new TelemetryBuffers(capacity);
        // C1.1 detail 不随 startForProbe 创建：C1 的零分配探针只测 C1 自身；
        // detail 探针用 FrameDetailTelemetry.attachForProbe 显式挂载。
        enabled = true;
        return true;
    }

    /** 探针用：丢弃会话，不写报告、不发通知。 */
    public static void stopForProbe() {
        enabled = false;
        FrameDetailTelemetry.stopForProbe();
        buffers = null;
        stopAutoStopTimer();
        currentTargetTraceId = 0;
        pendingCaretEventNs = 0L;
    }

    // ==================== 热路径钩子 ====================

    /**
     * 一次 tick 开始（EDT，由 {@code CaretAnimator.runTick} 调用）。
     *
     * @param content 编辑器内容组件；只在第一次 TARGET 时用来读显示器刷新率
     */
    public static void beginTick(int traceId, int kind, boolean showing, boolean focused,
                                 boolean staticCaret, long dueNs, long postedNs,
                                 long startNs, JComponent content) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sampleStart = b.enterHook();
        boolean captureNow = false;
        try {
            tickTraceId = traceId;
            tickKind = kind;
            tickCategory = TelemetryCategory.classify(showing, focused, staticCaret);
            tickStartNs = startNs;
            tickDueNs = dueNs;
            tickPostedNs = postedNs;
            frameActive = false;
            if (tickCategory == TelemetryCategory.TARGET) {
                currentTargetTraceId = traceId;
                captureNow = !displayCaptured && content != null;
                // C1.1：detail tick 行与 C1 的 tick_seq 一一对应（同为 TARGET 计数）。
                FrameDetailTelemetry.beginTick(traceId, b.tickCount(), startNs,
                        dueNs, postedNs, content);
            } else {
                if (currentTargetTraceId == traceId) {
                    currentTargetTraceId = 0;
                }
                FrameDetailTelemetry.beginNonTargetTick();
            }
        } finally {
            b.exitHook(sampleStart);
        }
        // 显示器读取每次测量只做一次；放在抽样区间外，避免把自估开销放大数倍。
        if (captureNow) {
            captureDisplay(content);
        }
    }

    /** 一次 tick 结束（EDT）。{@code frameActive} 与 {@code recordFrameStats} 的 active 同源。 */
    public static void endTick(int traceId, long endNs, long expectedDelayNs) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sampleStart = b.enterHook();
        boolean recorded = false;
        try {
            if (tickTraceId == traceId) {
                if (tickCategory == TelemetryCategory.TARGET) {
                    b.appendTick(tickStartNs, endNs, tickDueNs, tickPostedNs,
                            expectedDelayNs, traceId, frameActive);
                    FrameDetailTelemetry.endTick(endNs);
                } else {
                    b.addNonTargetTick(traceId, tickKind, tickCategory.ordinal(),
                            endNs - tickStartNs);
                }
                recorded = true;
            }
        } finally {
            b.exitHook(sampleStart);
        }
        if (!recorded) {
            return;
        }
        maybeStop(endNs - windowStartNs, b.isFull() || FrameDetailTelemetry.isFull());
    }

    /**
     * 纯函数：窗口是否该自动停止，以及原因。
     *
     * <p>只允许两个自动停止条件：<b>120 秒上限</b>与<b>任一缓冲区写满</b>。
     * 没有「空闲 N 分钟自动退出」——旧日志层 P3 的坑之一就是窗口乱。
     * 120 秒优先于缓冲区满（两者同时成立时报告写 auto-120s）。
     *
     * @return {@code auto-120s} / {@code buffer-full} / null（继续）
     */
    public static String stopReasonFor(long elapsedNs, boolean bufferFull) {
        if (elapsedNs >= MAX_WINDOW_NS) {
            return "auto-120s";
        }
        if (bufferFull) {
            return "buffer-full";
        }
        return null;
    }

    /** 可替换的停止动作；生产默认直接 {@link #stop(String)}。 */
    public interface StopSink {
        void stop(String reason);
    }

    private static StopSink stopSink = FrameTelemetry::stop;

    /**
     * 把「是否该停」与「真的去停」接在一起。
     *
     * <p>抽出来是为了让 T-7 能用假 sink 断言这条接线存在：只测 {@link #stopReasonFor}
     * 的话，把 {@code endTick} 里的 stop 调用删掉，探针仍会全绿。
     *
     * @return 是否触发了停止
     */
    public static boolean maybeStop(long elapsedNs, boolean bufferFull) {
        String reason = stopReasonFor(elapsedNs, bufferFull);
        if (reason == null) {
            return false;
        }
        stopSink.stop(reason);
        return true;
    }

    /** 探针用：替换停止动作；传 null 恢复生产实现。 */
    public static void setStopSinkForProbe(StopSink sink) {
        stopSink = sink == null ? FrameTelemetry::stop : sink;
    }

    /** {@code tick()} 算出本帧是否有动画时调用；与 {@code recordFrameStats(now, active)} 同一个值。 */
    public static void markFrameActive(boolean active) {
        if (!enabled) {
            return;
        }
        frameActive = active;
    }

    /** 一次实际的 {@code panel.repaint(x,y,w,h)}（EDT）。只记 TARGET 面板。 */
    public static void onRepaintRequest(int traceId, int x, int y, int w, int h) {
        if (!enabled || traceId != currentTargetTraceId) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sampleStart = b.enterHook();
        try {
            b.addRepaintRequest(System.nanoTime(), x, y, w, h);
        } finally {
            b.exitHook(sampleStart);
        }
    }

    /** 光标位置变化事件（EDT）。记下「之后第一次 paint」的起点。 */
    public static void onCaretPositionChanged(int traceId) {
        if (!enabled || traceId != currentTargetTraceId) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long now = System.nanoTime();
        b.addCaretEvent(now);
        if (pendingCaretEventNs == 0L) {
            pendingCaretEventNs = now;
        }
        FrameDetailTelemetry.onCaretEvent(traceId, now);
    }

    /** 一次 {@code paintComponent} 开始（EDT）。裁剪区用传入的 Rectangle 读取，不分配。 */
    public static void onPaintStart(int traceId, Graphics g, long startNs) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        paintStartNs = startNs;
        paintIsTarget = traceId != 0 && traceId == currentTargetTraceId;
        if (!paintIsTarget) {
            return;
        }
        long sampleStart = b.enterHook();
        try {
            Rectangle clip = g.getClipBounds(CLIP_SCRATCH);
            int clipX = 0;
            int clipY = 0;
            int clipW = 0;
            int clipH = 0;
            if (clip != null) {
                clipX = clip.x;
                clipY = clip.y;
                clipW = clip.width;
                clipH = clip.height;
            }
            b.beginPaint(startNs, clipX, clipY, clipW, clipH, pendingCaretEventNs);
            FrameDetailTelemetry.paintStart(traceId, startNs, clipX, clipY, clipW, clipH,
                    b.lastCoalesced(), b.lastEarliestRequestSeq(),
                    b.lastEarliestRequestNs(), b.lastUnionArea());
            pendingCaretEventNs = 0L;
        } finally {
            b.exitHook(sampleStart);
        }
    }

    /** 一次 {@code paintComponent} 结束（EDT）。非 TARGET 面板只累计次数与耗时。 */
    public static void onPaintEnd(int traceId, long endNs) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long cost = endNs - paintStartNs;
        if (cost < 0L) {
            cost = 0L;
        }
        long sampleStart = b.enterHook();
        try {
            if (paintIsTarget) {
                b.endPaint(endNs);
                FrameDetailTelemetry.paintEnd(endNs);
            } else {
                b.addNonTargetPaint(traceId, b.nonTargetKindOf(traceId),
                        b.nonTargetCategoryOf(traceId), cost);
            }
        } finally {
            b.exitHook(sampleStart);
        }
    }

    // ==================== C1.1 detail 门面包装 ====================

    /**
     * detail 层：rawDt / 实际喂给 {@code tickSpring()} 的 dt（秒）/ recovery 分支码。
     * 关闭时首句返回；开启时只做一次乘法与取整，不分配。
     */
    public static void detailTickTiming(long rawDtNs, double dtSeconds,
                                        boolean recovery, int code) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sample = b.enterHook();
        try {
            FrameDetailTelemetry.tickTiming(rawDtNs,
                    Math.round(dtSeconds * 1_000_000_000.0), recovery, code);
        } finally {
            b.exitHook(sample);
        }
    }

    /** detail 层：包住 {@code refreshTarget(now)} 的计时起点；关闭时返回 0（不取时钟）。 */
    public static long detailTargetReadStart() {
        return enabled ? FrameDetailTelemetry.targetReadStart() : 0L;
    }

    public static void detailTargetReadEnd(long startNs, boolean changed) {
        if (!enabled) {
            return;
        }
        FrameDetailTelemetry.targetReadEnd(startNs, changed);
    }

    /** 没有弹簧几何的 tick：只记缺失原因与真实 quad 数，不伪造四角。 */
    public static void detailTickNoGeometry(int missingFlag, int quadAfter) {
        if (!enabled) {
            return;
        }
        FrameDetailTelemetry.tickNoGeometry(missingFlag, quadAfter);
    }

    public static void detailTickSpringBegin(int trailCount, int quadBefore) {
        if (!enabled) {
            return;
        }
        FrameDetailTelemetry.tickSpringBegin(trailCount, quadBefore);
    }

    public static void detailTrailBegin(int ordinal, int trailId, int currentLine,
                                        double cx, double cy, double w, double h,
                                        TrailCorner[] corners, boolean jumped) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sample = b.enterHook();
        try {
            FrameDetailTelemetry.trailBegin(ordinal, trailId, currentLine, cx, cy, w, h,
                    corners, jumped);
        } finally {
            b.exitHook(sample);
        }
    }

    public static void detailTrailEnd() {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sample = b.enterHook();
        try {
            FrameDetailTelemetry.trailEnd();
        } finally {
            b.exitHook(sample);
        }
    }

    public static void detailQuadAdded(int ordinal, CaretTrailPanel panel) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sample = b.enterHook();
        try {
            FrameDetailTelemetry.quadAdded(ordinal, panel);
        } finally {
            b.exitHook(sample);
        }
    }

    /** 真实 {@code panel.repaint(...)} 之前取时刻；关闭时返回 0。 */
    public static long detailBeforeRepaint() {
        return enabled ? FrameDetailTelemetry.beforeRepaint() : 0L;
    }

    public static void detailAfterRepaint(long startNs, int x, int y, int w, int h) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sample = b.enterHook();
        try {
            FrameDetailTelemetry.afterRepaint(startNs, x, y, w, h);
        } finally {
            b.exitHook(sample);
        }
    }

    /** 真实 {@code panel.clearCorners(reason)} 调用处。 */
    public static void onClear(String reason) {
        if (!enabled) {
            return;
        }
        TelemetryBuffers b = buffers;
        if (b == null) {
            return;
        }
        long sample = b.enterHook();
        try {
            FrameDetailTelemetry.onClear(reason);
        } finally {
            b.exitHook(sample);
        }
    }

    /**
     * 录屏标记（唯一新增用户入口，只在查找操作里出现）。
     *
     * <p>只把当前时刻写成一条 {@code manual-e01} 事件，不改编辑器内容、不记录键名。
     * 查找操作弹窗可能暂时拿走编辑器焦点，所以关联的是「最近一个 TARGET」，
     * 而不是当前 {@code focusOwner}。
     */
    public static int markE01() {
        if (!enabled) {
            notifier.info("E01 标记", "当前没有测量。先执行「Neovide 光标：开始帧测量」。");
            return -1;
        }
        long now = System.nanoTime();
        boolean focusInAction = !isFocusOnLatestTarget();
        int seq = FrameDetailTelemetry.markE01(now, focusInAction);
        if (seq < 0) {
            notifier.warn("neovide-cursor telemetry: E01 标记未写入（detail 缓冲已满）", null);
            notifier.error("E01 标记失败", "detail 事件缓冲已满；测量即将自动停止。");
            return -1;
        }
        notifier.info("E01 标记已记录", "标记 #" + seq
                + (focusInAction ? "（焦点在弹窗上，已标 focus-in-action）" : "")
                + "。继续操作，结束后停止测量。");
        return seq;
    }

    private static boolean isFocusOnLatestTarget() {
        try {
            JComponent content = FrameDetailTelemetry.latestTargetContentForProbe();
            if (content == null) {
                return false;
            }
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                    .getFocusOwner();
            return focus != null && SwingUtilities.isDescendingFrom(focus, content);
        } catch (Throwable t) {
            return false;
        }
    }

    // ==================== 后台统计与通知 ====================

    private static void submit(TelemetrySnapshot snapshot) {
        Application app = ApplicationManager.getApplication();
        if (app == null) {
            notifier.warn("neovide-cursor telemetry: 没有 Application 实例，报告丢弃", null);
            notifier.error("帧测量报告失败", "没有 Application 实例，统计数据已丢弃。");
            return;
        }
        try {
            app.executeOnPooledThread(() -> analyzeAndWrite(snapshot));
        } catch (Throwable t) {
            notifier.warn("neovide-cursor telemetry: 无法提交后台统计任务，报告丢弃", t);
            notifier.error("帧测量报告失败", "无法提交后台任务：" + t.getClass().getSimpleName());
        }
    }

    private static void analyzeAndWrite(TelemetrySnapshot snapshot) {
        try {
            TelemetryAnalysis analysis = TelemetryStats.analyze(snapshot);
            Path dir = PathManager.getLogDir().resolve(OUTPUT_DIR);
            TelemetryReportWriter.WriteResult result =
                    TelemetryReportWriter.write(snapshot, analysis, dir);
            publish(result, snapshot, analysis, notifier);
        } catch (Throwable t) {
            notifier.warn("neovide-cursor telemetry: 统计或写报告失败", t);
            notifier.error("帧测量报告失败", t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : ": " + t.getMessage()));
        }
    }

    /**
     * 发布结果（成功通知 / 失败 warn + 错误通知）。探针 T-11 用假通知器直接调用。
     */
    public static void publish(TelemetryReportWriter.WriteResult result,
                               TelemetrySnapshot snapshot,
                               TelemetryAnalysis analysis,
                               TelemetryNotifier target) {
        if (!result.ok) {
            String where = result.summaryPath == null ? "未知目录" : result.summaryPath.toString();
            target.warn("neovide-cursor telemetry: 写报告失败 " + where + "：" + result.error, null);
            target.error("帧测量报告失败", "写文件失败：" + result.error);
            return;
        }
        target.info("帧测量完成：" + snapshot.scenario.label,
                notificationText(snapshot, analysis, result));
    }

    private static String notificationText(TelemetrySnapshot snapshot,
                                           TelemetryAnalysis analysis,
                                           TelemetryReportWriter.WriteResult result) {
        StringBuilder sb = new StringBuilder(320);
        sb.append("场景 ").append(snapshot.scenario.id)
                .append(" · 时长 ")
                .append(String.format(Locale.ROOT, "%.1f s", snapshot.windowDurationSeconds()))
                .append(" · tick/s ")
                .append(String.format(Locale.ROOT, "%.1f", analysis.tickPerSecond))
                .append(" · 间隔 p50 ")
                .append(msText(analysis.tickInterval.p50))
                .append(" / p99 ")
                .append(msText(analysis.tickInterval.p99))
                .append(" · >33.3ms 累计 ")
                .append(String.format(Locale.ROOT, "%.2f%%",
                        thresholdPercent(analysis, "> 33.3ms")))
                .append('\n').append("停止原因：").append(snapshot.stopReason)
                .append('\n').append("汇总：").append(result.summaryPath)
                .append('\n').append("原始数据：").append(result.csvPath);
        return sb.toString();
    }

    private static double thresholdPercent(TelemetryAnalysis analysis, String label) {
        List<TelemetryAnalysis.ThresholdRow> rows = analysis.intervalThresholds;
        for (int i = 0; i < rows.size(); i++) {
            if (label.equals(rows.get(i).label)) {
                return rows.get(i).durationPercent;
            }
        }
        return 0.0;
    }

    private static String msText(long ns) {
        return String.format(Locale.ROOT, "%.2fms", ns / 1_000_000.0);
    }

    // ==================== 环境快照 ====================

    private static void captureEnvironment() {
        pluginVersion = readPluginVersion();
        ideNameBuild = readIdeNameBuild();
        javaVersion = System.getProperty("java.version", "unknown") + " / "
                + System.getProperty("java.vendor", "unknown");
        osName = System.getProperty("os.name", "unknown") + " "
                + System.getProperty("os.version", "unknown") + " ("
                + System.getProperty("os.arch", "unknown") + ")";
        captureSettings();
    }

    private static String readPluginVersion() {
        try {
            IdeaPluginDescriptor descriptor =
                    PluginManagerCore.getPlugin(PluginId.getId(PLUGIN_ID));
            return descriptor == null || descriptor.getVersion() == null
                    ? "unknown" : descriptor.getVersion();
        } catch (Throwable t) {
            LOG.warn("neovide-cursor telemetry: 读取插件版本失败", t);
            return "unknown";
        }
    }

    private static String readIdeNameBuild() {
        try {
            ApplicationInfo info = ApplicationInfo.getInstance();
            return info.getFullApplicationName() + " build " + info.getBuild().asString();
        } catch (Throwable t) {
            return "unknown";
        }
    }

    /**
     * 配置快照：遍历 {@code SettingsField.FIELDS}，不手抄字段名。
     *
     * <p>读取失败不阻止测量，但必须写进报告 —— 用户看到「配置快照读取失败」
     * 才知道这份报告缺了什么。
     */
    private static void captureSettings() {
        try {
            NeovideCursorSettings.State state = NeovideCursorSettings.getInstance().getState();
            diagLogging = state.diagLogging;
            StringBuilder sb = new StringBuilder(1024);
            List<SettingsField> fields = SettingsField.FIELDS;
            for (int i = 0; i < fields.size(); i++) {
                SettingsField f = fields.get(i);
                sb.append(f.key).append('=').append(String.valueOf(f.readState(state)))
                        .append('\n');
            }
            settingsDump = sb.toString();
            settingsAvailable = true;
            settingsError = null;
        } catch (Throwable t) {
            settingsAvailable = false;
            settingsError = t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : ": " + t.getMessage());
            LOG.warn("neovide-cursor telemetry: 读取配置快照失败（报告会标注）", t);
        }
    }

    private static void captureDisplay(JComponent content) {
        displayCaptured = true;
        try {
            GraphicsConfiguration gc = content.getGraphicsConfiguration();
            if (gc == null) {
                return;
            }
            DisplayMode mode = gc.getDevice().getDisplayMode();
            if (mode != null && mode.getRefreshRate() > 0) {
                displayRefreshHz = mode.getRefreshRate();
            }
            displayScale = (float) gc.getDefaultTransform().getScaleX();
        } catch (Throwable t) {
            LOG.warn("neovide-cursor telemetry: 读取显示器刷新率失败，报告记为 unknown", t);
        }
    }

    private static void resetTickScratch() {
        currentTargetTraceId = 0;
        tickTraceId = 0;
        tickKind = -1;
        tickCategory = TelemetryCategory.UNKNOWN;
        tickStartNs = 0L;
        tickDueNs = Long.MIN_VALUE;
        tickPostedNs = Long.MIN_VALUE;
        frameActive = false;
        pendingCaretEventNs = 0L;
        paintIsTarget = false;
        paintStartNs = 0L;
    }

}
