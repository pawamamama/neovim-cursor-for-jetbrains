# REPORT · 2026-11-09 · 收主干 + 「删除时拖尾跟不上」取证

> 执行会话产出。依据：`docs/sessions/2026-11-09-delete-lag/PROMPT.md`（下称 PROMPT）。
> 分支：`fix/delete-lag-diag`（D2a worktree）· 提交：`b1c4a40` / `1ff2007`
> 主仓库 `main`：`da00a3e`（0.9.149 + mask-analyzer）

---

## 1. 结论

| 项 | 结论 |
|---|---|
| **D1** | **达成**。`main` 从 `6a4fddc` **快进**到 `f7ef9bb`（0.9.149 分支，`0 0`，无真实 merge），再 cherry-pick `da00a3e`（mask-analyzer）。 |
| **D2a** | **证据已产出**，落在 PROMPT §6.4 判定表**第 1 行**：`vp` 和 `px` 在按键后**第 1 帧就都变了**。 |
| **工作假设** | **被推翻**。没有观察到「平台连续 2 帧以上返回旧像素」；`recheckNextFrame` 不是本场景的触发路径（日志里这些帧 `recheck=0`）。 |
| **额外发现** | `alwaysHighFps=false` 时，空闲档是 `delayMs=120`（≈8fps），按键唤醒到 8ms；按键间隔超过约 100ms 时会在两档之间来回切，期间拖尾冻结。**本轮按 §3 不改调度，仅记录。** |

**第二次取证（0.9.151-dlag2，`[dlag]` 自带时间戳）复现同一结论**：147 个目标更新帧全部当帧生效；同窗口 43.9% 的墙钟时间停在 ≥80ms 的空洞里（§4.6）。

**没有替用户判定「修好了 / 没修好」。** 观感验收由用户完成。

---

## 2. 根因（只写证据指向，不写修法）

证据指向两件事，按 PROMPT 要求都不在本轮动手：

1. **目标更新链路没有延迟**：10 次连续删除（20:31:25.585–26.236，JVM 日志时钟）中，每次 `stamp` 变化的**同一个 `[dlag]` 帧**就给出了新的 `px` 与 `dest`，`fast=0`、`recheck=0`。按 §6.4，这排除了「平台旧像素」和「我们的换算链」。
2. **两种可能的「跟不上」来源，需要下一轮分别取证**：
   - `TrailCorner.jump` 的时长分配（§6.4 第 1 行给的下一轮方向）；
   - `alwaysHighFps=false` 下的自适应档：空闲 `delayMs=120`（实测 `rawDt≈119–126ms`），编辑后唤醒到 8ms，但约 60 帧后又回落到 120ms。按键间隔 >100ms 时，拖尾在空洞里冻结。

> **未证实**：哪一个是用户感知的主因。本轮没有做修复，也没有做对照实验。

---

## 3. 改动清单

| 文件 | 改了什么 | 验证 |
|---|---|---|
| `ui/CursorDiag.java` | 新增 `deleteLagFast` / `deleteLagSlow`，门控在 `diagLogging`；只写独立诊断文件；行格式 `[dlag] <traceStamp> f=… stamp=… vp=… px=… fast=… recheck=… dest=…` | `VDeleteLag` DL-1~DL-4 |
| `ui/CaretAnimator.java` | 新增 `dlagFrame`（每 tick 递增）；文档戳提前到快速路径判据前读一次；快速路径顶层、逐光标快速/慢路径各输出一行 | 同上；既有探针全绿 |
| `tools/settings-probe/VDeleteLag.java` | **新增探针**：DL-1 关闭零输出 / DL-2 快速路径 `fast=1` / DL-3 快速路径零昂贵调用 / DL-4 戳变化后下一帧 `recheck=1` | 5/5 + 两组变异 |
| `tools/settings-probe/build-v-probes.ps1` | 注册 `VDeleteLag` | 门禁运行 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 探针数 122→123、文件 137→138、注册 121→122，注明「契约变更非缺陷」 | `VDocCheck` D-2 |
| `docs/sessions/2026-11-09-delete-lag/REPORT.md` | 本文件 | — |

