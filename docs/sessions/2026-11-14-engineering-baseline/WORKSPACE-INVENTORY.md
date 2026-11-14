# 工作区盘点（2026-11-14）

> 本轮只**盘点与建议**：不删除、不移动、不归档任何 worktree / 分支 / 文件。
> 所有状态来自 2026-11-14 执行时实测；数量与提交随时会变，操作前重新跑 `git worktree list`。
>
> 相关：[BASELINE-MANIFEST.md](BASELINE-MANIFEST.md) · [PROMPT.md](PROMPT.md) ·
> [docs/INDEX.md](../../INDEX.md)

---

## 1. 七个 worktree（实测）

| # | 路径 | 分支 / HEAD | 相对 main | 脏状态 | 内容与判断 |
|---|---|---|---|---|---|
| 1 | `D:\deepseekwork\neovim-cursor-pr` | `main` @ `907b1bb` | 0 / 0 | 只有未跟踪决策文档 | 主仓库；已 ff-only 收编 0.9.160。**新开发根** |
| 2 | `.claude/worktrees/maxdt-upstream-1over30-8c768b` | `claude/maxdt-upstream-1over30-8c768b` @ `907b1bb` | 0 / 0 | 干净 | 0.9.160 的来源分支；已完全并入 main。**建议：基线验收后再列为清理候选**，本轮不动 |
| 3 | `.claude/worktrees/rank-tiebreak` | `fix/rank-tiebreak` @ `11dde16` | 2 behind / 4 ahead | 干净 | tiebreak 改动被用户实机否定；另有删吸附证据。**不合入**；只保留证据，清理需用户确认 |
| 4 | `.claude/worktrees/cross-shape-diag` | `fix/cross-shape-diag` @ `bcad090` | 16 behind / 0 ahead | 干净 | 历史诊断分支，内容已包含在 main 历史里。**归档候选**，本轮不动 |
| 5 | `D:\deepseekwork\_wt-v138` | detached @ `b5c8558`（0.9.138-a1） | 46 behind / 0 ahead | 干净 | 旧手感基线，形状金表的取数基准。**保留作对照**，不要删 |
| 6 | `D:\deepseekwork\_wt-maxdt50` | detached @ `ed8ed79` | 2 behind / 0 ahead | **有 1 个未提交修改**（`CaretAnimator.java`，+16/−1） | 已否定的 MAX_DT=50ms 实验残留。**保留证据**；清理前先确认那 16 行是否还有信息，本轮不动 |
| 7 | `D:\deepseekwork\nc-upstream-pr` | `fix/wakeup-reset-lastnanos` @ `b92d6e7` | 388 behind / 2 ahead | 干净 | 独立的 wakeup 修复（fork 分支），与本轮工程升级无关。**独立评估，不混入** |

> `git worktree list` 实测 7 条；旧文档写 8 个，以本表为准。

---

## 2. 分支（不只 worktree 里那些）

本地共有 **28 个分支**；含远程跟踪引用共 39 个。**本轮不逐个处理**，只登记与当前决策相关的：

| 分支 | 状态 | 处理建议 |
|---|---|---|
| `main` | 0.9.160 基线 | 当前开发根 |
| `claude/maxdt-upstream-1over30-8c768b` | 已并入 main | 保留，待基线验收后可清理 |
| `fix/rank-tiebreak` | **4 个提交未并入**（`6589dbd` 诊断、`69b413e` tiebreak+删吸附、`ac80bf9`/`11dde16` 文档） | **不合入**。tiebreak 部分被用户否定；删吸附已由 0.9.160 完成。只保留证据 |
| `fix/wakeup-reset-lastnanos` | 2 个提交未并入，388 behind | 独立评估；不与工程升级混在一起 |
| `fix/cross-shape-diag` | 0 ahead | 已包含在 main；归档候选 |
| `_wt-v138` 的 detached `b5c8558` | 0.9.138-a1 | 保留为形状对照基线 |
| `_wt-maxdt50` 的 detached `ed8ed79` | 已否定实验 | 保留未提交修改作证据；清理需确认 |

**说明**：`git branch -vv` 里还有大量历史分支（`claude/*`、`experiment/*`、`feat/*`、`wip/*`）。
它们不在 7 个 worktree 中，本轮没有足够证据判断去留，**一律不动**。

---

## 3. 未跟踪文档的状态标记

| 路径 | 本轮动作 | 状态 | 说明 |
|---|---|---|---|
| `docs/design/UPSTREAM-TRUTH-VS-1.0.1.md` | 保留 + 被新文档引用 | **active** | 真上游逐行事实；是 `docs/upstream/` 的依据 |
| `docs/design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md` | 保留 + 校正状态 | **active** | 工程升级方案；本轮执行其 Phase 0/1 |
| `docs/sessions/2026-11-10-shape-golden/PROMPT.md` | 顶部加状态行 | **已作废 / 被替代** | 原计划的"从 `b5c8558` 重放/继续定位"不得执行；0.9.160 已按替代方案交付 |
| `docs/sessions/2026-11-10-shape-golden/DECISION-STATE.md` | 保留 | **historical（决策记录）** | 记录当时取舍，不改 |
| `docs/sessions/2026-11-10-shape-golden/MERGE-PLAN-0.9.160.md` | 保留 | **historical（已执行）** | 0.9.160 的任务书，已由 REPORT-0.9.160.md 交付 |
| `docs/sessions/2026-11-10-shape-golden/REPORT-0.9.160.md` | 已由分支带入（tracked） | **active（证据）** | 0.9.160 的执行报告 |
| `docs/sessions/2026-11-10-rank-tiebreak/PROMPT.md` | 顶部加状态行 | **已作废** | §1 根因被自家日志证伪；tiebreak 被用户否定；不得重新执行 |
| `docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-*.md` | 保留 | **historical** | 交接与日志证据 |
| `docs/sessions/2026-11-10-velocity-rootfix/PROMPT.md` | 顶部补状态 | **暂挂** | 不属于本轮；未复现前不得按它修生产代码 |
| `docs/sessions/2026-11-14-engineering-baseline/` | 本轮目录 | **active** | PROMPT / 本清单 / 基线清单 / REPORT |

---

## 4. 风险与建议（不执行）

| 风险 | 说明 | 建议 |
|---|---|---|
| 删除 `_wt-v138` 会失去形状对照基准 | 金表基准数来自它 | **保留**，直到金表被新的场景 runner 取代 |
| 删除 `_wt-maxdt50` 会丢失未提交实验 | 有 16 行未提交修改 | 清理前先读那 16 行，确认无信息价值 |
| `maxdt-upstream` worktree 已无独立内容 | 分支已并入 main | 基线验收后可清理；本轮不动 |
| 共享 `build\v2-probe\classes` | 多个 worktree 共用编译目录 | 永远不要并发跑门禁 |
| 分支太多导致误执行旧 PROMPT | 已在本轮给三份旧 PROMPT 加状态行 | 新会话只读 `docs/sessions/2026-11-14-engineering-baseline/PROMPT.md` |

---

## 5. 本轮明确不做

- 不 `git worktree remove`；
- 不 `git branch -d/-D`；
- 不 `git clean`、不 `git reset --hard`；
- 不移动/归档任何文档；
- 不 push、不改 remote。

任何清理动作都要先列清单、经用户确认，再执行。
