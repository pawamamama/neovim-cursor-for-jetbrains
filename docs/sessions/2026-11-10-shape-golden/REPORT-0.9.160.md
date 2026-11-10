# REPORT · 0.9.160 —— MAX_DT 1/30 + 删焦点吸附 + 形状金表

> 执行会话，2026-11-10。任务书：`MERGE-PLAN-0.9.160.md`，架构依据：`UPSTREAM-TRUTH-VS-1.0.1.md`。
> 分支：`claude/maxdt-upstream-1over30-8c768b`（本 worktree）。未 push、未建 PR。

---

## 1 结论

**四件事全部完成，全量门禁 `ALL PASS`，D0 零 diff。**

1. `MAX_DT` 1/60 → 1/30（真上游值），javadoc 与 5 处写死的 "16.67ms" 文案同步。
2. 焦点吸附（`FocusSnapState.shouldSnap`/`lostSinceSnap`/`pending`）已删，强制活跃档
   （`FOCUS_ACTIVE_FRAMES`/`wantsActiveTier`）保留；`SpringTrail.targetDiffers()` /
   四参 `snapToTarget()` 随唯一调用方一起删干净，不留死代码。
3. `VCadence.java` 的 E-1 / 边界映射 / E-8 / E-8b 按新 `MAX_DT` 重算，契约变更理由
   写在类注释与每条断言旁；`VSpring`/`VPerf`/`VPerf2`/`PhysicsParity` 的 `1/60`
   逐个确认后**未改**（它们算的是「假设 60fps」，与 `MAX_DT` 语义不同）。
4. 新增 `VShapeGolden.java`（五组动作 × rank[4]+duration[4] 形状金表），已注册进
   `build-v-probes.ps1`，是硬门禁（不在 `$informational` 名单）。

**打包**：`dist/neovide-cursor-0.9.160.jar`（262,425 字节），jar 内自检
`<version>0.9.160</version>`、`since-build=242`、`until-build=261.*` 均 OK。

---

## 2 第一步实测的数字（与任务书 §2.2 手算值的对照）

任务书 §8.3 要求：先实测，对不上就停下报告，不许按手算值改常量。

**做法**：没有另建 0.9.138 worktree 取数——任务书 MERGE-PLAN-0.9.160.md 的方案是
「直接在 main 上改两处」，不是从 0.9.138 cherry-pick，所以金表的基准直接在本
worktree 用生产 `SpringTrail`/`TrailCorner` 反射驱动取数（与 `VLeadingSnap.java`
的 `uiPathDurations`/`crossDurations` 同一手法：不复刻算法，只调生产方法、读生产字段）。

| 项 | 任务书手算值（§2.2） | 实测值 | 结论 |
|---|---|---|---|
| `deriveTrailFactors(4.5, 0, 0)` | `[0.86, 0.86, 0.32, 0.32]` | 同上（由 SG-1/SG-2 的 duration 反推：`0.11×0.86=0.0946`、`0.11×0.32=0.0352` 逐位吻合） | ✅ 一致 |
| 短跳四角时长 | `94.6/94.6/35.2/35.2 ms` | SG-1 `duration=[0.0946,0.0352,0.0352,0.0946]`（TL,TR,BR,BL） | ✅ 一致（集合相同，只是按角序排列） |
| 跨行四角时长 | `100/50/0/0 ms` | SG-3 `duration=[0.050,0.000,0.000,0.100]`（TL,TR,BR,BL） | ✅ 一致 |

**连跑 3 次确认数字稳定**（命令、输出见 §4.1），三次 `VShapeGolden` 打印的
`PRINT` 行逐字节相同，`ALL PASS`。

**结论：任务书 §2.2 的约束表成立，按计划把 `MAX_DT` 改成 `1/30`。**

---

