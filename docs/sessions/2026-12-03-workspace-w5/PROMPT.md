# PROMPT · 2026-12-03 · W5 可移植打包与日常使用补遗

> 执行中。主决策负责范围、契约、编排与关键核查；执行代理只写白名单；用户是唯一验收人。正式REPORT在验证、独审回收后创建，STATUS同步delivered，不填accepted。
> 实施树：`D:/deepseekwork/_w5`，分支`refs/heads/tooling/workspace-w5`；从实核`refs/heads/main`建立，基线`ffa841b0307fb630e09564f8ae254e96b4743367`。原main/W0/D1/D2只读，不切原树分支，不搬旧文件。

## 1. 需求与已核证据

用户本轮请求：

> 我想让你做一下w5 和 前面阶段的补遗，还是用子代理工作流 这次子代理并发能不能高一点 加高到最大5个 能同时4个行不行用不上的话按你自己编排，我只是说清我有额度和token支持这样开发（dfmodel这个）

本轮最大同时5，独立工作有用时可4并发，不强行凑满；所有调用显式`auto/dfmodel`，网关模型列表已复核存在。沿用既有代理，禁止任何子代理再委派，禁止按finding扩编。主会话不写产品代码/探针断言。

已核：
- W0–W2已在main；W3演练主体完成但有严格索引未达；D1注释未提交，W3/W4正式资料在W0未跟踪。W4盘点和329项方案已交付，不代表已搬、已备份或用户accepted。
- 原`build/offline-build.ps1`将BaseJar默认写死为用户AppData的旧.orig，平台库写死D盘，复制底包后update jar，可能残留已删除class；安装入口会显式传BaseJar，有真实消费者必须保留。
- 当前生产56个Java源、3个资源；旧底包48class并有OffsetTest.class。未发现旧底包必须保留其插桩的实证；不能仅凭旧注释拒绝从源码打包，也不能仅凭未发现某个标记宣称完全无插桩差异。新构建不安装、不发布。
- `VBuildDecl`读取offline-build单行idea-version模板及SinceBuild/UntilBuild参数字面默认值，既有断言不改不放宽。`build/install.ps1`的备份/全量还原与安装流程不改。
- Gradle写死失效IDE路径、版本与兼容声明过期，缓存缺失。本轮采用有实证可执行的离线javac路径完成可移植打包，不花GB下载/盲改Gradle后假称可用。Gradle保留且在入口明确未验证备用，不作为新路径前提。

保护基线：`.scratch/workspace-w5/baseline.json`，冻结main/W0/D1/D2/W5原646tracked及actual index。新树创建后注册树共16，旧15全部保留。

## 2. 目标与非目标

目标：
1. 从一份不含dist、历史底包和本机私有配置的干净源码副本，使用显式JDK21+与平台jar目录，实际生成具有正确class/资源/版本/兼容上下界的插件jar。
2. 用户不再需要寻找旧.orig底包、编辑机器绝对路径或手拼超长命令；使用当前树根、参数和完整javac argfile，在中文/空格路径也可执行。
3. 独立工具自检先RED后GREEN；错根、缺依赖、无效版本/文件名、路径逃逸、已有输出、失败留下证据不覆盖等边界有实跑，生产Java/D0/资源字节不变。
4. 在现有START-HERE/SESSION-PROTOCOL/WORKFLOW补用户怎么提需求、预检≠测试≠打包≠安装；同步STATE历史/当前边界与桌面路线，消除W4未开始的旧现状误导，不新建永久治理平台。
5. 唯一验证负责人串行执行工具自检、干净副本打包、一次产品全量+D0和最终文档门；独立code/security批量审查，完整保留失败和限制。

非目标：不改产品行为/Java/既有探针断言，不安装/发布/联网下载工具链或IDE、不改全局配置/hook/代理定义；不移动删除旧资料、不执行W4搬移建议；不提交推送合并；不宣称IDE观感或所有平台兼容已验；不强做current/contracts目录迁移，不为没有用户的场景造兼容层。

## 3. 构建接口与安全契约

复用`build/offline-build.ps1`而非复制新打包体系。允许内部函数重组：

