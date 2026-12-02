# 当前架构（2026-12-02 核真）

> `@verified 2026-12-02`：本文按当前任务树源码复核（W1 注释与架构核真；行为不变，只改注释与文档）。
> 本轮唯一一次全量门禁已执行：`tools/settings-probe/build-v-probes.ps1 -Repo <任务树>`，
> exit 1，硬门 **FAILED 2** —— `VSleep2`（W-2 / W-3）与 `VSleep`（S-2 / S-4）两条
> 环境敏感计时项；`VRegr2` 的 R-5 / R-6 为 informational（仍红，不计入硬门）。
> 原始日志见 `.scratch/workspace-w1/gate.log`、`gate.exit`、`gate-summary.json`；
> 本轮记录见 [sessions/2026-12-02-workspace-w1/REPORT.md](sessions/2026-12-02-workspace-w1/REPORT.md)。
> 本文收口阶段没有再跑 javac / 门禁（按任务分工由主决策串行验收）。实测规模
> （2026-12-02，`wc -l` 口径，本轮实量）：生产代码
> **56 个文件 / 29,834 行**；探针 **149 个文件 / 46,035 行**，其中
> **134 个 `V*.java`、133 个注册进门禁**。已装版本、tag、Release 与远程状态以
> [STATE.md](STATE.md) 的复核命令为准，本文不写安装快照。
>
> **本文管"现在真实长什么样"，不管"以后应该长什么样"。** 以后的模块边界见
> [CHANGE-CONTRACT.md](CHANGE-CONTRACT.md)；为什么这样决定见
> [design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md](design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md)。
>
> **本文的当前源码引用不使用行号。** 一律用「文件 + 方法 / 字段符号」定位，避免 W1
> 注释插入后行号漂移。历史证据若带行号，是**当时快照**，不代表当前行号；引用前先按
> 方法名 `grep` 复核。

---

## 1. 一句话

IntelliJ 平台把"光标动了"变成一次事件；`CaretAnimator` 在 EDT 上把事件读成
"目标矩形"，交给 `SpringTrail` 给四角排名、`TrailCorner` 给每角定时长、
`DampedSpring` 每帧推进；`CaretTrailPanel` 最后把四角画成四边形与辉光。
**物理是四角独立阻尼弹簧的闭式解，不是残影叠加。**

```
IntelliJ 事件
  └─ NeovideCaretManager（生命周期 / Editor → CaretAnimator）
       └─ CaretAnimator（平台读取 + 目标刷新 + 调度 + 物理推进 + 重绘 + 诊断）
            ├─ SpringTrail × N（每个光标 / 每行 / 块选区各一条）
            │    └─ assignRanks() → TrailCorner × 4
            │         └─ DampedSpring × 2（X / Y）
            └─ CaretTrailPanel（Swing JComponent：四边形 + 辉光 + 残影）
```

---

## 2. 真实调用链

### 2.1 平台接入与生命周期

| 步骤 | 位置 | 事实 |
|---|---|---|
| 编辑器创建 | `ui/NeovideCaretManager.java` `editorCreated` | 平台 `EditorFactoryListener` 回调 |
| 安装 | 同文件 `install(Editor)` | 为每个编辑器创建 `CaretAnimator`，存入 `ANIMATORS` |
| 构造 | `ui/CaretAnimator` 构造器 | 绑定编辑器、读取初始配置、注册 `CaretListener` / 焦点 / Inlay 监听 |
| 光标事件 | 同文件 `caretAdded` / `caretRemoved` / `caretPositionChanged` | 只做"有变化"的记账与唤醒（`forceResync = true` + `wakeUp()`），不在事件里直接推物理 |
| 编辑器释放 | `NeovideCaretManager.editorReleased` | 从 `ANIMATORS` 移除并 `dispose()` |

**EDT 约束**：该插件的类注释与 `VReadAction` 探针确认 —— 平台 252 起，
读取 Editor / Caret / Document 必须在 read action 内。`CaretAnimator` 的读取统一走
`readEditor(...)`（内部是 `ReadAction.compute`）；`refreshTarget` 拆成
`refreshTargetInReadAction()`（无参重载，反射探针入口）与
`refreshTargetInReadAction(long now)` 版本，包一层 read action，
**原实现体一行未动**，这样"行为不变"可被探针证明。

### 2.2 每帧循环

```
RenderScheduler.loop()                         ui/RenderScheduler.java
  ├─ 找最早到期 animator（nextDueNanos）
  ├─ 睡到毫秒下界 + 不足 1ms 用 nanoTime 忙等补齐（A1 精确等待）
  └─ dispatchDue()                             ui/RenderScheduler.java
       └─ SwingUtilities.invokeLater(animator::runTick)   // 不直接调私有 tick()
            └─ runTick() 门控：清 framePending / disposed 早退 / 异常计数 / finally scheduleNextDue
                 └─ tick()
```

- **活跃档** `ACTIVE_DELAY_MS = 8`（`CaretAnimator`）。调度目标由
  `targetFps`（默认 125，可选 144 / 240）换算成纳秒；这只是**调度目标**，
  不保证实际投递间隔或屏幕帧率。
- **空闲档** `IDLE_DELAY_MS = 120`；**失焦档** `IDLE_UNFOCUSED_DELAY_MS = 600`。
- **可见性外层门控**：不可见编辑器由 `CaretAnimator.hiddenTierDelayNs(boolean)`
  在 `tick()` 早退分支降到空闲档；`alwaysHighFps` 只承诺「可见且未被门控时的调度目标」，
  不会让隐藏编辑器继续按目标帧率空转。
