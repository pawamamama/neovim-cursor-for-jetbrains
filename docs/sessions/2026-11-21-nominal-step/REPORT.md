# REPORT · 2026-11-21 · 跨行动画「卡顿时间丢弃、每拍只喂一个标称帧」（N1/N2）

> 状态：**Enter/Backspace 已实机验收通过**；拖选变差（面积增大）符合预期，用户决定本轮不动
> 分支：`fix/nominal-step`　基线：`analysis/timeline-reconcile`（src 与 0.9.165 零 diff）
> 版本：**0.9.166**（试装号；未 push、未合并 main）
> PROMPT：`docs/sessions/2026-11-21-nominal-step/PROMPT.md`

---

## 0. 结论（一句话）

N1（每拍最多一个标称帧、超出丢弃不补）与 N2（paint 外推同一上限）已在 `TrailClock` 实现，守门探针 `VNominalStep` **21 条**全绿、**9 组**变异测试各自抓到对应的坏法；全量门禁除 `VSleep`/`VSleep2` 两项已知环境敏感红外无新增红（`VRegr2` 为 informational，见 §4），D0 零 diff。离线重放显示 7 次 Enter/Backspace 的每角最大单步从 123.5/160.9/293.5 px 降到 28.5/39.3/136.3 px（`理想化重放`），代价是动画整体推后 10.6–56.5 ms（`推断`）；拖选 M3 峰值基本不变，但 outview 挂尾 176.44 → 226.44 ms（+28%），是实机需要重点看的方向（`理想化重放`）。

**实机验收（2026-11-21，0.9.166）：用户判定 Enter/Backspace 方案成功；拖选变差（绘制面积增大）符合预期、本轮不动。** 0.9.166 的实机遥测（`实机直接`）显示 11 次跨行的每拍最大位移 / 跳变距离 = 0.203（跳变首拍）→ 0.293（S 曲线峰），与墙钟 33.9/24.0/19.8 ms 无关；对比 0.9.165 录制的 0.632，比例约减半。**双审（实现 + 证据两视角）已完成并合并修复。**

---

## 1. 为什么这样改（根因）

Enter / Backspace 后 EDT 被占（`实机直接`，录制 `rec-20261120-143517`：tick 1251 的 `dispatch_edt_wait_ns` = 23.98 ms）。卡顿结束后，`TrailClock.tickDt` 按真实流逝时间喂弹簧：tick 1251 实际喂约 12 ms、1252 喂 18.43 ms（`实机直接` + 代码），同一个角在一拍里走一大段，就是用户看到的「跳变」。

N1 把非暂停 / 非 recovery / 非兜底 tick 的步长截到标称帧（240 Hz = 4.166666 ms），**超出部分丢弃、不记账**；N2 把 paint 外推上限同样收到标称帧，保证「paint 显示的物理时刻 ≤ 下一次 tick 推进到的时刻」，不会画出去又缩回。R1（跳变帧）、R2（首帧暂停 + 50 ms 兜底）、R4（不完整 clip 回退）、短跳、recovery、调度、重绘区一律不动。

---

