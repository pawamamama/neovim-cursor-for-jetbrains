# E01 跨行「首帧时钟 + paint 时刻取状态」执行报告（2026-11-16）

> 状态：**待验收**（代码、探针、门禁、打包、**真实安装（用户确认保存后执行）**完成；实机观感未验证）
> 提交：`40ea3c9`（R1+R2）→ `3f553ca`（R3+R4）→ `4314508`（审查修复）　分支：`fix/e01-first-frame-clock`（基于 `8963e81`）　版本：0.9.162 → 0.9.163
> 未 push、未合并、未建 PR。

## 1. 结论

跨行动画现在从「新位置第一次完整画上屏」那一帧起计时，并且每次完整 paint 画出它自己那一刻的弹簧状态。
用附录 A 的四组录制时间戳驱动**生产类**重放：大变形帧 **4/1/2/4 → 5/5/8/7**，逐帧比例与 §1.3 的 M7 序列差 ≤ 0.02（四个事件逐帧全部对上）。

**没做完的一件事**：**实机观感没有验证**（AC-10 是用户填）。上面所有数字都来自「录制时间戳 + 假设 EDT 卡顿时序不变」的离线重放，不是实机结论。
**安装**：0.9.163 已在用户确认「我已保存，装吧」之后真实安装（见 §6 偏离 ①），IDEA 此刻没有运行，下次手动打开才加载。

`behavior_change`（给用户的一句话）：跨行时如果 IDE 在按键前后卡了一下，缎带不再「一上屏就已经缩了一半」，而是从新文字出现那一帧起完整播放约 75–100 ms；代价是这种情况下动画比现在晚结束 8–35 ms。打字/删除不变。

## 2. 为什么这样改（功能类）

PROMPT §1.2 已核实：弹簧计算没错（重算与遥测差 0 px），问题在时间怎么喂。跳变 tick 的 dt 含「目标变化之前」的时间，开 #1 的前缘 20 ms 角在首帧就被 `DampedSpring.update` 首句 `animationLength <= dt` 短路归位；卡顿期间 Swing 又用旧 tick 的几何画了面板。四条规则：

| 规则 | 实现位置 |
|---|---|
| R1 跳变帧步长 = `min(dt, 1/targetFps)` | `TrailClock.onJump` |
| R2 首次完整 paint 之前 tick 的 dt = 0（50 ms 兜底）；首次 paint 后时钟对齐到 paint 时刻 | `TrailClock.tickDt / onFullPaint` |
| R3 paint 时按闭式解外推 `paintStart − 物理时钟`（≤ MAX_DT），纯函数 | `SpringTrail.resolvePaintGeometry` → `TrailCorner.extrapolatedX/Y` → `DampedSpring.extrapolatedPosition` |
| R4 裁剪区不完整的 paint 画上一次完整几何；tick 请求的重绘区 = 当前 ∪ 目标 ∪ 外推 MAX_DT | `SpringTrail.coversCandidate / accumulateRepaintBounds` + `CaretAnimator.computeTrailBounds` |

短跳判据**复用生产**的 `lastShortJump`（新增只读访问器 `TrailCorner.lastJumpWasShort()`），没有另写判据。`DampedSpring` 的闭式解抽成静态 `advance()`，`update()` 与外推共用同一份公式。

## 3. 改动清单

`git diff --stat 8963e81..HEAD`：14 个文件，+1960 / −68（含 PROMPT.md 313 行、探针 818 行）。

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `core/DampedSpring.java` | 抽出 `static advance()`；`update()` 改为调用它；新增 `extrapolatedPosition()` | R3 与 update 共用同一份公式（AC-7） |
| `core/TrailCorner.java` | `lastJumpWasShort()`、`extrapolatedX/Y()`、`getTargetX/Y()`；`update()` 记录钳制上限 | 只读外推接口；外推套同一个 `clampSpring` 上限 |
| `ui/TrailClock.java`（新） | R1/R2 的时间规则，不依赖 Swing | 探针可直接驱动 |
| `ui/SpringTrail.java` | `updateClocked()`、`resolvePaintGeometry()`、`accumulateRepaintBounds()`、`repaintRect()`、`forgetPainted()`；`snapToTarget/startFrom` 停用时钟 | tick 与 paint 两端接线 |
| `ui/CaretAnimator.java` | `tickSpring` 改调 `updateClocked`；`computeTrailBounds` 按 trail 累积；删除无调用方的 `allCorners()` | R1/R2/R4；纪律四-J④不留死代码 |
| `ui/CaretTrailPanel.java` | `addTrailQuad()`、`setPaintCoverage()`、`resolveQuadGeometry()`（paint 前写回槽位）；`clearCorners` 通知 trail 忘掉旧几何 | R3/R4；旧 `addQuad` 签名与行为不变 |
| `ui/FirstFrameClockProbe.java`（新） | 给探针的公开转发（照 `CaretAnimatorProbe`） | `SpringTrail` 是包私有类 |
| `tools/settings-probe/VFirstFrameClock.java`（新） | 44 条断言 | AC-1…AC-7 |
| `tools/settings-probe/build-v-probes.ps1` | 只登记 `VFirstFrameClock` | 不登记 = 从不运行 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 版本 0.9.163、`V*.java` 128、全部 .java 143、源码 56 | `VDocCheck` D-1/D-2（实际改动范围见 §6 偏离 ⑥） |
| `docs/INDEX.md`、`PROMPT.md` | 随提交 1 入库 | PROMPT §5 注 |

