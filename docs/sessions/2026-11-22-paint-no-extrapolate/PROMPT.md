# PROMPT · 2026-11-22 · Enter/Backspace 的 paint 不再越过最近 tick

> 角色：执行会话。决策会话已出本任务书；用户是唯一裁决人。
> 本轮只做**一个行为变量**：阶段 D 判据通过（`gate=true`）时，完整 paint 使用最近一次 tick 的几何，不再额外外推。不要把它和缩短时长、两阶段 N1、前缘 28 ms 等方案混在一起。
> 用户最新指令逐字：「这轮写任务书」。前序用户反馈包括「拖尾动画时间变长」和「仍有几率断带」；本轮不宣称一次解决两者，只验证「减少额外绘制跳幅」是否成立。

---

## 0. 工作区、基线与变更契约

- 工作树：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479`
- 分支：`fix/nominal-step`
- 基线：执行前运行 `git log -1`、`git status --short --branch`。`844a890` 必须仍是当前 HEAD 的祖先；此后只允许新增本 PROMPT 的文档提交。若还有其它变化，先查明，不得覆盖。
- 不得删除或整体暂存 `?? .scratch/`；不得改动上一轮的 `docs/sessions/2026-11-22-duration-tradeoff/REPORT.md`。
- 当前源码不写版本号；`src/main/resources/META-INF/plugin.xml` 的版本由打包脚本注入，不要往源码手写 `<version>`。

变更契约（`docs/CHANGE-CONTRACT.md` §2）：

```yaml
change_id: 2026-11-22-paint-no-extrapolate
base:
  commit: 执行前确认 844a890 是 HEAD 祖先；此后的提交只应是本 PROMPT 文档
  jar_sha256: 本轮阶段 A/B 不构建、不安装；阶段 D 安装前另行记录
  xml_sha256: 阶段 A/B 不读取；阶段 D 安装前另行记录
type: behavior
allowed_paths:
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java  # 仅注释，不改逻辑
  - tools/settings-probe/VNominalStep.java
  - tools/settings-probe/VDragScope.java
  - tools/settings-probe/VFirstFrameClock.java
  - tools/settings-probe/VPaintedTelemetry.java
  - docs/sessions/2026-11-22-paint-no-extrapolate/REPORT.md
  - .scratch/paint-no-extrapolate/  # 仅本轮新建的临时分析脚本/输出，不入库
forbidden_paths:
  - src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretAnimator.java
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/CaretTrailPanel.java
  - src/main/java/com/github/yyyolo7a79/neovidecursor/ui/FirstFrameClockProbe.java
  - tools/settings-probe/build-v-probes.ps1
  - docs/INDEX.md
  - docs/E01-FRAME-EVIDENCE.md
  - 用户配置、原始遥测 CSV、其它 worktree
behavior_change:
  old: gate=true 的完整 paint = 最近一次 tick 的弹簧状态，再外推 min(paintStart−clock, 标称帧)
  new: gate=true 的完整 paint = 最近一次 tick 的弹簧状态，不额外外推
  visible: 只在 Enter/Backspace（文档行数变化）的跨行动画里，卡顿后画面不再比 tick 多走最多约 4.17 ms；不承诺消除所有断带
