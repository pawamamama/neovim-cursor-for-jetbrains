# REPORT · 2026-11-07 · A（C 已暂停）

> 状态：**A0+A1 已实现并产出 `0.9.141-cadence-a`；C2 已实现但按用户最新决定暂停、不作为本轮交付；未安装、未 push**
> 分支：`claude/a-like-cadence-fix-af9fc5`
> 基线：`a962cfc`（方向 B 已提交）；用户当前已装 `0.9.137-branch-diag`
> 施工依据：`PLAN-C-A-2026-11-07.md`（含 §7 执行边界）与后续「C 暂停、只做 A」通知

## 1. 结论

- **A0 + A1**：诊断字段与精确等待已实现，合并进同一个 jar；刷新率因数只做成纯函数 + 探针，**未接线**（P1 未拍板）。
- **本轮交付只有 A**：`0.9.141-cadence-a`（C 默认关），未安装。
- **C2 已暂停**：在收到「C 暂停」通知前，C2 已经实现并提交（`752d27e`），第二个 jar 也已产出；按最新决定，**它不是本轮交付物**，C 的定义与参数待明天重定。
- **未验证项**：IDE 内的 sleepLate/edtWait 分布、精确等待在 IDE 全负载下的 CPU、实机手感。详见 §11。

## 2. 分支与提交

| 步骤 | 提交 |
|---|---|
| B（MAX_DT） | `a962cfc` |
| A0 + A1 | `f90eaa2`（A0 字段与 A1 在同一批实现，合并提交；A0 本身不改行为） |
| C2（已暂停，不交付） | `752d27e` |

## 3. A0：测量字段

只在 `CursorDiag.enabled()`（即 `diagLogging=true`）时计算，关闭时保持 `-1`、零额外开销。

- `CaretAnimator.lastPostedNanos`：`RenderScheduler` 调用 `invokeLater` 前写入。
- `[tick]` 行在**行尾**追加两个字段（不破坏既有解析顺序）：
  - `sleepLate = posted - due`：调度线程睡过头多少；
  - `edtWait = run - posted`：投递后 EDT 排队多久。
- 原有 `dispatchLag = run - due` 保留，恒等于两者之和。

## 4. A1：精确等待

- `CaretAnimator.preciseWait`：只在**本帧有动画/移动**时置 true（`scheduleNextDue()` 写），静止/空闲保持 false。
- `RenderScheduler`：最早到期的那一个是动画帧时，走 `awaitUntil(due)`：
  - 剩余 > 2ms：`Thread.sleep(remainMs - 2)`；
  - 最后 2ms：`Thread.sleep(0)` + `onSpinWait()` 到点。
- `awaitUntil` 抽成包内静态方法，由 `RenderSchedulerProbe` 转发给 `VScheduler`，探针测生产实现。
- `fpsAlignedToRefresh(targetFps, refreshHz)`：向下取刷新率的整数因数（144→120、125→120、60→60、未知→原值）。**只做纯函数 + 探针，不接线**（P1 未拍板）。

### A0/A1 的离线实测（VScheduler S-2，200 次 8.33ms 等待）

```text
p50=0.001ms p90=0.002ms p99=0.004ms max=0.004ms
等待期间 CPU：2.8% 单核（cpu=47ms / wall=1666ms）
```

**注意**：这是探针进程内的测量，不等于 IDE 全负载下的表现；IDE 内的数据需要装 A jar 后由 `[tick]` 行采集。

## 5. C2：时间门控

- `SpringTrail`：
  - `BURST_WINDOW_NS = 80ms`；
  - `BURST_SNAP_ENABLED`：jar 默认开，`-Dneovide.cursor.burstSnap=false` 可关；
  - `lastJumpNanos`：每次目标变化时更新，`burst = 距上次变化 < 80ms`；
  - burst 标志下发给四角。
- `TrailCorner`：`setBurstSnap(boolean)`；**只在短跳分支**生效：burst 时 rank 最高的两个角（前缘）取 20ms，其余角仍按 `shortAnimationLength × trailFactors`。
- 跨行/大跨度分支不读 burst 标志。
- 探针 `VShortSnap`（12 条）与 `VAddSetting` 的 X-5c/X-5d（契约变更，见 §6）。

## 6. 契约变更（不是回归）

`VAddSetting` 的 X-5c 原先断言「连续 30 次 f 从不出现 20ms」。C2 的设计就是快速连发时前缘 20ms，故按新契约拆成两条：

- X-5c 慢速（间隔 200ms）：四角保持短跳金值；
- X-5d 快速（间隔 0）：恰好两个角 20ms，另外两个角保持金值。

X-6c 同步放宽：短跳分支允许在 `burstSnap` 保护下引用 20ms 常量，但仍不得含实验开关/对齐度计算。

## 7. 影响矩阵（C 暂停前的实现记录，不作为本轮交付结论）

> **C 已暂停，定义待定。** 下表只是暂停前用 `VShortSnap` 量到的参数，供明天重新讨论时参考；
> 本轮不据此下任何结论，也不要求按此验收。

