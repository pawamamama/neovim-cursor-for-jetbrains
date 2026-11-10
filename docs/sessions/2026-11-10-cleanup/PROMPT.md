# PROMPT · 2026-11-10 · 收编 D2c + 文档状态源统一 + 工作区清单

> 状态：待执行
> 角色：执行会话。**本轮不做任何行为改动、不做形状决策。**
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 自包含：本文件就是全部依据。引用的文档都给了路径、小节号与行号，不需要回翻任何对话。
> 模板：`docs/SESSION-PROTOCOL.md` §三（PROMPT）/ §四（REPORT）

---

## 0. 先读这一节：对交接文档的两处订正 + 一个新发现

本轮的输入是 `docs/sessions/2026-11-10-cleanup/HANDOFF-TO-DECISION.md`（下称 HANDOFF）。
决策会话 2026-11-10 逐条复核了它的数字，**有两条必须订正**，否则你会照着错的前提干活。

### 0.1 订正一：D2c 分支**不能** fast-forward 了（HANDOFF §4 / §6.1 已过期）

HANDOFF §4 写 `fix/cross-shape-diag` 相对 `main` 是 `0 7`，§6.1 据此说「应为 ff」。**实测不是**：

```bash
$ git rev-list --left-right --count main...fix/cross-shape-diag
1	7
```

左边那个 `1` 就是 HANDOFF 自己那次提交 `6fdd7a7`（`docs: 交接给决策会话——本轮只做文档/工作区整理`）。
它是在 D2c 分支分叉**之后**落到 main 上的，所以两边已经分叉，`--ff-only` 必然失败。

**已核实它无害**（这是本轮允许继续的前提）：

```bash
$ git show --stat --oneline 6fdd7a7
 .../2026-11-10-cleanup/HANDOFF-TO-DECISION.md | 150 +++++++++++++++++++++
 1 file changed, 150 insertions(+)
```

只**新增**一个全新文件，D2c 的 7 个提交一个都没碰过这个路径 → 两边零重叠。

**处置见 §5.2**：先把分支 rebase 到 main，再 ff。这样仍然**不产生 merge 提交**，
符合 `docs/PROJECT-DECISIONS.md` §10.4（P19「并回 main 若需真实 merge 就停」）的本意 ——
P19 要挡的是「冲突被 `-X ours/theirs` 糊过去」，不是挡这种纯新增文件造成的分叉。

> **但 P19 的停止线仍然有效**：如果你实测到的 main 侧独有提交**不只** `6fdd7a7`，
> 或者 rebase 报任何冲突 —— **停下写 REPORT §6，不要 `--force`、不要 `-X`、不要真实 merge**。

### 0.2 订正二：HANDOFF §6.2 的做法会把门禁弄红，**不许照做**

HANDOFF §6.2 建议：把 `START-HERE.md` / `docs/NEXT-STEPS.md` / `docs/CURRENT-STATE-2026-11-04.md`
改成「状态见 CLAUDE.md §二」，不再各抄数字。

**前两份不能这么做。** 守门探针 `VDocCheck` 的 D-1 / D-2 **强制要求**
`CLAUDE.md`、`START-HERE.md`、`docs/NEXT-STEPS.md` 这**三份**里都写着版本号和探针数，而且互相一致：

`tools/settings-probe/VDocCheck.java:76-101`（原文）

```java
String vClaude = firstMatch(read(claude),
        Pattern.compile("^版本\\s+v(\\d+\\.\\d+\\.\\d+)", ml));          // ml = MULTILINE
String vStart  = firstMatch(read(start),  Pattern.compile("版本：v(\\d+\\.\\d+\\.\\d+)"));
String vNext   = firstMatch(read(next),
        Pattern.compile("\\|\\s*版本\\s*\\|\\s*\\*\\*v(\\d+\\.\\d+\\.\\d+)\\*\\*"));
boolean versionAgree = vClaude != null && vClaude.equals(vStart) && vClaude.equals(vNext);
```

把数字删掉 → 正则取到 `null` → `versionAgree == false` → **D-1 当场红**。

**所以本轮的做法改成**：这三份**保留**版本号与探针数（它们是被探针守着的契约），
只把值改成实测真值、三处对齐；**只有不被探针守的那两份**
（`docs/CURRENT-STATE-2026-11-04.md`、`docs/INDEX.md`）才去掉重复的版本声明、改成指向 `CLAUDE.md` §二。

> 为什么保留三处重复不算违反「单一状态源」：
> 这三处重复是**被机器守着的**重复 —— 任何一处漂移，D-1/D-2 当场红。
> 真正危险的是**没人守**的重复（`CURRENT-STATE` / `INDEX` 那两份就是这么漂到落后 3 个大版本的）。
> 本轮要消灭的是后者，不是前者。

### 0.3 新发现：`VDocCheck` D-1 **当前预测已红**（本轮要修的头号问题）

提交 `11410ca`（`docs: 收编 D2a 并重写 §九/§十`）重写 `CLAUDE.md` §二 时，把版本行的 `v` 前缀弄掉了：

```diff
-版本         v0.9.138（A1 验收包 0.9.138-a1，已装；…）
+版本         0.9.151-dlag2（D2a 取证包，已装；…）
```

D-1 的正则是 `^版本\s+v(\d+\.\d+\.\d+)`，**要求字面量 `v`**。现在这一行没有 `v` → `vClaude = null` → D-1 红。
而 `START-HERE.md` 与 `docs/NEXT-STEPS.md` 仍停在 `v0.9.138`，版本本身也早就不一致了。

**这是预测，不是结论。** 依据是正则比对 + 最近一次门禁日志 `build/d1-d2a-gate.log` 的时间戳是
2026-11-09 11:57（在 `11410ca` 之前），也就是 `11410ca` 之后**没人在 main 上跑过门禁**。
**§5.1 第一步就是跑门禁把它坐实或推翻**，然后在 REPORT §4 贴原始输出。

> 顺带一个教训，写进 REPORT §5：提交 `9f6caed` 的标题就叫「清理过期注释并**修复 VDocCheck 契约**」。
> 同一个契约在 2026-11-04 和 2026-11-09 破了两次，两次都是「重写状态块时顺手改了行格式」。
> §5.3 要求你把正则要求写成注释钉在那三行旁边，就是为了不出现第三次。

