# PROMPT · 2026-11-21 · 阶段 D：N1/N2 收窄到 Enter/Backspace 引起的跨行跳变

> 角色：执行会话。决策会话已出本 PROMPT；用户是唯一裁决人。
> **用户原话（2026-11-21，逐字）**：
> 「下一轮最省的办法是 PROMPT 阶段 D：把 N1/N2 收窄到「Enter/Backspace 引起的跨行跳变」，拖选回 0.9.165 逐位行为；要动 TrailClock 判据 + 补探针」
> 「先写提示词，然后让新会话开工，提示词强制要求审查代理下轮审查范围是次工作树所有改动确保万无一失可以开6个代理不准子代理继续开」

---

## 0. 工作区、基线、版本

- **唯一工作树**：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479`（分支 `fix/nominal-step`）。
- 基线：0.9.165 = commit `4165088`；本分支已有 N1/N2（0.9.166，已实机验收 Enter/Backspace 成功）。
- **版本 0.9.167**（只在本分支试装；不 push、不合并 main）。
- 不碰其它工作树；不删分支/工作树；不用 `git add -A`，逐文件 add。
- **D0**：`core/NeovideConfig.java` 零 diff。

## 1. 先读（按顺序）

1. `docs/sessions/2026-11-21-nominal-step/REPORT.md` —— 0.9.166 的完整记录：N1/N2 实现、21 条 `VNominalStep`、M1–M9 变异、双审（A/B）发现与处理、实机验收。
2. `docs/sessions/2026-11-21-nominal-step/PROMPT.md` —— 上一轮契约。
3. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java`（全文）、`ui/SpringTrail.java` 的 `updateClocked` / `resolvePaintGeometry`、`ui/CaretAnimator.java` 的 `tickSpring` 与慢路径（目标读取 / read action）、`ui/FirstFrameClockProbe.java`。
4. `tools/settings-probe/VNominalStep.java`、`VFirstFrameClock.java`、`build-v-probes.ps1`。
5. `docs/SESSION-PROTOCOL.md`、`CLAUDE.md`。

## 2. 已知事实（不要重新论证）

- 0.9.166 实机（`实机直接`）：11 次跨行，每拍最大位移 / 跳变距离 = **0.203（首拍）→ 0.293（S 峰）**，与墙钟 33.9 / 24.0 / 19.8 ms 无关；对比 0.9.165 的 **0.632**，比例约减半。Enter/Backspace 用户验收成功。
- 拖选绘制面积增大（`实机直接`）：`repaint.request.area` p99 **7,623 → 57,236**、max **2.08M → 5.29M**，`paint.regionExtension` p99=118.075。用户观察一致。
- 用户裁决：本轮把拖选恢复到 0.9.165 **逐位行为**；Enter/Backspace 保持 0.9.166 的 N1/N2。拖选面积本身不再单独优化。

## 3. 目标（行为契约）

- **G1 判据**：只有「跨行跳变发生的那一刻，**文档行数发生变化**」的动画才启用 N1/N2。这是 Enter/Backspace 的可测事实；**不许用时间阈值、按键间隔、charsMoved 的数值范围去猜**。
  - 说明：按此定义，粘贴多行、自动缩进、补全插入/删除行等「行数变化」也会启用 N1/N2。这是定义的一部分，不是缺陷；如果实现发现某类输入不可接受，写进 REPORT 由用户裁决，不要自行加第二个判据。
- **G2 拖选回退**：其它跨行跳变（鼠标拖选、方向键、点击、滚动等）恢复 **0.9.165 逐位行为**：
  - tick 步长 = 墙钟差（调用方 `providedDt`，已 `min(rawDt, MAX_DT)`）；
  - paint 外推上限 = `MAX_DT`；
  - R1 / R2 / R3 / R4、短跳、recovery、R2 暂停、50 ms 兜底、调度、重绘区**一字不动**。
