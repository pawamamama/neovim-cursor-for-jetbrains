# PROMPT · 2026-11-10 · 日志完备性补齐 + 残留速度根治（抖动）

> 状态：**暂挂** —— 根因优先级让位给 2026-11-10-rank-tiebreak（见其 §0.3）；未作废。
> **2026-11-14 补充：不属于本轮工程基线任务，未复现前不得按本文件修生产代码。**
> 本文件里的“残留速度”是推测性根因，未被 0.9.160 的证据链证实；不得当作已知缺陷引用。
> 角色：执行会话。
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 自包含：本文件就是全部依据，引用处都给了文件 + 行号，不需要回翻对话。
> 模板：`docs/SESSION-PROTOCOL.md` §三 / §四

---

## 0. 这一轮为什么换了方向

### 0.1 用户补充的对照实验（逐字，**这是本轮的全部起点**）

> 「鼠标拖动比较丝滑但是动画形状是不变的，真实编辑器 enter 跨行到一个空的首行会有抖动，出现很快漂的情况」

把它拆成三条事实：

| # | 事实 | 推论 |
|---|---|---|
| 1 | 鼠标拖动**丝滑** | 拖动路径下观感是可接受的 |
| 2 | 拖动与 Enter 的**动画形状不变**（上一轮实测：拖动 1429 jumps 71.0% 是 `100/72/20/20`，Enter 95 jumps 89.5% 同一形状） | **形状不是区分这两种观感的变量** |
| 3 | Enter 跨行**到一个空的首行**有抖动 + 很快漂 | 差异来自「跳变发生时的上下文」，不是四个系数 |

**第 2 条是关键。** 同一套公式、同一组时长，一个丝滑一个抖动 —— 那么继续调系数
（`{1.0, 0.72, 0.42, 0.22}`）无论怎么调，都解释不了这个差异，也治不了它。
上一轮（D2c）把精力放在「形状占比」上，方向就错在这里。

### 0.2 决策会话上一轮的建议**作废**

上一轮我说「不加 `[corners]`（逐帧四角轨迹），因为弹簧是闭式解、可离线重建」。
**那个判断的前提错了**：闭式解可重建的前提是「一次 jump 之后不再被打断」。
而 §1.2 会证明本现象的核心恰恰是**上一次动画未结束就被下一次 jump 打断**，
此时轨迹取决于「打断那一刻四角各自的残留速度」—— 这个量**现在的日志一个字都没记**，
也**不能**从已有日志可靠反推（前一次跳变可能走的是另一条分支、另一套时长、另一种复位语义）。

所以本轮的日志补齐**不是**加 `[corners]` 那一路逐帧轨迹，而是**在已有的 `[xshape]` 行上补 3 个字段**。
见 §2。

---

## 1. 根因分析（已核实到行，但标注哪些是推论）

### 1.1 每次目标变化都会整体重跑四角 jump（**已核实**）

`src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java`

```java
222    boolean setTarget(double cx, double cy, double w, double h) {
...
237            jumped = true;
...
286        if (jumped) {
287            assignRanks();
288            jumped = false;
```

→ `dest` 一变，就重新 `assignRanks()` 并对四角逐个 `jump()`。
**jump 不是「动画开始」一次性的事，它在动画中途也会再来一次。**

### 1.2 A-like 分支的速度复位是**有条件**的，而条件把四角劈成两半（**已核实**）

`src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java`

```java
145    private static final double A_LIKE_VELOCITY_RESET_THRESHOLD = 0.075;
...
526            // 【VS 1.0.1 的复位语义】len > animationResetThreshold(0.075) 才清旧动能。
527            // 20/42/72ms 角保留 velocity，100ms 角复位 —— 与 VS 的 jump() 结尾一致。
528            resetVelocity = animationLength > A_LIKE_VELOCITY_RESET_THRESHOLD;
...
610        if (resetVelocity) {
611            springX.reset();
612            springY.reset();
613        }
```

代入用户当前配置（`animationLength = 0.1`，实测自 `NeovideCursorSettings.xml`）：

| rank | 时长 | `> 75ms`？ | 残留速度 |
|---|---|---|---|
| 0 | 100ms | 是 | **清零** |
| 1 | 72ms | 否 | **保留** |
| 2 | 20ms（吸附）或 42ms | 否 | **保留** |
| 3 | 20ms（吸附）或 22ms | 否 | **保留** |

**四个角里 1 个清零、3 个带着上一次的动能继续。** 这是刻意的（为了复刻 VS 1.0.1），
不是手误 —— 但它的后果就是下面这条。

