# PROMPT · 2026-11-15 · C1.1 E01 断带逐帧取证（只测不改）

> 状态：已执行（0.9.162，待用户实机验收；REPORT.md 见同目录）
> 角色：**执行会话**。按本任务书直接实现、验证、安装测量工具，并写 REPORT；不要只给方案。
> 主仓库：`D:\deepseekwork\neovim-cursor-pr`
> 开发起点：`feat/frame-telemetry-c1` 的提交 `a005789bd5c4278ef816c7f312c555b5a5326e52`（C1 / 0.9.161）
> 既有 worktree：`.claude/worktrees/frame-telemetry-c1`
> 新版本号：**0.9.162**
> 类型：`tooling`；`behavior_change: none`（测量关闭 = 与 0.9.161 同行为；开启只增加记录）
> 场景：E01 = Enter 产生真实新行（行数 +1）/ Backspace 合并行（行数 −1）；不是普通 S03 删除
> 最终体验裁决人：用户。探针、离线动画与内部频率都不能代替用户判定“断带”。
>
> 本文件自包含。不要回翻任何聊天，也不要执行旧任务书。用户本轮先审查这份 PROMPT；
> 用户把它交给执行会话后才开工。

---

## 0. 开工声明与必读

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现 → 验证 → 审查 → REPORT
已读：§三 / §四
```

先读：

1. `D:\claudework\_templates\claude-workspace-workflow.md` §三、§四。
2. `CLAUDE.md` 全文，特别是 §二、§四、§五陷阱 2/3/4/5/9、§8。
3. `docs/ARCHITECTURE.md`、`docs/CHANGE-CONTRACT.md`、`docs/WORKFLOW.md`、
   `docs/SESSION-PROTOCOL.md`、`docs/WORK-DISCIPLINE.md`、`docs/SCENARIOS.md`。
4. `docs/design/INTELLIJ-UI-RENDERING-RESEARCH.md` 与
   `docs/sessions/2026-11-14-ui-rendering-research/EVIDENCE.md`。
5. `docs/FRAME-TELEMETRY.md`、`docs/sessions/2026-11-15-frame-telemetry/REPORT.md`。
6. `docs/sessions/2026-11-15-s01-s08-acceptance/REPORT.md`（本任务书会将它纳入开发分支，见 §2）。
7. 真上游身份与行为：`docs/upstream/SOURCE.md`、`BEHAVIOR.md`、`DEVIATIONS.md`。
   真上游是 `C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js`，
   不是 JetBrains fork 上游，也不是 Neovide Rust 本体。本轮不改上游对齐策略。

先复述：本轮是 **E01 取证工具升级**，不是 E01 修复。保留 C1 的默认关闭、查找操作开停、
TARGET 分类、定长缓冲、停止后后台输出。不得改变动画、调度、重绘、清空面板或任何形状决策。

技能与审查：实现前先按 `search-first` 搜索仓库里已有可复用的生产驱动/记录器；
写探针用 `tdd-workflow`；验证用 `verification-loop`；末尾让 `java-reviewer` 或
`code-reviewer` **只读**审查本轮完整 diff。全量门禁只由执行会话串行跑，审查代理不跑门禁。

---

## 1. 用户原话、已确认事实与未证假说

用户压缩时明确保留的指令：

> 「下轮先做 C1.1：写自包含 PROMPT，补逐帧 tick/dt/四角位置/重绘区域/EDT 等待/弹簧短路记录，
> 加固定 dt 离线重放与用户同步录屏；只测不改，数据证实后才决定改绘制、调度或动画。
> 不要新增多光标降级辉光；不把旧 15.6ms 记忆当根因；不改 NeovideConfig、不 push、
> 不合并 main、不删工作区。」

### 1.1 实机报告中的事实（不是根因证明）

S01–S08 实机验收报告（版本 0.9.161）记录：

| 运行 | `crossShapeExperiment`（跨行形状实验） | 用户观察 | tick 间隔 |
|---|---|---|---|
| E01-A | false | 无明显卡顿，但有断带/飘忽 | p50 6.944ms；5 个 >33.3ms；max 101.454ms |
| E01-B | true | 可能较丝滑，但仍有断带 | p50 6.944ms；**0 个 >33.3ms**；max 31.250ms |

A/B 唯一配置差异是该开关；两态都没有消除断带。B 态说明：不能把全部断带归因于
“超过 33.3ms 的长 tick 间隔”。报告里的 repaint 面积双峰与“面积骤减”描述相容，
**但整轮汇总不能证明因果**。报告还明确说：没有单次 Enter 时刻，C1 不导出逐帧
paint/repaint/caret，也没有几何；无法把用户看到的现象落到具体帧。

长间隔主要由 `dispatch.edtWait`（EDT 等待）主导；30–33ms 的 `dispatch.sleep`
是连续投递失败后的指数退避，不应直接说成调度线程晚睡。这些事实不排除目标读取、
动画形状、面板清空、重绘时序或屏幕呈现参与 E01。

### 1.2 决策会话已核对的当前源码事实（0.9.161 刻度，先 grep 复核）

- `CaretAnimator.tick()`（`ui/CaretAnimator.java:1677`）：`:1693-1696` 的
  `rawDt = now - lastNanos`、初始 `dt = physicsStepSeconds(rawDt) = min(rawDt, 1/30)`；
  `rawDt > 0.1s` 才标 recovery。`:1735-1738` 在 `rawDt <= 0.5s` 时把 dt 换成 **8ms**，
  更长时用 rawDt。`:1841` 才真正把 dt 传给 `tickSpring()`。
- `SpringTrail.update(dt)`（`ui/SpringTrail.java:263`）：必要时先 `assignRanks()`，再逐角调用
  `TrailCorner.update(width,height,centerX,centerY,dt,false)`。
- `TrailCorner.update()`（`core/TrailCorner.java:740`）：目标变化时先重设弹簧偏移；
  再更新 X/Y 弹簧、限制最大偏移，最后计算 `currentX/currentY`。
- `DampedSpring.update(dt)`（`core/DampedSpring.java:82`）：`:102` 的
  `animationLength <= dt` 或 `abs(position) < 0.001` 会归零；`:85-99` 的非有限值也归零。
  它另以 `abs(position) >= 0.01` 表示仍在运动。**这些归零不能都叫“动画时长短路”。**
- `CaretTrailPanel` 的生产绘制消费 `quads` 数组；`beginQuads()` 把 `quadCount` 清零，
  `addQuad()`（`ui/CaretTrailPanel.java:602`）从 `TrailCorner.getCurrentX/Y()` 填入；
  `clearCorners()`（`:781`）会让面板变空。不要读只供旧探针使用的影子路径；
  也不要把“面积变小”直接当“面板被清空”。
- `CaretAnimator.submitRepaint()`（`ui/CaretAnimator.java:3497`）可分别提交旧区域和当前区域，
  每帧可能两次；要在真实 `repaintRegion()` 调用点记录，并保留调用前后配对，
  而不是按帧数猜请求数。
- C1 的 `onRepaintRequest` 目前在 `panel.repaint(...)` **之后**取时间。C1.1 应把请求时刻
  在调用前记录，且保留调用完成时刻；不得改变 `repaint()` 调用本身。
- `VShapeGolden` 已展示如何反射构造并驱动生产 `SpringTrail`：首次 `setTarget` 吸附；
  再 `applyCharsMoved`、目标变化 `setTarget`、`update(0.0)` 触发真实 jump。
  可以复用这个模式；**不得复刻弹簧或 rank 算法来充当生产重放**。

### 1.3 尚未确认的假设

- “绘制负载 → EDT 长帧 → 弹簧长 dt 反应放大”仍只是假说。
- “重绘面积骤减导致断带”仍只是假说。
- “固定 dt 能消除断带”不是预定结论。
- 闭式解数学连续，不等于低帧率下每帧视觉连续；也不等于同一目标序列在不同
  jump 时刻、速度复位、clamp 下结果相同。
- 旧 15.6ms 计时器粒度是历史观察，不是本轮根因；不得据此修改调度。

---

## 2. 变更契约、起点与分支

```yaml
change_id: 2026-11-15-e01-frame-evidence
base:
  commit: a005789bd5c4278ef816c7f312c555b5a5326e52
  jar_sha256: 以起点安装 jar 实测并记录；不沿用报告缩写
  xml_sha256: 以安装前 XML 备份实测并记录
