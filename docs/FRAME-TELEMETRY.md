# 帧测量层（C1）使用与口径

> 建立：2026-11-15 · 版本：0.9.161（C1 口径不变；C1.1 detail 层见
> [E01-FRAME-EVIDENCE.md](E01-FRAME-EVIDENCE.md)）· 状态：活文档
> 守门探针：`tools/settings-probe/VFrameTelemetry.java`（T-1…T-12）
> 相关：[SCENARIOS.md](SCENARIOS.md) · [ARCHITECTURE.md](ARCHITECTURE.md) ·
> [design/INTELLIJ-UI-RENDERING-RESEARCH.md](design/INTELLIJ-UI-RENDERING-RESEARCH.md)

---

## 1. 它解决什么问题

旧 `CursorDiag` 测不出「插件内部到底有没有 120/144」：

- `[frame] fps=` 数的是 `frameSeq`，它只在目标刷新**慢路径**自增 → 不是 tick 频率；
- `[tick]` 只记启动 40 帧 / 编辑后 60 帧 / `rawDt>20ms` → 稳态快帧完全看不到；
- `[paint]` 只记 `cost>=4ms` 或状态翻转 → 没有正常 paint 的计数；
- 没有 repaint 请求计数、没有请求→paint 的配对、没有屏幕呈现数据。

C1 是一个**默认关闭、只测不改**的测量层：用户手动开始，窗口内**每一帧都记**，
停止后在后台算统计、写两份小文件。它不改任何动画、调度、绘制行为，不加设置字段，
不进 Tools 菜单，不保存状态。

> **它不是屏幕呈现帧率。** 屏幕呈现需要外部采集（PresentMon / 高速录屏），
> 见下一轮 C2。

---

## 2. 怎么用（用户步骤）

1. `Ctrl+Shift+A`（查找操作）搜索「Neovide 光标：开始帧测量」。
2. 选择场景：`S01`…`S08`（对应 [SCENARIOS.md](SCENARIOS.md)）或「自由」。
   取消弹窗 = 不开始。
3. 按场景描述操作（例如 S01 连续输入约 10 秒）。
4. `Ctrl+Shift+A` →「Neovide 光标：停止帧测量」。
5. 弹出通知显示：场景、时长、`tick/s`、间隔 p50/p99、`>33.3ms` 累计时间占比、报告路径。

自动停止只有两个原因：

| 原因 | 触发 |
|---|---|
| `auto-120s` | 开始后满 120 秒（有独立的 EDT 定时器，**没有 animator tick 也会停**） |
| `buffer-full` | 任一缓冲区写满（不会回绕覆盖） |

插件收尾（IDE 关闭）时若仍在测量，会尝试以 `dispose` 原因出报告；后台线程池已拒绝任务时
只 `LOG.warn`，不静默。

**不保存任何状态**：每次 IDE 启动都是关闭；没有 State 字段、没有设置控件。

---

## 3. 输出

目录：`PathManager.getLogPath()/neovide-cursor-telemetry/`

```
<yyyyMMdd-HHmmss>-<场景 id>-summary.md     汇总（≤ 64 KB）
<yyyyMMdd-HHmmss>-<场景 id>-frames.csv     原始 TARGET tick（行数 = tick 数 ≤ 缓冲容量）
```

- 不自动删除旧文件（文件只在用户手动测量时产生）。
- 不往旧 diag 文件、`idea.log` 写逐帧内容；每次测量最多两行 `LOG.info`（开始/结束）。
- 汇总抬头写两个文件的字节数。

---

## 4. 指标定义

所有时间来自 `System.nanoTime()`；墙钟只用于文件名与报告抬头。

### 4.1 测量对象分类（解决「不用的编辑器也被计入」）

每次 tick 分一类，**只在测量开启时计算**：

| 类 | 判据 | 统计 |
|---|---|---|
| `TARGET` | `isShowing()` 且持有键盘焦点，且不是静态光标 | 进全部分布 |
| `VISIBLE_UNFOCUSED` | 显示中但无焦点（分屏的另一个编辑器） | 只计次数与耗时 |
| `HIDDEN` | `!isShowing()`（后台标签页） | 只计次数与耗时 |
| `STATIC` | 静态光标编辑器（控制台） | 只计次数与耗时 |

`TARGET` 换人时断段，前后不连成一个间隔。

### 4.2 tick 层（只算 TARGET 活动段）

| 名字 | 定义 |
|---|---|
| `tick.interval` | 相邻两次 tick **开始**的时间差 |
| `tick.cost` | tick 开始到结束（`runTick` 包住 `tick()` 的那一层，覆盖所有提前 return） |
| `tick.lateness` | tick 开始 − 该帧到期时刻 `lastDispatchedDueNanos`；**带符号** |
| `dispatch.sleep` | 投递时刻 `lastPostedNanos` − 到期时刻；**带符号**（提前投递为负） |
| `dispatch.edtWait` | tick 开始 − 投递时刻 |
| `tick.missedDeadlines` | 每个间隔 `max(0, ceil(interval / expected) − 1)`；`expected` 用上一帧排定的延迟 `currentDelayNs`。另按显示器刷新周期再算一份 |

### 4.3 repaint / paint 层（只算 TARGET 面板）

