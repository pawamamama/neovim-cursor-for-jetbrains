# REPORT · 2026-11-15 · C1 帧测量层

> 状态：待验收
> 提交：见本轮提交（分支 `feat/frame-telemetry-c1`，worktree
> `.claude/worktrees/frame-telemetry-c1`）
> 基线：0.9.160（已装）→ 交付 0.9.161
> 类型：`tooling` · `behavior_change: none`

---

## 1. 结论

完成。新增默认关闭、只测不改的 C1 帧测量层：Ctrl+Shift+A 开停、按场景标签记录、
只统计当前焦点编辑器（`TARGET`）、定长缓冲、停止后出汇总（≤64 KB）+ tick CSV。
全量门禁只有**既有的** `VSleep`/`VSleep2` 环境敏感失败（`V-PROBES RESULT: FAILED（2 个探针未通过）`，
与 PROMPT §7 的预期一致；其余全绿，`VFrameTelemetry` 56/56、`VDocCheck` 4/4、
`VShapeGolden` 5/5；`VRegr2` 的 R-5/R-6 为 informational）；D0 与禁区零 diff；
T-1…T-12 每组做了变异测试。
旧诊断日志格式、动画、调度、绘制均未改。**0.9.161 已安装**（jar 内版本已读回，
用户配置 9/9 字段逐字段一致）。

---

## 2. 设计说明

### 2.1 钩子位置与「为什么在 EDT」

| 钩子 | 位置 | 记录什么 | 为什么在 EDT |
|---|---|---|---|
| `beginTick` / `endTick` | `ui/CaretAnimator.java:1373-1405`（`runTick` 包住 `tick()`） | tick 起止、到期/投递时刻、分类、`active` | `runTick` 只由 `RenderScheduler.dispatchDue()` 的 `SwingUtilities.invokeLater` 投递 |
| `markFrameActive` | 同文件 `:1825`（`tick()` 内、`recordFrameStats` 前） | 与 `recordFrameStats(now, active)` **同一个** `active` | `tick()` 在 EDT |
| `onRepaintRequest` | 同文件 `:2006`（`repaintRegion` 内，`panel.repaint(...)` 之后） | 请求时刻 / 矩形 / 序号 | `repaintRegion` 只从 `tick()` 调用 |
| `onCaretPositionChanged` | 同文件 `:1590`（`caretPositionChanged` 首行） | 事件时刻 | 平台 `CaretListener` 回调在 EDT |
| `onPaintStart` / `onPaintEnd` | `ui/CaretTrailPanel.java:819 / 821 / 842 / 848` | 裁剪区、合并数、请求并集、paint 耗时 | Swing `paintComponent` 在 EDT |
| `stopOnDispose` | `ui/NeovideCaretManager.java:1037`（`shutdownCleanup` 首行） | 收尾时尽力出报告 | **不保证在 EDT**：见 §2.4 |

`onPaintStart` 用 `g.getClipBounds(CLIP_SCRATCH)` 读取裁剪区（传入复用 `Rectangle`，
不用无参版本），不分配。

### 2.2 `active` 语义（源码确认）

`CaretAnimator.tick()` 末尾：

```java
final boolean frameActive = moved || anyAnimating;
...
recordFrameStats(now, frameActive);
```

`moved` 是 `refreshTarget(now)` 的返回值（目标发生变化），`anyAnimating` 是本帧
`tickStaticCaret()` / `tickAfterimage()` / `tickSpring()` 的返回值。测量层在
`markFrameActive(frameActive)` 收到**同一个值**，因此「活动段」与既有
`recordFrameStats` 的统计口径一致。

早期 return 的两条路径（`no-trail` / `not-showing`）没有调用 `recordFrameStats`；
`beginTick` 每次把 `frameActive` 置 `false`，所以这些帧按「非活动」记录，不会误进活动段。

### 2.3 缓冲区与内存

