# cross-shape-diff —— 跨行 A-like 与真上游逐帧对照（2026-11-17）

> 任务书：`docs/sessions/2026-11-16-cross-shape-upstream-diff/PROMPT.md`（v3）
> 结论与数据：同目录 `REPORT.md`。本目录是**取证工具**，不进生产 jar。

## 组成

| 文件 | 作用 |
|---|---|
| `CrossShapeDiff.java` | 本项目驱动器：反射驱动**生产** `SpringTrail`（update / updateClocked / resolvePaintGeometry），生成两边共用的帧文件与本项目逐帧 CSV。不复刻弹簧 / rank / jump / 时钟。 |
| `upstream-oracle.mjs` | 上游对照器：运行时读用户本机 VS Code 扩展原文（SHA256 核对），截到 `// SECTION 7` 前用 node:vm 沙箱执行，canvas 桩记录每次 fill 的四角。**不改上游一个字，不存上游副本。** |
| `compare.mjs` | 逐帧对照汇总：maxCornerDiff / 分叉帧（>0.5px）/ 宽度与 locked_count 时间序列。 |
| `residue-check.mjs` | 离线疑似残留检测（阶段 A）：detail-painted 涂色包围盒 vs 后续 paint 裁剪区。`--selftest` 自测。 |
| `run-cross-shape-diff.ps1` | 一键：编译 → 跑场景（T-A/T-B）→ 上游对照 → 汇总。 |
| `raf-grid.mjs` | **2026-11-20 新增**：实机 tick 目标序列 → 等间隔 rAF 网格帧文件（默认 240 Hz），可选第 7 列 `scrolling`（S1）。修正 M-1：上游 dt 不再被本机 tick 间隔污染。 |
| `timeline-inputs.mjs` | **2026-11-20 新增**：四类输入集（短列 Enter×7 / R1 Enter / 拖选×3 / 越界大跳 / 方向键×2）的起止 tick 清单。 |
| `timeline-ticks.mjs` | **2026-11-20 新增**：rec 的一段 tick → `TimelineReplay` 统一输入 CSV。 |
| `TimelineReplay.java` | **2026-11-20 新增**：P-old / P-clk 重放驱动器；反射调用生产 `SpringTrail.update` / `updateClocked` + `resolvePaintGeometry`，输出逐 tick 几何与 M2 时间账。 |
| `ac2-check.mjs` | **2026-11-20 新增**：AC-2 首帧闭式解手算对照（不调用生产代码）。 |
| `ac2-sweep.mjs` | **2026-11-20 新增**：7 次 Enter 的旧口径（tick 间隔）vs 240/120/60 Hz 对比表。 |
| `m2-check.mjs` | **2026-11-20 新增**：AC-3 M2 自检（U / P-old / 人为少给 10ms）。 |

## 用法（PowerShell 7，仓库根）

```powershell
# 全部 9 场景 × T-A + T-B（输出到 .scratch/cross-shape-diff/，不提交）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\cross-shape-diff\run-cross-shape-diff.ps1 `
     -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1 `
     -OutRoot .scratch\cross-shape-diff\run1

# 残影检测（实机录制后）
node tools\cross-shape-diff\residue-check.mjs `
     --painted <...-detail-painted.csv> --paints <...-detail-paints.csv> `
     --repaints <...-detail-repaints.csv> --out <新目录>
```

## 口径（读数据前必看）

- **T-A 同时序**：两边理想 240Hz，`dt=min(Δ,1/30)`，本项目走 `update(dt)`。只检验公式与分支。
- **T-B 生产时序**：本项目走 `updateClocked`（R1/R2）+ 同一时刻完整 paint 的
  `resolvePaintGeometry`（R3/R4）。是「EDT 零等待」的理想化生产链；
  实机 EDT 等待的贡献要看实机录制（阶段 C），T-B 测不到。
- **float 精度**：`config.animationLength` 是 float（0.1f≈0.10000000149），上游 JS 是
  double 0.1。坐标差 ~1e-7px 量级且随帧累积到 ~4e-6px —— 生产事实，不是公式分叉。
  AC-2 的 1e-6 判据按此解读（REPORT 有逐场景数字）。
- **charsMoved**：合成场景 line 是逻辑行号（无软换行），经生产 `semanticCharsMoved`
  取 0 / MAX。**已知局限**：同行大跳（L1）会被生产判成「短跳」
  （`|Δy|≤h/2 && chars=0≤3`），上游同一输入走跨行公式 —— 这是 D-08 的实锤案例，
  见 REPORT；不是本工具的 bug。
- **G1/G3 的分叉**：拖动中光标在**同一视觉行内**连续移动时，生产走短跳分支
  （trailFactors 派生系数 + shortAnimationLength=0.13），上游走统一公式
  （hardSnap + 0.1 基数）。这是 X1/D-01 的量化证据。
- 输出目录已有同名文件时**失败不覆盖**；任何一步失败非零退出。