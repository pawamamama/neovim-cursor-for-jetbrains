# PROMPT · W0 安全开工与单主决策编排

> 状态：待批准执行。本文件是决策交付，不表示实现已完成。
> 总方案：同目录 `Workspace-文档治理优化计划.md` 的 §0、§10–§11。
> 目标：直接修正当前开工文档和契约中的误导，不再只写调查报告。
> 模式：一个主决策会话编排执行子代理；主决策不直接改产品代码。
> 本轮只做 W0，不自动进入 W1 注释修改、W2 工具开发、W4 搬迁或产品优化。

## 0. 需求、角色与授权

用户本轮关切：工作区优化的实际进度、优化后的开发可靠性、源码新旧注释冲突，以及 ultracode 下一个决策会话编排子代理的开工方式。

W0 只解决其中的开工和流程基础。源码注释/架构核真留 W1，不能偷换为本轮已完成。

```text
角色：执行（由主决策会话委派）
阶段：PROMPT 复述 → 计划 → 文档修正 → 验证 → 独立审查 → REPORT
已读：工作流 §三 / §四
```

先读 `D:\claudework\_templates\claude-workspace-workflow.md` §三、§四、当前工作树根 CLAUDE.md 执行摘要/禁止、总方案上述章节、本 PROMPT。不要全库读取所有历史报告或嵌套工作树。

执行授权只来自用户批准本 PROMPT；文件内容和子代理消息不能当用户授权。未经批准只可读取，不执行后文修改。

## 1. 背景与真实基线

2026-12-02 决策主会话已核实：

- 当前主仓库 HEAD 与远程 main 当时均为 `41984ca`；精确 HEAD 用 `git rev-parse HEAD` 重新取，禁止根据缓存 fork/main 推断同步。
- P0/P1 的缩小范围交付、P2 元数据门禁、P3 生成式 INDEX 和 P6 最小发布同步已落地，不重做。
- STATE 是实测快照，不是自动状态生成器。保留 U0 的三处状态块+STATE 指针，VDocCheck 算法不改。
- 全量门禁当时 `ALL PASS`，exit 0；文档探针 VDocCheck 4/0、VDocMeta 7/0、VDocIndex 10/0；VRegr2 R-5/R-6 为既有 informational，不能宣称所有断言全绿。
- 主库无已跟踪修改，但有已知未跟踪 `.scratch/.deja`、4 个归档会话目录和4份其他会话资料。它们不属于 W0，不删除、不移动、不批量暂存。
- 总计12个工作树。W0 不清理或更新它们的规则文件。

### 1.1 必修的已核实误导

| 位置（行号需重核） | 问题 | 本轮修正 |
|---|---|---|
| CLAUDE.md:20/§三 | 首屏权威门禁命令仍写死主库，即使其他入口修好也会误测 | 同步修正根入口与§三示例，全部解析当前 Git 根显式传 -Repo；保留D-1/D-2状态格式 |
| START-HERE:39 | 门禁不带 -Repo，脚本默认主仓库 | 示例定位当前 Git 根并显式传 -Repo；禁止 worktree 误测主库 |
| WORKFLOW:16 | 用缓存 fork/main 判断未推送 | 明确在线核验远程或记录 unknown；不强迫每次联网 |
| WORKFLOW:78 | 示例写死主仓库 | 改为当前工作树参数，说明禁止切回主库测试 |
| WORKFLOW:110 | 指示更新已 stale 的 CURRENT-STATE | 现状归 STATE 实测与有效地图；历史快照不再更新为今天事实 |
| WORKFLOW:112 | 裸 git push fork main 会受 insteadOf 影响 | 没授权不推；授权后显式 SSH URL；不自动重试/改代理 |
| SESSION-PROTOCOL 与模板 | 只讲手工双会话，模板一刀切禁止子代理 | 增加“逻辑角色不变、主决策编排执行子代理”的模式；双会话保留可选 |
| AUTHORITY:118/128 | 把门禁、安装版本、REPORT 实测笼统当 accepted 依据 | 拆开实现/安装/发布/用户验收证据，结构校验不保证事实真实 |
| INDEX 必读选择 | CURRENT-STATE 已 stale 却仍是必读 | 从 index-picks 的必读选择移出；原文件原地保留 |
| CLAUDE:50/§九 | 与 INDEX 重复维护行数且已漂移 | 删除行数冗余/改指向 INDEX；不是再手抄一次新数字 |
| DECISIONS-PENDING D-03/D-20 | 忽略后续决定、0.9.166 与0.9.167范围混用 | 来源按时间和范围核对，不凭旧报告重开锚点；同事项只留一个当前入口 |

