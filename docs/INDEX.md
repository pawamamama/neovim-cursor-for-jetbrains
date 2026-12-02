# 文档索引

> 本项目有 **286 个** git 跟踪的 md 文件，其中 **126 份在 `docs/archive/`**，**其余 160 份**在活跃目录。
>
> 分布（2026-12-02 实测）：根 6 + `docs/` 顶层 30 + `docs/design/` 12 + `docs/sessions/` 76
> + `docs/upstream/` 3 + `docs/_templates/` 3 + `plans/` 18 + `build/` 10 + `tools/` 2 = 160。
>
> **只读下面标为「必读」的，其他按需查。** 归档目录里的东西**不是现状**。
>
> 最后更新：2026-12-02（P2：新增 `AUTHORITY.md` 与 3 份模板；登记 2026-11-22 三份会话 + 2026-11-21 drag-scope）

> **计数口径（写之前先跑，不要手抄上一版）**：
> ```
> git ls-files '*.md' | wc -l                    # 总数
> git ls-files 'docs/archive/*.md' | wc -l       # 归档
> git ls-files 'docs/sessions/*.md' | wc -l      # 会话
> ls *.md | wc -l                                # 根目录（不能用 git ls-files '*.md' 代替）
> ```
> 三个坑：① git 的 pathspec glob **跨目录分隔符也匹配**，`git ls-files 'docs/*.md'`
> 会把 `docs/**` 全算上（246 条，不是顶层的 29 条）；② `git ls-files` 只数**已跟踪**文件，
> 未提交的新 PROMPT / REPORT 不计入，所以数字要在提交之后再核；③ 数总数时别漏
> `tools/mask-analyzer/README.md` 这类不在 `docs/` 下的 md。

---

## 第一层：必读（新会话从这里开始）

| 文档 | 行数 | 内容 |
|---|---|---|
| [STATE.md](STATE.md) | 48 | **P0 状态实测快照**（版本 / tag / Release / worktree / 探针，附复核命令） |
| [AUTHORITY.md](AUTHORITY.md) | 190 | **文档权威层级 / 状态机 / frontmatter 契约**（P2） |
| [ARCHITECTURE.md](ARCHITECTURE.md) | 357 | **当前真实调用链 / 模块边界 / MAX_DT 职责 / 已验证 vs 待验证** |
| [CHANGE-CONTRACT.md](CHANGE-CONTRACT.md) | 176 | **每轮任务的权限、必跑检查与停止条件** |
| [SCENARIOS.md](SCENARIOS.md) | 182 | **S01–S08 + E01 真实场景目录**（手工，未自动化） |
| [E01-FRAME-EVIDENCE.md](E01-FRAME-EVIDENCE.md) | 239 | **C1.1 E01 逐帧取证**：schema=2 字段、data_flags、离线重放与录屏标记步骤 |
| [upstream/SOURCE.md](upstream/SOURCE.md) | 66 | 真上游来源、版本、文件哈希、复核命令 |
| [upstream/BEHAVIOR.md](upstream/BEHAVIOR.md) | 117 | 真上游行为规则表（参数 / jump / 弹簧 / rank / dt） |
| [upstream/DEVIATIONS.md](upstream/DEVIATIONS.md) | 105 | 与真上游的偏差，逐条分类为源码事实 / 产品选择 / 待验证 |
| [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) | 167 | **下一轮 UI 绘制瓶颈调查设计**（未执行） |
| [CURRENT-STATE-2026-11-04.md](CURRENT-STATE-2026-11-04.md) | 154 | ⚠️ **@stale 历史快照，不是现状**（2026-11-04 的 A–E 状态与 `trailSize` 讨论）。现状看 `CLAUDE.md` §二 |
| [WORKFLOW.md](WORKFLOW.md) | 129 | **每次干活的五步顺序**（bug 第一步 = 复现 + 证据） |
| [SESSION-PROTOCOL.md](SESSION-PROTOCOL.md) | 170 | **决策会话 ↔ 执行会话**：PROMPT / REPORT 模板、代理与技能分工 |
| [sessions/2026-11-05-doc-handoff/HANDOFF-TO-DECISION.md](sessions/2026-11-05-doc-handoff/HANDOFF-TO-DECISION.md) | 100 | **给决策会话的交接**：本轮改了什么、门禁出错的真相、下一轮该生成什么 |
| [START-HERE.md](../START-HERE.md) | 234 | **导航页**（不是状态真值）：门禁命令 / 地形 / 能做什么不能做什么 |
| [WORK-DISCIPLINE.md](WORK-DISCIPLINE.md) | 747 | **动手前必读**。13 条编号纪律 + 13 个专题（四-B~四-M） |
| [PROJECT-DECISIONS.md](PROJECT-DECISIONS.md) | 232 | **用户拍板的产品 / 流程决策记录**（AI 不得自行改判；遇到取舍先读这里） |
| [PARAMETER-MAP.md](PARAMETER-MAP.md) | 205 | 每个参数是否跟随预设，含字段归属表 |
| [NEXT-STEPS.md](NEXT-STEPS.md) | 360 | 待办 / 已完成 / 已放弃方向（状态真值看 `CLAUDE.md` §二） |

