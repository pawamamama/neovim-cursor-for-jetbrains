# IntelliJ / Swing 绘制瓶颈调查计划（下一轮研究设计）

> 建立：2026-11-14 · 状态：**2026-11-15 已执行（只读调查，未改行为）**
> 执行结论见 [INTELLIJ-UI-RENDERING-RESEARCH.md](INTELLIJ-UI-RENDERING-RESEARCH.md)；
> 原始证据见 [../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md](../sessions/2026-11-14-ui-rendering-research/EVIDENCE.md)。
> 本文保留为当时的实验设计，不代表执行结果；"本轮不做"等表述是设计阶段的历史口径。
>
> 相关：[ARCHITECTURE.md](../ARCHITECTURE.md) §2.7/§2.8 · [SCENARIOS.md](../SCENARIOS.md) ·
> [design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md](ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md) §4.5

---

## 1. 为什么要做这次调查

用户对当前观感的判断是"**绝对没有 120/144**"。但现有证据只能证明：

- `CursorDiag` 的 `fps=` 是 **tick 频率**（`CaretAnimator.recordFrameStats` → `frameSummary`）；
- `[paint]` 是 **单次 `paintComponent` 自身耗时**；
- 没有任何证据证明"屏幕按这个频率呈现"。

```
目标到期 → 调度线程投递 → EDT 排队 → tick → repaint 请求 → paintComponent → 屏幕呈现
```

在这条链上，当前只测了第 4 段和第 6 段的一部分。**调查目标不是"证明某个数字"，
而是把每一段的实际时间测出来，指出瓶颈在哪一段。**

---

## 2. 用户指定的资料（下一轮必须读原文并记录实际 URL）

| # | 入口 | 要回答的问题 |
|---|---|---|
| R1 | `https://blog.jetbrains.com/` → 定位 *Investigating IntelliJ Platform UI Freezes* | 官方如何区分 EDT 阻塞、长任务、绘制瓶颈；推荐什么工具/采样方法 |
| R2 | `https://plugins.jetbrains.com/docs/intellij/threading-model.html` | EDT、read/write action、后台任务与绘制之间的约束；哪些工作必须在 EDT |
| R3 | `https://plugins.jetbrains.com/docs/intellij/performance.html` | 插件 UI freeze 的诊断步骤与性能守则；若链接迁移，记录新地址 |

**下一轮要求**：

- 记录每篇原文的实际 URL、访问日期、关键段落摘录（不要只写"看过了"）。
- 区分"官方文档说的"与"本机实验测到的"，两者不能互相替代。
- 若某链接失效，记录迁移后的地址与判断依据。

---

## 3. 要覆盖的技术问题

### 3.1 AWT / Swing 绘制机制

1. 哪些工作必须在 EDT？`paintComponent` 调用链上还有哪些同步开销？
2. `repaint()` 如何排队、合并、触发 `paintComponent()`？重复 repaint 会不会被合并？
3. `RepaintManager` 的 dirty region、双缓冲、与显示刷新率的关系。
4. `JComponent` 覆盖层的透明绘制是否触发父容器重绘/整窗合成。

### 3.2 Timer 与实际刷新

1. 请求 144Hz ≠ 调度线程 144Hz ≠ EDT 投递 144Hz ≠ paint 144Hz ≠ 屏幕 144Hz。
2. 本机 Windows 计时器粒度（已知约 15.625ms 台阶）如何影响 `RenderScheduler` 的精确等待。
3. `SwingUtilities.invokeLater` 在 EDT 繁忙时的排队延迟分布。
4. 165Hz / 240Hz 高刷屏上，上述各层是否还能维持目标节奏。

### 3.3 本项目特有变量

1. 透明覆盖层 + 多层辉光 fill 的 paint 成本。
2. 多光标 / 多 trail / 块选区时 quad 数增长对 paint 的影响。
3. 重绘区域大小（`repaintRegion`）与 dirty region 合并的实际效果。
4. 诊断开启时 `CursorDiag` 的文件写入是否反过来影响帧节奏（测量工具不能改变被测对象）。

---

## 4. 测量分层与口径（先定口径，再测）