type: tooling
behavior_change: none
scenario_ids: [E01]
required_checks: [全量门禁, D0, 禁区零diff, C1.1探针, 生产重放验证, 审查]
acceptance_owner: user
stop_conditions: 见 §12
```

### 2.1 在既有 worktree 工作，不污染 main

先检查：

```bash
git status --short --branch
git log -1 --oneline
git diff --exit-code -- src tools
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

- 若会话在应用新建的 worktree：先 `git merge --ff-only feat/frame-telemetry-c1`，
  确认得到 C1 起点，然后继续应用给的分支。
- 否则使用既有 `.claude/worktrees/frame-telemetry-c1`；先通过
  `mcp__ccd_session_mgmt__list_sessions` 或 `ListAgents` 确认没有别的会话正在修改它/跑门禁。
  它应位于 `feat/frame-telemetry-c1`、HEAD 为上述 C1 提交，且 `src/tools` 无改动。
- 该 worktree 中已有未跟踪 `docs/sessions/2026-11-15-s01-s08-acceptance/REPORT.md`；
  保留、逐路径纳入本轮文档提交，不得覆盖或删除。
- 若起点不符，或需要 reset/rebase/清理/删 worktree，停止并报告，不自行处理。
- 不在 main 上开发，不 checkout 覆盖 main，不改旧 C1 分支历史。所有编译/门禁的
  `-Repo` 都必须是当前 worktree 的**绝对路径**。

### 2.2 文档交接

将主仓库已审查的 C1.1 任务书复制为本目录的 `PROMPT.md`（只读来源，不改主仓库）；
把 C1 验收报告纳入 `docs/sessions/2026-11-15-s01-s08-acceptance/`；新增本目录
`REPORT.md`。这些只属于本轮交接文档，不声称用户已验收 C1.1。

---

## 3. 目标

1. 在 **0.9.162** 交付一个默认可关闭的 E01 逐帧取证层；继续复用 C1 两个查找操作，
   不加设置字段、不加 UI 控件、不保存测量状态。
2. 每个目标编辑器的活动 tick 都关联：真实时间步长、四角目标与实际坐标、绘制数组、
   弹簧归零原因、recovery、repaint 请求、paint 裁剪区与耗时。
3. 停止后导出足够定位一次 Enter/Backspace 的原始 CSV 和小汇总；不把其它编辑器混入。
4. 用生产 `SpringTrail` 做同一输入的**真实 dt 重放**与**固定 dt 重放**，提供可复核的
   离线几何/事件时间线；不得改变生产 jar 的物理步长。