### 0.4 D-2 / D-3 现状（已核实，**本轮不要改坏它们**）

| 断言 | 要求的行格式（正则） | 三处现值 | 实测 | 状态 |
|---|---|---|---|---|
| D-2 `CLAUDE.md` | `^探针\s+(\d+)\s*个\s*V\*` | `CLAUDE.md:180` → `123` | 123 | ✅ 绿 |
| D-2 `START-HERE.md` | `[（(](\d+)\s*个\s*V\*\.java[）)]` | `START-HERE.md:21` → `123` | 123 | ✅ 绿 |
| D-2 `docs/NEXT-STEPS.md` | `\|\s*探针文件\s*\|\s*\*\*(\d+)\s*个` | `NEXT-STEPS.md:20` → `123` | 123 | ✅ 绿 |
| D-3 | 三份里不得出现写死的 7~40 位十六进制串 | 当前无 | — | ✅ 绿 |

**合并 D2c 不会改变探针数**（已核实：D2c 只 `M` 了一个 `VCadence.java`，没新增探针文件）：

```bash
$ git diff --name-status main...fix/cross-shape-diag -- tools/settings-probe
M	tools/settings-probe/VCadence.java
```

→ 合并后仍是 **123 `V*.java` / 138 `*.java` / 38 源码 / 122 注册探针**，D-2 那三处数字**不用改**。
**但你必须自己重量一遍再写**（`CLAUDE.md` §十一 规则：任何数字自己跑一遍再信）。

**D-3 的硬约束**：rebase 会**重写 D2c 那 7 个提交的 hash**，而且这三份文档本来就禁止写死 hash。
→ **不许把任何 commit hash 写进 `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md`**。
hash 只写进 REPORT。

---

## 1. 背景与证据

### 1.1 为什么这一轮只做整理

前三轮（D2a 删除跟不上 / D2b 帧节奏 / D2c 跨行形状）全部是取证轮，产出堆在三个地方：
main、`fix/cross-shape-diag` 分支、以及 8 个 worktree。文档状态源互相矛盾（§1.4），
D2c 的 REPORT 甚至不在 main 上 —— 下一轮真要动形状的会话，**读 main 会看不到这轮证据**。

用户 2026-11-10 逐字指令：

> 「现在先交付给 opus5 决策，提醒他这轮不做决策，做文档整理和工作区整理的提示词。」

所以本轮唯一目的是**把地面扫干净**，让下一轮（形状修复）能站在一个一致的 main 上开工。

### 1.2 用户主诉与两个现象（原样带入，**本轮不修**）

这两条写进本 PROMPT 是为了**防止你顺手去修**，也为了让 REPORT 能把它们完整交给下一轮。

**现象 A —— 主诉：断带 /「飞出去斜拉出去」**

- 观感：按 Enter 之后，拖尾朝**旧位置**斜拉出去，像飞出去。
- D2c 证据：`animationLength = 0.10`（用户日常值）下，**68 个 jump 全部**是标准 A-like 形状
  `100 / 72 / 20 / 20`（单位 ms）—— 不是罕见异常触发的。
- 判断：**标准 A-like 形状本身**造成的（前缘 20ms 已经到新行，后缘 100/72ms 还留在旧位置）。
- **这是产品观感问题，必须用户给出参考形状才能定方案。本轮不决策、不改。**

**现象 B —— 切窗口后 Enter 回收卡顿**

- 触发：Win 切屏回来、**几秒内**马上按 Enter；正常不切屏打代码不出现。
- D2c 证据：`[tick] recovery=true`，`rawDt = 309.957 / 419.350 / 110–159ms`，而该帧 `dt = 8.000ms`。
- 判断：`CaretAnimator` 的 recovery 分支（`rawDt > RECOVERY_GAP_SECONDS = 0.1s` 时只按 8ms 推进）
  叠加焦点归位 `FocusSnapState`。**与四角时长分配无关，与现象 A 是两条独立路径。**
- **本轮不修。**

### 1.3 已排除的方向（**不要再用、不要再试**）

| 方向 | 为什么不成立 | 出处 |
|---|---|---|
| 「平台连续多帧返回旧像素 / 补一帧不够」 | D2a 与 D2c 都证明 `px`/`dest` 在 `stamp` 变化的**同一帧**更新 | `docs/sessions/2026-11-09-delete-lag/REPORT.md` §4.4 / §4.6 |
| 「改帧率 / `MAX_DT` 修断带」 | 用户实测无改善（0.9.140 的 16.67ms 也没改善） | `docs/PROJECT-DECISIONS.md` §10.2（P12） |
| 「降 `trailSize` 修形状」 | 用户已拍板禁止（它同时管斜度与密度，调低难看） | `docs/PROJECT-DECISIONS.md` §九 |
| 撤回 A1 精确等待 | 用户判定有用，保留 | `docs/PROJECT-DECISIONS.md` §10.2（P13） |
| 把 D2c 的罕见异常当成现象 A 的根因 | 「判据反转」4/37、「四角混用」3/40 都是 `0.35` 那轮的少数派；`0.10` 下 68/68 全标准 | D2c REPORT §4.5 / §9.1 |

### 1.4 文档状态源的实测不一致（本轮要修的清单）

| 文档 | 它现在说 | 实际 | 被探针守吗 |
|---|---|---|---|
| `CLAUDE.md:166` | 已装 `0.9.151-dlag2`；「本轮 D2c **将装** 0.9.153-xshape」 | 已装 **0.9.153-xshape** | ✅ D-1（且**正则取不到值**，见 §0.3） |
| `START-HERE.md:3` | `版本：v0.9.138` | 落后 3 个大版本 | ✅ D-1 |
| `docs/NEXT-STEPS.md:19` | `\| 版本 \| **v0.9.138**` | 同上 | ✅ D-1 |
| `docs/CURRENT-STATE-2026-11-04.md:10` | `0.9.138-a1` | 同上；但 `CLAUDE.md` 执行摘要仍让人「先读它」 | ❌ 没人守 |
| `docs/INDEX.md:3` | 「191 个 git 跟踪的 md」「`docs/sessions/` **1**」 | 实测 **217** / `docs/sessions/` **26** | ❌ 没人守 |
| `docs/INDEX.md` | 2026-11-05 索引 | **没有列出** D2a / D2b / D2c 等会话 | ❌ 没人守 |
| main 上的 `docs/sessions/` | 有 D2a REPORT | **没有 D2c REPORT**（在分支上） | — |

