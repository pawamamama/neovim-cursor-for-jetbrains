# EVIDENCE · 2026-11-14 · IntelliJ / Swing 绘制与真实帧率只读调查

> 本文件只存**原始证据与来源**，不做结论。结论见
> [REPORT.md](REPORT.md) 与 [docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md](../../design/INTELLIJ-UI-RENDERING-RESEARCH.md)。
>
> 访问/采集时间：**2026-11-15 02:10 起（北京时间，UTC+8）**
> 对应 UTC：2026-11-14 18:10 起。
> 基线：0.9.160；HEAD 实测 `4fc5afa`（`docs: 修正核心代码注释真实性（零行为变更）`）。
> 证据等级：`[官方原文]` / `[JDK 源码]` / `[当前源码]` / `[已有日志]` / `[静态推断]` / `[待实测]`。

---

## 1. 官方资料 R1–R3

### R1 · Investigating IntelliJ Platform UI Freezes

| 项 | 值 |
|---|---|
| 实际访问 URL | `https://blog.jetbrains.com/platform/2025/10/investigating-intellij-platform-ui-freezes/` |
| 抓取通道 | `search1api.crawl`（WebFetch 被域名安全策略拦截，见 §6） |
| 页面标题 | *Investigating IntelliJ Platform UI Freezes* |
| 元数据 sourceUrl | `https://blog.jetbrains.com/platform/2025/09/investigating-intellij-platform-ui-freezes/`（页面 link 为 `/2025/10/`，元数据为 `/2025/09/`；两者都记录，不擅自选一个） |
| 访问日期 | 2026-11-15（北京时间） |
| 内容可用性 | `full` |

**原文摘录（逐字）**：

> “JetBrains IDEs are built on top of a UI framework (the Java AWT) that uses a single thread, the event dispatch thread (EDT), to perform painting operations and process user input events.”

> “A UI freeze occurs when the IDE cannot execute operations on the EDT, preventing interaction with the IDE.”

> “The EDT runs an event loop that processes **AWT events**. Typical examples of these events are user input (such as typing or moving the mouse) and repaint requests from Swing.”

> “Events need to be processed within 16 ms. Otherwise, the IDE is not able to render 60 frames per second.”

> “In the vast majority of cases, simply looking at the **thread dump** will give you the information you need about a UI freeze. The investigation should start with the thread AWT-EventQueue-N – this is the EDT. Normally, its name should be AWT-EventQueue-0.”

> “In the event of a UI freeze, the EDT is usually blocked on some kind of lock.”

**它讲了什么**：EDT 单线程、EDT 同时处理绘制与输入、16ms/60fps 的事件预算、用线程 dump 从 `AWT-EventQueue-N` 查锁等待；以及读锁、后台写动作、`SuvorovProgress`、线程饥饿、服务初始化、`runBlocking` 等冻结模式。

**它没有讲什么**：`repaint()` 的合并规则、`RepaintManager` 的 dirty region、双缓冲与屏幕呈现的关系、如何测“屏幕真实帧率”。因此不能用它证明这些机制。

### R2 · Threading Model（IntelliJ Platform SDK）

| 项 | 值 |
|---|---|
| 实际访问 URL | `https://plugins.jetbrains.com/docs/intellij/threading-model.html` |
| 抓取通道 | `search1api.crawl`（WebFetch 被域名安全策略拦截） |
| 页面标题 | *Threading Model* |
| 访问日期 | 2026-11-15（北京时间） |
| 内容可用性 | `full`（抓取结果保存在本会话 tool-results，正文 65.3KB） |

**原文摘录（逐字）**：

> “The IntelliJ Platform is a highly concurrent environment. Code is executed in many threads simultaneously. In general, as in a regular Swing application, threads can be categorized into two main groups:”

> “**Event Dispatch Thread** (EDT) – also known as the UI thread. Its main purpose is handling UI events (such as reacting to clicking a button or updating the UI), but the platform uses it also for writing data. EDT executes events taken from the Event Queue. Operations performed on EDT must be as fast as possible to not block other events in the queue and freeze the UI.”

> “There is only one EDT and multiple BGT in the running application:”

> “It is possible to switch between BGT and EDT in both directions. Operations can be scheduled to execute on EDT from BGT (and EDT) with `invokeLater()` methods.”

