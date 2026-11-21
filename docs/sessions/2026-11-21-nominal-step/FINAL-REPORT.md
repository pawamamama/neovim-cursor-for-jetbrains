# FINAL REPORT · 2026-11-21 · N1/N2（0.9.166）+ 阶段 D（0.9.167）整轮收口

> 状态：**实现、门禁、逐位重放、安装已完成；实机验收部分闭环**（Enter/Backspace 已成功；拖选已恢复 0.9.165；「有几率残影」是定义代价，下一步取证）。
> 分支：`fix/nominal-step`　HEAD：`55d4bc8`　远程：**未 push**（`fork/main...HEAD = 0/84`）、**未合并 main**。
> 本报告只写文档：**不改代码、不跑门禁、不再安装**。0.9.167 已于 2026-11-21 13:51 安装并独立核验（这是本轮交付的一部分，不是本报告动作）。
> 上游报告：[0.9.166 的 REPORT](REPORT.md) · [阶段 D 的 REPORT](../2026-11-21-drag-scope/REPORT.md)

---

## 0. 一句话结论

N1/N2 在 **0.9.166** 把 Enter/Backspace 的跨行跳变从「一拍走完一大段」改成「每拍最多一个标称帧」：实机每拍最大位移 / 跳变距离从 0.9.165 的 **0.632** 降到 **0.293**（S 峰），用户验收「wc方案成功了」。**0.9.167** 用「跳变那一刻文档行数是否变化」把 N1/N2 收窄到 Enter/Backspace：拖选/方向键/越界与 0.9.165 **逐位一致 0.000 px（6/6 窗口）**，Enter/Backspace 与 0.9.166 **逐位一致 0.000 px（8/8 窗口）**。剩余「有几率残影」是 PROMPT §3 已声明的「丢弃时间」代价（拖尾比文字慢 10.6–56.5 ms），**不是未完成的 AC**；下一步先统计 `detail-painted` 的 `geometry_source`，再决定改 R4 重绘覆盖还是缩短可见尾巴，**不改阶段 D 判据**。

---

## 1. 两个版本各做了什么

### 0.9.166（N1/N2，提交 `5e6bd2e`）

| 改动 | 内容 |
|---|---|
| `TrailClock` | N1：跨行动画进行中，非暂停 / 非 recovery / 非兜底 tick 的物理步长 = `min(tickNanos−clockNanos, min(maxDt, nominalDt))`；墙钟照常对齐，超出**丢弃不补**。N2：`paintDelta` 上限同样收到标称帧，保证显示时间单调。R1/R2/R4、短跳、recovery、调度、重绘区不变 |
| 探针 | 新增 `VNominalStep` **21 条**（含 N1-a2/a3、N1-b2、N1-f3、N2-c2 等）；`VFirstFrameClock` 的 M7 金表更新为 N1/N2 契约，`AC-7e` 改机制断言 + 补 `AC-7e2` 端到端 |
| 变异 | M1–M9：tickDt 改回 maxDt、记账、paintDelta 改回 maxDt、!active 截断、兜底截断、删 forgetPainted、R4 忽略 hasPainted、nominal 来源写错、providedDt 顶替墙钟差 —— 各自红对应断言 |
| 双审 | 2 个只读代理（java-reviewer + code-reviewer）；HIGH 同源（`alwaysHighFps=false` 慢放，用户裁决不在本轮），MEDIUM/LOW 已修或披露 |

### 0.9.167（阶段 D，提交 `be7a3cc` + `e813f13` + 报告/安装提交）

| 改动 | 内容 |
|---|---|
| 判据 | `TrailClock.DocLineGate`：跳变那一刻**文档逻辑行数变化**才启用 N1/N2；`Document.getLineCount()` 由 `getModificationStamp()` 门控（纯移动帧零额外读取），在既有 read action 内读；每个 animator 一份；读失败 `skip(stamp)` 让基线失效并 warn 一次 |
| 时钟 | `capDt`（0 = 不启用 N1/N2，退回 0.9.165 的 `maxDt`）；`onJump` 新增 gate 参数；recheck 继承只认「视觉位置/戳未变」的纠正帧（`recheckCorrectionThisFrame` + `trail.isAt`） |
| 探针 | 新增 `VDragScope` **64 条**（判据状态机 / TrailClock gate 行为 / 端到端真实 `CaretAnimator` / 源码接线 / static 字段 / 慢路径纯移动零读取 / R4 gate=false）；`VNominalStep` 的 N1-g 跟随新调用形状；门禁 PASS/FAIL 统计正则改为 `^\s*` |
| 变异 | M1–M16 全部按预期红（含 M9 继承放宽、M15 skip 基线不失效、M16 漏清纠正集） |
| 审查 | 第一轮 **6 个只读代理**（审查范围 = 本工作树全部改动；禁止子代理）：0 CRITICAL / 6 HIGH（去重 2 类，已修）/ 27 MEDIUM / 31 LOW；第二轮 **3 个只读代理**复审修复增量：0 CRITICAL / 0 HIGH |

