# PROMPT · 2026-11-20 · Enter/Backspace 跨行格式变化时的绘制可行性调查（C/D 前置）· v3

> 状态：待用户批准（批准后由新执行会话开工）
> v3：按三视角审查（逻辑/实验/契约）综合裁决「需修改」重写；19 条 mustFix 全部落入本文。
> 角色：**执行会话**。本文件自包含，不需要回翻任何聊天。
> 工作区：**本会话的 worktree**（由 app 从 `analysis/timeline-reconcile` 切出；所有命令在会话根目录跑，不要 cd 到主仓库）
> 分支：从 `analysis/timeline-reconcile`（HEAD `2217227`，本 PROMPT 提交）新建 `analysis/paint-stall`；**代码 diff 基准仍是 `a3824aa`**（`2217227` 只多本 PROMPT）
> 版本：**不变（0.9.165）。不装包、不 bump、不跑 install.ps1、不新录制用户操作。**
> 范围：**只调查 Enter 创建行 / Backspace 删除行（行合并）时的跨行格式变化**；拖选与单行输入现在依旧丝滑，不在本轮范围，不得改坏。

---

## 0. 开工声明与必读

开工第一条消息先输出：

```text
角色：执行
阶段：PROMPT 复述 → 计划 → C0 标定 → 实验 0/0b → 实验 1 burst/paced → 实验 2/D → 判定 → 审查 → REPORT
已读：§三 / §四
```

必读（按顺序，完整路径）：

1. `D:\claudework\_templates\claude-workspace-workflow.md` 的「三、一个项目从零到交付」「四、双会话循环」
2. `CLAUDE.md`（执行摘要、禁止、§五陷阱 3/4/9）
3. `docs/CHANGE-CONTRACT.md`（任务权限与必跑检查）
4. `docs/SESSION-PROTOCOL.md`（§四 REPORT 模板）
5. `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`（尤其 §1 Q2、§3.2、§3.8、§4 H5、§8、§9）
6. `docs/IDEA-PLATFORM-OPTIMIZATION.md` §3.1（paintImmediately 已知坑）
7. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java`（`loop()` :282、`dispatchDue()` :485-530）
8. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java`（`tick()` :1679、注释 :1711「EDT 忙时 tick() 整段不执行」、0.7.3 分步无效结论 :1723-1729）
9. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java`（`paintComponent()` :991）
10. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java`

### 0.1 证据强度标签（本文件直接定义，不依赖外部）

| 标签 | 含义 |
|---|---|
| `实机直接` | IDEA 实机遥测（detail-*.csv）直接读出 |
| `逐位重放` | 生产代码（旧/现行）或上游原文逐帧重放，输入取自录制 |
| `理想化重放` | 依赖「理想上屏」「等间隔 rAF」等假设的重放 |
| `独立环境实测（非 IDEA）` | 独立 Swing/JVM 实验或 Robot 抓屏；**不是 IDEA 实机** |
| `推断` | 由数据+机制推出，未被直接观测 |
| `未验证` | 没有证据，或仪器不可用 |

独立 Swing 实验只能标 `独立环境实测（非 IDEA）`；不得标 `实机直接`，也不得冒用 `理想化重放`。

---

## 1. 背景与证据（逐条标强度；不是同一强度）

### 1.1 用户口径（2026-11-20 晚，逐字）

- 「现在依旧丝滑只是关乎到enter 创建行 删除行导致的真实编辑器格式变化」
- 含义：**拖选与单行输入现在依旧丝滑，不得改坏**；断带只在 Enter 创建行 / Backspace 删除行（真实文档结构变化）时出现。
- 范围：本轮只回答「Enter/删除行造成的 EDT 长停顿窗口内能否多画几帧」；拖选/单行输入不在本轮。

### 1.2 7 次跨行跳转（4 Enter + 3 Backspace）

数据源：`rec-20261120-143517`（7 个 jump：1250/4370/7379/11277 = Enter；2897/6027/9516 = Backspace）。