> “Although acquiring all types of locks can be, in theory, done from any threads, the platform implicitly acquires write intent lock and allows acquiring the write lock only on EDT. It means that writing data can be done only on EDT.”

> “BGT shouldn't hold read locks for a long time. The reason is that if EDT needs a write action (for example, the user types something in the editor), it must be acquired as soon as possible. Otherwise, the UI will freeze until all BGTs have released their read actions.”

> “It is forbidden to modify PSI, VFS, or project model from inside UI renderers or `SwingUtilities.invokeLater()`.”

> 章节标题：`### Don't Perform Long Operations on EDT`、`#### Slow Operations on EDT Assertion`、`### How to check whether the current thread is the EDT/UI thread?`

**对本项目的直接含义**：`tick()` 与 `paintComponent()` 都在 EDT 上；EDT 上任何长操作（平台读取、几何计算、日志写盘）都会推迟同队列里的输入与重绘。R2 还明确“写数据只能在 EDT”，因此平台写锁与读动作的交互是潜在的 EDT 等待来源，但本轮没有测量。

### R3 · Performance（已迁移）

| 项 | 值 |
|---|---|
| 任务书给的 URL | `https://plugins.jetbrains.com/docs/intellij/performance.html` |
| 实际结果 | **重定向页（未记录状态码）**，正文只有 “You will be redirected shortly”，指向 `https://plugins.jetbrains.com/docs/intellij/psi-performance.html` |
| 迁移后标题 | *PSI Performance* |
| 访问日期 | 2026-11-15（北京时间） |
| 内容可用性 | `partial`（元数据 `unavailableFields: author, publishedTime`） |

**迁移后页面的实际内容**：PSI getter 重复调用、`PsiElement` 昂贵方法、避免同时加载过多 PSI 树/Document、缓存重计算结果。它**不是** UI freeze 诊断指南；只在开头链接到 `threading-model.html#avoiding-ui-freezes` 与索引性能页。

**结论**：任务书里的 R3 已不再提供预期的“插件 UI freeze 诊断步骤与性能守则”。本轮**不把** `psi-performance.html` 的内容冒充 R3 原文；R3 记为“地址迁移、预期内容未取得”。

---

## 2. JDK 25 本地源码（Oracle JDK 一手来源）

| 项 | 值 |
|---|---|
| JDK | `D:\java_learning\jdk25`，`java.version=25.0.2` |
| 源码包 | `D:\java_learning\jdk25\lib\src.zip`（43,880,845 B） |
| 说明 | 网页版 Oracle Javadoc 被域名策略拦截，改用本机 JDK 自带源码；这是官方 JDK 源码，不是第三方转述 |

### 2.1 `javax.swing.RepaintManager`

源码路径：`java.desktop/javax/swing/RepaintManager.java`

> 类注释（:47-52）：
> “This class manages repaint requests, allowing the number of repaints to be minimized, for example by collapsing multiple requests into a single repaint for members of a component tree.”

> `addDirtyRegion`（:471-475）：
> “Add a component in the list of components that should be refreshed. If *c* already has a dirty region, the rectangle *(x,y,w,h)* will be unioned with the region that should be redrawn.”

> `paintDirtyRegions()`（:776-789）：
> “Paint all of the components that have been marked dirty.”

> `addDirtyRegion0` / `addInvalidComponent` 在写入 dirty 列表后调用 `scheduleProcessingRunnable(...)`（:377、:468、:578），由 AWT/EDT 事件队列稍后处理。源码没有在 `repaint()` 调用点同步绘制。

### 2.2 `java.awt.Component#repaint()`

源码路径：`java.desktop/java/awt/Component.java`

> `repaint()` 注释（:3338-3350）：
> “Repaints this component. If this component is a lightweight component, this method causes a call to this component's `paint` method as soon as possible. Otherwise, this method causes a call to this component's `update` method as soon as possible.”

> 同注释指向 Oracle 文章 *Painting in AWT and Swing*：
> `http://www.oracle.com/technetwork/java/painting-140037.html`（本轮未取得该文；不引用其内容）。

### 2.3 `javax.swing.JComponent#paintComponent`

源码路径：`java.desktop/javax/swing/JComponent.java`

