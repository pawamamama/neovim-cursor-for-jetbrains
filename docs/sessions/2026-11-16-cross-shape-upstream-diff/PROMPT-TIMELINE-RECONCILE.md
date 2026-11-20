# PROMPT · 2026-11-20 · 时间轴对账：把「同一份输入」放到同一条时间轴上，量清插件到底比上游慢多少、慢在哪、是不是回归

> 状态：待执行。**只读取证，不改生产代码，不新录制，不装包。**
> 角色：**执行会话**（计划由 GPT-6 Luna 执行）。按阶段 0 → 1 → 2 → 3 → 4 顺序做，每阶段结束提交一次并在 REPORT 草稿里记一笔。
> 工作区：`D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\frame-telemetry-c1`（**所有命令都在这里跑，不要 cd 到主仓库 `D:\deepseekwork\neovim-cursor-pr`**）
> 分支：从 `fix/cross-shape-upstream`（HEAD = 提交本 PROMPT 的 `docs: 时间轴对账 PROMPT…`，其父提交 `4165088` = 0.9.165 阶段 A/B/D 含两轮审查修复）新建 `analysis/timeline-reconcile`
> 版本：**不变（0.9.165）。本轮没有 jar、没有 install。**
> 本文件自包含，不需要回翻任何聊天；遇到本文没写到的**产品**问题，停下问用户，不要猜。实现细节自己定，在 REPORT 里写理由。

---

## 0. 开工声明与必读

开工第一条消息先输出：

```text
角色：执行
阶段：PROMPT 复述 → 计划 → 阶段 0 起点 → 阶段 1 对照器时间轴 → 阶段 2 三路重放 → 阶段 3 实机数据只读分析 → 阶段 4 对账表与图 → 审查 → REPORT
已读：§三 / §四
```

必读（按顺序）：
1. `D:\claudework\_templates\claude-workspace-workflow.md` 的「三、一个项目从零到交付」「四、双会话循环」
2. 本工作区 `CLAUDE.md`（「执行摘要」「禁止」、§五陷阱 3/4）
3. `docs/SESSION-PROTOCOL.md`（REPORT 模板）
4. **`docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-OBJECTIVE-FOR-REVIEW.md`**（本轮的数据底稿，全文读；§0 是用户原话，§7 是用户 9 条原话）
5. `docs/E01-FRAME-EVIDENCE.md` §4（schema=2 七条流的列名）、§6（离线重放规则）
6. `src/main/java/com/github/yyyolo7a79/neovidecursor/ui/TrailClock.java` **全文**、`ui/SpringTrail.java` 的 `updateClocked` / `advanceCorners` / `resolvePaintGeometry` / `coversCandidate` / `accumulateRepaintBounds`（行号会漂，先 grep）
7. `tools/cross-shape-diff/README.md`、`CrossShapeDiff.java`（T-A / T-B 怎么反射驱动生产 `SpringTrail`——**扩展它，不要重写**）、`upstream-oracle.mjs`
8. 上游 `C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js`（只读）：`updateLoop`（约 :398-455）、`Corner.update`（约 :272-295）、滚动监听（约 :511-520）、`loop` 里对 `updateLoop` 的调用（约 :614-620）

读完用自己的话复述 §2 目标、§4 非目标、§5 允许改的文件，再开始。

**本项目的特殊规矩（违反即返工）**：
- 没有 JUnit；`tools/settings-probe/build-v-probes.ps1` 是门禁唯一入口，不能并发。本轮不改 `src/` 与 `tools/settings-probe/`，**不需要跑全量门禁**；但要用 `git diff` 证明这两处零 diff（AC-10）。
- `core/NeovideConfig.java` 必须零 diff（D0）。
- **bash 里给 `-Repo` 传反斜杠路径会被吃掉**（worktree 根下那个 `deepseekworkneovim-cursor-pr.claudeworktreesframe-telemetry-c1/` 目录就是这么来的）。所有带路径的命令一律在 **PowerShell 7** 里跑；那个误路径目录不删、不 `git add`。
- 全程简体中文；结论先行；数字要能复现、写出来源；**每条因果陈述都标证据强度**（见 §6 的五个标签）。

---

## 1. 背景与证据

### 1.1 用户原话（逐字，来自 REPORT-OBJECTIVE-FOR-REVIEW §0 / §7；不是转述）

