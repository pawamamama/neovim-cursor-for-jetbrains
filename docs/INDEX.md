# 文档索引（自动生成）

> 本文件由 tools/settings-probe/VDocIndex.java 生成，不要手改。
> 生成：java ... VDocIndex --write ；校验：java ... VDocIndex
> 统计口径：只统计 git ls-files 已跟踪的 md；未跟踪文件不计入。
> 本项目有 305 个已跟踪 md：126 份在 docs/archive/，179 份在活跃目录。
> 分布：根 6 + docs 顶层 32 + design 12 + sessions 93 + upstream 3 + _templates 3 + plans 18 + build 10 + tools 2 = 179。
> 会话：42 个目录 / 93 份 md（直接位于会话目录的 91 份，嵌套 evidence 2 份）。

## 第一层：必读

| 文档 | 行数 | 内容 |
|---|---|---|
| [STATE.md](STATE.md) | 70 | **P0 状态实测快照**（版本 / tag / Release / worktree / 探针，附复核命令；2026-12-02 标注 W1 未安装边界） |
| [AUTHORITY.md](AUTHORITY.md) | 205 | **文档权威层级 / 状态机 / frontmatter 契约**（P2） |
| [ARCHITECTURE.md](ARCHITECTURE.md) | 520 | **当前真实调用链**：六参 updateClocked / 阶段 D / N1/N2 / 7 条 detail 流 / 预览边界（2026-12-02 核真） |
| [CHANGE-CONTRACT.md](CHANGE-CONTRACT.md) | 212 | **每轮任务的权限、必跑检查与停止条件**；§4 旧基线已标为 2026-11-14 历史 |
| [SCENARIOS.md](SCENARIOS.md) | 182 | **S01–S08 + E01 真实场景目录**（手工，未自动化） |
| [E01-FRAME-EVIDENCE.md](E01-FRAME-EVIDENCE.md) | 272 | **C1.1 E01 逐帧取证**：schema=2 字段、data_flags、离线重放与录屏标记步骤 |
| [upstream/SOURCE.md](upstream/SOURCE.md) | 66 | 真上游来源、版本、文件哈希、复核命令 |
| [upstream/BEHAVIOR.md](upstream/BEHAVIOR.md) | 117 | 真上游行为规则表（参数 / jump / 弹簧 / rank / dt） |
| [upstream/DEVIATIONS.md](upstream/DEVIATIONS.md) | 105 | 与真上游的偏差，逐条分类为源码事实 / 产品选择 / 待验证 |
| [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) | 168 | **下一轮 UI 绘制瓶颈调查设计**（未执行） |
| [WORKFLOW.md](WORKFLOW.md) | 181 | **每次干活的五步顺序**（开工含手动只读预检；bug 第一步 = 复现 + 证据） |
| [SESSION-PROTOCOL.md](SESSION-PROTOCOL.md) | 288 | **主决策 ↔ 执行 / 手工双会话**：单主决策编排、PROMPT / REPORT 模板、代理与技能分工 |
| [sessions/2026-12-03-workspace-w5/PROMPT.md](sessions/2026-12-03-workspace-w5/PROMPT.md) | 91 | **W5 进行中契约**：可移植打包与使用补遗；会话文档当前未跟踪，**未进生成 INDEX** |
| [sessions/2026-12-03-workspace-w5/SESSION-STATUS.md](sessions/2026-12-03-workspace-w5/SESSION-STATUS.md) | 17 | W5 会话状态（未跟踪，未进生成 INDEX；delivered ≠ accepted，本行不预写结果） |
| [sessions/2026-11-05-doc-handoff/HANDOFF-TO-DECISION.md](sessions/2026-11-05-doc-handoff/HANDOFF-TO-DECISION.md) | 100 | **给决策会话的交接**：本轮改了什么、门禁出错的真相、下一轮该生成什么 |
| [START-HERE.md](../START-HERE.md) | 277 | **导航页**（不是状态真值）：门禁命令 / 地形 / 能做什么不能做什么 |
| [WORK-DISCIPLINE.md](WORK-DISCIPLINE.md) | 810 | **动手前必读**。13 条编号纪律 + 13 个专题（四-B~四-M）；§八 核真与编排六条（聚焦证据边界） |
| [PROJECT-DECISIONS.md](PROJECT-DECISIONS.md) | 232 | **用户拍板的产品 / 流程决策记录**（AI 不得自行改判；遇到取舍先读这里） |
| [PARAMETER-MAP.md](PARAMETER-MAP.md) | 216 | 每个参数是否跟随预设；当前 29 工厂 / 13 预设同源，26 为历史口径 |
| [NEXT-STEPS.md](NEXT-STEPS.md) | 362 | 待办 / 已完成 / 已放弃方向（状态真值看 `CLAUDE.md` §二） |
| [DECISIONS-PENDING.md](DECISIONS-PENDING.md) | 52 | **待裁决 / 待验收事项汇总**（P3 手工种子） |

## 第二层：按任务查

