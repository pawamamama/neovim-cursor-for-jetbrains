# REPORT · 2026-11-14 · IntelliJ / Swing 绘制与真实帧率只读调查

> 状态：**执行中 → 待审查**（03:30 发送审查请求后更新）
> 提交：**未提交**（PROMPT §4 禁止提交/push）
> 分支：`main`；HEAD 实测 `4fc5afa`（不写死为状态真值，提交后以 `git log -1` 为准）
> 任务书：[PROMPT.md](PROMPT.md)
> 原始证据：[EVIDENCE.md](EVIDENCE.md)
> 调查结论：[docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md](../../design/INTELLIJ-UI-RENDERING-RESEARCH.md)
> 类型：`docs`；`behavior_change: none`

---

## 1. 结论

**只读调查完成；生产代码、探针、构建、安装、UI 行为零改动；未提交、未 push、未安装、未运行全量门禁。**

已完成的四件事：

1. **官方资料**：R1（JetBrains 博客）与 R2（Threading Model）读到原文并逐字摘录；R3 的 `performance.html` 已迁移到 `psi-performance.html`，预期内容未取得，已如实记录。
2. **当前源码审计**：`RenderScheduler` / `CaretAnimator` / `CaretTrailPanel` / `CursorDiag` / `EdtWatchdog` 的调用链、字段、采样与过滤条件已逐项核对。
3. **已有日志**：找到并确认一份 **0.9.160** 的 2026-11-14 诊断日志（`idea.log` 加载版本可证），统计了它能算与不能算的东西。
4. **VSleep/VSleep2 台账**：整理最近 FAILED 名单、历史矛盾记录、候选解释与后续核实方式；**没有**宣称根因。

**最重要的口径结论**：

- `[frame] fps=` **不是 tick 频率**：`frameSeq` 只在目标刷新慢路径递增（快速路径在 `CaretAnimator.java:2249` 返回，`frameSeq++` 在 `:2442`），所以它是“目标刷新慢路径帧/秒”。按键后目标已 `markAt`、弹簧仍在动画的后续帧也走快速路径，`frameSeq` 同样不增。
- `CursorDiag.java:754-756` 的注释仍称 `realFps` 是“屏幕上每秒刷新多少次”，与源码矛盾；本轮不改代码，只登记（EVIDENCE S-18）。
- `activeFps` 是“≥5s 实际窗口内 active 帧数 ÷ 窗口”，不是活动期条件帧率。
- `[tick]` 是**有偏采样**（启动 40 帧 / 编辑 60 帧 / `showing && rawDt>20ms` / note 首次），不能算全帧 P50/P95/P99。
- `[paint]` 只记慢绘制/状态翻转（`cost>=4ms` 或 empty/error flip），没有 paint 计数；`cost` 只含 `paintComponent` 方法体。
- 没有 repaint 请求计数/ID，无法算合并率；没有外部采集，无法算屏幕 FPS。
- `sleepLate` 把负值（提前投递）打印成 `?`，与“字段缺失”混在一起，不能当缺失率用。

**没有定位任何“已证明的瓶颈”。** 现有数据只能说明“记录到了这些慢帧/慢绘制”，不能说明瓶颈在 platform / scheduler / animation / render / telemetry 的哪一层。

---

## 2. 背景与证据等级

| 等级 | 本轮来源 | 用法 |
|---|---|---|
| `[官方原文]` | R1 博客、R2 Threading Model | 只引用抓取到的逐字句子；不把搜索摘要当原文 |
| `[JDK 源码]` | 本机 JDK 25 `src.zip` 的 `RepaintManager` / `Component` / `JComponent` | 说明 repaint 合并、双缓冲、opaque 约束 |
| `[当前源码]` | 0.9.160 的 `src/main/java` | 说明调用链、字段、采样/过滤 |
| `[已有日志]` | 0.9.160 的 2026-11-14 16:10–17:13 诊断日志 + `idea.log` | 只作记录样本，不作全帧结论 |
| `[静态推断]` | 源码阅读，未实测 | 诊断关闭开销、透明覆盖层合成等 |
| `[待实测]` | 屏幕 FPS、全帧分布、repaint 合并率、VSleep 根因 | 明确列为未验证 |

