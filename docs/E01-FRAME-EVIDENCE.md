# E01 逐帧取证（C1.1）使用与字段定义

> 建立：2026-11-15 · 版本：0.9.162 · 状态：活文档
> 守门探针：`VFrameDetailTelemetry`（D-1…D-14）、`VE01Replay`（R-1…R-7）
> 相关：[FRAME-TELEMETRY.md](FRAME-TELEMETRY.md)（C1 的 schema=1）·
> [SCENARIOS.md](SCENARIOS.md) · [ARCHITECTURE.md](ARCHITECTURE.md) §2.10

---

## 1. 它解决什么

C1（0.9.161）证明了「长间隔主要由 `dispatch.edtWait` 主导」，但没有逐帧几何，
无法把用户看到的「Enter/Backspace 断带」落到某一帧。C1.1 在 C1 之上增加
**默认可关闭、只测不改** 的 detail 层：

- 每个 TARGET tick 的 `rawDt`、实际喂给 `tickSpring()` 的 `dt`、recovery 分支；
- 每个 active trail 的目标矩形、四角实际坐标、四角时长、归零/短路位图；
- 面板**真实** `quads` 槽位（不是再读一次 SpringTrail 冒充绘制值）；
- 每次 `panel.repaint(...)` 调用前后的时刻与矩形；
- 每次 `paintComponent` 的裁剪区、被覆盖请求序号、并集面积；
- caret 事件与 `manual-e01` 录屏标记。

**它不是屏幕呈现帧率证据。** 屏幕呈现只能用外部录屏/相机；断带是否可见
只能由用户裁决。C1.1 只负责把「内部哪一层发生了什么」变成可复核的原始数据。

---

## 2. 用户操作卡（录屏 + 单次操作 + 标记）

1. 同一台机器、同一 IDE、同一文件与配置；**关闭旧诊断日志**（设置里的「诊断日志」）。
   辉光保持现状（`multiCursorNoGlow` 不动）。`crossShapeExperiment` 按两轮分别设置。
2. 录屏区域必须完整包含编辑器光标与通知气泡；记录录屏工具、FPS、分辨率与系统墙钟。
   建议 120/240 fps；录屏 FPS 不等于屏幕实际呈现 FPS。
3. `Ctrl+Shift+A` →「Neovide 光标：开始帧测量」→ 选「自由」（E01 标签）。
   开始后**先静置 1 秒**。
4. **一次 Enter**（产生真实新行），观察 1–2 秒 → `Ctrl+Shift+A` →「Neovide 光标：标记 E01 录屏事件」。
   再一次 **Backspace** 合并该行，观察 1–2 秒 → 再打一次标记。
   不要连续按到无法对齐。
5. `crossShapeExperiment=false` / `true` 各重复至少一次；**只改该开关**。
6. 停止测量，保存报告与视频原文件；记录「看到断带的视频时间/帧号 + 对应标记序号」。
7. 把标记序号、视频时间/帧号、两次运行的开始墙钟（summary 抬头）交给下一轮。
   执行会话会把视频时间映射到 `detail-events.csv` 的 `event_ns`，再查
   `detail-ticks/trails/repaints/paints`；**不要求用户读 CSV 或算 nanoTime**。

**若录屏不能可靠映射到 nanoTime**：只能按标记附近的时间窗人工对齐，
不得声称逐屏幕帧精确同步。

---

## 3. 输出文件（全部在 `PathManager.getLogDir()/neovide-cursor-telemetry/`）

```
<yyyyMMdd-HHmmss>-<场景>-summary.md        C1 汇总（含 detail 文件字节/行数）
<yyyyMMdd-HHmmss>-<场景>-frames.csv        C1 schema=1（14 列，原样不变）
<...>-detail-ticks.csv                     schema=2，每 TARGET tick 一行
<...>-detail-trails.csv                    schema=2，每 spring tick × active trail 一行
<...>-detail-quads.csv                     schema=2，每次 addQuad 一行（真实面板槽位）
<...>-detail-repaints.csv                  schema=2，每次真实 repaint 请求一行
<...>-detail-paints.csv                    schema=2，每次 TARGET paint 一行
<...>-detail-events.csv                    schema=2，caret / manual-e01 事件
<...>-detail-painted.csv                   schema=2，每次主体四边形 fill 一行（2026-11-17 新增）
```

行数由定长缓冲封顶（tick/paint/event 32,768；trail/quad/repaint 65,536），
写满即 `buffer-full` 自动停止，不回绕。报告抬头写实际容量、估算内存与
`pendingDropped`；逐帧四角几何是主要项，明显超过 C1 的约 8 MB 目标——
这是「每 trail 每帧一行」的必然代价，已在 REPORT 写实际值，不静默取消上限。

