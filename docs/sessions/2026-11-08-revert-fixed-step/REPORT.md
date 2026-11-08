# REPORT · 2026-11-08 · 撤回固定步长（0.9.149）

> 执行会话报告。基线 `ccc4c83`（0.9.147）。
> **未安装、未覆盖已装的 0.9.147、未改用户配置、未 push。**

## 结论

**完成。** 0.9.149 与 0.9.147 的差异**只有一处**：物理步长从「恒 `1/120 s`」
改回 `Math.min(rawDt, MAX_DT)`，`MAX_DT = 1/20 = 50ms`（v0.9.127 口径）。
其余（半边拖尾 / 焦点归位 / 焦点活跃档 / 预览 resync / A1 / A-like 代码）全部保留。
门禁 **ALL PASS**（`VCadence` 18/18），D0 零 diff。

## 与 0.9.147 的差异（只撤固定步长）

| 文件 | 0.9.147 | 0.9.149 |
|---|---|---|
| `ui/CaretAnimator.java` | `PHYSICS_STEP_SECONDS = 1.0/120.0`，`physicsStepSeconds` 恒返回它 | 删除 `PHYSICS_STEP_SECONDS`；恢复 `MAX_DT = 1.0/20`；`physicsStepSeconds` 返回 `Math.min(rawDtSeconds, MAX_DT)`；恢复探针访问器 `maxDtSeconds()` |
| `ui/CaretAnimatorProbe.java` | 无 `maxDtSeconds` | 恢复 `maxDtSeconds()` 转发 |
| `tools/settings-probe/VCadence.java` | 断言「任意 rawDt → 8.333ms」 | 按契约变更改回边界映射：1/8/30/200ms（+2s）→ 1/8/30/50/50ms；新增「50ms 上限的已知取舍」断言 |
| `build-v-probes.ps1` | VCadence 注释写「恒 1/120」 | 注释同步为「min(rawDt, 50ms)」 |

**行为差异**：0.9.147 的物理时间每帧固定推进 8.333ms，与交付间隔无关；
0.9.149 恢复为「推进真实间隔（上限 50ms）」，动画与墙钟重新同步。

### 保留项（未改动）

- `leadingSnap` / C2：开 → 短跳前缘两角 20ms；关 → `shortAnimationLength × trailFactors`
  原梯度；A-like 不受影响（`VShortSnap` 11/11、`VLeadingSnap` 16/16）。
- 焦点归位：机会只在「焦点获得后的第一帧」有效，该帧结束 `endFrame()` 无条件作废。
- 焦点唤醒活跃档：`focusGained` 立即 `wakeUp()` + 其后 120 帧强制活跃档（`VFocusSnap` 31/31）。
- 设置页预览 `resync()`：窗口聚焦 / 重新可见时四角归位、确保计时器运行。
- A1 视觉行判据、A-like 实验代码（默认关，未启用）。
- D0：`core/NeovideConfig.java` 零 diff。

## 探针（契约变更，非缺陷）

`VCadence` 重写为 18 条：

```
E-1   MAX_DT = 50ms
E-2   边界：1ms→1ms / 8ms→8ms / 30ms→30ms / 200ms→50ms / 2s→50ms
E-7   上限内的常规帧原样通过（6.9 / 8 / 15.57 / 30ms）
E-8   已知取舍：dt=50ms 时 A-like 的 20ms 前缘一帧归零（v0.9.127 同款）
E-9   对照：dt=8ms 时同一前缘不归零
E-10  后缘角（100ms）在 8ms 步长下保留 >70% 位移
E-11/12 recovery 100ms / 0.5s 未变
E-13..15 源码：tick 调 helper、无内联 Math.min(rawDt,…)
E-16  helper 必须是 min(rawDtSeconds, MAX_DT)，且不得再出现固定步长常量
E-17  recovery 两条步长表达式原样
E-18  预览 FRAME_MS 的帧在编辑器里步长相同（8ms 同源）
```

### 变异测试（去掉 clamp）

把 `return Math.min(rawDtSeconds, MAX_DT);` 改成 `return rawDtSeconds;`：

```
VCadence              1   15    3
  FAIL E-2 rawDt=200.0ms → 步长 50.0ms   [step=200.000ms]
  FAIL E-2 rawDt=2000.0ms → 步长 50.0ms  [step=2000.000ms]
  FAIL E-16 helper 必须实现 min(rawDt, MAX_DT)
V-PROBES RESULT: FAILED（1 个探针未通过）
```

还原后：`V-PROBES RESULT: ALL PASS`。

## 门禁与 D0

```
V-PROBES RESULT: ALL PASS
VCadence       0   18    0
VShortSnap     0   11    0
VLeadingSnap   0   16    0
VFocusSnap     0   31    0
VRegr2         1   13    2   ← 已知 informational，不计入失败门
D0: git diff --exit-code -- core/NeovideConfig.java → exit=0
```

## 产物

```
路径    dist/neovide-cursor-0.9.149.jar
大小    260,065 字节
SHA256  924f023da37ced73e7cd2597894a31098af9417cc89dc8de9836ff050015ad56
jar 内  <version>0.9.149</version>，since-build=242 / until-build=261.*
底包    已安装的 0.9.147（SHA 5a4b689f…d661，构建后复核未变）
```

字节码复核：`physicsStepSeconds` = `dload_0; ldc2_w 0.05d; invokestatic Math.min; dreturn`
（不存在固定步长常量）。

> 说明：上游消息写「与 147 的差异」，实测本机已装 = **0.9.147**（jar 内版本与 SHA
> `5a4b689f…` 核对过），与本轮底包一致。

## 未验证项

1. **真机观感**：撤回固定步长后，回收/连打的观感需用户装 0.9.149 对比
   （147 的「每帧均匀」与 149 的「跟随真实间隔」是两套时间模型）。
2. **50ms 上限的既有取舍回来了**：`dt ≥ 20ms` 时 A-like 跨行前缘会一帧归零
   （2026-11-07 曾用 `MAX_DT=16.67ms` 压掉）。A-like 默认关；若用户配置里
   `crossShapeExperiment=true`，跨行迟到帧的行为会回到 0.9.127 的样子。本轮按用户
   决定不改上限。
3. 未测实际 fps / 墙钟一致性。
4. 保留项（焦点归位/活跃档/预览 resync）的真机验证仍在 0.9.149 上未复测。

## 遗留

1. `MAX_DT=50ms` 与 `MAX_ADAPTIVE_DELAY_MS=40ms` 的旧契约关系（旧注释要求
   MAX_DT ≥ 40ms，现在满足：50 ≥ 40）。
2. 两处设置类注释仍提 `MAX_DT` —— 现与代码一致，无需再改。
3. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.149（发布任务统一处理）。