---

## 2. 证据（每条标强度）

| 结论 | 证据 | 强度 |
|---|---|---|
| Enter/Backspace 每拍最大位移 / 跳变距离 0.203（首拍）→ 0.293（S 峰），与墙钟 33.9/24.0/19.8 ms 无关；0.9.165 为 0.632 | 0.9.166 实机遥测 `20261121-124321-FREE`，11 次跨行 | **`实机直接`** |
| 拖选 / 方向键 / 越界恢复 0.9.165：6/6 窗口 tick 与 paint 逐位一致 **0.000 px** | `FirstPaintReplay` + 0.9.165（`4165088` 源码副本）独立重放；范围注意：2 个 arrow 窗口 `jumpTick=null`，点击无录制窗口（由 E-4/E-6 覆盖） | **`逐位重放`** |
| Enter/Backspace 不退化：8/8 窗口与 0.9.166（`git archive 5e6bd2e`）逐位一致 **0.000 px** | 同一驱动、独立快照重放 | **`逐位重放`** |
| 每角最大单步：100ms 角 123.5→28.5 px、72ms 角 160.9→39.3 px、20ms 角 293.5→136.3 px | 相邻 tick 四角欧氏距离（`per-corner-steps.mjs`） | **`理想化重放`** |
| N1 额外延迟 10.6–56.5 ms（100 ms 动画约 110–156 ms 墙钟） | 完整录制 `detail-ticks` 的丢弃时间之和；未建模 R2 暂停 | **`推断`** |
| 最终门禁：`V-PROBES RESULT: ALL PASS`；`VDragScope` 64/64、`VDocCheck` 4/4、`VNominalStep` 21/21、`VFirstFrameClock` 45/45、`VPaintedTelemetry` 25/25、`VSleep`/`VSleep2` 绿；`VRegr2` 13/2 informational；D0=0 | `gate-run7`（最终代码） | **`门禁`** |
| 0.9.167 已装：jar 361,251 B；jar 内 `<version>0.9.167</version>`、since 242 / until 261.*；SHA256 `347FD726…BF35B`；个人配置 10/10 还原、丢弃 0、结构指纹 29 | `install.ps1 -NoStart` + 独立读 jar 内 `META-INF/plugin.xml` | **`实机直接`** |
| 拖选绘制面积 p99 7,623→57,236、max 2.08M→5.29M（0.9.166 期间） | 0.9.166 实机遥测；0.9.167 已按判据恢复 0.9.165 行为 | **`实机直接`** |
| 「有几率残影」 | 用户原话；机制解释见 §5 | **`实机直接`（现象）/ `推断`（机制）** |

---

## 3. 用户原话（逐字，不做改写）

- 0.9.166 实机验收：
  > 「wc方案成功了，但是鼠标脱选和预计一样拖拉绘制面积增大（这轮先不动）」
  > 「日志是enter back 这轮做好这个  拖选变差（面积增大不需要关系」
  > 「关心」
- 安装前确认（0.9.166）：「已保存，装吧」
- 阶段 D 裁决：
  > 「下一轮最省的办法是 PROMPT 阶段 D：把 N1/N2 收窄到「Enter/Backspace 引起的跨行跳变」，拖选回 0.9.165 逐位行为；要动 TrailClock 判据 + 补探针」
  > 「先写提示词，然后让新会话开工，提示词强制要求审查代理下轮审查范围是次工作树所有改动确保万无一失可以开6个代理不准子代理继续开」
- 安装前确认（0.9.167）：「已保存，装吧」
- 0.9.167 实机反馈：
  > 「还是有几率残影」

---

## 4. 原 PROMPT 阶段 A–D 对账

原 PROMPT：`docs/sessions/2026-11-21-nominal-step/PROMPT.md`（与 `frame-telemetry-c1` 里那份 SHA256 相同）。