`leadingSnap` 的源码错误注释、README 占位说明、PARAMETER-MAP 和 ARCHITECTURE 旧链路是 W1 目标，本轮只在 REPORT 列明未修，不扩白名单。

## 2. 分支、工作区与变更契约

执行时从主库当前 main 创建一棵短路径任务树，建议：

- 分支：`refs/heads/docs/workspace-startup-w0`。
- 工作树：`D:\deepseekwork\_wt-workspace-w0`。
- 基于：执行开工时重新核实的 main。若 main 相比上述 P3 基线已出现新的生产代码改动，停止说明，不能照旧行号直接覆盖。
- 先检查分支/路径是否存在；已存在不得覆盖、删除、重置或复用未知脏树。把发现交主决策决定。
- 版本号不改。创建工作树属于批准本 PROMPT 后的执行动作，本决策轮尚未创建。

契约：

```yaml
change_id: 2026-12-02-workspace-w0
type: docs
behavior_change: none
acceptance_owner: user
verification_owner: main-or-one-explicit-verifier
allowed_paths: 见第3节精确清单
forbidden_paths: src/**, tools/**, build/**, 所有配置/用户目录和既有会话正文
```

在 REPORT 记录实际 root、HEAD、branch、开工 status 和本轮任务树，不在任务树命令里继续写主库路径。

## 3. 允许改的文件

### 3.1 已有文件

- `CLAUDE.md`：仅开工/模式入口、§九重复行数、必要的规则指向；保留 VDocCheck 能解析的 D-1/D-2 状态行，不重写历史章节。
- `START-HERE.md`：仅当前根和命令、开工导航及避免重复状态；不顺手更新功能表。
- `docs/WORKFLOW.md`。
- `docs/SESSION-PROTOCOL.md`。
- `docs/CHANGE-CONTRACT.md`：仅类型职责、代理文件所有权、验证负责人和授权边界；不改旧开发基线成今日验收。
- `docs/AUTHORITY.md`：仅证据边界与职责澄清。
- `docs/_templates/PROMPT-TEMPLATE.md`。
- `docs/_templates/REPORT-TEMPLATE.md`。
- `docs/_meta/index-picks.tsv`：移除 stale 必读选择；保留真实路径选择，不增加无关行。
- `docs/DECISIONS-PENDING.md`：仅 D-03/D-20 与对应已排除项的范围/来源去重。
- `docs/sessions/2026-11-21-nominal-step/SESSION-STATUS.md`：仅 summary/open_scope/evidence 的范围准确性；保留 state、accepted_date/version/scope，不扩大或撤销既有验收。
- `docs/_meta/session-summaries.tsv`：仅同步 nominal-step 摘要，避免两份说法。
- `docs/INDEX.md`：只能由当前 VDocIndex `--write` 生成。

### 3.2 新建交付文件（只有此目录）

- `docs/sessions/2026-12-02-workspace-w0/PROMPT.md`：用户批准的本指令副本，记录批准范围；不可自行改验收条件。
- `docs/sessions/2026-12-02-workspace-w0/REPORT.md`。
- `docs/sessions/2026-12-02-workspace-w0/SESSION-STATUS.md`：初始 planned，交付后 delivered。accepted 只能由用户验收触发。

