# PROMPT · 2026-11-15 · C1 帧测量层（可关闭、只测不改）

> 状态：已执行（见同目录 REPORT.md，2026-11-15）
> 角色：执行会话。按本任务书实现、验证、安装并写 REPORT。
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 分支：先在 `main` 做 §2.2 的 docs 提交，再在新分支 `feat/frame-telemetry-c1` 上开发（见 §2.3）
> 基线：0.9.160（已装；读 jar 内 `META-INF/plugin.xml`）；HEAD 用 `git log -1` 实测
> 新版本号：**0.9.161**
> 类型：`tooling`（新增测量层）；**`behavior_change: none`**（测量关闭 = 与 0.9.160 逐位同行为；测量开启也不改动画/调度/绘制，只多记录）
>
> 本文件自包含。不需要回翻其他会话；不要执行任何旧 PROMPT。

---

## 0. 用户原话与已拍板的决定

用户原话（逐字）：

> 「写吧，记住日志层老大的坑了，建议找找网上一般怎么写，曾经日志吧把不用的编辑器也计入了，然后承保txt log 日志 然后不合理的探测时间 还有早期开启日志影响帧率性能等，开始写吧 要解决这些问题」
>
> 「你来·写」

（「承保」按上下文是「撑爆」：txt 日志被写爆。）

决策会话用选项问过、用户已选：

| 问题 | 用户选择 |
|---|---|
| 测量怎么开始/停止 | **「查找操作」里开停**：Ctrl+Shift+A 搜「Neovide 光标：开始帧测量 / 停止帧测量」；**不进 Tools 菜单、不进设置页、不保存状态**；开始时选场景 S01–S08 或「自由」；停止后写报告并弹一条通知显示关键数字；超过 120 秒自动停 |
| 做完要不要安装 | **直接安装**：先 `-DryRun`，再 `-NoStart` 真装；IDE 正在运行导致装不了就停下报告，**不替用户关 IDE** |

背景（为什么做 C1）：上一轮只读调查（`docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md`）证明现有日志**测不出**用户问的「到底有没有 120/144」——`fps=` 不是 tick 频率，`[tick]`/`[paint]` 是有偏采样，没有 paint 次数、没有 repaint 合并率、没有屏幕呈现数据。C1 先把**插件内部**能测的层测准；屏幕呈现（PresentMon/高速录屏）是下一轮 C2。

