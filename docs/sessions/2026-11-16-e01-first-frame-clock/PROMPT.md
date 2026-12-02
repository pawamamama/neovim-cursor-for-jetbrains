# PROMPT · 2026-11-16 · E01 跨行动画「首帧时钟 + paint 时刻取状态」修复（behavior）

> 状态：待执行
> 角色：**执行会话**。按本文件改到可运行、过门禁、打包安装，交 REPORT。
> 工作区：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1`（**所有命令都在这里跑，不要 cd 到主仓库**）
> 分支：从 `feat/frame-telemetry-c1`（HEAD `8963e81`，0.9.162）新建 `fix/e01-first-frame-clock`
> 版本：0.9.162 → **0.9.163**
> 本文件自包含，不需要回翻任何聊天。

---

## 0. 开工声明

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现 → 验证 → 审查 → REPORT
已读：§三 / §四
```

先读 `D:\claudework\_templates\claude-workspace-workflow.md` §三、§四，以及本工作区的 `CLAUDE.md`、`docs/CHANGE-CONTRACT.md`。
然后用自己的话复述 §2 目标、§4 非目标、§5 允许改的文件，再开始。

---

## 1. 背景与证据

### 1.1 用户原话（逐字）

- 「变形帧太少了吧，这可是144fps 之前帧率测试不是测试过了吗帧率达标了」
- 「我觉得是多方因素 你深度查一下」
- 「这并不能说明什么啊我们的动画帧少的话 vscode那版本是如何稳定跨行动画的」
- 「vscode绝对是按满帧率刷新的所以录制没有用处 240 不知道能不能达成 VS Code 版是怎么做的（源码事实） 这个可以移植吗，主要是看效果我这边比较时间紧张」

S01–S08 实机验收 REPORT（`docs/sessions/2026-11-15-s01-s08-acceptance/REPORT.md` §3.4）记录的用户观察：
E01 关实验「无卡顿，但动画断带、飘忽不定」；开实验「差异小，可能比较丝滑，仍有断带」。

### 1.2 已核实事实（决策会话 2026-11-16 用原始遥测复算）