`core/NeovideConfig.java`、`RenderScheduler`、`telemetry/**`、`settings/**`、`ui/settings/**`、`install.ps1`、`tools/e01-replay/**`、既有探针断言：**零改动**。

## 4. 证据

### 4.1 门禁（全部在本 worktree、串行、命令：`pwsh … tools\settings-probe\build-v-probes.ps1 -Repo <worktree>`）

| 时点 | `V-PROBES RESULT` | 红的探针 |
|---|---|---|
| 基线（改动前，`8963e81`） | `FAILED（2 个探针未通过）` | `VSleep`、`VSleep2`（+ informational `VRegr2` 13/2） |
| 提交 1（`40ea3c9`） | **`ALL PASS`** | 无（`VSleep/VSleep2` 这次是绿的） |
| 提交 2（`3f553ca`） | `FAILED（2 个探针未通过）` | `VSleep`、`VSleep2` |
| 审查修复后（`4314508`） | `FAILED（1 个探针未通过）` | `VSleep2`（`VSleep` 这次绿） |

`VSleep/VSleep2` 断言的是本机 `Thread.sleep` / `javax.swing.Timer` 的计时粒度（`VSleep2 W-2` 的 `Timer(5)` 实测：基线 15.57 ms、提交 2 门禁 15.55 ms、审查修复后 15.97 ms；出处：各次门禁日志的 `VSleep2` 失败行），不引用任何本次改动的类；失败数值同量级，且在本机**时红时绿**（提交 1 两个都绿；审查修复后 `VSleep` 绿、`VSleep2` 红）。我把它们记为「基线已有、环境相关」，不算本次引入的红，但**不能说它们被修好了**。

门禁其余：`VDocCheck` 4/4、`VShapeGolden` 5/5（AC-7 金表零改动）、`VCadence` 20/20、`VQuad` 13/13、`VFrameDetailTelemetry` 36/36、`VE01Replay` 21/21、`VFirstFrameClock` **44/44**。注册探针 127（基线 126）。
D0：`git diff --exit-code -- …/core/NeovideConfig.java` → `D0_EXIT=0`。

### 4.2 探针打印的四个事件完整序列（格式 面积比例@相对跳变 tick 的毫秒；`PRINT` 行原样）

| 事件 | M0（旧语义，探针复现） 大变形帧 / 最大单帧跌 | 提交 1：R1+R2 | **最终：M7**（探针 = PROMPT §1.3，逐帧比对通过） |
|---|---|---|---|
| 关 #1 | **4** / 0.45 | 4 / 0.41 | **5** / **0.26** `0.93@2 0.67@15 0.50@25 0.45@28 0.41@31 0.32@38 0.26@45 0.20@52 0.16@59 0.13@66` |
| 关 #2 | **1** / 0.27 | 5 / 0.22 | **5** / **0.32** `0.93@8 0.62@24 0.49@31 0.45@33 0.39@38 0.31@45 0.25@52 0.20@58 0.16@65 0.12@72` |
| 开 #1 | **2** / 0.48 | 8 / 0.15 | **8** / **0.14** `0.54@13 0.96@31 0.84@37 0.81@39 0.71@44 0.57@51 0.46@58 0.37@65 0.24@79 0.19@85 0.18@86 0.15@93` |
| 开 #2 | **4** / 0.27 | 6 / 0.28 | **7** / **0.16** `0.54@9 0.97@24 0.81@35 0.66@42 0.63@43 0.54@49 0.43@56 0.34@62 0.27@69 0.22@76 0.17@83 0.14@90` |
| 理想 144 Hz（PROMPT） | 5 / 5 / 8 / 8 | | |