### 开工声明

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现 → 验证 → 审查 → REPORT
已读：§三 / §四
```

先读：`D:\claudework\_templates\claude-workspace-workflow.md` §三/§四、`CLAUDE.md`（全文，尤其 §二、§五 陷阱 2/3/4/5/9、§7.0、§8）、`docs/CHANGE-CONTRACT.md`、`docs/SESSION-PROTOCOL.md`、`docs/ARCHITECTURE.md` §2.7/§2.8、`docs/SCENARIOS.md`、`docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md`、`docs/sessions/2026-11-14-ui-rendering-research/EVIDENCE.md` §3–§4。

先复述：**你新增一个默认关闭、只在用户手动开始时才工作的测量层；它不改任何动画、调度、绘制行为，不加设置字段，不进 Tools 菜单；旧 `CursorDiag` 日志格式不动。**

---

## 1. 旧日志层的坑（每条都有证据；C1 必须在设计上规避）

> 行号是 2026-11-15 刻度，动手前按方法名 `grep` 复核，不照抄。

### P1 · 不用的编辑器也被计入

| 证据 | 出处 |
|---|---|
| 插件给**所有有项目的编辑器**挂 animator，只跳过终端；控制台（`CONSOLE`）也挂 | `ui/NeovideCaretManager.java:378-414` |
| 2026-10-28 日志：5 个从未显示的编辑器各刷约 4,880 次 not-showing，≈ 720 次 EDT 任务/秒全是空转（0.9.100 已改为隐藏降到空闲档，但它们**仍然在 tick**） | `ui/CaretAnimator.java:1733-1737`、`:1815-1818` |
| 0.9.160 真实日志：11 个 animator（含 CONSOLE）；其中 9 个只有启动 40 帧记录，之后不可见 | `EVIDENCE.md` §4.2/§4.3 |
| `activeFps` 窗口从首个 active 帧起算、≥5s，空闲时间进分母 | `ui/CaretAnimator.java:1868-1934`；`EVIDENCE.md` S-9 |

**C1 规则**：统计只算「**测量对象**」——当前持有键盘焦点、正在显示的那个编辑器（定义见 §4.2）。其它 animator 只计次数和耗时，**不进任何分布**，单列一张表（这张表本身就是 S08「隐藏编辑器吃不吃预算」的证据）。

### P2 · txt 日志被写爆

| 证据 | 出处 |
|---|---|
| `[dlag]` 曾每 tick 一行：178,089 行里 169,993 行（95.5%）是它，**40 分钟撞上总闸** `TOTAL_MAX_LINES=200,000` / 16 MiB，之后**所有**诊断一起停，用户 2026-11-10 的取证因此丢了整段 | `ui/CursorDiag.java:1336-1341`、`:128`、`:154` |
| 每 animator 5,000 行预算：0.9.160 日志里主编辑器 `1895410034` 在 16:11:21（开机约 1 分钟）就撞上限，之后慢帧**全部未记录** | `ui/CursorDiag.java:974`；`EVIDENCE.md` §4.3 |
| 文本日志：每帧拼字符串、逐行写 | `ui/CursorDiag.java:143-167` |

**C1 规则**：**不写逐帧文本行**（不写 diag 文件、不写 `idea.log`）。逐帧数据只进内存里预分配的定长原始数组；停止后由后台线程算统计，写**一份**小的汇总（Markdown）和**一份**有上限的原始数据（CSV）。总量有硬上限，见 §4.6。

### P3 · 不合理的探测时间（采样有偏、窗口乱、阈值高）

| 证据 | 出处 |
|---|---|
| `[tick]` 只在：启动后 40 帧 / 编辑后 60 帧 / `showing && rawDt>20ms` / 每种 note 首次——144Hz 目标间隔 6.94ms，**7–20ms 的卡顿完全看不见** | `ui/CursorDiag.java:1178-1181`；`EVIDENCE.md` S-10 |
| `[paint]` 只记 `cost>=4ms` 或状态翻转；全会话 5 行 | `ui/CursorDiag.java:1252-1297`；`EVIDENCE.md` §4.4 |
| `[frame] fps=` 数的是 `frameSeq`，它只在目标刷新**慢路径**自增（唯一自增点 `:2442`；`:2229-2249` 快速路径直接返回）→ 不是 tick 频率 | `ui/CaretAnimator.java:2229-2249`、`:2442`；决策会话已独立复核 |
| 两个“fps”自相矛盾：同一会话 `realFps` p50=10.3，`activeFps` p50=65.7 | `EVIDENCE.md` §4.4 |
| `recordFrameStats` 1 秒窗口，只在 `LOG.isDebugEnabled()` 时输出 | `ui/CaretAnimator.java:1868-1935` |
| 看门狗：50ms 投一次空任务、等待 >200ms 才抓栈、最多 20 次、**5 分钟无卡顿自动退出**；0.9.160 日志里 16:15:51 退出后，后面约 58 分钟**零 EDT 覆盖** | `ui/EdtWatchdog.java:37/50/58/85`；`EVIDENCE.md` §4.4 |
| `sleepLate` 负值（调度线程提前 ≤1ms 投递）被打印成 `?`，与“缺字段”混在一起 | `ui/CursorDiag.java:1201`；`ui/RenderScheduler.java:47/486` |

**C1 规则**：测量窗口由用户**明确**开始/停止；窗口内**每一帧都记**，不采样、不设记录阈值、不设“空闲 N 分钟自动退出”。唯一的自动停止是 120 秒上限与缓冲区满，且**停止原因必须写进报告**。所有带符号的量保留符号。

### P4 · 开日志本身影响帧率（观察者效应）

| 证据 | 出处 |
|---|---|
| 每行日志在 **EDT 上**：拼字符串 → `synchronized (FILE_LOCK)` → 写文件 → **`flush()`**（「立即落盘」） | `ui/CursorDiag.java:143-167` |
| `enabled()` 每次调用都先 `Boolean.getBoolean(...)` 查系统属性 | `ui/CursorDiag.java:315-316` |
| 看门狗开着时每秒往 EDT 投 20 个任务——它自己就是被测 EDT 的负载，把 `dispatchLag` 读数拉悲观 | `ui/EdtWatchdog.java:37`；`docs/archive/reports/CODE-AUDIT-2026-10-30.md` U-M-15(c) |
| 用户反馈「早期开启日志影响帧率性能」 | 用户原话；**没有找到量化数字**，以上是机制层面的静态证据 |

**C1 规则**：热路径（每 tick / 每 paint / 每次 repaint 请求都会跑的代码）**只允许** `System.nanoTime()`、基本类型数组写入、int/long 自增。禁止分配对象、加锁、I/O、拼字符串、打日志、查系统属性。测量关闭时每个钩子只多**一次 static boolean 读取**。报告里必须带“测量自身开销估算”（§4.5）。若旧诊断日志（`diagLogging`）开着，报告首行标「**受旧诊断日志干扰，不作结论**」——旧日志开着时看门狗也在跑。

### P5 · 命名与口径撒谎

- `CursorDiag.java:750-756` 注释称 `real` 「就是屏幕上每秒刷新多少次」，与源码矛盾（只数慢路径帧）。
- 新层**一律不用 “fps” 命名**任何内部计数：用 `tick/s`、`paint/s`，报告固定声明「这不是屏幕呈现帧率」。

### P6 · 静默失败（历史）

- `CursorDiag` 写文件失败曾经静默（U-H-7，已修）；看门狗读非 volatile 字段（U-M-11，已修）。
- **C1 规则**：任何写报告失败、统计失败都要 `LOG.warn` + 错误通知；不吞异常、不悄悄降级。

---

## 2. 起点、docs 提交与分支

### 2.1 起点检查（在主仓库 `D:\deepseekwork\neovim-cursor-pr`）

```bash
git status --porcelain
git log -1 --oneline
git diff --exit-code -- src tools
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

