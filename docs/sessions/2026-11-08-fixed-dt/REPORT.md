# REPORT · 2026-11-08 · 42 固定物理步长（0.9.144-fixed-dt）

> 执行会话报告。上游 PROMPT 见
> `C:\Users\wangw\AppData\Local\Claude-3p\side-session-notes\local_d5dd50a0-a3aa-4e40-ab5d-57f0f3afddb6\PLAN-41-2026-11-08.md`
> §7 / §6.1b；步长口径按 2026-11-08 决策会话的**更正**执行。
> **未安装、未覆盖已装的 0.9.141、未改用户配置、未 push。**

## 结论

**完成（按更正后的口径）。** 42 的唯一行为改动：`CaretAnimator.physicsStepSeconds()`
由 `min(rawDt, MAX_DT)` 改为**恒返回 `1/120 s ≈ 8.333ms`**（120fps 目标）；
`recovery` 分支语义未动。全量门禁 **ALL PASS**（`VCadence` 18/18），
D0 零 diff，变异测试 6 条变红。产物：`dist/neovide-cursor-0.9.144-fixed-dt.jar`。

- 分支：`claude/a-like-fixed-dt-170591`（任务书名的 `claude/a-like-fixed-dt`）
- 基线：`817f73c`（含 leadingSnap）
- 提交：见本文件同提交；前一版（8ms 口径）在同一分支上一提交，已被本提交取代

## 更正记录（诚实原则）

1. **步长值**：初版按上游任务写 0.008s（8ms）；决策会话 2026-11-08 更正为
   **1/120 s = 8.333ms**（120fps 目标）。本报告与代码均为更正后口径。
2. **墙钟方向**（我在初版报告里写反了，直接更正）：
   固定步长 `dt`、真实交付间隔 `rawDt` 时，动画墙钟时长 = 标称时长 × `rawDt / dt`。
   - 交付 120fps（8.333ms）→ 比值 1 → **实时**；
   - 交付 144fps（6.944ms）→ 比值 0.833 → 墙钟**缩短约 17%**，动画**更快**（不是更慢）；
   - 交付 60fps（16.67ms）→ 比值 2 → 动画**慢一倍**（掉帧时等比例变慢，不跳帧）。
   初版报告沿用了「144fps 时慢约 15%」的说法，方向错误，此处作废。

## 背景 / 为什么改

用户观察：**设置页的动画预览不卡，真实编辑器卡**。两边物理同源
（`TrailCorner` / `GlowIntensity`），差异在时间步长：

| | 时间步长 |
|---|---|
| `AnimationPreview` | 固定 `FRAME_MS / 1000 = 0.008s`（125fps 近似） |
| 编辑器（41 及以前） | `min(rawDt, MAX_DT)`，即真实间隔（6.9 / 15.57ms 交替，另有迟到帧） |
| **编辑器（42）** | **固定 `1/120 s ≈ 8.333ms`（120fps 目标）** |

每帧推进量不等 ⇒ 即使 tick 节奏已很稳（A1 把 p90 从 19ms 压到 13ms），
形状变化仍是一顿一顿。42 让每帧推进量相等。

## 改动清单

| 文件 | 改了什么 | 行数 |
|---|---|---|
| `src/.../ui/CaretAnimator.java` | 新增 `PHYSICS_STEP_SECONDS = 1.0 / 120.0`；`physicsStepSeconds()` 恒返回它；**删除** `MAX_DT` 与 `maxDtSeconds()`；同步 `recovery` / `wakeUp` 注释 | +64 / −62 |
| `src/.../ui/CaretAnimatorProbe.java` | 删除 `maxDtSeconds()` 转发；更新 `physicsStepSeconds` 注释 | +2 / −6 |
| `tools/settings-probe/VCadence.java` | 重写为 42 契约（18 条）：任意 rawDt 恒 1/120 s、取值=120fps、8.333ms<20ms 前缘、recovery 常数与分支文本、调用点、预览差 <0.5ms | +120 / −78 |
| `tools/settings-probe/build-v-probes.ps1` | 只更新 `VCadence` 上方用途注释（不改 `$mains`） | +4 / −4 |
| `docs/sessions/2026-11-08-fixed-dt/REPORT.md` | 本报告 | 改写 |

### 为什么删 `MAX_DT`

42 之后每帧恒为 1/120 s，迟到帧再也无法把大步长喂进弹簧 —— `MAX_DT` 这个
「真实间隔上限」概念失去意义，且 `physicsStepSeconds` 之外已无读者。
留一个无人读取的常量会让后来者误以为步长仍依赖它（纪律四-J ④）。
「前缘不会一帧归零」仍有断言守护：`VCadence` 断言 8.333ms < 20ms 前缘时长，
并用生产 `DampedSpring` 实证。

### `recovery` 语义（未改）

```java
boolean recovery = rawDt > RECOVERY_GAP_SECONDS;       // 0.1s
...
dt = (rawDt <= RECOVERY_STEP_CAP_SECONDS)              // 0.5s
        ? ACTIVE_DELAY_MS / 1000.0                     // 短停顿：8ms 分步
        : rawDt;                                       // 长停顿：一次性归位
```

