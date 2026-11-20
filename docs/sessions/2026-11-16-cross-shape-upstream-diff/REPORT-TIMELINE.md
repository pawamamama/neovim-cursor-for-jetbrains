# REPORT-TIMELINE · 时间轴对账执行报告（2026-11-20）

> 状态：待用户裁决
> 角色：执行会话（PROMPT：`PROMPT-TIMELINE-RECONCILE.md`）
> 分支：`analysis/timeline-reconcile`（基于 `fix/cross-shape-upstream` 的 `88aaef2`，其父 `4165088`）
> P-old 基线：`40ea3c9^` = `8963e817e23e76722c5c326b437d4aae1abfcf20`（0.9.162 代码）
> 版本：不变（0.9.165）；本轮无 jar、无安装、无生产代码改动。
> 提交：阶段 1 `e579351`；阶段 2/3/4 见文末。

---

## 1. 结论（六句话，Q1–Q6）

每条都带证据强度标签（§6.2）：`实机直接` / `逐位重放` / `理想化重放` / `推断` / `未验证`。

**Q1（修正 M-1/M-2 后的上游曲线）**
M-1 修正后（240 Hz 等间隔 rAF），7 次 Enter 的上游首帧宽全部是 **90.3 px**，旧口径的 `226.6–364.6 px` 是本机 tick 间隔喂出来的；120 Hz 为 `211.1 px`、60 Hz 为 `326.6 px`。
M-2 的滚动吸附：S1 推断窗口数为 **0**，S0 与 S1 输出逐位相同；**Monaco 滚动是否触发 DOM `scroll` 事件未验证**，不能下「VS Code 有/没有滚动吸附」的结论。
证据强度：`理想化重放`（U）。不得下的结论：「VS Code 的真实 rAF 就是 240 Hz」——本轮用理想等间隔，未测 VS Code 的 rAF 抖动。

**Q2（三路相对 U 的形状差与时间滞后）**
Enter 首帧：`U-S0 / U-S1 / P-clk / P-real` 四路四角**逐位相同**（w=90.340、h=53.586、L/R=±6.135），P-old 是 `226.6–364.5 px`。
时间滞后（M2，墙钟 − 已消费模拟时间）：P-old 全程 `0 ms`；P-clk 在 Enter 上 `4.82–19.48 ms`、拖选 `55.52–147.85 ms`、越界 `27.63 ms`、方向键 `0 ms`；U 按定义 `0`；P-real 没有模拟时间字段（NA）。
形状差（M3 拖选峰值）：P-real `452.520 px / 13.713 行`（与报告 §4.3 的 452.5/13.7 **精确一致**）vs U `246.225 px / 7.461 行`；P-old `249.019 / 7.546`。
证据强度：`逐位重放`（P-clk、P-old）+ `理想化重放`（U）+ `实机直接`（P-real）。不得下的结论：P-clk 的滞后就是实机滞后——P-real 比 P-clk 还多 17.1 px（drag-887），实机 paint 层另有贡献。

**Q3（拖选跨度差的分摊）**
按 `U → P-old → P-clk → P-real` 的增量拆（px / 行）：

| 段 | U-S0 | P-old（输入时序） | P-clk（R1–R4） | P-real（实机 paint） | 总差 |
|---|---:|---:|---:|---:|---:|
| drag-887-901 | 246.225 / 7.46 | 249.019 / 7.55（+2.8） | 435.432 / 13.20（+186.4） | 452.520 / 13.71（+17.1） | 206.3 px |
| drag-1032-1047 | 273.322 / 8.28 | 265.860 / 8.06（−7.5） | 346.994 / 10.52（+81.1） | 346.848 / 10.51（−0.1） | 73.5 px |
| drag-1197-1210 | 311.760 / 9.45 | 333.108 / 10.09（+21.3） | 466.818 / 14.15（+133.7） | 470.520 / 14.26（+3.7） | 158.8 px |

拖选 `13.7 行 vs 7.6 行` 的差**主要来自 R1–R4**（三段分别占 90%、110%、84%），输入时序与实机 paint 层是小项。
证据强度：`逐位重放` + `实机直接`。不得下的结论：R1 是唯一原因——R4 的 B 类 fallback（R2 拖选 129 行）也可能影响可见几何，本轮未逐帧归因到每条 R。

