# REPORT · 2026-12-02 · W0 安全开工与单主决策编排

> 状态：已交付，等待主决策 / 用户验收（`SESSION-STATUS.state=delivered`；`accepted` 只能由用户触发）
> 执行角色 / 模型：执行工作代理（`group/marvis-deepseek-4.1-flash`）
> 工作树 / HEAD：`D:/deepseekwork/_wt-workspace-w0` / `41984caf41cece88db652386089d0883e52b6b61`
> 分支：`refs/heads/docs/workspace-startup-w0`
> 唯一验证负责人：本执行会话（写者停止后串行跑门禁）
> 第一轮独立审查：已完成（1 HIGH 职责冲突、1 MEDIUM 错树命令、1 LOW 引用；见 §9）
> 最终只读复核：已完成（独立复审 PASS、0 阻塞、无 CRITICAL/HIGH/MEDIUM 遗留；原文存 `.scratch/workspace-w0/round2-independent-review.md`，见 §9）

---

## 1. 结论

W0 的文档与流程修正已完成：开工命令改为从当前 Git 根解析并显式传 `-Repo`，会话协议与模板补上「主决策编排执行子代理 / 唯一验证负责人 / 独立只读审查」，P3 状态做了定点收口，stale 的 `CURRENT-STATE` 移出必读选择但原文件未动，`docs/INDEX.md` 仅由现有 `VDocIndex` 重新生成。

本轮**没有**完成 W1 源码注释与架构核真、W2 预检工具、W3 冷启动演练、W4 工作树整理或 W5 可移植构建，也不能把工作区整体标为 L2。

最终权威全量门禁**不是 `ALL PASS`**：`V-PROBES RESULT: FAILED（2 个探针未通过）`，exit 1。两个失败是既有环境敏感探针 `VSleep` / `VSleep2`（本机计时精度），不是本轮文档改动引入的回归；`VRegr2` 的 R-5/R-6 仍为既有 informational。文档三探针在本轮修复后为 `VDocCheck 4/0`、`VDocMeta 7/0`、`VDocIndex 10/0`。

重启后续接的这轮只做 **W0 第 1 轮定点修正（纯文档）**：修正第一轮审查发现的 1 HIGH / 1 MEDIUM / 1 LOW，并补正 `REPORT` 自身的事实错误。本轮**没有**重跑全量门禁，全量结论仍绑定原 `41984ca` 源码指纹的日志；它是产品源码的门禁记录，不是本次最终文档的重新运行。

---

## 2. 根因（错误入口与职责冲突）

1. **开工入口写死主库。** `CLAUDE.md` 首屏和 §三、`START-HERE.md`、`docs/WORKFLOW.md` 的示例直接写 `D:\deepseekwork\neovim-cursor-pr` 或不带 `-Repo`；在任务树 / worktree 里执行会编译主库代码，得到假绿；从 `src` 子目录执行时相对 pathspec 也会指错。
2. **协议只覆盖手工双会话。** `docs/SESSION-PROTOCOL.md` 和模板把「决策会话 / 执行会话」写成两个聊天窗口，`PROMPT-TEMPLATE.md` 还一刀切写「不生成子代理」，与用户当前「主决策在一个会话里编排执行子代理」的方式冲突；同时没有把「唯一验证负责人」和「独立只读审查」写成硬边界。
3. **P3 状态范围混用。**
   - `D-03` 仍把 paint-stall 的 D′ 锚点列为用户待选；实际 `2026-11-20-first-paint-wallclock` 已选 D′-S1，同分支阶段 1 离线门槛判定 no-go，决策会话已停止 D′-S1。
   - `D-20` 与「已排除」中的「拖选绘制面积」重复，且把 0.9.166 的面积观测写成 0.9.167 的现状；0.9.167 实际已把 N1/N2 收窄到 Enter/Backspace，尚缺两组逐字验收。
   - `nominal-step` 的 sidecar 摘要没有区分 0.9.166 已验收与 0.9.167 待验收。
