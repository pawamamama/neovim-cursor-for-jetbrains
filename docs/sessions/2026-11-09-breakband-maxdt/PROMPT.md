# PROMPT · 2026-11-09 · D2b：空洞取证为主 + `MAX_DT` 恢复（用户已授权）

> 状态：已作废 —— 测试设计有误（两字符 Enter 位移太小），见 2026-11-09-cross-shape-arch §0
> 角色：执行会话。
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 自包含：本文件就是全部依据，不需要回翻对话。引用的报告都给了路径与小节号。

---

## 0. 这一轮的目标换了，先读这一节

### 0.1 上一轮目标定错了

D2a 的目标是「删除时拖尾跟不上」。**那是决策会话定错的** ——
用户原话里自己说那个 bug「因为收益不大」，却被升成唯一目标。用户当场纠正：

> 「不是解决我的痛点吗（断带不流畅）？怎么修复一个我不关心的了」

**本轮目标回到断带 / 不流畅。**「删除跟不上」降级为次要项，本轮不修
（D2a 已证明它不在目标更新链路上，见 §1.2）。

### 0.2 一条二手引用被用户当场推翻（**决定了本轮的预期**）

决策会话起初的方案是「恢复 `MAX_DT = 1/60`，因为 0.9.140 用户验收过『卡那一下没了』」。
那句「卡那一下没了」是从 `docs/sessions/2026-11-08-framepace-p0p1/REPORT.md` §2.2
转引的**二手说法**。用户 2026-11-09 亲口否认：

> 「40也没改善啊但是我同意改回去」

**后果，必须贯彻到本轮每一步**：

1. `MAX_DT` 照改（**用户明确授权**「我同意改回去」），但**不得预期它能解决断带**。
   0.9.140 已经跑过 16.67ms，用户说没改善 → **「单帧塌缩」不是断带的主因。**
2. 所以本轮的**重心是取证，不是这个改动**。若报告把 `MAX_DT` 写成「断带修复」，
   就是重复上一轮的错误。它只是「消除一个已被探针证明存在的塌缩源」。
3. 本轮必须同时把**另一个候选机制**测实（§4：空洞），否则改完没感觉又要再来一轮 ——
   这正是用户已经吃过多次的苦。

### 0.3 本轮最高优先级是一个零成本实验，排在所有代码改动之前

D2a §4.6 实测：`alwaysHighFps=false` 时，删除窗口里
**43.9% 的墙钟时间停在 ≥80ms 的空洞中**（54 次 / 14.8s，典型 119–133ms）。

而这个空洞**只在关闭常驻刷新时存在**：`CaretAnimator.computeNextDelayNs` 的第一分支
`if (config.alwaysHighFps) return activeDelayNsForTarget();` 恒给 8ms，
根本走不到 `IDLE_DELAY_MS = 120`。

**用户机器当前仍停在 `alwaysHighFps=false`**（D2a §4.4 启动行
`[config] alwaysHighFps: true → false`；用户口径是平时开着，关闭是上一轮实验留下的）。

→ **§3 的用户实验必须先做完、拿到答复，再动代码。**

---

## 1. 背景与证据（已核实，附出处）

### 1.1 断带的两个候选机制

| 机制 | 内容 | 证据强度 |
|---|---|---|
| **M1 单帧塌缩** | `DampedSpring.update` 的 `if (animationLength <= dt) { position = 0; }`（`core/DampedSpring.java:96`）。`MAX_DT = 50ms` 时，凡 `animationLength ≤ 50ms` 的角一帧归零，更长的角继续走 → 平行四边形被撕开 | 机制**已证实**（`docs/sessions/2026-11-07-cadence/REPORT.md` §118：变异把 `MAX_DT` 改回 `1/20` → `C-6a 前缘 remaining=0.000px`，报告原话「正是『断带』」）。但**与用户观感的因果未成立** —— 0.9.140 已经把它消掉，用户说没改善 |
| **M2 空洞 + 慢放** | `alwaysHighFps=false` 下空闲档 `IDLE_DELAY_MS = 120ms`（`CaretAnimator.java:152`），拖尾在空洞里**不重绘**；空洞结束后 `rawDt > RECOVERY_GAP_SECONDS = 0.1`（`:219`）触发 recovery，`dt` 被改成 `ACTIVE_DELAY_MS/1000 = 8ms`（`:1666` 附近）→ 停顿后动画被**从头慢放** | 节奏**已实测**（43.9% / ≥80ms，D2a §4.6）。因果未证实（没与用户逐次感知对齐）。**本轮主攻** |

还有一个结构性缺口，本轮只记录：