scenario_ids: [E01]
required_checks: [先红后绿, 全量门禁, D0, 同批四事件重放, 变异测试, 只读审查]
acceptance_owner: user
stop_conditions: [基线不符, 清单外改动, tick 几何或 wall100 非逐位不变, 出现新 red 无法分类, 未经授权安装或 push]
```

---

## 1. 背景与已核实事实

用户关心的两条现象：

- 0.9.167 的 Enter/Backspace 动画被 N1 的丢弃时间拉长：同一批 4 个事件 `wall100` 为 **140.8 / 134.0 / 141.2 / 155.0 ms**，`<0.5 px` 收敛为 **318.0 / 297.9 / 295.4 / 332.8 ms**。
- 0.9.167 实机仍有「有几率断带」。

上一轮离线分析确认了一个只在绘制侧出现的叠加：

- `J=802` 的 `paint 813` 在物理 **4.167 ms** 画出 `x0=966.95`；
- `tick 803` 再推进 **4.167 ms**，但这一拍没有完整 paint 上屏；
- `paint 815` 又在 `tick 803` 的基础上外推 **3.664 ms**，画出 `x0=416.74`；
- 两张完整 paint 之间累计推进约 **7.83 ms（1.88 个标称帧）**，插件绘制几何的相邻最大位移为 **550.67 px（48.8% 跳距）**。
- 四个事件的相邻完整 paint 最大位移分别为 **550.67 / 378.24 / 460.35 / 392.17 px**。

**这是插件内部 `detail-painted` 几何，不是外部屏幕像素测量。** 本轮不声称已定位屏幕断带的全部原因；EDT 空窗和 R4 仍可能造成可见停顿。

相关源码：

- `ui/TrailClock.java`：`onJump`（R1 与 `capDt`）、`tickDt`（N1）、`paintDelta`（R3/N2）、`stepCap`、`onFullPaint`。
- `ui/SpringTrail.java`：`updateClocked`、`resolvePaintGeometry`（R3/R4）、`accumulateRepaintBounds`。
- `ui/CaretTrailPanel.java`：`resolveQuadGeometry` 在测量开启时也调用 `paintDelta`，只读，不改。
- `tools/settings-probe/VNominalStep.java`、`VDragScope.java`、`VFirstFrameClock.java`、`VPaintedTelemetry.java`。

已有事实：`detail-ticks.dt_ns` 记录在 `tickSpring()` 之前，不是 N1 生效后的真实弹簧步长。离线重放必须用原始时间戳和四角几何对账，不能直接拿 `dt_ns` 当实际步长。

---

## 2. 目标（行为契约）

### G1 只改一个点

在 `TrailClock.paintDelta(long paintStartNanos, double maxDt)` 的既有守卫之后，当**本次动画的 N1 上限有效**时直接返回 `0.0`。

建议形式（语义必须一致，变量名可调整）：

```java
double paintDelta(long paintStartNanos, double maxDt) {
    if (!active || awaitingFirstPaint) {
        return 0.0;
    }
    if (capDt > 0.0 && capDt < maxDt) {
        return 0.0;   // gate=true：完整 paint 只画最近 tick 的几何
    }
    double d = (paintStartNanos - clockNanos) / NANOS_PER_SECOND;
    if (!(d > 0.0)) {
        return 0.0;
    }
    return Math.min(d, stepCap(maxDt));
}
```

必须保持：

- `capDt == 0`（`gate=false`、拖选/方向键/点击、停用）时，仍按原来的 `min(d, maxDt)` 外推。
- `active == false`、`awaitingFirstPaint == true`、`recovery`、R2 暂停、50 ms 兜底：原语义一字不动。
- `capDt` 是 `NaN`、`<= 0` 或 `>= maxDt` 时，退回原路径，不冻结动画。
- `tickDt`、`stepCap`、`onJump`、`afterTick`、`deactivate` 不改。
- R1 / R2 / R3 的纯函数、R4 回退、调度、重绘区域、四角时长、rank、阶段 D 判据全部不改。

### G2 不改 `SpringTrail` 逻辑

`SpringTrail.resolvePaintGeometry` 继续调用 `clock.paintDelta(...)`；只允许更新它的注释，说明 gate=true 时外推为 0。`CaretTrailPanel` 不改。

### G3 遥测语义随之变化

gate=true 的完整 paint 在 `detail-painted.geometry_source` 里会从 `extrapolated` 变成 `tick`。这是契约变更，不是缺陷。不要为了保持旧的 `extrapolated` 断言而让生产代码继续外推。

---

## 3. 先写失败断言（TDD，必须留证据）

先改探针断言，不改生产代码，然后跑一次全量门禁，记录**预期的新红**。这一轮的红不是回归，是尚未实现的新契约。

需要改的既有断言（方向变更，不删断言）：

| 探针 | 位置 | 新断言 |
|---|---|---|
| `VNominalStep.java` | N2-c1（约 256 行） | gate=true：paint 距上一 tick 25 ms，画出的几何 = 最近 tick 几何，外推量 0 |
| `VNominalStep.java` | N2-c2 / N2-c2'（约 262–284 行） | 不缩回仍成立；之后的 paint 几何 = 后续 tick 几何，不再要求「标称帧 + 0.1 ms」 |
| `VDragScope.java` | D-9（约 323–335 行） | gate=true：paint 外推为 0，几何 = 最近 tick |
| `VDragScope.java` | D-4（约 248–276 行） | **保留并加强**：gate=false 仍按 MAX_DT 外推 25 ms，不能变成 0 |
| `VFirstFrameClock.java` | AC-5a / AC-5b / AC-5d / AC-7b（约 491–520、586、750 行） | 纯 R3 外推行为改用 `clockedTickGated(..., false)` 夹具验证；gate=true 的用例改为断言不外推 |
| `VPaintedTelemetry.java` | P-3 系列（约 240–293、419 行） | 增加 gate=false 的 extrapolated 用例；gate=true 的完整 paint 来源改为 `tick` |

要求：

1. 每个被改的断言旁写清「2026-11-22 N2-zero 契约变更，非缺陷」。
2. 至少保留一条 **gate=false** 的纯 R3 外推断言，证明「外推纯函数 / 与真实推进一致」没有被这轮删掉。
3. 至少保留一条 **R4 不完整 clip 画旧几何** 的断言。
4. 跑一次全量门禁，只允许上述预期断言红；其它红必须停下并分类，不能直接改断言掩盖。
5. REPORT 记录改前红的具体名称、失败输出、以及为什么这是预期的新契约。

---

## 4. 实现步骤

1. 只在 `TrailClock.paintDelta` 增加 gate=true 的早退；不新增字段、不新增状态机。
2. 更新 `TrailClock` 类注释中 N2 的描述：gate=true 时完整 paint 不外推；gate=false 时仍按 MAX_DT。
3. 更新 `SpringTrail.resolvePaintGeometry` 的注释，不改表达式。
4. 不改 `CaretTrailPanel`、`CaretAnimator`、`FirstFrameClockProbe`、`build-v-probes.ps1`。
5. 跑目标探针，确认由红转绿；再跑全量门禁。
6. 若编译或断言表明必须改清单外文件，停下写 REPORT，不要自行扩大。

---

## 5. 验收标准

### AC-1 生产行为

- `gate=true`、时钟活动、非暂停：任意 `paintStart` 的完整 paint 几何与最近 tick 几何一致（浮点误差 ≤ `1e-6 px`），`paintDelta` 为 0。
- `gate=false`：25 ms 的 paint 仍按 `MAX_DT` 外推，几何不等于 tick 几何；与 0.9.165 语义一致。
- `active=false`、`awaitingFirstPaint=true`、`recovery`、R2 兜底、短跳：逐位不变。
- `capDt` 非法值（`NaN`、`0`、`>= maxDt`）退回原路径，不冻结。

### AC-2 同批四事件重放

使用同一份 0.9.167 录制（`20261122-102638-FREE`）的 4 个事件 `J=802 / 2265 / 3543 / 4598`：

- **tick 侧必须逐位不变**：每拍四角几何误差 `0.000000 px`；`wall100` 仍为 `140.8 / 134.0 / 141.2 / 155.0 ms`；tick 收敛仍为 `318.0 / 297.9 / 295.4 / 332.8 ms`；物理收敛和净 N1 不变。若任一不是逐位/0.1 ms 内相同，停止并报告。
- **候选 paint 侧**：每张非 `fallback-old` 的完整 paint 几何 = 其之前最近一次 tick 的几何（`0.000000 px`）。
- **相邻完整 paint 最大位移**：基线为 `550.67 / 378.24 / 460.35 / 392.17 px`；候选必须实测并记录，不得先验保证。若任一候选值大于基线，停止。
- **paint 侧收敛时刻可以变化**，不得要求与 tick 侧或旧 paint 侧逐位相同；只记录实测。不要沿用「候选 paint 与录制 paint 差 ≤0.001 px」的旧硬门禁，否则会把设计变更误报为回归。

### AC-3 探针与变异

至少做三组变异，记录「改坏 → 哪条红 → 还原」：

1. 删除 `capDt > 0` 早退 → gate=true 的 N2 断言红。
2. 把早退改成对所有 `active` 都返回 0 → gate=false 的 D-4 / 纯 R3 断言红。
3. 把早退移到 `awaitingFirstPaint` 之前 → R2 / 首次完整 paint 断言红。

变异后必须删除 `build\v2-probe\classes` 全量重编译，不能依赖增量字节码。

### AC-4 门禁与 D0

- 全量门禁（唯一入口，带 `-Repo`，**不得并发**），最后一行 `RESULT` 必须为通过；已知环境敏感的 `VSleep` / `VSleep2` 与 informational 的 `VRegr2` 按基线记录，新增红必须分类。
- D0：`core/NeovideConfig.java` 零 diff。
- `git diff --check` 退出码 0。
- 不新增探针文件，探针计数不变；`VDocCheck` 仍应 4/4。

### AC-5 离线证据边界

必须写进 REPORT：

- 这是 `理想化重放`，假设原始 paint 时刻、Swing 合并、R4 完整性判定不变；真实 paint 时刻可能移动。
- 候选几何变小后，R4 的「完整覆盖」判定可能更容易，`fallback-old` 频率和重绘面积可能变化，本轮未建模。
- 没有外部录屏 / PresentMon，不证明屏幕像素、显示器呈现或用户观感。
- gate=true 是从时间戳与几何反推，遥测不记录文档行数；按键类型仍是 `推断`。
- 只有 4 个事件、1 个会话、1 套配置；不能外推到拖选、方向键、单行输入、其它 fps / preset / `crossShapeExperiment=false`。

---

## 6. 必跑命令

从工作树根执行（PowerShell 7）：

```powershell
Set-Location 'D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479'
git status --short --branch
git log -1 --oneline
```

全量门禁（改断言后一次、实现后一次；禁止并发）：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\sharp-heisenberg-87e479
```