预期：`src`/`tools` 无工作区改动；D0 退出码 0。`git status` 应只看到下列文档类改动：

- 已修改：`docs/INDEX.md`、`docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md`
- 未跟踪：`docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md`、`docs/sessions/2026-11-14-ui-rendering-research/`、`docs/sessions/2026-11-15-frame-telemetry/`
- 未跟踪（**历史文档，永不提交、永不删除**）：`docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-COCO.md`、`HANDOFF-TO-OPUS5.md`、`docs/sessions/2026-11-10-shape-golden/DECISION-STATE.md`、`MERGE-PLAN-0.9.160.md`

出现清单外的已跟踪改动 → 停止，不覆盖、不混提交。

### 2.2 先做一个只含文档的提交（在 `main` 上，用户已通过交付本 PROMPT 授权）

**逐路径** stage（禁止 `git add -A` / `git add .`）：

```bash
git add docs/INDEX.md docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md docs/sessions/2026-11-14-ui-rendering-research docs/sessions/2026-11-15-frame-telemetry
git status --porcelain
```

确认四份 2026-11-10 历史文档**仍是 `??`**、未被 stage，然后提交：

```text
docs: 收录 UI 绘制只读调查报告、决策审查与 C1 任务书

- 2026-11-14 UI 绘制只读调查：REPORT / EVIDENCE / NOTIFY-REVIEW / DECISION-REVIEW
- 正式调查结论 docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md，研究计划状态更新
- C1 帧测量层任务书 docs/sessions/2026-11-15-frame-telemetry/PROMPT.md
- 零代码改动：src / tools 无 diff，D0 零 diff
```

（末尾署名行按你所在会话 system-reminder 给出的为准。）

### 2.3 开发分支

- 若你的会话**已经在应用创建的 worktree 里**：确认该分支还没有自己的提交，`git merge --ff-only main` 跟上 §2.2 的提交，然后在这个分支上开发（分支名沿用应用给的即可，REPORT 里写清）。
- 否则：

```bash
git worktree add .claude/worktrees/frame-telemetry-c1 -b feat/frame-telemetry-c1 main
```

之后所有编译/门禁都带 `-Repo <你的 worktree 根>`（不带会编译主仓库 → 假绿）。**不要**在主仓库 checkout 切分支。

---

## 3. 业界做法（决策会话已读原文；你可以引用，不必重新联网）

| 原则 | 来源（2026-11-15 读取） | 落到 C1 |
|---|---|---|
| 测的是**帧间隔**，FPS 只是倒数；百分位是“按帧数”算的，不是“按时间” | CapFrameX《Explanation of different performance metrics》 https://www.capframex.com/blog/post/Explanation%20of%20different%20performance%20metrics | 主指标是间隔分布 |
| 按帧数的 P1/P99 会掩盖长停顿：20s 录制里 4 个 500ms 卡顿 = 10% 的时间在卡，但只占 1% 的帧；应同时报「低于阈值的累计时间」和按时间积分的 x% low | 同上（“threshold” 与 “x% low integral” 两节） | §4.4 的时间加权指标 |
| **Coordinated omission**：闭环测量在系统卡住时“少测了样本”，尾部被低估一到两个数量级；修正法是按**预定开始时刻**计延迟 | idle-ti.me《Coordinated Omission: Why Your Latency Numbers Lie》 https://idle-ti.me/blog/coordinated-omission/ （Gil Tene 提出；HdrHistogram） | 本插件调度是闭环（`framePending`：每 animator 同时只有一个在途 tick，`RenderScheduler.java:499-505`）；EDT 卡住时“本该有的帧”根本没被投递 → 必须报「错过的截止次数」和按到期时刻算的迟到 |
| Swing 绘制延迟的四个来源：**队列延迟**（EDT 上别的事件排在前面）、**请求被跳过**（多次 repaint 合并成一次 paint）、**区域被扩大**（dirty region 取并集）、**双缓冲开销**；透明组件还会先画父组件 | Pavel Fatin《Low-latency painting in AWT and Swing》 https://pavelfatin.com/low-latency-painting-in-awt-and-swing/ （他的工作促成了 IntelliJ 零延迟输入） | §4.4 的 repaint 配对、合并数、区域扩大比；双缓冲复制与父组件绘制**测不到**，必须写进“不能证明” |
| 屏幕呈现是另一层：`MsBetweenPresents`（提交间隔）≠ `MsBetweenDisplayChange`（屏幕实际换帧间隔）；有 `--qpc_time` 输出 QPC 时间戳 | Intel PresentMon README-ConsoleApplication https://github.com/GameTechDev/PresentMon/blob/main/README-ConsoleApplication.md | **不在 C1 做**；但 CSV 保留原始 `System.nanoTime()`，为 C2 对齐留口子。`nanoTime` 与 QPC 能否直接对齐**未验证**（foojay 指出 JFR 时间戳在 Windows 上是 QPC 加 JVM 相对偏移），C1 不得声称可对齐 |
| JFR 自定义事件开销低，但要 `jcmd`/JMC 才能开录和读 | Oracle《Flight Recorder API Programmer's Guide》(JDK 25) | **不采用**：用户要的是开停即得、能直接读的报告；不加依赖 |
| HdrHistogram 适合长期高频记录 | 同 coordinated omission 文 | **不引入依赖**：窗口有上限（≤120s），原始数组停止后在后台排序即可 |

