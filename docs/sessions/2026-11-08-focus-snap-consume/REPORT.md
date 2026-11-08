# REPORT · 2026-11-08 · 焦点归位消费时机修正（0.9.147）

> 执行会话报告。基线 `ac66ff6`（0.9.146）。**未安装、未覆盖已装的 0.9.146、未改用户配置、未 push。**
> 上游指令：本组 side-session 消息（用户实测缺陷 + 修法）。

## 结论

**完成。** 归位机会的消费时机从「下一次目标变化」改为「焦点获得后的第一帧」：
该帧目标若已变就吸附，无论变没变都在该帧结束时**无条件作废**机会。
这样焦点回来后的第一次按键恢复为正常动画。门禁 **ALL PASS**（`VFocusSnap` 22/22），
D0 零 diff。产物 `dist/neovide-cursor-0.9.147.jar`。

- 分支：`claude/a-like-fixed-dt-170591`
- 提交：见本报告同提交

## 根因（0.9.146 的缺陷）

0.9.146 的 `FocusSnapState.shouldSnap(targetDiffers)` 只在「目标变化」时返回 true，
而**消费也只发生在确实归位之后**：

```
focusLost → focusGained → pending=true
下一帧：若光标没动（目标未变）→ 不归位、pending 保留
用户第一次按键 → 这是「第一次目标变化」→ shouldSnap=true → 直接吸附、无动画
第二次按键 → pending 已清 → 正常
```

正是用户实测的「第一次按键像原生光标，第二下才正常」。

## 改了什么

| 文件 | 改动 |
|---|---|
| `ui/CaretAnimator.java` | `FocusSnapState` 去掉 `consume()`，新增 `endFrame()`（无条件 `pending=false`）；`tick()` 在 `refreshTarget(now)` **之后**调用 `focusSnap.endFrame()`（在 `activeTrails.isEmpty` / `isShowing` 等早退之前，快路径也覆盖）；`refreshTarget()` 删除 `snappedAny` 与循环后的条件消费；`shouldSnap(...)` 只决定「本帧要不要吸附」 |
| `tools/settings-probe/VFocusSnap.java` | 状态机断言按新语义重写；新增「第一帧未变 → 不归位且机会作废」「第一帧已变 → 归位一次，随后必须播动画」；源码断言改为 `endFrame` 无条件调用 + `consume/snappedAny` 必须不存在 |

### 新语义

```
focusLost → focusGained        → pending=true（重复 gained 不叠加）
焦点获得后的第一帧：
  目标已变 → trail.snapToTarget(...)（四角到位、速度清零、不播动画）
  目标未变 → 不吸附
  该帧结束 → endFrame() 无条件清 pending
之后的每一次目标变化           → 正常播动画（不再被归位）
```

`endFrame()` 放在 `tick()` 的 `refreshTarget()` 之后、所有早退分支之前，
所以即使这一帧走的是快速路径（`refreshTarget` 顶层/逐光标早退），机会也会被清掉。

## 关于 `MAX_DT`（按要求写清）

- **0.9.144 起生产代码里已经没有 `MAX_DT`**：42 固定步长版本把
  `physicsStepSeconds()` 改为恒返回 `1/120 s`，`MAX_DT` 与 `maxDtSeconds()`
  当场删除。`grep -rn "MAX_DT" src/main/java` 现在只剩
  `settings/NeovideCursorSettings.java` 与 `ui/settings/NeovideCursorConfigurable.java`
  的**历史注释**（不影响任何行为）。
- **跨行时长与 `MAX_DT` 无关**。0.9.146/0.9.147 的跨行节奏由两件事决定：
  1. 物理步长固定为 `1/120 s ≈ 8.333ms`；
  2. 用户设置的 `targetFps` 决定实际交付间隔（`1e9 / targetFps`）。
  两者不一致时动画在墙钟上按 `rawDt ÷ 8.333ms` 等比例变化
  （如 targetFps=144 时动画约快 20%，125 时约快 4%）。调 `MAX_DT` 既不可行
  （它已不存在），也不会改变跨行时长。

## 门禁与 D0

```
V-PROBES RESULT: ALL PASS
VFocusSnap              0   22    0
VRegr2                  1   13    2   ← 已知 informational，不计入失败门
D0: git diff --exit-code -- core/NeovideConfig.java → exit=0
```

### 变异测试（无条件 consume → 条件 consume）

把 `tick()` 里的 `focusSnap.endFrame();` 改成 `if (moved) { focusSnap.endFrame(); }`
（即退回「目标变化时才清」）：

```
VFocusSnap              1   21    1
  FAIL F-18 归位机会在每帧结束无条件清除（tick 里 focusSnap.endFrame()）
V-PROBES RESULT: FAILED（1 个探针未通过）
```

还原后重跑：`V-PROBES RESULT: ALL PASS`。

> 说明：状态机单测（F-4..F-7）验证的是 `endFrame()` 自身的语义；
> 「调用是否无条件」由接线断言 F-18/F-19 负责（删掉/加条件都会红）。
> 真实 Editor 上的按键行为仍需真机验证。

## 产物

```
路径    dist/neovide-cursor-0.9.147.jar
大小    258,338 字节
SHA256  88fc07950247725d671ae95bd1af8d5837e14cb6b8a1b99c7664581820da1cd2
jar 内  <version>0.9.147</version>，since-build=242 / until-build=261.*
底包    已安装的 0.9.146（SHA e0e3007d…3ea4；构建后复核未变）
```

> 上游消息写「已装 0.9.144」，实测本机已装是 **0.9.146**（jar 内
> `<version>0.9.146`，SHA `e0e3007d…`，mtime 10:17），与本轮底包一致。

字节码：`CaretAnimator$FocusSnapState` 现有
`onFocusLost / onFocusGained / snapPending / shouldSnap / endFrame`（无 `consume`）。

## 未验证项

1. **真机**：装 0.9.147 后，切窗口 >1s 再回来，第一次按键应正常有拖尾 ——
   需用户验证；本会话不安装、不操作 IDE。
2. **事件顺序风险**：若某些平台把「焦点获得」和「平台恢复光标」拆到不同事件循环
   （第一帧先到、目标还没变），机会会在那一帧作废，恢复光标的那一帧仍会播动画。
   本机日志（0.9.144）里两者同批（evt 18.619 → tick 18.646），未在 0.9.147 上复测。
3. 菜单/弹窗抢焦点的误触发仍存在（上一轮已记录）：lost→gained 后第一帧若有目标
   变化会被吸附。可加失焦时长阈值，本轮未加。

## 遗留

1. 上一轮：`RECOVERY_GAP_SECONDS(100ms) < IDLE_DELAY_MS(120ms)` 的日志噪声。
2. 上一轮：两处设置类注释仍提已删除的 `MAX_DT`（仅注释，无行为）。
3. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.147（发布任务统一处理）。