## 3 改动清单

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `src/main/java/.../ui/CaretAnimator.java` | `MAX_DT` 常量 `1.0/60→1.0/30`；javadoc 补四约束表；`:211`/`:1476-1478` 的 "16.67ms" 文案；删 `FocusSnapState` 的 `lostSinceSnap`/`pending`/`shouldSnap()`/`lostSinceSnapForProbe()`，保留 `FOCUS_ACTIVE_FRAMES`/`wantsActiveTier()`；删 tick 里的吸附消费分支（原 `targetDiffers`+`snapThisTrail`），改为恒走 `setTarget()` | MERGE-PLAN §2/§3，真上游值对齐；只删吸附、保留活跃档是用户原话拍板 |
| `src/main/java/.../ui/SpringTrail.java` | 删 `targetDiffers(double,double,double,double)`、`snapToTarget(double,double,double,double)` 四参重载 | 吸附分支删除后唯一调用方消失，纪律四-J②「产生死代码→删干净」 |
| `src/main/java/.../settings/NeovideCursorSettings.java` | `:80-81`、`:1069-1072` 的 "16.67ms"/"MAX_DT=0.05s" 文案改为 1/30 对应值 | 同步落点表 §2.3 |
| `src/main/java/.../ui/settings/NeovideCursorConfigurable.java` | `:233-242` 的阈值重算（`0.0167/0.22≈0.076` → `0.0333/0.22≈0.151`） | 同上 |
| `tools/settings-probe/VCadence.java` | `MAX_DT_S`、`BOUNDARIES`（30ms 换成 40ms+新增 31.2ms）、E-1、E-8/E-8b 全部重算并反向；类 javadoc 写清三条契约变更理由 | 任务书 §4；`UPSTREAM-TRUTH-VS-1.0.1.md` §五.5.3 |
| `tools/settings-probe/VFocusSnap.java` | 删 F-1~F-14 里测吸附的部分（`snapPending`/`shouldSnap`/四参 `snapToTarget` 等），改写 F-19/F-20 为「契约变更：吸附消费点已删」，新增 F-32/F-33 | 生产代码删除后原断言编译不过；这是让 ① 项能落地验证的必要配套 |
| `tools/settings-probe/VShapeGolden.java` | **新建**：五组动作（SG-1~SG-5）× rank[4]+duration[4] 金表，反射驱动生产 `SpringTrail` | 任务书第 4 项；补「123 个探针零覆盖形状数字」的窟窿 |
| `tools/settings-probe/build-v-probes.ps1` | `$mains` 注册 `VShapeGolden` | 不注册 = 从不运行 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 探针计数 123→124 个 `V*.java`、138→139 个 `*.java`、122→123 个注册探针 | 新增探针后三处文档数字契约（`VDocCheck` D-2） |

**口径说明**：取数没有换口径——全程走真实 `SpringTrail` 反射驱动（`setTarget`→
`applyCharsMoved`→`update`→读 `idxScratch`/`corners`），与 `VPreviewRank.java`
的 `productionRanks()` 手法一致，不是简化路径，也没有绕过设置页链路后再做近似。

---

## 4 证据

### 4.1 三次重复取数（确认数字稳定）

命令：
```
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo <worktree>
```
三次运行，`VShapeGolden` 的 `PRINT` 行逐字节相同：
```
PRINT  SG-1 单行右移（输入）  实测=0,2,3,1|0.094600,0.035200,0.035200,0.094600
PRINT  SG-2 单行左移（删除）  实测=2,0,1,3|0.035200,0.094600,0.094600,0.035200
PRINT  SG-3 跨行向上  实测=1,3,2,0|0.050000,0.000000,0.000000,0.100000
PRINT  SG-4 跨行向下  实测=2,0,1,3|0.000000,0.100000,0.050000,0.000000
PRINT  SG-5 斜跳（单行、纵向分量 > 横向）  实测=0,1,3,2|0.094600,0.094600,0.035200,0.035200
```
三次（RUN1/RUN2/RUN3）均 `VShapeGolden exit=0  PASS=5  FAIL=0`。

### 4.2 最终全量门禁

```
V-PROBES RESULT: ALL PASS
```
```
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
D0_EXIT=0
```
全程 124 个 `V*.java`，123 个注册进门禁；`VRegr2`（informational，不计入失败门）
仍是 13 通过 / 2 失败（`R-5`/`R-6`，`typingSmoothness` 既有缺口，本轮未动）。

### 4.3 VCadence 完整输出（改动后）

```
=== V-CADENCE：步长 = min(rawDt, MAX_DT=33.3ms) ===
  MAX_DT = 33.3 ms ｜ 跨行前缘 = 20.0 ms ｜ recovery 阈值 = 100 ms ｜ recovery 上限 = 0.5 s
  PASS  E-1 单帧上限 = 1/30 ≈ 33.3ms（2026-11-10 改为真上游值，契约变更）  [33.333 ms]
  PASS  E-2 rawDt=1.0ms → 步长 1.0ms
  PASS  E-2 rawDt=8.0ms → 步长 8.0ms
  PASS  E-2 rawDt=31.2ms → 步长 31.2ms
  PASS  E-2 rawDt=40.0ms → 步长 33.3ms
  PASS  E-2 rawDt=200.0ms → 步长 33.3ms
  PASS  E-2 rawDt=2000.0ms → 步长 33.3ms
  PASS  E-7 上限内的常规帧原样通过（6.9 / 8 / 15.57ms）
  PASS  E-8 契约变更：dt=33.3ms（MAX_DT）时 20ms 前缘一帧归零（1/30 下 leadingSnap 真正瞬移）
  PASS  E-8b 原始间隔 20ms 时有效步长不被钳（1/30 > 20ms），前缘仍一帧归零
  ...（E-9~E-18 全部 PASS）
RESULT: 20 passed, 0 failed
```