提交 1 的 4/5/8/6 与 PROMPT §1.3 末尾「只做 R1+R2」的 4/5/8/6 一致；最终 5/5/8/7 的四条序列与 §1.3 M7 差 ≤ 0.02（时刻差 ≤ 1 ms）。
AC-3：生产跳变分配四角时长 关 100/0/0/50、0/100/50/0；开 20/100/72/20、72/20/20/100，与附录 A 一致。

### 4.3 变异测试（改坏生产代码 → 探针必红；每次都先 `diff` 确认确实改了，并在 `.scratch/` 的源码副本里做，工作区没动）

| 变异 | 改了什么 | 红的断言 |
|---|---|---|
| M1 去 R1 | `onJump` 返回 `providedDt` | AC-1a/AC-1（关#2 2 帧、开#1 5 帧）、AC-5a，共 9 条红 |
| M2 去 R2 暂停 | 等待期 tick 返回 `providedDt` | **只有 AC-4f 红**（见 §6 偏离 ②） |
| M2b 去首次 paint 的时钟对齐 | `onFullPaint` 不写 `clockNanos` | AC-1a/AC-1/AC-5a，共 11 条红 |
| M3 去 R3 | `paintDelta` 恒 0 | AC-1（关#1 4 帧、开#2 6 帧）、AC-5a/5b/5d，共 9 条红 |
| M4 R4 把不完整当完整 | `full = true` | AC-1（开#1 多出一帧）、AC-5d/5e，4 条红 |
| M5 paint 不调 `resolveQuadGeometry` | 删一行 | AC-7a、AC-7b、AC-7e（3 条红，3 次一致） |
| M6 去视口求交（H1） | `need` 不与 `paintable` 求交 | AC-5e、AC-5f |
| M7 容差 0（M1） | `COVER_TOLERANCE_PX = 0` | AC-5g（`fx=0.13` 即红） |
| M8 去 `forgetPainted`（L1） | 删一行 | AC-7e（3 次一致） |

**过程中的一次作废**：第一轮 M1–M3 我用 `python3` 做替换，本机的 `python3` 是 Windows Store 占位程序，什么也没替换，三次「变异」其实是原代码，结果全绿。我发现 `diff` 为空后整轮作废，改用真实 `python` 重做，上表是重做的结果。

## 5. 未验证 / 未覆盖

- **实机观感**：全部未验证。模拟假设「改动后 EDT 卡顿时序不变」（PROMPT §1.4），实际改动是否影响卡顿时序**未知**。
- **EDT 卡顿的占用者**、屏幕（240 Hz）实际呈现几帧、240 Hz 档能否跑满：未验证（PROMPT 非目标）。
- **Swing 裁剪区被 JViewport 截断**：审查（java-reviewer）约 85% 确信，我**没有在真实 IDE 里验证**。修法（与 `computeVisibleRect` 求交）无论截断是否发生都是保守的，探针用手造的视口矩形覆盖。
- **`g.getClipBounds(clipScratch)` 是否仍在 JDK 内部分配**：没查 JDK 源码；本改动没有新增 `new`，但「paint 热路径零分配」未实测。
- **多光标**：只靠既有门禁（`VMulti` / `VMultiCursorFix` 等）与审查读代码，新探针没有专门构造多 trail 经面板绘制的用例。
- **AFTERIMAGE、静态光标、设置页预览**：代码路径未改（走 `addQuad`），由 `VQuad` 等既有探针守，没有新增断言。
- `VSleep` / `VSleep2` 的红是环境相关，未调查机制（与 CLAUDE.md §二记载一致）。

## 6. 阻塞与偏离（逐条）