## 2. 改动清单

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `src/.../ui/TrailClock.java` | 新增 `nominalDt` 字段（`onJump` 写入、`deactivate` 清零）；`tickDt` 正常分支上限改为 `min(maxDt, nominalDt)`，**墙钟仍对齐 `tickNanos`**（丢弃不记账）；`paintDelta` 上限同样收紧；新增 `stepCap()`；类注释补 N1/N2 与代价 | PROMPT §2.2 N1/N2。`recovery`、R2 暂停、50 ms 兜底三个分支保持原样（变异 M4/M5 证明它们必须保持原样） |
| `src/.../ui/SpringTrail.java` | 只改 `updateClocked` 的 javadoc（说明 N1 也管非跳变 tick） | 注释与行为对齐，零行为变化 |
| `src/.../ui/FirstFrameClockProbe.java` | 新增只读转发 `hasPainted(trail)`；新增端到端 L1 辅助 `paintAdvanceClearThenPartial` | 让 `AC-7e` 能断言 L1 机制，并用确定性场景覆盖「清空后第一次不完整 paint 画什么」（双审 M-1） |
| `tools/settings-probe/VNominalStep.java` | **新增探针**（**21 条**断言，a–g + a2/a3/f3） | PROMPT §4 阶段 A-2；抓「卡顿后一拍走一大段」「记账还债」「paint 缩回」「短跳被误限帧」「兜底/recovery 被误截」「标称帧来源写错」「墙钟差被 providedDt 顶替」 |
| `tools/settings-probe/build-v-probes.ps1` | `$mains` 追加 `'VNominalStep'` | 不登记 = 从不运行 |
| `tools/settings-probe/VFirstFrameClock.java` | 4 组 M7 金表更新为 N1/N2 契约下的重放序列；`AC-7e` 改机制断言 | 见 §3.2「契约变更」 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 探针计数 130→131、.java 145→146、注册 129→130、行数 → 42,853 | `VDocCheck` D-2 要求与磁盘实测一致 |

**本分支新增、未跟踪**：`.scratch/nominal-step/`（离线重放素材、驱动器、结果 CSV；不进 git）。

---

## 3. 探针与变异记录

### 3.1 新增 `VNominalStep`（21 条，全绿）

| 断言 | 抓什么 | 证据 |
|---|---|---|
| N1-a / a' / a'' | 25 ms 墙钟间隔的非跳变 tick，步长 = 标称帧（不是 25 ms、不是 MAX_DT） | 与按已知步长推进的生产参照 trail 逐位比对（`逐位重放`） |
| **N1-a2** | 跳变时 `providedDt(25ms) ≠ nominal(4.17ms)`：R1 与后续上限都必须用 nominal；抓「把 providedDt 错存成 nominalDt」和「R1 用 providedDt」 | 逐位比对（双审补强） |
| **N1-a3** | 步长来自 `tickNanos−clockNanos`（1 ms），不是调用方的 `providedDt`（21 ms） | 逐位比对（双审补强） |
| N1-b / b' / b2 | 欠账不补（下一拍 4.0 ms 只走 4.0 ms）；抖动略超（4.2 ms）也被截到 4.17 ms（定义代价） | 同上 |
| N2-c1 / c1' / c1'' | paint 距上一 tick 25 ms 时，外推 = 标称帧 | 同上 |
| N2-c2 / c2' | 下一 tick 后不缩回；该 paint 的几何 = 上一状态真实多推进 0.1 ms | 逐位对照 |
| N1-d / d' | 短跳（打字 / 删字）与旧 `update` 逐位相同，时钟不激活 | 逐位比对 |
| N1-e / e' | `active=false` 时原样返回 25 ms；首次定位不激活时钟 | 逐位比对 + 状态断言 |
| N1-f1 / f2 | R2 暂停仍推进 0；50 ms 兜底原样使用 25 ms（不被 N1 截断） | 逐位比对 |
| **N1-f3** | `recovery=true` 的帧原样使用 `providedDt`（20 ms），不被 N1 截断 | 逐位比对（双审补强） |
| N1-g | 生产 tick 调用点仍把 `activeDelayNsForTarget()/1e9` 作为标称帧传入 | 源码结构断言（接线守卫；行为侧由 a2/a3 覆盖） |

### 3.2 既有断言改动（**契约变更，非缺陷**）

1. **`VFirstFrameClock` 的 4 组 M7 金表**（AC-1 逐帧比例）：旧金表是「按墙钟喂弹簧」时代的重放序列，N1 后必然不再成立。新金表由同一探针在 N1/N2 代码上重放得到，并写清出处；`AC-1a` 的下限 `{4,5,8,6}` 与 M7 的下限 `{5,5,8,7}` 都未变（新实测 7/6/9/10 仍满足）。旧序列保留在 git 历史。
2. **`AC-7e` + 新增 `AC-7e2`**：旧断言「面板清空后的候选几何 ≠ 清空前画过的几何」依赖时序——N2 后两次 paint 的外推都可能被标称帧钳平，合法的候选可以与第二帧逐位相同（最终门禁前的实测整段耗时 20 ms 时红）。改为：`AC-7e` 断言 `clearCorners()` 之后 `trail.hasPainted == false`（L1 机制）；**`AC-7e2`** 另做端到端确定性验证——完整画旧几何 → 推进一个标称帧 → clear → 不完整 paint，必须画新候选（若 R4 忽略 `hasPainted`，会画旧几何，两者必然不同）。`AC-7e2` 是双审 M-1 的补强。

