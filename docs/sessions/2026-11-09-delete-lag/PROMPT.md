# PROMPT · 2026-11-09 · 收主干 + 「删除时拖尾跟不上」专项取证

> 状态：待执行
> 角色：执行会话。只做 D1 / D2a；**D2b 修复要等用户看过 D2a 的日志再授权**。
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 自包含：本文件就是全部依据，不需要回翻任何对话或上一轮 REPORT。

---

## 1. 背景与证据（全部已核实，附出处）

### 1.1 用户原话（逐字）

> 「现在就能做的零代码实验 无观感变化（还是有断带（开不开都没有卡顿情况们优化的是 tick 的准时性这个好像真的有用吧）） 但是有个bug一直没有解决是删除的时候动画跟不上，一直忘了解决因为收益不大我也不关常驻刷新 3这个怎么办 没用懂工作树，等会做下一步整理方案我让新会话做」

拆成可执行的事实：

| # | 用户说的 | 本轮怎么对待 |
|---|---|---|
| 1 | 关掉「常驻刷新」（降到自适应 ≈64fps）**无观感变化**，断带照样在 | 全局帧节奏**不是**本轮目标。帧率/等待/自旋/`MAX_DT` 一律不动 |
| 2 | 「优化 tick 的准时性这个好像真的有用」 | `A1 精确等待`（`RenderScheduler.awaitUntil`，提交 `f90eaa2`）**保留，不得撤回、不得改参数** |
| 3 | 「我也不关常驻刷新」 | 所有取证都在 `alwaysHighFps=true` 下做 |
| 4 | **「删除的时候动画跟不上」** | **本轮唯一的功能目标** |
| 5 | 「3 这个怎么办 没用懂工作树」 | 收主干由执行会话做，用户不碰 git；worktree 只**列清单**，不删 |

### 1.2 已核实的分支事实（命令 + 输出）

```bash
git rev-list --left-right --count main...claude/a-like-fixed-dt-170591   # → 0  15
git rev-list --left-right --count main...fix/bug-016-completion-flicker  # → 9  1
```

- 已装 **0.9.149** 的代码在 `claude/a-like-fixed-dt-170591`，**领先 main 15 个提交，main 是它的祖先**（左边 0）。
- 当前主仓库工作目录在 `fix/bug-016-completion-flicker`，**落后 main 9 个提交**，只领先 1 个（`a1630a5`，mask-analyzer 工具）。
- 已装 jar：`%APPDATA%\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar`，jar 内 `<version>0.9.149`，260,065 B，mtime 2026-11-08 12:27。

那 15 个提交里**已被撤回的实验不会被带回 main**（已核实）：

| 提交 | 内容 | 现状 |
|---|---|---|
| `a962cfc` | `MAX_DT` 降到 16.67ms | **已被 `f7ef9bb` 撤回**，恢复 50ms |
| `63cfc70` / `7212041` | 固定物理步长 8ms / 1÷120 | **已被 `f7ef9bb` 撤回** |
| `f90eaa2` | A0 诊断拆分 + A1 精确等待 | 保留（用户判定有用） |
| `ac66ff6` / `16358d1` / `ccc4c83` | 焦点回来归位 + 立即唤醒活跃档 | 保留（真修复） |
| `d94fd4d` / `32d053c` | `leadingSnap` 接线 / C2 改接 | 保留**原样**；本轮不评价、不改 |
| `ec83390` | 实验路径对齐 VS 1.0.1 的吸附基准 | 保留原样 |

所以「把 `claude/a-like-fixed-dt-170591` 并回 main」merge 的是**最终状态**，等价于「让 main 等于你机器上正在跑的那份代码」。

> ⚠️ **文档漂移，本轮只记录不处理**：`CLAUDE.md` §7.1 写 `leadingSnap`「已回退，只留控件」，
> 但 `d94fd4d` 在 0.9.149 分支上重新接了线，且用户当前配置 `leadingSnap=true`。
> 本轮**不许**据此改代码或改 `CLAUDE.md`；把这条差异写进 REPORT §5「未验证/遗留」即可。

### 1.3 「删除跟不上」已核实的根因线索

`src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java:543-558`
（字段 `recheckThisFrame` / `recheckNextFrame` 的 javadoc）**逐字写着用户的症状**：

