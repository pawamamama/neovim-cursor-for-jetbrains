# REPORT · 2026-12-02 · W1 注释与架构核真

> 主决策编排，执行模型统一 `auto/dfmodel`，同时最多 3 个代理，禁止再委派。唯一验证负责人为主决策会话本人。交付状态 `delivered`，不等于 `accepted`、全量门禁全绿或已合入 main。

## 1. 当前结论

注释与当前地图已落盘，class 全量字节等价已通过；单次全量门禁真实结果为 `V-PROBES RESULT: FAILED（2 个探针未通过）`，exit 1。失败与 W0 同名同断言：VSleep2 W-2/W-3、VSleep S-2/S-4；另有 VRegr2 R-5/R-6 informational。Java 独立审查 PASS、0 findings；文档两轮审查确认首轮 D1–D4 已解决，第二轮新增的裁决越界断言已撤回并由主决策核实。最后一段没有第三轮独立复审，不能写成“文档终审 PASS”。本轮按已实现并披露限制交付，不构成用户验收。

- 任务树 `D:/deepseekwork/_wt-workspace-w0`，`refs/heads/docs/workspace-startup-w0`，HEAD `41984caf41cece88db652386089d0883e52b6b61`。
- 主库仍无已跟踪diff；W0未提交成果保留。没有commit/push/merge/安装/改分支/删移文件。
- 用户明确恢复：「行开始w1吧我 确认你接上了」。模型所有执行代理均指定 `auto/dfmodel`，同时最多3，禁止再委派。

## 2. 根因与修正范围

根因是历次行为更新后旧注释与新调用链并存，字段数量、预设域、leadingSnap回退期、时钟例外及遥测流数量被混为当前事实。此次不改变产品逻辑，只修已证实注释并更新当前图；历史产品决定与A1旧验收未重新裁决。

第一阶段三路覆盖56文件，初始改28个Java；主决策读diff后将少量过度概括串行交唯一writer纠偏，其中再改11个原28文件，最终仍28个Java。文档增量11文件（10份集成文件 + 生成INDEX），新增本会话 PROMPT、REPORT、SESSION-STATUS 三份交付文件，状态为 delivered。

按代理覆盖表：motion16（6 focused-full-read、10 local-verification）；settings22（21 focused-full-read、1 local-verification）；render-telemetry18（18 focused-full-read）。路径与ownership逐项实核一致，56唯一、0缺失、0重复。阅读级别由代理声明，不是测试覆盖率，也不等于56文件每行语义全审。

主要修正：

- leadingSnap为设备级，短跳前缘20ms、非A-like跨行按对齐度>0.5可0ms，A-like不读；旧占位状态明确为回退期历史。
- 六参updateClocked生产链、阶段D文档行数判据、五参旧0.9.166重放入口；N1/N2-zero与非gate/非法cap/recovery/50ms兜底边界分开。
- recovery/兜底的bypass可跨多张paint持续至下一个正常正步长tick；外推仍走stepCap，有效cap时仍限标称帧，不能一概MAX_DT。
- 29工厂、11设备开关、13预设字段；AnimPreset 15实例字段/构造参数含name，14观感值含1个非应用字段smoothTicks。当前实现中颜色、平滑不进动画预设；关于平滑的历史说明与产品待定记录存在冲突，本轮不据实现替用户结案。
- 预览rank独立实现，VPreviewRank只守特定排序场景，不覆盖角点顺序副本；调度目标、tick频率、paint调用及屏幕present不同。
- 七条detail流含painted、总输出9份，容量与内存估算不冒充实测；辉光读者与正常线程/收尾线程边界纠错。
- ARCHITECTURE/PARAMETER-MAP/README中英文/CLAUDE/START-HERE/CHANGE-CONTRACT/STATE/index-picks同步；INDEX只能现有VDocIndex生成。

## 3. 字节等价与自检（已实跑）