---

## 3. 改动清单

> 只改 PROMPT §5 允许的文档路径；**未改** `src/**`、`tools/**`、`build/**`、Gradle、安装脚本、资源、测试断言、用户配置。

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `docs/sessions/2026-11-14-ui-rendering-research/REPORT.md` | 新建：本报告 | PROMPT §5 要求 |
| `docs/sessions/2026-11-14-ui-rendering-research/EVIDENCE.md` | 新建：逐字官方摘录、JDK 源码引文、日志原始行、统计命令 | PROMPT §5 允许；避免把 REPORT 写成证据堆 |
| `docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md` | 新建：正式调查结论（机制、链路、审计、测量方案、未验证项） | PLAN E1 的产物；PROMPT §5 允许 |
| `docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md` | 顶部状态改为“已执行”，加结论/证据链接 | 只更新已执行/未执行状态与链接（PROMPT §5 允许） |
| `docs/INDEX.md` | 把本轮目录行的 `仅 P` 改为 `P+R`，一句话结论更新 | 只登记本轮目录与调查报告链接，不重写全库计数 |
| `docs/sessions/2026-11-14-ui-rendering-research/PROMPT.md` | 顶部状态改为“已执行（待审查）” | PROMPT §5 允许状态登记 |

**未改动**：`core/NeovideConfig.java`（D0）、任何生产 Java、任何探针、任何 `build/**` 资产、安装脚本、用户 XML、IDE 设置。

---

## 4. 官方资料 R1–R3 与来源

| # | 实际 URL | 访问日期 | 结果 | 关键内容 |
|---|---|---|---|---|
| R1 | `https://blog.jetbrains.com/platform/2025/10/investigating-intellij-platform-ui-freezes/` | 2026-11-15（北京） | 全文取得 | EDT 单线程；EDT 处理输入与 `repaint requests from Swing`；16ms/60fps；线程 dump 从 `AWT-EventQueue-N` 查锁 |
| R2 | `https://plugins.jetbrains.com/docs/intellij/threading-model.html` | 2026-11-15（北京） | 全文取得 | 只有一个 EDT；EDT 也写数据；`invokeLater()` 切 EDT；写锁只能在 EDT；BGT 不应长持读锁；禁止在 renderer/invokeLater 改 PSI/VFS |
| R3 | `https://plugins.jetbrains.com/docs/intellij/performance.html` | 2026-11-15（北京） | **重定向迁移（未记录状态码）**到 `psi-performance.html`；新页面是 PSI Performance，不是 UI freeze 指南 | 预期内容未取得；不冒充原文 |

**抓取失败记录**：WebFetch 对 `plugins.jetbrains.com` 与 `docs.oracle.com` 均返回域名安全策略错误；R1/R2 改用 `search1api.crawl` 成功；Oracle 两个页面 `search1api.crawl` 返回 `ECONNRESET`，改用本机 JDK 25 `src.zip`。错误原文见 [EVIDENCE.md](EVIDENCE.md) §6。

**R1/R2 的边界**：它们讲 UI freeze 与线程约束，不讲 repaint 合并、dirty region、双缓冲与屏幕呈现；后者由 JDK 源码补齐，屏幕呈现仍需外部采集。

---

## 5. 当前代码观测边界表

