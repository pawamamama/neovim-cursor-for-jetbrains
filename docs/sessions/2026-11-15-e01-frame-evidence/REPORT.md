# REPORT · 2026-11-15 · C1.1 E01 断带逐帧取证（只测不改）

> 状态：待用户验收
> 分支：`feat/frame-telemetry-c1`（worktree `.claude/worktrees/frame-telemetry-c1`）
> 基线：`a005789bd5c4278ef816c7f312c555b5a5326e52`（C1 / 0.9.161）→ 交付 **0.9.162**
> 类型：`tooling` · `behavior_change: none`

---

## 1. 结论

- **工具已完成**：C1.1 detail 六条流（schema=2）、MarkE01 录屏标记、离线重放工具与
  两组守门探针全部实现；schema=1 的 `frames.csv` 14 列不变；默认关闭、只测不改。
- **离线自洽性验证已完成**：合成 E01 的 recorded-dt / fixed-dt-1/120 / fixed-dt-1/60
  三组输出可运行，`recorded-dt` 与 reference 对照 168 行、maxDiff 0、超容差 0。
  **合成模式下 reference 与 recorded 同源**，这是自洽性检查，不是独立真机对照。
- **0.9.162 已安装**：jar 内版本读回 `0.9.162`，配置 9/9 字段逐字段一致。
- **E01 根因未定位**：本轮没有实机录屏/detail 数据，**不宣称修好或定位 E01**；
  固定 dt 只是离线对照，不是生产修复，也不是屏幕呈现证据。

---

## 2. 根因状态

**未定位。** 本轮只交付测量与重放工具。已确认的源码事实（不是根因）：

- `rawDt` 与 `dt` 是两个量：`dt = min(rawDt, 1/30)`，recovery 时 ≤0.5s 取 8ms、
  >0.5s 取 rawDt；C1.1 分别记录，不再用 tick 开始时刻近似 rawDt。
- `DampedSpring.update` 的归零至少有三种入口：非有限值守卫、`abs(position)<0.001`、
  `animationLength <= dt`；UI 侧只能可靠识别第三种（`length_short_circuit_mask`），
  其余记 `unresolved_reset_mask`，不伪造原因。
- `clampSpring` 没有只读访问器且 core 禁区，`clamp_mask` 恒 0 并在每行标
  `CLAMP_UNOBSERVABLE`——这是观测能力受限，不是「未发生 clamp」。

候选层（动画/目标 vs 平台/绘制）必须等用户录屏 + detail 数据后再分流，
见 §10。

---

## 3. 实际调用链与钩子表

| 钩子 | 位置 | 线程 | 生产数据来源 | 为什么不改行为 |
|---|---|---|---|---|
| `beginTick` / `endTick` | `CaretAnimator.runTick`（既有 C1 钩子）→ `FrameTelemetry` → `FrameDetailTelemetry` | EDT | `runTick` 只由 `RenderScheduler.dispatchDue()` 的 `invokeLater` 投递 | 只在 C1 开启时多写 detail 数组；关闭时首句返回 |
| `rawDt` / `dt` / recovery | `CaretAnimator.tick()` recovery 分支之后、`refreshTarget` 之前 | EDT | 局部变量 `rawDtNs`、最终 `dt`、`recoveryDtCode` | 只读局部变量，不改任何分支 |
| `target_read_ns` / `target_changed` | `tick()` 包住 `refreshTarget(now)` | EDT | `refreshTarget` 返回值 | 包一层计时，返回值原样使用 |
| trail 前后四角 | `tickSpring(dt, now)` 的 `trail.update(dt)` 前后 | EDT | `trail.cornersForTelemetry()`（实际 `TrailCorner[]`）、`trail.centerX/Y/width/height`、`isJumpedForTelemetry()` | 新增两个只读包内访问器；`update/setTarget/assignRanks` 未改 |
| 真实 quads | `panel.addQuad(...)` 之后、同一次 tickSpring 内 | EDT | `CaretTrailPanel.copyQuadForTelemetry` 读实际 `quads` 槽位 | 只读拷贝到预分配数组；不改绘制/quad 内容/计数 |
| clear | `CaretTrailPanel.clearCorners(String reason)` 首行 | EDT | 真实 reason 字符串 | 只记原因位图；清空逻辑原样 |
| repaint 前后 | `CaretAnimator.repaintRegion`：`panel.repaint(...)` 前取时刻、后写行 | EDT | 真实 `x1/y1/w/h` | `repaint()` 调用与参数不变 |
| paint | `CaretTrailPanel.paintComponent` 的三个退出路径（C1 钩子内） | EDT | `g.getClipBounds(CLIP_SCRATCH)`、C1 的 `coalesced/earliest/union` | 只读裁剪区与 C1 已算出的配对值 |
| caret / manual-e01 | `caretPositionChanged`、MarkE01 action | EDT | `System.nanoTime()` + 最近 TARGET 的 trace/tick | 不读文本/键名/Document |