### 3.3 变异测试（改坏 → 哪条红；每次跑完已还原）

| # | 改坏方式 | 结果 |
|---|---|---|
| M1 | `tickDt` 上限改回 `maxDt` | **N1-a 红**（连带 b/b2/c1/c2' 因状态偏移红） |
| M2 | 时钟改成「记账」（只推进已用步长） | **N1-b、N1-b' 红** |
| M3 | `paintDelta` 上限改回 `maxDt` | **N2-c1 红**；**N2-c2 红**（更远离目标：`earlyDist=113.078` → `lateDist=213.382`，直接演示「画出去又缩回」）；c1' 红 |
| M4 | `!active` 分支改成 `return Math.min(providedDt, 1.0 / 240)`（**不是** `stepCap`：`deactivate` 已把 nominal 清零，`stepCap` 会退化为 `maxDt`，那样变异不成立） | **N1-d、N1-e 红**（首次跑时 N1-e 用的是「静止在目标上的 trail」，任何 dt 都不动，测不出分支——已把 N1-e 改成「短跳后弹簧在动」再喂 25 ms） |
| M5 | 50 ms 兜底分支也截到标称帧 | **N1-f2 红** |
| M6 | 删掉 `clearCorners()` 里的 `forgetPainted()` | **AC-7e 红**（`hasPainted=true`） |
| **M7** | R4 条件 `clocked && hasPainted` → `clocked` | **AC-7e2 红**（`old == partial`，画了清空前的旧几何）；机制 `AC-7e` 仍绿——证明双审 M-1 的补强必要 |
| **M8** | `onJump` 写成 `this.nominalDt = providedDt` | **N1-a2 红**（其余 20 条绿） |
| **M9** | `tickDt` 返回 `Math.min(providedDt, cap)`（不用墙钟差） | **N1-a3 红**（连带 c2/c2'） |

---

## 4. 门禁数字（命令与原文）

命令（本工作树，带 `-Repo`，未并发）：
```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 `
     -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479
