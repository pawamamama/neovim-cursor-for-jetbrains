# PROMPT · 2026-12-02 · W1 注释与架构核真

> 本轮用户已授权启动W1并允许最多3个并发代理，指定 `auto-dfmodel`（网关实际ID：`auto/dfmodel`）。
> 原话：「你这边开始用子代理工作流开W1 注释与架构核真 这轮并发可以开3个 auto-dfmodel 用这个模型防止限流」
> 主会话保持决策，不直接改生产源码；执行由Workflow代理完成。

## 1. 基线、目标与非目标

- 唯一写入任务树：`D:/deepseekwork/_wt-workspace-w0`，原分支 `refs/heads/docs/workspace-startup-w0`，Git HEAD仍为P3提交。**不改名、不切分支、不commit、不合main、不push。**
- W0已有16文件修改与3个新会话暂存文件，是本轮必须保留的既有成果；不能以 `git diff HEAD` 冒充W1单独diff。
- 本轮真实基线：`.scratch/workspace-w1/baseline/`（638已跟踪文件快照）与 `baseline-manifest.json`（原始SHA、HEAD、status、暂存清单）。它包含W0未提交成果。
- 目标：56个生产类全部做注释候选扫描；对时钟/分支/设置/预览/绘制/遥测的高风险当前断言做源码、消费者与已有探针对照；纠正已确认错误，并同步当前架构/参数图/README。不能只输出建议而不修已确认错误。
- `behavior_change: none`。不改任何可执行Java token、字符串/text block、字段默认值、资源、配置、探针断言、方法签名、import/注解或构建参数。
- 非目标：修功能、调手感、重构大类、清死代码、迁移用户配置、W2预检工具、W3演练、W4归档工作树、修改D0、全库改日期或新造注释标记。

## 2. 角色和文件所有权

- 最大并发3。第一阶段三名writer分别核查 `.scratch/workspace-w1/ownership.json` 的 `motion`（16文件）、`settings`（22文件）、`render-telemetry`（18文件），逐文件清单是精确写权来源；交集为空。
- `core/NeovideConfig.java` 虽在motion扫描范围，但始终**只读**，任何字符均不能改。
- 三路可以读其他域消费者和探针，但只能修改自己拥有的生产Java文件中的注释；跨文件问题写给拥有者/主决策，不抢写。关键词用于定位，不能自动等于缺陷。
- 每路在自己的 `.scratch/workspace-w1/<area>/` 写 coverage.tsv 与 findings.md：覆盖到哪些文件、只扫描/局部核验/重点完整阅读、具体旧断言→当前证据→修正/保留/未知、生产消费者、对应探针。56个文件全部入覆盖表，但**扫描不冒充完整语义审计**。
- 共享文档、生成INDEX与会话REPORT仅由三路结束后的唯一集成writer串行修改；三路初始writer不得碰这些文件。
- 所有代理禁止再派Agent/Workflow/新会话/其他模型；不静默换模型。不能按每条finding再开一个反证代理。
- 后续唯一验证负责人执行等价编译与全量门禁。java-reviewer与code-reviewer作为独立只读角色做复审，未参与实现；此时仍最多3并发，不再全量测试。

## 3. 允许改的文件

### A. 源码

`ownership.json`逐行列出的生产Java文件，**只允许注释改动**，排除 `core/NeovideConfig.java`；每个文件只能由指定域writer改。

禁止修改字符串里的伪注释；不利用Unicode转义/注释分隔改动隐藏可执行逻辑。无法确定语义时先列未知/待核，不标verified。

### B. 共享文档（集成阶段才可写）

