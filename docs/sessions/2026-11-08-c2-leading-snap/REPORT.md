# REPORT · 2026-11-08 · C2 改接 leadingSnap（0.9.145）

> 执行会话报告。**未安装、未覆盖已装的 0.9.144、未改用户配置、未 push。**
> 上游指令：本组 side-session 消息（任务 A / 任务 B）。

## 结论

- **任务 A：完成。** 短跳前缘锁定（原 C2）改由 `leadingSnap` 开关控制，
  已删除 80ms 时间门控；开 → 单字 / 慢速输入前缘两角都 20ms；默认关 → 原梯度逐位不变；
  跨行与 A-like 路径不受影响。
- **任务 B：完成取证，结论是「recovery 不是主因」，本轮不改代码。**
  证据见 §B；可选的更稳改法给出取舍，等决策会话/用户拍板。
- 门禁 **ALL PASS**（`VShortSnap` 11/11、`VLeadingSnap` 16/16、
  `VCrossShapeExperiment` 44/44、`VAddSetting` 6/6），D0 零 diff。
- 产物：`dist/neovide-cursor-0.9.145.jar`（底包 = 已装 0.9.144）。

## 任务 A：C2 → leadingSnap

### 改了什么

| 文件 | 改动 |
|---|---|
| `core/TrailCorner.java` | 短跳分支判据 `burstSnap` → `leadingSnap`；删除 `burstSnap` 字段 / `setBurstSnap` / `isBurstSnapForProbe`；`leadingSnap` 的 javadoc 改为「短跳 20ms + 跨行 0ms」两路径 |
| `ui/SpringTrail.java` | 删除 `BURST_WINDOW_NS` / `BURST_SNAP_ENABLED` / `lastJumpNanos` 与 `setTarget()` 的 burst 计算；`setLeadingSnap` 只更新注释 |
| `ui/settings/AnimationPreview.java` | `setLeadingSnap` 去掉「只有 CROSS 预览消费」的限制 —— 短跳也读它，单行预览必须同步（陷阱 6） |
| `messages/*.properties`（zh/en） | 开关说明同步：「单行输入/删除 → 前缘 20ms；跨行/大跨度 → 0ms」 |
| `CLAUDE.md` §7.1 | 更正「已回退、勾选不改变观感」的过期描述（保留 2026-11-01 历史段落） |
| `tools/settings-probe/VShortSnap.java` | 重写为 11 条：关=原梯度、开=前缘 20ms、**间隔 120ms 的慢速输入仍 20ms**、A-like 不变、跨行实验关仍 0ms、时间门控符号已删除、短跳分支读开关 |
| `VLeadingSnap.java` | L-21 改为「开→2×20ms、后缘与关逐位相同；关→无 20ms」；L-22 改为「短跳与跨行读它、A-like 不读、四个下发点齐全」 |
| `VAddSetting.java`（内含 `VCrossShapeExperiment`） | X-5c/X-5d 改为按开关断言；X-6c 增加「短跳分支不得有时间门控符号」 |

### 行为矩阵（生产 `TrailCorner.jump` 实测，短跳）

```
leadingSnap=false：110.0 / 93.5 / 75.9 / 63.8 ms   （原梯度，逐位不变）
leadingSnap=true ：110.0 / 93.5 / 20.0 / 20.0 ms   （前缘两角锁定 20ms）
慢速输入（两次 jump 间隔 120ms）：
  false → 110.0 / 93.5 / 75.9 / 63.8 ms
  true  → 110.0 / 93.5 / 20.0 / 20.0 ms   （时间门控已不存在）
```

### 取舍 / 副作用

- `-Dneovide.cursor.burstSnap=false` **不再存在**（它只服务旧的 burst 开关与
  探针构建）。若外部脚本用过它，需要改。仓库内无其它引用。
- 开关默认 false，所以**不勾选时行为与 0.9.144 完全一致**（X-5c / S-1 逐位断言）。
- 预览窗的 INLINE 模式现在也接收 `leadingSnap` —— 否则设置页预览与真机分家。
- 「前缘 20ms」是正时长、走弹簧（不是 0ms 瞬移）；跨行的 0ms 语义未变。

### 变异测试（删掉开关读取）