**Q4（越界 176 ms 挂尾的构成）**
从跳变 tick 218 起，高度持续 >100 px 的时长：`U 62.251 ms`、`P-old 75.465 ms`、`P-clk 151.437 ms`、`P-real 176.440 ms`（报告值 176.4，**精确复现**）。
构成：基础弹簧/输入时序约 75.5 ms；R1–R4 再加约 75.9 ms；实机 paint 层再加约 25.0 ms。
M5 显示 4 次跳变（218/220/221/222）的暂停只在前 4 次跳变上各 `5.9–6.9 ms`，**没有任何一次 >50 ms、没有 50 ms 兜底**；暂停总和约 24 ms，远小于 75.9 ms。
证据强度：`实机直接`（M4、M5 近似）+ `逐位重放`。不得下的结论：R2 暂停是挂尾主因（数据不支持）；也不得说「R1–R4 全部是 R1」——本轮只按路拆分，没有逐条 R 拆分。

**Q5（fallback-old 归因）**
五份录制共 1592 条 fallback-old，A/B/C（定义见 §6.4）：

| 录制 | 总数 | A（候选与 clip 无交集） | B（有交集但不完整） | C（其他） | y>1500 占比（报告口径） |
|---|---:|---:|---:|---:|---:|
| rec-R1 | 241 | 226（93.8%） | 15 | 0 | 241（100%） |
| rec-R2 | 392 | 262（66.8%） | 129 | 1 | 392（100%） |
| rec-arrow | 908 | 725（79.8%） | 183 | 0 | 590（65.0%） |
| rec-outview | 8 | 6 | 2 | 0 | 5（62.5%） |
| rec-20261120-143517 | 43 | 35（81.4%） | 8 | 0 | 43（100%） |

A 类（候选整体不被本次 clip 覆盖）占 66.8–93.8%，是 fallback 的主因；B 类在 R2 有 129 行（32.9%）。
**注意**：`coversCandidate` 对「候选整体在 paintable 之外」返回 true，逻辑上不会 fallback，所以严格的 A 类应为 0；本表的 A 是「候选与本次 clip 无交集」的近似（遥测没有 paintable 字段）。y>1500 是报告口径，不等于真实视口外。
证据强度：`实机直接`（A/B/C 为近似判定）。不得下的结论：A 类对观感无害（屏幕呈现未测）。

**Q6（回归判读：只报顺序与数字）**

| 输入类 | 指标 | 与 U 的距离排序（近 → 远） | 数字 |
|---|---|---|---|
| Enter 首帧 | M1 首帧 w | `P-clk ≈ P-real ≈ U-S0` → `P-old` | 0 px → 136–274 px |
| 拖选 | M3 峰值 h | `U → P-old` → `P-clk` → `P-real` | 3–21 px → 74–189 px → 74–206 px |
| 越界 | M4 挂尾 | `U → P-old` → `P-clk` → `P-real` | 13 ms → 89 ms → 114 ms |

即：**R1–R4 在 Enter 首帧上缩小了与 U 的距离，在拖选与越界上增大了与 U 的距离。**
证据强度：`逐位重放` + `实机直接`。不得写「回归成立」「用户体感变差」「E01 已解决」——本轮没有旧版本的实机录制，只有 0.9.162 代码（P-old）与现行代码（P-clk）在同一输入下的对照。

---

## 2. M-1 / M-2 的数字后果

### 2.1 M-1（上游 dt 被本机 tick 间隔污染）

`real-replay.mjs` 把 `detail-ticks.start_ns` 当 `t_ms`，上游 `dt = min(now − lastT, 1/30)` 于是等于本机 tick 间隔（8.98–23.65 ms）。修正后（`raf-grid.mjs`，240 Hz 等间隔）7 次 Enter 的首帧宽：

| 跳转 tick | 旧口径（报告 §4.2） | 修正 240 Hz（S0/S1） | 120 Hz | 60 Hz |
|---|---:|---:|---:|---:|
| 1250 | 334.0 px | 90.3 px | 211.1 px | 326.6 px |
| 2897 | 226.6 px | 90.3 px | 211.1 px | 326.6 px |
| 4370 | 351.9 px | 90.3 px | 211.1 px | 326.6 px |
| 6027 | 241.8 px | 90.3 px | 211.1 px | 326.6 px |
| 7379 | 310.6 px | 90.3 px | 211.1 px | 326.6 px |
| 9516 | 260.6 px | 90.3 px | 211.1 px | 326.6 px |
| 11277 | 364.6 px | 90.3 px | 211.1 px | 326.6 px |