| 编号 | 条目 | 状态 | 证据 / 说明 |
|---|---|---|---|
| A-1 | 改 `TrailClock` 实现 N1/N2 | ✅ | `5e6bd2e`；`VNominalStep` 21/21 |
| A-2 | 新探针 `VNominalStep` + 变异 | ✅ | 21 条；M1–M9；后续阶段 D 又补 M7–M16 相关记录 |
| A-3 | 既有断言契约变更 + 理由 | ✅ | `VFirstFrameClock` M7 金表、`AC-7e`/`AC-7e2`；旧序列保留在 git 历史 |
| A-4 | 离线记录（7 次 Enter/Backspace 最大单步、结束时刻、拖选 M3、outview 挂尾） | **部分** | 最大单步、M3、outview 挂尾、N1 额外延迟都有；**「动画结束时刻」未测**（重放窗口不足 100 ms，`end_ms` 全部 `>window`），用「丢弃时间算术」替代并标 `推断` |
| B-5 | 全量门禁 | ✅ | 最终 `gate-run7`：ALL PASS |
| B-6 | D0 | ✅ | `D0_EXIT=0` |
| B-7 | 0.9.166 DryRun | ✅ | 备份 10 字段、丢弃 0、结构指纹 29 |
| B-8 | 0.9.166 真装 + jar 核验 | ✅ | 2026-11-21 12:35 安装；jar 内 0.9.166 |
| C-9 | 用户实机（Enter×4 + Backspace×3；拖选） | ✅（Enter）/ 已知拖选变差 | 0.9.166 实机 11 次跨行 0.203→0.293；用户「wc方案成功了」；拖选面积增大按用户裁决不动 |
| C-10 | 拖选变差 → 进入阶段 D | ✅ | 阶段 D PROMPT `960140b` |
| D-11 | N1/N2 收窄到 Enter/Backspace | ✅ | `be7a3cc`；判据 = 文档行数变化（可测事实，无时间阈值） |
| D-12 | 补探针 + 门禁 + 0.9.167 安装；用户只测拖选 + Enter/Backspace 各一组 | **部分** | 探针/门禁/安装/逐位重放全部完成；**用户只给了「还是有几率残影」**，没有按「两组各约 15 秒」逐字闭环。这是**验收记录的缺口，不是 AC 的失败**：Enter 成功在 0.9.166 已拿到，0.9.167 的拖选逐位一致由离线重放 6/6 证明 |

**未闭环两项**：
1. **A-4 动画结束时刻**：需要更长的重放窗口（`endTick` 后延）；本轮用丢弃时间算术替代，标 `推断`。
2. **D-12 用户两组逐字闭环**：当前只有「还是有几率残影」；没有单独复述 Enter/Backspace 与拖选两组的手感。若用户愿意补一句「Enter 仍好 / 拖选已回 0.9.165」，这一项即可闭合。

> **残影不是未完成的 AC。** 原 PROMPT §3 已明写：「不能：消除卡顿本身（EDT 被占，屏幕本来就冻着）」；「代价：跨行动画整体推后『被丢弃的时间』，拖尾在卡顿后会比文字慢一点。这是定义性质。」

---

## 5. 「有几率残影」：机制与下一步取证

### 5.1 机制（不是「等 dt 空闲才画」）

- **N1 实际做的是**：每个 tick 物理最多推进一个标称帧，超出部分丢弃、不记账；`clockNanos` 照常对齐到当前 tick（`TrailClock.java:170-176`、`:132`）。
- **paint 也不等空闲**：paint 时按 `paintDelta = min(paintStart−clock, capDt)` 外推（`TrailClock.java:193-202`），由 Swing 的 paint 时机驱动（`CaretTrailPanel.java:707,714`）。
- **两种做法的观感差别**：「等 dt 到账」＝卡顿期间不动、恢复时一步跳完（正是改造前的跳变）；N1＝卡顿后每拍一小步、连续走很多拍，**动画整体被拉长**。
- **滞后** = 动画期间被丢弃的时间之和：7 次 Enter/Backspace 为 **10.6–56.5 ms**（`推断`）；100 ms 动画变成约 110–156 ms 墙钟。滞后期间屏幕上是真实的、仍在收拢的拖尾，不是死像素 —— 但它比文字慢，看起来就像残影/挂尾。只有卡顿超过标称帧才丢时间，卡顿大小随机 → 「有几率」。

### 5.2 EDT 卡顿期间屏幕是什么

- 没有 tick、也没有新的 repaint 请求时，屏幕保留上一次画出的像素。
- 若 IDE 自己重绘覆盖层，panel 仍用「上一次 tick 的 quads + `paintDelta`（≤ 一个标称帧）」重画，拿不到墙钟真实位置；R2 暂停期间 `paintDelta=0`（`TrailClock.java:194-196`）。
- 裁剪区不完整时 R4 画「上一次完整几何」（`SpringTrail.java:399-407`）——这是定格/残影的来源之一。

### 5.3 偶发来源（按可能性排序）