命令入口：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:/deepseekwork/_wt-workspace-w0/.scratch/workspace-w1/verification/compare-classes.ps1 -Repo D:/deepseekwork/_wt-workspace-w0 -Libs D:/deepseekwork/_idea-anim/idea-libs -Output run-20261202-01
```

完整 javac 选项通过UTF-8无BOM @argfile，固定 `--release 21 -encoding UTF-8 -g:none -proc:none`；冻结baseline完整56源码与当前完整56源码串行编译，不共享全量门禁classes。

- JDK/javac 25.0.2，目标release21；PowerShell7.6.10。
- 381个jar，排序路径+逐jarSHA集合指纹 `7edeb6a9a2cf4a9f3ee304a9cfc8c4be7f660d8c015c7cb0bd54dcc7b63c5bcb`。
- selfcheck路径含空格与中文：纯注释等价；普通字符串变异不等价；带伪注释符的text block变异不等价。三组正反断言3/3通过，6次编译exit均0。
- baseline/current完整编译exit均0；class集合109/109，缺失0、新增0、字节差异0；源码编译前后漂移0。
- 638个baseline文件全部SHA匹配，scope违规0，D0 HEAD diff exit0且baseline字节相同。
- 证据 `.scratch/workspace-w1/verification/run-20261202-01/result.json` 与 `class-diff.json`、argfiles、分离stdout/stderr；外层 `class-compare-run1.log/.exit`。
- class等价不是注释语义正确的证明，也不能单独证明无无效imports/token改动；已由主决策人工核 diff，独立 Java 审查另行确认 28 文件注释增量与关键消费者；审查限制见第7节。

## 4. 全量真实结果（已实跑一次，不追绿）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:/deepseekwork/_wt-workspace-w0/tools/settings-probe/build-v-probes.ps1 -Repo D:/deepseekwork/_wt-workspace-w0
```

输入在 `validation-freeze.json` 冻结640个tracked文件；全部写者结束后由主决策作为唯一验证负责人执行。全量期间以及结束后逐文件SHA漂移0；`gate-input-drift.json` 为 `[]`。

| 项 | exit | PASS | FAIL | 全部非零断言 |
|---|---:|---:|---:|---|
| VSleep2 | 1 | 1 | 2 | W-2 Timer(5)=15.57ms、Timer(16)=30.94ms；W-3 sleep(5)中位15.54ms |
| VSleep | 1 | 2 | 2 | S-2 sleep(8/12/16)=8.51/15.53/30.91ms；S-4 Timer(5)=15.50ms而另测sleep(5)=5.51ms |
| VRegr2（informational） | 1 | 13 | 2 | R-5 typingSmoothness不进match；R-6该字段不派生副本 |

最终最后行 `V-PROBES RESULT: FAILED（2 个探针未通过）`，`gate.exit=1`。所有非零探针就是表中3项。VSleep/VSleep2为既有环境敏感计时项；不因此写ALL PASS，不断言复跑一定红/绿。VRegr2按既有规则不计入失败门，但其断言没有通过；本轮不把它重新定性为过期断言，也不改平滑的当前实现、探针方向或用户裁决状态。

日志 `.scratch/workspace-w1/gate.log` SHA256 `48d2331a4324703157ddee73d11fd497d720e3e1a5f51f83b3819116f7cd9b42`；每个探针原始输出在任务树 `build/v2-probe/<Probe>.txt`。没有复用W0全量作为W1结果。

## 5. 文档/范围验证

