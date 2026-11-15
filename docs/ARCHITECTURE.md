# 当前架构（0.9.161 开发基线）

> `@verified 2026-11-15`：本文基于 0.9.161（0.9.160 手感基线 + C1 测量层）的源码核对。
> 实测规模（2026-11-15）：生产代码 **54 个文件 / 27,783 行**（`wc -l`）；探针 **142 个文件 / 40,263 行**，
> 其中 **127 个 `V*.java`、126 个注册进门禁**；本轮目标 jar 内 `<version>0.9.162</version>`。
>
> **本文管"现在真实长什么样"，不管"以后应该长什么样"。** 以后的模块边界见
> [CHANGE-CONTRACT.md](CHANGE-CONTRACT.md)；为什么这样决定见
> [design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md](design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md)。
>
> **行号会漂。** 引用前先按方法名 `grep` 复核；本文的行号只是 2026-11-14 的刻度。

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
| 编辑器创建 | `ui/NeovideCaretManager.java:238` `editorCreated` | 平台 `EditorFactoryListener` 回调 |
| 安装 | 同文件 `:373` `install(Editor)` | 为每个编辑器创建 `CaretAnimator`，存入 `ANIMATORS` |
| 构造 | `ui/CaretAnimator.java:1020` | 绑定编辑器、读取初始配置、注册 `CaretListener` / 焦点 / Inlay 监听 |
| 光标事件 | 同文件 `:1487` `caretAdded` / `:1515` `caretRemoved` / `:1529` `caretPositionChanged` | 只做"有变化"的记账与唤醒，不在事件里直接推物理 |
| 编辑器释放 | `NeovideCaretManager.editorReleased`（`:509`） | 注销 animator |

**EDT 约束**：该插件的类注释与 `VReadAction` 探针确认 —— 平台 252 起，
读取 Editor / Caret / Document 必须在 read action 内。`CaretAnimator` 的读取统一走
`readEditor(...)`（`:2028`，内部是 `ReadAction.compute`）；`refreshTarget` 拆成
`refreshTargetInReadAction()`（`:2106`）与带 `now` 的 `:2116` 版本，包一层 read action，
**原实现体一行未动**，这样"行为不变"可被探针证明。

### 2.2 每帧循环

```
RenderScheduler.loop()                         ui/RenderScheduler.java:281
  ├─ 找最早到期 animator（nextDueNanos）
  ├─ 睡到毫秒下界 + 不足 1ms 用 nanoTime 忙等补齐（A1 精确等待）
  └─ dispatchDue()                             ui/RenderScheduler.java:484
       └─ SwingUtilities.invokeLater(() -> animator.tick())
```

- **活跃档** `ACTIVE_DELAY_MS = 8`（`CaretAnimator.java:125`），实际间隔由
  `targetFps`（默认 125，可选 144）换算成纳秒。
- **空闲档** `IDLE_DELAY_MS = 120`（`:152`）；**失焦档** `IDLE_UNFOCUSED_DELAY_MS = 600`（`:155`）。
- **精确等待只在动画中启用**：静止时粗睡眠，避免常驻自旋。
- `RenderScheduler` 是常驻线程，但 `ANIMATORS` 为空时退出并把 `thread` 置空，
  下次 `register` 重建；循环体整体有 try/catch 自愈（`:438` `handleLoopFailure`）。
- **不要并发跑门禁**：门禁与运行共用编译产物目录，且本项目调度线程对时序敏感。

### 2.3 目标刷新（每 tick 一次）

`CaretAnimator.tick()`（`:1590`）的顺序：

```
now = System.nanoTime()
rawDt = now - lastNanos
dt = physicsStepSeconds(rawDt) = min(rawDt, MAX_DT=1/30)   // :210
recovery = rawDt > 0.1s                                     // RECOVERY_GAP_SECONDS :232
refreshTargetInReadAction(now)                              // :2116
  ├─ 读 Editor / CaretModel / Caret / Document / VisualPosition
  ├─ 算目标中心 (cx, cy)、宽高 (w, h)、charsMoved、视觉行
  ├─ 为每个 SpringTrail 调 setTarget(cx, cy, w, h)
  └─ 变化时：SpringTrail.assignRanks() → TrailCorner.jump(...)
tickStaticCaret() / tickAfterimage() / tickSpring(dt, now)  // :3140
```

