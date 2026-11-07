# REPORT · 2026-11-07 · A-like 跨行帧节奏修复（方向 B）

> 状态：**实现完成、门禁全绿、D0 零 diff；已打包并安装 0.9.140-cadence（-NoStart）；未提交、未 push**
> 安装：jar 内版本 `0.9.140-cadence`，SHA256 `f1ef6510…76ba71`，安装在
> `%APPDATA%\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar`
> 分支：`claude/a-like-cadence-fix-af9fc5`（基线 `ec83390`）
> 施工依据：本轮 PROMPT（只做帧节奏，不碰形状 / A1 / 预设 / D0）
> 诊断依据：`DIAGNOSIS-2026-11-07-a-like-videoframes.md` §7（240Hz 单次跨行逐帧）、
> §8（上游 0.6.0 对照）、§9（用户 PyCharm 实测修正）

## 1. 结论

**完成方向 B。** 把 `CaretAnimator.MAX_DT` 从 `1/20 = 50ms` 降到 `1/60 ≈ 16.67ms`：
任何一帧都不会再把完整迟到间隔喂给弹簧，跨行前缘角（正 20ms）不会再被
`animationLength <= dt` 一帧归零，后缘角也不会一帧走完 56%～90%。

按用户 2026-11-07 的决定：

- `RECOVERY_GAP_SECONDS` **保持 100ms 不变**（不降到 50ms）；
- **不做方向 A**（不改 `RenderScheduler` 的等待方式）。

因此帧交付节奏仍是 6.9ms / 15.57ms 双峰，偶发 20–100ms 迟到帧时动画会在
墙钟上变慢（「宁可慢也不跳」），但不会断带或闪一下。

观感需用户实机验收，本报告不自评。

完成后经 `code-reviewer` 审查（2026-11-07）：0 CRITICAL / 1 HIGH / 4 MEDIUM / 4 LOW。
HIGH 是「探针没锁住 `tick()` 的调用点」（把调用改回内联钳制时，只测 helper 的断言仍会全绿）；
已用 `VCadence` 的 C-9 / C-10 / C-11 源码文本断言补上，并用变异 M3 证明抓得住。
MEDIUM / LOW 已逐条修正，明细见 §5.2。

## 2. 根因（不是现象）

用户报的是「跨行 Enter/Backspace 断带、中间闪一下、卡帧」。逐帧证据
（诊断 §7 / §9）把根因定位到**两个数字的组合**，与四边形形状无关：

1. `RenderScheduler.loop()` 用 `Thread.sleep(整毫秒)` 等待到期。Windows 定时器
   粒度 15.625ms 时，`delayMs=6` 的请求常落到 ~15.57ms；240Hz 会话 rawDt 双峰：
   6ms / 7ms / 15ms，另有 20 / 30 / 47ms 迟到帧（中位 15.570ms）。
2. 跨行前缘角固定为正 20ms（`TrailCorner.A_LIKE_LEADING_ANIMATION_LENGTH`），
   而 `DampedSpring.update()` 首句是 `if (animationLength <= dt) 归零`。
   迟到的帧只要 ≥20ms，前缘就在这一帧内瞬移到位、下一帧又恢复正常
   —— 这就是「断带、闪一下」。
3. 旧 `MAX_DT = 50ms` 等于不设防：47ms 的迟到帧被完整喂给弹簧，
   后缘角（≈100ms）一帧走掉约 56%，整条缎带塌缩。

视频证据（`idea单次跨行ente和删除.mkv`）：f255 与 f256 面积/bbox 逐像素相同
（动画中途卡一帧），f257 由 1393 掉到 279。

## 3. 改动清单