> 注意这个阈值离用户的配置只差 3ms：`animationLength = 0.1` 时 rank1 = 72ms，刚好在 75ms 以下。
> 若用户把它调到 0.105，rank1 = 75.6ms 就会翻到「清零」那一侧，**四角行为整体翻面**。
> 所以这个现象对参数极其敏感 —— 这也解释了为什么它只在特定设置下被看见。

### 1.3 同一个 bug，这个文件里已经修过一次（**已核实，这是最有力的证据**）

`TrailCorner.java:575-600` 的注释，是 0.9.88 修「同行删除先停顿一下」时写的，逐字如下：

> 根因是 velocity 残留方向相反：
> - 输入：光标右移，残留速度也是向右 → **帮了忙，顺滑**
> - 删除：光标左移，残留速度仍向右 → 第一帧逆着走、几乎不动，
>   随后才被拉回来 → 用户感知为「**停顿一下**」
>
> 而原来的守卫是 `animationLength > animationResetThreshold(90ms)` 才 reset。
> 短跳四角时长为 80/72/40/24ms，【没有一个超过 90ms】→ 四角全都不 reset
> → velocity 一路带着上一次移动的残余。
>
> 【修复】只要弹簧当前还有残余速度/位移，就归零 —— 不再用「动画时长」这个与速度无关的量来当判据。

**0.9.88 的结论是：「用动画时长当速度复位的判据」是错的。**
`TrailCorner.java:609` 自己承认，单行短跳路径至今是无条件复位。
而 2026-11-06 加 A-like 分支时，为了对齐 VS 1.0.1，**把这个已被判定为错的判据重新引进来了**
（第 528 行），只是阈值从 90ms 换成 75ms。

按 `CLAUDE.md` §8.2 第 ⑤ 条：**同一个 bug 第二次出现 → 前一次是补丁，重做。**

### 1.4 这条机制如何精确预测用户描述的现象（**推论，§6 要取证**）

把 0.9.88 那段注释的逻辑套到跨行上：

**拖动丝滑** —— 鼠标拖动时 `dest` 连续小步变化，**方向基本一致**。
残留速度与新目标同向 → 落在注释里「输入」那一行：**帮了忙，顺滑**。
这与用户说的「比较丝滑」完全吻合，也说明**不能**用无条件复位去破坏它。

**Enter 到空首行抖动 + 很快漂** —— 典型操作序列是「打字 → 立刻按 Enter」：

1. 打字是单行短跳，`shortAnimationLength = 0.11` → 0 号角动画 110ms。
   按键间隔短于 110ms 时，**上一次动画还在跑**，四角带着**向右**的速度。
2. 按 Enter → 跨行，走 A-like 分支 → `dest` 变成（**列 0**，下一行）。
   到**空首行**意味着 x 回到列 0，是普通编辑中**可能的最大向左位移**。
3. 此时 §1.2 的劈分生效：0 号角清零、干净地走；**1/2/3 号角仍带着向右的速度**，
   而目标在左下方 → 这三个角先**向右冲出去**再被拉回左下。

→ 三个角往右冲、一个角往左下走 = 四边形被瞬间撕开 = **抖动**；
→ 冲出去那一下 = **很快漂**。

**这条机制预测了用户报告里最特殊的那个限定词**：为什么偏偏是「**空的**首行」。
有缩进的行，光标落点不在列 0，向左位移小、与残留速度的对抗弱；
空首行把对抗拉到最大。**一个假设能预测出用户自发提到的边界条件，这是强证据** ——
但仍然是假设，§6 必须用日志坐实。

### 1.5 与「漂/飞出去」的另一半（**本轮不修，但要写清边界**）

上一轮实测：观感强度 ≈ 100ms 后缘滞后 × 位移像素；`d<50px` 只落后 44px（看不见），
`d≥600px` 落后 612px 以上。这部分是**固定时间的后缘**在大位移下的必然结果，
**与速度语义无关**，要改就得动形状 → **需要用户先给参考形状**。

所以本轮只治 §1.4 那条（抖动 / 冲出去），**不治 §1.5 那条（纯滞后造成的漂）**。
修完要让用户**分别**验收这两件事，见 §11 第 7 条。

---

## 2. 日志完备性审查结论（决策会话已做，**照这个结论执行，不要重做审查**）

读过的通道：`CursorDiag.java` 全文的 `[trail]` / `[frame]` / `[xshape]` / `[dlag]` /
`[branch]` / `[tick]` / `[evt]` / `[config]` / `[preset]` / `[edt]` / `[error]`。

