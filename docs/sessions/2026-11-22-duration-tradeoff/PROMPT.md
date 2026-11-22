# PROMPT · 2026-11-22 · 拖尾时长与单拍连续性的离线取舍

> 状态：待用户确认后交执行会话；**只读生产代码和原始遥测，不改插件行为、不试装**。
> 角色：执行会话只按本任务书取证并写 REPORT；用户是观感与取舍的唯一裁决人。
> 仓库/工作树：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479`，分支 `fix/nominal-step`。先用 `git status --short --branch` / `git log -1` 核对；遥测报告基线提交为 `87791b2`，本 PROMPT 的文档提交会推进 HEAD。先核实 `87791b2` 仍是祖先、之后是否仅新增本 PROMPT；如有其他变化先查明，不得覆盖他人文件。

变更契约（`docs/CHANGE-CONTRACT.md` §2；本轮不安装，jar/XML 哈希不作为比较依据）：

```yaml
change_id: 2026-11-22-duration-tradeoff
base:
  commit: 执行前核实 87791b2 是当前 HEAD 的祖先，且此后仅增加本 PROMPT 文档提交；如有其它变化先查明
  jar_sha256: 不适用（不构建、不安装、不据当前已装 jar 比较候选）
  xml_sha256: 不适用（不改、不恢复用户配置；候选均用同一批录制的初始状态）
type: tooling
allowed_paths:
  - docs/sessions/2026-11-22-duration-tradeoff/REPORT.md
  - .scratch/duration-tradeoff/  # 仅新增临时分析脚本/输出，不入库
forbidden_paths:
  - src/
  - tools/settings-probe/
  - docs/INDEX.md
  - docs/E01-FRAME-EVIDENCE.md
  - 用户配置、现有遥测 CSV、其它工作树
