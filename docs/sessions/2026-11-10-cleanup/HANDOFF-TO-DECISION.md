# HANDOFF TO DECISION · 2026-11-10 · 本轮只做文档 / 工作区整理

> 交给决策会话（Opus 5）。
> **本轮不做形状 / 修复决策**；你的产出是一份「文档 + 工作区整理」的执行 PROMPT。
> 依据：D2c 取证 REPORT（在分支 `fix/cross-shape-diag`）、D2a REPORT（已在 main）、
> 用户 2026-11-10 的现场观察。

---

## 0. 一句话

| 本轮做 | 本轮不做 |
|---|---|
| 收编 D2c 分支、统一状态文档、清理空目录 / 索引、出 worktree 清理清单 | 选形状方案、修 recovery/focus、改任何行为、push、删 worktree |

> 用户原话：「现在先交付给 opus5 决策，提醒他这轮不做决策，做文档整理和工作区整理的提示词。」

---

## 1. 我们的讨论（按时间，给决策会话补上下文）

1. **D2a（删除跟不上）**：`[dlag]` 取证证明目标 `px` 在 `stamp` 变化的**同一帧**更新，
   「平台连续多帧返回旧像素」的假设被推翻。用户随后否决了这个目标（不是他的痛点）。
2. **D2b（帧节奏 / MAX_DT）**：用户否决；`MAX_DT` 已按用户授权从 1/20 恢复到 **1/60**，
   `VCadence` 的 E-8 已反向（契约变更，非缺陷）。
3. **D2c（跨行形状）**：只取证、不改行为。关键结果：
   - **0.10**：68 个 jump **全部**是标准 A-like 形状 `100 / 72 / 20 / 20`；
   - **0.35**：37 个完整 jump 中 33 个标准，**4 个判据反转**（`0.72` 档被 20ms 抢走），
     **3 个四角混用分支**（两角 A-like + 两角短跳，`dy≈20px` 阈值）；
   - **目标更新没问题**；「飞出去斜拉」是标准形状本身；「切窗口卡顿」是 recovery/focus 的另一条路径。

---

## 2. Bug 与观察到的现象（必须原样带进决策）

### 2.1 主诉：断带 / 「飞出去斜拉出去」

- 观感：Enter 之后，拖尾朝**旧位置**斜拉出去，像飞出去。
- 证据：0.10 的 **68/68** 个 jump 都是 `100/72/20/20`；不是罕见异常触发的。
- 判断：**标准 A-like 形状本身**（前缘 20ms 先到新行、后缘 100/72ms 还在旧位置）。
  这是产品观感问题，需要用户给参考形状后才能定方案；本轮不决策。

### 2.2 切窗口后 Enter 回收卡顿

- 触发：Win 切屏回来，**几秒内**马上按 Enter；正常不切屏打代码没有。
- 证据：`[tick] recovery=true`，`rawDt = 309.957 / 419.350 / 110–159ms`，该帧 `dt=8.000ms`。
- 判断：`CaretAnimator` 的 recovery 分支（`rawDt > 100ms` 只按 8ms 推进）
  叠加焦点归位 `FocusSnapState`；与四角时长分配无关。本轮不修。

### 2.3 已排除的方向（不要再用）

- 「平台旧像素 / 补一帧不够」：D2a + D2c 都证明同帧更新。
- 「改帧率 / MAX_DT 修断带」：用户实测无改善（0.9.140 的 16.67ms 也没改善）。
- 「降 `trailSize` 修形状」：用户已拍板禁止（`PROJECT-DECISIONS` §九）。

---

## 3. 方案（已写在 D2c REPORT §4.5，本轮只记录、不选）

| 方案 | 能治什么 | 代价 |
|---|---|---|
| 前置 D：`isShortJump` 逐角 → 逐 jump | 0.35 的「四角混用分支」（3/40） | 要改 `SpringTrail`，探针契约 |
| 方案一：20ms 吸附与 rank 同源 | 0.35 的「判据反转」（4/37） | 形状会变，VS 1.0.1 对应关系要重评 |
| 方案二：跨行斜度 + 跨行前缘时长两个独立参数 | 用户主诉「飞出去斜拉」的可调性 | 2 个 State 字段 × 约 12 落点；加 UI 要先问用户 |
| 方案三：显式四档跨行梯度表 | 「飞出去」+ 档位空置 | 最大；需用户给期望形状参考 |

> **注意**：前置 D / 方案一治的是 0.35 那轮的罕见异常；用户主诉的「飞出去」只有
> 方案二或方案三能治。不要在本轮替用户选。

---

## 4. 工作区 / 分支事实（2026-11-10 实测）