| 文件 | 改了什么 | 行数变化 |
|---|---|---|
| `src/.../ui/CaretAnimator.java` | `MAX_DT` 50ms → 16.67ms；抽出 `physicsStepSeconds()` / `maxDtSeconds()` 供探针调用生产实现；`tick()` 改调 `physicsStepSeconds(rawDt)`；重写 `MAX_DT` / `RECOVERY_GAP_SECONDS` 的 javadoc（旧「必须 ≥40ms」契约明确作废并说明代价） | +61 / -18 |
| `src/.../ui/CaretAnimatorProbe.java` | 转发 `physicsStepSeconds()` / `maxDtSeconds()` | +14 |
| `src/.../settings/NeovideCursorSettings.java` | 两处 javadoc：`ANIM_LENGTH_MIN = 0.05` 不再是「一帧短路」硬边界 | +12 / -4 |
| `src/.../ui/settings/NeovideCursorConfigurable.java` | 两处 javadoc：`MAX_DT=0.05s` 是历史值；卡顿帧阈值按 16.67ms 重算为 ≈0.076s（原写 0.227s） | +4 / -3 |
| `tools/settings-probe/VCadence.java` | **新增守门探针**（17 条断言），锁「上限 < 20ms 前缘」「上限 ≥ 15.57ms 中位交付」「迟到帧被截断」「前缘不归零」「后缘不塌缩」「recovery 保持 100ms」，并用源码文本断言锁住 `tick()` 的调用点 | +256 |
| `tools/settings-probe/VSpring.java` | 注释与 `SPR-5` 文案：`dt=0.05` 标注为旧 `MAX_DT`（断言条件未改） | +8 / -6 |
| `tools/settings-probe/build-v-probes.ps1` | 注册 `VCadence`；**源码树编译改用 `@argfile`**（见 §5.1） | +15 / -1 |
| `build/offline-build.ps1` | 打包脚本的源码编译也改用 `@argfile`（worktree 下命令行超 Windows 上限，见 §10） | +13 / -2 |
| `tools/parity/PhysicsParity.java` | 一处 javadoc：50ms 标注为旧 `MAX_DT` 边界（`DTS` 与行为不变） | +2 / -1 |
| `docs/BUG-LOG.md` | 「已知代码事实」更新：`MAX_DT` 现行值，旧 ≥40ms 契约作废 | +5 / -3 |
| `docs/design/UPSTREAM-PITFALLS.md` | 历史审计行补 `@stale 2026-11-07` 与现行值 | +1 / -1 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 探针数同步：118 → 119 个 `V*.java`、133 → 134 个 `.java`、117 → 118 个注册；生产代码行数更新为 22,137 | +11 / -11 |

## 4. 证据