结论：报告 §4.2 的「上游第 1 帧宽 226–364 px」**幅度不可引用**；修正后上游与 P-real 的首帧逐位相同（90.340/53.586/±6.135）。方向（上游首帧比 P-old 窄）仍对，但旧数字的含义是「上游被喂了本机 tick 间隔」。

### 2.2 M-2（滚动吸附）

- `upstream-oracle.mjs` 现在支持可选第 7 列 `scrolling`；旧 6 列路径逐字节不变（AC-1）。
- `raf-grid.mjs --scroll infer` 的规则：相邻 tick `target_cy` 变 >0.5 px 且 `current_line` 不变 → 100 ms 滚动窗口。
- 14 个输入、五份录制：**推断窗口 0**；S0 与 S1 的上游输出逐位相同。
- 录制里 `current_line` 与 `target_cy` 线性同步（报告 §4.5），schema=2 不能区分「光标移动」与「滚动」；**Monaco 是否触发 DOM `scroll` 未验证**。
- 报告 §4.4/§4.5 里「上游没有滚动吸附」的幅度**仍不可引用**：本轮既没有证明有吸附，也没有证明没有。

### 2.3 其他受影响的上游数字

| 报告位置 | 旧值 | 本轮值（口径） | 说明 |
|---|---|---|---|
| §4.3 拖选上游峰值 | 249.7 px / 7.6 行 | 246.2 / 7.46（drag-887） | 三段的 U 分别为 246/273/312 px；旧口径与修正后接近，因为拖选 tick 间隔多在 4–20 ms |
| §4.4 越界上游第 5 帧 | 71 px（69.97 ms） | U M4 = 62.25 ms（240 Hz） | 口径不同：M4 是「持续 >100 px 的时长」，不是单帧高度 |
| §4.5 方向键上游差 | 23.8/37.1/25.9/15.5 px | 未重算 | 该段是逐 tick 对照；本轮 U 只用于 M5，未重跑逐帧差 |

---

## 3. 三路 × 四类输入（M1–M6）

### 3.1 输入集（14 项，`timeline-inputs.mjs`）

| 类 | 输入 | 起止 tick | 段界定 |
|---|---|---|---|
| 短列 Enter×7 | `enter-1250/2897/4370/6027/7379/9516/11277` | 跳变前 100 ms 内第一个 tick → 跳变 tick | `jump_mask>0` |
| R1 Enter | `R1-enter-313` | 292 → 313 | 第一个 `|Δtarget_cy|>10 px` 的跳变 |
| 拖选×3 | `drag-887-901 / 1032-1047 / 1197-1210` | 段首前一个 tick → 段尾后 300 ms | `target_cy` 连续变（>0.01、gap<100 ms、≥10 tick），取峰值 h 最大的 3 段 |
| 越界大跳 | `outview-217-222` | 217 → 222 后 500 ms（实测 end=329） | 报告指定的 218–222 |
| 方向键×2 | `arrow-1-110 / arrow-2-222` | 每个 `manual-e01` ±2 s | 事件时间 |

### 3.2 M1 首帧几何（Enter / R1 / 越界；k=0，240 Hz）

| 输入 | U-S0 | U-S1 | P-old | P-clk | P-real |
|---|---|---|---|---|---|
| enter-1250 | 90.340 / 53.586 / 0 / −6.135 | 同 U-S0 | 334.010 / 77.269 / 0 / −46.120 | 同 U-S0 | 同 U-S0 |
| enter-2897 | 90.340 / 53.586 / −6.135 / 0 | 同 | 226.625 / 66.832 / −21.082 / 0 | 同 U-S0 | 同 U-S0 |
| enter-4370 | 90.340 / 53.586 / 0 / −6.135 | 同 | 351.879 / 79.005 / 0 / −50.504 | 同 | 同 |
| enter-6027 | 90.340 / 53.586 / −6.135 / 0 | 同 | 241.767 / 68.303 / −23.287 / 0 | 同 | 同 |
| enter-7379 | 90.340 / 53.586 / 0 / −6.135 | 同 | 310.559 / 74.990 / 0 / −36.185 | 同 | 同 |
| enter-9516 | 90.340 / 53.586 / −6.135 / 0 | 同 | 260.630 / 70.137 / −26.261 / 0 | 同 | 同 |
| enter-11277 | 90.340 / 53.586 / 0 / −6.135 | 同 | 364.549 / 80.237 / 0 / −48.614 | 同 | 同 |
| R1-enter-313 | 84.616 / 50.014 / 0 / −6.147 | 同 | 294.465 / 70.368 / 0 / −37.339 | 同 U-S0 | 同 U-S0 |
| outview-218 | 64.964 / 511.201 / −6.637 / −7.898 | 同 | 209.749 / 876.068 / −11.996 / −71.828 | 同 U-S0 | 同 U-S0 |

