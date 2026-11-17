# PROMPT · 2026-11-17（v3） · 实验开（A-like）跨行：与上游逐帧对照 + 残影/断带取证 + 拉伸上限对齐

> 状态：待执行。**v3 替代 v1/v2**（v1 只测不改；v2 含「实验关锁角」修正；v3 按用户 2026-11-17 决定只做实验开）。
> 角色：**执行会话**（计划由 GPT-6 Luna 执行）。按阶段 A → B → C → D 顺序做，每阶段结束在 REPORT 草稿里记一笔再进下一阶段。
> 工作区：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1`（**所有命令都在这里跑，不要 cd 到主仓库 `D:\deepseekwork\neovim-cursor-pr`**）
> 分支：从 `feat/fps-240-tier`（HEAD = 提交本 PROMPT 的 `docs: 跨行 A-like 对照取证 PROMPT v3`，其父提交 `372bb09` = 0.9.164）新建 `fix/cross-shape-upstream`
> 版本：0.9.164 → **0.9.165**
> 本文件自包含，不需要回翻任何聊天；遇到本文没写到的产品问题，停下问用户，不要猜。

---

## 0. 开工声明与必读

开工第一条消息先输出：

```text
角色：执行
阶段：PROMPT 复述 → 计划 → A 测量层 → B 离线对照 → C 实机录制 → D 修拉伸上限 → 验证 → 审查 → 实测 → REPORT
已读：§三 / §四
```

必读（按顺序）：
1. `D:\claudework\_templates\claude-workspace-workflow.md` 的「三、一个项目从零到交付」「四、双会话循环」
2. 本工作区 `CLAUDE.md`（尤其「执行摘要」「禁止」、§三门禁、§五陷阱 3/4/14）
3. `docs/CHANGE-CONTRACT.md`、`docs/SESSION-PROTOCOL.md`（REPORT 模板）
4. `docs/upstream/BEHAVIOR.md`、`docs/upstream/DEVIATIONS.md`、`docs/upstream/SOURCE.md`（上游哈希）
5. `docs/E01-FRAME-EVIDENCE.md` §4（schema=2 六条流的列）、§6（离线重放规则）
6. `tools/e01-replay/E01Replay.java`（反射驱动生产 `SpringTrail` 的现成写法，照抄它的方式）

读完用自己的话复述 §2 目标、§4 非目标、§5 允许改的文件，再开始。

**本项目的特殊规矩（违反即返工）**：
- 没有 JUnit。`tools/settings-probe/build-v-probes.ps1` 是唯一测试入口，只能全量跑，**不能并发跑两份**（共用 `build\v2-probe\classes`，会假红）。
- `core/NeovideConfig.java` 必须零 diff（D0）。
- 探针必须调用生产代码，不许自己复刻算法（陷阱 3）。新断言要做变异测试证明抓得住：故意改坏生产 → 断言变红 → 还原 → 变绿；变异后要删 `build\v2-probe\classes` 全量重编。
- bash 里给 `-Repo` 传反斜杠路径会被吃掉（worktree 根下那个 `deepseekworkneovim-cursor-pr.claudeworktreesframe-telemetry-c1/` 空目录就是这么来的）。**门禁与安装一律在 PowerShell 7 里跑**；那个误路径目录不删、不 `git add`。
- 全程简体中文；结论先行；数字要能复现、写出来源。

---

## 1. 背景与证据

### 1.1 用户原话（逐字）

2026-11-17 第一段：
> 「前三个 x1 我一直用enter 没有同行再动 一直是单一的 x2 这个是差异化可以随手修复x3 不是09163 的改了 从最早期一直都有这个bug x4结论最有可能 kimi之前我和对齐得出了一个结论是跨行前缘只锁定两个角这轮修正一下，我深度观察了一下就是鼠标拖拽加速的时候idea会很撕裂（就是选区快速跨行，光标拖尾会被拉伸的从短矩形长条变成 宽2倍 或者随机拉伸的样子，不开a-like最明显 开a-like也有）尤其是笔记本离电状态，vscode的就是宽不变，然后跨行没有断在中间的现象如果idea 光标达成了但是没绘制吗？ 这轮继续查然后我觉得必须做一个你说的对比了 还有一个问题不知道影不影响 我们是绘制矩形，idea辉光是真的辉光发散的，和拖尾有配合的过度并有粒子效果的感觉」

2026-11-17 第二段：
> 「然后我主要诉求实验开，因为那个最完整，还有一个点然后跨行没有断在中间的现象 就是vscode 没有随机的残影断在跨行中间 类似我拿吸管吸水那种完整帧没有任何撕裂」

更早：「实验性跨行 A-like 斜度与上游不一致」；0.9.164 的 240 档「丝滑、跨行不卡」。

**提炼成本轮要回答的三个现象（都在「跨行形状实验」开启时）**：
- **P1 斜度**：Enter 跨行时 A-like 的斜度与 VS Code 不一致。
- **P2 拖拽变宽**：鼠标快速拖选跨行时，拖尾从细长条变成「宽 2 倍 / 随机拉伸」；离电更明显；VS Code 宽度不变。
- **P3 断带残影**：IDEA 跨行时会有「随机的残影断在跨行中间」；VS Code 像吸管吸水，每一帧都是完整的一条，没有撕裂。

`docs/sessions/2026-11-16-fps-240-tier/CROSS-SHAPE-UPSTREAM-DIFF.md` 里「左下角一度拉到最斜」是上一执行会话的转述，**不是用户原话**，不得据此写断言。

### 1.2 当前实机配置（决策会话读 XML 实测）

`%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml` 显式写入：`crossShapeExperiment=true`、`targetFps=240`、`shortAnimationLength=0.13`；自定义预设「基础改长淡入淡出」：`slopeTicks=0`、`stretchRatioK=4.5`、`trailSize=1.0`、`animationLength=0.1`、`glowLayers=8`、`glowOpacity=0.55`、`shadowBlurFactor≈0.161`、`useShadow=1`。
未写入 = 默认：`animationLength=0.1`、`leadingSnap=false`、`cursorWidthPx=2`、`cursorHeightRatio=1.0`。
已装 jar 内 `<version>0.9.164`。显示器 240 Hz。

### 1.3 已对齐的部分（决策会话逐行读源码；阶段 B 要用对照重放**证明**）

上游 = `C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js`（只读）。
实验开时以下各项与上游逐行一致：

| 项 | 上游位置 | 本项目位置 |
|---|---|---|
| 四角时长 `0.1 × {1,.72,.42,.22}[rank]` | `jump()` `:225-267` | `TrailCorner.crossShapeExperimentLength` `:676-685` |
| 对齐度 > 0.5 → 20 ms（hardSnap） | 同上；常量 `:54-59` | 同上，`A_LIKE_LEADING_*` 常量 `:128-140` |
| 前缘方向 `jv=(t−pd)/dim` 点积 `normalize(rp)` | 同上 | `crossShapeLeadingAlignment` `:713-730` |
| rank：目标 − 当前位置，升序稳定排序 | `updateLoop` `:401-419` | `SpringTrail.assignRanks` `:517-591` |
| 只复位 `len > 0.075` 的角 | `jump()` 结尾 | `TrailCorner.jump` `:562` |
| 弹簧闭式解 | `:156-168` | `DampedSpring.update` |
| 角点 `(±0.5,±0.5)`，TL/TR/BR/BL | `:131-134` | `SpringTrail.CORNER_RELATIVE` `:33-38` |

**锁几个角**：上游与本项目 A-like 都是「对齐度 > 0.5 的角」，不是「固定两个角」。在按光标宽高归一化后的空间里，方向离横轴或纵轴 ≤ 15° 才锁 2 个角，否则锁 1 个。2 px × 20 px 光标横向被放大 10 倍：跨 1 行时横向位移 > 约 7.5 px 锁 2 角；跨 n 行时横向位移在约 0.54n～7.5n px 之间只锁 1 角（阶段 B 核实这组数字）。
旧文档 `docs/upstream/DEVIATIONS.md:61`、`docs/design/UPSTREAM-TRUTH-VS-1.0.1.md:298` 的「前缘两角成对咬住」只在近轴向移动成立 —— REPORT 里写更正草稿，本轮不改这两个文件。

### 1.4 差异清单（源码事实；与 P1–P3 的因果**都未验证**）

| 编号 | 差异 | 上游 | 本项目（实验开） | 可能对应 |
|---|---|---|---|---|
| X1 | 跨行动画中途被同行短移接管 | 一套公式 | 短跳分支另一套公式、恒复位 | 用户说只按 Enter → **低优先级**，只留 1 个合成场景 |
| X2 | 最大拉伸钳制 | `maxTrailDistanceFactor = 100`（`:58`） | `60`（`core/NeovideConfig.java:238`，D0）；唯一消费点 `TrailCorner.java:765` | 用户：「差异化，可以随手修复」→ **阶段 D 修** |
| X3 | 时间推进 | rAF：读目标、算物理、画，同一时刻 | 调度线程 tick 算几何，EDT 之后再 paint；0.9.163 起 paint 时刻外推（R3） | P1/P2；用户：「从最早期一直都有」，**不要归因到 0.9.163** |
| X4 | 首帧时钟「是否跨行」只看 0 号角 | 无 | `SpringTrail.updateClocked` `:304` | 用户认为最可能。注意它是 0.9.163 才有的代码，不可能是早期老问题的起源；拖拽时每 tick 都在 jump，它每帧都参与，可能**放大** → 用数据回答 |
| X7 | 擦除方式 | 每帧 `clearRect` 整张画布后重画（`:572-659`）→ 结构上不可能留旧像素 | 局部重绘：本帧区域 + 上一 tick 的申请区域（`CaretAnimator.submitRepaint` `:3549-3573`，`lastDirtyRegion`）；真正画的是 paint 时刻外推几何（R3）或回退旧几何（R4，`CaretTrailPanel` `:663-690` 附近） | **P3**（某次 paint 画出去的像素没有被后续任何重绘覆盖 → 留在屏幕上）；P2 |
| X8 | 辉光 | 同一多边形一次 `fill()` + `shadowBlur = 0.16 × max(w,h)`（高斯模糊） | `CaretTrailPanel.drawQuadGlow` `:1077-1147`：8 层外扩多边形逐层 fill，锐角外扩截断到 √2；重绘区外扩 `glowPadding` | P2（看到的宽度、paint 耗时）；P3（辉光外沿是否落在擦除区外） |
| X9 | 垂直同步 | 浏览器合成器按 vsync 出帧 | JBR 没有 vsync API（`docs/IDEA-PLATFORM-OPTIMIZATION.md` §4.4 `JBR-9265`），可能出现屏幕撕裂 | P3 的「撕裂」；遥测测不到，只能靠录像 |

### 1.5 测量缺口（阶段 A 补）

现有遥测：`detail-trails` / `detail-quads` 是 **tick 时刻**的四角；`detail-paints` 只有裁剪区；`detail-repaints` 有每次重绘申请的矩形。**缺「paint 实际画了哪个四边形」**，所以现在既回答不了「算到了但没画」，也找不出「画出去却没被擦掉」的像素。

---

## 2. 目标

1. **A**：遥测加一条「实际绘制几何」流，并给出离线「残影检测」算法，直接回答 P3 和「算到了但没画」。
2. **B**：node 直接执行上游原文当对照器，与生产 `SpringTrail` 同输入逐帧比四角（**实验开**），覆盖 Enter 与拖拽，找出 P1、P2 的第一处分叉。
3. **C**：实机录制（实验开为主），用 A 的新流和 B 的对照器解释用户看到的 P1–P3。
4. **D**：最大拉伸系数对齐上游 100（X2）。
5. 对 X3/X4/X7/X8/X9 只给**数据 + 修法候选**，由用户裁决下一轮怎么改。

---

## 3. 规格

### 3.1 阶段 A：`detail-painted.csv` + 残影检测（measurement）

**新流**（第七条 detail 流，其余六条流的列和语义一字不改）：
- 记录点：`CaretTrailPanel` 真正对主体四边形调用 `fill` 的那一刻（主体与辉光都画完后记耗时）。
- 列：`schema, paint_seq, trail_ordinal, x0,y0,x1,y1,x2,y2,x3,y3（实际画的四角）, geometry_source（tick | extrapolated | fallback-old）, extrapolate_dt_ns, glow_layers, glow_width_px, painted_min_x, painted_min_y, painted_max_x, painted_max_y（含辉光外扩后的实际涂色包围盒）, quad_paint_ns, data_flags`。
- `paint_seq` 与 `detail-paints.paint_seq` 同号，可关联裁剪区。
- 测量关闭时首句返回、零分配（照 C1/C1.1 写法；看 `ui/telemetry/` 里现有流怎么做就怎么做）。
- 在 `docs/E01-FRAME-EVIDENCE.md` 补这条流的字段说明。

**守门**（新探针或扩展现有遥测探针，并注册进门禁）：列名与列数；关闭零开销；用生产入口分别构造出 `tick` / `extrapolated` / `fallback-old` 三种来源各至少一行。变异：删掉记录调用、或把 `geometry_source` 恒写 `tick` → 必红。

**离线残影检测**（`tools/cross-shape-diff/residue-check.*`，语言自选；读 CSV，不进生产）：
对每次 paint `i` 的涂色包围盒 `B_i`（来自 `detail-painted`），在它之后、本 trail 结束前的所有重绘申请矩形（`detail-repaints`）与 paint 裁剪区（`detail-paints`）里，求 `B_i` 被覆盖的部分；**有任何部分一直没被后续 paint 的裁剪区覆盖，就记一次「疑似残留」**，输出残留面积、持续时长（直到被覆盖或测量结束）、位置（在跨行路径的哪一段：起点 / 中段 / 终点）。用合成数据自测：构造一个必然残留的序列，算法必须报出来；构造一个完全覆盖的序列，必须报 0。

### 3.2 阶段 B：上游对照（evidence，`tools/cross-shape-diff/`）

**上游对照器 `upstream-oracle.mjs`**
- 运行时读上游文件，从开头截到注释 `// SECTION 7` 那一行之前（当前 `:1-459`，**按注释标记截，不写死行号**），用 `node:vm` 在沙箱里执行；片段里出现 `document.` 或 `window.` 就停下报告。本机 node v24 可用。
- 沙箱只注入可控的 `performance.now()` 和 `console`。canvas 用桩：`getContext('2d')` 返回的对象记录 `moveTo/lineTo/fill`，每次 `fill` 记下四角（顺序 TL/TR/BR/BL）。
- 只调 `createNeovideCursor({canvas})` 返回的 `updateSize(w,h)` / `move(x,y)` / `updateLoop(false, true)`。注意：`move` 传**左上角**，内部 `+width/2`；`x<=0 && y<=0` 会被忽略（输入整体加偏移避开）；上游每帧最多一次 `move`，对照器按帧对目标序列「采样保持」。
- 每次运行先打印上游文件 SHA256，与 `docs/upstream/SOURCE.md` 不一致就停。**不改上游片段一个字，仓库里不存上游代码副本。**
- 每角时长 / rank 在闭包里拿不到时，由坐标与上游常量反推，并在输出里标「反推」。