D0 与空白检查：

```powershell
git diff --check
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
```

同批重放：新脚本只能放在 `.scratch/paint-no-extrapolate/`，只读原始 CSV；Python 一律 `-I`。可只读导入上一轮 `.scratch/duration-tradeoff/replay.py`，但**不得修改它**。报告里原样写出实际命令和输出摘要；基线对账、候选对账、脚本自检缺一不可。

---

## 7. 只读审查（安装前强制）

实现、门禁、重放全部完成后，启动 **2 个只读审查代理**（不并发写文件，不跑门禁）：

1. `java-reviewer`：只审本工作树全部改动，重点看 `paintDelta` 的 gate 判定、非法 `capDt`、R2/recovery/停用、R4、是否误伤 gate=false。
2. `silent-failure-hunter`：只审是否有静默降级、异常被吞、探针假绿、REPORT 与命令输出不一致。

每个代理都必须收到一句：「禁止使用 Agent / Task / Workflow 派生子代理；只读，不改文件，不跑门禁。」CRITICAL / HIGH 必须修复并复跑相关探针和全量门禁；MEDIUM / LOW 写进 REPORT。审查摘要写入 REPORT，不写内部 ID 或提示词。

---

## 8. 阶段 D：安装与实机验收（必须等用户明确确认）