`detail-ticks.tick_seq` 与 C1 `frames.csv.tick_seq` 同为 TARGET tick 计数，
可逐行对齐；早退/无几何帧只标 `MISSING_*`，不复制旧四角。

---

## 4. 改动清单

### 4.1 新增

| 文件 | 行数 | 职责 |
|---|---:|---|
| `ui/telemetry/FrameDetailTelemetry.java` | 775 | detail 门面：生命周期、零分配钩子、短路/unresolved 判定、MarkE01 |
| `ui/telemetry/TelemetryDetailBuffers.java` | 417 | 六条流的定长基本类型数组、容量与 `data_flags` 定义 |
| `ui/telemetry/TelemetryDetailWriter.java` | 439 | schema=2 CSV、鞋带面积、缺失/NaN 输出 |
| `ui/telemetry/MarkE01Action.java` | 40 | 查找操作标记（无 add-to-group） |
| `tools/e01-replay/E01Replay.java` | 738 | 反射驱动生产 `SpringTrail` 的离线重放 |
| `tools/e01-replay/E01ReplayCsv.java` | 85 | 离线工具的 CSV 读取与数字文本（拆出以保持 <800 行） |
| `tools/e01-replay/run-e01-replay.ps1` | 69 | 编译 + headless 运行，不安装/不启动 IDE |
| `tools/settings-probe/VFrameDetailTelemetry.java` | ~700 | D-1…D-14 |
| `tools/settings-probe/VE01Replay.java` | 368 | R-1…R-7 |
| `docs/E01-FRAME-EVIDENCE.md` | 239 | 字段定义、录屏/标记/重放步骤 |

### 4.2 修改（最小接线）

| 文件 | 改动 | 行数 |
|---|---|---:|
| `ui/CaretAnimator.java` | rawDt/dt/recovery、refreshTarget 计时、早退缺失标志、trail 前后、addQuad、repaint 前后 | +43 |
| `ui/CaretTrailPanel.java` | `clearCorners(reason)` 观测；`copyQuadForTelemetry` | +16 |
| `ui/SpringTrail.java` | 两个只读包内访问器（corners / jumped） | +18 |
| `ui/telemetry/FrameTelemetry.java` | detail 生命周期、钩子包装、MarkE01、detail 满停止 | +175 |
| `ui/telemetry/TelemetryBuffers.java` | 未消费请求的稳定序号与只读访问器；不动统计口径 | +41 |
| `ui/telemetry/TelemetryReportWriter.java` | 接入 6 份 detail 文件、汇总字节/行数、失败返回错误 | +73 |
| `ui/telemetry/TelemetrySnapshot.java` | detail 缓冲移交；旧 17 参构造器保留 | +28 |
| `src/main/resources/META-INF/plugin.xml` | MarkE01 action（无 add-to-group） | +9 |
| `tools/settings-probe/build-v-probes.ps1` | 注册两个探针 + 编译 `tools/e01-replay` | +18 |