**未改**：`core/NeovideConfig.java`（D0 零 diff）、`core/DampedSpring.java`、`core/TrailCorner.java`、`ui/RenderScheduler.java`、`settings/` 全部、`NeovideCursorConfigurable.java`、任何既有探针断言。

---

## 4. 证据

### 4.1 D1：main 收主干

```bash
$ git rev-list --left-right --count main...claude/a-like-fixed-dt-170591   # 合并前
0  15
$ git checkout main && git merge --ff-only claude/a-like-fixed-dt-170591
Fast-forward
$ git cherry-pick a1630a5
[main da00a3e] tools: 增加视频掩膜分析器 mask-analyzer
$ git rev-list --left-right --count main...claude/a-like-fixed-dt-170591
0  0
$ git log main --oneline -- tools/mask-analyzer
da00a3e tools: 增加视频掩膜分析器 mask-analyzer
```

- 无真实 merge 提交（P19 未触发）。
- 文档提交 `c888cba` **未并入 main**，原因见 §6.4。

### 4.2 D1：worktree 清单（只列不删，12 项 = main + 11）

> 计数口径：`git rev-list --left-right --count main...<HEAD>`；计算时 main = `da00a3e`。
> 左 = main 独有，右 = 该 worktree 独有。

| 路径 | 分支 / HEAD | main↔wt | 独有提交 | 建议 |
|---|---|---|---|---|
| `D:/deepseekwork/neovim-cursor-pr` | main @da00a3e | 0 / 0 | 无 | 当前主工作区 |
| `D:/deepseekwork/_wt_base` | detached e3f61e6 | 296 / 0 | 无 | 可删（无独有提交） |
| `D:/deepseekwork/nc-upstream-pr` | fix/wakeup-reset-lastnanos @b92d6e7 | 359 / 2 | `b92d6e7` reset lastNanos、`6bed09d` 对齐 VS Code v0.5.0 | **保留**（有未并回独有提交） |
| `.claude/worktrees/a-like-cadence-fix-af9fc5` | detached 817f73c | 8 / 0 | 无 | 可删 |
| `.claude/worktrees/a-like-diagnosis-150532` | detached ec83390 | 15 / 0 | 无 | 可删 |
| `.claude/worktrees/a-like-fixed-dt-170591` | detached f7ef9bb | 1 / 0 | 无 | 可删（已并回 main） |
| `.claude/worktrees/a-like-parity-1eb6f8` | detached ec83390 | 15 / 0 | 无 | 可删 |
| `.claude/worktrees/a-like-visible-7dae07` | detached ec83390 | 15 / 0 | 无 | 可删 |
| `.claude/worktrees/d0-gate-probe-count-996441` | detached fe1a4fa | 18 / 0 | 无 | 可删 |
| `.claude/worktrees/framepace-p0p1-e83172` | detached 3ea2e90 | 1 / 1 | `3ea2e90` targetFps 120 档 | **保留**（P15 暂挂） |
| `.claude/worktrees/release-0-9-138-ad1ad7` | detached 56d39a5 | 16 / 2 | `56d39a5` / `84dffaf` README 上游关系 | **保留**（文档未并回） |
| `.claude/worktrees/sleepy-swanson-ffc2cf` | detached 46d8502 | 22 / 0 | 无 | 可删 |
| `.claude/worktrees/delete-lag-diag`（本轮新建） | fix/delete-lag-diag @1ff2007 | 1 / 2 | `b1c4a40` / `1ff2007` | **保留**（本 REPORT） |

> PROMPT 写「全部 11 项」；实测 D2a 开工前是 **12 项**（含 main），本轮新增 1 个 → 13 项。差异记录，未删除任何 worktree。

### 4.3 门禁、D0、变异测试

```text
$ pwsh … build-v-probes.ps1 -Repo <D2a worktree>
V-PROBES RESULT: ALL PASS
GATE_EXIT=0
D0_EXIT=0
VDeleteLag  exit=0  PASS=5  FAIL=0
VDocCheck   exit=0  PASS=4  FAIL=0
```