> 注释（:820-843）：
> “Calls the UI delegate's paint method, if the UI delegate is non-`null`. We pass the delegate a copy of the `Graphics` object to protect the rest of the paint code from irrevocable changes… If you override this in a subclass you should not make permanent changes to the passed in `Graphics`… if you do not invoke super's implementation you must honor the opaque property, that is if this component is opaque, you must completely fill in the background in an opaque color. If you do not honor the opaque property you will likely see visual artifacts.”

### 2.4 双缓冲

源码路径：`java.desktop/javax/swing/JComponent.java`

> `setDoubleBuffered` 注释（:5428-5437）：
> “Sets whether this component should use a buffer to paint. If set to true, all the drawing from this component will be done in an offscreen painting buffer. The offscreen painting buffer will the be copied onto the screen. If a `Component` is buffered and one of its ancestor is also buffered, the ancestor buffer will be used.”

> `isDoubleBuffered()`（:5447-5449）返回 `getFlag(IS_DOUBLE_BUFFERED)`；`IS_DOUBLE_BUFFERED` 是标志位 `0`（:371）。是否默认置位未在本轮进一步追溯；`CaretTrailPanel` 没有调用 `setDoubleBuffered`，因此沿用所在组件树的默认行为。

**边界**：以上说明“绘制先落到离屏缓冲、再复制到屏幕”，因此 `paintComponent` 返回**不能**证明像素已经在物理屏幕上呈现。Java 层没有在本项目里调用的 `Toolkit.sync()` 或外部采样，本轮**没有**屏幕呈现证据。

---

## 3. 当前源码事实（0.9.160 · HEAD `4fc5afa`）

> 行号是本轮刻度；引用前按方法名 `grep` 复核。

| # | 事实 | 位置 |
|---|---|---|
| S-1 | 全局唯一调度线程 `neovide-cursor-render`；`loop()` 找最早到期、睡到 due、逐个 `invokeLater` | `ui/RenderScheduler.java:282` `loop()`；`:247` `awaitUntil`；`:485` `dispatchDue()`；`:528` `SwingUtilities.invokeLater(animator::runTick)` |
| S-2 | 投递前记录 `lastPostedNanos`，仅供诊断 | `ui/RenderScheduler.java:527`；`ui/CaretAnimator.java:800` |
| S-3 | 活跃档 `ACTIVE_DELAY_MS=8`、空闲 120ms、失焦 600ms、自适应上限 40ms | `ui/CaretAnimator.java:136/163/166/169` |
| S-4 | `MAX_DT = 1/30`；`physicsStepSeconds = min(rawDt, MAX_DT)` | `ui/CaretAnimator.java:203`、`:224` |
| S-5 | `recovery` 判据 `rawDt > 0.1s`；≤0.5s 时本帧 dt 取 8ms，>0.5s 取 rawDt | `ui/CaretAnimator.java:246`、`:1664-1667` |
| S-6 | `tick()` 计算 `dispatchLag = now - dispatchedDue`、`sleepLate = posted - due`、`edtWait = now - posted`；`posted` 只在 `CursorDiag.enabled()` 时读取 | `ui/CaretAnimator.java:1611-1620` |
| S-7 | 快速路径在 `:2249` 直接 `return false`；`frameSeq++` 在 `:2442` 的慢路径里 | `ui/CaretAnimator.java:2229-2249`、`:2442` |
| S-8 | `[frame]` 的 `fps=` 由 `frameSeq` 差 ÷ 时间差计算；`frameSeq` 只数慢路径帧 | `ui/CursorDiag.java:720-729`；`ui/CaretAnimator.java:3328` |
| S-9 | `activeFps` = 以首个 active 帧为起点、≥5s 的实际窗口内 `active=true` 的帧数 ÷ 窗口时长；空闲帧不进分子，但窗口只在 active 帧检查，空闲时窗口会继续变长 | `ui/CaretAnimator.java:1868-1934` |
| S-10 | `[tick]` 只在：启动后 40 帧 / 编辑后 60 帧 / `showing && rawDt>20ms` / 每种 note 首次 时记录 | `ui/CursorDiag.java:1178-1181`；常量 `:974-986` |
| S-11 | `[tick]` 每 animator 上限 5000 行；总量上限 200,000 行 / 16MB | `ui/CursorDiag.java:128/130/974` |
| S-12 | `[paint]` 只在：错误状态翻转 / 空绘制翻转 / `cost >= 4ms` 时记录 | `ui/CursorDiag.java:1252-1297`；`:1286` |
| S-13 | `paintComponent` 的 `cost` 从方法入口 `nanoTime()` 到出口，**只含方法体自身** | `ui/CaretTrailPanel.java:812-843` |
| S-14 | `repaint` 走 `panel.repaint(x,y,w,h)` 异步请求；区域先与上一帧区域合并/相交判断 | `ui/CaretAnimator.java:1938-1956`、`:3420-3445` |
| S-15 | 面板是透明覆盖层：构造函数 `setOpaque(false)`，`paintComponent` 不画背景、不调 `super.paintComponent` | `ui/CaretTrailPanel.java:487`、`:812-843` |
| S-16 | 诊断入口大多第一句 `if (!enabled()) return;`；`enabled()` 先查系统属性，再查服务字段 | `ui/CursorDiag.java:315-366`；`tickTrace:1163`、`paintTrace:1254`、`frameSummary:693`、`noteStampTrace:1108` |
| S-17 | `EdtWatchdog` 每 50ms 投空任务；等待 >200ms 抓一次 EDT 栈；最多 20 次；连续 5 分钟无卡顿退出 | `ui/EdtWatchdog.java:50/58/85/144-197` |
| S-18 | `CursorDiag` 的注释仍称 `realFps` 是“屏幕上每秒刷新多少次”，与源码（只数目标刷新慢路径帧）矛盾；本轮不改代码，只登记 | `ui/CursorDiag.java:754-756` |