> 【BUG-016-2】问题：`refreshTarget` 在同一个慢路径里先 `visualPositionToXY(cvp)` 读像素、
> 再 `markAt(line, column, stamp)` 记账。若平台在文档修改后的第一帧仍返回**旧像素**，
> 缓存就会记住「新行列 + 新戳」，下一帧走快速路径直接早退 —— 覆盖层停在旧位置，
> 直到下一次编辑（**删除时表现为「字先消失，光标随后才跟上，甚至要等下一个按键」**）。
>
> 修法：文档戳在本帧变过 → 记进 `recheckNextFrame`，下一帧无条件再走一次慢路径。

已核实该修法的落地范围：

```bash
for b in main claude/a-like-fixed-dt-170591 claude/framepace-p0p1-e83172 fix/bug-016-completion-flicker; do
  git show "$b:src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java" | grep -c recheckNextFrame
done
# → 5 5 5 5（四个分支都有）
```

**结论（本轮的工作假设，标注待验证）**：修法已经在已装的 0.9.149 里跑着，用户仍然觉得跟不上
⇒ **「补一帧」不够**：平台在文档修改后可能连续 **2 帧以上**返回旧像素；
`recheckNextFrame` 只强制下一帧重算一次，第二帧的 stamp 已相等不会再登记，于是又落回快速路径早退。

**这是假设，不是结论。D2a 的唯一任务就是用日志把它证实或推翻。**

### 1.4 明确不成立、不要再试的方向

| 方向 | 为什么不成立 | 出处 |
|---|---|---|
| 提高/降低目标帧率 | 用户零代码实验：关常驻刷新（≈64fps）与开（125fps）**无观感差异**，断带都在 | 本文 §1.1 第 1 条 |
| 改 `MAX_DT` | 0.9.140 压到 16.67ms 用户仍觉卡，已撤回 | 提交 `a962cfc` → `f7ef9bb` |
| 固定物理步长 | 0.9.147 实测无收益，已撤回 | 提交 `63cfc70` → `f7ef9bb` |
| 降 `trailSize` 修形状 | 用户已拍板禁止 | `docs/PROJECT-DECISIONS.md` §九 |
| `timeBeginPeriod` / 忙等 / `parkNanos` | 实测全部更差或无收益 | `docs/PERFORMANCE-FPS.md` |

---

## 2. 目标

两条，各自独立可验收：

- **D1**：让 `main` 等于用户机器上正在跑的那份代码（0.9.149）+ mask-analyzer 工具，并给出 worktree 清理清单（**只列不删**）。
- **D2a**：用日志定死「删除时目标像素坐标第几帧才更新」，产出可判定的证据表；**不修代码**。

---

## 3. 非目标（明确不做）

1. 不改帧率 / `targetFps` / `alwaysHighFps` / 等待策略 / 自旋 / `MAX_DT` / `recovery` / 物理步长。
2. **不撤回、不调整 A1 精确等待**（`RenderScheduler.awaitUntil` 及其 `PRECISE_COARSE_LEAD_NS`）。
3. 不动 `trailSize` / A-like / `crossShapeExperiment` / `leadingSnap` / 任何预设 / 颜色。
4. 不做 D2b 修复 —— 证据出来后由用户授权，另开一轮。
5. 不删任何 worktree / 分支（只列清单）。
6. 不碰 `core/NeovideConfig.java`（D0 零 diff）。
7. 不改任何既有探针断言方向。
8. 不装 jar 覆盖用户配置，除非走 §6.3 的备份流程。

---

## 4. 允许改的文件

**D1 阶段**：只做 git 操作，不改文件内容。

**D2a 阶段**：
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java`（只加诊断输出，不改判据、不改早退条件）
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorDiag.java`（新增一个 trace 方法）
- `tools/settings-probe/`（新增守门探针；不改既有断言）
- `docs/sessions/2026-11-09-delete-lag/REPORT.md`

**禁区**：`core/NeovideConfig.java`（D0）、`core/DampedSpring.java`、`core/TrailCorner.java`、
`ui/RenderScheduler.java`、`settings/` 下全部文件、`ui/settings/NeovideCursorConfigurable.java`。

> 需要改清单外的文件时：**停下**，在 REPORT §6 写清原因，不要自行扩大。

---

## 5. D1：收主干（先做）

### 5.1 要达到的状态

```
main = claude/a-like-fixed-dt-170591（0.9.149，用户正在跑的那份）
     + a1630a5（mask-analyzer 工具）
```

### 5.2 步骤