4. **证据边界混用。** `docs/AUTHORITY.md` 把门禁输出、安装 jar 版本、REPORT 实测数据合写为 `built` / `installed` / `accepted` 的依据；结构门禁通过被误当成事实核真，安装或 tag 被误当成用户验收。
5. **索引重复维护。** `index-picks.tsv` 仍把已 @stale 的 `CURRENT-STATE-2026-11-04.md` 放在必读；`CLAUDE.md` §九手抄行数且已漂移。

---

## 3. 改动清单

### 3.1 已有文件（13 个，均在允许清单内）

| 文件 | 改了什么 |
|---|---|
| `CLAUDE.md` | 首屏与 §三命令改为 `git rev-parse --show-toplevel` + `-Repo $repo`；首屏禁止整块粘贴、只运行当轮授权命令组；§九删除手抄行数并指向 `INDEX`；决策/执行分工改为单主决策编排 + 同人停写后可任验证 |
| `START-HERE.md` | 门禁命令改为当前 Git 根 + 显式 `-Repo` |
| `docs/WORKFLOW.md` | 开工入口改为当前树；远程同步改为在线核验或 `unknown`；删除 `CURRENT-STATE` 更新指令；推送改为显式 SSH 且不自动重试 |
| `docs/SESSION-PROTOCOL.md` | 新增单主决策编排 / 手工双会话两种模式、代理上限、写权、唯一验证、独立审查；同一代理停写、冻结 diff 后可任验证，独立审查必须未参与实现；报告定稿前草稿放 `.scratch`，不创建正式 REPORT；归档改为「资格非命令」；模板补验证负责人 |
| `docs/CHANGE-CONTRACT.md` | 新增角色与写权表、`verification_owner`、一个文件一个写者、禁止子代理再生子代理、授权边界；删除「验证负责人不能是 writer」的擅加限制，改为明确指派 + 阶段互斥 + 独立审查 |
| `docs/AUTHORITY.md` | 拆开 `built` / `installed` / `accepted` 的证据；明确结构校验不等于事实真实；§8 复核命令改为当前 Git 根 + 显式 `-Dneovide.repo` / `-Repo` |
| `docs/_templates/PROMPT-TEMPLATE.md` | 工作树/契约字段、当前 Git 根命令、执行代理边界、验证负责人；删除「只在本地 commit」；计数改 PowerShell 绝对路径与 `wc -l` 口径；D0 改 `HEAD` |
| `docs/_templates/REPORT-TEMPLATE.md` | 执行/验证/审查字段、门禁与文档检查分离、完整失败名单、审查发现节 |
| `docs/_meta/index-picks.tsv` | 移除 stale `CURRENT-STATE` 必读行；同步 SESSION-PROTOCOL 描述 |
| `docs/DECISIONS-PENDING.md` | D-03 归入已排除（D′-S1 已选、分支阶段 1 no-go、决策会话停止）；D-20 与「拖选绘制面积」去重合并；D-05/D-06 行号机械修正为 `CLAUDE.md:725/726` |
| `docs/sessions/2026-11-21-nominal-step/SESSION-STATUS.md` | summary/open_scope/evidence 区分 0.9.166 已验收与 0.9.167 待验收；补「两组各约 15 秒」来源为 `drag-scope/PROMPT.md:118` 与 `nominal-step/FINAL-REPORT.md:88`；保留 state/accepted 字段 |
| `docs/_meta/session-summaries.tsv` | 同步 nominal-step 摘要 |
| `docs/INDEX.md` | 仅由 `VDocIndex --write` 生成 |

### 3.2 新建文件（3 个，均在允许目录内）

| 文件 | 改了什么 |
|---|---|
| `docs/sessions/2026-12-02-workspace-w0/PROMPT.md` | 用户批准的桌面 W0 PROMPT 副本 + 批准与任务树记录；验收条件未改写 |
| `docs/sessions/2026-12-02-workspace-w0/REPORT.md` | 本报告 |
| `docs/sessions/2026-12-02-workspace-w0/SESSION-STATUS.md` | 初始 `planned`，交付后 `delivered`；不写 `accepted` |

