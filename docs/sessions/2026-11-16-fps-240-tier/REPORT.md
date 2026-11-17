# REPORT · 2026-11-16 · 目标帧率 240 档 + 144/240 实测对照

> 状态：**部分完成（待安装与实测）**
> 分支：`feat/fps-240-tier`（基于 `fix/e01-first-frame-clock` HEAD `6ff949c`）　版本：0.9.163 → 0.9.164
> 未提交、未 push、未合并、未建 PR。
> **0.9.164 已打包，但用户明确「先别装」** —— 安装、4 组实测、用户裁决均未执行（见 §7 / §8 / §9）。

---

## 1. 结论

代码与证据部分完成：240 档已接入「白名单 → FIELDS → loadState → copyFrom → 设置页下拉 → 生产调度间隔」整条链路，三处白名单收敛为 `NeovideCursorSettings.normalizeTargetFps`；探针由 5 条扩到 **28 条**，并做了真实变异（删掉 240 分支 → 6 条断言变红 → 还原后 28/28 绿）。

**没做完的**：0.9.164 尚未安装，144 vs 240 的四组实机对照（A/B/C/D）与用户裁决都没有数据。因此 AC-9 / AC-10 未完成，`docs/INDEX.md` 本轮行仍为「仅 P」。

审查：`java-reviewer` 的 1 条 HIGH（缺「240 真正落到调度间隔」的行为断言）已修；`santa-method` 第一轮两路独立审查的 R1–R6 **全部 PASS**，唯一 FAIL 是 R7「交付证据尚未产生」（即安装/实测/REPORT 本身），按规则需在交付后重跑第二轮。

---

## 2. 为什么这样改（功能类，非 bug）

- **144 档已基本吃满**：上一轮用录制时间戳重放，大变形帧 5/5/8/7，144 Hz 理想上限 5/5/8/8；240 Hz 理想上限 9/9/13/13。要更多中间帧只能提高刷新档。
- **旧的「240 实测 91.7fps」不再是拒绝理由**：那是 0.9.76 时代旧调度下的数据；0.9.141 起动画帧走 `RenderScheduler.awaitUntil` 精确等待，前提已变。
- **白名单必须一份**：0.9.76 起三处各写 `(v == 144) ? 144 : 125`，加档时漏一处就是「面板能选、重启回落」的静默不一致。

---

## 3. 改动清单

`git diff --stat`：**13 个文件，+559 / −48**（未含未跟踪的 PROMPT.md / REPORT.md / `.scratch/`）。

| 文件 | 改了什么 | 增删 |
|---|---|---|
| `settings/NeovideCursorSettings.java` | 新增 `TARGET_FPS_125/144/240` 与 `normalizeTargetFps`；`loadState` 改调该函数；`State.targetFps` javadoc 改写（说明 0.9.164 加 240、旧实测前提已变） | +56 / −12 |
| `settings/SettingsField.java` | `targetFps` setter 改调 `normalizeTargetFps`；两处注释更新 | +7 / −4 |
| `ui/settings/NeovideCursorConfigurable.java` | `FPS_ITEMS` 加 240；改为**一张** `FPS_ITEMS_BY_VALUE`（值→文案）派生下拉项；`fpsItemFor` / `fpsValueOf` 按值映射；targetFps 说明注释改写；历史注释更正 | +66 / −17 |
| `ui/CaretAnimator.java` | **仅注释**：125/144 的说明补 240（3 处） | +5 / −4 |
| `messages/NeovideCursorBundle.properties` | 新增 `settings.item.fps240`；改写 `settings.comment.targetFps` | +2 / −1 |
| `messages/NeovideCursorBundle_zh_CN.properties` | 同上（中文） | +2 / −1 |
| `tools/settings-probe/VFpsPersist.java` | 保留原 1–5 条；新增 AC-1/2/3/4 与 H1（共 23 条） | +359 / −4 |
| `tools/settings-probe/VScheduler.java` | 新增 144fps / 240fps 等待误差与 CPU 打印（辅助方法 `printWaitStats`），**不加断言** | +56 / −0 |
| `tools/settings-probe/VLoadState.java` | 第 163 行注释：白名单补 240 | +1 / −1 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 只改版本行 0.9.164 | 各 +1 / −1 |
| `docs/INDEX.md` | 决策会话已加本轮登记行（未改动内容） | +2 / −1 |

