# PROMPT · 2026-12-02 · W2 只读开工预检

## 授权、基线与角色

用户：「开始w2呗 提交 推送 合main由你决定 按正常流程来 这轮我建议顺便把上轮踩坑点计入项目记忆，然后开始w2」。主决策编排、核证与Git操作，执行代理不决定产品验收。模型auto/dfmodel，同时最多3，任何子代理禁止再生成代理/Workflow/新会话/其他模型。

唯一写入树 D:/deepseekwork/_wt-workspace-w0，refs/heads/docs/workspace-startup-w0；基线提交344bd027866920c5da2d4db4cc9d0f23baa915ed（已保存W0/W1）。主库D:/deepseekwork/neovim-cursor-pr只读，直到主决策按本轮授权集成。W1历史REPORT/STATUS不回写。项目教训已由独占writer追加到docs/WORK-DISCIPLINE.md，属于W2现有改动，不覆盖。

主决策为唯一最终验证负责人，全量只串行1轮。writer可以跑本工具自检，不跑产品全量；必须停写后交还。未参与实现的code-reviewer与security-reviewer只读审查；不按finding派人，最多2轮问题批量修复。

## 目标与非目标

实现手动运行的tools/workspace-check.ps1，只检查指定工作树开工条件；默认只读、离线、无第三方模块，简短摘要或-Json。工具不得写文件（包括Git索引刷新）、联网、编译、运行门禁、安装、加锁、自动修复、暂存/提交/切分支/读取用户私有配置。工具不证明产品行为/用户验收，也不能保证别的进程不运行门禁。

非目标：hook/设置/常驻服务、W3演练、工作树搬迁、改Java/D0/现有探针断言/权威门禁脚本、第三套文档扫描器、自动远程同步查询。上轮计时红不修，不用新工具包装为绿。

## 文件写权

- TDD执行者：新建tools/test-workspace-check.ps1，然后tools/workspace-check.ps1；临时日志/夹具只放.scratch/workspace-w2/下新目录。
- 文档集成者（由主决策另行指派；独立入口文字可与代码writer在不重叠文件并行，最终验证前全部停写）：CLAUDE.md开工段、START-HERE.md开工段、docs/WORKFLOW.md必要入口、docs/INDEX.md仅现有生成器输出、docs/_meta/index-picks.tsv仅已有描述必要更新、docs/WORK-DISCIPLINE.md仅新增教训的事实口径纠偏、docs/DECISIONS-PENDING.md仅D-05/D-06来源行号因本轮开工段插入的机械更新（不改状态/选项/裁决）。
- 主决策：本会话PROMPT/REPORT/SESSION-STATUS及scratch证据、桌面总方案与续接检查点。
- 其他文件一律只读。src/**/resources/build/tools/settings-probe/**不得改。执行者不能git add/commit/push/merge；Git由主决策操作。

## API与结果语义

PowerShell7，无Pester/外部依赖。

```text
pwsh -NoProfile -File tools/workspace-check.ps1 [-Repo path] [-Type observe|docs|tooling|source|refactor|packaging|behavior] [-Contract path] [-Evidence path] [-Libs path] [-Javac path] [-BaseJar path] [-Json]
```

- Repo省略：从cwd通过git rev-parse找根；显式Repo必须存在且为Git目录（子目录允许解析toplevel），无效立即exit2，绝不退回cwd或主库。不随脚本所在目录猜主库。
- 所有git命令通过ProcessStartInfo.ArgumentList参数数组，明确UTF8、NUL处理、--no-optional-locks；设置Git不刷新index，status/ls-files均-z，处理rename双路径。禁止执行任意输入字符串/Invoke-Expression。
- 不提供RemoteCheck/Lock/Fix。remote.checked=false、sync=unknown；concurrency=not_locked，提示唯一验证负责人停写后串行门禁，不谎称机械锁。
- 0=无失败（可能WARN），1=声明契约/依赖/证据不满足，2=参数/解析/环境无法解释。JSON.stdout只有一个JSON对象（stderr可分离诊断），含schema/exit/checks/findings/root/head/branch/mode/type/counts/dependencies/evidence/remote/concurrency。预检ok不是gatePassed，不设虚假的全量PASS。
- 人类摘要约16行，长名单明确截断数并提示-Json获取全集；未跟踪docs在JSON全部点名，不自动add/忽略。

### 契约schema1（可选，位置可在任务树scratch）

```json
{"schema":1,"expectedBranch":"docs/workspace-startup-w0","expectedHead":"完整40位SHA","allowedPaths":["tools/workspace-check.ps1"],"declaredDirty":["docs/WORK-DISCIPLINE.md"],"writers":[{"name":"writer","paths":["tools/workspace-check.ps1"]}]}
```

省略Contract为observe模式，只显示改动与WARN，不把dirty自动FAIL。提供Contract为strict：HEAD/分支不符失败；未声明dirty（含非运行物的新src/tools文件）必须属于allowedPaths或declaredDirty，否则FAIL。声明已有改动不授予覆盖写权，writer只能在allowedPaths内。数组必须真实JSON数组，字段类型不符/坏schema/未知关键字段不能静默忽略；关键路径不能为空。

allowedPaths/declaredDirty为精确repo相对文件或目录前缀，目录边界按分隔符。writer只能精确文件（可以尚未存在），无通配符，名字唯一、大小写不敏感重叠拒绝，不能指整个目录；已有dirty与writer路径重叠WARN。路径拒绝绝对/..逃逸/.git或嵌套工作树、指向外部的symlink/junction；保守拒绝重解析路径也可（明确限制，不谎称支持）。所有输入不执行。untracked docs/**/*.md无论是否allowed仍WARN；.scratch/.deja/build/dist/diag/.claude等运行物只统计，不遍历哈希大产物。只读只扫描当前树git tracked输入与有限tools源，不跨历史工作树。