行数变化可用 `git diff --numstat` 复核；`docs/INDEX.md` 与 `REPORT.md` 在定稿后由生成器/报告本身更新，不再手抄固定数字。

---

## 4. 证据

### 4.1 预检（开工时）

```powershell
git status --porcelain
git rev-parse --show-toplevel
git rev-parse HEAD
git branch --show-current
```

关键输出：

```text
status: 空
root:   D:/deepseekwork/_wt-workspace-w0
HEAD:   41984caf41cece88db652386089d0883e52b6b61
branch: docs/workspace-startup-w0
```

### 4.2 根解析（从树根与 src 子目录）

```powershell
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()
```

```text
ROOT=D:/deepseekwork/_wt-workspace-w0
SRC_ROOT=D:/deepseekwork/_wt-workspace-w0
SCRIPT=True
PROBE_DIR=True
DOCINDEX_CLASS=True / DOCMETA_CLASS=True
```

同一组检查从 `src` 子目录再跑一次，`ROOT` 仍为任务树根；只读，不启动安装 / 打包。
计数命令也从根与 `src` 各跑一次，结果一致：`V*.java=134`、`*.java=149`、行数（`wc -l` 口径）=`46,035`、已跟踪 `*.md`=`295`。日志：`.scratch/workspace-w0/round2-counts.txt`。

新增 / 修改的 PowerShell 可执行片段（root、门禁、D0、计数、`VDocMeta`）用 PowerShell AST 解析，5 段全部 `PARSE OK`；`PROMPT-TEMPLATE` 的完整命令块也 `PARSE OK`。`CLAUDE.md` 首屏整块含 `<版本>` / `<底包.jar>` 模板占位，按设计**不声称可直接执行**，只声称 root / 门禁 / D0 / 计数片段可解析；安装与打包示例默认未授权。日志：`.scratch/workspace-w0/round2-command-parse.log`。

### 4.3 范围不变

```powershell
git diff --exit-code HEAD -- src tools build src/main/resources
git diff --exit-code HEAD -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

```text
SRC_TOOLS_BUILD_EXIT=0
D0_EXIT=0
DIFF_CHECK_EXIT=0
CACHED_CHECK_EXIT=0
```

本轮修正后再核对一次：`SRC_TOOLS_BUILD_EXIT=0`、`D0_EXIT=0`、`git diff --check` / `git diff --cached --check` 均为 0；日志 `.scratch/workspace-w0/round2-range-and-d0.log`。

`src/tools/build` 的 `git ls-files -s` 条目在开工与交付时逐字节相同：两份快照按 `splitlines` / 非空行实测均为 **308 行**（不是 309），SHA256 均为 `97c8a62940f2c4d7c19967e23ced67c81a8ba52a2445aecdb82710ea106f2e2d`。复核命令：`wc -l` 与 `sha256sum` 对 `.scratch/workspace-w0/blob-entries-before.txt` / `blob-entries-after.txt` 各跑一次。

### 4.4 文档链接审计（复用 docs-governance）

```powershell
python <docs-governance>/scripts/audit-docs.py --root D:/deepseekwork/_wt-workspace-w0 --scope artifacts
```

```text
AUDIT_EXIT=1
4 条断链，全部是已知基线：
docs/archive/README.ja-JP.md -> ../../releases
docs/archive/README.ko-KR.md -> ../../releases
docs/archive/README.zh-TW.md -> ../../releases
docs/sessions/2026-11-06-release-0.9.138/RELEASE-NOTES.md -> ../../2026-11-06-a1-visual-line/REPORT.md
```

没有新增断链；这 4 条在本轮白名单之外，未修改。本轮修正后按已跟踪快照重跑，结果仍是同样 4 条；日志：`.scratch/workspace-w0/round2-link-audit.log`（旧日志 `link-audit.log` / `link-audit-final.log` 保留，不覆盖）。

### 4.5 门禁执行说明（两次串行，第一次是流程失误被现场抓住）

第一次全量门禁运行时，执行会话在门禁启动后**继续编辑**了 `docs/SESSION-PROTOCOL.md` 与 `index-picks.tsv`，导致 `VDocIndex P-3` 报「INDEX 与当前文档不一致」1 处。这是**流程失误**（违反「写者停止后才跑门禁」），不是预先设计的变异测试；它同时构成一次**现场反证**：P-3 确实能抓住「文档改了、索引没跟上」。该次运行作废，日志保留为：

- `.scratch/workspace-w0/gate-run1-invalidated.log`（SHA256 `100f849dac65f647a9ea116a37a6d025c3287ca7c3063f28036a89231292b2aa`）
- `.scratch/workspace-w0/gate-run1-invalidated.exit`（exit 1）
- `.scratch/workspace-w0/gate-run1-invalidated.note`

随后重新生成 `INDEX`，在文档冻结后串行重跑唯一权威门禁。第二次运行期间未再编辑任何项目文件：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:/deepseekwork/_wt-workspace-w0/tools/settings-probe/build-v-probes.ps1 -Repo D:/deepseekwork/_wt-workspace-w0
```

