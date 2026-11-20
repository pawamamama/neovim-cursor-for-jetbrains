# 最终汇总（审查修正版）· Enter/Backspace 断带与 D′ 方向（2026-11-20）

> 状态：**待用户裁决**；子会话调查**尚未验收**；D′ 是候选方向，不是已批准范围。
> 本版已按三视角审查（数据 / D′ 逻辑 / 交接）修正；上一版 `e76c9b5` 的根因与 D′ 上限有严重错误，以本版为准。
> 来源：
> - 子会话详细证据：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\paint-stall-6c07d1\docs\sessions\2026-11-20-paint-stall-investigation\REPORT.md`（分支 `analysis/paint-stall`，提交见其 `git log`）
> - 时间轴对账：`docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`
> - 原始遥测：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\.scratch\cross-shape-diff\rec-20261120-143517\`（detail-ticks / detail-paints / detail-painted）
> - 用户 2026-11-20 口径：「现在依旧丝滑只是关乎到 enter 创建行 删除行导致的真实编辑器格式变化」；「我的思路是让那四次真的在画」。
> 范围：**只覆盖 Enter 创建行 / Backspace 删除行（4 Enter + 3 Backspace）**；拖选与单行输入现在依旧丝滑，未测、未改，结论不外推。

---

## 0. 审查修正记录（上一版错在哪）

| 上一版的说法 | 本版修正 | 依据 |
|---|---|---|
| 「raw_dt 25.29ms 一步喂给弹簧 → 234px 弹出」 | **错**。25.29ms 是 tick 1251 的墙钟间隔（`raw_dt_ns=25,292,500`），不是实际喂给弹簧的 dt。第一次完整 paint 1255 在 +12.97ms 已结束 R2 暂停并把 `clockNanos` 锚到 `343288776100`；tick 1251 的 `tickDt` 实际只推进约 **12.04ms** | 原始 CSV：tick 1251 `raw_dt=25.2925ms`；paint 1255 `start_ns=343288776100`、`geometry_source=tick`；1256/1257 `extrapolate_dt_ns=1.4267/1.549ms` 与 `paintStart−1255.start` 逐纳秒相等 |
| 「3–4 次 paint 都画同一份 90.3，所以让那四次都画新姿势」 | **错一半**。每个停顿窗口只有 **1 次全视口完整 paint（1255）**；1256/1257 是 `fallback-old`，clip 为 1598×45 的行级条（y=2475/270），不覆盖光标（y≈3728–3796），42×38 小块只部分相交。D′ 只能让 **1255 这一次**画墙钟姿势；1256/1257 会重复这个新姿势（不再是 90.3），但不会各自画不同帧 | `detail-painted` 1255/1256/1257 + `detail-paints` clip 尺寸 |
| 「B 首帧起算是最小改动，7/7 保住完整展开」 | **错**。现码 `tickDt` 在首次完整 paint 后返回的就是 `tickNanos−clockNanos`（墙钟），`paintDelta` 是 `paintStart−clockNanos`（墙钟）；1256/1257 的非零 `extrapolate_dt_ns` 已证明。B 等于现状，0/7 新姿势，不是 7/7 | 代码 + 原始 CSV |
| 「90 帧/秒全部上屏」 | **单位错**。2a 是「1.5s 内 90 次 draw/show」≈ **60 次/秒**；90–91 屏幕状态、0 contentsLost、10/10 通过不变 | 子 REPORT §4.5 的 2a 表与 2a-timeline（1483ms） |
| 「抓屏 227–240Hz」 | 改为可复现口径：10 次 run 实际 **220–241Hz**，各档中位数 **231–240Hz**；BS 240Hz 有 1/10 为 **197 状态/秒**，按 ±2% 容差判通过 | 子 REPORT §4.2 + aggregate |
| 「8.3–25.3ms（raw_dt）」 | 拆三行：① 首帧→弹出 8.3–25.0ms（最坏 enter-1250 墙钟 25.27ms）；② `raw_dt` 10.61–25.29ms；③ `dispatch_edt_wait` 9.0–24.0ms | 0d `jumps.csv` + detail-ticks |
| 「25.29ms = 23.98+1.03+1.45（104.6%）」 | 1.45ms 是 tick 1251 自己的 quad 绘制，发生在 `raw_dt` 窗口之后，不属于这 25.29ms。正确分解：EDT 排队 23.98 + 调度睡眠 1.03 + 上一 tick 约 0.29 = 25.29ms | tick 1250/1251 时间戳 |
| 「A/B/C 起算锚点」 | 与 `REPORT-TIMELINE §9` 的 A/B/C（少钳制/保持现状/物理子步）撞名；本版改叫 **S1/S2/S3**，并注明那组 A/B/C 仍未裁决 | 审查 mustFix |
| 写死子会话 hash | 改为「分支 `analysis/paint-stall`，提交见 `git log`」 | CLAUDE.md 禁止 #9 |

---

## 1. 一句话结论（修正版）

断带不是「25ms 的弹簧步长」，而是 **R2 首帧时钟暂停 + 第一次完整 paint 画的是 R1 首帧 90.3px + 后续 paint 被 R4 挡回**：
Enter/Backspace 后，第一次完整 paint 在 **+12.97ms** 才发生（`实机直接`），它画的是跳变 tick 1250 的首帧 90.3px；同一窗口里另外 2–3 次 paint 是 `fallback-old`（clip 不覆盖光标），也画 90.3；tick 1251 随后只推进约 **12.04ms**（不是 25.29ms），下一次完整 paint（1258，+15.76ms 相对 1255）才画出新姿势。
用户方向 D′（后台/EDT 上用墙钟纯函数算姿势，绘制仍由 IDE paint 触发）**只能让第一次完整 paint 画新姿势**；要让 2–3 次后续 paint 各自画不同姿势，必须强制完整 repaint 或改 R4，代价是局部新旧几何撕裂。**这是 D′ 的硬上限，不是实现细节。**

---

## 2. 修正后的关键数据

### 2.1 tick 1251（enter-1250）

- `raw_dt_ns = 25,292,500`（25.29ms）；`dt_ns = 25,292,500`（这是 CaretAnimator 传给 `tickSpring` 的 providedDt）。
- `dispatch_edt_wait_ns = 23,978,300`（23.98ms，94.8%）；`dispatch_sleep_ns = 1,027,200`（1.03ms）。
- **实际喂给弹簧的 dt 约 12.04ms**：paint 1255 在 `343288776100` 结束 R2 暂停并锚定 `clockNanos`；tick 1251 的 `tickDt` 返回 `tickNanos − clockNanos`；下一 paint 1258 的 `extrapolate_dt_ns=3,700,700` 与 `1258.start−1255.start=15,763,400` 自洽（12.04 + 3.70 ≈ 15.74ms）。
- 所以「25.29ms 一步走完 234px」是**墙钟间隔被误当成物理步长**；实际物理步长约 12.04ms，234px 是 90.3→324.4 的几何差。

### 2.2 三个时间口径（不要混用）

| 口径 | 7 次范围 | 最坏 | 用途 |
|---|---:|---:|---|
| 首帧→弹出（P-real，240Hz 格） | 8.3–25.0ms | enter-1250 25.27ms 墙钟 | 用户可见的停顿感 |
| `raw_dt`（tick 墙钟间隔） | 10.61–25.29ms | 25.29ms | 调度/EDT 预算 |
| `dispatch_edt_wait` | 9.0–24.0ms | 23.98ms | 证明 EDT 排队主导 |

### 2.3 paint 时间线（enter-1250，原始 CSV）

| paint | start_ns | geometry_source | clip | 说明 |
|---:|---:|---|---|---|
| 1255 | 343288776100（+12.97ms） | `tick` | 1598×1066 全视口 | **唯一一次完整 paint**，画首帧 90.3；结束 R2 暂停 |
| 1256 | 343290202800（+1.43ms） | `fallback-old` | 1598×45（y=2475） | 不覆盖光标；R4 画上次完整几何（90.3），`extrapolate_dt=1.4267ms` |
| 1257 | 343290325100（+1.55ms） | `fallback-old` | 1598×45（y=270） | 同上，`extrapolate_dt=1.549ms` |
| 1258 | 343304539500（+15.76ms） | `extrapolated` | 1598×1066 全视口 | tick 1251 之后的新姿势（约 281.5px 宽），`extrapolate_dt=3.7007ms` |

- 每个停顿窗口的结构相同：**1 次全视口完整 paint + 2–3 次 `fallback-old`**（行级/小块 clip）。
- 因此「3–4 次都画 90.3」是真的，但其中只有 1 次是完整 paint；其余是 R4 回退。
- M1 的 P-real「90.3 停到 25.27ms」是 **tick 几何**（detail-trails），不是实际 paint 时间线；屏幕在 1258（+15.76ms 相对 1255）已经有新姿势。两者口径不同，引用时必须分开。

---

## 3. D′ 的准确表述（用户方向）

- **能做的**：把「第一次完整 paint（1255）」从 R1 首帧 90.3 改成「按墙钟算出的当时姿势」（例如 +12.97ms 的姿势）；后续 `fallback-old` 会重复这个新姿势（不再是 90.3）。用户可见的「90.3 停住」会缩短到第一次 paint 之前。
- **不能做的**：让 2–3 次后续 paint **各自画不同姿势**。它们当前是 `fallback-old`，clip 不覆盖光标；要变成不同姿势，必须：
  - 强制完整 repaint（把 clip 扩到覆盖候选，代价是重绘量/EDT），或
  - 改 R4 允许局部画新几何（代价是局部新旧像素撕裂，正是 R4 要防的）。
- **D′ 不解决停顿本身**：第一次 paint 仍在 +12.97ms（最坏 enter-1250），前 12.97ms 屏幕仍是旧帧；D′ 只改变「第一次 paint 画什么」，不改变「什么时候画」。
- **架构建议（审查后）**：优先「paint 时在 EDT 上用墙钟 + 跳变快照做纯函数求值」，不新开后台物理线程；若选后台线程，必须补 `TrailClock`/`SpringTrail`/`DampedSpring` 的 EDT-only 契约冲突与数据竞争清单。
- 证据强度：D′ 未实现、IDEA 实机未验证 → **`推断`**；不得写「已证明可行」。

### 3.1 起算锚点（改名 S1/S2/S3，避免与旧 A/B/C 撞名）

| 策略 | 锚点 | 第一次完整 paint 能否看到中间姿势 | 代价 |
|---|---|---|---|
| **S1 跳变起算** | 跳变 tick 结束时刻 | **6/7**（enter-1250 错过；其余 6 次第一次 paint 显示 1 个中间姿势） | enter-1250 旧帧停 12.97ms → 直接终态；不再有后续二次弹出 |
| **S2 首帧起算（现状）** | 第一次完整 paint | **0/7**（现码 `tickDt`/`paintDelta` 已是墙钟；S2 等于现状，不产生新姿势） | 无改善 |
| **S3 跳变起算 + 上限** | 跳变 + 上限（如 6ms） | 需按每窗口 1 次完整 paint 重算，不能沿用旧 6/7 | 需额外上限参数与调参 |

- **S1/S2/S3 是候选，用户未选**；不要写「推荐 S1」。
- 旧 `REPORT-TIMELINE §9` 的 A/B/C（少钳制 / 保持现状 / 物理子步）是另一组选项，仍未裁决，**不要与本组混用**。
- 6/7、7/7 的旧推算已被 `paints-in-window` 的「每窗口 1 次完整 paint」推翻；S1 的 6/7 只能理解为「第一次完整 paint 显示 1 个中间姿势」，不是「2–3 个中间姿势」。

---

## 4. 调查做了什么（修正版）

| 实验 | 结果 | 证据强度 |
|---|---|---|
| C0 抓屏标定 | 10 次 run 实际 220–241Hz，各档中位数 231–240Hz；240Hz 图案 EDT 240 / BS 235 状态/秒；BS 240 有 1/10 为 197，按 ±2% 容差通过 | `独立环境实测（非 IDEA）` |
| 0a EDT sleep 全冻结 | 仅作基线；11/50 的「状态 2」是任务前帧的合成延迟，不是新帧 | `独立环境实测` |
| 0b EDT busy-paint | 我们的面板 0 次 paint；该模型是兄弟组件，不模拟 IDE 整窗重绘，真实 paint 由 0d 补证 | `独立环境实测` |
| 0c Backspace 三档脏区 | 脏区面积/矩形数/单次 paint 耗时曲线；不复现 8.9fps，只作方向性参照 | `独立环境实测` |
| 0d 既有遥测 | 7/7 窗口：1 次全视口完整 paint + 2–3 次 fallback-old；第一次 paint 偏移 +3.89~+12.97ms | `实机直接` |
| 1a/1c burst vs paced | burst 任务期间 0–2 帧（median 1）；paced 2–3 帧（median 3，K=4 未达）；paced EDT 25.0ms | `独立环境实测` |
| 1b 对照 A（6 次 repaint） | 合并成 1 次 paint，延迟 0.8–3.0ms | `独立环境实测` |
| 2a BufferStrategy 正对照 | 1.5s 内 90 次 draw/show（≈60 次/秒）全部上屏；屏幕状态 90–91；0 contentsLost；10/10 通过 | `独立环境实测` |
| 2b 干扰对照 | 后台仍上屏、无异常；层级/点击穿透/DPI/线程安全未验证 | `独立环境实测` |
| 3 IDEA 实机 | **未做**；IDEA 结论最高 `推断` | `未验证` |

---

## 5. 主要风险（下一轮必须正面处理）

1. **R4 覆盖率**：每窗口只有 1 次完整 paint；要让 2–3 次后续 paint 各画新姿势，必须改 R4 或强制完整 repaint，前者有撕裂风险，后者有 EDT/重绘成本。
2. **跨线程数据一致性**：若后台算物理，需把姿势以快照/不可变对象交给 EDT；`TrailClock` javadoc 明确 EDT-only；`quads`/`quadCount` 无跨线程契约。
3. **TrailClock 语义**：R2 暂停、`onFullPaint` 锚点、`paintDelta` 外推要逐条重写；不是改一行。
4. **起算锚点 S1/S2/S3**：S2 是现状（0/7），S1 只有 6/7 的第一次 paint 有 1 个中间姿势；用户要先选。
5. **D′ 边界**：不解决停顿本身；第一次 paint 仍在 +12.97ms（最坏），前 12.97ms 是旧帧。
6. **范围**：只对 Enter/Backspace；拖选/单行输入现在丝滑，不得改坏；D0 不碰。
7. **paintImmediately 已知坑**：105.6→36.9fps、重绘 1680px 时 8.9fps，已回退；新代码也不得使用/推荐。

---

## 6. 下一轮 PROMPT 大纲（只列，不执行）

- **主题**：D′ 最小原型——paint 时在 EDT 上用墙钟 + 跳变快照做纯函数求值，让第一次完整 paint 画墙钟姿势；R4 保持现状（不改），后续 fallback 重复新姿势。
- **前置决策**：S1 / S2 / S3 选哪个；是否接受「只有第一次完整 paint 变、后续 2–3 次重复同一新姿势」；若要多次不同姿势，另开一轮评估「强制完整 repaint vs R4 改造」的撕裂/成本。
- **允许改的文件（候选）**：`TrailClock` / `SpringTrail` / `CaretTrailPanel` / `CaretAnimator`；D0 不碰；探针只新增，不改旧断言。
- **守门探针**：① 每个停顿窗口第一次完整 paint 的 `geometry_source=extrapolated` 且 `extrapolate_dt≈paintStart−stateTime`；② 不完整 clip 仍 `fallback-old`（R4 未被改坏）；③ 拖选/单行逐位不变；④ D0 零 diff；⑤ 变异测试证明抓得住「第一次 paint 仍画首帧 90.3」。
- **验收**：实机 7 次 Enter/Backspace，逐次看第一次完整 paint 的宽度；单帧 |Δw| ≤120.8px（U-S0 最大步长）作为平滑判据；用户实机观感。
- **不做什么**：不恢复 `paintImmediately`；不做 BufferStrategy 生产集成；不改拖选/单行；不承诺消除停顿本身；不在未选 S1/S2/S3 前写死锚点。

---

## 7. 待用户裁决

1. **D′ 的边界**：接受「只有第一次完整 paint 变、后续 2–3 次重复同一新姿势」，还是要追求「2–3 次各自不同姿势」（需额外机制 + 撕裂评估）？
2. **起算锚点**：S1（跳变起算，6/7 第一次 paint 有 1 个中间姿势）/ S2（现状，0/7）/ S3（跳变+上限，需重算）。
3. **是否按 D′ 开下一轮实现 PROMPT**；开的话按第 6 节大纲整理正式 PROMPT。
4. 旧 A/B/C（少钳制/保持现状/物理子步）仍未裁决，与本轮 S1/S2/S3 是两组问题，不要混。

---

## 8. 证据索引（绝对路径）

- 子会话报告：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\paint-stall-6c07d1\docs\sessions\2026-11-20-paint-stall-investigation\REPORT.md`（分支 `analysis/paint-stall`，提交见 `git log`）
- 子会话实验程序：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\paint-stall-6c07d1\tools\paint-stall\`（需从该 worktree 的 branch 读取）
- 原始遥测：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\.scratch\cross-shape-diff\rec-20261120-143517\`
  - `20261120-143517-FREE-detail-ticks.csv`（tick 1251 的 raw_dt/dt/edt_wait）
  - `20261120-143517-FREE-detail-painted.csv`（paint 1255/1256/1257/1258 的 geometry_source/extrapolate）
  - `20261120-143517-FREE-detail-paints.csv`（clip 尺寸/coalesced/earliest_request）
- 子会话 0d 输出：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\paint-stall-6c07d1\.scratch\paint-stall\0d\`（未跟踪；交接前保留或复制）
- 时间轴对账：`docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`
- 任务书 v3：`docs/sessions/2026-11-20-paint-stall-investigation/PROMPT.md`（只读）
- 平台资料：`docs/IDEA-PLATFORM-OPTIMIZATION.md` §3.1

---

## 9. 审查结论（三视角）

- **数据一致性**：上一版有 6 处必须修——8.3–25.3 混口径、25.29 分解 104.6%、2a 90fps 单位错、C0 227–240 不可复现、自审空检查、写死 hash；本版已逐项修正。
- **D′ 逻辑**：上一版根因「25.29ms 一步喂弹簧」错误；D′「3–4 次都画新姿势」不成立；S2=现状。本版已改为「实际约 12.04ms + 每窗口 1 次完整 paint + R4 fallback」。
- **交接完整性**：上一版把 D′ 写成已定方向、锚点暗选 A；本版改为「候选、待用户拍板」，锚点改 S1/S2/S3，并补绝对路径与状态。
- **最终裁决**：上一版「需修改」；本版按 mustFix 重写后，仍需用户裁决 D′ 边界与 S1/S2/S3，**不是已验收**。