---

## 4. 设计契约（必须做到；实现细节可自定，但要在 REPORT 里说明）

### 4.1 入口（用户已选）

1. `plugin.xml` 注册两个动作，**只注册、不 `add-to-group`**（所以不进 Tools 菜单，只能 Ctrl+Shift+A 找到）：
   - `NeovideCursor.FrameTelemetry.Start`，文案「Neovide 光标：开始帧测量」
   - `NeovideCursor.FrameTelemetry.Stop`，文案「Neovide 光标：停止帧测量」
   - 遵守 `plugin.xml:66-75` 的约定：Tools 菜单仍只有 3 项。
2. 开始：弹一个列表选场景标签：`S01 单行连续输入 ASCII` … `S08 多光标/滚动/隐藏编辑器`（标题照 `docs/SCENARIOS.md`）+ `自由`。选完才开始；取消 = 不开始。已在测量中再点开始 → 通知「已在测量中」，不重开。
3. 停止：结束测量，交后台写报告，完成后弹**一条**通知：场景、时长、测量对象的 `tick/s`、tick 间隔 p50/p99、`>33.3ms` 累计时间占比、报告路径（可点击打开更好，不强制）。写失败弹错误通知。
4. 自动停止：开始后 **120 秒**或任一缓冲区写满，自动停止并照常出报告；原因写进报告与通知。
5. 插件卸载 / IDE 关闭 / 收尾清理（`NeovideCaretManager` 的收尾路径）时若正在测量：尽力出报告（原因 `dispose`）；来不及就 `LOG.warn` 说明丢弃，不得静默。
6. **不保存任何状态**：每次 IDE 启动都是关闭状态。**不加 State 字段、不碰 `SettingsField`、不碰设置面板**（所以 §7.0 的六层链路与 `VPreset`/`VDefaultFreeze`/`VAddSetting` 常数都不应变化——变了就是越界）。
7. 通知需要的话在 `plugin.xml` 注册 `notificationGroup`（项目目前没有任何通知代码，先 `javap` 确认 2026.1 平台的 API 再写）。

### 4.2 测量对象分类（解决 P1）

每次 tick 给 animator 分一类，**只在测量开启时计算**：

| 类 | 判据 | 统计方式 |
|---|---|---|
| `TARGET` | 编辑器内容组件 `isShowing()` **且** 持有键盘焦点（复用现有 `isEditorFocused()`，`CaretAnimator.java:1849-1857`；IDE 窗口失焦时 focus owner 为 null，自然不算）**且** 不是静态光标（`staticCaret`，即 CONSOLE） | 进全部分布 |
| `VISIBLE_UNFOCUSED` | 显示中但无焦点（分屏的另一个编辑器） | 只计次数、tick 总耗时、paint 次数 |
| `HIDDEN` | `!isShowing()` | 同上 |
| `STATIC` | 静态光标编辑器 | 同上 |

- 焦点在测量中切换：`TARGET` 换人时**断开当前段**，前后不连成一个间隔。
- 不得为分类新增 `getOffset` / `visualPositionToXY` / `offsetToXY`（快速路径契约 A9b/A9c/A9d）；不得在关闭时调用 `isEditorFocused()`。

### 4.3 测量窗口与活动段（解决 P3）