- **精确等待只在动画中启用**：静止时粗睡眠，避免常驻自旋。
- `RenderScheduler` 是常驻线程，但 `ANIMATORS` 为空时退出并把 `thread` 置空，
  下次 `register` 重建；循环体整体有 try/catch 自愈（`handleLoopFailure`）。
- **不要并发跑门禁**：门禁与运行共用编译产物目录，且本项目调度线程对时序敏感。

### 2.3 目标刷新（每 tick 一次）

`CaretAnimator.tick()` 的顺序：

```
now = System.nanoTime()
rawDt = now - lastNanos
dt = physicsStepSeconds(rawDt) = min(rawDt, MAX_DT = 1/30)   // 正常调用方上限
recovery = rawDt > 0.1s                                       // RECOVERY_GAP_SECONDS
if recovery: dt = (rawDt <= 0.5s) ? 8ms : rawDt               // 单次赋值，不在分支内循环
refreshTarget(now)                                            // readEditor → refreshTargetInReadAction(now)
  读 Editor / CaretModel / Caret / Document / VisualPosition，算目标中心与宽高，
  调 SpringTrail.setTarget(...)。目标变化时 setTarget 只置 jumped = true，这里不推进物理
if staticCaret:        tickStaticCaret()                      // 控制台：静止光标，不走时钟
else if AFTERIMAGE:    tickAfterimage(now, moved)             // 残影模式，不走时钟
else:                  tickSpring(dt, now)
  for each trail: SpringTrail.updateClocked(dt, now, nominalDt, MAX_DT, tickRecovery, n1Gate)
       if jumped:     assignRanks() → TrailCorner.jump(...)   // 先排名、再给四角定时长
       if jumpedNow:  TrailClock.onJump(...)                  // 跳变帧（R1）
       else:          TrailClock.tickDt(...)                  // N1 / R2 / recovery / 兜底
       advanceCorners(clockedDt)                              // 推进四角
       TrailClock.afterTick(animating)                        // 弹簧已静止则停用时钟
paint 侧（CaretTrailPanel.paintComponent）
  → SpringTrail.resolvePaintGeometry(...)                     // R3 候选 / R4 回退
  → TrailClock.paintDelta(...) / TrailClock.onFullPaint(...)
```

`refreshTargetInReadAction` 内仍负责读 Editor / CaretModel / Caret / Document /
VisualPosition、算目标中心与宽高、`charsMoved` 与视觉行，但**它只把新目标交给
`SpringTrail.setTarget(...)`**，不在该方法里调用 `assignRanks()` / `jump()`。
真正的 `assignRanks() → TrailCorner.jump(...)` 发生在随后 `tickSpring` 的
`updateClocked` 里（`jumped` 为真时先排名），顺序固定为
**assignRanks/jump → onJump 或 tickDt → advanceCorners → afterTick**。
静态光标（`tickStaticCaret`）与 afterimage（`tickAfterimage`）两条分支不经过
`updateClocked` / `TrailClock`，不要把「所有 tick 都走首帧时钟」当成事实。

**六参时钟链（TrailClock）的当前事实**：

- `nominalDt` 的真实来源是 `CaretAnimator.activeDelayNsForTarget()`：
  `floor(1_000_000_000 / targetFps)` 纳秒，再除以 `1e9` 变成秒。125fps 恰为
  `8,000,000ns = 8.000ms`；144fps 为 `6,944,444ns ≈ 6.944444ms`；
  240fps 为 `4,166,666ns ≈ 4.166666ms`。**144 / 240 档不是精确的 `1/fps`**
  （整数纳秒截断，差值远小于一纳秒，不影响可观察行为）。`targetFps <= 0` 时
  退回 `ACTIVE_DELAY_NS`。
- `capDt` 在 `TrailClock.onJump` 写入：阶段 D 判据通过则 `capDt = nominalDt`，
  否则 `0`。`stepCap(maxDt) = (0 < capDt < maxDt) ? capDt : maxDt`。
  `onJump` 只在**跨行且非 recovery** 的跳变帧进入时钟；短跳或 recovery 跳变帧
  会 `deactivate()` 并原样返回 `providedDt`。
- `tickDt`：时钟未激活原样返回 `providedDt`；recovery 分支置
  `bypassPaintExtrapolation = true`、对齐 `clockNanos` 后返回 `providedDt`；
  等待首次完整 paint（R2）期间返回 `0`，只有等到
  `tickNanos - jumpTickNanos >= FALLBACK_NANOS = 50ms`（即**达到** 50ms，不是严格超过）
  仍无完整 paint 时从该 tick 起恢复并返回 `providedDt`（同样置 bypass）；
  正常正步长 tick 取 `dt = (tickNanos − clockNanos) / 1e9`，把 `clockNanos`
  对齐到 `tickNanos`，`dt <= 0` 返回 `0`，否则**清除 bypass** 并返回
  `min(dt, stepCap(maxDt))`。超出一个标称帧的部分丢弃、不补记账。
- `paintDelta`：**时钟未激活或 `awaitingFirstPaint` 时明确早退返回 `0`**（不是外推）；
  gate 有效（`0 < capDt < maxDt`）且未处于 bypass 时也恒为 `0`（N2-zero）；
  其余情况外推 `min(paintStart − clockNanos, stepCap(maxDt))`，`<= 0` 返回 `0`。
  recovery / 50ms 兜底后的 bypass **只在下一个正常正步长 tick 清零，
  `onFullPaint` 不清零**，所以其后可能有多张 paint 继续外推；有效 cap 下外推仍按
  标称帧限幅，只有非 gate / 非法 cap 才退回 `MAX_DT`。