- **G3 Enter/Backspace 不退化**：启用 N1/N2 的跨行跳变仍满足 0.9.166 的特征（每拍 ≤ 一个标称帧、欠账不补、paint 不缩回；实机 peak/jump ≤ 0.293）。
- **G4 判据来源**：建议用编辑器文档的行数（`Document.getLineCount()` 一类）在跳变那一 tick 与上一 tick 的读数比较；每个 animator/编辑器各自维护，多光标/多编辑器互不污染。**必须在已有的 read action 契约内读取**（参考 `VReadAction` 的 P0-5：慢路径每帧 getOffset 恰好 1 次；不要把新的文档读取放到非法线程/无读锁路径）。
- **G5 兼容**：N1/N2 的 `nominalDt` 仍取 `activeDelayNsForTarget()/1e9`；`alwaysHighFps=false` 的慢放是已知问题（上一轮 H-1，用户裁决不在本轮范围），不要顺手改。

## 4. 允许改的文件

- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java`
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java`（仅 `updateClocked` 的参数与转发）
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java`（仅判据计算与传参）
- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/FirstFrameClockProbe.java`（只读转发）
- `tools/settings-probe/VNominalStep.java` 或新增 `VDragScope.java`；`build-v-probes.ps1`；必要时 `VFirstFrameClock.java`
- `tools/cross-shape-diff/FirstPaintReplay.java`（仅用于离线重放/证明）
- `docs/sessions/2026-11-21-drag-scope/REPORT.md`；三份状态文档的计数/版本（仅当门禁要求）
- **禁区**：`core/NeovideConfig.java`；其它工作树；`.scratch/` 不入库；不加 UI 控件/设置项（要加先问用户）。

## 5. 验收标准（每条都要能复现）

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | 行数变化 → N1/N2；行数不变 → 0.9.165 | 新探针：两种跨行夹具下 `tickDt` / `paintDelta` 的行为与几何逐位比对 |
| AC-2 | 拖选逐位一致 | `FirstPaintReplay` 重放 `rec-R2` 三段拖选（drag-887-901 / drag-1032-1047 / drag-1197-1210）+ `rec-arrow` + `rec-outview`；tick/paint 几何与 0.9.165 的 before runs **逐位一致（0.000 px）**；若有差异，逐条解释并证明是录制保真度而非代码 |
| AC-3 | Enter/Backspace 不退化 | 同一份 0.9.166 录制重放：跨行事件 peak/jump ≤ 0.293；`VNominalStep` 21 条仍绿 |
| AC-4 | 探针与变异 | 至少：gate 恒真（拖选也走 N1）→ 拖选断言红；gate 恒假（Enter 也不走 N1）→ Enter 断言红；行数来源接错/不更新 → 断言红。记录「改坏 → 哪条红 → 还原」 |
| AC-5 | 门禁 + D0 | 全量门禁（带 `-Repo`，不并发）；只允许 `VSleep`/`VSleep2` 环境敏感红；`VRegr2` informational；D0=0 |
| AC-6 | 文档一致 | CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md 的版本与探针计数三处一致（`VDocCheck` 4/4）；REPORT 数字能复现 |

## 6. 必跑命令

```powershell
# 全量门禁（唯一入口，不并发）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 `
     -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479

# D0
git -C D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479 diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 试装预演（先看清单）
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.167 -DryRun

# 真装（先问用户「已保存吗」；本工作树无 dist 底包，必须显式传主仓库底包）
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.167 `
     -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar -NoStart
```

装后必须独立读 jar 内 `META-INF/plugin.xml` 确认 `<version>0.9.167</version>`。

## 7. 审查阶段（强制）

实现 + 门禁全绿后、**安装前**，开 **6 个只读审查代理**（并行），每个代理：