① **真实安装推迟到用户确认之后**（已完成，见本条末尾「安装结果」）。DryRun 先跑过（停下来的原因在后半句「但……」）：底包 SHA256 与 `dist\neovide-cursor-0.9.162.jar` 一致（`cac9473bc8904b1436c414848bc3da85f790b9154415b60c17c5f24f3e892961`），备份 8 个字段、**丢弃清单为空**、结构指纹 29，无预期外丢弃。但 `install.ps1` 第 2 步会关闭 IDEA，而我核对时 `idea64`（pid 27300）正开着 `newTank – MapTile.java`，可能有未保存编辑。PROMPT 授权了安装，没有授权在用户工作进行中替他关 IDE，所以停在这里。jar 已打好：`dist\neovide-cursor-0.9.163.jar`，352557 字节，SHA256 `7a27e3d8f621ffe670f2db25bc67af3598f1a60e122a5fa652cf4671fbe5eb0e`，jar 内 `<version>0.9.163`、`since-build=242`、`until-build=261.*`（`offline-build.ps1` 自检输出）。
   **安装结果**（用户回复「我已保存，装吧」之后执行 `build\install.ps1 -Version 0.9.163 -BaseJar <已装 0.9.162> -NoStart`）：脚本退出时 IDEA 已不在运行；备份落在 `D:\deepseekwork\_config-backup\personal-state-20261116-172453.json`（9 个字段，丢弃 0 个）；还原自检 9/9。我另外独立核对：已装 jar 内 `<version>0.9.163`，其 SHA256 与此刻 `dist\neovide-cursor-0.9.163.jar` 一致（`4c3aae4059a64b8d155bff740b4e00845d4dc27ae6611747b24c209e5beb0499`）。注意：安装脚本会重新编译打包，所以这份 jar 的哈希与上面我先前打的那份（`7a27e3d8…`）不同，字节数相同（352557）；源码未变，差别应只是打包时间戳，**我没有逐文件比对**。备份字段数由 DryRun 时的 8 变成 9，多出的是 `crossShapeExperiment = true`（DryRun 之后 IDEA 退出时写入的设置），全量还原，没有丢字段。
   回滚：重装 `dist\neovide-cursor-0.9.162.jar`（SHA256 与原已装版本一致）并用上面的备份 JSON 还原设置。
② **AC-6「去掉 R2 → AC-1 必红」没有达成**。四组录制里，跳变 tick 与第一次完整 paint 之间根本没有别的 tick（首个 paint 在 +2.4～13.4 ms，下一个 tick 在 +18.6 ms 之后），「暂停期间 dt=0」这半条规则录制数据用不到，只有合成的 AC-4f 能抓住。R2 的另一半（首次 paint 后时钟对齐，M2b）AC-1 能抓。三组要求的变异里 R1、R3 满足，R2 靠 AC-4f + M2b。
③ **多了第三个提交**（`4314508`）。PROMPT §8 写两个提交；审查发现的 H1/M1/L1 是真缺陷，我单独成提交，便于单独回退。
④ **提交 1 里带了提交 2 才用的纯函数**（`DampedSpring.extrapolatedPosition`、`TrailCorner.extrapolatedX/Y`）和按最终状态措辞的文档状态行；单独回退提交 2 会留下这几处未被调用的纯读取代码。
⑤ **`plugin.xml` 没改**。PROMPT §5 把它列进 allowed_paths 并要求「版本 0.9.163」，但源文件里本来就没有 `<version>` 标签，版本是 `offline-build.ps1` 打包时注入的（`plugin.xml` 第 43 行注释有说明）。
⑥ **文档改得比 PROMPT「只改 VDocCheck 守的版本与探针数行」多**：除版本行与 `V*.java` 数量，我还更新了 CLAUDE.md 状态块里的版本说明文字、规模行（56 文件 / 28,277 行、143 文件 / 40,716 行）和注册探针数 127，并写明 `detail-quads` 语义变化。都限于三份允许的文档。
⑦ **R1 只对非恢复帧生效**（PROMPT 没写）。恢复检测帧（`rawDt > 100 ms`）沿用既有 8 ms 展开 / 一次性归位语义，否则「离开几秒回来后光标应已在新位置」会被改成补放一帧动画。数据里的四次跳变都不在恢复帧。
⑧ **覆盖判定带 1 px 容差、`resolvePaintGeometry` 形参由面板宽高改为可画范围矩形、重绘矩形公式抽成 `SpringTrail.repaintRect`**：都是审查 H1/M1 的修法；`repaintRect` 的算式与原来逐字相同，`CaretAnimator.computeGhostBounds`（残影）里同样的公式没动。
⑨ **R2 的时钟对齐使后续物理时间整体前移一个「跳变 tick → 首次 paint」的偏移**（规格即如此：下一 tick 的 dt = `now − paint 开始`）。R6 合成时序里这个偏移 0.3 ms。

## 7. 审查记录（java-reviewer，只读）

