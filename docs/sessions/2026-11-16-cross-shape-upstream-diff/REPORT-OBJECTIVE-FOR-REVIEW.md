# 客观数据报告（供外部强 AI 复核）· 2026-11-20

> 本文件只写**事实、测量结果、代码现状、用户原话**。
> **不写因果结论、不写修法、不写价值判断。**
> 文末 §10 把本次会话中助手做过的解释单独列出，明确标注为「助手判断，未经验证」，
> 供外部判断，不作为本报告的结论。
>
> 用户要求（逐字）：「你不要报告力面带判断，忠实客观」。
> 用户要求写入的一句（§0）。

---

## 0. 用户明确要求写入的一句（逐字）

> 「关于你说的回归我不认同，这个从项目开始一直没有解决，让强ai判断」

**背景事实（两种说法并列，待外部判断）**：

- 助手曾说过：「`TrailClock.onJump` 的 R1 钳制是 0.9.163 为修 E01 加的；
  改它可能重新引入 E01」。
- 用户不同意「回归」这一表述，并指出：这个问题从项目开始一直没有解决。

**可核对的历史事实**（来源：`docs/sessions/2026-11-16-e01-first-frame-clock/REPORT.md`）：

- 0.9.162 → 0.9.163 引入 `TrailClock` 的 R1/R2/R3/R4，提交
  `40ea3c9`（R1+R2）→ `3f553ca`（R3+R4）→ `4314508`（审查修复）。
- 该轮实机验收（用户填，§11）原文：「**部分改善，仍有断带**」。
- 该轮 REPORT 同时写明：「实机观感没有验证（AC-10 是用户填）……不是实机结论」。

两种表述（「改 R1 会回归 E01」 vs 「从项目开始一直没解决」）都保留在此，
本报告不替任何一方下结论。

---

## 1. 环境与安装（实测）

| 项 | 值 |
|---|---|
| IDE | IntelliJ IDEA 2026.1.3（IU-261.25134.95） |
| JBR / JDK | 25.0.3 / JetBrains s.r.o. |
| OS | Windows 11 10.0 (amd64) |
| 显示器 | 240 Hz，缩放 1.50 |
| 插件 | jar 内 `<version>0.9.165`；SHA256 `16C43394D971A63C2DC14B7A374C28665519FED81F42FFE59A74DA111F34DE43`，与 worktree `dist/neovide-cursor-0.9.165.jar` 一致 |
| 配置（只读核对 XML，未改） | `crossShapeExperiment=true`、`targetFps=240`、`animPresetBase=2`（用户命名「基础改长淡入淡出」）、`slopeTicks=0`、`stretchRatioK=4.5`、`animationLength=0.1`、`shortAnimationLength=0.11`、`glowLayers=12`、`glowOpacity=0.55`、`shadowBlurFactor=0.16111112` |
| 上游对照文件 | `C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js`，SHA256 `a9fa8a02264e92974784d9dea2c8be96ad9304c900bdbdbf312a789c0c7bb916`（只读，未复制进仓库） |

---

## 2. 录制清单与数据