格式：w / h / 左斜° / 右斜°。完整 12 格序列在 `.scratch/timeline-reconcile/metrics-v3/m1.csv`。

### 3.3 M2 时间滞后（max |Lag|，窗口见 CSV）

| 输入类 | P-old | P-clk | U-S0/S1 | P-real |
|---|---:|---:|---:|---|
| Enter×7 | 0 | 4.816–19.479 ms | 0 | NA |
| R1 Enter | 0 | 10.629 ms | 0 | NA |
| 拖选×3 | 0 | 55.521 / 147.851 / 61.840 ms | 0 | NA |
| 越界 | 0 | 27.627 ms | 0 | NA |
| 方向键×2 | 0 | 0 | 0 | NA |

定义：`Lag(t) = 墙钟 − Σ 已消费模拟时间`，起点 = 输入首 tick（跳变前静止 tick）。P-clk 的消费量按 `TrailClock` 的实际分支读（跳变帧 `min(provided, nominal)`、暂停 0、其余时钟推进量）；P-old 按 `update(dt)` 实际喂入。AC-3 自检见 §5。

### 3.4 M3 拖选纵向跨度

见 §1 Q3 表。峰值时刻：U 92/159/117 ms；P-old 81/148/108 ms；P-clk/P-real 138/148/122 ms。

### 3.5 M4 挂尾

见 §1 Q4：U 62.251、P-old 75.465、P-clk 151.437、P-real 176.440 ms（t0 = tick 218 的 12.749 ms）。

### 3.6 M5 R2 暂停（实机近似）

| 录制 | 跳变数 | 可测 | p50 | p99 | max | >50 ms |
|---|---:|---:|---:|---:|---:|---:|
| rec-R1 | 25 | 25 | 7.298 ms | 10.726 ms | 11.272 ms | 0 |
| rec-R2 | 119 | 119 | 2.268 ms | 5.721 ms | 6.548 ms | 0 |
| rec-arrow | 233 | 233 | 0.373 ms | 14.079 ms | 20.980 ms | 0 |
| rec-outview | 4 | 4 | 5.905 ms | 6.702 ms | 6.934 ms | 0 |
| rec-short7 | 7 | 7 | 5.081 ms | 6.227 ms | 13.232 ms | 0 |

判定口径（近似）：跳变 tick 之后第一条 `geometry_source != fallback-old/fixed` 的 painted 行（其 `start_ns` 来自 detail-paints 同 `paint_seq`）。遥测没有 TrailClock 状态字段。

### 3.7 M6 fallback-old

见 §1 Q5 表。逐条明细在 `.scratch/timeline-reconcile/stage3/m6-fallback.csv`。

---

## 4. H1–H5 判定

| 假设 | 判定 | 依据 | 证据强度 |
|---|---|---|---|
| **H1**：拖选每个晚到 tick 的跳变帧被 R1 丢掉 `Δ − 标称帧长`，累计后插件比墙钟慢，所以比上游拉得更长 | **成立（数据支持）** | P-clk 的 M2 在拖选为 55.5–147.9 ms，P-old 为 0；P-clk 跨度比 U 大 74–189 px，P-old 只差 3–21 px | `逐位重放` + `理想化重放` |
| **H2**：越界大跳连续跳变重进 R2 暂停，quad 不可见 → 没有完整 paint → 靠 50 ms 兜底，累计 176 ms 挂尾 | **证伪** | M5：4 次跳变暂停 5.9–6.9 ms，无一次 >50 ms；暂停总和约 24 ms，远小于 R1–R4 的 75.9 ms | `实机直接`（近似） |
| **H3**：方向键滚动/越界回位的拉伸主要因为缺少滚动吸附 | **数据不足** | S1 推断窗口 0；`current_line` 与 `target_cy` 同步；DOM scroll 未验证 | `实机直接` + `未验证` |
| **H4**：fallback-old 主要发生在视口外/quad 不可见时，对观感无害 | **部分成立** | A 类 66.8–93.8% 是主因；但「视口外」用 y>1500 是报告口径，且观感未测 | `实机直接`（近似） |
| **H5**：断带 = R4 画旧几何（收回）+ 首帧太平（弹簧在 R1 下起步慢），而非未擦除残留 | **证伪（几何层面）** | 短列 7 次 Enter 首帧 w=90.340 与 U 逐位相同；前 3 帧 `tick/extrapolated/extrapolated`，无 fallback-old；没有「首帧 w 小于 U」 | `实机直接` + `理想化重放` |

