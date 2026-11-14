# REPORT · 2026-11-14 · 核心代码注释真实性修正（零行为变更）

> 状态：待用户验收
> 提交：本轮 comments-only 提交（hash 见 `git log -1`，不写死）
> 分支：`main`
> 起点：`f200516`；生产代码与探针相对基线 `907b1bb` 零 diff（开工前实测）
> 类型：comments-only refactor；`behavior_change: none`

---

## 1. 结论

PROMPT §5 的 C-01…C-07 与 §6 的 C-08/C-09 已全部按当前代码与真上游 1.0.1 修正，另按 §7 修正 `focusSnap` 字段注释。**未改任何可执行代码、常量、字段、方法、import、注解、探针、构建、安装脚本或 UI**。

关键验收：

- 6 个允许 Java 文件剥离注释后与基线 `907b1bb` **逐 token 完全一致** → `ALL_CODE_EQUIVALENT`；
- D0 = 0（`NeovideConfig.java` 零 diff）；
- 探针相对 `907b1bb` 零 diff；
- 全量门禁 **`V-PROBES RESULT: FAILED（2 个探针未通过）`**，失败项是既有的 `VSleep` / `VSleep2`，与 PROMPT §1 记录一致，**无新增红**；未改探针、未写成 ALL PASS；
- 未安装、未打包、未 push、未建 PR。
- 只读审查初审的 1 个 HIGH、2 个 MEDIUM、6 个 LOW 已按证据逐条处理（§5），处理后重新验证仍为 `ALL_CODE_EQUIVALENT`。

---

## 2. 根因 / 背景（为什么注释会失真）

1. **上游血缘混淆**：项目里同时存在「fork 上游 0.6.0」「用户手工改过的 VS Code 版 1.0.1」「本项目 0.9.x」三套行为。旧注释把本项目的跨行三档策略写成「忠实还原 VS Code 原版 1.0.1」，并引用了 1.0.1 早期版本的行号（`:149-173`），而 1.0.1 当前文件里 `Corner.jump()` 在 `:225-267`。
2. **功能回退又重接**：`leadingSnap` 在 2026-11-01 回退时类注释写「实现已删除，只保留设置页开关（不影响任何行为）」；2026-11-08 行为层重新接线后，类注释与 `jump()` javadoc 没有同步，仍在说短跳「不做任何前缘吸附」。
3. **已废弃设计留在注释里**：recovery 分支的「分步推进 / 62 步」是版本 C（0.7.3）的实现，`tick()` 现为一次选 dt（8ms 或 rawDt），但常量 javadoc 仍按旧设计描述。
4. **单机观测被写成跨环境常量**：Windows/JDK 某次实测的 15.6ms sleep 粒度被写成「就是 15.6ms」，与 `VSleep`/`VSleep2` 自身「结果依赖 JDK/系统环境」的说明冲突。

---

## 3. 逐项修正（原注释 → 当前事实 → 证据）

### C-01 · `TrailCorner.jump()` 的上游归属与公式

| 项 | 内容 |
|---|---|
| 原注释 | 「本方法的时长分配已按 VS Code 原版 `Corner.jump()`（第 149-173 行）对齐」，并把跨行三档写成该原版公式；称 `trailFactors` 四档系数「是本插件早期自创的」 |
| 当前事实 | ① 当前有三条策略：短跳 `shortAnimationLength × trailFactors[rank]`（可选 leadingSnap 20ms）；A-like `crossShapeExperiment` 四档 + 前缘 20ms；实验关时跨行三档 `leading/(leading+trailing)/2/trailing`。② 真上游 1.0.1 的 `Corner.jump()` 在 `:225-267`，短跳与跨行只切 `baseTime`（0.11 / 0.1），都乘固定系数 `{1.0,.72,.42,.22}`；`useHardSnap` 默认开，命中时取 20ms。③ 真上游没有跨行三档、没有 `trailSize`；`trailFactors` 也不是凭空自创，而是本项目把真上游的固定四档改成由 `slopeTicks/stretchRatioK/typingSmoothness` 派生 |
| 证据 | 真上游 `neovide-cursor.js:225-267`（Read 实读）；`docs/upstream/BEHAVIOR.md` §2 与「关键源码事实」；`docs/upstream/DEVIATIONS.md` D-01/D-03/D-09；`NeovideCursorSettings.deriveTrailFactors`（`:552-691`） |
| 改法 | javadoc 开头改为当前三条策略，历史来源单列，链接 `docs/upstream/BEHAVIOR.md` 与 `DEVIATIONS.md`；公式未改 |