| 层 | 定义 | 现有数据 | 下一轮需要 |
|---|---|---|---|
| L-tick | `CaretAnimator.tick()` 的开始到开始 | `[tick]` 的 rawDt / dt | 按场景统计 p50/p95/p99/max |
| L-dispatch | 调度线程到期 → EDT 开始执行 | `sleepLate` + `edtWait`（A0 已拆） | 分布与长尾，按场景 |
| L-paint | `paintComponent` 自身耗时 | `[paint]` cost | 分布、按 quad 数分组 |
| L-repaint | repaint 请求数 vs 实际 paint 数 | 未系统统计 | 合并率、被跳过/合并的帧 |
| L-screen | 屏幕真实呈现 | **无** | 外部工具/录屏/高帧率相机；不得用 tick 冒充 |

**硬规则**：

- 报告必须写明口径（tick FPS / paint FPS / 屏幕 FPS），**不能只写 "FPS"**。
- 平均 FPS 只能做辅助；主指标是**帧间隔分布与长空洞**。
- 没有屏幕呈现证据时，不得宣称达到某个显示帧率。

---

## 5. 指标清单（每段操作输出）

```text
有效操作时长 / tick 数 / paint 数 / repaint 请求数
tick 间隔 p50 / p95 / p99 / max
EDT 等待 p50 / p95 / max（sleepLate 与 edtWait 分开）
paint 自身耗时 p50 / p95 / max
>16.7ms、>33.3ms、>50ms、>80ms 的空洞数量与累计时间
重绘面积 / 光标数 / trail 数 / quad 数
是否空闲与可见 / 配置快照 / jar 版本
```

---

## 6. 实验设计（下一轮，按顺序）

### E1：读原文并建"官方约束清单"

- 完成 §2 的 R1–R3；输出：每条约束 → 本项目对应代码位置 → 是否违反。
- 产物：`docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md`（调查结论，不是计划）。

### E2：只读基线采集（不改代码）

- 用现有 `CursorDiag` 的 `[tick]` / `[paint]` / `[frame]` 输出，按 S01–S08 各录一段。
- 记录配置快照、jar 版本、光标数、操作时长。
- 输出：每场景的 tick/paint 分布与空洞表。

### E3：定位瓶颈层

- 若 tick 间隔已掉：查调度线程与 EDT 等待（`sleepLate` / `edtWait`）。
- 若 tick 正常但 paint 少：查 repaint 合并 / EDT 排队 / 覆盖层合成。
- 若 paint 耗时高：查辉光层数、quad 数、重绘面积。
- **每一步只改测量，不改动画行为。**

### E4：外部呈现验证（如有需要）

- 用高帧率录屏/外部采样验证"paint 次数 ≈ 屏幕呈现次数"。
- 没有外部证据时，报告只能写 "tick/paint 口径"。

### E5：把结论映射回调用链

- 每条结论必须落到 `platform` / `scheduler` / `animation` / `render` / `telemetry` 中的一层。
- 输出"下一步候选修复"，但**不在调查轮实施**。

---

## 7. 工具候选（下一轮核实可用性，不预先承诺）

| 工具 | 用途 | 注意 |
|---|---|---|
| `CursorDiag` 现有日志 | tick/paint/分支/帧汇总 | 诊断本身有开销；需测"关闭诊断"对照 |
| JDK Flight Recorder | CPU/线程/锁/分配 | 采样开销需记录；不能改变动画时序 |
| `jstack` / EDT dump | EDT 阻塞栈 | `EdtWatchdog` 已有类似能力 |
| IntelliJ 内置 profiler / async-profiler | 方法级热点 | 需确认版本兼容与许可 |
| 外部高帧率录屏 | 屏幕呈现 | 分辨率/压缩会影响判读，需固定条件 |

**测量工具必须可关闭，且关闭时行为与未引入时逐位一致。** 这是后续 `telemetry` 边界的硬要求。

---

## 8. 完成标准

本次调查算完成，当且仅当：

1. R1–R3 原文已读，记录实际 URL、日期、关键结论；
2. S01–S08 至少各有一段可复现的 tick/paint 数据；
3. 每一层的分布（p50/p95/p99/max）与长空洞有数字；
4. 能明确回答"当前在哪个阶段达不到目标"，或明确写出"数据不足以判断"；
5. 结论能映射到 `platform` / `scheduler` / `animation` / `render` / `telemetry` 中的一层；
6. 未修改任何动画、调度、绘制行为（只允许加可关闭的测量）。

---

## 9. 本轮明确不做

- 不下载网页、不声称已读原文；
- 不实现可见 FPS 读数 / 状态栏 / UI 控件；
- 不改 `RenderScheduler`、`CaretAnimator` 的调度或 `MAX_DT`；
- 不根据"网上说固定步长好"改时钟；
- 不把 tick 频率写成"真实 FPS"。