| 要回答的问题 | 现有日志 | 判断 |
|---|---|---|
| 四角各拿到多长时长 | `[xshape]` 的 `len` | ✅ 够 |
| 这次跳变的位移 | `[xshape]` 的 `dx` / `dy` | ✅ 够 |
| 哪个角被判为前缘吸附 | `[xshape]` 的 `leadAlign` / `snapped` | ✅ 够 |
| 两次 jump 相隔多久（是否打断上一次） | `[xshape]` 有 `traceStamp()` + `jumpId` | ✅ 够（**要算，不用加字段**） |
| 帧节奏 / recovery | `[tick]` 的 `rawDt` / `delayMs` / `recovery` | ✅ 够 |
| 按键与文档戳配对 | `[evt]` / `[dlag]` | ⚠️ 够，但被预算掐断（见 §2.4） |
| **jump 那一刻四角各自的残留速度** | **无** | ❌ **缺，且不可靠反推** —— 本轮核心缺口 |
| **这个角本次是否被清零** | **无**（`resetVelocity` 没进日志） | ❌ 缺 |
| 四角逐帧位置 | `[trail]` 只有 **0 号角** + `maxOffset`，且默认每 **15** 帧一行 | ⚠️ 不够，但本轮**不需要**（见 §2.3） |

### 2.1 为什么「残留速度」不可靠反推

要反推必须重跑整条历史：上一次跳变是短跳还是 A-like（两条分支时长不同、复位语义不同）、
中间每一帧的 `dt`（`[tick]` 有）、有没有 recovery 把 `dt` 钉成 8ms（有）。
链条一长，任何一处分支判错，速度的**符号**就反了 —— 而本假设的全部要害就是**符号**。
与其重建一条脆弱的推导链，不如直接打出来：`DampedSpring.getVelocityForProbe()`
**已经是 public**（`core/DampedSpring.java:61`），`getPosition()` 也是（`:41`），
所以读它**不新增任何昂贵调用**，也不碰任何契约。

### 2.2 结论：只在 `[xshape]` 现有那一行上补 3 个字段

`[xshape]` 已经做到「每次 A-like jump、四角各一行」，位置正好。补：

| 字段 | 含义 | 从哪取 |
|---|---|---|
| `vx` | **复位之前**该角 X 弹簧的残留速度 | `springX.getVelocityForProbe()` |
| `vy` | 同上，Y 向 | `springY.getVelocityForProbe()` |
| `reset` | 本次该角是否被清零（`0` / `1`） | 已算好的 `resetVelocity` |

**硬约束**：

1. `vx` / `vy` 必须在 `if (resetVelocity) { springX.reset(); ... }`（`TrailCorner.java:610`）
   **之前**取值。取在之后永远是 0，整轮取证作废。
2. 不新增任何 `getOffset()` / `visualPositionToXY()` / `offsetToXY()` 调用 ——
   `DL-3` 守着「非快速路径帧零新增昂贵调用」，破了会红。
3. `diagLogging=false` 时额外开销必须是**一个 boolean 判断**，不许先拼字符串再判断。
4. 字段**追加在行尾**，已有字段的顺序与含义一字不改（上一轮的分析脚本还要能用）。

### 2.3 为什么不加 `[corners]` 逐帧四角轨迹

三个理由：

1. **本轮的未知量不是轨迹，是初始条件。** 已经知道四角时长（`len`）和每帧 `dt`（`[tick]`）；
   补上 jump 时刻的残留速度，轨迹就是闭式解的确定结果，不需要再测一遍。
2. 逐帧四角 = 每帧 4 行，125fps 下一秒 500 行，`[xshape]` 本来就没有预算上限（§2.4），会把文件冲掉。
3. `[trail]` 的采样率是**系统属性**：`CursorDiag.java:284-285`
   `parseInt(System.getProperty("neovide.cursor.diag.sample"), 15)`。
   真要看逐帧，加一个 JVM 参数就行，**不需要改代码**。
   > ⚠️ 但 `[trail]` 走的是 `emit()`（`CursorDiag.java:276-279`），会**同时写 idea.log**。
   > 把 sample 调到 1 等于按帧刷主日志，违反 U-L-8。所以本轮**不要**调它；
   > 需要时在 REPORT §5 作为「下一轮可选手段」记录即可。

### 2.4 顺带要修的两个预算问题（上一轮 REPORT §12 第 3、4 项）

同一个病的两面：全局预算下写得猛的通道会把别的通道饿死。