**M3 步长死区**。三个常量放一起看：

```
CaretAnimator.java:179   MAX_DT               = 1.0 / 20  = 50ms
CaretAnimator.java:219   RECOVERY_GAP_SECONDS = 0.1       = 100ms
CaretAnimator.java:152   IDLE_DELAY_MS        = 120ms
```

`rawDt ∈ (50, 100]` 时两头都不管：recovery 要 `> 100ms` 才触发，`dt` 被钉在 `MAX_DT`。
把 `MAX_DT` 降到 16.67ms 只是把死区变成 `(16.67, 100]` 且其中 `dt` 恒 16.67ms，
**不消除死区**。

### 1.2 D2a 已排除的方向（不要重做）

来源：`.claude/worktrees/delete-lag-diag/docs/sessions/2026-11-09-delete-lag/REPORT.md`

| 结论 | 证据 |
|---|---|
| 目标更新链路**没有延迟**；`recheckNextFrame` 不是触发路径 | §4.4 / §4.6：147 个 `fast=0` 帧**全部**在 `stamp` 变化的同一帧给出新 `px` / `dest`，`recheck=0` |
| 「平台连续 2 帧返回旧像素」假设**被推翻** | 落在判定表第 1 行 |
| D1 收主干**已达成** | §4.1：`main` 快进到 `f7ef9bb` + cherry-pick `da00a3e`，`0 0`，无真实 merge |

### 1.3 已被用户实测否决、不要再试的方向

| 方向 | 否决依据 |
|---|---|
| 改目标帧率（120 / 125 / 144）、降帧率 | 用户零代码实验：125fps 与 ≈64fps **观感无差异**（`docs/PROJECT-DECISIONS.md` §十 P12） |
| 固定物理步长 8.33ms | 0.9.147 实测无收益，已撤回（提交 `63cfc70` → `f7ef9bb`） |
| **`MAX_DT = 16.67ms` 作为断带解** | **用户 2026-11-09：「40也没改善啊」** |
| `timeBeginPeriod` / 忙等 / `parkNanos` | `docs/PERFORMANCE-FPS.md` 实测全部无收益或更差 |
| 降 `trailSize` 修形状 | 用户拍板禁止（`PROJECT-DECISIONS` §九） |
| 撤回 A1 精确等待 | 用户判定有用，保留（P13） |

### 1.4 基线（开工前必须逐条核实）