### 4.3 容量、内存与 schema

- tick / paint / event：32,768 行；trail / quad / repaint：65,536 行。
- detail 估算 **24.3 MiB**（tick 3.0 MB + trail 10.3 MB + quad 4.8 MB + repaint 3.0 MB
  + paint 2.5 MB + event 0.8 MB），加 C1 约 5.5 MB，合计约 **30 MB**。
  **明显超过 C1 的约 8 MB 目标**；原因是「每 trail 每帧一行四角几何」不可压缩。
  本轮不静默取消上限：容量有界、满即 `buffer-full` 停止、报告写实际字节；
  多光标长时间测量会比单光标更早停止。
- schema=1 `CSV_HEADER` 逐字未变（14 列，`VFrameDetailTelemetry` D-11a 守）；
  schema=2 六份表头与数据行列数一致（D-11b）。

---

## 5. 证据

### 5.1 全量门禁（唯一权威入口）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo <worktree>
```

最后一次（恢复变异后，删 classes 全量重编译）：

```text
VFrameDetailTelemetry    0   36    0 === V-FRAME-DETAIL-TELEMETRY 结果：PASS 36，FAIL 0 === | ALL PASS
VE01Replay               0   21    0 === V-E01-REPLAY 结果：PASS 21，FAIL 0 === | ALL PASS
VFrameTelemetry          0    0    0 === V-FRAME-TELEMETRY 结果：PASS 56，FAIL 0 === | ALL PASS
VShapeGolden             0    5    0 === V-SHAPE-GOLDEN 结果：PASS 5，FAIL 0 === | ALL PASS
VDocCheck                0    4    0 === V-DOC 结果：PASS 4，FAIL 0 === | ALL PASS

V-PROBES RESULT: ALL PASS
```

（中途有几次运行出现既有的 `VSleep`/`VSleep2` 环境敏感红；最终恢复运行全绿。）

本轮 `VSleep` / `VSleep2` 也全绿（4/4、3/3）；未把它们的历史环境敏感红当作通过证据。

### 5.2 D0 / 禁区 / 空白

```text
git diff --exit-code a005789 -- src/.../core/NeovideConfig.java        → D0_EXIT=0
git diff --exit-code a005789 -- core settings ui/settings RenderScheduler
    EdtWatchdog CursorDiag build/install.ps1 build/offline-build.ps1    → FORBIDDEN_EXIT=0
git diff --check                                                       → CHECK_EXIT=0
```

### 5.3 变异测试（每组至少一个）

| 组 | 变异 | 实测结果 |
|---|---|---|
| D | `POST_DUR[i]*1e9 <= currentDtNs` 反转为 `>`（短路判定失效） | `VFrameDetailTelemetry` **34/36，2 红**（D-7a/D-7b）；恢复 + 删 classes 全量重编译 → 36/36 |
| R | 去掉 fixed-dt 的事件墙钟截断（`next = events[...].timeNs` → `next = next`） | `VE01Replay` **20/21，1 红**（R-3c）；恢复 + 删 classes 全量重编译 → 21/21 |

恢复后最终门禁：`V-PROBES RESULT: ALL PASS`。

### 5.4 离线重放（合成 E01）

命令（两条，各自新输出目录）：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\e01-replay\run-e01-replay.ps1 `
     -Repo <worktree> -InputCsv synthetic -FixedDt 0.008333333333333333 `
     -OutputDir docs\sessions\2026-11-15-e01-frame-evidence\evidence\replay-120
pwsh ... -FixedDt 0.016666666666666666 -OutputDir ...\evidence\replay-60
```

关键输出：

