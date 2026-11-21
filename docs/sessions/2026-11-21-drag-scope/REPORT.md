# REPORT · 2026-11-21 · 阶段 D：N1/N2 收窄到「文档行数变化」的跨行跳变

> 状态：**实现 + 最终门禁 run7 + 6 审 + 修复增量复审 + 逐位重放 + 0.9.167 安装已完成；实机验收待用户执行**
> 分支：`fix/nominal-step`　基线：0.9.165 = 4165088（正文不写 hash，见 `git log`）
> 版本：**0.9.167**（试装号；未 push、未合并 main）
> PROMPT：`docs/sessions/2026-11-21-drag-scope/PROMPT.md`
> 上一轮：`docs/sessions/2026-11-21-nominal-step/REPORT.md`（0.9.166，N1/N2 实现与实机验收）

---

## 0. 结论（先看这里）

1. **判据已收窄**：N1 / N2 只在「跨行跳变那一刻**文档逻辑行数发生变化**」时启用；判据来源是
   `Document.getLineCount()`，由 `Document.getModificationStamp()` 门控（纯移动帧零额外调用），
   在既有 read action 内读取，每个 animator（每个编辑器）一份状态。
   **没有使用时间阈值、按键间隔或 `charsMoved` 数值范围。**（`逐位重放` + `探针`）
2. **拖选 / 方向键 / 点击恢复 0.9.165 逐位行为**：离线重放 6 个窗口
   （3 段拖选 + 2 次方向键 + 1 次越界滚动）与 0.9.165（4165088 源码副本）**逐位一致，0.000 px**，
   tick 与 paint 两侧都比对；R1 / R2 / R3 / R4 原样保留。（`逐位重放` / 理想化重放）
   **证据范围**：3 段拖选与越界窗口含真实跳变；2 个方向键窗口的录制里 `jumpTick=null`
   （全程无目标变化），只验证「无跳变路径」；**点击没有录制窗口**，其跨行路径由
   `VDragScope` E-4/E-6（跨视觉行、文档未改）覆盖，不是重放实测。
3. **Enter / Backspace 不退化**：用 `git archive 5e6bd2e` 导出 0.9.166 源码、同一驱动重放，
   8 个 Enter/Backspace 窗口与 0.9.166 的输出 **逐位一致（0.000 px）**；0.9.166 的实机数据
   （每拍最大位移 / 跳变距离 0.203 → 0.293，对比 0.9.165 的 0.632）因此仍然成立。
   （`逐位重放` / 理想化重放 + 上一轮 `实机直接`）
4. **守门**：新增 `VDragScope` **64 条**断言（判据状态机 / TrailClock gate 行为 /
   端到端驱动真实 `CaretAnimator` / 源码接线，含 static 字段守门、慢路径纯移动零读取、
   R4 gate=false），`VNominalStep` 21/21、`VFirstFrameClock` 45/45、
   `VDocCheck` 4/4；变异 M1–M16 逐条变红并已还原。D0 零 diff。（`探针` / `门禁`）
5. **已知边界（定义的一部分，不是缺陷）**：粘贴多行、自动缩进、补全插入/删除行等同样会改变行数，
   因此也会启用 N1 / N2；两帧之间净行数不变（如快速 Enter+Backspace）不算变化。
   同一 tick 内既有行数变化又有其它跨行跳变时，所有跳变都会启用。详见 §1.6。
6. **已安装 0.9.167（2026-11-21 13:51）；实机验收待用户执行**（Enter×4 + Backspace×3；鼠标拖选上下来回）。

---

## 1. 根因与判据设计

### 1.1 上一轮留下了什么

0.9.166 的 N1（每拍最多一个标称帧、超出丢弃不补）与 N2（paint 外推同一上限）对所有
**跨行**跳变生效。Enter/Backspace 被修好（实机 0.203 → 0.293，跳距比例约减半），
但拖选、方向键、点击也走同一条限速：用户实机看到拖选绘制面积增大
（`repaint.request.area` p99 7,623 → 57,236、max 2.08M → 5.29M）。

### 1.2 为什么用「文档行数」

Enter / Backspace 的可测事实：它们在插入 / 删除换行时**必然改变文档逻辑行数**；
拖选、方向键、点击、滚动只移动光标，**不改变行数**。这是观测，不是猜测：

- 不用时间阈值：卡顿多久与「是不是 Enter」无关（0.9.166 已证明墙钟 33.9/24.0/19.8 ms 与
  每拍位移无关）；
- 不用按键标识：我们拿不到平台的「哪个键」；
- 不用 `charsMoved`：它是「视觉行是否变化」的判据，拖选/方向键同样会变。

### 1.3 读在哪、怎么避免误判

```
refreshTargetInReadAction(now)            ← 每 tick 一次，整体在 readEditor（read action）内
  ├─ stamp = editor.getDocument().getModificationStamp()     ← 本来就有，每帧一次
  ├─ 快速路径命中 → return false（此时 stamp 不可能变）
  └─ if (docLineGate.stampChanged(stamp))                    ← 只有文档真的改过
         docLineGate.observe(stamp, editor.getDocument().getLineCount())
```

- `getLineCount()` 只在 **stamp 变化** 时读 —— 拖选 / 方向键 / 点击是纯移动帧，零额外调用
  （探针 E-12 断言快速路径读数不增加）。
- `getLineCount()` 是 O(1)，且不在 P0-5 的昂贵调用名单（名单只管 `getOffset` /
  `visualPositionToXY` / `offsetToXY`）；`getModificationStamp()` 本来每帧就读。