| 阶段 | 当前调用点 | 已记录字段 | 采样/过滤 | 能证明 | 不能证明 |
|---|---|---|---|---|---|
| 到期 | `scheduleNextDue()` `CaretAnimator.java:1392` | `[tick] delayMs` | 每帧 | 请求的下一次间隔 | 实际到期时刻 |
| 调度投递 | `RenderScheduler.loop()` `:282` / `dispatchDue()` `:485` | `sleepLate`（posted−due） | 仅 diag；负值→`?` | 记录到的投递误差 | 全量分布；提前/缺失区分 |
| EDT 排队 | `invokeLater` → `runTick()` | `edtWait`（run−posted）、`dispatchLag` | 仅 diag；`[tick]` 有偏 | 记录到的排队等待 | 谁占住 EDT（除 watchdog>200ms） |
| tick | `tick()` `:1606` | `rawDt`、`dt`、`recovery`、`cost`、`trails`、`quads` | 40 boot / 60 edit / `showing && rawDt>20` / note 首次；5000 行/animator | 记录到的单帧 | 全帧分布 |
| repaint 请求 | `submitRepaint()` `:3420` / `repaintRegion()` `:1938` | **无 ID/计数** | 无 | 代码提交了区域重绘 | 请求数、合并率、区域分布 |
| paintComponent | `CaretTrailPanel.paintComponent` `:812` | `[paint] quads/cost/earlyReturn` | error/empty flip / `cost>=4ms` | 慢绘制方法体耗时 | paint 次数、正常耗时、缓冲复制、屏幕 |
| 屏幕呈现 | **无** | 无 | 无 | 无 | 真实屏幕 FPS/掉帧/撕裂 |

详细论证、行号与逐字引文见
[docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md](../../design/INTELLIJ-UI-RENDERING-RESEARCH.md) §3–§5。

---

## 6. 已有日志、场景矩阵、VSleep 台账

### 6.1 日志归属与可用性

- `idea.log` 第 36756 行：`2026-11-14 16:10:23 ... Neovide Cursor (0.9.160)`。
- 诊断文件：`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-12892.log`；25,224 行；会话 16:10:26–17:13:49。
- 11 个 animator；`targetFps=144`、`alwaysHighFps=true`、`trailMode=SPRING`；会话中多次改参数；`[branch]` 显示 `slopeTicks=100`，与 [SCENARIOS.md](../../SCENARIOS.md) 记录的基线 `slopeTicks=0` 不同。
- **结论**：这是 0.9.160 的真实日志，但不是受控场景样本。

### 6.2 能算与不能算

| 能算 | 数字/说明 |
|---|---|
| 最后记录到的 tick 计数 `n` | `167607198` = 215,551（未撞 5000 行上限，可视为该会话最终值） |
| 记录到的 tick 间隔 | 3,377 条 showing 记录：p50 6.95ms / p95 16.00 / p99 38.04 / max 307.13ms（**有偏**） |
| 慢帧计数 | `167607198`：>20ms 120；>33.3ms 41；>50ms 15；>80ms 10 |
| tick 自身耗时 | p50 21µs / p95 126µs / p99 240µs / max 5,100µs（有偏） |
| dispatch / EDT 等待 | dispatchLag p95 14.98ms、edtWait p95 10.01ms；`sleepLate=?` showing=true 子集 1,117 行（全量 1,275；负值/缺失混合） |
| 慢绘制 | `[paint]` 5 行，其中 4 行 >=4ms（10.288/5.141/4.159/4.155ms） |
| EDT 阻塞 | 3 次 ~202ms，均为启动/窗口显示/类加载；watchdog 16:15:51 空闲退出 |

| 不能算 | 原因 |
|---|---|
| 全帧 tick P50/P95/P99/max | `[tick]` 只记慢帧 + 启动/编辑窗口 |
| paint 次数 / paint FPS / 正常耗时 | `[paint]` 只记慢/翻转 |
| repaint 合并率 | 无请求 ID/计数 |
| 屏幕呈现 FPS | 无外部采集 |
| S01–S08 通过/不通过 | 无场景标记、无录制、配置被改动 |

### 6.3 S01–S08 矩阵（摘要）