- 当前源码编译前预检：VDocCheck PASS4 FAIL0、VDocMeta PASS7 FAIL0、VDocIndex PASS10 FAIL0，exit均0。生成INDEX模式为PASS9 FAIL0（check模式才含P-3，非丢失断言）。正式 REPORT 定稿后的最终文档门、链接与范围指纹另在收口日志记录，不能拿预检当最终文档结果。
- `git diff --check`、`git diff --cached --check`最终冻结前exit均0。主决策追加PROMPT时曾留EOF空行导致exit2，已只修契约空白，未让writer越权。
- 链接基线与当前git tracked内容快照都用原docs-governance audit脚本 `--scope artifacts`；两者audit均exit1，同4条历史断链，集合差0。没有裸扫包含.scratch/baseline的磁盘树。
- 4条：archive日/韩/繁中README → ../../releases；旧0.9.138 release会话RELEASE-NOTES → ../../2026-11-06-a1-visual-line/REPORT.md。没有新增断链，未修白名单外历史资产。
- W0三份交付文件与baseline相同，REPORT SHA `382f8a88a8dea834747070e684dab50ccee50a804e0d71de702dffae587cf3fd`、W0 gate SHA `cf54dc727a5aa5e46800e5ed2736f885e1e45b8578d4ef9b22fb609233841727`均匹配。
- tools/resources/build及其他非白名单tracked相对W1基线0改动；28Java+11白名单文档为W1已跟踪增量，另3个新增会话文件；与HEAD的W0混合diff不能冒充纯W1。

## 6. 执行/证据限制

- 首轮子代理findings.md写入被harness明确拒绝，未重命名/换工具绕过。代理完整结构化返回由主决策保存 `writer-results.json`、`integration-results.json`，coverage.tsv各域已存在。
- Workflow完成后的原agent通过SendMessage无法恢复（No transcript found），没有假称其继续执行。原3名停写，28文件注释写权写入PROMPT §8后串行移交1名集成writer。
- 首轮先前脚本语法失败以及本次一次JSON截断均发生在启动前，不算已运行代理；有效run：wf_470fc566-e86三路、wf_0e909899-368集成、wf_2ba8b79b-6be脚本准备。最多同时3，未按finding扩编。
- D0内已核实/疑似陈旧注释因任何字符禁改而保留，具体线索见writer-results.json motion域；不能宣称全库没有过期注释。

## 7. 审查结论与未验证边界

- 首轮独立审查已回收：java-reviewer 为 PASS、0 findings；code-reviewer 为 fix-required，D1 为 medium（旧行号/门禁状态快照），D2/D3/D4 为 low（来源漂移、整数纳秒来源、paint缓存与时钟写入边界）。原始结果 `review-round1.json`，没有把实现者自查冒充独审。
- 第二轮独立文档审查已确认 D1–D4 全部解决；`runTick` 投递入口、`onFullPaint` 仅首次完整 paint 时写时钟及 `>=50ms` 兜底已核准。真实返回为 `review-round2.json`，其 verdict 仍是 `fix-required`，因为新增 1 MEDIUM：主决策把当前平滑归属误断言为最终用户裁决。主决策承认错误并委派撤回该段，只记录当前 `floatsGlobal` 实现、informational 失败以及历史说明与待决定记录的冲突，保持原裁决状态，不改 PROJECT-DECISIONS。
- Java审查未逐条核实所有历史版本/日期归属，例如辉光色改为白色的具体版本号，仅确认当前HEX及改动历史；这些历史口径不作为新产品行为或发布验收事实。
- 最后一段修正由主决策逐句对照 PROJECT-DECISIONS/PARAMETER-MAP/CLAUDE，并验证反替换所得 SHA 与独审时版本一致，证明仅该段变化；证据 `review-closeout.json` 和 `decision-boundary-fix-results.json`。**没有第三轮独立复审**，不把主决策核验包装成独立 PASS。最终文档收口结果另见第13节。
- 无覆盖率数据，不报80%。未测IDE观感/屏幕present/安装发布/干净clone等价打包/Gradle可复现；W2/W3未做，仍不能称L2开发可靠性验收。
- 有D0注释、探针旧标签、内存估算实现等白名单外线索，未修；不把W1扩大成行为或工具整改。

## 8. 文件级 W1 增量（相对冻结基线）