---

## 4. schema=2 字段

### 4.1 `detail-ticks.csv`（23 列）

```
schema,tick_seq,trace_id,start_ns,end_ns,raw_dt_ns,dt_ns,due_ns,posted_ns,
dispatch_sleep_ns,dispatch_edt_wait_ns,recovery,recovery_dt_code,
target_read_ns,target_changed,trail_count,quad_count_before,quad_count_after,
clear_count,clear_mask,spring_tick_count,jump_count,data_flags
```

- `tick_seq` 与 C1 `frames.csv` 的 `tick_seq` **同一序号**（同为 TARGET tick 计数），可逐行对齐。
- `raw_dt_ns` 与生产 `lastNanos` 同源；`dt_ns` 在 recovery 分支之后、`tickSpring()` 调用处取值。
- `recovery_dt_code`：`0=none` / `1=short-8ms` / `2=long-raw-dt`。
- `target_read_ns`：包住 `refreshTarget(now)` 的耗时；空 = 未测（异常/早退）。
- `quad_count_before` / `after`：tickSpring 前后 `panel.quadCount()` 的真实值。
- `clear_count` / `clear_mask`：本 tick 真实 `clearCorners(reason)` 次数与位图
  （bit0 `not-showing`、bit1 `mode-change`、bit2 `clear-trail`、bit3 other）。
- `spring_tick_count`：本 tick 实际调用 `trail.update(dt)` 的次数；
  `jump_count`：其中目标变化（`jumped=true`）的 trail 数。
- 早退/无几何帧的 `data_flags` 会带 `MISSING_NO_TRAIL` / `MISSING_AFTERIMAGE`；
  **不伪造四角**。隐藏编辑器与静态光标不是 TARGET，本来就没有 detail 行，
  不会伪造 `MISSING_NOT_SHOWING` / `MISSING_STATIC`。

### 4.2 `detail-trails.csv`（28 列）

```
schema,tick_seq,trail_ordinal,trail_id,current_line,target_cx,target_cy,target_w,target_h,
target_changed,x0,y0,x1,y1,x2,y2,x3,y3,area_px2,duration_ms0,duration_ms1,
duration_ms2,duration_ms3,length_short_circuit_mask,unresolved_reset_mask,
clamp_mask,jump_mask,data_flags
```

- 角序固定 `0=TL, 1=TR, 2=BR, 3=BL`；x/y 是**本帧生产 `TrailCorner` 实际坐标**。
- `target_*` 是生产 `SpringTrail.centerX/Y/width/height`（update 前的新目标）。
- `target_changed` 是**本 tick 至少一个光标目标变化**（tick 级聚合值）；
  逐 trail 的精确信号看 `jump_mask`（`0xF` = 本帧该 trail 真的 `setTarget()` 变化并 jump）。
  离线重放用 `jump_mask` 判事件，不用 `target_changed`。
- `trail_id` 是 `identityHashCode`，只用于本次窗口内关联，不是永久 ID。
- `area_px2` 用鞋带公式计算实际四边形面积；只辅助识别骤减，不能代替坐标。
- `duration_ms*` 读 `TrailCorner.animationLengthForProbe()` 的真实值（秒 ×1000）。
- `length_short_circuit_mask`：每角 2 bit（bit2i=X、bit2i+1=Y）。
  判定：**更新后该轴相对目标偏移恰为 0、更新前偏移非零、该角时长 ≤ dt**。
  「本帧时长 ≤ dt 但更新前偏移已为 0」记未触发，静止帧不会反复记短路。
- `unresolved_reset_mask`：时长 > dt 却归零（自然 `abs(position)<0.001`、
  非有限值守卫或 clamp 后续结果）。**UI 侧无法精确区分**，本轮不伪造原因。
- `clamp_mask`：恒 0。`TrailCorner.clampSpring` 没有只读访问器，本轮不得改 core；
  该位的含义是「观测能力受限」，不是「未发生 clamp」。每行 `data_flags` 带
  `CLAMP_UNOBSERVABLE`。
- `jump_mask`：`0xF` = 本帧 update 触发 `assignRanks()` → 四角 jump。

### 4.3 `detail-quads.csv`（12 列）

```
schema,tick_seq,quad_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,glow
```