**注意**：短停顿分支仍用 `ACTIVE_DELAY_MS = 8ms`（而不是新的 8.333ms）——
按任务口径「recovery 语义不变」保留原值。两者相差 4%，仅影响停顿后的
补放步数（最多 62 步），不影响常规动画帧。`wakeUp()` 里的 `lastNanos`
重置也保留：它现在服务 `recovery` 判据（否则空闲期会被误判成一次 >100ms 停顿）。

## 证据

### 门禁（唯一权威入口）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\a-like-fixed-dt-170591
```

关键输出（`build/gate-42-120.log`）：

```
VCadence                 0   18    0 RESULT: 18 passed, 0 failed
V-PROBES RESULT: ALL PASS
```

- `VRegr2` 仍是 Exit 1 / 13 pass / 2 fail —— 项目已知的 **informational**
  （文档明确不计入失败门，见 CLAUDE.md §二；本次未动它）。
- 全量门禁串行执行，未与任何其它会话并发。

### D0

```bash
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
# exit=0（零 diff）
```

### 字节码复核（看 jar 里的 class，不看源码）

```bash
javap -p -c -cp dist/neovide-cursor-0.9.144-fixed-dt.jar \
  com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator | grep -A6 physicsStepSeconds
```

```
  static double physicsStepSeconds(double);
    Code:
         0: ldc2_w        #3                  // double 0.008333333333333333d
         3: dreturn
```

同一次 `javap` 还能看到 `tick()` 里 `invokestatic physicsStepSeconds:(D)D`，
以及紧随其后的 `0.1d` 比较（recovery 阈值）—— 调用点与恢复判据都在。

### 产物

```
路径    dist/neovide-cursor-0.9.144-fixed-dt.jar
大小    256,656 字节
SHA256  d70fecf58668bd62c79c269bce671519997907f7f644bfee7be068e10d45c6de
jar 内  <version>0.9.144-fixed-dt</version>
        <idea-version since-build="242" until-build="261.*" />
底包    已安装的 0.9.141-cadence-a（SHA256 8aea62…c72811，构建后复核未变）
```

> 同名的初版（8ms 口径）jar 已被本版覆盖；其 SHA256 为
> `b41ddec4…e8c4`，仅存于 git 历史，不再作为交付物。

## 反证 / 变异测试

把生产函数改回 `return Math.min(rawDtSeconds, 1.0 / 60);`（42 前语义），
只重编译、不碰断言：

```
VCadence                 1   12    6 RESULT: 12 passed, 6 failed
V-PROBES RESULT: FAILED（1 个探针未通过）
```

失败明细（直接运行变异后的 `VCadence`）：

```
FAIL  D-1 原始间隔 1.000ms 时步长仍为 8.3333ms    [step=1.000000ms]
FAIL  D-1 原始间隔 8.000ms 时步长仍为 8.3333ms    [step=8.000000ms]
FAIL  D-1 原始间隔 30.000ms 时步长仍为 8.3333ms   [step=16.666667ms]
FAIL  D-1 原始间隔 200.000ms 时步长仍为 8.3333ms  [step=16.666667ms]
FAIL  D-1 原始间隔 2000.000ms 时步长仍为 8.3333ms [step=16.666667ms]
FAIL  D-11 physicsStepSeconds 必须直接返回固定常量（不得重新依赖 rawDt）
RESULT: 12 passed, 6 failed
```

还原后重跑门禁恢复 **ALL PASS**。

## 未验证项

1. **未实机运行**：42 的观感（连打 / 回收是否变顺）必须由用户装 jar 后对比
   37 / 41 / 42 三版，且**先把配置对齐**（`targetFps=120`、
   `crossShapeExperiment=true`、`cursorHeightRatio=0.9`）—— 配置由决策会话改，
   本会话未改用户配置。
2. **recovery 分支未被执行**：探针只能锁常数与源码表达式（`tick()` 私有且依赖
   真实编辑器），没有 runtime 级验证。
3. **未比较帧率**：没有测量固定步长下的实际 fps / 重绘耗时。
4. **未验证 120 / 125 / 144fps 的墙钟差异**（推算见「更正记录」）。

## 遗留

1. **两处注释仍引用已删除的 `MAX_DT`**（本次边界外，未改）：
   - `src/.../settings/NeovideCursorSettings.java:80-81, 1069-1072`
   - `src/.../ui/settings/NeovideCursorConfigurable.java:234, 241`
   仅注释，行为无影响；按 §8.5 应标 `@stale`，建议随下次设置类改动清理。
2. `tools/parity/run-audit.ps1:50` 仍在找 `MAX_DT = … / …`：一次性审计脚本，
   不在门禁内；将来重跑会显示该项 DIFF（符合事实）。
3. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.144（发布任务统一处理）。
4. recovery 短停顿仍用 8ms（`ACTIVE_DELAY_MS`），与常规帧 8.333ms 差 4%；
   若下一轮认为应统一，属于新决策，不在本次范围内。

## 建议下一轮 PROMPT 的重点

1. 用户实机对比 37 / 41 / 42（同配置：120fps / cross=true / 高度 0.9），
   记录「连打 / 回收 / 跨行」三项体感；若 42 有效，再决定是否提供开关。
2. 若 42 仍卡：转向绘制层（`setOpaque(false)` 合成成本、局部重绘与 EDT paint
   合并），参考 PLAN §5.5 的备选路径。
3. 顺手清理 `MAX_DT` 残留注释（不单独开任务）。