| 编号 | 问题 | 处置 |
|---|---|---|
| H1 | 裁剪区被视口截断，光标靠近可视区上下沿时覆盖判定永远「不完整」→ 冻结 50 ms 后一直画旧几何 | 已修（与 `computeVisibleRect` 求交）；AC-5f + M6 |
| M1 | 请求区右/下边比需求区最多短 1 px，小数坐标下同样判不完整 | 已修（1 px 容差 + 公式共用）；AC-5g（180 样本）+ M7 |
| L1 | 面板清空 / 光标隐藏后 `hasPainted` 不清除 | 已修；AC-7e + M8 |
| L2 | `detail-quads` 记录 tick 几何，不是画上屏的几何 | **不修**：PROMPT §4 已声明；文档已写 |
| L3 | `getClipBounds(rect)` 可能仍分配 | 未验证，见 §5 |
| L4 | 暂停期间辉光亮度仍按真实时间推进 | **不修**：PROMPT R5「辉光/淡出仍按 tick 推进」 |

审查确认无问题的类别：`advance()` 与原 `update` 逐位等价、线程（tick 与 paint 同在 EDT）、状态机（不可见编辑器 / 连续 setTarget / 跳变中又短跳 / 模式切换 / 恢复帧）、外推几何落在重绘区内、`addQuad` 旧接口与预览不受影响、无新增静默吞异常。

另：自己写的 AC-7e 一开始是时间敏感的不稳定用例（首次画面板要初始化 Swing，外推量被钳到 MAX_DT 时两次几何逐位相同，导致误报）。已改为「预热 + 整段 < 25 ms 才判定 + 最多重试 5 次，5 次都超时就明确 FAIL」，连续 10 次运行 44/44。

## 8. 回退方法（`git apply -R --check` 已验证可用；**没有真的执行回退**）

```bash
# 整个任务回退成 8963e81 的生产代码与探针（只检查，不改工作区）：
git diff 8963e81..HEAD | git apply -R --check

# 只回退 R3/R4 + 审查修复，保留 R1/R2（提交 1）：
git diff 40ea3c9..HEAD | git apply -R --check
```

两条都返回 OK。真要回退时去掉 `--check` 并自行 `git add`；提交 2 之后文档里的探针数 128 / 版本 0.9.163 与回退后的文件不一致，`VDocCheck` 会提醒。
A/B 对比实机观感：重装 `dist\neovide-cursor-0.9.162.jar` 即可（PROMPT §4：不加开关）。

## 9. 契约核对表（PROMPT §5）

| 字段 | 结果 |
|---|---|
| `base.commit` = `8963e81` | 满足（开工 `git log -1` 即 `8963e81`；工作区只有 PROMPT 与 `INDEX.md`，PROMPT §5 注已说明） |
| `base.jar` 已装 0.9.162 | 满足（读 jar 内 `<version>0.9.162`，SHA256 与 dist 一致） |
| `type: behavior` | 满足 |
| `allowed_paths` | 满足；`plugin.xml` 无需改（偏离 ⑤）；两个可选新类 `TrailClock`、`FirstFrameClockProbe` 已用 |
| `forbidden_paths` | 满足：`NeovideConfig` D0 零 diff；`RenderScheduler`、`telemetry/**`、`settings/**`、`ui/settings/**`、`install.ps1`、`tools/e01-replay/**`、既有探针断言均未动 |
| `required_checks` | 基线门禁 ✅、全量门禁 ✅（见 4.1）、D0 ✅、新探针 + 3 组变异 ✅（实做 9 组）、打包 ✅、安装 DryRun ✅、安装 ✅（用户确认后执行，偏离 ①）、**用户实机 ⏳** |
| `scenario_ids` S01–S08 | S04/S05/E01 受影响，S01–S03/S08 应不变——**均未实机复测** |
| `stop_conditions` | 未触发（HEAD 符合；无需改清单外文件；M7 逐帧差 ≤ 0.02；无基线之外的新红；DryRun 无预期外丢弃） |

验收标准：AC-1 ✅　AC-2 ✅　AC-3 ✅　AC-4 ✅　AC-5 ✅　AC-6 ⚠️（偏离 ②）　AC-7 ✅　AC-8 ✅（相对基线无新增红）　AC-9 ✅（已装 jar 内 `<version>0.9.163`，独立核对）　AC-10 ⏳（用户）

## 10. 遗留