**零改动（已用 `git diff` 核对）**：`core/NeovideConfig.java`（D0）、`ui/RenderScheduler.java`、`ui/TrailClock.java`、`ui/SpringTrail.java`、`ui/CaretTrailPanel.java`、`core/**`、`ui/telemetry/**`、`build/install.ps1`、既有探针断言方向。

---

## 4. 证据

### 4.1 门禁（全部串行；`-Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1`）

| 时点 | 日志 | `V-PROBES RESULT` | VFpsPersist |
|---|---|---|---|
| 改动前基线 | `.scratch/fps-240/baseline-gate.log` | `FAILED（2 个探针未通过）`（VSleep / VSleep2；VRegr2 13/2 informational） | 5 / 0 |
| 实现后 | `.scratch/fps-240/gate-after-impl2.log` | `ALL PASS` | 24 / 0 |
| 实现后（VScheduler 增强） | `.scratch/fps-240/gate-after-impl4.log` | `FAILED（2）`（VSleep / VSleep2） | 24 / 0 |
| 审查修复后 | `.scratch/fps-240/gate-after-review-fixes.log` | `ALL PASS` | 28 / 0 |
| **AC-5 变异** | `.scratch/fps-240/mutation-ac5.log` | `FAILED（2）`（VFpsPersist 6 红 + VSleep/VSleep2） | 22 / **6** |
| 变异还原后 | `.scratch/fps-240/gate-final.log` | `FAILED（2）`（VSleep / VSleep2） | 28 / 0 |
| santa 建议修复后（最新） | `.scratch/fps-240/gate-after-santa-fixes.log` | `FAILED（2）`（VSleep / VSleep2） | 28 / 0 |

- 基线第一次运行只看到 `FAILED（1 个探针未通过）` 但未保留名单（`tail` 截断）；重跑落盘后为 2 个，均为环境敏感的 `VSleep` / `VSleep2`，与 `CLAUDE.md` §二记载一致。
- 同一套代码在上表中既出现过 `ALL PASS`，也出现过 `FAILED（2）` —— 这两个探针**时红时绿**，与本次改动无关；**没有新增红**。
- `VScheduler` 两次均为 `10 passed, 0 failed`。
- `VDocCheck` 4/4、`VDefaultFreeze` 5/5（默认仍 125）、`VFieldDomain` 5/5、`VBuildDecl` 9/9、`VI18n` 13/13、`VTabPages` 8/8、`VShapeGolden` 5/5。
- D0：`git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java` → `D0_EXIT=0`。
- 探针文件数：`ls tools/settings-probe/V*.java | wc -l` → **128**（未新增 V 文件，只是扩展现有两个）。

### 4.2 AC-5 变异（真实红/绿，非推理）

变异内容：把 `normalizeTargetFps` 的 240 分支删掉（只保留 125/144），全量重编译后跑门禁。

```
FAIL  AC-1c normalizeTargetFps(240) == 240              [实际=125]
FAIL  AC-2a FIELDS.copy 能把 240 写进 target            [实际=125]
FAIL  AC-2c loadState 往返保持 240（重启不丢）           [读回=125]
FAIL  AC-3b pending=240 → 下拉显示 240 项               [选中=125 fps（推荐）]
FAIL  AC-3d 选 240 + 应用 → pending.targetFps == 240    [pending=125]
FAIL  AC-3e 选 240 + 应用 → 已存 state.targetFps == 240 [state=125]
```

还原后 `VFpsPersist exit=0 PASS=28 FAIL=0`。

### 4.3 AC-6：VScheduler 144 / 240 等待误差与 CPU（打印原文）

命令（单独跑探针，不重跑门禁）：

```
java -Djava.awt.headless=true -Dneovide.repo=<worktree> -Didea.home.path=build\v2-probe\fake-home \
     ... --add-opens=... -cp "build/v2-probe/probe;build/v2-probe/classes;src/main/resources;<idea-libs>" VScheduler
```

输出（`.scratch/fps-240/vscheduler-144-240.txt`）：

```
  PASS  S-2 等待误差 p90 < 1.5ms  [p90=0.003ms p99=0.030ms max=0.075ms]
  等待误差：p50=0.002ms p90=0.003ms p99=0.030ms max=0.075ms（目标 8.33ms）
  等待期间 CPU：16.9% 单核（cpu=281ms / wall=1667ms）
  144fps 档等待误差：p50=8.154ms p90=9.087ms p99=9.546ms max=10.601ms（目标 6.944ms）
  144fps 档等待期间 CPU：6.1% 单核（cpu=141ms / wall=2320ms）
  240fps 档等待误差：p50=11.403ms p90=11.876ms p99=12.367ms max=12.372ms（目标 4.167ms）
  240fps 档等待期间 CPU：0.0% 单核（cpu=0ms / wall=3115ms）
RESULT: 10 passed, 0 failed
```