- 「关于你说的回归我不认同，这个从项目开始一直没有解决，让强ai判断」
- 「前面5-6次是短列的比较卡 后面是长列对照比较丝滑（这轮忘记按e01）了」
- 「enter瞬间是没有一个平滑帧的直接漂过去的伴随中间拖尾，svg我看了明显是收回帧比较多我观感也是这样 断带可以解释为瞬间到位或者第一帧太平后面逐渐斜」
- 「蓝色vscode的是正确的（我去vscode确认了），他那个帧是瞬间到位了，我们卡在半路，短列观感更容易撕裂」
- 「鼠标拖动快速位移和vscode 不一样 vscode不会把四角黏在两行三行的宽度……idea的黏住的阈值比较低快一点就黏住了」
- 「我要是光标在行首 我真实窗口在行末或者离得原或者光标不在视野范围内我直接鼠标拖动选一个单词会导致光标回来的时候直接拉伸到诡异的程度……」
- 「使用方向键上||下移动真实编辑区的光标……并且编辑器被带着滚动并且我一直按着方向键会导致撕裂……」
- 持续约束：「你不能顺着我方向想 而是找证据」「vscode绝对是按满帧率刷新的所以录制没有用处」

### 1.2 决策会话读源码发现的两个方法问题（@verified 2026-11-20，请执行者自己再核一遍）

这两条**改变了上一份报告里几组数字的含义**，是本轮第一优先级：

**M-1：上游的 dt 在真实 VS Code 里是一个 rAF 间隔，不是本机 tick 间隔。**
- 上游 `loop()` 每个 rAF 都跑（约 :524-640），`updateLoop` 每次先 `dt = Math.min((now - lastT)/1000, 1/30); lastT = now`（:398-402）。所以**跳变帧**的 dt = 上一个 rAF 到这个 rAF 的间隔：240 Hz 屏 ≈ 4.17 ms，不含「光标空闲了多久」。
- `.scratch/cross-shape-diff/real-replay.mjs:36-37` 把**本机 tick 的 `start_ns`** 当 `t_ms` 喂给对照器，所以上游 dt = 本机 tick 间隔（含空闲与 EDT 等待，报告里是 8.98~23.65 ms）。
- 后果：报告 §4.2「上游第 1 帧宽 226–364 px」、§4.3 拖选里上游的 7.6 行、§4.4 上游第 5 帧 71 px 这几个数字，**都是「上游被喂了本机 tick 间隔」的数，不是 VS Code 的真实行为**。方向（上游比本项目宽/短）可能仍对，但幅度不可引用。用户说「蓝色 vscode 是正确的」是**观感**，不是这些数字。
- 用户陈述：VS Code 满帧率刷新（→ 本机 240 Hz 屏即 rAF≈4.17 ms）。**VS Code 实际 rAF 抖动没有测过**，本轮用理想等间隔，并做 120/60 Hz 灵敏度对照，不下「VS Code 就是 240」的结论。

**M-2：对照器没有滚动吸附。**
- 上游 `updateLoop(isS, draw)` 的第一个参数 `isS` = `this.isScrolling`；`document` 上有 capture 阶段的 `scroll` 监听，一次滚动后 100 ms 内 `isScrolling=true`（:511-520），`Corner.update(..., imm)` 里 `imm` 为真则 **`cp = dest`、弹簧清零、不产生拉伸**（:281-286）。
- `upstream-oracle.mjs:139,154` 写死 `cursor.updateLoop(false, true)`，即 `isScrolling` 恒 false。所以报告 §4.4（越界大跳）、§4.5（方向键 + 编辑器滚动）里的「上游」曲线**没有计入滚动吸附**。
- **Monaco 编辑器滚动是否真的触发 DOM `scroll` 事件、是否被这个监听捕获：没有验证过。** 本轮不许下结论，两种假设都跑（S0 无吸附 / S1 有吸附），看结论是否依赖它。

### 1.3 本项目代码事实（决策会话读源码；@verified 2026-11-20 于 `4165088`，行号先 grep 再用）

- `TrailClock`：R1 = 跳变 tick 的 dt = `min(providedDt, nominalDt)`；R2 = 首次完整上屏前时钟暂停（`tickDt` 返回 0.0），`FALLBACK_NANOS = 50 ms` 兜底；**`onJump` 每次都重新进入暂停**（`active=true; awaitingFirstPaint=true; ...`）；`onFullPaint` 结束暂停并把时钟对齐到 paint 开始时刻（**跳变到完整 paint 之间的墙钟时间不计入模拟时间**）；R3 = `paintDelta` 外推（上限 MAX_DT）；R4 = 覆盖不完整时画上一次完整画出的几何（`fallback-old`）。
- `SpringTrail.advanceCorners` 给 `TrailCorner.update` 传 `immediate=false`（**生产路径从不吸附**）。`src/main/java` 全目录不区分大小写检索 `scroll` **零命中**。
- `SpringTrail.snapToTarget()` 只有三处调用：首次定位（`SpringTrail.setTarget` 内）、`CaretAnimator` 控制台补画（约 :3233）、模式切换（约 :3693）——**都不是滚动吸附**。
- `coversCandidate` 先与 paintable 求交、容差 1 px；`accumulateRepaintBounds` 在时钟内并入「当前 ∪ 目标 ∪ 外推 MAX_DT」。