把条件改成 `if (false && leadingSnap && rank >= …)` 后重编译、不碰断言：

```
VShortSnap              1   9   2   （S-2 / S-3 红）
VLeadingSnap            1  15   1   （L-21 红）
VCrossShapeExperiment   1  43   1   （X-5d 红）
V-PROBES RESULT: FAILED（3 个探针未通过）
```

还原后重跑：`V-PROBES RESULT: ALL PASS`。

## 任务 B：切窗口回来后第一次 Enter 的回收变慢

### 取证材料

- 已装 jar 实测：`0.9.144-fixed-dt`，SHA `d70fecf5…45c6de`
  （普通帧 `dt=8.333` 证明日志确实来自 42 固定步长版）。
- 日志：`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-30572.log`
  （13.6 MB，47,113 条 `[tick]`，本次会话全天）。
- 所有 12 条 `[boot]` 都是 `alwaysHighFps=true`；`targetFps` 本会话混有 125 与 144。

### 关键数据

```
dt=8.333（常规帧）                                    9,857 行
recovery=true 总数                                   37,236 行
  ├─ 其中 showing=true 且 rawDt>100ms                    30 行
  ├─ 其中 showing=true 且 rawDt>500ms                     0 行
  └─ rawDt>500ms（任意，全部 showing=false）              15 行
```

**切回窗口 + 立刻 Enter 的现场**（id=1685196501）：

```
16:57:18.423  rawDt=35.619  dt=8.333  recovery=false  showing=true
16:57:18.477  rawDt=28.979  dt=8.333  recovery=false  showing=true
16:57:18.619  [evt] type=pos  stampChanged=true          ← 这次 Enter
16:57:18.646  rawDt=168.959 dt=8.000  recovery=true
              dispatchLag=168.749  sleepLate=0.901  edtWait=167.849
16:57:18.661+ rawDt=15/3/5/8/8/8/9.8/13/2.5/6.5ms  dt=8.333  recovery=false
```

同帧 `[trail]`：

```
[trail] 0/1 mode=spring line=6 cx=897.0 cy=273.0 c0=(166.5,181.8)
        off=733.1 wh=(2.0x37.8) dt=8.3ms
```

即：目标在 x=897，角点在 x=166.5，**偏移 733px**；随后约 15 帧逐帧收敛
（267.9 → 370.4 → 465.3 → 548.6 → 619.3 → 677.8 → 725.4 …）。

### 分析

1. **recovery 确实触发了，但影响只有 0.333ms。**
   该帧 `rawDt=168.959ms > 100ms` → 短停顿分支 → `dt = ACTIVE_DELAY_MS = 8.000ms`，
   而常规帧是 8.333ms；单帧差 0.333ms（4%），下一帧即恢复。**不足以造成可感的「变慢」**。
2. **长停顿覆盖（dt = rawDt）在这次场景里从未发生**：可见路径 0 条 rawDt>500ms。
   真正 >500ms 的 15 条全部是启动阶段 `showing=false` 的 EDT 阻塞（dispatchLag≈520ms）。
3. **`wakeUp()` 的 `lastNanos` 重置没有生效 —— 但这不改变结论。**
   判据是 `fromIdleTier = currentDelayNs > MAX_ADAPTIVE_DELAY_MS(40ms)`；
   `alwaysHighFps=true` 时 `currentDelayNs` 恒为 4–8ms → 永远 false。
   所以首帧 `rawDt=169ms` 是真实间隔（EDT 被占了 168ms，`edtWait=167.849`），
   不是空闲期残留。即便重置了，该帧也只会是 `dt=8.333` 而不是 8.000 —— 仍差 0.333ms。
4. **「慢」的真正来源是四角停在旧位置 + 目标跳了 733px。**
   隐藏期间 `tick()` 走 `not-showing` 早退（只清绘制，不推进弹簧），角点保留旧值；
   切回后目标已在新位置，弹簧按配置的 `animationLength`（本会话 0.13s）老实走完
   733px —— 观感就是「回来后第一次回收拖得很长」。这与 recovery、dt 覆盖无关。