### 1.5 已核实的基线（2026-11-10，决策会话实测）

| 项 | 值 | 命令 |
|---|---|---|
| 主仓库 | `main` @ `6fdd7a7`，工作区**干净** | `git log -1 --oneline` / `git status --porcelain` |
| D2c 分支 | `fix/cross-shape-diag`，`main...分支 = 1 7` | `git rev-list --left-right --count` |
| main 侧独有 | 只有 `6fdd7a7`，只新增 HANDOFF 一个文件 | `git log fix/cross-shape-diag..main` |
| `fork/main` vs `main` | **`2 22`**：远程 2 个（`56d39a5` / `84dffaf`，README 上游关系）本地没有；本地 22 个未 push | `git rev-list --left-right --count fork/main...main` |
| worktree | **8 个**（见 §5.5.4 表） | `git worktree list` |
| 探针（main） | 123 `V*.java` / 138 `*.java` / 38 源码 / **122 注册** | 见 §7.3 |
| 已装插件 | **0.9.153-xshape** | 读 jar 内 `plugin.xml` |
| 未跟踪的 md | **0**（所有文档都已提交） | `git status --porcelain -uall \| grep '\.md$'` |
| `ASK-HUMAN` | **0**（干净） | `grep -rn "ASK-HUMAN" src tools` |

> **注册探针数的量法有坑**：`$mains` 是跨行数组，第 379 行另有一个 `$informational = @('VOrder', 'VOrtho', 'VRegr2')`。
> 简单 grep 会把它们多算 3 个（数成 125）。正确口径见 §7.3。
> 决策会话第一次就数错成 49、第二次 126、第三次 125，**所以这条写在这里**。

---

## 2. 目标

四条，各自独立可验收。

| # | 目标 | 验收锚点 |
|---|---|---|
| **T1** | 把 D2c 的 7 个提交（含 REPORT 与 `[xshape]` 诊断、`MAX_DT=1/60`、`VCadence` E-8 反向）收进 `main`，**不产生 merge 提交** | AC-1 / AC-2 / AC-3 |
| **T2** | 让三处被守的状态块写上实测真值且互相一致，`VDocCheck` D-1 **回绿**；两处没人守的状态源改为指向 `CLAUDE.md` §二 | AC-4 ~ AC-7 |
| **T3** | `docs/INDEX.md` 补全会话索引、修正计数、写明量法 | AC-8 |
| **T4** | 出四份清单（空目录 / 会话完整性 / 旧会话归档候选 / worktree），**除一个空目录外只列不删** | AC-9 ~ AC-12 |

---

## 3. 非目标（明确不做）

1. **不选形状方案**，不替用户决定前缘 20ms / 后缘 100ms 怎么改，不碰 D2c REPORT §4.5 的「前置 D / 方案一 / 方案二 / 方案三」。
2. **不修现象 B**：不动 recovery 分支、`RECOVERY_GAP_SECONDS`、`FocusSnapState`、焦点归位。
3. **不改任何行为**：不动 `A_LIKE_*` 常量、`trailSize`、`assignRanks`、`deriveTrailFactors`、
   `crossShapeExperiment`、`leadingSnap`、`IDLE_DELAY_MS`、`ACTIVE_DELAY_MS`、`targetFps`、
   A1 精确等待、任何预设或颜色。
   （`MAX_DT = 1/60` 是 D2c 分支里**已经做完**的改动，本轮只是把它合并进来，**不要再动它**。）
4. **不改任何既有探针的断言方向**，包括 `VDocCheck` 自己 —— §5.3 是改**文档去迎合探针**，
   不是改探针去迎合文档。（`VCadence` E-8 的反向在 D2c 分支里已完成并写明理由，本轮不重做、不评价。）
5. **不打包、不装 jar**：已装的 `0.9.153-xshape` 与合并后的 main 源码一致，没有新产物要交付。
6. **不 push、不建 PR**（`fork/main` 的 2 个远程提交只记录，见 §5.5.5）。
7. **不删 worktree、不删分支**。
8. **不批量删 / 移动文档**。唯一例外是 §5.5.1 那**一个**可证明为空的未跟踪目录。
9. **不碰 `core/NeovideConfig.java`**（D0 零 diff）。
10. **不动 `docs/archive/`**（126 份是历史资产，不是垃圾）。
11. 不在 `build/` 下新增一次性脚本。

---

## 4. 允许改的文件

**白名单（只有这些）**：

```
CLAUDE.md                                   §二 状态块（版本行必须带 v，见 §5.3.2）
START-HERE.md                               版本行 + 指向 CLAUDE.md §二
docs/NEXT-STEPS.md                          版本行 + 指向 CLAUDE.md §二
docs/CURRENT-STATE-2026-11-04.md            加 @stale 横幅（见 §5.3.4）
docs/INDEX.md                               会话索引 + 计数 + 量法
docs/sessions/2026-11-10-cleanup/REPORT.md  新建（本轮报告）
```

**git 操作**：rebase + ff（§5.2），不改文件内容。

**禁区（一个字都不许改）**：

```
src/main/java/**                 全部生产代码（含 core/ ui/ settings/）
tools/settings-probe/**          全部探针（含 VDocCheck.java 自己）
tools/settings-probe/build-v-probes.ps1
build/install.ps1 / build/offline-build.ps1
docs/archive/**
docs/PROJECT-DECISIONS.md        §九/§十 是用户拍板记录，本轮无新决策可记
其余 docs/**、plans/**、LESSONS.md、README*
```

> 需要改白名单外的文件时：**停下**，在 REPORT §6 写清原因与你想改什么，**不要自行扩大范围**。

---

## 5. 分步指令

### 5.1 第一步：开工基线（**必须先跑，不许跳过**）

在主仓库 `D:\deepseekwork\neovim-cursor-pr`（当前 `main`）上：