### 依赖与注册数

observe/docs/tooling不要求JDK/libs/IDE配置。source/refactor/behavior要求javac存在且JDK>=21（只读相邻JDK release元数据，不编译、不运行用户提供可执行文件；无法确认版本FAIL），Libs有jar；packaging另外要求显式BaseJar存在非空。Libs从显式参数、NEOVIDE_IDEA_LIBS、现有build-v-probes.ps1 param默认值AST按顺序派生，不能再抄私有绝对路径。behavior私有配置not_read、观感manual_required，不自动读APPDATA。

现有build-v-probes.ps1的$mains/$informational用PowerShell AST提取常量数组（ArrayExpression/ArrayLiteral等包装正常），只读不求值；动态赋值/多重赋值/+=拒绝，不用正则名单回退，不复制133个名字。输出registered/disk V文件/全部java计数，helper与别文件main使计数不同不是FAIL。重复登记/informational不在mains应FAIL；不写Java解析器，不做全库关键词金表。tooling/source/refactor/packaging/behavior模式下，gate脚本不存在或解析不明FAIL，不fallback主库；observe/docs是轻量观察，登记异常只WARN并明确未核，不能把其exit0当源码开工或门禁通过。缓存classes/probe缺失或比源码旧只WARN，mtime新也不能证明测试通过。

### 证据schema1（可选；本轮冻结规范）

```json
{"schema":1,"root":"实际根绝对路径","head":"完整40位SHA","command":"仅供显示，不执行","exit":0,"inputs":{"algorithm":"sha256-files-v1","scope":["src/main/java","tools/settings-probe"],"files":{"src/main/java/Example.java":"64位小写SHA256"}}}
```

只接受最多2MiB JSON，schema/type严格核，scope非空repo相对路径数组；files非空路径→SHA映射。root必须与当前规范根相同、HEAD相同；对应scope下当前git tracked文件路径集合必须与files精确相等（完整声明范围，不允许只列一个文件称整个scope新鲜）；不存在文件/内容hash变化/新增tracked输入/声明非零exit均FAIL。scope下未跟踪生产输入也FAIL以避免假绿（排除构建缓存不能随便声明src+build全树）。静态或哈希前可见的symlink/junction及父路径重解析点必须拒绝；哈希前再次核路径，不使用只解析JSON时的旧结论。本工具不加锁，不承诺抵抗主动并发替换路径的瞬时竞态；验证前仍要求所有writer停写。若要原生原子防竞态属于另行安全设计，不在W2新增PInvoke/文件锁。scope之外只表示未验证，必须在输出列checkedScope，不推断全量通过；不接受命令或generatedAt/mtime作真实性证明。Evidence省略not_checked。W1旧JSON不是此schema，不强行兼容。证据不证明命令真的运行或结果可信，只核调用方提供的元数据与输入匹配；清楚提示self_reported，不产生gatePassed字段。

