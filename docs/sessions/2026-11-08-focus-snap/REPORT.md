# REPORT · 2026-11-08 · 焦点归位（0.9.146）

> 执行会话报告。基线 `32d053c`。**未安装、未覆盖已装的 0.9.144、未改用户配置、未 push。**
> 上游指令：本组 side-session 消息（用户批准任务 B 的修复）。

## 结论

**完成。** 切窗口回来后的**第一次目标变化**改为直接吸附：四角一步到位、速度清零、
不播动画。触发点经日志复核确认是**焦点回来时平台恢复光标**（不是 `wasHidden`、
不是恢复分支）。正常输入与大跳不受影响。门禁 **ALL PASS**，D0 零 diff。
产物 `dist/neovide-cursor-0.9.146.jar`。

- 分支：`claude/a-like-fixed-dt-170591`
- 提交：见本报告同提交

## 触发点复核（先取证，后改）

日志：`neovide-cursor-diag-30572.log`（0.9.144 实机会话）。

```
16:57:17.8–18.4  id=1685196501 连续 tick，全程 showing=true（不是隐藏路径）
16:57:17.844     [geom] vp=4:3  target=(49,189)
16:57:18.619     [evt]  type=pos vp=6:56 offset=140 stampChanged=true   ← 光标被平台恢复
16:57:18.646     [geom] vp=6:56 target=(897,273)                        ← 目标跳 848px
16:57:18.646     [tick] rawDt=168.959 dt=8.000 recovery=true（recovery 仅使单帧 8.000 vs 8.333）
16:57:18.661     [trail] c0=(166.5,181.8) off=733.1 → 其后约 15 帧收敛
```

- 编辑器**始终可见且在正常 tick**，所以 `wasHidden` / `not-showing` 路径不成立。
- `recovery` 触发过，但只让一帧从 8.333ms 变 8.000ms（差 0.333ms），不是「慢」的来源。
- 慢的来源是：光标被平台恢复到一个远位置（4:3 → 6:56），四角仍停在旧位置，
  弹簧按配置时长（本会话 `animationLength=0.13s`）把 848px 老实走完。
- 这正是「切窗口 >1s 再回来、第一次 Enter 回收变慢」的形态 —— 按焦点方向修。

## 改了什么

| 文件 | 改动 |
|---|---|
| `ui/CaretAnimator.java` | 新增 `FocusSnapState` 状态机（public static 嵌套，纯逻辑）+ `focusSnap` 字段；给 `content` 挂 `FocusAdapter`（lost→记账，gained→布置一次归位）；`refreshTarget()` 目标下发点：`shouldSnap(targetDiffers)` 为真时 `trail.snapToTarget(...)` 并 `consume()`；构造失败与 `dispose()` 都摘除监听 |
| `ui/SpringTrail.java` | 新增 `targetDiffers(...)`（只读判据，与 `setTarget` 早退条件一致）与 `snapToTarget(cx,cy,w,h)`（更新目标 + 立即就位，不设 `jumped`） |
| `tools/settings-probe/VFocusSnap.java` | 新增 20 条：状态机 10 条 + 生产 `SpringTrail` 归位行为 4 条 + 源码接线 6 条 |
| `tools/settings-probe/VFadeTick.java` | D-9 的源码锚点从 `if (trail.setTarget(...))` 改为 `if (targetChanged) {`（契约变更：目标下发点现在同时覆盖普通移动与归位；断言意图不变） |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 探针数 121→122、文件 136→137、注册 120→121、总行数 37,057→37,672；探针通过数同步（VCadence 18 / VShortSnap 11 / VFocusSnap 20） |
| `tools/settings-probe/build-v-probes.ps1` | `$mains` 登记 `VFocusSnap` |

### 状态机语义（纯逻辑，探针直接驱动）

```
初始：pending=false
focusGained（没丢过）      → 不归位
focusLost → focusGained    → pending=true
shouldSnap(false)          → false，且 pending 保留（空帧不吃掉机会）
shouldSnap(true)           → true
consume() 第一次 → true；第二次 → false（只归位一次）
再次 lost→gained            → 可再次归位；重复 gained 不叠加
无焦点事件连续 30 次目标变化 → 永不归位
```

### 正常大跳为什么不受影响

归位只在 `pending` 为真时发生，而 `pending` 只由 `focusLost → focusGained` 置位；
正常打字、Ctrl+End、鼠标跳转都不会产生这对事件。探针 F-14 用生产 `SpringTrail`
实测：无焦点事件时，100 → 900px 的跳变仍然 `update()` 返回 true（在动画中）。

## 门禁与 D0

```
V-PROBES RESULT: ALL PASS
VFocusSnap              0   20    0
VDocCheck               0    4    0
VFadeTick               0   45    0
VRegr2                  1   13    2   ← 已知 informational，不计入失败门
D0: git diff --exit-code -- core/NeovideConfig.java → exit=0
```

### 变异测试（删掉归位调用）

把 `refreshTarget()` 里的归位分支整段删除（退回只调 `setTarget`）：

```
VFocusSnap              1   18    2
  FAIL F-16 目标下发点接上状态机（shouldSnap + targetDiffers）
  FAIL F-17 归位调用存在（trail.snapToTarget(cx, cy, w, h)）
V-PROBES RESULT: FAILED（1 个探针未通过）
```

还原后重跑：`V-PROBES RESULT: ALL PASS`。

> 说明：删掉调用后，状态机单测仍然全绿（它测的是逻辑本身），
> 因此这里由**接线断言**（F-16/F-17）负责抓住「代码存在但没接上」的情况。
> 真实 Editor 上的端到端行为需要真机验证（见未验证项）。

## 产物

```
路径    dist/neovide-cursor-0.9.146.jar
大小    258,418 字节
SHA256  e0e3007dbbf402b15aa52e139b3f90f02f5563a7d4501eb6711e69a90f4b3ea4
jar 内  <version>0.9.146</version>，since-build=242 / until-build=261.*
底包    已安装的 0.9.144-fixed-dt（SHA d70fecf5…45c6de，构建后复核未变）
```

字节码复核：

```
CaretAnimator$FocusSnapState：onFocusLost / onFocusGained / snapPending / shouldSnap / consume
SpringTrail：snapToTarget() / targetDiffers(double,double,double,double) / snapToTarget(double,double,double,double)
```

## 未验证项

1. **真机端到端**：切窗口 >1s 再回来、立刻 Enter —— 需要用户装 0.9.146 验证。
   本会话不安装、不操作 IDE。
2. **焦点监听是否落在正确组件**：挂在 `editor.getContentComponent()` 上；
   若该组件在用户环境下收不到 focus 事件，修复不会生效（也不会更差）。
3. **误触发风险**：菜单 / 弹窗 / 对话框抢焦点也可能产生 lost→gained，随后第一次
   光标移动会被吸附（少一段拖尾）。若实机可感，可加「失焦时长阈值」（如 >500ms）
   再决定是否归位 —— 本轮按指令未加。
4. **多光标**：同一帧多个光标目标都变化时会被一起吸附（`consume` 在循环后统一做），
   未单独实测。
5. 触发点证据只来自一次会话的一个编辑器实例；不同平台版本的焦点/光标恢复时序
   可能不同。

## 遗留

1. `RECOVERY_GAP_SECONDS=100ms < IDLE_DELAY_MS=120ms`：隐藏/空闲 tick 每帧判
   `recovery=true`（日志噪声，不影响观感）。上一轮已记录，未改。
2. 上一轮遗留：两处设置类注释仍提已删除的 `MAX_DT`（仅注释）。
3. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.146（发布任务统一处理）。