- 首帧 w=90.340，与 U-S0/U-S1/P-clk/P-real 逐位相同（`实机直接` + `逐位重放`）。
- 首帧→弹出延迟：**8.3–25.0 ms（240Hz 格口径），最坏 enter-1250 25.27 ms（墙钟）**；不是 7 次都 25.27 ms（`实机直接`）。
- enter-1250 样例：90.340 停到 25.27 ms（6 个 240Hz 格），第 7 格一步到 324.407（+234 px）；U-S0 在 12.5 ms 内 90.340→211.140→290.217→326.613（`逐位重放` + `理想化重放`）。
- 逐帧最大步长（相邻 240Hz 格 |Δw|）：U-S0 120.8 px、P-old 59.7–117.9 px、P-clk 222.2–243.6 px、P-real 170.8–240.3 px（`逐位重放` + `实机直接`）。
- P-old 7 次首帧：226.6–364.5 px（enter-1250 = 334.0）（`逐位重放`）。**不要写「332 px 最大步长」**：332 是 enter-1250 从初始宽 2 px 到首帧 334 px 的一次弹出差（派生值），与「相邻 240Hz 格步长」不是同一指标。
- tick 1251（enter-1250 的下一 tick）实测：`raw_dt = 25.29 ms`，**低于 MAX_DT=33.3 ms，不触发钳制**，25.29 ms 直接喂弹簧 → 234 px 一步（`实机直接`）。33.3 ms 只在「亏空补还」方案里出现，不要混进现状描述。
- 同一 tick 的 `dispatch_edt_wait_ns = 23.98 ms`、`dispatch_sleep_ns = 1.03 ms`（`rec-20261120-143517/20261120-143517-FREE-detail-ticks.csv`）→ 25 ms 迟到由 **EDT 排队主导**，不是调度线程睡过头（`实机直接`）。这是实验 0 的建模依据。
- M5：越界 4 次跳变的 R2 暂停 5.9–6.9 ms，无一次 >50 ms（`实机直接` 近似）→ R2 兜底不是挂断主因。
- H5：短列 7 次跨行跳转前 3 帧无 fallback-old（`实机直接`）→ 不是 R4 旧几何。

### 1.3 结构背景

- `8a8eae2`（2026-10-24）的 `CaretAnimator` 已经是 `RenderScheduler` 后台线程 + `invokeLater`；该提交 `crossShapeExperiment` 零命中；A-like 是后来的 `1733c11`（2026-11-06）。「0.9.27」版本映射**没有直接来源**，不要写；只保留上述可核对事实。
- 0.9.163 才加 R1–R4；0.9.164 才加 240 档；0.9.64 没有 R1–R4，targetFps 只有 125/144。

### 1.4 平台资料（用户提供，必须遵守）

`docs/IDEA-PLATFORM-OPTIMIZATION.md` §3.1 实测：

- `paintImmediately` 峰值 **105.6 → 36.9 fps**；
- **重绘 1680 px 时低至 8.9 fps**；
- 机制：`paintImmediately` 会同步处理 RepaintManager 里所有排队脏区；删除文本产生大量脏区时 EDT 被长时间阻塞；**已回退，不要重试**。
- 每帧 `repaint(rect)` 合规；`setOpaque(false)` 是成本放大器但覆盖层无法避免。

**本调查可以测量「同一 EDT 任务内多次 paint 屏幕呈现几帧」的物理上限，但修法候选不得推荐裸 `paintImmediately`。**

### 1.5 0.7.3 的既有结论（不要重复已废弃方向）

`CaretAnimator.java:1723-1729` 记录：闭式解对时间可加，`update(0.12)` 与 `update(0.008)×15` 差 8.88e-16；中间状态根本不渲染，所以「分步」不产生任何中间帧。**物理子步本身不改变 25.27 ms 后的终点，也不减少可见跨度**；除非子步之间真的有 paint 上屏。

---

## 2. 目标

用独立实验 + 既有遥测回答：

- **P1（停顿构成）**：Enter/Backspace 的 8.3–25.3 ms 迟到里，EDT 排队、调度睡眠、插件自身绘制各占多少？停顿窗口内有没有任何一次包含 `CaretTrailPanel` 的 paint？
  - 必做：先用既有 `detail-ticks` / `detail-paints` / `detail-painted` 拆 tick 1251 的 `dispatch_edt_wait` / `dispatch_sleep` / `quad_paint_ns`，并检查停顿期间是否有我们的面板 paint。没有这条，P1 只是断言。