| 任务 | 文档 | 行数 | 最后核对 |
|---|---|---|---|
| 改物理 / rank / 斜度 | [design/RANK-COLLAPSE-FIX.md](design/RANK-COLLAPSE-FIX.md) | 196 | 0.9.77，未核对 |
| **对齐真上游手感** | [upstream/SOURCE.md](upstream/SOURCE.md) / [upstream/BEHAVIOR.md](upstream/BEHAVIOR.md) / [upstream/DEVIATIONS.md](upstream/DEVIATIONS.md) | 66 / 117 / 105 | 2026-11-14，已核 |
| 旧的 VS Code 侧调研（含血缘更正） | [design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) | 389 | 2026-11-14，已核 |
| 调查绘制 / 帧率瓶颈 | [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) | 168 | 2026-11-14，仅设计未执行 |
| **采集插件内部帧数据** | [FRAME-TELEMETRY.md](FRAME-TELEMETRY.md) | 194 | 2026-11-15，已核（C1 测量层 T-1..T-12 守门） |
| **上游 vs 我们各自做了什么** | [design/UPSTREAM-PITFALLS.md](design/UPSTREAM-PITFALLS.md) | 703 | 0.9.93（2026-10-28 补分工一节） |
| 改颜色 / 渐变 / 彩虹 | [COLOR-STATE-DECISIONS.md](COLOR-STATE-DECISIONS.md) | 114 | 未核对 |
| 优化性能（含已证伪方向） | [PERFORMANCE-FPS.md](PERFORMANCE-FPS.md) | 111 | 0.9.76，未核对 |
| 理解 IDEA 平台限制 | [IDEA-PLATFORM-OPTIMIZATION.md](IDEA-PLATFORM-OPTIMIZATION.md) | 260 | 0.9.77，未核对 |
| 发版 | [RELEASE-SAFETY.md](RELEASE-SAFETY.md) | 162 | 0.9.70，未核对 |
| 接手这个项目 | [SKILL-neovide-cursor-plugin-handoff.md](SKILL-neovide-cursor-plugin-handoff.md) | 166 | 0.9.98 |
| 离线编译打包插件（通用技巧） | [SKILL-jetbrains-plugin-offline-build.md](SKILL-jetbrains-plugin-offline-build.md) | 148 | 未核对 |
| **插件离线打包（W5 新入口）** | [BUILDING.md](BUILDING.md) | 187 | 2026-12-03 |
| 查历史 bug | [BUG-LOG.md](BUG-LOG.md) | 1620 | 2026-11-04（§BUG-016 末尾有「结论汇总」；过程记录保留） |
| **2026-11-03 全天排查与决策材料** | [archive/decisions/DECISION-REPORT-2026-11-03.md](archive/decisions/DECISION-REPORT-2026-11-03.md) | 249 | 看文末「2026-11-04 更正」：已装 0.9.131、B 撤回、C 保留、A 暂缓 |
| **Step C 交付（已验收）** | [archive/reports/STEP-C-FIX-REPORT-2026-11-04.md](archive/reports/STEP-C-FIX-REPORT-2026-11-04.md) | 328 | 2026-11-04：撤回 55ms 下限，真跨行前缘 0 ms |
| **Step B 交付（已撤回，勿当基线）** | [archive/reports/STEP-B-FIX-REPORT-2026-11-04.md](archive/reports/STEP-B-FIX-REPORT-2026-11-04.md) | 263 | 2026-11-04：用户从未感受到症状；仅作历史 |
| **Step B 撤回报告** | [archive/reports/STEP-B-REVERT-REPORT-2026-11-04.md](archive/reports/STEP-B-REVERT-REPORT-2026-11-04.md) | 207 | 2026-11-04：0.9.133 行为 = 0.9.131 |
| **Step B 撤回后的决策材料** | [archive/decisions/DECISION-REPORT-2026-11-04-STEP-B.md](archive/decisions/DECISION-REPORT-2026-11-04-STEP-B.md) | 286 | 2026-11-04：已装版本已更正为 0.9.131 |
| **A 施工提示词（暂缓）** | [archive/prompts/PROMPT-A-POPUP-FLICKER-2026-11-04.md](archive/prompts/PROMPT-A-POPUP-FLICKER-2026-11-04.md) | 250 | 基线已更正为 0.9.131；A 暂缓不修 |
| BUG-016 交接（2026-11-03） | [archive/handoffs/HANDOFF-2026-11-03-BUG-016.md](archive/handoffs/HANDOFF-2026-11-03-BUG-016.md) | 410 | 看文末「2026-11-04 更正」 |
| **重构值不值得做 / 优先级怎么排** | [REFACTOR-FEASIBILITY.md](REFACTOR-FEASIBILITY.md) | 266 | 0.9.92，未核对 |
| **平台 252 光标冻结修复（0.9.104 当时快照）** | [archive/reports/NIGHT-RUN-REPORT-2026-10-28.md](archive/reports/NIGHT-RUN-REPORT-2026-10-28.md) | 351 | 2026-10-28 当时记录；归档说明见文首 |
| 代码审计记录 | [archive/reports/CODE-AUDIT-0.9.87.md](archive/reports/CODE-AUDIT-0.9.87.md) | 722 | 0.9.87（描述当时） |
| **注释审查记录（2026-11-04）** | [archive/reports/COMMENT-AUDIT-2026-11-04.md](archive/reports/COMMENT-AUDIT-2026-11-04.md) | 81 | 本轮 9 处注释修正 + 证据；约定见 `CLAUDE.md §8.5` |
| **面板二次重构决策（2026-10-31）** | [archive/decisions/DECISIONS-PANEL-2026-10-31.md](archive/decisions/DECISIONS-PANEL-2026-10-31.md) | 283 | 2026-10-31，用户看完 0.9.108 实机后拍板 |
| **数字输入框 / 辉光淡出 修复交付（2026-11-01）** | [archive/reports/FIX-INPUT-FADE-REPORT-2026-11-01.md](archive/reports/FIX-INPUT-FADE-REPORT-2026-11-01.md) | 553 | 0.9.120，含根因、变异测试与验收步骤 |
| **辉光淡出交付与决策层优化报告（2026-11-02）** | [archive/reports/GLOW-FADE-0.9.126-REPORT-2026-11-02.md](archive/reports/GLOW-FADE-0.9.126-REPORT-2026-11-02.md) | 294 | 0.9.126，含 B 方案、113 探针、6 组变异、P0~P3 路线图 |
| **v0.9.126 版本说明（功能 + 0.9.83 对比）** | [archive/reports/VERSION-0.9.126.md](archive/reports/VERSION-0.9.126.md) | 524 | 面向用户/决策层；功能总览与 0.9.83 以来变化 |
| **发版前最终审查（2026-11-01）** | [archive/reports/FINAL-AUDIT-2026-11-01.md](archive/reports/FINAL-AUDIT-2026-11-01.md) | 539 | 3 代理并行；P0 修复记录见 §十 |
| **设置系统重构分步方案** | [plans/settings-refactor.md](../plans/settings-refactor.md) | 840 | 0.9.80 实测结论 |
| 清理清单与执行记录 | [plans/cleanup-inventory.md](../plans/cleanup-inventory.md) | 222 | 0.9.61 实测 |
| 「加参数要改 8 处」的原始论证（**0.9.5 时代，勿当现状**） | [design/NEXT-REFACTOR.md](design/NEXT-REFACTOR.md) | 280 | 已加失效横幅 |
| **连续输入时拖尾跳变的修复方案** | [TYPING-JITTER-PLAN.md](TYPING-JITTER-PLAN.md) | 303 | 0.9.91，未核对 |
| 预览窗与真实光标拉伸不一致 | [design/PREVIEW-STRETCH-MISMATCH.md](design/PREVIEW-STRETCH-MISMATCH.md) | 74 | 未核对 |
| 终端/控制台接管范围调研 | [design/INPUT-ALL-SURFACES-RESEARCH.md](design/INPUT-ALL-SURFACES-RESEARCH.md) | 151 | 未核对（BUG-005 引用） |
| 输入框接管的原始想法 | [design/IDEAS-2026-10-21.md](design/IDEAS-2026-10-21.md) | 94 | 未核对（BUG-005 引用） |

