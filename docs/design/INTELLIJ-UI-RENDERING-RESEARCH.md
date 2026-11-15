# IntelliJ / Swing 绘制与真实帧率调查（0.9.160 基线）

> 状态：**只读调查已完成；未改生产代码、探针、构建、安装或 UI**
> 日期：2026-11-15（北京时间；UTC 2026-11-14 夜）
> 基线：0.9.160；HEAD 实测 `4fc5afa`
> 任务书：[sessions/2026-11-14-ui-rendering-research/PROMPT.md](../sessions/2026-11-14-ui-rendering-research/PROMPT.md)
> 原始证据：[EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md)
> 执行报告：[REPORT.md](../sessions/2026-11-14-ui-rendering-research/REPORT.md)
>
> **本文是调查结论，不是计划。** 计划见
> [INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md)。
> 证据等级：`[官方原文]` / `[JDK 源码]` / `[当前源码]` / `[已有日志]` / `[静态推断]` / `[待实测]`。

---

## 0. 一句话结论

**现有 `fps=` 不是 tick 频率，`paint` 耗时不是屏幕呈现帧率；已有 0.9.160 日志只能给出“有偏的慢帧样本”，不能给出全帧 tick 分布、paint 次数、repaint 合并率或屏幕 FPS。** 本轮完成了官方资料、当前源码与已有日志的三层核对，并给出后续分层测量方案；没有定位任何“已证明的瓶颈”，也没有修改任何行为。

---

## 1. 对象边界：三份“上游”不要混

| 名字 | 是什么 | 与本轮的关系 |
|---|---|---|
| 真上游 `30d98f9b2.neovide-cursor-1.0.1`（本机 VS Code 扩展） | 用户明确要求对齐的 VS Code 扩展，MIT，唯一物理逻辑在 `neovide-cursor.js` | **本轮不研究它的动画公式**；它的身份/哈希见 [upstream/SOURCE.md](../upstream/SOURCE.md) |
| JetBrains fork 上游 v0.6.0（`D:\deepseekwork\_upstream-compare`） | 另一个派生项目 | 不是真上游；本轮不涉及 |
| Neovide 本体（Rust 项目） | 原始 Neovide 编辑器 | 不是本扩展；本轮不涉及 |

本轮对象是 **IntelliJ Platform / AWT / Swing 的绘制与调度链**，不是上述任何一份动画实现。把“上游怎么做动画”与“插件在当前 IDE 里实际怎么绘制”混为一谈，是上一轮文档失真的来源之一。

---

## 2. 官方资料能证明什么、不能证明什么

### 2.1 R1 · Investigating IntelliJ Platform UI Freezes

- **能证明**：EDT 是单线程；它同时处理输入与 `repaint requests from Swing`；事件应在 16ms 内处理完，否则无法维持 60fps；UI freeze 调查从 `AWT-EventQueue-N` 线程 dump 开始；EDT 常阻塞在锁上。
- **不能证明**：`repaint()` 如何合并、`RepaintManager` 的 dirty region、双缓冲与物理屏幕的关系、如何测屏幕 FPS。R1 是“冻结/锁”指南，不是“绘制吞吐/刷新率”指南。
- URL 与逐字摘录见 [EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md) §1。

### 2.2 R2 · Threading Model

- **能证明**：只有一个 EDT；EDT 也承担写数据；EDT 上的操作必须尽快完成；BGT 通过 `invokeLater()` 把任务切到 EDT；**写锁只能在 EDT 获取，写数据只能在 EDT**；BGT 不应长时间持有读锁，否则 EDT 的写动作会等到 UI 冻结；禁止在 UI renderer 或 `SwingUtilities.invokeLater()` 里修改 PSI/VFS/项目模型。
- **对本项目的含义**：`tick()` 与 `paintComponent()` 都在 EDT；platform 读取、几何计算、日志写盘都会占用 EDT。插件在 EDT 上做 `ReadAction.compute` 读编辑器，属于平台允许的读路径，但它与平台写动作的交互是**候选**等待来源，本轮没有测量。
- 逐字摘录见 [EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md) §1。

### 2.3 R3 · Performance（地址已迁移）

- 任务书给的 `performance.html` 现在只返回重定向页，指向 `psi-performance.html`。
- 新页面是 **PSI Performance**（PSI getter、AST/Document 缓存），**不是** UI freeze 诊断指南。
- 因此 R3 记为“地址迁移、预期内容未取得”，**不拿新页面内容冒充 R3**。