### C-02 · 分支判据的「本版已修复」并未实现

| 项 | 内容 |
|---|---|
| 原注释 | 「【缺陷 2 —— 审计确认，本版修复】……修复：判据不再直接用累计字符数，而是看是否沿同一方向持续推进」 |
| 当前事实 | 生产主路径是 `SpringTrail.semanticCharsMoved()`：同一屏幕视觉行 → `0`，视觉行变化 → `Integer.MAX_VALUE`（A1，2026-11-06）。`TrailCorner.jump()` 再用 `Math.abs(deltaYpx) <= height * 0.5` 与 `charsMoved <= typingMaxChars` 组合判定。注释里的「同一方向持续推进」替代判据**未实现** |
| 证据 | `SpringTrail.java:151-155`；`CaretAnimator.java:2741-2743`；`TrailCorner.java` 的 `charsMoved >= 0` 分支（当前源码） |
| 改法 | 标题改为「历史问题；修法未落地」，正文写清当前主路径与兜底路径；同步 `charsMoved` 字段 javadoc（主路径不是 `getOffset()` 差值，由 `SpringTrail.applyCharsMoved` 写入） |

### C-03 · 短跳四档系数不是本项目独创

| 项 | 内容 |
|---|---|
| 原注释 | 「原版短跳分支给四角【同一个】时长（min(animationLength, shortAnimationLength)）」 |
| 当前事实 | 真上游 1.0.1 短跳同样乘 `factors[rank]`（`baseTime = shortAnimationLength`，系数 `{1.0,.72,.42,.22}`；hardSnap 命中时 20ms）。本项目差异是系数由 `slopeTicks/stretchRatioK/typingSmoothness` 派生，并可选 `leadingSnap`。旧注释里的「40ms、80/72/40/24ms」来自已废弃的系数档，已一并更正 |
| 证据 | 真上游 `neovide-cursor.js:43-51, 225-267`；`deriveTrailFactors` 当前实现 |
| 改法 | 保留用户实测反馈，标为「本项目早期实现」；补真上游事实与当前派生来源 |

### C-04 · 速度复位不是「原版无条件 reset」

| 项 | 内容 |
|---|---|
| 原注释 | 「这不是偏离原版：原版 JS 的 Corner.jump() 结尾是【无条件】reset」 |
| 当前事实 | 真上游 1.0.1 是 `if (len > animationResetThreshold(0.075)) { ax.reset(); ay.reset(); }`。本项目非实验短跳/默认跨行恒复位，是 0.9.88 修「同行删除先停顿」的**产品/缺陷修正选择**；A-like 实验路径按 0.075 阈值复位 |
| 证据 | 真上游 `neovide-cursor.js:57, 262-266`；`TrailCorner.java` 的 `resetVelocity` 分支与 `A_LIKE_VELOCITY_RESET_THRESHOLD` |
| 改法 | 明确「恒复位不是真上游无条件行为」，保留 0.9.88 的历史理由；代码未改 |

### C-05 · 短跳分支存在 `leadingSnap` 前缘策略

