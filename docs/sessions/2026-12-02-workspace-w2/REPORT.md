# REPORT · 2026-12-02 · W2 手动只读开工预检

## 结论与交付边界

W2 工具和项目教训已完成，状态为 **delivered，不是 accepted**。最终版本由主决策独立实跑：`RESULT: GREEN (547 checks)`，exit 0，0 FAIL、0 SKIP。预检只核当前工作树、声明写权、任务依赖与调用方证据输入是否匹配，不证明产品门禁真实执行，不代替用户验收。

唯一一轮产品全量真实结果为 **FAILED（2 个探针未通过）**，exit 1：VSleep2、VSleep；另 VRegr2 的 R-5/R-6 失败为既有 informational。不为追绿重跑计时，不改产品、D0 或现有探针断言。

第二轮安全独审 PASS；第二轮代码独审原结论仍为 fix-required。最后 1 MEDIUM + 2 LOW 已精确修正并由主决策核差异、独立回归 547 项；没有第三轮独立审查，不声称代码终审 PASS。Git 实际收口另见本文末节。

## 授权、职责与原因

用户原话：「开始w2呗 提交 推送 合main由你决定 按正常流程来 这轮我建议顺便把上轮踩坑点计入项目记忆，然后开始w2」。沿用原任务树与 auto/dfmodel，最多同时 3 名，禁止子代理再次委派；主决策独占最终验证和 Git 操作。

开工风险来自工作树定位、隐含写权和旧证据被误当本轮通过，不是缺少另一套产品测试。因此新增手动只读预检，继续复用原权威全量与文档门，不建规则平台、常驻服务、hook、自动远程查询或机械锁。W3/W4/W5 未启动，不宣称 L2。

W1 教训已写入既有 `docs/WORK-DISCIPLINE.md` §八六条，不另建长期状态源：代码事实不代替用户裁决；class 等价不代替注释语义；FAILED/informational 不包装 PASS；writer 独占文件与验证前停写；真实工作树/索引定位；报告与状态同步。复用 AUTHORITY 权威模型，STATE 是可过期快照入口，三处 VDocCheck 状态守门不变。

## 改动清单

| 文件 | 改动及边界 |
|---|---|
| `tools/workspace-check.ps1` | 新增 967 行手动只读预检，无第三方模块 |
| `tools/test-workspace-check.ps1` | RED 提交 470 行，最终 776 行；精确断言、反例、Git 夹具与真实树只读核验 |
| `CLAUDE.md`、`START-HERE.md`、`docs/WORKFLOW.md` | 当前根上的手动预检入口，含 ExecutionPolicy Bypass，不替代全量 |
| `docs/WORK-DISCIPLINE.md` | §八六条教训及权威/证据口径 |
| `docs/DECISIONS-PENDING.md` | 仅 D-05/D-06 来源由漂移行号改章节，不改裁决 |
| `docs/_meta/index-picks.tsv` | 仅已有 WORKFLOW / WORK-DISCIPLINE 描述 |
| `docs/INDEX.md` | 既有 VDocIndex 生成，不手改 |
| 本会话 PROMPT / REPORT / SESSION-STATUS | 自包含契约、真实证据与 delivered 状态 |

主工具有意超过 800 行软限：路径/schema、Git NUL、保守 AST、完整证据集合及明确错误出口集中在无依赖入口中；不为压行数引入框架或开启另一轮重构。测试为独立夹具套件。覆盖率未测，不把 547 个检查等同于 80% 代码覆盖率。

