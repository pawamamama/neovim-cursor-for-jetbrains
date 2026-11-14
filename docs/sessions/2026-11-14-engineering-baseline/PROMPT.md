# PROMPT · 2026-11-14 · Phase 0/1：0.9.160 收编与可迭代工程基线

> 状态：**已执行（2026-11-14），待用户验收；报告见同目录 `REPORT.md`**  
> 角色：执行会话；建议用户手动开启新的 Sonnet 会话执行本文件。  
> 仓库：`D:\deepseekwork\neovim-cursor-pr`  
> 基线：用户已将 **0.9.160 验收为新 main 的开发基线**；相对旧版更好，但整体尚未达到最终手感目标。  
> 本轮类型：**文档、基线、工作区与工程契约；零动画行为改动。**
>
> 本文件自包含。不要回翻旧会话，不要执行旧 PROMPT。发现冲突时停止并报告，不自行扩大范围。

---

## 0. 用户决定与边界（不可由执行会话修改）

用户逐字：

> 「1.6 用09160 当新main 我验收通过了比之前好但是整体不是我目标」
>
> 「重要的是不能重蹈之前的覆辙，不能让ai乱改，我看别人都有架构设计然后一些真实开发用的」
>
> 「记住是出方案，先不改任何东西 工作区也得按照方案更新，我们需要一次升级」
>
> 「开始写吧」

因此本轮获得授权的是：**执行 Phase 0 + Phase 1，将 0.9.160 收编 main、保存基线证据、整理有效文档与工作区状态、建立 AI 改动契约。**

没有获得授权的是：修改任何动画、调度、配置、绘制、UI 行为；开始 UI 测量功能开发；删除 worktree/分支/文档；push 或建 PR。

### 0.1 必须保留的产品方向

用户已在方案批注中明确：

- **目标是一个统一的四角弹簧模型，在其上尽量还原多家手感**；不是取消多形状，也不是只允许一种上游公式。
- 用户是深度使用者，会正常实测全部可感知行为。不得把“用户可能没测到某条路径”当作解释或降低验收的理由。
- 0.9.160 是当前开发基线，不是最终目标。
- 用户明确不需要继续堆动画探针；本轮不得新增动画探针。
- 后续重点是 IntelliJ/Swing 绘制瓶颈、真实 tick/paint FPS、P95/P99 与高刷表现；**本轮只写调查设计，不实施测量代码**。

---

## 1. 开工前强制流程