| 项 | 内容 |
|---|---|
| 原注释 | 「短跳分支不做任何前缘吸附」；类注释「实现已删除，只保留设置页开关（不影响任何行为）」；「单行短跳分支不读该开关、不读对齐度、不读这里的任何常量」 |
| 当前事实 | 短跳且 `leadingSnap=true` 且为 rank 最高的两个角时，固定 `A_LIKE_LEADING_ANIMATION_LENGTH = 0.02`（20ms）；其余角按 `shortAnimationLength × trailFactors`。类注释的「不影响任何行为」已与 2026-11-08 重新接线矛盾。短跳**不读** `crossShapeExperiment`、不读对齐度，但**读** `leadingSnap` 与该 20ms 常量 |
| 证据 | `TrailCorner.java` 短跳分支 `if (leadingSnap && rank >= config.trailFactors.length - 2)`；`VLeadingSnap` 16/16 PASS（门禁实测） |
| 改法 | `jump()` javadoc 写「默认按 rank × factors；开启时前缘两角 20ms」，旧「SpringTrail 在 jump 后改写」保留为历史；类注释同步为 current + 历史两段 |

> 说明：类注释的 leadingSnap 失真与 C-05 是同一主题、同一行为的直接矛盾，按「注释真实性」目标一并修正，未扩大范围到其他类注释。

### C-06 · 计时器精度不是跨环境绝对常量

| 项 | 内容 |
|---|---|
| 原注释 | 「Timer 在 Windows 上就是 15.6ms」「设 5ms 和设 8ms，实际都睡到 15.6ms」「根源在于它内部走 Object.wait」；`RenderScheduler` 类注释「后者在 Windows 上精度只有 15.6ms」 |
| 当前事实 | 这些是**特定机器 / JDK / 时段的实测**，不构成跨环境保证。`VSleep` / `VSleep2` 自身说明结果依赖环境；近期两次门禁观测到部分档位被抬高、机制未查明，历史记录里也有 1ms 档结果。「Object.wait 导致」是当时的推断，未在其它环境复核。当前设计选择仍是「后台线程 sleep + `invokeLater`」；真实调度/绘制频率待 UI 调查 |
| 证据 | `docs/archive/reports/VERSION-0.9.126.md:155`（Timer 8ms 被钉在 15.61ms）；`docs/archive/design/MEASURED-FACTS.md` §1（sleep(1ms) 平均超时 1.71ms、sleep(8ms) 0.47ms；Timer(8ms) 0.75ms）；`docs/COMPATIBILITY.md:130`（sleep 1.56ms 精度）；`docs/archive/ARCHIVE-AUDIT-C.md:124`（把「Thread.sleep 精度 15.6ms」判为错误归因——那是 Timer 的量）；`VSleep2.java:9`（「两者都没有 15.6ms 台阶」）；门禁本次 FAILED 明细；`docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md` |
| 改法 | 三处 javadoc 改为「项目内记录互相矛盾、本轮未复核、不构成跨环境保证」，并列出来源；保留历史决策与用户反馈；未改计时器实现或探针。**审查发现初审把「sleep 15.6ms」写成「观测到」与仓库实测档案冲突（HIGH），已按证据改为「记录冲突」表述** |

### C-07 · 恢复「分步/62 步」与当前实现不符

| 项 | 内容 |
|---|---|
| 原注释 | 「≤0.5s 按 8ms 分步」「切成 ~8ms 小步推进」「步数上限约 62 步（0.5 / 0.008），单帧循环开销可忽略」「日常打字与连续操作绝不会误触发」 |
| 当前事实 | `tick()` 的 recovery 分支**一次**把本帧 dt 选为 `ACTIVE_DELAY_MS / 1000`（rawDt ≤ 0.5s）或 `rawDt`（更长停顿）；没有在该分支内循环 62 次。`RECOVERY_STEP_CAP_SECONDS` 的名字指「单帧步长的选择上界」 |
| 证据 | `CaretAnimator.tick()` 的 `if (recovery) { dt = (rawDt <= RECOVERY_STEP_CAP_SECONDS) ? ACTIVE_DELAY_MS / 1000.0 : rawDt; ... }`（当前源码） |
| 改法 | 三处 javadoc 改为「一次赋值」；删除 62 步与循环开销说法；把绝对承诺改为可测条件（rawDt 分布，本轮未测） |