- **只读**：禁止修改任何文件；
- **禁止再派生子代理**（任何深度都不许）；
- **审查范围 = 本工作树的全部改动**，不是只审本轮 diff：
  - `git -C <工作树> diff 4165088 -- src tools/settings-probe CLAUDE.md START-HERE.md docs/NEXT-STEPS.md`
  - 未跟踪文件：新增探针、`docs/sessions/2026-11-21-drag-scope/REPORT.md`
  - 对照 `docs/sessions/2026-11-21-nominal-step/REPORT.md` 的上一轮结论与双审记录；
  - 目标是**万无一失**：任何与本轮判据/逐位一致/探针/门禁/文档不一致的地方都要列出来。

6 个视角（每个代理一个，避免重复）：

1. **判据正确性 / 假阳性**：行数来源、读取时机、read action、多编辑器/多光标、粘贴/自动缩进/补全、拖选改行数的情形；有没有用时间阈值猜。
2. **拖选/方向键逐位一致**：0.9.165 回退的证据是否真的逐位（tick 与 paint 两侧、R1–R4 不变）；重放方法学是否成立。
3. **Enter/Backspace 回归**：N1/N2 是否仍每拍 ≤ 一个标称帧、欠账不补、paint 不缩回；`VNominalStep` 是否仍覆盖。
4. **探针与变异充分性**：新探针是否假通过；变异是否证明「gate 恒真/恒假/行数接错」都能被抓到；有没有漏掉的坏法。
5. **门禁 / 文档 / 证据一致性**：RESULT 原文、失败项、探针计数、版本三处一致、REPORT 数字与命令输出对得上。
6. **全局风险**：既有 N1/N2 的边界（recovery、兜底、短跳、N2 单调性）、多光标、安装/配置、上一轮遗留（H-1、`VSleep` 系、`VRegr2`）是否被本轮改动影响。

汇总要求：

- CRITICAL / HIGH **必须修复并复跑相关探针/门禁**后才允许安装；
- MEDIUM / LOW 逐条写进 REPORT（处置或明确遗留）；
- 在 REPORT 里记录每个代理的结论摘要（不写内部 ID/提示词）。

## 8. 实机试装与用户验收

1. `-DryRun`，把备份/丢弃清单贴给用户。
2. **真装前先问用户「IDEA 里的文件已保存吗」**，得到确认再 `-NoStart` 安装。
3. 装后独立核验 jar 内版本。
4. 请用户做两组，各约 15 秒，**逐字记录原话**：
   - Enter×4 + Backspace×3（应保持 0.9.166 的成功手感）；
   - 鼠标拖选上下来回（应回到 0.9.165 的逐位行为，面积不再增大）。
5. 若拖选恢复且 Enter 仍好 → 写 REPORT 收尾；若 Enter 退化或拖选仍差 → **停**，写 REPORT，不要自行换方案。

## 9. 禁止

- 不改 `core/NeovideConfig.java`（D0）。
- 不用时间阈值/按键计时判断「是不是 Enter/Backspace」。
- 不改 R1 / R2 / R4 / 短跳 / recovery / 调度 / 重绘区。
- 不为门禁变绿改断言而不写理由；改断言方向必须配变异测试。
- 不并发跑门禁；不并发编辑本工作树（上一个会话已交出，不会再写）。
- 不 push、不合并 main、不删分支/工作树、不碰别的工作树、不用 `git add -A`。
- 不加 UI 控件/设置项。

## 10. 交付

`docs/sessions/2026-11-21-drag-scope/REPORT.md`，包含：

- 结论（每条标 `实机直接` / `逐位重放` / `理想化重放` / `推断` / `未验证`）；
- 根因与判据设计（为什么用行数、读取在哪、如何避开误判）；
- 改动清单（文件 / 改了什么 / 为什么）；
- 探针与变异记录（改坏 → 哪条红 → 已还原）；
- 门禁 RESULT 原文、D0、`VDocCheck`；
- 拖选逐位一致的重放证据（改前/改后、0.000 px 的对照）；
- 6 个审查代理的结论摘要与处置；
- 用户原话（逐字）与实机验收；
- 未验证项、遗留、偏离。

**逐文件 `git add` 提交到 `fix/nominal-step`，不 push。**
