# PROMPT · 2026-11-20 · Enter/Backspace 断带：首次完整 paint 按墙钟求姿势（D′-S1）— 先离线门槛，通过才实现

> 状态：待执行。**决策已由决策会话作出（用户 2026-11-20 原话：「我希望你来裁决因为我真的不知道这个是否能达成」）**；验收人仍是用户。
> 角色：**执行会话**（计划由 GPT-6 Luna 执行）。阶段 1（离线门槛，不改代码）→ 通过才进阶段 2（实现）→ 阶段 3（门禁与安装）→ 阶段 4（实机验收）。每阶段结束提交一次。
> 工作区：**新建 worktree**（不要用 `frame-telemetry-c1`，那里有别的会话）：
> `git worktree add -b fix/first-paint-wallclock D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\first-paint-wallclock analysis/timeline-reconcile`，之后**所有命令都在新 worktree 里跑**，不要 cd 到主仓库。
> 基线：`analysis/timeline-reconcile` 的 HEAD = 提交本 PROMPT 的 `docs: 首帧墙钟 D′-S1 PROMPT`，其父 `338dc5b`；`git diff --stat 4165088 -- src` 必须为空（= 0.9.165 代码）。不符就停。
> 版本：0.9.165 → **0.9.166**（仅阶段 2 通过后）。
> 本文件自包含；遇到本文没写到的**产品**问题，停下问用户，给选项。

---