| 现状 | 位置 | 后果 |
|---|---|---|
| `[xshape]` **没有任何上限** | `CursorDiag.crossShapeTrace`（`:1455`）直接 `writeFileAndReport` | 主编辑器撞上限后它仍在写 |
| `[trail]` / `[frame]` / `[branch]` 各自每 animator 5000 行 | `TRAIL_MAX_LINES` / `TRACE_MAX_LINES` | 这几个是对的，照抄 |
| 总闸 `TOTAL_MAX_LINES = 200_000` | `:128` | 一个通道能把总闸吃光，`[evt]` 被掐断 → 上一轮 Enter 后半段缺配对证据 |

**改法**：给 `[xshape]` 按 animator 建自己的预算（照 `TRAIL_BUDGETS` 那套 `computeIfAbsent` 写，
`XSHAPE_MAX_LINES = 5000`），撞上限时**只打一次**汇总行，和 `[trail]` 的 `capLogged` 一致。
`[dlag]` 上一轮已加判重 + 心跳，**不要再动它**。

---

## 3. 目标

| # | 目标 | 验收锚点 |
|---|---|---|
| **T1** | `[xshape]` 补 `vx` / `vy` / `reset` 三字段（复位**之前**取值），并给它独立预算 | AC-1 ~ AC-4 |
| **T2** | 用实机日志**坐实或推翻** §1.4：Enter 到空首行时，1/2/3 号角是否带着与目标反向的残留速度 | AC-5 ~ AC-7 |
| **T3** | 若 T2 坐实 → 按 §5.2 做「定向速度复位」根治，并用探针守住「拖动同向连贯不被破坏」 | AC-8 ~ AC-13 |
| **T4** | 打包安装，交给用户**分别**验收「抖动」与「漂」 | AC-15 |

> **T3 依赖 T2 的结论。** T2 推翻就**停在 T2**，写 REPORT 交回决策会话，不要自己换方向。

---

## 4. 非目标（明确不做）

1. **不改四档系数** `{1.0, 0.72, 0.42, 0.22}`、不改 `A_LIKE_LEADING_ANIMATION_LENGTH`（20ms）、
   不改 `animationLength` / `shortAnimationLength` 的默认值 —— 形状决策要用户给参考形状，**本轮没有**。
2. **不治 §1.5 那半**（固定时间后缘在大位移下的纯滞后）。那要改形状。
3. 不改 `trailSize`、`assignRanks()`、`deriveTrailFactors`、`leadingSnap`、`crossShapeExperiment` 开关语义。
4. 不动 `calculateDirectionAlignment` 与 `crossShapeLeadingAlignment` 的**行为** ——
   它们是刻意不同的两个量（`TrailCorner.java:661-669` 写明），**上一轮「rank 反转是 bug」已撤回，不要去修**。
   （只有一处**注释**要改，见 §5.3。）
5. 不改帧率 / `targetFps` / `MAX_DT` / `IDLE_DELAY_MS` / `ACTIVE_DELAY_MS` / A1 精确等待 / recovery 分支 /
   `FocusSnapState`（切窗口卡顿是另一条路径，本轮不碰）。
6. 不加 `[corners]` 通道；不改 `[trail]` 的采样率（理由见 §2.3）。
7. 不碰 `core/NeovideConfig.java`（D0 零 diff）。
8. 不加任何 UI 控件 / State 字段（本轮不需要新参数；真要加必须先问用户）。
9. 不 push、不建 PR、不删 worktree、不动 `docs/archive/`。
10. 不改任何既有探针的断言方向（新增断言可以）。

---

## 5. 允许改的文件 + 改法

```
core/TrailCorner.java        §5.1 取速度 + §5.2 定向复位 + §5.3 改一处过期注释
ui/CursorDiag.java           §2.2 三字段 + §2.4 [xshape] 独立预算
tools/settings-probe/        新增 VVelocityReset；VCrossShapeExperiment 可加新断言（不改旧断言方向）
tools/settings-probe/build-v-probes.ps1     注册新探针
CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md   仅在探针数变化时改那三行契约数字
docs/sessions/2026-11-10-velocity-rootfix/REPORT.md   新建
```

**禁区**：`core/NeovideConfig.java`、`core/DampedSpring.java`（只读它的 getter，不改它）、
`ui/SpringTrail.java`、`ui/RenderScheduler.java`、`settings/**`、`ui/settings/**`、`docs/archive/**`。