**本项目驱动器 `CrossShapeDiff.java`**
- 照 `tools/e01-replay/E01Replay.java`，反射调用生产 `SpringTrail.setTarget / applyCharsMoved / setCrossShapeExperiment(true) / setLeadingSnap(false) / update / updateClocked`，读 `TrailCorner` 坐标、`animationLengthForProbe()`、`lastJumpWasShort()`。**不复刻弹簧、rank、jump。**
- `charsMoved` 用生产 `SpringTrail.semanticCharsMoved(...)`（同视觉行 0、换行 MAX）。
- 配置用 §1.2 实机值；REPORT 列出全部取值。
- 两种时序：
  - **T-A 同时序**：两边都按理想 240 Hz（4.1667 ms）推进，`dt = min(Δ, 1/30)`，本项目走 `update(dt)`（不经首帧时钟）。只检验公式与分支。
  - **T-B 生产时序**：本项目走 `updateClocked(...)`，再用生产的 paint 时刻取几何入口（`CaretTrailPanel` / `SpringTrail.resolvePaintGeometry` 一带，先 grep 找到；找不到可调入口就写「阻塞：原因」）；上游用同一串 paint 时刻当 rAF 时刻。T-B 与 T-A 的差 = X3/X4 的贡献。
- 每帧输出 CSV：`scenario, mode, frame, t_ms, side(upstream|ours), x0..y3, len0..len3, rank0..rank3, branch0..branch3, locked_count, width_x, width_perp`。