- 读取发生在既有 read action 内（探针 E-13 断言 `getLineCount` 的每一次读都在 read action 内）。
- **每个 animator（每个编辑器）一份 `DocLineGate`**：多光标共享同一文档；多编辑器各读各的
  文档。**实例字段由探针 W-6 守门**（static 会让多编辑器互相污染）；G-7 只证明
  `DocLineGate` 类本身按实例保存状态，不能单独作为生产接线的证据。
- 判据结果按 tick 求值：`beginTick()` 在每个 tick 的入口清空（探针 G-6 / E-14）。

### 1.4 时钟侧怎么改

`TrailClock` 新增 `capDt`：**0 = 本次动画不启用 N1 / N2**。

- `onJump(clocked, n1CapEnabled, ...)`：`capDt = n1CapEnabled ? nominalDt : 0.0`；
  **R1 不变**（`min(providedDt, nominalDt)`，0.9.165 原样）；
- `stepCap(maxDt)`：`capDt > 0 ? min(capDt, maxDt) : maxDt`；
- `tickDt` / `paintDelta` 只透过 `stepCap` 受影响 —— 于是 gate=false 时二者与 0.9.165 **逐位相同**；
- `clocked`（是否进首帧时钟）仍是 `cross && !recovery`：**R2 / R3 / R4 对拖选照常生效**，
  只有 N1 / N2 的上限被关掉。这一点由 D-5（R2 暂停）、D-6（墙钟差而非 providedDt）、
  D-4（paint 上限 MAX_DT）分别守门。

### 1.5 recheck 纠正帧（平台布局晚一帧）

`BUG-016-2` 的机制：文档改过的那一帧如果平台仍返回旧像素，下一帧会进 recheck 再读一次。
那是**同一个跳变**的第二次 `setTarget`，文档不会再改一次 —— 若按「本 tick 行数没变」处理，
Enter 动画会被腰斩回 0.9.165 的中段大步。因此：

```
n1Gate = 本 tick 行数变化 || (上一 tick 变化过 && 本 tick 是「视觉位置/戳都没变」的纠正帧)
```

**纠正帧的判定**：在 `markAt` 之前 `trail.isAt(cvp.line, cvp.column, stamp)` 为 true。

- 平台布局晚一帧、目标点被纠正（视觉位置没变）→ 继承 N1/N2；
- Enter 后下一 tick 用户按了方向键 / 拖选 / 点击（视觉位置变了）→ **新跳变，不继承**。

只继承一个 tick，与 recheck 自身的生命周期一致。探针 E-11 用 `forceResync` + 同一视觉位置
验证纠正帧继承；E-14 复刻生产 `tick()` 的 recheck 搬运并制造「视觉位置变了的新跳变」，
断言 `capDt = 0`。**没有这条收窄时，Enter 后一个标称帧内的拖选会被误限速一个动画** ——
这是审查 HIGH-1，已修。

**发现的既有事实（不在本轮修）**：单光标下顶层快速路径 `cameraTrail.isAt(vp, stamp)` 会先把
recheck 帧吞掉（vp/stamp 都没变 → 在逐 trail 的 recheck 判据之前就早退）。所以纠正帧继承
只在「本帧本来就要走慢路径」时生效（forceResync / 字号 / inlay / 多光标等）。
`tick()` 里 `recheckNextFrame → recheckThisFrame` 的搬运由 W-5 守门；探针的端到端夹具
手动复刻该搬运（不驱动真实 `tick()`，避免调度与时间不确定性）。

### 1.6 判据的已知边界（定义的一部分）

- **会启用 N1/N2 的**：Enter、Backspace 合并行、粘贴多行、自动缩进、补全插入/删除行、
  撤销/重做改变行数 —— 共同点都是「跳变那一刻文档行数变了」。
- **不会启用的**：鼠标拖选、方向键、点击、滚动、软换行（视觉行变但逻辑行数不变）。
- **两帧之间多次修改只看净行数**：例如同一 tick 内 Enter + Backspace 净行数不变 → 不算变化。
  正常按键节奏下一次修改落在一个 tick 里。
- **IME 组合态跳过慢路径时**：`observe` 在 IME 判据之前，行数仍被观察；但该帧在
  `markAt` / recheck 登记之前就 `return`，于是下一 tick 的跳变没有继承，这一次跳变会按
  0.9.165 处理（漏启用，不是误启用）。
- **多光标**：同一编辑器的所有光标共享判据；一次多光标 Enter 会让全部跳变启用 N1/N2。
- **同一 tick 内既有文档行数变化、又有其它跨行跳变**：判据是按 tick / 按编辑器求值的，
  不按键区分 —— 这一帧的所有跨行跳变都会启用 N1/N2。现实中一个 tick 只承载一次用户操作，
  这是定义的一部分。

---

## 2. 改动清单