**这只是数字，不是结论**：它来自独立探针 JVM（不是 IDE 内），且同一台机器上一次运行给出过明显不同的 144 档数字（p90 0.002ms vs 8.883ms），与本机 `VSleep/VSleep2` 时红时绿同源。本轮**没有改** `awaitUntil`，这些延迟也不能归因于 240 档。240 组的 `wall ≈ 200 × 15.6ms` 表明短间隔下等待被系统粒度拉长 —— 这正是要用 IDE 内实测回答的问题。

### 4.4 verification-loop 结果

| 阶段 | 本项目的等价检查 | 结果 |
|---|---|---|
| Build | 全量门禁用 `javac --release 21` 编译 56 个源码 + 128 个探针 | **PASS**（`gate-after-santa-fixes.log` 无编译错误） |
| Types | 同上（Java 编译即类型检查；项目无独立 typechecker） | **PASS** |
| Lint | 项目无 linter；用 `git diff --check` 查空白错误 | **PASS**（无输出） |
| Tests | 全量探针门禁（唯一权威测试入口） | **FAILED（2）**，仅环境敏感的 `VSleep` / `VSleep2`，与基线同集合；`VFpsPersist 28/0` |
| Security | 改动行扫 `sk-*` / `api_key` / password / secret / bearer、生产代码新增 `System.out` / `printStackTrace` | **PASS**（无命中） |
| Diff | `git diff --name-only` 9 个生产/探针文件 + 4 个文档；人工+三路审查已核对 | **PASS**（无清单外改动） |

**Overall：READY（代码与证据），NOT READY（交付）** —— 安装与实测未执行。

---

## 5. 探针设计要点（新增断言抓什么）

| 断言 | 抓什么 bug |
|---|---|
| AC-1a–d `normalizeTargetFps` | 白名单少一档 / 非法值（165、0、−1、MIN、MAX…）没回落 |
| AC-2a–e FIELDS / loadState / copyFrom | 240 在 apply、重启、面板回显三条链路任一丢失（六层链路） |
| AC-3a–h 真实设置页下拉 | 少项、顺序错、按值映射错、已存 144 被挤掉、reset 不丢弃 |
| AC-4a–b 源码结构守门 | 有人又写回第二份白名单、或改回按 FPS 下标取项 |
| H1-a–d 生产调度间隔 | `activeDelayNsForTarget` 把 240 夹回 144（「字段通了但没消费」同型事故） |

两处**平台语义**导致探针写法与 PROMPT 字面不同（已在探针注释写明）：

1. **AC-3 的「选 240 → pending=240」**：下拉选中本身不写 `pending`，setter 只在 `DialogPanel.apply()` 里跑（既有探针 `VReset` 的 R-12 已记录）。所以探针走「选中 + 应用」的真实用户路径。
2. **H1 不 `new CaretAnimator`**：构造器会把面板挂进编辑器、注册监听器与调度器；被测方法只读 `targetFps`，故用 `Unsafe.allocateInstance` 建未初始化实例后反射调用**生产方法**（算术没有复刻）。

---

## 6. 审查记录

### 6.1 `java-reviewer`（只读）

| 级别 | 问题 | 处置 |
|---|---|---|
| HIGH | 没有任何断言证明 240 落到生产 `activeDelayNsForTarget` | **已修**：H1-a–d（反射调用生产方法） |
| MEDIUM | `State.copyFrom` 是第四条写入路径，不做白名单收敛 | **不修，记风险**：源 State 都已被三处入口收敛；`copyFrom` 属 allowed_paths 描述之外，消费点 `CaretAnimator` 本轮只许改注释。见 §12 遗留 3 |
| MEDIUM | `FPS_ITEMS` / `FPS_VALUES` 两张平行表可能漂移 | **已修**：合并为一张 `FPS_ITEMS_BY_VALUE`（值即键） |
| MEDIUM | AC-4 源码字符串断言过脆/过弱 | **已修**：去空白后匹配 + 正则查三元赋值 + 禁止按 FPS 下标取项；并在探针注释里声明它是结构守门 |
| MEDIUM | 注释写「已重新实测（结果见 REPORT）」但 REPORT 不存在 | **已修**：改成「以 REPORT 的对照为准，未测前不下结论」 |
| MEDIUM | AC-5 变异未做 | **已完成**（§4.2） |
| LOW | AC-1d 缺 `Integer.MIN_VALUE` | **已修** |
| LOW | 相邻历史注释「面板里没有控件」与代码相反 | **已修** |
| LOW | UI getter 装箱 | 随 M2 重构消除（不再 `indexOf`） |
| LOW | worktree 根有误路径空目录 | 见 §12 遗留 4（未删，按项目规则先列清单） |