> ⚠️ `CLAUDE.md` §二 那三行格式被 `VDocCheck` D-1/D-2/D-3 守着
> （`版本 v<x.y.z>` / `探针 <N> 个 V*` / 不得出现 7~40 位十六进制串）。
> 改数字可以，**改格式会当场红**；**不许往这三份文档写 commit hash**。

### 5.1 先取证：只加日志，不改行为（**必须先做完这一步**）

1. 按 §2.2 在 `TrailCorner.java:610` 的 `if (resetVelocity)` **之前**取 `vx` / `vy`，
   追加进 `CursorDiag.crossShapeTrace(...)` 的参数与输出行尾。
2. 按 §2.4 给 `[xshape]` 加独立预算。
3. 跑门禁（§7.1）+ D0，必须 `ALL PASS`。
4. 打包安装（§7.3），版本 `0.9.155-vdiag`。**安装前必须备份 jar + 配置 XML**，备份路径写进 REPORT。
5. 让用户做 §6.1 的动作序列，拿日志回来算 §6.2 的四个量。
6. **按 §6.3 的判定表给结论。** 推翻就停下，不要继续做 §5.2。

### 5.2 若 §6.3 落在「坐实」那一行 —— 定向速度复位（根治）

**不要**改成无条件复位。无条件复位会把用户明确说「丝滑」的拖动路径一起破坏
（§1.4 已论证：拖动靠的就是同向残留速度）。0.9.88 当年在短跳上用无条件复位是对的，
但跨行这里有一个它当时没有的约束：**同向连续跳变必须保持连贯**。

**改法：只清掉与新目标方向相反的那个速度分量，保留同向分量。**

```
设 d = 新目标 − 当前位置（该角自己的，X / Y 各算一次）
若 velocity 与 d 异号（velocity * d < 0）→ 该轴 velocity 清零
若同号 → 保留
```

为什么这是根治而不是补丁：

- 它不再用「动画时长」判断「要不要清速度」—— 这正是 0.9.88 判定为错、
  而 2026-11-06 又被重新引入的那个判据（§1.3）。换成**速度与位移的方向关系**，
  才是和这件事真正相关的物理量。
- 它同时解释并满足两种观感：同向（拖动 / 连续打字）保留 → 连贯；
  反向（打字后 Enter）清零 → 不冲出去。
- 它**不改四角时长**，所以形状系数一个都没动，不占用用户还没做的形状决策。

**必须逐轴独立判断**（X 与 Y 各自算），因为 Enter 正是「X 反向 + Y 同向或无关」的组合 ——
用整体向量判号会把这种情况判错。

**`A_LIKE_VELOCITY_RESET_THRESHOLD` 怎么处理**：不要删常量（可能有探针引用），
但它不再参与判据。在它旁边写
`@stale 2026-11-10 原因：用动画时长判速度复位是 0.9.88 已否的判据，改用方向关系（见 jump() 的定向复位段）`，
并说明保留它只为历史追溯。

> **一个必须保留的边界**：实验关闭路径与单行短跳路径的 `resetVelocity` **恒为 true**
> （`TrailCorner.java:609`），那是 0.9.88 修「同行删除先停顿」的结论。
> **本轮一个字都不许动那条路径** —— 改了就是把 0.9.88 的修复推翻。
> 定向复位只作用在 A-like 分支。

### 5.3 一处过期注释（零风险，顺手改掉）

`TrailCorner.java:510-513` 在 `crossShapeExperiment` 分支里写着：

> 为什么对齐度用生产方法 `calculateDirectionAlignment`：……
> 不会出现「rank 说它最靠前、吸附判据说它不是」的两套判据打架。

而紧接着第 514 行调的 `crossShapeExperimentLength` 用的是 `crossShapeLeadingAlignment`
（`dest − previousDest`），**不是** `calculateDirectionAlignment`（`dest − 当前位置`）。
两者刻意不同，理由写在 `:661-669`。

**这段注释是错的，而且它已经骗过一次人**：决策会话 2026-11-09 据它判定「两套判据打架是缺陷 A」，
结论错误，上一轮已撤回。按 `CLAUDE.md` §8.5 标 `@stale` 并改写成指向 `:661-669` 的正确说明。
**只改注释，不改代码。**

### 5.4 守门探针 `VVelocityReset`（新增）

至少这些断言，每条都要能说清「抓什么 bug」：