### 2.4 JDK 25 源码（Oracle 一手）

- `RepaintManager` 类注释明确：它把多个 repaint 请求**合并**成一次重绘；`addDirtyRegion` 会把同一组件的旧 dirty region 与新区间**取并集**；`paintDirtyRegions()` 绘制所有标记为 dirty 的组件。
- `Component.repaint()` 注释只说“尽快调用 paint”，没有承诺同步或“一次请求一次 paint”。
- `JComponent.paintComponent` 注释说明：不调用 `super` 时必须遵守 opaque 属性；不遵守会出现视觉伪影。
- `JComponent.setDoubleBuffered` 注释明确：绘制先进入**离屏缓冲**，再复制到屏幕。
- 逐字摘录见 [EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md) §2。

> **边界**：以上 JDK 源码证明“repaint 是请求、会合并、paint 先到离屏缓冲”，但不能证明某个具体帧在物理屏幕上的呈现时刻。屏幕呈现需要外部采集。

---

## 3. AWT / Swing 机制（从调用到屏幕）

### 3.1 EDT 与事件队列

```
AWT EventQueue
  ├─ 输入事件（键盘/鼠标）
  ├─ repaint 请求（Swing）
  └─ invokeLater 任务（本插件的 runTick）
        ↓ 同一线程、按队列顺序执行
      EDT（AWT-EventQueue-0）
```

`[官方原文]` R1：EDT 处理 AWT events，典型例子是输入与 `repaint requests from Swing`。
`[官方原文]` R2：只有一个 EDT；EDT 上的操作必须尽快完成。

**含义**：`runTick()`、`tick()`、`paintComponent()` 与用户输入共享同一条线程。任何一段变长，都会推迟同队列里的其它事件；反过来，IDE 的其它 EDT 任务也会推迟我们的 tick/paint。

### 3.2 `repaint()` 是请求，不是绘制

`[JDK 源码]` `Component.repaint()` 的注释是“as soon as possible”；`RepaintManager` 负责把请求记入 dirty 列表并安排处理；`addDirtyRegion` 会合并同一组件的 dirty region。

**含义**：

- 调用 `panel.repaint(x,y,w,h)` 只代表“请求重绘这块区域”，不代表 `paintComponent` 已经执行，更不代表屏幕已经更新。
- 同一帧内多次 `repaint`、或连续多帧的 `repaint`，可能被合并成一次 `paintComponent`；`RepaintManager` 也可能把多个组件的 dirty region 合并。
- 因此 **repaint 请求数 ≥ paint 次数** 是可能且常见的；没有请求 ID/时间戳就无法计算“合并率”。

### 3.3 `paintComponent()` 何时执行、耗时包含什么

`[当前源码]` `CaretTrailPanel.paintComponent`（`ui/CaretTrailPanel.java:812-843`）：

```java
long paintStart = System.nanoTime();
if (quadCount <= 0 && !hasGhosts) {
    CursorDiag.paintTrace(..., System.nanoTime() - paintStart, true, null);
    return;
}
Graphics2D g2 = (Graphics2D) g.create();
try { ... paintGhosts / paintQuad ... }
finally { g2.dispose(); }
CursorDiag.paintTrace(..., System.nanoTime() - paintStart, false, null);
```

- `cost` 只覆盖**方法体自身**：创建 `Graphics2D`、画 ghost/quad、`dispose`。
- 不包含：EDT 排队时间、`RepaintManager` 处理时间、dirty region 合并、离屏缓冲复制、窗口合成/显示器扫描。
- 所以 `[paint] cost=4ms` 只能说明“这一次 `paintComponent` 方法体花了 4ms”，不能说明“这一帧在屏幕上晚了 4ms”。

### 3.4 双缓冲与屏幕呈现

`[JDK 源码]` `JComponent.setDoubleBuffered`：绘制进入离屏缓冲，再复制到屏幕。
`[当前源码]` `CaretTrailPanel` 没有调用 `setDoubleBuffered`，沿用组件树默认行为。

**含义**：

- `paintComponent` 返回时，像素至少已经写进离屏缓冲；是否已经复制到窗口、是否已经被显示器扫描输出，Java 代码里没有直接证据。
- 本插件没有调用 `Toolkit.sync()`；即使调用，也只能证明“尽量同步”，不能替代外部高帧率采集。
- **结论**：屏幕 FPS 必须用外部录屏/相机验证；内部 tick/paint 计数不能替代。