---

## 5. 自检与门禁

### 5.1 AC-1：对照器默认行为不变

```powershell
node tools\cross-shape-diff\upstream-oracle.mjs --frames .scratch\cross-shape-diff\ta\C1-ta-frames.csv --out ...\before.csv   # 改前
# 改后同 6 列 → after.csv；7 列全 0 → seven0.csv
Get-FileHash -Algorithm SHA256 before.csv, after.csv, seven0.csv
```

三个哈希全部为：
`D0E1BE4A91F8007B8B324C2BA5FE4E90B3AC34E41CB45F36C126BACE2238A915`

### 5.2 AC-2：U 自检

- 首帧闭式解手算 vs 上游：`maxDiff = 4.547474e-13 px`（dt=0.004166667 s，dur=20/100/72/20 ms，C1 场景）。
- 同输入跑两次：`DD966A3220E9A67105190D4C631D06842A065E78328B10D5D715D44E35E30180` 两次相同。
- 旧口径 vs 修正口径表：见 §2.1；120/60 Hz 灵敏度各一行。
- 输出：`.scratch/timeline-reconcile/ac2/sweep.csv`。

### 5.3 AC-3：M2 自检

```
M2-CHECK: U_max_lag=0.000e+0ms P-old_max_lag=0.000e+0ms shortfall_max_lag=10.000000ms
M2-CHECK: P-clk_max_lag=15.833333ms (预期 > 0，R1)
M2-CHECK RESULT: PASS
```

- U 的 Lag < 0.01 ms：通过。
- P-old 在无钳制合成输入上 Lag ≈ 0：通过（8 ms/20 ms 间隔，均 < 1/30）。
- 人为少给 10 ms：报出 10.000000 ms（±0.1）：通过。

### 5.4 AC-4：P-old 来源

- 提交：`40ea3c9^` = `8963e817e23e76722c5c326b437d4aae1abfcf20`。
- 旧版 dt 规则：`CaretAnimator.java:1693-1700`（`rawDtNs = now − lastNanos`、`dt = physicsStepSeconds(rawDt)`）、`physicsStepSeconds` :225-226（`min(rawDt, MAX_DT)`）、`MAX_DT` :205（1/30）、recovery :1738-1743（短 8 ms / 长 rawDt）。
- old vs 现行 `update(dt)`：同一实机 tick 序列（enter-1250）输出**逐字节相同**：
  `EBA8F0550368179D926D0309E3D0CF6970B07F4B59DF7AAA0A3F713A2307756E`（两份）。
- 0.9.160→0.9.162 物理层未逐文件 diff；本轮只证明 `update(dt)` 路径逐位相同，所以 P-old 代表 0.9.162 行为，不外推到 0.9.160。

### 5.5 AC-10：零 diff

```powershell
git diff --stat 4165088 -- src tools/settings-probe   # 空
git diff --exit-code -- src/.../core/NeovideConfig.java   # exit 0
git status --porcelain
```

`src` 与 `tools/settings-probe` 零 diff；D0 零 diff；工作区只有本轮工具、REPORT、figures 与未跟踪 `.scratch/`、误路径目录、`REPORT-DRAFT-C.md`。

### 5.6 反证 / 变异测试

- AC-1 的「7 列全 0 = 6 列」证明扩展没有改变旧行为；AC-3 的「人为少给 10 ms」证明 M2 抓得住时间亏空。
- 未做「改坏生产代码 → 探针变红」的变异测试：本轮不改生产代码，AC-4 的双哈希等价性替代了「同一算法的两版编译」。