- 窗口 = 用户开始 → 停止（或自动停止）。
- **预热排除**：开始后前 500ms 的数据计入次数，但不进分布；报告写明排除了多少。
- **活动段**：`TARGET` 且该帧有动画在进行（用 `tick()` 传给 `recordFrameStats(now, active)` 的同一个 `active` 语义；先读源码确认它的真实含义，写进 REPORT）。相邻两帧都是同一 `TARGET`、同一活动段，才算一个 tick 间隔。
- 空闲帧（`TARGET` 但没动画）单独统计其节奏（空闲档 120ms / 常驻刷新档），**不混进活动段分布**。
- 窗口内**每一帧**都记。没有“慢于 X 才记”、没有“每 N 帧记一次”、没有“空闲 N 分钟退出”。

### 4.4 指标定义（逐条照做；名字照抄进代码与报告）

所有时间来自 `System.nanoTime()`；墙钟只用于文件名和报告抬头。

**tick 层（只算 TARGET 活动段）**

| 名字 | 定义 |
|---|---|
| `tick.interval` | 相邻两次 tick **开始**的时间差 |
| `tick.cost` | tick 开始到结束（在 `runTick` 包住 `tick()` 的那一层测，覆盖所有提前 return） |
| `tick.lateness` | tick 开始 − 该帧的到期时刻 `lastDispatchedDueNanos`；**带符号** |
| `dispatch.sleep` | 投递时刻 `lastPostedNanos` − 到期时刻；**带符号**（提前投递为负，不能变成 `?`） |
| `dispatch.edtWait` | tick 开始 − 投递时刻 |
| `tick.missedDeadlines` | 每个间隔 `max(0, ceil(interval / expected) − 1)`；`expected` 用上一帧排定的延迟 `currentDelayNs`。另用显示器刷新周期（若可得）再算一份 |

`lastPostedNanos` 由调度线程**无条件**写入（`RenderScheduler.java:527`），测量开启时直接读该字段，**不改 `RenderScheduler`**。

**repaint / paint 层（只算 TARGET 的面板）**

| 名字 | 定义 |
|---|---|
| `repaint.request` | 每次实际调用 `panel.repaint(x,y,w,h)` 记一次：时刻、请求面积、单调递增序号 |
| `paint.interval` | 相邻两次 `paintComponent` **开始**的时间差 |
| `paint.cost` | `paintComponent` 方法体耗时（复用现有 `paintStart`，`CaretTrailPanel.java:815`） |
| `paint.coalesced` | 本次 paint 覆盖了几个尚未被画的请求（“请求被跳过”） |
| `repaint.toPaint` | 最早一个未画请求的时刻 → 本次 paint 开始（“队列延迟”） |
| `paint.regionExtension` | 实际裁剪区面积 ÷ 被覆盖请求的面积并集；裁剪区用 **`g.getClipBounds(Rectangle)`**（传入复用的 Rectangle，**不要**用无参版本——它每次分配新对象） |
| `caret.toPaint` | 光标位置变化事件（`CaretAnimator` 已实现 `CaretListener`）→ 之后第一次 paint **结束**；这是“跟手”最接近的内部指标 |

**每个分布都报**：`n`、p50、p90、p95、p99、p99.9、max（按帧数）。

**时间加权（防 coordinated omission，必须有）**：活动段总时长；间隔 > {1.5×期望, 2×期望, 3×期望, 16.7ms, 33.3ms, 50ms, 100ms} 的**个数、累计时长、占活动段时长的百分比**；按时间积分的 1% low（把间隔从大到小累加，到达总时长 1% 的那个间隔）。

**派生速率**：`tick/s` = 活动段 tick 数 ÷ 活动段时长；`paint/s` 同理。**禁止叫 fps。** 报告固定写一句：「以上是插件内部 tick/paint 频率，不是屏幕呈现帧率；屏幕呈现需要外部采集（PresentMon / 高速录屏），见下一轮 C2。」

**非 TARGET 汇总表**：每个 animator 一行：编辑器种类、类别、tick 数、tick 总耗时、paint 数、paint 总耗时。

### 4.5 开销约束（解决 P4）

1. **单写者**：所有记录都在 EDT 上发生（tick、paint、repaint 请求、光标事件都在 EDT）；开关也只在 EDT 上读写（动作在 EDT 执行）。所以热路径**不需要锁、不需要 volatile**。若你发现某个钩子不在 EDT，停下来写进 REPORT §6，不要加锁绕过。
2. 热路径白名单：`System.nanoTime()`、基本类型数组下标写、基本类型自增/比较、读已有字段。**黑名单**：`new`（含自动装箱、lambda 捕获、可变参数）、`synchronized`/`Lock`、任何 I/O、`String` 拼接/`format`、`LOG.*`、`System.getProperty`/`Boolean.getBoolean`、集合类操作。
3. 关闭时：每个钩子 = 读一次 static boolean 后返回；缓冲区为 `null`；不调用 `isEditorFocused()`。
4. 缓冲区：开始时一次性预分配定长基本类型数组（每类流容量 32,768 条；120s×240 次/秒 = 28,800 有余量）；停止时把数组引用交给后台线程，EDT 侧置空；内存估算写进 REPORT（目标 ≤ 8 MB）。写满 → 自动停止，**不回绕覆盖**。
5. **自身开销估算**：每 256 次钩子调用里抽 1 次，用额外一对 `nanoTime` 测这次钩子本身的耗时，报告给出估算总开销及其占活动段 EDT 时间的百分比。
6. 统计与写文件放后台线程（参照 `ui/settings/PluginInfoBar.java:100` 的 `executeOnPooledThread` 用法），**绝不在 EDT 上写文件**。