### 3.5 透明覆盖层与 dirty region

`[当前源码]`：

- `CaretTrailPanel` 构造函数 `setOpaque(false)`（`:487`），`paintComponent` 不画背景、不调用 `super.paintComponent`（`:812-843`）。
- 重绘走 `panel.repaint(x,y,w,h)`（`CaretAnimator.java:1938-1956`），区域先与上一帧区域合并/判断相交（`:3420-3445`）。
- 注释记录：曾试过 `paintImmediately`，实测峰值从 105.6fps 降到 36.9fps，因此保留异步 `repaint`（`:1945-1954`，历史项目实测，本轮未复测）。

**含义**：

- 透明组件可能让父容器/下层组件参与合成；具体代价取决于 Swing/平台实现，本轮没有测量。
- `repaint` 的区域合并是**插件自己**做的（`lastDirtyRegion` + `currentBounds`）；`RepaintManager` 还会再做一次 dirty region 合并。两层合并都可能让“请求数 ≠ paint 数”。
- 没有计数器，无法知道哪一层合并了多少。

---

## 4. 当前链路映射

| 阶段 | 当前调用点 | 已记录字段 | 采样/过滤条件 | 能证明什么 | 不能证明什么 |
|---|---|---|---|---|---|
| 到期 | `CaretAnimator.scheduleNextDue()`（`:1392`）、`nextDueNanos` | `[tick] delayMs`（当前间隔，不是 due 时间戳） | 每帧 | 请求的下一次间隔 | 实际到期时刻、是否被提前/推迟 |
| 调度线程投递 | `RenderScheduler.loop()`（`:282`）、`awaitUntil`（`:247`）、`dispatchDue()`（`:485`）、`lastPostedNanos`（`:527`） | `[tick] sleepLate`（`posted - due`） | 仅 `diagLogging=true`；负值打印为 `?` | 记录到的“投递时已晚多少” | 全量投递延迟分布；负值/缺失无法区分 |
| EDT 排队 | `RenderScheduler.dispatchDue()` → `SwingUtilities.invokeLater`；`CaretAnimator.runTick()` | `[tick] edtWait`（`run - posted`）、`dispatchLag` | 仅 `diagLogging=true`；`[tick]` 有偏采样 | 记录到的“投递后排队多久” | 谁占住 EDT（只有 `EdtWatchdog` >200ms 时抓栈） |
| tick | `CaretAnimator.tick()`（`:1606`） | `rawDt`、`dt`、`recovery`、`cost`、`trails`、`quads` | 启动 40 帧 / 编辑 60 帧 / `showing && rawDt>20ms` / note 首次；每 animator 5000 行 | 记录到的单帧间隔与 tick 自身耗时 | 全帧 P50/P95/P99；稳态快帧分布 |
| repaint 请求 | `CaretAnimator.submitRepaint()`（`:3420`）、`repaintRegion()`（`:1938`）、`panel.repaint(...)` | **无请求 ID / 无计数** | 无 | 代码确实提交了区域重绘 | 请求次数、区域大小分布、合并率 |
| paintComponent | `CaretTrailPanel.paintComponent`（`:812`） | `[paint] quads`、`cost`、`earlyReturn` | 错误/空绘制翻转 / `cost>=4ms` | 慢绘制的方法体耗时、空/非空翻转 | paint 次数、正常耗时、EDT 排队、缓冲复制、屏幕 |
| 屏幕呈现 | **无代码、无字段** | 无 | 无 | 无 | 真实屏幕 FPS、掉帧、撕裂、合成延迟 |

---

## 5. 诊断字段审计（逐条回答 PROMPT §6B）

### 5.1 `sleepLate` / `edtWait` 是否存在、如何定义

`[当前源码]` 存在。

```java
// CaretAnimator.tick() :1611-1620
long dispatchedDue = lastDispatchedDueNanos;
long dispatchLagNs = (dispatchedDue == Long.MIN_VALUE) ? -1L : now - dispatchedDue;
long posted = CursorDiag.enabled() ? lastPostedNanos : Long.MIN_VALUE;
long sleepLateNs = (posted == Long.MIN_VALUE || dispatchedDue == Long.MIN_VALUE)
        ? -1L : posted - dispatchedDue;
long edtWaitNs = (posted == Long.MIN_VALUE) ? -1L : now - posted;
```