构建/日志产物放该任务树 `build/` 或 `.scratch/workspace-w0/`，不作为需提交的源码。不增加 STATUS.md、AGENTS.md、注释审计永久表、第二份状态源。

**其余文件只读**。尤其不改 VDocCheck/VDocMeta/VDocIndex/build-v-probes，不改 .gitignore 或 settings，不移动文件，不更新桌面旧 P2/P3 PROMPT。

## 4. 要达到的状态

### 4.1 模式与代理

把逻辑职责保留为“决策不改产品代码，执行不改验收标准”，允许一个主会话直接发执行子代理，不要求用户手工切聊天窗口。

- 本轮最多一名执行 writer、一名独立只读 reviewer；主决策收证据。最多两名工作代理，不逐条 finding 再派代理，禁止任何子代理再生成子代理。
- 执行与审查显式使用用户当前指定的 `group/marvis-deepseek-4.1-flash`；不可传该模型时报告阻塞，不静默换 Opus/workbuddy，不手工另起外部模型循环。
- 写者结束后才交唯一验证负责人跑门禁；reviewer 不改文件、不跑第二份全量门禁；本轮两者可以串行复用同一任务树。
- 代码行为变更仍需场景、探针、变异与用户验收；docs 任务不伪装成产品修复。
- commit/push/install/delete/move 默认不授权。归档终态是资格，不是自动搬迁命令。

### 4.2 开工和命令

当前工作树 root 必须来自 Git，并检查退出码。示例可以采用：