## 全量活跃文档

### 根目录

- [CLAUDE.md](../CLAUDE.md) — CLAUDE.md —— 接手这份工作前先读
- [LESSONS.md](../LESSONS.md) — LESSONS.md —— 踩坑记录与经验总结（权威汇总）
- [NOTICE.md](../NOTICE.md) — NOTICE —— 本项目是 MIT fork
- [README.md](../README.md) — Neovide Cursor for JetBrains
- [README.zh-CN.md](../README.zh-CN.md) — Neovide Cursor for JetBrains
- [START-HERE.md](../START-HERE.md) — 开发档案 —— 从这里开始

### docs/ 顶层

- [ARCHITECTURE.md](ARCHITECTURE.md) — 当前架构（2026-12-02 核真）
- [AUTHORITY.md](AUTHORITY.md) — 文档权威模型（AUTHORITY）
- [BUG-LOG.md](BUG-LOG.md) — Bug 记录（按发现顺序，含已被推翻的错误结论）
- [BUILDING.md](BUILDING.md) — 离线打包（BUILDING）
- [CHANGE-CONTRACT.md](CHANGE-CONTRACT.md) — 变更契约（AI 与人类执行会话共用）
- [COLOR-STATE-DECISIONS.md](COLOR-STATE-DECISIONS.md) — 颜色与帧率：状态理清与决策
- [COMPATIBILITY.md](COMPATIBILITY.md) — 适用范围调研：哪些 IDE、哪些版本、哪些操作系统
- [CURRENT-STATE-2026-11-04.md](CURRENT-STATE-2026-11-04.md) — 当前真相页（2026-11-04）
- [DECISIONS-PENDING.md](DECISIONS-PENDING.md) — 待裁决 / 待验收事项汇总
- [E01-FRAME-EVIDENCE.md](E01-FRAME-EVIDENCE.md) — E01 逐帧取证（C1.1）使用与字段定义
- [FRAME-TELEMETRY.md](FRAME-TELEMETRY.md) — 帧测量层（C1）使用与口径
- [GITHUB-SUPPORT-CONTRIBUTORS-FORK.md](GITHUB-SUPPORT-CONTRIBUTORS-FORK.md) — GitHub Support ticket draft — fork Contributors sidebar is empty
- [IDEA-PLATFORM-OPTIMIZATION.md](IDEA-PLATFORM-OPTIMIZATION.md) — IDEA 平台优化指南 + 240Hz 支持核查
- [NEXT-STEPS.md](NEXT-STEPS.md) — 下一步做什么
- [PARAMETER-MAP.md](PARAMETER-MAP.md) — 参数归属地图（0.9.87 建立 · 2026-10-28 重构后重写 · 2026-12-02 复核）
- [PERFORMANCE-FPS.md](PERFORMANCE-FPS.md) — 帧率上限实测报告
- [PROJECT-DECISIONS.md](PROJECT-DECISIONS.md) — 项目决策记录（PROJECT-DECISIONS）
- [REFACTOR-FEASIBILITY.md](REFACTOR-FEASIBILITY.md) — 重构的真实收益：能解决什么、不能解决什么
- [RELEASE-SAFETY.md](RELEASE-SAFETY.md) — 发布安全：升级不掉用户配置
- [SCENARIOS.md](SCENARIOS.md) — 真实场景目录（S01–S08）
- [SESSION-PROTOCOL.md](SESSION-PROTOCOL.md) — 会话交接协议（主决策 ↔ 执行 / 手工双会话）
- [SKILL-jetbrains-plugin-offline-build.md](SKILL-jetbrains-plugin-offline-build.md) — 1. IDE 装在哪
- [SKILL-neovide-cursor-plugin-handoff.md](SKILL-neovide-cursor-plugin-handoff.md) — 接手这个项目之前
- [SKILL-upstream-lessons-before-patching.md](SKILL-upstream-lessons-before-patching.md) — 改别人的项目之前，先读它自己的教训
- [STATE.md](STATE.md) — 项目状态（STATE）
- [THREE-DAY-PLAN.md](THREE-DAY-PLAN.md) — 三天收尾计划（2026-10-29 起）
- [TYPING-JITTER-PLAN.md](TYPING-JITTER-PLAN.md) — 修复：连续输入时拖尾长度跳变（charMoved 累计误判）
- [UPSTREAM-COMPARE-2026-11-02.md](UPSTREAM-COMPARE-2026-11-02.md) — 上游 v0.6.0 对比核实（2026-11-02）
- [VIDEO-SCRIPT.md](VIDEO-SCRIPT.md) — 演示视频脚本
- [WORK-DISCIPLINE.md](WORK-DISCIPLINE.md) — 工作纪律（2026-10-24 建立 · 2026-10-25 补四节，强制遵守）
- [WORKFLOW.md](WORKFLOW.md) — 工作流（本项目版）