### 1.4 报告里的现象（数字全部来自 REPORT-OBJECTIVE-FOR-REVIEW，注意 §1.2 的警告）

| 录制（`.scratch/cross-shape-diff/`） | 内容 | 报告现象（本项目侧数字可信；上游侧数字受 M-1/M-2 影响） |
|---|---|---|
| `rec-R1` | 长行/短列混合 Enter，26.2 s | geometry_source：tick 78.65% / extrapolated 17.47% / fallback-old 3.89% |
| `rec-20261120-143517` | Enter/Backspace 交替 7 次跳转（短列），76 s，7 个 `manual-e01` | 本项目第 1 帧宽恒 90.3 px |
| `rec-R2` | 插电，鼠标快速拖选 20+ 行多次，12.5 s | fallback-old 15.35%；纵向跨度 452.5 px（13.7 行）；前 2 帧与上游逐位一致、第 3 帧起分叉；残留 379 条里 378 条与自身 clip 求交后不可见 |
| `rec-outview` | 行首光标、视口远离、拖选单词，12.6 s | tick 218→(11,3011) 纵跳 2781 px，随后 220/221/222 连续跳变；高度 >100 px 持续 176.4 ms；610 个 tick 的 quad 没有任何 paint 行 |
| `rec-arrow` | ↑/↓ + 行末 + 编辑器滚动，38.2 s | fallback-old 12.53%；1076/1577 次绘制 y>1500（视口外） |

### 1.5 「回归」之争（用户不认同；数据现在**不足以裁决**）

- 决策会话上一轮曾倾向于「R1–R4 引入了断带」。**用户不认同，且历史记录支持用户**：E01 因 0.9.162（尚无 R1–R4）就有断带而立项；0.9.163 实机验收是「部分改善，仍有断带」（`docs/INDEX.md` 0.9.163 行）。
- 但报告里**没有任何旧版本的同动作数据**，所以既不能说回归，也不能说没回归。本轮用「旧代码真身 + 现行代码 + 实机」三路同输入重放补上这个缺口。
- 本轮不替任何一方站队：用户原话不当结论，也不当要被推翻的靶子；写「数据对哪条陈述支持到什么程度」。

### 1.6 决策会话的假设（**全部未验证**，只能被数据支持或证伪，不许当结论写进 REPORT）

| 编号 | 假设 | 数据上怎么算「成立」 | 怎么算「证伪」 |
|---|---|---|---|
| H1 | 拖选时每个晚到 tick 的跳变帧被 R1 永久丢掉 `Δ − 标称帧长` 的模拟时间，累计起来插件比墙钟慢，所以比上游拉得更长（13.7 行 vs 7.6 行） | 修正后的 U（§3.1）跨度与 P-clk 仍有差，且 M2 时间滞后在拖选期间单调累积 | P-clk 的 M2 ≈ 0，或 U 修正后与 P-clk 跨度接近 |
| H2 | 越界大跳时连续跳变每次重进 R2 暂停；quad 不可见 → 没有完整 paint → 靠 50 ms 兜底，累计出 176 ms 的挂尾 | `rec-outview` 里 218→222 每次 `onJump` 后都有一段 `tickDt=0` 且结束原因是「兜底」，暂停总和 ≈ 挂尾 | 暂停多数以「完整 paint」结束，或总和远小于 176 ms |
| H3 | 方向键滚动 / 越界回位的拉伸，主要因为缺少滚动吸附 | S1（有吸附）的上游曲线远小于 S0，且录制里滚动期间目标 y 平移 | S0 与 S1 的上游曲线几乎相同，或录制里看不出滚动期 |
| H4 | fallback-old（R4）15% 主要发生在视口外 / quad 本来不可见时，对观感无害；其余才是「收回帧」 | 归因表里「候选整体在 paintable 之外」占大头 | 大头是「候选在可见区内但覆盖不完整」 |
| H5 | 「断带」= R4 画旧几何（收回）+ 首帧太平（弹簧在 R1 下起步慢），而非未擦除残留 | 断带帧对应 fallback-old 或首帧 w 小于 U | 断带帧全是 `tick`/`extrapolated` 且几何与 U 同步 |

---

## 2. 目标

用**同一份输入、同一条时间轴**回答下面六个问题，每个问题给数字、证据强度和「不得下的结论」：