### 6.2 `santa-method` 第一轮（两路独立，同一 rubric）

- Reviewer B：R1–R6 PASS；R7 FAIL（缺安装/实测/REPORT 证据）。
- Reviewer C：R1–R6 PASS；R7 FAIL（同上）。
- 两路共同提出的代码级建议已采纳：残留 `FPS_VALUES` 注释、`fpsValueOf` 补过白名单函数、H1 期望值改字面量、AC-4 定位说明、`CaretAnimator:256` 补 240 注释。
- **按 santa 规则，第二轮需在安装/实测/REPORT 完成后用全新两路重跑**；当前未完成。

---

## 7. 用户裁决（用户填）

> 这是 PROMPT AC-10 的落点：240 档 **留 / 不留 / 留但改文案**。在实测前请不要填写。

- 裁决：
- 理由：
- 备注：

---

## 8. 144 vs 240 实测对照（**未执行：用户暂缓安装**）

| 组 | 目标帧率 | 场景 | tick/s | tick 间隔 p50/p90/p99/max | >16.7ms / >33.3ms | dispatch.edtWait p50/p99 | paint.cost p50/p99 | paint 间隔 p50/p90 | CPU 时间增量÷墙钟 | 用户观感 |
|---|---|---|---|---|---|---|---|---|---|---|
| A | 144 | S01 | 阻塞：未安装 0.9.164 | 同左 | 同左 | 同左 | 同左 | 同左 | 同左 | 未采集 |
| B | 240 | S01 | 阻塞：未安装 0.9.164 | 同左 | 同左 | 同左 | 同左 | 同左 | 同左 | 未采集 |
| C | 144 | FREE(E01) | 阻塞：未安装 0.9.164 | 同左 | 同左 | 同左 | 同左 | 同左 | 同左 | 未采集 |
| D | 240 | FREE(E01) | 阻塞：未安装 0.9.164 | 同左 | 同左 | 同左 | 同左 | 同左 | 同左 | 未采集 |

E01 逐次明细（每组一次事件一行）：**阻塞：未安装 0.9.164，无遥测**。

采集脚本已就绪：`.scratch/fps-240/analyze.py`（只读 summary.md 与 detail-*.csv，输出 §8.2 各列）。安装后按 PROMPT §8.1 逐组执行即可。

---

## 9. 交付物现状

| 项 | 状态 |
|---|---|
| `dist/neovide-cursor-0.9.164.jar` | **已生成**：353,251 字节，SHA256 `bd8ab56d3124d960e1cd8a0c3344043acb4b0b5654414c53f0673a548c126ff7`；jar 内 `<version>0.9.164`、`since-build=242`、`until-build=261.*` |
| 安装 DryRun | **已跑**：备份并还原 **15** 个字段（含 `targetFps=144`）、**丢弃 0**、结构指纹 **29**；日志 `.scratch/fps-240/install-dryrun.log` |
| 真实安装 | **未执行**（用户「先别装」） |
| 已装 jar 版本 | 仍是 **0.9.163**（`<version>0.9.163`，SHA256 `4c3aae40…b0499`） |
| 实测 4 组 / 用户裁决 | 未执行 |

**回退方法**（安装后如需）：重装 `dist/neovide-cursor-0.9.163.jar`，或在设置页把目标帧率切回 144（240 只在用户主动选择时生效）；源码回退 `git checkout 6ff949c -- <上列 13 个文件>`。

---

## 10. 契约核对表（PROMPT §5）