> 表头口径：本分支相对 0.9.165（4165088）**已包含上一轮 N1/N2**；下表列出本轮阶段 D 新增/修改。
> 状态数字的旧值按 4165088 实测（130 个 `V*.java` / 145 个 `*.java` / 42,253 行 / 129 注册）。

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `src/.../ui/TrailClock.java` | 新增 `DocLineGate`（stamp/行数状态机 + `skip` + `n1Gate` 纯函数）；`nominalDt` 字段改名 `capDt` 并允许 0=不启用；`onJump` 新增 `n1CapEnabled` 参数；`stepCap` 文档写明 0 的语义；类注释新增「阶段 D」 | 判据与 N1/N2 的执行规则放在同一个类；0 = 退回 0.9.165，与 `deactivate()` 共用一支 |
| `src/.../ui/SpringTrail.java` | `updateClocked` 新增第 6 参 `docLinesChanged`；保留 5 参重载（= gate 恒 true，只给探针/离线重放） | 生产调用点显式传判据；`VPaintedTelemetry` / `CrossShapeDiff` / `TimelineReplay` 的 5 参反射不破（它们固定 0.9.166 语义） |
| `src/.../ui/CaretAnimator.java` | 新增 `docLineGate` / `lastTickDocLinesChanged` / `recheckCorrectionThisFrame` / `docLineReadWarned`；`refreshTargetInReadAction` 每 tick 清空并按 stamp 门控读 `getLineCount()`；`tickSpring` 计算 `n1Gate`（只继承「视觉位置/戳未变」的纠正帧）并传给 `updateClocked`；失败时 `skip(stamp)` + 一次 warn | 判据计算与传参；不触碰调度、R1–R4、重绘区 |
| `src/.../ui/FirstFrameClockProbe.java` | 新增 `clockedTickGated`、`DocLineGate` 转发、`docLineN1Gate`、`setLeadingSnap`；`clockedTick` 明示「gate 恒 true」 | 探针只转发生产方法；端到端夹具需要复制生产 trail 的开关 |
| `tools/settings-probe/VDragScope.java` | **新增探针（64 条）**：G 判据状态机 / D TrailClock gate 行为（含 R4 gate=false）/ E 端到端真实 `CaretAnimator` / W 源码接线（含 static 字段、5 参调用、recheck 搬运） | 四层覆盖；变异 M1–M16 逐条验证 |
| `tools/settings-probe/VNominalStep.java` | N1-g 的源码正则跟随新调用形状；第 6 参改为通配（`gate 必须传下去` 由 VDragScope W-3 专守） | **契约变更，非缺陷**：断言目的（标称帧来源）不变 |
| `tools/settings-probe/build-v-probes.ps1` | `$mains` 追加 `'VDragScope'`；PASS/FAIL 统计正则 `^\s+` → `^\s*`（行首无空格的探针也能正确计数并回显失败） | 不登记 = 从不运行；失败详情不再被吞 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 探针计数 130→132、文件 145→147、行数 42,253→44,119、注册 129→131；源码 29,631；CLAUDE.md 版本块补 0.9.167 阶段 D 记录；头部「最后更新」 | `VDocCheck` D-2 要求与磁盘实测一致；状态块是唯一真值 |
| `docs/sessions/2026-11-21-drag-scope/REPORT.md` | 本文件 | 交付 |

**未改动**：`core/NeovideConfig.java`（D0）、任何设置项 / UI 控件、调度、重绘区、R1–R4 的算式、
`install.ps1` / `offline-build.ps1`、其它工作树。

---

## 3. 探针与变异记录

### 3.1 新增 `VDragScope`（64 条，全绿）

| 组 | 断言 | 抓什么 |
|---|---|---|
| G-1..G-8 | 判据状态机 | 首次读数只建基线；同一 stamp 直接 observe 两次保持 false；Enter(+1) true；行内打字 false；Backspace(−1) true（证明基线更新）；`beginTick` 清零；多编辑器隔离；新 gate 不把既有文档当成「变化」 |
| G-9..G-12 | `n1Gate` 纯函数 | 本 tick 变化 → true；上一 tick 变化 + 纠正帧 → true；上一 tick 变化但非纠正帧 → false；都未变化 → false |
| D-1 / D-1' | gate=true 的 tick | 25ms 墙钟仍只推进一个标称帧；≠ 24.7ms |
| D-2 / D-3 / D-3' | gate=false 的 tick | **R1 仍 = min(providedDt, 标称帧)**；第二拍按墙钟差 24.7ms；≠ N1 |
| D-4 / D-4' | gate=false 的 paint | 外推 25ms 原样使用（上限 MAX_DT）；≠ 标称帧 |
| D-5 / D-6 | R2 / R3 保留 | 首次完整 paint 前 tick 推进 0；步长来自墙钟差 1ms（不是 providedDt 21ms，证明没有绕过时钟） |
| D-7 | 短跳 | 与 gate 无关，逐位等价 `update(dt)`，时钟不激活 |
| D-8 | 上限刷新 | Enter(gate=true) 后紧跟拖选(gate=false)：拖选第二拍 20ms，不被上一次的上限泄漏 |
| D-9 | gate=true 的 paint | N2 上限仍是标称帧 |
| **D-10** | **gate=false 的 R4** | 不完整裁剪区必须回退上一次完整几何（不撕裂） |
| E-1..E-3 | 端到端 Enter | 真实 `CaretAnimator`：判据 true；`capDt` = 标称帧；第二拍几何 = gate=true 参照且 ≠ gate=false；**E-3a 夹具自检 refN1≠refLegacy** |
| E-4..E-6 | 端到端拖选 | 判据 false；`capDt` = 0；第二拍几何 = gate=false 参照且 ≠ N1；**E-4b 慢路径纯移动帧不读 `getLineCount`** |
| E-7..E-8 | 端到端 Backspace | 行数 −1 → 判据 true；`capDt` = 标称帧 |
| E-9..E-11 | recheck | 布局晚一帧时第一帧无跳变；纠正帧产生跳变；继承判据（`capDt` = 标称帧） |
| E-12..E-13 | 开销 / 线程 | 快速路径不读 `getLineCount`；**E-12b 慢路径但 stamp 未变也不读**；每次读都在 read action 内（**E-13b Enter 改动后的读**） |
| **E-14** | 新跳变不继承 | 复刻生产的 recheck 搬运后，Enter 后一 tick 的**新**跨行跳变（视觉位置变了）`capDt` = 0 |
| E-15 / E-15a / E-15b | 行数来源 | 软换行（stamp+1、逻辑行数不变、视觉行 +1）判据 false、确实跳变、`capDt` = 0 |
| W-1..W-4 | 源码接线 | 行数来源是 `getDocument().getLineCount()` 且由 stamp 门控；`beginTick` 在快速路径之前；生产调用点传 `n1Gate`；判据块无时间阈值 |
| **W-5..W-8** | **接线守卫** | recheck 搬运存在（行首锚定）；判据状态是**非 static** 实例字段（4 个字段）；CaretAnimator 的 tick 调用点无 5 参 `updateClocked(`；纠正集每 tick 清零且在 `refreshTarget` 之前 |
| **复审补充** | **G-13/G-14、E-4a/E-5a、E-12b-0、E-13b、E-14a/b/c、D-10a** | `skip` 后 stamp 推进 + 基线失效；慢路径/跳变/时钟激活的正控；失败路径的下一次读取只重建基线 |