1. 确认工作区干净（`git status --porcelain` 为空）。**不干净就停下报告**，不要 `reset` / `checkout` / `clean`。
2. 跑 §7.1 的全量门禁 + D0，日志落到 `build/cleanup-gate-before.log`。
3. **把 `VDocCheck` 的四条结果原样抄进 REPORT §4**（D-0 / D-1 / D-2 / D-3 各自 PASS 还是 FAIL、detail 字符串）。
   - 若 D-1 **红**（§0.3 的预测成立）→ 正常，§5.3 就是修它。
   - 若 D-1 **绿** → §0.3 的预测被推翻，**在 REPORT §4 写清它为什么绿**（贴 detail），
     §5.3 的文档更新照做，但不要在 REPORT 里声称「修复了一条红」。
   - 若除 `VDocCheck` 外还有别的红 → **停下报告**，那不是本轮范围。

> 为什么基线门禁必须在合并之前跑：合并会同时带进 `MAX_DT` 与 `VCadence` 的改动。
> 不先留一份合并前的基线，门禁一旦出红就分不清是「本来就红」还是「合并带进来的」。
> 这正是 `CLAUDE.md` 陷阱 4 说的「假失败」。

### 5.2 第二步：收编 D2c（T1）

**前置核对（不满足就停）**：

```bash
cd /d/deepseekwork/neovim-cursor-pr
git rev-list --left-right --count main...fix/cross-shape-diag      # 期望 1  7
git log --oneline fix/cross-shape-diag..main                        # 期望只有 6fdd7a7 一行
git show --stat --oneline 6fdd7a7                                   # 期望只新增 HANDOFF 一个文件
git branch -r --contains fix/cross-shape-diag                       # 期望为空（分支未 push）
```

四条都符合 → 继续。任何一条不符合 → **停下写 REPORT §6**。

**执行（rebase 必须在分支自己的 worktree 里做 —— 该分支已被那个 worktree 占用，主仓库 checkout 不了它）**：

```bash
cd /d/deepseekwork/neovim-cursor-pr/.claude/worktrees/cross-shape-diag
git status --porcelain        # 必须为空，不为空就停
git log --oneline -7          # 记下 rebase 前的 7 个旧 hash，REPORT §4 要贴
git rebase main
```

- 期望：7 个提交全部顺利 replay，**零冲突**（两边零重叠，§0.1 已核实）。
- **若报任何冲突** → `git rebase --abort`，**停下写 REPORT §6**。
  不许 `-X ours/theirs`、不许 `--force`、不许改成真实 merge。

然后回主仓库快进：

```bash
cd /d/deepseekwork/neovim-cursor-pr
git merge --ff-only fix/cross-shape-diag
git rev-list --left-right --count main...fix/cross-shape-diag   # 期望 0  0
git log --oneline -9                                             # 期望看到 7 个新 hash + 6fdd7a7 + 11410ca
```

**合并后立刻确认三件事，写进 REPORT §4**：

1. `docs/sessions/2026-11-09-cross-shape-arch/REPORT.md` 现在在 main 上
   （`git ls-files docs/sessions/2026-11-09-cross-shape-arch/` 应有 PROMPT + REPORT 两行）。
2. 本轮**没有**产生 merge 提交（`git log --merges -3 --oneline` 不含本轮新提交）。
3. 探针数重量一遍（§7.3），确认仍是 `123 / 138 / 38 / 122`。**若有变化，§5.3 的 D-2 数字要跟着改。**

### 5.3 第三步：三处被守的状态块 + 两处没人守的（T2）

#### 5.3.1 要写进去的真值（**先自己核实，不要照抄**）

| 项 | 值 | 怎么核实 |
|---|---|---|
| 已装版本 | `0.9.153-xshape` | §7.4 读 jar 内 `plugin.xml` |
| D-1 三处要写的版本号 | `v0.9.153` | D-1 正则只捕获 `\d+\.\d+\.\d+`，`-xshape` 后缀写在括号里即可 |
| 探针 | `123` 个 `V*.java` / `138` 个 `*.java` / `38` 源码 / `122` 注册 | §7.3（合并后重量） |
| main HEAD | **不写死** | `CLAUDE.md` §二 原有规则：写「见 `git log -1`」 |

#### 5.3.2 `CLAUDE.md` §二（**行格式是契约，照抄格式**）

把 `CLAUDE.md:166` 那一行改成**以 `版本` 开头、紧跟 `v0.9.153`** 的形式，满足
`^版本\s+v(\d+\.\d+\.\d+)`（MULTILINE）。示意（文案可以润色，**`版本` + 空白 + `v0.9.153` 这个前缀不许动**）：

```
版本         v0.9.153（0.9.153-xshape，已装；IDEA 2026.1 读 jar 内 META-INF/plugin.xml —— 文件名恒为 0.9.8.jar）
             @verified 2026-11-10：D2c 已收进 main（rebase + 快进，无 merge 提交），
             main 源码 == 已装 jar 的源码。[xshape] 诊断已入库；MAX_DT 已回 1/60。
             PyCharm 2025.2 装的是**上游 0.6.0**，用于对比，不是本地版。
             git tag 停在 v0.9.127 —— **不要用 tag 判断已装版本**。
```

**同时在这一行上方加一行注释，钉住契约**（这是为了不出现第三次破契约，见 §0.3）：

```
⚠️ 下面这三行的格式被 VDocCheck 守着，改文案可以，改格式会当场红：
   「版本 v<x.y.z>」(D-1) / 「探针 <N> 个 V*」(D-2) / 不得出现 7~40 位十六进制串 (D-3)
   对应断言：tools/settings-probe/VDocCheck.java:76-110
```

还要顺手改掉 §二 里这两处已经过期的话：

- 「本轮 D2c **将装** 0.9.153-xshape」→ 已装，改成完成态。
- 工作区行：改成 2026-11-10 实测（main 已含 D2c；worktree 8 个；清单见
  `docs/sessions/2026-11-10-cleanup/REPORT.md` §4）。**仍然保留「不要 reset / checkout / clean」那句。**

> `CLAUDE.md` 执行摘要里「现状（版本 / trailSize / A-E 状态）→ `docs/CURRENT-STATE-2026-11-04.md`」
> 这一行也要改：指向 `CLAUDE.md` §二（因为 §5.3.4 要把那份降级成历史快照）。

#### 5.3.3 `START-HERE.md` 与 `docs/NEXT-STEPS.md`

**保留**版本号与探针数（它们是 D-1/D-2 的契约），只把值改对：