下表不含 W0 已有变更；新会话 PROMPT/REPORT/SESSION-STATUS 三份为新增文件。生产文件仅注释；文档统计对应本轮基线到交付前正文，生成 INDEX 在正式会话登记后重新核算。

| 文件 | 增行 | 删行 | 范围 |
|---|---:|---:|---|
| `CLAUDE.md` | +13 | -12 | 当前说明/生成索引；保留 W0 既有成果 |
| `README.md` | +21 | -7 | 当前说明/生成索引；保留 W0 既有成果 |
| `README.zh-CN.md` | +14 | -4 | 当前说明/生成索引；保留 W0 既有成果 |
| `START-HERE.md` | +11 | -7 | 当前说明/生成索引；保留 W0 既有成果 |
| `docs/ARCHITECTURE.md` | +238 | -90 | 当前说明定点修正；保留 W0 既有成果 |
| `docs/CHANGE-CONTRACT.md` | +8 | -4 | 当前说明/生成索引；保留 W0 既有成果 |
| `docs/DECISIONS-PENDING.md` | +3 | -3 | 当前说明定点修正；保留 W0 既有成果 |
| `docs/INDEX.md` | +11 | -10 | 当前说明/生成索引；保留 W0 既有成果 |
| `docs/PARAMETER-MAP.md` | +25 | -14 | 当前说明/生成索引；保留 W0 既有成果 |
| `docs/STATE.md` | +4 | -1 | 当前说明/生成索引；保留 W0 既有成果 |
| `docs/_meta/index-picks.tsv` | +4 | -4 | 当前说明/生成索引；保留 W0 既有成果 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/core/DampedSpring.java` | +10 | -6 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java` | +6 | -6 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/CursorPresets.java` | +61 | -44 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/NeovideCursorSettings.java` | +25 | -8 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/SettingsField.java` | +39 | -11 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java` | +72 | -54 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimatorProbe.java` | +3 | -1 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java` | +40 | -29 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ColorPresetGroup.java` | +1 | -1 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorDiag.java` | +28 | -25 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorPresetApplier.java` | +21 | -12 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/NeovideCaretManager.java` | +7 | -2 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java` | +6 | -5 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java` | +18 | -8 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleAlwaysHighFpsAction.java` | +12 | -5 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleHideNativeCaretAction.java` | +4 | -2 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java` | +22 | -10 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/AnimationPreview.java` | +9 | -3 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/EditSession.java` | +3 | -3 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/NeovideCursorConfigurable.java` | +56 | -44 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/FrameDetailTelemetry.java` | +1 | -1 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/FrameTelemetry.java` | +9 | -5 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/MarkE01Action.java` | +1 | -1 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/StopFrameTelemetryAction.java` | +2 | -1 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryBuffers.java` | +4 | -3 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryDetailBuffers.java` | +9 | -6 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryDetailWriter.java` | +2 | -2 | 注释修正；可执行内容不变 |
| `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetrySnapshot.java` | +1 | -1 | 注释修正；可执行内容不变 |

统计源：首轮 `change-manifest.json`、文档修正后 `change-manifest-after-review.json`；交付最终逐文件 SHA/增删行另见 `final-change-manifest.json`，不以首轮清单代替最终指纹。Java 源码未再改，109 class 等价仍绑定同一源码 SHA 集合。

## 9. 56 文件覆盖级别（不是测试覆盖率）

级别是执行者对阅读深度的声明：focused-full-read 为重点全文阅读，local-verification 为局部语义核验；不保证所有注释均已核真。具体消费者/探针依据保存在各域 coverage.tsv 与 writer-results.json。主决策逐项核对路径与 ownership：56 唯一，无缺失/越域/重复。

| 域 | 文件 | 覆盖级别 |
|---|---|---|
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/core/AfterimageTrail.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/core/DampedSpring.java` | focused-full-read |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/core/GlowIntensity.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideColors.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java` | focused-full-read |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java` | focused-full-read |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimatorProbe.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretSchemeWatcher.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/EdtWatchdog.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/FirstFrameClockProbe.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/NeovideCaretManager.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java` | focused-full-read |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderSchedulerProbe.java` | local-verification |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java` | focused-full-read |
| motion | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/CursorPresets.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/CustomPresets.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/NeovideCursorSettings.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/settings/SettingsField.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/AnimPresetGroup.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ColorPresetGroup.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorPresetApplier.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleAlwaysHighFpsAction.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleFadeOutAction.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleHideNativeCaretAction.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleNeovideAction.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TogglePaintDiagAction.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/ToggleTrailModeAction.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/AnimationPreview.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/ColorPanelBinding.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/EditSession.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/NeovideCursorBundle.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/NeovideCursorConfigurable.java` | local-verification |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/PluginInfoBar.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/ProbeFacade.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/SettingsSearchIndex.java` | focused-full-read |
| settings | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/SettingsUiUtil.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorDiag.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/FrameDetailTelemetry.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/FrameTelemetry.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/MarkE01Action.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/PlatformTelemetryNotifier.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/StartFrameTelemetryAction.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/StopFrameTelemetryAction.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryAnalysis.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryBuffers.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryCategory.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryDetailBuffers.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryDetailWriter.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryNotifier.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryReportWriter.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryScenario.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetrySnapshot.java` | focused-full-read |
| render-telemetry | `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/TelemetryStats.java` | focused-full-read |