端到端桩（E 组）的写法与 `VReadAction` 相同：动态代理实现 Editor / CaretModel / Caret /
Document / SelectionModel / InlayModel，算法全部走生产类，桩只返回可变状态。**不复刻算法**
（CLAUDE.md 陷阱 3）。

### 3.2 变异测试（副本上改坏 → 探针红 → 已还原）

命令：`pwsh -File .scratch/drag-scope/mutate.ps1`（只在 `.scratch` 副本上替换；变体根带
`CLAUDE.md`，`-Dneovide.repo` 指向变体，因此 W 组 / N1-g 读到的是**变异后的**源码）。
**最终日志：`.scratch/drag-scope/mutations-final2.log`**（旧 `mutations.log` / `mutations-final.log`
是修正替换串与源码路径之前的运行，已被取代）。

| # | 改坏方式 | 变红的断言（节选） |
|---|---|---|
| M1 | gate 恒真（忽略判据） | D-3 / D-4 / D-8 / E-3 / E-5 / E-6 / E-14 / E-15b |
| M2 | gate 恒假（N1/N2 永不启用） | D-1 / D-9 / D-8 / E-2 / E-3 / E-6 / E-8 / E-11；**VNominalStep N1-a / N1-a2 / N1-b / N1-b2 / N2-c1 / N2-c2'** |
| M3 | 行数来源换成视觉行号 `vp.line` | E-13 / **E-13b** / **E-15 / E-15b**（软换行误启用）+ W-1（源码守卫，变体源码） |
| M4 | `observe` 忘记更新 `lastLineCount` | G-3 / G-5 / G-7 / E-1 / E-2 / E-3 / E-7 / E-8 / E-11 |
| M5 | 跳变时只在启用时写上限（不清零） | D-8 / E-14 |
| M6 | 漏掉每 tick `beginTick` | E-14 + W-2（源码守卫） |
| M7 | 去掉 recheck 纠正帧继承 | G-10 / E-11 |
| M8 | 生产调用点把 gate 写死为 true | E-5 / E-6 / E-14 / E-15b + W-3（源码守卫） |
| M9 | 继承条件放宽回「只要在 recheck 集合里」（HIGH-1 回归） | **E-14** |
| M10 | 上一 tick 判据不保存 | E-11 |
| M11 | 判据状态改成 `static` | **W-6** |
| M12 | `stampChanged` 恒真（纯移动帧也读行数） | **E-4b / E-12b** |
| M13 | 删掉 R4 回退 | **D-10** |
| M14 | `n1Gate` 纯函数恒真 | G-11 / G-12 / E-5 / E-6 / E-14 / E-15b |
| **M15** | 读取失败后保留旧行数基线（`skip` 不失效基线） | **G-14** |
| **M16** | 漏掉纠正帧集合的每 tick 清零 | **W-8** |

> 首轮 M4/M6 的替换串与实际换行不符（INVALID），修正后重跑；M3 首轮只被 E-13 抓到，
> 补 E-15 软换行场景后行为层也能抓到；M9–M14 是审查后补的变异（static、stamp 门控、R4、
> 纯函数恒真、继承放宽、上一 tick 不保存）。

---

## 4. 门禁原文

命令（本工作树，带 `-Repo`，不并发）：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 `
     -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479
```

**最终一次（gate-run7，复审修复后的最终树 / VDragScope 64 条）：**

```
V-PROBES RESULT: ALL PASS
VDragScope       exit=0  PASS=64  FAIL=0
VDocCheck        exit=0  PASS=4   FAIL=0
VNominalStep     exit=0  PASS=21  FAIL=0
VFirstFrameClock exit=0  PASS=45  FAIL=0
VPaintedTelemetry exit=0 PASS=25  FAIL=0
VSleep           exit=0  PASS=4   FAIL=0
VSleep2          exit=0  PASS=3   FAIL=0
VRegr2           exit=1  PASS=13  FAIL=2   （informational，R-5/R-6 既有功能缺口，本轮未动）
```

原始日志：`.scratch/drag-scope/gate-run7.log`。

**过程记录（不隐藏任何红）：**