**本轮重启后的文档修正没有再跑全量门禁**：源码未变且既有计时失败按环境敏感记录，未为追绿重跑；不预测复跑结果。§5 的全量数字来自上述第二次运行，日志绑定源码指纹；最终文档只单独跑 `VDocIndex` / `VDocCheck` / `VDocMeta`，两者的绑定对象不同。

---

## 5. 门禁数字

- 最终全量门禁最后一行：`V-PROBES RESULT: FAILED（2 个探针未通过）`
- 最终全量门禁 exit：`1`
- 日志路径：`.scratch/workspace-w0/gate.log`（SHA256 `cf54dc727a5aa5e46800e5ed2736f885e1e45b8578d4ef9b22fb609233841727`，19,789 字节）
- 门禁绑定的源码指纹：`HEAD=41984caf41cece88db652386089d0883e52b6b61`，`git diff --exit-code HEAD -- src tools build src/main/resources` = 0
- 文档检查（全量门禁内）：`VDocCheck 4/0`、`VDocMeta 7/0`、`VDocIndex 10/0`
- 本轮最终文档检查（2026-12-02 修正后**单独串行**，不是全量门禁）：`VDocCheck 4/0`（exit 0）、`VDocMeta 7/0`（exit 0）、`VDocIndex 10/0`（exit 0）；日志 `.scratch/workspace-w0/round2-final-doc-check.log`、`round2-final-doc-meta.log`、`round2-final-doc-index.log`（同内容的先前一轮日志 `round2-doc-*.log` 保留）

**全量门禁不是本次定稿文档的重新运行**：它绑定的是 `41984ca` 的产品源码 / 探针指纹；本轮只改文档，`src tools build src/main/resources` 仍为 0 diff，因此没有为 `VSleep` / `VSleep2` 环境红再跑一遍。

**完整失败名单（不省略）：**

| 探针 | exit | PASS | FAIL | 明细 | 性质 |
|---|---:|---:|---:|---|---|
| `VSleep2` | 1 | 1 | 2 | W-2：Timer(5)=15.50ms、Timer(16)=31.00ms；W-3：sleep 中位 15.54ms | 既有环境敏感（本机计时粒度） |
| `VSleep` | 1 | 2 | 2 | S-2：sleep(8)=8.51ms、sleep(12)=15.21ms、sleep(16)=30.83ms；S-4：Timer 约 15.63ms | 既有环境敏感（本机计时粒度） |
| `VRegr2` | 1 | 13 | 2 | R-5：`typingSmoothness` 不进预设匹配；R-6：该字段不派生副本 | 既有 informational，不计入失败门 |

没有其他非零退出探针。`VSleep` / `VSleep2` 本轮按既有口径单列，**没有为了变绿重跑或修改断言**。