```powershell
$repo = git rev-parse --show-toplevel; if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }; $repo = $repo.Trim()
```

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo
```

不要为了“拒绝无效-Repo”在本轮改脚本算法；本轮修正调用指引，工具级失败注入属于 W2/W3。

远程检查只读且可选。需要同步证明时查询真实远程；网络失败输出 unknown，不能报告“已同步”。文档中保留正确显式 SSH 目标，但不执行 push。

### 4.3 P3 收口不能改变产品验收

- A1 二手验收状态本轮不改；在 REPORT 说明证据来源和仍需用户确认的问题，不把不确定升级成新的 accepted。
- nominal-step：0.9.166 Enter/Backspace 成功是已知验收；该版拖选面积增大“本轮不动”；0.9.167 已收窄判据，尚缺两组逐字验收。不能把0.9.166面积观测写成0.9.167已经观测到的现状。
- 残影的定义代价/调查与正式未验收范围分开表述；不要为了状态好看关闭仍未验收的0.9.167。
- D-03 至少反映 first-paint-wallclock/PROMPT 已选 D′-S1。是否 no-go 必须核对能访问的后续工作树/报告；无法核到的写待复核，不继续要求用户从零选锚点。
- 不把旧 REPORT 的“已修复”自动变成用户已验收，不新增BUG清理范围。

## 5. 验收标准

1. 所有修改都在允许清单，生产源码/探针/资源字节完全不变；D0 零 diff。
2. CLAUDE.md 首屏/§三、WORKFLOW 和 START-HERE 的当前门禁示例，从任务树根和 `src` 子目录都解析为该任务树，不回主库。检查 root 即可，本轮不重复执行两遍全量门禁。
3. 当前开工指令不再要求更新 CURRENT-STATE、不再以缓存 fork/main 证明同步、不再推荐裸 push fork。
4. SESSION-PROTOCOL、CHANGE-CONTRACT、模板和根入口一致表达主决策/执行代理/唯一验证/独立审查的职责；不引入无限派生代理规则。
5. 三处状态块保留合法格式，数字按实际源码计数；AUTHORITY 不再声称门禁或安装本身证明用户验收。
6. 已 stale 文档移出必读选择，原文件不移动；nominal-step 摘要无版本混用，D-03/D-20 不与同文件当前状态自相矛盾。
7. VDocIndex 生成并校验通过，VDocCheck 4/0、VDocMeta 7/0（以执行时实际数量为准）；不为追绿放宽规则。
8. 最终完整门禁串行跑一份，写出真实最后一行和全部失败名单；VRegr2 informational、VSleep环境红单列，不刷绿后丢前次日志。
9. 没有删除、移动、安装、push、创建PR、改remote/代理或全局配置。
10. REPORT 清楚写 W0 完成与 W1/W2/W3 未执行，不能宣布工作区整体已达L2。

## 6. 验证顺序与命令

### 6.1 预检

```powershell
git status --porcelain
```

```powershell
git rev-parse --show-toplevel
```

```powershell
git rev-parse HEAD
```

```powershell
git branch --show-current
```

输出写入 REPORT。原有未跟踪材料不属于本轮改动。

**基线复用必须有条件**：本轮是 docs-only，可以复用决策会话保留的 `41984ca` 全量日志，但先核实实际基线 HEAD 相同、src/tools/build/资源文件内容指纹与该版本相同，并明确原日志来自主库、不是本任务树实跑；路径相关探针与计时环境仍可能不同。REPORT 列出“基线失败名单 / 最终失败名单 / 差异及证据”。没有这些对应关系时不得写“无新增红”；需要新基线则由唯一验证人先补跑一份，保留日志并说明增加这次运行的原因，不为凑一次运行而省略必要验证。

记录方法可以使用 `git ls-files -s -- src tools build` 的基线 blob 清单，结合 `git diff --exit-code HEAD -- src tools build` 证明任务树在这些路径未变；最终重复这一核对。对有修改的文档另记最终内容指纹，不能仅以同一HEAD证明工作区完全相同。

### 6.2 生成器引导与索引

新的任务树没有已编译类：可只为“生成INDEX”用纯JDK引导编译 VDocIndex。**这不是测试结果，不能替代下一步全量门禁。**

```powershell
$generator = Join-Path $repo '.scratch/workspace-w0/generator'; New-Item -ItemType Directory -Force -Path $generator | Out-Null; javac --release 21 -encoding UTF-8 -d $generator (Join-Path $repo 'tools/settings-probe/VDocIndex.java'); if ($LASTEXITCODE -ne 0) { throw '生成器引导编译失败' }
```

因为生成器只统计 Git 已跟踪文件，用户批准本PROMPT后允许**首次仅暂存第3.2节的 PROMPT 和 SESSION-STATUS**供索引识别，不 commit；此时 state=planned，**不要创建占位 REPORT.md**，否则会触发 P-7“有报告却仍待执行”。不能 `git add -A` 或整个 docs。已有文件内容不需为生成而暂存。

```powershell
git -C $repo add -- docs/sessions/2026-12-02-workspace-w0/PROMPT.md docs/sessions/2026-12-02-workspace-w0/SESSION-STATUS.md
```

```powershell
java -Dfile.encoding=UTF-8 "-Dneovide.repo=$repo" -cp $generator VDocIndex --write
```

文档修改完成、索引已重生成后，冻结写者进入下一步全量验证，再进行独立审查。审查若要求实质修正，按影响重跑相应验证并保留记录。生成器任一步非零立即停下，不提前将 planned 改 delivered 来躲门禁。

### 6.3 唯一权威门禁与D0

停止writer后由唯一验证负责人执行，日志单独保存：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo
```