- `docs/ARCHITECTURE.md`：当前真实链路、六参updateClocked、阶段D/N1/N2-zero、普通/暂停/recovery/兜底、调度/paint实际职责、7条detail流、预设域与核验边界；不只改标题版本号。
- `docs/PARAMETER-MAP.md`：只修当前参数归属/leadingSnap已接线说明，保留已决定的全局/设备/预设语义。
- `README.md`、`README.zh-CN.md`：纠正当前leadingSnap占位等已证实陈述；0.9.138发布历史数据保留，安装/下载目标不变。
- `CLAUDE.md`：仅W1核实的当前说明与必要规模信息、leadingSnap历史/现状边界、引用；保留W0开工契约与D-1/D-2格式，D0不动。
- `START-HERE.md`：仅必要规模/当前功能描述，不撤销W0安全开工示例。
- `docs/CHANGE-CONTRACT.md`：仅把旧基线块明确标为当时历史，当前事实指STATE与本轮证据；不重写历史数字、不改变W0新职责。
- `docs/STATE.md`：仅必要说明/规模指针，不能把本轮未装的新行为写成已发布；不伪造远程状态。
- `docs/INDEX.md`：只能现有VDocIndex `--write`生成。
- `docs/_meta/index-picks.tsv`：仅同步上述当前图的描述/核验说明；不新增路径清单或修改旧会话验收。
- `docs/DECISIONS-PENDING.md`：仅因本轮排版造成的来源行号机械更新（D-05/D-06，以及 leadingSnap 已排除项的 PARAMETER-MAP 来源），不改变事项状态、选项、裁决或产品决定。

### C. 本轮新交付

`docs/sessions/2026-12-02-workspace-w1/` 只新建 PROMPT.md、REPORT.md、SESSION-STATUS.md。本文件是决策契约。初始planned；正式REPORT定稿时改delivered，只有用户可触发accepted。

- 第一次只跟踪本轮PROMPT与planned状态，不提前创建占位REPORT，避免VDocIndex P-7。
- 后续仅可git add本轮3个新会话文件，保留W0原3个暂存文件，不暂存整个目录/不commit。
- scratch脚本/覆盖表/证据不新增到build或全局工具目录，不作为永久第二份规则源。

## 4. 修正原则与必核事项

1. `CaretAnimator.leadingSnap`当前范围句与短跳消费者/`VLeadingSnap`对照；短跳前缘20ms、普通跨行前缘条件0ms、A-like不受开关影响须分清。历史“占位已删”不能继续当当前说明。
2. `TrailClock.tickDt/paintDelta/stepCap`与调用者区分；N2-zero不能泛称所有paint不外推；recovery/50ms兜底/非法cap/非门控分支查真实值。`SpringTrail`五参重载是旧语义重放入口，不能当生产接线错误，核W-7与实际六参调用。
3. 六层设置链、29工厂条目、13预设字段口径分别核实；不修typingSmoothness预设缺口，只说明当前归属/已知informational。
4. 绘制无分配/全局辉光读者/帧率测量是强断言，必须读真正消费者；没有CPU/屏幕呈现测量不能伪装有。遥测ticks、paint与屏幕present不同。
5. 新注释以简明“现在是什么+为什么不能乱改”为主；长历史已经在报告者引用现有报告，不复写日志；历史结论若被更晚用户决定覆盖明确标注，不全库删版本号。
6. 只沿用 `@verified YYYY-MM-DD`、`@stale YYYY-MM-DD 原因`、`ASK-HUMAN(日期)`；不加@history，不按最后commit日期自动判真假。证据不足用待核，不给今天日期盖章。
7. 发现真实功能bug或新产品取舍：不修代码，不伪造用户决定，在REPORT单列，不把W1扩大成优化行为。

## 5. 验证（写者全部停下后）

### 5.1 基线与修改版class等价

同一JDK、同一381 jar平台classpath、相同参数，分别编译冻结源码快照与修改后的完整生产源码到两个新目录；**串行**，不共享门禁classes。

```text
javac --release 21 -encoding UTF-8 -g:none -proc:none -classpath <同一平台classpath> -d <独立baseline/after目录> @<相同相对顺序源码参数文件>
```

相对路径排序比较全部class SHA256；结果必须类集合一致、字节完全相同。`-g:none`只用于这次对照，不能改权威构建脚本。若有差异，不能“归一化掉”未知内容，先用javap/注解属性核对，回主决策。

辅助脚本只在 `.scratch/workspace-w1/`；先自检三个样例：纯注释改变应等价；普通字符串改变必须不同；text block内容改变必须不同。UTF8、路径有空格/中文、@argfile参数转义与当前Windows路径约束不能省略。不使用简单正则剥注释当证明。

### 5.2 不变范围