基线复用说明：主库 `D:/deepseekwork/neovim-cursor-pr/.scratch/p3-review-2026-12-02/gate.log` 是 `41984ca` 的 `ALL PASS` 记录（SHA256 `489aaecbe1d21d58d2314187ee9bd852d3298022adadbaa369dd8e34cb5231b6`），与本任务树同 HEAD、同 `src/tools/build` 指纹；但本报告**没有**把它当作本任务树的实跑基线，最终结论来自上表第二次运行。

---

## 6. 反证 / 事故记录（不是设计好的变异测试）

本轮 `type: docs`、`behavior_change: none`，没有生产代码或探针断言改动，因此**没有做**产品行为意义上的变异测试。不要为了凑「变异测试」把流程失误写成设计。

真实发生并保留的现场反证：

| # | 事实 | 哪个检查红 | 怎么恢复 |
|---|---|---|---|
| 1 | 第一次全量门禁启动后，执行会话继续编辑 `SESSION-PROTOCOL.md` / `index-picks.tsv`，未同步 INDEX | `VDocIndex P-3` 红（1 处不一致） | 保存失效日志与 exit 1；重新 `VDocIndex --write`；冻结文档后串行重跑 |

这证明 INDEX 的生成式校验确实能抓住「文档改了、索引没跟上」，不是空转；但它的性质是**流程失误 + P3 现场反证**，不是预先设计的变异。两份日志（作废首跑与最终运行）、原 exit 1 和全部 `VSleep` / `VSleep2` / `VRegr2` 名单都保留，不删除、不刷绿。

---

## 7. 未验证项

- **独立审查已完成。** 第一轮发现 1 HIGH（同人验证职责冲突）、1 MEDIUM（仍有写死主库命令）、1 LOW（引用/行号），已在 §9 记录并修正；最终只读复核（`agent-af180c3ac9901fb08`）结论 PASS、0 阻塞、无 CRITICAL/HIGH/MEDIUM 遗留，原文存 `.scratch/workspace-w0/round2-independent-review.md`。
- **全量门禁没有为本次定稿文档重跑。** 产品源码 / 探针 / 脚本未变；§5 的全量数字绑定原 `41984ca` 源码指纹，不是最终文档的重新运行。最终文档只单独跑三个文档探针。
- **W1 未执行。** `leadingSnap` 源码注释、README、`PARAMETER-MAP`、`ARCHITECTURE` 的旧链路/占位说明未修改。
- **W2 未执行。** `tools/workspace-check.ps1` 预检工具与失败注入未做。
- **W3 未执行。** 脱离旧聊天的冷启动开发演练未做；因此工作区仍是 L1，不是 L2。
- **实机 / IDE 验收未做。** 本轮是文档与流程修正，没有安装、没有实机观感验收。
- **`2026-11-20-first-paint-wallclock` 的分支报告只读取证。** 通过 `refs/heads/fix/first-paint-wallclock` 读取 `REPORT.md` 确认阶段 1 no-go；没有扫描其他工作树或分支，也没有把该分支文件搬进 main。
- **链接审计只覆盖当前已跟踪快照。** 4 条历史断链保留；没有对仓库根递归扫描其他工作树，也没有新增第二套链接检查器。
- **`VRegr2` R-5/R-6 仍是既有功能缺口。** 本轮没有修，也没有把 informational 伪装成通过。

---

## 8. 遗留

- W1：按精确源码白名单做注释/架构核真；先处理 `leadingSnap` 范围句、README 占位说明、`PARAMETER-MAP`、`ARCHITECTURE` 的时钟链。
- W2：实现只读 `tools/workspace-check.ps1`，覆盖错树、缺依赖、旧日志、未跟踪 docs、白名单越界。
- W3：两次冷启动演练，才可讨论 L2。
- `nominal-step` 的 `open_scope` 仍是 0.9.167 两组逐字验收与拖选残影定义/代价；不由本轮关闭。
- `D-03` 已按分支报告记为 no-go 并停止，不再要求用户从零选锚点；若后续要重启 paint-stall 方向，应由决策会话另写新 PROMPT。
- `D-20` 已与「拖选绘制面积」去重；0.9.167 是否达到预期由 `D-10` 实机验收，不另设待裁决项。