| 项 | 状态 |
|---|---|
| 主仓库 | `main` @ `11410ca`，**工作区干净** |
| D2c 分支 | `fix/cross-shape-diag` @ `1cbc5e3`，**领先 main 7 个提交，未合并、未 push** |
| D2c 的 7 个提交 | `1cf4ba3` MAX_DT/VCadence、`12f1360` [xshape]、`0234342` REPORT、`1769337` 0.35 未复现、`fcca625`/`431ca86` 0.10 数据、`1cbc5e3` 用户补充观察 |
| D2a 分支 | 已并入 main（0 独有） |
| `main` vs `fork/main` | **`2 21`**（远程 2 个本地没有；本地 21 个未 push） |
| worktree | 8 个：main、`_wt_base`(301/0)、`nc-upstream-pr`(364/2)、a-like-parity(20/0)、a-like-visible(20/0)、cross-shape-diag(0/7)、delete-lag-diag(1/0)、framepace(6/1) |
| 已装插件 | **0.9.153-xshape**；`animationLength=0.1`、`diagLogging=on`、`crossShapeExperiment=on` |

**最大风险**：D2c 的 REPORT 和代码不在 main 上，决策会话只读 main 会看不到这轮证据。

---

## 5. 文档事实（2026-11-10 实测）

```
docs 下 md        182        docs/archive md   126
docs/sessions     19 个目录   docs 顶层 md      23
根目录 md         6（CLAUDE / START-HERE / LESSONS / README×2 / NOTICE）
```

- 会话完整性：同时有 PROMPT+REPORT **5 个**；只有 PROMPT **2 个**；只有 REPORT **10 个**；
  都没有 **2 个**（其中 `2026-11-05-cross-line-density` 是**空目录**）。
- **状态源重复且不一致**：

| 文档 | 它现在说 | 实际 |
|---|---|---|
| `CLAUDE.md` §二 | 已装 `0.9.151-dlag2`，「本轮将装 0.9.153-xshape」 | 已装 **0.9.153-xshape** |
| `START-HERE.md` | v0.9.138 | 落后 3 个大版本 |
| `docs/NEXT-STEPS.md` | v0.9.138 | 同上 |
| `docs/CURRENT-STATE-2026-11-04.md` | 0.9.138-a1 | 同上；但 CLAUDE.md 仍让人「先读它」 |
| `docs/INDEX.md` | 2026-11-09 索引 | **没有列出** D2c 会话 |
| main 上的 sessions | 有 D2a REPORT | **没有 D2c REPORT**（在分支上） |

- `grep -rn "ASK-HUMAN" src tools` = **0**（干净）。
- `docs/archive` 126 份是历史，**不是垃圾**，不要动。

---

## 6. 你这轮要交付什么（决策会话的产出）

写 `docs/sessions/2026-11-10-cleanup/PROMPT.md`，给执行会话，范围建议：

1. **合并** `fix/cross-shape-diag` 到 `main`（`main...分支 = 0 7`，应为 ff；要真实 merge 则停）。
2. **统一状态源**：`CLAUDE.md` §二 作为唯一状态块，写实际值（已装 `0.9.153-xshape`、
   探针 123/138/38/122、main 提交）；`START-HERE.md` / `docs/NEXT-STEPS.md` /
   `docs/CURRENT-STATE-2026-11-04.md` 改成「状态见 CLAUDE.md §二」，不要再各抄数字。
3. **`docs/INDEX.md`**：补全 19 个会话，或删除（二选一，写明理由）。
4. **空目录** `docs/sessions/2026-11-05-cross-line-density`：先列清单，再归档/删除。
5. **旧会话归档**：先列清单给用户确认，再移到 `docs/archive/sessions/`；不得批量删。
6. **worktree 清理清单**：`_wt_base`、`a-like-parity`、`a-like-visible` 可删（0 独有提交）；
   `nc-upstream-pr`、`framepace`、`cross-shape-diag` 保留；**只列不删**。
7. **不改任何行为**：不选形状方案、不修 recovery/focus、不调 A-like 常量、不 push。
8. **验收**：门禁 `ALL PASS`、`D0_EXIT=0`、`main` 含 D2c 全部 7 个提交、
   三处版本一致、无空目录、无未列清单的删除。

---

## 7. 本轮明确不做（写进 PROMPT 的非目标）

- ❌ 选方案一/二/三，或替用户决定前缘 20ms、后缘 100ms 怎么改。
- ❌ 修 recovery / focusSnap / 切窗口卡顿。
- ❌ 改 `A_LIKE_*`、`trailSize`、`assignRanks`、`MAX_DT` 以外的节奏参数。
- ❌ push、建 PR、删 worktree、批量删文档。
- ❌ 把 D2c 的罕见异常（判据反转 / 四角混用）当成用户主诉「飞出去」的根因。

---

## 8. 读什么（按顺序）

1. 本文件。
2. D2c REPORT：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\cross-shape-diag\docs\sessions\2026-11-09-cross-shape-arch\REPORT.md`
   （合并后在 main 的 `docs/sessions/2026-11-09-cross-shape-arch/REPORT.md`）。重点 §1、§4.5、§9.1、§9.2。
3. D2a REPORT：`docs/sessions/2026-11-09-delete-lag/REPORT.md`（main）。
4. `docs/PROJECT-DECISIONS.md` §九 / §十（main）。
5. `docs/SESSION-PROTOCOL.md` §4.4（PROMPT 模板）。