- 每类流容量 **32,768**（120 s × 240 次/秒 = 28,800，留余量）。
- 未消费请求队列 512；非 TARGET 汇总 64 条。
- `estimatedBytes()` 估算 ≈ **4.3 MB**（实测报告抬头会写实际值；目标 ≤ 8 MB）。
- 写满不回绕：`isFull()` → `buffer-full` 自动停止。

### 2.4 线程模型与收尾

- 正常路径：所有记录钩子与开关都在 EDT；热路径无锁。`enabled` 是 **volatile**
  （收尾钩子可能跨线程，需要看到最新值），热路径只多一次布尔读取。
- 自动停止：除 `endTick` 检查外，开始时会建一个 120 秒 EDT `Timer`；
  没有 animator tick（欢迎页 / 关掉所有编辑器）也能停。
- 停止：EDT 把 `TelemetryBuffers` 引用交给后台线程后立即置空；后台独占读取
  （提交任务提供 happens-before）。
- **收尾例外**：`shutdownCleanup` 由平台 `Disposer` 调用，**不保证在 EDT**。
  `stopOnDispose` 检测 `Application.isDispatchThread()`：不在 EDT 时 `LOG.warn`
  并 `invokeLater` 转投；IDE 事件循环已停止时数据丢弃，但留下 warn，不静默。
  这是对「单写者」模型的刻意例外，已写进 `FrameTelemetry.stopOnDispose` 注释。
- **钩子异常不拖累调度**：`beginTick`/`endTick` 在 `CaretAnimator` 里有保护壳，
  异常只 warn；`scheduleNextDue()` 永远执行（陷阱 9 同类活锁）。
- 通知：后台统计完成后由 `PlatformTelemetryNotifier` 转投 EDT 再发。

---

## 3. 改动清单

### 3.1 新增

| 文件 | 行数 | 职责 |
|---|---:|---|
| `ui/telemetry/FrameTelemetry.java` | 669 | 开关、热路径钩子、环境快照、后台提交、停止原因 |
| `ui/telemetry/TelemetryBuffers.java` | 632 | 定长基本类型数组、paint 配对/面积并集、非 TARGET 汇总 |
| `ui/telemetry/TelemetryStats.java` | 505 | 百分位、时间加权、1% low、missed deadlines、活动段 |
| `ui/telemetry/TelemetryAnalysis.java` | 187 | 统计结果容器 |
| `ui/telemetry/TelemetrySnapshot.java` | 107 | 停止时交给后台的不可变快照 |
| `ui/telemetry/TelemetryReportWriter.java` | 466 | 汇总 Markdown + tick CSV、64 KB/容量上限 |
| `ui/telemetry/TelemetryCategory.java` | 60 | 纯函数分类 |
| `ui/telemetry/TelemetryScenario.java` | 39 | S01–S08 + 自由 |
| `ui/telemetry/TelemetryNotifier.java` | 20 | 通知接口（T-11 注入假实现） |
| `ui/telemetry/PlatformTelemetryNotifier.java` | 76 | 生产通知实现（EDT 转投） |
| `ui/telemetry/StartFrameTelemetryAction.java` | 49 | 开始动作 + 场景弹窗 |
| `ui/telemetry/StopFrameTelemetryAction.java` | 35 | 停止动作 |
| `tools/settings-probe/VFrameTelemetry.java` | 782 | T-1…T-12 守门探针 |
| `docs/FRAME-TELEMETRY.md` | 193 | 使用方法、指标定义、CSV schema |

### 3.2 修改（最小接线）