**注意**：`refreshTargetInReadAction` 是一个约 860 行的方法，里面同时包含
平台 I/O、目标计算、多光标/块选区/Inlay 分支、诊断输出。**这是当前最大的耦合点**，
也是后续抽离 `platform` 边界的第一对象（见 §8）。

### 2.4 分支与四角时长（`TrailCorner.jump`，`core/TrailCorner.java:310`）

`charsMoved` 的**当前主路径**由 `SpringTrail.semanticCharsMoved(initialized, previousVisualLine, currentVisualLine)`
给出（`SpringTrail.java:151`）：**同一视觉行 → `0`，视觉行变化 → `Integer.MAX_VALUE`**。
`CaretAnimator` 在 `refreshTargetInReadAction` 里按每个 trail 自己的上一帧视觉行调用它
（`CaretAnimator.java:2741`），再 `trail.applyCharsMoved(...)`。
旧版「`getOffset()` 字符差 / 多光标传 -1 走像素兜底」已由 A1（2026-11-06）取代，
只保留在历史注释与兜底分支里，**不是当前主路径**。判据与三条互斥路径：

| 条件 | 分支 | 四角时长 | 读哪些参数 | `resetVelocity` |
|---|---|---|---|---|
| `charsMoved >= 0` 且 `|Δy| ≤ h×0.5` 且 `charsMoved ≤ typingMaxChars` | **短跳**（单行输入/删除） | `rank<2` 或 `leadingSnap=false`：`shortAnimationLength × trailFactors[rank]`；`leadingSnap=true` 且 `rank≥2`：**固定 20ms** | `shortAnimationLength`、`stretchRatioK`、`typingSmoothness`、`slopeTicks`（派生 `trailFactors`）、`leadingSnap` | 恒 `true` |
| 非短跳且 `crossShapeExperiment=false` | **跨行三档**（默认） | `rank>=2 → leading`；`rank==1 → (leading+trailing)/2`；`rank==0 → trailing`；其中 `leading=animationLength×(1-trailSize)`、`trailing=animationLength`；`leadingSnap=true` 且对齐度 >0.5 的角 → **0ms** | `animationLength`、`trailSize`、`leadingSnap`；**不读 `slopeTicks`** | 恒 `true` |
| 非短跳且 `crossShapeExperiment=true` | **A-like 实验**（默认关） | 对齐度（新目标 − 上一目标）>0.5 → **固定 20ms**；否则 `animationLength × A_LIKE_TRAIL_FACTORS[rank]` | `animationLength`；**不读 `trailSize` / `slopeTicks`** | `len > 0.075` 才复位 |

当前快照中的相关取值（**不是出厂默认**；用户备份 XML 里有自定义预设和调过的参数，
完整快照见 [BASELINE-MANIFEST](sessions/2026-11-14-engineering-baseline/BASELINE-MANIFEST.md)）：
`slopeTicks=0` → `deriveTrailFactors(4.5,0,0)` = `[0.86, 0.86, 0.32, 0.32]`；
`trailSize=1.0` → 跨行 `100/50/0/0 ms`；`leadingSnap=false`；`crossShapeExperiment=false`。
`animationLength=0.1` / `shortAnimationLength=0.11` 来自当前自定义预设「基础改长淡入淡出」，
不是"与出厂默认一致"的证据。

**统一模型 vs 多手感（产品方向，禁止误读）**：
物理基础始终是"四角独立弹簧 + 由运动方向分配时长"的同一套模型。
短跳、跨行三档、A-like 是**同一模型上的不同策略**，不是三套互不相干的动画系统。
目标是把这些策略的输入、状态、时间、输出统一到可命名、可配置、可回放的接口上，
**不是取消多形状、也不是只允许一种上游公式**。当前的问题是三条分支各自读不同的参数、
作用域不同，改一处不知道影响哪一层 —— 这是工程问题，不是产品方向问题。