- `gate-run2`（VDragScope 41 条）：`ALL PASS`，`VSleep` / `VSleep2` 绿。
- `gate-run3`（44 条）：`ALL PASS`，`VDocCheck 4/4`、`VNominalStep 21`、`VFirstFrameClock 45`、
  `VPaintedTelemetry 25`。
- `gate-run5`（44 条，与 6 个审查代理并发）：`V-PROBES RESULT: FAILED（2 个探针未通过）`，
  失败项仅为 `VSleep` / `VSleep2`（sleep/Timer 计时被并发负载拉长，AC-5 允许的环境敏感红），
  其余全绿。之后用最终代码、无并发重跑 run6。
- `gate-run6`（54 条）：`ALL PASS`；之后修复增量复审又补了 10 条断言（64 条），
  用最终树重跑 run7（本块）。

`VRegr2` 为 informational（13 pass / 2 fail，R-5/R-6 是既有功能缺口，本轮未动）。

D0：

```
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
D0_EXIT=0
```

---

## 5. 拖选逐位重放证据

### 5.1 方法

- **改前（0.9.165）**：`git archive 4165088 src/main/java` 导出到 `.scratch/drag-scope/before`，
  用阶段 D 版 `FirstPaintReplay` 编译；0.9.165 没有 6 参 `updateClocked`，驱动自动退回 5 参。
- **改后（本工作树）**：Enter / Backspace 窗口 `--gate true`，拖选 / 方向键 / 越界
  `--gate false`。
- **Enter 基线（0.9.166）**：`git archive 5e6bd2e src/main/java` 导出到
  `.scratch/drag-scope/prev016`，同一驱动重放 8 个 Enter 窗口（0.9.166 只有 5 参，
  gate 恒开）。**这是独立快照，不是上一轮 stage 产物，也不是 after 的副本。**
- **这是理想化重放**：驱动不知道文档，gate 按窗口标注，不是生产判据算出来的；
  生产判据本身由 `VDragScope` 的 E 组端到端断言守门。
- 输入：`.scratch/nominal-step/replay/stage/inputs` 的同一份录制（7 次 Enter/Backspace +
  R1 + 3 段拖选 + 2 次方向键 + 1 次越界）。
- 比较：逐行比对 `kind / seq / full` 与 8 个几何坐标（tick 与 paint 两侧），`Double` 逐位；
  NaN 视为不一致。