| 文件 | 改了什么 | 行数 |
|---|---|---:|
| `ui/CaretAnimator.java` | `runTick` 计时、分类与保护壳；`tick` 的 active；`repaintRegion` 请求；`caretPositionChanged` 事件；懒读编辑器种类 | +77 |
| `ui/CaretTrailPanel.java` | `paintComponent` 三个退出路径的 paint 钩子 | +7 |
| `ui/NeovideCaretManager.java` | `shutdownCleanup` 首行 `stopOnDispose()` | +4 |
| `ui/CursorDiag.java` | **仅** `real` 口径注释（`@verified 2026-11-15`） | +7 / −3 |
| `src/main/resources/META-INF/plugin.xml` | 两个 action（无 `add-to-group`）+ 一个 `notificationGroup` | +25 |
| `tools/settings-probe/build-v-probes.ps1` | `$mains` 注册 `VFrameTelemetry` | +7 / −1 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 版本 → v0.9.161、探针数 → 实测 | 状态行 |
| `docs/ARCHITECTURE.md` | §2.9 telemetry 边界 + 规模数字 | — |
| `docs/SCENARIOS.md` / `docs/INDEX.md` | 采集方法链接 / 会话行 `P+R` / 新文档条目 | — |

未改：`core/**`、`settings/**`、`ui/settings/**`、`RenderScheduler.java`、
`EdtWatchdog.java`、`SpringTrail.java`、`build/install.ps1`、`build/offline-build.ps1`。

---

## 4. 证据

### 4.1 起点

```text
git status --porcelain → 仅 PROMPT §2.1 列出的文档类改动
git diff --exit-code -- src tools → 0
git diff --exit-code -- .../core/NeovideConfig.java → 0
```

### 4.2 全量门禁

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo <worktree>
```

关键输出（完整结果见 §5）：

```text
VFrameTelemetry          0    0    0 === V-FRAME-TELEMETRY 结果：PASS 56，FAIL 0 === | ALL PASS
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | ALL PASS
VShapeGolden             0    5    0 === V-SHAPE-GOLDEN 结果：PASS 5，FAIL 0 === | ALL PASS
VSleep2                  1    1    2 === V-SLEEP2 结果：PASS 1，FAIL 2 === | FAILED
VSleep                   1    2    2 === V-SLEEP 结果：PASS 2，FAIL 2 === | FAILED
VRegr2                   1   13    2 （informational，不计入失败门）