---

## 9. 审查发现及处理

| # | 发现 | 级别 | 处理 / 证据 |
|---|---|---|---|
| 1 | `CHANGE-CONTRACT.md` §1.1（修正前第 32 行）写「验证负责人不能是执行 writer 自己」，与 PROMPT / 工作流「执行 writer 是唯一验证负责人、停写后串行跑门禁」冲突 | HIGH（职责冲突） | 主决策裁定：这是执行时擅加的限制，不是原门禁归属；删除该限制，改为「明确指派 + 阶段互斥（停写、冻结 diff）+ 独立审查必须未参与实现」。同步 `SESSION-PROTOCOL`、根入口与模板；原门禁仍记为执行代理实跑，不改写历史归属 |
| 2 | 同类错树命令仍有残留：`AUTHORITY.md` §8、`CHANGE-CONTRACT.md` §2.5 写死 `D:\deepseekwork\neovim-cursor-pr`，元数据门禁用相对 `build/v2-probe/probe` | MEDIUM（错树） | 改为当前 Git 根 + 显式 `-Repo` / `-Dneovide.repo` + `Join-Path $repo` 绝对 classpath；不改门禁算法 |
| 3 | `nominal-step` sidecar 的「两组各约 15 秒」引用只指向 `drag-scope/REPORT.md`，未给出真实来源；`DECISIONS-PENDING` D-05/D-06 行号因本轮 `CLAUDE.md` 排版漂移 | LOW（引用） | 补正来源为 `drag-scope/PROMPT.md:118` 与 `nominal-step/FINAL-REPORT.md:88`；D-05/D-06 机械改到实际当前行（`CLAUDE.md:725/726`），问题 / 决策不变，不动 `state` / `accepted_*` |
| 4 | `REPORT` §4.3 把 `src/tools/build` 的 blob 条目写成 309 | 自校（事实） | 按 `splitlines` / 非空行实测为 **308**；前后 SHA 相同（`97c8a62…`），已在 §4.3 更正 |
| 5 | `REPORT` §6 把「门禁运行中继续编辑」写成设计好的变异测试 | 自校（诚实性） | 改为「流程失误 + P3 现场反证」，保留两份日志、原 exit 1 与全部 `VSleep` / `VSleep2` / `VRegr2` 名单，不删不刷绿 |
| 6 | 第一轮审查后的最终只读复核 | 已完成 | 独立复审（`agent-af180c3ac9901fb08`）只读核对最终 diff 与契约：PASS、0 阻塞，无 CRITICAL/HIGH/MEDIUM 遗留；原文存 `.scratch/workspace-w0/round2-independent-review.md`。未 commit / push / 安装 / 移动 |

---

## 10. 建议下一轮 PROMPT 的重点

1. **W1 注释与架构核真**：给出 56 个生产类的精确白名单与冲突表；先修 `leadingSnap` 三路径注释、README/PARAMETER-MAP 占位、ARCHITECTURE 的 `updateClocked` 六参链路；用同 JDK、同 classpath 的 class 对照证明零行为。
2. **W2 开工预检**：只读 `workspace-check.ps1`，先手工验证错树/缺依赖/旧日志/未跟踪 docs/越界五类失败，再接 SessionStart（需独立审批）。
3. **W3 冷启动验收**：两次脱离历史聊天的演练，必须能红、能恢复、最终无新增红；达标后才讨论 L2。

---

## 11. 会话状态

- 同目录 `SESSION-STATUS.md`：`state: delivered`，表示本轮交付给主决策，**不代表通过或用户验收**。
- 本文件已记录重启续接、第一轮审查的 1 HIGH / 1 MEDIUM / 1 LOW 及实际修正；最终只读复核已完成（PASS、0 阻塞，原文见 scratch），不构成用户验收。
- `accepted` 只能由用户明确验收触发；本报告不自行填写 `accepted_date` / `accepted_version` / `accepted_scope`。
- 未 commit、未 push、未安装、未删除、未移动、未改 remote / 代理 / 全局配置。