- **阶段 D 判据**（`TrailClock.DocLineGate`）：跳变那一刻文档行数是否变化；
  Enter / Backspace 改变行数，拖选 / 方向键 / 点击不改变。recheck 纠正帧只有在
  「视觉位置与文档戳都没变」时才继承上一 tick 的判据，否则视为用户的新跳变。
- **五参 `updateClocked` 是 0.9.166 兼容重放入口**（N1/N2 恒启用，等价于
  `docLinesChanged = true`），只供 `VPaintedTelemetry` / `CrossShapeDiff` /
  `TimelineReplay` 反射与 `FirstFrameClockProbe` 直接调用；生产 `tickSpring`
  必须用六参并传阶段 D 判据（`VDragScope` W-3/W-7 守门）。
  把五参当生产接线错误是误判。

**注意**：`refreshTargetInReadAction` 是一个约 860 行的方法，里面同时包含
平台 I/O、目标计算、多光标/块选区/Inlay 分支、诊断输出。**这是当前最大的耦合点**，
也是后续抽离 `platform` 边界的第一对象（见 §8）。

### 2.4 分支与四角时长（`TrailCorner.jump`，`core/TrailCorner.java`）

`charsMoved` 的**当前主路径**由 `SpringTrail.semanticCharsMoved(initialized, previousVisualLine, currentVisualLine)`
给出（`SpringTrail.java`）：**同一视觉行 → `0`，视觉行变化 → `Integer.MAX_VALUE`**。
`CaretAnimator` 在 `refreshTargetInReadAction` 里按每个 trail 自己的上一帧视觉行调用它，
再 `trail.applyCharsMoved(...)`。
旧版「`getOffset()` 字符差 / 多光标传 -1 走像素兜底」已由 A1（2026-11-06）取代，
只保留在历史注释与兜底分支里，**不是当前主路径**。判据与三条互斥路径：

| 条件 | 分支 | 四角时长 | 读哪些参数 | `resetVelocity` |
|---|---|---|---|---|
| `charsMoved >= 0` 且 `|Δy| ≤ h×0.5` 且 `charsMoved ≤ typingMaxChars` | **短跳**（单行输入/删除） | `rank<2` 或 `leadingSnap=false`：`shortAnimationLength × trailFactors[rank]`；`leadingSnap=true` 且 `rank≥2`：**固定 20ms** | `shortAnimationLength`、`stretchRatioK`、`typingSmoothness`、`slopeTicks`（派生 `trailFactors`）、`leadingSnap` | 恒 `true` |
| 非短跳且 `crossShapeExperiment=false` | **跨行三档**（默认） | `rank>=2 → leading`；`rank==1 → (leading+trailing)/2`；`rank==0 → trailing`；其中 `leading=animationLength×(1-trailSize)`、`trailing=animationLength`；`leadingSnap=true` 且对齐度 >0.5 的角 → **0ms** | `animationLength`、`trailSize`、`leadingSnap`；**不读 `slopeTicks`** | 恒 `true` |
| 非短跳且 `crossShapeExperiment=true` | **A-like 实验**（默认关） | 对齐度（新目标 − 上一目标）>0.5 → **固定 20ms**；否则 `animationLength × A_LIKE_TRAIL_FACTORS[rank]` | `animationLength`；**不读 `trailSize` / `slopeTicks`** | `len > 0.075` 才复位 |

2026-11-14 基线快照中的相关取值（**不是出厂默认，也不是 2026-12-02 现状**；用户备份 XML
里有自定义预设和调过的参数，完整快照见 [BASELINE-MANIFEST](sessions/2026-11-14-engineering-baseline/BASELINE-MANIFEST.md)）：
`slopeTicks=0` → `deriveTrailFactors(4.5,0,0)` = `[0.86, 0.86, 0.32, 0.32]`；
`trailSize=1.0` → 跨行 `100/50/0/0 ms`；`leadingSnap=false`；`crossShapeExperiment=false`。
`animationLength=0.1` / `shortAnimationLength=0.11` 来自当时自定义预设「基础改长淡入淡出」，
不是"与出厂默认一致"的证据。

**统一模型 vs 多手感（产品方向，禁止误读）**：
物理基础始终是"四角独立弹簧 + 由运动方向分配时长"的同一套模型。
短跳、跨行三档、A-like 是**同一模型上的不同策略**，不是三套互不相干的动画系统。
目标是把这些策略的输入、状态、时间、输出统一到可命名、可配置、可回放的接口上，
**不是取消多形状、也不是只允许一种上游公式**。当前的问题是三条分支各自读不同的参数、
作用域不同，改一处不知道影响哪一层 —— 这是工程问题，不是产品方向问题。

### 2.5 物理推进

```
CaretAnimator.tickSpring(dt, now)          ui/CaretAnimator.java
  └─ SpringTrail.updateClocked(...)        ui/SpringTrail.java      // 6 参，生产入口
       └─ advanceCorners(dt)               ui/SpringTrail.java
            └─ TrailCorner.update(...)     core/TrailCorner.java
                 └─ DampedSpring.update(dt) core/DampedSpring.java
```

`SpringTrail.update(dt)` 与五参 `updateClocked` 是旧语义重放入口，不是当前生产接线
（见 §2.3）。`DampedSpring.update(dt)` 是闭式解；`DampedSpring.advance` 是它与
paint 时刻外推共用的唯一公式。真正的“已到位”短路在非有限值守卫之后
（`position` / `velocity` / `animationLength` 任一非有限 → `reset()` 并返回）：