**合成场景**（先用 8 px 字宽 / 20 px 行高跑通；拿到 §3.3 实机录制后改用实测字宽行高再跑一遍）

| ID | 操作 | 主要检验 |
|---|---|---|
| C1 | 行尾第 40 列 Enter → 下一行第 4 列 | P1 基准 |
| C2 | 第 10 列 Enter → 下一行第 0 列 | P1 短 Enter |
| C3 | 行首 Backspace 合并到上一行第 40 列 | P1 反向 |
| C4 | Down 同列 | 纯纵向；AC-1 自检 |
| C5 | C1 后 +60 ms 同行右移 1 字 | X1（低优先级） |
| G1 | 鼠标拖选：300 ms 内向下 20 行，每 4.17 ms 一个目标，列在 ±3 字内随机抖动（固定随机种子并写进 REPORT） | P2 |
| G2 | 同 G1，每帧跨 2–3 行（加速） | P2「加速」 |
| G3 | 同 G1，目标间隔 2–12 ms 不均匀（模拟离电） | P2「离电」、X3/X4 |
| L1 | 一次 1600 px 大跳 | X2 |

**度量**（两边同口径，每帧）：四条边倾角（度）；横向宽度 `max(x)−min(x)`；垂直于运动方向的宽度；面积；`locked_count`（时长 ≤ 20 ms 的角数）；两边逐帧 `maxCornerDiff`。第一处 `maxCornerDiff > 0.5 px` 的帧 = 分叉点。