- `dispatchLag = now - due`：从“应到期”到“tick 真正开始”的总延迟。
- `sleepLate = posted - due`：调度线程投递时已经晚了多少。
- `edtWait = now - posted`：投递后 EDT 排队多久。
- 三者满足 `sleepLate + edtWait = dispatchLag`（当三段都有效时）。

**已发现的字段缺陷**：`CursorDiag.tickTrace` 打印 `sleepLateNs < 0 ? "?" : ...`（`CursorDiag.java:1201`）。而 `RenderScheduler.dispatchDue()` 允许在 `due` 前最多 1ms 投递（`DUE_TOLERANCE_NANOS`，`:47`、`:486`），此时 `sleepLate` 为负。于是 `sleepLate=?` 同时表示：
1. 字段缺失（`posted`/`dispatchedDue` 为 `MIN_VALUE`）；
2. 调度线程提前投递（负值）。

**后果**：不能用 `?` 的比例判断“缺失率”，也不能把 `sleepLate` 当作非负延迟。后续测量必须改成**有符号**输出，或分别输出 `sleepEarly` / `sleepLate`。

### 5.2 `[tick]`、`[paint]`、`[frame]` 的字段与采样

| 行 | 字段 | 采样/过滤 | 预算 |
|---|---|---|---|
| `[tick]` | `n`（真实 tick 计数）、`rawDt`、`dt`、`recovery`、`showing`、`trails`、`quads`、`panel`、`content`、`delayMs`、`dispatchLag`、`sleepLate`、`edtWait`、`cost`、`note` | 启动后 40 帧 / 编辑后 60 帧 / `showing && rawDt>20ms` / 每种 note 首次 | 每 animator 5000 行；全文件 200,000 行 / 16MB |
| `[paint]` | `quads`、`cost`、`earlyReturn`、`flip`、`error` | 错误状态翻转 / 空绘制翻转 / `cost>=4ms` | 同文件总量闸门 |
| `[frame]` | `frameSeq`、`carets`、`trails`、`layers`、`fps`（realFps）、`activeFps`、`targetMoved`、`offsetMoved`、I1/I4/I5 | `shouldSample(frameSeq)`，每 15 个**慢路径帧** | 每 animator 5000 行 |

**结论**：

- `[tick]` 是**慢帧 + 启动/编辑窗口**样本，不是全帧样本。
- `[paint]` 是**慢绘制 + 状态翻转**样本，不是全量 paint。
- `[frame]` 的采样单位是**慢路径帧**，不是 tick 帧。

### 5.3 `paintComponent` 的 `cost` 是否只是方法自身耗时

**是。** 见 §3.3。它不包含 EDT 排队、`RepaintManager` 合并、离屏缓冲复制、窗口合成、屏幕扫描。

### 5.4 `fps=` 的计数窗口与分母

`[当前源码]` `CursorDiag.frameSummary`（`:690-776`）：

```java
long[] st = sampleStateOf(animatorId);
if (st[0] > 0 && frameSeq > st[0]) {
    long dSeq = frameSeq - st[0];
    long dNs = nowNs - st[1];
    if (dNs > 0) realFps = dSeq * 1e9 / dNs;
}
```

- 分子是 `frameSeq` 差；`frameSeq` **只在目标刷新慢路径递增**（`CaretAnimator.java:2442`，快速路径在 `:2249` 返回）。
- 目标未变时走快速路径；按键后目标已 `markAt`（`:2739`）、弹簧仍在动画的后续帧也走快速路径，`frameSeq` 同样不增。
- 因此 `fps=` 是“目标刷新慢路径帧 / 秒”，不是 tick 频率，也不是动画帧率或 paint 频率。
- `activeFps`（`recordFrameStats`，`:1868-1934`）是“≥5s 实际窗口内 active 帧数 ÷ 窗口时长（首个 active 帧到当前 active 帧）”；空闲时间计入，所以也不是“活动期条件帧率”。

**结论**：`fps=` 不能代表 tick 频率；`activeFps` 不能代表活动期帧率；两者都不能代表屏幕 FPS。

> `[当前源码]` `CursorDiag.java:754-756` 的注释仍称 `realFps` 是“屏幕上每秒刷新多少次”，与上述源码事实矛盾。本轮**不改代码**，只登记为后续注释修正项（不在本轮 PROMPT 权限内）。

### 5.5 是否已有 repaint 请求计数与实际 paint 计数的一一对应

**没有。** 没有任何字段记录 repaint 请求 ID、请求时间、区域；`[paint]` 也没有记录对应的请求。无法计算合并率、跳过率或“请求→paint”的配对。

