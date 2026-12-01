# 项目状态（STATE）

> **本文件是 P0 阶段的状态实测快照，不是门禁唯一真值。**
> 门禁仍守 `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` 三处；
> P1 按 U0 决策加 STATE 指针并同步 `VDocCheck`（D-1 版本 / D-2 探针数 / D-3 不写死 hash）。
> **三处当前仍为 v0.9.165 / worktree 7，故意未改。** 在 P1 完成前，改版本号或探针数
> 仍必须同步那三处，否则门禁会红。
>
> 生成时间：2026-12-01 14:40 UTC（本机 `date '+%Y-%m-%d %H:%M:%S %z'`）。
> 每项都标注了来源命令；数字来自本轮实测，不是手抄上一版。

## 状态表

| 项 | 值 | 来源 / 复核命令 |
|---|---|---|
| 已装 jar 版本 | **0.9.168** | 读 jar 内 `META-INF/plugin.xml` 的 `<version>`：<br>`unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml`（文件名恒为 `0.9.8.jar`，不能用文件名判版本） |
| 本地 main HEAD | **以 `git log -1 --format=%H` 为准**；本文件写入时为 `fbafc29`（P0 基线提交；之后写本文件的提交会让 HEAD 再前移一格，不要把这里的 hash 当现状） | `git log -1 --format='%h%n%H%n%s'` |
| 远程 fork main | **`dafffb6`**（`dafffb6312d337ca6a4d4002d64233bc2e7eeb77`） | `gh api repos/pawamamama/neovim-cursor-for-jetbrains/commits/main --jq '.sha'`（**不是**本地跟踪引用 `fork/main`） |
| tag | **`v0.9.168` → `dafffb6`** | `git tag -l 'v0.9.168'` + `git rev-list -n1 v0.9.168` |
| Release | **已公开**：<https://github.com/pawamamama/neovim-cursor-for-jetbrains/releases/tag/v0.9.168> | `gh release view v0.9.168 --repo pawamamama/neovim-cursor-for-jetbrains` |
| Release 资产 | `neovide-cursor-0.9.168-release-main.jar`，**361,328 字节**，sha256 **`a21401f5eab44f3e68f82cdabb6f84e65b86225be1424020b29e6652fd0ae451`** | `gh release view ... --json assets`（API `digest` 字段）；本地对照见 `build/SHA256SUMS-0.9.168.txt` |
| 未推送提交 | **以 `git rev-list --count dafffb6..HEAD` 为准**；P0 基线提交后为 **2** 个（`8b3ecf0` 修发布状态 + `fbafc29` P0 基线），提交本文件后会变 3 —— 这行数字会随本地提交增长，不要当现状 | `git rev-list --count dafffb6..HEAD`；`git log --oneline dafffb6..HEAD` |
| worktree | **12 个** | `git worktree list \| wc -l` |
| 探针文件 | **132 个 `V*.java` / 147 个 `*.java`** | `ls tools/settings-probe/V*.java \| wc -l`；`ls tools/settings-probe/*.java \| wc -l` |
| 注册探针 | **131 个**（`$mains` 静态计数，去重后） | `$mains` 数组本身 131 个唯一主类名、无重复；全脚本 grep 引号内 V 类名共 135，差额来自 `$informational` 的 3 个（`VOrder` / `VOrtho` / `VRegr2`）与注释 1 个（`VTextFacts`），不是数组重复登记。 |
| 生产源码 | **56 个 `*.java`** | `find src/main/java -name '*.java' \| wc -l` |
| D0 门禁 | **以命令为准** | 跑 `git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java`；输出为空且退出码 0 = 零 diff |

## 读法说明

- **远程状态不要用本地跟踪引用判断。** 本轮 `git rev-list --left-right --count fork/main...HEAD`
  输出 `0 99`，它会随本地提交增长（当前 `0 99` 量级）；这是本地 `fork/main`
  跟踪引用久未 fetch 造成的，**不是远程差异**。远程真实 HEAD 以
  `gh api repos/pawamamama/neovim-cursor-for-jetbrains/commits/main --jq '.sha'` 为准。
- **「未推送 N 个」是相对远程 `dafffb6` 的净差**：`dafffb6..HEAD` 的提交数就是它，
  `HEAD..dafffb6` 为 0；命令是 `git rev-list --count dafffb6..HEAD`，不要手抄上一版。
- **`132 个 V*.java` 与 `131 个注册`不是同一口径。** 前者是磁盘文件数，后者是
  `$mains` 数组里的唯一主类名数；132 与 131 的差异来自 3 个无 main 的 helper（`V0Env` / `VFields` / `VUi`）与 2 个定义在其它文件里的 main（`VCrossShapeExperiment`@`VAddSetting.java`、`VMultiBranchDiag`@`VTrailCap.java`），不是数组重复登记；不要用文件数直接相减推「哪个没登记」。
- **版本号不要信文件名**：安装目录里的 jar 恒名 `jetbrains-neovide-cursor-0.9.8.jar`，
  必须读 jar 内 `META-INF/plugin.xml`。

## 维护

- 本文件在 P0 阶段只做「如实抄录实测值」，不取代三处状态块。
- P1 若决定切换为唯一真值，需要同步修改 `VDocCheck` 的 D-1/D-2/D-3 守卫对象与三处文档的
  指针；那是独立任务，不在 P0-B 范围。