1. 在主仓库 `D:\deepseekwork\neovim-cursor-pr` 确认工作区干净。
   **若 `CLAUDE.md` / `docs/PROJECT-DECISIONS.md` / `docs/sessions/**` 仍有未提交改动**
   （决策会话 2026-11-09 写的 §十 决策、`CLAUDE.md` §二 状态修正、本 PROMPT 本身），
   **先单独提交这批文档**，提交信息：
   `docs: 帧节奏结案与主干纪律（P12~P19）+ 修正 CLAUDE.md 状态快照`
   —— 不要把文档改动和 D1 的 merge 混在一个提交里。
2. `a1630a5`（mask-analyzer）在当前分支 `fix/bug-016-completion-flicker` 上，main 没有 —— 记下它的改动范围（只有 `tools/mask-analyzer/`）。
3. 切到 `main`，把 `claude/a-like-fixed-dt-170591` 并进来。因为 main 是它的祖先（§1.2 左边 0），**应当是 fast-forward**；若 git 要求真实 merge，说明前提变了 —— **停下，在 REPORT §6 写清，不要用 `-X ours/theirs` 硬合**。
4. 把 mask-analyzer 那一个提交 cherry-pick 到 main。
5. 跑全量门禁 + D0（§7.1）。
6. **不 push**（`docs/PROJECT-DECISIONS.md` P4 允许 push 到 `fork/main`，但本轮先让用户看完 REPORT）。

### 5.3 worktree 清单（只列不删）

列出 `git worktree list` 的全部 11 项，逐行标注：

| 列 | 内容 |
|---|---|
| 路径 | worktree 目录 |
| 分支 | 它停在哪个分支 |
| 相对 main | `git rev-list --left-right --count main...<分支>` 的两个数 |
| 独有提交 | 领先 main 的提交标题（没有就写「无」） |
| 建议 | `可删（已并回 main / 无独有提交）` / `保留（有未并回的独有提交：<标题>）` / `保留（用户正在用）` |

**只写清单，一个都不删。** 删除由用户逐条确认后另开一轮。

---

## 6. D2a：「删除跟不上」取证（不修代码）

### 6.1 要加的诊断

在 `CaretAnimator.refreshTarget` 的**慢路径**（快速路径未命中的分支）里，每次输出一行，
门控在现有的 `diagLogging` 开关下（不得新增设置项）：

```
[dlag] f=<帧序号> stamp=<文档 modificationStamp> vp=<line>:<col> px=<x>,<y> fast=<0|1> recheck=<0|1> dest=<destX>,<destY>
```

字段含义与必须满足的约束：

| 字段 | 取自哪里 | 约束 |
|---|---|---|
| `f` | 单调递增的帧计数（可复用现有「拖尾代数」或新加一个 int） | 必须每 tick 递增，便于数「第几帧」 |
| `stamp` | 文档 `modificationStamp` | 与快速路径判据读的是**同一个值** |
| `vp` | `editor.getCaretModel().getVisualPosition()` 的 line:column | **不得新增调用**，复用慢路径里已经取到的那个 |
| `px` | `visualPositionToXY(...)` 的返回值 | **不得新增调用**，复用慢路径已有的结果 |
| `fast` | 本帧是否走了快速路径 | 快速路径帧也要出一行（见下条） |
| `recheck` | 本帧是否因 `recheckThisFrame` 被强制走慢路径 | 这是本轮的核心观测量 |
| `dest` | 本帧真正喂给拖尾的目标坐标 | 用来区分「平台给错」和「我们用错」 |

**两条硬约束**：

1. **快速路径帧也必须出一行**（`fast=1`），否则数不出「第几帧才更新」—— 但这一行**绝不许**为了打日志而新增
   `getOffset()` / `visualPositionToXY()` / `offsetToXY()` 调用。快速路径帧没有 `px` 就打 `px=-,-`。
   `CaretAnimator` 的注释里写明存在契约「非快速路径帧每帧 `getOffset()` 恰好 1 次」
   （见 `CaretAnimator.java:2029` / `:2157` / `:2166` 附近），**破坏它会让一批既有探针变红**。
2. `diagLogging=false` 时这段代码的额外开销必须是**一个 boolean 判断**，不许先拼字符串再判断。

### 6.2 守门探针

新增一个探针（建议名 `VDeleteLag`），至少断言：