---

## 6. 逐条对账表（用户陈述）

| # | 用户原话（逐字，REPORT-OBJECTIVE §7） | 对应指标 | 数据结果 | 判定 | 证据强度 |
|---|---|---|---|---|---|
| 1 | 「前面5-6次是短列的比较卡 后面是长列对照比较丝滑」 | M1/M2 短列 7 次 | 7/7 首帧与 U 逐位相同；无操作序号与「卡」的对应，无长列对照数据 | 无法判断 | `实机直接`（几何）+ `未验证`（观感） |
| 2 | 「enter瞬间是没有一个平滑帧的直接漂过去的伴随中间拖尾…断带可以解释为瞬间到位或者第一帧太平后面逐渐斜」 | M1 + H5 | 首帧 w=90.340 与 U 相同（不是太平）；前 3 帧无 fallback；「瞬间到位」是屏幕观感 | 部分（几何层面反对「第一帧太平」） | `实机直接` + `理想化重放` |
| 3 | 「蓝色vscode的是正确的…他那个帧是瞬间到位了，我们卡在半路，短列观感更容易撕裂」 | M1/M2 | 首帧四路相同；P-clk 在 Enter 上的滞后 4.8–19.5 ms；后续帧分叉 | 支持（首帧相同、后续滞后） | `逐位重放` + `实机直接` |
| 4 | 「每次都有，这轮整理一下」 | 7/7 Enter | 7 次首帧全部 90.340/53.586，模式一致 | 支持（一致性） | `实机直接` |
| 5 | 「鼠标拖动快速位移和vscode 不一样…idea的黏住的阈值比较低」 | M3 | P-real 452.5/13.7 行 vs U 246.2/7.5 行；R1–R4 占约 90% | 支持（拖选更宽） | `逐位重放` + `实机直接` |
| 6 | 「光标在行首…鼠标拖动选一个单词会导致光标回来的时候直接拉伸到诡异的程度」 | M1/M4 | 越界首帧 h：P-real=U=511.2 px；P-old=876.1；挂尾 P-real 176.4 vs U 62.3 ms | 部分（首帧相同，挂尾更长） | `逐位重放` + `实机直接` |
| 7 | 「方向键…编辑器被带着滚动…导致撕裂」 | M5 + S1 | 暂停 p50 0.37 ms、max 20.98 ms、无兜底；S1 无法识别滚动；撕裂未测 | 无法判断（遥测不支持） | `实机直接`（近似）+ `未验证` |
| 8 | 「看不懂，离电不弄了，这个算优化方向」 | — | R3/R4 离电录制已取消 | 非目标 | — |
| 9 | 「关于你说的回归我不认同，这个从项目开始一直没有解决，让强ai判断」 | Q6 三行 | R1–R4 在 Enter 首帧缩小距离、在拖选/越界增大距离；无旧版本实机录制 | 无法判断（数据不足） | `逐位重放` + `实机直接` |

---

## 7. 改动清单

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `tools/cross-shape-diff/upstream-oracle.mjs` | +26/−6：可选第 7 列 `scrolling`；6 列路径逐字不变 | M-2 的 S0/S1 |
| `tools/cross-shape-diff/raf-grid.mjs` | 新增 177 行：tick 目标 → 等间隔 rAF 网格，采样保持，`--scroll infer` | M-1 修正 + S1 |
| `tools/cross-shape-diff/timeline-inputs.mjs` | 新增 231 行：14 项输入集界定 | 四类输入可复现 |
| `tools/cross-shape-diff/timeline-ticks.mjs` | 新增：rec 一段 tick → 统一输入 CSV | P-old/P-clk 共用输入 |
| `tools/cross-shape-diff/TimelineReplay.java` | 新增：P-old/P-clk 反射驱动器 + M2 时间账 | 三路重放 |
| `tools/cross-shape-diff/ac2-check.mjs` | 新增：首帧闭式解手算 | AC-2 |
| `tools/cross-shape-diff/ac2-sweep.mjs` | 新增：7 次 Enter 旧/新口径对比 | AC-2 |
| `tools/cross-shape-diff/m2-check.mjs` | 新增：M2 自检 | AC-3 |
| `tools/cross-shape-diff/timeline-batch.mjs` | 新增：14 输入 × 6 路批处理 | 阶段 2 |
| `tools/cross-shape-diff/timeline-metrics.mjs` | 新增：M1–M4 | 阶段 2/3 |
| `tools/cross-shape-diff/timeline-stage3.mjs` | 新增：M5/M6/H5/滚动 | 阶段 3 |
| `tools/cross-shape-diff/make-svg-timeline.mjs` | 新增：三张对照图 | 阶段 4 |
| `tools/cross-shape-diff/README.md` | +7 行工具表 | 入口 |
| `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md` | 本文件 | 交付 |
| `docs/sessions/2026-11-16-cross-shape-upstream-diff/figures-timeline/*.svg` | 3 张 | 交付 |
| `src/main/java/**` | **零 diff** | 非目标 |
| `tools/settings-probe/**` | **零 diff** | 非目标 |