- 保留`Version`、`OutName`、`BaseJar`、`SinceBuild='242'`、`UntilBuild='261.*'`；Since/Until按原VBuildDecl可解析格式，实际注入单行双引号idea-version模板，既有断言保持。
- 新增`Repo`（默认当前脚本所属树根，不退回主库）、`Libs`（显式或`NEOVIDE_IDEA_LIBS`，可选`IDEA_HOME/lib`明确推导）、`JdkHome`（显式、JAVA_HOME或PATH定位），不写本机用户路径。
- 无BaseJar时默认从完整源码/资源`jar --create`；可提供`FromScratch`明确意图，和非空BaseJar互斥。**显式BaseJar只保留给现存install调用的overlay模式**，manifest和输出清楚标legacy_overlay、不宣称去掉陈旧条目。不要创建不存在的老用户迁移逻辑。
- `OutputDirectory`可选：从源码模式默认dist下唯一新目录；显式目录必须尚不存在，创建独占输出；legacy默认仍可定位原installer所需dist/OutName，但输出文件已存在时拒绝，不Force覆盖。打包失败产物在本次唯一scratch运行目录保留，不删除追绿。
- `DryRun`仅验证/预览输入与输出计划，不创建任何目录、argfile、jar或manifest。参数/路径/依赖先验证；输出名只能basename.jar，不允许路径分隔、ADS、..、通配符或重解析逃逸。
- 全部javac参数（classpath、-d、sources）用UTF8无BOM argfile，`--release 21 -encoding UTF-8 -proc:none`，保留完整日志/退出码。无网络，无APPDATA/IDE配置读取。
- 工作目录使用`.scratch/offline-build/<唯一ID>`；新建目录/文件独占，不Remove-Item/rmtree/unlink，不复用build/classes/build/verify，不清理他人输出。实际输出仅在校验成功后发布到新目标，已有目标不覆盖。
- 打包校验XML唯一version/idea-version、版本/上下界匹配、源资源齐全、class目标major65、XML实现类可在jar定位；产物不含args/日志/测试class。从源码模式不能混入底包陈旧类。
- 生成构建manifest：root/HEAD（可获取才写，不要求发布历史）、mode、声明的JDK/平台库输入SHA、源码资源SHA、命令/exit、jarSHA/条目、验证结果。把绝对路径视为本地构建记录，不写凭据/个人配置；不把manifest自述包装用户验收。
- install仅允许新增Libs/JdkHome可选参数与对offline-build转发，以及必要更新使用说明；不改backup/dropFields/恢复/目标IDE流程，不实际执行install，即使DryRun也不读个人配置。

## 4. 文件白名单与唯一写者

W5树允许改：

A 构建writer（既有wb-general或build-error-resolver）：`build/offline-build.ps1`、`build/install.ps1`上述窄参数转发，`.scratch/workspace-w5/build/**`。先复现旧失败，工具测试写者确认RED后再改构建实现；不得动工具测试或断言追绿。

B 测试writer（既有tdd-guide）：新`tools/test-offline-build.ps1`，`.scratch/workspace-w5/tests/**`。先按本契约写RED用例，跑旧实现真实失败并冻结测试，再交A；A实现后B可停写做工具验证。不引入Pester依赖，无覆盖率工具则未测，不用检查数冒充80%。测试夹具用新目录，失败原件保留，禁止删除/覆盖以重跑。仅临时小Java fixture源码允许生成，不修改真实src。

C 使用补遗writer（既有wb-general）：`START-HERE.md`、`CLAUDE.md`的使用命令/Gradle边界小段、`docs/WORKFLOW.md`、`docs/SESSION-PROTOCOL.md`、新`docs/BUILDING.md`；`.scratch/workspace-w5/docs/**`。不改VDocCheck状态行格式，不添加新的产品版本号。BUILDING是本构建接口用法与外部依赖唯一说明，不把任务过程塞进入口。

D 进度补遗writer（既有wb-general）：`docs/STATE.md`过期工作树/阶段边界，`docs/_meta/index-picks.tsv`和`session-summaries.tsv`必要导航，桌面`C:/Users/wangw/OneDrive/Desktop/Neovide-Cursor-计划/Workspace-文档治理优化计划.md`页首/追加W4-W5实际进度；`.scratch/workspace-w5/progress/**`。桌面方案先备份原字节到自己scratch；保留旧章节为历史，不倒改旧报告。W5进行中不预写成功。**只改指定这一份桌面文件**。

主决策：本PROMPT与初始SESSION-STATUS，以及决策/审查证据`.scratch/workspace-w5/decision/**`。最后整合事实可机械落盘正式REPORT/STATUS；独立审查没有写权。