| 编号 | 断言 | 抓什么 bug |
|---|---|---|
| DL-1 | `diagLogging=false` 时不产生任何 `[dlag]` 输出 | 诊断变成常驻噪音 |
| DL-2 | 快速路径帧也产出一行，且 `fast=1` | 只记慢路径 → 数不出「第几帧」 |
| DL-3 | 快速路径帧的 `[dlag]` 行不触发任何昂贵调用（计数为 0） | 为打日志破坏 P0-5 调用次数契约 |
| DL-4 | 文档戳变化后，`recheck=1` 恰好出现在**下一帧**（复现现有 `recheckNextFrame` 的既有行为） | 本轮无意中改了判据 |

**变异测试（必须做，REPORT §4 要贴）**：

1. 把 `recheckNextFrame` 的登记那一行删掉 → DL-4 必须红；恢复后全绿。
2. 把快速路径帧的 `[dlag]` 输出改成也调一次 `visualPositionToXY` → DL-3 必须红；恢复后全绿。

### 6.3 实机取证（装 jar，**要备份**）

1. 打包：版本 `0.9.151-dlag`，产物名 `neovide-cursor-0.9.151-dlag.jar`，**先不装**。
2. 装之前：退出 IDEA → 备份当前 jar（0.9.149，SHA `924f023d…ad56`）→ 备份
   `%APPDATA%\JetBrains\IntelliJIdea2026.1\options\neovide-cursor.xml`。
   备份路径写进 REPORT。
3. 替换 `lib\jetbrains-neovide-cursor-0.9.8.jar`（**文件名不能改**，见 `CLAUDE.md` 禁止第 10 条），启动，
   读 jar 内 `META-INF/plugin.xml` 确认 `<version>0.9.151-dlag`。
4. 确认运行配置：「常驻刷新」**开**（用户明确不关），`diagLogging` **开**。
5. 动作序列（纯文本文件，约 200 行，光标放中间行；每个动作之间**停 2 秒**，便于切分）：
   - 单次 Backspace（行内删一个字符）
   - 停 2 秒，再单次 Backspace
   - 行首 Backspace（合并到上一行，**行数 −1**）
   - 停 2 秒，单次 Delete
   - 选中一行后 Delete
6. 导出 `idea.log`，过滤 `[dlag]` 行。

### 6.4 判定表（REPORT 必须按这张表给结论）

把每个删除动作后连续 **6 帧**的 `[dlag]` 行列成表，然后对照：

| 观察到的现象 | 结论 | 下一轮方向 |
|---|---|---|
| `vp` 和 `px` 在按键后**第 1 帧就都变了** | 目标链路没问题 | 「跟不上」不在目标更新，转去查 `TrailCorner.jump` 的时长分配 |
| `vp` 第 1 帧变，`px` 第 **2 帧**才变，且第 2 帧 `recheck=1` | 现有修法恰好够用 | 假设推翻，另找原因 |
| `vp` 第 1 帧变，`px` 第 **3 帧及以后**才变 | **假设成立**：补一帧不够 | D2b：把「强制慢路径」从「下一帧一次」改为「直到 px 真的变了 / 最多 N 帧」 |
| `stamp` 变了但 `vp` 整段不变 | 读的端不对 | D2b：改读取端（`CaretAnimator.java:2173-2183` 记过 `getVisualPosition()` 才是活动端，需重新取证） |
| `dest` 与 `px` 不一致 | 问题在我们这侧的换算，不是平台 | D2b：查 `dest` 的计算链 |

**不要替用户下「修好了/没修好」的结论。** 本轮只给证据表 + 落在上表哪一行。

---

## 7. 必跑命令（可直接粘贴）

### 7.1 门禁 + D0（**不许并发跑两次**）

```bash
R="D:/deepseekwork/neovim-cursor-pr"
git -C "$R" branch --show-current
git -C "$R" log -1 --oneline
pwsh -NoProfile -ExecutionPolicy Bypass -File "$R/tools/settings-probe/build-v-probes.ps1" -Repo "$R" > "$R/build/d1-d2a-gate.log" 2>&1
G=$?; grep -E 'V-PROBES RESULT|FAIL' "$R/build/d1-d2a-gate.log"; printf 'GATE_EXIT=%s\n' "$G"
git -C "$R" diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java; printf 'D0_EXIT=%s\n' "$?"
```

> 上一轮（2026-11-08）跑门禁时多带了 `-Libs "D:\libs"`，而 `CLAUDE.md` §三 写的平台 jar 目录是
> `D:\deepseekwork\_idea-anim\idea-libs`。**先按上面不带 `-Libs` 的写法跑**；
> 若报找不到平台类，再试 `-Libs`，并把实际生效的那条写进 REPORT §4。

### 7.2 分支核对（D1 前后各跑一次）