- **P2（屏幕呈现上限）**：同一 EDT 任务内 6 次物理子步 + 6 次 paint，
  - **burst**（背靠背 `paintImmediately`）屏幕实际出现几个不同画面？
  - **paced**（每次 paint 后等到下一个 ~4.17 ms 边界，总约 25 ms）屏幕实际出现几个不同画面？EDT 额外占用与额外滞后多少？
  - 必须用标定过的屏幕抓取；只数 `paintComponent` 不算。
- **P3（选项 D：绕过 EDT 的替代路径）**：后台线程直接绘制（`BufferStrategy` / `VolatileImage`）能否在 EDT 忙时更新屏幕？线程安全、Swing 层级、窗口合成、DPI 的风险是什么？
  - 同时把 **「off-EDT 物理更新 + 依赖 IDE 自己在停顿期间的 paint」** 列为候选（不绕过 EDT，也不需要 BufferStrategy）；先检查 P1 的「停顿期间是否有我们的 paint」。
  - 后台直接绘制是**独立选项 D**，不是 C；不要写「唯一路径」。

### 2.1 判定阈值（先写死，避免事后挑标准）

- **消除停顿**：25.27 ms 窗口内，抓屏观测到屏幕至少更新 1 次（`抓屏下界`）。
- **平滑弹出**：首帧后最大无更新间隔 ≤ 8.3 ms（两个 240Hz 格），且单帧 |Δw| ≤ 120.8 px（U-S0 最大步长）。
- **paced 有效**：6 次子步中抓屏观测到 ≥4 个不同画面（K=4）。
- **成本可接受**：paced 造成的额外 EDT 占用 ≤ 16.7 ms，且 Enter 后 100 ms 内没有 >33.3 ms 的帧；否则记「能呈现但不可用」。
- 这些是**调查判据**，不是产品裁决；产品选 A/B/C/D 由用户决定。

### 2.2 判定矩阵与证据上限

| P1（停顿里有我们的 paint？） | P2（burst / paced 画面数） | P3/D | 结论 | 证据上限 |
|---|---|---|---|---|
| 有 | burst=1、paced<4 | 不可行/未验证 | 屏幕层不支持多帧；若 P1 有我们的 paint，off-EDT 物理更新可先试 | `独立环境实测` + `推断` |
| 有 | paced≥4，成本超 | 可行/未验证 | 能呈现但不可用；优先 off-EDT 物理更新 | `独立环境实测` + `推断` |
| 有 | paced≥4，成本可接受 | — | 进入下一轮实现原型 | `独立环境实测` |
| 无 | 任意 | 可行 | 停顿期间没有我们的 paint → 只能靠 D 或 A/B | `独立环境实测` + `推断` |
| 未验证 | 任意 | 任意 | 不得写「C 不可行」；只能写「独立窗口未验证」 | `未验证` |

**未做实验 3（IDEA 实机验证）时，关于 IDEA 实机的结论最高只能写 `推断`，不得写「C 不可行」或「C 可行」，只能写「独立窗口不可行/未验证」。**

---

## 3. 调查设计

### 3.1 实验环境与仪器

- 独立 Java 21 Swing 程序，放 `tools/paint-stall/`，只用 JDK；记录 `java -version`、`java.home`、`sun.java2d` 管线。
- Windows 11 本机桌面；**实测刷新率**（已知节拍翻转方块 + 抓屏标定，或系统设置），不是假设 240Hz；若实测不是 240Hz，按实际 vblank 重算预算并记录。
- 窗口置顶、无遮挡、禁止休眠；记录显示器模式、缩放（HiDPI）。
- 每个条件：先 warmup 丢弃（JIT/类加载/首窗），正式 ≥10–20 次；A/B 与 burst/paced **交错运行**抵消漂移；报 median、IQR、min/max，保留每次原始 CSV。
- 分类结论（能/不能）允许 3 次，但只能写「N 次中 0 次观察到」，不能写「不可能」。

### 3.2 实验 C0：抓屏标定（先做，不做完不得进入 P2）