| 文件 | 必须满足的正则 | 改成 |
|---|---|---|
| `START-HERE.md:3` | `版本：v(\d+\.\d+\.\d+)` | `> **版本：v0.9.153**（0.9.153-xshape · 最后更新：2026-11-10）` |
| `START-HERE.md:21` | `[（(](\d+)\s*个\s*V\*\.java[）)]` | 保持 `（123 个 V*.java）`（数字核实后不变就不动） |
| `docs/NEXT-STEPS.md:19` | `\|\s*版本\s*\|\s*\*\*v(\d+\.\d+\.\d+)\*\*` | `\| 版本 \| **v0.9.153**（0.9.153-xshape；…） \|` |
| `docs/NEXT-STEPS.md:20` | `\|\s*探针文件\s*\|\s*\*\*(\d+)\s*个` | 保持 `**123 个` |

**另外**：这两份里除了上面那几行契约行，其他**重复声明的状态**（`START-HERE.md` 自称
「本项目唯一的状态入口」、`NEXT-STEPS.md` §一「当前硬状态（2026-11-02 实测）」整节里的
dist jar / 探针基线 / D0 门禁等）要改成一句指向：

> 状态真值见 `CLAUDE.md` §二。本表只保留 `VDocCheck` D-1/D-2 要求的版本号与探针数两行，
> 其余数字不在此维护（防漂移）。

`NEXT-STEPS.md` 那张表里**过期且没人守**的行（`探针基线` 写着「121 个注册探针 ALL PASS」，
实际是 122）：要么改成实测值，要么删行并指向 `CLAUDE.md` §二。
**两种都行，在 REPORT §3 写明选了哪种及理由。**

> ⚠️ `START-HERE.md` 自称「唯一状态入口」，`CLAUDE.md` §二 也自称「用这组数字判断一切」——
> 这本身就是一处矛盾。本轮统一为：**`CLAUDE.md` §二 是唯一真值**，`START-HERE.md` 是导航页。
> 改 `START-HERE.md` 开头那句自我定位。

#### 5.3.4 `docs/CURRENT-STATE-2026-11-04.md`（没人守，降级）

它的文件名就带日期（2026-11-04），内容停在 `0.9.138-a1`，而 `CLAUDE.md` 还在让人「先读它」。

处置：**保留文件（历史快照，不删）**，在页首加一个显眼的横幅：

```
> ⚠️ @stale 2026-11-10 —— 这份是 2026-11-04 的历史快照，**不是现状**。
> 当前状态（版本 / 探针数 / 工作区 / main）一律看 `CLAUDE.md` §二。
> 本文保留用于追溯 0.9.131~0.9.138 期间的 A–E 状态与 trailSize 讨论。
```

并把 `CLAUDE.md` 里指向它的那一行改掉（§5.3.2 末尾已说）。
**不要删除它、不要移进 archive**（`CLAUDE.md` §九 的「历史留痕」清单没包含它，移动属于范围外）。

#### 5.3.5 做完立刻复跑门禁

改完这五份文档后，**立刻**跑一次 §7.1，日志落到 `build/cleanup-gate-docs.log`，
确认 `VDocCheck` 四条全绿。**不要攒到最后一起跑** —— 攒着跑的话，一旦红了分不清是哪一步弄的。

### 5.4 第四步：`docs/INDEX.md`（T3）

HANDOFF §6.3 给了「补全 / 删除」二选一。**决策会话已决定：补全，不删。**

理由（写进 REPORT §3）：20 个会话目录里藏着每一轮的结论（含 D2a/D2c 两份关键 REPORT），
没有索引就只能靠目录名猜；而 `CLAUDE.md` §九 的「全部文档索引」入口指向它，删了会断链。
这属于文档结构决策，不是观感决策，按 `docs/WORK-DISCIPLINE.md` 四-L 不需要问用户。

要做三件事：

1. **修正页首计数**。现在写「191 个 git 跟踪的 md」「`docs/sessions/` 1」，实测是
   **217** 和 **26**。用 §7.5 的命令重量后写实测值，**并把量法命令直接写进文档**，例如：

   ```
   > 计数口径（写之前先跑，不要手抄上一版）：
   > `git ls-files '*.md' | wc -l`（总数）
   > `git ls-files 'docs/archive/*.md' | wc -l`（归档）
   > `git ls-files 'docs/sessions/*.md' | wc -l`（会话）
   ```

   > 为什么要把命令写进文档：`CLAUDE.md` 陷阱 12「文档会撒谎」+ §十一 的三次翻车，
   > 根因都是「手抄了上一个数字」。把量法钉在数字旁边，下一个会话就没有手抄的借口。

2. **新增「会话记录」一节**，按日期**倒序**列出全部会话目录，每行给：目录名、一句话结论、完整性标记
   （`PROMPT+REPORT` / 仅 `REPORT` / 仅 `PROMPT` / 空）。**一句话结论要你自己读该 REPORT 的 §1 写**，
   不许编。读不出来就写「结论未提取（REPORT §1 缺）」。

3. 在该节开头写明一条规则：**新会话建目录时必须同时在此登记**，否则索引又会漂。

### 5.5 第五步：四份清单（T4）

#### 5.5.1 空目录（**唯一授权的删除动作**）

`docs/sessions/2026-11-05-cross-line-density` 实测：

```bash
$ git ls-files docs/sessions/2026-11-05-cross-line-density | wc -l
0
$ ls -a docs/sessions/2026-11-05-cross-line-density
.  ..
```

→ 它**完全没有被 git 跟踪**（git 不跟踪空目录），是纯本地磁盘残留，删除**零信息损失、零 git 影响**。

**授权**：删除这一个目录。但必须先在 REPORT §4 贴上上面两条命令的**原始输出**作为「它确实是空的」的证据，
再执行删除，并在 REPORT §3 记录。**除此之外不许删任何目录或文件。**

#### 5.5.2 会话完整性清单（只列）

合并 D2c 后重新扫一遍全部会话目录，出一张表：目录名 / 有无 PROMPT / 有无 REPORT / 文件数 / 判断。

决策会话 2026-11-10 的预扫结果（**供你对照，不要照抄，合并后会变**）：

- `PROMPT+REPORT` 齐全：`2026-11-05-cross-shape-experiment`、`2026-11-06-a-like-hard-snap`、
  `2026-11-06-multicursor-branch-diag`、`2026-11-06-release-0.9.138`、`2026-11-09-delete-lag`
  （合并后 `2026-11-09-cross-shape-arch` 也会齐全）