---

## 会话记录（`docs/sessions/`，按日期倒序）

> **规则：新会话建目录时必须同时在此登记**，否则索引又会漂。
> 一句话结论摘自该轮 `REPORT.md` §1（没有 REPORT 的摘 PROMPT 开头并注明），**不补写、不推测**。
>
> 完整性标记：`P+R` = PROMPT + REPORT 齐全 / `仅 R` = 只有 REPORT / `仅 P` = 只有 PROMPT /
> `其他` = 只有交接文档 / `空` = 目录里没有文件。
>
> 计数口径：`git ls-files 'docs/sessions/*.md' | cut -d/ -f3 | sort -u | wc -l`（当前 **38 个含已跟踪 md 的目录**）·
> `git ls-files 'docs/sessions/*.md' | wc -l`（当前 **76 份已跟踪 md**）。

| 日期 | 目录 | 完整 | 一句话结论 |
|---|---|---|---|
| 2026-11-22 | [2026-11-22-paint-no-extrapolate](sessions/2026-11-22-paint-no-extrapolate/) | `P+R` | 0.9.168 N2-zero：gate=true 的完整 paint 不再外推，recovery / 50 ms 兜底保留旧语义；同批四事件 tick 侧逐位不变，相邻完整 paint 最大内部几何位移 550.67/378.24/460.35/392.17 → 330.59 px；AC-1 字面 1e-6 未达（实测 0.000887–0.000975 px）；已安装 0.9.168，实机验收待用户，未 push |
| 2026-11-22 | [2026-11-22-telemetry-167](sessions/2026-11-22-telemetry-167/) | `仅 R` | 0.9.167 只测量：Enter/Backspace 的 100 ms 动画墙钟 `wall100` 中位 103.0 → 141.2 ms（+37%），主因是 N1 丢弃时间（净 N1 全程中位 61.1 ms），不是 R4 定格帧；与 0.9.166 代码路径逐位一致，额外变长来自该会话 EDT 更卡；`dt_ns` 早于 N1/N2 上限，不能直接当弹簧步长 |
| 2026-11-22 | [2026-11-22-duration-tradeoff](sessions/2026-11-22-duration-tradeoff/) | `P+R` | 只读离线取舍：A（gate 时慢角 100→85 ms）tick 侧收敛 318.0 → 280.5 ms（paint 侧 276.5 ms），最大单拍不变，代价是尾巴变短、斜度约减半；B（tick 上限 2 帧）`wall100` 省 20.7 ms 但卡顿后单拍跳到 452–575 px；C（累计丢弃上限）有「大跳变回归」风险；**没有 go/no-go，需用户裁决**；独立审查 1 个 HIGH（单调性断言取 min 会假绿）已修正 |
| 2026-11-21 | [2026-11-21-drag-scope](sessions/2026-11-21-drag-scope/) | `P+R` | N1/N2 收窄到「跳变那一刻文档行数变化」的跨行跳变：Enter/Backspace 保持 0.9.166，拖选 / 方向键 / 点击回到 0.9.165 逐位行为（0.000 px）；`VDragScope` 64 条、D0=0；已安装 0.9.167，实机验收待用户，未 push |
| 2026-11-21 | [2026-11-21-nominal-step](sessions/2026-11-21-nominal-step/) | `仅 P` | 待执行（试装 0.9.166，仅分支 `fix/nominal-step`）：跨行动画卡顿后每拍最多喂一个标称帧、超出时间丢弃不记账（N1），paint 外推上限同为一个标称帧（N2）；用户要求先改后实机试，拖选变差则收窄到 Enter/Backspace；理论最大单步 100ms 角 123.3→28.4px |
| 2026-11-20 | [2026-11-20-first-paint-wallclock](sessions/2026-11-20-first-paint-wallclock/) | `仅 P` | 待执行（0.9.165→0.9.166）：决策会话裁决 D′-S1——第一次完整 paint 按墙钟、从跳变 tick 起算求姿势；**先做离线门槛（cur/dp/A × 4 类录制，go/no-go 先写死），通过才实现**；不消除 EDT 停顿，也不让后续 2–3 次 paint 各画不同姿势；D（后台直绘）本轮不做 |
| 2026-11-20 | [2026-11-20-paint-stall-investigation](sessions/2026-11-20-paint-stall-investigation/) | `其他` | 只有 PROMPT v3 与 `FINAL-REPORT.md`（审查修正版 `338dc5b`，**子会话调查未验收**）：Enter/Backspace 断带＝EDT 排队 9–24ms + 第一次完整 paint 只画首帧 90.3px + R4 回退；`raw_dt` 25.29ms 是墙钟不是 dt；IDEA 实机未验证 |
| 2026-11-16 | [2026-11-16-cross-shape-upstream-diff](sessions/2026-11-16-cross-shape-upstream-diff/) | `P+R` | 0.9.165（`fix/cross-shape-upstream`，只做实验开）阶段 A/B/D 已交付并经两轮审查：detail-painted 流 + 残影检测 + 上游对照器 + 拉伸上限 100；合成证据 C1–C4 逐位一致、G1/G3 分叉=行内连续移动走短跳（X1）。5 组实机录制已出，客观数据在 `REPORT-OBJECTIVE-FOR-REVIEW.md`，**尚无裁决**；用户不认同「R1 引入断带」的回归归因。另有 `PROMPT-TIMELINE-RECONCILE.md`（时间轴对账，只读取证，待执行）：该报告里「上游」曲线用本机 tick 间隔喂 dt 且无滚动吸附，幅度不可引用 |
| 2026-11-16 | [2026-11-16-fps-240-tier](sessions/2026-11-16-fps-240-tier/) | `P+R` | 0.9.164：240 档接入、白名单收敛为 `normalizeTargetFps`、`VFpsPersist` 28 条 + 变异；REPORT 写于安装前（四组实测与裁决未做）；之后用户已装 0.9.164，体感「丝滑、跨行不卡」；已提交 `feat/fps-240-tier`（未合并） |
| 2026-11-16 | [2026-11-16-e01-first-frame-clock](sessions/2026-11-16-e01-first-frame-clock/) | `P+R` | 0.9.163 已装：跨行首帧不预支时间、首次上屏前时钟暂停、paint 时刻取状态、局部重绘不撕裂；录制重放大变形帧 4/1/2/4 → 5/5/8/7；实机跨行拖动明显改善但仍有断带 |
| 2026-11-15 | [2026-11-15-e01-frame-evidence](sessions/2026-11-15-e01-frame-evidence/) | `P+R` | C1.1 E01 逐帧取证交付 0.9.162：detail 六条流（schema=2）、MarkE01、离线重放；schema=1 不变；只测不改，根因未定位 |
| 2026-11-15 | [2026-11-15-s01-s08-acceptance](sessions/2026-11-15-s01-s08-acceptance/) | `仅 R` | C1 的 S01–S08 实机验收：EDT 等待主导长间隔；E01 断带不是 tick 频率问题；C1 无逐帧几何 |
| 2026-11-15 | [2026-11-15-frame-telemetry](sessions/2026-11-15-frame-telemetry/) | `P+R` | C1 帧测量层交付 0.9.161：Ctrl+Shift+A 开停、只测 TARGET、定长缓冲、停止后出汇总+CSV；关闭零开销、开启零分配；未改手感 |
| 2026-11-14 | [2026-11-14-ui-rendering-research](sessions/2026-11-14-ui-rendering-research/) | `P+R` | R1/R2 原文 + 0.9.160 日志审计：`fps=` 非 tick、`[tick]`/`[paint]` 均为有偏采样；未定位瓶颈、未改代码；VSleep 仅台账 |
| 2026-11-14 | [2026-11-14-comment-audit](sessions/2026-11-14-comment-audit/) | `P+R` | 修正 C-01…C-09 注释真实性（零行为变更）；6 文件剥注释后 `ALL_CODE_EQUIVALENT`，D0=0，门禁仅既有 `VSleep`/`VSleep2` 红 |
| 2026-11-14 | [2026-11-14-engineering-baseline](sessions/2026-11-14-engineering-baseline/) | `P+R` | 0.9.160 ff-only 收编 main；冻结 jar/XML 基线；建立架构、变更契约、场景、上游规格与 UI 调查设计；工作区只列清单 |
| 2026-11-10 | [2026-11-10-shape-golden](sessions/2026-11-10-shape-golden/) | `P+R` | 形状金表轮次；最终以 MAX_DT 1/30 + 删焦点吸附 + `VShapeGolden` 交付 0.9.160；旧 PROMPT 已标作废 |
| 2026-11-10 | [2026-11-10-rank-tiebreak](sessions/2026-11-10-rank-tiebreak/) | `仅 P` | tiebreak 根因被自家日志证伪、用户实机否定；**已作废**；只保留证据与交接 |
| 2026-11-10 | [2026-11-10-velocity-rootfix](sessions/2026-11-10-velocity-rootfix/) | `仅 P` | 残留速度根因推测，**暂挂**；未复现前不得据此改生产代码 |
| 2026-11-10 | [2026-11-10-cleanup](sessions/2026-11-10-cleanup/) | `P+R` | 收编 D2c 到 main（rebase + 快进，无 merge）、状态源统一到 `CLAUDE.md` §二、补 INDEX、出四份清理清单 |
| 2026-11-09 | [2026-11-09-delete-lag](sessions/2026-11-09-delete-lag/) | `P+R` | D1 快进收主干；D2a 证明 `vp`/`px` 在按键后第 1 帧就都变了，「平台连续返回旧像素」假设被推翻 |
| 2026-11-09 | [2026-11-09-cross-shape-arch](sessions/2026-11-09-cross-shape-arch/) | `P+R` | D2c 取证：`0.10` 下 68/68 jump 都是标准 A-like `100/72/20/20`，形状本身即主诉来源；给出三个候选方案待用户选 |
| 2026-11-09 | [2026-11-09-breakband-maxdt](sessions/2026-11-09-breakband-maxdt/) | `仅 P` | D2b **已作废**（测试设计有误：两字符 Enter 位移太小），只留 PROMPT 作历史 |
| 2026-11-08 | [2026-11-08-revert-fixed-step](sessions/2026-11-08-revert-fixed-step/) | `仅 R` | 0.9.149 相对 0.9.147 只撤固定步长，恢复 `min(rawDt, MAX_DT=50ms)` |
| 2026-11-08 | [2026-11-08-focus-snap-consume](sessions/2026-11-08-focus-snap-consume/) | `仅 R` | 0.9.147 三处修正：归位机会只对焦点回来首帧有效 / 活跃档唤醒 / 预览 resync |
| 2026-11-08 | [2026-11-08-focus-snap](sessions/2026-11-08-focus-snap/) | `仅 R` | 0.9.146 焦点回来后的第一次目标变化直接吸附；触发点是平台恢复光标，不是 `wasHidden` |
| 2026-11-08 | [2026-11-08-c2-leading-snap](sessions/2026-11-08-c2-leading-snap/) | `仅 R` | 0.9.145 短跳前缘锁定改由 `leadingSnap` 控制、删除 80ms 门控；取证结论「recovery 不是主因」 |
| 2026-11-08 | [2026-11-08-fixed-dt](sessions/2026-11-08-fixed-dt/) | `仅 R` | 0.9.144 固定物理步长 1/120s（后于 0.9.149 撤回）；报告含一处墙钟方向更正 |
| 2026-11-08 | [2026-11-08-leading-snap](sessions/2026-11-08-leading-snap/) | `仅 R` | `leadingSnap` 接线：非短跳且实验关时，对齐度 > 0.5 的前缘角固定 0ms |
| 2026-11-07 | [2026-11-07-cadence-ca](sessions/2026-11-07-cadence-ca/) | `仅 R` | A0+A1 诊断字段与精确等待产出 0.9.141；C2 按用户决定暂停，不作为交付 |
| 2026-11-07 | [2026-11-07-cadence](sessions/2026-11-07-cadence/) | `仅 R` | 方向 B：`MAX_DT` 50ms → 1/60，跨行前缘 20ms 不再被一帧归零 |
| 2026-11-07 | [2026-11-07-a-like-vs-parity](sessions/2026-11-07-a-like-vs-parity/) | `仅 R` | 实验开启后与 VS Code 1.0.1 的两处语义差异已对齐；实验关与短跳逐位不变 |
| 2026-11-06 | [2026-11-06-release-0.9.138](sessions/2026-11-06-release-0.9.138/) | `P+R` | 0.9.138-a1 发布完成：README 重写、门禁全绿、tag 与 GitHub Release 已推 |
| 2026-11-06 | [2026-11-06-multicursor-branch-diag](sessions/2026-11-06-multicursor-branch-diag/) | `P+R` | 320 条实机 `[branch]` 日志：多光标 100 条 CROSS 里 93 条是同一视觉行的像素误判；未改生产代码 |
| 2026-11-06 | [2026-11-06-a1-visual-line](sessions/2026-11-06-a1-visual-line/) | `仅 R` | A1 视觉行分支统一：同一视觉行 → SHORT，视觉行变化 → CROSS；手感待用户验收 |
| 2026-11-06 | [2026-11-06-a-like-hard-snap](sessions/2026-11-06-a-like-hard-snap/) | `P+R` | `crossShapeExperiment` 开启后改走 A-like（前缘正 20ms 走弹簧，不瞬移）；短跳逐位不变 |
| 2026-11-05 | [2026-11-05-cross-shape-experiment](sessions/2026-11-05-cross-shape-experiment/) | `P+R` | 交付默认关的设备级「跨行形状实验」开关：独立四档公式接管跨行，不读 `trailSize` |
| 2026-11-05 | [2026-11-05-doc-handoff](sessions/2026-11-05-doc-handoff/) | `其他` | 只有 `HANDOFF-TO-DECISION.md`：记录双会话流程落地与当时 6 个文档提交（**无 PROMPT/REPORT**） |
| 2026-11-05 | ~~2026-11-05-cross-line-density~~ | `空` | **空目录**（0 个文件、0 条 git 跟踪），2026-11-10 已删除（无链接，勿恢复） |