1. **N1 的定义代价**（只有卡顿才丢时间，滞后 10–56 ms）——最可能。
2. **R4 fallback-old**：局部 repaint 的 clip 不覆盖候选包围盒，画上一次完整几何 1–2 帧（`CaretTrailPanel.java:717-719`；`SpringTrail.java:399-407`）。
3. **R2 兜底**：50 ms 无完整 paint，兜底 tick 用 `providedDt`（最多 33 ms）一步推进（`TrailClock.java:161-167`），像「突然一大步」。
4. **判据假阴性**：同一 tick 净行数不变（Enter+Backspace 连打）→ 按 0.9.165（`TrailClock.java:240-242`）；recheck 继承只认「视觉位置/戳未变」的纠正帧（`:303-321`；`CaretAnimator.java:2873-2881`），纠正帧里位置变了就不继承 → Enter 动画被腰斩。
5. **快速路径吞判据**：`docLineGate.observe` 在快速路径 early-return 之后（`CaretAnimator.java:2345-2354` vs `:2365-2385`），快速路径帧不读行数，继承链可能断一帧（触发条件窄）。
6. **假阳性**：隐藏编辑器切回时文档戳变化、或拖选本身改行数，下一次跨行跳变被启用 N1/N2（`CaretAnimator.java:2365-2367`）。
7. **`alwaysHighFps=false`**：cap = 1/targetFps 低于实际调度 ≥8 ms，持续慢（上一轮 H-1；`CaretAnimator.java:3371` 传 nominal）。用户默认开常驻刷新，低。
8. **落定阈值**：`DampedSpring.advance` 在 `|position|<0.001px` 时归零（`DampedSpring.java:153`），不会留 1 px 级残影，基本可排除。

### 5.4 下一步（只给方向，不改阶段 D 判据）

先取证：用 `detail-painted` 的 `geometry_source` 统计 Enter 后 150 ms 内 **fallback-old / extrapolated / tick** 的占比（字段在 `CaretTrailPanel.java:698-724` 记录）。

- **fallback-old 占多数** → 下一轮最值得改「R4 期间的重绘覆盖」：时钟活动时把重绘区扩到候选 ∪ 旧几何，或局部画新几何后补一次旧区域 repaint，减少定格帧。
- **extrapolated 占多数** → 那就是 N1 的丢弃时间，屏幕上是真实拖尾；唯一杠杆是缩短 Enter 动画的可见尾巴（单独调 `animationLength` / 可见衰减），不是改判据。
- **无论哪条，都不要改阶段 D 判据**；先取证再改。

---

## 6. 未验证 / 遗留

1. **A-4 动画结束时刻**：重放窗口不足 100 ms；需 `endTick` 后延的离线重放。`未验证`。
2. **D-12 用户两组逐字闭环**：目前只有「还是有几率残影」；缺 Enter/Backspace 与拖选两组各自的手感复述。
3. **`alwaysHighFps=false` 的慢放（H-1）**：上一轮用户裁决「优化路径、不在范围」，本轮未改。`未验证`（该配置）。
4. **`VSleep` / `VSleep2`**：环境敏感失败，最终 run7 为绿，但历史上随负载波动；机制未查明（既有）。
5. **recheck 快速路径 / 布局晚 >1 tick**：已写进阶段 D REPORT §8.1；`未验证`（窄边界）。
6. **`docs/INDEX.md` 未登记** `2026-11-21-nominal-step` / `2026-11-21-drag-scope` 两个会话目录：INDEX 不在本轮允许改文件清单内，交给决策会话补一行。
7. **`docs/ARCHITECTURE.md` 行号漂移**：既有问题，本轮新增代码只会让偏差更大。
8. **离线工具 README**：`tools/cross-shape-diff` 的重放/变异脚本用法未更新（既有）。
9. **`.scratch/`**（重放素材、变异日志、结果 CSV）未跟踪；是否入库由决策会话/用户定。
10. **点击路径**：无录制窗口，由 `VDragScope` 的 E-4/E-6（跨视觉行、文档未改）覆盖，不是实机重放。
11. **2 个方向键窗口**录制里 `jumpTick=null`（全程无目标变化），只验证「无跳变路径」。

---

## 7. 交付状态（明确）

- **分支**：`fix/nominal-step`；**HEAD** `55d4bc8`；**未 push**（`fork/main...HEAD = 0/84`）；**未合并 main**。
- **提交链**：`5e6bd2e`（N1/N2 实现）→ `4acc331` / `5f9f747`（试装与实机验收记录）→ `960140b`（阶段 D PROMPT）→ `be7a3cc`（阶段 D 实现 + `VDragScope`）→ `7e74451`（阶段 D 报告）→ `d75e075`（安装命令/状态）→ `e813f13`（复审修复）→ `55d4bc8`（复审增量 + 安装记录）。
- **0.9.167 已安装**（2026-11-21 13:51，用户确认「已保存，装吧」），jar 内版本与兼容区间已独立核验；个人配置 10/10 还原。
- **本报告本身**：只写文档；**不改代码、不跑门禁、不再安装、不提交、不 push**。
- 下一轮建议顺序：① 先取证残影（§5.4）；② 补 INDEX 一行；③ 需要时再谈 H-1 与 `VSleep` 系。