最终唯一验证：`.scratch/workspace-w5/verification/**`、仅新显式夹具Git init/add/命令级身份commit与local clone（无remote、无真实仓库commit）。真实INDEX与index不写；文档VDocIndex --write仅新夹具，真实check。新BUILDING及工具脚本未跟踪时按明确新增白名单纳入最终快照，不自动add真实树。

任何其它修改需回主决策决定；不私自扩大到Gradle/README/Java。一个文件一个写者，依赖A最终接口的文档细节可先草稿再定稿，不能写与实现不符的命令。

## 5. 验收与验证

- T1：工具自检先RED后GREEN，同一测试目标，真实exit/日志保存。缺依赖/错根/非法参数/冲突已有输出/DryRun零写入/中文空格路径/资源和XML/major65/无底包成功/overlay显式兼容均有用例；小fixture与实际生产打包分开。
- T2：W5冻结输入在全新独立Git夹具提交后local clone到新的中文空格路径，clone不包含ignored dist、scratch或底包；声明外部JDK/平台jar后从源码实打，无BaseJar/AppData。对照原树构建class/资源/descriptor内容（时序/性能/安装不在此证明）；不是仅copy一个jar说可移植。
- T3：生产src/resources/D0、既有探针和门禁注册零diff；文档更新不改状态行格式。唯一负责人在停写后实跑一次`pwsh -File <W5>/tools/settings-probe/build-v-probes.ps1 -Repo <W5> -Libs <明确SDK>`，保存133主类每行与完整失败，不为VSleep追绿；不改变原断言。门禁既有清理仅限该门禁在**新W5树尚无旧证据的专属产物目录**，不授权任何其它删除。
- T4：所有脚本解析、工具RED/GREEN与构建manifest核查、D0、diff-check、最终文档VDocCheck/VDocMeta/VDocIndex及限定快照链接检查；保留4历史断链、新增0或真实列新失败。真实源码未变但改构建入口仍跑一次全量。
- T5：code-reviewer和security-reviewer未参与实施只读集中核查，最多两轮批量修正，不按finding开代理，不另跑全量。特别查reparse/输出逃逸/已有目录覆盖/日志删除/注入/版本与上下界/资源/只读输入。
- T6：main/W0/D1/D2原tracked+index相对baseline一致，W5只有白名单diff，旧W3/W4及9历史md保留，桌面改动只这一份方案。四调查并发已使用，实施不超过5；全部结果回收才结束。

必跑命令以实际W5根解析，默认JDK `D:/java_learning/jdk25`、SDK `D:/deepseekwork/_idea-anim/idea-libs`仅作为本轮显式测试输入，不写进通用脚本默认。

停止条件：未知清理/覆盖/权限拒绝、旧文件漂移、需要安装/下载大依赖/改个人配置、产品行为必须变化、测试需放宽才能通过；保留现场并回主决策，不能用rm重跑或以hook说明当final终止。

## 6. 交付

正式REPORT写可用命令、实际产物路径、外部依赖、干净clone构建证据、测试完整失败名单、未安装/未提交/未合main、Gradle仍未验证及历史事故限制。用户应知道“以后怎么提需求、何时预检/测试/打包/安装”，不靠读大量治理报告才能开工。未验证不冒称已完成，不把旧W3/W4全部升accepted。

## 7. 独审后集中纠正

第一轮真实工具RED/GREEN、原树/干净clone打包、唯一产品全量与独审均已回收。具体修正按 `.scratch/workspace-w5/decision/review-adjudication.md`，不扩大产品行为范围：加强本次manifest和RunId测试；拒绝scratch/资源重解析；限制ZIP/XML；manifest独占写；HEAD未知明确warn；校验兼容上下界顺序。允许测试断言加强但不放宽，旧d537测试版及其RED/GREEN完整保留。

安装脚本额外允许**仅编译段**生成新唯一`dist/install-<唯一ID>/`、转发`-OutputDirectory/-Repo`给构建并从该目录读取`$newJar`，解决原固定同版本jar重复安装会失败的问题。不得删除/改名/覆盖旧产物，不新增install公开Repo参数，不改关闭IDE/备份/还原/dropFields/插件目标流程，仍不执行安装。

文档统一引用最终真实接口：install自身没有Repo参数，构建输出目录是绝对新目录，版本为x.y.z，示例占位带引号；Gradle继续未验证。最终补充验证用新唯一clone和日志，原第一次全量失败与绑定输入保留，不为计时追绿。

