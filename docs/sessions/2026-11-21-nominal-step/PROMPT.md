# PROMPT · 2026-11-21 · 跨行动画「卡顿时间丢弃、每拍只喂一个标称帧」— 直接实现 + 实机试装

> 角色：执行会话。决策会话出本 PROMPT，用户是唯一裁决人。
> **用户 2026-11-21 原话**：「prompt要求先改一下我实际试试，如果拖选不好就改成 只要是enter back 或者dt无延迟的场景就不启动」。
> 所以本轮**不做离线 go/no-go 门槛**，而是先改、门禁全绿、装给用户实机看；离线数字只作记录，不作拦截。

---

## 0. 工作区与基线

- 仓库根：`D:\deepseekwork\neovim-cursor-pr`
- 新建工作树（先 `git worktree list` 确认不存在）：
  ```powershell
  git -C D:\deepseekwork\neovim-cursor-pr worktree add D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\nominal-step -b fix/nominal-step analysis/timeline-reconcile
  ```
- **不要用** `frame-telemetry-c1`、`first-paint-wallclock`、`first-paint-cap`、`paint-stall-6c07d1`（别的会话在用或已归档）。
- 基线：`git diff --stat 4165088 -- src` 必须为空（= 0.9.165 源码）。不空就停下报告。
- 版本：**0.9.165 → 0.9.166**，只在本分支，作为试装版本号（理由：试装后要能用 jar 内 `META-INF/plugin.xml` 区分已装的是不是新包；同号覆盖无法核对）。**不合并 main、不 push。**

## 1. 先读