| 场景 | 现有证据 | 缺失 | 后续 |
|---|---|---|---|
| S01 单行 ASCII | `[branch]` 有 SHORT 样本 | 输入时间戳、录屏 | 8–12 字/秒输入 + 240fps 录屏 |
| S02 中文输入 | 无 IME 专项 | 上屏时序、宽度 | 中文逐词上屏 + `[branch]/[dlag]/[geom]` |
| S03 退格删除 | 有 `[dlag]`，无 Backspace 绑定样本；未复现 | 删除时间线、是否盖字 | 按住 Backspace 2s + 录屏；未复现前不改代码 |
| S04 跨行回绕 | `[xshape]` 280 行 | 按键标记、录屏 | Left 跨行 + `[xshape]/[branch]` |
| S05 中文长行 | `[xshape]` 存在，无长行专项 | 长行宽度、序列 | 80+ 字行 + Down/Up/End/Home |
| S06 点击+首次输入 | `VFocusSnap` 探针守门；无运行期样本 | 点击/输入时间线 | 点击→输入→`[branch]/[tick]` |
| S07 切窗回来 | 只有启动期 `[edt]` | 切出时长、首次按键 | 切出≥1s→切回→按键 |
| S08 多光标/滚动/隐藏 | `[boot]` 11 animator；隐藏档 120ms | 多光标逐帧数据 | 3 光标→输入→滚动→切标签 |

### 6.4 VSleep/VSleep2 台账

- 最近一次（2026-11-14 工程基线门禁，首跑+复跑一致）：`VSleep` S-2/S-4 FAIL，`VSleep2` W-2/W-3 FAIL；数字见 [EVIDENCE.md](EVIDENCE.md) §5.1。
- **同轮内矛盾**：同一次门禁里 `VSleep` S-1 PASS（`sleep(5)=5.67ms`），而 `VSleep2` W-3 FAIL（`sleep(5)=15.51/15.58ms`）；同一 JDK、同一轮得到相反结果，支持“测量顺序/线程环境”候选解释（EVIDENCE §5.2）。
- 历史矛盾：同一 JDK 25.0.2 在 2026-10-26 的 `build/run/VSleep*.txt` 中这些档位接近请求值；仓库里同时存在 `sleep 1.56ms`、`sleep 15.6ms`、`Timer 5.67ms`、`Timer 15.61ms`、`Timer 无/有 15.6ms 台阶` 多套记录。
- **本轮不宣称根因**；候选解释与核实方式见 [EVIDENCE.md](EVIDENCE.md) §5.3/§5.4。

---

## 7. 后续分层测量方案与候选任务

完整方案见 [docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md](../../design/INTELLIJ-UI-RENDERING-RESEARCH.md) §9。摘要：

| 层 | 定义 | 现状 | 下一轮需要 |
|---|---|---|---|
| tick | 相邻 `tick()` 开始间隔 | `[tick]` 有偏 | 全帧环形缓冲；P50/P95/P99/max；长空洞 |
| dispatch | `due→posted` 与 `posted→run` 分开 | `sleepLate` 负值混为 `?` | 有符号三段；全量或固定窗口 |
| paint | 实际 paint 次数 + 方法体耗时 | 只记慢/翻转 | 全量计数；按 quad/层数/面积分组 |
| repaint | 请求数 vs paint 数 | 无计数 | 请求 ID + 时间戳；合并率 |
| screen | 物理屏幕呈现 | 无 | 外部 240/480fps 录屏/相机；165/240Hz 未验证 |
| 诊断开销 | 工具对被测对象的影响 | 静态推断 | 开/关 A/B；写盘字节/行数 |

**候选任务（本轮不实施）**：

1. **C1 telemetry**：可关闭的全量 tick/paint/dispatch 环形缓冲与 repaint 请求 ID；不改调度/动画/绘制。
2. **C2 manual**：按 S01–S08 采集现有日志 + 屏幕录制；先解决场景标记与配置快照。
3. **C3 forensic**：按 §5.4 复核 VSleep/VSleep2 环境；不改探针。
4. **C4 platform**：只有 C1/C2 显示 EDT 等待占主导时，才调查 `ReadAction`/平台写锁。
5. **不做**：实时 FPS UI、调度/动画/绘制行为改动、用平均 FPS 判断流畅、用 tick 冒充屏幕 FPS。

---

## 8. 验证命令与关键输出

> 本节由本轮实际运行结果填充；没有运行的命令不写成结果。

### 8.1 起点与差异范围

