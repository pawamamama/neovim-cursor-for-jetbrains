# 项目状态（STATE）

> **本文件是 P0 阶段的状态实测快照，不是门禁唯一真值。**
> 门禁仍守 `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` 三处；
> P1 已在 CLAUDE/START/NEXT 加 STATE 指针并同步版本/探针；门禁仍守三处，STATE 是实测快照。
> **三处已同步为 v0.9.168 / worktree 12 / 探针 134。** 改版本号或探针数仍必须同步那三处，
> 否则门禁会红。
>
> **U0 决策（2026-12-01 用户确认）：** 本地保持不 push；worktree 只列清单；4 个未跟踪会话继续未跟踪；P1 保留三处 + STATE 指针。2026-12-02 已推送 P0/P1/P6 docs。
>
> 生成时间：首版生成 2026-12-01 14:40 UTC；本文件随提交更新，HEAD 与未推送数以命令为准。
> 每项都标注了来源命令；数字来自本轮实测，不是手抄上一版。
>
> **2026-12-02 W1 边界**：本轮只做注释与共享文档核真，**未安装、未 commit/push**。
> 已装版本仍以本表实测为准；W1 注释不构成发布内容，也不代表观感验收。

## 当前治理进度（2026-12-03：W4 收尾 / W5 已交付未验收）

> 本节只是阶段指针，**不替代**下面的 P0 实测表；P0 表是 2026-12-02 的**历史快照**，
> 本轮的 W4/W5 事实只在下面这张阶段表里更新，不改动 P0 表里的装机快照。
> 工作树数、分支、HEAD 一律以命令实跑为准，不沿用旧数字。

| 阶段 | 截至 2026-12-03 的事实 | 证据 / 边界 |
|---|---|---|
| W0–W2 | 已提交并 ff-only 集成 main；main 基线 `ffa841b` | `docs/sessions/2026-12-02-workspace-w2/REPORT.md` |
| W3 | 主体演练已交付，严格 actual-index 全程字节不变未达；会话仍 `delivered` | `D:/deepseekwork/_wt-workspace-w0/docs/sessions/2026-12-03-workspace-w3/REPORT.md` |
| W4 | 只读盘点 + 329 项逐项方案已交付；**候选与旧资料均未搬移、未删除，用户未 accepted**；但历史验证产物删除事故**仍保留、未逆转**（`oldDeletionIncidentReversed=false`）；`executedTrue=0`、`allHistoricalRequirementsMet=false` | `D:/deepseekwork/_wt-workspace-w0/.scratch/workspace-w4/run-20261203/finalization/itemized-closeout/FINAL-STATE.json`；6 份会话文档仍在 W0 树未跟踪 |
| W5 | **已实现并验证交付，未 accepted**：新树 `D:/deepseekwork/_w5`，分支 `tooling/workspace-w5`，base `ffa841b`；最终构建脚本/测试在强化版 21 用例上 GREEN 21/0，原树与 650 tracked 干净 clone 均从源码打包成功，VBuildDecl 补测 9/0；产品全量仅一份 PASS1816/FAIL9（含计时与 VDocIndex 红，**不是全绿**）；**未 commit/push/merge、未安装** | `docs/sessions/2026-12-03-workspace-w5/REPORT.md`；`git -C D:/deepseekwork/_w5 rev-parse --abbrev-ref HEAD`；`git -C D:/deepseekwork/_w5 log -1 --format=%H` |

工作树：2026-12-03 实测 **16 棵已注册**（旧 15 棵全部保留），复核
`git -C D:/deepseekwork/_w5 worktree list | wc -l`。**16 只是当次采样，不是永久常量**，
以后以命令实跑为准。下面状态表里的「worktree 12」是 2026-12-02 P0 历史快照，**不是现状**。

## 状态表