behavior_change: none
scenario_ids: [E01]
required_checks: [分析脚本自检, 现状逐拍对账, 同批次候选复算, git status, git diff --check, D0]
acceptance_owner: user
stop_conditions: [基线不符, 路径被占用, 模型不能对账, 需要修改允许范围外文件, 需要安装或发布]
```

## 1. 背景与证据

用户原话：「我目前的观感是拖尾动画时间变长」。证据见同工作树 `docs/sessions/2026-11-22-telemetry-167/REPORT.md` 和 `REPORT-TO-DECISION.md`：三批 Enter/Backspace **形态推断**事件的 `wall100`（物理累计推进满 100 ms 所需墙钟）中位数分别是 0.9.165 的 103.0 ms（7 次）、0.9.166 的 114.6 ms（7 次）、0.9.167 的 141.2 ms（4 次）。167 与 165 的差值是这**两批录制**的 +38.2 ms / +37%，不是同负载配对实验的纯版本因果差值；`wall100` 避免位移幅度混杂，却不能消除负载差。167 会话的 tick 间隔 p99 21.309 ms，166 为 10.374 ms。167 与 166 的 Enter 路径逐位重放一致；167 实际安装状态已被用户切回 165（版本以 jar 内 `META-INF/plugin.xml` 复核）。

当前阶段 D 的 N1：仅在文档行数变化触发的跨行跳变，正常非暂停、非恢复、非兜底拍最多推进一个标称帧（240 Hz 约 4.1667 ms），多余墙钟时间丢弃且不追赶；N2 限制 paint 外推。详见 `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java` 的 `onJump`、`tickDt`、`paintDelta`，`SpringTrail.java` 的 `updateClocked`，及 `docs/sessions/2026-11-21-drag-scope/REPORT.md`。`detail-ticks.dt_ns` 位于这些截断**之前**，不可直接当实际弹簧步长。既有 `.scratch/telemetry-167/analyze2.py` 可只读参考/复算，`analyze.py` 的事件时长列不可引用。三批 CSV 前缀见遥测 REPORT §1.3、§8；本任务不能用已改过的主仓库 `docs/INDEX.md` 作为现状依据。

## 2. 目标与决策边界

用**同一批 0.9.167 录制的 4 个事件、同一组 tick/paint 时间戳及同一初始几何**，并排计算：现状 N1/N2（1 帧）、候选 B（tick 上限 2 帧，paint 上限保持 1 帧；若验证显示该组合存在屏幕倒退风险，注明并停止该候选的结论）、候选 A（仅 gate=true 时最慢角时长 100→85 ms，其他角/参数不动；若不能用生产物理公式可靠重建，则标为未验证，不编数）。必要时补列 B 的 tick/paint 均 2 帧作对照，**不是默认推荐或批准实施**。报告每事件与合计的 `wall100`（A 改时长后主指标改为 `wall_L`，即推进满该候选最慢角时长；另列固定 100 ms 时间点，不能混称）、收敛 <0.5 px 的墙钟、四角最大单拍位移及占跳变距离的比例，并说明尾巴形状变化。保留 165、166 的旧批次为背景，不把不同负载当成配对的候选效果；若要跨批次复算，必须分别在**各自批次内**比较现状与候选。

最后给用户一张易读的取舍表：能省多少墙钟、卡顿后会多跳多远、哪些只是物理模拟而非屏幕实机证据。C（累计丢弃上限）只做风险分析：超限后一拍可能集中推进，除非能证实不会恢复大跳变，否则不列为推荐实施方案。**不设“达到某数字就自动修改生产行为”的 go/no-go；是否接受现在的时长、愿否牺牲连续性或尾巴长度，必须等用户裁决。**

## 3. 非目标与允许改的文件

- 非目标：修改 `TrailClock`、阶段 D 判据、R4、调度、设置/UI、版本号、生产 jar；添加 `spring_dt_ns`；安装、push、合并、归档或删除。
- 只允许新增/修改本目录的 `REPORT.md`，以及工作树 `.scratch/duration-tradeoff/` 下**新建**的分析脚本/输出（先确认路径不存在；临时材料不入库）。本 `PROMPT.md` 由决策会话管理，执行会话不得改。其它路径仅只读，包括三批 CSV 与现有 `.scratch/telemetry-167/`。
- 如需更改允许清单外的源码、探针或既有分析脚本，停下并在 REPORT 列明阻塞；不能为得到期望数字伪造轨迹。

## 4. 验收标准

1. 每个候选与现状在**同一录制事件/同一墙钟序列**计算；给出每事件原始数、汇总口径和复算命令，候选输出标 `理想化重放`，原始 CSV 时间戳标 `实机直接`。现状重放先对照遥测 REPORT §3.1 的 `wall100` 134.0/140.8/141.2/155.0 ms 与收敛数，解释不一致；不能吻合则停止比较，不给推荐。
2. 直接调用生产 `TrailClock`/`SpringTrail` 的可用代码路径，或从当前源码精确转译并用现状与逐拍几何双重对账；记录误差界和暂停/R1/recovery/paint 对齐处理。不得仅用 `detail-ticks.dt_ns` 当弹簧实际 dt。
3. B 明确比较**同批**卡顿后最大单拍位移与现状；0.9.165 已记录的跳变比例 0.632 仅作历史参照，横移与负载不同，不得当作配对的候选效果；不能只写“更快”。验证 N2 paint 上限 ≤ N1 tick 上限，检查所比较轨迹的 paint→下一 tick 不倒退。
4. A 使用相同初始位移与生产弹簧公式（包括最慢角之外的角）；报告 `wall_L`、固定 100 ms 指标与 <0.5 px 收敛的定义区别。若时长变化使跳变分支/rank 等条件变化，需模拟真实路径或如实注明不可比较。
5. 新分析脚本先用合成时间序列自检：无卡顿时两种上限应相同；单次长间隔时 1 帧/2 帧方案分别只推进各自上限；暂停、恢复及兜底拍不得误计为 N1 丢弃。把输入、断言和运行结果写入 REPORT；若自检不通过，停止候选比较。
6. REPORT 按 `docs/SESSION-PROTOCOL.md`：结论、根因/机制、改动清单、命令与关键输出、门禁数字或未运行原因、反证/模型校验、未验证项与遗留。强调用户体验/显示器呈现未实测；当前磁盘安装不能凭 167 遥测推断。

## 5. 必跑命令（PowerShell 7；从工作树根运行）

```powershell
Set-Location 'D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479'
git status --short --branch
git log -1 --oneline
python -I .scratch/telemetry-167/analyze2.py 167 166 165
```

自建脚本的复算命令在 REPORT 原样列出并实跑（只读取原始 CSV；Python 一律 `-I`）。收尾运行：

```powershell
git status --short --branch
git diff --check
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

本轮**无代码/探针改动**，全量 `build-v-probes.ps1` 不必跑；REPORT 写“未运行（只读离线模拟）”，不能说门禁已通过。必要时跑只读源码 diff 验证生产路径零改动；禁止并发运行全量门禁。

## 6. 禁止与分支/交付

- 无用户授权不改产品手感，不安装，不 push、不建 PR、不合并 main，不动用户配置和其他 worktree；不删/移动既有文件，不 `git add -A`。
- 本任务类型：只读分析/文档，`behavior_change: none`；场景 E01（Enter/Backspace 行数变化）；`acceptance_owner: user`。起点不符、文件范围不够或模型不能对上现状时，停并报告，不自行改变验收标准。
- 版本号不变，仍称“基于 0.9.167 遥测的模拟”，**不是** 0.9.168 交付。只有 REPORT 完成并由用户选择取舍后，决策会话才写**另一份**行为修改 PROMPT。
- 报告只写到 `docs/sessions/2026-11-22-duration-tradeoff/REPORT.md`。无需提交/推送：本轮目标是给用户裁决的数据，不是发布；`.scratch/` 不入库。`docs/INDEX.md` 与 `docs/E01-FRAME-EVIDENCE.md` 的口径补齐（D4）留待独立文档任务，不得顺手修改。