**关键口径结论（源码可证）**：

1. `[frame] fps=` **不是 tick 频率**：`frameSeq` 只在 `refreshTarget` 的慢路径递增（S-7/S-8），所以它是“目标刷新慢路径帧 / 秒”。目标未变时快速路径命中；按键后目标已 `markAt`、弹簧仍在动画的后续帧也走快速路径，`frameSeq` 同样不增。`fps=` 因此会远低于动画帧率。
2. `activeFps` **不是活动期条件帧率**：分母是 ≥5s 的实际窗口（首个 active 帧到当前 active 帧），空闲时间也计入，所以它同样低于真实动画帧率（S-9）。
3. `[tick]` 是**有偏采样**：正常快帧只在启动/编辑窗口出现；稳态下只记录 >20ms 的慢帧（S-10）。因此不能用它算全帧 P50/P95/P99。
4. `[paint]` 是**慢绘制/状态翻转采样**，不是全量 paint 计数（S-12）。没有 repaint 请求计数，也没有请求→paint 的 ID 关联。
5. `sleepLate` 在打印时用 `<0 ? "?"`（`CursorDiag.java:1201`），而 `sleepLate = posted - due` 在调度线程提前 ≤1ms 投递时会**为负**（`dispatchDue` 有 `DUE_TOLERANCE_NANOS=1ms`，`RenderScheduler.java:47/486`）。因此 `sleepLate=?` 同时表示“缺字段”和“提前投递”，不能当成缺失值。

---

## 4. 已有日志（0.9.160 · 2026-11-14 16:10–17:13）

### 4.1 归属证据

`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\idea.log` 第 36756 行：

```text
2026-11-14 16:10:23,120 [    376]   INFO - #c.i.p.i.b.AppStarter - Loaded custom plugins: ..., Neovide Cursor (0.9.160), ...
```

同一次 IDE 启动的诊断文件：

```text
%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-12892.log
```

- 文件大小：3,712,257 B；25,224 行（`wc -l`）。
- 会话时间（日志内时间戳）：16:10:26.006 → 17:13:49.911。
- 文件 mtime（UTC）：2026-11-14 09:13:49 = 北京时间 17:13:49。
- 因此这份日志**可以**归到 0.9.160；它仍不是受控场景样本（见 §4.5）。

### 4.2 会话配置（日志里可读到的部分）

`[boot]` 行（11 个 animator，节选）：

```text
[boot] id=1895410034 16:10:26.010 +17ms kind=MAIN_EDITOR content=806x1210 showing=false hideNative=true alwaysHighFps=true targetFps=144 trailMode=SPRING
[boot] id=167607198 16:10:26.157 +163ms kind=MAIN_EDITOR content=2686x30910 showing=false hideNative=true alwaysHighFps=true targetFps=144 trailMode=SPRING
[boot] id=1117788306 16:10:28.402 +2409ms kind=CONSOLE content=62x330 showing=false hideNative=true alwaysHighFps=true targetFps=144 trailMode=SPRING
```