## 10. 独立审查问题处理

| ID | 首轮级别 | 已实施的处理 | 当前审查状态 |
|---|---|---|---|
| D1 | medium | 当前源码锚点按文件+符号定位，删除虚假今日行号；头部披露实际FAILED2及证据来源 | 第2轮独立审查确认解决 |
| D2 | low | leadingSnap来源去掉漂移行号，以PARAMETER-MAP小节/字段定位；裁决不变 | 第2轮独立审查确认解决 |
| D3 | low | 标称帧长写明整数纳秒来源，真实调用顺序与恢复单帧赋值边界分开 | 第2轮独立审查确认解决 |
| D4 | low | 不写回弹簧不等于paint零写入；缓存写入、首次完整paint时钟条件、R4回退分开 | 第2轮独立审查确认解决 |

首轮 Java 独审 PASS、无发现；文档修正不改源码。第二轮新增 D5（MEDIUM：平滑归属被擅自当最终裁决）已撤回，主决策核实仅替换该段；该最后修正未做第三轮独审。第2轮原结论 `fix-required` 原样保留，不伪造全 PASS。

## 11. 关键冲突与证据

下表列高风险冲突的旧说法、修正和实际消费者/探针入口。完整逐条执行记录见 writer-results.json 三路 fixedClaims/crossAreaNotes/unknowns，不能把探针源码存在当实跑通过；本轮实跑绑定第4节全量日志。