- 命令：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File .scratch/drag-scope/replay/make-016-baseline.ps1
pwsh -NoProfile -ExecutionPolicy Bypass -File .scratch/drag-scope/replay/run-compare.ps1 -Tag run4
```

  输出在 `.scratch/drag-scope/replay/runs/{run4,prev016}/`。

### 5.2 结果

| 窗口 | 行数 | 改前 vs 改后最大差 | 结论 |
|---|---:|---:|---|
| drag-887-901 | 152 | 0.000 | 逐位一致 |
| drag-1032-1047 | 236 | 0.000 | 逐位一致 |
| drag-1197-1210 | 172 | 0.000 | 逐位一致 |
| arrow-1-110 | 970 | 0.000 | 逐位一致（**该窗口无跳变**） |
| arrow-2-222 | 1179 | 0.000 | 逐位一致（**该窗口无跳变**） |
| outview-217-222 | 251 | 0.000 | 逐位一致 |
| enter-1250 / 2897 / 4370 / 6027 / 7379 / 9516 / 11277 / R1-enter-313 | 93–104 各 | **0.000（与 0.9.166 独立快照对比）** | 逐位一致 |

- 拖选 / 方向键 / 越界：**6 / 6 窗口与 0.9.165 逐位一致（0.000 px）**。
  **注意范围**：两个 arrow 窗口的录制 `jumpTick=null`（全程无目标变化），只证明
  「无跳变路径」；点击没有录制窗口，其跨行路径由 E-4/E-6 覆盖。
- Enter / Backspace：**8 / 8 窗口与 `git archive 5e6bd2e`（0.9.166）独立重放逐位一致
  （0.000 px）**。
- 因此 0.9.166 的实机指标（Enter 每拍最大位移 / 跳变距离 0.203 → 0.293）在本轮**原样成立**。

### 5.3 Enter 每角最大单步（`理想化重放`，与上一轮同一口径）

`per-corner-steps.mjs` 对 `runs/run1/{before,after}` 统计（相邻 tick 四角欧氏距离的最大值）：

| 事件 | 0.9.165（before）TL/TR/BR/BL | 本轮（after）TL/TR/BR/BL |
|---|---|---|
| enter-1250 | 293.456 / 123.472 / 160.872 / 293.456 | **136.342 / 28.464 / 39.267 / 136.342** |
| enter-2897 | 109.416 / 309.410 / 309.410 / 79.810 | **39.490 / 136.342 / 136.342 / 28.409** |
| enter-4370 | 213.768 / 32.292 / 50.847 / 213.768 | **136.342 / 28.379 / 38.263 / 136.342** |
| enter-6027 | 92.962 / 282.855 / 282.855 / 66.138 | **39.483 / 136.342 / 136.342 / 28.388** |
| enter-7379 | 292.963 / 70.727 / 97.748 / 292.963 | **136.342 / 28.337 / 38.675 / 136.342** |
| enter-9516 | 103.775 / 303.495 / 303.495 / 71.387 | **38.675 / 136.342 / 136.342 / 28.390** |
| enter-11277 | 201.771 / 31.067 / 48.533 / 201.771 | **136.342 / 28.396 / 39.491 / 136.342** |
| R1-enter-313 | 199.401 / 90.852 / 108.877 / 199.401 | **127.506 / 26.545 / 36.169 / 127.506** |

与上一轮 0.9.166 REPORT §5.1 的数字逐位相同（`逐位重放`）。`n1_delay_ms_est` 列是窗口值
（R1 = 45.321），上一轮的完整流口径是 56.538 —— **不要与完整流数字混用**。

---

## 6. 审查代理（6 个只读，禁止子代理）

6 个只读代理并行审查**本工作树全部改动**（不是只审本轮 diff）。按各代理自己的分级合计：
**CRITICAL 0 / HIGH 6 / MEDIUM 27 / LOW 31**。6 条 HIGH 去重后是 **2 类**：
(a) recheck 继承的生效面 + E-14 假通过（#1/#3，已修）；
(b) 证据链落后于最终代码 / 变异日志首轮 INVALID（#4/#5，已用最终代码重跑门禁与变异）。
MEDIUM/LOW 逐条处置如下。

| # | 视角 | 结论摘要 | 处置 |
|---|---|---|---|
| 1 | 判据正确性 / 假阳性 | **H-1**：recheck 继承的实际生效面是「行数变化后下一 tick 的任何新跳变」；E-14 没做生产 recheck 搬运，是假通过。M-1：IME 机制写反。M-2：8/8 证据不可复现。M-3：文档数字。 | **H-1 已修**：继承只认「视觉位置/戳未变」的纠正帧（`recheckCorrectionThisFrame` + `trail.isAt` 前置判定）；E-14 改为复刻搬运 + 制造新跳变；新增变异 M9 证明回退会红。M-1/M-3 已改文档；M-2 用 `git archive 5e6bd2e` 独立重放 8/8。 |
| 2 | 拖选 / 方向键逐位一致 | **0 C/H**；M1 重放脚本的 Enter 对比不可复现；M2 两个 arrow 窗口无跳变、点击无窗口；M3/E-14 假通过；M4 文档数字。 | M1 已修（脚本新增 `-EnterBaseline`，一条命令复现 6/6 + 8/8）；M2 已在 §0/§5.2 披露范围；M3 同 H-1 已修；M4 已重测。L1 NaN、L2 `-cur` 副本、L3 IME、L4 基线出处全部处理。 |
| 3 | Enter / Backspace 回归 | **0 C/H**；MEDIUM-1 与 #1 H-1 同根；LOW-2 文档数字；LOW-3 脚本命令与结论相反；LOW-4 W-2 位置不敏感；LOW-5 5 参消费方清单不全。 | H-1 已修；LOW-2/3 已修；W-2 改为「`beginTick` 必须在快速路径之前」；5 参消费方写进 SpringTrail javadoc + W-7。 |
| 4 | 探针与变异充分性 | **H1** 判据状态改 static 无人抓；**H2** 文档数字；**H3** 门禁/变异跑在最终探针之前。M1 慢路径零读取没测；M2 R4 gate=false 没测；M3 recheck 搬运复刻；M4 参照同源；M5 N1-g 绑死参数名；M6 5 参重载；M7 变异缺口；M8 门禁表格吞失败。 | H1 已修（W-6 反射断言非 static）；H2 已重测（64 条 / 44,119 / 29,631）；H3 用最终代码重跑门禁与 14 组变异。M1→E-4b；M2→D-10；M3→W-5；M4→E-3a + 显式 pin 时长；M5→正则通配；M6→javadoc + W-7；M7→M9–M14；M8→`^\s*` 修正。 |
| 5 | 门禁 / 文档 / 证据一致性 | **H1** 变异日志首轮 M4/M6 INVALID；**H2** 报告引用的门禁早于最终代码，gate-run5 是 FAILED（仅 VSleep 系）。M1 41→实际；M2 行数；M3 未跟踪文件必须提交；M4 INDEX 未登记；M5「点击」无窗口；M6 头部日期。 | H1 用最终代码重跑并重写 `mutations-final2.log`；H2 用最终代码重跑门禁并把 RESULT 原文写进 §4（VSleep 系若红按 AC-5 标注）。M1/M2 已重测；M3 提交时逐文件 `git add`；M4 见 §8.2 交接；M5 已改口径；M6 已更新日期/已装状态。 |
| 6 | 全局风险 / 既有边界 | **0 C/H**；M-1 41→54；M-2 门禁占位符；M-3 `getLineCount` 失败每帧重试；M-4 tick 级判据边界；M-5 recheck 搬运无守门；L1/L2 注释；L3 IME；L4 ARCHITECTURE 行号漂移（既有）；L5 INDEX；L6 必须 `-BaseJar`；L7 变异脚本 repo 指向；L8 源码守卫可被注释满足；L9 E-12 弱；L10 布局晚 >1 tick；L11 工具 README。 | M-1/M-2 已修；M-3 已修（`skip(stamp)` + 一次 warn）；M-4 已写进 §1.6；M-5 已加 W-5；L1/L2 注释已改；L3 已改；L4/L5/L11 见 §8.2 交接；L6 严格按 PROMPT 带 `-BaseJar`；L7 已修（变异体带 `CLAUDE.md` + `-Dneovide.repo` 指向变体）；L8 由 E 组行为断言兜底；L9→E-12b；L10 写进 §8.1。 |

> 说明：审查代理之间对同一事实的编号/判定略有差异（例如 recheck 继承被 #1 判 HIGH、#3 判 MEDIUM），
> 处置按同一修复执行。所有「已修」都在最终门禁与变异里复跑过。

### 6.1 修复增量复审（2026-11-21，第二轮独立复审）

6 审审的是修复前快照；之后的修复增量（recheck 收窄、skip/warn、新探针、文档）单独再审了
**3 个只读代理**（继承收窄 / 新探针假通过 / 新误判与性能），只找修复引入的新问题。
合计：**CRITICAL 0 / HIGH 0 / MEDIUM 7 / LOW 17**。

| 视角 | 结论摘要 | 处置 |
|---|---|---|
| A 继承收窄 | **0 C/H / 1 M / 4 L**：`sameVpAndStamp` 位置、per-trail 身份集、顺序均正确；H-1 在行为层被 E-14 守住。M-1：`recheckCorrectionThisFrame.clear()` 无守门/变异；L-1：纠正帧 vp 也变 → 不继承（可接受，需写边界）；L-2：javadoc 未提示顶层快速路径通常吞掉纠正帧；L-3：Harness 未清纠正集；L-4：`recheckThisFrame.contains` 分支无变异。 | M-1 → W-8 + M16；L-1 写进 §8.1；L-2 改注释；L-3 `moveRecheckSet` 一并清；L-4 由「同 vp/stamp 纯几何跳变也算纠正帧」注释说明。**无生产逻辑改动**（收窄判据本身不改）。 |
| B 新探针假通过 | **0 C/H / 3 M / 8 L**：无恒真断言，但 E-14 缺正控（jumped/clockActive）、`moveRecheckSet` 漏清纠正集；D-10 未断言候选≠旧几何；E-12b 未证明慢路径；E-4b/E-13b/E-15 有同类弱点；W-5 可被注释满足；W-6 覆盖不全；W-7 名不副实。 | 全部补：E-14a/b/c、D-10a、E-4a/E-5a、E-12b-0、E-13b 增量、E-15a；`moveRecheckSet` 清纠正集；W-5 行首锚定；W-6 四字段 + 改名时 FAIL；W-7 文案收窄；G-13/G-14 覆盖 `skip`。 |
| C 新误判/静默失败 | **0 C/H / 3 M / 5 L**：`skip` 保留旧基线 → 失败后下一次成功读取可能假阳性/假阴性；`LOG.warn` 抛异常会丢帧且 latch 已置位；失败路径零探针/零变异；LOW：纠正集 clear、W-7 口径、Harness pin、W-6 覆盖、warn 文案。 | **`skip` 改为让基线失效**（`lastLineCount = -1`，下一次成功读取只重建基线）；warn 包 try/catch（日志不可用不连累调用方）+ 文案改「读取恢复前退回」；G-13/G-14 + `docGateSkip` 转发 + M15；其余同上。 |

复审后的验证：
- `VDragScope` **64/64**（新增 G-13/G-14、E-4a/E-5a、E-12b-0、E-13b、E-14a/b/c、D-10a、W-8）；
  `VNominalStep` 21/21、`VFirstFrameClock` 45/45。
- 新增变异：M15（基线不失效）→ **G-14 红**；M16（漏清纠正集）→ **W-8 红**；
  M9（继承放宽）仍 → E-14 红。
- 全量门禁 run7：见 §4（以最终日志为准）。

---

## 7. 用户原话与实机验收

- 上一轮（0.9.166）用户原话（逐字）：
  > 「wc方案成功了，但是鼠标脱选和预计一样拖拉绘制面积增大（这轮先不动）」
  > 「日志是enter back 这轮做好这个  拖选变差（面积增大不需要关系」
  > 「关心」
- 用户本轮裁决（逐字）：
  > 「下一轮最省的办法是 PROMPT 阶段 D：把 N1/N2 收窄到「Enter/Backspace 引起的跨行跳变」，拖选回 0.9.165 逐位行为；要动 TrailClock 判据 + 补探针」
  > 「先写提示词，然后让新会话开工，提示词强制要求审查代理下轮审查范围是次工作树所有改动确保万无一失可以开6个代理不准子代理继续开」
- **安装：已完成 0.9.167**（2026-11-21 13:51，用户确认「已保存，装吧」）。
  - 命令：`install.ps1 -Version 0.9.167 -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar -NoStart`。
  - IDEA 安装前未运行；`-NoStart`，安装后未自动启动（重启 IDEA 后生效）。
  - jar **361,251 B**；**独立**读 jar 内 `META-INF/plugin.xml`：
    `<version>0.9.167</version>`、`since-build=242`、`until-build=261.*`；
    SHA256 `347FD726E34D6F5CD9B0564E98A6AE17A49CDAF07F56D5A4C405EAAE9D2BF35B`。
  - 个人配置 **10/10** 字段回写，丢弃 0；结构指纹 29。
- **实机验收：待用户执行**（Enter×4 + Backspace×3；鼠标拖选上下来回）。

下面是安装命令（若需重装/回退时用）：

```powershell
# 真装（-NoStart；本工作树无底包，必须显式 -BaseJar）
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.167 `
     -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar -NoStart

# 装后独立核验（不只看脚本自检）：读 jar 内 META-INF/plugin.xml
jar --extract --file "$env:APPDATA\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml
Select-String -Path META-INF\plugin.xml -Pattern "<version>([^<]+)</version>"
```
- 试装预演（`install.ps1 -Version 0.9.167 -DryRun`，2026-11-21）：
  - 备份并还原 **10** 个字段（`stateVersion`、`crossShapeExperiment`、`targetFps`、
    `cursorDisappearDelay`、`cursorFadeOutDuration`、`glowLayers`、`shadowBlurFactor`、
    `animPresetBase`、`customAnimPresets`、`animCustomName`）；
  - 丢弃：**无**（全量还原）；
  - 结构指纹 **29**（= `SettingsField` 工厂数，与 CLAUDE.md §7.0 一致）。