### docs/design

- [design/IDEAS-2026-10-21.md](design/IDEAS-2026-10-21.md) — IDEAS-2026-10-21 —— 用户实机观察 + 候选功能
- [design/INPUT-ALL-SURFACES-RESEARCH.md](design/INPUT-ALL-SURFACES-RESEARCH.md) — 接管全部 IDEA 输入框 —— 调研与方案
- [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) — IntelliJ / Swing 绘制瓶颈调查计划（下一轮研究设计）
- [design/INTELLIJ-UI-RENDERING-RESEARCH.md](design/INTELLIJ-UI-RENDERING-RESEARCH.md) — IntelliJ / Swing 绘制与真实帧率调查（0.9.160 基线）
- [design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md](design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md) — 可迭代开发与工程升级方案（Phase 0/1 已授权执行）
- [design/NEXT-REFACTOR.md](design/NEXT-REFACTOR.md) — NEXT-REFACTOR（v2）—— 结构重构方案与工作安排
- [design/PREVIEW-STRETCH-MISMATCH.md](design/PREVIEW-STRETCH-MISMATCH.md) — 预览窗把「跨行」的拉伸套在了「单行」标题下
- [design/PREVIEW-TYPING-SIM.md](design/PREVIEW-TYPING-SIM.md) — 预览窗要「像真实打字 / 删除」——方案（2026-10-28）
- [design/RANK-COLLAPSE-FIX.md](design/RANK-COLLAPSE-FIX.md) — rank 塌缩：为什么单行打字画不出斜缎带
- [design/UPSTREAM-PITFALLS.md](design/UPSTREAM-PITFALLS.md) — 上游踩坑档案：README #1–#21 + 「已知限制」 × 当前源码逐条对照
- [design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) — 真上游 VS Code 版 1.0.1 —— 本机实测逐行事实
- [design/UPSTREAM-VSCODE-RESEARCH.md](design/UPSTREAM-VSCODE-RESEARCH.md) — VS Code 上游调研：为什么手感更好

### docs/upstream

- [upstream/BEHAVIOR.md](upstream/BEHAVIOR.md) — 真上游行为表（VS Code neovide-cursor 1.0.1）
- [upstream/DEVIATIONS.md](upstream/DEVIATIONS.md) — 与真上游的偏差清单（0.9.160 vs neovide-cursor 1.0.1）
- [upstream/SOURCE.md](upstream/SOURCE.md) — 真上游来源（VS Code 扩展 neovide-cursor 1.0.1）

### docs/_templates

- [_templates/DOC-TEMPLATE.md](_templates/DOC-TEMPLATE.md) — 【模板说明】直接复制本文件到 docs/ 下改名使用。
- [_templates/PROMPT-TEMPLATE.md](_templates/PROMPT-TEMPLATE.md) — PROMPT · <YYYY-MM-DD> · <主题>
- [_templates/REPORT-TEMPLATE.md](_templates/REPORT-TEMPLATE.md) — REPORT · <YYYY-MM-DD> · <主题>

### plans