5. 给用户一套“录屏 + 单次操作标记 + 读取帧号”的步骤。只准备分析工具并做离线验证；
   用户实机复现后才可形成 E01 根因判断。

---

## 4. 非目标

- 不修 E01，不改形状/时长/rank、dt 上限、recovery、弹簧短路、速度复位、clamp、调度或绘制。
- 不新增/修改任何设置项；不切 `crossShapeExperiment`（跨行形状实验）、
  `leadingSnap`（前缘贴合）、预设或配置值。
- 不加多光标自动降级辉光机制；已有 `multiCursorNoGlow`（多光标关闭辉光）保持原样。
- 不修 S03 吞字、VSleep/VSleep2、鼠标快速拖动选区或鼠标选区形状。
- 不集成 PresentMon、不声称内部 tick/paint 是屏幕 FPS，不把固定 dt 离线动画当作真机观感。
- 不改旧 `CursorDiag` 的格式/采样/字段，不开旧诊断日志，不往 `idea.log` 写逐帧记录。
- 不自动删除旧报告，不修改用户配置/XML，不替用户关闭 IDE。
- 不 push、不建 PR、不合并 main、不删除/移动文件、分支或 worktree。

---

## 5. C1.1 测量契约

### 5.1 总体结构：保留 C1，新增独立 detail 层

- 继续用 `NeovideCursor.FrameTelemetry.Start/Stop`；选择“自由”即可作为 E01 标签。
  可以显示 `E01` 标签，但不新增按钮或菜单项。不要让用户为“详细模式”额外做配置。
- 原 `frames.csv` 的 **schema=1 及 14 列原样保留**，供旧分析复用。新数据用独立文件，
  表头为 `schema=2`，不要把新列悄悄塞进旧 CSV。
- 所有新热路径记录仍只在用户手动开始后运行；关闭时仅一次 enabled 判断后返回。
  不在关闭时读取几何、焦点、动画时长或 Graphics。
- 沿用 EDT 单写者、预分配基本类型数组、停止时一次性移交后台、无锁、无热路径 I/O、
  无字符串拼接/装箱/lambda/集合/反射。新钩子必须有与 C1 相同的异常保护，
  绝不能影响 `scheduleNextDue()`、repaint 或 paint。
- 每个流有界且满即 `buffer-full` 自动停，不回绕。按 120 秒上限和“一帧可多个光标、
  可两个 repaint”计算容量；报告写实际内存、容量、丢弃数与各文件字节数。
  若扩展后明显超过原约 8MB 目标，先停在计划中说明具体数组与容量，不静默取消上限。
- 继续每 256 次钩子估算自身开销；必须覆盖新增钩子，而非只测旧 C1。报告首行在
  `diagLogging`（旧诊断日志）开启时继续标“受旧诊断日志干扰，不作结论”。

### 5.2 每次活动 tick 的时间与动画记录

新增 `detail-ticks.csv`，**每个 TARGET 且本次有实际 spring 几何产出的 tick 一行**。
活动/空闲/早退定义必须与现有 C1 一致；对于 `activeTrails` 为空、not-showing、static、
afterimage 等没有弹簧几何的帧，可保留旧 tick 流，但在 detail 中明确标缺失原因，
不能用旧四角复制成“本帧正常”。若 detail 只记活动帧，必须在 summary 里定义它与
C1 `tick_seq` 的对应关系，禁止生成一段无法对齐的独立计数。

至少包含：

| 字段 | 含义 |
|---|---|
| `schema`, `tick_seq`, `trace_id` | 与 C1 同一 tick 的稳定标识 |
| `start_ns`, `end_ns`, `raw_dt_ns`, `dt_ns` | tick 起止；真实间隔；实际喂给 `tickSpring()` 的 dt |
| `due_ns`, `posted_ns`, `dispatch_sleep_ns`, `dispatch_edt_wait_ns` | 与 C1 同源，保留符号与缺失语义 |
| `recovery`, `recovery_dt_code` | 是否 recovery；`0=none` / `1=short-8ms` / `2=long-raw-dt` |
| `target_read_ns`, `target_changed` | 实际 `refreshTarget()` 耗时；它返回的目标变化 |
| `trail_count`, `quad_count_before`, `quad_count_after` | 四角对象数与面板实际数量 |
| `clear_count`, `clear_mask` | 本 tick 面板清空次数/原因位图；只能在真实调用处观测 |
| `spring_tick_count`, `jump_count` | 实际推进/重新分配 jump 的次数 |
| `data_flags` | 缺失、非有限、缓冲/配对失败等位图；每位在文档定义 |

`raw_dt_ns` 必须与生产 `lastNanos` 同源，不能用 C1 的 `tickStartNs` 重算一个近似值；
`dt_ns` 要在 recovery 分支之后、`tickSpring()` 调用处读取，不能用 `min(rawDt,1/30)` 重算。
保留原有纳秒缺失哨兵；**不要把未知写成 0、负延迟改成 ?、空单元格当零**。
额外 `nanoTime()` 在热路径要计入开销，不得为了测 `refreshTarget` 加 read action。

### 5.3 每个光标的四角几何、目标与归零原因

新增 `detail-trails.csv`：每次 TARGET spring tick、每个实际 active trail 一行。
多光标不能挤在同一行，也不能只取第一个 trail。字段至少为：