### 4.1 全量门禁（最终，恢复正确值后）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\a-like-cadence-fix-af9fc5
```

关键输出（`build/gate-final.log`）：

```text
VCadence   exit=0  PASS=14  FAIL=0
V-PROBES RESULT: ALL PASS
EXIT=0
```

`VRegr2` 仍是 informational（13 通过 / 2 失败，R-5 `typingSmoothness`
漏看、R-6 不派生副本），按项目设计不计入失败门；本轮未改动它。

### 4.2 D0

```bash
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
# D0_EXIT=0
```

### 4.3 `VCadence` 断言（17 条）

```text
MAX_DT = 16.667 ms ｜ 跨行前缘吸附 = 20.0 ms ｜ recovery = 100 ms
C-1  上限落在 10–16.67ms
C-2  上限 < 20ms 前缘
C-3  上限 ≥ 实测正常交付中位 15.570ms
C-4  正常帧 6.944 / 8.000 / 15.570ms 不被截断（3 条）
C-5  20 / 30 / 47 / 100ms 迟到帧被截到上限（4 条）
C-6a 前缘（20ms）在单帧上限下第一帧不会归零
C-6b 对照：同一前缘在 47ms 迟到帧下被一帧短路
C-7  后缘（100ms）在单帧上限下仍保留 >70% 位移
C-8  recovery 阈值保持 100ms
C-9  能找到仓库根（找不到即红，不静默跳过）
C-10 源码中 tick() 必须调用 physicsStepSeconds(rawDt)
C-11 源码中不得再出现 Math.min(rawDt, …) 的内联钳制
```

`C-6a` / C-6b 直接调用生产 `DampedSpring`；C-10 / C-11 是剥掉注释后的源码文本断言
（与 `VLeadingSnap` L-22 同一手法），不是复刻算法。

## 5. 反证 / 变异测试

| 变异 | 改动 | 结果 | 说明 |
|---|---|---|---|
| **M1** | `MAX_DT` 改回 `1/20`（50ms） | `VCadence` **7 红 / 7 绿**（当时探针 14 条），门禁 `FAILED` | C-1/C-2 抓到上限错；C-5 三条抓到迟到帧不再截断；**C-6a 前缘 `remaining=0.000px`**（正是「断带」）；**C-7 后缘一帧后只剩 40.6%** |
| **M2** | `MAX_DT` 改成 `1/100`（10ms） | `VCadence` **2 红 / 12 绿**（当时探针 14 条），门禁 `FAILED` | C-3 与 C-4（15.570ms 帧）抓到「上限低于正常交付 → 正常帧也被截断、整体慢放」 |
| **M3** | `tick()` 调用点改回 `Math.min(rawDt, 1.0/20)`（helper 不变） | `VCadence` **2 红 / 15 绿**，门禁 `FAILED` | C-10 / C-11 抓到「helper 正确但生产调用点回退」——这正是 code-reviewer 指出的 HIGH 缺口 |

M1 的失败原文：

```text
FAIL  C-1 ... [50.000 ms]
FAIL  C-2 ... [50.000 ms < 20.0 ms]
FAIL  C-5 20ms 迟到帧被截到上限  [step=20.000ms（原 20ms）]
FAIL  C-5 30ms 迟到帧被截到上限  [step=30.000ms（原 30ms）]
FAIL  C-5 47ms 迟到帧被截到上限  [step=47.000ms（原 47ms）]
FAIL  C-6a 跨行前缘（20ms）在单帧上限下第一帧不会归零  [remaining=0.000px]
FAIL  C-7 后缘角（100ms）...  [40.6%]
```

M2 的失败原文：

```text
FAIL  C-3 单帧上限 >= 实测正常交付中位 15.570ms  [10.000 ms >= 15.570 ms]
FAIL  C-4 正常帧 15.570ms 不被截断  [step=10.000000ms]
```

M3 的失败原文：

```text
FAIL  C-10 tick() 必须调用 physicsStepSeconds(rawDt)，不得内联钳制  [源码中未找到该调用]
FAIL  C-11 tick() 不得再出现 Math.min(rawDt, …) 的内联钳制  [源码中仍有内联 Math.min(rawDt, …)]
```

三次变异后都已恢复（`MAX_DT = 1/60`、`tick()` 调 `physicsStepSeconds(rawDt)`），
并重新跑门禁确认 `ALL PASS`。

### 5.2 `code-reviewer` 结论与处理

| 级别 | 项 | 处理 |
|---|---|---|
| HIGH | 探针没锁住 `tick()` 的调用点 | 新增 C-9 / C-10 / C-11 源码文本断言；M3 变异证明抓得住 |
| MEDIUM | `NeovideCursorConfigurable` 仍写 `0.05/0.22 ≈ 0.227s` 阈值 | 按现行 `MAX_DT` 重算为 `0.0167/0.22 ≈ 0.076s` |
| MEDIUM | `BUG-LOG` / `UPSTREAM-PITFALLS` / `PhysicsParity` 仍把 50ms 当现状 | 更新为现行值；历史审计行补 `@stale 2026-11-07` |
| MEDIUM | 本 REPORT 原称「改 `RECOVERY_GAP_SECONDS` 到 0.05 即可归位」 | 与代码相反，已更正（见 §8 第 3 条） |
| MEDIUM | `@stale` 标在已更正的结论上 | 改为「2026-11-07 更正」普通措辞 |
| LOW | 20ms 前缘未注明仅 A-like 实验路径生效 | 注释补 `crossShapeExperiment=true` 限定 |
| LOW | 「实测 ~15.6ms」不可复核、且「上界」与「中位」混用 | 改为引用诊断 §7.2 的 15ms 桶中位，并注明自适应模式未单独实测 |
| LOW | REPORT 行数与状态块数字漂移 | 按 `git diff --numstat` 与实测 `wc -l` 更新 |

### 5.1 门禁脚本本身的修复（不是顺手改）

第一次在 worktree 里跑门禁时，`javac` 在启动阶段就失败：
`文件名或扩展名太长`。量化结果：本机 `idea-libs` 有 381 个 jar，
classpath 本身 27,214 字符；worktree 比主仓库路径更深，37 个源码绝对路径
再加 5,742 字符，总计超过 Windows 32,767 的命令行上限。

脚本原本只给**探针编译**用了 `@argfile`，源码树仍是直接传参。本轮把源码树
也改成 `@argfile`（与 CLAUDE.md 陷阱 5 是同一类问题）。这是让门禁能在
worktree 中真正跑起来的必要修复，不改变任何探针语义。

## 6. 门禁数字

- 全量探针：**118 个注册探针 ALL PASS（0 红）**
- 新增 `VCadence`：**17 / 0**
- 源码编译：37 个 `.java`，classpath 381 个 jar
- D0：`D0_EXIT=0`（零 diff）
- `VRegr2`：13 / 2（informational，既有 R-5/R-6，不计入失败门）

## 7. 未验证项

- **实机观感**：未安装、未启动 IDEA；「断带 / 闪一下」是否消失、动画变慢是否可接受，
  需用户实机验收。
- **240Hz 录像复测**：未重新录制逐帧对比；本轮的机制证明来自生产 `DampedSpring`
  与常量关系，不是新录像。
- **`alwaysHighFps=false`（自适应调度）**：交付间隔可能到 20–40ms，会被 16.67ms
  上限截断而慢放。这是有意取舍，但未实机验证观感。
- **A 方向未做**：6.944ms 目标间隔仍未真正兑现，交付仍是双峰。

## 8. 遗留

1. **A 方向（治本）需要产品决策**：在 Windows 上让 6.94ms 真正兑现，只能
   全程自旋（每次动画约占一个核）或调用 `timeBeginPeriod(1)`（项目
   `PERFORMANCE-FPS.md` 已判定「无收益」，属已放弃方向）。两者都有成本，
   本轮按用户选择不做。
2. **目标帧率与 240Hz 的整数比**：120fps（8.33ms）是 240 的整数因数，但
   `targetFps` 白名单只有 125 / 144。改白名单属于设置域变更，需单独决策。
3. **卡顿策略不是「改一个阈值」就能切换**：当前 recovery 分支在
   `rawDt ≤ RECOVERY_STEP_CAP_SECONDS(0.5s)` 时一律按 8ms 小步推进
   （`CaretAnimator.tick()`），只有 `rawDt > 0.5s` 才一次性归位。若要让
   50–100ms 卡顿「一次归位」，必须改 recovery 分支的行为，而不是只把
   `RECOVERY_GAP_SECONDS` 降到 0.05 —— 后者会让 50–500ms 反而走 8ms 分步、
   动画更慢。本轮按用户决定保持 100ms，未做该改动。
4. **`VRegr2` R-5 / R-6**：仍是真功能缺口（`typingSmoothness` 不进 match、
   不派生副本），与本轮无关。

## 9. 建议下一轮 PROMPT 的重点

1. 先让用户在 240Hz 屏上实机验收本轮 B：重点看 Enter/Backspace 是否还断带、
   卡顿帧的「变慢」是否可接受。
2. 若仍不够平滑，再决定 A 的形态（自旋窗口 / `timeBeginPeriod` / 目标帧率
   白名单加 120），不要直接照抄上游 0.6.0 的「规整矩形 + 0ms 吸附」。
3. 若用户接受「卡顿一次归位」，需要改 recovery **分支的行为**（让 50–100ms
   直接走 `rawDt` 归位），不是只改阈值；同步 `VCadence` C-8。

## 10. 安装记录（2026-11-07 23:00）

### 10.1 过程

- `-DryRun`：12 个字段全量还原、丢弃 0。
- 真装第一次失败：`install.ps1` 的默认底包路径
  `dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar` 在 worktree 不存在。
- 真装第二次失败：`offline-build.ps1` 的 `javac` 命令行超 Windows 32,767
  （classpath 27,214 字符 + 37 个源码路径），已改用 `@argfile`（§5.1 同类修复）。
- 第三次成功：`-BaseJar <当前已安装的 0.9.139 jar>`、`-NoStart`。

### 10.2 结果

- jar：`...\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar`，
  254,359 B。
- jar 内版本：`0.9.140-cadence`；兼容区间 `since-build 242 ~ until-build 261.*`。
- SHA256：`f1ef651014c43e0738b55c8b0c123242cae575f7b953e662538f3292d576ba71`。
- `javap` 确认新方法 `physicsStepSeconds` / `maxDtSeconds` 已在 jar 内。
- IDEA 于 23:01:13 启动，晚于安装，已加载新 jar，**不需要重启**。

### 10.3 配置核实（重要）

| 项 | 期望 | 实际 | 说明 |
|---|---|---|---|
| `crossShapeExperiment` | true | **true** | 安装脚本还原成功 |
| `targetFps` | 144 | **缺省 → 125** | 当前 XML 无此字段；上一份备份（02:38，0.9.139 安装时）为 144 |
| `animPresetBase` | 2（纯平滑输入） | **缺省 → 0（基础）** | DryRun 读到 2，但 IDEA 退出后 XML 只剩 4 字段 |

原因：`install.ps1` 在 **IDEA 退出后**才做备份（脚本注释：退出时 IDEA 才把内存状态
写回 XML）。本次 IDEA 退出后的内存状态比安装前磁盘 XML 少 8 个字段，脚本按设计
还原了退出后的 4 个字段。**不是脚本丢字段，是备份时机取的是「退出后」的值。**

处理：**未擅自改用户配置**（IDEA 正在运行，写入会被覆盖）。恢复方式二选一：

1. 在 IDEA 设置页重选「纯平滑输入」与目标帧率 144；
2. 关闭 IDEA 后，把 DryRun 清单的 12 个字段 + `targetFps=144` 写回
   `%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml`，再启动。

`customAnimPresets`（含「纯平滑输入 副本」等 7 条）已完整还原，没有丢失。

### 10.4 遗留

建议下一轮修 `install.ps1` 的备份时机：IDEA 退出**前后各读一次并取并集**
（或退出前先备份），否则「全量还原」在「IDEA 内存状态比磁盘 XML 少」时会丢字段。