```

最后一行原文：
```
V-PROBES RESULT: FAILED（2 个探针未通过）
```

失败项只有已知的环境敏感探针（与本次改动无关，代码零 diff 时也会红）。**同一提交的两次门禁失败集合不同**，直接说明它们是环境敏感而非代码回归：
- `gate-run2.log`：`VSleep` S-2/S-4、`VSleep2` W-2/W-3；
- `gate-run3.log`（最终）：

```
VSleep   FAIL S-2 sleep(8)=8.43ms / sleep(12)=16.49ms / sleep(16)=16.72ms（偏差 +0.43/+4.49/+0.72）
VSleep2  FAIL W-3 sleep 中位 8.45ms（偏差 +3.45ms）
```

其余全部 `exit=0`（硬门禁 130 个注册探针中除上述 2 个外全部通过），包括：
- `VDocCheck` 4/4（三处探针计数 = 磁盘实测 131）；
- `VNominalStep` **21/21**、`VFirstFrameClock` **45/45**；
- `VShapeGolden` 5/5、`VPaintedTelemetry` 25/25、`VTrailClamp` 9/9、`VFrameDetailTelemetry` 36/36、`VE01Replay` 21/21。

补充披露（不隐藏任何红）：`VRegr2` 是 **informational**（不在通过门内），本轮 `exit=1`、13 pass / 2 fail（R-5/R-6，即 `typingSmoothness` 不进匹配、不派生副本的已知功能缺口）；它不是本轮引入的，也未改动。

D0：
```
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
D0_EXIT=0
```

---

## 5. 离线记录（不拦截，PROMPT 阶段 A-4）

驱动：`FirstPaintReplay`（`first-paint-wallclock` 分支的同一份源码，复制到本工作树 `.scratch`，用**本分支的 src** 编译，`mode=cur`）。改前 = **`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\first-paint-wallclock\.scratch\first-paint-wallclock\stage1\runs`** 里已有的 `cur` 重放输出（该工作树 `src` 相对 `4165088` 零 diff，已核实）；当前工作树的 `stage/runs` 是改后。窗口 = `stage1/inputs.json` 的 7 次 Enter/Backspace + R1 + 3 段拖选 + outview。口径：相邻 tick 四角欧氏距离（与 PROMPT §2.1 的 123.3/160.7/293.7 同一口径）。

### 5.1 每角最大单步（px，角序 TL/TR/BR/BL）与 N1 额外延迟

| 事件 | 改前 | 改后 | N1 额外延迟（ms，`推断`） |
|---|---|---:|---:|
| enter-1250 | 293.456 / 123.472 / 160.872 / 293.456 | **136.342 / 28.464 / 39.267 / 136.342** | 43.345 |
| enter-2897 | 109.416 / 309.410 / 309.410 / 79.810 | **39.490 / 136.342 / 136.342 / 28.409** | 27.272 |
| enter-4370 | 213.768 / 32.292 / 50.847 / 213.768 | **136.342 / 28.379 / 38.263 / 136.342** | 11.967 |
| enter-6027 | 92.962 / 282.855 / 282.855 / 66.138 | **39.483 / 136.342 / 136.342 / 28.388** | 19.657 |
| enter-7379 | 292.963 / 70.727 / 97.748 / 292.963 | **136.342 / 28.337 / 38.675 / 136.342** | 25.097 |
| enter-9516 | 103.775 / 303.495 / 303.495 / 71.387 | **38.675 / 136.342 / 136.342 / 28.390** | 23.409 |
| enter-11277 | 201.771 / 31.067 / 48.533 / 201.771 | **136.342 / 28.396 / 39.491 / 136.342** | 10.568 |
| R1-enter-313 | 199.401 / 90.852 / 108.877 / 199.401 | **127.506 / 26.545 / 36.169 / 127.506** | 56.538 |

- 100 ms 角从 123.5 → 28.5 px；72 ms 角从 160.9 → 39.3 px；20 ms 角从 293.5 → 136.3 px。**20 ms 角的 136 px 是它本身的形状**，PROMPT §2.3 已说明不是要消掉的东西。
- 延迟 = 从跳变后第一拍起，`raw_dt − min(raw_dt, 标称帧)` 累加到物理推进满 100 ms 为止（**完整录制 `detail-ticks` 的 tick 流**；未建模 R2 暂停，故标 `推断`）。R1 行的延迟必须用 `rec-R1` 的完整流复算（56.538 ms）；用重放窗口内的 tick 只能得到 45.321 ms（窗口截断值），**不是**本表口径。其余 7 行用完整流复算与本表逐位一致（双审核对）。
- 动画结束时刻：重放窗口墙钟 94–100 ms、物理推进 54–93 ms（只有 enter-1250 约 59 ms），小于 100 ms 动画，`end_ms` 全部 `>window`，**未测**；上表延迟是替代口径。
- `corner-steps3.csv` 的 `n1_delay_ms_est` 列是**窗口值**（用于自检一致性），不要与本表的完整流数字混用。

### 5.2 拖选与越界（`理想化重放`）

| 指标 | 改前 | 改后 | 变化 |
|---|---:|---:|---:|
| drag-887-901 峰值 h / 行 | 445.080 / 13.487 | 443.502 / 13.439 | −0.35% |
| drag-1032-1047 峰值 h / 行 | 346.994 / 10.515 | 346.994 / 10.515 | 0 |
| drag-1197-1210 峰值 h / 行 | 466.544 / 14.138 | 469.518 / 14.228 | +0.64% |
| **outview 挂尾（h>100px 持续）** | **176.440 ms** | **226.438 ms** | **+50.0 ms（+28.3%）** |

第一次完整 paint 的宽度（Q-c）：改前 / 改后都是 **90.340 px**；紧随其后的 tick 宽度从 324.276 → **211.140 px**（enter-1250），即「同一次跳变里的大步」被拆掉了；所有窗口的缩回量 `retractPx` 均为 **0.000**。

> **风险提示**：outview 的挂尾变长 28% 是 N1「丢弃卡顿、动画推后」的定义代价。拖选/方向键等非 Enter 跳变也走这条规则；若实机觉得拖选变差，按 PROMPT 阶段 D 收窄到「由 Enter/Backspace 引起的跨行跳变」，不另加「有无延迟」开关。

---

## 6. 用户实机（2026-11-21，已验收）

- 录制/实机环境：IntelliJ IDEA 2026.1.3（本机），**已装 0.9.166**（`install.ps1 -Version 0.9.166 -BaseJar <主仓库 dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar> -NoStart`，2026-11-21 12:35）。
- 装包自检（独立复核，非只信脚本）：jar 内 `META-INF/plugin.xml` = `<version>0.9.166</version>`、`since-build=242` / `until-build=261.*`；jar 358,853 B；个人配置 **10/10** 字段还原，丢弃 0；IDEA 已关闭未自动启动。
- 用户安装前确认：「已保存，装吧」。
- **用户原话（逐字）**：
  > 「wc方案成功了，但是鼠标脱选和预计一样拖拉绘制面积增大（这轮先不动）」
  > 「日志是enter back 这轮做好这个  拖选变差（面积增大不需要关系」
  > 「关心」
- **用户裁决**：Enter/Backspace 方案成功；拖选变差（绘制面积增大）与预期一致，**本轮不处理、不需要关心**。
- 实机证据（0.9.166，遥测 `20261121-124321-FREE`；`实机直接`）：
  - 11 次跨行事件（行号变化）；每拍最大位移 / 跳变距离 = **0.203**（跳变首拍）→ **0.293**（S 曲线峰），与墙钟 33.9 / 24.0 / 19.8 ms **无关**；
  - 最坏单拍 **278.1 px**（跳距 948.7 px，tick 1044，raw 19.82 ms）；所有跨行的后续单拍都 ≤ 0.293 × 跳距；
  - 对比 0.9.165 录制：20 ms 角单拍 293.7 px / 跳距 465 px = **0.632**；本轮 0.293，比例约减半；
  - 节奏：tick/s 239.96，p50 4.165 ms，p99 10.37 ms，>33.3 ms 累计 0.00%。
  - 说明：本次配置 `diagLogging=false`，安装脚本默认的 `neovide-cursor-diag.log` **不存在**；以上用的是帧测量 `detail-ticks` / `detail-trails`（同一份生产记录）。**用户提到的「诊断日志」在本机没有产出，需先开诊断日志开关才有。**
- 拖选：`repaint.request.area` p99 从 0.9.165 的 7,623 涨到 **57,236**、max 2.08M → **5.29M**，`paint.regionExtension` p99=118.075 —— 与用户「拖拉绘制面积增大」的观察一致。**按用户裁决本轮不处理**；下一轮候选见 §8.2。

---

## 7. 未验证 / 未覆盖

1. **实机观感**：Enter/Backspace 已由用户验收为**成功**（2026-11-21，0.9.166）；拖选变差（绘制面积增大）与预期一致、按用户裁决本轮不动。屏幕呈现帧率仍未测。
2. **动画结束时刻**：重放窗口不足 100 ms，`end_ms` 未测；延迟列是算术估计（`推断`），未建模 R2 暂停。
3. **paint 实际呈现**：重放按录制 clip 判定完整覆盖，不代表 RepaintManager / 双缓冲的真实复制时序。
4. **多光标 / 块选区 / 拖选方向键**：离线只覆盖了单个光标窗口；拖选 M3 覆盖了三段，outview 覆盖一次越界大跳。
5. **VSleep / VSleep2**：环境敏感失败，机制未查明，与本轮改动无关（两探针文件零 diff）。
6. **`alwaysHighFps=false` 的配置未测（双审 HIGH，待用户裁决）**：N1 的标称帧取 `1/targetFps`，但关闭常驻刷新后调度实际节拍被夹到 **≥8 ms**（`CaretAnimator.ACTIVE_DELAY_MS`）。选 240 时每拍只喂 4.17 ms → 跨行动画约 52% 速度；选 144 约 87%；自适应到更慢节拍时更慢。用户当前配置是 `alwaysHighFps=true`/`targetFps=240`，**本轮试装不受影响**；但这是 PROMPT 契约前提在另一配置下不成立的真实风险，合并前需决策（见 §10.1/§10.2 的 H-1）。
   **用户 2026-11-21 裁决（原话）**：「我一般就是开常驻刷新的 这个算是优化路径不在这轮范围内」——本轮不改，留作后续优化项。
7. **评审遗留（不阻塞本轮试装）**：`nominalDt` 在跳变时刻冻结（动画中途改 targetFps 不生效，100 ms 内影响可忽略）；`N1-g` 是源码正则接线守卫，改成局部变量写法会红、把旧调用留在注释里会绿；`VPaintedTelemetry` 的「外推被 MAX_DT 钳平 → 重试」条件在 N2 后永不触发（不造成假红，但保护失效、注释误导）；`stepCap` 的「nominal 非法退回 maxDt」分支无用例；既存（非本轮引入）`DampedSpring` 在保留速度且速度朝外时外推可能被判不完整，R4 会回退旧几何 1–2 帧。

---

## 8. 偏离与遗留

### 8.1 偏离：执行位置（用户已裁决）

PROMPT §0 要求新建 `nominal-step` 工作树；本会话跑在 harness 的隔离工作树 `sharp-heisenberg-87e479` 里，hook **禁止写其他工作树的文件**（`request_directory` 也不改变该限制）。向用户给出三个选项后，用户选择：**「本工作树切同名分支（推荐）」**——先移除刚建的空 `nominal-step` 工作树（无任何改动），再在本会话工作树切到 `fix/nominal-step`（基于 `analysis/timeline-reconcile`，尖端 `e8385a3`）。其余约束（不 push、不合并 main、D0、不碰别的工作树）全部遵守。

另一处执行细节：本工作树没有 `dist\`，`install.ps1` 默认底包不存在（第一次安装因此失败，IDEA 未被关闭）。改用主仓库 `dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar` 作为 `-BaseJar` 后成功。该底包是既有资产，不是本轮产物。

### 8.2 遗留

1. 实机若判「拖选变差」→ 按 PROMPT 阶段 D 收窄到 Enter/Backspace，版本 0.9.167，补拖选类逐位一致探针。**2026-11-21 实际结果：拖选绘制面积确实增大（p99 7.6k→57.2k，max 2.08M→5.29M），但用户裁决本轮不处理、不需要关心。**下一轮若处理，优先评估「阶段 D 收窄到 Enter/Backspace」而不是给拖选打补丁。
2. `VSleep` / `VSleep2` 的环境敏感失败仍未查明（历史遗留）。
3. `.scratch/nominal-step/`（重放素材与结果）未跟踪；要不要入库由决策会话/用户定。
4. 动画结束时刻的精确测量需要更长的重放窗口（endTick 后延），本轮未做。

---

## 9. 证据强度索引

| 结论 | 强度 |
|---|---|
| EDT 被占 23.98 ms、实际步长 12.04/18.43 ms | `实机直接`（录制 CSV） |
| 每拍上限 = 标称帧、欠账不补、paint 不缩回 | `逐位重放`（`VNominalStep` 与生产参照逐位比对 + 变异） |
| 每角最大单步 123.5→28.5 / 160.9→39.3 / 293.5→136.3 px | `理想化重放`（`FirstPaintReplay` + 同一份生产代码） |
| 拖选 M3 峰值、outview 挂尾 176.44→226.44 ms | `理想化重放`（同一驱动 + 同一 M3/M4 口径） |
| N1 额外延迟 10.6–56.5 ms | `推断`（N1 算术，未建模 R2 暂停） |
| 动画结束时刻 | `未验证`（窗口不足） |
| **Enter/Backspace 实机**：峰值/跳距 0.203→0.293，最坏 278.1 px @ 跳距 948.7 px | **`实机直接`**（0.9.166 遥测） |
| **拖选绘制面积**：p99 7.6k→57.2k、max 2.08M→5.29M | **`实机直接`**（与用户观察一致；按用户裁决本轮不处理） |
| 拖选/屏幕呈现手感 | `未验证`（本轮不处理） |

---

## 10. 双审记录（用户要求：两个只读代理，不再派生子代理）

### 10.1 审查者 A（`java-reviewer`，实现正确性视角）

结论：CRITICAL 0 / HIGH 1 / MEDIUM 1 / LOW 6。

| 编号 | 发现 | 处理 |
|---|---|---|
| H-1 | `alwaysHighFps=false` 时调度 ≥8 ms、N1 上限 4.17 ms → 跨行动画持续慢放 | **用户裁决：本轮不改**（「我一般就是开常驻刷新的 这个算是优化路径不在这轮范围内」）；写进 §7.6 |
| M-1 | `AC-7e` 改机制断言后端到端 L1 失去守门 | **已修**：新增 `AC-7e2`（端到端确定性）+ 变异 M7 |
| L-1 | `N1-g` 源码正则脆弱 | 保留为接线守卫，写进 §7.7 |
| L-2 | `VPaintedTelemetry` 的 MAX_DT 重试条件失效 | 写进 §7.7（不阻塞） |
| L-3 | nominal 在跳变时冻结 | 写进 §7.7 |
| L-4 | 探针区分不了「providedDt vs 墙钟差」 | **已修**：新增 `N1-a3` + 变异 M9 |
| L-5 | REPORT 的 `AC-1a` 标签错 | **已修** |
| L-6 | 兜底注释写「真实 dt」 | **已修**：改为 `providedDt`（已先 min(rawDt, MAX_DT)） |

### 10.2 审查者 B（`code-reviewer`，测试/证据视角）

结论：CRITICAL 0 / HIGH 1 / MEDIUM 3 / LOW 4。

| 编号 | 发现 | 处理 |
|---|---|---|
| H1 | 同 A 的 H-1（自适应档慢放） | **用户裁决：本轮不改**（优化路径，不在本轮范围）；见 §7.6 |
| M1 | 同 A 的 M-1（AC-7e 削弱） | **已修**（AC-7e2 + M7） |
| M2 | 所有跳变夹具 `provided==nominal`，抓不到「nominal 来源写错」 | **已修**：新增 `N1-a2` + 变异 M8 |
| M3 | R1 延迟行用了窗口截断值（45.321），完整流应为 56.538 | **已修**：§5.1 改为 56.538 并写明口径；窗口描述改为墙钟 94–100 ms / 物理 54–93 ms |
| L1 | REPORT 说「其余全部 exit=0」漏了 informational 的 `VRegr2` 红 | **已修**：§4 披露 13 pass / 2 fail |
| L2 | 生产代码行数是旧值 | **已修**：实测 29,332 行，同步 CLAUDE.md / START-HERE |
| L3 | 改前数据出处措辞含糊 | **已修**：§5 写明绝对路径 |
| L4 | M7 金表归因写成「实机遥测」；缺「改回去 → AC-1 红」的敏感性证据 | **已修**：探针注释改为 N1/N2 重放金表；`gate-run1.log`（更新金表前）的 5 条红可作敏感性证据（4 条 AC-1 + AC-7e，属推断） |

### 10.3 双审后的复核

- 补强后探针：`VNominalStep` **21/21**、`VFirstFrameClock` **45/45**（本轮实测）。
- 新增变异 M7/M8/M9 各自只红对应断言（见 §3.3）。
- 最终全量门禁见 §4（以最后一次 `gate-run3.log` 为准）。