### 5.6 透明覆盖层、双缓冲、dirty region 的现有实现

- 透明覆盖层：`CaretTrailPanel.setOpaque(false)`；`paintComponent` 不画背景、不调 `super`。
- 双缓冲：未显式设置，沿用 Swing/组件树默认；JDK 源码说明绘制先到离屏缓冲再复制到屏幕。
- dirty region：插件自己先合并 `lastDirtyRegion` 与 `currentBounds`，再调用 `panel.repaint(region)`；`RepaintManager` 还会合并。两层合并都没有计数。

### 5.7 诊断开关关闭时是否仍有可观测开销

`[静态推断]`（不是实机实测）：

- `tick()` 每次调用 `CursorDiag.enabled()` 一次（`:1617`），只有开启时才读 `lastPostedNanos`。
- `paintComponent` 每次绘制都调用两次 `System.nanoTime()`（`:815`、`:817/842`），即使诊断关闭；注释估计两次约 50ns。
- `tickTrace` / `paintTrace` 每次都被调用，但第一句 `if (!enabled()) return;`，关闭时不拼字符串、不写文件。
- `frameSummary` / `trailSnapshot` / `branchTrace` 只在 `shouldSample(frameSeq)` 为真时调用，关闭时不进入。
- `enabled()` 每次都先 `Boolean.getBoolean(PROP_ENABLED)`（系统属性查询），再读服务字段（首次定位服务有锁，之后读字段）。
- **没有文件 I/O** 在关闭时发生。

**结论**：关闭诊断仍有少量调用与两次 `nanoTime`，但量级应在纳秒到微秒；本轮没有做 A/B 实测，不能给出具体数字。后续测量必须把“诊断开关”作为对照条件。

---

## 6. 已有日志能算什么（0.9.160 · 2026-11-14 16:10–17:13）

归属证据、原始行与统计命令见 [EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md) §4。

### 6.1 可算的

- 每个 animator **最后记录到的** tick 计数 `n`。未撞 5000 行上限的可视为该会话最终 tick 计数（例如 `167607198` = 215,551）；撞上限的只是下界。
- 记录到的 `[tick]` 的 `rawDt` / `cost` / `dispatchLag` / `edtWait` 分布（**有偏样本**）。
- 记录到的慢帧计数（>20/33.3/50/80ms）。
- 记录到的 `[paint]` 慢绘制耗时（仅 >=4ms 或翻转）。
- `EdtWatchdog` 抓到的 >200ms EDT 阻塞（本次仅 3 次，均在启动/窗口显示/类加载）。
- `[frame]` 的 `realFps` / `activeFps`（口径见 §5.4）。

### 6.2 明确不能算的

- 全帧 tick 间隔 P50/P95/P99/max（`[tick]` 有偏）。
- paint 次数、paint FPS、正常 paint 耗时分布（`[paint]` 只记慢/翻转）。
- repaint 合并率、请求数、区域分布（无计数）。
- 屏幕真实呈现 FPS、掉帧、撕裂（无外部采集）。
- S01–S08 任何场景的“通过/不通过”（无场景标记、无录制、配置在会话中被改动）。

### 6.3 本次日志的关键数字（只作“记录样本”，不作全帧结论）

- `167607198`：总 tick 215,551；记录 3,419 行；`showing=true` 3,377 行；`rawDt>20ms` 120 行；>33.3ms 41；>50ms 15；>80ms 10；排除首 tick 后 max 307.13ms。
- 记录到的 `showing=true` tick：p50 6.95ms、p95 16.00ms、p99 38.04ms、max 307.13ms。
- `cost`：p50 21µs、p95 126µs、p99 240µs、max 5,100µs。
- `dispatchLag`：p50 0.06ms、p95 14.98ms、p99 37.94ms、max 325.10ms（n=7,021）。
- `edtWait`：p50 0.04ms、p95 10.01ms、p99 29.58ms、max 324.42ms（n=7,958）。
- `sleepLate=?`：showing=true 子集 1,117 行（全量 `[tick]` 1,275）；负值与缺失混在一起。
- `[paint]`：全会话 5 行；其中 4 行 >=4ms（10.288 / 5.141 / 4.159 / 4.155ms），1 行 0µs 空翻转。
- `[edt]`：3 次 ~202ms 启动期阻塞 + 1 次看门狗空闲退出。
- 日志中的 `slopeTicks=100` 与文档基线 `slopeTicks=0` 不同，且会话中多次改参数；**不是受控样本**。