| 编号 | 断言 | 抓什么 |
|---|---|---|
| VR-1 | A-like 分支：速度与位移**异号**时该轴 velocity 必须为 0 | 根治没生效 |
| VR-2 | A-like 分支：速度与位移**同号**时 velocity 必须**保留**（非 0） | 改成了无条件复位 → 破坏拖动连贯 |
| VR-3 | X / Y **各自独立**判断（构造 X 异号、Y 同号 → X 清零、Y 保留） | 用整体向量判号 → Enter 场景判错 |
| VR-4 | 四角时长在定向复位前后**逐位不变** | 顺手改了形状 |
| VR-5 | 实验**关闭**路径与单行短跳：`resetVelocity` 仍恒为 true | 推翻了 0.9.88 的修复 |
| VR-6 | `[xshape]` 的 `vx`/`vy` 取的是**复位之前**的值（构造非零速度 → 行里必须非零） | 取值点放错 → 整轮取证作废 |
| VR-7 | `diagLogging=false` 时 `[xshape]` 零输出 | 诊断变常驻噪音 |
| VR-8 | `[xshape]` 撞独立预算后只打一次汇总行 | 预算没生效 / 汇总重复刷 |

**变异测试（必做，REPORT §4 贴命令与输出）**：

| 变异 | 期望 |
|---|---|
| 把定向复位改成无条件 `reset()` | **VR-2 必红** |
| 把逐轴判断改成整体向量判号 | **VR-3 必红** |
| 把 `vx`/`vy` 取值挪到 `reset()` **之后** | **VR-6 必红** |
| 把实验关闭路径的 `resetVelocity` 改成条件式 | **VR-5 必红** |

每组变异后恢复，必须回到 `ALL PASS`。
改完必须**删 `build\v2-probe\classes` 全量重编译**（增量编译会复用旧字节码，`CLAUDE.md` 陷阱 4）。

---

## 6. 实机取证

### 6.1 给用户的动作序列（**照抄给用户，不要自己代做观感判断**）

前提：`diagLogging` **开**；`crossShapeExperiment` **开**；`animationLength` 保持 **0.1**（用户日常值，不要改）；
「常驻刷新」按用户平时的状态（**不许替用户改**）。

准备一个纯文本文件，**让第 2 行是空行**（这是复现的关键条件，见 §1.4）：

```
第1行：这里先打一些字用来积累向右的速度xxxxxxxxxxxxxxxxxxxx
（第2行留空）
```

动作（每组之间停 3 秒，便于切分）：

| 组 | 动作 | 要验证什么 |
|---|---|---|
| A | 在第 1 行**快速连打** 10 个字符，**最后一个字符打完立刻按 Enter**（别停顿） | §1.4 的主场景：残留速度最大时跨行 |
| B | 在第 1 行打 10 个字符，**停 2 秒**再按 Enter | 对照：速度已衰减，抖动应明显减轻 |
| C | 鼠标从第 1 行行尾**拖选**到第 5 行（连续拖动，别松手） | 对照：同向连续跳变，必须保持丝滑 |
| D | 按 ↓ 连按 10 次 | 对照：纯垂直，X 向无对抗 |
| E | 行首按 Backspace 合并到上一行 | 对照：反向跨行 |

**A 与 B 的差异就是本假设的全部要害。** 若 A 抖、B 不抖，假设成立。

### 6.2 执行会话要算的四个量

| 编号 | 数字 | 怎么算 |
|---|---|---|
| G-1 | 每次 Enter 的 jump，四角的 `vx` 与 `dx` **是否异号**（逐角列表） | `[xshape]` 的 `vx` / `dx` |
| G-2 | 上一次 jump 到这次 jump 的**间隔毫秒**，与异号角数量的关系 | `[xshape]` 的 `traceStamp()` 差值 |
| G-3 | A 组 vs B 组：异号角的**数量**与 `vx` **绝对值**对比 | 同上，按组切分 |
| G-4 | C 组（拖动）里异号角占比 | 预期**很低** —— 若很高，§1.4 对拖动的解释就错了 |

### 6.3 判定表（REPORT §1 必须说明落在哪一行）

| 观察 | 结论 | 下一步 |
|---|---|---|
| A 组多数 Enter jump 有 ≥1 个角 `vx` 与 `dx` **异号**，且 B 组显著减少 | **§1.4 坐实** | 做 §5.2 定向复位 |
| A 组与 B 组异号角数量**无差异** | 残留速度不是主因 | **停下**，REPORT 交回决策会话 |
| A / B 都没有异号角 | 假设**推翻** | **停下**，写清 `vx` 实测是多少 |
| C 组（拖动）异号角占比也很高 | 对拖动的解释错了，但不否定 A/B | 照做 §5.2，但在 REPORT §5 写明这条矛盾 |
| `vx` 全是 0 | 取值点放错（§2.2 硬约束 1） | 修取值点，重新取证 |