- 只有 `PROMPT`：`2026-11-09-breakband-maxdt`（**正常** —— 它顶部已标「已作废」，不会有 REPORT）
- 只有 `REPORT`：10 个（`2026-11-06-a1-visual-line`、`2026-11-07-a-like-vs-parity`、
  `2026-11-07-cadence-ca`、`2026-11-07-cadence`、`2026-11-08-c2-leading-snap`、`2026-11-08-fixed-dt`、
  `2026-11-08-focus-snap-consume`、`2026-11-08-focus-snap`、`2026-11-08-leading-snap`、
  `2026-11-08-revert-fixed-step`）
- 都没有：`2026-11-05-cross-line-density`（空，§5.5.1 删）、
  `2026-11-05-doc-handoff`（只有一份 `HANDOFF-TO-DECISION.md`）

**只列清单、只在 INDEX 里标注完整性。不许为了「补齐」去补写任何 PROMPT 或 REPORT** ——
那会是凭想象编造历史，比缺失更糟。

#### 5.5.3 旧会话归档候选清单（**只列，一个都不许动**）

HANDOFF §6.5 要求出清单给用户逐条确认，再移到 `docs/archive/sessions/`。
按「结论已被后续轮次取代、且不再被任何活跃文档引用」给出候选，每行必须有：

| 列 | 内容 |
|---|---|
| 目录 | 会话目录名 |
| 日期 | 目录名里的日期 |
| 一句话结论 | 从该 REPORT §1 摘 |
| 是否被引用 | `grep -rn "<目录名>" CLAUDE.md START-HERE.md docs/*.md plans/*.md` 的命中数 |
| 建议 | `可归档（结论已被 <哪一轮> 取代、零引用）` / `保留（<谁>还在引用）` |

**本轮到此为止。移动需要用户逐条确认后另开一轮。**

#### 5.5.4 worktree 清单（**只列，一个都不许删**）

合并 D2c 后重新量（合并会改变计数）。决策会话 2026-11-10 实测的 8 个：