原始文件在：
`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-telemetry\`

副本在：
`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\.scratch\cross-shape-diff\`

| 编号 | 操作 | 时长 | E01 标记 | 副本目录 | 与源文件 `cmp` |
|---|---|---:|---|---|---|
| R1 初录 | 长行/短列混合 Enter | 26.2 s | **未按**（用户自述） | `rec-R1/20261120-134741-FREE-*` | 一致 |
| 短列重录 | Enter/Backspace 交替，7 次跳转 | 76.0 s | 7 个 `manual-e01` | `rec-20261120-143517/20261120-143517-FREE-*` | 一致 |
| R2 拖选 | 插电，鼠标快速拖选 20+ 行多次 | 12.5 s | **未按** | `rec-R2/20261120-150543-FREE-*` | 一致 |
| 越界大跳 | 行首光标 / 视口远离，拖选单词 | 12.6 s | 1 个 `manual-e01` | `rec-outview/20261120-152147-FREE-*` | 一致 |
| 方向键滚动 | ↑/↓ + 行末 + 编辑器滚动 | 38.2 s | 2 个 `manual-e01` | `rec-arrow/20261120-155233-FREE-*` | 一致 |

另有 `20261120-152105` / `152122` 两份，summary 记录活动段为 0，未纳入分析。
R3/R4（离电）由用户 2026-11-20 明确取消，未录制。

**录制期间未改用户 XML；切设置由用户在设置页操作。**

---

## 3. 测量方法与口径

### 3.1 遥测流

`schema=2` 的 detail 流（`docs/E01-FRAME-EVIDENCE.md` §4）：

- `detail-ticks`：每 TARGET tick 的时间、EDT 等待、jump_count。
- `detail-trails`：每 tick 每 trail 的四角坐标、目标矩形、四角时长、jump_mask。
- `detail-quads`：真实面板 `addQuad` 槽位。
- `detail-paints`：每次 `paintComponent` 的裁剪区（clip）与时间。
- `detail-repaints`：每次 repaint 申请矩形。
- `detail-painted`（22 列，0.9.165 新增）：主体 `fill` 后记录的**实际画出的四角**、
  `geometry_source`（`tick` / `extrapolated` / `fallback-old` / `fixed`）、
  辉光层数与外扩后的涂色包围盒、`quad_paint_ns`。

### 3.2 离线工具（均在 `.scratch/cross-shape-diff/`，不提交）

- `analyze-rec.mjs`：AC-7 三项（geometry_source 占比、tick vs 实际绘制、
  paint 间隔与耗时）。
- `residue-check.mjs`（仓库 `tools/cross-shape-diff/`）：包围盒 vs 后续 paint 裁剪区。
  **局限**：用涂色包围盒（非实际四边形）；不裁剪组件边界；位置标签按
  **整段录制序号**三等分，不是跨行路径位置。
- `clip-filter.mjs`（本次新增）：把每条涂色包围盒与**它自己那次 paint 的裁剪区**
  求交，区分「绘制时就被 Swing 裁掉」与「可能可见」。
- `residue-visible.mjs`（本次新增）：把 residue 条与自身裁剪区求交。
- `real-replay.mjs`：从实机 `detail-trails` 取每 tick 目标矩形，按实机
  `detail-ticks.start_ns` 生成帧文件，喂 `tools/cross-shape-diff/upstream-oracle.mjs`；
  本项目一侧用**实机记录的四角**（不是重放近似）。
  坐标整体 +1000 偏移以避开上游 `x<=0 && y<=0` 忽略规则，比对时减回。
- `batch-jumps.mjs`：对每个跳转 tick 跑一次上游对照并汇总。
- `make-svg.mjs` / `make-svg-drag.mjs` / `make-svg-synth.mjs`：逐帧 SVG。

### 3.3 已知限制

- 屏幕呈现、屏幕撕裂（X9）**遥测测不到**，只能外部录像。
- 遥测坐标是文档坐标：`current_line` 与 `target_cy` 线性同步；光标可以在可见视口之外。
- 上游对照用**本机 tick 时刻**驱动；上游在 VS Code 里的 rAF 节奏是否相同未验证。
- 合成对照的 T-B 是「EDT 零等待」的理想化生产链，不能模拟实机 EDT 卡顿。

---

## 4. 实机数据结果

> 以下全部为 CSV 直接统计，不含因果解释。

### 4.1 R1 初录（26.2 s，6200 次主体绘制）

| 项 | 值 |
|---|---|
| `geometry_source` | `tick` 4876（78.65%）· `extrapolated` 1083（17.47%）· `fallback-old` 241（3.89%） |
| tick 几何 vs 实际绘制 | `tick` 源差恒 0；外推 396 行 >0.5px（p99 112.26px）；回退 169 行 >0.5px（p50 51.43px） |
| quads 从未被绘制 | 0 |
| paint 间隔 | p50 4.113ms / p99 9.494ms / max 43.175ms |
| `quad_paint_ns` | p50 9.2µs / p99 1.76ms / max 2.97ms |
| 残留（包围盒） | 1 条，84px²，位置「终点」，持续 0ms（测量结束） |
| 残留（与自身 clip 求交） | 1 条可见，84px² |

### 4.2 短列 Enter/Backspace 重录（76.0 s，12902 次绘制，7 次跳转）

| 项 | 值 |
|---|---|
| `geometry_source` | `tick` 12498（96.87%）· `extrapolated` 361（2.80%）· `fallback-old` 43（0.33%） |
| tick 几何 vs 实际绘制 | `tick` 源差恒 0；外推 108 行 >0.5px（p99 34.87px）；回退 18 行 >0.5px（p99 43.65px） |
| quads 从未被绘制 | 6 个 tick；这 6 个 tick 均无 paint 行，且与 `manual-e01` 事件时间相差 <1ms |
| paint 间隔 | p50 4.006ms / p99 6.167ms / max 5202.658ms（活动段之间静置） |
| `quad_paint_ns` | p50 8.5µs / p99 423.5µs / max 1.49ms |
| 残留（包围盒） | 3 条；与自身 clip 求交后 2 条完全不可见、1 条可见 90px²，持续 1.07ms |

**7 次跳转的首帧数据**（本项目一侧 = 实机记录；上游 = 同目标序列、同 tick 时刻）：

| tick | 方向 | 跳变帧真实 dt | 本项目第 1 帧宽 | 上游第 1 帧宽 | 首帧最大角差 |
|---|---|---:|---:|---:|---:|
| 1250 | Enter | 19.77ms | 90.3px | 334.0px | 324.9px |
| 2897 | Backspace | 8.98ms | 90.3px | 226.6px | 154.1px |
| 4370 | Enter | 23.65ms | 90.3px | 351.9px | 368.9px |
| 6027 | Backspace | 9.67ms | 90.3px | 241.8px | 172.5px |
| 7379 | Enter | 14.31ms | 90.3px | 310.6px | 266.7px |
| 9516 | Backspace | 10.63ms | 90.3px | 260.6px | 196.2px |
| 11277 | Enter | 21.78ms | 90.3px | 364.6px | 368.9px |

### 4.3 R2 拖选（12.5 s，2553 次绘制）

| 项 | 值 |
|---|---|
| `geometry_source` | `tick` 66.31% · `extrapolated` 18.33% · `fallback-old` 15.35% |
| tick 几何 vs 实际绘制 | `tick` 源差恒 0；外推 275 行 >0.5px（p99 200.06px）；回退 243 行 >0.5px（p99 53.57px） |
| quads 从未被绘制 | 5 个 tick，全部没有任何 paint 行 |
| paint 间隔 | p50 3.999ms / p99 11.653ms / max 19.090ms |
| `quad_paint_ns` | p50 7.7µs / p99 2.97ms / max 4.88ms |
| 残留（包围盒） | 379 条；与自身 clip 求交后 **378 条完全不可见**、1 条可见 66px²，持续 0ms |

**与上游同输入（从静止 tick 853 回放 60 帧）**：

- 第 1–2 帧逐位一致（0.000 / 0.002px）；第 3 帧首次 >0.5px（9.1px），随后随速度增大。
- 四角纵向跨度：本项目最大 452.5px（13.7 行），上游 249.7px（7.6 行）。
- 首次 >2 行的帧：两边都是第 4 帧；首次 >3 行：两边都是第 30 帧。

### 4.4 越界大跳（12.6 s，1659 次绘制）

| tick | target (cx,cy) | 说明 |
|---|---|---|
| 216–217 | (341, 230) | 静止 |
| 218 | (11, 3011) | 纵向跳 2781px（约 103 行） |
| 220 | (811, 2984) | 再次跳 |
| 221 | (801, 2984) | 再次跳 |
| 222 | (1, 2957) | 再次跳，随后静止 |

- 跳变间隔 10.8–16.6ms；同段 `dispatch_edt_wait` 10–29ms；`dt_ns` 10.8–32.0ms。
- 本项目峰值：高 1911.8px（tick 220），面积 236,953px²（tick 222）。
- 上游同输入峰值：高 1869.1px（第 2 帧）。
- 本项目高度 >100px 持续到 tick 239（tick 218→239 墙钟 **176.4ms**）；
  上游第 5 帧（69.97ms）已降到 71px。
- 第 4–6 帧：本项目 1812 / 1526 / 1374px；上游 329 / 71 / 58px。
- `geometry_source`：`tick` 96.14% · `extrapolated` 3.38% · `fallback-old` 0.48%。
- 残留（包围盒）592 条；与自身 clip 求交后 **591 条完全不可见**、
  1 条可见 54px²（工具位置标签「终点」，持续 2.48s）。
- quads 从未绘制 610 个 tick，全部没有任何 paint 行。

### 4.5 方向键 + 滚动（38.2 s，7249 次绘制，2 个标记）

| 段 | ticks | current_line | target_cy | target_cx | 目标变化帧 |
|---|---:|---|---|---|---:|
| 段1 | 975–1850（876） | 109 → 0 | 2984 → 14 | 1..811 | 109 |
| 段2 | 3463–4508（1046） | 0 → 110 | 22 → 4906 | 恒 1 | 110 |

- `current_line` 与 `target_cy` 线性同步 → 遥测是文档坐标。
- 段2 有 1076/1577 次绘制 y>1500（视口外）。
- 全录制 804/7249 次绘制的包围盒与自身裁剪区完全不相交；可见面积占包围盒 63.9%。
- 两段内 `clear_count=0`、`recovery=0`、`>33ms` 帧为 0。
- `geometry_source`：`tick` 65.87% · `extrapolated` 21.60% · `fallback-old` 12.53%。
- tick 几何 vs 实际绘制：`tick` 源差恒 0；外推 846 行 >0.5px（p99 44.15px）；
  回退 607 行 >0.5px（p99 88.44px）。
- quads 从未绘制 445 个 tick，全部没有任何 paint 行。
- paint 间隔 p50 4.005ms / p99 6.405ms / max 3649.56ms（活动段间静置）；
  `quad_paint_ns` p50 7.9µs / p99 1.24ms / max 1.82ms。
- 官方包围盒残影检测未完成（O(n²)，已停止）；裁剪区过滤见上。

**与上游同输入**：

- 段1（从静止 tick 975）：第 1 帧 0.000px（静止），第 2 帧 23.8px，
  随后 37.1 / 25.9 / 15.5px，之后 <10px。
- 段2（从正确的变化 tick 3464 起）：首帧 0.66px，第 2 帧 9.3px，第 5 帧后 <4px。

---

## 5. 合成对照（C1 / G2）

命令：
`pwsh -NoProfile -ExecutionPolicy Bypass -File tools\cross-shape-diff\run-cross-shape-diff.ps1 -Repo <worktree> -OutRoot .scratch\cross-shape-diff\synth-c1g2 -Scenarios C1,G2`

| 场景 | T-A maxDiff | T-A >0.5px 帧 | T-B maxDiff |
|---|---:|---:|---:|
| C1（行尾 Enter） | 2.3e-6px | 0 | 6.4e-4px |
| G2（加速拖动） | 4.3e-6px | 0 | 9.1e-4px |

- 合成场景没有 paint / 残留流，图中只有上游（蓝）与本项目（橙）；
  两线差 ~1e-6px，图中用蓝粗线 + 橙细线区分。
- 图：`figures/C1-synth.svg`、`figures/G2-synth.svg`。

---

## 6. 代码现状（事实，不含因果判断）

### 6.1 调用链

```
CaretAnimator.java:3276
  trail.updateClocked(dt, now, activeDelayNsForTarget() / 1_000_000_000.0, ...)