## 0. 开工声明与必读

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 阶段 1 离线门槛 → （通过）阶段 2 实现 → 阶段 3 门禁/安装 → 阶段 4 实机验收 → 审查 → REPORT
已读：§三 / §四
```

必读（按顺序）：
1. `D:\claudework\_templates\claude-workspace-workflow.md` 的「三」「四」
2. 本工作区 `CLAUDE.md`（执行摘要、禁止、§五陷阱 3/4/14）；`docs/CHANGE-CONTRACT.md`；`docs/SESSION-PROTOCOL.md`
3. **`docs/sessions/2026-11-20-paint-stall-investigation/FINAL-REPORT.md`**（审查修正版，本轮根因与数字；§0 是上一版的错误清单，先读）
4. `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`（尤其 §6 修法候选、§9；旧口径 A/B/C = 少钳制/保持/物理子步，**与本轮 S1/S2/S3 是两组东西，别混**）
5. `src/main/java/.../ui/TrailClock.java` **全文**；`ui/SpringTrail.java` 的 `updateClocked` / `resolvePaintGeometry` / `coversCandidate` / `accumulateRepaintBounds`（行号先 grep）
6. `docs/sessions/2026-11-16-e01-first-frame-clock/REPORT.md`（R1–R4 当初为什么加；**E01 的「大变形帧」重放口径在这里**，阶段 1 要复用）
7. `tools/cross-shape-diff/`（`CrossShapeDiff.java`、`TimelineReplay*`、`upstream-oracle.mjs` 及 README；本分支上已有，**扩展，不重写**）
8. `docs/IDEA-PLATFORM-OPTIMIZATION.md` §3.1（`paintImmediately` 已证伪，**禁用**）

读完复述 §2 目标、§4 非目标、§5 允许改的文件。

**本项目规矩（违反即返工）**：没有 JUnit，门禁 = `tools/settings-probe/build-v-probes.ps1`（唯一入口、不并发）；D0（`core/NeovideConfig.java` 零 diff）；探针必须调用生产代码；新断言做变异测试；门禁与安装只在 **PowerShell 7** 里跑（bash 会吃反斜杠，产生误路径目录；该目录不删、不 `git add`）；逐个文件 `git add`，不用 `-A`；全程简体中文，结论先行，每条因果陈述标证据强度（`实机直接` / `逐位重放` / `理想化重放` / `推断` / `未验证`）。

---

## 1. 决策与理由（决策会话，已定；执行者不要重新选方向）

**问题（`实机直接`，来源 FINAL-REPORT）**：Enter/Backspace 改变文档行数时，IDE 把 EDT 占住 9–24 ms（`dispatch_edt_wait` 占 raw_dt 的 94.8%）。跳变 tick 之后的**第一次完整 paint 要到 +3.9~+13.0 ms 才发生**，且画的是 R1 的首帧（宽 90.3 px，R2 暂停期时钟不走）；其后 2–3 次 paint 是 `fallback-old`（R4，clip 为 1598×45 行级条，不覆盖光标）；下一次完整 paint（+15.76 ms）才出新姿势（约 281 px）。用户看到的就是「窄帧 → 突然弹出」。

**选 D′-S1**：把「第一次完整 paint 画什么」从「首帧 90.3」改成「按墙钟、从跳变 tick 起算的闭式解姿势」，并让之后的 tick 从同一锚点（跳变 tick）继续，不再把停顿期丢掉。
- 它是唯一让「第一次出现的画面」**按定义**等于「上游在同一墙钟时刻的姿势」的做法（弹簧闭式解可按时间复合，所以不依赖步长；`理想化重放`）；
- 不改 R1、不改 R4、不开新线程、不用 `paintImmediately`、不碰调度；
- 与旧 A（少钳制）比：A 的首帧是一个固定的「更宽」，与上游同一时刻的姿势无保证；
- **D（后台直接绘制）不选**：层级 / 点击穿透 / DPI / 线程安全全部未验证，是另一个工程，本轮不碰。

**能达成什么、达不成什么（必须原样写进 REPORT，不许夸大）**：
- 能：消掉「90.3 窄帧 → 弹出」，第一次出现的画面与 VS Code 同时刻同姿势（`推断`，待阶段 1/4 验证）。
- **不能**：消除第一次 paint 之前的 ~4–13 ms 停顿（EDT 被占，Swing 画不了）；不能让停顿窗口里的 2–3 次 paint 各画不同姿势（后面的是 R4 `fallback-old`，会重复第一次完整 paint 的姿势；要不同姿势须强制完整 repaint 或改 R4，**本轮不做**）。用户「让那四次真的在画」的思路因此**只能实现第一次**，要在 REPORT 与最终回复里直说。

**为什么要先做阶段 1 门槛**：D′ 改的是 R2「首次完整 paint 前时钟暂停」的语义，而 R2 是 0.9.163 为 E01 加的；方向对不对不能靠推理，要先用现有录制把现状 / D′-S1 / A 三种做法在同一输入上的第一次完整 paint 姿势与上游比出来，**过了才写生产代码**。

---

## 2. 目标

1. 阶段 1：用已有录制离线回答「D′-S1 在 7 次 Enter/Backspace 上，第一次完整 paint 的姿势是否比现状更接近上游同时刻姿势；有无新的坏帧」。给 go / no-go。
2. 阶段 2（仅 go）：在 `TrailClock`（必要时 `SpringTrail.resolvePaintGeometry` 的取值点）实现 D′-S1，附守门探针 + 变异。
3. 阶段 3：全量门禁、D0、打包、DryRun、安装 0.9.166（**装之前问用户「已保存吗」**）。
4. 阶段 4：请用户做一组 ≤15 秒的实机操作，用遥测离线判定第一次完整 paint 的几何，并逐字记录用户观感。

---

## 3. 规格

### 3.1 行为契约（阶段 2 的实现目标；阶段 1 用重放函数表达同一契约）

设跳变 tick 的开始时刻为 `Tj`（`jumpTickNanos`），第一次完整 paint 的开始时刻为 `Pf`：

- **B1 锚点**：模拟时钟的锚点保持在 `Tj`，**不在 `onFullPaint` 时被改到 `Pf`**（S2 现状是改到 `Pf`，停顿期被丢）。
- **B2 第一次完整 paint 的姿势**：= 跳变首帧状态（含 R1 的 `min(providedDt, nominalDt)`）再按闭式解外推到 `t = min(Pf − Tj, MAX_DT)` 的姿势（沿用 R3 的外推能力，改的是**外推的起点与时长**，不是新写物理）。
- **B3 单调性**：之后第一个 tick 的 `tickDt` 从 `Tj` 起算（= tick 时刻 − `Tj`，受 MAX_DT 钳制），其姿势必须**不落后于** B2 画出的姿势（宽度 / 位移不得出现「画出去又缩回」）。**这条是 E01 的核心风险**，阶段 1 必须量。
- **B4 R2 暂停**：暂停期间 `tickDt` 仍可返回 0（避免 tick 预支），但**暂停结束后补回暂停期的墙钟**，由 B1 的锚点保证；50 ms 兜底（`FALLBACK_NANOS`）保留。
- **B5 不变量**：R4（不完整覆盖画上一次完整几何）、短跳路径（`lastJumpWasShort`）、非时钟路径（`update(dt)`）、调度、局部重绘区计算：行为不变。
- **B6 作用面**：D′-S1 作用于**所有走时钟路径的跳变**（含拖选的跨行跳变），不为 Enter 另设开关（不加 UI 控件，不加隐藏开关）。拖选因此会受影响——**阶段 1 必须把拖选一并重放**，不比现状差才算过（见 §3.2 G-3）。

### 3.2 阶段 1：离线门槛（evidence，**不改 `src/`**）

在新 worktree 里，扩展 `tools/cross-shape-diff/` 的重放驱动器（反射驱动**生产** `SpringTrail`/`TrailClock`，不复刻算法），对 `.scratch/cross-shape-diff/rec-20261120-143517`（7 次 Enter/Backspace）、`rec-R2`（拖选）、`rec-outview`、`rec-arrow` 同输入，跑三种策略：

| 策略 | 定义 |
|---|---|
| **cur** | 现行 0.9.165（`updateClocked` + 在 `Pf` 完整 paint，锚点 → `Pf`） |
| **dp** | D′-S1：B1–B4。**在重放驱动器里实现一个「候选时钟」**（放 `tools/` 下，不进 `src/`；若必须借用生产类的包私有方法，用反射并在 README 写明）——它是阶段 2 的行为原型 |
| **A** | 少钳制：跳变 tick 的 dt 取 `min(rawDt, MAX_DT)`，其余同 cur（只作对照，不实现） |

输入的 tick 时刻、目标、`Tj`、`Pf` 取自录制：`detail-ticks`（`start_ns`、`raw_dt_ns`）、`detail-paints`（完整 paint 的 `start_ns` 与 clip）。**`Pf` 用录制里真实的第一次完整 paint 时刻**（这是实机 EDT 停顿的体现）。对照基准 = `upstream-oracle.mjs` 的 U-S0（240 Hz rAF 网格，见 REPORT-TIMELINE §3.1 口径）。

每个事件、每种策略输出：
- **Q-a 首次完整 paint 的姿势**：宽 `w`、`h`、左右斜，与 U-S0 **同墙钟时刻**的差（`|Δw|`、`|Δskew|`）。
- **Q-b 之后 6 个 rAF 格（≈25 ms）的逐帧宽度序列**（cur / dp / A / U），并标出相邻帧最大步长 `max|Δw|`（FINAL-REPORT 给的平滑判据：≤120.8 px = U-S0 最大步长）。
- **Q-c 单调性（B3）**：是否出现「画出去的宽度 > 之后 tick 姿势」的缩回，列出事件与差值。
- **Q-d E01 回归检查**：用 `e01-first-frame-clock/REPORT.md` 的「大变形帧」口径，在 `rec-R2` / `rec-R1` 上数 dp 与 cur 各多少，**dp 不得比 cur 多**。
- **Q-e 拖选与越界**：`rec-R2` 的 M3 纵向跨度、M4 挂尾时长（定义同 REPORT-TIMELINE §3.2），`rec-outview` tick 218–222 的挂尾；dp 与 cur 并列。

**go / no-go（先写死，再看数据）**：
- G-1：7 次 Enter/Backspace 中，**≥ 6 次** dp 的 Q-a `|Δw|` ≤ min(cur, A)；
- G-2：Q-c 无缩回（所有事件 dp 的后续姿势 ≥ 已画姿势，容差 1 px）；Q-b 的 `max|Δw|` dp ≤ cur；
- G-3：Q-d dp 的大变形帧数 ≤ cur；Q-e 拖选 M3、M4 dp 不比 cur 差（容差 5%），`rec-outview` 挂尾 dp ≤ cur。
- 全满足 → **go**；任一不满足 → **no-go**：停下，REPORT 写出哪一条、哪个事件、数字，**不进入阶段 2，不擅自换成 A**，交回决策会话。
- 验证重放驱动器自身：cur 策略在 7 个事件上的第一次完整 paint 几何必须与录制的 `detail-painted`（`geometry_source=tick` 的完整 paint）**逐位一致（≤1e-6 px 或能解释的 float 差）**，否则驱动器有问题，停下。

阶段 1 结束提交：`test: 首帧墙钟 D′-S1 离线门槛（cur/dp/A × 4 类录制）`。

### 3.3 阶段 2：实现（仅 go；`type: behavior`）

- 只改 `TrailClock`（B1/B2/B4）和 `SpringTrail` 里**取外推姿势的那一处**（`resolvePaintGeometry` / `paintDelta` 调用点）；先读清 `onJump`/`tickDt`/`onFullPaint`/`paintDelta` 的状态机，再定改法，在 REPORT 写「改前状态机 → 改后状态机」。
- 保持 EDT-only 契约（`TrailClock` javadoc）：**不新开线程，不跨线程共享可变状态**。
- 探针（新增 `VFirstPaintWallclock`，注册进 `build-v-probes.ps1`；调用生产 `SpringTrail`/`TrailClock`）至少：
  1. 第一次完整 paint 的姿势 = 闭式解在 `min(Pf−Tj, MAX_DT)` 的值（逐位，允许 1e-6）；
  2. B3：之后的第一个 tick 姿势不落后于已画姿势；
  3. 50 ms 兜底路径仍结束暂停；
  4. 不完整 clip 仍 `fallback-old`（R4 未被改坏）；
  5. 短跳 / 非时钟 `update(dt)` 路径逐位不变；
  6. 变异：把锚点改回 `Pf`（即还原 S2）→ 断言 1 必须红；把外推时长改成 0 → 断言 1 必须红；去掉 B3 保护 → 断言 2 必须红（若实现里没有可去掉的保护，说明 B3 靠结构保证，写明）。变异后**删 `build\v2-probe\classes` 全量重编**。
- 既有断言里编码了 R2「暂停且锚点到 `Pf`」语义的（如 `VTrailClock*` 类，先 grep），会因契约变更变红：**改断言方向并在旁写清「契约变更，非缺陷」，逐条列入 REPORT**，不得删断言、不得为变绿而放宽。
- 版本 0.9.166：只改 VDocCheck 守的版本行与探针数行（`CLAUDE.md` §二、`START-HERE.md`、`docs/NEXT-STEPS.md` 如被守），其余文案不动。

阶段 2 提交：`feat: 首次完整 paint 按墙钟求姿势（D′-S1，0.9.166）`。

### 3.4 阶段 3：门禁与安装

按 §7 命令。基线已知：`VSleep`/`VSleep2` 环境敏感红、`VRegr2` informational；出现任何其他新红先分辨「契约变更」还是「真回归」。DryRun 丢弃清单必须为空。**装之前先问用户「IDEA 已保存吗」**（`install.ps1` 会关闭 IDEA），得到确认再执行。

### 3.5 阶段 4：实机验收（给用户一组操作，等「好了」）

开停测量：`Ctrl+Shift+A` → 「Neovide 光标：开始帧测量 / 停止帧测量」，标记：「标记 E01」。**一组**：在代码文件里连续做 Enter ×4、Backspace(删行) ×3，每次间隔 ≥1 秒，每次后按一下标记；约 15 秒。完成后问用户一句观感，**逐字记录，不替用户归因**。

离线判定（`实机直接`）：每次事件的第一次完整 paint 的 `geometry_source`、宽度、与 U-S0 同时刻的差；后续 tick 是否缩回；fallback-old 占比；与 cur（0.9.165 录制）并列。**另请用户做拖选一组（同 R2，≤15 秒）确认仍丝滑**（用户 2026-11-20：拖选与单行输入现在丝滑，不得改坏）。

---

## 4. 非目标

- 不改 R1、R4 的判定逻辑与 `fallback-old` 的行为；不强制完整 repaint；不让 2–3 次后续 paint 各画不同姿势。
- 不用 `paintImmediately`；不新开线程；不做 BufferStrategy 直绘；不改调度 / `awaitUntil` / 局部重绘区计算 / 辉光绘制。
- 不改短跳分支、`assignRanks`、A-like 时长公式、实验关路径、`maxTrailDistanceFactor`。
- 不加 UI 控件、不加隐藏开关；不改用户配置。
- 不消除 EDT 停顿本身，不承诺做到（见 §1）。
- 不查 `BUG-REGRESSION-TYPING.md`。

---

## 5. 变更契约

```yaml
change_id: 2026-11-20-first-paint-wallclock
base:
  branch: analysis/timeline-reconcile（git log -2：本 PROMPT 提交 → 338dc5b）
  src: 与 4165088 零 diff（git diff --stat 4165088 -- src 为空；不空就停）
  jar: 已装 0.9.165（读 jar 内 META-INF/plugin.xml）