> 已归档到 docs/archive/sessions/2026-11/（仍未跟踪，不入库；未计入 38/76）：2026-11-15-e01-mask-align（P+R）、2026-11-17-leading-snap-typing（仅 P）、2026-11-21-reset-replay（REPORT-TO-DECISION）、2026-11-21-timeline-consolidation（REPORT）。

---

## 第二层：按任务查

> 想知道「能在哪些 IDE / 哪些版本 / 哪些操作系统上跑」→ 直接看
> [COMPATIBILITY.md](COMPATIBILITY.md)（2026-10-28，含代码级证据与未验证项清单）。

> **「最后核对」这一列怎么读**：填的是**该文档内容最后一次被验证与代码一致的版本**，
> 不是它的修改日期。写「未核对」的，说明本轮整理**没有逐条验证它**，
> **照抄里面的行号、字段数、文件清单之前，先自己 grep 一遍**（CLAUDE.md §11 的规矩）。

| 任务 | 文档 | 行数 | 最后核对 |
|---|---|---:|---|
| 改物理 / rank / 斜度 | [design/RANK-COLLAPSE-FIX.md](design/RANK-COLLAPSE-FIX.md) | 197 | 0.9.77，未核对 |
| **对齐真上游手感** | [upstream/SOURCE.md](upstream/SOURCE.md) / [BEHAVIOR.md](upstream/BEHAVIOR.md) / [DEVIATIONS.md](upstream/DEVIATIONS.md) | 66/117/105 | 2026-11-14，已核 |
| 旧的 VS Code 侧调研（含血缘更正） | [design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) | 389 | 2026-11-14，已核 |
| 调查绘制 / 帧率瓶颈 | [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) | 167 | 2026-11-14，仅设计未执行 |
| **采集插件内部帧数据** | [FRAME-TELEMETRY.md](FRAME-TELEMETRY.md) | 193 | 2026-11-15，已核（C1 测量层 T-1..T-12 守门） |
| **上游 vs 我们各自做了什么** | [design/UPSTREAM-PITFALLS.md](design/UPSTREAM-PITFALLS.md) | 703 | 0.9.93（2026-10-28 补分工一节） |
| 改颜色 / 渐变 / 彩虹 | [COLOR-STATE-DECISIONS.md](COLOR-STATE-DECISIONS.md) | 115 | 未核对 |
| 优化性能（含已证伪方向） | [PERFORMANCE-FPS.md](PERFORMANCE-FPS.md) | 112 | 0.9.76，未核对 |
| 理解 IDEA 平台限制 | [IDEA-PLATFORM-OPTIMIZATION.md](IDEA-PLATFORM-OPTIMIZATION.md) | 261 | 0.9.77，未核对 |
| 发版 | [RELEASE-SAFETY.md](RELEASE-SAFETY.md) | 162 | 0.9.70，未核对 |
| 接手这个项目 | [SKILL-neovide-cursor-plugin-handoff.md](SKILL-neovide-cursor-plugin-handoff.md) | 165 | 0.9.98 |
| 离线编译打包插件（通用技巧） | [SKILL-jetbrains-plugin-offline-build.md](SKILL-jetbrains-plugin-offline-build.md) | 148 | 未核对 |
| 查历史 bug | [BUG-LOG.md](BUG-LOG.md) | 1618 | 2026-11-04（§BUG-016 末尾有「结论汇总」；过程记录保留） |
| **2026-11-03 全天排查与决策材料** | [DECISION-REPORT-2026-11-03.md](archive/decisions/DECISION-REPORT-2026-11-03.md) | 249 | 看文末「2026-11-04 更正」：已装 0.9.131、B 撤回、C 保留、A 暂缓 |
| **Step C 交付（已验收）** | [STEP-C-FIX-REPORT-2026-11-04.md](archive/reports/STEP-C-FIX-REPORT-2026-11-04.md) | 328 | 2026-11-04：撤回 55ms 下限，真跨行前缘 0 ms |
| **Step B 交付（已撤回，勿当基线）** | [STEP-B-FIX-REPORT-2026-11-04.md](archive/reports/STEP-B-FIX-REPORT-2026-11-04.md) | 263 | 2026-11-04：用户从未感受到症状；仅作历史 |
| **Step B 撤回报告** | [STEP-B-REVERT-REPORT-2026-11-04.md](archive/reports/STEP-B-REVERT-REPORT-2026-11-04.md) | 207 | 2026-11-04：0.9.133 行为 = 0.9.131 |
| **Step B 撤回后的决策材料** | [DECISION-REPORT-2026-11-04-STEP-B.md](archive/decisions/DECISION-REPORT-2026-11-04-STEP-B.md) | 286 | 2026-11-04：已装版本已更正为 0.9.131 |
| **A 施工提示词（暂缓）** | [PROMPT-A-POPUP-FLICKER-2026-11-04.md](archive/prompts/PROMPT-A-POPUP-FLICKER-2026-11-04.md) | 250 | 基线已更正为 0.9.131；A 暂缓不修 |
| BUG-016 交接（2026-11-03） | [HANDOFF-2026-11-03-BUG-016.md](archive/handoffs/HANDOFF-2026-11-03-BUG-016.md) | 410 | 看文末「2026-11-04 更正」 |
| **重构值不值得做 / 优先级怎么排** | [REFACTOR-FEASIBILITY.md](REFACTOR-FEASIBILITY.md) | 266 | 0.9.92，未核对 |
| **平台 252 光标冻结修复（0.9.104 当时快照）** | [archive/reports/NIGHT-RUN-REPORT-2026-10-28.md](archive/reports/NIGHT-RUN-REPORT-2026-10-28.md) | 351 | 2026-10-28 当时记录；归档说明见文首 |
| 代码审计记录 | [CODE-AUDIT-0.9.87.md](archive/reports/CODE-AUDIT-0.9.87.md) | 722 | 0.9.87（描述当时） |
| **注释审查记录（2026-11-04）** | [archive/reports/COMMENT-AUDIT-2026-11-04.md](archive/reports/COMMENT-AUDIT-2026-11-04.md) | 81 | 本轮 9 处注释修正 + 证据；约定见 `CLAUDE.md §8.5` |
| **面板二次重构决策（2026-10-31）** | [DECISIONS-PANEL-2026-10-31.md](archive/decisions/DECISIONS-PANEL-2026-10-31.md) | 192 | 2026-10-31，用户看完 0.9.108 实机后拍板 |
| **数字输入框 / 辉光淡出 修复交付（2026-11-01）** | [FIX-INPUT-FADE-REPORT-2026-11-01.md](archive/reports/FIX-INPUT-FADE-REPORT-2026-11-01.md) | 506 | 0.9.120，含根因、变异测试与验收步骤 |
| **辉光淡出交付与决策层优化报告（2026-11-02）** | [GLOW-FADE-0.9.126-REPORT-2026-11-02.md](archive/reports/GLOW-FADE-0.9.126-REPORT-2026-11-02.md) | 294 | 0.9.126，含 B 方案、113 探针、6 组变异、P0~P3 路线图 |
| **v0.9.126 版本说明（功能 + 0.9.83 对比）** | [VERSION-0.9.126.md](archive/reports/VERSION-0.9.126.md) | 505 | 面向用户/决策层；功能总览与 0.9.83 以来变化 |
| **发版前最终审查（2026-11-01）** | [FINAL-AUDIT-2026-11-01.md](archive/reports/FINAL-AUDIT-2026-11-01.md) | 517 | 3 代理并行；P0 修复记录见 §十 |
| **设置系统重构分步方案** | [../plans/settings-refactor.md](../plans/settings-refactor.md) | 830 | 0.9.80 实测结论 |
| 清理清单与执行记录 | [../plans/cleanup-inventory.md](../plans/cleanup-inventory.md) | 222 | 0.9.61 实测 |
| 「加参数要改 8 处」的原始论证（**0.9.5 时代，勿当现状**） | [design/NEXT-REFACTOR.md](design/NEXT-REFACTOR.md) | 280 | 已加失效横幅 |
| **连续输入时拖尾跳变的修复方案** | [TYPING-JITTER-PLAN.md](TYPING-JITTER-PLAN.md) | 303 | 0.9.91，未核对 |
| 预览窗与真实光标拉伸不一致 | [design/PREVIEW-STRETCH-MISMATCH.md](design/PREVIEW-STRETCH-MISMATCH.md) | 74 | 未核对 |
| 终端/控制台接管范围调研 | [design/INPUT-ALL-SURFACES-RESEARCH.md](design/INPUT-ALL-SURFACES-RESEARCH.md) | 152 | 未核对（BUG-005 引用） |
| 输入框接管的原始想法 | [design/IDEAS-2026-10-21.md](design/IDEAS-2026-10-21.md) | 94 | 未核对（BUG-005 引用） |