- 用已知 60/120/240 Hz 的 nanoTime 翻转驱动方块（不是 EDT `Thread.sleep`），Robot 以最高频率抓屏。
- 记录：抓屏循环实测 Hz、单次 `createScreenCapture` 耗时分布、可检测上限、漏检率。
- 采样区：覆盖方块整个运动轨迹的条带或整窗，**不要固定 20×20**；每帧记录 `(nanoTime, 像素哈希)`；加遮挡自检（窗口置顶 + 已知角落标记）。
- 若抓屏达不到所需频率：P2 记 `未验证`，不得用「1 帧」下结论；需要合成器级证据时改用 PresentMon/ETW/外部高帧率摄像，并注明工具局限。
- 标定通过标准：已知 240Hz 图案能数到 ≥200 个不同状态/秒（容差写进 REPORT）。

### 3.3 实验 0：停顿模型（sleep vs busy-paint）

- **0a sleep**：EDT 上 `Thread.sleep(25)`，后台每 4.17ms `invokeLater(panel::repaint)`；记录窗口内 `paintComponent` 次数与抓屏不同画面数（预期 0–1）。这只是「全冻结」基线。
- **0b busy-paint**：EDT 上的长任务**反复绘制另一个组件**（模拟 IDE 在排版/画编辑器），我们的面板 repaint 排在它后面；观察「屏幕在更新、我们的面板没有新几何」——这才接近真实 Enter。
- **0c Backspace 删除行变体**：三档脏区（单条全宽大带 ~1680px 宽、视口高；多块不连续矩形；全窗），记录每档脏区总面积、矩形数、单次 `paintImmediately` 耗时、一个 EDT 任务总阻塞；窗口尺寸取实机 overlay 量级，面板 `setOpaque(false)`。**不要声称复现 8.9 fps**，只引用它作方向性已知值。
- **0d 必做（既有遥测）**：分析 `rec-20261120-143517` 的 `detail-paints` / `detail-painted`，回答「停顿窗口内有没有包含 `CaretTrailPanel` 的 paint」。这是 P1 的直接证据，优先于任何独立实验。
- 停止条件（改写）：如果 0a 在 25ms 内屏幕能更新，说明「全冻结」假设不成立——停下来报告并调整模型；0b 若显示 IDE 的 paint 会带出我们的新几何，直接进入 off-EDT 物理更新候选。

### 3.4 实验 1：burst vs paced

- 统一观测窗口：任务开始前 50ms 到任务结束后 50ms；两组都记录任务总时长、EDT 占用、窗口内不同画面数（抓屏下界）、`paintComponent` 总次数。
- **1a burst**：一个 EDT 任务内 6 次物理子步 + 6 次 `paintImmediately` 背靠背。
- **1b 对照 A**：同样的 6 次子步，但用 6 次 `repaint()`；记录 repaint 的延迟与合并成本（不是「屏幕帧数差」）。
- **1c paced**：同一 EDT 任务内 6 次子步，每次 paint 后用 nanoTime 等到下一个 ~4.17ms 边界（总约 25ms）；记录每次实际间隔、整段 EDT 占用、额外滞后、屏幕不同画面数。
- 实验 1 用独立进程停掉后台 4.17ms 调度线程，或单独标注并扣除外部 repaint 引发的 paint。
- **删除**「屏幕只变 1 次 → C 不可能平滑」与「物理子步更细可减少单步跨度」这两个判据；结论按 §2.2 三档写。

### 3.5 实验 2：选项 D（后台直接绘制）

- **2a 正对照**：EDT 空闲时，同一后台绘制路径必须能上屏（证明代码与仪器有效）。
- **2b 干扰对照**：后台绘制 + Swing Timer 周期性 repaint 同一组件，记录覆盖/闪烁/撕裂/ paint 冲突。
- **2c 可见性对照**：整窗抓屏 + 已知角落标记，排除遮挡/最小化。
- **2d 风险清单**：BufferStrategy 只能挂 Canvas/Window，生产 overlay 是轻量 `JPanel`；EDT 的 repaint 会覆盖后台像素，RepaintManager 不感知后台线程；后台读 `quads` / `quadCount` / `TrailClock` 的数据竞争与内存可见性（`TrailClock` javadoc 明确只在 EDT 使用）；`VolatileImage.contentsLost` / `validate`；窗口 resize/minimize 后重建；per-monitor DPI；点击穿透（生产靠 `contains()→false`）；JBR 渲染管线与 IDEA 线程断言。
- 线程安全结论只能标 `推断/未验证`，除非有压力测试；「跑 3 次没抛异常」不算线程安全。