### 3.3 阶段 C：实机录制

必须在**含 `detail-painted` 的包**上录（可以先打一个只含阶段 A 的 0.9.165 预览包装上；REPORT 写明录制时装的是哪个 jar 及其 SHA256）。操作见 §8。

### 3.4 阶段 D：拉伸上限对齐上游（behavior）

- 行为：所有弹簧路径（生产与设置页预览共用 `TrailCorner`）的最大拉伸系数 = **100**。
- 约束：**不改 `core/NeovideConfig.java`**。在 `TrailCorner` 里加具名常量（如 `UPSTREAM_MAX_TRAIL_DISTANCE_FACTOR = 100`，注释写来源 `neovide-cursor.js:58`），`:765` 改读它；`extrapolatedX/Y` 用的 `lastMaxDistance` 随之一致。`NeovideConfig.maxTrailDistanceFactor` 因 D0 不能删，在常量注释里写明「该字段已无消费者，受 D0 约束保留」，REPORT 遗留登记。`tools/TrailParityTest.java:91` 只是打印该字段，不改。
- 守门：新断言证明 L1 场景下钳制上限 = `max(w,h) × 100`；变异改回 60 → 必红。C1–C4 的对照结果修前修后逐位相同（普通 Enter 不触发钳制）。

---

## 4. 非目标