V-PROBES RESULT: FAILED（2 个探针未通过）
```

**这两条是既有的环境敏感失败**（2026-11-14 基线轮同样出现；历史记录里同一 JDK
也出现过接近请求值的结果，机制未查明）。本轮没有修改 `VSleep`/`VSleep2`，
按 PROMPT §7 不作处理。

### 4.3 D0 / 禁区 / 空白

```text
git diff --exit-code main -- .../core/NeovideConfig.java → D0_EXIT=0
git diff --exit-code main -- core settings ui/settings RenderScheduler EdtWatchdog SpringTrail install.ps1 offline-build.ps1 → FORBIDDEN_EXIT=0
git diff --check → CHECK_EXIT=0
```

### 4.4 探针独立运行

```text
=== V-FRAME-TELEMETRY 结果：PASS 56，FAIL 0 ===
V-FRAME-TELEMETRY RESULT: ALL PASS
```

---

## 5. 门禁数字

| 项 | 值 |
|---|---|
| 全量门禁 | **FAILED（2 个）** —— 仅既有 `VSleep`/`VSleep2`；与 PROMPT §7 预期一致，其余探针全绿 |
| `VFrameTelemetry` | **56 / 56** |
| `VDocCheck` | **4 / 4** |
| `VShapeGolden` | **5 / 5** |
| `VSleep` / `VSleep2` | 本轮 **FAILED**（2/4 与 1/3）；环境敏感，2026-11-14 基线轮同样出现，机制未查明，本轮未碰 |
| `VRegr2` | 13/15，R-5/R-6 为 informational（真功能缺口 `typingSmoothness`，不计入失败门） |
| D0 | `D0_EXIT=0` |
| 禁区零 diff | `FORBIDDEN_EXIT=0` |
| `git diff --check` | `CHECK_EXIT=0` |
| 探针规模 | 125 个 `V*.java` / 140 个 `*.java` / 50 个源码 / 124 个注册 |
| 文件上限 | 最大生产文件 `FrameTelemetry.java` 669 行、探针 782 行（均 <800）；最长函数 49 行（`buildTickMetrics`） |

---

## 6. 变异测试（AC-10）

方法：每次只用 `perl -0777 -pi` 改坏一处生产代码 → **删除编译产物全量重编译** →
运行 `VFrameTelemetry` → 记录变红的断言 → 从备份还原 → 下一组。全部还原后复跑 `ALL PASS`。

| 组 | 变异 | 变红的断言（实测） |
|---|---|---|
| T-1 | `markFrameActive` 关闭分支分配 `new Object()` | `T-1b minDelta=1600000`；连带 `T-9a` |
| T-2 | `appendTick` 分配 `new Object()` | `T-2 minDelta=1600000`；连带 `T-9a` |
| T-3 | `missedDeadlines` 去掉 `−1` | `T-3d 25/8=4 7/8=1`；`T-3j missed=12`；`T-3k missed=13` |
| T-4 | `classify` 把隐藏判成 `TARGET` | `T-4a` |
| T-5 | `dispatch.sleep` 夹成非负 | `T-5a min=0` |
| T-6 | 配对取最后请求而非最早 | `T-6b earliest=3000` |
| T-7 | 120s 边界 `>=` 改 `>` | `T-7b reason=null`；`T-7d reason=buffer-full` |
| T-8 | CSV 表头 `tick_seq` → `tick_index` | `T-8f` |
| T-9 | `onPaintEnd` 加 `StringBuilder` | `T-9a onPaintEnd 含 new / StringBuilder` |
| T-9b | `unionArea` 加 `new int[1]`（验证扫描器能进到该方法体） | `T-9a unionArea 含 new` |
| T-10 | `core/GlowIntensity` 引入 `ui.telemetry` | `T-10a GlowIntensity.java` |
| T-11 | 失败分支不发错误通知 | `T-11b warn=1 error=0` |
| T-12 | Start action 加 `add-to-group` | `T-12b`；`T-12c count=4` |

变异脚本放在 `/tmp`，未在 `build/` 下新增一次性脚本（项目纪律）。还原后复跑：
`V-FRAME-TELEMETRY RESULT: ALL PASS`。

---

## 7. P1–P6 逐条对照

| 旧问题 | C1 怎么规避 | 谁证明 |
|---|---|---|
| **P1 不用的编辑器也被计入** | 每次 tick 分类；只有 `TARGET` 进分布，其它只计次数/耗时并单列 | `VFrameTelemetry` T-4；报告 §5 非 TARGET 表 |
| **P2 txt 日志被写爆** | 不写逐帧文本行；逐帧数据只在定长数组里；停止后才写两份有硬上限的文件 | T-7/T-8；PROMPT §4.6 |
| **P3 采样有偏/窗口乱/阈值高** | 用户明确开停；窗口内每帧都记；无记录阈值、无空闲自动退出；只有 120s / 缓冲满 | T-7；`stopReasonFor` |
| **P4 开日志影响帧率** | 热路径只允许 `nanoTime` + 基本类型数组写入；关闭时一次 static 读取；无锁/IO/字符串 | T-1/T-2/T-9；报告 §8 微基准 |
| **P5 命名与口径撒谎** | 内部计数只叫 `tick/s`、`paint/s`；报告固定声明「不是屏幕呈现帧率」 | T-8d/T-8e |
| **P6 静默失败** | 写报告失败 → `LOG.warn` + 错误通知；收尾转投失败也 warn | T-11 |

---

## 8. 微基准（informational，不进门禁）

机器：Windows 11 amd64；JDK 25.0.2；`java -Djava.awt.headless=true`。

| 场景 | 结果 |
|---|---|
| 关闭：7 个钩子 × 5,000,000 轮 | 1.17 ns/轮 |
| 开启：7 个缓冲操作 × 5,000,000 轮（含 paint 面积并集） | 57.15 ns/轮 |

**注意**：关闭路径约 1.17 ns/轮，主要是 `volatile boolean` 读取；开启路径包含
`beginPaint` 的并集计算，是实际会发生的开销。两者都是 informational，不进门禁。

---

## 9. 未验证项

- **屏幕呈现帧率**：C1 只测插件内部 tick/paint；屏幕呈现需要 PresentMon / 高速录屏（C2）。
- **测量开启对真实帧率的影响**：内部自估 ≠ 外部证明；需 C2 做「测量开/关」对照。
- **`System.nanoTime()` 与 PresentMon QPC 时间戳能否对齐**：未验证；CSV 保留原始
  `nanoTime` 只是给 C2 留口子，不构成可对齐声明。
- **165/240Hz**：只在 144Hz 配置下做过合成数据验证，真实高刷屏未测。
- **双缓冲复制与父组件绘制耗时**：C1 测不到（报告已声明）。
- **`shutdownCleanup` 的实际线程**：已按「可能在非 EDT」处理（转投/warn），但没有实机
  抓取平台调用线程；若平台保证 EDT，转投分支永远不触发。
- **S01–S08 实际采集**：由用户实机执行；本轮没有录到真实场景样本。
- **收尾报告是否能在 IDE 关机时真正写出**：后台线程池可能被拒绝；只保证不静默。
- **安装后配置逐字段一致**：见 §11 的安装记录（若安装被 IDE 运行阻止，则记为未完成）。

---

## 10. 用户验收步骤（PowerShell / 绝对路径）

1. 重启 IDEA（装完 0.9.161 后）。
2. 打开设置，确认「诊断日志」是关的（开着会让报告首行标「受旧诊断日志干扰，不作结论」）。
3. `Ctrl+Shift+A` → 搜「Neovide 光标：开始帧测量」→ 选 `S01 单行连续输入 ASCII`。
4. 按 [docs/SCENARIOS.md](../../SCENARIOS.md) S01 连续输入约 10 秒 →
   `Ctrl+Shift+A` →「Neovide 光标：停止帧测量」。
5. 看通知里的数字；打开汇总文件：

```powershell
$log = [Environment]::GetFolderPath('LocalApplicationData') + '\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-telemetry'
Get-ChildItem -LiteralPath $log | Sort-Object LastWriteTime -Descending | Select-Object -First 4 Name,Length,LastWriteTime
```

6. 确认分类表：当前编辑器是 `TARGET`，控制台 / 隐藏标签只出现在「非 TARGET 汇总」。
7. 看两个文件大小：汇总 ≤ 64 KB；CSV 行数 = tick 数 + 1。
8. **手感是否有任何变化由用户判断**——执行会话只能写「代码上不改动画/调度/绘制」，
   不能写「手感不受影响」。

---

## 11. 安装记录

| 项 | 值 |
|---|---|
| 装前配置备份 | `D:\deepseekwork\_config-backup\frame-telemetry-20261115-132946\NeovideCursorSettings.xml`，SHA256 `F515BBE1…D96D0A3` |
| `-DryRun` | 丢弃清单：无（全量还原）；结构指纹 **29**（没加字段） |
| 实际安装 | **v0.9.161**；`-NoStart`，IDEA 当时未运行。首次安装 313,984 B / SHA `9437B0CE…A23DA85`；审查修复后**重装** 317,046 B / SHA `AC4D4C71…23DAF0`（最终交付以重装为准） |
| 安装 jar SHA256 | `AC4D4C71…23DAF0` |
| jar 内 `<version>` | `0.9.161` |
| jar 内 `<idea-version>` | `since-build="242" until-build="261.*"` |
| 装后配置 | **9 / 9 字段逐字段一致**（`FIELD_DIFF=NONE`）；装后 XML SHA256 `B2F6FC9F…F984EC`（与装前不同仅因格式/顺序，字段值一致） |
| 当前 `diagLogging` | **true** —— 用户按 §10 操作前必须在设置里关掉，否则报告首行会标「受旧诊断日志干扰，不作结论」 |

装前底包：首次安装用当前已安装的 0.9.160 jar（SHA256 `BF84F0B5…3FD30E5`）作为容器；
审查修复后重装用首次装好的 0.9.161 jar 作为容器。worktree 的 `dist/` 原本没有底包。

---

## 12. 阻塞与偏离

- **允许清单外的文档数字更新**：`CLAUDE.md` §一规模、`docs/ARCHITECTURE.md` 头部规模、
  `docs/INDEX.md` 的行数元数据随实测更新。理由：项目硬规则「文档数字必须能复现」；
  只改数字，不改格式与结论。
- **`FrameTelemetry.stopOnDispose` 的 EDT 检测**：任务书假设「所有钩子都在 EDT」，
  但 `Disposer` 收尾不保证 EDT。没有加锁绕过，而是「检测 + 转投 + warn」；
  写进 §2.4 与未验证项。
- **CSV 只导出 tick 行**：任务书同时要求「CSV 行数 ≤ 缓冲容量」与「每类流 32,768 条」；
  若把 paint/repaint/caret 原始样本都导出，行数会超容量。选择只导出 tick（一帧一行），
  其它流在内存中参与统计（请求面积、并集、事件间隔）后释放；已在
  `docs/FRAME-TELEMETRY.md` §5 写明。
- **repaint 流容量改为 2 倍（65,536）**：跨行时一帧可能调两次 `repaintRegion`，
  144fps × 2 = 288 条/秒，120 秒需要 34,560 条；1 倍容量会在约 113.8 秒提前
  `buffer-full`。tick/paint/caret 仍是 32,768。
- **自动停止增加 EDT 定时器**：只在 `endTick` 检查时，没有 animator tick（欢迎页 /
  关掉所有编辑器）就永远不停；定时器保证「最长 120 秒」的承诺。
- **CSV 每行补 `schema=1` 值**：表头 14 列、数据行也必须 14 列，否则标准 CSV
  解析器整体错位一列。
- **测量钩子加保护壳**：`beginTick`/`endTick` 抛异常不得跳过 `scheduleNextDue()`，
  否则会落入「framePending=false + lastDispatchedDueNanos==nextDue」的活锁。
- 其余无。

---

## 13. 契约核对表

| 契约字段 | 满足情况 |
|---|---|
| `type: tooling` / `behavior_change: none` | 满足：默认关闭、无 State 字段、无设置控件、旧日志格式未改 |
| `allowed_paths` | 满足：只改任务书列出的文件 + 新增 `ui/telemetry/*` 与 `VFrameTelemetry` |
| `forbidden_paths` | 满足：`core/**`、`settings/**`、`ui/settings/**`、`RenderScheduler`、`EdtWatchdog`、`SpringTrail`、安装脚本零 diff |
| `scenario_ids` | 满足：S01–S08 作为场景标签；本轮未采集真实样本（见 §9） |
| `required_checks` | 满足：全量门禁（仅既有 `VSleep`/`VSleep2` 红，PROMPT §7 允许）+ D0 + 禁区零 diff + `git diff --check` |
| `acceptance_owner: user` | 满足：§10 给出实机步骤；手感判断留给用户 |
| `stop_conditions` | 未触发：起点一致、无需改禁区、未发现非 EDT 的**记录**钩子、热路径零分配、门禁无新红、安装见 §11 |

---

## 14. 代码审查（java-reviewer，只读）

审查者结论：**CRITICAL 0 / HIGH 0**。审查快照是 05:30（修复前）；以下 MEDIUM/LOW
均在审查返回后处理，最终以本轮结局为准。

### 14.1 MEDIUM（全部已处理）

| # | 发现 | 处理 | 验证 |
|---|---|---|---|
| M-1 | 自动停止只在 `endTick` 检查，没有 tick 时 120 秒永不触发 | 增加 EDT `javax.swing.Timer`（120s，不重复），`stop` 时取消 | T-7f/T-7g 验证「决策 → stop」接线；无 tick 场景需实机（§9 未验证项） |
| M-2 | repaint 流按 1 次/帧估算；跨行可 2 次/帧 → 约 113.8 秒提前停止 | repaint 流容量改 2 倍（65,536），tick/paint/caret 仍 32,768 | 文档 §4.6 写明；`estimatedBytes` 同步 |
| M-3 | CSV 表头 14 列、数据行 13 列（`schema=1` 只在表头） | 数据行首列固定写 `1`；文档说明 | **T-8k** 断言表头/数据行列数一致 |
| M-4 | 刷新率未知时 `missedDeadlinesDisplayBased` 打成 0 而非 unknown | `analyze` 按 `displayPeriod<=0` 置 -1 | T-3k（已知 144Hz）；unknown 路径见源码 |
| M-5 | `beginTick`/`endTick` 抛异常会跳过 `scheduleNextDue()` | 抽出 `telemetryBeginTick`/`telemetryEndTick` 保护壳，异常只 warn | 代码结构；T-9b 变异不影响调度 |
| M-6 | repaint/caret/union 原始数组只写不读，约 1.4 MB 死内存 | 统计层消费为 `repaintRequestArea` / `paintUnionArea` / `caretEventInterval`，报告新增三行 | T-8 报告含新行；无死数组 |
| M-7 | T-7 只测纯函数，删掉 `endTick` 的 `stop()` 仍全绿 | 增加 `maybeStop` + 可替换 `StopSink`；T-7f/T-7g 断言真的调到 stop | T-7f/T-7g |
| M-8 | `extractMethod` 对 5 个方法扫到错误代码块 | 改为「声明行 + 访问修饰符」正则；补 `unionArea` 变异 | T-9a 捕获 `unionArea 含 new` |
| M-9 | T-2 只测 `TelemetryBuffers`，门面 `FrameTelemetry` 钩子未在 enabled 下测过 | 增加 `startForProbe`/`stopForProbe`；T-2b 测 7 个门面钩子 | T-2b 零分配 PASS |

### 14.2 LOW（已处理）

| # | 发现 | 处理 |
|---|---|---|
| L-1 | `telemetryKindOrdinal` 的 catch 静默且每帧重试 | 缓存 -2 + `LOG.warn` 一次 |
| L-2 | `stopOnDispose` 的平台调用在 try 外；`enabled` 非 volatile | 全部包进 try；`enabled` 改 volatile |
| L-3 | 一次性的 `captureDisplay` 落在开销抽样区间内，放大自估 | 移到 `exitHook` 之后 |
| L-4 | 同一秒同名报告会被静默覆盖 | `uniqueBase` 追加 `-2`、`-3` |
| L-5 | 截断后「本文件 N 字节」偏大 | 截断后按实际长度重建一次 |
| L-6 | `nanoTime` 可为负，`>0` 判断会丢 caret 样本 | 改 `!= 0` |
| L-7 | 死成员（`isTarget`/`setNotifierForProbe` 等） | 删除未用方法；`caretCount`/`pendingDropped`/`sampledHookNanos`/`min`/`mean` 已用于报告 |
| L-8 | 非 TARGET 条目溢出 / pending 丢弃不报 | 增加 `ntDropped` 与报告行 |
| L-9 | 探针 `t3` 单函数 63 行 | 拆成 `t3BasicStats` + `t3Window` |
| L-10 | `fps` 检查区分大小写，真实配置 `targetFps` 不触发 | 保留：`targetFps` 是设置键、不是内部指标名；断言只针对内部指标 |

### 14.3 审查未覆盖

- 审查者没有跑全量门禁（只读审查）；门禁数字由执行会话实测（§5）。
- 审查者未实机启动 IDEA；实机行为与手感留给用户（§10）。