**完成阶段 A–C 后先停下写 REPORT，不得自动安装。** 只有用户明确回复「已保存，装吧」才进入本阶段。

- 版本：`0.9.168`（仅本分支试装；不 push、不合并 main）。
- 先 `-DryRun`，把备份/丢弃清单和结构指纹贴给用户；确认用户已保存 IDEA 文件后再 `-NoStart` 安装。
- 已知可用底包：`D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar`。若脚本拒绝或底包不存在，停下报告，不自行换底包。
- 装后独立读 jar 内 `META-INF/plugin.xml` 确认 `<version>0.9.168</version>`，并记录 jar SHA256、配置文件恢复数、结构指纹。

实机验收（逐字记录用户原话，不替用户判断）：

- Enter×4 + Backspace×3，各观察 1–2 秒；
- 鼠标拖选上下来回约 15 秒；
- 记录：断带是否变化、动画时长是否变化、拖选是否退化、是否出现新的跳变/冻结。

若用户说更差或拖选退化：停，写 REPORT，不自行换方案；需要回退时只提供命令，等用户确认。

---

## 9. 禁止

- 不实现 P1 两阶段 N1、不把前缘 20→28 ms、不缩短最慢角、不加显示时钟/快照、不实现 P3。
- 不改阶段 D 的 `DocLineGate` 判据，不改 R1/R2/R4，不改调度、重绘区域、四档时长、rank。
- 不改 `core/NeovideConfig.java`（D0）。
- 不新增 UI 控件或设置项。
- 不为让门禁变绿改断言而不写理由；不删断言；新断言必须有变异测试。
- 不并发跑门禁；不两个会话同时改同一工作树。
- 不 `git add -A`；只逐文件暂存本任务文件，`.scratch/` 不入库。
- 不 push、不建 PR、不合并 main、不删分支/工作树、不碰其它工作树。
- 不把「几何位移」写成「屏幕实测」；不把「条件性重放」写成「已证明修复」。

---

## 10. 交付

报告：`docs/sessions/2026-11-22-paint-no-extrapolate/REPORT.md`

必须包含：

1. 结论（完成 / 部分完成 / 被阻塞）与一句话用户可见变化；
2. 改动清单（文件 / 改了什么 / 为什么）；
3. 先红后绿的证据：改前失败断言、改后结果；
4. 同批四事件重放的基线对账和候选对账，逐事件数字、脚本命令、误差；
5. 全量门禁最后一行 `RESULT` 原文、D0、`git diff --check`；
6. 三组变异测试记录（改坏 → 哪条红 → 还原）；
7. 两个只读审查的结论摘要与处置；
8. 未验证项（paint 时刻、R4、EDT、屏幕、样本量、gate 推断）；
9. 阶段 D 的用户原话与实机验收（若未安装，明确写「未安装」）；
10. 是否提交、分支、HEAD；不 push。

提交：逐文件 `git add`，只提交本任务允许的文件到 `fix/nominal-step`；不 push。若阶段 A–C 被阻塞，不要为了交付而提交半成品。