---

## 8. 修法候选（只列不做）

数据依据只写「哪条指标支持」，不写「应该这样改」。

1. **R1 时间亏空补还**（首选候选）
   - 改哪里：`ui/TrailClock.java` 的 `onJump`（:77-88）。
   - 做法：跳变帧仍只推进 `min(providedDt, nominalDt)`（首帧几何与 U 一致），但把 `providedDt − nominalDt` 记成「时钟亏空」；`clockNanos` 不再直接对齐到 `tickNanos`，而是 `tickNanos − 亏空`，让后续 tick 的 `tickDt` 把亏空补上（仍受 `MAX_DT` 钳制）。
   - 数据依据：M2（P-clk 拖选滞后 55.5–147.9 ms）、M3（P-clk 比 U 宽 74–189 px）；AC-2 首帧一致。
   - 代价：拖选/连续跳变会更快，可能改变「黏住」的观感；需要用户拍板「补还 / 不补还 / 只对拖选补还」。
   - 不碰 D0；只改 `TrailClock`，不碰短跳/恢复分支的既有语义（`onJump(clocked=false)` 原样返回）。

2. **R4 的 A 类 fallback 直接画候选**（可选）
   - 改哪里：`ui/SpringTrail.java` 的 `resolvePaintGeometry`（:399-407）或 `coversCandidate`（:436-460）。
   - 做法：若候选包围盒与本次 `clip` **无交集**（M6 的 A 类），直接画候选而不是 `paintedX/Y`；理由是这些像素本来就不会上屏，画旧几何只会让下一次完整 paint 的起点更旧。
   - 数据依据：M6 A 类 66.8–93.8%。
   - 代价：需要证明「下次完整 paint 用候选」不会破坏局部重绘一致性；可能增加不可见区域的绘制量。
   - 不碰 D0；只改 `SpringTrail`。

3. **R2 兜底阈值**（不建议优先）
   - M5 显示本轮 0 次 >50 ms、暂停总和约 24 ms；改它没有数据支持，先不动。

4. **拖选专用 R1**（备选）
   - 若「补还」改变单行 Enter 观感不可接受，可只在连续跳变（拖选）时补还，单次 Enter 保持现状。
   - 数据依据同 1；需要用户拍板「单行是否也要补还」。

5. **滚动吸附**（数据不足，不建议现在改）
   - S1 无法识别滚动，Monaco 是否触发 DOM `scroll` 未验证；先补遥测或做外部验证，再决定是否给生产加吸附。

---

## 9. 需要用户拍板的产品问题

1. **R1 亏空补还**：拖选/连续跳变会更快、更接近 U 的 7.5 行，但可能改变「黏住」的观感。
   - A. 补还（推荐候选，依据 Q3）
   - B. 不补还（保持现状）
   - C. 只对拖选补还，单行 Enter 不动
2. **R4 的 A 类 fallback**：不可见时是否改为画候选？
   - A. 改（减少不可见旧几何的累积）
   - B. 不改（保持现状，等更多数据）

---

## 10. 未验证项

