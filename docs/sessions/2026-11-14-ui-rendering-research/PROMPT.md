# PROMPT · 2026-11-14 · IntelliJ / Swing 绘制与真实帧率只读调查

> 状态：已执行（2026-11-15 凌晨北京时间完成只读调查；03:30 已发送审查请求，待决策会话审查）
> 角色：执行会话。按本任务书调查并写 REPORT，不改产品代码。
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 分支：`main`，不新建、不切换分支；不提交、不 push。
> 当前基线：0.9.160。HEAD 用 `git log -1` 实测，不假设是旧报告里的 hash。
> 类型：`docs`；`behavior_change: none`。
> **现在立即开始调查；不要等待 03:30 才开始。**

本文件自包含，不需要回翻其他会话。不要执行任何旧 PROMPT。

> **2026-11-14 夜间执行模式补充（用户强制命令）**：调查结束后不得直接结束会话。必须在完成报告后启动一个后台命令，让自己等待到 2026-11-15 03:30；该命令退出后，你必须立即发送审查请求并写通知回执。详见 §9，§9 的强制部分优先于任何“可以提前结束”的默认建议。
>
> 用户原话：「记住后台命令让他做完了直接来一个后台命令卡住他 ，运行完直接触发他运行然后他写回报 注意这是强制命令别让他忘了」

---

## 0. 用户原话与时间约定

用户原话：

> 「写一个吧 让他做完 北京时间11 月15 凌晨3：30 给你发消息（理由是限流那个时间恢复） 让他干完了 写个命令自动触发他 让他写回报消息给你 ，你这边审查完成给我电脑关机 可以吗（然后你现在写一个5点强制关机）没问题你写完提示词我去给新会话」
>
> 「等会 是你现在写完不到 3：30 他做完肯定也不到 3：30  3：30 他给你发消息触发审查」

准确含义：

1. 现在开始，在 **2026-11-15 03:30（北京时间，UTC+8）之前**完成本任务书允许的调查和报告；
2. 03:30 才向决策会话发送审查请求，不是 03:30 才开始；
3. 报告完成后先保存到磁盘；即使消息不能发送，也不能丢失报告；
4. **你不负责关机，也不得运行关机/重启命令**。05:00 是决策会话设置的系统关机兜底，不是你启动调查的时间。

## 1. 开工声明与必读

