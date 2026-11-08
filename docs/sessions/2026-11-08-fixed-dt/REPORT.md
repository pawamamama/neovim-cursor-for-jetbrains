# REPORT · 2026-11-08 · 42 固定物理步长（0.9.144-fixed-dt）

> 执行会话报告。上游 PROMPT 见
> `C:\Users\wangw\AppData\Local\Claude-3p\side-session-notes\local_d5dd50a0-a3aa-4e40-ab5d-57f0f3afddb6\PLAN-41-2026-11-08.md`
> §7 / §6.1b。**未安装、未覆盖已装的 0.9.141、未改用户配置、未 push。**

## 结论

**完成。** 42 的唯一行为改动已落地：`CaretAnimator.physicsStepSeconds()` 由
`min(rawDt, MAX_DT)` 改为**恒返回 0.008s**；`recovery` 分支语义未动。
全量门禁 **ALL PASS**（`VCadence` 17/17），D0 零 diff，变异测试证明断言抓得住回退。
产物：`dist/neovide-cursor-0.9.144-fixed-dt.jar`。

- 分支：`claude/a-like-fixed-dt-170591`（应用为本次 worktree 追加了 `-170591` 后缀；
  任务书写的 `claude/a-like-fixed-dt` 即此分支）
- 基线：`817f73c`（含 leadingSnap）
- 提交：见本报告同提交（`git log -1`）

## 背景 / 为什么改

用户观察：**设置页的动画预览不卡，真实编辑器卡**。两边物理同源
（`TrailCorner` / `GlowIntensity`），差异在时间步长：

| | 时间步长 |
|---|---|
| `AnimationPreview` | 固定 `FRAME_MS / 1000 = 0.008s` |
| 编辑器（41 及以前） | `min(rawDt, MAX_DT)`，即真实间隔（6.9 / 15.57ms 交替，另有迟到帧） |

每帧推进量不等 ⇒ 即使 tick 节奏已很稳（A1 把 p90 从 19ms 压到 13ms），
形状变化仍是一顿一顿。42 让每帧推进量相等，与预览窗同构。

## 改动清单

| 文件 | 改了什么 | 行数 |
|---|---|---|
| `src/.../ui/CaretAnimator.java` | 新增 `PHYSICS_STEP_SECONDS = 0.008`；`physicsStepSeconds()` 恒返回它；**删除** `MAX_DT` 与 `maxDtSeconds()`；同步 `recovery` / `wakeUp` 两处注释 | +63 / −62 |
| `src/.../ui/CaretAnimatorProbe.java` | 删除 `maxDtSeconds()` 转发；更新 `physicsStepSeconds` 注释 | +2 / −6 |
| `tools/settings-probe/VCadence.java` | 重写为 42 契约：任意 rawDt 恒 8ms、recovery 常数与分支文本、调用点与预览同源 | +101 / −76 |
| `tools/settings-probe/build-v-probes.ps1` | 只更新 `VCadence` 上方用途注释（不改 `$mains`） | +4 / −4 |
| `docs/sessions/2026-11-08-fixed-dt/REPORT.md` | 本报告 | 新增 |

### 为什么删 `MAX_DT`

42 之后每帧恒为 8ms，迟到帧再也无法把大步长喂进弹簧 —— `MAX_DT` 这个
「真实间隔上限」概念失去意义，且 `physicsStepSeconds` 之外已无读者。
留一个无人读取的常量会让后来者误以为步长仍依赖它（纪律四-J ④）。
「前缘不会一帧归零」仍有断言守护：`VCadence` 断言 8ms < 20ms 前缘时长，
并用生产 `DampedSpring` 实证。

### `recovery` 语义（未改）

```java
boolean recovery = rawDt > RECOVERY_GAP_SECONDS;       // 0.1s
...
dt = (rawDt <= RECOVERY_STEP_CAP_SECONDS)              // 0.5s
        ? ACTIVE_DELAY_MS / 1000.0                     // 短停顿：8ms 分步
        : rawDt;                                       // 长停顿：一次性归位
```

42 之后短停顿的 8ms 与常规帧的 8ms 数值相同，但**分支本身、阈值、上限、
`smoothedIntervalMs` 重置与 `skipNextIntervalMeasurement` 全部原样**。
`wakeUp()` 里的 `lastNanos` 重置也保留：它现在服务的是 `recovery` 判据
（否则空闲期会被误判成一次 >100ms 停顿），防止两条路径语义混淆。

## 证据