探针规模（D2a 分支实测）：**123 个 `V*.java` / 138 个 `*.java` / 38 个源码 / 122 个注册探针**。
（main 集合合并前为 122 / 137 / 37 / 121；并入后必须重量，见 §5。）

**变异 1：删掉 `recheckNextFrame.add(trail);`**

```text
FAIL  DL-4b 下一帧 recheck=1 … [输出=[dlag] f=6 stamp=2000 vp=10:2 px=200,310 fast=0 recheck=0 …]
FAIL  S6-1 文档戳变化的帧必须登记「下一帧复查」 [recheckNext=0]
V-PROBES RESULT: FAILED（2 个探针未通过）
```

**变异 2：快速路径帧多调一次 `visualPositionToXY`**

```text
FAIL  DL-3 快速路径帧不新增昂贵调用（计数为 0）
      [visualPositionToXY=1 offsetToXY=0 Caret.getOffset=0 CaretModel.getOffset=0]
V-PROBES RESULT: FAILED（1 个探针未通过）
```

恢复后均回到 `ALL PASS`（`build/delete-lag-gate-final.log`）。

### 4.4 实机取证

- 日志：`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-23352.log`
  （1,319,973 B / 10,742 行 / 6,483 条 `[dlag]`；JVM 日志时钟 20:26–20:33）
- 已装：**0.9.151-dlag**，260,553 B，SHA256 `ff2b195d…d1094fe8`
- 配置：`[config] alwaysHighFps: true → false`（启动第一行）。**整轮都是关闭状态**，符合用户口径。
- 匹配到的删除动作：`id=1496143267`，`vp=10:*`。

**20:31:25.585–26.236 的 10 次连续删除（用户明确感知延迟的那段）**

| 按键事件（精确时间） | stamp | 同一帧 `[dlag]` | px | fast | recheck |
|---|---|---|---|---|---|
| 25.585 | 739 | f=4602 @25.591 | 709,500 | 0 | 0 |
| 25.988 | 744 | f=4615 @25.993 | 728,500 | 0 | 0 |
| 26.018 | 749 | f=4619 @26.022 | 746,500 | 0 | 0 |
| 26.053 | 754 | f=4623 @26.056 | 765,500 | 0 | 0 |
| 26.081 | 759 | f=4627 @26.085 | 784,500 | 0 | 0 |
| 26.112 | 764 | f=4631 @26.116 | 802,500 | 0 | 0 |
| 26.143 | 769 | f=4635 @26.147 | 821,500 | 0 | 0 |
| 26.174 | 774 | f=4639 @26.178 | 840,500 | 0 | 0 |
| 26.205 | 779 | f=4643 @26.210 | 858,500 | 0 | 0 |
| 26.236 | 784 | f=4647 @26.240 | 877,500 | 0 | 0 |

每个事件后取连续 6 帧，形态一致：**第 1 帧慢路径（新 px/dest），第 2–6 帧快速路径（`px=-,-`）**。
实际到下一次按键前还会有更多快速帧（例如 25.591→25.988 之间共 12 个快速帧）。
→ **判定表第 1 行：目标链路没问题。**

**20:30:26 附近的编辑（你说的 30–31 窗口）**：`stamp=677` 的 `[dlag]` 在 f=3763 给出 `px=877,500`，f=3764 出现 `recheck=1` —— 现有「补一帧」机制确实在跑，但像素本来就已经是对的。

**同段调度节奏（额外证据）**：

```text
20:30:25.115 rawDt=119.269 delayMs=120
20:30:25.235 rawDt=120.251 delayMs=120
…
20:30:26.557 rawDt=121.411 delayMs=120
20:30:26.676 rawDt=7.158   delayMs=8     ← 按键唤醒
20:30:27.053 rawDt=120.236 delayMs=120   ← 约 0.38s 后回落到空闲档
```