### 2.5 物理推进

```
CaretAnimator.tickSpring(dt, now)          ui/CaretAnimator.java:3140
  └─ SpringTrail.update(dt)                ui/SpringTrail.java
       └─ TrailCorner.update(...)          core/TrailCorner.java:702
            └─ DampedSpring.update(dt)     core/DampedSpring.java:76
```

`DampedSpring.update(dt)` 是闭式解。真正的“已到位”短路在非有限值守卫之后
（`core/DampedSpring.java:96-100`；`:89-93` 先有 NaN/Inf 守卫，命中时 `reset()`）：

```java
if (animationLength <= dt || Math.abs(position) < 0.001) {
    position = 0.0;
    velocity = 0.0;
    return false;
}
```

**这一句是“哪些角会被判定为已到位”的真正阈值**。`dt = min(rawDt, MAX_DT)`，
所以 `MAX_DT` 的取值会直接改变“某个角是一帧瞬移还是走弹簧”。
0.9.160 把 `MAX_DT` 定为 `1/30`（真上游值），详见 §5。

### 2.6 绘制

| 步骤 | 位置 | 事实 |
|---|---|---|
| 几何写入 | `ui/CaretTrailPanel.java:558` `updateCorners` / `:585` `beginQuads` / `:601` `addQuad` | 面板只接收四角坐标，不读弹簧内部 |
| 重绘请求 | `CaretAnimator.repaintRegion`（`:1922`） | 精确重绘包围盒，不是全屏 |
| 绘制 | `CaretTrailPanel.paintComponent`（`:812`） | 先辉光后主体；**绝不画背景矩形**（透明覆盖层） |
| 颜色路径 | 同文件 `buildRgbWashPaint`（`:284`）/ `buildDualTonePaint`（`:381`） | 三条互斥路径：彩虹 / 双拼 / 纯色 |

**绘制层当前不推进物理**，但 `CaretTrailPanel` 内部仍有 `ghosts` 残影与辉光淡出状态，
并直接调用 `CursorDiag.paintTrace` —— 它同时承担"绘制 + 观测"，属于后续 `render` 边界要拆的部分。

### 2.7 调度与恢复

- `recovery` 判据：`rawDt > RECOVERY_GAP_SECONDS(0.1s)`。
- ≤0.1s 的停顿按常规帧推进；>0.1s 且 ≤0.5s 按 8ms 分步；>0.5s 一次性归位。
- `lastNanos` 会在空闲唤醒等路径重置，避免"空闲结束第一帧拿到超大 dt"。
- **已知历史**：`MAX_DT` 在 1/20、1/60、固定步长之间反复过；0.9.160 定在 1/30，
  理由见 [design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) §五与
  [sessions/2026-11-10-shape-golden/REPORT-0.9.160.md](sessions/2026-11-10-shape-golden/REPORT-0.9.160.md)。

### 2.8 诊断链