### 门禁（唯一权威入口）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\a-like-fixed-dt-170591
```

关键输出（`build/gate-42-final.log`）：

```
VCadence                 0   17    0 RESULT: 17 passed, 0 failed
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

### 字节码复核（不是看源码，是看 jar 里的 class）

```bash
javap -p -c -cp dist/neovide-cursor-0.9.144-fixed-dt.jar \
  com.github.yyyolo7a79.neovidecursor.ui.CaretAnimator | grep -A8 physicsStepSeconds
```

```
  static double physicsStepSeconds(double);
    Code:
         0: ldc2_w        #3                  // double 0.008d
         3: dreturn
```

同一次 `javap` 还能看到 `tick()` 里 `invokestatic physicsStepSeconds:(D)D`，
以及紧随其后的 `ldc2_w 0.1d` + `dcmpl`（recovery 阈值）—— 调用点与恢复判据都在。

### 产物

```
路径    dist/neovide-cursor-0.9.144-fixed-dt.jar
大小    256,649 字节
SHA256  b41ddec432b16b4939f18a7ac5404c8b579840602fbee37b22f2c0c204f4e8c4
jar 内  <version>0.9.144-fixed-dt</version>
        <idea-version since-build="242" until-build="261.*" />
底包    已安装的 0.9.141-cadence-a（SHA256 8aea62…c72811，构建后复核未变）
```

## 反证 / 变异测试

把生产函数改回 `return Math.min(rawDtSeconds, 1.0 / 60);`（42 前的语义），
只重编译、不碰断言，结果：

```
VCadence                 1   12    5 RESULT: 12 passed, 5 failed
V-PROBES RESULT: FAILED（1 个探针未通过）
```

失败明细（直接运行变异后的 `VCadence`）：

```
FAIL  D-1 原始间隔 1.000ms 时步长仍为 8.000ms     [step=1.000000ms]
FAIL  D-1 原始间隔 30.000ms 时步长仍为 8.000ms    [step=16.666667ms]
FAIL  D-1 原始间隔 200.000ms 时步长仍为 8.000ms   [step=16.666667ms]
FAIL  D-1 原始间隔 2000.000ms 时步长仍为 8.000ms  [step=16.666667ms]
FAIL  D-11 physicsStepSeconds 必须直接返回固定常量（不得重新依赖 rawDt）
RESULT: 12 passed, 5 failed
```

注：8ms 那条仍绿是数学必然（`min(8ms, 16.67ms) = 8ms`），所以契约由
**其余四个 rawDt + 源码文本断言**共同锁住。还原后重跑门禁恢复 ALL PASS。

## 未验证项

1. **未实机运行**：42 的观感（连打 / 回收是否变顺）必须由用户装 jar 后对比
   37 / 41 / 42 三版，且**先把配置对齐**（`targetFps=144`、
   `crossShapeExperiment=true`、`cursorHeightRatio=0.9`）—— 决策会话负责补配置，
   本会话未改用户配置。
2. **recovery 分支未被执行**：探针只能锁常数与源码表达式（`tick()` 是私有且
   依赖真实编辑器），没有 runtime 级验证。
3. **未比较帧率**：没有测量固定步长下的实际 fps / 重绘耗时。
4. **未验证 125fps 与 144fps 的两种墙钟差异**（推算：144fps 慢约 15%）。

## 遗留

1. **两处注释仍引用已删除的 `MAX_DT`**（本次边界外，未改）：
   - `src/.../settings/NeovideCursorSettings.java:80-81, 1069-1072`
   - `src/.../ui/settings/NeovideCursorConfigurable.java:234, 241`
   它们是历史说明，行为无影响；按 §8.5 应标 `@stale`，建议随下一次设置类改动一并清理。
2. `tools/parity/run-audit.ps1:50` 仍在找 `MAX_DT = … / …`：它是一次性审计脚本，
   已不在门禁内；将来重跑会显示该项 DIFF（符合事实）。
3. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.144（发布任务统一处理）。

## 建议下一轮 PROMPT 的重点

1. 用户实机对比 37 / 41 / 42（同配置），记录「连打 / 回收 / 跨行」三项体感；
   若 42 有效，再决定是否把固定步长与 `targetFps` 解耦或提供开关。
2. 若 42 仍卡：转向绘制层（`setOpaque(false)` 合成成本、局部重绘与 EDT paint 合并），
   参考 PLAN §5.5 的备选路径。
3. 清理上述 `MAX_DT` 残留注释（设置类下次改动时顺手做，不单独开任务）。