## 测试先行：RED→GREEN

1. 先写test-workspace-check.ps1，子进程调用真实工具，以可重复Git夹具验证API；工具尚不存在时应因缺实现失败，测试断言不能全跳过或只检查exit非零。只跑自检，保存RED输出+exit，停写交回主决策。主决策创建RED提交后明确指派下一阶段才允许写主工具。
2. 实现主工具后重跑同一套测试：根/src路径、显式无效Repo不回退、中文空格、严格HEAD/分支、dirty声明与未声明、重叠writer/目录writer/逃逸、未跟踪docs WARN与新src FAIL、docs无需libs/JDK、source缺依赖/低版本/有效、packaging缺底包、AST常量/动态/重复、证据正确/内容变异即使mtime新/错root/head/非零exit/坏JSON/scope缺漏文件、stdout 0/1/2单JSON、默认离线unknown不锁。
3. 每次预检前后记录夹具所有输入字节、git status-z、实际git index SHA不变；测试夹具自己可以写，主工具不能写。真实任务树observe/tooling调用也核git index/跟踪文件/状态前后不变。
4. 自检夹具只在.scratch/workspace-w2/下新唯一目录，保留不删除（本轮未授权删除），不改真实用户配置，不对真实树变异，不安装依赖。测试脚本拒绝覆盖既存目录。git init和本地测试身份配置只在该新夹具，不更改项目/全局git配置。
5. 额外AST静态检查无生产工具写入/联网/动态执行命令，不能拿弱字符串列表代替黑盒只读自检。路径遇重解析保守拒绝的用例若本机无法创建，明确SKIP，别假通过。测试无外部网络请求。
6. 实现保持紧凑，无不必要框架；不要把550-700行当必须填满目标。函数小而明确；若为只读安全需要有意超过软限，解释原因。覆盖率未测就写未测，不报80%。

## 集成、验证与报告

- 教训已写docs/WORK-DISCIPLINE.md §八，需核对其开头“当前状态只认STATE”不应推翻现有三处状态守门/快照口径；集成者改成复用现有authority模型。
- 主工具自检GREEN后停写，由主决策保存返回/日志；主决策唯一串行跑一次build-v-probes.ps1 -Repo当前树（新工具不改变该权威入口）；文档生成与最终三门另外跑。VSleep/VSleep2与VRegr2失败名单实报，不追绿。
- 独立code-reviewer/security-reviewer只读未参与实现，核路径/契约/子进程/AST不求值/只读/证据假绿/无秘密输出及自检充分性，最多2轮。执行者不自行派人。
- 新会话初始planned，无占位REPORT；正式REPORT与delivered同步，原VDocIndex重生。记录RED/GREEN真实日志、输入指纹、自检与全量完整失败、独审、未验证；accepted仅用户。
- Git主决策独占：已提交W0/W1基线344bd02；本轮用户明确授权主决策决定提交/合main/推送。RED提交只测试、GREEN只验证后的工具及文档；不批量add scratch/private/untracked历史。不改remote、不强推。集成main前检查主树无tracked改动和未跟踪阻挡，ff-only到准确refs/heads分支；SSH443已实测可用，推送只pawamamama仓库main，先核远程未推进，不推origin上游。失败保留本地提交据实报告。

## 停止条件

必须改D0/Java/权威探针/门禁/配置、需联网自动化/文件锁/安装、需要绕harness拒绝、证据真实性无法支持、未声明外部改动、写权重叠或两份全量同时执行：停止并交主决策。检查点或旧PROMPT不覆盖本轮新授权；任何代理不能把“允许Git”当作自己可Git写操作。