`[config]` 行显示用户在会话中改过参数（不是一次性快照）：

```text
[config] glowOpacity: 0.55 → 0.3
[config] shadowBlurFactor: 0.2 → 0.10555556
[config] animationLength: 0.1 → 0.15
[config] glowLayers: 8 → 12
[config] cursorDisappearDelay: 50 → 100
[config] cursorFadeOutDuration: 0.075 → 0.125
...
```

`[branch]` 样本显示 `slopeTicks=100`：

```text
[branch] 16:10:31.050 ... charsMoved=0 sameLine=true ... branch=SHORT aLike=true slopeTicks=100 shortMoveThreshold=8 typingMaxChars=3.0
[branch] 16:10:32.294 ... charsMoved=2147483647 sameLine=false visualLineChanged=true ... branch=CROSS aLike=true slopeTicks=100
```

而 [SCENARIOS.md](../../SCENARIOS.md) §0 记录的基线快照是 `slopeTicks=0`。**结论：这份日志的配置不等于文档里的基线快照，不能直接当 S01–S08 的验收样本。**

### 4.3 `[tick]` 覆盖与分布

总计 `[tick]` 8,407 行；`showing=true` 7,958 行；`note=not-showing` 437 行；`note=ok` 7,958 行；`note=no-trail` 0；另有 11 条 `path=fast` 启动帧与 1 条「已达追踪上限」标记，合计 8,407。

按 animator（`n=` 是 `tickTrace` 的累计 tick 计数；下表是**最后记录到的值**。未撞 5000 行上限的 animator 可视为该会话最终 tick 计数；撞上限的只是下界）：

| animator id | 最后记录到的 `n` | 记录行 | showing=true | rawDt>20ms | >33.3ms | >50ms | >80ms | 备注 |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| 167607198 | 215,551 | 3,419 | 3,377 | 120 | 41 | 15 | 10 | 未撞 5000 行上限 |
| 1895410034 | 7,032 | 4,588 | 4,581 | 147 | 52 | 29 | 16 | 16:11:21 撞 5000 行上限，之后慢帧未记录 → 147 是下界 |
| 其余 9 个 | 41–63 | 42–64 | 0 | 0 | 0 | 0 | 0 | 全部是启动 40 帧窗口，之后不可见/未记录 |

> 计算命令（可复现）：
> `awk '/^\[tick\] id=/ {...}' <log>`，`rawDt` 取字段值，`showing=true` 用整行匹配。
> 第一个 tick 的 `rawDt` 是 `nanoTime` 起点的巨大值（18,674,941–18,677,370ms），已从分位数中排除。

`167607198` 的 showing=true 记录（排除首 tick）分位：

```text
n=3377  p50=6.95ms  p95=16.00ms  p99=38.04ms  max=307.13ms
```

> **不能**把这个当作全帧分布：稳态快帧没有被记录，记录集偏向慢帧与启动/编辑窗口。

记录到的 `showing=true` 帧的其它字段：

| 字段 | n | p50 | p95 | p99 | max |
|---|---:|---:|---:|---:|---:|
| `cost`（tick 自身耗时） | 7,958 | 21µs | 126µs | 240µs | 5,100µs |
| `dispatchLag`（now − due） | 7,021 | 0.06ms | 14.98ms | 37.94ms | 325.10ms |
| `edtWait`（now − posted） | 7,958 | 0.04ms | 10.01ms | 29.58ms | 324.42ms |
| `sleepLate`（posted − due） | — | — | — | — | `?` 共 1,117 行（showing=true 子集；全量 `[tick]` 为 1,275） |

`dispatchLag=?` 共 937 行（7,958 − 7,021），是 `lastDispatchedDueNanos == Long.MIN_VALUE` 的首帧/重置帧。

### 4.4 `[paint]`、`[frame]`、`[edt]`

`[paint]` 全会话只有 5 行：