CaretAnimator.java:767-773
  private long activeDelayNsForTarget() {
      int fps = targetFps;
      if (fps <= 0) return ACTIVE_DELAY_NS;
      return 1_000_000_000L / fps;
  }

SpringTrail.java:295-312
  boolean updateClocked(double providedDt, long tickNanos, double nominalDt, double maxDt, boolean recovery) {
      final boolean jumpedNow = jumped;
      if (jumped) { assignRanks(); jumped = false; }
      final double dt;
      if (jumpedNow) {
          boolean cross = !corners[0].lastJumpWasShort();
          dt = clock.onJump(cross && !recovery, providedDt, tickNanos, nominalDt);
      } else {
          dt = clock.tickDt(providedDt, tickNanos, maxDt, recovery);
      }
      boolean animating = advanceCorners(dt);
      clock.afterTick(animating);
      return animating;
  }

TrailClock.java:77-88
  double onJump(boolean clocked, double providedDt, long tickNanos, double nominalDt) {
      if (!clocked) { deactivate(); return providedDt; }
      active = true;
      awaitingFirstPaint = true;
      jumpTickNanos = tickNanos;
      clockNanos = tickNanos;
      // R1：跳变帧最多推进一个标称帧，不预支「目标变化之前」的时间。
      return Math.min(providedDt, nominalDt);
  }