- **Q1**：修正 M-1（真实 rAF 节奏）、M-2（滚动吸附 S0/S1）之后，上游理想曲线是什么？与报告里旧口径差多少？
- **Q2**：三路——**P-old**（0.9.163 之前的真代码）、**P-clk**（现行 `updateClocked`，理想上屏）、**P-real**（0.9.165 实机录制本身）——相对 U 的「形状差」和「时间滞后」各是多少？
- **Q3**：拖选纵向跨度 13.7 行 vs 7.6 行的差，有多少来自输入时序（tick 间隔）、有多少来自 R1–R4、有多少来自实机 paint 层？
- **Q4**：越界大跳的 176 ms 挂尾由什么构成（R2 暂停 / R4 旧几何 / 弹簧本身）？
- **Q5**：fallback-old 的 15.35% / 12.53% 各是什么原因？多少发生在视口外？
- **Q6**：「回归」——在 Enter 前 100 ms、拖选、越界三类输入上，P-old / P-clk 谁更接近 U？只报顺序与数字，不下「回归/没回归」的定性结论。

最终交付：`REPORT-TIMELINE.md`（含逐条陈述对账表）+ 对照图 + 修法候选（**只列不做**）。**由用户读数据后裁决，再另写修复 PROMPT。**

---

## 3. 规格

### 3.1 阶段 1：对照器时间轴（`tools/cross-shape-diff/`，evidence）

目标：让上游吃到**真实 rAF 节奏的 dt**，并能按需开滚动吸附。

1. **不得改变现有默认行为。** 给 `upstream-oracle.mjs` 加两项可选能力，旧调用（6 列帧文件）输出必须与改前**逐字节相同**：
   - 帧文件允许可选第 7 列 `scrolling`（0/1），逐帧传给 `updateLoop(scrolling===1, true)`；表头为 6 列时恒 0。
   - 其余不变（哈希核对、SECTION 7 截取、沙箱规则一字不动）。
2. **新增「rAF 网格生成器」**（放在驱动器侧，Java 或 mjs 自定，写清楚）：输入 = 一份实机 `detail-trails/ticks` 的目标序列 + `--raf-hz`（默认 240，另跑 120、60 做灵敏度）；输出 = 帧文件：
   - 从首个 tick 时刻到末 tick + 500 ms，按 `1000/raf-hz` ms 等间隔；
   - 每格的目标 = **start_ns ≤ 该格时刻的最后一个 tick 的目标**（采样保持）；
   - 保留原来的坐标整体偏移（上游忽略 x≤0&&y≤0），比对时减回。
3. **滚动窗口（S1）**：从录制里推断「哪些时刻发生了编辑器滚动」，写成 `scrolling=1` 的 100 ms 窗口（对每次滚动事件，`[t, t+100ms]`）。推断规则由你定并**写进 REPORT**，标「推断」。若 schema 无法区分「光标移动」与「滚动导致目标 y 平移」，就写「无法区分」，只给 S0，不要编规则。
4. 修正后的 U 必须有**自检**：
   - 单次 Enter、240 Hz 网格：跳变帧的 dt = 4.1667 ms（打印上游 `dt` 不容易，改为用已知闭式解反推首帧四角位移并与手算一致；手算过程写进 REPORT）；
   - 同输入跑两次逐位相同；
   - 与旧口径（`real-replay.mjs` 的本机 tick 间隔）并排出一张对比表，**复现报告 §4.2 的 226–364 px，再给出修正后的数**。

### 3.2 阶段 2：三路同输入重放（evidence）

**P-old —— 用真代码，不用假设。**
1. 找到 0.9.163 的第一个修改 `TrailClock.java` / `SpringTrail.java` 的提交（`git log --oneline --all -- src/main/java/.../ui/TrailClock.java` 取最早一条），取它的**父提交**作为「0.9.162 代码」。找不到就停下问。
2. 用 `git archive <父提交> src/main/java | tar -x -C .scratch/timeline-reconcile/old-src` 解到临时目录，按 `CLAUDE.md` §三 的 javac 命令编到 `.scratch/timeline-reconcile/old-classes`（classpath = `D:\deepseekwork\_idea-anim\idea-libs\*.jar`）。**不用 `git worktree add`，不 checkout 别的分支。**
3. 读旧版 `CaretAnimator` 里 `SpringTrail.update(dt)` 的 dt 是怎么算的（预期 `min(rawDt, MAX_DT)`，rawDt = tick 间隔），**写出行号**；驱动器按同一规则喂 dt。这是一行规则的搬运，不算「复刻算法」，但要在 REPORT 里写明出处。
4. 校验：同一合成输入下，old-classes 的 `update(dt)` 与现行 classes 的 `update(dt)` 四角几何是否逐位相同。**不同就列差异，那就是 R1–R4 之外的改动，也是重要证据。**
5.（低成本可选）`git diff <0.9.160 的提交>..<父提交> -- core/DampedSpring.java core/TrailCorner.java ui/SpringTrail.java`；若物理层零差异，REPORT 写「0.9.160→0.9.162 物理层相同，P-old 代表 0.9.160 起的行为」；有差异就**只写「P-old = 0.9.162」**，不外推。