| 旧说法 / 风险 | 本轮处理 | 消费者与验证入口 |
|---|---|---|
| leadingSnap仍是占位/仅跨行消费 | 当前短跳20ms、普通跨行对齐度>0.5可0ms、A-like不读；设备级不进预设 | TrailCorner.jump；CaretAnimator.syncGlobalSettings；VLeadingSnap L-21/L-22/L-23 |
| 五参updateClocked被误当生产接线 | 生产六参含阶段D；五参明确只供旧0.9.166重放，不自行删接口 | CaretAnimator.tickSpring；SpringTrail.updateClocked两重载；VDragScope W-3/W-7 |
| gate有效即所有paint都零外推 | inactive/awaitingFirstPaint先返0；正常有效cap且非bypass才N2-zero；其他按stepCap | TrailClock.tickDt/paintDelta/stepCap；VNominalStep与VDragScope |
| recovery之后仅第一张paint外推且上限总是MAX_DT | bypass持续至下一正常正步长tick，可能多张paint；有效cap仍限标称帧 | TrailClock.bypassPaintExtrapolation；tickDt；paintDelta；onFullPaint |
| 目标刷新就直接推进四角/恢复循环补帧 | refreshTarget设目标；updateClocked先assignRanks/jump再时钟再advanceCorners；恢复分支单次给8ms或rawDt | CaretAnimator.tick/tickSpring；SpringTrail.setTarget/updateClocked；DampedSpring.advance |
| paint不推进弹簧等于完全只读 | 不写回弹簧position/velocity；完整覆盖写painted缓存；首次完整paint才结束暂停并对齐clock | SpringTrail.resolvePaintGeometry/forgetPainted；TrailClock.onFullPaint；VPaintedTelemetry |
| 预设快照仍写26项/颜色与平滑进入动画预设 | 26为历史；当前PRESET_FIELDS、应用、匹配均13；颜色和平滑分域，设备开关11 | SettingsField.build/snapshot/restoreSkipping；applyAnimPresetFields；CursorPresetApplier.matchAnimPreset；VFieldDomain/VLoadState |
| 工厂29与AnimPreset字段总数混为一谈 | 29工厂；AnimPreset15实例字段含name，14观感值含smoothTicks，13用于应用匹配 | SettingsField.build；CursorPresets.AnimPreset字段/构造器；VBuildDecl B-7 |
| 预览与生产rank共用一份实现/测试覆盖全部差异 | 独立排序实现；既有VPreviewRank比较rank场景，不能捕获两份角点顺序表的全部差异 | AnimationPreview.assignRanks/ranksForAlignment/rel；SpringTrail.assignRanks/CORNER_RELATIVE；VPreviewRank守不到的地方 |
| 常驻目标帧率等于固定实际投递/屏幕fps | 可见性、framePending、EDT/OS门控仍在；调度目标、tick记账、paint调用、present不同 | RenderScheduler.dispatchDue；CaretAnimator.runTick/computeNextDelayNs/recordFrameStats；FrameTelemetry |
| 辉光全局乘子无读者可删除 | setGlowFade生产/预览常写1但drawQuadGlow和painted观测仍读；逐trail亮度控制淡出 | CaretTrailPanel.setGlowFade/drawQuadGlow/recordPaintedQuad；AnimationPreview.step；VFadePreview |
| detail六流/停止只输出两文件 | 当前七detail含painted，另summary与frames共9；各流容量不同 | TelemetryDetailWriter.write；TelemetryReportWriter.write；TelemetryBuffers/TelemetryDetailBuffers；VPaintedTelemetry |
| 估算内存和nanoTime开销是实测 | estimatedBytes只是容量乘元素宽度；关闭诊断/测量仍求三次直接时钟实参；未测实际开销 | TelemetryDetailBuffers.estimatedBytes；CaretTrailPanel.paintComponent |
| 新架构页盖今天日期但继续留旧行号/旧未跑门禁 | 用文件+方法符号定位；实际唯一全量FAILED2原样披露；来源漂移仅机械修复 | review-round1.json D1-D4；doc-fix-results.json；doc-boundary-results.json；gate.log |

D0尚留的注释线索：glowLayers旧数量、maxTrailDistanceFactor旧消费者、animationResetThreshold旧用途、alwaysHighFps菜单说明、cursorWidth旧读者。因D0任何字符零改动，本轮只披露线索；不解除锁、不迁移字段、不声称这些都已修。VerifyPersistence旧计数标签、VCustom/VOrtho历史标签和TelemetryBuffers内存估算实现线索同样未修，不扩大W1。

## 12. 验证口径与未改变范围