### 3.6 实验 3（可选，只读既有遥测）

- 只允许读 `rec-20261120-143517` / `rec-R1` 已有的 `detail-ticks` / `detail-paints` / `detail-painted`；**不得新开 IDEA 会话、不得新录制用户操作**。
- 目标：用 `detail-paints` 的 `start_ns/end_ns` 与 `detail-painted` 的 `paint_seq` 验证「停顿窗口内 IDEA 是否画了我们的面板」。
- 做不到就写 `未验证`，不要编数据。

---

## 4. 非目标

- **不改 `src/main/java/**`**（零 diff），不改 `tools/settings-probe/**`，不跑全量门禁（本轮无生产代码变更）。
- 不实现 C/D，不替用户裁决 A/B/C/D；只给可行性数据。
- 不新录制用户操作、不改用户配置、不装包、不 bump 版本、不跑 `install.ps1`。
- **不查拖选 / 单行输入**（用户 2026-11-20 确认现在依旧丝滑）；不得把结论外推到这两条路径。
- 不推荐裸 `paintImmediately`（已知坑）；不重复 0.7.3 已废弃的「分步」方向而不加 paint 验证。
- 不把独立 Swing 实验说成 IDEA 实机；不把 Robot 抓屏说成显示器呈现；不把「N 次中 0 次」写成「不可能」。
- 不为了「让 C 看起来可行」而挑实验参数；失败也要写。

---

## 5. 变更契约

```yaml
change_id: 2026-11-20-paint-stall-investigation
base:
  branch: analysis/timeline-reconcile
  commit: 2217227            # 本 PROMPT 提交
  code_base: a3824aa         # 代码 diff 基准（2217227 只多本 PROMPT）
  jar: 无（不涉及安装）
type: tooling                 # 与 docs/CHANGE-CONTRACT.md §2.1 的枚举对齐
scenario_ids:
  affected: []
  evidence_for: [E01, Enter-创建行, Backspace-删除行/行合并]
allowed_paths:
  - tools/paint-stall/**                                  # 独立实验程序/脚本
  - docs/sessions/2026-11-20-paint-stall-investigation/REPORT.md
  - docs/sessions/2026-11-20-paint-stall-investigation/figures/**
  - .scratch/paint-stall/**                               # 中间输出（不提交）
forbidden_paths:
  - docs/sessions/2026-11-20-paint-stall-investigation/PROMPT.md   # 本任务书只读，不得修改
  - src/main/java/**
  - tools/settings-probe/**
  - core/NeovideConfig.java（D0）
  - build/install.ps1、用户配置 XML、上游扩展目录（只读）
  - docs/upstream/**、CLAUDE.md、START-HERE.md、docs/NEXT-STEPS.md
behavior_change: []
required_checks:
  - 起点核对
  - C0 抓屏标定
  - 实验 0（0a/0b/0c/0d）
  - 实验 1（burst/paced/对照 A）
  - 实验 2（正对照/干扰对照/可见性对照）
  - 确定性（见下）
  - src/probes/D0 零 diff（见 AC-6）
acceptance_owner: user
stop_conditions:
  - HEAD 不是 `2217227`（或其后仅 docs 的提交）；代码 diff 基准仍用 `a3824aa`
  - 有已跟踪文件的未提交改动
  - 出现预期之外的未跟踪项（预期清单见 §5.1）
  - 需要改 allowed_paths 之外的文件（尤其想顺手实现 C/D）
  - 产品问题（任何「该不该这样」）：停下问用户，给选项
```

### 5.1 起点预期未跟踪清单（新 worktree 里可能不存在；若存在则属预期，清单外即停）

- `.scratch/`（既有中间产物；新 worktree 通常为空）
- `docs/sessions/2026-11-20-paint-stall-investigation/`（本 PROMPT 目录）
- `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-DRAFT-C.md`
- 工作树里误建的 `deepseekworkneovim-cursor-pr.claudeworktreesframe-telemetry-c1/`（若存在：不删、不 add）

### 5.2 确定性定义