| 字段 | 结果 |
|---|---|
| `base.commit = 6ff949c` | 满足（开工 `git log -1` 即 6ff949c；工作区只有 `docs/INDEX.md`、未跟踪 `.scratch/` 与本会话目录） |
| `base.jar` 已装 0.9.163 | 满足（读 jar 内 `<version>0.9.163`，SHA256 `4c3aae40…`） |
| `type: behavior` | 满足 |
| `allowed_paths` | 满足；`CaretAnimator.java` **仅注释**；`SettingsField` / `NeovideCursorSettings` / `NeovideCursorConfigurable` / 两份 properties / 三个探针 / 三份状态文档均在清单内；`docs/INDEX.md` 未改内容（决策会话加的登记行原样） |
| `forbidden_paths` | 满足：D0 零 diff；`RenderScheduler` / `TrailClock` / `SpringTrail` / `CaretTrailPanel` / `core/**` / `ui/telemetry/**` / `install.ps1` / 既有断言方向均未动 |
| `required_checks` | 基线门禁 ✅、全量门禁 ✅、D0 ✅、VFpsPersist 变异 ✅、打包 ✅、安装 DryRun ✅、安装 ⛔（用户暂缓）、144/240 实测 ⛔、用户裁决 ⛔ |
| `scenario_ids` | E01 / S01 / S03 仅在选 240 时受影响；**未实测** |
| `stop_conditions` | 未触发（HEAD 符合；无清单外改动；无基线之外的新红；DryRun 丢弃 0） |

验收标准：AC-1 ✅　AC-2 ✅　AC-3 ✅　AC-4 ✅　AC-5 ✅　AC-6 ✅（打印已留档）　AC-7 ✅　AC-8 部分（jar 已打，未安装）　AC-9 ⛔　AC-10 ⛔（用户）

---

## 11. 未验证项

- **240 档实机能否兑现 4.17ms**：未验证。独立探针进程里 240 组等待 p50 11.4ms，但这不能代表 IDE 内；`awaitUntil` 本轮未改。
- **CPU 与 EDT 占用**：PROMPT 推算「240 档约占一个核 48%」未实测；AC-6 的独立进程数字（0.0% CPU）不可外推到 IDE。
- **E01 中间帧是否变多**：理论上限 9/9/13/13 是理想时序，未实测。
- **屏幕撕裂**：JBR 无 vsync API，未实机观察。
- **`copyFrom` 白名单缺口**：当前无生产路径可触发（源 State 都已收敛），未修。
- **VSleep / VSleep2**：环境敏感，机制未查明（与 `CLAUDE.md` §二一致）。

---

## 12. 遗留

1. **安装 0.9.164**：用户暂缓；安装前需确认编辑已保存（脚本会关闭 IDEA）。
2. **4 组实测（A/B/C/D）+ 用户裁决**：安装后按 PROMPT §8.1 执行；`analyze.py` 已就绪。
3. **M1（`State.copyFrom` 不收敛）**：若未来出现「导入配置 / 直接改 live State」路径，非法值会绕过白名单（`Integer.MAX_VALUE` 会让 `1e9/fps == 0`，调度持续「立即到期」）。修法二选一：`copyFrom` 内调 `normalizeTargetFps`，或 `CaretAnimator.syncGlobalSettings` 读入时收敛 —— 两者都超出本轮契约。
4. **误路径目录**：worktree 根下 `deepseekworkneovim-cursor-pr.claudeworktreesframe-telemetry-c1/` 是我第一次跑门禁时 `-Repo` 的反斜杠被 bash 吃掉后生成的空壳（只有 `build/v2-probe/classes`、`fake-home`）。**未删除**（项目规则：删除前先列清单确认）；提交前请确认不要 `git add -A`。
5. **`docs/INDEX.md`** 本轮行仍是「仅 P / 0.9.164 待执行」；安装与实测完成、用户裁决后改成 `P+R`。
6. **santa 第二轮**：交付完成后需用全新两路重跑同一 rubric。
7. 探针输出文字改动：`VFpsPersist` 的标题与 `V-FPS-PERSIST RESULT` 行有变（便于门禁摘要），不影响既有断言方向；已在 §3 记录。

---

## 13. 建议下一轮 PROMPT 的重点

1. 安装 0.9.164 → 采 A/B/C/D 四组 → 用 `analyze.py` 出表 → 用户裁决 240 去留。
2. 若 240 保留：单独一轮查「短间隔下 `awaitUntil` 为何被拉长到 ~15.6ms」（VScheduler 已留打印），不要在候选数据前先改调度器。
3. 把 `copyFrom` 白名单缺口列成独立小任务（含「导入配置」场景的探针），避免下次有人从公开 API 绕过。