| 项 | 值 | 来源 / 复核命令 |
|---|---|---|
| 已装 jar 版本 | **0.9.168** | 读 jar 内 `META-INF/plugin.xml` 的 `<version>`：<br>`unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml`（文件名恒为 `0.9.8.jar`，不能用文件名判版本） |
| 本地 main HEAD | **以 `git log -1 --format=%H` 为准，不写死 hash** | `git log -1 --format=%H` |
| 远程 fork main | **以 `gh api` 为准，不写死 hash** | `gh api repos/pawamamama/neovim-cursor-for-jetbrains/commits/main --jq '.sha'`（**不是**本地跟踪引用 `fork/main`） |
| tag | **`v0.9.168` → `dafffb6`** | `git tag -l 'v0.9.168'` + `git rev-list -n1 v0.9.168` |
| Release | **已公开**：<https://github.com/pawamamama/neovim-cursor-for-jetbrains/releases/tag/v0.9.168> | `gh release view v0.9.168 --repo pawamamama/neovim-cursor-for-jetbrains` |
| Release 资产 | `neovide-cursor-0.9.168-release-main.jar`，**361,328 字节**，sha256 **`a21401f5eab44f3e68f82cdabb6f84e65b86225be1424020b29e6652fd0ae451`** | `gh release view ... --json assets`（API `digest` 字段）；本地对照见 `build/SHA256SUMS-0.9.168.txt` |
| 未推送提交 | **以远程 main 为基线**：`git rev-list --count <gh api 返回的 main>..HEAD`；每次 push 后为 0，文档提交后可能为 1，以命令为准 | `gh api repos/pawamamama/neovim-cursor-for-jetbrains/commits/main --jq '.sha'` 取远程 main，再跑 `git rev-list --count <sha>..HEAD`；`git log --oneline <sha>..HEAD` |
| worktree | **12 个** | `git worktree list \| wc -l` |
| 探针文件 | **134 个 `V*.java` / 149 个 `*.java`** | `ls tools/settings-probe/V*.java \| wc -l`；`ls tools/settings-probe/*.java \| wc -l` |
| 注册探针 | **133 个**（`$mains` 静态计数，去重后） | `$mains` 数组本身 133 个唯一主类名、无重复；全脚本按 `grep -oE "'V[A-Za-z0-9_]+'" \| sort -u` 去重同为 133（`$informational` 的 3 个也在数组内，注释里的 `VTextFacts` 未加引号、不计入），不是数组重复登记。 |
| 生产源码 | **56 个 `*.java` / 29,834 行**（2026-12-02 本 worktree，`wc -l`，含 W1 注释） | `find src/main/java -name '*.java' \| wc -l`；`find src/main/java -name '*.java' -exec cat {} + \| wc -l` |
| D0 门禁 | **以命令为准** | 跑 `git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java`；输出为空且退出码 0 = 零 diff |

## 读法说明

- **远程状态不要用本地跟踪引用判断。** `git rev-list --left-right --count fork/main...HEAD`
  的结果会随本地提交增长，不要用此数字判断远程差异；这是本地 `fork/main`
  跟踪引用久未 fetch 造成的，**不是远程差异**。远程真实 HEAD 以
  `gh api repos/pawamamama/neovim-cursor-for-jetbrains/commits/main --jq '.sha'` 为准。
- **「未推送 N 个」以远程 main 为基线**：先用
  `gh api repos/pawamamama/neovim-cursor-for-jetbrains/commits/main --jq '.sha'`
  取远程 main，再算 `git rev-list --count <远程 main>..HEAD`；每次 push 后为 0，
  文档提交后可能为 1，以命令为准，不要手抄上一版。
- **`134 个 V*.java` 与 `133 个注册`不是同一口径。** 前者是磁盘文件数，后者是
  `$mains` 数组里的唯一主类名数；134 与 133 的差异来自 3 个无 main 的 helper（`V0Env` / `VFields` / `VUi`）与 2 个定义在其它文件里的 main（`VCrossShapeExperiment`@`VAddSetting.java`、`VMultiBranchDiag`@`VTrailCap.java`），不是数组重复登记；不要用文件数直接相减推「哪个没登记」。
- **版本号不要信文件名**：安装目录里的 jar 恒名 `jetbrains-neovide-cursor-0.9.8.jar`，
  必须读 jar 内 `META-INF/plugin.xml`。

## 维护

- 本文件在 P0 阶段只做「如实抄录实测值」，不取代三处状态块。
- P1 若决定切换为唯一真值，需要同步修改 `VDocCheck` 的 D-1/D-2/D-3 守卫对象与三处文档的
  指针；那是独立任务，不在 P0-B 范围。
