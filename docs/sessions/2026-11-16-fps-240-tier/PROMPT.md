# PROMPT · 2026-11-16 · 目标帧率加 240 档 + 144/240 实测对照（behavior）

> 状态：待执行
> 角色：**执行会话**。按本文件改到可运行、过门禁、打包安装，再按 §8 配合用户实测并出数据 REPORT。
> 工作区：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1`（**所有命令在这里跑，不要 cd 到主仓库**）
> 分支：从 `fix/e01-first-frame-clock`（HEAD `6ff949c`，已装 0.9.163）新建 `feat/fps-240-tier`
> 版本：0.9.163 → **0.9.164**
> 本文件自包含，不需要回翻任何聊天。

---

## 0. 开工声明

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 实现 → 验证 → 审查 → 实测 → REPORT
已读：§三 / §四
```

先读 `D:\claudework\_templates\claude-workspace-workflow.md` §三、§四，本工作区 `CLAUDE.md`、`docs/CHANGE-CONTRACT.md`、
上一轮 `docs/sessions/2026-11-16-e01-first-frame-clock/REPORT.md`（§4.2 数字、§11 用户实机观察）。
然后用自己的话复述 §2 目标、§4 非目标、§5 允许改的文件，再开始。

---

## 1. 背景与证据

### 1.1 用户原话（逐字）

- 「其实可以做240fps档位吧 不知道影响」
- 上一轮实机（REPORT §11）：跨行拖动「比上个版本提升了一个数量级」，开实验「丝滑」，**「但仍会有断带」**；短行 Enter「感觉更漂」。
- 更早：「vscode绝对是按满帧率刷新的所以录制没有用处 240 不知道能不能达成」

### 1.2 已核实事实

1. **0.9.163 之后，144 档已经基本吃满它能给的帧。** 上一轮用四次录制时间戳重放：大变形帧（面积 ≥ 峰值 35% 的不同画面）5/5/8/7，理想 144 Hz 上限 5/5/8/8；理想 240 Hz 上限 **9/9/13/13**（同一套弹簧闭式解、同一组四角时长，0.1 ms 细步长求峰值）。要再多出中间帧，只能提高刷新档。
2. **用户显示器是 240 Hz**（`docs/sessions/2026-11-15-s01-s08-acceptance/REPORT.md` 第 7 行）。当前配置 `targetFps=144`、`alwaysHighFps` 为默认 `true`（`%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml` 未写该字段 = 默认值）。
3. **白名单只有 125/144，散在 3 处**（行号以本工作区 `6ff949c` 为准，改前先 grep 复核）：
   - `settings/SettingsField.java:826-827`：`(s, v) -> s.targetFps = (v == 144) ? 144 : 125`
   - `settings/NeovideCursorSettings.java:223`：`target.targetFps = (from.targetFps == 144) ? 144 : 125;`（loadState）
   - `ui/settings/NeovideCursorConfigurable.java:187-189`（`FPS_ITEMS` 两项）与 `:1370-1376`（下拉读写：`== 144 ? get(1) : get(0)`）
   - 文案：`messages/NeovideCursorBundle.properties:79,102-103`、`messages/NeovideCursorBundle_zh_CN.properties:78,101-102`
4. **帧间隔不用改**：`CaretAnimator.activeDelayNsForTarget()`（`:766-772`）是 `1_000_000_000L / targetFps`，240 → 4.1667 ms；`computeNextDelayNs`（`:1924`）在 `alwaysHighFps` 下直接用它。上一轮的 R1 标称帧长 `nominalDt = 1/targetFps`（`TrailClock.java:74`、`SpringTrail.java:291`）也随之变成 4.17 ms。
5. **当年不给 240 的理由已过期，需要重测**：
   - 设置页文案（zh_CN `:78`）写「再往上（165/240）受系统睡眠精度限制，实测反而更不准，所以不提供」——写于 0.9.76。
   - `docs/IDEA-PLATFORM-OPTIMIZATION.md` §五：当时实测「目标 4.17ms 的截止时间循环 91.7 fps」。
   - 但 0.9.141 起调度线程用精确等待 `RenderScheduler.awaitUntil`（`:247-262`：先粗睡到剩 2 ms，再 `sleep(0)` + `onSpinWait` 自旋到点），只在动画帧启用（`CaretAnimator.scheduleNextDue` → `preciseWait = lastFrameActive`）。当年的 91.7 fps 不是在这个实现下测的。