| 项 | 值 | 怎么核实 |
|---|---|---|
| `main` | 含 0.9.149 + mask-analyzer | `git rev-list --left-right --count main...claude/a-like-fixed-dt-170591` → `0 0` |
| **D2a 分支 `fix/delete-lag-diag` 未合并** | 含 `VDeleteLag` + `[dlag]` 诊断 | 处置见 §2.1 |
| **文档提交 `c888cba` 未并入 `main`** | 含 `PROJECT-DECISIONS` §九/§十 与 D2a 的 PROMPT | 处置见 §2.2 |
| 探针数（D2a 分支上） | **123 `V*.java` / 138 `*.java` / 122 注册 / 38 源码** | D2a REPORT §4.3 |
| 已装 | **0.9.151-dlag2**，260,563 B，SHA `e8833f50…41f8ac` | 读 jar 内 plugin.xml |
| 配置 | `alwaysHighFps=false`（**仍关闭**）、`crossShapeExperiment=true`、`diagLogging=true`、`shortAnimationLength=0.11`、`animationLength=0.1`、`slopeTicks=100`、`stretchRatioK=2.0` | 读 `%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml` |
| 备份 | `D:\deepseekwork\_config-backup\dlag-20261109-122037\` | D2a REPORT §4.5 |

---

## 2. 第一步：收尾 D2a 的两件遗留

### 2.1 合并 D2a 分支

把 `fix/delete-lag-diag`（`1ff2007`）并入 `main` —— 它带来 `VDeleteLag` 与
`[dlag]` 诊断，本轮取证要用。应为快进；若要求真实 merge → **停下报告**（P19）。

合并后**重量**探针数并更新 `CLAUDE.md` §二 那一行。

### 2.2 `c888cba`：放弃 cherry-pick，在 `main` 上重写

D2a REPORT §5.2 已核实：它基于旧分支的 `CLAUDE.md`，cherry-pick 会与 `main` 的
0.9.138/A1 版 §二 冲突，**而且会写下「代码不在 main 上」这句现在已不成立的话**。

**决策（照做，不要自行改判）**：

1. **不** cherry-pick `c888cba`。
2. 从 `git show c888cba:docs/PROJECT-DECISIONS.md` 取内容，手工重写 §九 / §十 到
   `main` 当前版本上。
3. 搬运 §十 时必须做**四处订正**，不得原样照抄：
   - **P12** 补注：禁止范围仅限「拿帧率 / 节奏参数试错」；本轮按 §5 恢复 `MAX_DT` 是
     用户 2026-11-09 明确授权（「我同意改回去」），不属 P12 禁区；
   - **P12 同时补一条实测**：用户 2026-11-09 口径「0.9.140（`MAX_DT=16.67ms`）也没改善」
     → **M1 单帧塌缩不是断带主因**，这条要写进 §1.3 那张否决表；
   - **P16**（「删除跟不上」为唯一目标）改为：已被用户否决，降级为次要项；
     唯一目标是断带 / 不流畅；
   - 删掉「代码不在 main 上」相关表述（D1 已完成）。
4. `CLAUDE.md` §二 版本块重写，不要照搬 `c888cba` 的版本。
5. `docs/sessions/2026-11-09-delete-lag/PROMPT.md` 与本文件一并提交进 `main`。

---

## 3. 第二步（**在任何代码改动之前**）：零成本两档对照，由用户执行

**不要为这一步打 jar、不要改代码。** 当前已装的 `0.9.151-dlag2` 就够，它带 `[dlag]` 诊断。

### 3.1 给用户的操作清单

1. 保持当前 `0.9.151-dlag2`、保持 `diagLogging=true`。
2. **A 档（关闭，当前状态）**：确认设置页「总开关」里「常驻刷新」为**关**。
   依次做：连续删除 10 次、Enter 换行 5 次、↓ 连按 10 次、鼠标拖选跨 5 行。
   每个动作之间停 2 秒。记下**这一档断带的主观强度（0–5）**。
3. **B 档（开启）**：把「常驻刷新」**勾上**，Apply。**不改其他任何设置。**
   做完全同一组四个动作，同样记主观强度（0–5）。
4. 把两档的 `neovide-cursor-diag-<pid>.log` 都保留下来。

### 3.2 执行会话要算的数（两档各算一遍）

| 编号 | 数字 | 怎么算 |
|---|---|---|
| G-1 | `rawDt` 分桶计数：`≤16.67` / `(16.67, 50]` / `(50, 100]` / `(100, 500]` / `>500` ms | 过滤 `[tick]` 行的 `rawDt` |
| G-2 | `≥80ms` 空洞的次数、总时长、占窗口墙钟的百分比 | 与 D2a §4.6 同口径，便于直接对比 |
| G-3 | `recovery` 触发次数；每次触发后连续多少帧 `dt=8ms` | `[tick]` 行 |
| G-4 | 四角实际 `animationLength`，以及每个 `rawDt` 桶里**有几个角满足 `animationLength ≤ dt`** | 由 `shortAnimationLength=0.11` × 实测 `trailFactors` 算。`trailFactors` 必须**实测**（调 `NeovideCursorSettings.deriveTrailFactors(2.0, smooth, 100)` 或从日志读），**不许猜** |

### 3.3 判定表（REPORT 必须说明落在哪一行）

| 观察 | 结论 | 下一轮方向 |
|---|---|---|
| B 档（开启）空洞占比大幅下降，**且用户主观断带明显减轻** | **M2 成立，空洞是主因** | 修「动画结束后不要立刻掉到 120ms 空闲档」（延迟掉档 / 中间档），而不是动 `MAX_DT` |
| B 档空洞下降，**但用户主观断带不变** | 空洞被排除 | 转向形状 / 物理：四角时长分配、`trailFactors`、A-like 判据 |
| 两档空洞占比都高 | 空洞另有来源（不是 idle 档） | 查 EDT 占用 / `dispatchDue` 退避 / `invokeLater` 排队 |
| G-4 显示多数帧有 ≥1 个角塌缩 | M1 仍在起作用 | §5 的 `MAX_DT` 恢复可能有部分收益，但按 §0.2 不得预期它是解 |

**不要替用户判定主观强度。** 0–5 的分值只能由用户给。

---

## 4. 第三步：`MAX_DT` 恢复（用户已授权，与 §3 的结论无关，照做）

### 4.1 改什么

| # | 文件 | 改动 |
|---|---|---|
| 1 | `ui/CaretAnimator.java` | `MAX_DT` 从 `1.0 / 20` 改回 **`1.0 / 60`**。javadoc 必须写明三件事：① 50ms 是 `f7ef9bb` 撤固定步长时的连带后果，不是独立决定；② **用户 2026-11-09 口径「40 也没改善」—— 本改动不是断带的解**；③ `(16.67, 100]` 死区仍存在（指向 M3） |
| 2 | `tools/settings-probe/VCadence.java` | 边界断言从 `1/8/30/50/50ms` 改回 **`1/8/30/200ms(+2s)`** 口径；**E-8 反向**：原断言「50ms 上限下 `dt≥20ms` 时前缘一帧归零」是期望行为，改为断言「`dt = 20ms` 时 A-like 20ms 前缘**不得**一帧归零」。旁边写清「契约变更，非缺陷：把断带登记成『已知取舍』是错的，用户 2026-11-09 授权改回」 |
| 3 | `tools/settings-probe/VCadence.java` | **E-16 保留不动**（禁止固定步长常量复活） |
| 4 | `ui/CaretAnimatorProbe.java` | `maxDtSeconds()` 转发如需同步，一并改 |

**绝对不许做的**：恢复 `PHYSICS_STEP_SECONDS` / 改 `RECOVERY_GAP_SECONDS` /
改 `IDLE_DELAY_MS` / 改 `ACTIVE_DELAY_MS` / 改自适应 clamp / 改 `targetFps` /
改 A1 精确等待 / 改 `trailSize` / 改任何预设或形状参数 / 替用户改 `alwaysHighFps`。

### 4.2 变异测试（必做，REPORT §4 要贴输出）

| 变异 | 期望 |
|---|---|
| `MAX_DT` 改回 `1.0 / 20` | **E-8 必须红**；恢复后全绿 |
| `physicsStepSeconds` 去掉 `Math.min`（直接 `return rawDtSeconds`） | `VCadence` 边界断言必须红；恢复后全绿 |

### 4.3 交付 jar

1. 打包 `0.9.152-maxdt`，产物 `neovide-cursor-0.9.152-maxdt.jar`。
2. 安装前备份当前 `0.9.151-dlag2` 的 jar 与配置 XML（备份目录与 D2a 同级，路径写进 REPORT）。
3. 安装（文件名必须是 `jetbrains-neovide-cursor-0.9.8.jar`），启动后读 jar 内
   `plugin.xml` 确认 `0.9.152-maxdt`。
4. 给用户的验收清单沿用 §3.1 的**两档 × 四动作**，外加一句提示：
   「上一版（`0.9.151-dlag2`）同样两档的主观分值记录在 REPORT §7，用来对比。」

**不要替用户判定「断带消失 / 没消失」。**

---

## 5. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | `fix/delete-lag-diag` 已并入 `main`，非真实 merge | `git rev-list --left-right --count main...fix/delete-lag-diag` → `0 0`；无新 merge 提交 |
| AC-2 | `c888cba` **未**被 cherry-pick；§九/§十 以重写方式进入 `main`，且做了 §2.2 第 3 条的**四处**订正 | `git log main --oneline` 不含 `c888cba`；读 `main` 的 `PROJECT-DECISIONS.md` |
| AC-3 | `CLAUDE.md` §二 的探针数与合并后实测一致 | 重量命令 + 文件内容 |
| AC-4 | §3 的两档数据 G-1~G-4 都给了，**且含用户给的 0–5 主观分值**；算不出的写「未验证」并说明缺什么 | REPORT §4 |
| AC-5 | REPORT 说明 §3.3 判定表落在哪一行 | REPORT §1 |
| AC-6 | `MAX_DT == 1.0 / 60`，`PHYSICS_STEP_SECONDS` 不存在 | `grep` + `javap` 确认常量是 `0.016666…` |
| AC-7 | `VCadence` E-8 已反向，旁边写了「契约变更，非缺陷」的理由 | 读探针源码 |
| AC-8 | 全量门禁 `ALL PASS`、`GATE_EXIT=0`、`D0_EXIT=0` | §6.1 输出 |
| AC-9 | 两组变异测试都做了，输出已贴 | REPORT §4 |
| AC-10 | `0.9.152-maxdt` 已打包、已备份、已安装，SHA 与路径写进 REPORT | REPORT §4 |
| AC-11 | REPORT **没有**把 `MAX_DT` 恢复写成「断带修复」，并引用了 §0.2 | REPORT §2 |
| AC-12 | 未改 §4.1「绝对不许做」清单里任何一项 | `git diff main` 逐文件核对 |

---

## 6. 必跑命令

### 6.1 门禁 + D0（**不许并发**）

```bash
R="D:/deepseekwork/neovim-cursor-pr"
git -C "$R" branch --show-current
git -C "$R" log -1 --oneline
pwsh -NoProfile -ExecutionPolicy Bypass -File "$R/tools/settings-probe/build-v-probes.ps1" -Repo "$R" > "$R/build/d2b-maxdt-gate.log" 2>&1
G=$?; grep -E 'V-PROBES RESULT|FAIL' "$R/build/d2b-maxdt-gate.log"; printf 'GATE_EXIT=%s\n' "$G"
git -C "$R" diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java; printf 'D0_EXIT=%s\n' "$?"
```

### 6.2 合并与基线核对

```bash
cd /d/deepseekwork/neovim-cursor-pr
git rev-list --left-right --count main...fix/delete-lag-diag
git log main --oneline -1
ls tools/settings-probe/V*.java | wc -l
ls tools/settings-probe/*.java | wc -l
find src/main/java -name '*.java' | wc -l
```

### 6.3 确认 `MAX_DT` 真的生效（不要只看源码）

```bash
cd /d/deepseekwork/neovim-cursor-pr
grep -n "MAX_DT\s*=" src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java
javap -p -c -classpath build/v2-probe/classes com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator | grep -A6 "physicsStepSeconds"
```

### 6.4 打包

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\offline-build.ps1 `
  -Version 0.9.152-maxdt `
  -OutName neovide-cursor-0.9.152-maxdt.jar `
  -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar
```

### 6.5 已装版本核对（装前 + 装后）

```bash
unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
```

---

## 7. 非目标

1. 不修「删除时跟不上」（用户已否决优先级）。
2. 不修 M2 空洞、不修 M3 死区 —— **本轮只出数据**。修法等 §3.3 判定。
3. 不恢复固定步长；不改 `RECOVERY_GAP_SECONDS` / `IDLE_DELAY_MS` / `ACTIVE_DELAY_MS` / 自适应 clamp。
4. 不改 A1 精确等待（P13）。
5. 不改 `targetFps` / 不接线 `fpsAlignedToRefresh`（P15 暂挂）。
6. 不改 `trailSize` / A-like / `crossShapeExperiment` / `leadingSnap` / 任何预设或颜色。
7. 不做「弹簧改成时间的纯函数」那个架构重构。
8. 不删任何 worktree（D2a 清单已出，删除要用户逐条确认）。
9. 不碰 `core/NeovideConfig.java`（D0）。

---

## 8. 禁止事项

1. 不改既有探针断言方向 —— **唯一例外是 `VCadence` E-8 与边界断言**（§4.1 已授权，必须写明理由）。
2. 不并发跑门禁。
3. 不吞退出码；不写未核实的数字；算不出就写「未验证」。
4. 不 push、不建 PR（本地提交可以）。
5. 装 jar 前必须备份 jar + 配置 XML，路径写进 REPORT。
6. 不 cherry-pick `c888cba`。
7. **不在 §3 的用户两档实验完成之前改任何代码** —— §2 的 git / 文档收尾除外。
8. 不替用户判定观感、不替用户给主观分值。
9. 不静默吞异常；`build/` 下不新增一次性脚本。

---

## 9. 分支与版本

- §2 的合并与文档重写在**主仓库 `main`** 上做。
- §4 的代码改动从合并完 D2a 之后的 `main` 新建 worktree，分支名 `fix/maxdt-restore`。
- 版本 `0.9.152-maxdt`。本地提交；不 push。

---

## 10. 报告要求

写到 `docs/sessions/2026-11-09-breakband-maxdt/REPORT.md`，按
`docs/SESSION-PROTOCOL.md` §四 模板，并额外满足：

1. **§1 结论**必须说明 §3.3 判定表落在哪一行。
2. **§2 根因**必须引用 §0.2：说明 `MAX_DT` 恢复**不是**断带的解，依据是用户
   「40也没改善啊」；以及为什么照改（用户授权 + 探针变异证据）。
3. **§4 证据**：两档的 G-1~G-4、用户 0–5 主观分值、门禁与 D0 原始输出、
   两组变异测试、`javap` 常量确认、备份路径、jar SHA。
4. **§5 未验证**必须含：M2 空洞未修、M3 死区仍存在、「删除跟不上」未修、
   断带是否减轻待用户验收。
5. **§6 偏离**：逐条写原因；没有就写「无」。
6. **§7 验收记录**：摆好「`0.9.151-dlag2` 两档 / `0.9.152-maxdt` 两档 × 四动作」
   的对照表格，留空给用户填。

---

## 11. 停止线

D2a 合并 + 文档重写 + §3 两档取证 + `MAX_DT` 恢复 + 门禁/D0 + 两组变异 +
`0.9.152-maxdt` 安装完毕后**停止**。

**不做** M2 / M3 修复、不做架构重构、不 push。等用户两档实机验收，再定下一轮。
