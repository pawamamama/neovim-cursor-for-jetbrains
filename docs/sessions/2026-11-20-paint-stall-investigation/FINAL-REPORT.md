# 最终汇总 · Enter/Backspace 断带调查与 D′ 方向（2026-11-20）

> 状态：待用户裁决；本文件是**汇总**，不替代子会话的详细证据报告。
> 来源：
> - 子会话报告：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\paint-stall-6c07d1\docs\sessions\2026-11-20-paint-stall-investigation\REPORT.md`（分支 `analysis/paint-stall`，提交 `66223b5` / `b1388ee` / `3c5e16d`）
> - 时间轴对账：`docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`（分支 `analysis/timeline-reconcile`）
> - 用户 2026-11-20 口径：「现在依旧丝滑只是关乎到 enter 创建行 删除行导致的真实编辑器格式变化」；「我的思路是让那四次真的在画」。
> 范围：**只覆盖 Enter 创建行 / Backspace 删除行（4 Enter + 3 Backspace）**；拖选与单行输入现在依旧丝滑，未测、未改，结论不外推。

---

## 1. 结论摘要（一句话版）

断带不是弹簧算错，也不是 R4 旧几何/ R2 兜底；是 **Enter/Backspace 让 IDE 占住 EDT 8.3–25.3ms**，期间 IDE 会顺带把我们的面板画 **3–4 次**，但每次都画同一份「首帧 90.3px」；等我们的 tick 终于执行，25.29ms 一步喂给弹簧 → 234px 弹出。
用户的方向「让那四次真的在画」= **D′：后台只算物理（墙钟纯函数），绘制仍由 IDE 的 paint 触发**；每次 IDE 画我们时，按「现在 − 起跳时刻」直接算新姿势，于是那 3–4 次不再是同一张 90.3px。

---

## 2. 调查做了什么（子会话已交付，全部只读/独立实验）

| 实验 | 内容 | 结果 |
|---|---|---|
| C0 | Robot 抓屏标定（已知 60/120/240Hz 图案） | 抓屏 227–240Hz；240Hz 图案 EDT 模式 240、BS 模式 235 状态/秒；标定通过 |
| 0a | EDT `sleep(25ms)` 全冻结模型 | 仅作基线；11/50 轮的「状态 2」是任务前帧的合成延迟，不是新帧 |
| 0b | EDT busy-paint（IDE 在画别的组件） | 能区分「IDE 画了但没画我们」与「全窗冻结」 |
| 0c | Backspace 删除行三档脏区 | 脏区面积/矩形数/单次 paint 耗时曲线；不复现 8.9fps，只作方向性参照 |
| 0d | 只读既有 `rec-20261120-143517` 遥测 | **7/7 次跳转的 EDT 排队窗口内，我们的面板被画 3–4 次**，画的是首帧 90.3px |
| 1a/1c | burst vs paced（同一 EDT 任务 6 次子步 + 6 次 paint） | burst 任务期间 0–2 帧（median 1）；paced 2–3 帧（median 3，K=4 未达）；paced 占满 25.0ms EDT |
| 1b | 对照 A：6 次 repaint | 合并成 1 次 paint，延迟 0.8–3.0ms；说明默认会合并 |
| 2a | BufferStrategy 正对照 | 90 帧/秒全部上屏、0 contentsLost、10/10 通过 |
| 2b | 后台绘制 + 轻量 overlay Timer repaint | 后台仍上屏、无异常；但层级/点击穿透/DPI/线程安全未验证 |
| 3 | IDEA 实机验证 | **未做**（PROMPT 禁止新录制）；IDEA 结论最高只能 `推断` |

关键数字（tick 1251，enter-1250）：
- `raw_dt=25.29ms`，**低于 MAX_DT=33.3ms，不触发钳制**；
- `dispatch_edt_wait=23.98ms`（94.8%）、`dispatch_sleep=1.03ms`（4.1%）、下一 tick quad 绘制 1.45ms（5.7%）；
- 首帧 90.340 停到 25.27ms，第 7 格一步到 324.407（+234px）；
- U-S0 在 12.5ms 内 90.340→211.140→290.217→326.613。

---

## 3. 为什么现在是「3–4 次都画 90.3」

`CaretTrailPanel.paintComponent` 在 IDE 的整窗/行级重绘里被调用 3–4 次，这是 P1 的实机事实（`实机直接`）。
但物理状态在跳变 tick 之后停在「首帧」：R1 把跳变帧钳到 4.17ms，下一次 tick 迟到 25.29ms；中间没有 tick，就没有新的物理状态。于是这 3–4 次 paint 只能反复画同一份 90.3px 的首帧几何。
**缺的不是 paint，是「每次 paint 时姿势是新的」。**

---

## 4. 用户方向：D′（后台只算物理，绘制仍由 IDE paint 触发）

### 4.1 定义

- 不是 D 的 `BufferStrategy` 直接画屏（D 只是呈现路径的正对照，生产集成未验证，也不是下一轮建议）。
- 物理状态在后台按**墙钟**推进；绘制仍发生在 EDT 的 `CaretTrailPanel.paintComponent`（由 IDE 的整窗/行级重绘或我们自己的 repaint 触发）。
- 每次 paint 时，用「现在 − 起跳时刻」直接算姿势；`dt` 只在跳变时做一次性对齐，不再逐帧累加。

### 4.2 dt 语义（关键澄清）

D′ **不是**「后台也吃长 dt」。弹簧状态写成墙钟的纯函数——0.7.3 已证闭式解对时间可加（`update(0.12)` 与 `update(0.008)×15` 差 8.88e-16）。因此「dt 卡我们也卡」在 D′ 下不成立：**墙钟不会因 EDT 忙而停**；EDT 忙只影响「什么时候画」，不影响「这一刻应该是什么姿势」。

### 4.3 起算锚点（产品取舍，需用户拍板）

| 策略 | 锚点 | 窗口内看到 2–3 个中间姿势 | 代价 |
|---|---|---|---|
| **A 跳变起算** | 跳变 tick 结束时刻 | 6/7（enter-1250 整段错过） | enter-1250 旧帧停 13ms → 直接终态；不再有 234px 二次弹出 |
| **B 首帧起算（保留 R2 锚点）** | 第一次完整 paint | 7/7 保住完整 10ms 展开 | 旧帧先停 4–13ms（「顿一下，再平滑动」）；最小改动：R2 锚点不动，只把时钟推进从 tick dt 换成墙钟 |
| **C 跳变起算 + 上限（如 6ms）** | 跳变 + 上限 | 最坏只丢前半段 | 需额外上限参数与调参 |

- 第一次 paint 相对跳变 tick 结束的偏移（0d 实机）：+12.97 / +6.13 / +4.31 / +5.27 / +4.98 / +5.03 / +3.89 ms。
- A 的 6/7、B 的 7/7 是用「第一次 paint 偏移 + 上游 10–12.5ms 展开」推算，**不是实机验证**；10ms 与 12.5ms 口径差 2.5ms。
- **A vs B 是产品取舍**：A 更接近「起跳即动」，但 enter-1250 那一下直接终态；B 保住完整展开，但接受 4–13ms 停顿。用户未选之前，不写「推荐 B」。

### 4.4 为什么 D′ 可能成立（证据与边界）

- 支持：P1 的 7/7「停顿窗口内有我们的 paint」（`实机直接`）；闭式解可加（`逐位重放`）；第一次 paint 偏移 +3.89–+12.97ms（`实机直接`）。
- 未验证：D′ 未实现；IDEA 实机未跑；跨线程数据一致性、`TrailClock` 设计、起算锚点都未验证。
- 结论强度：**`推断`**，不得写成「已证明可行」。

### 4.5 主要风险（下一轮必须正面处理）

1. **跨线程数据一致性**：后台算出的姿势如何交给 EDT 的 `paintComponent`（快照/不可变对象/volatile/双缓冲）；`quads` / `quadCount` / `TrailClock` 目前没有跨线程契约，`TrailClock` javadoc 明确「只在 EDT 上使用」。
2. **`TrailClock` 重设计**：从「逐 tick 累加 dt」改成「跳变时对齐 + paint 时按墙钟算姿势」；R1/R2/R3/R4 的语义要逐条重写，不能只改一行。
3. **起算锚点 A/B/C**：产品取舍；A 的 enter-1250 直接终态、B 的 4–13ms 停顿，用户要先选。
4. **D′ 不解决「停顿本身」**：它只让停顿窗口里的 3–4 次 paint 画新姿势；如果第一次 paint 在 +12.97ms 才发生，前 12.97ms 屏幕仍是旧帧。要缩短这段，只能靠 A 锚点或减少 IDE 占用，不是 D′ 的职责。
5. **范围**：D′ 只对 Enter/Backspace 跨行格式变化；拖选/单行输入现在丝滑，不得改坏。
6. **生产改动面**：`TrailClock` / `SpringTrail` / `CaretTrailPanel` / `CaretAnimator` 都可能动；D0（`NeovideConfig`）不碰；需要新 PROMPT 的 allowed_paths、探针与变异测试，不能沿用本轮「只读」契约。

---

## 5. 下一轮 PROMPT 应该长什么样（大纲，本轮不执行）

> 这份大纲交给 fork 备用会话整理成正式 PROMPT；用户批准后才执行。

- **主题**：D′ 最小实机原型——后台按墙钟算物理，EDT 的 `paintComponent` 每次画当前姿势。
- **前置决策**：用户先选起算锚点 A / B / C（建议给 A/B 的代价对比，不替用户选）。
- **允许改的文件**（候选）：`ui/TrailClock.java`、`ui/SpringTrail.java`、`ui/CaretTrailPanel.java`、`ui/CaretAnimator.java`（具体以正式 PROMPT 的 change contract 为准）；D0 不碰；`tools/settings-probe/**` 只新增守门探针，不改旧断言。
- **守门探针**：① 停顿窗口内 3–4 次 paint 的姿势必须不同（按墙钟差）；② 非停顿路径（拖选/单行）逐位不变；③ D0 零 diff；④ 变异测试证明探针抓得住「后台仍用首帧姿势」。
- **验收**：实机录制 7 次 Enter/Backspace，逐次比较停顿窗口内的屏幕/`detail-painted` 几何；用户实机观感验收。
- **不做什么**：不恢复 `paintImmediately`；不做 BufferStrategy 生产集成；不改拖选/单行；不把 D′ 说成「消除停顿」——它只改善「停顿期间的画面」。

---

## 6. 自审清单（本汇总）

- [x] 数字与子会话 REPORT §0/§4.5/§4.6 一致：P1 7/7、3–4 次；P2 burst 1、paced 2–3（K=4 未达）、EDT 25ms；C0 227–240Hz；第一次 paint 偏移 +3.89–+12.97ms。
- [x] 未把 `独立环境实测（非 IDEA）` 写成 IDEA 实机；D′ 标 `推断`。
- [x] 未把 25.27ms 当成 7 次全体；已写 8.3–25.0ms、最坏 enter-1250。
- [x] 未写「dt 被 MAX_DT 钳到 33.3ms」；已写 25.29ms 低于上限。
- [x] 未把 332px 与 334px 混为同一指标；本汇总只引用 226.6–364.5px 与 90.3→324.4 两个来源明确的数。
- [x] 未写「C 不可行」；只写「独立窗口 burst 1、paced 2–3，IDEA 未验证，最高推断」。
- [x] 范围只写 Enter/Backspace；拖选/单行标未测、未改。
- [x] 未替用户选 A/B；标为产品取舍。
- [ ] 未做：D′ 原型、IDEA 实机、跨线程数据一致性、A/B 实机验证——全部列入「未验证」。

## 7. 待用户裁决

1. **起算锚点**：A（跳变起算，6/7，enter-1250 直接终态）/ B（首帧起算，7/7，4–13ms 停顿）/ C（跳变+上限，需调参）。
2. **是否按 D′ 开下一轮实现 PROMPT**（本轮只给大纲；批准后由 fork 备用会话整理正式 PROMPT，再由执行会话实现）。
3. **是否接受「D′ 不消除停顿本身，只让停顿窗口里的 3–4 次 paint 画新姿势」**——这是 D′ 的边界，先确认再开工。

## 8. 证据索引

- 子会话详细报告：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\paint-stall-6c07d1\docs\sessions\2026-11-20-paint-stall-investigation\REPORT.md`
- 子会话提交：`66223b5`（实验程序）、`b1388ee`（REPORT）、`3c5e16d`（D′ 与起算锚点）
- 时间轴对账：`docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`
- 任务书：`docs/sessions/2026-11-20-paint-stall-investigation/PROMPT.md`（v3，只读）
- 平台资料：`docs/IDEA-PLATFORM-OPTIMIZATION.md` §3.1（paintImmediately 105.6→36.9、1680px 8.9fps、已回退）
