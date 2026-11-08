# REPORT · 2026-11-08 · leadingSnap 接线（前缘贴合 / 半边拖尾）

> 状态：**实现完成、门禁全绿、D0 零 diff、jar 已产出；未安装、未 push**
> 分支：`claude/a-like-cadence-fix-af9fc5`
> 基线：`a4a3a66`（41 = A0+A1+C2 已提交）
> 施工依据：本轮 PROMPT（用户方案 2.2）

## 1. 结论

`leadingSnap` 已接线：**非短跳、且 `crossShapeExperiment=false`** 的跨行/大跨度路径上，
对齐度 `> 0.5` 的前缘角固定 **0ms**（独立于 `trailSize`）；短跳与 A-like 路径逐位不变。

本轮只产出 jar，未安装、未覆盖用户 IDEA。

## 2. 提交

| 内容 | 提交 |
|---|---|
| leadingSnap 接线 | `d94fd4d` |

## 3. 改动清单

| 文件 | 改了什么 |
|---|---|
| `core/TrailCorner.java` | 新增私有 `leadingSnap` + public `setLeadingSnap(boolean)`；`jump()` 的 else 分支（非短跳、非 A-like）在 `calculateDirectionAlignment > 0.5` 时把 `animationLength` 设为 0 |
| `ui/SpringTrail.java` | 新增包内 `setLeadingSnap(boolean)`，转发给四角 |
| `ui/CaretAnimator.java` | 新增 `leadingSnap` 字段；`syncGlobalSettings()` 从 State 读取、catch 重置；两处 `trail.setLeadingSnap(...)` 下发 |
| `ui/settings/AnimationPreview.java` | 新增 `leadingSnap` 字段 + `setLeadingSnap`（仅 CROSS 模式消费）+ `leadingSnapForProbe`；`pushTarget` 里逐角下发 |
| `ui/settings/NeovideCursorConfigurable.java` | 推送 `preview.setLeadingSnap(pending.leadingSnap)`；`crossTrailSizeEnabled` 叠加 `!leadingSnap`（`graphReset` 与 `syncCrossTrailSizeEnabled` 两处）；复选框点击后调用 `syncCrossTrailSizeEnabled()` |
| `resources/messages/*.properties` | `settings.comment.leadingSnap` 去掉「待实现」，改为实际语义（中/英） |
| `tools/settings-probe/VLeadingSnap.java` | L-21 改为「短跳 true/false 逐位相同」；L-22 从「行为层零消费点」改为「接线落点守门」；新增 L-23..L-26 |

## 4. 影响

**受影响（只有这一条路径）**

- 非短跳、且 `crossShapeExperiment=false` 的跨行 / 大跨度移动；
- 对齐度 `> 0.5` 的前缘角：`animationLength = 0`（`DampedSpring` 首句直接归零 → 瞬时到位）；
- `trailSize` 值保留，但在此路径上不再参与前缘计算。

**不受影响**

- 单行短跳（打字 / 逐字删除 / 同行小跳）：`VLeadingSnap` L-21 实测 true/false 逐位相同；
- A-like 实验路径（`crossShapeExperiment=true`）：L-25 实测 true/false 逐位相同；
- 后缘角（`rank < 2` 或未命中对齐度阈值）：仍走原三档公式；
- 预设域 / State 字段语义 / `NeovideConfig`（D0 零 diff）。

**一个必须知道的事实**

默认 `trailSize = 1.0` 时，原公式 `leading = animationLength × (1 - trailSize)` 本来就是 0ms。
因此 `leadingSnap` 在默认配置下**没有可见差异**；只有用户把「拖尾密度」调到 `< 1.0`
时，本开关才会把前缘重新压回 0ms。实测（`VLeadingSnap` L-23/L-24，`trailSize=0.5`）：

```text
关（false）：rank0=100ms / rank1=75ms / rank2=50ms / rank3=50ms（原公式）
开（true） ：rank0=100ms / rank1=75ms / rank2=0ms  / rank3=0ms
```

## 5. 门禁 / D0 / 变异

- 全量门禁：`ALL PASS`（120 个注册探针；`VLeadingSnap 16/0`）
- D0：`git diff --exit-code -- .../core/NeovideConfig.java` → `D0_EXIT=0`
- 变异：
  - M-1：`animationLength = 0.0` → `0.02`（0ms 改 20ms）→ `L-23` 红；
  - M-2：去掉 `leadingSnap &&`（无条件 0ms）→ `L-24` 红（关时也不再等于原公式）；
  - 恢复后重跑门禁 `ALL PASS`。

## 6. 产物

| jar | 路径 | 大小 | SHA256 | jar 内版本 |
|---|---|---|---|---|
| leadingSnap | `dist/neovide-cursor-0.9.143-leading-snap.jar` | 256,724 B | `e2e80192ec6017494868c6495e82b1755863882fda87510b44b156aba2d4bda3` | `0.9.143-leading-snap` |

底包 = 当前已安装的 `0.9.137-branch-diag` jar；**未安装、未覆盖用户 IDEA**。

## 7. 未验证项

- **实机观感**：未安装；0ms 前缘在真机上的观感（是否出现「半边拖尾」、是否盖住字符）需用户验收。
- **默认配置下无差异**：用户当前若 `trailSize=1.0`，开关不会带来可见变化（见 §4）；验收时需先把「拖尾密度」调低。
- **设置页预览**：`AnimationPreview` 的 CROSS 预览已接线，但未逐像素核对预览与真机一致。
- **置灰的实际视觉**：探针断言的是 `crossTrailSizeEnabled` GraphProperty（`addSlider` 的 enabledIf 输入），
  未直接断言 `JSlider.isEnabled()` 的最终渲染。
- **鼠标拖动**：走非短跳分支时会受本开关影响；未实测拖动形状。