**不要替用户判定「抖动有没有了」。** 观感只能用户给。

---

## 7. 必跑命令

### 7.1 全量门禁 + D0（**不许并发跑两次**）

```bash
R="D:/deepseekwork/neovim-cursor-pr"
LOG=vrootfix-gate.log
git -C "$R" branch --show-current
git -C "$R" log -1 --oneline
pwsh -NoProfile -ExecutionPolicy Bypass -File "$R/tools/settings-probe/build-v-probes.ps1" -Repo "$R" > "$R/build/$LOG" 2>&1
G=$?; grep -E 'V-PROBES RESULT|FAIL|VVelocityReset|VDocCheck' "$R/build/$LOG"; printf 'GATE_EXIT=%s\n' "$G"
git -C "$R" diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java; printf 'D0_EXIT=%s\n' "$?"
```

> 共用 `build\v2-probe\classes`，并发跑会 `ClassNotFoundException` 假红（`CLAUDE.md` 陷阱 4）。
> 平台 jar 目录 `D:\deepseekwork\_idea-anim\idea-libs` 是脚本默认，**先不要带 `-Libs`**。
> 在 worktree 里跑**必须带 `-Repo <该 worktree 根>`**，否则编译的是主仓库代码 → 假绿。

### 7.2 探针计数（改完重量，三处文档要一致）

```bash
cd /d/deepseekwork/neovim-cursor-pr
printf 'V*.java  = %s\n' "$(ls tools/settings-probe/V*.java | wc -l)"
printf '*.java   = %s\n' "$(ls tools/settings-probe/*.java | wc -l)"
printf 'src java = %s\n' "$(find src/main/java -name '*.java' | wc -l)"
printf '注册探针 = %s\n' "$(sed -n '95,381p' tools/settings-probe/build-v-probes.ps1 \
  | grep -vE '^\s*#' | grep -oE "'V[A-Za-z0-9_]+'" | sort -u | wc -l)"
```

> 行号区间会随脚本增长而变，用之前先确认 `$mains` 的起止；`$informational`（现第 379 行）
> 里的三个名字已在 `$mains` 里，**必须 `sort -u`**，否则多算 3 个。
> 新增探针后 `VDocCheck` D-2 会红 —— 那是**契约变更非缺陷**，
> 照 `CLAUDE.md` §7.0-B 同步三份文档的数字并写明理由。