---

## 7. S01–S08 场景矩阵

> 全部为“现有证据 / 缺失数据 / 后续采集步骤”；**没有**任何场景被本轮标为已通过。

| 场景 | 现有证据 | 缺失数据 | 后续采集步骤 |
|---|---|---|---|
| S01 单行连续输入 ASCII | `[branch]` 有 `SHORT` 样本（`charsMoved=0`、`deltaXpx=20`），但无场景标记 | 输入时间戳、每次击键的间隔、与屏幕录制的对齐 | 开诊断→清空日志→以 8–12 字/秒输入 10 字→记录开始/结束标记→导出日志 + 240fps 录屏 |
| S02 单行连续输入中文 | 无 IME 专项样本 | IME 上屏时序、字符宽度、`vp`/`offset`/`dx` | 中文输入法逐词上屏→记录 `[branch]`/`[dlag]`/`[geom]`→与 S01 对照 |
| S03 按住退格连续删除 | 有 `[dlag]` 字段，但没有与 Backspace 绑定的样本；S03 未复现 | 删除键时间线、被删字符是否被拖尾覆盖的屏幕证据 | 按住 Backspace 2s→录屏→对照 `[dlag]`/`[tick]`；未复现前不得改弹簧/渲染 |
| S04 左右方向键跨行回绕 | `[xshape]` 有 280 行；样本 `len=150/108`、`rank=0/1`、`leadAlign=-0.7` | 按键序列标记、跨行瞬间的屏幕录制 | 从第二行行首按住 Left 到第一行行末→记录 `[xshape]`/`[branch]`→对照方向与 rank |
| S05 中文长行上下跨行 | `[xshape]` 存在，但无长中文行专项 | 长行宽度、Down/Up/End/Home 序列、弹回幅度 | 80+ 字中文行→Down/Up/End/Home→记录 `[xshape]`/`[tick]`→量化位移与时间 |
| S06 鼠标点击 + 首次输入 | `VFocusSnap` 探针守门“目标变化恒播动画”；无运行期样本 | 点击时刻、第一次输入、动画是否播放 | 点击第三行→立即输入一个字符→记录 `[branch]`/`[tick]`→与第二次点击对照 |
| S07 切换窗口后回来 | `EdtWatchdog` 只有启动期阻塞；无焦点切换样本 | 切出时长、切回后第一次按键、`recovery`/`dispatchLag` | 切到别的应用 ≥1s→切回→立即按方向键→记录 `[tick]`/`[edt]` |
| S08 多光标 / 滚动 / 隐藏编辑器 | `[boot]` 显示 11 个 animator（含 CONSOLE）；隐藏档 120ms 有源码 | 多光标输入、滚动、切标签的逐帧数据 | 3 个 Alt+Click 光标→同时输入→滚动→切标签→记录 `[tick]`/`[trail]`；`multiCursorNoGlow` 两种取值各一次 |

**所有场景都缺**：jar SHA256、完整 XML 快照、字体/行高、显示器刷新率、操作时长、屏幕录制、原始日志路径。没有这些，不能把“用户口头验收”升级为“场景通过”。

---

## 8. VSleep / VSleep2 台账摘要

> 完整表格与来源见 [EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md) §5；本节只给结论边界。

### 8.1 有实测支持的

- 2026-11-14 两次门禁（首跑 + 复跑）都观测到：`sleep(12)`≈15.4ms、`sleep(16)`≈31ms、`Timer(5)`≈15.6ms、`sleep(5)`≈15.5ms；两次数字接近。
- 同一 JDK 25.0.2 在 2026-10-26 的 `build/run/VSleep.txt` / `VSleep2.txt` 中，这些档位接近请求值（sleep(5)=5.52/5.53、Timer(5)=5.67/5.75、sleep(1)=1.21）。
- 仓库内记录互相矛盾：`MEASURED-FACTS` 说 15.6ms 取决于 `timeBeginPeriod(1)`；`VERSION-0.9.126` 说 Timer 被钉在 15.61ms；`COMPATIBILITY` 说 sleep 1.56ms；`ARCHIVE-AUDIT-C` 说“sleep 15.6ms”是错误归因；`VSleep2` 说两者都没有 15.6ms 台阶。

### 8.2 只是候选解释（不得写成根因）

