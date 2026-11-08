# REPORT · 2026-11-08 · 焦点归位三处修正（0.9.147）

> 执行会话报告。基线 `ac66ff6`（0.9.146）。
> **未安装、未覆盖已装的 0.9.146、未改用户配置、未 push。**
> 上游指令：本组 side-session 的三条消息（消费时机 / 活跃档唤醒 / 预览归位）。

## 结论

0.9.147 合并三处修复，门禁 **ALL PASS**（`VFocusSnap` 31/31），D0 零 diff：

1. **归位消费时机**：机会只对「焦点获得后的第一帧」有效，该帧结束无条件作废；
2. **编辑器活跃档唤醒**：`focusGained` 立即 `wakeUp()`，并在其后 120 帧强制活跃档；
3. **预览窗口归位**：窗口重新获得焦点 / 重新可见时 `resync()`（四角摆到目标、清速度、
   确保计时器在跑）。

产物：`dist/neovide-cursor-0.9.147.jar`。

## 修复一：归位机会的消费时机

### 根因

0.9.146 只在「目标变化时」归位并消费，而焦点回来后的第一次目标变化往往就是
用户的第一次按键 —— 那一下被吸附、没有拖尾，第二次才正常（用户实测）。

### 改法

- `FocusSnapState`：删除 `consume()`，新增 `endFrame()`（无条件 `pending=false`）；
- `tick()` 在 `refreshTarget(now)` 之后、所有早退分支之前调用 `focusSnap.endFrame()`；
- `refreshTarget()` 删除 `snappedAny` 与条件消费；`shouldSnap(targetDiffers)`
  只决定「本帧要不要吸附」。

`endFrame()` 放在早退之前，所以即使本帧走快速路径，机会也会被清掉。

## 修复二：编辑器焦点回来后的活跃档唤醒

### 证据（上游给出现场，本机日志核对）

上游现场：切窗口产生 514–619ms 的大间隔后，紧接着的帧是 `delayMs=120`（空闲档）、
`rawDt=21.6/21.8/38/95.8ms`，而 dt 固定 `8.33ms` → 墙钟慢 **2.6～11 倍**；
之后才出现 `delayMs=6`、`rawDt≈8ms` 恢复正常。

本机日志核对（`neovide-cursor-diag-30532.log`、`-30572.log`）：

- 两份日志里 `delayMs=120` 且 `rawDt∈[20,100]ms` 的帧分别有 **408 / 555** 条，
  抽样全部是 `note=not-showing`（隐藏编辑器空闲档）；
- 最新日志里可见编辑器在 619ms 大间隔后的那一帧是 `delayMs=6`
  （该会话 `alwaysHighFps=true`、`targetFps=144`），随后 `dt=8.333`。
- 因此「可见编辑器停在 120ms 档」的现场**本机日志未能复现**；
  该缺陷可能出现在 `alwaysHighFps=false` 或平台/事件顺序不同的环境。
  修复按上游方向实现，属于安全兜底（只影响焦点回来的 animator，不改常态调度）。

### 改法

- `FocusSnapState` 增加强制活跃帧计数：
  - `FOCUS_ACTIVE_FRAMES = 120`（约 1s；活跃档约 8ms/帧）；
  - `onFocusGained()` 置满，`onFocusLost()` 清零，`endFrame()` 每帧递减；
  - `wantsActiveTier()` 供调度读取。
- `focusGained` 监听里：`focusSnap.onFocusGained(); if (!disposed) wakeUp();`
  - `wakeUp()` 是现有方法：切活跃档、从空闲档唤醒时重置 `smoothedIntervalMs`
    与 `lastNanos`，并只对**本** animator 调 `RenderScheduler.wakeUp(this)` ——
    不会全局广播（多 animator 各管各的）。
- `computeNextDelayNs()`：`active || focusSnap.wantsActiveTier()` 时走活跃档，
  避免「回来但光标还没动」的那一帧又把调度设回 120ms。

## 修复三：设置页预览的窗口焦点归位

### 根因

与编辑器同源：窗口失活期间演示目标仍在推进，四角停在旧位置；回来第一帧要按
固定 8ms 步长把旧距离走完 → 「变慢、等一会才载入」。

### 改法（只动 `AnimationPreview`）

- 新增包内 `resync()`：`corners[i].snapTo(cursorW, cursorH, centerX, centerY)`
  （四角到位并清零弹簧速度）→ `ensureTimersRunning()` → `repaint()`。
- `ensureTimersRunning()`：`physicsTimer` / `actionTimer` 若已创建但未运行则启动
  （`removeNotify` 会停表；null 时交给 `addNotify` 创建）。
- 监听：
  - **顶层 Window** 的 `WindowFocusListener.windowGainedFocus` → `resync()`
    （`JComponent` 没有 `addWindowFocusListener`，所以在 `addNotify` 里用
    `SwingUtilities.getWindowAncestor(this)` 挂、`removeNotify` 摘，防泄漏）；
  - `HierarchyListener.SHOWING_CHANGED && isShowing()` 兜底标签页切回；
  - 两处都加 `if (placed)`，避免首次布局前用 0 尺寸目标归位。