```text
[paint] 16:10:26.804 quads=0 cost=0us earlyReturn=true flip=into-empty
[paint] 16:10:26.855 quads=1 cost=10288us earlyReturn=false flip=out-empty
[paint] 16:20:57.231 quads=1 cost=5141us earlyReturn=false
[paint] 16:20:57.274 quads=1 cost=4159us earlyReturn=false
[paint] ...（另有 4155us 一行）
```

> 由于 `[paint]` 只在 `cost>=4ms` 或状态翻转时写，**没有正常 paint 的计数与耗时**；不能算 paint FPS，也不能算 P50/P95。

`[frame]`：

```text
realFps  n=72   p50=10.3  p95=46.2  max=130.3
activeFps n=1793 p50=65.7 p95=91.8  max=93.9
```

> `realFps` 是 `frameSeq` 差 ÷ 时间差（目标刷新慢路径帧率），不是 tick 频率；`activeFps` 是 ≥5s 实际窗口内的 active 帧数，不是活动期条件帧率。

`[edt]` 全会话 4 行（3 次抓栈 + 1 次看门狗退出）：

```text
16:10:27.989 waited=202.852ms stackCost=2.989ms AWT-EventQueue-0 <- javax.swing.JComponent.contains <- java.awt.Container.findComponentAtImpl ...
16:10:33.102 waited=202.663ms stackCost=1.545ms AWT-EventQueue-0 <- java.lang.ClassLoader.defineClass2 ...
16:10:51.571 waited=204.939ms stackCost=2.281ms AWT-EventQueue-0 <- sun.awt.windows.WComponentPeer.pShow ...
16:15:51.630 watchdog 停止采样：空闲 300 秒无卡顿
```

> 这三次都是 IDE 启动/窗口显示/类加载期间，不是稳态动画帧。`stackCost` 远小于 `waited`，按看门狗的设计判据指向“EDT 被某个方法占住”，但这三次的栈都属于 IDE 启动路径，不能归因给插件。

`idea.log` 同一会话尾部（17:13:49–17:13:52）：

```text
2026-11-14 17:13:49,182 WARN RenderScheduler - neovide-cursor: 调度到期但投不出去（连续 10 轮），EDT 可能被阻塞；本轮退避 1 ms
...（同型 5 条，17:13:49–17:13:50）
2026-11-14 17:13:50,131 WARN c.i.u.a.JBAnimator - Animator is already disposed
2026-11-14 17:13:52,277 INFO NeovideCaretManager - neovide-cursor: 已执行收尾清理（animator 全部销毁、主题监听断开）
```

> 这段时间与 IDE 关闭/收尾重合，不能当作稳态 EDT 阻塞证据。

### 4.5 这份日志不能证明什么

- 不能证明全帧 tick 间隔分布：`[tick]` 有偏采样。
- 不能证明 paint 次数、paint FPS、正常 paint 耗时：`[paint]` 只记慢/翻转。
- 不能证明 repaint 合并率：没有请求计数器与事件 ID。
- 不能证明屏幕呈现帧率：没有外部采集。
- 不能当 S01–S08 样本：没有场景标记、没有录制、配置在会话中被改动，且 `slopeTicks=100` 与文档基线 `0` 不同。
- 不能证明 `[frame] fps=` 是 tick 频率：源码已证伪（S-7/S-8）。

---

## 5. VSleep / VSleep2 证据台账

### 5.1 最近一次 FAILED（2026-11-14 工程基线门禁）

来源：[docs/sessions/2026-11-14-engineering-baseline/REPORT.md](../2026-11-14-engineering-baseline/REPORT.md) §4.5（首跑 + 审查后复跑，两次现象一致）。

```text
V-PROBES RESULT: FAILED（2 个探针未通过）
VSleep2    exit=1  PASS=1  FAIL=2
VSleep     exit=1  PASS=2  FAIL=2
  FAIL S-2 sleep(8)=8.31/8.51ms、sleep(12)=15.35/15.48ms、sleep(16)=30.98/30.94ms [偏差 +0.31/+0.51, +3.35/+3.48, +14.98/+14.94]
  FAIL S-4 Timer(delay=5ms) 实测 15.93/15.57ms
  FAIL W-2 Timer(5)=15.63/15.59ms Timer(16)=31.00/31.04ms
  FAIL W-3 sleep 中位 15.51/15.58ms，偏差 +10.51/+10.58ms
VDocCheck 4/4 绿；VShapeGolden 5/5 绿
```