### C-08 · 失效的上游行号（`DampedSpring`）

| 项 | 内容 |
|---|---|
| 原注释 | 「移植自 … `DampedSpringAnimation` 类（原文件第 73-101 行）」 |
| 当前事实 | 用户指定的真上游 1.0.1 中，`DampedSpringAnimation` 在 `:145-177`；公式与真上游逐行等价，差异只有 NaN 守卫与探针访问器 |
| 证据 | 真上游 `neovide-cursor.js:145-177`（Read 实读）；`docs/upstream/BEHAVIOR.md` §3；`DEVIATIONS.md` D-13 |
| 改法 | 改为按类名/方法名引用 + 当前 1.0.1 刻度 `:145-177` + 链接两份上游文档；实现未改 |

### C-09 · `jump` 的调用频率

| 项 | 内容 |
|---|---|
| 原注释 | 「四角每帧都会 jump」 |
| 当前事实 | `SpringTrail` 只在 `jumped == true` 时 `assignRanks()` → 四角各 `jump()` 一次；连打时可能频繁触发，但不是每个显示帧必定 jump |
| 证据 | `SpringTrail.update()` 的 `if (jumped) { assignRanks(); jumped = false; }`；`assignRanks()` 对四角各调用一次 |
| 改法 | 改为「每次 jump 固定四角各调用一次；连打时可能频繁触发」 |

### §7 · `focusSnap` 字段注释

| 项 | 内容 |
|---|---|
| 原注释 | 「焦点归位状态机」 |
| 当前事实 | 2026-11-10 已删「吸附」，只保留「焦点后的强制活跃调度状态」（`FOCUS_ACTIVE_FRAMES`） |
| 证据 | `FocusSnapState` 类注释与 `MERGE-PLAN-0.9.160.md` §3 |
| 改法 | 字段注释改为「焦点后的强制活跃调度状态；吸附已删」；字段名/类名/状态机未改 |

---

## 4. 证据

### 4.1 代码等价证明（PROMPT §9.2，最重要验收）

工具：系统临时目录的 `eq_check.py`（未写入 `build/`，未新增 evidence 目录）；`python -I` 隔离运行。算法：逐字符扫描删除 `//` 与 `/*...*/` 注释，字符串/字符字面量/文本块原样保留；剩余代码按「字面量整体 + 非空白字符」切 token，逐 token 比较。

```text
src/main/java/com/github/yyyolo7a79/neovidecursor/core/DampedSpring.java: EQUAL (1147 tokens)
src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java: EQUAL (6985 tokens)
src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java: EQUAL (3765 tokens)
src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java: EQUAL (36133 tokens)
src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java: EQUAL (5101 tokens)
src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java: EQUAL (12097 tokens)
ALL_CODE_EQUIVALENT
```

### 4.2 门禁与 D0

```text
git diff --exit-code 907b1bb..main -- tools/settings-probe    -> exit 0
git diff --exit-code -- .../core/NeovideConfig.java           -> D0_EXIT=0
git diff --check                                              -> exit 0
非注释变更行检查（全部 src diff）                              -> 无（所有变更行都是注释行）
```

`git diff --stat -- src/main/java`：

```text
core/DampedSpring.java           |   8 +-
core/TrailCorner.java            | 146 +++++++++++++--------
ui/CaretAnimator.java            |  60 +++++----
ui/RenderScheduler.java          |   5 +-
4 files changed, 140 insertions(+), 79 deletions(-)
```

### 4.3 全量门禁（只跑一次，不并发）