四角时长顺序 = 短跳分支的 rank 0→3（VShortSnap 实测，k=2.0 / smooth=0.2 / slope=100）：

| 场景 | 间隔 | 四角时长 | 是否变化 |
|---|---|---|---|
| 简单输入（键盘） | >80ms | 110 / 93.5 / 75.9 / 63.8 ms | 不变（Q-1） |
| 逐个删除 | >80ms | 110 / 93.5 / 75.9 / 63.8 ms | 不变（Q-1） |
| 快速连打 / 长按删除 | <80ms | 110 / 93.5 / **20 / 20** ms | 前缘两角变化（C2 目标） |
| 跨行 / 大跨度 | 任意 | 100 / 72 / 42 / 22 ms | 不受 C 影响（Q-3） |
| IME 选字 | 未实测 | 未实测 | 若相邻目标变化 <80ms 会命中 burst |
| Tab / End / Home | 未实测 | 未实测 | 单次按键通常 >80ms；按住连发可能命中 |
| 块选区（键盘 Shift+方向） | 未实测 | 未实测 | 连按 <80ms 可能命中 |
| 鼠标拖动 | 推断 <80ms | 前缘两角 20ms | **会命中 burst** |

**鼠标拖动的证据**：现有 diag 日志（`neovide-cursor-diag-28612.log`）中 4,312 个 `note=ok` 帧的 `rawDt`：
`p50=6.93ms / p90=12.45ms / p99=46.19ms`，均 < 80ms。拖动时每帧都会产生目标变化，因此推断会命中 burst。
**这是推断，不是直接测量鼠标事件间隔；未实测拖动形状。**

**缎带宽度**：诊断笔记 §3 的离线模拟给出「IDEA 现行 ≈25.7px；加 20ms 前缘吸附 ≈39.3px（+53%）」。
本轮**未实机测量 C2 的宽度**。

## 8. 门禁 / D0 / 变异

- 全量门禁：120 个注册探针 ALL PASS（0 红）；`VScheduler` 10/0；`VShortSnap` 12/0。
- D0：`git diff --exit-code -- .../core/NeovideConfig.java` → `D0_EXIT=0`。
- 变异：
  - M-A：`fpsAlignedToRefresh` 直接返回原值 → `S-1a/S-1b` 红；
  - M-C：burst 时后缘也吸附（`rank >= 0`）→ `Q-2a` 红（两条）。
- 恢复后重跑门禁 ALL PASS。

## 9. 产物

**本轮交付（只有 A）**

| jar | 路径 | 大小 | SHA256 | jar 内版本 |
|---|---|---|---|---|
| A | `dist/neovide-cursor-0.9.141-cadence-a.jar` | 256,205 B | `39489369e51bdef4ae3135b7b17b618997f5166b3465d06080972330b1a6cbe2` | `0.9.141-cadence-a` |

**不作为本轮交付**：`dist/neovide-cursor-0.9.142-cadence-ac.jar`（A+C2，C 默认开）是在收到
「C 暂停」通知前产出的，SHA256 `ea117e7348513539133d079677051176cd8001ac729b0e52ca60d204d49364aa`，
jar 内版本 `0.9.142-cadence-ac`；C 已暂停，请勿据此验收。

两个 jar 均为「底包 = 当时已安装的 0.9.139 jar」构建，未安装、未覆盖用户 IDEA。

## 10. 建议的 A/B 动作（只针对 A）

1. **先把目标帧率设回 144**：当前 `NeovideCursorSettings.xml` 里没有 `targetFps` 字段，
   实际大概率是默认 125。与 0.9.137 做 A/B 前，请先在设置面板把目标帧率设成 144，
   保证两边帧率一致；否则对比结果里会混入帧率差异。
2. **装 A 版**（`0.9.141-cadence-a`），与 `0.9.137-branch-diag` 对比：
   - 重点看：单次 Enter、跨行、连续输入是否更稳；
   - C 行为与 0.9.137 相同（A jar 默认关），便于隔离 A 的效果；
   - 若 `diagLogging=true`，从 `neovide-cursor-diag-*.log` 的 `[tick]` 行读 `sleepLate=` / `edtWait=`，判断 A1 是否真的兑现。
3. 装前退出 IDEA；jar 由用户手动安装，本会话不执行安装。

## 11. 未验证项

- IDE 全负载下 A1 的 `sleepLate` / `edtWait` 分布（需装 A jar 后采集）。
- 精确等待在 IDE 内的 CPU 占用（离线探针为 2.8% 单核，不代表 IDE 全负载）。
- 实机手感（用户验收，本报告不做判断）。
- A1 的刷新率因数未接线（P1 未拍板）。
- 基线环境：用户当前已装 `0.9.137-branch-diag`；`targetFps` 当前不在 XML 中（默认 125），
  A/B 前需先设回 144。
- **C 已暂停，定义待定**：`VShortSnap`/C2 的代码与参数保留在分支上，不作为本轮结论。