- 探针文件相对 `907b1bb` 零 diff（`git diff --exit-code 907b1bb -- tools/settings-probe/VSleep.java tools/settings-probe/VSleep2.java` 退出码 0）。
- 本轮**不重跑门禁**（PROMPT §8）；以上是既有结果，不是本轮新实测。

### 5.2 历史相反/不一致记录

| 来源 | 日期 | 记录 | 与 2026-11-14 的关系 |
|---|---|---|---|
| **同轮内 S-1 vs W-3** | 2026-11-14 同一门禁 | `VSleep` S-1 PASS（`sleep(5)=5.67ms`）；`VSleep2` W-3 FAIL（`sleep(5)=15.51/15.58ms`） | 同一 JDK、同一轮，两个探针给出相反结果；支持“测量顺序/线程环境”候选解释 |
| `build/run/VSleep.txt` | 2026-10-26 | JDK 25.0.2：sleep(5/8/12/16)=5.52/8.65/12.49/16.47ms；Timer(5)=5.67ms；S-1/S-2/S-3 PASS，S-4 FAIL（旧断言方向） | **同一 JDK**，本次这些档位被抬高到 8.3/15.3/31.0ms、Timer 15.9ms |
| `build/run/VSleep2.txt` | 2026-10-26 | sleep(1)=1.21ms、Timer(5)=5.75ms、Timer(16)=16.54ms、sleep(5)=5.53ms；W-1/W-2/W-3 全 PASS | 与 2026-11-14 的 W-2/W-3 相反 |
| `docs/archive/design/MEASURED-FACTS.md` §1 | 2026-10-20 前后 | sleep(1ms) 平均超时 1.71ms、sleep(8ms) 0.47ms；Timer(8ms) 0.75ms；结论：15.6ms 是系统分辨率，取决于 `timeBeginPeriod(1)`，IDEA 自己会调 | 支持“15.6ms 不是恒定常量”，但没有解释 2026-11-14 的抬高 |
| `docs/archive/reports/VERSION-0.9.126.md:155` | 0.9.126 时期 | “Timer 在本机实测被钉在 15.61ms / 约 64fps” | 与 `MEASURED-FACTS` 的 Timer 0.75ms 超时、`VSleep2` 的 5.75ms 冲突 |
| `docs/COMPATIBILITY.md:130` | 早期 | “`Thread.sleep` + `onSpinWait`，本机 Windows 实测 1.56ms 精度” | 与 2026-11-14 的 sleep 中位 15.5ms 冲突 |
| `docs/archive/ARCHIVE-AUDIT-C.md:124` | 审计期 | 把“`Thread.sleep` 精度 15.6ms”判为错误归因，认为那是 `javax.swing.Timer` 的量 | 与 `VSleep2` 的“Timer 也没有 15.6ms 台阶”再次冲突 |
| `tools/settings-probe/VSleep2.java:9` | 当前源码注释 | “V-SLEEP 第一轮实测……两者都没有 15.6ms 台阶” | 是历史运行的解释，不是 2026-11-14 结果 |

**结论：仓库内至少有三套互相矛盾的计时器观测**（sleep 1.56ms / sleep 15.6ms；Timer 5.67ms / Timer 15.61ms；Timer 无/有 15.6ms 台阶）。本轮**没有**找到能统一它们的证据。

### 5.3 哪些是实测支持，哪些只是候选解释

| 陈述 | 证据等级 |
|---|---|
| 2026-11-14 两次门禁都观测到 `sleep(12)`≈15.4ms、`sleep(16)`≈31ms、`Timer(5)`≈15.6ms、`sleep(5)`≈15.5ms | **实测支持**（基线 REPORT 两次运行，数字一致） |
| 同一 JDK 25.0.2 在 2026-10-26 观测到这些档位接近请求值 | **实测支持**（`build/run/*.txt`） |
| “Windows 固定 15.6ms 台阶是根因” | **候选解释，未证明**；与 `MEASURED-FACTS` 的 `timeBeginPeriod(1)` 说明、`VSleep2` 的历史结论冲突 |
| “JVM/IDE 退出导致 timer resolution 回落” | **候选解释，未证明**；本轮没有在门禁运行时采集进程/定时器状态 |
| “JDK 25.0.2 与当时的 JVM 参数不同” | **候选解释，未证明**；两次 10 月记录也是 JDK 25.0.2 |
| “系统电源计划/负载导致” | **候选解释，未证明**；未采集 `powercfg` |
| “探针测量顺序/预热不足” | **候选解释，未证明**；探针有 warmup，但两次门禁都复现；同轮内 S-1=`sleep(5)=5.67ms` 与 W-3=`sleep(5)=15.5ms` 的相反结果支持该候选 |