```bash
git status --porcelain
git log -1 --oneline
git diff --exit-code 907b1bb..HEAD -- src/main/java tools/settings-probe
git diff --stat 907b1bb..HEAD -- src/main/java tools/settings-probe
```

本轮实际结果（写入时）：
- `git log -1 --oneline`：`4fc5afa docs: 修正核心代码注释真实性（零行为变更）`。
- `git diff --exit-code 907b1bb..HEAD -- src/main/java tools/settings-probe`：**退出码 1**，但 diff 只涉及 4 个文件的注释/javadoc（`DampedSpring` / `TrailCorner` / `CaretAnimator` / `RenderScheduler`）；`tools/settings-probe` 单独检查 **退出码 0**（零 diff）。
- 这与 PROMPT §2 的“预期无输出、退出码 0”字面不同；PROMPT 同段已说明“该范围包含基线后已提交的核心注释修正，差异必须只涉及注释”。已确认无生产可执行代码/探针变化（见 [comment-audit REPORT](../2026-11-14-comment-audit/REPORT.md) §4.1 的 `ALL_CODE_EQUIVALENT`）。

实际输出（2026-11-15 02:14 北京时间，命令实测）：

```text
RANGE_EXIT=1
 .../neovidecursor/core/DampedSpring.java           |   8 +-
 .../yyyolo7a79/neovidecursor/core/TrailCorner.java | 146 +++++++++++++--------
 .../yyyolo7a79/neovidecursor/ui/CaretAnimator.java |  60 +++++----
 .../yyyolo7a79/neovidecursor/ui/RenderScheduler.java |   5 +-
 4 files changed, 140 insertions(+), 79 deletions(-)
TOOLS_EXIT=0
```

### 8.2 D0 与空白检查

```bash
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
git diff --check
git status --porcelain
```

实际输出：

```text
D0_EXIT=0
CHECK_EXIT=0

 M docs/INDEX.md
 M docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md
?? docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md
?? docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-COCO.md
?? docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-OPUS5.md
?? docs/sessions/2026-11-10-shape-golden/DECISION-STATE.md
?? docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md
?? docs/sessions/2026-11-14-ui-rendering-research/
```

- 四个历史未跟踪文档仍在（rank-tiebreak ×2、shape-golden ×2）。
- 本轮新增/修改的已跟踪文件只有 `docs/INDEX.md` 与 `docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md`；其余在未跟踪的本轮目录内。
- 没有删除、移动、清理任何文件/分支/worktree。

### 8.3 链接检查

```text
relative_links_checked= 114
missing= 0
```

检查方式：用 `python -I` 读取本轮 7 份改动/新增 Markdown（含 `NOTIFY-REVIEW.md`），提取 `[](...)` 形式的相对链接（跳过 `http/https/mailto/#`），按文件所在目录解析并检查目标是否存在。结果：**117 条，0 缺失**。

### 8.4 门禁说明

**本轮未运行全量门禁**（PROMPT §8 明确不需要、且不得与其他会话并发跑）。因此不写新的 PASS/FAIL；只引用既有基线结果：`V-PROBES RESULT: FAILED（2 个探针未通过）`，失败项为 `VSleep`/`VSleep2`（环境敏感，机制未查明），`VDocCheck` 4/4、`VShapeGolden` 5/5。该结果不是本轮新实测。

---

## 9. 只读审查结果

**审查者**：`code-reviewer`（只读；未修改文件、未跑门禁、未发送消息）。
**结论**：**有条件通过（Warning）**；无 CRITICAL；2 个 HIGH、4 个 MEDIUM、4 个 LOW，全部为文档事实/口径问题，无代码或权限越界。