在真实 `panel.addQuad(...)` 拷贝完成后读取 `CaretTrailPanel.quads` 的实际槽位；
`quad_ordinal` 与同一 tick 的 `detail-trails.trail_ordinal` 同序（addQuad 顺序 =
activeTrails 遍历顺序）。两文件同 `(tick_seq, ordinal)` 的坐标应在浮点容差内一致。

**只覆盖弹簧模式的 TARGET 路径**：静态光标（控制台）与残影模式的 quad 不在
detail 范围（前者不是 TARGET，后者没有 `detail-trails` 四角可对照）。

### 4.4 `detail-repaints.csv`（12 列）

```
schema,tick_seq,request_seq,trace_id,request_start_ns,request_end_ns,x,y,w,h,
area_px2,data_flags
```

`request_start_ns` 在 `panel.repaint(...)` 调用**前**取，`request_end_ns` 在调用**后**取；
`request_seq` = 该请求在本流里的稳定序号（0 起）。`repaint()` 调用本身与参数未改。

### 4.5 `detail-paints.csv`（17 列）

```
schema,paint_seq,trace_id,start_ns,end_ns,clip_x,clip_y,clip_w,clip_h,clip_area_px2,
coalesced,earliest_request_seq,earliest_request_ns,union_area_px2,caret_event_seq,
caret_event_ns,data_flags
```

- `coalesced`：本次 paint 的裁剪区覆盖了几个尚未被画的请求（沿用 C1 的配对逻辑）。
- `earliest_request_seq/ns`：被覆盖请求里最早那个的序号与时刻；空 = 无配对。
- `caret_event_seq`：本 paint 之前最近一个未消费 caret 事件的序号；空 = 无。
- **一次 tick 与 paint 不必一一对应**：用时间区间、trace、request 序列关联，
  不强行笛卡尔配对。

### 4.6 `detail-events.csv`（7 列）

```
schema,event_seq,trace_id,event_ns,event_kind,tick_seq,data_flags
```

- `event_kind`：`caret` / `manual-e01`。
- **不记录键内容、文本或 Document 内容**；只记类型与时刻。
- `manual-e01` 关联「最近一个 TARGET」的 trace/tick，不因查找弹窗拿走焦点而丢弃；
  标记时焦点不在编辑器 content 内则 `data_flags` 带 `FOCUS_IN_ACTION`。

### 4.7 `detail-painted.csv`（22 列，2026-11-17 新增，守门 `VPaintedTelemetry`）

```
schema,paint_seq,trail_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,geometry_source,
extrapolate_dt_ns,glow_layers,glow_width_px,painted_min_x,painted_min_y,
painted_max_x,painted_max_y,quad_paint_ns,tick_seq,data_flags
```

- 记录点：`CaretTrailPanel.paintQuad` 主体 `fill` 完成之后（`quad_paint_ns` 含辉光耗时）。
  **它记录的是 paint 实际画出去的四角**（R3 外推 / R4 回退之后），不是 tick 时刻几何。
- `paint_seq` 与 `detail-paints.paint_seq` 同号，可回查裁剪区。一次 `panel.paint(g)`
  在 Swing 双缓冲下可能触发多次 `paintComponent`，两流同步多行，逐行同号。
- `tick_seq` / `trail_ordinal` 经 detail-quads 的槽位映射对齐 `detail-trails`；
  找不到对应 quad 行（测量中途开启等）时 `tick_seq` 为空单元格，不伪造 0。
- `geometry_source`：`tick`（时钟未生效或外推量 0）/ `extrapolated`（R3 外推 > 0）/
  `fallback-old`（R4：裁剪不完整，画上一次完整画出的几何）/ `fixed`
  （旧 `addQuad` 接口写入的固定几何：静态光标 / 预览 / 探针，无 trail 可问）。
- `extrapolate_dt_ns`：本次外推时长（`clock.paintDelta` 同一判据）；tick / fixed 为 0。
- `glow_layers` / `glow_width_px`：本四边形**实际画了**的辉光层数与半径；
  未画辉光（开关关 / 强度 0 / 早退）时为 0。
- `painted_min_x..max_y`：含辉光最外层外扩后的实际涂色包围盒（外扩方向复用生产
  `computeOffsetDirections`）。离线残影检测（`tools/cross-shape-diff/residue-check.mjs`）
  用它与后续 paint 裁剪区求覆盖。
- `data_flags`：bit0 `NON_FINITE`（同 §5）；其余位暂未使用。
- 关闭测量时零分配（`FrameTelemetry.isPaintedTelemetryEnabled()` 首句返回）。

---

## 5. data_flags 位定义