- 用户打开 IDEA（0.9.163 已装），做 AC-10：E01 关 / 开各约 10 次 Enter 与行合并，判断「中间帧」是否改善；S01–S03 快速复测。
- 实机后用 C1.1 遥测再采一次，看改动是否改变了 EDT 卡顿时序（模拟的前提）。注意 `detail-quads` 现在是 tick 时刻几何，对比需用 `detail-paints` 的时间戳而不是几何。
- **独立线索（2026-11-16 实机，归因未知）**：「纯平滑 + 前缘贴合（半边拖尾）」下连续快速输入（`fffffffffffffffff`）拖尾不再吞字，形状与 VS Code 不同但行为对了。短跳与 `leadingSnap` 本轮零改动（`VLeadingSnap` 16/16），所以这不是本轮的结果 —— 但「吞字」曾是长期问题，值得单独立项取证（先复现旧版，再定位是绘制 / 时长分配 / 重画时机里的哪一环）。
- 240 Hz 档（`targetFps` 白名单）、EDT 占用者：PROMPT 非目标，另开一轮。
- `.scratch/` 是我在 worktree 里的临时目录（编译产物、变异副本、门禁日志），**未跟踪、未提交**；可由用户确认后删除。

## 11. 验收记录（用户填）

- 实机环境：IntelliJ IDEA 2026.1 + 0.9.163（2026-11-16 安装后实机，未重启前的 `idea64` 已由安装脚本关闭，用户重新打开）
- 结论：**部分改善，仍有断带**。以下为用户逐字观察的整理，**归因未经证实**；凡写「归因未知」的项不得当作本轮修复的效果。

### 11.1 用户观察（整理，保留原话关键措辞）

| # | 观察 | 归因判断 |
|---|---|---|
| 1 | 「enter back 无变化」 | **与本轮设计一致**：未卡顿时新旧逐位相同（AC-4d / R6 合成时序）。 |
| 2 | 一行很长（60 个 `1`）时 Enter，「观感和之前差不多」 | **归因未知**。可能那次没有卡顿，或卡顿形态不同；未采遥测。 |
| 3 | 短行（9 个 `1`）Enter，「感觉更漂」 | **归因未知**。可能与本轮有关（中间帧变多、动画晚结束 8–35 ms），也可能是主观；未采遥测。 |
| 4 | 鼠标拖动「比上个版本提升了一个数量级」，开实验性跨行「丝滑」（用户自己也说「也有可能是我判断不准」）；**但仍会有断带** | 与设计**方向一致**（跨行拖动走本轮改的路径，每次重画画出自己那一刻的形状），但**未量化**。断带仍在是**预期内**：本轮只改时间怎么算，没改 IDE 卡顿本身，也没改重画频率。 |
| 5 | 「最重要的变化：单行输入变得极其精准，单行输入动画感觉比之前更快更精准，短跳变得明显了」；用户自述「可能是修复好了之后其实这段动画该有的正常表现，但我刚使用还没适应」，并明确说**先别查原因** | **归因未知，且按设计不应出现**：短跳路径本轮未改，AC-4d 证明合成序列里 `updateClocked` 与 `update` 逐位相同。记录为待观察现象，不归因于本轮。 |
| 6 | 「纯平滑输入感觉更跟手了」 | **归因未知**（同上，短跳路径未改）。 |
| 7 | 「最大的发现：纯平滑输入 + 前缘贴合（半边拖尾）下 `fffffffffffffffff` 快速输入的拖尾正常了，**没有吞字现象**；形状和 VS Code 有差别，但行为对了」 | **归因未知，且按设计不应出现**：`leadingSnap` 的短跳分支（前缘锁 20 ms）本轮零改动，`VLeadingSnap` 16/16 全绿。这是**有价值的独立线索**，见 §10 遗留。 |

### 11.2 本轮没有解决的

- **断带**（用户点 4）依旧存在。本轮只让「已经发生的重画」画得更对，不能让没有发生的重画出现。
- Enter / Backspace 在 IDE 不卡顿时本来就与旧版一致，指望它们「变好」需要另开一轮（EDT 占用者 / 重画频率，PROMPT 明确列为非目标）。

### 11.3 若要确认归因

装回 `dist\neovide-cursor-0.9.162.jar`（哈希与 0.9.162 原安装一致），同样操作做一遍对比；或用 C1.1 遥测对长行 / 短行 Enter 各采一组，比较 `detail-paints` 的时间戳分布。短跳相关的观察（第 5、6、7 点）建议单独开一轮取证，不要先当成 0.9.163 的成果。