```java
if (animationLength <= dt || Math.abs(position) < 0.001) {
    position = 0.0;
    velocity = 0.0;
    return false;
}
```

**这一句是“哪些角会被判定为已到位”的真正阈值**。正常帧的 `dt = min(rawDt, MAX_DT)`，
所以 `MAX_DT` 的取值会直接改变“某个角是一帧瞬移还是走弹簧”。
0.9.160 把 `MAX_DT` 定为 `1/30`（真上游值），详见 §5。

### 2.6 绘制

| 步骤 | 位置 | 事实 |
|---|---|---|
| 几何写入 | `ui/CaretTrailPanel.java` `beginQuads` / `addQuad` / `addTrailQuad` | 面板只接收四角坐标，不读弹簧内部；生产弹簧路径走 `addTrailQuad`，静态光标走 `addQuad(..., 0f)` |
| paint 几何 | `SpringTrail.resolvePaintGeometry`（R3/R4） | 从「最近一次 tick 后的弹簧状态」按同一闭式解算出候选；**不写回弹簧的 position / velocity**，但完整 paint 会更新 painted 缓存并对齐时钟（见下） |
| 重绘请求 | `CaretAnimator.repaintRegion` | 精确重绘包围盒，不是全屏 |
| 绘制 | `CaretTrailPanel.paintComponent` | 先辉光后主体；**绝不画背景矩形**（透明覆盖层） |
| 颜色路径 | 同文件 `buildRgbWashPaint` / `buildDualTonePaint` | 三条互斥路径：彩虹 / 双拼 / 纯色 |

**绘制层不推进弹簧，但「paint 路径零写入」是错的。** 精确边界：

- `SpringTrail.resolvePaintGeometry` **不写回**弹簧的 `position` / `velocity`。
  时钟不在时，候选就是最近一次 tick 的四角；时钟在时，候选 = 最近 tick 状态按
  `DampedSpring.advance` 再外推 `TrailClock.paintDelta`。
- **完整覆盖**（`coversCandidate(...) == true`）时，它会写 `paintedX` / `paintedY`
  并把 `hasPainted` 置 `true`；时钟活动时还会调用 `TrailClock.onFullPaint(paintStartNanos)`。
  该方法体内条件是 `if (active && awaitingFirstPaint)`：**只有首个完整 paint** 才结束
  首帧暂停（`awaitingFirstPaint = false`）并把 `clockNanos` 对齐到本次 paint 的开始时刻；
  后续完整 paint 仍会调用它，但条件不成立，**不会再次挪动时钟**。
- **R4**（裁剪区没有完整覆盖候选包围盒）时，有旧缓存就只画 `paintedX` / `paintedY`；
  没有旧缓存（`hasPainted == false`）或不在时钟里，就画本次候选。
- `SpringTrail.forgetPainted()` **也不是只读访问器**：它把 `hasPainted` 置 `false`
  （`CaretTrailPanel.clearCorners` 在清空 / 隐藏后调用）。只读的是
  `hasPaintedForTelemetry()`。

`CaretTrailPanel` 内部仍有 `ghosts` 残影与辉光淡出状态，并直接调用
`CursorDiag.paintTrace` —— 它同时承担「绘制 + 观测」，属于后续 `render` 边界要拆的部分。

### 2.7 调度与恢复

- `recovery` 判据：`rawDt > RECOVERY_GAP_SECONDS(0.1s)`。
- `100ms < rawDt <= RECOVERY_STEP_CAP_SECONDS(0.5s)`：本恢复帧的 `dt` **单次赋值**
  为 `ACTIVE_DELAY_MS / 1000 = 8ms`；不是在该分支里循环补 8ms，也不播放全部中间帧。
  后续帧回到正常活跃档继续推进。
- `rawDt > 0.5s`：本帧 `dt = rawDt`，`DampedSpring.advance` 首句短路 → 一次性归位。
- **R2 兜底（TrailClock）**：跳变后 50ms 内仍没有完整覆盖的 paint，就从那一 tick 起恢复推进；
  这是「不可见编辑器不能冻结」的逃生门，不代表屏幕帧率保证。
- `lastNanos` 会在空闲唤醒等路径重置，避免"空闲结束第一帧拿到超大 dt"。
- **`MAX_DT = 1/30` 是正常调用方的上限，不是每帧都使用 33.3ms**；正常帧通常远小于它。
  `TrailClock` 的最终时钟分支还可能给出更小的步长（N1 标称帧），或在 recovery / 兜底
  时原样透传 `providedDt`（见 §2.3）。
- **已知历史**：`MAX_DT` 在 1/20、1/60、固定步长之间反复过；0.9.160 定在 1/30，
  理由见 [design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) §五与
  [sessions/2026-11-10-shape-golden/REPORT-0.9.160.md](sessions/2026-11-10-shape-golden/REPORT-0.9.160.md)。

### 2.8 诊断链

| 层 | 入口 | 产出 |
|---|---|---|
| 每帧 | `CaretAnimator.traceTick` → `CursorDiag.tickTrace` | `[tick]` 行：rawDt / dt / recovery / 可见性 / trail 数 / quad 数 / 耗时 / dispatchLag |
| 分支 | `CaretAnimator.noteBranchDecision` → `CursorDiag.branchTrace` | `[branch]` 行：短跳/跨行判定、rank、时长 |
| 跨行形状 | `TrailCorner` → `CursorDiag.crossShapeTrace` | `[xshape]` 行：四角逐行、对齐度、是否吸附 |
| 绘制 | `CaretTrailPanel` → `CursorDiag.paintTrace` | `[paint]` 行：quad 数、`paintComponent` 自身耗时 |
| 汇总 | `CaretAnimator.recordFrameStats` → `CursorDiag.frameSummary` | `fps=` 等帧统计 |
| EDT 卡顿 | `ui/EdtWatchdog.java` | EDT 长时间无响应时 dump 堆栈（有预算与空闲退出） |