数据：`C:\Users\wangw\AppData\Local\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-telemetry\`
关实验 `20261115-213852-FREE-detail-*.csv`，开实验 `20261115-214656-FREE-detail-*.csv`（schema=2：表头和每个数据行的首格都要去掉）。

1. **弹簧计算没有错。** 从跳变前的静止四角起，用 `DampedSpring.update` 的闭式解按遥测里的真实 dt 重算四次 E01，
   四角与遥测 `detail-trails` 的最大差 **0 px**；`area_px2` 与四角鞋带公式面积差 0。
2. **「144fps 达标」与「变形帧少」不矛盾。**
   - `tick/s` 只是 tick 次数，分母是 TARGET 活动段时长（`TelemetryStats.java:170`）；只统计同一活动段内的相邻间隔（`:310-319`），跳变 tick 开启新段，它前面那段间隔不入统计。
   - `paint/s` 的分子是全窗口 paint 数、分母是 tick 活动时长（`:171`），不是绘制频率。
   - 跨行动画本身很短：`animationLength=0.1`，缎带从峰值缩到 12% 约 70–90 ms。理想 144 Hz 下整段只有约 10 帧，其中面积 ≥ 峰值 35% 的只有 5（关）/ 8（开）帧。
3. **帧丢在两处，都发生在跳变前后的 EDT 卡顿里**（四次事件逐一核对）：

   | 事件 | 跳变 tick 的 dt（含按键前后 EDT 忙） | 跳变后第一次 paint | 下一个 tick | 卡顿期间不是我们请求的 paint |
   |---|---:|---:|---:|---|
   | 关 #1（tick 272） | 7.98 ms | +2.4 ms | +23.75 ms | +15.4 ms（画的仍是 tick 272 的旧几何） |
   | 关 #2（tick 1231） | 23.68 ms | +7.8 ms | +18.57 ms | 无 |
   | 开 #1（tick 458） | 28.55 ms | +13.4 ms | +24.71 ms | 无 |
   | 开 #2（tick 3624） | 12.73 ms | +8.6 ms | +28.83 ms | +24.5 ms（同上，画旧几何） |

   - **首帧预支**：跳变 tick 的 dt 包含了「目标变化之前」的时间，新文字第一次上屏时缎带已经「老了」。开 #1 的两个前缘角（20 ms）在首帧被 `DampedSpring.update` 首句 `animationLength <= dt` 直接归位（短路位图 195），伸出阶段一帧都没画。
   - **卡顿后的跳跃**：首帧上屏后 EDT 又被占 17–28 ms，没有 tick；这段时间里 Swing 仍然画过两次面板（上表最后一列），但面板只能画上一 tick 存下的旧四边形（`CaretTrailPanel.paintComponent` 只画 `addQuad` 存的坐标）。
   - 插件自身耗时：tick 0.02–0.2 ms；面板 paint 0.6–3.8 ms，占这些等待的 8%–21%。其余是谁占的**未知**，不在本轮范围。
4. **VS Code 1.0.1 怎么做的（源码事实）**：`C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js`
   - `requestAnimationFrame` 驱动（`:654`）；同一个回调里读光标 DOM 位置 → 算一步物理 → 画 canvas（`:583-615`、`:398-453`）。每次屏幕刷新恰好一个物理状态被画出来。
   - `dt = min(真实帧间隔, 1/30)`（`:401`）；跳变在同一帧里处理（`:404-425`）。
   - **原样移植不解决本问题**：把「物理放进 paint、dt=真实间隔」原样套到我们的 paint 时间戳上（M4a），大变形帧只有 5/1/4/5 —— 因为 EDT 卡顿时它同样会预支首帧。VS Code 看起来稳，是因为它的主线程在 Enter 时不卡，且 240 Hz rAF（理想 240 Hz 大变形帧 9/9/13/13）。
   - **要移植的是本质**：动画从「新位置第一次画上屏」那一帧开始计时；每次绘制画「它自己那一刻」的弹簧状态。
5. **0.9.144 固定步长（已撤回）和本方案不是一回事**：它把**每一帧**的 dt 都固定成 1/120 s，帧率一变整段动画就变快/变慢（144 fps 下快 17%）；撤回提交 `f7ef9bb` 只写「用户决定」，没有记录原因。本方案只改跳变那一帧和紧随其后的卡顿段，正常帧仍是真实 dt。

### 1.3 模拟结果（用录制时间戳，弹簧式与生产逐行等价、已验证 0 px）

M0 = 现状；M7 = 本 PROMPT 的 R1+R2+R3+R4。假设 EDT 卡顿时序不变（paint 时刻照录制值）。
「大变形帧」= 画出的不同状态里面积 ≥ 动画峰值 35% 的个数；「最大单帧跌」= 峰值后相邻两次画面面积比例的最大下降；「结束」= 画面首次 < 12% 的时刻（相对跳变 tick）。

| 事件 | M0 大变形帧 | M0 最大单帧跌 | M0 结束 | **M7 大变形帧** | **M7 最大单帧跌** | M7 结束 | 理想 144 Hz | 理想 240 Hz |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 关 #1 | 4 | 0.45 | 66.2 ms | **5** | **0.26** | 74.5 ms | 5 | 9 |
| 关 #2 | 1 | 0.27 | 51.6 ms | **5** | **0.32** | 79.6 ms | 5 | 9 |
| 开 #1 | 2 | 0.48 | 64.8 ms | **8** | **0.14** | 99.5 ms | 8 | 13 |
| 开 #2 | 4 | 0.27 | 83.2 ms | **7** | **0.16** | 97.2 ms | 8 | 13 |

M7 的逐帧比例（附录 C 的模型可复现；探针必须与之对得上）：

```text
关#1  0.93@2 0.67@15 0.50@25 0.45@28 0.41@31 0.32@38 0.26@45 0.20@52 0.16@59 0.13@66
关#2  0.93@8 0.62@24 0.49@31 0.45@33 0.39@38 0.31@45 0.25@52 0.20@58 0.16@65 0.12@72
开#1  0.54@13 0.96@31 0.84@37 0.81@39 0.71@44 0.57@51 0.46@58 0.37@65 0.24@79 0.19@85 0.18@86 0.15@93
开#2  0.54@9 0.97@24 0.81@35 0.66@42 0.63@43 0.54@49 0.43@56 0.34@62 0.27@69 0.22@76 0.17@83 0.14@90
（格式：面积比例@相对跳变 tick 的毫秒；开#1 的 74.1 ms 那次 paint 裁剪区只有 29×29，按 R4 不出新状态）
```

只做 R1（跳变帧 dt 限 1 帧）：4/4/6/5；只做 R1+R2（不做 R3）：4/5/8/6，最大单帧跌 0.41/0.22/0.15/0.28。R3 是关 #1、开 #2 改善的主要来源。

### 1.4 未验证（不得写成结论）

- EDT 卡顿的占用者；屏幕（240 Hz）实际呈现了几帧；
- 改动后 EDT 卡顿时序是否不变（模拟假设不变）；
- 240 Hz 档能否跑满（`targetFps` 白名单现在只有 125/144，本轮不改）；
- C1.2 REPORT（主仓库 `D:\deepseekwork\neovim-cursor-pr\docs\archive\sessions\2026-11\2026-11-15-e01-mask-align\REPORT.md`）的 Q5 有方法错误（不同时刻相减），**不要引用它的 Q5 和 fixed-60 列**。

---

## 2. 目标

不改动画参数、不改调度频率，让**跨行**动画从「新位置第一次完整画上屏」那一帧开始计时，并让每次完整 paint 画出它自己那一刻的弹簧状态。
验收口径：用附录 A 的四组录制时间戳驱动生产类重放，大变形帧 ≥ **5 / 5 / 8 / 7**，逐帧比例与 §1.3 M7 序列差 ≤ 0.02。

---

## 3. 行为规格

**适用范围**：只对「最近一次跳变是跨行（非短跳）」的 trail 生效。短跳判定**用生产已有的**
（`TrailCorner` 的 `lastShortJump` / `SpringTrail.lastBranchShortForProbe()`），不得另写判据。短跳（打字/删除）行为逐位不变。

- **R1 跳变帧不预支时间**：trail 在本 tick 发生跨行跳变时，该 trail 本 tick 的物理步长 = `min(dt, 标称帧长)`，标称帧长 = `1 / targetFps`（144 → 6.944 ms，125 → 8 ms；用现有 `activeDelayNsForTarget()` 的值）。其它 trail 不受影响。
- **R2 首次上屏前时钟暂停**：跳变 tick 之后，到该 trail 跳变后**第一次完整覆盖它的 paint**（定义见 R4）开始为止，该 trail 的物理时钟不前进：期间的 tick 对该 trail 的 dt = 0（照常提交重绘）。第一次完整 paint 之后，时钟从那次 paint 的 `paintStart` 起按真实时间走，即下一个 tick 的 dt = `now − 时钟当前时刻`。
  兜底：跳变后 50 ms 内仍无完整 paint，则从检测到超时的那一 tick 起恢复按真实时间推进（防止不可见编辑器冻结）。
- **R3 paint 时刻取状态**：每次完整 paint，对处于跨行动画中的 trail，用「最近一次 tick 后的弹簧状态」按闭式解推进 `paintStart − 该 trail 物理时钟当前时刻`（上限 `MAX_DT` = 1/30 s；R2 暂停期间为 0）得到四角来画。**纯函数，不修改弹簧状态**；必须与 `DampedSpring.update` 共用同一份公式（含 `animationLength <= dt` 短路），不得另写一份。
- **R4 局部重绘不撕裂**：
  - 「完整覆盖」= 本次 paint 的裁剪区包含该 quad（R3 外推后）包围盒 + 辉光余量。只有完整覆盖的 paint 才用 R3 外推几何，并记为「上一次完整画出的几何」；不完整的 paint 画「上一次完整画出的几何」。
  - 跨行动画期间，tick 发出的重绘区域必须覆盖「当前四角 ∪ 目标四角」+ 辉光余量（改 `computeTrailBounds` 或其调用方），保证我们自己请求的重绘一定是完整覆盖，且能擦掉上一次画出的几何。
- **R5 不变项**：动画参数与四角时长分配、rank、`MAX_DT`、recovery 分支、`RenderScheduler` 与调度频率、`targetFps` 白名单、辉光/淡出（仍按 tick 推进）、AFTERIMAGE 模式、静态光标、设置页预览全部不动；`addQuad(xs, ys, glow)` 旧接口的行为不变（预览/探针用它时不外推）。
- **R6 正常时序下等价**：跳变 tick 的 dt ≤ 标称帧长、且首次完整 paint 在跳变 tick 后 1 ms 内到来时，R1 不触发，R2 暂停 ≤ 1 ms。

**`behavior_change`（给用户的一句话）**：跨行时如果 IDE 在按键前后卡了一下，缎带不再「一上屏就已经缩了一半」，而是从新文字出现那一帧起完整播放约 75–100 ms；代价是这种情况下动画比现在晚结束 8–35 ms。打字/删除不变。

---

## 4. 非目标

- 不查、不改 EDT 被谁占用；不改 `RenderScheduler`、追赶帧逻辑、`targetFps` 白名单（240 档另开一轮）。
- 不改动画时长、形状公式、rank、`MAX_DT`、recovery、`crossShapeExperiment` / `leadingSnap` 语义。
- 不原样移植 VS Code 的 rAF 循环结构（§1.2 第 4 条已证明无效）。
- 不加设置项、不加 UI 控件、不加隐藏开关；A/B 对比靠重装 0.9.162 jar。需要开关就**停下问**。
- 不改 C1/C1.1 遥测的 schema 和字段语义（REPORT 里注明：改动后 `detail-quads` 记录的是 tick 时刻几何，不再等于 paint 实际画出的几何）。
- 不改设置页预览（`ui/settings/**`）。

---

## 5. 变更契约

```yaml
change_id: 2026-11-16-e01-first-frame-clock
base:
  commit: feat/frame-telemetry-c1 的 HEAD（开工时 git log -1 应为 8963e81；不符就停）
  jar: 已装 0.9.162（读 jar 内 META-INF/plugin.xml）
type: behavior
allowed_paths:
  - src/main/java/com/github/yyyolo7a79/neovidecursor/core/DampedSpring.java      # 抽出纯函数闭式解，update() 改为调用它，逐位等价
  - src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java       # 只读外推接口
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java       # tickSpring 的逐 trail dt、重绘区域
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java     # paint 时刻外推、R4、首次完整 paint 时刻
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/<新>Clock.java          # 可选：R1/R2 规则放进一个不依赖 Swing 的小类，便于探针驱动
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/<新>Probe.java          # 可选：给探针的同包转发（照 CaretAnimatorProbe 的写法）
  - src/main/resources/META-INF/plugin.xml                                        # 版本 0.9.163
  - tools/settings-probe/VFirstFrameClock.java                                    # 新探针（名字可调）
  - tools/settings-probe/build-v-probes.ps1                                       # 只登记新探针
  - CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md                                # 只改 VDocCheck D-1/D-2 守的版本与探针数行
  - docs/sessions/2026-11-16-e01-first-frame-clock/REPORT.md
forbidden_paths:
  - src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java     # D0
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/**
  - src/main/java/com/github/yyyolo7a79/neovidecursor/settings/**
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/**
  - tools/settings-probe/** 里既有探针的断言（只允许登记新探针）
  - build/install.ps1、tools/e01-replay/**、主仓库 .scratch/**、用户配置目录
behavior_change: 见 §3 末尾
scenario_ids:
  affected: [E01, S04, S05]
  must_be_unchanged: [S01, S02, S03, S08]
required_checks: [基线门禁, 全量门禁, D0, 新探针 + 3 组变异, 打包, 安装 DryRun, 安装, 用户实机]
acceptance_owner: user
stop_conditions:
  - 开工时 HEAD 不是 8963e81，或工作区有不属于本任务的已跟踪改动
  - 需要改 allowed_paths 之外的文件
  - 探针重放与 §1.3 M7 序列逐帧差 > 0.02，且不能用规格内的原因解释
  - 门禁出现基线之外的新红
  - DryRun 清单里出现预期外的丢弃字段
```

> 注：开工时本目录里会有决策会话写的 `PROMPT.md`（未跟踪），以及 `docs/INDEX.md` 里新加的一行登记。它们不算「不属于本任务的改动」，随第一次提交一起入库即可。

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | 四组录制时间戳（附录 A）驱动**生产类**重放：大变形帧 ≥ 5/5/8/7；逐帧面积比例与 §1.3 M7 序列差 ≤ 0.02 | `VFirstFrameClock`；探针打印四个事件的完整序列 |
| AC-2 | 同一探针用旧语义（直接 `SpringTrail.update(录制 dt)`、显示 tick 几何）复现 M0：大变形帧 = 4/1/2/4 | 同上，证明夹具与录制一致 |
| AC-3 | 生产跳变分配的四角时长与附录 A 一致（关：100/0/0/50、0/100/50/0；开：20/100/72/20、72/20/20/100） | 同上 |
| AC-4 | R6：合成正常时序（tick 每 6.944 ms、每个 tick 后 0.3 ms paint、跳变 dt=6.944 ms）下 R1 不触发、R2 暂停 ≤ 1 ms；短跳路径逐位不变 | 同上 |
| AC-5 | R4：裁剪区不完整的 paint 画上一次完整几何；完整的 paint 画外推几何；外推几何（Δ ∈ [0, 1/30]）的包围盒 ⊆ 本次重绘请求区域 | 同上 |
| AC-6 | 变异测试：分别去掉 R1、R2、R3 → AC-1 必红；恢复后全绿 | 删 `build\v2-probe\classes` 后全量重编译再跑 |
| AC-7 | `DampedSpring` 抽纯函数后，既有金表（`VShapeGolden` 等）零改动全绿 | 全量门禁 |
| AC-8 | 全量门禁相对基线无新增红；D0 零 diff | §7 命令 |
| AC-9 | 打出 0.9.163 jar 并安装；jar 内 `<version>0.9.163` | §7 命令 |
| AC-10 | 用户实机：E01 关/开各做约 10 次 Enter 与行合并，判断「中间帧」是否改善；S01–S03 快速复测不变 | 用户填 REPORT §7 |

---

## 7. 必跑命令（PowerShell 7，在本工作区根目录）

```powershell
# 0) 起点核对
git status --porcelain
git log -1 --oneline                      # 应为 8963e81
git switch -c fix/e01-first-frame-clock

# 1) 改动前先跑一次基线门禁，记录最后一行 RESULT（不许并发跑两份门禁）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1

# 2) 改完后全量门禁 + D0
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 3) 安装：先 DryRun 看备份/丢弃清单，再真装（底包用已装的 0.9.162；先核对它与 dist\neovide-cursor-0.9.162.jar 的 SHA256）
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.163 -BaseJar <已装 0.9.162 jar 的绝对路径> -DryRun
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.163 -BaseJar <已装 0.9.162 jar 的绝对路径> -NoStart

# 4) 版本核对（读 jar 内，不看文件名）
unzip -p "$env:APPDATA\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | Select-String "<version>"
```

---

## 8. 建议实施顺序

1. 先写 `VFirstFrameClock` 的夹具与 AC-2/AC-3（旧语义复现 M0），确认夹具对。
2. `DampedSpring` 抽纯函数（AC-7 守住逐位等价）。
3. **提交 1**：R1 + R2。探针应得到约 4/5/8/6（§1.3 末尾的 R1+R2 数字）。
4. **提交 2**：R3 + R4。探针应得到 5/5/8/7。
5. 变异测试 → 全量门禁 → 打包安装 → REPORT。

两个提交分开，是为了 R3/R4 在实机上出问题时能单独回退。热路径照现有写法复用数组，不新增每帧分配。

---

## 9. 禁止

- 不改 `core/NeovideConfig.java`；不改既有探针断言；不为让门禁变绿改测试。
- 不 push、不合并、不建 PR、不删分支/工作区。
- 不静默吞异常；`catch` 要回滚状态并打 warn。
- 不把模拟数字写成实机结论；实机观感只由用户判断。
- 范围外的问题写进 REPORT「遗留」，不顺手修。

---

## 10. REPORT 要求

写到 `docs/sessions/2026-11-16-e01-first-frame-clock/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` 的 REPORT 模板，另加：

- 探针打印的四个事件完整序列，与 §1.3 M0/M7 并排；
- 两个提交各自的探针数字；
- 3 组变异测试的红/绿输出；
- 基线门禁与改后门禁的 RESULT 行；
- 回退方法（已核实可用的命令）；
- 契约核对表（§5 每个字段满足/偏离）。

---

## 附录 A：四个 E01 事件的重放夹具

光标 2×55 px；角序 0=TL、1=TR、2=BR、3=BL；四角 = 中心 ±(1, 27.5)。
配置（S01–S08 REPORT §2.3 快照）：`animationLength=0.1`、`shortAnimationLength=0.11`、`trailSize=1.0`、`slopeTicks=0`、`stretchRatioK=4.5`、`leadingSnap=false`、`targetFps=144`；
关实验 `crossShapeExperiment=false`，开实验 `true`。跳变前四角静止在旧位置（遥测核对静止误差 0 px）。

| 事件 | 旧中心 → 新中心 | 行 | 生产分配的四角时长（ms） |
|---|---|---|---|
| 关 #1 | (187.0, 357.5) → (910.0, 797.5) | 6 → 13 | 100 / 0 / 0 / 50 |
| 关 #2 | (910.0, 797.5) → (166.0, 852.5) | 13 → 14 | 0 / 100 / 50 / 0 |
| 开 #1 | (910.0, 797.5) → (166.0, 852.5) | 13 → 14 | 20 / 100 / 72 / 20 |
| 开 #2 | (166.0, 852.5) → (910.0, 797.5) | 14 → 13 | 72 / 20 / 20 / 100 |

tick（相对跳变 tick 的开始时刻 ms / 该 tick 记录的 dt ms；第一个是跳变 tick）：

```text
关#1  0.000/7.977 23.752/23.753 27.687/3.933 30.770/3.083 37.712/6.942 44.671/6.960 51.595/6.923 58.548/6.953 65.900/7.352 73.981/8.083 79.410/5.428 86.320/6.909 93.271/6.952 100.281/7.009
关#2  0.000/23.684 18.572/18.572 30.270/11.699 33.024/2.752 37.342/4.318 44.292/6.954 51.256/6.962 58.183/6.925 65.135/6.952 72.063/6.928 79.048/6.991 85.987/6.935 92.930/6.946 99.855/6.922
开#1  0.000/28.549 24.706/24.705 36.659/11.954 38.733/2.073 43.714/4.982 50.654/6.942 57.598/6.943 64.544/6.946 75.390/10.845 84.515/9.127 85.735/1.218 92.327/6.595 99.265/6.935 106.234/6.971
开#2  0.000/12.725 28.831/28.832 41.133/12.302 42.938/1.804 48.191/5.254 55.132/6.939 62.091/6.960 69.059/6.968 75.974/6.914 82.916/6.942 89.861/6.945 96.814/6.954 103.749/6.933 110.696/6.948
```

面板 paint 开始时刻（ms，相对跳变 tick；`*` = 不是我们请求的 paint，括号里是它的裁剪区 x,y,w,h；其余 paint 是我们自己请求的，按 R4 视为完整覆盖）：

```text
关#1  2.370 15.388*(0,220,1478,935) 24.742 28.105 31.159 38.146 45.186 52.051 58.934 66.233 74.462 79.772 86.647 93.619
关#2  7.843 23.595 30.869 33.283 37.813 44.706 51.608 58.456 65.413 72.342 79.583 86.423 93.409
开#1  13.390 30.541 37.044 38.963 43.965 51.048 57.883 64.776 74.084*(1446,202,29,29) 78.649 84.976 85.953 92.650 99.500
开#2  8.636 24.497*(0,660,1093,495) 34.656 41.803 43.169 48.555 55.588 62.495 69.438 76.303 83.224 90.166 97.177
```

来源：关 `20261115-213852-FREE`，跳变 tick 272 / 1231（首个 paint_seq 308 / 1276）；开 `20261115-214656-FREE`，跳变 tick 458 / 3624（首个 paint_seq 518 / 3742）。

## 附录 B：统计口径

- 面积 = 四角鞋带公式；比例 = 面积 ÷ 该事件动画峰值（用 0.1 ms 细步长跑同一组四角时长得到的最大面积）。
- 只计完整 paint 画出的**不同**状态；序列从跳变后第一次完整 paint 起，到峰值之后第一次 < 12% 为止（不含该帧）。
- 大变形帧 = 比例 ≥ 0.35；最大单帧跌 = 峰值之后相邻两帧比例差的最大值。

## 附录 C：决策会话的参考模型（仅用于对数字，**不得移植进探针**：探针必须调用生产类）

```python
NOM = 1/144
def step(p, v, L, dt):                       # 与 DampedSpring.update 逐行等价
    if L <= dt or abs(p) < 0.001: return 0.0, 0.0
    o = 4/L; c = math.exp(-o*dt); a = p; b = p*o + v
    return (a + b*dt)*c, c*(-a*o - b*dt*o + b)
# 事件按时间排序（同一时刻 tick 先于 paint）
# tick：第一个（跳变）用 NOM；尚未出现首次完整 paint 时 dt=0；之后 dt = t - clock，并令 clock = t
# paint：状态 = 最近 tick 状态再推进 (0 if 未出现首次完整 paint else min(t - clock, 1/30))
#        完整覆盖才出新状态；首次完整 paint 令 clock = t（此时推进量为 0）
#        非我们请求的 paint：裁剪区 ⊇ 外推四角包围盒 ± 11 px 才算完整
```