type: evidence(阶段1) + behavior(阶段2)
allowed_paths:
  - tools/cross-shape-diff/**                      # 阶段 1 驱动器扩展、README
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java       # 阶段 2，仅 go 之后
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java      # 阶段 2，仅取外推姿势那一处
  - tools/settings-probe/**                        # 新探针 + 注册 + 契约变更断言（改方向不删）
  - CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md # 只改 VDocCheck 守的版本行与探针数行
  - docs/INDEX.md                                  # 本轮一行
  - docs/sessions/2026-11-20-first-paint-wallclock/**   # REPORT.md、figures/
  - .scratch/first-paint-wallclock/**              # 中间产物与实机 CSV 副本（不提交）
forbidden_paths:
  - core/NeovideConfig.java（D0）
  - core/DampedSpring.java、core/TrailCorner.java、ui/CaretAnimator.java、ui/CaretTrailPanel.java、ui/RenderScheduler.java
  - 上游扩展目录（只读）、用户配置 XML、其他会话的 worktree（paint-stall-6c07d1、frame-telemetry-c1 等）
behavior_change:
  - 第一次完整 paint 画墙钟姿势（锚点 Tj）；R2 暂停结束后补回暂停期墙钟
scenario_ids:
  affected: [E01, Enter 创建行, Backspace 删除行, 鼠标拖选跨行]
  must_be_unchanged: [单行输入/删除（短跳）, R4 fallback-old, 实验关路径, A-like 时长公式]
required_checks: [起点核对, 驱动器自检(cur 逐位复现录制), 阶段1 go/no-go, 阶段2 守门+变异, 全量门禁, D0, 打包, DryRun, 安装, 实机 Enter/Backspace 组, 拖选组, 用户验收]
acceptance_owner: user
stop_conditions:
  - src 与 4165088 有 diff，或有已跟踪文件的未提交改动
  - 驱动器 cur 策略与录制 detail-painted 不逐位一致
  - 阶段 1 任一 go 条件不满足（停在阶段 1，不实现、不换 A）
  - 阶段 2 需要改 forbidden_paths 之外的文件，或发现必须开新线程 / 强制完整 repaint 才能成立
  - 门禁出现基线之外的新红且不是契约变更
  - DryRun 丢弃清单非空
  - 实机拖选或单行出现比 0.9.165 更差的迹象（用户或遥测）：立即停，报告，不自行回退或加开关
```

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | 起点：`git diff --stat 4165088 -- src` 为空；worktree 新建成功 | REPORT 贴输出 |
| AC-2 | 驱动器自检：cur 在 7 事件的第一次完整 paint 几何与录制逐位一致 | REPORT 表 |
| AC-3 | 阶段 1：7 事件 × {cur, dp, A} 的 Q-a/Q-b/Q-c 表 + Q-d + Q-e；G-1/G-2/G-3 逐条判定与 go/no-go | REPORT + CSV 路径 + 图 |
| AC-4 | 阶段 2 守门 6 条绿，三个变异都红（原文），既有契约变更断言逐条列出理由 | 门禁日志 |
| AC-5 | 全量门禁无基线外新红；D0 零 diff；DryRun 丢弃清单空；jar 内 `<version>0.9.166` | §7 命令输出 |
| AC-6 | 实机 Enter/Backspace 组：每次事件第一次完整 paint 的 `geometry_source` 与宽度，与 U-S0 同刻差、与 0.9.165 录制并列；后续 tick 无缩回 | REPORT 表 |
| AC-7 | 实机拖选组：仍丝滑（用户原话）；遥测 M3/M4/fallback-old 占比不比 0.9.165 差 | REPORT |
| AC-8 | **直接回答**：①「90.3 窄帧 → 弹出」是否消失；②第一次完整 paint 之前的停顿仍在多少 ms（数字）；③用户原话观感 | REPORT |
| AC-9 | REPORT 里每条因果陈述带证据强度标签；§1「能/不能」两节原样保留并用数据更新 | 通读 |

对照图（SVG，沿用 `.scratch/cross-shape-diff/make-svg*.mjs`）：至少一张「7 事件第一次完整 paint 宽度：U 蓝 / cur 橙 / dp 绿 / A 紫」。

---

## 7. 必跑命令（PowerShell 7）

```powershell
# 0) 新 worktree 与起点核对（在任一已有 worktree 里执行 git worktree add，之后 cd 进新目录）
git worktree add -b fix/first-paint-wallclock D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\first-paint-wallclock analysis/timeline-reconcile
Set-Location D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\first-paint-wallclock
git status --porcelain
git log -2 --oneline                      # 本 PROMPT 提交 → 338dc5b
git diff --stat 4165088 -- src            # 必须为空

# 1) 上游哈希（对照器自己也会核对）
Get-FileHash -Algorithm SHA256 "C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js"

# 2) 门禁：阶段 2 改动前基线一次、阶段 2 后一次、收尾一次；看最后一行 RESULT；不许并发
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\first-paint-wallclock
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 3) 打包安装（仅阶段 3）：先 DryRun；真装前必须问用户「已保存吗」
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.166 -BaseJar <已装 0.9.165 jar 的绝对路径> -DryRun
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.166 -BaseJar <已装 0.9.165 jar 的绝对路径> -NoStart
unzip -p "$env:APPDATA\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | Select-String "<version>"
```

新 worktree 里没有 `.scratch/` 录制：从 `D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\.scratch\cross-shape-diff\rec-*` **复制**（只读源）到新 worktree 的 `.scratch/first-paint-wallclock/`，不要移动、不要改源。

---

## 8. 与用户配合

- 阶段 1、2 不需要用户。阶段 3 装之前问「已保存吗」。阶段 4 一次只给一组操作，等「好了」再给下一组。
- 任何「这个现象算不算问题」的判断、任何要放宽 go 条件的想法：停下问，给选项。
- 不许做：不替用户归因；不把 `理想化重放` 说成实机结论；不把「第一次 paint 之前的停顿」说成已消除。

---

## 9. 禁止

- 不改 `core/NeovideConfig.java`；不为让门禁变绿改断言（契约变更按 §3.3 办）；不删断言。
- 不改上游文件；不把上游代码复制进仓库；不 push、不合并、不建 PR、不删分支 / 工作区 / `.scratch/`；不用 `git add -A`；不动别的会话的 worktree。
- 不用 `paintImmediately`；不新开线程；不加隐藏开关。
- 不静默吞异常；脚本失败打印原因并非零退出；`catch` 必须回滚状态 + warn。
- 每阶段提交一次（`test:` / `feat:` / `docs:`，正文写改了什么 + 为什么 + 怎么验证）。

---

## 10. REPORT 要求

写到 `docs/sessions/2026-11-20-first-paint-wallclock/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` 模板（结论 / 根因 / 改动清单 / 证据 / 门禁数字 / 未验证项 / 遗留），另加：

1. **三句话结论**：阶段 1 go/no-go；若实现，第一次完整 paint 的宽度是否与上游同刻一致；用户观感原话。
2. 状态机「改前 → 改后」对照；每处契约变更断言的清单与理由。
3. AC-3 的完整表与图；Q-d 的大变形帧数 cur vs dp。
4. 能 / 不能（§1 两节）用数据更新后的版本；**停顿仍在多少 ms**。
5. 未验证项（至少：EDT 占用的来源——「文档行数 ±1」只是推断；VS Code 实际 rAF 抖动；离电；撕裂；Monaco 与本机 EDT 差异）；遗留（含「要让后续 2–3 次 paint 各画不同姿势」的候选与代价，只列不做）。
6. 契约核对表（§5 每个字段：满足 / 偏离）。