1. `D:\deepseekwork\neovim-cursor-pr\docs\archive\sessions\2026-11\2026-11-21-reset-replay\REPORT-TO-DECISION.md`（在**主仓库**工作目录，不在本分支）——用户思路的来源。其中三处已被决策会话判错（见 §2.3），以本 PROMPT 为准。
2. `docs/sessions/2026-11-20-paint-stall-investigation/FINAL-REPORT.md`——断带的时间线与口径。
3. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java`（全文，156 行）。
4. `ui/SpringTrail.java` 的 `updateClocked` / `resolvePaintGeometry`（约 :295、:373）。
5. `ui/CaretAnimator.java:3276-3277`（`updateClocked(dt, now, nominal, MAX_DT, tickRecovery)`）与 `:3397`（`panel.setPaintCoverage(glowPadding, MAX_DT)`）。
6. `CLAUDE.md`、`docs/SESSION-PROTOCOL.md`。

## 2. 要做什么

### 2.1 问题（证据强度已标）

Enter / Backspace 后 EDT 被占（`实机直接`）。卡顿结束后，`TrailClock` 按**真实流逝时间**喂弹簧：tick 1251 实际喂约 12 ms，tick 1252 喂 18.43 ms。于是同一个角在一拍里走一大段，就是用户看到的「跳变」。
录制 `rec-20261120-143517` 里 enter-1250 各角的现状最大单步（`实机直接`，来自 `detail-trails.csv` 相邻 tick 四角距离）：100 ms 角 **123.3 px**、72 ms 角 160.7 px、20 ms 角 293.7 px。

### 2.2 新规则（行为契约）

只作用于 `TrailClock.active == true` 的跨行动画（与 R1/R2 同一范围），其它路径一字不动。

- **N1 每拍最多一个标称帧，不记账**：`tickDt` 在非暂停、非 recovery、非兜底时返回 `min(tickNanos − clockNanos, nominalDt)`，并照旧 `clockNanos = tickNanos`——超出部分**丢弃**，之后不补。`nominalDt` = `activeDelayNsForTarget()/1e9`（生产整数除法，240 Hz 下 4,166,666 ns）。
- **N2 paint 外推上限也是一个标称帧**：`paintDelta` 的上限从 MAX_DT 改为 `nominalDt`。这保证物理时间单调：paint 显示 `clock + min(paintStart−clock, nominal)`，下一个 tick 推进到 `clock + min(tick−clock, nominal)`，因 `tick ≥ paintStart`，后者 ≥ 前者，**不会画出去又缩回**。
- **N3 保留**：R1（跳变帧 `min(dt, nominal)`）、R2（首次完整 paint 前暂停 + 50 ms 兜底）、R4（不完整 clip 画上次完整几何）、recovery 分支、短跳（打字/删字）路径、调度、重绘区计算（`accumulateRepaintBounds(acc, MAX_DT)` 不改——包围盒偏大是安全的）。
- **N4 不加快照、不加重置**：R1 首帧已经是「跳变后第一个标称帧」，7/7 与上游第 1 帧相同（90.34 px），本来就是从头开始播。

实现位置自己定（建议：`onJump` 时把 `nominalDt` 存进 `TrailClock`，`tickDt`/`paintDelta` 内部取 `min(maxDt, nominal)`；这样 `CaretAnimator` 调用点可以不动）。热路径零分配，EDT-only 契约不变。

### 2.3 REPORT-TO-DECISION 里已判错、不要照抄的三处

1. **四角时长**：用户配置开着 `crossShapeExperiment`，跨行走 A-like 分支，录制 `duration_ms0..3` 实测为 **20 / 100 / 72 / 20 ms**（按 rank 分配），不是报告 §4 的 100/50/0/0（那是开关关闭时的分支）。
2. **「最大单步 20–30 px」只对 100 ms 角成立**。按生产闭式解、4.17 ms 步、跳变距离约 465 px 计算（`理想化重放`）：100 ms 角 **28.4 px**、72 ms 角 **39.5 px**、20 ms 角 **136.3 px**。20 ms 角的 136 px 是它本身形状，上游每帧也是这样，**不是要消掉的东西**。
3. **额外延迟不是固定 92 ms**，而是「动画期间被丢弃的时间之和」。粗算 enter-1250 约 30 ms、enter-4370 约 8 ms（`推断`，§4 要求实测）。

## 3. 能达成 / 不能达成（如实写进 REPORT）

- 能：卡顿后每个角每拍最多走一个标称帧的量，最长角从一拍 123 px 变成每拍 ≤ 28.4 px 的连续运动。
- 不能：消除卡顿本身（EDT 被占，屏幕本来就冻着）；保证每个标称帧都上屏（取决于两次 tick 之间有没有一次完整 paint）。
- 代价：跨行动画整体推后「被丢弃的时间」，拖尾在卡顿后会比文字慢一点。这是定义性质。

## 4. 步骤

### 阶段 A · 实现 + 守门
1. 改 `TrailClock`（必要时 `SpringTrail`/`CaretAnimator` 的参数传递），只实现 N1/N2。
2. 新探针 `VNominalStep`（注册进 `build-v-probes.ps1`），至少断言：
   - a. 跨行动画中，一个 tick 的墙钟间隔 25 ms 时，喂给弹簧的步长 = nominal（不是 25 ms、也不是 MAX_DT）；
   - b. 下一个正常 tick（4.17 ms）步长 = 4.17 ms——**欠账不补**；
   - c. paint 外推 ≤ nominal，且下一 tick 后的物理时间 ≥ 上次 paint 的物理时间（不缩回）；
   - d. 短跳（打字）路径与改前逐位一致；
   - e. 非跨行 / `active=false` 时 `tickDt` 原样返回 `providedDt`；
   - f. R2 暂停与 50 ms 兜底行为不变。
   每条做变异测试（例如把 N1 改回 `min(dt, maxDt)`，a 必红；把欠账补回，b 必红；N2 改回 MAX_DT，c 必红），记录「改坏 → 哪条红」。
3. 既有探针（尤其 `VFirstFrameClock`）里编码「tickDt = 墙钟 / paintDelta 上限 MAX_DT」的断言会红：这是**契约变更**，改断言方向并在旁边写「2026-11-21 N1/N2 契约变更，非缺陷」，**不删断言**；每处改动在 REPORT 列出。
4. 离线记录（不拦截）：用 `tools/cross-shape-diff/` 现有重放器（`first-paint-wallclock` 分支里的 `FirstPaintReplay` 可参考，它直接调生产 `updateClocked`）对 `rec-20261120-143517` 的 7 次 Enter/Backspace 输出：每个角的最大单步（改前 / 改后）、动画结束时刻推迟多少 ms。拖选 `rec-R2` 的 M3 峰值、`rec-outview` 越界挂尾（现状 176.44 ms）各给一个改前 / 改后数。跑不通就写「未做」，不阻塞阶段 B。

### 阶段 B · 门禁 + 打包
5. 全量门禁（唯一入口，带 `-Repo`，不并发）：
   ```powershell
   pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\nominal-step
   ```
   已知基线：`VSleep`/`VSleep2` 环境敏感红、`VRegr2` informational。其余新增红必须分清契约变更还是真回归。
6. D0：`git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java`。
7. 版本 0.9.166，`build\install.ps1 -Version 0.9.166 -DryRun`，把备份/丢弃清单贴给用户。
8. **真装前先问用户「IDEA 里的文件已保存吗」**，得到确认再 `-NoStart` 安装；装后读 jar 内 `META-INF/plugin.xml` 确认是 0.9.166。

### 阶段 C · 用户实机
9. 请用户做两组，各约 15 秒，**逐字记录用户原话，不替用户下判断**：
   - Enter×4 + Backspace×3；
   - 鼠标拖选上下来回。
10. 用户若说拖选变差 → 进入阶段 D；若说都可以 → 写 REPORT 收尾。

### 阶段 D · 仅当用户说拖选不好（用户预先授权的退路）
11. 把 N1/N2 的生效范围收窄到**由 Enter / Backspace 引起的跨行跳变**（即跳变那一刻文档行数发生了变化）；拖选、方向键、点击等其它跨行跳变回到 0.9.165 行为（逐位一致）。判据实现自己定，但必须是「行数变化」这一类可测事实，不许用时间阈值猜。
12. 补探针：拖选类跳变与 0.9.165 逐位一致（含变异测试）；重跑全量门禁 + D0；版本 0.9.167；同样先 DryRun、先问「已保存吗」再装；再请用户只测拖选 + Enter/Backspace 各一组。

> 用户说「或者 dt 无延迟的场景就不启动（感觉像是废话）」——确实基本是废话：没有卡顿时每拍墙钟 ≈ 4.17 ms，N1 的 `min(墙钟, nominal)` 等于墙钟，本来就不生效。唯一差别是 tick 抖动略超 4.17 ms 时（活动段平均约 4.35 ms）会被截到 4.17 ms，动画慢约 4%。所以阶段 D 只按「Enter/Backspace」收窄，不另加「有无延迟」开关。

## 5. 禁止

- 不改 `core/NeovideConfig.java`（D0）。
- 不用 `paintImmediately`、忙等、`parkNanos`。
- 不改 R4、短跳、recovery、调度、重绘区。
- 不加 UI 控件、不加设置项（要加先问用户）。
- 不 push、不合并 main、不删分支或工作树；不碰别的会话的工作树。
- 不并发跑门禁；不用 `git add -A`，逐个文件 add；工作树里名字乱码的误建目录不删、不 add。
- 带路径的命令用 PowerShell。
- 不为门禁变绿改断言而不写理由；改方向必须配变异测试。

## 6. 证据纪律

每个结论标：`实机直接` / `逐位重放` / `理想化重放` / `推断` / `未验证`。引用 25.29 ms 时写明它是 tick 墙钟间隔。用户观感只引原话。

## 7. 交付

`docs/sessions/2026-11-21-nominal-step/REPORT.md`：结论 / 根因 / 改动清单 / 探针与变异记录 / 门禁数字（含 RESULT 行原文）/ 离线记录 / 用户原话 / 未验证项 / 遗留。提交到 `fix/nominal-step`，逐文件 add。