```text
schema=2,tick_seq,trail_ordinal,trail_id,current_line,
target_cx,target_cy,target_w,target_h,target_changed,
x0,y0,x1,y1,x2,y2,x3,y3,area_px2,
duration_ms0,duration_ms1,duration_ms2,duration_ms3,
length_short_circuit_mask,unresolved_reset_mask,clamp_mask,
jump_mask,data_flags
```

- 角序固定 `0=TL, 1=TR, 2=BR, 3=BL`；每个 x/y 是**本帧生产 `TrailCorner` 实际坐标**。
- `target_*` 是生产 `SpringTrail.centerX/Y/width/height`，不是按屏幕截图估计。
- `target_changed` 只在真实 `setTarget()` 返回目标变化时置位；初始化吸附与真正 jump 分开。
- `trail_id` 用现有 trail 的 `identityHashCode`；它只用于本次窗口内关联，不是全局永久 ID。
  同时保留 trail 在当帧的 ordinal 与 current line。
- `area_px2` 使用鞋带公式计算**实际四边形面积**，用于辅助识别骤减；它不能代替四角坐标，
  也不能直接证明视觉断带。必要时可增加四个角相对目标的偏移，优先保留原始坐标。
- `duration_ms*` 读 `TrailCorner.animationLengthForProbe()` 的真实值，不得重算。
- 所有坐标、时长、面积用 `Locale.ROOT`、足够精度的十进制输出；非有限值写 `NaN`/正负无穷，
  并标 data flag，不静默归零。

**归零/短路观测不改 core：**

在 `CaretAnimator` 的 `trail.update(dt)` 调用前后，通过已有公开/包内读取点取每角：
目标、当前坐标、`animationLengthForProbe()`。先在 `SpringTrail` 增加一个**只读、
无分配、无算法**的包内四角访问器，返回实际 `TrailCorner[]` 给同包的观测代码；
不得返回新数组或复制物理状态。不要在热路径反射、调用分配型 `cornersForProbe()`。

如果某轴更新后相对目标偏移恰为 0，且更新前偏移非零、该角时长 `<= dt`，记
`length_short_circuit`。时长是四角共用；X/Y 各占一个 bit，每角 2 bit，共 8 bit。
要把“本帧时长 <= dt 但更新前偏移已经为 0”记为未触发，不能将静止帧反复记为短路。

若时长 > dt 却归零，只标 `unresolved_reset_mask`。本轮不能从 UI 侧可靠地区分
非有限值归零、微小偏移归零与 clamp 后续结果；这些位必须写清“观测能力受限”。
要精确区分需要 core 新观测接口，但本轮 core 禁区不变，不得伪造精确原因或夹带修改。
所有推导都要有合成探针，覆盖“时长短路”“自然小偏移不误报”“无法区分就标 unresolved”。

### 5.4 绘制数组、repaint 与 paint 的逐帧关联

新增 `detail-quads.csv`：每次 TARGET spring tick 的面板绘制数组每个四边形一行：

```text
schema=2,tick_seq,quad_ordinal,x0,y0,x1,y1,x2,y2,x3,y3,glow
```

在真实 `panel.addQuad(...)` 拷贝完成后读取 `CaretTrailPanel` 的 `quads` 实际槽位，
不要仅再读一次 SpringTrail 就宣称它是绘制值。用 `(tick_seq, trail_ordinal)` 对照
`detail-trails.csv`，数值必须一致（规定容差）；不一致表示钩子位置或数据口径错，不是产品 bug 结论。
记录 `quadCount` 为 0 的 tick 事件，以及 `clearCorners()` 的真实原因。

新增 `detail-repaints.csv`：每个真实请求一行：

```text
schema=2,tick_seq,request_seq,trace_id,request_start_ns,request_end_ns,x,y,w,h,area_px2,data_flags
```

记录调用前/后时刻和真实矩形；沿用现有未消费请求配对，不用“帧号相等”代替 repaint→paint。

新增 `detail-paints.csv`：每个 TARGET paint 一行：

```text
schema=2,paint_seq,trace_id,start_ns,end_ns,clip_x,clip_y,clip_w,clip_h,clip_area_px2,
coalesced,earliest_request_seq,earliest_request_ns,union_area_px2,caret_event_seq,caret_event_ns,data_flags
```

C1 现只存面积/时间，C1.1 需补齐原始矩形和稳定 request/paint 序号；repaint 请求配对、
clip、union、coalesced、caret→paint 全部按 C1 已有定义，但每条可回溯。
**一次 tick 与 paint 不必一一对应**；用时间区间、trace、request 序列做关联，不能强行笛卡尔配对。
把从 caret 事件、目标读取、弹簧推进、repaint、paint 到屏幕录制的各层分开。

### 5.5 E01 操作标记与录屏对齐

不采集键内容、文本或 Document 内容。每次 `caretPositionChanged` 记一个递增事件序号、
trace 与 nanoTime；配置只沿用测量开始时的快照，不在事件热路径重读设置。
`detail-events.csv` 至少包含：

```text
schema=2,event_seq,trace_id,event_ns,event_kind,tick_seq,data_flags
```

`event_kind` 先支持 `caret`、`manual-e01`；只记事件类型，不记用户输入内容。

