---
status: reference
authority: 5
verified: 2026-12-02
scope: 汇总需要用户裁决或实机验收的开放事项（P3 手工种子）
supersedes: -
superseded_by: -
implementation: specified
---

# 待裁决 / 待验收事项汇总

> **用途**：把散落在会话 REPORT 与 `CLAUDE.md` 里的开放事项收成一张表，避免下一轮再把历史搬进来。
> **维护**：P3 先手工维护；每新增一条，必须写当前可解析的 `path:line` 来源、日期、状态与解锁动作。
> **不自动生成**：本文件不参与 `VDocIndex` 的生成；它由人维护。索引只登记它的存在。
> **行号会漂**：引用会话文件的行号在该会话被再次编辑后要重核；`docs/INDEX.md` 的行号**不得**作为来源。

## A. 待用户裁决（有选项）

| ID | 问题 | 选项 / 代价 | 来源 | 日期 | 状态 | 解锁动作 |
|---|---|---|---|---|---|---|
| D-01 | duration-tradeoff 的 A/B/C 取舍 | A 慢角 100→85 ms：tick 收敛 318.0→280.5 ms，代价是尾巴变短、斜度约减半；B tick 上限 2 帧：`wall100` 省 20.7 ms，但卡顿后单拍跳到 452–575 px；C 累计丢弃上限：有「大跳变回归」风险 | `docs/sessions/2026-11-22-duration-tradeoff/REPORT.md:18-35` | 2026-11-22 | open | 用户选定 A/B/C 或明确「都不做」后，决策会话写下一份 PROMPT |
| D-02 | 0.9.167「拖尾变长」是否处理 | 处理（继续收窄墙钟）/ 本轮不动（接受 +37% 墙钟） | `docs/sessions/2026-11-22-telemetry-167/REPORT-TO-DECISION.md:79` | 2026-11-22 | open | 用户确认是否接受当前时长；若处理，先定基线是 167 还是 165 |
| D-04 | cross-shape 时间轴对账裁决 | 接受当前对账 / 重做上游曲线 / 暂缓 | `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md:3` | 2026-11-20 | open | 用户裁决后更新 cross-shape 结论，不再把「上游」曲线当幅度依据 |
| D-05 | `slope < 0` 的语义 | 继续 clamp 成 0（纯矩形）/ 按 javadoc 用 k 推导 | `CLAUDE.md` §7.2「需要用户拍板」 | 2026-12-02 | open | 用户确认有没有手工设过负值；确认后改语义或维持并更新 javadoc |
| D-06 | 双拼强度是否做成参数条 | 做成参数（约 10 处改动）/ 保持常量 `DUAL_TONE_LUMA_FACTOR = 0.58f` | `CLAUDE.md` §7.2「需要用户拍板」 | 2026-12-02 | open | 用户决定；若做，按 `CLAUDE.md` §7.0 参数落点清单排期 |

## B. 等待用户实机验收 / 输入（无选项）

| ID | 事项 | 来源 | 日期 | 状态 | 解锁动作 |
|---|---|---|---|---|---|
| D-10 | drag-scope 0.9.167 实机验收 | `docs/sessions/2026-11-21-drag-scope/REPORT.md:3` | 2026-11-21 | waiting-user | 用户实机验收后，把 `SESSION-STATUS` 改为 `accepted` 或 `rejected` 并填证据 |
| D-11 | paint-no-extrapolate 0.9.168 实机验收 | `docs/sessions/2026-11-22-paint-no-extrapolate/REPORT.md:3` | 2026-11-22 | waiting-user | 用户实机验收后，把 `SESSION-STATUS` 改为 `accepted` 或 `rejected` 并填证据 |
| D-12 | fps-240 的 AC-9/AC-10 是否已随「已装 0.9.164」结案 | `docs/sessions/2026-11-16-fps-240-tier/REPORT.md:220` | 2026-11-16 | needs-review | 用户确认是否结案；若结案，移入下方「已排除」 |

## C. 待复核（可能已过期）

（当前无。D-03 已归入「已排除」；D-20 与下方「拖选绘制面积」重复，已去重并合并到该行。）

## 已排除（不要再当待裁决）

| 事项 | 为什么不再待裁决 | 来源 |
|---|---|---|
| D-03 paint-stall 的 D′ 锚点 | 决策会话 2026-11-20 已选 D′-S1；同分支阶段 1 离线门槛 **no-go**（G-1 1/7、Q-c 17.034 px 缩回），决策会话停止 D′-S1，不再要求用户从零选锚点 | 分支 `fix/first-paint-wallclock` 的 `docs/sessions/2026-11-20-first-paint-wallclock/PROMPT.md` 与同目录 `REPORT.md:1-40`（该分支文件不在 main 工作树；证据强度 `逐位重放`）。main 的 `docs/INDEX.md` / `session-summaries.tsv` 仍显示该会话「仅 P / 待执行」，那是只统计 main 已跟踪文件的结构推断，不否定分支 REPORT 的 no-go 结论 |
| P12–P19 已结案（帧节奏方向） | 用户 2026-11-09 拍板：P12 禁止用帧率 / 节奏参数试错当修复手段；P13–P19 均已有结论 | `docs/PROJECT-DECISIONS.md:194-218` |
| `alwaysHighFps=false` 慢放 | 用户裁决「优化路径、不在范围」 | `docs/sessions/2026-11-22-telemetry-167/REPORT-TO-DECISION.md:116` |
| 拖选绘制面积（D-20 去重合并） | 0.9.166 用户裁决「这轮先不动」；0.9.167 已把 N1/N2 收窄到 Enter/Backspace，拖选预期回 0.9.165 逐位行为；**0.9.167 是否达到预期由 D-10 实机验收，不另设待裁决项** | `docs/sessions/2026-11-21-nominal-step/REPORT.md:160-171`；`docs/sessions/2026-11-21-drag-scope/REPORT.md:3,386` |
| `leadingSnap` 是否跟随预设 | 已定为设备级：不跟随任何预设、不进自定义快照、不进 `matchAnimPreset` | `docs/PARAMETER-MAP.md`「三、完整的字段归属表 → 单行输入输出组」的 `leadingSnap` 行 |
| BUG-011 装 jar 实机验证 | 0.9.105 已修复并发布；BUG-LOG 记录「已修复」，待办索引不再列为开放项 | `docs/BUG-LOG.md:768`；`docs/PROJECT-DECISIONS.md:95` |

> 说明：P3 先做手工种子；后续可把 `DECISIONS-PENDING` 改成由显式 marker 生成。
> 不要为了生成它去改 38 份旧 REPORT。