执行会话首先输出：

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现 → 验证 → 审查 → REPORT
已读：§三 / §四
```

阅读：

1. `D:\claudework\_templates\claude-workspace-workflow.md` §三、§四；
2. 项目 `CLAUDE.md`；
3. `docs/WORKFLOW.md`、`docs/SESSION-PROTOCOL.md`；
4. `docs/design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md`；
5. 本 PROMPT 全文。

开工先复述目标、非目标、允许改的文件。复述不得把本轮解释成“重构动画”或“修吞字”。

---

## 2. 已核实的起点（仍须执行时重跑，不照抄数字）

决策会话于 2026-11-14 只读核实：

- 当前安装 jar 内版本：`0.9.160`；
- main 起点：`ed8ed79`；
- 待收编分支：`claude/maxdt-upstream-1over30-8c768b`，提交 `7ecc44e`、`907b1bb`；
- 分支 worktree：`.claude/worktrees/maxdt-upstream-1over30-8c768b`；
- 0.9.160 分支已有 `REPORT-0.9.160.md`，记录全量门禁、D0、变异测试与打包；**这些历史证据不能代替本轮复核**；
- 主仓库存在未跟踪文档，均为决策产物，不得覆盖或丢弃：
  - `docs/design/UPSTREAM-TRUTH-VS-1.0.1.md`
  - `docs/design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md`
  - `docs/sessions/2026-11-10-rank-tiebreak/`
  - `docs/sessions/2026-11-10-shape-golden/`
  - `docs/sessions/2026-11-10-velocity-rootfix/`
  - 本 PROMPT 目录
- 实测 7 个 worktree；不得按旧文档中的数量操作。

若任何起点不成立，**停止合并和写入，先报告差异**。不得通过 reset、checkout 强制覆盖或 clean 使表面吻合。

---

## 3. 目标与交付物

### T0：冻结运行基线

保存当前安装包、完整 XML、自定义预设和来源信息，确保 0.9.160 可恢复、可追溯。

### T1：将 0.9.160 收编 main

main 必须包含经过用户验收的 0.9.160 代码与报告；收编过程不夹带其他实验分支。

### T2：建立工程契约与真实架构入口

形成少量长期活文档：当前架构、模块边界、统一模型/多手感策略、变更契约、场景目录、上游规格入口和下一轮 UI 绘制调查计划。

### T3：收敛状态与旧任务状态

更新有效索引和开发入口；旧 PROMPT 标明已执行/已作废/暂挂的真实状态，不允许新会话误执行。

### T4：给出工作区处理清单

只列每个 worktree/分支/未跟踪目录的状态、证据、建议；**本轮不删除、不移动归档、不清理**。

### T5：验证与报告

证明本轮未改变生产行为；记录真实命令输出、审查结果、未验证项和用户验收点。

---

## 4. 非目标（全部禁止）

1. 不改 `src/main/java/**` 的任何字节、注释、格式、行尾或 import；
2. 不改 `tools/settings-probe/**`、其他探针、断言、门禁脚本或测试注册；
3. 不改 `core/NeovideConfig.java`（D0）；
4. 不改弹簧、rank、分类、时长、前缘、跨行、速度复位、焦点、恢复、帧率、绘制；
5. 不修“吞字”、跨行、FPS，不新增动画探针；
6. 不加 UI 控件、状态栏、实时 FPS 显示；
7. 不修改 Gradle、依赖、构建脚本、安装脚本；
8. 不安装/回退 jar，不启动/关闭 IDE，不改用户配置；
9. 不删除、移动或归档任何既有文件、分支、worktree；不 `git clean/reset --hard`；
10. 不 push、不建 PR、不改 remote；
11. 不开始 UI 绘制资料下载、全文调查或测量实现（下一轮单独做）；
12. 不把方案写成已完成，不把用户验收扩大成“0.9.160 已达到最终目标”。

---

## 5. 允许改的内容

仅限下列路径，以及 `git` 的 main 收编操作：

### 5.1 既有状态/索引/流程文档

- `CLAUDE.md`
- `START-HERE.md`
- `docs/INDEX.md`
- `docs/WORKFLOW.md`
- `docs/SESSION-PROTOCOL.md`
- `docs/NEXT-STEPS.md`

原则：尽量改为链接和职责说明，不把完整架构复制进 CLAUDE.md；保持 `VDocCheck` D-1/D-2/D-3 的行格式与数字契约。

### 5.2 已存在的决策文档

- `docs/design/UPSTREAM-TRUTH-VS-1.0.1.md`
- `docs/design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md`

只校正状态、链接和已被代码证实的事实；不得把机制推测改写成实测结论。

### 5.3 本轮允许新建的长期活文档

- `docs/ARCHITECTURE.md`
- `docs/CHANGE-CONTRACT.md`
- `docs/SCENARIOS.md`
- `docs/upstream/SOURCE.md`
- `docs/upstream/BEHAVIOR.md`
- `docs/upstream/DEVIATIONS.md`
- `docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md`

每份只承担自己的职责。不要创建 README 重复索引，不要在根目录新增文件。

### 5.4 本轮目录

- `docs/sessions/2026-11-14-engineering-baseline/PROMPT.md`（本文件，仅登记状态）
- `docs/sessions/2026-11-14-engineering-baseline/WORKSPACE-INVENTORY.md`
- `docs/sessions/2026-11-14-engineering-baseline/BASELINE-MANIFEST.md`
- `docs/sessions/2026-11-14-engineering-baseline/REPORT.md`
- `docs/sessions/2026-11-14-engineering-baseline/evidence/` 中必要的命令输出/哈希清单（不得包含大日志、敏感信息或 IDE 全量配置目录）

### 5.5 基线二进制与配置备份

允许复制到仓库外：

- `D:\deepseekwork\_config-backup\engineering-baseline-<时间戳>\`

先创建新目录，不覆盖既有备份；复制前读取目标状态。备份当前 jar、完整 `NeovideCursorSettings.xml` 和文本化 SHA256/来源清单。**不要复制整个 IDE 配置目录，不要修改原文件。**

### 5.6 旧任务状态（只允许这些文件顶部状态标记）

- `docs/sessions/2026-11-10-shape-golden/PROMPT.md`：标 **已作废/被后续执行取代**。其中“从 b5c8558 重放/继续定位”的旧流程不得执行；0.9.160 已按替代方案交付。
- `docs/sessions/2026-11-10-rank-tiebreak/PROMPT.md`：标 **已作废**。tiebreak 改动被用户实机否定；焦点吸附删除已由 0.9.160 完成；不得重新执行。
- `docs/sessions/2026-11-10-velocity-rootfix/PROMPT.md`：保持 **暂挂**，补充“不属于本轮，未复现前不得按它修生产代码”。不得宣称其推测已证实。

除此之外的旧 PROMPT/REPORT 不改。

---

## 6. 执行步骤

### Step 1：盘点与只读预检

1. 确认没有其他会话正在改 main、跑门禁或操作安装目录；若有则停止，避免共享状态冲突。
2. 运行 `git status --porcelain`、`git worktree list`、分支 diff、jar 内版本读取。
3. 读取当前 XML 和备份脚本说明；记录配置路径，不修改。
4. 查看 0.9.160 的完整 diff 和 REPORT，确认只收编该分支。
5. 在备份目录写入原始哈希和 jar 内版本，验证备份文件哈希与源文件一致。

### Step 2：收编 0.9.160 到 main

优先在主仓库执行：

```bash
git merge --ff-only claude/maxdt-upstream-1over30-8c768b
```

因为当前未跟踪路径与该分支可能重叠，若 Git 报会覆盖，**不得强行 checkout/clean/覆盖**。改为：

- 停止 ff 操作；
- 逐个读取未跟踪文件与分支版本；
- 对相同内容可在 REPORT 记录，对差异先保留主仓库版本；
- 采用逐路径 `git add` + 明确文件的文档提交，再收编代码；或用其他不覆盖现有文件的可审方式；
- 任何不能安全保留双方内容的情况都停止，交用户处理。

收编后必须确认 main 包含 `7ecc44e` 与 `907b1bb` 的等价内容。若不能 ff 而需新提交，提交信息用三段式说明“收编什么、为什么、如何验证”。禁止产生未说明的 merge 或带入 rank-tiebreak 等实验。

### Step 3：写架构与工程契约

`docs/ARCHITECTURE.md` 至少包含：

- 当前真实调用链：IntelliJ 事件 → 坐标/文档读取 → SpringTrail/TrailCorner → DampedSpring → CaretTrailPanel；
- 调度与诊断链；
- 设置、预设、预览与真机的关系；
- 目标边界：platform / animation / render / settings / telemetry；
- **统一模型承载多家手感**：不把 ShapePolicy 写成取消多样性的理由；
- `MAX_DT` 的职责、短跳/跨行/A-like 现状和参数作用域；
- 当前已证实事实 vs 待验证问题；
- 后续抽离顺序，但不执行抽离。

`docs/CHANGE-CONTRACT.md` 至少包含：

- 每轮 base、类型、允许/禁止路径、行为变化、场景、必跑命令、停止条件；
- refactor 默认行为不变；behavior 必须单独审批；
- 清单外文件必须停止；
- 不得为了让门禁绿而改测试；
- 不把注释/提交信息/推测当源码事实；
- 当前运行 jar 必须可追溯到源码；
- 用户保留最终体验裁决权。

`docs/SCENARIOS.md` 登记方案中的 S01–S08，写清真实文本、动作、配置快照、预期观测与用户验收。**本轮不声称这些场景已自动化，不新增探针。**

`docs/upstream/` 三份文档以 `UPSTREAM-TRUTH-VS-1.0.1.md` 的实测为依据，区分真 VS Code 扩展、fork 上游、Neovide 本体与其他手感参照。每家差异必须标注“源码事实/用户产品选择/待验证”。

### Step 4：写下一轮 UI 绘制调查计划

`INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md` 只做研究设计：

用户指定入口：

- `https://blog.jetbrains.com/` → 定位 *Investigating IntelliJ Platform UI Freezes*；
- `https://plugins.jetbrains.com/docs/intellij/threading-model.html`；
- `https://plugins.jetbrains.com/docs/intellij/performance.html`。

覆盖 AWT/Swing、EDT、RepaintManager、repaint 合并、Timer、tick/paint 实际频率、P95/P99、165/240Hz。要求下一轮读取原文并做本机实验，不能仅凭文章猜瓶颈。

**本轮不得下载网页、宣称已读原文或实现 FPS 功能。**

### Step 5：状态、索引、工作区清单

- 将 main/运行基线状态更新为 0.9.160；
- 修正 `WORKFLOW.md` 对过期 CURRENT-STATE 的开工依赖；
- `INDEX.md` 登记真上游事实、工程升级方案、本轮目录和长期活文档；数字必须实测；
- `NEXT-STEPS.md` 将下一阶段指向 UI 绘制调查，不保留误导性的当前版本描述；
- `WORKSPACE-INVENTORY.md` 逐条列出 7 个（以执行时实测为准）worktree、分支、未合并提交、建议与风险；
- 已否决的 maxdt50/rank-tiebreak 只标“不合入/待确认处理”；`_wt-v138` 留作历史对照；不得删除。

---

## 7. 必跑验证（不得并发）

### 7.1 收编前/后生产代码一致性

收编并仅改文档后：

```bash
git diff --exit-code 907b1bb..main -- src/main/java tools/settings-probe
```

**要求无输出、退出码 0。** 这证明本轮 Phase 0/1 没改变 0.9.160 的生产代码与探针。

### 7.2 D0

```powershell
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

### 7.3 全量既有门禁（只跑一次完整流程；失败先分辨原因）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:\deepseekwork\neovim-cursor-pr\tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr
```

不得并发；若门禁环境/文档数字变化导致红，只允许修正本 PROMPT 允许的文档，不得动生产或探针。无法在本轮范围内修绿就停止并报告。

### 7.4 来源、安装与备份一致性

记录并核对：

- 当前 jar 内 `<version>`；
- 当前 jar SHA256、备份 jar SHA256；
- 当前 XML SHA256、备份 XML SHA256；
- main 包含的基线提交与生产 diff；
- `git status --porcelain`、`git worktree list`；
- 文档链接检查（至少检查本轮新增/修改链接对应文件存在）。

### 7.5 构建验证

本轮**不重打包、不安装**。在 REPORT 明确写：本轮未证明 main 可重新构建出 bit-for-bit 等价 jar；生产等价由源码零 diff 证明，可复现构建验证留给后续构建升级任务。不得把历史打包日志当本轮构建结果。

---

## 8. 验收标准

| 编号 | 必须满足 |
|---|---|
| AC-0 | 起点差异已盘点，无覆盖/丢失未跟踪文档 |
| AC-1 | 当前 jar、XML、自定义预设已复制到新备份目录，哈希一致 |
| AC-2 | main 已收编 0.9.160；不包含 rank-tiebreak 或其他实验 |
| AC-3 | 收编后 `src/main/java` 与 `tools/settings-probe` 相对 0.9.160 基线零 diff |
| AC-4 | D0 零 diff；全量门禁真实结果写入 REPORT |
| AC-5 | 架构、改动契约、场景目录、上游规格与 UI 调查计划均已建立并互相链接 |
| AC-6 | 文档明确统一四角模型下支持多家手感，未误写成取消多形状 |
| AC-7 | main、安装版本与文档状态一致；构建未验证项明确保留 |
| AC-8 | 三份旧任务状态符合 §5.6，没有被再次执行 |
| AC-9 | worktree/分支/文档只列清单，无删除、移动、清理 |
| AC-10 | 未改生产/探针/构建/安装/UI，未装 jar、未 push、未建 PR |
| AC-11 | REPORT 列出全部改动、命令证据、审查结果、偏离与未验证项 |
| AC-12 | 用户无需重新验收动画手感；本轮只做工程基线验收 |

---

## 9. 提交、审查与报告

- 允许在 main 上做本轮文档/基线提交；用户已要求收编新 main。
- 提交前 `git status --porcelain` 逐路径确认，只 stage 本任务文件。
- 提交信息写“改了什么 + 为什么 + 验证方式”，附项目规定的 Claude attribution。
- 按 `docs/SESSION-PROTOCOL.md` 使用只读 `code-reviewer` / `java-reviewer` 做文档与范围审查；它们不得改文件。
- 不跑 delivery-gate 之外的安装动作，不 push。
- `REPORT.md` 放在本轮目录，包含结论、基线证据、收编结果、改动清单、门禁数字、范围审查、未验证项、工作区建议和用户验收记录。
- 若遇阻塞：保留现状，写清阻塞，不通过扩大权限绕过。

---

## 10. 下一轮（本轮禁止提前执行）

下一轮独立 PROMPT：阅读 JetBrains UI 绘制资料并做本机 tick/EDT/repaint/paint 帧间隔测量设计。先研究、测量和报告，不改动画；由用户决定之后才实现可见 FPS 工具或修调度。