**录屏同步方式**：本任务授权的唯一新入口是 `NeovideCursor.FrameTelemetry.MarkE01`，
文案「Neovide 光标：标记 E01 录屏事件」，仅查找操作、无 `add-to-group`、无设置项。
它只写入 `manual-e01` 事件与通知，不修改编辑器内容。这样用户每次操作后都有可检索标记，
不用事后猜哪次 Enter 是断带。**查找操作弹窗可能暂时拿走编辑器焦点**：标记必须关联本次
测量最近一个 TARGET（保留其 trace id 与最近 tick_seq），不能因当前 `focusOwner` 在弹窗上而丢弃；
标记 data flag 记 `focus-in-action`，下一次回到编辑器时重新建立 TARGET 段。
若它无法实现，退化为在录屏中完整拍到开始通知并明确报告只能做时间窗对齐，
不能静默换成另一种入口。

报告必须告诉用户：

1. 使用同一台机器、同一 IDE、同一文件与配置；关闭旧诊断日志；辉光保持现状。
2. 固定录屏区域包含编辑器光标和开始/标记通知；记录录屏工具、FPS、分辨率与系统墙钟。
3. 开始测量后先静置 1 秒；**一次 Enter**，观察 1–2 秒，打一次标记；再一次 Backspace
   合并该行，观察 1–2 秒，打一次标记。不要连续按到无法对齐。
4. `crossShapeExperiment=false/true` 各重复至少一次；只有该开关变化，其余配置不变。
5. 停止测量，保存报告与视频原文件；记录“看到断带的视频时间/帧号 + 对应标记事件”。
6. 由执行会话把视频时间映射到标记事件，再查相应 tick、四角、repaint、paint；
   不要求用户读 CSV 或计算 nanoTime。

**如果录屏不能可靠映射到 nanoTime**：报告必须写“只能按标记附近时间窗人工对齐”，
不得声称逐屏幕帧精确同步。录屏 FPS 也不等于屏幕实际呈现 FPS。

---

## 6. 固定 dt 离线重放

### 6.1 工具形态

新增 `tools/e01-replay/E01Replay.java`（必要时同目录再拆少量辅助类），不依赖 IDE 启动、
不联网、不读用户文本。用仓库现有生产类和探针 classpath 编译；提供可直接运行的
PowerShell 命令，接收输入 CSV、固定 dt、输出目录参数，不把路径写死。

它至少支持两种输入：

1. **合成 E01 输入**：给定初始/目标矩形、行长/位移、时长、四角分支与配置，
   驱动生产 `SpringTrail`。首次吸附与真实 jump 分开。测试用位移必须明显到可观察，
   不重复 2026-11-09 “两字符 Enter 位移太小”的无效设计。
2. **实机 detail 输入**：读取 `detail-trails.csv` 的目标序列，并关联 `detail-ticks.csv`
   取得同一 tick 的实际 dt。对同一 trail 取目标变化事件，构造相同初始/目标、
   相同分支开关、相同配置。不得读取文本、键名或文档内容。若缺速度/隐藏配置/行合并历史，
   标为“部分重放”，不得声称完全重现真机。

### 6.2 三组输出

| 名称 | 做法 | 回答什么 |
|---|---|---|
| `recorded-dt` | 按实机每个 dt 驱动生产 `SpringTrail` | 生产类在实机时间输入下的几何序列 |
| `fixed-dt` | **同一目标/jump 事件仍落在相同墙钟位置**，在事件之间以固定 dt 采样推进；默认 `1/120s`，另跑 `1/60s` | 去掉帧间隔波动后的形状对照 |
| `recorded-reference` | 实机实际四角/时长/事件 | 重放是否确实对应生产输入 |

固定 dt 是**离线对照**，不得回写生产、不得把它当作修复。它不是把“一列实际 dt”
逐项替换成固定值后从头播放——那会移动后续 Enter 的发生时刻。应从所选目标事件的已知初始态起，
以固定 dt 重采样该事件的弹簧过程，再切到下一个真实目标事件；相同输入序列在两个重放中保持
相同事件墙钟。输出 `replay.csv` 必须带 `event_index`、`event_time_ns`、`sample_dt_ns`，
使 recorded/fixed 能按事件与墙钟对齐；另写一份说明输入、参数、限制的小 summary。

### 6.3 重放有效性门槛

- 调用生产 `SpringTrail.setTarget/applyCharsMoved/update`，不得复制弹簧公式、排序或
  `TrailCorner.jump`；可用 `VShapeGolden` 的反射模式。
- 对照 recorded-dt 与 recorded-reference：至少首帧、目标变化帧、归零帧的角坐标与面积
  在明确浮点容差内一致；不一致先修重放输入/时钟，**不修改生产**。
- 若真实初始速度/历史不可恢复，不得要求逐位一致；应改为只比较从已知初始化开始的
  单次 E01，且明确标“不是完整真机重放”。
- 重放代码/探针必须证明它用了生产类（例如变异生产 `SpringTrail.update` 或
  `DampedSpring` 在临时隔离副本中导致重放结果变化）；变异后恢复源码并删 classes 全量编译。
- `TrailCorner` 当前 import `ui.CursorDiag`。离线工具可在 headless 下运行它，但不得打开旧日志、
  不得依赖 UI 框架。若做不到，报告阻塞，不复制 core 算法代替。

### 6.4 结果解释边界

- 固定 dt 下仍出现**与用户录屏相同模式**的几何骤减/四边形消失 → 才支持动画/目标层候选；
  仍需排除时长 0、分支、初始化吸附、重放输入错误。
- 固定 dt 下没有同样模式，而实机在对应时段出现长 EDT 等待、repaint/paint 延迟或面积异常 →
  才支持平台时序/绘制候选。