**P-clk —— 现行代码、理想上屏。** 沿用 `CrossShapeDiff` 的 T-B 驱动方式（`updateClocked` + 同刻完整 paint 的 `resolvePaintGeometry`），但输入的 tick 时刻与目标取自实机录制（与 P-old 同一份）。

**P-real —— 实机录制本身。** 直接读 `detail-trails` / `detail-painted` / `detail-paints` 的几何与 `geometry_source`，不重放。

**U —— §3.1 的修正对照器**，输入 = 同一份目标序列的 rAF 网格（S0 与 S1 各一份）。

**统一指标（每条输入都出，口径写进 REPORT）：**

| 编号 | 指标 | 定义 | 备注 |
|---|---|---|---|
| M1 | 首帧几何 | 跳变后前 12 个 rAF 格（240 Hz ≈ 50 ms）的每格 `w, h, 左斜, 右斜`（左右斜口径照 `real-replay.mjs` 的 `ang`） | 对 Enter 类单次跳变 |
| M2 | **时间滞后** | `Lag(t) = 墙钟自该事件起点流逝 − 插件当时已消费的模拟时间`；链式输入（拖选）取自拖选起点的**累计亏空** | U 理论上 ≈ 0；P-old 在无 `1/30` 钳制时 ≈ 0；P-clk 在 R1/R2 下 > 0 是预期。**定义和实现方式自定（读 dt 或几何匹配均可），但必须过 AC-3 的自检** |
| M3 | 拖选纵向跨度 | 峰值（px 与以行高为单位的行数）+ 峰值时刻 | 报告口径：452.5 px / 13.7 行 vs 249.7 px / 7.6 行 |
| M4 | 挂尾时长 | 从跳变起，高度持续 > 100 px 的毫秒数 | 报告口径：176.4 ms |
| M5 | R2 暂停统计 | 每次 `onJump` → 暂停结束的墙钟时长、结束原因（完整 paint / 50 ms 兜底）、暂停期 tick 数 | 实机数据来源要查 schema；没有就明说，改由 P-clk 重放 + 录制的 paint 时刻近似，并标「近似」 |
| M6 | fallback-old 归因 | 每次 `geometry_source=fallback-old` 归入：A 候选整体在 paintable 之外 / B 候选在可见区内但超出本 tick 申请的重绘区 / C 其他 | 先读 `coversCandidate` + `submitRepaint` 把判定条件写成文字，再逐条判定 |

**输入集（全部复用 `.scratch/cross-shape-diff/rec-*`，不新录制）：**
- Enter 前 100 ms 逐帧：`rec-20261120-143517` 的 7 个 `manual-e01` 跳转 + `rec-R1` 里的 Enter；
- 拖选：`rec-R2`（取跨度最大的 3 段，段界定规则写进 REPORT）；
- 越界大跳：`rec-outview` 的 tick 218–222 及其后 500 ms；
- 方向键滚动：`rec-arrow` 的两个 `manual-e01` 附近各 2 s。

### 3.3 阶段 3：实机数据只读分析（evidence，**不改代码**）

对应 §1.6 的 H2 / H3 / H4 / H5：
1. **R2 暂停是否反复触发**：对 `rec-outview` 与 `rec-R2` 全部跳变，统计 M5。先把 `TrailClock` 的状态机用文字画出来（谁置 `awaitingFirstPaint`、谁清、50 ms 怎么算），再对数据。
2. **滚动期识别**：在 `rec-arrow` 里找「逻辑光标位置不变而目标 y 变」或「目标 y 连续小步平移」的区段；`schema=2` 若不足以区分就写「无法区分」。**不要为了得出结论去编规则。**
3. **fallback-old 归因**：M6，三份录制（R1 / R2 / arrow）各一张表，另给「发生在视口外（y>1500 或不在 paintable 内）占比」。
4. **断带帧对照**：用户把「断带」解释为「瞬间到位，或第一帧太平后面逐渐斜」。在短列 7 次 Enter 里，逐次标出：首帧 w、前 3 帧是否 fallback-old、与 U（S0）同格的 w/斜度差。**只列，不归因。**

### 3.4 阶段 4：对账表、图与修法候选（evidence）