6. **两个已知代价（推算，未实测）**：
   - **CPU**：自旋段约 2 ms/帧。144 档约占一个核的 29%，240 档约 48%，只在动画帧。`VScheduler` S-2 已有「等待误差 + 线程 CPU 占比」的测法（`VScheduler.java:45-60`）。
   - **EDT**：每次面板 paint 0.6–3.8 ms（上一轮遥测），240 档的帧间隔只有 4.17 ms；绘制重时 EDT 可能被占满，反过来拖慢 IDE 自身。
7. **JBR 没有 vsync API**（`IDEA-PLATFORM-OPTIMIZATION.md` §4.4 `JBR-9265`），提高频率可能出现撕裂；只能实机看。
8. `RenderScheduler.fpsAlignedToRefresh` 在生产代码里**没有调用方**（只有 `RenderSchedulerProbe` / `VScheduler` S-1 调它），本轮不动、不删。

### 1.3 未验证（不得写成结论）

- 240 档实际能跑到多少 tick/s、paint 间隔多少；EDT 等待是否变坏；CPU 增加多少；屏幕是否撕裂；
- 240 档下 E01 的中间帧是否真的变多（理论上限 9/9/13/13 是理想时序，不是实机）；
- 上一轮「短行 Enter 更漂」的原因（本轮不查，只在 240 档下顺带记录用户观察）。

---

## 2. 目标

1. 在「目标帧率」下拉里加 **240 fps** 档（默认仍 125，已存的 144 不变），六层链路接全、持久化往返正确。
2. 用 C1/C1.1 遥测做 **144 vs 240 对照**，回答一个产品问题：240 档值不值得留给用户用（由用户裁决）。

---

## 3. 行为规格

- **F1 白名单**：合法值为 `{125, 144, 240}`；其它任何值（含 165、120、0、负数）回落到 125。三处（`SettingsField` setter、`loadState`、设置页下拉）**用同一个判定函数**（例如在 `NeovideCursorSettings` 里加 `static int normalizeTargetFps(int v)`），不要各写一遍三元表达式。
- **F2 设置页**：下拉三项，顺序 125 / 144 / 240；读写按值映射，不按下标硬编码（不要写 `get(1)`/`get(2)` 这种）。新增文案 `settings.item.fps240`（中英各一）。
- **F3 文案**：改 `settings.comment.targetFps`（中英），删掉「165/240 不提供」那句；改成如实说明：240 适合 240 Hz 显示器，动画期间 CPU 与 IDE 界面线程开销更高，效果以实测为准。不写未测的数字。
- **F4 不变项**：默认值 125；`activeDelayNsForTarget`、`RenderScheduler`、`awaitUntil`、精确等待启用条件、追赶逻辑、`fpsAlignedToRefresh`、上一轮 `TrailClock`/R1–R4、动画参数、辉光淡出全部不动。
- **F5 测量开关不变**：C1/C1.1 遥测 schema 不改。

`behavior_change`：只有用户在设置里主动选 240 时行为才变（调度间隔 6.94 → 4.17 ms，跨行 R1 标称帧长同步变为 4.17 ms）；不选的人零变化。

---

## 4. 非目标

- 不改调度器、精确等待、自旋、退避、追赶帧；**240 跑不满也不在本轮修**，只如实报数。
- 不加 165/120 等其它档；不改默认值；不加自适应「按显示器刷新率自动选」。
- 不查 EDT 占用者；不查「短行 Enter 更漂」与「吞字」线索（上一轮 REPORT §10 已列为独立立项）。
- 不改上一轮的 R1–R4 逻辑。

---

## 5. 变更契约