---

## 8. 未验证项、遗留、偏离

### 8.1 未验证 / 未覆盖

1. **实机观感**：0.9.167 尚未安装、未由用户验收（本轮最终交付项）。
2. **粘贴多行 / 自动缩进 / 补全 / 撤销重做**：按定义会启用 N1/N2，未逐类实测。
3. **多光标 Enter / 多编辑器**：判据状态机有单测（G-7），端到端只覆盖单光标。
4. **IME 组合态与 Enter 同帧**：`observe` 仍会读行数，但该帧不登记 recheck；下一次跳变
   会按 0.9.165 处理（漏启用），未实测。
5. **平台布局延迟超过 1 tick**：recheck 只登记一帧、继承只一个 tick；若晚两帧以上，
   该次 Enter 动画会与 0.9.165 相同（不是损坏），未验证。
5b. **纠正帧里视觉位置也变了**：`sameVpAndStamp` 全等判定会把这种帧当成新跳变（不继承）。
   这是**有意的**：宁可漏继承（结果不劣于 0.9.165），也不放宽判据把 H-1 重新打开。
   正常 Enter 下 vp 在编辑命令内已同步为最终值，纠正帧再变 vp 的概率低。
6. **点击**：没有录制窗口；只有 E-4/E-6 的代码路径覆盖，不是重放实测。
7. **变异脚本的源码守卫**：已改为在变体根放 `CLAUDE.md` 并把 `-Dneovide.repo` 指向变体，
   因此 W 组 / N1-g 读到的是**变异后的** CaretAnimator；行为断言仍是主证据。