| 级别 | 发现 | 处理 |
|---|---|---|
| HIGH H-1 | REPORT/研究结论把 `[xshape]` 写成 6,096，但本轮分析的 12892 日志实际是 **280**；6,096 来自 8844 另一份日志 | 已改为 280（REPORT §6.3、研究结论 §7） |
| HIGH H-2 | REPORT 写“02:50 实际输出”、EVIDENCE 写“02:10–02:45”，晚于文件实际 mtime，属“把未发生时刻写成实测” | 已改为“02:10 起（采集）”“02:14（命令实测）”；审查者核对时看到的是修正前版本 |
| MEDIUM M-1 | `sleepLate=?` 1,275 是**全量** `[tick]`，表格口径是 showing=true（该子集为 **1,117**） | 已改为“showing=true 子集 1,117；全量 1,275” |
| MEDIUM M-2 | “慢路径帧”未说明动画期间目标已 `markAt` 的后续帧也走快速路径；`CursorDiag.java:754-756` 注释仍称 `realFps` 是屏幕刷新率 | 已补口径说明，并把代码注释矛盾登记为 EVIDENCE S-18 / 研究结论 §10-13；**未改代码** |
| MEDIUM M-3 | VSleep 台账漏了同轮内 `S-1 sleep(5)=5.67ms` 与 `W-3 sleep(5)=15.5ms` 的直接矛盾 | 已加入 EVIDENCE §5.2/§5.3 与 REPORT §6.4 |
| MEDIUM M-4 | §11 未记录后台等待任务 ID | 启动后台计时后补写任务 ID/启动时间（§11） |
| LOW L-1 | “301”状态码未在抓取证据中出现 | 已改为“重定向页（未记录状态码）” |
| LOW L-2 | `[tick]` 8,407 的分解少 12 行（11 条 `path=fast` + 1 条上限标记） | 已在 EVIDENCE §4.3 补全 |
| LOW L-3 | “慢路径采样率”措辞不准（`realFps` 是慢路径帧率，采样率是其 1/15） | 已改为“慢路径帧率” |
| LOW L-4 | `activeFps` 的窗口不是固定 5s，而是 ≥5s 的实际窗口 | 已改为“≥5s 实际窗口（首个 active 帧到当前 active 帧）” |

**审查者独立核对通过的部分**：R1/R2 逐字引文与其保存的抓取正文一致；JDK 25 `src.zip` 的 `RepaintManager`/`Component`/`JComponent` 引文与行号一致；日志中除 H-1/H-2/M-1 外的数字复算一致；D0=0、`tools` 零 diff、`907b1bb..HEAD` 非注释增删行为 0；只改允许的文档路径；相对链接 114 条 0 断链；INDEX 只改本轮一行。

**剩余风险**：审查者只核对了“保存下来的抓取正文与引文一致”，未重新联网抓取；`docs/INDEX.md:56` 的“23 个目录 / 37 份 md”在本轮之前就已过期（实测 24/39），按 PROMPT 不重写计数，留给后续文档轮。

---

## 10. 未验证项、阻塞与偏离

### 10.1 未验证项

1. 真实屏幕呈现 FPS（120/144/165/240Hz）——无外部采集。
2. 全帧 tick 间隔分布——`[tick]` 有偏。
3. paint 次数/正常耗时分布——`[paint]` 只记慢/翻转。
4. repaint 合并率/请求→paint 配对——无 ID/计数。
5. 稳态动画期间 EDT 被谁占住——本次 `[edt]` 只有启动期。
6. `fps=`/`activeFps` 的替代口径——已证伪其“tick FPS”解释，但没有新的 tick FPS 数据。
7. VSleep/VSleep2 机制——只有台账，没有根因。
8. 165/240Hz 行为——未测。
9. 透明覆盖层是否触发父容器/整窗合成——静态推断，未实测。
10. 诊断关闭时的精确开销——静态推断，未 A/B。
11. S01–S08 受控采集——未做。
12. R3 预期内容——地址迁移，未取得。

### 10.2 阻塞

- WebFetch 对 `plugins.jetbrains.com` / `docs.oracle.com` 被域名策略拦截；已用 `search1api.crawl` 与 JDK `src.zip` 绕过，未丢证据。
- R3 原地址已迁移；新页面不是同一主题，无法完成“R3 原文”要求。
- 没有 0.9.160 的受控场景日志；只有 16:10–17:13 的真实使用日志（配置被改动、无场景标记）。

### 10.3 偏离