- 固定 dt 下也没有同样模式、实机也没有长帧 → 继续看四角变化、clear、paint 合并与录屏；
  不能宣布“无问题”，也不能怪用户没测到。
- 面积小可以是正常归位，单独“面积骤减”不是断带定义；必须与用户标记的视频现象对齐。

---

## 7. 实施顺序

1. **复述契约与读源码**：画出 tick→target→spring→addQuad→repaint→paint 的实际调用顺序，
   记录各钩子在 EDT 的源码依据；发现任一写钩子可能非 EDT，停止，不加锁绕过。
2. **写失败探针**：先覆盖 §9 的新探针，确认旧 0.9.161 无法满足；不得先改生产再补假断言。
3. **实现 detail 缓冲与原始导出**：复用 C1 生命周期和 TARGET 分类；先保证零分配、容量与配对。
4. **接几何/时间/重绘/清空钩子**：只读实际生产数据，不改任何既有判断或调用顺序。
   repaint 计时放调用前/后，但 `panel.repaint(...)` 保持原样。
5. **离线重放**：优先复用生产 `SpringTrail`；先合成 E01，再支持实机 detail 输入。
6. **验证与审查**：跑 §10，做变异测试，使用 verification-loop；java-reviewer 只读审查，
   修复所有 CRITICAL/HIGH 后再复跑。不要以“只是日志”豁免。
7. **构建安装与报告**：0.9.162；写用户录屏步骤；本轮不假装已找到根因。

---

## 8. 允许改的文件

### 新建

- `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/telemetry/` 下新的 C1.1 专用类；
  推荐 `FrameDetailTelemetry`、`TelemetryDetailBuffers`、`TelemetryDetailWriter` 等，
  按职责拆分；单文件 <800 行、函数 <50 行。
- `tools/settings-probe/VFrameDetailTelemetry.java`、`VE01Replay.java`。
- `tools/e01-replay/E01Replay.java` 及确有必要的同目录辅助源码。
- `tools/e01-replay/run-e01-replay.ps1`（只编译/运行离线工具，不安装、不启动 IDE）。
- `docs/E01-FRAME-EVIDENCE.md`（字段定义、采样语义、重放/录屏步骤）。
- `docs/sessions/2026-11-15-e01-frame-evidence/REPORT.md`。
- `docs/sessions/2026-11-15-e01-frame-evidence/evidence/` 下本轮合成输入/小型离线输出。
  需要在新位置保留示例时新建文件，不覆盖、移动或删除既有文件。
  **大型实机 CSV/视频仍放 IDE 日志目录或用户选定目录，不提交仓库。**

### 修改

| 文件 | 允许的改动 |
|---|---|
| `ui/CaretAnimator.java` | 读取实际 rawDt/dt/recovery/target/四角/事件/清空/repaint 的钩子与必要零分配暂存；不改逻辑 |
| `ui/CaretTrailPanel.java` | 实际 `quads` 的只读快照钩子、paint 原始数据钩子；不改绘制、quad 内容或计数逻辑 |
| `ui/SpringTrail.java` | **仅限**为遥测提供已存在目标/四角/initialized/jump 状态的只读访问器；包括无分配、包内四角访问器；不得改 assignRanks、update、setTarget 或任何分支。若需要暂存状态，优先放 `CaretAnimator`/telemetry |
| `ui/telemetry/FrameTelemetry.java` | C1.1 detail 开关、生命周期、TARGET 关联、旧流与新流关联 |
| `ui/telemetry/TelemetryBuffers.java` | C1 已有原始流为配对/导出所需的扩展；不改统计口径 |
| `ui/telemetry/TelemetrySnapshot.java` | detail 缓冲的不可变移交 |
| `ui/telemetry/TelemetryReportWriter.java` | 保持 schema=1 输出不变；接入新文件、大小/错误/路径汇总 |
| `ui/telemetry/StartFrameTelemetryAction.java`、`StopFrameTelemetryAction.java` | 仅 E01 标签/说明/标记通知需要时 |
| `ui/telemetry/PlatformTelemetryNotifier.java`、`TelemetryNotifier.java` | 仅标记/输出路径通知确有需要时 |
| `src/main/resources/META-INF/plugin.xml` | 版本 0.9.162；一个无 `add-to-group` 的标记 action |
| `tools/settings-probe/build-v-probes.ps1` | 只注册上述两个新探针 |
| `tools/settings-probe/VFrameTelemetry.java` | 只追加“schema=1 不变、detail 关闭无开销”等守门断言；不改旧断言语义 |
| `CLAUDE.md`、`START-HERE.md`、`docs/NEXT-STEPS.md` | 实测版本/探针数/状态，保持 VDocCheck 格式 |
| `docs/ARCHITECTURE.md` | 新 detail 层与离线工具的真实边界；不写未验证因果 |
| `docs/SCENARIOS.md` | 补 E01 临时场景定义与“尚未自动化/待实机”的状态 |
| `docs/INDEX.md` | 本轮 P+R 与文档链接；实测元数据 |
| `docs/FRAME-TELEMETRY.md` | 指向 C1.1，不改 C1 schema=1 的旧定义 |
| `docs/sessions/2026-11-15-frame-telemetry/PROMPT.md` | 仅状态/指向后续实测 |
| `docs/sessions/2026-11-15-e01-frame-evidence/PROMPT.md` | 从主仓库复制、状态更新 |

### 禁区（改了即停）