---

## 第三层：已归档（**不要当现状**）

`docs/archive/` 下共 **126 份**，按主题分：

| 位置 | 主题 |
|---|---|
| `docs/archive/reports/` | 22 份：修复 / 审计 / 交付报告（BATCH3、CODE-AUDIT、FINAL-AUDIT、STEP-B/C、COMMENT-AUDIT、NIGHT-RUN、VERSION / RELEASE-NOTES 等） |
| `docs/archive/handoffs/` | 11 份：历次交接（HANDOFF-2026-10-30 ~ 11-03、BATCH2 / BATCH3、FADE、NEXT） |
| `docs/archive/decisions/` | 4 份：决策报告与面板决策（DECISION-REPORT、DECISIONS-PANEL、LEADING-SNAP-DECISION） |
| `docs/archive/prompts/` | 8 份：一次性施工提示词（`PROMPT-*`，含已作废 / 已合并） |
| `docs/archive/plans/` | 8 份：2026-10 的会话计划（工作区整理、`RUNTIME_SWITCH_KEYS` 重构、BUG-007、辉光淡出、md 收缩等；原在 `~/.claude/plans/`） |
| `docs/archive/design/` | 30 份：旧设计文档（设置系统重构系列、上游调研、多光标、IME 调研、优化批次） |
| `docs/archive/` 顶层 | 43 份：早期进度与旧版任务书（`PROGRESS` / `ROADMAP` / `VERSIONS` / `README.xx` 等） |