- Windows 当前没有进程持有 1ms 定时器分辨率（`timeBeginPeriod(1)` 未生效）。
- 门禁运行时的 IDE/JVM 状态或电源计划不同。
- 系统负载/调度策略导致 sleep 被向上取整。
- JDK 25.0.2 的 AWT 初始化顺序或 JVM 参数不同。
- 探针测量顺序/预热不足（两次门禁都复现，可能性较低，但未排除）。

### 8.3 后续核实方式（不影响用户 IDE）

- 在无其它门禁、无用户操作的时间窗单独跑 `VSleep` / `VSleep2`，记录完整环境。
- 运行前后读 `powercfg /requests`（只读；可能需管理员）或 `NtQueryTimerResolution`；不修改电源计划。
- 对照“IDE 未运行 / IDE 空闲 / IDE 打字”三种条件；不启动/关闭用户的 IDE。
- 不安装 profiler、不附加 JVM、不抓线程 dump。
- 只写“在什么条件下观测到什么”，不写“根因就是 15.6ms”。

---

## 9. 后续分层测量方案

> 原则：**先定口径，再测；先证明测量本身不改变被测对象，再信数字。**
> 本轮不实现任何测量代码；以下是下一轮候选任务的设计边界。

### 9.1 tick 口径

- 定义：相邻 `tick()` **开始**的间隔（`rawDt`）。
- 指标：事件数、有效时长、P50/P95/P99/max、长空洞（>16.7 / >33.3 / >50 / >80ms 的数量与累计时间）。
- 要求：**全帧**记录（不是只记慢帧）；按 animator、可见性、active/idle、recovery 分组；排除首帧与 recovery 跨段。
- 现有数据不足：`[tick]` 有偏采样；`[frame] fps=` 不是 tick。

### 9.2 dispatch 口径

- 分两段，不能合并：
  1. `due → posted`（调度线程睡眠/唤醒误差，**有符号**：提前为负，晚为正）；
  2. `posted → run`（EDT 队列等待）。
- 指标：每段 P50/P95/P99/max、长尾；按 animator、按 EDT 繁忙程度分组。
- 现有缺陷：`sleepLate` 负值打印为 `?`；`dispatchLag` 在首帧/重置帧为 `?`；`[tick]` 有偏采样。
- 要求：全帧或固定窗口全量；记录 `due/posted/run` 三个时间戳或可配对的 ID。

### 9.3 paint 口径

- 定义：`paintComponent` **实际执行次数**与每次方法体耗时。
- 指标：paint 次数/秒、cost P50/P95/P99/max、按 `quads`/辉光层数/区域面积分组。
- 要求：记录每一次 paint（或固定窗口全量），区分空绘制（`quadCount<=0 && !hasGhosts`）与非空绘制；不要只记 >=4ms。
- 现有数据不足：`[paint]` 只记慢/翻转；无 paint 计数。

### 9.4 repaint 合并口径

- 定义：`submitRepaint()` / `panel.repaint()` 的请求数、请求区域、请求时间；与 `paintComponent` 的次数/覆盖区域做配对。
- 指标：请求数、paint 数、合并率（请求/paint）、被完全吞掉的请求数、区域并集大小。
- 要求：**事件 ID + 时间戳**；否则只能数“请求数”和“paint 数”，不能证明一一对应。
- 现有数据：完全没有。

### 9.5 屏幕呈现口径

- 只能用**外部**高帧率录屏/相机（如 240/480fps）或独立采样设备。
- 指标：可见光标更新的实际次数/秒、相邻可见更新间隔、掉帧/重复帧、与内部 paint 时间戳的对齐。
- 要求：固定分辨率、刷新率、缩放、字体、行高、录制区域；记录显示器型号与刷新率（165/240Hz 未验证）。
- **禁止**用 `tick`/`paint`/`fps=` 冒充屏幕 FPS。

### 9.6 诊断开销

- A/B 对照：同一场景、同一配置，诊断关闭 vs 开启；比较 tick/paint 分布与屏幕录制。
- 记录：日志文件路径、写入字节/行数、flush 频率、`enabled()` 调用次数、`nanoTime` 次数。
- 要求：测量工具必须可关闭；关闭时行为与未引入时逐位一致；测量本身进入报告（版本、开关、开销）。
- 现有静态推断：关闭时仍有 `enabled()` 调用与两次 `nanoTime`，无文件 I/O；未实测。

### 9.7 S01–S08 人工采集清单（每次都要记录）