- `core/**`，特别是 `NeovideConfig.java`（D0）、`DampedSpring.java`、`TrailCorner.java`。
- `settings/**`、`ui/settings/**`；不加 State 字段、不动 FIELDS、预设、设置面板、预览。
- `ui/RenderScheduler.java`、`ui/EdtWatchdog.java`、`ui/CursorDiag.java`。
- 既有探针（除上表允许追加的 `VFrameTelemetry.java`）及其断言方向。
- `build/install.ps1`、`build/offline-build.ps1`、Gradle 文件。
- 其它 editor/manager/颜色/辉光/残影文件；用户配置目录（安装脚本既有备份/还原除外）。

---

## 9. 守门探针（先 RED 后 GREEN）

### `VFrameDetailTelemetry`：D 组

| ID | 必须证明 |
|---|---|
| D-1 | detail 关闭时所有新钩子无分配、无焦点/几何读取；C1 旧行为保持 |
| D-2 | detail 开启时所有热路径（含几何、quad、repaint、paint、事件）零分配、无锁、无 I/O |
| D-3 | `rawDt/dt/recovery` 来自生产实际值；长 rawDt→8ms、rawDt→MAX_DT、未知值等合成用例正确 |
| D-4 | 只记 TARGET；target 换人断关联；非目标/隐藏/static/afterimage 不伪造四角 |
| D-5 | 多 trail 的四角/目标/时长不串位；trail id、ordinal、tick_seq 可关联 |
| D-6 | 四边形面积、角序、非有限 data flag、时长读取正确 |
| D-7 | 合成前后偏移验证 length-short-circuit；自然小偏移不误标为时长短路；未知不伪造原因 |
| D-8 | quad 快照读生产 `quads`，与同 tick trail 几何一致；`quadCount=0`/clear 不错记成正常矩形 |
| D-9 | 每 tick 两个 repaint、3 请求→1 paint、分 paint 的配对正确；序号与原始矩形/clip 可回溯 |
| D-10 | 手动标记/caret 事件与 tick/repaint/paint 关联；不记录文本/按键内容 |
| D-11 | schema=1 完全不变；schema=2 表头/数据列数一致；负值/NaN/缺失不静默变 0 |
| D-12 | 新流满/配对溢出自动停止；不回绕；文件数量/大小上限与实际字节正确 |
| D-13 | detail 写文件失败、统计失败有 warn+错误通知；EDT 不写文件；测量异常不影响调度 |
| D-14 | core 无 telemetry 依赖；旧 CursorDiag/调度/绘制逻辑不变；无新设置字段或菜单项 |

### `VE01Replay`：R 组

| ID | 必须证明 |
|---|---|
| R-1 | 离线工具通过生产 `SpringTrail` 调用，不是复刻弹簧/rank/jump |
| R-2 | 合成 E01 的初始吸附、目标变化、真实时长与 recorded-dt 输出正确 |
| R-3 | 固定 1/120、1/60 与 recorded-dt 的步长/时间戳正确；目标事件墙钟不移动，不比较不同采样率的行数 |
| R-4 | recorded-reference 对齐有容差与错误报告；缺历史/速度时明确标部分重放 |
| R-5 | 时长短路/归零/目标变化位图在重放输出与输入一致；面积公式有已知四边形用例 |
| R-6 | 实机 CSV 缺少字段、NaN、多个 trail、乱序事件会失败或显式标未知，不静默产出“成功” |
| R-7 | 工具 headless、无 IDE、无旧日志、无网络；输入输出路径作为参数，不覆盖已有输出 |

每组至少一个变异测试证明抓得住；恢复后必须删编译产物、全量重编译。
探针验证的是测量与重放工具，不用来宣称用户手感通过。

---

## 10. 必跑命令与交付门禁

把 `<WT>` 换成当前 worktree 的绝对路径；所有命令在该 worktree 执行，不能编译主仓库。
门禁不得并发，也不要让审查代理跑第二份。

```powershell
# 唯一权威全量门禁（会同时编译源码和已注册探针）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo <WT>

# D0：相对 C1 起点 core 配置零 diff
git diff --exit-code a005789bd5c4278ef816c7f312c555b5a5326e52 -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 禁区与既有行为文件零 diff
git diff --exit-code a005789bd5c4278ef816c7f312c555b5a5326e52 -- src/main/java/com/github/yyyolo7a79/neovidecursor/core src/main/java/com/github/yyyolo7a79/neovidecursor/settings src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings src/main/java/com/github/yyyolo7a79/neovidecursor/ui/RenderScheduler.java src/main/java/com/github/yyyolo7a79/neovidecursor/ui/EdtWatchdog.java src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CursorDiag.java build/install.ps1 build/offline-build.ps1

git diff --check

# 离线工具（脚本必须在本轮先跑通；固定 dt 只是对照，不安装到 IDE）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\e01-replay\run-e01-replay.ps1 -Repo <WT> -InputCsv <合成或detail-trails.csv> -FixedDt 0.008333333333333333 -OutputDir <新的输出目录>
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\e01-replay\run-e01-replay.ps1 -Repo <WT> -InputCsv <同一输入> -FixedDt 0.016666666666666666 -OutputDir <另一个新的输出目录>
```

门禁预期：只允许既有环境敏感 `VSleep`/`VSleep2` 红；`VFrameTelemetry`、
`VFrameDetailTelemetry`、`VE01Replay`、`VShapeGolden`、`VDocCheck` 全绿。
其它新红先判断契约变更还是回归，判断不了即停；不得修改旧断言迁就实现。