```text
E01-REPLAY RESULT: OK rows=390 events=4 partial=false compareFailures=0
summary: recorded-dt 168 行 / fixed-1/120 148 行 / fixed-1/60 74 行
         reference 168 行；对照 168 行，maxDiff=0.000000，超容差 0
```

事件首行对照（角序 TL,TR,BR,BL；area 单位 px²；dur 单位 ms）：

| 事件 | run | t (ms) | 四角 | area | durations | jump_mask |
|---|---|---:|---|---:|---|---:|
| ev0 初始吸附 | recorded | 0 | 96,90 / 104,90 / 104,110 / 96,110 | 160.0 | 100/100/100/100 | 0 |
| ev1 Enter 新行 | recorded | 120 | 96,90.64 / 104,92.15 / 104,130 / 96,130 | 308.83 | 100/50/0/0 | 15 |
| ev2 Backspace 合并 | recorded | 420 | 96,90 / 104,90 / 104,129.36 / 96,127.85 | 308.83 | 0/0/100/50 | 15 |
| ev3 单行输入 | recorded | 720 | 100.94,90 / 114.70,90 / 114.70,110 / 100.94,110 | 275.24 | 94.6/35.2/35.2/94.6 | 15 |
| ev1 同刻 | fixed-1/120 | 120 | 96,90.16 / 104,90.60 / 104,130 / 96,130 | 316.96 | 100/50/0/0 | 15 |
| ev2 同刻 | fixed-1/120 | 420 | 96,90 / 104,90 / 104,130 / 96,130 | 320.0 | 0/0/100/50 | 15 |
| ev3 同刻 | fixed-1/120 | 720 | 96,90 / 104,90 / 104,110 / 96,110 | 160.0 | 94.6/35.2/35.2/94.6 | 15 |

- 事件 1/2 的跨行时长集合是 `{0, 50, 100}`，事件 3 的短跳集合是 `{94.6, 35.2}`，
  与生产公式（`trailSize=1`、`slopeTicks=0`）一致。
- fixed-dt 的事件时刻与 recorded 相同（R-3c 守）；固定 dt 的中间采样更密，
  但**这不是真机观感**。
- 输出已提交在 `docs/sessions/2026-11-15-e01-frame-evidence/evidence/replay-120|replay-60`
  （各 116 KB 的小型合成输出）。
- **没有实机 detail CSV/录屏**：本轮未采集，故没有实机对照数据。

---

## 6. 代码审查（java-reviewer，只读）

审查者结论：**CRITICAL 0 / HIGH 2（均已修复并复跑门禁）**。审查代理没有跑门禁；
下面的门禁数字由执行会话实测。

### 6.1 HIGH（已修）

| # | 发现 | 处理 | 验证 |
|---|---|---|---|
| HIGH-1 | `paintStart` 要求 `currentTick >= 0`，而 paint 是 `endTick` 之后的独立 EDT 事件 → `detail-paints.csv` 在生产中恒为空 | `paintStart` 不再要求 tick 内；paint 行保留 `UNFINISHED` 直到 `paintEnd`；D-9 改为真实时序（tick 内 repaint → endTick → paint） | D-9a/b/c 全绿；D 组 36/36 |
| HIGH-2 | `onCaretEvent` 要求 tick 内 → `caret` 事件在生产中恒为空，`pendingCaretEventSeq` 成死状态 | 事件改用「最近 TARGET」的 trace/tick；pending 跨 tick 保留到被 paint 消费；删掉 `FrameTelemetry` 的重复字段 | D-10a/c 全绿；D 组 36/36 |

### 6.2 MEDIUM（已处理）