**口径警告**：`fps=` 是 **tick 频率**，不是屏幕呈现帧率；`paint` 耗时是单次
`paintComponent` 自身耗时，不等于屏幕刷新。下一轮 UI 绘制调查必须先解决口径问题
（见 [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md)）。

### 2.9 帧测量层（C1，0.9.161）

`ui/telemetry/` 是**默认关闭、只测不改**的测量层（`behavior_change: none`）：

| 项 | 现状 |
|---|---|
| 入口 | `plugin.xml` 两个 action（`NeovideCursor.FrameTelemetry.Start/Stop`），**无 `add-to-group`**，只能从 Ctrl+Shift+A 搜到；Tools 菜单仍 3 项 |
| 状态 | 不保存任何状态；每次 IDE 启动都是关闭；不加 State 字段、不进设置面板 |
| 分类 | 每次 tick 分 `TARGET` / `VISIBLE_UNFOCUSED` / `HIDDEN` / `STATIC`；只有 `TARGET` 进分布，其它单列汇总 |
| 钩子 | `CaretAnimator.runTick`（tick 起止/到期/投递）、`tick()`（active）、`repaintRegion`（请求）、`caretPositionChanged`（事件）、`CaretTrailPanel.paintComponent`（paint） |
| 热路径 | 关闭时每个钩子只读一次 static boolean；开启时只允许 `nanoTime` + 基本类型数组写入（零分配，`VFrameTelemetry` T-1/T-2 守） |
| 数据 | tick / paint / caret 流默认 32,768 行；repaint 流为 2 倍容量；pending 环 512；非 TARGET 汇总 64。写满或满 120 秒自动停止；停止后由后台线程统计 |
| 输出 | `PathManager.getLogDir()/neovide-cursor-telemetry/`：C1 写汇总（≤64 KB）+ tick CSV 两份；与 C1.1 的 7 份 detail 合计 **9 份** |
| 边界 | `core/**` 不 import `ui.telemetry`（T-10a）；旧 `CursorDiag` 的逐帧格式与上限常量不动（T-10b） |
| 守门 | `VFrameTelemetry` T-1…T-12，见 [FRAME-TELEMETRY.md](FRAME-TELEMETRY.md)；本轮全量门禁该探针 PASS 56（断言数以探针源码为准） |

**它不能证明屏幕呈现帧率**：屏幕呈现需要 PresentMon / 高速录屏（下一轮 C2）。
`fps=` 是 tick 频率，`paint` 是 `paintComponent` 调用耗时，二者都不等于屏幕 present。

### 2.10 C1.1 E01 逐帧取证层（0.9.162）

在 C1 之上增加**默认关闭、只测不改**的 detail 层，复用同一对开停 action：

