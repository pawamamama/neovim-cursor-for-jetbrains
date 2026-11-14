# PROMPT · 2026-11-14 · 核心代码注释真实性修正（零行为变更）

> 状态：**已执行（2026-11-14），待用户验收**；结果见同目录 `REPORT.md`  
> 角色：执行会话；用户手动开启新的 Sonnet 会话。  
> 仓库：`D:\deepseekwork\neovim-cursor-pr`  
> 基线：`main`，当前开发/安装基线 **0.9.160**；HEAD 用 `git log -1` 实测。  
> 类型：**comments-only refactor；生产行为必须为 none。**
>
> 本文件自包含。无需回翻任何会话；不要执行其他旧 PROMPT。

---

## 0. 用户决定与角色边界

用户逐字：

> 「希望添加一轮代码注释审查但是我不敢让deepseek 审查 你来审查又太贵了」
>
> 「开始」
>
> 「写提示词了吗写完我手动新会话给他」

决策会话已做核心只读审查。本轮由你执行**已核实的注释修正**，不重新选择手感、不修动画、不重构代码。

### 开工声明

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现 → 验证 → 审查 → REPORT
已读：§三 / §四
```

先读：`D:\claudework\_templates\claude-workspace-workflow.md` §三/§四、`CLAUDE.md` §8.5、`docs/CHANGE-CONTRACT.md`、`docs/SESSION-PROTOCOL.md`、`docs/WORKFLOW.md` 和本 PROMPT。

先复述：你只改注释/javadoc 和允许的报告文档；不得改可执行语句、常量、字段、方法、import、空行格式或测试断言。

---

## 1. 已核实的起点

- 0.9.160 已 ff-only 收编 main；后续已有工程文档提交。
- 当前生产代码与探针对基线 `907b1bb` 零 diff；本轮不得改变这一事实。
- 最近一次全量门禁是 `FAILED`：`VSleep` / `VSleep2` 两项环境敏感失败，机制未查明；`VDocCheck` 4/4、`VShapeGolden` 5/5。不得将旧结果写成 ALL PASS。
- 4 个未跟踪历史文档必须原样保留：
  - `docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-COCO.md`
  - `docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-OPUS5.md`
  - `docs/sessions/2026-11-10-shape-golden/DECISION-STATE.md`
  - `docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md`

若起点有其他人的已跟踪改动，停止，不覆盖、不 mixed commit。

---

## 2. 目标

让后续 AI 阅读注释时得到**当前代码的真实规则**，并清楚区分：

- 当前行为；
- 历史尝试/撤回；
- 用户产品选择；
- 尚未实测的机制推断。

只修下表列出的内容。文风、排版、注释多少不是本轮目标。

---

## 3. 非目标（全部禁止）

1. 不改任何可执行 Java 代码、常量值、字段、方法签名、import、注解或资源；
2. 不改 `core/NeovideConfig.java`（D0）；
3. 不改 `tools/settings-probe/**`、门禁注册或断言；
4. 不改 `MAX_DT`、恢复算法、帧率、调度、焦点、分支、时长、rank、复位、绘制；
5. 不修吞字、跨行、真实 FPS；不新增探针；
6. 不改 UI、配置、预设、构建、Gradle、安装脚本；
7. 不安装/打包/启动/关闭 IDE，不修改用户 XML；
8. 不删除/移动/归档任何文件、分支、worktree；不 clean/reset；
9. 不 push、不建 PR；
10. 不做全库注释“美化”，不删除有证据的历史记录；
11. 不因修注释把 VSleep/VSleep2 改写为已通过。

---

## 4. 允许改的文件

只允许修改下列 Java 文件的**注释/javadoc**：

- `src/main/java/com/github/yyyolo7a79/neovidecursor/core/DampedSpring.java`
- `src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java`
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java`
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java`
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java`
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java`

只允许新建/修改本轮文档：

- `docs/sessions/2026-11-14-comment-audit/PROMPT.md`（状态登记）
- `docs/sessions/2026-11-14-comment-audit/REPORT.md`

`docs/INDEX.md`：只允许在会话索引中登记本轮目录与一句话结论，不改其他数字或旧内容。

清单外文件一律只读；发现必须改其他文件才能修正时，停止并报告，不扩大范围。

---

## 5. 必须修正的 7 组高风险问题

下列行号是 2026-11-14 审查刻度；先按文字和方法定位，不照抄行号。

### C-01：`TrailCorner.jump()` 的上游归属与公式

位置：`core/TrailCorner.java` 的 `jump()` javadoc（约 `:272-309`）。

当前误导：
- 把跨行三档写成“忠实还原 VS Code 原版 1.0.1”；
- 引用 `Corner.jump()` 第 149-173 行；
- 称 `trailFactors` 四档系数是本插件自创。

已核实事实：
- 用户指定真上游：`C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js`；
- 该版 `jump()` 在 `:225-267`，短跳与跨行仅切 `baseTime`，都乘 `[1.0, .72, .42, .22][rank]`；
- 当前三档 `leading/(leading+trailing)/2/trailing` 是本项目保留的另一套策略，不是该真上游的公式。

**改法**：javadoc 开头先描述当前三条策略，再单独标历史来源；真上游参照链接到 `docs/upstream/BEHAVIOR.md` 与 `DEVIATIONS.md`。不得改公式。

### C-02：分支判据的“本版已修复”并未实现

位置：`TrailCorner.java` 的“缺陷 2 / 本版修复”段（约 `:368-386`）。

当前代码：`sameLine && charsMoved <= config.typingMaxChars`；当前主路径由 `SpringTrail.semanticCharsMoved()` 给 `0/Integer.MAX_VALUE`。

**改法**：注明累计字符数是历史问题；注释中“按同一方向持续推进”的修法未落地；当前主路径为 A1 视觉行语义 + 纵向像素判据，不要声称已完成该替代判据。

### C-03：短跳四档系数不是本项目独创

位置：`TrailCorner.java` 短跳分支注释（约 `:418-437`）。

当前误导：“原版短跳分支给四角同一个时长”。

**改法**：真上游 1.0.1 短跳也使用 factors；本项目差异是读由 `slopeTicks/stretchRatioK/typingSmoothness` 派生的 `trailFactors`，并可选 `leadingSnap`。保留历史用户反馈，但不能把它写成上游事实。

### C-04：速度复位不是“原版无条件 reset”

位置：`TrailCorner.java` 的速度归零注释（约 `:580-613`）。

已核实：真上游 `jump()` 是 `if (len > animationResetThreshold) reset()`，阈值 `0.075`。本项目非实验短跳/默认跨行恒复位，A-like 按阈值复位。

**改法**：明确“恒复位是本项目刻意保留的产品/缺陷修正选择，不是真上游无条件行为”；不要撤回代码。

### C-05：短跳分支存在 `leadingSnap` 前缘策略

位置：`TrailCorner.jump()` javadoc 的“短跳分支不做任何前缘吸附”（约 `:281`）。

当前实际：短跳且 `leadingSnap=true`、rank 前缘两角时，固定 `A_LIKE_LEADING_ANIMATION_LENGTH=0.02`。

**改法**：说明默认关闭时按 rank × factors；开启时前缘两角 20ms。旧的“SpringTrail 在 jump 后改写”保留为历史，不得描述成现状。

### C-06：计时器精度不是跨环境绝对常量

位置：

- `CaretAnimator.java` 类注释约 `:60-67`；
- `CaretAnimator.java` 的 ACTIVE_DELAY_MS 历史段约 `:106-123`；
- `RenderScheduler.java` 类注释约 `:28-29`。

当前误导：Timer 在 Windows 上“就是 15.6ms”、sleep 5/8ms“实际都睡到 15.6ms”、根源固定是 Object.wait。

已核实：`VSleep`/`VSleep2` 自身说明结果依赖 JDK/系统环境；近期两次门禁观测部分档位抬高，但机制未查明；历史也有 1ms 档结果。

**改法**：把历史观测明确标为“特定机器/JDK/时段的实测，不构成跨环境保证”；线程 sleep + invokeLater 是当前设计选择，但真实调度/绘制频率待 UI 调查。不得修改计时器实现或探针。

### C-07：恢复“分步/62 步”与当前实现不符

位置：`CaretAnimator.java`：

- `physicsStepSeconds` javadoc 约 `:202-205`；
- `RECOVERY_GAP_SECONDS` javadoc 约 `:220-230`；
- `RECOVERY_STEP_CAP_SECONDS` javadoc 约 `:234-247`。

当前实际：`tick()` 的 recovery 分支**一次**把本帧 `dt` 选为 8ms（rawDt≤0.5s）或 rawDt（更长停顿）；没有在这个分支内循环 62 次。

**改法**：写“短恢复帧按单个 8ms dt 推进；长停顿一次归位”；可保留历史版本 C 的真实记录，但不得称当前分支在循环分步。删除/改写“日常打字绝不会误触发”这类无证据绝对承诺为可测条件描述。

---

## 6. 低风险修正（仅 2 组）

### C-08：失效的上游行号

`DampedSpring.java` 类注释引用真上游第 73-101 行已过期；当前 `DampedSpringAnimation` 在 `:145-177`。

**改法**：优先按类名/方法名引用，并链接 `docs/upstream/BEHAVIOR.md`；若写行号，标为当前版本 1.0.1 的刻度。公式本身已核实一致，不改实现。

### C-09：jump 的调用频率

`TrailCorner.java` 的 `ZERO_SIZE_WARNED` 注释“每次/每帧都会 jump”易误读。`SpringTrail` 只在 `jumped` 标志为 true 时 `assignRanks()` → 四角 jump。

**改法**：改为“每次 jump 固定四角各调用一次；连打可能频繁触发”，不要写成每个显示帧必定 jump。

---

## 7. 已审查但本轮不要改代码的部分

- `DampedSpring` 闭式解公式、NaN 守卫和探针访问器；
- `SpringTrail.assignRanks()` 的稳定插入排序与索引平局拆法；
- `CaretTrailPanel` 的 double 坐标、透明覆盖、辉光几何。

可修明确错误的注释，但不得借注释审查改变它们。

`CaretAnimator` 的 `focusSnap` 字段注释仍称“焦点归位状态机”：只把注释改为“焦点后的强制活跃调度状态；吸附已删”，不得改字段名、类名或状态机。

---

## 8. 实现约束

1. 每个修正段落开头优先使用 `@verified 2026-11-14`；历史段用明确“历史/曾…”表述。
2. 不给每个文件加新的顶部“最新日期强制命令”；遵循 `CLAUDE.md` §8.5 的行内标记。
3. 能读源码/真上游核实的直接改注释；无法判断的两套说法不得自行选，写 `ASK-HUMAN(...)` 并在 REPORT 列出。
4. 保留历史数据和撤回理由，但不得冒充当前行为。
5. 不改可执行行的缩进、空格、行尾；只替换注释文本。
6. 每改一组立即查看 diff，确认没有代码行被带进去。

---

## 9. 必跑验证（不并发）

### 9.1 起点与最终 diff

```bash
git status --porcelain
git log -1 --oneline
git diff -- src/main/java
```

审查每个 hunk，必须只有注释/javadoc 行变化。

### 9.2 剥离注释后的代码等价证明（本轮最重要的验收）

不要仅靠眼睛说“都是注释”。用临时目录和 Python `-I` 对**基线提交与当前工作树**的 6 个允许 Java 文件做词法级比较：

- 保留字符串/字符字面量原文；
- 删除 `//` 与 `/*...*/` 注释（javadoc 同样删除）；
- 对余下代码做空白归一化后逐字比较；
- 输出每文件 `EQUAL` 或 `DIFFERENT`；
- 不得把临时脚本写进 `build/`；可使用系统临时目录或本轮 `evidence/`，若新建 evidence 目录须在 REPORT 说明。
- 必须输出 `ALL_CODE_EQUIVALENT` 才可继续；否则恢复误改的代码行，不能用注释修改掩盖。

同时运行：

```bash
git diff --exit-code 907b1bb..main -- tools/settings-probe
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