8. **真实 RepaintManager / 双缓冲时序**：离线重放只按录制 clip 判定完整覆盖。
9. **`alwaysHighFps=false` 的慢放（H-1）**：上一轮用户裁决不在范围，本轮未改。

### 8.2 遗留（非本轮范围）

1. **recheck 帧被顶层快速路径吞掉**（既有，非本轮引入）：`recheckNextFrame` 在单光标
   场景下很少真正生效；要不要修是独立任务。本轮只保证：一旦慢路径执行，纠正帧继承
   只作用于「视觉位置/戳未变」的同一跳变。
2. `VRegr2` R-5/R-6（`typingSmoothness` 不进匹配、不派生副本）：既有功能缺口，informational。
3. `VSleep` / `VSleep2` 环境敏感失败：历史遗留。
4. 拖选绘制面积本身：按用户裁决不单独优化（本轮只恢复逐位行为）。
5. **`docs/INDEX.md` 未登记本会话目录**：INDEX 自己规定「新会话建目录时必须同时登记」，
   但 INDEX 不在本轮 PROMPT 的允许改文件清单内 —— 交给决策会话补一行
   （格式照 `2026-11-21-nominal-step`）。
6. `docs/ARCHITECTURE.md` 的行号引用早已漂移（既有）；本轮新增代码只会让偏差更大。
   建议改成按方法名检索。
7. `tools/cross-shape-diff/README.md` 仍把 5 参 `updateClocked` 写成「生产时序」；
   它现在固定 0.9.166（gate 恒 true）语义。工具不在本轮允许清单，未改。
8. `.scratch/drag-scope/replay/runs/run1/{before,after}/*-cur.csv` 是 per-corner 统计脚本
   需要的临时副本（由 `.csv` 复制），**不是** 0.9.166 基线；权威对照在 `run4` +
   `prev016`（0.9.166 独立快照）。

### 8.3 偏离 PROMPT

- PROMPT §4 允许 `tools/cross-shape-diff/FirstPaintReplay.java`，但该文件在本工作树不存在；
  本轮把驱动放在 `.scratch/drag-scope/replay/`（未跟踪，与上一轮同一做法），REPORT 记录命令与
  输出位置。生产 / 探针代码零偏离。
- `FirstFrameClockProbe` 额外增加 `setLeadingSnap` 转发（端到端参照需要复制生产 trail 的开关），
  属于 PROMPT 允许的「只读转发」。

### 8.4 变更契约核对（`docs/CHANGE-CONTRACT.md` §2）

| 字段 | 本轮 |
|---|---|
| `change_id` | `2026-11-21-drag-scope` |
| `type` | `behavior`（判据改变 N1/N2 的适用范围） |
| `base` | 0.9.165 = 4165088；底包 `dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar` |
| `allowed_paths` | TrailClock / SpringTrail / CaretAnimator / FirstFrameClockProbe；VDragScope（新）/ VNominalStep / build-v-probes.ps1；三份状态文档计数；本 REPORT —— **全部命中** |
| `forbidden_paths` | `core/NeovideConfig.java` 零 diff（D0=0）；既有断言方向只改了 N1-g 的调用形状并写明契约变更 + 变异；`install.ps1` 未改；用户配置未手改 |
| `behavior_change` | 旧：N1/N2 对所有跨行跳变生效；新：只对「跳变那一刻文档行数变化」的跨行跳变生效；用户可见：拖选/方向键/点击回到 0.9.165，Enter/Backspace 保持 0.9.166 |
| `required_checks` | D0 + 全量门禁 + 前后对照（离线重放）+ 实机验收（**待用户**） |
| `acceptance_owner` | 用户（待验收） |
| `stop_conditions` | 未触发（起点、清单、门禁、并发均符合） |