| 层 | 入口 | 产出 |
|---|---|---|
| 每帧 | `CaretAnimator.traceTick`（`:1291`）→ `CursorDiag.tickTrace`（`CursorDiag.java:1157`） | `[tick]` 行：rawDt / dt / recovery / 可见性 / trail 数 / quad 数 / 耗时 / dispatchLag |
| 分支 | `CaretAnimator.noteBranchDecision`（`:2041`）→ `CursorDiag.branchTrace`（`:1571`） | `[branch]` 行：短跳/跨行判定、rank、时长 |
| 跨行形状 | `TrailCorner` → `CursorDiag.crossShapeTrace`（`:1455`） | `[xshape]` 行：四角逐行、对齐度、是否吸附 |
| 绘制 | `CaretTrailPanel` → `CursorDiag.paintTrace`（`:1252`） | `[paint]` 行：quad 数、`paintComponent` 自身耗时 |
| 汇总 | `CaretAnimator.recordFrameStats`（`:1852`）→ `CursorDiag.frameSummary`（`:690`） | `fps=` 等帧统计 |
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
| 数据 | 每类流预分配 32,768 条；写满或满 120 秒自动停止；停止后由后台线程统计 |
| 输出 | `PathManager.getLogDir()/neovide-cursor-telemetry/`：一份汇总（≤64 KB）+ 一份 tick CSV（行数 ≤ 容量） |
| 边界 | `core/**` 不 import `ui.telemetry`（T-10a）；旧 `CursorDiag` 的逐帧格式与上限常量不动（T-10b） |
| 守门 | `VFrameTelemetry` T-1…T-12（48 条断言），见 [FRAME-TELEMETRY.md](FRAME-TELEMETRY.md) |

**它不能证明屏幕呈现帧率**：屏幕呈现需要 PresentMon / 高速录屏（下一轮 C2）。

### 2.10 C1.1 E01 逐帧取证层（0.9.162）

在 C1 之上增加**默认关闭、只测不改**的 detail 层，复用同一对开停 action：

| 项 | 现状 |
|---|---|
| 生命周期 | 与 C1 同开同关；`FrameTelemetry.start` 创建 `FrameDetailTelemetry` + `TelemetryDetailBuffers`，`stop` 一起摘给后台 |
| 钩子 | `tick()`（rawDt/实际 dt/recovery 分支码/refreshTarget 耗时）、`tickSpring()`（每 trail update 前后四角 + 目标）、`CaretTrailPanel.addQuad` 后的真实 `quads` 槽位、`repaintRegion` 调用前后、`paintComponent` 裁剪区与配对、`clearCorners(reason)`、`caretPositionChanged`、MarkE01 |
| 输出 | `PathManager.getLogDir()/neovide-cursor-telemetry/` 下 6 份 `schema=2` CSV：detail-ticks/trails/quads/repaints/paints/events；schema=1 的 `frames.csv` 14 列不变 |
| 边界 | `core/**` 不 import `ui.telemetry`；`SpringTrail` 只加两个只读包内访问器；不改 update/setTarget/assignRanks；不加设置字段 |
| 离线工具 | `tools/e01-replay/E01Replay.java`：反射调用**生产** `SpringTrail`，输出 recorded-dt / fixed-dt-1/120 / fixed-dt-1/60 / reference；实机输入缺历史时标「部分重放」 |
| 守门 | `VFrameDetailTelemetry` D-1…D-14、`VE01Replay` R-1…R-7 |

**它仍不是屏幕呈现证据**：断带是否可见只能由用户录屏裁决；内部几何/请求记录只用于定位候选层。

---

## 3. 模块边界：现状 vs 目标

目标边界（来自工程升级方案 §2）：`platform` / `animation` / `render` / `settings` / `telemetry`。
**本轮只记录现状，不抽离。**

| 边界 | 目标职责 | 现状 | 差距（已验证） |
|---|---|---|---|
| `platform` | 把 IntelliJ 光标/文档/可见性读成输入快照；处理 EDT / read action | 全在 `CaretAnimator.refreshTargetInReadAction`（约 860 行）里 | 平台 I/O、目标计算、多光标分支、诊断混在一个方法 |
| `animation` | 统一四角状态与弹簧；分类、rank、策略、显式 dt；**不 import IntelliJ/Swing/CursorDiag，不读系统时钟** | `core` 物理纯净；但 `TrailCorner` 直接 import `ui.CursorDiag`（`TrailCorner.java:3`） | `core → ui` 反向依赖；时长策略与诊断耦合 |
| `render` | 消费不可变帧快照，画四边形/辉光；**不推进物理、不改物理状态** | `CaretTrailPanel` 接收四角坐标，但内部有残影/淡出状态与诊断调用 | 残影与淡出属于渲染状态，需与物理状态分离 |
| `settings` | 字段表、持久化、迁移、预设作用域 | `SettingsField` 字段表已集中；`NeovideCursorSettings` 仍承担持久化 + 双向同步 + 迁移 | 模块边界存在，但设置页 4,600+ 行仍混合布局/预览/应用逻辑 |
| `telemetry` | 统一事件 ID、时间戳、帧指标、场景报告；关闭时零行为影响 | `CursorDiag` 仍集中旧日志；新增 `ui/telemetry`（C1：默认关闭、动作开停、定长缓冲、停止后统计/报告），`CaretAnimator`/`CaretTrailPanel` 只加钩子 | 旧诊断调用点仍散落；C1 只覆盖 tick/paint/repaint/caret，不含屏幕呈现 |