- [plans/audit-fix-batch1.md](../plans/audit-fix-batch1.md) — 第 1 批修复计划（健壮性 / 零观感变化）
- [plans/audit-fix-batch2-round1.md](../plans/audit-fix-batch2-round1.md) — 审计第 2 批修复 · 第 1 轮计划（调度面与 read action 覆盖面）
- [plans/audit-fix-batch2-round2to4.md](../plans/audit-fix-batch2-round2to4.md) — 审计第 2 批 · 第 2~4 轮修复计划（E → F → B）
- [plans/audit-fix-batch2-round5.md](../plans/audit-fix-batch2-round5.md) — 第 2 批第 5 轮：U-H-1 核实 + G 批 8 条 + H 批 6 条
- [plans/batch3-fix.md](../plans/batch3-fix.md) — 第 3 批审查修复计划（2026-10-31）
- [plans/batch3-fix2.md](../plans/batch3-fix2.md) — 第 3 批审查收尾 · 第一批（5 条 MEDIUM）—— 计划与证据
- [plans/batch3-review-prompt.md](../plans/batch3-review-prompt.md) — 第 3 批审查 · 施工提示词（可直接整块粘贴给执行会话）
- [plans/batch3-tail.md](../plans/batch3-tail.md) — 第 3 批收尾 —— 5 条 MEDIUM + 16 条 LOW 实施计划
- [plans/cleanup-inventory.md](../plans/cleanup-inventory.md) — 清理清单（待你逐项确认）
- [plans/fix-input-and-fade.md](../plans/fix-input-and-fade.md) — 修复：数字输入框无效 + 辉光淡出无效果（2026-11-01）
- [plans/i18n.md](../plans/i18n.md) — 界面国际化计划（i18n）
- [plans/leading-snap-revert.md](../plans/leading-snap-revert.md) — 计划：半边拖尾（leadingSnap）有选择回退 —— 只留开关控件，逻辑掏空
- [plans/leading-snap-v2.md](../plans/leading-snap-v2.md) — leadingSnap v2 实现计划：回退绘制层尾巴，改走路线 C
- [plans/leading-snap.md](../plans/leading-snap.md) — 前缘贴合（半边拖尾）实现计划 —— leadingSnap
- [plans/multicursor-fix.md](../plans/multicursor-fix.md) — 多光标三异常修复计划（A 光标消失 / B 卡住+辉光常亮 / C 孤立光标串亮）
- [plans/panel-refactor.md](../plans/panel-refactor.md) — 设置面板二次重构（P11）—— 施工计划
- [plans/settings-refactor.md](../plans/settings-refactor.md) — 设置系统重构方案
- [plans/validation-sink.md](../plans/validation-sink.md) — 校验下沉 —— U-1 / U-2 / U-3（跨层重构）计划与证据

### build

- [build/body33.md](../build/body33.md) — body33.md
- [build/issue-body.md](../build/issue-body.md) — issue-body.md
- [build/issue-comment.md](../build/issue-comment.md) — issue-comment.md
- [build/issue-data.md](../build/issue-data.md) — issue-data.md
- [build/release-body-0932.md](../build/release-body-0932.md) — release-body-0932.md
- [build/release-notes-0.9.127.md](../build/release-notes-0.9.127.md) — Neovide Cursor 0.9.127 —— 多光标三异常修复
- [build/release-notes-0.9.168.md](../build/release-notes-0.9.168.md) — Neovide Cursor 0.9.168
- [build/release-notes-0.9.73.md](../build/release-notes-0.9.73.md) — release-notes-0.9.73.md
- [build/release-notes-0.9.82.md](../build/release-notes-0.9.82.md) — release-notes-0.9.82.md
- [build/release-notes-0.9.83.md](../build/release-notes-0.9.83.md) — release-notes-0.9.83.md

### tools

- [tools/cross-shape-diff/README.md](../tools/cross-shape-diff/README.md) — cross-shape-diff —— 跨行 A-like 与真上游逐帧对照（2026-11-17）
- [tools/mask-analyzer/README.md](../tools/mask-analyzer/README.md) — mask-analyzer —— 拖尾逐帧几何分析

## 会话记录