### 4.6 输出与上限（解决 P2）

- 目录：`PathManager.getLogPath()` 下的 `neovide-cursor-telemetry/`。
- 每次测量两个文件：`<yyyyMMdd-HHmmss>-<场景>-summary.md`（目标 ≤ 64 KB）、`<…>-frames.csv`（原始 TARGET 记录，行数 ≤ 缓冲容量，表头带 `schema=1`）。
- **不自动删除**任何旧文件（文件只在用户手动测量时产生）；报告抬头写本次两个文件的字节数。
- 不往旧 diag 文件、`idea.log` 写逐帧内容；每次测量最多一行 `LOG.info`（开始/结束各一行也可）。
- CSV 列定义写进新文档 `docs/FRAME-TELEMETRY.md`，与代码里的表头常量逐字一致（探针守，见 §6）。

### 4.7 报告抬头必须有（S01–S08 的“配置快照”要求）

插件版本（读运行时插件描述符，不用文件名）、IDE 产品与 build、JBR/JDK 版本、OS；显示器刷新率（编辑器所在屏 `GraphicsDevice.getDisplayMode().getRefreshRate()`，未知写 unknown）与缩放；场景标签；开始/结束墙钟、时长、停止原因（`manual` / `auto-120s` / `buffer-full` / `dispose`）；预热排除量；**全部 `SettingsField.FIELDS` 的键=值**（复用现有遍历模式，不手抄字段名）；`diagLogging` 状态（开着则首行标「受旧诊断日志干扰，不作结论」）；自身开销估算。

结尾固定一节「这份报告**不能**证明什么」：屏幕呈现帧率、`RepaintManager` 的双缓冲复制耗时、透明覆盖层导致的父组件绘制耗时、EDT 被谁占住（C1 不抓栈）、手感好坏（用户裁决）。

### 4.8 旧日志层：只修一处注释，其余不动

- `CursorDiag.java:750-756`：把 “就是「屏幕上每秒刷新多少次」” 改成符合源码的说法（目标刷新慢路径帧率，不是 tick 频率，更不是屏幕刷新率），标 `@verified 2026-11-15`。**只改注释**。
- 其余 `CursorDiag` / `EdtWatchdog` / 旧日志格式**一律不动**（`[frame]/[trail]` 被 `build/analyze-log.ps1`、`diag/extract.py` 按固定顺序解析，见 `CaretAnimator.java:1906-1908`）。

---

## 5. 允许改的文件

**新建**

- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/*.java`（新包；建议按职责拆：开关+钩子、缓冲区、统计、报告写出、两个动作；每文件 < 800 行、每函数 < 50 行）
- `tools/settings-probe/VFrameTelemetry.java`
- `docs/FRAME-TELEMETRY.md`（使用方法 + 指标定义 + CSV schema）
- `docs/sessions/2026-11-15-frame-telemetry/REPORT.md`

**修改（只做本任务需要的最小改动）**

| 文件 | 允许的改动 |
|---|---|
| `ui/CaretAnimator.java` | `runTick` 包住 `tick()` 的计时钩子；分类钩子；`panel.repaint(...)` 调用处的请求钩子；`caretPositionChanged` 的时刻钩子。**不改任何既有逻辑、常量、分支** |
| `ui/CaretTrailPanel.java` | `paintComponent` 的 paint 钩子（复用 `paintStart`）。不改绘制 |
| `ui/NeovideCaretManager.java` | 仅在收尾清理路径加一行“若在测量则结束”（若必须）；其它不动 |
| `ui/CursorDiag.java` | **仅** `:750-756` 注释 |
| `src/main/resources/META-INF/plugin.xml` | 两个 `<action>`（无 `add-to-group`）；必要时一个 `notificationGroup` |
| `tools/settings-probe/build-v-probes.ps1` | 只在注册表里加 `VFrameTelemetry` |
| `CLAUDE.md` §二、`START-HERE.md`、`docs/NEXT-STEPS.md` | 只更新版本行（→ v0.9.161）与探针数（→ 实测值）；**格式不得变**（`VDocCheck` D-1/D-2/D-3 守，见 `VDocCheck.java:76-110`） |
| `docs/ARCHITECTURE.md` | `telemetry` 边界一节：写新层的现状 |
| `docs/SCENARIOS.md` | §0 加一句“采集方法见 `docs/FRAME-TELEMETRY.md`” |
| `docs/INDEX.md` | 本轮会话行改 `P+R` 与一句话结论；第二层加 `FRAME-TELEMETRY.md` 一行。不重写全库计数 |
| `docs/sessions/2026-11-15-frame-telemetry/PROMPT.md` | 只改顶部状态 |

**禁区（改了就是越界，停下回报）**

- `core/**`（含 D0 `core/NeovideConfig.java`）——`animation` 边界不得 import telemetry
- `settings/**`、`ui/settings/**`（不加字段、不加控件）
- `ui/RenderScheduler.java`、`ui/EdtWatchdog.java`、`ui/SpringTrail.java`、`ui/settings/AnimationPreview.java`
- 任何既有探针的断言；`build/install.ps1`、`build/offline-build.ps1`、Gradle 文件
- 用户配置目录（安装脚本自己的备份/还原除外）

---

## 6. 守门探针 `VFrameTelemetry`（先写断言，再写实现）

> 这些探针验证的是**测量工具本身对不对**，不是手感 KPI（用户说过“动画探针不需要了”，指的是用探针定手感；这里不是）。

至少覆盖下面几组；每组至少做**一次变异测试**（故意改坏生产代码 → 对应断言变红 → 恢复全绿；必须删 classes 全量重编译），结果写进 REPORT：

| 组 | 断言 |
|---|---|
| T-1 关闭零开销 | 关闭时缓冲区为 null；对每个钩子连调 100,000 次后线程分配字节增量为 0（`com.sun.management.ThreadMXBean#getThreadAllocatedBytes`，先预热）；关闭时不调用焦点判断 |
| T-2 开启无分配 | 开启后热路径同样 100,000 次调用分配增量为 0 |
| T-3 统计正确 | 用合成时间戳：已知序列的 p50/p99/max、时间加权占比、1% low 积分、`missedDeadlines` 与手算一致 |
| T-4 分类 | 纯函数分类：隐藏 / 无焦点 / 静态光标都不是 `TARGET`；TARGET 换人时断段 |
| T-5 带符号 | 提前投递得到负的 `dispatch.sleep`，不被截断或打成占位符 |
| T-6 repaint 配对 | 合成“3 个请求 → 1 次 paint”：`coalesced=3`、`repaint.toPaint` 取最早请求、区域扩大比计算正确 |
| T-7 自动停止 | 120 秒上限与缓冲区满都会停止，停止原因正确 |
| T-8 输出上限与命名 | 汇总 ≤ 64 KB；CSV 行数 ≤ 容量；报告里内部指标不出现 `fps` 字样；含固定声明句；CSV 表头常量与 `docs/FRAME-TELEMETRY.md` 逐字一致 |
| T-9 热路径源码扫描 | 剥注释后，热路径方法体里不出现黑名单（`new `、`synchronized`、`String.format`、字符串 `+`、`LOG.`、`Files.`、`getProperty`、`getBoolean`） |
| T-10 架构边界 | `core/**` 不 import `ui.telemetry`；旧 `CursorDiag` 逐帧格式未变 |
| T-11 不静默失败 | 输出目录不可写时：返回失败、发出 warn、通知标志置位 |
| T-12 入口 | `plugin.xml` 有两个动作 id、且**无** `add-to-group`；Tools 菜单仍只有原 3 项 |

---

## 7. 必跑命令（不并发；不同会话之间也不许同时跑门禁）

```powershell
# 全量门禁（唯一权威；看最后一行 RESULT）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo <你的 worktree 根>

# D0
git diff --exit-code main -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 禁区零 diff
git diff --exit-code main -- src/main/java/com/github/yyyolo7a79/neovidecursor/core src/main/java/com/github/yyyolo7a79/neovidecursor/settings src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java src/main/java/com/github/yyyolo7a79/neovidecursor/ui/EdtWatchdog.java src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java build/install.ps1 build/offline-build.ps1

git diff --check
```

**门禁预期**：只允许既有的 `VSleep` / `VSleep2` 失败（环境敏感，机制未查明，**不要碰**）；`VFrameTelemetry` 全绿；`VShapeGolden` 5/5；`VDocCheck` 4/4。出现任何其它新红 → 先判断契约变更还是真回归；判断不了就停。不得改既有断言让门禁变绿。

**打包与安装（用户已授权直接安装）**：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.161 -DryRun
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.161 -NoStart
```

1. 装前：把当前 `%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml` 复制到 `D:\deepseekwork\_config-backup\frame-telemetry-<时间戳>\` 并记录 SHA256（新目录，不覆盖旧备份）。
2. 先看 `-DryRun` 输出：丢弃清单必须为空、结构指纹仍是 29（没加字段）；不符就停。
3. 真装；**若脚本因 IDE 在运行而拒绝或要求关闭 IDE：停下，写进 REPORT，不替用户关 IDE。**
4. 装后：读安装 jar 内 `META-INF/plugin.xml` 版本 = 0.9.161；记录安装 jar SHA256；对比装后 XML 与装前快照（逐字段），不一致就停下报告，**不手改用户 XML**。

---

## 8. 验收标准

| 编号 | 标准 |
|---|---|
| AC-1 | 测量关闭时行为与 0.9.160 一致：门禁只有既有 `VSleep`/`VSleep2` 红，`VShapeGolden` 5/5，D0=0，禁区零 diff，T-1 通过 |
| AC-2 | 入口照 §4.1：两个动作只在“查找操作”里，Tools 菜单仍 3 项，无 State 字段、无设置控件（`VPreset`/`VAddSetting`/`VerifyPanel` 常数不变） |
| AC-3 | P1：只有 `TARGET` 进分布，其它 animator 单列汇总（T-4） |
| AC-4 | P2：不写逐帧文本行；两份文件有硬上限（T-8） |
| AC-5 | P3：窗口内每帧都记；预热排除与停止原因写进报告；无记录阈值、无空闲自动退出（只有 120s/缓冲满） |
| AC-6 | P4：热路径零分配、无锁、无 I/O（T-1/T-2/T-9）；报告带自身开销估算；`diagLogging` 开着时报告首行标受干扰 |
| AC-7 | §4.4 全部指标实现并经合成数据验证（T-3/T-5/T-6），含时间加权与 `missedDeadlines`；内部计数不叫 fps |
| AC-8 | 报告抬头字段齐全（§4.7），含全部 `SettingsField` 键值与显示器刷新率 |
| AC-9 | 失败不静默（T-11） |
| AC-10 | T-1…T-12 每组至少一次变异测试，结果在 REPORT 列出 |
| AC-11 | 0.9.161 已安装、jar 内版本已读回、配置逐字段保留；或因 IDE 运行而停下并如实报告 |
| AC-12 | 三份状态文档版本/探针数已更新，`VDocCheck` 绿 |
| AC-13 | `java-reviewer`（或 `code-reviewer`）只读审查无未处理的 CRITICAL/HIGH；函数 < 50 行、文件 < 800 行 |
| AC-14 | REPORT 写清用户验收步骤（§9）与全部未验证项 |

---

## 9. REPORT 要求（按 `docs/SESSION-PROTOCOL.md` 模板）

除模板各节外，必须有：

1. **设计说明**：每个钩子的位置（文件:行）、为什么它在 EDT、`active` 语义的源码确认、内存估算。
2. **P1–P6 逐条对照**：旧问题 → C1 怎么规避 → 哪个探针/证据证明。
3. **微基准（informational，不进门禁）**：钩子关闭/开启时每次调用的纳秒数，写清机器与 JDK。
4. **用户验收步骤**（写给用户照做，用 PowerShell 和绝对路径）：
   1. 重启 IDEA，确认设置里「诊断日志」是关的；
   2. Ctrl+Shift+A → 「Neovide 光标：开始帧测量」→ 选 `S01`；
   3. 按 `docs/SCENARIOS.md` S01 连续输入约 10 秒 → Ctrl+Shift+A →「停止帧测量」；
   4. 看通知里的数字，打开汇总文件；确认分类表里只有当前编辑器是 `TARGET`，控制台/隐藏标签在汇总表里；
   5. 看两个文件的大小；
   6. **手感是否有任何变化由用户判断**——执行会话不得写“手感不受影响”，只能写“代码上不改动画/调度/绘制”。
5. **未验证项**（至少）：屏幕呈现帧率；测量开启对真实帧率的影响（内部自估 ≠ 外部证明，需 C2 的 PresentMon 开/关对照）；`nanoTime` 与 PresentMon QPC 时间戳能否对齐；165/240Hz；双缓冲复制与父组件绘制耗时；S01–S08 实际采集（用户做）。
6. **提交**：在开发分支上提交（三段式提交信息，逐路径 stage）；**不 push、不建 PR、不合并到 main**（用户验收后另行决定）。

---

## 10. 停止条件

- 起点与 §2.1 不符；
- 需要改禁区文件或清单外文件；
- 任何钩子被发现不在 EDT 上执行；
- 热路径无法做到零分配（例如平台 API 本身分配）——停下报告，不要“差不多就行”；
- 门禁出现 `VSleep`/`VSleep2` 之外的新红且分辨不了；
- 安装脚本要求关闭 IDE、丢弃清单非空、结构指纹不是 29、装后配置不一致；
- 需要 push / 建 PR / 合并 / 删除文件或 worktree。

**不做**：改手感、改调度、改绘制、修“吞字”、修 `VSleep`/`VSleep2`、实时 FPS 显示、屏幕录制/PresentMon 集成、抓线程栈、加 State 字段或设置控件。