- **不改实验关（普通跨行三档）路径的任何行为**（含「固定锁两角」与「恒复位速度」；用户 2026-11-17：主要诉求实验开）。可以在 REPORT「遗留」里记它们的数据，不做。
- 不改 `assignRanks()` 与平局拆法；不改 A-like 时长公式；不改短跳分支。
- 不改调度器、`awaitUntil`、`TrailClock`/R1–R4、局部重绘逻辑、辉光绘制 —— 本轮只出数据和修法候选。
- 不查 `BUG-REGRESSION-TYPING.md`（半边拖尾连续输入，另一份 PROMPT）。

---

## 5. 变更契约

```yaml
change_id: 2026-11-16-cross-shape-upstream-diff
base:
  commit: feat/fps-240-tier HEAD（git log -2 应为「docs: 跨行 A-like 对照取证 PROMPT v3」→ 372bb09；不符就停）
  jar: 已装 0.9.164（读 jar 内 META-INF/plugin.xml）
type: behavior          # 阶段 A measurement + B/C evidence + D behavior
allowed_paths:
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/**          # 阶段 A 新流
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java   # 阶段 A：只加记录调用与只读取值，不改绘制逻辑
  - src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java     # 阶段 D：拉伸上限常量
  - tools/settings-probe/**                       # 新断言 + 注册；既有断言不改方向
  - tools/cross-shape-diff/**                     # 新建：对照器、驱动器、残影检测、运行脚本、README
  - docs/E01-FRAME-EVIDENCE.md                    # 补 detail-painted 字段
  - CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md   # 只改 VDocCheck 守的版本行（0.9.165）与探针数行
  - docs/INDEX.md                                 # 本轮一行 仅 P → P+R
  - docs/sessions/2026-11-16-cross-shape-upstream-diff/**   # REPORT.md、figures/
  - .scratch/cross-shape-diff/**                  # 中间产物与实机 CSV 副本（不提交）
forbidden_paths:
  - core/NeovideConfig.java（D0）
  - core/DampedSpring.java、ui/SpringTrail.java、ui/TrailClock.java、ui/RenderScheduler.java、ui/CaretAnimator.java
  - 上游扩展目录（只读）；用户配置 XML（切设置由用户在设置页点）；build/install.ps1
behavior_change:
  - 阶段 D：跳转距离超过 max(w,h)×60 时拉伸上限变为 ×100（2×20 光标：1200 px → 2000 px）；普通 Enter 与拖选不受影响
scenario_ids:
  affected: [E01, 鼠标拖选跨行]
  must_be_unchanged: [单行输入/删除, 实验关全部路径, A-like 时长公式]
required_checks: [起点核对, 上游哈希, 基线门禁, 阶段 A 守门 + 变异, 残影检测自测, T-A/T-B 对照, 实机录制, 阶段 D 守门 + 变异, 全量门禁, D0, 打包, DryRun, 安装, 用户验收]
acceptance_owner: user
stop_conditions:
  - 开工时 git log -2 不是「本 PROMPT 提交 → 372bb09」，或有任何已跟踪的未提交改动
  - 上游 SHA256 不符；截取片段含 DOM 访问；或必须修改上游文本才能运行
  - T-A 下 C1–C4 两边不一致（说明 §1.3「已对齐」不成立）：停下报告第一处分叉，不进入阶段 D
  - 需要改 allowed_paths 之外的文件（尤其是想顺手修 X3/X4/X7/X8）
  - 门禁出现基线之外的新红（基线已知：VSleep / VSleep2 时红时绿；VRegr2 informational）
  - DryRun 丢弃清单非空
  - 实机录制时 IDE 明显卡死：立即停止测量，请用户恢复，再报告
```

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | 对照器自检：C4 上游首帧两只下角 20 ms、上两角按 rank 100/72；同输入跑两次逐位相同 | REPORT 贴输出 |
| AC-2 | T-A：C1–C4 两边逐帧 `maxCornerDiff ≤ 1e-6 px`；否则给第一处分叉帧两边的全部内部量并触发 stop | CSV + REPORT 表 |
| AC-3 | T-A：G1–G3、C5 每个场景的分叉帧、`locked_count` 与两种宽度的时间序列对比 | CSV + REPORT 表 |
| AC-4 | T-B − T-A：C1、G1–G3 的逐帧几何差；X4（四角分支不一致时 0 号角决定时钟）在这些场景里是否发生、后果多大 | REPORT |
| AC-5 | 阶段 A 守门绿；两个变异都红；schema=2 既有六条流的探针一字不改且全绿 | 门禁日志 |
| AC-6 | 残影检测自测：必残留序列报出、完全覆盖序列报 0 | REPORT 贴输出 |
| AC-7 | 实机：§8 每组给出 ①「疑似残留」次数、面积、持续时长、位置（起点/中段/终点）②`geometry_source` 三种各占多少 ③ tick 几何 vs 实际绘制几何的逐帧差 ④ 相邻 paint 最大间隔、paint 耗时 p50/p99（含辉光）。**直接回答：P3 的「断在中间」是否就是未擦除残留；「算到了但没画」是否发生、多频繁** | REPORT |
| AC-8 | 实机 Enter 与拖选的目标序列喂给两边重放（T-A、T-B），给出分叉点与宽度差时间序列，回答 P1、P2 落在哪条 X | REPORT |
| AC-9 | 对照图 SVG（本机没有 matplotlib，直接写 SVG 文本）：C1、G2、实机拖选各一张，逐帧一格并标帧号与毫秒：上游蓝实线 / 本项目算出的橙实线 / 本项目实际绘制绿虚线 / 疑似残留红色填充 | `figures/` 文件 + REPORT 引用 |
| AC-10 | 阶段 D：L1 上限 = `max(w,h)×100`；变异回 60 → 新断言红；C1–C4 修前修后逐位相同 | 门禁 + 对照 CSV |
| AC-11 | 全量门禁无基线外新红；D0 零 diff；打包安装 0.9.165，jar 内 `<version>0.9.165` | §7 命令 |
| AC-12 | 用户看图与实机后的指认、观感、裁决逐字记录 | REPORT |