同一输入、同一实验程序连跑 2 次，关键指标（paint 次数、抓屏不同画面数、EDT 占用中位数）在 REPORT 声明的容差内一致（离散量逐位相同；连续量 median 差 ≤5%）。命令写进 §7。

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | C0 标定：抓屏循环实测 Hz、单次 capture 耗时分布、可检测上限、漏检率；已知 240Hz 图案能数到 ≥200 状态/秒 | REPORT 表 + CSV |
| AC-2 | 实验 0：0a sleep 与 0b busy-paint 的 paint 次数/屏幕画面数对照；0c 三档脏区的面积/矩形数/每次 paint 耗时；0d 既有遥测中「停顿窗口内是否有 `CaretTrailPanel` 的 paint」 | REPORT 表 + 原始 CSV |
| AC-3 | 实验 1：burst 与 paced 的 paint 调用时刻、屏幕不同画面数（抓屏下界）、EDT 占用、额外滞后；对照 A 的 repaint 延迟/合并成本 | REPORT 表 + 时间轴 CSV |
| AC-4 | 实验 2：正对照必须通过（EDT 空闲时能上屏）；干扰/可见性对照；2d 风险清单；线程安全只标 `推断/未验证` | REPORT + 日志 |
| AC-5 | 按 §2.1 阈值与 §2.2 矩阵给出结论档位；未做实验 3 时 IDEA 实机结论最高 `推断`，不写「C 不可行/可行」 | REPORT 结论段 |
| AC-6 | `git diff --name-only a3824aa` 排除 `tools/paint-stall/**`、`docs/sessions/2026-11-20-paint-stall-investigation/REPORT.md`、`.../figures/**` 后为空；`git ls-files .scratch` 为空；D0 `git diff --exit-code` 为 0 | 贴命令与输出 |
| AC-7 | 确定性：同一输入连跑 2 次，关键指标在 §5.2 容差内一致 | REPORT 贴两次输出 |
| AC-8 | 范围：REPORT 明确写「结论只覆盖 Enter/Backspace 跨行格式变化；拖选/单行输入未测、未改」；`src` 零 diff 证明不改坏 | REPORT + AC-6 |

---

## 7. 必跑命令（PowerShell 7，工作区根）