命令：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools/settings-probe/build-v-probes.ps1 -Repo 'D:\deepseekwork\neovim-cursor-pr'
```

结果（原文）：

```text
V-PROBES RESULT: FAILED（2 个探针未通过）
VSleep                   1    2    2 === V-SLEEP 结果：PASS 2，FAIL 2 === | V-SLEEP RESULT: FAILED
VSleep2                  1    1    2 === V-SLEEP2 结果：PASS 1，FAIL 2 === | V-SLEEP2 RESULT: FAILED
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
VShapeGolden             0    5    0 === V-SHAPE-GOLDEN 结果：PASS 5，FAIL 0 === | V-SHAPE-GOLDEN RESULT: ALL PASS
```

- 124 个 V 探针参与编译；除 `VSleep` / `VSleep2` 外全部 `ALL PASS`。
- **没有新增红**；`VSleep` / `VSleep2` 是 PROMPT §1 记录的既有环境敏感失败，本轮未改探针、未强行修绿。
- 第一次门禁调用因 Git Bash 吞掉未加引号的 `-Repo` 反斜杠而未启动（路径变成 `D:deepseekwork...`）；加单引号后正常跑完。不是门禁缺陷，未重复运行两次。

---

## 5. 审查（只读 `java-reviewer`）

### 审查结论

- **diff 只含注释：是**（逐行分类 0 条非注释变更、0 条纯空行增删；剥注释后 4 个文件全部 `EQUAL`）。
- **描述是否超出证据：初审为「是」**，审查发现 1 个 HIGH、2 个 MEDIUM、6 个 LOW；本执行会话已按证据逐条处理（见下），处理后的最终状态重新通过 `ALL_CODE_EQUIVALENT`。

### 审查发现与处理

| 级别 | 发现 | 处理 |
|---|---|---|
| HIGH | `CaretAnimator` 的 `ACTIVE_DELAY_MS` 段把「Thread.sleep 15.6ms」写成「观测到」，与 `MEASURED-FACTS.md`（sleep 1.71/0.47ms 超时）、`COMPATIBILITY.md:130`、`ARCHIVE-AUDIT-C.md:124`（判定为错误归因）、`VSleep2.java:9` 冲突 | 已改为「项目内记录互相矛盾、本轮未复核」；类注释第 1 点列出两套来源，不替用户选一套 |
| MEDIUM | Timer ≈15.6ms 在 `VERSION-0.9.126.md:155` 与 `MEASURED-FACTS.md` §1.2 之间有两套冲突记录，初审只选了一套 | 已在类注释与 `RenderScheduler` 中明确「记录互相矛盾」，并列出来源 |
| MEDIUM | `TrailCorner` 的 `charsMoved` 字段 javadoc 仍说「由 CaretAnimator 每帧用 getOffset 差值给出」，与新增正文矛盾 | 已同步为 `SpringTrail.applyCharsMoved` 写入、主路径 `0 / Integer.MAX_VALUE` |
| LOW | 「README 踩坑记录」无法核验（README 无该内容） | 已删除 README 引用，只指向类注释与项目内文档 |
| LOW | 「后续帧继续按 8ms 推进」只在 `targetFps=125` 成立 | 已改为「正常活跃档帧间隔（125→8ms，144→6.94ms）」 |
| LOW | 「STEP 指…」「历史调参结果」无出处 | 已改为「常量名沿用旧实现；当前实现没有 62 步循环」，不再解释名字 |
| LOW | `DampedSpring`「差异只有 NaN 守卫与探针访问器」遗漏生产使用的访问器 | 已改为「NaN 守卫与若干访问器」并标明 `getPosition/setPosition/setAnimationLength` 由生产使用 |
| LOW | 新策略总览里 A-like 与 `leadingSnap` 两处「对齐度」不是同一个量 | 已分别标注 `crossShapeLeadingAlignment`（新目标−上一目标）与 `calculateDirectionAlignment`（新目标−当前位置） |

### 第二轮：`kimi3.1决策 (fork)` 独立复核（2026-11-14）

- **指定范围内 CRITICAL / HIGH / MEDIUM / LOW 均未发现**。
- 独立确认：diff 全部 hunk 为注释/javadoc；真上游 `neovide-cursor.js:225-267` 的短跳/跨行都乘 factors、hardSnap=20ms、reset 条件 `len > 0.075`，新注释一致；recovery 为一次选 dt（无 62 步循环）；`focusSnap` 只描述强制活跃档；计时器注释已标为历史记录、本轮未复核、不作跨环境保证；REPORT §3/§5 与代码一致。
- 复核方明确未据 §6 的范围外遗留项（`NeovideConfig` 同源失真、`BEHAVIOR.md` 弹簧行号、`DampedSpring` 旧 12ms 注释）追加要求。

---

## 6. 未验证 / 未覆盖

1. **未实机验证**：本轮 `behavior_change: none`，按 PROMPT 不需要重新体验手感；未安装、未启动 IDE。
2. **`VSleep` / `VSleep2` 失败的机制未查明**：与 PROMPT §1 一致，属既有环境敏感项，本轮未处理。
3. **真上游 1.0.1 的浏览器侧观感**：未在 VS Code 里逐场景对照；注释只引用源码事实与 `docs/upstream` 已核结论。
4. **`docs/INDEX.md` 计数行未更新**：PROMPT §4 明确「不改其他数字或旧内容」，因此只加会话登记行；`docs/sessions` 目录数与 md 数在提交后会 +1/+2，下一轮文档轮应重跑计数口径。
5. **`core/NeovideConfig.java` 里存在同源失真但本轮不能改**（D0 零 diff）：其 `trailFactors` javadoc（约 `:145-147`）仍写「原版的短跳分支给四角【同一个】时长」，与 C-03 更正的真上游事实相反；同段「本版取值 {1.0, 0.72, 0.42, 0.22}」只对应 `slopeTicks=100` 档，用户默认 `slopeTicks=0` 时运行期系数是 `{0.86, 0.86, 0.32, 0.32}`。属既有文档/注释漂移，需单独授权的任务处理。
6. **`docs/upstream/BEHAVIOR.md` §3 的代码刻度不一致**：该节标题写 `:136-146`，真上游 1.0.1 实际 `DampedSpringAnimation` 在 `:145-177`。该文件本轮只读（PROMPT 未授权），未改，记入下一轮。
7. **范围外既有注释失真（非本轮引入，未改）**：`TrailCorner.java` 约 `:529` 写「上面的单行短跳分支已经 return 掉」，实际是 `if / else if`，没有 `return`；`DampedSpring.java` 约 `:25`、`:125` 两处仍写「固定 12ms 调度 / ACTIVE_DELAY_MS 固定为 12ms」，而当前 `ACTIVE_DELAY_MS = 8`。均不在 PROMPT 清单内，留待后续授权任务。

---

## 7. 阻塞与偏离

- **无阻塞**。
- **范围说明 1**：`TrailCorner` 类注释里「leadingSnap 实现已删除、不影响行为」与 C-05 是同一行为的直接矛盾，归入 C-05 一并修正。
- **范围说明 2**：`SpringTrail.java`、`CaretTrailPanel.java` 在允许清单内，但 PROMPT 的 7+2 组清单未点名其注释问题；本轮未改，保持零 diff。
- **工具说明**：等价证明脚本放在系统临时目录（`%TEMP%\comment-audit-eq\eq_check.py`），未新增仓库 evidence 目录、未写入 `build/`；脚本内容与运行方式已在本 REPORT §4.1 记录，可复现。
- **未做**：未安装、未打包、未 push、未建 PR、未删除/移动任何文件或 worktree、未改动 4 份未跟踪历史文档。
- **非预期产物（已清理）**：第一次门禁调用因 Git Bash 吞掉未加引号的 `-Repo` 反斜杠，脚本在仓库根创建了误路径目录 `deepseekworkneovim-cursor-pr/`（含空的 `build/v2-probe/classes/` 与 1 个 1 KB 的 `fake-home/product-info.json`）。经用户 2026-11-14 明确指示「删除它」，已删除并验证不存在；删除前已列出清单，内容不是项目资产。

---

## 8. 验收记录（用户填）

- 实机环境：
- 结论：通过 / 不通过 + 现象