### 5.4 后续如何在不影响用户 IDE 的情况下核实

1. 在**没有其他门禁、没有用户主动操作**的时间窗，单独运行 `VSleep` / `VSleep2`（仍走门禁脚本，不并发），记录 `java.version`、`os.version`、完整输出、开始/结束时间。
2. 运行前后读取系统定时器请求状态：`powercfg /requests`（可能需要管理员；只读，不修改电源计划）或 `NtQueryTimerResolution` 的只读调用；记录是否有进程持有 1ms 分辨率。
3. 对照三种条件：IDE 未运行 / IDE 运行但空闲 / IDE 正在打字；每种条件各跑一次，不启动或关闭用户的 IDE，只利用现有会话。
4. 记录 `Get-Process` 中是否有高精度定时器占用者；不安装 profiler、不附加 JVM、不抓线程 dump。
5. 如果条件允许，未来单独授权一个**只读诊断类**（不进门禁、不改探针）记录 `timeBeginPeriod` 前后 `Thread.sleep` 中位；本轮不新增文件。
6. 结论只写“在什么条件下观测到什么”，不写“根因就是 15.6ms”。

---

## 6. 抓取失败与阻塞（如实记录）

| 目标 | 通道 | 错误原文/结果 |
|---|---|---|
| `https://plugins.jetbrains.com/docs/intellij/threading-model.html` | WebFetch | `Unable to verify if domain plugins.jetbrains.com is safe to fetch. This may be due to network restrictions or enterprise security policies blocking claude.ai.` → 改用 `search1api.crawl` 成功 |
| `https://plugins.jetbrains.com/docs/intellij/performance.html` | WebFetch | 同上域名错误 → 改用 `search1api.crawl`，得到重定向页（未记录状态码） |
| `https://docs.oracle.com/en/java/javase/21/docs/api/java.desktop/javax/swing/RepaintManager.html` | WebFetch | 同上域名错误 |
| `https://docs.oracle.com/en/java/javase/21/docs/api/java.desktop/java/awt/Component.html#repaint()` | WebFetch | 同上域名错误 |
| 上述两个 Oracle 页面 | `search1api.crawl` | `ECONNRESET: The socket connection was closed unexpectedly.` → 改用本机 JDK 25 `src.zip` |
| `https://blog.jetbrains.com/...` | WebFetch | 未尝试 WebFetch；直接用 `search1api.crawl` 成功 |

**没有把搜索摘要当成原文。** 搜索只用于定位 R1 的实际 URL；R1/R2 的关键句都来自抓取到的正文。

---

## 7. 复现命令（本轮实际使用）

```bash
# 起点
git status --porcelain
git log -1 --oneline
git diff --exit-code 907b1bb..HEAD -- src/main/java tools/settings-probe   # 本轮实测 exit 1，但 diff 全为注释
git diff --stat 907b1bb..HEAD -- src/main/java tools/settings-probe

# 日志覆盖统计
L="$LOCALAPPDATA/JetBrains/IntelliJIdea2026.1/log/neovide-cursor-diag-12892.log"
wc -l "$L"
for p in tick paint frame trail branch xshape dlag edt clear boot evt geom; do
  printf "%-8s %s\n" "$p" "$(grep -c "^\\[$p\\]" "$L")"
done

# 每 animator 的 n / 记录行 / 慢帧计数（本轮用 awk，见 §4.3）
# 分位数（sort -n + awk）
```

> 说明：`git diff --exit-code 907b1bb..HEAD -- src/main/java tools/settings-probe` 的退出码是 **1**，因为基线后有一次**只改注释**的提交（`4fc5afa`）。`tools/settings-probe` 零 diff；`src` 的 4 个文件差异全部是注释/javadoc（见 [comment-audit REPORT](../2026-11-14-comment-audit/REPORT.md) §4.1 的 `ALL_CODE_EQUIVALENT`）。这不是可执行代码变化。