- D0文件与baseline SHA相同，HEAD diff零；resources、tools全部探针、build全部跟踪资产与baseline字节相同。
- W0既有16文件与当前差异分开：对baseline-manifest核W1增量，不把W0结果归功W1；不撤销W0报告/状态与安全命令。
- 生产Java只改注释，class等价不代表注释真实，后者仍要语义审查。

### 5.3 唯一权威测试

```powershell
$repo = git rev-parse --show-toplevel; if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }; $repo = $repo.Trim()
```

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo
```

- 一份全量运行日志，独立exit，完整非零名单。运行期间不改任何输入文件；不追绿重跑VSleep，保留环境失败与VRegr2 informational。
- 源码注释可能被旧源码正则探针当输入：真红先辨注释中的引用契约和测试鲁棒性；本轮不改探针算法/断言方向。无法在注释范围内合理解决即报告阻塞，不造绿。
- 集成所有文档后运行VDocIndex --write，检查VDocCheck/VDocMeta/VDocIndex，diff --check与cached检查。正式REPORT+delivered收尾后仅重新文档门，区分绑定的源码和文档指纹。
- docs-governance在当前tracked快照上检查本地链接，不扫历史工作树；4条历史断链基线保留，不能有新增断链。没有覆盖率数据不能报80%。

## 6. 审查与报告

独立java-reviewer核注释与真实消费者/探针，并看class等价证据；独立code-reviewer核当前文档、路径/版本口径、W0保留、报告实证。两者都只读，不再跑全量、不代writer修。确认问题合并批量给原角色，最多两轮，不每条派agent。

REPORT含：结论/根因/文件级改动（W1增量）/56文件覆盖级别/冲突逐条证据与处理/类等价统计和差异全集/全量真实最后行+exit+失败名单/三文档门与链接基线/审查发现处理/未验证项/剩余W2W3。state=delivered不等于观感验收。

## 7. 停止条件

- baseline-manifest已有W0成果被改写/丢失，模型路由不可用，读到新的用户取舍冲突。
- 必须改D0/任何可执行Java token/资源/探针/构建资产/配置才能继续。
- class集合或字节不等价且不能解释；新回归不能从注释修正范围解决。
- 文件越权或同文件两个writer、编译/门禁并发、安装目录变化。
- 需要commit/push/merge/分支切换/搬文件，不因“继续W1”自动授权。

最终成果仍在原W0任务树和分支，未进入main。主决策独立读diff与证据后再交付，不把3路摘要直接拼成全部核真。

## 8. 恢复与阶段写权交接（2026-12-02 主决策续接记录）

- 用户压缩后明确恢复：「行开始w1吧我 确认你接上了」。模型仍 `auto/dfmodel`，同时最多3，不再委派。
- 首阶段三路已全部返回并停写；56文件覆盖表与结构化返回已回收。findings.md 写入被本轮 harness 拒绝，代理依要求改为返回文本；主决策保存真实返回到 scratch，不要求换文件名绕过限制。
- 主决策核diff后，少量注释条件需定点收紧；原writer无法通过SendMessage恢复。为避免并发和重复全审，原三路**已修改28文件的注释写权**串行交给唯一收口writer，名单为 `.scratch/workspace-w1/writer-results.json` 三个 changedFiles 的并集，D0继续绝对只读。只纠正主决策列出的注释问题，不新增可执行token写权。
- 定点纠偏后停写源码，再由该唯一writer集成§3.B共享文档；补充指派 `.scratch/workspace-w1/INTEGRATION-VERIFY-PROMPT.md`。
- **唯一验证负责人明确为主决策会话本人**：所有源码/文档writer及验证脚本准备者停写后，主决策核读脚本、冻结输入，再串行运行class等价、唯一一轮全量和最终文档门。验证脚本准备者只写独立scratch脚本并解析语法，不运行编译/门禁；写权与集成者不重叠。主决策不因此获得生产源码写权。
- 独立审查仍为未参与实现的 `java-reviewer` 与 `code-reviewer` 两个只读角色；审查不运行第二份全量门禁。
- 本节不改变原目标、行为不变要求、验收标准或禁止commit/push/merge/安装的边界。