---

## 7. 必跑命令（PowerShell 7，在工作区根目录）

```powershell
# 0) 起点核对
git status --porcelain
git log -2 --oneline                      # 应为「docs: 跨行 A-like 对照取证 PROMPT v3」与 372bb09
git switch -c fix/cross-shape-upstream

# 1) 上游哈希（与 docs/upstream/SOURCE.md 对照）
Get-FileHash -Algorithm SHA256 "C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js"

# 2) 门禁：改动前基线一次、每阶段后一次、收尾一次；看最后一行 RESULT；不许并发
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 3) 对照（参数以实际实现为准，REPORT 贴实际命令与输出路径）
node tools\cross-shape-diff\upstream-oracle.mjs --scenario <ID> --frames <帧时刻文件> --out .scratch\cross-shape-diff\<ID>-upstream.csv
# Java 驱动器用门禁编译出的 build\v2-probe\classes；classpath 照 tools\e01-replay\run-e01-replay.ps1

# 4) 打包安装：先 DryRun；install.ps1 会关闭 IDEA —— 真装前必须先问用户「已保存吗」，得到确认再执行
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.165 -BaseJar <已装 0.9.164 jar 的绝对路径> -DryRun
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.165 -BaseJar <已装 0.9.164 jar 的绝对路径> -NoStart
unzip -p "$env:APPDATA\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | Select-String "<version>"
```