```text
jar SHA256（BASELINE-MANIFEST）
完整 NeovideCursorSettings.xml 快照（运行前/后）
IDE 产品与 build（IntelliJ IDEA 2026.1 / 平台 261）
显示器型号、刷新率、缩放、分辨率
编辑器字体、字号、行高
操作序列与时间标记（开始/结束/每次按键）
诊断开关状态、日志文件完整路径
屏幕录制文件（高帧率，含时间戳）
操作者与日期
```

### 9.8 候选结论 → 层（没有实测就不得升级为“已定位”）

| 候选结论 | 层 | 需要的证据 | 当前状态 |
|---|---|---|---|
| EDT 队列等待是主要长尾 | platform | 全量 `posted→run` 分布 + `EdtWatchdog` 栈 | 未测；现有 `edtWait` p95≈10ms 但样本有偏 |
| 调度线程睡眠误差是主要长尾 | scheduler | 有符号 `due→posted` 全量分布 | 未测；`sleepLate=?` 混入负值 |
| `tick` 自身耗时（平台读取/几何）是瓶颈 | animation/platform | 全量 `cost` 分布 + 方法级采样 | 现有 p99 240µs，但样本有偏；不能下结论 |
| `paintComponent` 方法体是瓶颈 | render | 全量 paint 计数/耗时 + quad/层数分组 | 只有 4 条 >=4ms 的慢样本 |
| repaint 合并/EDT 排队导致“画了但没显示” | render/platform | 请求 ID + paint 配对 + 屏幕录制 | 未测 |
| 诊断写盘反过来影响帧节奏 | telemetry | 诊断开/关 A/B + 写盘字节 | 未测 |
| 屏幕刷新率/合成器限制 | platform/render | 外部高帧率录制 | 未测；165/240Hz 未验证 |

### 9.9 下一步候选任务（本轮不实施）

1. **C1（telemetry，只读测量）**：增加可关闭的全量 tick/paint/dispatch 环形缓冲与 repaint 请求 ID；不改调度、动画、绘制。需要单独 PROMPT 与 A/B 开销证明。
2. **C2（manual，无代码）**：按 §9.7 采集 S01–S08 的现有诊断日志 + 屏幕录制；先解决“场景标记/配置快照”问题。
3. **C3（forensic，只读）**：按 §8.3 复核 VSleep/VSleep2 的环境条件；不改探针。
4. **C4（platform，调查）**：若 C1/C2 显示 EDT 等待占主导，再调查 `ReadAction` / 平台写锁交互；不先改代码。
5. **不做**：实时 FPS UI、调度/动画/绘制行为改动、“根据平均 FPS 判断流畅”、用 tick 冒充屏幕 FPS。

---

## 10. 未验证项（必须保留）

1. 真实屏幕呈现 FPS（120/144/165/240Hz）——无外部采集。
2. 全帧 tick 间隔 P50/P95/P99/max ——现有 `[tick]` 有偏。
3. paint 次数与正常 paint 耗时分布 ——`[paint]` 只记慢/翻转。
4. repaint 合并率、请求→paint 配对 ——无 ID/计数。
5. EDT 在稳态动画期间被谁占住 ——`EdtWatchdog` 本次只抓到启动期。
6. `fps=` / `activeFps` 的真实含义是否与用户理解一致 ——本文已证伪其“tick FPS”解释，但没有替代的 tick FPS 数据。
7. VSleep/VSleep2 的机制 ——只有证据台账，没有根因。
8. 165/240Hz 高刷屏行为 ——未测。
9. 透明覆盖层是否触发父容器/整窗合成 ——静态推断，未实测。
10. 诊断关闭时的精确开销 ——静态推断，未 A/B。
11. S01–S08 的自动化或受控采集 ——未做。
12. R3 的预期内容 ——地址迁移，未取得原文。
13. `CursorDiag.java:754-756` 的注释与源码矛盾（`realFps` 不是屏幕刷新率）——本轮只登记，未改代码。

---

## 11. 相关文档

- [INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) —— 本轮之前的实验设计
- [../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md) —— 原始证据
- [../sessions/2026-11-14-ui-rendering-research/REPORT.md](../sessions/2026-11-14-ui-rendering-research/REPORT.md) —— 执行报告
- [../ARCHITECTURE.md](../ARCHITECTURE.md) §2.7/§2.8 —— 调度与诊断现状
- [../SCENARIOS.md](../SCENARIOS.md) —— S01–S08
- [../CHANGE-CONTRACT.md](../CHANGE-CONTRACT.md) —— 下一轮任务的权限边界