```yaml
change_id: 2026-11-16-fps-240-tier
base:
  commit: fix/e01-first-frame-clock 的 HEAD（开工时 git log -1 应为 6ff949c；不符就停）
  jar: 已装 0.9.163（读 jar 内 META-INF/plugin.xml）
type: behavior
allowed_paths:
  - src/main/java/com/github/yyyolo7a79/neovidecursor/settings/NeovideCursorSettings.java   # normalizeTargetFps + loadState 调用
  - src/main/java/com/github/yyyolo7a79/neovidecursor/settings/SettingsField.java          # setter 改调 normalizeTargetFps；注释
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/settings/NeovideCursorConfigurable.java  # 只改 FPS_ITEMS 与下拉读写
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java                # 只许改注释里「125/144」的过期说法
  - src/main/resources/messages/NeovideCursorBundle.properties
  - src/main/resources/messages/NeovideCursorBundle_zh_CN.properties
  - tools/settings-probe/VFpsPersist.java        # 新增 240 往返与白名单断言（只增不改旧断言方向）
  - tools/settings-probe/VScheduler.java         # 只许新增「4.167 ms 等待误差 + CPU 占比」的打印，不加断言（环境敏感）
  - tools/settings-probe/VLoadState.java          # 只许改 :163 注释里的白名单说法
  - CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md   # 只改 VDocCheck 守的版本行（0.9.164）
  - docs/INDEX.md                                 # 登记本轮（已由决策会话加了一行，完成后把「仅 P」改成「P+R」）
  - docs/sessions/2026-11-16-fps-240-tier/REPORT.md
  - .scratch/fps-240/**                           # 分析脚本与中间产物（不提交）
forbidden_paths:
  - core/NeovideConfig.java（D0）
  - ui/RenderScheduler.java、ui/TrailClock.java、ui/SpringTrail.java、ui/CaretTrailPanel.java、core/**
  - ui/telemetry/**
  - 既有探针的断言方向；build/install.ps1；用户配置目录（实测时由**用户**在设置页切换，执行会话不改 XML）
behavior_change: 见 §3 末尾
scenario_ids:
  affected: [E01, S01, S03]      # 仅在选 240 时
  must_be_unchanged: [默认 125 / 已选 144 的全部场景]
required_checks: [基线门禁, 全量门禁, D0, VFpsPersist 变异, 打包, 安装 DryRun, 安装, 144/240 实测对照, 用户裁决]
acceptance_owner: user
stop_conditions:
  - 开工时 HEAD 不是 6ff949c，或有不属于本任务的已跟踪改动（worktree 里未跟踪的 .scratch/ 是上一轮留下的；本目录 PROMPT.md 与 INDEX.md 的一行是决策会话写的，随第一次提交入库）
  - 需要改 allowed_paths 之外的文件
  - 门禁出现基线之外的新红（基线已知：VSleep / VSleep2 环境相关、时红时绿；VRegr2 informational）
  - DryRun 丢弃清单非空
  - 实测时 IDE 明显卡死 / 无响应：立即让用户切回 144 并停下报告
```

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | `normalizeTargetFps`：125→125、144→144、240→240；165/120/0/-1/Integer.MAX_VALUE→125 | `VFpsPersist` 新断言 |
| AC-2 | `FIELDS` 写入 240、`loadState` 往返 240、`copyFrom` 拷贝 240 | `VFpsPersist` |
| AC-3 | 设置页下拉 3 项且顺序 125/144/240；选 240 → pending=240；pending=240 → 下拉显示 240 项；reset 后回到已存值 | `VFpsPersist`（照现有探针用 `NeovideCursorConfigurable` + `VUi` 的写法，按 key 定位，不用写死下标） |
| AC-4 | 三处白名单走同一个函数：源码里不再出现 `== 144) ? 144 : 125` 这种写法 | `VFpsPersist` 读源码断言（照 `VDeadField` 读源码的写法） |
| AC-5 | 变异：把 `normalizeTargetFps` 改回只认 125/144 → AC-1/AC-2/AC-3 必红；恢复全绿 | 删 `build\v2-probe\classes` 后全量重编译再跑 |
| AC-6 | `VScheduler` 打印 4.167 ms 目标下 200 次等待的误差 p50/p99/max 与线程 CPU 占比（与现有 6.944 ms 那组并排），**只打印不断言** | 门禁日志 |
| AC-7 | 全量门禁相对基线无新增红；D0 零 diff；`VDefaultFreeze` 默认值金表不动（仍 125） | §7 命令 |
| AC-8 | 打出并安装 0.9.164，jar 内 `<version>0.9.164` | §7 命令 |
| AC-9 | §8 的 144/240 对照表完整（4 组采集，每组都有数字或「阻塞：原因」） | REPORT |
| AC-10 | 用户裁决：240 档留 / 不留 / 留但改文案 | 用户填 REPORT §7 |

---

## 7. 必跑命令（PowerShell 7，在本工作区根目录）

```powershell
# 0) 起点核对
git status --porcelain
git log -1 --oneline                      # 应为 6ff949c
git switch -c feat/fps-240-tier

# 1) 基线门禁（改动前），记录最后一行 RESULT；不许并发跑两份门禁
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1

# 2) 改完后全量门禁 + D0
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 3) 安装：先 DryRun；install.ps1 会关闭 IDEA —— 真装前必须先问用户「已保存吗」，得到确认再执行
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.164 -BaseJar <已装 0.9.163 jar 的绝对路径> -DryRun
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.164 -BaseJar <已装 0.9.163 jar 的绝对路径> -NoStart

# 4) 版本核对（读 jar 内，不看文件名）
unzip -p "$env:APPDATA\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | Select-String "<version>"
```