| # | 发现 | 处理 |
|---|---|---|
| M-1 | 关闭测量时仍在调用点求值 trail 几何/identityHashCode | `tickSpring` 用 `detailOn` 包住 trailBegin/trailEnd/quadAdded；spring/no-geometry 调用点用 `FrameTelemetry.isEnabled()` 守卫 |
| M-2 | `target_changed` 是 tick 级聚合，不是逐 trail | 文档改为聚合口径；离线重放改用逐 trail 的 `jump_mask` |
| M-3 | paint 的 `-1`/`0` 哨兵写成真实时间 | writer 把无配对/无事件写成空单元格 |
| M-4/M-5 | 静态/隐藏路径没有 detail 行；两个 MISSING 位不可达 | 文档明确只覆盖 TARGET spring 路径；删除不可达调用，位定义标注未使用 |
| M-6 | 报告缺 detail 容量/内存/丢弃数；trail 估算少算 4 个 double | 报告抬头加容量/估算/pendingDropped；估算改为 16 doubles |
| M-7 | 报告两个 `## 6` | detail=6、配置=7、不能证明=8 |
| M-8 | `--fixed-dt` 只影响摘要 | `Result` 记录实际 A/B；replay.csv 与 summary 使用实际 dt |
| M-9 | 新增 detail 钩子未进开销抽样 | `detailTickTiming/detailTrailBegin/detailTrailEnd/detailQuadAdded/detailAfterRepaint/onClear` 接入 C1 的 `enterHook/exitHook` |
| M-10 | 文档写 detail-trails 29 列 | 改为 28 列 |

### 6.3 LOW（已处理 / 保留）

已处理：`beginNonTargetTick`/`tickSpringBegin` 加 Throwable 保护；删除 `currentC1TickSeq`、
`PRE_DUR`、`FrameTelemetry.pendingCaretEventSeq`；paint 行加 `UNFINISHED`；
markE01 失败文案区分未启用/满；writer 类注释改为 8 份；D-13a 改为跨平台失败用例；
D-2a 用真实 `beforeRepaint` 时间；`E01Replay` 读取 jumped 失败改为显式异常；
`quadArea` 直接复用生产 `TelemetryDetailWriter`；`E01Replay` 拆出 `E01ReplayCsv`（738 行）；
输出先写 CSV 后写 summary；实机重放 notes 写明「首行初值不可恢复」。

保留（已在 REPORT §9/§10 标为未验证或边界）：R-4a 在合成模式下是循环论证，
已降级为「自洽性检查」；MarkE01 的焦点读取时机未实机验证；`runDetail` 仍偏长，
但已拆出 CSV/输出/重放核心。

---

## 7. 安装记录

| 项 | 值 |
|---|---|
| 源提交 | `a005789`（C1 起点）+ 本轮工作区改动（提交号见本轮提交） |
| 构建 | `build/install.ps1 -Version 0.9.162 -NoStart -BaseJar <已装 0.9.161 jar>`；javac 54 个源文件 / 381 个平台 jar |
| 装前 XML 备份 | `D:\deepseekwork\_config-backup\e01-frame-evidence-20261115-124852\NeovideCursorSettings.xml`，SHA256 `ac414d20a953c31eb28f1f346204216b549e04c8564e0b9057468b1dc62f8004` |
| `-DryRun` | 丢弃清单 **无**（全量还原）；结构指纹 **29** |
| 安装 jar | 多轮安装的最终交付：`dist/neovide-cursor-0.9.162.jar` 与已装 `jetbrains-neovide-cursor-0.9.8.jar` 均为 **344,288 B / SHA256 `cac9473bc8904b1436c414848bc3da85f790b9154415b60c17c5f24f3e892961`**（审查修复 + 拆分后重装，以此为准） |
| jar 内版本 | `0.9.162`（`unzip -p ... META-INF/plugin.xml`） |
| 兼容区间 | `since-build="242" until-build="261.*"` |
| 装后 XML | SHA256 `4f6b8d55e908c2e9134748cd37625b1a1d8951222cc339da48c8c3da759f6fa9`；**FIELD_DIFF=NONE（9 fields）** |
| IDE 状态 | 安装前后 IDE 均未运行；未替用户关闭/启动 IDE |