**已知最大结构问题**（不是 bug，是后续重构对象）：

1. `CaretAnimator` 3,784 行，同时是平台适配器、调度器、物理推进器、重绘触发器、诊断发射器。
2. `NeovideCursorConfigurable` 4,600+ 行，同时是布局、控件绑定、预设交互、应用/重置、预览协调。
3. `AnimationPreview` **自带一份 `assignRanks` 实现**（`ui/settings/AnimationPreview.java:947`），
   与生产 `SpringTrail.assignRanks()` 是两份独立实现。代码注释已说明这是历史原因
   （当时白名单不允许改 `SpringTrail`），**这正是"预览与真机可能分家"的结构性风险**。
4. `TrailCorner`（core）import `CursorDiag`（ui），导致物理层无法脱离 UI 单独测试/重放。

---

## 4. 设置、预设、预览与真机的关系

### 4.1 六层链路（加字段必须逐层过）

```
① State 字段声明（NeovideCursorSettings.State）
② SettingsField.FIELDS 注册（SettingsField.build()，当前 29 项）
③ State.copyFrom()（NeovideCursorSettings.java:1166）
④ NeovideCursorSettings.loadState()（:115）
⑤ 消费者（CaretAnimator / TrailCorner / CaretTrailPanel / AnimationPreview）
⑥ UI 控件（NeovideCursorConfigurable）
```

另有两条由字段表自动派生的链路：

- `syncStateToConfig()`（`:452`）/ `syncConfigToState()`（`:498`）遍历 `FIELDS`；
- `apply()`（`NeovideCursorConfigurable.java:3603`）的逐字段脏合并、`isModified()`（`:3889`）、
  `reset()`（`:3556`）也由字段表驱动。

**仍然必须手写**：①②③④、⑤⑥，以及预设域的 `CursorPresets.AnimPreset`、
三个内置预设、`applyAnimPresetFields`、`CursorPresetApplier.matchAnimPreset`。

### 4.2 字段归属（当前实测）

| 集合 | 数量 | 含义 |
|---|---:|---|
| `SettingsField.FIELDS` | **29** | 全部可持久化字段（= 9 bools + 1 boolsGlobal + 1 enums + 9 floats + 1 floatsGlobal + 2 hexColors + 5 ints + 1 presetPointer） |
| 其中 `runtimeSwitch=true` | **11** | 设备/环境开关：`enabled`、`trailMode`、`hideNativeCaret`、`alwaysHighFps`、`targetFps`、`diagLogging`、`multiCursorNoGlow`、`leadingSnap`、`crossShapeExperiment`、`cursorWidthPx`、`cursorHeightRatio` |
| `PRESET_FIELDS` | **13** | 自定义动画预设快照；`runtimeSwitch`、`animPresetBase`、两个全局项（`rgbGradient`、`typingSmoothness`）与两个颜色字段不在内 |
| `AnimPreset` / `applyAnimPresetFields` / `matchAnimPreset` | **13**（历史口径，需按代码复核） | 动画观感参数；与 `PRESET_FIELDS` 不是同一集合，详见 [PARAMETER-MAP.md](PARAMETER-MAP.md) |