| 路径 | 分支 / HEAD | 备注 |
|---|---|---|
| `D:/deepseekwork/neovim-cursor-pr` | `main` | 主工作区 |
| `D:/deepseekwork/_wt_base` | detached `e3f61e6` | HANDOFF 记 301/0（无独有提交） |
| `D:/deepseekwork/nc-upstream-pr` | `fix/wakeup-reset-lastnanos` @ `b92d6e7` | HANDOFF 记 364/**2** → 有未并回提交 |
| `.claude/worktrees/a-like-parity-1eb6f8` | detached `ec83390` | HANDOFF 记 20/0 |
| `.claude/worktrees/a-like-visible-7dae07` | detached `ec83390` | HANDOFF 记 20/0 |
| `.claude/worktrees/cross-shape-diag` | `fix/cross-shape-diag` | 合并后应变成 0 独有 |
| `.claude/worktrees/delete-lag-diag` | `fix/delete-lag-diag` @ `cf29be5` | 已并回 main，0 独有 |
| `.claude/worktrees/framepace-p0p1-e83172` | detached `3ea2e90` | HANDOFF 记 6/**1** → `targetFps 120` 档，P15 暂挂 |

每行给：路径 / 分支或 detached HEAD / `git rev-list --left-right --count main...<HEAD>` 的两个数 /
领先 main 的提交标题（没有写「无」）/ 建议（`可删（0 独有提交）` / `保留（有未并回提交：<标题>）` /
`保留（P15 暂挂）`）。

**一个都不许删。** 用户在 HANDOFF §7 明确列为禁止项。删除由用户逐条确认后另开一轮。

> 注意 `cross-shape-diag` 这个 worktree：rebase 是在它里面做的，所以它的 HEAD 会变成新 hash。
> 合并后它应该是 `0 0`。**但它不能在本轮删** —— 它是本轮 rebase 的现场，留着便于复核。

#### 5.5.5 `fork/main` 的 2 个远程提交（只记录）

```bash
$ git rev-list --left-right --count fork/main...main
2	22
$ git log --oneline main..fork/main
56d39a5 docs: 记录 README 上游关系返工
84dffaf docs: README 补充与上游的关系
```

远程有 2 个本地没有的提交（都是 README 文档），本地有 22 个未 push。

**本轮只记录进 REPORT §5，不处理。** 把它们拉进来需要对 `main` 做 merge 或 rebase，
那会改写本地 main 的历史 —— 超出「文档整理」的授权范围，而且 §3 禁止 push。
**在 REPORT §5 里写明这是一个需要用户决定的遗留项**（是否把远程这 2 个 README 提交并回本地）。

### 5.6 第六步：收尾

1. 跑 §7.1 全量门禁 + D0，日志落 `build/cleanup-gate-after.log`，确认 `ALL PASS` + `D0_EXIT=0`。
2. 写 REPORT（§10）。
3. **本地提交**，分两个提交（不要混成一个；D2c 那 7 个提交由 ff 自动带入，不需要额外提交）：
   - `docs: 统一状态源到 CLAUDE.md §二 并修复 VDocCheck D-1 契约`
   - `docs: INDEX 补全会话索引 + 四份清理清单（只列不删）`
4. **不 push。**

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | `main` 含 D2c 全部 7 个提交 | `git rev-list --left-right --count main...fix/cross-shape-diag` → `0 0` |
| AC-2 | **本轮没有产生 merge 提交** | `git log --merges --oneline -5` 不含本轮提交；rebase 零冲突 |
| AC-3 | D2c REPORT 在 main 上 | `git ls-files docs/sessions/2026-11-09-cross-shape-arch/` → PROMPT + REPORT 两行 |
| AC-4 | `VDocCheck` **四条全绿**（含 D-1） | §7.1 日志里 `VDocCheck` 的 PASS/FAIL 行 |
| AC-5 | 三处版本号一致且等于 `v0.9.153` | §7.6 自查，三份文档各取到 `0.9.153` |
| AC-6 | 三处探针数一致且等于磁盘实测 | §7.3 + §7.6 |
| AC-7 | `docs/CURRENT-STATE-2026-11-04.md` 已加 `@stale` 横幅；`CLAUDE.md` 不再把它当现状入口 | 读文件 |
| AC-8 | `docs/INDEX.md` 列出全部会话目录（含完整性标记），页首计数等于实测且写了量法命令 | 读文件 + §7.5 |
| AC-9 | 空目录 `2026-11-05-cross-line-density` 已删，且 REPORT 贴了「它是空的」的原始输出 | `ls docs/sessions/` + REPORT §4 |
| AC-10 | 会话完整性清单齐全（每个目录一行） | REPORT §4 |
| AC-11 | 旧会话归档候选清单齐全，每行有「是否被引用」的 grep 命中数与建议，**且未移动任何文件** | REPORT §4 + `git status` |
| AC-12 | worktree 清单齐全（8 行），每行有两个数与建议，**且一个都没删** | REPORT §4 + `git worktree list` |
| AC-13 | 门禁 `V-PROBES RESULT: ALL PASS`、`GATE_EXIT=0`、`D0_EXIT=0`（合并前 / 文档改完 / 收尾，共三次） | §7.1 三份日志 |
| AC-14 | 未改 §4 禁区里任何文件 | `git diff 6fdd7a7..HEAD --name-only` 逐行核对，只应出现 §4 白名单 + D2c 带入的文件 |
| AC-15 | 三份被守文档里**没有**写死的 commit hash（D-3） | `VDocCheck` D-3 绿 |
| AC-16 | REPORT §5 记录了 `fork/main` 的 2 个远程提交为待用户决定的遗留项 | 读 REPORT |
| AC-17 | **零行为改动**：没动 §3 列的任何常量 / 判据 / 调度 / 形状 / 探针断言 | 见下方注 |

> **AC-17 怎么验**：rebase 后 `src` / `tools` 下的改动**全部**应该来自 D2c 的 7 个提交，
> 你自己这一轮不应有任何新增。证明办法：记下 ff 完成时的 main hash（设为 `<M>`），
> 然后 `git diff <M>..HEAD -- src tools` **必须为空**。把这条命令和输出贴进 REPORT §4。

---

## 7. 必跑命令（可直接粘贴）

### 7.1 全量门禁 + D0（**不许并发跑两次**）

```bash
R="D:/deepseekwork/neovim-cursor-pr"
LOG=cleanup-gate-before.log    # 另两次改成 cleanup-gate-docs.log / cleanup-gate-after.log
git -C "$R" branch --show-current
git -C "$R" log -1 --oneline
pwsh -NoProfile -ExecutionPolicy Bypass -File "$R/tools/settings-probe/build-v-probes.ps1" -Repo "$R" > "$R/build/$LOG" 2>&1
G=$?; grep -E 'V-PROBES RESULT|FAIL|VDocCheck' "$R/build/$LOG"; printf 'GATE_EXIT=%s\n' "$G"
git -C "$R" diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java; printf 'D0_EXIT=%s\n' "$?"
```

> **不要并发跑两次** —— 两份门禁共用 `build\v2-probe\classes`，编译那步会先删目录，
> 另一份正在加载探针主类时会 `ClassNotFoundException`，失败数暴涨，看起来像巨大回归。
> 这是假象（`CLAUDE.md` 陷阱 4 / 纪律四-G-2）。
> 平台 jar 目录按 `CLAUDE.md` §三 是 `D:\deepseekwork\_idea-anim\idea-libs`，脚本默认就对，
> **先不要带 `-Libs`**；若报找不到平台类再试，并把实际生效的写进 REPORT §4。

### 7.2 合并与基线核对

```bash
cd /d/deepseekwork/neovim-cursor-pr
git status --porcelain
git rev-list --left-right --count main...fix/cross-shape-diag
git log --oneline fix/cross-shape-diag..main
git branch -r --contains fix/cross-shape-diag
git log --merges --oneline -5
git worktree list
git rev-list --left-right --count fork/main...main
```

### 7.3 探针计数（**这是唯一正确的口径**）

```bash
cd /d/deepseekwork/neovim-cursor-pr
printf 'V*.java  = %s\n' "$(ls tools/settings-probe/V*.java | wc -l)"
printf '*.java   = %s\n' "$(ls tools/settings-probe/*.java | wc -l)"
printf 'src java = %s\n' "$(find src/main/java -name '*.java' | wc -l)"
# 注册探针：只数 $mains 数组（95..381 行）里非注释行的条目并去重。
# 第 379 行另有 $informational = @('VOrder','VOrtho','VRegr2')，这三个已在 $mains 里，
# 不去重会多算 3 个（数成 125）。
printf '注册探针 = %s\n' "$(sed -n '95,381p' tools/settings-probe/build-v-probes.ps1 \
  | grep -vE '^\s*#' | grep -oE "'V[A-Za-z0-9_]+'" | sort -u | wc -l)"
```

> 更可靠的交叉验证：门禁日志里每个探针都有一行 `V<名字>  exit=…  PASS=…  FAIL=…`，
> 数那些行 == 实际跑了多少个注册探针。**REPORT §4 要把两种口径的数字都贴出来**，
> 对不上就说明 `$mains` 里有登记了但没跑的，那是真问题，写进 REPORT §5。

### 7.4 已装版本核对

```bash
unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
```

> **不要用文件名判断版本**（恒为 `jetbrains-neovide-cursor-0.9.8.jar`，是加载机制要求）。

### 7.5 文档计数（INDEX.md 要用）

```bash
cd /d/deepseekwork/neovim-cursor-pr
printf 'tracked md total = %s\n' "$(git ls-files '*.md' | wc -l)"
printf '  docs/archive   = %s\n' "$(git ls-files 'docs/archive/*.md' | wc -l)"
printf '  docs/sessions  = %s\n' "$(git ls-files 'docs/sessions/*.md' | wc -l)"
printf '  docs/design    = %s\n' "$(git ls-files 'docs/design/*.md' | wc -l)"
printf '  plans/         = %s\n' "$(git ls-files 'plans/*.md' | wc -l)"
printf '  build/         = %s\n' "$(git ls-files 'build/*.md' | wc -l)"
printf 'session dirs     = %s\n' "$(ls -d docs/sessions/*/ | wc -l)"
```

> 注意 git 的 pathspec glob **跨目录分隔符也能匹配**，所以 `git ls-files 'docs/*.md'` 会把
> `docs/**` 全部算上（实测 183，不是顶层的 23）。要顶层数就用 `ls docs/*.md | wc -l`。
> 决策会话就在这里差点写错数字，所以把坑写在这。

### 7.6 三处契约行自查（改完文档后、跑门禁前先自查一遍）

```bash
cd /d/deepseekwork/neovim-cursor-pr
echo "--- D-1 ---"
grep -oE "^版本[[:space:]]+v[0-9]+\.[0-9]+\.[0-9]+" CLAUDE.md
grep -oE "版本：v[0-9]+\.[0-9]+\.[0-9]+" START-HERE.md
grep -oE "\|[[:space:]]*版本[[:space:]]*\|[[:space:]]*\*\*v[0-9]+\.[0-9]+\.[0-9]+\*\*" docs/NEXT-STEPS.md
echo "--- D-2 ---"
grep -oE "^探针[[:space:]]+[0-9]+[[:space:]]*个[[:space:]]*V\*" CLAUDE.md
grep -oE "[（(][0-9]+[[:space:]]*个[[:space:]]*V\*\.java[）)]" START-HERE.md
grep -oE "\|[[:space:]]*探针文件[[:space:]]*\|[[:space:]]*\*\*[0-9]+[[:space:]]*个" docs/NEXT-STEPS.md
```

**六条必须都有输出，且 D-1 三条的版本号相同、D-2 三条的数字相同且等于 §7.3 的实测。**
任何一条空输出 = 正则取不到 = 门禁会红。

---

## 8. 禁止事项

1. 不改 §3 非目标里的任何一项；不改 §4 禁区里的任何文件。
2. **不改任何既有探针的断言方向**，包括 `VDocCheck`。本轮是改文档迎合探针，不是反过来。
3. **不 `--force`、不 `-X ours/theirs`、不真实 merge**。rebase 冲突 → `--abort` + 停下报告。
4. 不并发跑门禁。
5. 不吞退出码；不写未核实的数字；算不出就写「未验证」并说明缺什么。
6. 不 push、不建 PR、不删 worktree、不删分支。
7. 不删 / 不移动任何文档，唯一例外是 §5.5.1 那一个可证明为空的未跟踪目录（且必须先贴证据）。
8. 不动 `docs/archive/`。
9. **不为了「补齐会话」而编写任何 PROMPT 或 REPORT**。缺就标缺。
10. 不打包、不装 jar、不改用户配置（`alwaysHighFps` 等一个都不许替用户改）。
11. 不在三份被守文档里写死 commit hash（D-3）。
12. 不静默吞异常；`build/` 下不新增一次性脚本。
13. 不替用户判定观感、不替用户选形状方案。

---

## 9. 分支与版本

- 全部工作在主仓库 `D:\deepseekwork\neovim-cursor-pr` 的 `main` 上做。
- **唯一的例外**：§5.2 的 `git rebase main` 必须在
  `D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\cross-shape-diag` 里执行
  （那个分支被该 worktree 占用，主仓库 checkout 不了它）。
- **不开新 worktree、不建新分支**（本轮零代码改动，没有隔离的必要）。
- **不打新版本号**：已装 `0.9.153-xshape` 与合并后的 main 源码一致。
- 本地提交（§5.6 第 3 条，两个提交）；**不 push**。

---

## 10. 报告要求

写到 `docs/sessions/2026-11-10-cleanup/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` §四 模板
（§1 结论 / §2 根因 / §3 改动清单 / §4 证据 / §5 未验证遗留 / §6 阻塞与偏离 / §7 验收记录）。
额外必须满足：

1. **§1 结论**：T1~T4 各自达成与否，一行一条。
2. **§2 根因**：只写「状态文档为什么会漂到这个程度」——
   至少要点出 `11410ca` 重写 §二 时丢掉 `v` 前缀（§0.3），以及
   `CURRENT-STATE` / `INDEX` 两份没人守所以漂了 3 个大版本。
   **不要在这里写形状或 recovery 的根因**，那不是本轮的事。
3. **§3 改动清单**：逐文件写「改了什么 + 为什么」。
   必须写明 §5.3.3 里 `NEXT-STEPS.md` 过期行你选了「改实测值」还是「删行指向」及理由。
4. **§4 证据**（逐项都要原始输出，不许只写结论）：
   - 三次门禁的 `V-PROBES RESULT` / `GATE_EXIT` / `D0_EXIT`，以及 `VDocCheck` 四条的 PASS/FAIL + detail；
   - rebase 前的 7 个旧 hash + rebase 后的 7 个新 hash；
   - `git log --merges` 的输出（证明无 merge 提交）；
   - 探针计数两种口径（§7.3）；
   - §7.6 六条自查的输出；
   - 已装版本（§7.4）；
   - 空目录的两条证据命令输出；
   - AC-17 那条 `git diff <M>..HEAD -- src tools` 为空的输出；
   - 四份清单（会话完整性 / 归档候选 / worktree 8 行 / `fork/main` 2 个提交）。
5. **§5 未验证 / 遗留**，至少包含：
   - `fork/main` 的 2 个 README 提交未并回，**需要用户决定**（§5.5.5）；
   - 旧会话归档清单待用户逐条确认后才能移动；
   - worktree 删除清单待用户逐条确认；
   - **现象 A（断带 /「飞出去斜拉」）与现象 B（切窗口 Enter 卡顿）本轮均未修**，
     并写明下一轮要带给用户的那个问题：**形状方案需要用户给参考形状**
     （D2c REPORT §4.5 的方案二 / 方案三都要它，方案一与前置 D 只治罕见异常）；
   - 本轮没有做实机验收（零行为改动，无需装 jar）；
   - §0.3 那条教训（同一个 `VDocCheck` 契约破了两次，都是重写状态块时顺手改了行格式）。
6. **§6 阻塞与偏离**：任何没按本 PROMPT 做的点逐条写原因；没有就写「无」。
   §0.1 / §0.2 这两处对 HANDOFF 的订正**不算偏离**（它们是本 PROMPT 的一部分），不用写在这。
7. **§7 验收记录**：AC-1~AC-17 一行一条，留空给用户填。

---

## 11. 停止线

AC-1~AC-17 全部达成 + 三次门禁通过 + REPORT 写完 + 两个本地提交落地后**停止**。

**不做**：形状方案、recovery/focus 修复、任何行为改动、push、删 worktree、移动文档。
等用户看完 REPORT 的四份清单和「需要参考形状」那条，再定下一轮。