要求退出码 0。

### 9.3 全量既有门禁（只跑一次，不并发）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:\deepseekwork\neovim-cursor-pr\tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr
```

如实记录 RESULT。若仍是 VSleep/VSleep2 失败，不改成 ALL PASS、不改探针；新增任何其他红都停止并检查本轮范围。

### 9.4 文档与源码检查

- `docs/INDEX.md` 若登记，验证相对链接存在；
- `git diff --check`；
- `git status --porcelain`，确认四份历史文档仍在且未被改；
- 确认没有新增 `ASK-HUMAN` 而未在 REPORT 解释。

---

## 10. 验收标准

| 编号 | 标准 |
|---|---|
| AC-1 | 7 组高风险 + 2 组低风险按当前代码修正，或无法判断项明确停止报告 |
| AC-2 | 6 个允许 Java 文件剥注释后与基线代码全部 `EQUAL`，最终 `ALL_CODE_EQUIVALENT` |
| AC-3 | 未改常量、可执行代码、字段、方法、import、探针、构建、安装、配置、UI |
| AC-4 | D0=0；探针相对 907b1bb 零 diff |
| AC-5 | 全量门禁结果如实记录，既有 VSleep/VSleep2 不得隐去或强行修绿 |
| AC-6 | 未跟踪历史文档保留，无删除/移动/清理 |
| AC-7 | REPORT 有逐条“原注释 → 当前事实 → 证据”的表，不只写“已优化注释” |
| AC-8 | 未安装、未打包、未 push、未建 PR |
| AC-9 | 用户不需要重新体验手感；本轮是零行为注释修正 |

---

## 11. 提交与 REPORT

- 允许在 main 做一个 comments-only 提交，提交前逐路径 stage；不得把 4 个未跟踪历史文档或其他会话改动带进去。
- 提交信息三段式：修正哪些注释、为什么、如何证明代码等价；附项目要求的 Claude attribution。
- 末尾按 `docs/SESSION-PROTOCOL.md` 使用只读 `code-reviewer` 或 `java-reviewer` 检查“diff 是否真只含注释、描述是否超出证据”；审查者不改文件。
- 写 `REPORT.md`：结论 / 逐项修正 / 等价命令与输出 / 门禁结果 / 审查 / 未验证项 / 阻塞偏离。
- 若门禁或代码等价验证失败且不能在本轮范围解决，停止，不提交“完成”结论。