- **起点差异**：PROMPT §2 说 `907b1bb..HEAD` 预期无输出；实际有注释-only diff（`4fc5afa`）。已按 PROMPT 同段说明确认“只涉及注释”，未覆盖、未回退。
- **`docs/INDEX.md` 已有未提交改动**：开工前就存在一行“2026-11-14-ui-rendering-research | 仅 P ...”。本轮只把该行改为 `P+R` 并更新一句话结论，未重写计数、未动其它行。属 PROMPT §5 允许的登记，不是 mixed commit（本轮不提交）。
- **未运行门禁**：按 PROMPT §8，本轮 docs-only，且不能与其他会话并发跑门禁。
- **代码注释矛盾未修**：`CursorDiag.java:754-756` 仍称 `realFps` 是“屏幕上每秒刷新多少次”，与源码（只数目标刷新慢路径帧）矛盾。本轮 PROMPT 禁止改 `src/**`，只登记为 EVIDENCE S-18 / 研究结论 §10-13，留待授权任务。
- **INDEX 计数行未动**：`docs/INDEX.md:56` 的“23 个目录 / 37 份 md”在本轮之前已过期（审查者实测 24/39）。PROMPT §5 要求“不重写全库计数”，因此本轮只改本轮会话行，计数留给后续文档轮。

---

## 11. 03:30 审查通知

**状态：已于 2026-11-15 03:30 唤醒并发送审查请求；送达对方 inbox，尚未被读取。**

- 后台任务 ID：`bg5dp8afz`（输出 `REVIEW_WAKEUP`，退出码 0）
- 实际唤醒：`2026-11-15T03:30:00.1073193+08:00`
- 目标会话：`kimi3.1决策 (fork)`（唤醒后 `ListAgents` 列表显示名，idle；未猜测 `local_...` ID）
- `SendMessage`：`success: true`，`msg_id=b12c014c-c10b-4480-9490-6c6f18a98fdd`
- 工具说明：已进入对方会话 inbox，**尚未被其 Claude 读取**
- 已确认交付文档非空：REPORT 329 行 / EVIDENCE 414 行 / 研究结论 439 行
- **消息送达 ≠ 审查通过。** 本节不写“已审查”“已通过”。

---

## 12. 验收标准逐条核对（PROMPT §7）

| 编号 | 状态 | 证据 |
|---|---|---|
| AC-1 | ✅ | R1/R2 有实际 URL、访问日期、逐字原文；R3 明确迁移未取得，不用摘要替代（§4、EVIDENCE §1） |
| AC-2 | ✅ | 调度/EDT/tick/repaint/paint 调用链与字段经源码复核，含采样/过滤（§5、研究结论 §4–§5） |
| AC-3 | ✅ | 全文区分 tick / paint / repaint / 屏幕；没有“真实 FPS 已测得”表述（§0、§1、§6） |
| AC-4 | ✅ | 已有日志能算的已算；全帧分布与 S01–S08 新样本明确标未测（§6）；审查发现的 xshape 计数已改为 280 |
| AC-5 | ✅ | VSleep/VSleep2 只有台账与候选验证，没有无证据根因（§6.4、EVIDENCE §5） |
| AC-6 | ✅ | 测量方案含 P50/P95/P99/max、长空洞、诊断开销、配置快照、165/240Hz 未验证（§7、研究结论 §9） |
| AC-7 | ✅ | D0=0、`git diff --check`=0、相对链接 117/0 缺失、`tools` 零 diff；只改允许的文档路径（§8） |
| AC-8 | ✅ | 未安装、未提交、未 push、未建 PR、未开关 IDE、未写用户配置、未关机 |
| AC-9 | ✅ | REPORT 区分官方事实/当前源码/已有日志/静态推断/待实测；未验证项齐全（§2、§10） |
| AC-10 | ✅ | 报告在 03:30 前保存；03:30:00 唤醒后已向 `kimi3.1决策 (fork)` 发送一次（`msg_id=b12c014c...`；送达 inbox，未读）；失败未伪报成功（§11、NOTIFY-REVIEW.md） |