### 打包与安装（沿用用户对 C1 的“直接安装”决定）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.162 -DryRun
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.162 -NoStart
```

- 装前把实际 XML 复制到新备份目录 `D:\deepseekwork\_config-backup\e01-frame-evidence-<时间戳>\`，
  记录完整 SHA256；不要覆盖其它备份。
- 先看 DryRun：丢弃清单必须为空，结构指纹仍为 29；否则停止。
- IDE 运行导致装不了或要求关 IDE：停止并报告，**不替用户关 IDE**。
- 装后读 jar 内 `META-INF/plugin.xml` = 0.9.162，记录完整 jar SHA256；逐字段比较装前后 XML，
  不一致停止，不手改 XML。
- 安装完成只代表测量工具可实机用，不代表 E01 修复或已定位。

---

## 11. 验收标准

| ID | 可检查条件 |
|---|---|
| AC-1 | 0.9.162 构建/安装来源可追踪；C1 的 schema=1 与默认开停、TARGET、上限保持 |
| AC-2 | 生产动画/调度/绘制/配置零行为改动；core 与禁区零 diff；没有新增设置项 |
| AC-3 | 每次 spring tick 可关联 rawDt/实际dt/recovery/EDT 等待/目标/四角/时长/归零位图 |
| AC-4 | quad 来自真实绘制数组；clear/空 quad 可观测；不是只读旁边 SpringTrail 冒充绘制 |
| AC-5 | repaint/paint/caret 原始记录能按序号与时间关联，多光标、多请求不混淆 |
| AC-6 | 新热路径零分配/无锁/无 I/O，缓冲有界；开销估算包含新钩子；失败不静默 |
| AC-7 | D-1…D-14、R-1…R-7 全绿并有变异测试；全量门禁仅既有环境红 |
| AC-8 | 生产类固定 dt 重放可运行，输入、参数、输出和“部分重放”限制写清 |
| AC-9 | 报告给出用户可照的录屏+单次操作+标记步骤，及帧号/时间窗对齐方法 |
| AC-10 | java-reviewer 只读审查无未处理 CRITICAL/HIGH；函数/文件上限符合要求 |
| AC-11 | REPORT 明确区分“工具已完成”“用户尚未实机”“根因未证实”，不宣称修好 E01 |

**本轮完整交付不需要用户先配合录屏。** 执行会话先完成工具、探针、离线合成重放、安装和报告。
用户随后按步骤采集 E01，下一决策轮再依据真实数据决定改绘制、调度还是动画。

---

## 12. 停止条件

- C1 起点、分支、worktree 状态与 §2 不符，或另一会话正在同树改代码/跑门禁。
- 必须修改禁区、core、配置、调度、弹簧、rank、形状、旧日志格式才能满足要求。
- 需要把 C1 的 tick_start 重新当作 rawDt、把伪四角当真实绘制、把自然归零当时长短路。
- 必须靠热路径分配/锁/I/O、反射或新平台读取才能记录；不能在 EDT 保持单写者。
- 容量无法有界、输出会覆盖旧文件、录屏会采集用户文本/键内容而无处避免。
- 重放只能复制算法而不能调用生产类，或真实输入不足以支持结论却想继续猜。
- 门禁出现预期外新红且无法分类；安装要求关 IDE、配置出现非预期变化。
- 需要新增除 §5.5 外的可见入口、push/PR/merge/删除/移动/重置工作区。
- 发现自己正在“顺便修 E01”：立即停止，保留证据，交下一轮决策。

---

## 13. REPORT 要求

按 `docs/SESSION-PROTOCOL.md` 模板写 `REPORT.md`，必须包含：

1. **结论**：工具/离线验证/安装分别完成与否；不得写“E01 已修复”。
2. **根因状态**：本轮只写“未定位”；若离线合成已暴露源码事实，也只能写候选与证据边界。
3. **实际调用链与钩子表**：文件:行、线程、生产数据来源、为何不改行为；特别写 rawDt/dt、
   四角、quads、clear、repaint 前后、paint、事件配对。
4. **改动清单**：逐文件、行数变化；所有新增容量/内存/文件大小和 schema。
5. **证据**：全量门禁最后一行、D0/禁区退出码、探针数字、变异测试、离线重放命令与关键输出。
   同时给 recorded/fixed 的首帧、jump 帧、归零帧四角/面积对照；没有实机就写没有。
6. **审查**：java-reviewer 范围、发现、处理、复查；不能只写“已审查”。
7. **安装**：源提交、构建时间、jar SHA256、jar 内版本、XML 备份/逐字段比较；不能读文件名猜。
8. **用户操作卡**：录屏工具/设置、E01 false/true 两轮、每轮单次 Enter/Backspace、
   如何打标记、如何停止、文件在哪、如何把视频时间/帧号告诉下一轮。
9. **未验证项**：真实 E01 录屏、外部呈现 FPS、EDT 栈、测量对真实帧率的外部影响、
   nanoTime 与录屏/QPC 的对齐限制、完整历史速度不可恢复（若适用）。
10. **下一轮决策入口**：数据齐后先读哪个事件/tick/文件，怎样绘制层/调度层/动画层分流；
    不提前替用户选择修复。

提交：在开发分支上做一次或少量清晰提交，逐路径 stage，三段式提交信息，
保留 C1 实机验收报告与本轮文档；**不 push、不建 PR、不合并 main**。