```

### 6.2 R1 的设计说明（`TrailClock.java` 文件头注释，原文摘录）

> R1 跳变帧不预支时间：跳变 tick 的步长 = `min(dt, 标称帧长)`。
> R2 首次上屏前时钟暂停：跳变 tick 之后，到该 trail 第一次完整覆盖它的 paint 为止，
> tick 对它的 dt = 0。兜底：`FALLBACK_NANOS`（50ms）内仍无完整 paint，就从那一 tick
> 起恢复按真实时间推进。
> R3 的时钟部分：每次 paint 外推的时间量 = `paintStart − 物理时钟当前时刻`，上限 MAX_DT。
> 短跳（打字/删除）、恢复检测分支、辉光/淡出一律不进入本类规则。

### 6.3 公式（与上游逐行一致的部分，来源：PROMPT §1.3 / 阶段 B 对照）

- 四角时长：`0.1 × {1, .72, .42, .22}[rank]`；对齐度 >0.5 的角 20ms（hardSnap）。
- 实测四角时长（短列录制）：`[20, 100, 72, 20]`（Enter）/ `[72, 20, 20, 100]`
  （Backspace），与上式一致。
- 合成 C1–C4 的 T-A 一边逐帧一致（阶段 B：maxCornerDiff ≤ 4.3e-6px）。

### 6.4 历史

- 0.9.163（`40ea3c9` / `3f553ca` / `4314508`）新增 `TrailClock` R1–R4。
- 该轮实机验收原文：「部分改善，仍有断带」（E01 REPORT §11）。
- 0.9.165 在本次会话前已安装；本会话未改生产代码、探针、上游文件。

---

## 7. 用户原话（逐字摘录，仅去掉编号/「继续加一个」等前缀；未改写）

1. 「前面5-6次是短列的比较卡 后面是长列对照比较丝滑（这轮忘记按e01）了」
2. 「enter瞬间是没有一个平滑帧的直接漂过去的伴随中间拖尾，svg我看了明显是收回帧比较多我观感也是这样 断带可以解释为瞬间到位或者第一帧太平后面逐渐斜」
3. 「蓝色vscode的是正确的（我去vscode确认了），他那个帧是瞬间到位了，我们卡在半路，短列观感更容易撕裂」
4. 「每次都有，这轮整理一下」
5. 「我多弄了几次因为不够直观，鼠标拖动快速位移和vscode 不一样 vscode不会把四角黏在两行三行的宽度（其实不是那么严谨快了vscode也是会黏的，但是绝对不会撕裂，idea的黏住的阈值比较低快一点就黏住了）」
6. 「还有一个测试是我之前发现的我要是光标在行首 我真实窗口在行末或者离得原或者光标不在视野范围内我直接鼠标拖动选一个单词会导致光标回来的时候直接拉伸到诡异的程度 有几个新日志你看看吧有bug」
7. 「使用方向键上||下移动真实编辑区的光标（必须光标到某行行末尾而且每次方向下||上 都到相邻行末尾产生拖尾效果时，并且编辑器被带着滚动并且我一直按着方向键会导致撕裂，为什么限定条件这么多其实就是方向键改变光标行数并且超过编辑区导致滚动（但是小位移也有但是不明显））」
8. 「看不懂 ，离电不弄了，这个算优化方向」
9. **「关于你说的回归我不认同，这个从项目开始一直没有解决，让强ai判断」**

---

## 8. 未测量 / 不可测 / 未完成

- **屏幕撕裂（X9）**：遥测测不到；R3 取消后未做外部录像。
- **离电（R3/R4）**：用户 2026-11-20 明确取消。
- **方向键录制的官方包围盒残影检测**：O(n²) 未完成，已停止；只有裁剪区过滤数据。
- **拖选图的逐帧指认**：用户未做（回复「看不懂 / 离电不弄了」）。
- **实机 EDT 卡顿与上游 rAF 节奏的等价性**：未验证。
- **离电场景、多光标、其他 IDE 版本**：未覆盖。
- **AC-8 的 T-A/T-B 两边重放与完整宽度差序列**：未做；已做的是「实机记录 vs 上游 oracle」。
- **实验关路径**：未采数据（本轮非目标）。

---

## 9. 文件索引（绝对路径）

- 本报告：
  `D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1\docs\sessions\2026-11-16-cross-shape-upstream-diff\REPORT-OBJECTIVE-FOR-REVIEW.md`
- 内部草稿（含判断，供对照，不建议作为外部输入）：
  同目录 `REPORT-DRAFT-C.md`
- 正式阶段 A/B/D 报告：同目录 `REPORT.md`
- 任务书：同目录 `PROMPT.md`
- 图：
  同目录 `figures\real-enter-1250.svg`、`figures\real-drag-854.svg`、
  `figures\C1-synth.svg`、`figures\G2-synth.svg`
- 数据副本：
  `...\worktrees\frame-telemetry-c1\.scratch\cross-shape-diff\rec-R1\`
  `...\rec-20261120-143517\`
  `...\rec-R2\`
  `...\rec-outview\`
  `...\rec-arrow\`
- 分析脚本：`...\.scratch\cross-shape-diff\*.mjs`
- 合成对照输出：`...\.scratch\cross-shape-diff\synth-c1g2\`
- 遥测源目录：`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-telemetry\`

---

## 10. 本次会话中助手做过的解释（仅列出，未经验证，供外部判断）

> 以下不是本报告的结论；只是把助手说过的因果解释集中列出，
> 方便外部 AI 对照 §1–§8 的数据自行判断。每条都不附带「已证明」字样。

1. 助手说：「P1（Enter 斜度）与跳变帧的时间步长相关」。
   依据：7/7 跳转第 1 帧本项目恒 90.3px、上游随真实 dt 变化；
   代码路径 `onJump → min(providedDt, nominalDt)`。
2. 助手说：「P3（断带）在 Enter 上不是未擦除残留」。
   依据：包围盒残留与自身 clip 求交后，活动期间可见未覆盖像素为 0；
   看到的「断」与第 1→2 帧宽度的突变同时出现（90.3 → 324.4px）。
3. 助手说：「P2（拖选变宽）在本轮 R2 数据中，纵向跨度约为上游 1.8 倍」。
   依据：452.5px（13.7 行）vs 249.7px（7.6 行）；起黏帧相同。
4. 助手说：「P4（界外大跳挂尾）与连续跳变 + 跳变帧步长相关」。
   依据：tick 218/220/221/222 连续跳变；本项目 >100px 持续 176.4ms，
   上游 69.97ms 时已降到 71px。
5. 助手说：「P5（方向键滚动撕裂）的形状与上游贴合，候选原因是视口外绘制 /
   局部重绘 / 无 vsync」。
   依据：段1/段2 首帧差 0.000 / 0.66px，随后 <10px；1076/1577 次绘制在 y>1500；
   804/7249 次包围盒与自身 clip 不相交。屏幕撕裂未测。
6. 助手说：「R1 是为修 E01 加的，改它可能回归 E01」。
   **用户明确不认同这一表述**（见 §0）；两种说法并列，待外部判断。