---

## 8. 实测对照（装好 0.9.164 后，与用户配合）

**用户动手、执行会话出数据。** 给用户的操作单要短，一次说一组，等用户回「好了」再说下一组。

### 8.1 采集（4 组，每组约 15 秒）

| 组 | 设置页「目标帧率」 | 场景（标签用测量动作里的场景名） | 操作 |
|---|---|---|---|
| A | 144 | S01 | 正常节奏输入一行代码 + 按住 Backspace 删掉 |
| B | 240 | S01 | 同 A |
| C | 144 | FREE（E01） | 同一处、同一行长，Enter 新行 / Backspace 合并行各约 5 次；每次 Enter 后按一下「标记 E01」 |
| D | 240 | FREE（E01） | 同 C |

- 开停：`Ctrl+Shift+A` →「Neovide 光标：开始帧测量」/「停止帧测量」；E01 标记动作 `NeovideCursor.FrameTelemetry.MarkE01`。
- 切档后点「应用」即可，不用重启（若实测发现需要重启，如实记录）。
- 每组开始前、停止后各取一次 IDEA 进程 CPU 时间（执行会话来跑，不要让用户跑）：
  ```powershell
  (Get-Process idea64 | Measure-Object -Property TotalProcessorTime -Sum).Sum.TotalMilliseconds
  ```
- 每组结束问用户一句观感：**中间帧 / 断带 / 撕裂 / IDE 是否变卡**，逐字记录，不替用户归因。

### 8.2 要算的数（每组一行；脚本放 `.scratch/fps-240/`，CSV 首格 `schema=2` 表头与数据行都要去掉）

| 列 | 来源 |
|---|---|
| tick/s、tick 间隔 p50 / p90 / p99 / max、>16.7 ms 与 >33.3 ms 个数 | `*-summary.md`（C1） |
| `dispatch.edtWait` p50 / p99 | `*-summary.md` |
| `paint.cost` p50 / p99、paint 间隔 p50 / p90 | `*-summary.md` / `*-detail-paints.csv`（`paint/s` 不是绘制频率，不要用） |
| IDEA 进程 CPU 时间增量 ÷ 采集墙钟时长 | §8.1 两次读数 |
| （仅 C/D）每次 E01：跳变 tick 之后 100 ms 内的 paint 次数、相邻 paint 最大间隔、跳变 tick 的 dt | `*-detail-ticks.csv` / `*-detail-paints.csv` / `*-detail-trails.csv`（`jump_count=1` 且跨行的 tick） |
| （仅 C/D，能做就做）每次 E01 的大变形帧数 | 用上一轮的 `FirstFrameClockProbe` 按本次录制的 tick/paint 时间戳与 trail 几何重放（同上一轮附录 A/B 口径）；做不到写「阻塞：原因」，**不要换口径凑数** |

另附 AC-6 的 `VScheduler` 打印（4.167 ms vs 6.944 ms 等待误差与 CPU 占比）。

### 8.3 不许做

- 不把 A/B 的差归因到 240（两次手动操作本身就不同）；只报数，因果留给决策会话。
- 不替用户改 XML、不替用户点设置；不重复采集凑好看的数。
- 不把 tick/s 写成屏幕帧率。

---

## 9. 禁止

- 不改 `core/NeovideConfig.java`；不改既有探针断言方向；不为让门禁变绿改测试。
- 不 push、不合并、不建 PR、不删分支 / 工作区 / `.scratch/`。
- 不静默吞异常。
- 范围外的问题写进 REPORT「遗留」，不顺手修。

---

## 10. REPORT 要求

写到 `docs/sessions/2026-11-16-fps-240-tier/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` 模板，另加：

- §8.2 的 4 行对照表（A/B/C/D），E01 每次事件一行的明细表；
- `VScheduler` 4.167 ms 与 6.944 ms 的等待误差 / CPU 打印原文；
- 用户每组观感原话；
- 基线与改后门禁 RESULT 行、AC-5 变异红绿输出；
- 回退方法：重装 `dist\neovide-cursor-0.9.163.jar`，或设置里切回 144；
- 契约核对表（§5 每个字段满足 / 偏离）；
- §7「验收记录（用户填）」留给用户写裁决：240 留 / 不留 / 留但改文案。