> **注意**：`CLAUDE.md` §7.0 已按 2026-11-14 实测更新为 **29 项**（上面的分解）。
> `install.ps1` 的静态说明仍写 28，结构指纹可能随之漂移；本轮按 PROMPT 不改安装脚本，
> 只在 REPORT 记录该漂移，交由后续任务处理。

### 4.3 预览与真机

- **同源部分**：`AnimationPreview` 直接构造生产 `TrailCorner`（`AnimationPreview.java:393`），
  参数由 `NeovideCursorConfigurable.pushStyleTo`（`:917`）推送。
- **不同源部分**：预览的 rank 排序是独立实现（`:947`），不是调用生产
  `SpringTrail.assignRanks()`。因此"预览看起来一样"不能证明真机路径一致；
  任何 rank/平局/排序改动都必须同时核对两边。
- **守护探针**：`VPreviewParity` 等探针覆盖部分参数推送，但**不覆盖 rank 两份实现的一致性**。
  这是下一阶段（Phase 3）要把 rank 抽到 `core` 共用接口的直接理由。

---

## 5. `MAX_DT` 的职责与 0.9.160 的事实

### 5.1 它是什么

`MAX_DT = 1.0 / 30`（`CaretAnimator.java:192`）。
`physicsStepSeconds(rawDt)`（`:210`）返回 `min(rawDt, MAX_DT)`；`tick()` 用它推进弹簧。
`DampedSpring.update()` 的首句 `animationLength <= dt` 决定该角是否**一帧归零**。
所以 `MAX_DT` 不是"帧率上限"，而是**"多长的动画会被判定为已到位"的阈值**。

### 5.2 为什么是 1/30（已核实的四个数值约束）

| 约束 | 1/20=50ms | **1/30=33.3ms** | 1/60=16.67ms |
|---|---|---|---|
| 正常帧 15.6ms 不被钳 | ✅ | ✅ | ✅（勉强） |
| 掉一帧 31.2ms 不被钳 | ✅ | ✅ | ❌ 每帧落后 14.5ms |
| 跨行 rank1=50ms 不被一帧吞 | ❌ 恰好相等 | ✅ | ✅ |
| `leadingSnap` 的 20ms 能真瞬移 | ✅ | ✅ | ❌ |

来源：真上游 `neovide-cursor.js:401` 就是 `Math.min((now-lastT)/1000, 1/30)`；
四条约束的推导与本机实测见
[design/UPSTREAM-TRUTH-VS-1.0.1.md](design/UPSTREAM-TRUTH-VS-1.0.1.md) §五与
[sessions/2026-11-10-shape-golden/REPORT-0.9.160.md](sessions/2026-11-10-shape-golden/REPORT-0.9.160.md)。

### 5.3 0.9.160 的连带事实（用户需要知道）

- `leadingSnap` 在 0.9.160 下**行为已改变**：20ms ≤ 33.3ms，勾选后前缘会真正一帧瞬移。
  这是用户自己勾选才会体验到的副作用，不是本轮代码改动的目标。
- `crossShapeExperiment` 仍默认关；A-like 路径未改。
- 跨行三档公式仍是 `100/50/0/0`，**不是**真上游的 `100/72/42/22`。这是刻意保留的已知偏差，
  不是遗漏；是否改由后续行为任务单独审批。

---

## 6. 已证实事实 vs 待验证问题

### 6.1 已证实（2026-11-14 本轮）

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
| `leadingSnap` 在 1/30 下的实际观感 | 行为随 MAX_DT 改变，但用户未在 0.9.160 下重新验收该开关 | 用户实机 |
| `typingSmoothness` 是否应进 match / 派生副本 | `VRegr2` R-5/R-6 是 informational 的真缺口 | 单独功能决策 |
| Gradle 能否构建出等价 jar | 当前 Gradle 属性与平台版本未验证 | 后续构建升级任务，本轮不重打包 |
| 165/240Hz 下 Windows 计时器与 Swing 调度行为 | 未实测 | 下一轮测量 |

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