1. **逐条对账表**：把 §1.1 每条用户陈述（及报告 §7 的 9 条）列成行：「陈述 → 对应指标 → 数据结果 → 支持 / 反对 / 部分 / 无法判断 → 证据强度」。**不许出现「用户说得对/不对」这种整体判断。**
2. **回归判读表**（Q6）：按 §6.2 的规则读 P-old / P-clk / P-real 与 U 的距离，三类输入各一行。
3. **图**（SVG，直接写文本，沿用 `.scratch/cross-shape-diff/make-svg*.mjs`）：每格一帧，标帧号与毫秒；颜色约定——上游 U(S0) 蓝实线 / U(S1) 蓝虚线 / P-old 紫 / P-clk 橙 / P-real 绿；至少三张：短列 Enter 前 100 ms、拖选、越界大跳；放 `docs/sessions/2026-11-16-cross-shape-upstream-diff/figures-timeline/`。
4. **修法候选（只列不做）**：每个被数据支持的假设写 1–3 个做法，写清改哪个文件哪个方法、会不会动单行与实验关路径、是否碰 D0、需要用户拍板的产品问题（给选项）。**不得写「应该这样改」，只写「候选 + 代价 + 数据依据」。** 对没被数据支持的假设写「证伪」及证据。
5. REPORT 末尾给「下一轮最小实机验证」：若还缺一个关键数据，写**一组**最短的用户操作（≤ 15 秒）和要看的指标；**本轮不做**。

---

## 4. 非目标

- **不改任何生产代码**（`src/main/java/**` 零 diff），包括 `TrailClock` R1–R4、`SpringTrail`、`CaretAnimator`、绘制与调度；即使已经看出怎么修，也只写进「修法候选」。
- 不新录制、不请用户操作、不改用户配置；不装包、不 bump 版本、不跑 `install.ps1`。
- 不碰实验关路径、短跳分支、`assignRanks`、A-like 时长公式（上一轮已逐位对齐）。
- 不查 `BUG-REGRESSION-TYPING.md`（半边拖尾连续输入，另一份 PROMPT）。
- 不录 VS Code、不假设 VS Code 的 rAF 抖动、不把 `real-replay.mjs` 的旧口径数字当上游真值。
- 不改 `docs/upstream/DEVIATIONS.md`（新偏差只在 REPORT 里写草稿）。

---

## 5. 变更契约

```yaml
change_id: 2026-11-20-timeline-reconcile
base:
  branch: fix/cross-shape-upstream
  commit: git log -2 应为「docs: 时间轴对账 PROMPT…」→ 4165088（不符就停）；下文所有 `4165088` 作 diff 基准不变
  jar: 无（本轮不涉及安装）
type: evidence            # 只出数据与修法候选，无行为变更
allowed_paths:
  - tools/cross-shape-diff/**                     # 对照器加可选列、rAF 网格生成器、三路驱动器、指标与出图脚本、README 补节
  - docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md
  - docs/sessions/2026-11-16-cross-shape-upstream-diff/figures-timeline/**
  - docs/INDEX.md                                 # 决策会话已改好 cross-shape 一行；收尾若 REPORT-TIMELINE 已出，可把该行末尾补一句并指向它
  # 本 PROMPT 与 REPORT-OBJECTIVE-FOR-REVIEW.md（数据底稿）已提交，只读，不得改
  - .scratch/timeline-reconcile/**                # 旧代码解包/编译产物、中间 CSV（不提交）
forbidden_paths:
  - src/main/java/**
  - tools/settings-probe/**
  - core/NeovideConfig.java（D0）
  - build/install.ps1、用户配置 XML、上游扩展目录（只读）
  - docs/upstream/**、CLAUDE.md、START-HERE.md、docs/NEXT-STEPS.md
behavior_change: []
scenario_ids:
  affected: []        # 无行为变更
  evidence_for: [E01, 鼠标拖选跨行, 越界大跳, 方向键滚动]
required_checks: [起点核对, 上游哈希, 对照器默认行为不变, U 自检, M2 自检, P-old 来源核对, 三路指标表, M5/M6 统计, src 与 settings-probe 零 diff, D0]
acceptance_owner: user
stop_conditions:
  - git log -2 不是「本 PROMPT 提交 → 4165088」，或有已跟踪文件的未提交改动
  - 上游 SHA256 与 docs/upstream/SOURCE.md 不符；或必须修改上游文本才能运行
  - 找不到 0.9.162 代码的父提交，或 old-classes 编不过（先报告第一处错误）
  - 修改默认调用路径后，旧 6 列帧文件的对照输出与改前不是逐字节相同
  - M2 自检过不了（U 的 Lag 不是 ≈0，或人为丢 10 ms 报不出）——指标有问题，不许拿它出结论
  - 需要改 allowed_paths 之外的文件（尤其是想顺手修 R1–R4）
  - 产品问题（任何「该不该这样」）：停下问用户，给选项
```

---

## 6. 验收标准