---

## 8. 与用户配合（一次只给一组操作，等用户回「好了」再给下一组）

开停测量：`Ctrl+Shift+A` → 搜「Neovide 光标：开始帧测量」/「停止帧测量」；标记：搜「标记 E01」（动作 `NeovideCursor.FrameTelemetry.MarkE01`）。每组约 10–15 秒；每组结束问一句观感（P1 斜度 / P2 变宽 / P3 断带残影 / 是否撕裂），逐字记录，不替用户归因。

| 组 | 设置 | 电源 | 操作 |
|---|---|---|---|
| R1 | 实验开（现状） | 插电 | 在长行行尾按 Enter ×5，间隔 ≥ 1 秒，每次后按一下标记 |
| R2 | 实验开 | 插电 | 鼠标从文件上部按住向下快速拖选 20+ 行，再拖回；重复 3 次，一次比一次快 |
| R3 | 实验开 | **离电** | 同 R2 |
| R4 | 实验开、**辉光关**（设置里关「辉光」） | 离电 | 同 R2；做完提醒用户把辉光开回来 |
| R5（可选对照） | 实验关 | 离电 | 同 R2；只用于对比，不在本轮修 |

- 切设置由用户在设置页点，执行会话不改 XML。
- 每组前后由执行会话读一次 IDEA 进程 CPU 时间：`(Get-Process idea64 | Measure-Object -Property TotalProcessorTime -Sum).Sum.TotalMilliseconds`。
- 产出的 `*-detail-*.csv` 复制到 `.scratch/cross-shape-diff/rec-R*/`（不提交）。
- **P3 的撕裂（X9）遥测测不到**：问用户一次「能否用手机慢动作（240 fps 以上）拍一段 R3 的屏幕？」愿意就拍，不愿意就在 REPORT 写「未验证」。
- 看图：把 AC-9 的 SVG 发给用户（能用 `SendUserFile` 就用，否则给出文件绝对路径），问「上游（蓝）、我们算的（橙）、我们实际画的（绿虚线）、红色残留，哪几格像你看到的变宽 / 断在中间？」逐字记录。