即 `alwaysHighFps=false` 下空闲是 ≈120ms/帧（≈8fps），编辑后唤醒到 8ms；按键间隔 >100ms 时会在两档之间切换。

### 4.5 备份与产物

| 项 | 路径 / 值 |
|---|---|
| 备份目录 | `D:\deepseekwork\_config-backup\dlag-20261109-122037\` |
| 原 0.9.149 jar | 260,065 B，SHA256 `924f023da37ced73e7cd2597894a31098af9417cc89dc8de9836ff050015ad56` |
| 原 `NeovideCursorSettings.xml` | 3,334 B，SHA256 `091f66c156199dc13cc1277269a507fcc40605d67f4fd306ab07cd57cfba67cc` |
| 已装 0.9.151-dlag | 260,553 B，SHA256 `ff2b195dded2b616627bca5a0e91175148ca59809852ec28e9b1cac7d1094fe8` |
| 带时间戳的新包（**已安装**，见 §4.6） | `dist/neovide-cursor-0.9.151-dlag2.jar`，260,563 B，SHA256 `e8833f5019eed3944d267d0682b6353cfeaad025e3fabd81707c07499541f8ac` |

### 4.6 第二次取证：0.9.151-dlag2（`[dlag]` 自带时间戳，用户要求）

- 日志：`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-6788.log`
  （750,185 B / 4,929 行 / 2,343 条 `[dlag]` / 147 条 `fast=0`；20:48:17–20:49:02）
- 已装：**0.9.151-dlag2**，260,563 B，SHA256 `e8833f50…41f8ac`
- 配置：`[config] alwaysHighFps: true → false`，与本轮口径一致。
- 删除窗口：**20:48:33–20:48:46**，`vp=8:36 → 8:0`，合并到 `7:47`，`7:47 → 7:0`，再合并到 `6:47`。

**同一帧更新（抽 4 个代表点，全部 147 个 `fast=0` 帧均如此）**

| 时间 | stamp | vp | px | dest | fast | recheck |
|---|---|---|---|---|---|---|
| 20:48:33.672 | 294 | 8:36 | 744,440 | 745.0,467.5 | 0 | 0 |
| 20:48:34.072 | 304 | 8:34 | 702,440 | 703.0,467.5 | 0 | 0 |
| 20:48:40.248 | 479 | 7:47（换行合并） | 971,385 | 972.0,412.5 | 0 | 0 |
| 20:48:46.667 | 719 | 6:47（换行合并） | 971,330 | 972.0,357.5 | 0 | 0 |

- 每次 `stamp` 前进 5，`px` 与 `dest` 在**同一帧**给出新值；换行合并时 `y` 从 440→385→330，同样是当帧更新。
- 少数帧 `recheck=1`（如 20:48:36.885 / 40.263 / 42.024 / 46.575 / 46.689），它们出现在戳变化后的**下一帧**，且 `px` 本来就已经正确 —— 与 DL-4 的既有行为一致，证明本轮没有改判据。

**同窗口渲染节奏（核心额外证据）**

```text
tick 总数（20:48:33–47）= 1076
rawDt >= 80ms 的空洞    = 54 次
空洞总时长              = 6502.7ms
窗口总时长              = 14823.8ms
空洞占比                = 43.9%
```

即约 **43.9% 的墙钟时间停在 ≥80ms 的空洞里**（典型 119–133ms），其余帧是 8–16ms。
拖尾在空洞期间不重绘，按下一次删除后才跳过去 —— 这与「删除时动画跟不上」的观感更吻合，但**因果关系仍未证实**（没有与用户逐次感知对齐）。

---

## 5. 未验证 / 遗留

1. **`leadingSnap` 文档漂移（仅记录，未处理）**：`CLAUDE.md` §7.1 写「已回退，只留控件」；但 `d94fd4d` 在 0.9.149 分支上重新接了线，用户配置里 `leadingSnap` 也不在 XML 中（走默认）。本轮未改代码、未改文档。
2. **文档提交 `c888cba` 不在 main**：它包含 §九/§十决策与本 PROMPT；基于旧分支 `CLAUDE.md`，cherry-pick 会与 main 的 0.9.138/A1 版 §二 冲突，并往 main 写下「代码不在 main 上」这句已不成立的话。需要用户决定如何收编（见 §6.4）。
3. **探针数合并后要重量**：D2a 分支是 123/138/122；main 合并前是 122/137/121。合并 D2a 后必须按 CLAUDE.md §二 的要求重写该行。
4. **`0.9.151-dlag2`（带时间戳）已安装并完成第二次取证**（§4.6）。原 0.9.149 与配置备份仍在 `_config-backup\dlag-20261109-122037`。
5. **没有做对照实验**：本轮只有 `alwaysHighFps=false` 的数据。开启档下的删除滞后未取证（PROMPT 原本要求全部在开启档做，已被用户更正）。
6. **未证明「120ms 空洞」与用户感知的因果关系**：日志只证明节奏存在，没有与用户逐次按键的感知对齐。
7. **20:31:22 的级联没有任何 `[evt]` 行**（仅 `[dlag]` 显示 stamp 682→734 连续变化）。原因未查明：可能是事件合并/时序，也可能是另一个共享同一文档的编辑器。未作为主证据使用。

---

## 6. 阻塞与偏离

1. **取证档位与 PROMPT 相反（用户现场裁决）**：PROMPT §1.1 第 3 条 / P14 要求「取证都在 `alwaysHighFps=true` 下做」。用户明确更正：「bug 是在常驻刷新关闭情况下有的」。本轮改为 `alwaysHighFps=false`。这是**用户裁决优先**，不是执行会话自行改判。
2. **`[dlag]` 只写独立诊断文件、不刷 `idea.log`**：PROMPT §6.3 第 6 步写「导出 idea.log」。按项目纪律 U-L-8（125fps 逐帧行会淹没主日志），改为读 `neovide-cursor-diag-<pid>.log`。
3. **新增探针触发 `VDocCheck` 契约变更**：D-2 要求文档声明的 `V*.java` 数等于磁盘实测。新增 `VDeleteLag` 后 122→123，按 CLAUDE.md §7.0-B 同步三份文档并注明「契约变更非缺陷」；未改任何既有断言方向。
4. **`c888cba` 未并入 main**：见 §5.2。PROMPT §5.1 的目标状态只列了 0.9.149 + mask-analyzer，文档提交不在其中。
5. **`[dlag]` 行加了时间戳**：用户要求「希望日志有时间」。PROMPT §6.1 给出的格式没有时间戳；本轮在 `[dlag]` 后追加 `traceStamp()`，字段顺序与含义不变（提交 `1ff2007`）。
6. **worktree 数量与 PROMPT 不一致**：PROMPT 说 11 项，实测 12 项（含 main），新增 D2a 后 13 项。只列未删。

---

## 7. 验收记录（留空给用户）

| AC | 结果 | 备注 |
|---|---|---|
| AC-1 main 包含 0.9.149 全部 15 提交 | 待验 | `git rev-list --left-right --count main...claude/a-like-fixed-dt-170591` → `0 0` |
| AC-2 main 包含 mask-analyzer | 待验 | `da00a3e` |
| AC-3 非真实 merge | 待验 | 无 merge 提交 |
| AC-4 worktree 清单 | 待验 | §4.2，12 项 |
| AC-5 门禁 ALL PASS | 待验 | §4.3 |
| AC-6 D0_EXIT=0 | 待验 | §4.3 |
| AC-7 VDeleteLag 四条全绿 | 待验 | 5/5 |
| AC-8 两组变异测试 | 待验 | §4.3 |
| AC-9 关闭零输出 / 快速路径零昂贵调用 | 待验 | DL-1 / DL-3 |
| AC-10 每个删除动作 6 帧证据表 | 待验 | §4.4（实际动作为用户真实级联，非脚本文案） |
| AC-11 结论落在判定表某行、未替用户判定 | 待验 | 第 1 行 |
| AC-12 未改 §3 禁止项 | 待验 | 见 §3 末行 |