- **Monaco 滚动是否触发 DOM `scroll` 事件**：未验证（PROMPT 明确要求写「未验证」）。
- **VS Code 实际 rAF 抖动**：未测；本轮用理想等间隔，240 Hz 是假设，不是实测。
- **离电（R3/R4）**：用户 2026-11-20 取消，未录制。
- **屏幕撕裂（X9）**：遥测测不到，未做外部录像。
- **P-old 的输入时刻**：用的是 0.9.165 构建下录到的 tick 时刻，不是 0.9.162 的实机录制；只能证明代码路径，不能证明旧版本实机观感。
- **S1 滚动窗口**：推断窗口 0，无法区分滚动；结论不依赖 S1（S0=S1），但「没有滚动吸附」这件事本身未验证。
- **M5 的暂停统计**：用「第一条非 fallback-old painted 行」近似，遥测没有 TrailClock 状态字段；50 ms 兜底没有直接观测。
- **M6 的 A/B/C**：A 用「候选与 clip 无交集」近似；`coversCandidate` 对「候选整体在 paintable 之外」返回 true，严格 A 类应为 0；y>1500 不等于真实视口外。
- **P-real 的 M2**：实机没有模拟时间字段，只能标 NA；P-clk 的滞后不等于实机滞后（实机 paint 层另有 17–25 ms 贡献）。
- **屏幕呈现与观感**：所有「断带」「撕裂」「黏住」的判断都未与录屏对齐；遥测只说明内部几何。
- **0.9.160→0.9.162 物理层**：未逐文件 diff；只证明 `update(dt)` 逐位相同。

---

## 11. 契约核对表（PROMPT §5）

| 字段 | 状态 | 说明 |
|---|---|---|
| `change_id` | 满足 | `2026-11-20-timeline-reconcile` |
| `base.branch/commit` | 满足 | `fix/cross-shape-upstream` 88aaef2，父 4165088；起点核对通过 |
| `type: evidence` | 满足 | 只出数据与修法候选，无行为变更 |
| `allowed_paths` | 满足 | 只改 `tools/cross-shape-diff/**`、REPORT、figures；`.scratch` 未提交；`docs/INDEX.md` 未改（可选） |
| `forbidden_paths` | 满足 | `src`、`tools/settings-probe`、D0、install、用户配置、上游扩展目录、`docs/upstream/**`、CLAUDE.md、START-HERE、NEXT-STEPS 均未改 |
| `behavior_change` | 满足 | 空 |
| `required_checks` | 满足 | 起点核对、上游哈希、AC-1、AC-2、AC-3、AC-4、三路指标、M5/M6、零 diff、D0 |
| `stop_conditions` | 未触发 | 无未提交的已跟踪改动；上游哈希一致；旧代码编过；AC-1/AC-3 通过 |

---

## 12. 给决策会话的一句话

**下一份 PROMPT 应优先修 R1 的时间亏空（M2/M3 数据支持，拖选与越界），不要优先修 R2 的 50 ms 兜底（M5 证伪）；R4 的 A 类 fallback 可作为第二候选；滚动吸附先补遥测/外部验证，不要现在改。**

---

## 13. 证据文件索引（全部在 `D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\`）

- 输入集：`.scratch\timeline-reconcile\inputs-v3.json`
- 三路与 U：`.scratch\timeline-reconcile\runs\`、`runs-v2\`
- 指标：`.scratch\timeline-reconcile\metrics-v3\m1.csv` … `m4.csv`
- 阶段 3：`.scratch\timeline-reconcile\stage3\m5-summary.csv`、`m6-summary.csv`、`h5-enter.csv`、`scroll.csv`
- 自检：`.scratch\timeline-reconcile\ac1\`、`ac2\`、`ac3\`、`ac4\`
- 图：`docs\sessions\2026-11-16-cross-shape-upstream-diff\figures-timeline\enter-1250-100ms.svg`、`drag-887-901.svg`、`outview-218.svg`
- 本文件：`docs\sessions\2026-11-16-cross-shape-upstream-diff\REPORT-TIMELINE.md`

---

## 14. 报告自检

- [x] 六句话结论 Q1–Q6，每条带证据强度与「不得下的结论」。
- [x] M-1/M-2 的数字后果：旧值 → 修正值（240/120/60 Hz）。
- [x] 三路 × 四类输入的 M1–M6 表（M5/M6 为实机近似）。
- [x] H1–H5 逐条判定 + 依据。
- [x] 逐条对账表（9 条用户陈述）与回归判读表（Q6）。
- [x] ≥3 张 SVG（3 张）。
- [x] 修法候选（只列不做）+ 产品问题（给选项）。
- [x] 未验证项（Monaco DOM scroll、VS Code rAF 抖动、离电、撕裂等）。
- [x] 契约核对表。
- [x] 一句话给决策会话。