不许做：不把 T-A 一致说成「没问题」；不替用户改设置；不重复录制凑数；不把转述当原话。

---

## 9. 禁止

- 不改 `core/NeovideConfig.java`；不改既有探针断言方向；不为让门禁变绿改测试。
- 不改上游文件；不把上游代码复制进仓库。
- 不修 X3/X4/X7/X8/X9 和实验关路径，即使已经看出怎么修 —— 写进 REPORT 的修法候选。
- 不 push、不合并、不建 PR、不删分支 / 工作区 / `.scratch/`；不用 `git add -A`（会把误路径目录和 `.scratch/` 加进去），逐个文件 add。
- 不静默吞异常；对照器、驱动器、残影检测任何一步失败都要打印原因并非零退出。
- 每阶段完成后提交一次（`feat:` / `test:` / `docs:` 前缀，正文写改了什么 + 为什么 + 怎么验证）。

---

## 10. REPORT 要求

写到 `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` 模板（结论 / 根因 / 改动清单 / 证据 / 门禁数字 / 未验证项 / 遗留），另加：

1. **三句话结论**：P1、P2、P3 各自落在 X1–X9 的哪几条，证据强度（逐位一致 / 实机复现 / 仅合成 / 未验证）。
2. 「算到了但没画」「断在中间是不是未擦除残留」的直接回答（AC-7 数字）。
3. 辉光的回答：R3 vs R4 的残留次数、paint 耗时、帧间隔差异；辉光是否改变看到的宽度。
4. AC-2/3/4 对照表；实机每组的残留表与几何差表。
5. 阶段 A/D 的改动清单、根因 → 改法 → 证据、门禁 RESULT 行、变异红绿原文。
6. X3/X4/X7/X8/X9 每条的**修法候选（只列不做）**：改哪个文件哪个方法、会不会动单行与实验关、是否碰 D0、需要用户拍板的产品问题。重点写 P3：如果要做到「像吸管吸水、每帧完整」，有哪几种做法（例如擦除区并入上一次**实际涂色**包围盒、每帧整块重绘覆盖层、paint 时刻不外推等），各自代价（EDT 耗时、重绘面积）用本轮数据估。
7. 新偏差的 `DEVIATIONS.md` 条目草稿（D-16 起；含 §1.3 那条「前缘两角成对」更正），写在 REPORT 里，**不改 DEVIATIONS.md**。
8. 用户每组观感与看图指认原话；未验证项；遗留（含 `NeovideConfig.maxTrailDistanceFactor` 已无消费者、实验关路径的数据）。
9. 契约核对表（§5 每个字段：满足 / 偏离）。