**要追溯「为什么当时这么决定」才去翻它们。** 它们描述的是当时，不是现在。

---

## 维护规则

**新增文档时**：
1. 先想清楚属于哪一层，加进对应表格，**填上「最后核对」版本**
2. 写在 `docs/` 下，不要往根目录堆
3. 根目录只留：`README*`（用户看的）+ `START-HERE.md`（开发档案入口）+ `LESSONS.md`

**文档过时时**：
- **移到 `docs/archive/`**，不要留在 `docs/` 里冒充现状，**也不要直接删**
- 归档子目录按类型放：`reports/`（修复/审计/交付）、`handoffs/`（交接）、
  `decisions/`（决策）、`prompts/`（一次性提示词）；旧的放 `docs/archive/` 顶层
- 移动后，把本文件与 `CLAUDE.md §9` 里指向它的行一起改掉 —— 否则索引会指向不存在的文件
- 移动后跑一次断链检查（2026-11-04 本轮用临时 Python 脚本检查，149 条链接 0 断）

**不要做的事**：
- 不要把「当前版本 / 探针数量 / 通过数」写进任何文档而不跑一遍命令（CLAUDE.md §11）
- 不要在几十份文档里各写一份状态横幅 —— 同一个数字被抄 6 份，改的时候必然漏