### 4.4 四组变异测试（每次变异后删 `build\v2-probe\classes` 全量重编译）

| # | 变异 | 预期 | 实测 |
|---|---|---|---|
| 1 | `CaretAnimator.MAX_DT` 改回 `1.0/60` | E-1 必红 | ✅ `VCadence exit=1 PASS=13 FAIL=7`：E-1（`16.667 ms`）+ 3 条边界映射 + E-8/E-8b 一起红 |
| 2 | `MAX_DT` 改成 `1.0/20` | E-1 + 边界映射必红 | ✅ `VCadence exit=1 PASS=16 FAIL=4`：E-1（`50.000 ms`）+ 40/200/2000ms 三条边界映射红 |
| 3 | `physicsStepSeconds` 删掉 `Math.min` | 边界映射必红 | ✅ `VCadence exit=1 PASS=16 FAIL=4`：40/200/2000ms 三条边界 + E-16（源码接线）红 |
| 4 | `TrailCorner.jump()` 跨行分支 `rank>=2` 改成 `rank>=1` | `VShapeGolden` 必红 | ✅ `VShapeGolden exit=1 PASS=3 FAIL=2`：SG-3（跨行向上）与 SG-4（跨行向下）红，SG-1/SG-2/SG-5（短跳分支，不受影响）仍绿 |

四组变异测完全部已还原，还原后重跑门禁回到 `ALL PASS`（见 §4.2）。

### 4.5 焦点吸附删除后的验证

`VFocusSnap`（已重写）16 条全 PASS，关键两条：
- `F-19`（契约变更）：生产源码里 `shouldSnap`/`snapThisTrail`/`trail.targetDiffers(cx` 均已不存在。
- `F-33`（契约变更）：目标变化恒播动画，验证吸附分支已彻底消失、不存在跳过动画的路径。

---

## 5 未验证项 / 遗留

1. **实机验收未做**——本轮按用户要求「不要给他菜单、不要开放式提问」，
   三个问题（打字黏不黏 / 跨行缎带在不在 / 形状稳不稳）由用户自己装上后判断，
   本报告只负责交付可装的 jar 与证据链。
2. **`VRegr2` 的 `R-5`/`R-6`**（`typingSmoothness` 既不进 match 也不派生副本）是
   既有真实缺口，informational，本轮未动，不在本次任务范围内。
3. **`fork/main` 与本地分叉**：`git rev-list --left-right --count fork/main...HEAD`
   = `0  42`——本地领先 42 个提交未推送（含本轮及之前几轮未 push 的工作），
   远程没有本地缺的提交。本轮未 push、未建 PR，符合任务约束。
4. **跨行三档公式未改**（仍是 `100/50/0/0`，不是真上游的 `100/72/42/22`）——
   任务书 §6「不要改跨行三档公式」，这是刻意保留的已知行为，不是遗漏。
5. **`leadingSnap`/`crossShapeExperiment` 均未开、未改**——按任务书要求零接触，
   但 `MAX_DT=1/30` 下 `leadingSnap` 的行为已经改变（见 `VCadence` E-8 的契约变更
   说明：20ms 前缘现在会真正瞬移），这是**用户自己勾选后才会体验到**的副作用，
   不是本轮代码改动的目标，只是如实记录在案（对应 MERGE-PLAN §9）。

---

## 6 装机说明（**不要自己装，给用户的命令**）

装 0.9.160 之前，**先备份现在装着的 0.9.138 jar 和配置**（用户硬性要求）。

在 PowerShell 里（用户的实际环境）：

```powershell
$backupDir = "D:\deepseekwork\_config-backup\before-0.9.160-$(Get-Date -Format yyyyMMdd-HHmmss)"
New-Item -ItemType Directory -Force -Path $backupDir | Out-Null
Copy-Item "$env:APPDATA\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar" -Destination $backupDir
Copy-Item "$env:APPDATA\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml" -Destination $backupDir
```

jar 产物位置（本 worktree）：

```
D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\maxdt-upstream-1over30-8c768b\dist\neovide-cursor-0.9.160.jar
```

备份确认无误后，用项目自带的 `build/install.ps1`（会自动备份+全量还原个人配置）安装：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File "D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\maxdt-upstream-1over30-8c768b\build\install.ps1" -Version 0.9.160 -DryRun
```

先看 `-DryRun` 的清单，确认无误后去掉 `-DryRun` 再跑一次真装（需要先关闭 IDEA）。