- 未改动 `pushTarget()` / `step()` / `advance()` / 演示序列，`VPreviewParity` /
  `VPreviewBranch` 全绿。

## 关于 `MAX_DT`（按要求写清）

- **0.9.144 起生产代码已无 `MAX_DT`**：42 固定步长把 `physicsStepSeconds()`
  改成恒返回 `1/120 s`，`MAX_DT` / `maxDtSeconds()` 当场删除。
  现在 `grep -rn "MAX_DT" src/main/java` 只剩两处**历史注释**
  （`NeovideCursorSettings.java`、`NeovideCursorConfigurable.java`），无行为影响。
- 跨行时长与 `MAX_DT` 无关：由「固定步长 1/120s」+「用户 `targetFps` 决定的交付间隔」
  共同决定（144fps 约快 20%，125fps 约快 4%）。调 `MAX_DT` 既不可行也不相关。

## 探针与变异

### 新增/更新断言（`VFocusSnap`，31 条）

- 状态机：初始不归位、未丢焦点不归位、第一帧未变→归位机会作废、
  第一帧已变→归位一次且下一次变化必须播动画、重复获得不叠加、可重复布置、
  无焦点事件 30 帧永不归位；
- 活跃档：初始不强制、`focusGained` 后 120 帧内强制、耗尽后恢复、再失焦立即取消；
- 生产行为：`SpringTrail.snapToTarget` 后四角到位、速度清零、无后续动画；
  无焦点事件时大跳仍播动画；
- 预览：`resync()` 后四角到位+速度清零；源码接线（窗口焦点监听、`resync` 调用、
  `ensureTimersRunning`）；
- 接线：`tick` 中无条件 `endFrame`、`focusGained` 里 `wakeUp()`、
  `computeNextDelayNs` 读 `wantsActiveTier`、`consume/snappedAny` 不存在。

### 变异测试（两次）

| 变异 | 结果 |
|---|---|
| `endFrame()` 改成 `if (moved)` 条件调用 | `VFocusSnap 21/1`，**F-18 红** |
| 删掉 `focusGained` 里的 `wakeUp()` + 删掉预览 `windowGainedFocus` 里的 `resync()` | `VFocusSnap 29/2`，**F-27 / F-30 红** |

两处还原后重跑：`V-PROBES RESULT: ALL PASS`。

> 状态机单测验证逻辑；「调用是否存在」由源码接线断言负责（删调用/加条件都会红）。
> 真实 Editor / 真实窗口事件仍需真机验证。

## 门禁与 D0

```
V-PROBES RESULT: ALL PASS
VFocusSnap              0   31    0
VRegr2                  1   13    2   ← 已知 informational，不计入失败门
D0: git diff --exit-code -- core/NeovideConfig.java → exit=0
```

## 产物

```
路径    dist/neovide-cursor-0.9.147.jar
大小    260,014 字节
SHA256  5a4b689fa8640352d5b8a01e89a4e6c77004acc266a079e8ae48e0a06186d661
jar 内  <version>0.9.147</version>，since-build=242 / until-build=261.*
底包    已安装的 0.9.146（SHA e0e3007d…3ea4；构建后复核未变）
```

> 本会话先按「消费时机」单独打过一版 0.9.147（SHA `88fc0795…1cd2`）；
> 并入活跃档与预览两处修复后**同名重打**，交付以本 SHA 为准。

## 未验证项（按修复分开）

### 修复一（消费时机）
1. 真机验证：切窗口 >1s → 第一次按键应有拖尾（需用户装 0.9.147）。
2. 事件顺序风险：若「焦点获得」与「平台恢复光标」不在同一事件批，第一帧可能先到
   （目标未变 → 机会作废），恢复光标那帧仍会播动画。

### 修复二（活跃档唤醒）
3. **本机日志未复现「可见编辑器 delayMs=120」**：抽样到的 120ms 帧全是隐藏编辑器；
   修复依据是上游现场 + 调度代码路径，属安全兜底。
4. `FOCUS_ACTIVE_FRAMES=120` 是经验值（125fps ≈1s / 144fps ≈0.83s），未实机调参。
5. 若焦点回来超过 1s 才发生光标恢复，强制活跃档已耗尽，仍可能慢 —— 未验证。

### 修复三（预览归位）
6. 真机验证：设置页预览在切窗口回来后的归位效果。
7. 无头探针只直接调用 `resync()`，**没有投递真实 WindowEvent**；
   「监听是否真的挂上」由源码断言 + `addNotify` 逻辑保证。
8. 预览在首次布局前（`placed=false`）不归位；正常使用不受影响。

## 遗留

1. 菜单/弹窗抢焦点仍可能产生 lost→gained，随后第一帧若有目标变化会被吸附
   （可加失焦时长阈值，未做）。
2. `RECOVERY_GAP_SECONDS(100ms) < IDLE_DELAY_MS(120ms)` 的日志噪声。
3. 两处设置类注释仍提已删除的 `MAX_DT`（仅注释）。
4. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.147（发布任务统一处理）。