| 日期 | 目录 | 完整 | 状态 | 一句话结论 |
|---|---|---|---|---|
| 2026-12-03 | [2026-12-03-workspace-w5](sessions/2026-12-03-workspace-w5/) | `P+R` | 已交付待验收 | W5无底包源码打包、21项工具回归与干净clone构建已验证，日常入口补遗已交付 |
| 2026-12-02 | [2026-12-02-workspace-w2](sessions/2026-12-02-workspace-w2/) | `P+R` | 已交付待验收 | W2 手动只读开工预检已交付；最终独立自检547通过，产品全量FAILED2如实保留 |
| 2026-12-02 | [2026-12-02-workspace-w1](sessions/2026-12-02-workspace-w1/) | `P+R` | 已交付待验收 | W1 注释与当前地图已交付；56 文件分级核查、28 个 Java 仅注释、109 class 全字节等价；全量 FAILED 2 个既有计时探针；Java 独审 PASS，文档两轮问题修正，末段由主决策核实未做第三轮独审 |
| 2026-12-02 | [2026-12-02-workspace-w0](sessions/2026-12-02-workspace-w0/) | `P+R` | 已交付待验收 | W0 已完成并做第 1 轮定点修正：开工命令/协议/模板/状态收口 + 第一轮审查 1 HIGH/1 MEDIUM/1 LOW 修正；最终独立复审 PASS 0 阻塞；全量门禁原日志 FAILED 2 个环境敏感探针（VSleep/VSleep2），本轮未重跑 |
| 2026-11-22 | [2026-11-22-telemetry-167](sessions/2026-11-22-telemetry-167/) | `仅 R` | 已交付待验收 | 0.9.167 只测量：Enter/Backspace 的 100 ms 动画墙钟 `wall100` 中位 103.0 → 141.2 ms（+37%），主因是 N1 丢弃时间（净 N1 全程中位 61.1 ms），不是 R4 定格帧；与 0.9.166 代码路径逐位一致，额外变长来自该会话 EDT 更卡；`dt_ns` 早于 N1/N2 上限，不能直接当弹簧步长 |
| 2026-11-22 | [2026-11-22-paint-no-extrapolate](sessions/2026-11-22-paint-no-extrapolate/) | `P+R` | 已交付待验收 | 0.9.168 N2-zero：gate=true 的完整 paint 不再外推，recovery / 50 ms 兜底保留旧语义；同批四事件 tick 侧逐位不变，相邻完整 paint 最大内部几何位移 550.67/378.24/460.35/392.17 → 330.59 px；AC-1 字面 1e-6 未达（实测 0.000887–0.000975 px）；已安装 0.9.168，实机验收待用户，未 push |
| 2026-11-22 | [2026-11-22-duration-tradeoff](sessions/2026-11-22-duration-tradeoff/) | `P+R` | 已交付待验收 | 只读离线取舍：A（gate 时慢角 100→85 ms）tick 侧收敛 318.0 → 280.5 ms（paint 侧 276.5 ms），最大单拍不变，代价是尾巴变短、斜度约减半；B（tick 上限 2 帧）`wall100` 省 20.7 ms 但卡顿后单拍跳到 452–575 px；C（累计丢弃上限）有「大跳变回归」风险；**没有 go/no-go，需用户裁决**；独立审查 1 个 HIGH（单调性断言取 min 会假绿）已修正 |
| 2026-11-21 | [2026-11-21-nominal-step](sessions/2026-11-21-nominal-step/) | `P+R` | 部分验收 | 0.9.166 Enter/Backspace 已验收；0.9.167（drag-scope）尚缺 Enter/Backspace 与拖选两组逐字验收 |
| 2026-11-21 | [2026-11-21-drag-scope](sessions/2026-11-21-drag-scope/) | `P+R` | 已交付待验收 | N1/N2 收窄到「跳变那一刻文档行数变化」的跨行跳变：Enter/Backspace 保持 0.9.166，拖选 / 方向键 / 点击回到 0.9.165 逐位行为（0.000 px）；`VDragScope` 64 条、D0=0；已安装 0.9.167，实机验收待用户，未 push |
| 2026-11-20 | [2026-11-20-paint-stall-investigation](sessions/2026-11-20-paint-stall-investigation/) | `P+R` | 已交付待验收 | 只有 PROMPT v3 与 `FINAL-REPORT.md`（审查修正版，**子会话调查未验收**）：Enter/Backspace 断带＝EDT 排队 9–24ms + 第一次完整 paint 只画首帧 90.3px + R4 回退；`raw_dt` 25.29ms 是墙钟不是 dt；IDEA 实机未验证 |
| 2026-11-20 | [2026-11-20-first-paint-wallclock](sessions/2026-11-20-first-paint-wallclock/) | `仅 P` | 待执行 | 待执行（0.9.165→0.9.166）：决策会话裁决 D′-S1——第一次完整 paint 按墙钟、从跳变 tick 起算求姿势；**先做离线门槛（cur/dp/A × 4 类录制，go/no-go 先写死），通过才实现**；不消除 EDT 停顿，也不让后续 2–3 次 paint 各画不同姿势；D（后台直绘）本轮不做 |
| 2026-11-16 | [2026-11-16-fps-240-tier](sessions/2026-11-16-fps-240-tier/) | `P+R` | 已交付待验收 | 0.9.164：240 档接入、白名单收敛为 `normalizeTargetFps`、`VFpsPersist` 28 条 + 变异；REPORT 写于安装前（四组实测与裁决未做）；之后用户已装 0.9.164，体感「丝滑、跨行不卡」；已提交 `feat/fps-240-tier`（未合并） |
| 2026-11-16 | [2026-11-16-e01-first-frame-clock](sessions/2026-11-16-e01-first-frame-clock/) | `P+R` | 已交付待验收 | 0.9.163 已装：跨行首帧不预支时间、首次上屏前时钟暂停、paint 时刻取状态、局部重绘不撕裂；录制重放大变形帧 4/1/2/4 → 5/5/8/7；实机跨行拖动明显改善但仍有断带 |
| 2026-11-16 | [2026-11-16-cross-shape-upstream-diff](sessions/2026-11-16-cross-shape-upstream-diff/) | `P+R` | 已交付待验收 | 0.9.165（`fix/cross-shape-upstream`，只做实验开）阶段 A/B/D 已交付并经两轮审查：detail-painted 流 + 残影检测 + 上游对照器 + 拉伸上限 100；合成证据 C1–C4 逐位一致、G1/G3 分叉=行内连续移动走短跳（X1）。5 组实机录制已出，客观数据在 `REPORT-OBJECTIVE-FOR-REVIEW.md`，**尚无裁决**；用户不认同「R1 引入断带」的回归归因。另有 `PROMPT-TIMELINE-RECONCILE.md`（时间轴对账，只读取证，待执行）：该报告里「上游」曲线用本机 tick 间隔喂 dt 且无滚动吸附，幅度不可引用 |
| 2026-11-15 | [2026-11-15-s01-s08-acceptance](sessions/2026-11-15-s01-s08-acceptance/) | `仅 R` | 已交付待验收 | C1 的 S01–S08 实机验收：EDT 等待主导长间隔；E01 断带不是 tick 频率问题；C1 无逐帧几何 |
| 2026-11-15 | [2026-11-15-frame-telemetry](sessions/2026-11-15-frame-telemetry/) | `P+R` | 已交付待验收 | C1 帧测量层交付 0.9.161：Ctrl+Shift+A 开停、只测 TARGET、定长缓冲、停止后出汇总+CSV；关闭零开销、开启零分配；未改手感 |
| 2026-11-15 | [2026-11-15-e01-frame-evidence](sessions/2026-11-15-e01-frame-evidence/) | `P+R` | 已交付待验收 | C1.1 E01 逐帧取证交付 0.9.162：detail 六条流（schema=2）、MarkE01、离线重放；schema=1 不变；只测不改，根因未定位 |
| 2026-11-14 | [2026-11-14-ui-rendering-research](sessions/2026-11-14-ui-rendering-research/) | `P+R` | 已交付待验收 | R1/R2 原文 + 0.9.160 日志审计：`fps=` 非 tick、`[tick]`/`[paint]` 均为有偏采样；未定位瓶颈、未改代码；VSleep 仅台账 |
| 2026-11-14 | [2026-11-14-engineering-baseline](sessions/2026-11-14-engineering-baseline/) | `P+R` | 已交付待验收 | 0.9.160 ff-only 收编 main；冻结 jar/XML 基线；建立架构、变更契约、场景、上游规格与 UI 调查设计；工作区只列清单 |
| 2026-11-14 | [2026-11-14-comment-audit](sessions/2026-11-14-comment-audit/) | `P+R` | 已交付待验收 | 修正 C-01…C-09 注释真实性（零行为变更）；6 文件剥注释后 `ALL_CODE_EQUIVALENT`，D0=0，门禁仅既有 `VSleep`/`VSleep2` 红 |
| 2026-11-10 | [2026-11-10-velocity-rootfix](sessions/2026-11-10-velocity-rootfix/) | `仅 P` | 暂挂 | 暂挂，未作废 |
| 2026-11-10 | [2026-11-10-shape-golden](sessions/2026-11-10-shape-golden/) | `P+R` | 已交付待验收 | 形状金表轮次；最终以 MAX_DT 1/30 + 删焦点吸附 + `VShapeGolden` 交付 0.9.160；旧 PROMPT 已标作废 |
| 2026-11-10 | [2026-11-10-rank-tiebreak](sessions/2026-11-10-rank-tiebreak/) | `仅 P` | 已作废 | PROMPT 已作废，仅保留证据与交接 |
| 2026-11-10 | [2026-11-10-cleanup](sessions/2026-11-10-cleanup/) | `P+R` | 已交付待验收 | 收编 D2c 到 main（rebase + 快进，无 merge）、状态源统一到 `CLAUDE.md` §二、补 INDEX、出四份清理清单 |
| 2026-11-09 | [2026-11-09-delete-lag](sessions/2026-11-09-delete-lag/) | `P+R` | 已交付待验收 | D1 快进收主干；D2a 证明 `vp`/`px` 在按键后第 1 帧就都变了，「平台连续返回旧像素」假设被推翻 |
| 2026-11-09 | [2026-11-09-cross-shape-arch](sessions/2026-11-09-cross-shape-arch/) | `P+R` | 已交付待验收 | D2c 取证：`0.10` 下 68/68 jump 都是标准 A-like `100/72/20/20`，形状本身即主诉来源；给出三个候选方案待用户选 |
| 2026-11-09 | [2026-11-09-breakband-maxdt](sessions/2026-11-09-breakband-maxdt/) | `仅 P` | 已作废 | 已作废——测试设计有误，仅保留 PROMPT |
| 2026-11-08 | [2026-11-08-revert-fixed-step](sessions/2026-11-08-revert-fixed-step/) | `仅 R` | 已交付待验收 | 0.9.149 相对 0.9.147 只撤固定步长，恢复 `min(rawDt, MAX_DT=50ms)` |
| 2026-11-08 | [2026-11-08-leading-snap](sessions/2026-11-08-leading-snap/) | `仅 R` | 已交付待验收 | `leadingSnap` 接线：非短跳且实验关时，对齐度 > 0.5 的前缘角固定 0ms |
| 2026-11-08 | [2026-11-08-focus-snap-consume](sessions/2026-11-08-focus-snap-consume/) | `仅 R` | 已交付待验收 | 0.9.147 三处修正：归位机会只对焦点回来首帧有效 / 活跃档唤醒 / 预览 resync |
| 2026-11-08 | [2026-11-08-focus-snap](sessions/2026-11-08-focus-snap/) | `仅 R` | 已交付待验收 | 0.9.146 焦点回来后的第一次目标变化直接吸附；触发点是平台恢复光标，不是 `wasHidden` |
| 2026-11-08 | [2026-11-08-fixed-dt](sessions/2026-11-08-fixed-dt/) | `仅 R` | 已交付待验收 | 0.9.144 固定物理步长 1/120s（后于 0.9.149 撤回）；报告含一处墙钟方向更正 |
| 2026-11-08 | [2026-11-08-c2-leading-snap](sessions/2026-11-08-c2-leading-snap/) | `仅 R` | 已交付待验收 | 0.9.145 短跳前缘锁定改由 `leadingSnap` 控制、删除 80ms 门控；取证结论「recovery 不是主因」 |
| 2026-11-07 | [2026-11-07-cadence-ca](sessions/2026-11-07-cadence-ca/) | `仅 R` | 已交付待验收 | A0+A1 诊断字段与精确等待产出 0.9.141；C2 按用户决定暂停，不作为交付 |
| 2026-11-07 | [2026-11-07-cadence](sessions/2026-11-07-cadence/) | `仅 R` | 已交付待验收 | 方向 B：`MAX_DT` 50ms → 1/60，跨行前缘 20ms 不再被一帧归零 |
| 2026-11-07 | [2026-11-07-a-like-vs-parity](sessions/2026-11-07-a-like-vs-parity/) | `仅 R` | 已交付待验收 | 实验开启后与 VS Code 1.0.1 的两处语义差异已对齐；实验关与短跳逐位不变 |
| 2026-11-06 | [2026-11-06-release-0.9.138](sessions/2026-11-06-release-0.9.138/) | `P+R` | 已交付待验收 | 0.9.138-a1 发布完成：README 重写、门禁全绿、tag 与 GitHub Release 已推 |
| 2026-11-06 | [2026-11-06-multicursor-branch-diag](sessions/2026-11-06-multicursor-branch-diag/) | `P+R` | 已交付待验收 | 320 条实机 `[branch]` 日志：多光标 100 条 CROSS 里 93 条是同一视觉行的像素误判；未改生产代码 |
| 2026-11-06 | [2026-11-06-a1-visual-line](sessions/2026-11-06-a1-visual-line/) | `仅 R` | 已验收 | REPORT 记录用户已实机验收通过（二手转录，若用户否认改为 delivered） |
| 2026-11-06 | [2026-11-06-a-like-hard-snap](sessions/2026-11-06-a-like-hard-snap/) | `P+R` | 已交付待验收 | `crossShapeExperiment` 开启后改走 A-like（前缘正 20ms 走弹簧，不瞬移）；短跳逐位不变 |
| 2026-11-05 | [2026-11-05-doc-handoff](sessions/2026-11-05-doc-handoff/) | `其他` | 交接 | 只有 `HANDOFF-TO-DECISION.md`：记录双会话流程落地与当时 6 个文档提交（**无 PROMPT/REPORT**） |
| 2026-11-05 | [2026-11-05-cross-shape-experiment](sessions/2026-11-05-cross-shape-experiment/) | `P+R` | 已交付待验收 | 交付默认关的设备级「跨行形状实验」开关：独立四档公式接管跨行，不读 `trailSize` |
| 2026-11-05 | ~~2026-11-05-cross-line-density~~ | - | - | **空目录**（0 个文件、0 条 git 跟踪），2026-11-10 已删除（无链接，勿恢复） |