- 全量实际运行 133 个注册主类；130 个 exit0、3 个非零。硬门 130 个中 128 个 exit0、2 个非零；informational 为 VOrder、VOrtho、VRegr2 三个，前两项exit0、VRegr2 exit1。不能把130个exit0简称为整个门禁通过。
- verification-loop 已按Java项目落实：完整生产javac与探针编译均完成；类型检查由javac覆盖；没有配置独立lint，不写成已跑lint；无覆盖率采集，不能报80%。本轮diff新增行凭据模式扫描无命中，不是完整安全审计。
- 生产未新增任何行为、接口、字段默认值、资源或探针；D0源码字节及HEAD diff零。class对照刻意禁调试属性（-g:none）仅用于同参数等价证明，不修改权威构建脚本的-g选项。
- 正式报告与 STATUS 同步登记 delivered；仅定点暂存本会话3文件，W0原3个暂存会话文件保留。已有生产和文档改动不批量暂存、不提交，INDEX 由原生成器重建。
- 两轮文档复审均只读；其后只有明确列出的文档纠偏与会话收口，不重跑源码全量。640 文件冻结清单绑定原全量；最终清单另行绑定交付，不能声称全量跑过之后修改的文档。

## 13. 最终收口记录

正式 REPORT 与 SESSION-STATUS 已同步登记 `delivered`，未登记用户 `accepted`。定稿落盘后的收口已实跑：

| 检查 | 实际结果 | 日志（任务树 `.scratch/workspace-w1/`） |
|---|---|---|
| VDocIndex `--write` | PASS 9 / FAIL 0，exit 0；INDEX 252 行 | `final1-1-VDocIndex.log` |
| VDocCheck | PASS 4 / FAIL 0，exit 0 | `final1-2-VDocCheck.log` |
| VDocMeta | PASS 7 / FAIL 0，exit 0 | `final1-3-VDocMeta.log` |
| VDocIndex check | PASS 10 / FAIL 0，exit 0 | `final1-4-VDocIndex.log` |
| 当前 641 个已跟踪文件快照的链接审计 | audit exit 1；与冻结基线同样 4 条历史断链，具体集合差 0、无新增 | `current-links-final1.log` / `.exit` |
| `git diff --check` / `git diff --cached --check` | 均 exit 0 | 主决策收口命令输出；最终机器记录另存 `final-verification.json` |
| D0 HEAD diff / 主库 HEAD diff | 均 exit 0 | 主决策收口命令输出；最终机器记录另存 `final-verification.json` |

全量之后改变的既有输入仅为 ARCHITECTURE、DECISIONS-PENDING、W1 PROMPT 的明确文档修正，随后增加正式 REPORT、更新 STATUS 并重生成 INDEX；56 个生产 Java 与等价编译结果的 SHA 集合保持一致，resources/tools/build 及 W0 三份交付未变。旧 `validation-freeze.json` 和门禁日志原样保留，不用最终文档指纹反推“全量已验证过最终文档”。

第二轮新增 D5（MEDIUM，产品裁决越界）已撤回：现状归属与待决定记录分开陈述，不宣布结案、不把 VRegr2 定性为过期。主决策核实最后修改仅这一段，反替换 SHA 与第二轮审查输入一致；未做第三轮独立审查。文档独审最后真实 verdict 仍是 `fix-required`，本轮以“问题已修、末段主决策核实、独立复核限制披露”交付，不伪造终审 PASS。

为绑定本节回填后的文件，最终再运行同一生成器与文档三门，输出使用独立 `final2-*` 日志；最终范围、SHA、索引行数、暂存清单与实际退出码以 `final-verification.json` / `final-change-manifest.json` 为准。该收口不复跑产品全量、不修改源码、不安装、不提交。

## 14. 后续边界

- W1 不再继续扩大注释/历史裁决审计。D0 内陈旧注释和其他白名单外线索保持未修披露，不自动解锁。
- W2 只读开工预检、W3 冷启动开发演练未执行；整个工作区仍不能宣称 L2 已验收。
- W0/W1 均未提交、未合 main；不因 delivered 自动提交、安装、归档或启动 W2。下一阶段必须由用户明确指示。