### 6.1 清单

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | 对照器默认行为不变：旧 6 列帧文件跑改前/改后两版，输出 SHA256 相同；新增 7 列 `scrolling` 后，全 0 与 6 列输出逐位相同 | REPORT 贴两个哈希 |
| AC-2 | U 自检：240 Hz 单次 Enter 的首帧四角位移与手算一致（算式写出）；同输入两次逐位相同；旧口径 vs 修正口径对比表复现 226–364 px 并给出新数；120 / 60 Hz 灵敏度各一行 | REPORT 表 |
| AC-3 | M2 自检：U 的 Lag < 0.01 ms；P-old 在无钳制合成输入上 Lag ≈ 0；**人为在一次跳变里少给 10 ms 的合成输入，M2 报出 10 ms（±0.1）** | REPORT 贴三组输出 |
| AC-4 | P-old 来源可追溯：提交号、`CaretAnimator` 里 dt 规则的行号、old vs 现行 `update(dt)` 逐位对比结果 | REPORT |
| AC-5 | 三路 × 四类输入（短列 Enter×7、拖选×3 段、越界大跳、方向键滚动×2）的 M1–M4 表，U 的 S0/S1 都在 | REPORT 表 + CSV 路径 |
| AC-6 | M5：`rec-outview` tick 218–222 与 `rec-R2` 的 R2 暂停统计；H2 判「成立 / 证伪 / 数据不足」并写依据 | REPORT |
| AC-7 | M6：三份录制的 fallback-old 归因表（A/B/C）+ 视口外占比；H4 判定 | REPORT |
| AC-8 | 滚动：S0/S1 两条上游曲线对比；录制里滚动期能否识别（能 / 不能 / 部分）；H3 判定；**Monaco 滚动是否触发 DOM scroll 事件写「未验证」** | REPORT |
| AC-9 | §3.4 的逐条对账表 + 回归判读表 + ≥3 张 SVG | `figures-timeline/` + REPORT |
| AC-10 | 阶段 4 结束时：`git diff --stat 4165088 -- src tools/settings-probe` 为空；D0 零 diff | 贴命令与输出 |
| AC-11 | REPORT 里每一条因果陈述都带下面五个证据强度标签之一，没有标签的陈述不合格 | 通读检查 |

### 6.2 证据强度标签与判读规则

**五个标签**（REPORT 每条结论必选一个）：
`实机直接`（录制数据里直接读出）/ `逐位重放`（真代码或上游原文逐帧重放，输入取自录制）/ `理想化重放`（依赖「理想上屏」「等间隔 rAF」等假设）/ `推断`（由数据+机制推出，未被直接观测）/ `未验证`。

**P-old / P-clk / P-real 与 U 的判读规则**（只写顺序与数字，不套阈值，阈值由用户裁决）：

| 观察 | 可以写 | 不得写 |
|---|---|---|
| P-old ≈ P-clk，且都离 U 远 | 「在此输入下，R1–R4 没有改变它与 U 的距离；差距来自输入时序或弹簧本身」 | 「R1–R4 没问题」 |
| P-old 明显比 P-clk 更接近 U | 「在此输入下，R1–R4 增大了与 U 的距离（M2 / M3 / M4 的具体差值）」 | 「回归成立」「用户体感变差」 |
| P-clk 明显比 P-old 更接近 U | 「在此输入下，R1–R4 缩小了与 U 的距离」 | 「E01 已解决」 |
| P-real 与 P-clk 差距大 | 「实机 EDT / 重绘 / paint 层（R2 暂停、R3 外推、R4 旧几何）贡献了这部分差」 | 具体归因到某一条 R（除非 M5/M6 直接支持） |
| 结论依赖 S0 / S1 的取舍 | 「结论依赖滚动吸附是否生效，该前提未验证」 | 任何确定结论 |

---

## 7. 必跑命令（PowerShell 7，在工作区根目录）

```powershell
# 0) 起点核对
git status --porcelain
git log -2 --oneline                      # 应为「docs: 时间轴对账 PROMPT…」与 4165088
git switch -c analysis/timeline-reconcile

# 1) 上游哈希（与 docs/upstream/SOURCE.md 对照）
Get-FileHash -Algorithm SHA256 "C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js"

# 2) 改对照器前先存一份「改前输出」用于 AC-1（用任一旧 6 列帧文件）
node tools\cross-shape-diff\upstream-oracle.mjs --frames <6 列帧文件> --out .scratch\timeline-reconcile\before.csv
Get-FileHash -Algorithm SHA256 .scratch\timeline-reconcile\before.csv

# 3) 旧代码解包与编译（P-old）
New-Item -ItemType Directory -Force -Path .scratch\timeline-reconcile\old-src, .scratch\timeline-reconcile\old-classes | Out-Null
git archive <0.9.162 代码的提交> src/main/java | tar -x -C .scratch\timeline-reconcile\old-src
$libs='D:\deepseekwork\_idea-anim\idea-libs'
$cp=(Get-ChildItem -LiteralPath $libs -Filter '*.jar' | ForEach-Object { $_.FullName }) -join ';'
Get-ChildItem -Recurse -File -Filter *.java .scratch\timeline-reconcile\old-src | ForEach-Object { $_.FullName } | Set-Content .scratch\timeline-reconcile\old-srcs.txt
javac --release 21 -nowarn -g -encoding UTF-8 -classpath $cp -d .scratch\timeline-reconcile\old-classes "@.scratch\timeline-reconcile\old-srcs.txt"

# 4) 收尾核对
git diff --stat 4165088 -- src tools/settings-probe
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
git status --porcelain                    # 不应出现 src/ 或 tools/settings-probe/ 的任何改动
```