先输出：

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现（只读调查与文档） → 验证 → 审查 → REPORT
已读：§三 / §四
```

先读：

- `D:\claudework\_templates\claude-workspace-workflow.md` §三、§四；
- `CLAUDE.md`；
- `docs/SESSION-PROTOCOL.md`；
- `docs/CHANGE-CONTRACT.md`；
- `docs/ARCHITECTURE.md`；
- `docs/SCENARIOS.md`；
- `docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md`；
- `docs/sessions/2026-11-14-engineering-baseline/BASELINE-MANIFEST.md`；
- `docs/sessions/2026-11-14-engineering-baseline/REPORT.md` 中的门禁结果。

复述：本轮只读源码、已有日志和公开资料，只新增调查文档。没有生产行为变化，不修手感，不实现 FPS UI，不安装。

## 2. 起点检查

先运行：

```bash
git status --porcelain
git log -1 --oneline
git diff --exit-code 907b1bb..HEAD -- src/main/java tools/settings-probe
```

预期第三条无输出、退出码 0。注意：该范围包含**基线后已提交的核心注释修正**，差异必须只涉及注释。若看到可执行代码或探针变化，停下并在 REPORT 说明，不覆盖别人的改动。

已知四个未跟踪历史文档，必须原样保留：

- `docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-COCO.md`
- `docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-OPUS5.md`
- `docs/sessions/2026-11-10-shape-golden/DECISION-STATE.md`
- `docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md`

如果另有已跟踪改动，停止，不 mixed commit；本任务本来就禁止提交。

## 3. 目标

给决策会话一份**证据可分层的调查报告**：

- 真上游 VS Code 扩展、fork 上游、Neovide Rust 本体是不同对象；本轮不混淆；
- 解释 IntelliJ Platform / AWT / Swing 中 EDT、`repaint()` 合并、双缓冲和 `paintComponent()` 的关系；
- 把当前代码真实测量能力映射到 `到期 → 调度线程投递 → EDT 排队 → tick → repaint → paintComponent → 屏幕呈现`；
- 审计现有日志，明确哪些字段真实存在、采样条件是什么、哪些统计能从旧数据可靠计算；
- 设计后续 tick/paint/屏幕呈现的分层测量方案，特别说明诊断开销与 P50/P95/P99/max；
- 对 `VSleep`/`VSleep2` 只整理已有证据与矛盾，不宣称已找到机制；
- 输出下一步候选任务及边界，但不实施任何手感、调度、动画或绘制改动。

## 4. 非目标与禁止事项

1. 不改 `src/**`、`tools/**`、`build/**`、Gradle、安装脚本、资源或测试断言；
2. 不改 `core/NeovideConfig.java`，D0 必须保持零 diff；
3. 不改动画时长、`MAX_DT`、rank、reset、focus、recovery、帧率、调度、绘制；
4. 不新增动画探针、不新增 UI 控件、不实现实时 FPS 显示；
5. 不安装/回退/打包 jar，不启动/关闭 IDE，不运行 UI Robot，不模拟用户输入；
6. 不修改用户 XML、IDE 设置、环境变量或注册表；
7. 不下载/安装 profiler 或其他软件，不附加运行中 JVM，不采集线程 dump；
8. 不删除、移动、归档、清理文件/分支/worktree，不 clean/reset；
9. 不提交、不 push、不建 PR、不改 remote；
10. 不运行全量门禁：本轮没有源码/探针变更，且不能与其他会话并发跑门禁；
11. 不把 `fps=` 或 tick/paint 频率称为真实屏幕呈现 FPS；
12. 不因用户说过“吞字”而声称已复现或已定位；S03 尚无稳定复现路径；
13. 不根据平均 FPS 得出“流畅”结论，不替用户裁决手感；
14. 不运行关机、重启、注销、休眠命令，不创建/取消计划任务。§9 明确要求的 Bash 后台等待命令不是 Windows 计划任务，允许且必须执行。

## 5. 允许改的文件

只允许新建或修改：

- `docs/sessions/2026-11-14-ui-rendering-research/PROMPT.md`（状态登记）；
- `docs/sessions/2026-11-14-ui-rendering-research/REPORT.md`；
- `docs/sessions/2026-11-14-ui-rendering-research/EVIDENCE.md`（可选，保存较长证据索引与原文摘录）；
- `docs/sessions/2026-11-14-ui-rendering-research/NOTIFY-REVIEW.md`（可选，消息发送记录）；
- `docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md`（正式调查结论）；
- `docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md`（仅更新已执行/未执行状态及链接）；
- `docs/INDEX.md`（仅登记本轮目录与调查报告链接，不重写全库计数）。

其他文件全部只读。若必须改清单外文件才能完成任务，停止并报告，不扩大范围。

## 6. 必做工作

### A. 官方资料原文（R1–R3）

按研究计划阅读并记录实际 URL、访问日期、标题、关键段落：

1. JetBrains 官方博客 *Investigating IntelliJ Platform UI Freezes*；
2. `https://plugins.jetbrains.com/docs/intellij/threading-model.html`；
3. `https://plugins.jetbrains.com/docs/intellij/performance.html`。

必要时再查 IntelliJ Platform 官方开源实现或 Oracle JDK 文档，核实：

- EDT 的职责和线程约束；
- `repaint()` 异步请求、dirty region 合并及 `RepaintManager`；
- `paintComponent()` 何时实际执行；
- Swing 双缓冲与窗口/屏幕呈现之间不能混淆的边界；
- 官方诊断 UI freeze 的方法，哪些适用于插件、哪些需要平台级工具。

如果网页访问失败，记录 URL、错误原文和未验证项。可用搜索引擎定位页面，但不得把搜索摘要当成读过原文。**没有来源就不能写成官方事实。**

### B. 当前源码的真实观测边界

只读检查至少这些类及相关调用点：

- `ui/RenderScheduler.java`；
- `ui/CaretAnimator.java`；
- `ui/CaretTrailPanel.java`；
- `ui/CursorDiag.java`；
- `ui/EdtWatchdog.java`（如实际文件名不同，以 Glob/Grep 定位为准）。

输出一张表：链路阶段 / 当前调用点 / 已记录字段 / 采样或过滤条件 / 能证明什么 / 不能证明什么。

必须核实而不是照抄旧计划：

- `sleepLate` 与 `edtWait` 是否真的存在于当前代码、如何定义；
- `[tick]`、`[paint]`、`[frame]` 各字段与采样/过滤/预算；
- `paintComponent` 的 `cost` 是否只是该方法自身耗时；
- `fps=` 的计数窗口和分母，能否代表 tick 频率；
- 是否已有 repaint 请求计数与实际 paint 计数的一一对应关系；
- 透明覆盖层、双缓冲、dirty region 的现有实现；
- 诊断开关关闭时是否仍有可观测开销（只读判断须标“静态推断”，不是实机实测）。

### C. 已有日志与历史门禁证据

可只读查看：

- `%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-*.log`；
- 实际 `PathManager.getLogPath()` 对应位置（若上面不是当前平台路径，先定位再读）；
- `docs/sessions/2026-11-14-engineering-baseline/REPORT.md`；
- `docs/sessions/2026-11-14-comment-audit/REPORT.md`；
- 相关历史报告，仅作为当时证据，必须标日期和版本。

要求：

- 只分析**已存在**日志，不为了制造日志而启动 IDE 或操作用户编辑器；
- 说明日志来自哪个 jar/日期/配置；不能关联基线的只作为历史观察，不冒充 0.9.160 新测量；
- 先确认字段存在，再计算分布。没有足够 tick/paint 全帧数据时，明确写“不足以计算”，不能靠慢路径日志补出全帧 FPS；
- 不要为凑齐 S01–S08 编造样本。S01–S08 仍是手工场景，未经用户操作不得标已采集；
- 把 S01–S08 的“现有证据 / 缺失数据 / 后续采集步骤”列成矩阵。

### D. VSleep / VSleep2 证据台账

只整理：

- 最近一次 `FAILED` 的完整失败名单和关键数字；
- 历史上相反或不一致的计时器观测及来源；
- 哪些机制只是候选解释，哪些有实测支持；
- 后续怎样在不影响用户 IDE 的情况下核实。

不得宣称“根因就是 Windows 固定 15.6ms”“修复完成”或“已排除某层”。本轮不重跑门禁、不改探针。

### E. 后续测量方案

分别定义：

1. **tick 口径**：相邻 tick 开始的间隔；事件数、有效时长、P50/P95/P99/max、长空洞；
2. **dispatch 口径**：到期到调度投递、投递到 EDT 执行，不能把两段混为一个延迟；
3. **paint 口径**：实际 `paintComponent` 次数、间隔和方法耗时；
4. **repaint 合并口径**：请求数和 paint 数，必须有一致的事件 ID/时间戳才能计算；
5. **屏幕呈现口径**：外部高帧率录屏/相机等独立证据；插件内部计数不能替代；
6. **诊断开销**：开关对照、采样预算、写盘位置、测量工具本身如何进入报告。

为 S01–S08 给出可重复的人工采集清单：基线 jar 哈希、完整 XML 快照、IDE/字体/行高、显示器刷新率、操作时长、原始日志保留路径。不得声称现有代码已经支持尚不存在的字段。

把候选结论映射到 `platform / scheduler / animation / render / telemetry`。如果没有实测，不得把“可能瓶颈”升级为“已定位瓶颈”。

## 7. 验收标准

| 编号 | 标准 |
|---|---|
| AC-1 | R1–R3 每篇都有实际 URL、访问日期、原文证据；失败则明确未读，不用搜索摘要替代 |
| AC-2 | 当前调度/EDT/tick/repaint/paint 调用链与字段经源码复核，含采样和过滤条件 |
| AC-3 | 报告始终区分 tick、paint、repaint 和屏幕呈现；无“真实 FPS 已测得”之类无证据表述 |
| AC-4 | 已有日志能算什么就算什么，缺失的全帧分布和 S01–S08 新样本明确标未测 |
| AC-5 | VSleep/VSleep2 只有证据台账和候选验证，不写无证据根因 |
| AC-6 | 后续测量方案包含 P50/P95/P99/max、长空洞、诊断开销、配置快照、165/240Hz 未验证项 |
| AC-7 | 没有修改清单外文件，没有生产/探针 diff，D0=0 |
| AC-8 | 没有安装、提交、push、PR、开关 IDE、写用户配置或执行关机 |
| AC-9 | REPORT 区分官方事实 / 当前源码 / 已有日志 / 静态推断 / 待实测；列出全部未验证项 |
| AC-10 | 报告在 03:30 前保存；03:30 后按 §9 尝试发送审查请求，通知失败不伪报成功 |

## 8. 必跑验证与文档检查

不需要、也不得运行全量门禁。执行：

```bash
git diff --exit-code 907b1bb..HEAD -- src/main/java tools/settings-probe
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
git diff --check
git status --porcelain
```

要求前两条无输出、退出码 0。`git status` 必须仍能看到四个历史未跟踪文档；不要将它们加入本轮变更。

检查新增 Markdown 相对链接对应文件是否存在；记录实际检查方式和结果。没有运行测试就写“本轮 docs-only，未运行全量门禁；沿用报告中的既有 FAILED 状态，非本轮新实测”。

最后用只读 `code-reviewer` 或 `java-reviewer` 审查本轮文档：重点查事实与来源是否匹配、是否把推测写成结论、是否越过权限。审查者不改文件；发现的问题在 REPORT 记录和处理。

## 9. 03:30 审查通知（强制后台等待 + 到点唤醒 + 回报）

**这一节是用户明确要求的强制命令，不是可选建议。** 调查报告提前完成后，不能直接结束会话；你必须先保存报告，再启动下面的后台等待命令，使自己的会话在 03:30 被该命令的完成事件重新唤醒。等待本身不需要保持前台 Bash 进程。

### 9.1 先确认实际会话地址

调用 `ListAgents`，确认列表中是否有这个项目的决策会话，以及它显示的名称。当前已知的 fork 名称是 `kimi3.1决策 (fork)`，但名称可能随应用状态变化，不能只凭本文盲发。

若能在列表看到对应决策会话，**复制列表显示的名称**作为 `SendMessage.to`。如果没有看到该会话，不得猜测 `local_...` ID、不得向无关会话发送。把阻塞写入 `NOTIFY-REVIEW.md`，仍执行下面的等待，到点后重试一次 `ListAgents`。

### 9.2 报告完成后必须启动的后台命令

在执行前，先用一句话说明：“这条命令只计算并等待到北京时间 2026-11-15 03:30，不访问网络、不修改文件、不控制系统；退出后将唤醒本会话发送审查请求。”

先用 PowerShell 确认目标时间：

```powershell
[System.TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([datetimeoffset]'2026-11-15T03:30:00+08:00', [System.TimeZoneInfo]::Local.Id)
```

然后用 Bash 工具的 `run_in_background: true` 执行下面这条命令。**不要加 `&`，不要前台执行；该命令只负责计时：**

```bash
pwsh -NoProfile -Command '$target = [System.TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([datetimeoffset]"2026-11-15T03:30:00+08:00", [System.TimeZoneInfo]::Local.Id); $remaining = $target - [DateTimeOffset]::Now; if ($remaining.TotalMilliseconds -gt 0) { Start-Sleep -Milliseconds ([Math]::Ceiling($remaining.TotalMilliseconds)) }; Write-Output ("REVIEW_WAKEUP " + [DateTimeOffset]::Now.ToString("o"))'
```

启动后确认工具返回了后台任务 ID。**这个后台命令的完成通知就是你的唤醒事件。** 到时先读通知里的实际时间；若早于 03:30，不得发送，重新计算剩余时间并再等待一次。

> 决策会话已在 2026-11-15 01:56（+08:00）用同型 3 秒后台命令验证：后台任务正常完成、退出码 0、完成事件正常返回。上面的 03:30 命令沿用同一写法，仅目标时间和等待时长不同。

如果当前 Bash 工具不支持 `run_in_background`，停止并如实写入 `NOTIFY-REVIEW.md`，不要用无限循环、外部常驻进程、隐藏窗口或计划任务来替代。不要直接 `sleep` 占住前台。

### 9.3 被唤醒后必须执行的动作

1. 确认 `REPORT.md` 和 `docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md` 已落盘且非空；
2. 再次 `ListAgents`，确定决策会话实际地址；
3. 用 `SendMessage` 只向该决策会话发送一次审查请求；
4. 新建/更新 `NOTIFY-REVIEW.md`，记录后台任务 ID、唤醒时间、消息目标、工具返回结果；
5. 最后才结束自己的会话。

消息正文：

```text
UI 绘制只读调查已完成，请审查 docs/sessions/2026-11-14-ui-rendering-research/REPORT.md 与 docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md。本轮未改生产代码/探针、未安装、未提交。结论与未验证项见 REPORT；请完成只读审查后向用户报告，不要替用户宣称手感改善。
```

若调查有阻塞，首句改为“UI 绘制只读调查已结束但有未验证项”，不得写“全部完成”。

### 9.4 失败纪律

- `SendMessage` 是 Claude 工具，不是 PowerShell 命令；后台计时命令只负责唤醒，不负责发消息。**唤醒后必须由你亲自调用 `SendMessage`。**
- 本机调查时，决策会话在普通 Git Bash 中执行 `claude --help` 得到 `claude: command not found`。不要假装 CLI 已验证可用；若你自行找到 CLI，也只能先读帮助，不能把未知参数当事实。
- 通知失败时保存 `NOTIFY-REVIEW.md`，写明目标、时间、后台任务 ID、工具错误原文。不得写“已通知”。
- 只重试一次 `ListAgents` 定位目标；不要向多个会话群发，不要高频轮询。
- 通知成功只代表请求已发出，不代表审查已通过。
- 不创建第二个 Claude 会话代替审查，不调用付费模型冒充决策会话。
- 不运行任何关机、重启、注销、休眠命令，不修改关机计划。

## 10. REPORT 结构

`REPORT.md` 至少包含：

1. 结论：完成哪些调查，哪些没有数据；
2. 背景与证据等级；
3. 改动清单（只能是指定文档）；
4. 官方资料 R1–R3 与来源；
5. 当前代码观测边界表；
6. 已有日志、场景矩阵、VSleep/VSleep2 台账；
7. 后续分层测量方案与候选任务；
8. 验证命令与关键输出；
9. 只读审查结果；
10. 未验证项、阻塞与偏离；
11. 03:30 通知时间、结果；未执行不能写成功。

不要把“研究计划已完成”写成“性能问题已解决”。用户才是体验与产品裁决人。