```bash
cd /d/deepseekwork/neovim-cursor-pr
git rev-list --left-right --count main...claude/a-like-fixed-dt-170591
git rev-list --left-right --count main...fix/bug-016-completion-flicker
git worktree list
```

### 7.3 打包（只打包，不安装）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\offline-build.ps1 `
  -Version 0.9.151-dlag `
  -OutName neovide-cursor-0.9.151-dlag.jar `
  -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar
```

### 7.4 已装版本核对（装前 + 装后各一次）

```bash
unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
```

---

## 8. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | `main` 包含 0.9.149 的全部 15 个提交 | `git rev-list --left-right --count main...claude/a-like-fixed-dt-170591` → `0 0` |
| AC-2 | `main` 包含 mask-analyzer | `git log main --oneline -- tools/mask-analyzer` 非空 |
| AC-3 | D1 不是真实 merge（应为 fast-forward） | 本轮没有新增 merge 提交；若必须真实 merge → 停下写 §6 |
| AC-4 | worktree 清单 11 行齐全，每行有「相对 main」两个数与建议 | REPORT 表格 |
| AC-5 | 全量门禁 `V-PROBES RESULT: ALL PASS`，`GATE_EXIT=0` | §7.1 输出 |
| AC-6 | `D0_EXIT=0` | §7.1 输出 |
| AC-7 | `VDeleteLag` 四条断言全绿 | 门禁日志 |
| AC-8 | 两组变异测试都做了：改坏 → 对应断言红 → 恢复全绿 | REPORT §4 贴命令与输出 |
| AC-9 | `diagLogging=false` 时无 `[dlag]` 输出，且快速路径帧零新增昂贵调用 | DL-1 / DL-3 |
| AC-10 | 五个删除动作各有连续 6 帧的 `[dlag]` 证据表 | REPORT §4 |
| AC-11 | 结论落在 §6.4 判定表的某一行，且**未替用户判定观感** | REPORT §1 |
| AC-12 | 未改 §3 列的任何东西（帧率/调度/A1/MAX_DT/trailSize/预设/D0） | `git diff main` 逐文件核对 |

---

## 9. 禁止事项

1. 不改 §3 非目标里的任何一项。
2. 不改既有探针断言方向；新增探针不许写死「总数」类常数（会让下一次改动假红）。
3. 不并发跑门禁（共用 `build\v2-probe\classes`，会假红）。
4. 不吞退出码；不写未核实的数字。
5. 不 push、不建 PR、不删 worktree / 分支。
6. 装 jar 必须先备份 jar + `neovide-cursor.xml`，备份路径写进 REPORT。
7. 不做 D2b 修复 —— 没有用户授权之前，看懂了也不许顺手改。
8. 不因为 `CLAUDE.md` 与 `leadingSnap` 现状不一致就去改任何一方（只在 REPORT §5 记录）。
9. `build/` 下不新增一次性脚本。
10. 不静默吞异常；新加的 `catch` 必须回滚状态 + 打 warn。

---

## 10. 分支与版本

- D1 在主仓库 `D:\deepseekwork\neovim-cursor-pr` 的 `main` 上做。
- D2a 从 D1 完成后的 `main` 新建 worktree 做，分支名 `fix/delete-lag-diag`。
- 版本号 `0.9.151-dlag`，只写进新 jar，**不改任何默认值**。
- 本地提交可以；**不 push**。

---

## 11. 报告要求

写到 `docs/sessions/2026-11-09-delete-lag/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` §四 模板：

1. **结论**：D1 是否达成；D2a 的结论落在 §6.4 哪一行。
2. **根因**：D2a 只写「证据指向什么」，不写修法（修法归下一轮）。
3. **改动清单**：文件 / 改了什么 / 为什么。
4. **证据**：门禁与 D0 原始输出、两组变异测试、五个删除动作的 `[dlag]` 帧表、备份路径、jar SHA。
5. **未验证 / 遗留**：至少包含 `CLAUDE.md` 与 `leadingSnap` 现状的差异（§1.2 的警告框）。
6. **阻塞与偏离**：任何没按本 PROMPT 做的点逐条写原因；没有就写「无」。
7. **验收记录**：留空给用户填。

---

## 12. 停止线

D1 达成（AC-1~AC-4）+ D2a 证据表产出（AC-7~AC-11）+ 门禁/D0 通过后**停止**。

**不做** D2b 修复、不 push、不删 worktree、不改调度与形状。等用户看完证据表再授权下一轮。