```powershell
# 0) 起点
git status --porcelain
git log -1 --oneline
git switch -c analysis/paint-stall

# 1) 编译（先检查有源文件，避免空 argfile）
New-Item -ItemType Directory -Force -Path .scratch\paint-stall\classes | Out-Null
$srcs = Get-ChildItem -Recurse -File -Filter *.java tools\paint-stall
if ($srcs.Count -eq 0) { throw "tools\paint-stall 没有 .java" }
$srcs | ForEach-Object { $_.FullName } | Set-Content .scratch\paint-stall\srcs.txt
javac --release 21 -nowarn -g -encoding UTF-8 -d .scratch\paint-stall\classes "@.scratch\paint-stall\srcs.txt"

# 2) C0 标定（每个条件 ≥10 次；输出目录唯一，已存在即失败）
1..10 | ForEach-Object { java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment c0 --run $_ --out .scratch\paint-stall\c0\run$_ }

# 3) 实验 0（0a/0b/0c/0d；每条件 ≥10 次）
1..10 | ForEach-Object { java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 0a --run $_ --out .scratch\paint-stall\0a\run$_ }
1..10 | ForEach-Object { java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 0b --run $_ --out .scratch\paint-stall\0b\run$_ }
1..10 | ForEach-Object { java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 0c --run $_ --out .scratch\paint-stall\0c\run$_ }
# 0d 只读既有遥测，由脚本输出到 .scratch\paint-stall\0d\

# 4) 实验 1（burst/paced/对照 A，交错运行）
1..10 | ForEach-Object {
  java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 1a --run $_ --out .scratch\paint-stall\1a\run$_
  java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 1c --run $_ --out .scratch\paint-stall\1c\run$_
  java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 1b --run $_ --out .scratch\paint-stall\1b\run$_
}

# 5) 实验 2（正/干扰/可见性）
1..10 | ForEach-Object { java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 2a --run $_ --out .scratch\paint-stall\2a\run$_ }
1..10 | ForEach-Object { java -cp .scratch\paint-stall\classes PaintStallExperiment --experiment 2b --run $_ --out .scratch\paint-stall\2b\run$_ }

# 6) 收尾（AC-6/AC-7）
git diff --name-only a3824aa
git ls-files .scratch
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

> 实验程序需要桌面会话；若 `GraphicsEnvironment.isHeadless()` 或 Robot 抛 `HeadlessException`/`AWTException`：**不要整轮停止**——屏幕相关实验记 `未验证`，P2/P3 结论降级，其余静态/日志证据照常交付（部分交付），并在 REPORT「阻塞与偏离」写清。
> 类别名/参数是硬契约（`PaintStallExperiment`、`--experiment/--run/--out`）；若要改名，先停下问用户，并在 REPORT 贴实际命令。

---

## 8. 禁止

- 不改 `src/main/java/**`、`tools/settings-probe/**`、`core/NeovideConfig.java`；不为让实验好看而改参数。
- 不修改 `PROMPT.md`（只读）；不把任务书当执行产物。
- 不推荐裸 `paintImmediately`；不把「物理子步更细」当成减少单步跨度的手段（0.7.3 已证闭式解可加）。
- 不把 `paintComponent` 调用次数当成屏幕帧数；所有屏幕数字必须带「抓屏下界」限定。
- 不把独立 Swing 实验说成 IDEA 实机结论；不把 Robot 抓屏说成显示器呈现；不把「N 次中 0 次观察到」写成「不可能」。
- **不把结论外推到拖选 / 单行输入**；通用 EDT 停顿实验到 Enter/删除行的迁移必须标 `推断`（除非实验 3 拿到实机数据）。
- 不 push、不合并、不建 PR、不删分支/工作区/`.scratch/`；不用 `git add -A`（逐文件 add）。
- 不 `git worktree add`、不 checkout 其他提交到工作区。
- 不静默吞异常；任何实验失败打印原因并非零退出；输出目录已存在时失败不覆盖。
- 每阶段完成后提交一次（`test:` / `docs:` 前缀，正文写改了什么 + 为什么 + 怎么验证）；提交信息末尾带 `Co-Authored-By` 署名行以会话给出的为准。

---

## 9. REPORT 要求

写到 `docs/sessions/2026-11-20-paint-stall-investigation/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` §四模板（结论 / 根因 / 改动清单 / 证据 / 未验证-未覆盖 / 阻塞与偏离 / 验收记录（用户填）），另加：

1. **三句话结论（P1/P2/P3）**，每句带证据强度与「不得下的结论」。
2. **C0 标定表**：抓屏 Hz、单次耗时、可检测上限、漏检率；标定不通过时 P2 记 `未验证`。
3. **实验 0a/0b/0c/0d 表**：paint 次数、屏幕画面数、脏区面积/矩形数、EDT 占用；0d 的「停顿窗口内是否有我们的 paint」单独一行。
4. **实验 1 burst/paced/对照 A 表**：paint 时刻、屏幕不同画面数（下界）、EDT 占用、额外滞后；按 §2.2 三档给结论。
5. **实验 2/D 表**：正对照是否通过、干扰/可见性结果、风险清单、线程安全 `推断/未验证`。
6. **判定矩阵**：P1×P2×P3 → 结论档位 + 证据上限；明确「未做实验 3 时 IDEA 实机结论最高 `推断`」。
7. **A/B/C/D 的数据代价**（不替用户裁决）：A 首帧宽区间（P-old 7 次 226.6–364.5 px）、B 当前 90.3→324.4 的 8.3–25.3 ms 弹出、C 的 burst/paced 数据、D 的可行性。
8. **契约核对表**（§5 每个字段满足/偏离）+ **本轮不跑全量门禁的理由**。
9. **未验证项**：Robot 抓屏局限、DWM 合成、IDEA 实机、HiDPI/多显示器、其他 IDE、刷新率假设。
10. **一句话给决策会话**：下一份 PROMPT 应该做什么、不应该做什么。

---

## 10. 与用户配合

本轮**不需要用户操作**；实验是独立窗口，不碰用户 IDE。只在以下情况停下问，一次一个问题并给选项：

- 0a 的「全冻结」假设不成立（25ms 内屏幕能更新）——问是否按 0b 模型继续。
- 实验 2 的后台绘制可行但需要改生产代码才能验证——问是否另开一轮实现原型。
- 任何「这个现象算不算问题」的判断。

不许做：不替用户归因；不把 `独立环境实测` 说成 IDEA 实机；不把 C/D 的可行性说成「应该做」；不推荐裸 `paintImmediately`；不把结论外推到拖选/单行输入。