安装只代表测量工具可实机用，**不代表 E01 修复或已定位**。

---

## 8. 用户操作卡

完整步骤见 [docs/E01-FRAME-EVIDENCE.md](../../E01-FRAME-EVIDENCE.md) §2。摘要：

1. 关闭旧诊断日志；辉光保持现状；同一机器/IDE/文件/配置。
2. 录屏包含光标与通知气泡；记录录屏工具/FPS/分辨率/墙钟。
3. `Ctrl+Shift+A` →「Neovide 光标：开始帧测量」→「自由」；静置 1 秒。
4. 一次 Enter → 观察 →「Neovide 光标：标记 E01 录屏事件」；
   一次 Backspace → 观察 → 再标记。
5. `crossShapeExperiment=false` / `true` 各一轮，只改该开关。
6. 停止测量，保存视频；把标记序号 + 视频时间/帧号 + summary 开始墙钟交给下一轮。

---

## 9. 未验证项

- **真实 E01 录屏与 detail 数据**：本轮没有采集；根因未定位。
- **屏幕呈现 FPS / 掉帧 / 撕裂**：内部 tick/paint 不是屏幕呈现证据。
- **EDT 被谁占住**：不抓线程栈；C1 的 `edtWait` 只能给等待时长。
- **测量对真实帧率的外部影响**：只有内部自估开销，无 A/B 外部证明。
- **nanoTime 与录屏/QPC 的对齐**：未验证；只能按标记附近时间窗人工对齐。
- **实机重放完整性**：速度历史/隐藏配置/行合并历史不可恢复，只能「部分重放」。
- **`clamp_mask`**：UI 侧无法区分 clamp，恒 0；精确原因需要 core 新接口（本轮禁区）。
- **多光标长窗口**：trail/quad 容量 65,536；多光标会比单光标更早 `buffer-full`，
  未实机测过 20 光标下的停止时间。
- **MarkE01 的查找弹窗焦点**：已按「最近 TARGET + focus-in-action」实现，
  未实机验证弹窗焦点行为。
- **生产时序的 paint/caret 关联**：已用「endTick 之后才 paint / caret」的探针覆盖
  （D-9/D-10），但尚未在真实 IDE 里看到实际 CSV；实机首次采集时需先确认
  `detail-paints` / `detail-events` 非空。
- **安装后首次启动**：IDE 未启动，只验证 jar 内容与配置字段，不验证运行期行为。

---

## 10. 下一轮决策入口

数据齐后按这个顺序读：

1. `detail-events.csv`：找 `manual-e01` 的 `event_ns` 与 `tick_seq`；
   用视频时间/帧号映射到标记，确定「哪一次 Enter/Backspace」。
2. `detail-ticks.csv`：该 tick 的 `raw_dt_ns` / `dt_ns` / `recovery_dt_code` /
   `dispatch_edt_wait_ns` / `target_read_ns` / `clear_count` / quad 数。
3. `detail-trails.csv`：该 tick 每个 trail 的四角、时长、短路/unresolved 位图；
   与 `detail-quads.csv` 同 `(tick_seq, ordinal)` 对照，确认绘制值与物理值一致。
4. `detail-repaints.csv` / `detail-paints.csv`：请求前后时刻、裁剪区、coalesced、
   request→paint 延迟；判断「画了但没显示」还是「没画」。
5. 用 `tools/e01-replay` 跑该段实机 CSV，比较 recorded-dt 与 fixed-dt：
   - 固定 dt 下仍有与录屏相同模式的几何骤减/四边形消失 → 动画/目标层候选；
   - 固定 dt 下没有、实机有长 EDT 等待/repaint→paint 延迟/面积异常 → 平台时序/绘制层候选；
   - 两者都没有 → 继续看 clear、paint 合并与录屏，不能宣布「无问题」。
6. **不提前替用户选择修复**：任何行为改动都必须另开 `behavior` 任务并由用户实机验收。