> 已归档到 docs/archive/sessions/ 的目录不计入上表；未跟踪目录不计入。

## 第三层：已归档

| 位置 | 主题 |
|---|---|
| `docs/archive/reports/` | 22 份：修复 / 审计 / 交付报告（BATCH3、CODE-AUDIT、FINAL-AUDIT、STEP-B/C、COMMENT-AUDIT、NIGHT-RUN、VERSION / RELEASE-NOTES 等） |
| `docs/archive/handoffs/` | 11 份：历次交接（HANDOFF-2026-10-30 ~ 11-03、BATCH2 / BATCH3、FADE、NEXT） |
| `docs/archive/decisions/` | 4 份：决策报告与面板决策（DECISION-REPORT、DECISIONS-PANEL、LEADING-SNAP-DECISION） |
| `docs/archive/prompts/` | 8 份：一次性施工提示词（`PROMPT-*`，含已作废 / 已合并） |
| `docs/archive/plans/` | 8 份：2026-10 的会话计划（工作区整理、`RUNTIME_SWITCH_KEYS` 重构、BUG-007、辉光淡出、md 收缩等） |
| `docs/archive/design/` | 30 份：旧设计文档（设置系统重构系列、上游调研、多光标、IME 调研、优化批次） |
| `docs/archive/sessions/` | 0 份：会话目录（P4 归档目标；当前无已跟踪 md） |
| `docs/archive/` | 43 份：早期进度与旧版任务书（`PROGRESS` / `ROADMAP` / `VERSIONS` / `README.xx` 等） |

## 维护规则

1. 本文件由 `tools/settings-probe/VDocIndex.java` 生成，**不要手改**；要改内容就改 sidecar 或源文件，再运行 `--write`。
2. 新增 / 修改文档后先 `git add`（只统计已跟踪 md），再 `--write`；门禁用无参数 `--check`。
3. 新会话目录必须带 `SESSION-STATUS.md`；旧目录查 `docs/_meta/session-baseline.txt`。
4. 归档只收 `accepted` / `abandoned` / `superseded` 的会话；`docs/archive/` 不计入活跃统计。
5. 「最后核对」是人工判断，不由文件 mtime 推导；写之前先核对代码。