| bit | 名称 | 含义 |
|---:|---|---|
| 0 | `NON_FINITE` | 坐标/时长含 NaN/Inf；值原样写出，不静默归零 |
| 1 | `TARGET_UNKNOWN` | 事件找不到最近 TARGET（测量刚开始/没有编辑器） |
| 2 | `ORDINAL_OVERFLOW` | 单 tick trail 数超过 64，只标位不伪造行 |
| 3 | `CLAMP_UNOBSERVABLE` | clamp 触发无法从 UI 侧读取（该行 `clamp_mask` 恒 0） |
| 4 | `TRAIL_BUFFER_FULL` | trail 流满，本行未写 |
| 5 | `MISSING_NO_TRAIL` | 本 tick `activeTrails` 为空 |
| 6 | （保留，未使用） | 隐藏编辑器不是 TARGET，没有 detail 行 |
| 7 | （保留，未使用） | 静态光标不是 TARGET，没有 detail 行 |
| 8 | `MISSING_AFTERIMAGE` | 残影模式，无弹簧几何 |
| 9 | `DT_UNKNOWN` | 本 tick 没读到实际 dt |
| 10 | `FOCUS_IN_ACTION` | 标记时焦点在查找弹窗上 |
| 11 | `REQUEST_SEQ_UNKNOWN` | paint 没有可配对的请求序号 |
| 12 | `BUFFER_FULL` | 任一 detail 流写满 |
| 13 | `CLIP_UNKNOWN` | `getClipBounds` 返回空 |
| 14 | `UNFINISHED` | tick 行未等到 endTick（测量被收尾/异常） |

---

## 6. 离线重放

```powershell
# 合成 E01（Enter 新行 / Backspace 合并 / 单行输入）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\e01-replay\run-e01-replay.ps1 `
     -Repo <worktree> -InputCsv synthetic `
     -FixedDt 0.008333333333333333 -OutputDir <新目录>

# 实机 detail-trails（同目录自动找 detail-ticks；可用 -InputCsv 指向文件）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\e01-replay\run-e01-replay.ps1 `
     -Repo <worktree> -InputCsv <...\detail-trails.csv> `
     -FixedDt 0.016666666666666666 -OutputDir <另一个新目录>
```

输出：

- `replay.csv`：`run` 列区分 `recorded-dt` / `fixed-dt-1/120` / `fixed-dt-1/60`；
  每行带 `event_index`、`event_time_ns`、`sample_dt_ns`、`state_time_ns`、
  目标矩形、四角、面积、四角时长、`jump_mask`。
- `reference.csv`：实机（或合成）实际四角/时长。
- `summary.md`：输入、参数、行数、`recorded` vs `reference` 的 maxDiff 与超容差行数、
  「部分重放」限制。

**重放规则**：

1. 用反射调用**生产** `SpringTrail.setTarget/applyCharsMoved/update`；不复刻弹簧、rank、jump。
2. `recorded-dt` 用实机 `detail-ticks.dt_ns` 与 `start_ns`；不重算近似值。
3. `fixed-dt` 只在事件之间按固定步长推进，事件时刻保持实机墙钟；不比较不同采样率的行数。
4. 实机输入缺速度历史/隐藏配置/行合并历史时输出标「部分重放」；
   不一致不代表产品 bug，先修重放输入/时钟，不改生产。
5. 输出目录已有同名文件时失败，不覆盖。

**解释边界**（对应任务书 §6.4）：

- 固定 dt 下仍出现与录屏相同模式的几何骤减/四边形消失 → 才支持动画/目标层候选；
  仍需排除时长 0、分支、初始化吸附、重放输入错误。
- 固定 dt 下没有同样模式，而实机在对应时段出现长 EDT 等待、repaint/paint 延迟或面积异常
  → 才支持平台时序/绘制候选。
- 两者都没有 → 继续看四角变化、clear、paint 合并与录屏；不能宣布「无问题」。
- 面积小可以是正常归位；单独「面积骤减」不是断带定义，必须与用户标记的视频现象对齐。

---

## 7. 这份数据不能证明什么

- 屏幕呈现帧率、掉帧、撕裂（需要外部录屏/PresentMon）；
- `RepaintManager` 的双缓冲复制、窗口合成、显示器扫描；
- EDT 被谁占住（C1.1 不抓线程栈）；
- 真实历史速度是否被完整恢复（实机重放只能部分）；
- 手感好坏与「断带」是否可见（用户裁决）。

`System.nanoTime()` 与录屏/QPC 时间戳能否直接对齐**未验证**；CSV 保留原始
`nanoTime` 只是为下一轮留口子，不构成可对齐声明。