## 接口与安全语义

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools/workspace-check.ps1 -Repo <当前工作树根> -Type tooling -Json
```

可选参数 Repo、Type（observe/docs/tooling/source/refactor/packaging/behavior）、Contract、Evidence、Libs、Javac、BaseJar、Json。

- exit 0：预检无 FAIL/ERROR，可有 WARN；exit 1：契约/依赖/证据不满足；exit 2：参数/schema/解析/环境无法解释。JSON stdout 为单个对象。
- 不联网、不写文件/索引、不编译/运行门禁、不安装、不加锁、不自动修复；remote.checked=false、sync=unknown、concurrency=not_locked。
- 自动 Repo 来自 cwd Git 根；显式坏 Repo 立即 exit 2，不回退主库。Git 使用 ArgumentList、UTF8、NUL、no-optional-locks，禁用 pathspec 魔法，rename 新旧路径均检查。
- Contract schema 1 严格核 expectedHead/expectedBranch/allowedPaths/declaredDirty/writers。已有 dirty 声明不授覆盖权；writer 必须为 allowed 内精确文件，大小写不敏感重叠拒绝。拒绝逃逸、.git、嵌套树、通配符、冒号/ADS、尾点空格及可见 reparse。
- Evidence schema 1 只接受 sha256-files-v1；scope 非空且 tracked 展开非空，files 与其 tracked 集合精确一致。核 root、HEAD、内容 SHA、自报 exit；缺漏、多余、修改、未跟踪/ignored 生产输入均拒绝。不执行或回显 command，不输出 gatePassed；self_reported=true，省略为 not_checked，scope 外不推断通过。
- source 等按类型核 JDK>=21、平台 jar，packaging 另核显式非空 BaseJar；只读 release 元数据，不运行调用方 Javac。behavior 不读 APPDATA，观感仍 manual_required。
- 注册数只解析原 build-v-probes.ps1 常量 AST 子集，不执行、不复制名单。动态/隐藏赋值、变量写命令及相关别名保守拒绝，不保证任意 PowerShell 静态安全。真实树 133 注册 / 134 V 文件 / 149 Java。observe/docs 的 gate 缺失或不可分析仅 WARN；tooling/source 等 FAIL。缓存仅 WARN，mtime 新不代表已测。
- 无锁重查父路径/文件 reparse 只是停写前提下尽力预检，不承诺抵抗主动并发瞬时替换。显式外部 Contract/Evidence 和 JDK/Libs/BaseJar 为调用方指定元数据读面，不是沙箱。

## RED → GREEN 与反证

证据均在任务树 `.scratch/workspace-w2/`，不随源码提交，夹具和历史失败保留不删除。

| 阶段 | 实际结果与证据 |
|---|---|
| 初始有效 RED | `red-corrected-20261202-114130-23098/red.log/.exit`：84/167 失败，均 MISSING_TOOL，无其他失败，Parser 0，exit 1 |
| RED 提交 | de3a1a6d86c782bef215fc3885bfa63445638624，仅测试；父为 W0/W1 保存提交 344bd027866920c5da2d4db4cc9d0f23baa915ed |
| 第一版 | 执行者与主决策独立各 GREEN 362，0 FAIL / 0 SKIP |
| 首轮修正反证 | `review-fix-red-final2-20261202-125345/run.log`：旧 794 行工具 + 加严测试，42/531 失败；中间语法错误夹具日志作废保留，不计反证 |
| 首轮修后 | `review-fix-green3-20261202-125603/run.log` GREEN 531；主决策 `main-final-selftest.log` 独立再跑 GREEN 531 |
| 第二轮反证 | `round2-red-old950-20261202-132110/red.log`：旧 950 行工具 + 最终测试 8/547 失败，恰 E15c/E23/E24/E24b 的 exit/gate-ast |
| 最终执行者 | `round2-green-20261202-132356/green.log`：GREEN 547，exit 0，0 FAIL / 0 SKIP |
| 最终主决策独立验证 | `main-delivery-selftest.log/.exit`：GREEN 547，exit 0，0 FAIL / 0 SKIP |

底座错误先修再实现：Write-NewFile 返回真实路径、linked worktree 索引通过 git-path 定位、NoJson 不跳过回调、B20 补合法 allowed、D9 指正确夹具、rename 双路径、缓存测试修改 class 自身 mtime。A5 用 GIT_CEILING_DIRECTORIES 构造真正非 Git 目录，exit 2 断言未放宽；A7 只把 PASS detail 改中性 pattern。新增/替换断言为加严，不改方向掩盖工具缺陷。

真实根/src 自动定位、docs/source exit 0、坏 Repo exit 2 与 JSON 解析均实跑。`root-src-readonly.json` 保存 index/status/tracked 前后不变；最终 R1/R2 也核真实树 tracked 字节、实际 index、status 不变。测试自身只在新唯一 scratch 夹具 init/add/commit，命令级身份，不改项目/全局配置。

最终 SHA256：

```text
workspace-check.ps1      92bf7588fadbbd0032254ee1b8c6137360249ecc6b0e28825043941a70cfc7d0
test-workspace-check.ps1 14cc06bbbc498eef662f9b2e09d8267311602c20fc34b2735e44a89edae5b730
```

## 唯一产品全量：真实失败，不追绿

运行权威入口 `pwsh -NoProfile -ExecutionPolicy Bypass -File tools/settings-probe/build-v-probes.ps1 -Repo <任务树根>`。JDK/javac 25.0.2、目标 Java 21、PowerShell 7.6.10、381 平台 jar。

- 133 主类：130 exit 0、3 非零；硬门失败 2，另 1 非零为 informational。
- VSleep2：exit 1，PASS 1 / FAIL 2。W-2 Timer(5)=15.58ms、Timer(16)=30.82ms；W-3 sleep(5) 中位 15.56ms（偏差 +10.56ms）。
- VSleep：exit 1，PASS 2 / FAIL 2。S-2 sleep(8/12/16) 中位 8.50/15.26/30.84ms；S-4 Timer(5)=15.54ms，sleep(5)=5.51ms。
- VRegr2：exit 1，PASS 13 / FAIL 2，既有 informational。R-5 typingSmoothness 不进 match；R-6 不派生副本。不判作过期断言，不替用户决定产品方向。
- 最后行 `V-PROBES RESULT: FAILED（2 个探针未通过）`，exit 1。
- gate.log SHA256：`c19c75d42e02fcd6a3f23e5e1f782a7c184c9b898266abb27137112b668aec6f`；完整失败和逐类 exit 见 gate-summary.json。

运行期间冻结输入漂移 0；产品 src / tools/settings-probe / build 共 247 个 tracked 文件逐 SHA 不变，D0 零 diff。全量后工具、PROMPT 与文档继续修正，旧全量不证明最终工具/文档；工具由修后 547 自检支撑，文档另走最终三门。没有并发全量或计时追绿重跑。

## 独立审查及修复边界

首轮 code/security 均 fix-required，共 7 项：declaredDirty 目录匹配反向、AST 大小写/隐藏重绑定、evidence.state 全局污染、弱断言、Git pathspec 假绿、ignored 输入漏检、哈希前 reparse 复查。批量修后旧工具 42/531 RED、新工具 GREEN531；原返回保留 review-round1.json、review-fix-results.json。

第二轮 review-round2.json：security PASS；code fix-required，1 MEDIUM（计算变量名/别名/Set-Item 漏检）、2 LOW（PASS 文案、三处命令缺 ExecutionPolicy）。最后精确修复：变量写命令与别名整体保守拒绝，Set-Item/si 保守拒绝，显式 variable: Item 写拒绝；新增四组反例；只修中性文案和三处新命令。last-fix-results.json 与主决策独立 547 自检支撑闭环，据此决定提交集成。不另开第三轮，不回写原 verdict。

## 文档验证与 Git 收口

REPORT 与 delivered 同步后，原 VDocIndex 已重生 INDEX（253 行，write 9/0）。前轮收尾日志保留在 `.scratch/workspace-w2/report-closeout-3501gdnq/`；2026-12-03 复验的完整命令、exit、日志 SHA 与范围检查见 `.scratch/workspace-w2/report-final-corrected-vejl90u7/verification.json`。实际为 VDocCheck PASS 4 / FAIL 0、VDocMeta PASS 7 / FAIL 0、VDocIndex check PASS 10 / FAIL 0，exit 均 0；301 个已跟踪 Markdown、646 个 tracked 文件。这些结果不等于产品全量通过。

复验中发生一次**主决策验证命令的环境误设**，不是新工具或文档回归：将仅供直接 Git 调用的 `GIT_LITERAL_PATHSPECS=1` 同时传给 Java 子进程，使 VDocIndex 内部 `git ls-files -- '*.md'` 把通配符当字面路径，枚举为 0 份 Markdown，实际报 PASS 7 / FAIL 3、exit 1。失败日志保留在 `.scratch/workspace-w2/report-final-zlmylbpx/VDocIndex.log`，不删除、不包装成通过。只读对照确认该变量开启时枚举 0，移除时枚举 301；仅纠正验证包装层的进程级环境，串行三门得到上述 4/0、7/0、10/0。没有修改 VDocIndex、新工具、断言或全局/项目配置。本文补记后的最终核验输出另存 corrected 证据目录下的 `post-report/`，不覆盖先前日志。

`final-scope-verification.json` 是早先提交前检查的历史快照，**不代表当前暂存内容与工作树完全一致**。本次 corrected 复验实核如下：

- 暂存恰为 12 个白名单文件；只有 REPORT.md 的工作树版本较暂存版更新（status `AM`），其余 11 文件 Git blob 一致；本轮不暂存。
- 产品 src / tools/settings-probe / build 共 247 文件逐 SHA 漂移 0；两个 W2 脚本 SHA 与最终 547 自检记录一致。本次只复核该自检日志和脚本指纹，不声称重新执行了 547 项自检。
- D0 在工作树与暂存区对 41984ca 均零 diff；普通/暂存 `diff --check` 均 exit 0。
- 646 个 tracked 文件内容快照链接审计 exit 1：仍恰为原 4 条历史断链，新增 0。具体为 archive 日/韩/繁中 README 指向 releases、0.9.138 release 的跨会话 REPORT 引用；不是全链接绿，未扫描夹具树。
- 三门及链接核验期间 tracked 输入漂移 0，HEAD、main 引用与 Git index 均未变；index SHA 前后同为 `75bf9760bfa3edd3f42628e099465ed080d2b14e1745bfa9bcab979262c61a8e`。此前秘密模式扫描命中 0，但不是绝对无秘密的证明。

**上一报告收尾轮的 Git 快照（非后续执行授权）**：当时 HEAD 为 de3a1a6（W2 RED），main 引用为 41984ca；GREEN 未提交、main 未快进，未推送或重新在线核验远程。该轮仅写 REPORT 与本地门禁证据，没有执行 `git add`、commit、push 或 merge。产品全量仍为 FAILED2，VRegr2 仍有 informational 失败；最后代码独审 verdict 为 fix-required，末次精确修正未做第三轮独审。

### 2026-12-03 Git 收口授权与提交前核对

用户本轮明确要求「收口 W2 Git」，承接 W2 原授权的提交、推送和 main 集成；覆盖上一报告收尾轮的暂缓 Git 限制，不授权正式 W3、安装或清理。主决策独占 Git 写操作，仅提交 W2 的 12 个白名单文件，保留 RED 历史，不 squash、不强推、不改 remote，不推 origin 上游。

提交前已重新实核：最终两个脚本 SHA 与独立 GREEN547 输入一致；产品 247 文件零漂移、D0 零 diff；main 无跟踪改动，53 个已提交增量路径加本轮白名单与 main 未跟踪资料无冲突；9 份主库历史文档指纹保持。W3 两份准备文件保持未跟踪且不纳入本轮。真实远程 main 经显式 SSH443 `ls-remote` 确认为 41984ca，目标为 pawamamama 仓库。既有 code-reviewer / auto/dfmodel 的 Git 范围核对为 ready，**仅是范围与授权核对，不是第三轮代码独审**。

本轮证据目录 `.scratch/workspace-w2/git-closeout-s0le5z_3/` 保存基线、范围核对和真实执行记录。

### 本轮已执行的 Git 集成与验证

- GREEN 提交：`96590d57c19374b37c409713046f097208f1fc56`，`feat: add W2 read-only workspace preflight`。准确提交 12 个白名单文件，最终 REPORT 已重新暂存；W0/W1 保存提交 `344bd02` 和 RED 测试提交 `de3a1a6` 均在祖先链上，未 squash。
- main 已通过 `merge --ff-only refs/heads/docs/workspace-startup-w0` 从 41984ca 快进至上述 GREEN 提交；没有真实 merge 提交、冲突策略或强推。任务树和 main 的 646 个跟踪路径逐一核对 Git blob，均与该提交一致；两树跟踪状态干净。
- 集成后最初的“原始字节全部相等”检查曾失败：两树有 87 个文件仅 LF/CRLF 不同，其中 14 个属于受保护产品集合。该失败保存于集成日志，随后逐文件确认仅为换行差异，Git 内容一致；**不声称两树原始 SHA 全相同**。任务树 247 个产品文件仍与原全量输入逐 SHA 一致；main 的原始字节另行冻结，不能冒用任务树旧 SHA。未修改换行或 Git 配置来追求字节相同。
- 使用 main 自带的新工具，docs、source 和 src 子目录自动定位三次实跑均 exit 0（可含 WARN），root/HEAD 均为实际 main；没有用任务树外置脚本替 main 冒充已集成。main 三道文档门分别为 4/0、7/0、10/0，exit 均 0；验证期间 tracked 输入、HEAD 和实际 index 未变。
- 主库原 9 份未跟踪历史文档逐 SHA 保留，任务树 W3 的 PROMPT / SESSION-STATUS 两文件仍未跟踪且原字节未变，没有混入 W2 提交。remote 配置未改；origin 上游未推送。

- 集成后主决策在 **main 自带脚本** 上独立执行完整自检：`RESULT: GREEN (547 checks)`，exit 0，0 FAIL / 0 SKIP；646 个 tracked 文件、HEAD、实际 Git index 前后不变。日志 `main-selftest.log` SHA256 为 `1b9b70e3117a2ae8887bf7ef47936ce99d9db28d1d9e6c9746cb144883d0f2b5`，执行参数与核对见同证据目录 `main-selftest-verification.json`。这不是正式 W3 冷启动，也没有重跑环境敏感产品全量。

GREEN 已通过显式 `ssh://git@ssh.github.com:443/pawamamama/neovim-cursor-for-jetbrains.git` 推送 `refs/heads/main:refs/heads/main`，exit 0；推送后 SSH443 `ls-remote` 与 GitHub commits/main API 两路读回均为 `96590d57c19374b37c409713046f097208f1fc56`。记录见 `push-green-verification.json`。未 force、未改 remote、未推 origin，上述 W0/W1 保存提交与 RED 提交均随祖先链保留。

本段执行结果以独立的仅 REPORT 文档提交保存，再快进 main、正常推送；该文档提交不在自身正文写死自己的 hash，以避免自引用循环。最终文档门、提交/集成/推送及远程读回另存本轮证据目录的 `final-closeout.json`，须与 `git rev-parse refs/heads/main` / 在线 readback 核对；本段不提前保证后续命令成功。正式 W3 仅准备、未执行；Git 收口也不等于用户 accepted。

## 未验证项与遗留

未测覆盖率、POSIX/大小写敏感卷、主动并发替换原子安全、任意 PowerShell 求值、IDE 观感、安装发布、干净 clone 重建或 Gradle 等价打包。哈希前 reparse 竞态分支没有能独立区分解析期拒绝的黑盒测试，仅静态确认，不称已证明的原子防线。Contract 不带 Evidence 时，Git ignore 隐藏的新生产输入不是完整性证明；Evidence 才检查声明 scope 内 ignored 输入。Git 子进程仍受调用环境影响。

未安装、未改 hook/全局配置/remote、未删移/清理、未改 Java/D0/产品断言。W0/W1 历史报告不回写。用户是唯一 accepted 裁决人，commit/push 不等于验收。