| 项 | 现状 |
|---|---|
| 生命周期 | 与 C1 同开同关；`FrameTelemetry.start` 创建 `FrameDetailTelemetry` + `TelemetryDetailBuffers`，`stop` 一起摘给后台 |
| 钩子 | `tick()`（rawDt/实际 dt/recovery 分支码/refreshTarget 耗时）、`tickSpring()`（每 trail update 前后四角 + 目标）、`CaretTrailPanel.beginQuads / addTrailQuad / addQuad` 后的真实 `quads` 槽位、`recordPaintedQuad`（paint 实际几何）、`repaintRegion` 调用前后、`paintComponent` 裁剪区与配对、`clearCorners(reason)`、`caretPositionChanged`、MarkE01 |
| 输出 | `PathManager.getLogDir()/neovide-cursor-telemetry/` 下 **7 份** `schema=2` CSV：detail-ticks/trails/quads/repaints/paints/events/**painted**（painted 为 2026-11-17 新增）；加上 C1 的汇总与 tick CSV 共 9 份。schema=1 的 `frames.csv` 14 列不变 |
| 边界 | `core/**` 不 import `ui.telemetry`；`SpringTrail` 的几何接口只读弹簧、不改 update/setTarget/assignRanks：`hasPaintedForTelemetry` / `accumulateRepaintBounds` 是只读观测或写入调用方数组；`resolvePaintGeometry` 会写 painted 缓存，并在时钟活动时调用 `clock.onFullPaint`（其内部仅 `active && awaitingFirstPaint` 时对齐时钟），`forgetPainted` 会清 `hasPainted` —— 这些接口都不写弹簧的 `position` / `velocity` |
| 离线工具 | `tools/e01-replay/E01Replay.java`：反射调用**生产** `SpringTrail`，输出 recorded-dt / fixed-dt-1/120 / fixed-dt-1/60 / reference；实机输入缺历史时标「部分重放」 |
| 守门 | `VFrameDetailTelemetry` D-1…D-14、`VE01Replay` R-1…R-7、`VPaintedTelemetry` P-1…P-7（含 `paths.length == 7`） |

**三种几何 / 频率不要混写**：`detail-quads` 记录的是 tick 时刻几何；`detail-painted`
记录的是 paint 实际画出的几何（0.9.163 起不再等同于 tick 几何）；tick 频率、
paint 调用次数与屏幕 present 是三件事。**它仍不是屏幕呈现证据**：断带是否可见
只能由用户录屏裁决；内部几何/请求记录只用于定位候选层。

---

## 3. 模块边界：现状 vs 目标

目标边界（来自工程升级方案 §2）：`platform` / `animation` / `render` / `settings` / `telemetry`。
**本轮只记录现状，不抽离。**

| 边界 | 目标职责 | 现状 | 差距（已验证） |
|---|---|---|---|
| `platform` | 把 IntelliJ 光标/文档/可见性读成输入快照；处理 EDT / read action | 全在 `CaretAnimator.refreshTargetInReadAction`（约 860 行）里 | 平台 I/O、目标计算、多光标分支、诊断混在一个方法 |
| `animation` | 统一四角状态与弹簧；分类、rank、策略、显式 dt；**不 import IntelliJ/Swing/CursorDiag，不读系统时钟** | `core` 物理纯净；但 `TrailCorner` 直接 import `ui.CursorDiag`（`TrailCorner.java` 顶部 import） | `core → ui` 反向依赖；时长策略与诊断耦合 |
| `render` | 消费不可变帧快照，画四边形/辉光；**不推进物理、不改物理状态** | `CaretTrailPanel` 接收四角坐标，但内部有残影/淡出状态与诊断调用 | 残影与淡出属于渲染状态，需与物理状态分离 |
| `settings` | 字段表、持久化、迁移、预设作用域 | `SettingsField` 字段表已集中；`NeovideCursorSettings` 仍承担持久化 + 双向同步 + 迁移 | 模块边界存在，但设置页 4,600+ 行仍混合布局/预览/应用逻辑 |
| `telemetry` | 统一事件 ID、时间戳、帧指标、场景报告；关闭时零行为影响 | `CursorDiag` 仍集中旧日志；新增 `ui/telemetry`（C1：默认关闭、动作开停、定长缓冲、停止后统计/报告），`CaretAnimator`/`CaretTrailPanel` 只加钩子 | 旧诊断调用点仍散落；C1 只覆盖 tick/paint/repaint/caret，不含屏幕呈现 |

**已知最大结构问题**（不是 bug，是后续重构对象）：

1. `CaretAnimator` **4,033 行**（2026-12-02 `wc -l`，含 W1 注释），同时是平台适配器、调度器、物理推进器、重绘触发器、诊断发射器。
2. `NeovideCursorConfigurable` **4,674 行**（同上），同时是布局、控件绑定、预设交互、应用/重置、预览协调。
3. `AnimationPreview` **自带一份 `assignRanks` 实现**（`ui/settings/AnimationPreview.java`），
   与生产 `SpringTrail.assignRanks()` 是两份独立实现。代码注释已说明这是历史原因
   （当时白名单不允许改 `SpringTrail`），**这正是"预览与真机可能分家"的结构性风险**；
   `VPreviewRank` 只比较既有场景的 rank 排序结果，不覆盖两份角点顺序表。
4. `TrailCorner`（core）import `CursorDiag`（ui），导致物理层无法脱离 UI 单独测试/重放。

---

## 4. 设置、预设、预览与真机的关系

### 4.1 六层链路（加字段必须逐层过）

```
① State 字段声明（NeovideCursorSettings.State）
② SettingsField.FIELDS 注册（SettingsField.build()，当前 29 项）
③ State.copyFrom()（NeovideCursorSettings.State）
④ NeovideCursorSettings.loadState()
⑤ 消费者（CaretAnimator / TrailCorner / CaretTrailPanel / AnimationPreview）
⑥ UI 控件（NeovideCursorConfigurable）
```

另有两条由字段表自动派生的链路：

- `syncStateToConfig()` / `syncConfigToState()`（`NeovideCursorSettings`）遍历 `FIELDS`；
- `apply()`（`NeovideCursorConfigurable`）的逐字段脏合并、`isModified()`、
  `reset()` 也由字段表驱动。

**仍然必须手写**：①②③④、⑤⑥，以及预设域的 `CursorPresets.AnimPreset`、
三个内置预设、`applyAnimPresetFields`、`CursorPresetApplier.matchAnimPreset`。

### 4.2 字段归属（当前实测）

| 集合 | 数量 | 含义 |
|---|---:|---|
| `SettingsField.FIELDS` | **29** | 全部可持久化字段（= 9 bools + 1 boolsGlobal + 1 enums + 9 floats + 1 floatsGlobal + 2 hexColors + 5 ints + 1 presetPointer） |
| 其中 `runtimeSwitch=true` | **11** | 设备/环境开关：`enabled`、`trailMode`、`hideNativeCaret`、`alwaysHighFps`、`targetFps`、`diagLogging`、`multiCursorNoGlow`、`leadingSnap`、`crossShapeExperiment`、`cursorWidthPx`、`cursorHeightRatio` |
| `PRESET_FIELDS` | **13** | 自定义动画预设快照；`runtimeSwitch`、`animPresetBase`、两个全局项（`rgbGradient`、`typingSmoothness`）与两个颜色字段不在内 |
| `AnimPreset` / `applyAnimPresetFields` / `matchAnimPreset` | **13 项生效**（@verified 2026-12-02） | 三者同源：`PRESET_FIELDS` == `applyAnimPresetFields` 写入集合 == `matchAnimPreset` 比较集合，由 `VFieldDomain` D-1/D-3 守门。`AnimPreset` 另有 `smoothTicks` 保留字段（构造器仍赋值、访问器供探针，生产预设应用/匹配不读），实例字段/构造参数共 15 个（含 `name`） |

> **注意**：`CLAUDE.md` §7.0 已按 2026-11-14 实测更新为 **29 项**（上面的分解）。
> `install.ps1` 的静态说明仍写 28，结构指纹可能随之漂移；本轮按 PROMPT 不改安装脚本，
> 只在 REPORT 记录该漂移，交由后续任务处理。

### 4.3 预览与真机

- **同源部分**：`AnimationPreview` 直接构造生产 `TrailCorner`，
  参数由 `NeovideCursorConfigurable.pushStyleTo` 推送。
- **不同源部分**：预览的 rank 排序是独立实现，不是调用生产
  `SpringTrail.assignRanks()`。因此"预览看起来一样"不能证明真机路径一致；
  任何 rank/平局/排序改动都必须同时核对两边。
- **守护探针的边界**：`VPreviewRank` 喂同一份对齐度，比较既有场景的 rank 排序/排列；
  它**不覆盖**两份角点顺序表（`AnimationPreview.rel` vs `SpringTrail.CORNER_RELATIVE`），
  也发现不了预览的其它独立路径。`VPreviewParity` 等探针覆盖部分参数推送。
  把 rank 抽到 `core` 共用接口仍是下一阶段（Phase 3）的直接理由。

---

## 5. `MAX_DT` 的职责与 0.9.160 的事实

### 5.1 它是什么

`MAX_DT = 1.0 / 30`（`CaretAnimator` 常量）。
`physicsStepSeconds(rawDt)` 返回 `min(rawDt, MAX_DT)`；`tick()` 用它得到正常帧的
调用方步长。`DampedSpring.advance` 的首句 `animationLength <= dt` 决定该角是否
**一帧归零**。所以 `MAX_DT` 不是"帧率上限"，而是**"调用方最多愿意把多大的间隔
交给弹簧"的上限**。

**它是上限，不是每拍固定值**：`TrailClock` 的最终分支可能把步长限得更小（N1 标称帧），
也可能在 recovery / 50ms 兜底时原样透传 `providedDt`（见 §2.3）。因此
「`MAX_DT = 33.3ms`」不等于每个 tick 都按 33.3ms 推进，更不等于每个角每帧瞬移。

### 5.2 为什么是 1/30（已核实的四个数值约束）

| 约束 | 1/20=50ms | **1/30=33.3ms** | 1/60=16.67ms |
|---|---|---|---|
| 正常帧 15.6ms 不被钳 | ✅ | ✅ | ✅（勉强） |
| 掉一帧 31.2ms 不被钳 | ✅ | ✅ | ❌ 每帧落后 14.5ms |
| 跨行 rank1=50ms 不被一帧吞 | ❌ 恰好相等 | ✅ | ✅ |
| `leadingSnap` 的 20ms 能真瞬移 | ✅ | ✅ | ❌ |

> 表里的「20ms 能真瞬移」是 0.9.160 **选 `MAX_DT` 时**的数值约束，不是当前每拍行为：
> 只有实际喂给弹簧的步长 ≥ 20ms（例如掉帧后被钳到 33.3ms，或长停顿恢复的兜底帧）
> 时，`animationLength <= dt` 才会短路。正常 125fps 帧约 8ms，20ms 动画会正常走弹簧。
> 当前 `TrailClock` 的正常 N1 分支还可能把步长进一步限到标称帧，见 §2.3。

来源：真上游 `neovide-cursor.js:401` 就是 `Math.min((now-lastT)/1000, 1/30)`；
四条约束的推导与本机实测见
[design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) §五与
[sessions/2026-11-10-shape-golden/REPORT-0.9.160.md](sessions/2026-11-10-shape-golden/REPORT-0.9.160.md)。

### 5.3 0.9.160 的连带事实（历史观察）

- `leadingSnap` 在 0.9.160 下**行为曾改变**：若某一帧的 `dt` 被钳到 33.3ms，
  20ms 的前缘角会被 `animationLength <= dt` 短路成一帧到位。这是用户勾选 + 掉帧
  才会遇到的副作用，不是每拍行为。**当前三路径见 §5.4**；不要把 0.9.160 的单一
  观察当成今天所有路径的结论。
- `crossShapeExperiment` 仍默认关；A-like 路径未改。
- 跨行三档公式仍是 `100/50/0/0`，**不是**真上游的 `100/72/42/22`。这是刻意保留的已知偏差，
  不是遗漏；是否改由后续行为任务单独审批。

### 5.4 `leadingSnap` 当前三路径（2026-11-08 起接线）

`leadingSnap` 是**设备级**开关（`runtimeSwitch=true`），默认关，不跟随动画预设。
当前行为（源码：`CaretAnimator` → `SpringTrail` → `TrailCorner.jump`）：

| 路径 | 开启后的行为 |
|---|---|
| 短跳（同一视觉行打字 / 删除） | 前缘两角（rank 最高的两个）固定 **20ms**；其余角保持原梯度。**没有**「两次输入间隔 < 80ms」的时间门控 |
| 跨行且 `crossShapeExperiment=false` | 对齐度 **> 0.5** 的前缘角固定 **0ms**（瞬时贴合）；其余角走原三档公式 |
| A-like 实验（`crossShapeExperiment=true`） | **不读** `leadingSnap`；前缘仍按 A-like 规则固定 20ms |

- 守门探针：`VLeadingSnap` L-21 / L-22 / L-23。
- 历史：2026-10-31 首次实现，2026-11-01 因实机验收不可行整体回退，**2026-11-08 已重新接线**；
  回退期「勾选不改变观感」的描述是历史，不是现状。

---

## 6. 已证实事实 vs 待验证问题

### 6.1 已证实（2026-11-14 当时基线；不是 2026-12-02 现状）

> 下表是 0.9.160 工程基线时留下的历史快照。**不要拿它判断当前已装版本、探针数或
> 仓库状态**；当前事实以 [STATE.md](STATE.md) 的复核命令与本文头部的 2026-12-02
> 实测规模为准。

| 事实 | 证据 |
|---|---|
| 已装 jar 版本 `0.9.160` | 读 jar 内 `META-INF/plugin.xml` |
| 安装 jar 与分支 `dist/neovide-cursor-0.9.160.jar` 逐字节一致 | 两边 SHA256 相同（备份清单有记录） |
| main 已包含 0.9.160 的两个提交（ff-only，无 merge 提交） | `git log --oneline` |
| `src/main/java` 与 `tools/settings-probe` 相对 0.9.160 基线零 diff | 本轮验证命令（见 REPORT） |
| `core/NeovideConfig.java` 零 diff（D0） | 同上 |
| 探针 127 个 `V*.java` / 142 个 `*.java` / 126 个注册 | 实测命令（2026-11-15） |
| `MAX_DT = 1/30`、焦点吸附已删、`FOCUS_ACTIVE_FRAMES` 保留 | 源码 + 0.9.160 REPORT |
| `TrailCorner` 仍 import `ui.CursorDiag` | `grep` |
| `AnimationPreview` 仍有独立 `assignRanks` | `grep` + 源码注释 |
| C1 帧测量层默认关闭、不改动画/调度/绘制 | `VFrameTelemetry` T-1/T-2/T-12；[FRAME-TELEMETRY.md](FRAME-TELEMETRY.md) |
| 旧 `CursorDiag` 逐帧格式与上限常量未变 | `VFrameTelemetry` T-10b |

### 6.2 待验证（不得写成结论）

| 问题 | 为什么还没结论 | 下一步 |
|---|---|---|
| 真实屏幕呈现帧率是否达到 120/144/165/240 | 现有 `fps=` 是 tick 口径；`paint` 是单次耗时；没有屏幕呈现证据 | 下一轮 UI 绘制调查（见研究计划） |
| "吞字"（S03）是否可复现、是否覆盖未删字符 | 0.9.160 REPORT 明确说实机验收未做；本轮禁止动画改动 | 场景目录 S03 + 后续测量 |
| 跨行不读 `slopeTicks` 是否是用户想要的产品行为 | 这是既有设计，用户已观察但未拍板是否改 | 用户决策，不在本轮 |
| `leadingSnap` 的实际观感 | 2026-11-08 已重新接线；本轮未重做用户实机验收，不能把源码三路径当观感结论 | 用户实机 |
| Gradle 能否构建出等价 jar | 当前 Gradle 属性与平台版本未验证 | 后续构建升级任务，本轮不重打包 |
| 165/240Hz 下 Windows 计时器与 Swing 调度行为 | 未实测 | 下一轮测量 |

> **现状记录（本轮只核源码事实，不裁决）**：当前源码中 `typingSmoothness` 使用
> `floatsGlobal` 工厂（`inPreset=false`），不进入 `PRESET_FIELDS`；`applyAnimPresetFields`
> 不写它，`matchAnimPreset` 也不比较它。`VRegr2` 的 R-5 / R-6 仍为失败，并按现有门禁
> 规则按 **informational** 处理。
>
> [PARAMETER-MAP.md](PARAMETER-MAP.md) §六保留了「输入平滑不参与预设」的历史说明；
> 而 [PROJECT-DECISIONS.md](PROJECT-DECISIONS.md) §六与 `CLAUDE.md` §7.3 仍把相关功能
> 取舍列为**待用户决定**。这两处记录与当前实现的裁决一致性本轮**没有核明**，不能凭
> 当前实现宣布已结案，也不能断言相关探针已过期。
>
> 本轮保持原实现、原断言与原有裁决状态不变，不替用户定夺，也不改决策记录。

---

## 7. 后续抽离顺序（**本轮不执行**）

按工程升级方案的 Phase 3 → Phase 4，顺序固定、每步行为不变、每步跑同一组场景：

1. **先把 `DampedSpring` 的显式输入/输出与 `ShapePolicy` 抽出来**（纯计算，风险最低）。
2. 把 `TrailCorner` 的 `CursorDiag` 依赖移到端口（`animation → telemetry` 单向）。
3. 把分类 / rank / 时长 / 弹簧状态从 `CaretAnimator` 拆出。
4. 让预览与真机共用同一份 rank/策略实现（消除 `AnimationPreview.assignRanks` 副本）。
5. 再把 `CaretAnimator` 缩成协调器；`CaretTrailPanel` 只消费帧快照。
6. 最后拆设置页（按页/按组），不为了"文件短"一次重写 4,600 行。

**出口条件**：不启动 IDE 就能重放完整动画；默认行为逐帧不变；任何差异先停止，不自动批准。

---

## 8. 相关文档

- [CHANGE-CONTRACT.md](CHANGE-CONTRACT.md) —— 每轮任务的权限与停止条件
- [SCENARIOS.md](SCENARIOS.md) —— S01–S08 真实场景目录
- [upstream/SOURCE.md](upstream/SOURCE.md) / [BEHAVIOR.md](upstream/BEHAVIOR.md) / [DEVIATIONS.md](upstream/DEVIATIONS.md)
- [design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md)
- [WORK-DISCIPLINE.md](WORK-DISCIPLINE.md) / [WORKFLOW.md](WORKFLOW.md) / [PARAMETER-MAP.md](PARAMETER-MAP.md)