| 名字 | 定义 |
|---|---|
| `repaint.request` | 每次实际调用 `panel.repaint(x,y,w,h)`：时刻、请求面积、单调序号 |
| `paint.interval` | 相邻两次 `paintComponent` **开始**的时间差 |
| `paint.cost` | `paintComponent` 方法体耗时（复用现有 `paintStart`） |
| `paint.coalesced` | 本次 paint 覆盖了几个尚未被画的请求 |
| `repaint.toPaint` | 最早一个未画请求的时刻 → 本次 paint 开始（队列延迟） |
| `paint.regionExtension` | 实际裁剪区面积 ÷ 被覆盖请求的面积并集（裁剪区用 `g.getClipBounds(Rectangle)` 读取，不分配） |
| `caret.toPaint` | 光标位置变化事件 → 之后第一次 paint **结束**（最接近「跟手」的内部指标） |
| `repaint.request.area` | 每个 repaint 请求的面积分布（消费原始请求流） |
| `paint.unionArea` | 每次 paint 覆盖的请求面积并集分布 |
| `caret.event.interval` | 相邻光标事件的间隔分布 |
| 丢弃计数 | 未消费请求被丢弃条数、非 TARGET 条目溢出条数（报告里单列一行） |

每个分布都报 `n`、min、p50、p90、p95、p99、p99.9、max、mean（按帧数，nearest-rank）。

### 4.4 时间加权（防 coordinated omission）

活动段总时长；间隔 > `{1.5×期望, 2×期望, 3×期望, 16.7ms, 33.3ms, 50ms, 100ms}` 的
**个数、累计时长、占活动段时长百分比**；按时间积分的 1% low（间隔从大到小累加，
到达总时长 1% 时落在哪个间隔）。

为什么必须有：EDT 卡住时「本该有的帧」根本没被投递，按帧数统计会低估尾部一到两个数量级。

### 4.5 派生速率与固定声明

- `tick/s` = 活动段 tick 数 ÷ 活动段时长；`paint/s` 同理。
- **禁止叫 fps。** 报告固定写一句：
  「以上是插件内部 tick/paint 频率，不是屏幕呈现帧率；屏幕呈现需要外部采集
  （PresentMon / 高速录屏），见下一轮 C2。」

### 4.6 开销

- 关闭时每个钩子 = 读一次 static boolean 后返回；缓冲区为 `null`；不调用 `isEditorFocused()`。
- 开启时热路径只允许 `System.nanoTime()`、基本类型数组写入、int/long 自增。
- 每 256 次钩子调用抽 1 次测自身耗时，报告给出估算总开销及占活动段 EDT 时间的百分比。
- 缓冲区容量：tick / paint / caret 各 32,768 条；**repaint 65,536 条**
  （跨行移动时一帧可能发两次 `repaintRegion`，144fps × 2 = 288 条/秒，
  120 秒需要 34,560 条，1 倍容量会在约 113.8 秒提前停止）。
  内存估算约 5.5 MB（报告抬头会写实际值）。

---

## 5. CSV schema（与代码常量逐字一致）

`TelemetryReportWriter.CSV_HEADER`：

```text
schema=1,tick_seq,trace_id,start_ns,end_ns,due_ns,posted_ns,expected_delay_ns,active,prewarm,tick_cost_ns,dispatch_sleep_ns,dispatch_edt_wait_ns,tick_lateness_ns
```

列含义：

**表头与每一行都是 14 列。** 第一列表头写作 `schema=1`，数据行固定写 `1`；
标准 CSV 解析器按首行读列名时不会错位。

| 列 | 含义 |
|---|---|
| `schema` | 固定 `1`（表头单元格写作 `schema=1`） |
| `tick_seq` | TARGET tick 序号（0 起） |
| `trace_id` | animator 的 `identityHashCode` |
| `start_ns` / `end_ns` | tick 开始 / 结束（`System.nanoTime()`） |
| `due_ns` | 该帧到期时刻；空 = 未知 |
| `posted_ns` | 调度线程投递时刻；空 = 未知 |
| `expected_delay_ns` | 上一帧排定的延迟 |
| `active` | 1 = 本帧有动画（与 `recordFrameStats(now, active)` 同源） |
| `prewarm` | 1 = 落在开始后前 500 ms（计入次数，不进分布） |
| `tick_cost_ns` | tick 方法体耗时 |
| `dispatch_sleep_ns` | 投递时刻 − 到期时刻；**负值保留** |
| `dispatch_edt_wait_ns` | tick 开始 − 投递时刻 |
| `tick_lateness_ns` | tick 开始 − 到期时刻 |

**为什么 CSV 只有 tick 行**：任务要求 CSV 行数 ≤ 缓冲容量，而 paint / repaint / 光标事件
也是每类有界数组。只导出 tick（一帧一行）才能同时满足两者；其它流的原始样本在内存中
参与统计（请求面积、并集、事件间隔等分布）后释放，结果见汇总。

---

## 6. 这份报告**不能**证明什么

- 屏幕呈现帧率（需要 PresentMon / 高速录屏，C2）；
- `RepaintManager` 的双缓冲复制耗时；
- 透明覆盖层导致的父组件绘制耗时；
- EDT 被谁占住（C1 不抓线程栈）；
- 手感好坏（只能由用户实机裁决）。

`System.nanoTime()` 与 PresentMon 的 QPC 时间戳能否直接对齐**未验证**；
CSV 保留原始 `nanoTime` 只是为 C2 留口子，不构成可对齐的声明。

---

## 7. 旧日志层的关系

- 旧 `CursorDiag` / `EdtWatchdog` 的格式与行为**不动**（`build/analyze-log.ps1`、
  `diag/extract.py` 按固定顺序解析）。
- 只修正 `CursorDiag` 里与源码矛盾的一处注释（`real` 不是「屏幕上每秒刷新多少次」）。
- 若 `diagLogging` 开着，报告首行标「**受旧诊断日志干扰，不作结论**」——
  旧日志开着时 EDT 看门狗也在跑，它自己就是被测 EDT 的负载。