### 7.3 打包与安装

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\offline-build.ps1 `
  -Version 0.9.155-vdiag `
  -OutName neovide-cursor-0.9.155-vdiag.jar `
  -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar
```

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.155-vdiag -DryRun
```

安装前**必须**备份当前 jar（`0.9.154-dlag-sample`）与
`%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml`，路径写进 REPORT。
装完读 jar 内 `plugin.xml` 确认版本（**不要看文件名**，恒为 `jetbrains-neovide-cursor-0.9.8.jar`）。

> §5.2 做完后再打一个 `0.9.156-vfix` 交付验收；取证包与根治包**分开两次装**，
> 这样用户能分辨「抖动减轻」是不是根治带来的。

### 7.4 已装版本核对（装前 + 装后各一次）

```bash
unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
```

---

## 8. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | `[xshape]` 行尾多了 `vx` / `vy` / `reset`，已有字段顺序与含义一字未改 | 读日志样本 + diff |
| AC-2 | `vx` / `vy` 取自 `if (resetVelocity)` **之前** | VR-6 + 代码位置 |
| AC-3 | `[xshape]` 有独立预算，撞限只打一次汇总 | VR-8 |
| AC-4 | `diagLogging=false` 时 `[xshape]` 零输出，且额外开销只是一个 boolean 判断 | VR-7 + 读代码 |
| AC-5 | 五组动作（A~E）各有 `[xshape]` 证据表 | REPORT §4 |
| AC-6 | G-1 ~ G-4 四个量都算了；算不出的写「未验证」并说明缺什么 | REPORT §4 |
| AC-7 | 结论落在 §6.3 判定表的某一行，**且未替用户判定观感** | REPORT §1 |
| AC-8 | 定向复位：异号清零 | VR-1 |
| AC-9 | 同号**保留** | VR-2 |
| AC-10 | X / Y **逐轴独立**判断 | VR-3 |
| AC-11 | 四角时长在改动前后**逐位不变**（形状零改动） | VR-4 |
| AC-12 | 实验关闭路径与单行短跳的 `resetVelocity` 仍恒为 true | VR-5 |
| AC-13 | 四组变异测试都做了：改坏 → 对应断言红 → 恢复 `ALL PASS` | REPORT §4 |
| AC-14 | `A_LIKE_VELOCITY_RESET_THRESHOLD` 已标 `@stale` 并说明保留理由；`TrailCorner.java:510-513` 的过期注释已改写并指向 `:661-669` | 读代码 |
| AC-15 | 两个 jar 都已备份后安装，SHA 与备份路径写进 REPORT | REPORT §4 |
| AC-16 | 门禁 `ALL PASS`、`GATE_EXIT=0`、`D0_EXIT=0`；探针数三处文档一致 | §7.1 / §7.2 |
| AC-17 | 未改 §4 非目标里任何一项（尤其四档系数、20ms、形状参数） | `git diff` 逐文件核对 |

---

## 9. 禁止事项

1. 不改 §4 非目标里任何一项。
2. **不改成无条件速度复位** —— 会破坏用户明确认可的拖动丝滑（§5.2 已论证）。
3. **不动实验关闭路径 / 单行短跳的 `resetVelocity`**（0.9.88 的修复）。
4. 不改既有探针断言方向（新增可以）；新增探针不许写死「总数」类常数。
5. 不并发跑门禁；变异测试后必须删 classes 全量重编译。
6. 不吞退出码；不写未核实的数字；算不出写「未验证」。
7. 不 push、不建 PR、不删 worktree / 分支。
8. 装 jar 前必须备份 jar + 配置 XML。
9. **§6.3 判定表落在「推翻」或「无差异」那两行时立刻停下**，不许自己换假设继续改。
10. 不替用户判定观感、不替用户选形状方案、不替用户改 `alwaysHighFps` 或任何配置。
11. 不往 `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` 写 commit hash（D-3）。
12. 不静默吞异常；`catch` 必须回滚状态 + 打 warn；`build/` 下不新增一次性脚本。

---

## 10. 分支与版本

- 从当前 `main` 新建 worktree，分支名 `fix/velocity-root`。
- 取证包 `0.9.155-vdiag`；根治包 `0.9.156-vfix`。
- 本地提交，建议分三个：① `[xshape]` 三字段 + 独立预算；② 定向复位 + `VVelocityReset`；③ 注释订正与文档数字。
- **不 push。**

---

## 11. 报告要求

写到 `docs/sessions/2026-11-10-velocity-rootfix/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` §四 模板，并额外满足：

1. **§1 结论**：§6.3 判定表落在哪一行；T1~T4 各自达成与否。
2. **§2 根因**：写「残留速度方向」这条链路的证据，并**明确区分**
   「抖动 / 冲出去」（本轮治）与「固定时间后缘造成的纯滞后漂」（本轮不治，§1.5）。
3. **§3 改动清单**：逐文件「改了什么 + 为什么」。
4. **§4 证据**：门禁与 D0 原始输出、四组变异、五组动作的 `[xshape]` 表、G-1~G-4、
   两个 jar 的 SHA 与备份路径、探针计数。
5. **§5 未验证 / 遗留**，至少含：
   - §1.5 的纯滞后漂**未治**，需要用户给参考形状才能定形状方案；
   - 切窗口 Enter 卡顿（recovery / `FocusSnapState`）**未治**；
   - `[trail]` 仍只记 0 号角、默认每 15 帧；采样率可用 `-Dneovide.cursor.diag.sample=1` 调，
     但会刷 idea.log（U-L-8），本轮未用；
   - `fork/main` 与本地的分叉状况（用 `git rev-list --left-right --count fork/main...main`
     **实测后写，不要抄旧数字**），是否 push 待用户决定。
6. **§6 阻塞与偏离**：逐条写原因；没有就写「无」。
7. **§7 验收记录**：摆好「A~E 五组动作 × `0.9.155-vdiag` / `0.9.156-vfix`」的对照表，
   并把「**抖动**」与「**漂**」**分成两列**，各留 0–5 分给用户填。
   这两件事是两个根因，必须分开问，不能合成一个「好没好」。

---

## 12. 停止线

两种停法，都要写 REPORT：

- **提前停**：§6.3 落在「无差异」或「推翻」→ 停在 T2，不做 §5.2。
- **正常停**：AC-1~AC-17 全部达成、两个包都已安装、REPORT 写完 → 停止。

**不做**：形状方案、recovery/focus 修复、push。
等用户按 §11 第 7 条的表格**分别**验收「抖动」与「漂」，再定下一轮。