5. **附带发现：recovery 在隐藏/空闲时被大量误触发。**
   `IDLE_DELAY_MS = 120ms > RECOVERY_GAP_SECONDS = 100ms`，所以隐藏编辑器的每次
   空闲 tick（rawDt≈110–126ms）都判 `recovery=true`（37,236 条里的绝大多数）。
   这些帧 `note=not-showing`，不产生可见动画，因此不影响观感；但它让
   「recovery」这个名字在日志里失去稀有性，排查时容易误判。

### 结论 ①：调 100ms 阈值能不能改善？

**不能。** 可见路径里 `recovery=true` 只有 30 帧、且全是短停顿（dt 8.000 vs 8.333）；
长停顿 0 帧。把阈值调高（如 150ms）只会消掉隐藏帧的误触发（日志更干净），
对观感无影响；调到 100ms 以下则会让更多帧走 8.000ms，更无收益。

### 结论 ②：更稳的改法（供决策，本轮未做）

| 方案 | 做法 | 收益 | 风险 / 代价 |
|---|---|---|---|
| **A（推荐先评估）** | 重新可见 / 唤醒时把四角 `snapToTarget()`（或 `startFrom` 当前目标），不让弹簧走完陈旧距离 | 直接消除「回来第一下回收很长」—— 这正是证据 4 的机制 | 会吞掉「切回立刻按 Enter」时本应出现的拖尾；需要定义「多旧算旧」 |
| B | recovery 短停顿也走 `1/120 s`（`PHYSICS_STEP_SECONDS`） | 消除 4% 的单帧不一致 | 只影响 0.333ms/帧，**不解决观感**；且改动 recovery 语义 |
| C | 只在长停顿（>0.5s）保留 `dt = rawDt`，短停顿直接用固定步长 | 与 B 等价的一部分 | 同上；收益可忽略 |
| D | 提高 `RECOVERY_GAP_SECONDS` 到 >120ms | 日志里 recovery 不再每帧出现 | 纯观测收益，与观感无关 |

**本轮不改代码的理由**：边界要求「只在有明确证据时改」；现有证据指向「陈旧角点 +
大位移」，不指向 recovery/dt。方案 A 属于行为改变（会改变切回后的第一段动画），
应由用户拍板，而不是执行会话顺手做。

## 门禁与 D0

```
V-PROBES RESULT: ALL PASS
VShortSnap              0   11    0
VLeadingSnap            0   16    0
VCrossShapeExperiment   0   44    0
VAddSetting             0    6    0
VRegr2                  1   13    2   ← 已知 informational，不计入失败门
D0: git diff --exit-code -- core/NeovideConfig.java → exit=0
```

## 产物

```
路径    dist/neovide-cursor-0.9.145.jar
大小    256,218 字节
SHA256  007c5e83f436a05b92683d930fcdb69cf44f5f5f6c24b9265b4cc8ca472c87b1
jar 内  <version>0.9.145</version>，since-build=242 / until-build=261.*
底包    已安装的 0.9.144-fixed-dt（SHA d70fecf5…45c6de，构建后复核未变）
```

未安装、未覆盖已装的 0.9.144。

## 未验证项

1. **实机观感**：开关开 / 关在单行输入、删除、慢速单键下的效果，需要用户装 0.9.145 体验。
2. **任务 B 未做运行时复现**：本轮没有重新制造「切窗口 >1s + Enter」，分析基于
   0.9.144 会话日志里的同类现场（EDT 阻塞 168ms + 733px 陈旧偏移）。
3. **方案 A 未实现**（需决策）。
4. 日志里 `targetFps` 混有 125 / 144；未核对用户当前设置是否与决策会话约定一致。

## 遗留

1. `-Dneovide.cursor.burstSnap` 属性随 C2 删除，若外部脚本依赖需更新。
2. 上一轮遗留：`NeovideCursorSettings.java:80-81,1069-1072` 与
   `NeovideCursorConfigurable.java:234,241` 的注释仍提已删除的 `MAX_DT`（仅注释）。
3. `docs/CURRENT-STATE-2026-11-04.md` 未更新到 0.9.145（发布任务统一处理）。
4. 任务 B 方案 A（唤醒时吸附旧角点）需要产品决策：是否接受「切回后的第一段无拖尾」。