现行代码的 classes 用门禁编译出的 `build\v2-probe\classes`（若不存在，按 `CLAUDE.md` §三 的裸 javac 命令编一次；**不要为了它去跑门禁**）。

---

## 8. 与用户配合

本轮**不需要用户操作**。只在以下情况停下问，一次一个问题并给选项：
- 阶段 3 发现 schema 不足以回答 H3（滚动）或 M5（R2 暂停），且补一个字段才能回答——问「要不要为此另开一轮加遥测」，给选项（加 / 不加，用现有数据给近似答案）。
- 任何「这个现象算不算问题」的判断。

不许做：不替用户归因；不把「理想化重放」说成实机结论；不把 §1.6 的假设写成已确认。

---

## 9. 禁止

- 不改 `src/main/java/**`、`tools/settings-probe/**`、`core/NeovideConfig.java`；不为让数字好看而改指标定义（定义改了要写进 REPORT 并重跑全部表）。
- 不改上游文件；不把上游代码复制进仓库（对照器运行时读用户本机原文）。
- 不 push、不合并、不建 PR、不删分支 / 工作区 / `.scratch/`；**不用 `git add -A`**（会把误路径目录和 `.scratch/` 加进去），逐个文件 add。
- 不 `git worktree add`、不 checkout 其他提交到工作区（旧代码只用 `git archive` 解包）。
- 不静默吞异常；任何脚本失败都打印原因并非零退出；输出目录已有同名文件时失败不覆盖（沿用 `tools/cross-shape-diff` 的约定）。
- 每阶段完成后提交一次（`feat:` / `test:` / `docs:` 前缀，正文写改了什么 + 为什么 + 怎么验证）；提交信息末尾带 `Co-Authored-By` 署名行以会话给出的为准。

---

## 10. 阶段 0：起点核对（无需再提交）

1. §7 第 0、1 步。
2. 本 PROMPT、`REPORT-OBJECTIVE-FOR-REVIEW.md`、`figures/` 四张图、`docs/INDEX.md` 的 cross-shape 一行**决策会话已经提交**。你只需核对 INDEX 该行与事实一致，不一致就停下报告，不要改。
3. `REPORT-DRAFT-C.md`、`.scratch/`、误路径目录保持未跟踪，不加、不删。
4. 阶段 0 没有自己的提交；第一个提交是阶段 1。

---

## 11. REPORT 要求

写到 `docs/sessions/2026-11-16-cross-shape-upstream-diff/REPORT-TIMELINE.md`，按 `docs/SESSION-PROTOCOL.md` 模板（结论 / 根因 / 改动清单 / 证据 / 门禁数字 / 未验证项 / 遗留），另加：

1. **六句话结论（Q1–Q6）**，每句带证据强度标签与「不得下的结论」。
2. M-1 / M-2 的**数字后果**：报告 §4.2 / §4.3 / §4.4 / §4.5 里受影响的每个「上游」数字，旧值 → 修正值（S0 / S1 / 120 Hz / 60 Hz）。
3. 三路 × 四类输入的 M1–M6 表；H1–H5 每条「成立 / 证伪 / 数据不足」+ 依据。
4. §3.4 的逐条对账表与回归判读表。
5. 修法候选（只列不做）与需要用户拍板的产品问题（给选项）。
6. 新偏差的 `DEVIATIONS.md` 条目草稿（若有；不改文件）。
7. 未验证项（至少含：Monaco 滚动 → DOM scroll 事件；VS Code 实际 rAF 抖动；离电；撕裂 X9；P-old 用的是 0.9.165 构建下录到的 tick 时刻，不是旧版本实机录制）。
8. 契约核对表（§5 每个字段：满足 / 偏离）。
9. 一句话给决策会话：**下一份 PROMPT 应该修什么、不该修什么**（只写你的判断依据，裁决权在用户）。