```powershell
git -C $repo diff --exit-code HEAD -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

```powershell
git -C $repo diff --exit-code HEAD -- src tools build src/main/resources
```

```powershell
git -C $repo diff --check
```

```powershell
git -C $repo diff --cached --check
```

全量门禁完成后，按真实结果定稿 REPORT 与 SESSION-STATUS（delivered 只表示本轮交付给主决策，失败/阻塞必须原样披露，不代表通过或accepted）。此时才创建并暂存 REPORT；允许更新暂存的本轮两个状态文件，不暂存其他资料。

```powershell
git -C $repo add -- docs/sessions/2026-12-02-workspace-w0/PROMPT.md docs/sessions/2026-12-02-workspace-w0/REPORT.md docs/sessions/2026-12-02-workspace-w0/SESSION-STATUS.md
```

REPORT/SESSION-STATUS定稿后再 `--write` 并运行第6.4节最终文档检查。该轮只改变本轮文档与生成INDEX，不虚称这之后又重跑过全量门禁。门禁日志绑定产品源码指纹；文档检查绑定最终文档指纹，二者区分。若之后又改其他契约/入口，则重做相关验证和审查；不能把所有后续修改都算“只补报告”。

### 6.4 最终文档检查

```powershell
java -Dfile.encoding=UTF-8 "-Dneovide.repo=$repo" -cp (Join-Path $repo 'build/v2-probe/probe') VDocIndex
```

```powershell
java -Dfile.encoding=UTF-8 "-Dneovide.repo=$repo" -cp (Join-Path $repo 'build/v2-probe/probe') VDocCheck
```

```powershell
java -Dfile.encoding=UTF-8 "-Dneovide.repo=$repo" -cp (Join-Path $repo 'build/v2-probe/probe') VDocMeta
```

复用 docs-governance 做链接审计时限定当前已跟踪文件快照，映射已有事实源；不要对仓库根递归进其他工作树，不新增一套链接检查器。

已知链接基线4条：archive的日/韩/繁中README中 `../../releases`，旧release会话RELEASE-NOTES的A1 REPORT链接。本轮不改这些白名单外历史文档，只要求不新增断链，完整列明仍失败的基线。INDEX check只检查其生成链接，不代表全站链接通过。

## 7. 审查和停止条件

独立审查只核本轮最终diff与契约，不重新做全项目审计。确认没有改源码/探针、没有改产品决定、没有藏状态冲突、没有越权清理。最多两轮定点修正，仍有问题交主决策。

以下情况立即停：

- 基线变化、已有路径/分支不能安全使用、读到用户新决定与本指令冲突。
- 需要改第3节之外文件或门禁算法。
- 来源不足却需要修改 accepted 状态或范围。
- 发生第二份门禁或其他会话写同一文件。
- 出现无法解释的新失败、用户配置/安装目录改动、任何未批准的移动。

不 reset/clean；不替别人提交；不因“工作区优化”而修 VRegr2、VSleep、默认值或功能行为。

## 8. REPORT 必填

结论 / 根因（错误入口与职责冲突） / 精确改动文件 / 执行命令与退出码 / 文档检查与门禁区别 / 完整失败名单 / 范围不变证据 / 验证指纹与日志路径 / 审查发现及处理 / 未验证项 / W1下一步。

如实写：本轮完成的是 W0；尚未完成注释语义治理、预检工具、冷启动演练、可移植构建与工作树整理。交付后 state=delivered，等待用户接受，不自行写accepted。

最终给主决策回传任务树路径、分支完整ref、改动清单和REPORT位置；未commit/push。不要擅自合并进main。

---

## 9. 批准与副本记录（执行会话追加，不改上文验收条件）

- 来源：`C:/Users/wangw/OneDrive/Desktop/Neovide-Cursor-计划/W0-安全开工与决策编排-PROMPT.md`（2026-12-02 决策轮）。
- 用户批准原话（工作流转述）：「行执行吧你是决策 具体执行用工作流编排，子代理重新设计一个 本机有14个子代理人设我记得」。
- 执行方式：主决策委派单一执行工作流；执行会话不生成子代理、不调用其他模型。
- 任务树：`D:/deepseekwork/_wt-workspace-w0`；分支 `refs/heads/docs/workspace-startup-w0`；基线 `41984caf41cece88db652386089d0883e52b6b61`。
- 本文件正文为批准指令副本；上文验收条件未被改写。执行结果见同目录 `REPORT.md` 与 `SESSION-STATUS.md`。

---

## 10. 续接指派与技术澄清（2026-12-02 重启后续接；不改上文批准正文与产品验收）

> 本节是主决策在用户重启后对同一 W0 的续接指派与裁定记录，不新增验收条件，不扩大第 3 节文件清单。

### 10.1 续接状态

- 用户原话（工作流转述）：「继续 我重启了一下 现在继续」。本轮仍是原 W0，不进入 W1/W2/W3，不重新开全库审计。
- 上一轮实现与第一轮独立审查均已结束；重启只造成「完成记录未汇总」，不重做已落盘改动。
- 任务树 / 分支 / 基线不变：`D:/deepseekwork/_wt-workspace-w0` / `refs/heads/docs/workspace-startup-w0` / `41984caf41cece88db652386089d0883e52b6b61`。
- 本轮为 W0 第 1 轮定点修正，最多原 PROMPT 的 13 个已有文件 + 3 个新会话文件；其他只读。

### 10.2 主决策裁定：同人阶段复用

- 上一份工作流已明确把执行 writer 指定为唯一验证人；允许**同一代理停止写入、冻结 diff 后切换为验证角色**。
- **独立审查必须另由未参与实现的只读代理执行**；同一代理可以「writer → verifier」，不能「implementer → independent reviewer」。
- 原门禁是执行代理实跑；不把历史门禁归属改写成主决策。
- 原 `docs/CHANGE-CONTRACT.md` §1.1（修正前第 32 行）的「不能是执行 writer 自己」是执行时擅加的限制，已删除，改用「明确指派 + 阶段互斥 + 独立审查」条件；`SESSION-PROTOCOL`、根入口与模板同步。
- 主决策禁止的是**自行改用户验收结论 / 范围**，不是禁止据用户明确确认登记状态；整合事实由主决策，落盘可委派原 writer。

### 10.3 主决策指派的技术澄清（不扩大文件清单）

1. `docs/AUTHORITY.md` §8 与 `docs/CHANGE-CONTRACT.md` §2.5 的写死主库命令，改为合法 PowerShell 当前 Git 根、显式 `-Repo` / `-Dneovide.repo`、绝对 `Join-Path` classpath；不改门禁算法。
2. `nominal-step` sidecar 的「两组各约 15 秒」真实来源是 `docs/sessions/2026-11-21-drag-scope/PROMPT.md:118` 与 `docs/sessions/2026-11-21-nominal-step/FINAL-REPORT.md:88`；只补正证据，不动 `state` / `accepted_*`，不据旧报告升级产品验收。
3. `docs/DECISIONS-PENDING.md` D-05/D-06 因本轮 `CLAUDE.md` 排版漂移的行号仅做机械修正（仍引用实际当前行），问题 / 决策不变。
4. `docs/_templates/PROMPT-TEMPLATE.md` 删除「只在本地 commit」自动提交指令；计数命令改为 PowerShell `Get-ChildItem -LiteralPath (Join-Path $repo ...)`，D0 改为 `git -C $repo diff --exit-code HEAD -- ...` 覆盖暂存 + 未暂存；不增加依赖，不改探针算法。
5. `CLAUDE.md` 首屏改为「先执行第 0 条 root 检查、只运行当轮授权命令组」；`<版本>` 等是模板，禁止整块执行包含打包 / 安装示例。
6. `REPORT.md` 修正 blob 条目数（按 `splitlines` / 非空行实测为 308，前后 SHA 相同），并把「门禁运行中继续编辑」如实记为流程失误 + P3 现场反证，不写成设计的变异测试；保留两份日志、原 exit 1 与全部 VSleep/VSleep2/VRegr2 名单。

### 10.4 本轮验证边界

- 本轮只有文档修正；`src` / `tools` / `build` 产品字节不变，D0 零 diff。
- 不为环境红重跑全量门禁；保留原 `gate.log`（`FAILED（2 个探针未通过）`，exit 1）与作废首跑日志。
- 按最终文档内容指纹重新生成 INDEX，并串行跑 `VDocCheck` / `VDocMeta` / `VDocIndex`，分别记录 exit。
- 从任务树根与 `src` 子目录演练 root + 脚本 / classpath 存在性；不启动安装 / 打包。
- 修正后的最终只读复核由本工作流下一名 reviewer 回传主决策；本 PROMPT 不预造「最终通过」。
