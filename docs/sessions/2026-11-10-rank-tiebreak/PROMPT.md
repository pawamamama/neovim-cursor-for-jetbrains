# PROMPT · 2026-11-10 · rank 平局拆法根治（上下反）+ 删除焦点吸附 + 日志补齐

> **【2026-11-14 状态：已作废】**
> §1 的根因分析已被该轮自家日志与用户实机双重证伪（tiebreak 改动把方向改错）；
> 用户明确否定 tiebreak 改动，**不得重新执行**。
> 其中的「删焦点吸附」部分已由 0.9.160 完成（保留 `FOCUS_ACTIVE_FRAMES`）。
> §5.2 的删留清单仍可作为历史依据，但不再作为可执行任务。
> 文件保留，不删除。

> **【2026-11-10 晚修订】** §5.2「删除焦点修复」已按用户拍板「**只删吸附**」改写：
> 删块 A（吸附），**保留块 B（`FOCUS_ACTIVE_FRAMES` 强制活跃档）**。
> 受影响：§0.1 追加拍板、§2 的 T4、§5.2 全节、§7.2（6 组变异 → **7 组**）、
> §8.3（加分块核对命令）、AC-14 / AC-15a / AC-15b / AC-16 / AC-17、§9 REPORT 要求。
> 若你已按旧口径把块 B 删了，**恢复回来再继续**，并在 REPORT 里记一句。

> 状态：**已作废（见顶部 2026-11-14 标记）**
> 角色：执行会话。
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 自包含：本文件就是全部依据，引用处都给了文件 + 行号，不需要回翻对话。
> 模板：`docs/SESSION-PROTOCOL.md` §三 / §四

---

## 0. 本轮的来由

### 0.1 用户 2026-11-10 的两个 bug 报告 + 一个删除要求（逐字）

> **bug1**：「勾选纯平滑输入（半边拖尾开启关闭都有）他的单行斜度是最大然后我要是 在一串多行文本 一直从行末尾 一直按方向键（出现行拖尾效果）到上一行（仍然按着），拖尾方向不变但是上下反了（中文情况几乎90% 遇到中英文混杂的情况 比如 这是一个测试abc这是一个测试 从右到左（仍然是一直按着方向不能让拖尾消失）到c的时候就变正了）英文代码情况几乎是到上一行了有0点几秒的时间是反的随后直接正过来了」

> **方向澄清**：「按方向键是**左方向键** 就是 10 9 8 7 行 那样**反向 正向不受影响**」

> **bug2**：「拖尾和辉光绘制有概率吧和他（比如 测试| |是光标）中文相邻的字符我按空格有概率把这个文字的一半或者三分之一一起绘制了（英文没有这个问题），但是不明显 我才发现，但是bug复现率不高，触发最高的时候是idea进去第一次动键盘控制光标（动鼠标不变，因为不是动物理层面的）动编辑区卡那么一下……这个不算严重bug」

> **删除要求**：「焦点修复感觉**无效修复**，还引入了一些bug 就是之前说的切屏第一次回来改光标无动画那个**没什么用就删了**」

> **删除范围的追加拍板（2026-11-10 晚，逐字）**：「**只删吸附**」
> —— 用户另外补了一个现象：「我有概率有时候直接没有动画出来就是鼠标点击 第一次没有动画
> 这是引入新bug并且没有改善什么」。决策会话核对代码后确认该现象成立且是**确定性**的
> （不是概率），根因与处置写在 §5.2.0；`FOCUS_ACTIVE_FRAMES` 强制活跃档**保留**。

> **本轮范围（用户逐字）**：「这轮修正一下我希望**这轮一起改完 bug1 然后修复日志**」

### 0.2 「拖动」的定义被用户纠正了（**之前的理解是错的**）

决策会话此前把「拖动丝滑」理解为「鼠标拖选文本」。用户纠正：

> 「拖动不是在代码内部拖动是直接按住在最鼠标屏幕右边垂直向下 让光标自己跟随每行行末落下产生跨行不产生新空行的情况就是，其实在代码内拖动也不会有明显感知，相当于我在一行行首 按下左方向键回到上一行的行末但是不产生新行，或者少一行的情况」

所以「拖动」= 鼠标按在**屏幕最右侧**垂直向下拖，光标逐行落在**每行行末**。
这种跨行的几何是「行末 → 行末」：**x 位移小、y 位移一行**。

而 bug1 的「行首按左方向键 → 上一行行末」几何是「列 0 → 行末」：**x 位移 = 整行宽度（向右）、y 位移一行（向上）**。

**这两者的差别只在 x 位移大小。** 用户说前者丝滑、后者出 bug —— 本轮的根因必须能解释这个差别（§1.4 能）。

### 0.3 上一轮那份 PROMPT 降级（**不作废，但排在本轮之后**）

`docs/sessions/2026-11-10-velocity-rootfix/PROMPT.md`（**未执行**）提的根因是
「A-like 分支的残留速度复位判据复活了 0.9.88 已判错的那个判据」（`TrailCorner.java:528`）。

那仍然是一个**真实缺陷**，证据链完整，但本轮发现 rank 平局拆法（§1）是**更上游**的那个：

- 平局拆法决定四角**拿哪个时长**；残留速度只决定**起跑时的动能**。
- `SpringTrail.java:286-288`：动画中途 `dest` 一变就重跑 `assignRanks()` → 对齐度接近平局时
  **rank 会在相邻帧之间来回翻** → 四角时长来回换 → 这本身就是抖动。
  用户说的「反了**随后直接正过来**」就是 rank 在动画中途翻了一次。
- 所以先修 tiebreak。修完之后残留速度那条还要不要修，要看本轮的实机结果。

**处置**：在 `velocity-rootfix/PROMPT.md` 顶部加一行状态
`> 状态：暂挂 —— 根因优先级让位给 2026-11-10-rank-tiebreak（见其 §0.3）；未作废`。
**不要删那份文件，不要执行它的 §5.2。**

---

## 1. bug1 根因（已核实到行；哪些是推论已标注）

### 1.1 对齐度在纯轴向移动时**严格相等**（**已核实，而且有两处注释早就写了**）

`core/TrailCorner.java:259-268`

```java
public double calculateDirectionAlignment(double width, double height,
                                          double centerX, double centerY) {
    double dx = destX(centerX, width) - currentX;
    double dy = destY(centerY, height) - currentY;
    double len = Math.hypot(dx, dy);
    if (len == 0) { return 0; }
    return (dx / len) * relativeNormX + (dy / len) * relativeNormY;
}
```

`relativeNormX/Y` 是角点相对中心方向的单位向量（`TrailCorner.java:173-175`，四角对称）。
纯水平移动时 `dy ≈ 0` → 对齐度 ≈ `±relativeNormX` → **同侧上下两角完全相等**。

两处注释早就记录了这件事：

- `TrailCorner.java:287`：「纯轴向移动时同侧两角的对齐度**完全相等**」
- `SpringTrail.java:344-348` 的实测表：

```
打字 →（同行）  align -0.71/0.71/0.71/-0.71  ->  rank 0 2 2 0
删除 ←（同行）  align  0.71/-0.71/-0.71/0.71 ->  rank 2 0 0 2
下一行同列      align -0.71/-0.71/0.71/0.71  ->  rank 0 0 2 2
上一行同列      align  0.71/0.71/-0.71/-0.71 ->  rank 2 2 0 0
```

**注意这张表本身就证明了用户的「互为镜像」直觉**：镜像方向的四个对齐度**逐位取负**。

### 1.2 平局拆法只看索引，**不看运动方向**（**已核实，这就是 bug**）

`ui/SpringTrail.java:324-397` 的 `assignRanks()`：

```java
for (int i = 0; i < n; i++) { order[i] = i; }          // 固定 0,1,2,3
// 稳定插入排序：严格大于才交换 → 相等时保持输入顺序 = 索引升序
while (j >= 0 && alignment[order[j]] > alignment[key]) { ... }
for (int k = 0; k < n; k++) {
    corners[order[k]].jump(width, height, centerX, centerY, k);
}
```

→ **平局时永远按角点索引（TL/TR/BR/BL）升序拆。**

而同一份注释的第 366 行把这件事写成**优点**：

> 【为什么 tiebreak 用索引而不是别的】四家上游都用索引，
> 它保证「同样的输入永远得到同样的 rank」（确定性），
> 且 **tiebreak 方向恒定 → 斜度方向稳定**（不会这帧往左斜下帧往右斜）。

**「方向恒定」就是缺陷本身**：斜度的上下拆法**不随运动方向翻转**。
正向（10 → 11 → 12 行）碰巧是对的，镜像方向（10 → 9 → 8 → 7）必然反。

这与用户逐字报告一一对应：「拖尾方向不变但是**上下反了**」「**反向**，正向不受影响」。

> ⚠️ **确定性必须保住**：注释说的「同样的输入永远得到同样的 rank」是对的要求，
> 不能为了修方向而引入随机或依赖历史的拆法。§5.1 的改法仍是纯函数、仍然确定。

### 1.3 为什么中文 90%、英文只反 0.几秒（**推论，§6 取证**）

`dy` 不是严格 0 —— 它是 `destY − currentY`，而 `currentY` 是角点**当前实际位置**，
动画中途不等于目标，所以总有一点残余。于是：

| 情况 | `|dy| / |dx|` | 对齐度 | 结果 |
|---|---|---|---|
| 中文（全宽，行内按键 `dx` 大） | 最小 | 上下两角差异小到**被浮点吃掉或排不出序** | 完全靠 tiebreak → 稳定反着（≈90%） |
| 走到 `abc` 的 `c`（宽度变窄） | 变大 | 差异够排序分出胜负 | **当场变正**（用户原话） |
| 英文代码（窄） | 一开始就较大 | 很快分出胜负 | 只反 0.几秒就正过来 |

**这条推论解释了用户自发提到的三个边界条件**（中文 90% / 到 c 变正 / 英文 0.几秒），
这是强证据 —— 但仍是推论，§6 必须用日志坐实。

### 1.4 它同时解释了「拖动丝滑」（**§0.2 的新定义下**）

沿屏幕最右侧向下拖 = 行末 → 行末 = **x 位移小、y 位移一行** → `|dy|/|dx|` **大**
→ 上下两角对齐度差异明显 → 排序正常分档 → **不依赖 tiebreak** → 丝滑。

行首按左键 = 列 0 → 行末 = **x 位移 = 整行宽**、y 一行 → `|dy|/|dx|` **极小**
→ 落进平局区 → 吃 tiebreak → 上下反。

**同一条机制解释了「哪种跨行丝滑、哪种出 bug」，而且不需要形状系数参与。**

### 1.5 与「纯平滑输入」的关系（**本轮要查实**）

用户说 bug1 出现在**勾选「纯平滑输入」**时，且「半边拖尾开启关闭都有」。
`assignRanks()` 对所有分支都生效（它在 jump 之前跑），所以本假设与这个开关无关 ——
但「纯平滑输入」可能改变 `shortAnimationLength` / 梯度，从而改变**可见度**。

**§5.0 第 1 步**：先用 `grep` 定位「纯平滑输入」对应的字段名（中文标签找控件，再找字段），
在 REPORT §4 写明它是哪个 State 字段、落在哪条分支、是否影响 `assignRanks()` 的输入。
**如果它确实不影响 `assignRanks()`，就在 REPORT 里写明「它只改变可见度，不是触发条件」。**

---

## 2. 目标

| # | 目标 | 验收锚点 |
|---|---|---|
| **T1** | 日志补齐：把判定 rank 所需的量打出来（§4.1），并给 `[xshape]` 独立预算 | AC-1 ~ AC-5 |
| **T2** | 实机坐实或推翻 §1.2 / §1.3 | AC-6 ~ AC-8 |
| **T3** | 若坐实 → 把 tiebreak 改成**方向相关**的确定性拆法（§5.1），守门探针 + 变异 | AC-9 ~ AC-14 |
| **T4** | 按用户要求删除焦点修复的**吸附**那一块（§5.2，**强制活跃档保留**），探针按「改方向不删断言」分三类处理 | AC-15a / AC-15b / AC-16 / AC-17 |
| **T5** | 打包安装，交用户验收 | AC-18 |

> T3 依赖 T2。**T2 推翻就停在 T2**，写 REPORT 交回决策会话，不要自己换假设。
> **T4 与 T1~T3 相互独立**，即使 T2 推翻，T4 也要做完（用户已明确要求删）。

---

## 3. 非目标（明确不做）

1. **不做 bug2**（中文相邻字符被绘制一半 / 辉光溢出）。用户自己说「不算严重」。
   只在 REPORT §5 记录，并写清它与 bug1 **不是**同一根因（它在绘制层，bug1 在 rank 层）。
2. **不改四档系数** `{1.0, 0.72, 0.42, 0.22}`、不改 `A_LIKE_LEADING_ANIMATION_LENGTH`（20ms）、
   不改 `animationLength` / `shortAnimationLength` / `trailSize` / `slopeTicks` 的默认值。
   形状决策要用户给参考形状，**本轮没有**。
3. **不做 `velocity-rootfix` 的 §5.2 定向速度复位**（已降级，见 §0.3）。
   `TrailCorner.java:528` 的 `A_LIKE_VELOCITY_RESET_THRESHOLD` **本轮一个字不改**。
4. 不改 `deriveTrailFactors`、不改 `crossShapeExperiment` / `leadingSnap` 的开关语义。
5. 不改帧率 / `targetFps` / `MAX_DT` / `IDLE_DELAY_MS` / `ACTIVE_DELAY_MS` / A1 精确等待 / recovery 分支。
6. 不加 `[corners]` 逐帧四角通道；不改 `[trail]` 的采样率
   （它是系统属性 `neovide.cursor.diag.sample`，默认 15；`[trail]` 走 `emit()` 会刷 idea.log，违反 U-L-8）。
7. 不碰 `core/NeovideConfig.java`（D0 零 diff）。
8. 不加任何 UI 控件 / State 字段（真要加必须先问用户）。
9. 不 push、不建 PR、不删 worktree、不动 `docs/archive/`。
10. **不删任何探针文件**（T4 删功能时也不删 `VFocusSnap.java`，见 §5.2）。

---

## 4. 允许改的文件

```
ui/SpringTrail.java          §5.1 tiebreak 改法 + §4.1 诊断
core/TrailCorner.java        §4.1 诊断字段（dirAlign 现在拿得到了）
ui/CursorDiag.java           §4.1 字段 + [xshape] 独立预算
ui/CaretAnimator.java        §5.2 只删焦点吸附（块 A）；强制活跃档（块 B）保留
ui/settings/AnimationPreview.java   §5.2 删焦点修复的预览侧消费点
tools/settings-probe/        新增 VRankTiebreak；VFocusSnap 改断言方向（§5.2）；注册新探针
tools/settings-probe/build-v-probes.ps1
CLAUDE.md / START-HERE.md / docs/NEXT-STEPS.md   仅在探针数变化时改那三行契约数字
docs/sessions/2026-11-10-velocity-rootfix/PROMPT.md   只加 §0.3 那一行「暂挂」状态
docs/sessions/2026-11-10-rank-tiebreak/REPORT.md      新建
```

**禁区**：`core/NeovideConfig.java`、`core/DampedSpring.java`、`settings/**`、
`ui/settings/NeovideCursorConfigurable.java`、`ui/RenderScheduler.java`、`docs/archive/**`。

> ⚠️ `CLAUDE.md` §二 那三行格式被 `VDocCheck` D-1/D-2/D-3 守着
> （`版本 v<x.y.z>` / `探针 <N> 个 V*` / 不得出现 7~40 位十六进制串）。
> 改数字可以，**改格式会当场红**；**不许往这三份文档写 commit hash**。

### 4.1 日志要补什么（**先做这个，它是 T2 的前提**）

现在 `[xshape]` 的 `dirAlign` 恒为 `-`。`TrailCorner.java:517-518` 的注释写明原因：

> dirAlign 在 TrailCorner 里拿不到（它由 SpringTrail.assignRanks 计算，本轮不许改 SpringTrail），输出 "-"

**本轮允许改 `SpringTrail`，所以这个限制解除了。** 要补：

| 字段 | 含义 | 从哪取 | 为什么必须有 |
|---|---|---|---|
| `dirAlign` | 该角的 `calculateDirectionAlignment` 实际值 | `assignRanks()` 里的 `alignment[i]`，透传给 `jump()` | **判定平局的唯一依据** |
| `tie` | 本次排序里，与该角对齐度**相等**的角数量（`0` = 无平局） | `assignRanks()` 内比较 | 直接给出「是否吃了 tiebreak」 |
| `dxpx` / `dypx` | 该角 `destX − currentX` / `destY − currentY`（**像素**，未归一化） | `calculateDirectionAlignment` 里已算出的 `dx` / `dy` | 算 §1.3 的 `|dy|/|dx|` 比 |
| `branch` | `short` / `alike` / `legacy` | `jump()` 里已经分好的分支 | 见下方硬约束 6 |

**硬约束**：

1. **不新增任何对齐度计算** —— `alignment[i]` 在 `assignRanks()` 里已经算好，透传即可。
   新增一次计算会破坏「非快速路径帧 `getOffset()` 恰好 1 次」的调用次数契约（`DL-3` 守着）。
2. `dxpx` / `dypx` 必须是 `calculateDirectionAlignment` **内部已有**的那两个值，
   不许在外面再算一遍（两次算法可能漂移 → 陷阱 3）。
   做法：让它把 `dx`/`dy` 暂存成字段，或返回时一并带出，**不改它的返回语义**。
3. 字段**追加在 `[xshape]` 行尾**，已有字段顺序与含义一字不改（上一轮的分析脚本还要能用）。
4. `diagLogging=false` 时额外开销必须是**一个 boolean 判断**，不许先拼字符串再判断。
5. `[xshape]` 现在**没有任何上限**（`CursorDiag.java:1455` 直接 `writeFileAndReport`）。
   照 `TRAIL_BUDGETS` 那套 `computeIfAbsent` 给它按 animator 建预算，`XSHAPE_MAX_LINES = 5000`，
   撞限时**只打一次**汇总行（和 `[trail]` 的 `capLogged` 一致）。
   > 这同时修掉上一轮 REPORT §12 第 3、4 项：总闸 `TOTAL_MAX_LINES = 200_000` 被单通道吃光 → `[evt]` 被掐断。
6. **`[xshape]` 现在只在 A-like 跨行分支打**（`TrailCorner.java:499` 的 `else if (crossShapeExperiment)`）。
   bug1 发生在**行内连按**（§1.3 的「到 c 变正」是行内现象），走的是**短跳分支**。
   → **必须让短跳分支与旧三档分支也打 `[xshape]`**，否则本轮取不到证据。
   用 `branch` 字段区分，**不要为此改任何判据**。

---

## 5. 改法

### 5.0 顺序（**严格按这个顺序，不要并行**）

1. 先 `grep` 定位「纯平滑输入」是哪个 State 字段、哪条分支（§1.5），结论写 REPORT §4。
2. 做 §4.1 的日志补齐（**只加诊断，零行为改动**）。跑门禁 + D0 必须 `ALL PASS`。
3. 打包安装 `0.9.157-rankdiag`（**先备份 jar + 配置 XML**），让用户做 §6.1。
4. 按 §6.3 判定。**推翻就停**（但第 6 步仍要做）。
5. 坐实 → 做 §5.1 的 tiebreak 改法 + 探针 + 变异。
6. 做 §5.2 删焦点修复（**与 4/5 独立，即使第 4 步推翻也要做**）。
7. 打包安装 `0.9.158-rankfix`，交用户验收。

### 5.1 tiebreak 改成方向相关（根治）

**要满足的三条，缺一条都不算修好**：

| # | 要求 | 为什么 |
|---|---|---|
| R1 | 斜度的上下拆法**随运动方向翻转**：镜像输入（对齐度逐位取负）必须给出**镜像的** rank 排列 | bug1 的直接修复 |
| R2 | **仍然是确定性纯函数**：同样输入永远同样 rank，不依赖历史、不随机 | `SpringTrail.java:362-368` 的要求，必须保住；也防「这帧往左斜下帧往右斜」 |
| R3 | 四档**仍然互不相同**（0/1/2/3），不许退回 rank 塌缩 | 0.9.77 修的就是塌缩，不能倒退 |

**建议改法（执行会话可以换等价实现，但必须满足 R1~R3 并在 REPORT §3 说明）**：
平局时不用索引，而用**该角在「运动方向的垂直分量」上的投影**作为次级键 ——
即把 `dy`（或与主运动轴垂直的那个分量）的符号纳入拆法。
这样运动方向一翻，次级键跟着翻，R1 成立；它只依赖本次的 `dx`/`dy`/`relativeNorm`，R2 成立；
次级键仍能把相等的两角分开，R3 成立。

**必须处理的退化情况**（在代码注释里逐条写明，并由探针守）：

- `dx == 0 && dy == 0` → 没有方向，退回索引顺序（保持确定性）。
- 次级键也相等（两角在垂直分量上也打平）→ 退回索引顺序，**并在注释里说明这是最后兜底**。
- 浮点：**不要用 `==` 判相等**。用一个显式的 epsilon（建议 `1e-9`，写成命名常量 + 注释说明来源），
  因为 §1.3 的中文场景正是「差异小到被浮点吃掉」—— 用 `==` 会漏掉那些「几乎相等」的情况，
  而那恰恰是 bug 的高发区。

> **不要**改 `calculateDirectionAlignment` 的返回语义、**不要**改 `relativeNormX/Y` 的定义、
> **不要**动 `crossShapeLeadingAlignment`（它是刻意用 `dest − previousDest` 的另一个量，
> 理由在 `TrailCorner.java:661-669`；上一轮「两套判据打架是缺陷」已撤回，不要去修它）。

### 5.2 删除焦点修复（用户已明确要求 · **只删吸附，保留强制活跃档**）

> **【2026-11-10 用户拍板】只删吸附。** 原话：「只删吸附」。
> `FocusSnapState` 其实绑了**两个互不相干的功能**，本节只删第一个。
> 决策会话已核对代码确认这个拆分成立，执行会话不要再合回去全删。

#### 5.2.0 两块是什么、为什么只删一块

| 块 | 做什么 | 处置 | 理由 |
|---|---|---|---|
| **A · 吸附** | 焦点回来后第一帧若目标变化就**直接归位、不播动画** | **删** | 见下 |
| **B · 强制活跃档** | 焦点回来后前 `FOCUS_ACTIVE_FRAMES=120` 帧强制走活跃档 | **保留，一行都不要动** | 见下 |

**块 A 为什么删（用户判定「无效修复 + 引入新 bug」，已核实成立）**：

`focusGained` 与 caret 移动在**同一个 EDT 事件链**里，所以「鼠标点击让编辑器获得焦点」
的那一下，`shouldSnap` 的两个条件（`targetDiffers && pending`）**必然同时成立**
→ 那一下必然无动画。**这不是概率问题**，概率只落在「点击前焦点在不在编辑区」上：

| 点击时编辑器状态 | 结果 |
|---|---|
| 已有焦点（连续在编辑区点） | 正常播动画 |
| 没有焦点（从项目树 / 搜索框 / 终端 / 别的窗口点回来） | **必然无动画** |

而它本想拦的「平台恢复光标」反而没拦住 —— 0.9.147 为了不吃掉用户的第一次按键，
已经把窗口缩成**只对 `focusGained` 那一帧有效**（理由写在 `CaretAnimator.java:658-662`
自己的注释里）。**想拦的拦不住，不想拦的全拦住了。**

**块 B 为什么留**：它治的是**另一个症状** —— 切回来时调度可能停在空闲档
（`delayMs=120`），而物理步长固定 8.33ms → 墙钟慢 2.6~11 倍，表现为
「回来后动画变慢、几秒才准」。**与「有没有动画」无关，用户没抱怨它。**

#### 5.2.1 逐项删留清单

行号会漂，**自己 `grep` 确认再动手**（`§8.3` 给了命令）。

**删（块 A）**：

```
CaretAnimator.java
  字段 pending、lostSinceSnap
  onFocusLost()   里的 lostSinceSnap = true
  onFocusGained() 里的 if (lostSinceSnap) { pending = true; lostSinceSnap = false; }
  shouldSnap(boolean) 整个方法（:651 附近）
  endFrame()      里的 pending = false
  探针观察口 snapPending()、lostSinceSnapForProbe()
  调用点 :2809   boolean snapThisTrail = focusSnap.shouldSnap(targetDiffers)
  以及 :2536 / :2807 一带依赖它的分支与注释

AnimationPreview.java
  windowFocusListener 里属于「归位」的那部分消费点
```

**留（块 B，一行都不要动）**：

```
CaretAnimator.java
  FOCUS_ACTIVE_FRAMES = 120、字段 activeFramesLeft
  wantsActiveTier()、activeFramesLeftForProbe()
  onFocusLost()   里的 activeFramesLeft = 0
  onFocusGained() 里的 activeFramesLeft = FOCUS_ACTIVE_FRAMES
  endFrame()      里的 if (activeFramesLeft > 0) activeFramesLeft--
  调度判据 :1848  if (active || focusSnap.wantsActiveTier())
  focusListener 本身（:690 定义 / :1132-1141 挂载 / :3685 卸载）
  FocusSnapState 这个类（只是瘦下来，不删类）
```

> ⚠️ **最容易误删的是 `focusListener` 本身。** 块 B 靠它拿 `focusGained`，
> 删了监听器等于把块 B 一起废掉 —— 而那会把「切回来动画变慢」换回来。

**`FocusSnapState` 的类注释**要改写：把讲「归位」的那几段标
`@stale 2026-11-10 用户判定无效修复，吸附已删`，并说明这个类现在只剩强制活跃档。
（`CLAUDE.md` §8.5：不要直接删掉历史理由，标 `@stale` 保留。）

#### 5.2.2 其余位置

| 位置 | 命中数 | 处置 |
|---|---|---|
| `tools/settings-probe/VFocusSnap.java` | **32 个 `check(`** | **分三类去向，不删文件**（见 §5.2.3） |
| `tools/settings-probe/build-v-probes.ps1` | 注册项 | 保留注册（探针还在跑） |
| 引入提交 | `ac66ff6 feat(cursor): 焦点回来后首次目标变化直接归位` | 可用它定位完整改动面 |

#### 5.2.3 探针怎么处理 —— 照 `leadingSnap` 2026-11-01 回退的先例，不要自己发明做法

`CLAUDE.md` §7.1 记录了那次回退的标准动作，本轮照抄：

1. **不删 `VFocusSnap.java`**（纪律二.6：改方向不删断言）。
2. **32 条要分三类去向，不是两类** —— 因为块 B 保留了：

   | 类 | 这条断言在测什么 | 怎么处置 |
   |---|---|---|
   | ① | 吸附行为（「焦点回来后首次目标变化直接归位」） | **改成反向**：断言该行为**已不存在**（吸附符号剥注释后**零消费点**，参照 `VLeadingSnap` 的 `L-22` 写法） |
   | ② | 强制活跃档（`FOCUS_ACTIVE_FRAMES` / `wantsActiveTier` / `activeFramesLeft`） | **原方向保持不动，一个字都不改** |
   | ③ | 其余（状态机通用行为、不区分 A/B 的） | 保留 |

3. 每一条**①类**改方向的断言旁边写清
   `契约变更（功能回退，用户 2026-11-10 判定「无效修复且引入 bug」），非缺陷`。
   ②类不写（它没变）。
4. 逐条去向写进 REPORT §3 的表格，**表格要能看出每条属于 ①/②/③ 哪一类**。

**变异测试（两组，都要做）**：

| 变异 | 期望 |
|---|---|
| 把删掉的**吸附**逻辑临时加回来 | ①类反向后的断言必须**变红** |
| 把 `:1848` 的 `\|\| focusSnap.wantsActiveTier()` 去掉（**块 B 的防误删**） | ②类断言必须**变红** |

每组变异后恢复，必须回到 `ALL PASS`。
（第一组不做，就无法证明「防复活」的断言真的有效。）

> ⚠️ **第二组如果一条都不红**，说明块 B 根本没有守门断言 —— 那就在 `VFocusSnap`
> 里**补一条**，并在 REPORT 里明确说明这条是本轮补的、补它的理由是什么。
> 块 B 现在成了「保留但无人守」的状态，下一次有人删焦点修复时会连它一起删掉。

> ⚠️ 用户说焦点修复「还引入了一些 bug」，**只指名了一个**：
> 「鼠标点击第一次没有动画」—— 已归因到**块 A**（§5.2.0），删块 A 即治。
> **其余的没有指名，不要猜、不要顺手修别的东西。** 删除本身就是用户要的动作；
> 如果删完发现还有残留的相关缺陷，写进 REPORT §5 交回决策会话。
>
> **删完要自己验这一条**：在 IDEA 里把焦点移到项目树 / 终端，再**用鼠标点回编辑区**，
> 那一下必须有拖尾动画。这是块 A 的验收现场，`§6` 的六组动作里没有它，**补做**。

---

## 6. 实机取证

### 6.1 给用户的动作序列（**照抄给用户，不要代做观感判断**）

前提：`diagLogging` **开**；**勾选「纯平滑输入」**（用户报 bug1 的配置）；
单行斜度（`slopeTicks`）保持**最大**；其余参数保持用户当前值 —— **一个都不许替用户改**
（含 `alwaysHighFps`、`leadingSnap`、`crossShapeExperiment`）。

准备一个多行纯文本文件，**至少 12 行**，其中：
- 第 10 行：纯中文长句，例如 `这是一个测试这是一个测试这是一个测试`
- 第 11 行：中英混杂，例如 `这是一个测试abc这是一个测试`
- 第 12 行：纯英文代码风格，例如 `public void testMethodName(String argument) {`

| 组 | 动作 | 验证什么 |
|---|---|---|
| **A** | 光标放第 10 行**行末**，**按住左方向键不放**，一路走到第 7 行（跨 3 次行，中途不松手） | bug1 主场景：**反向**跨行 |
| **B** | 光标放第 7 行**行首**，**按住右方向键不放**，一路走到第 10 行 | **正向**对照 —— 用户说正向不受影响 |
| **C** | 在第 11 行（中英混杂）**按住左方向键**从行末走到行首，**不松手** | 「到 c 的时候变正」那一刻的对齐度与 `tie` |
| **D** | 在第 12 行（纯英文）**按住左方向键**走完整行 | 英文只反 0.几秒的对照 |
| **E** | 鼠标按在**屏幕最右侧**，垂直向下拖 3 行（光标逐行落行末，不产生新行） | §0.2 用户说「丝滑」的那个场景，**必须不被改坏** |
| **F** | 第 10 行行末按 **Enter** 换行 | 镜像场景（向下+向左），顺带复核 |

每组之间停 3 秒，便于切分。

### 6.2 执行会话要算的量

| 编号 | 数字 | 怎么算 |
|---|---|---|
| G-1 | 每次 jump 四角的 `dirAlign` 与 `tie`：**有多少次出现平局**（`tie > 0`） | `[xshape]` 新字段 |
| G-2 | A 组（反向） vs B 组（正向）：平局次数、以及**平局时 rank 排列是否互为镜像** | 同上。R1 的核心验证 |
| G-3 | 每次 jump 的 `|dypx| / |dxpx|` 比值，按**中文 / 混杂 / 英文**分三组 | `dxpx` / `dypx` |
| G-4 | C 组里「变正」那一刻前后两次 jump 的 `dirAlign` 与 `tie` 对比 | 直接验证 §1.3 |
| G-5 | E 组（屏幕右侧下拖）的平局占比 | 预期**低** —— 若也高，§1.4 对「丝滑」的解释就错了 |

### 6.3 判定表（REPORT §1 必须说明落在哪一行）

| 观察 | 结论 | 下一步 |
|---|---|---|
| A 组多数 jump 有平局（`tie > 0`），且 A/B 两组平局时 rank 排列**不**互为镜像 | **§1.2 坐实** | 做 §5.1 |
| A 组几乎没有平局 | 平局不是主因 | **停下**，REPORT 交回决策会话 |
| A/B 两组平局时 rank 排列**已经**互为镜像 | tiebreak 不是上下反的原因 | **停下**，写清实测排列 |
| G-3 显示中文组 `|dypx|/|dxpx|` 明显最小，且 C 组在「变正」处比值跃升 | **§1.3 坐实** | 在 REPORT §2 写进因果链 |
| E 组平局占比也很高 | §1.4 对「丝滑」的解释错了 | 照做 §5.1，但在 REPORT §5 写明这条矛盾 |
| `dirAlign` 全是 `-` 或 `tie` 全是 0 | 字段没接通 / 短跳分支没打（§4.1 硬约束 6） | 修日志，重新取证 |

**不要替用户判定「上下正了没有」。** 观感只能用户给。

---

## 7. 守门探针

### 7.1 `VRankTiebreak`（新增）

| 编号 | 断言 | 抓什么 bug |
|---|---|---|
| RT-1 | 构造纯水平**向右**对齐度 → 记下 rank 排列；构造其**逐位取负**（向左）→ rank 排列必须是**镜像** | R1，bug1 的直接守门 |
| RT-2 | 纯垂直**向下** vs **向上**，同样要求镜像 | R1 的另一个轴 |
| RT-3 | 同一输入连调 100 次，rank 排列**逐次相同** | R2 确定性 |
| RT-4 | 先跑一次斜跳再跑一次纯水平，rank 排列与**单独**跑纯水平**相同** | 防「依赖历史」（`idxScratch` 复用那个坑，`SpringTrail.java:369-381` 记过） |
| RT-5 | 任何输入下 rank 都是 `{0,1,2,3}` 的排列（**互不相同**） | R3，防 rank 塌缩倒退 |
| RT-6 | `dx == 0 && dy == 0` → 退回索引顺序，且不抛异常 | 退化情况 |
| RT-7 | 「几乎相等」（差值 < epsilon）也要走平局拆法，不是只有严格 `==` | §1.3 的中文场景正是这种 |
| RT-8 | `[xshape]` 的 `dirAlign` / `tie` 与 `assignRanks()` 内部实际值**逐位一致** | 日志骗人（陷阱 4 的假通过） |
| RT-9 | 短跳分支与旧三档分支也产出 `[xshape]` 行，`branch` 字段正确 | §4.1 硬约束 6 |
| RT-10 | 本轮改动**不新增**对齐度计算次数 | 破坏调用次数契约（`DL-3`） |

### 7.2 变异测试（**必做，REPORT §4 贴命令与输出**）

| 变异 | 期望 |
|---|---|
| tiebreak 改回索引顺序 | **RT-1 / RT-2 必红** |
| 次级键改成随机 / 依赖上一次结果 | **RT-3 或 RT-4 必红** |
| 把排序改回「比自己小的有几个」计数（0.9.77 之前的写法） | **RT-5 必红** |
| 平局判定用 `==` 代替 epsilon | **RT-7 必红** |
| 把删掉的焦点**吸附**逻辑加回来 | **`VFocusSnap` ①类反向后的断言必红** |
| 去掉 `:1848` 的 `\|\| focusSnap.wantsActiveTier()`（块 B 防误删） | **`VFocusSnap` ②类断言必红**（若一条都不红 → 补断言，见 §5.2.3） |
| `[xshape]` 的 `dirAlign` 打成常量 | **RT-8 必红** |

每组变异后恢复，必须回到 `ALL PASS`。
**每次变异后必须删 `build\v2-probe\classes` 全量重编译** —— 增量编译会复用旧字节码，
变异测试会假绿（`CLAUDE.md` 陷阱 4）。

---

## 8. 必跑命令

### 8.1 全量门禁 + D0（**不许并发跑两次**）

```bash
R="D:/deepseekwork/neovim-cursor-pr"
LOG=rank-tiebreak-gate.log
git -C "$R" branch --show-current
git -C "$R" log -1 --oneline
pwsh -NoProfile -ExecutionPolicy Bypass -File "$R/tools/settings-probe/build-v-probes.ps1" -Repo "$R" > "$R/build/$LOG" 2>&1
G=$?; grep -E 'V-PROBES RESULT|FAIL|VRankTiebreak|VFocusSnap|VDocCheck' "$R/build/$LOG"; printf 'GATE_EXIT=%s\n' "$G"
git -C "$R" diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java; printf 'D0_EXIT=%s\n' "$?"
```

> 共用 `build\v2-probe\classes`，并发跑会 `ClassNotFoundException` 假红（陷阱 4）。
> 在 worktree 里跑**必须带 `-Repo <该 worktree 根>`**，否则编译的是主仓库代码 → 假绿。
> 平台 jar 目录 `D:\deepseekwork\_idea-anim\idea-libs` 是脚本默认，**先不要带 `-Libs`**。

### 8.2 定位「纯平滑输入」（§1.5 / §5.0 第 1 步）

```bash
cd /d/deepseekwork/neovim-cursor-pr
grep -rn "纯平滑" src/main/java/ | head
grep -rn "typingSmoothness" src/main/java/ | head -20
```

### 8.3 焦点修复的完整改动面（§5.2）

```bash
cd /d/deepseekwork/neovim-cursor-pr
grep -rnE "FocusSnap|focusSnap" src/main/java/ | sed 's/:.*//' | sort | uniq -c
git show ac66ff6 --stat --oneline
grep -c "check(" tools/settings-probe/VFocusSnap.java
```

**分块核对（§5.2 只删块 A，所以要分开数）**：

```bash
cd /d/deepseekwork/neovim-cursor-pr
# 块 A（吸附）—— 改完必须为 0
grep -rnE "shouldSnap|snapPending|lostSinceSnap|snapThisTrail" src/main/java/
# 块 B（强制活跃档）—— 改完必须仍有命中，且含 CaretAnimator 的调度判据那一行
grep -rnE "FOCUS_ACTIVE_FRAMES|wantsActiveTier|activeFramesLeft" src/main/java/
```

### 8.4 探针计数（改完重量，三处文档要一致）

```bash
cd /d/deepseekwork/neovim-cursor-pr
printf 'V*.java  = %s\n' "$(ls tools/settings-probe/V*.java | wc -l)"
printf '*.java   = %s\n' "$(ls tools/settings-probe/*.java | wc -l)"
printf 'src java = %s\n' "$(find src/main/java -name '*.java' | wc -l)"
printf '注册探针 = %s\n' "$(sed -n '95,381p' tools/settings-probe/build-v-probes.ps1 \
  | grep -vE '^\s*#' | grep -oE "'V[A-Za-z0-9_]+'" | sort -u | wc -l)"
```

> 行号区间会随脚本增长而变，用之前先确认 `$mains` 的起止行；
> `$informational`（现第 379 行）里的三个名字已在 `$mains` 里，**必须 `sort -u`**，否则多算 3 个。
> 新增探针后 `VDocCheck` D-2 会红 —— **契约变更非缺陷**，照 `CLAUDE.md` §7.0-B 同步三份文档并写明理由。

### 8.5 打包与安装

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\offline-build.ps1 `
  -Version 0.9.157-rankdiag `
  -OutName neovide-cursor-0.9.157-rankdiag.jar `
  -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar
```

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\install.ps1 -Version 0.9.157-rankdiag -DryRun
```

安装前**必须**备份当前 jar 与
`%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml`，路径写进 REPORT。
装完读 jar 内 `plugin.xml` 确认版本（**不要看文件名**，恒为 `jetbrains-neovide-cursor-0.9.8.jar`）。

> 取证包 `0.9.157-rankdiag` 与修复包 `0.9.158-rankfix` **分开两次装**，
> 这样用户能分辨「上下正了」是不是修复带来的。

### 8.6 已装版本核对（装前 + 装后各一次）

```bash
unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
```

---

## 9. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | `[xshape]` 新增 `dirAlign`（真值，不再是 `-`）/ `tie` / `dxpx` / `dypx` / `branch` | 读日志样本 |
| AC-2 | 短跳与旧三档分支也产出 `[xshape]`，`branch` 字段正确 | RT-9 |
| AC-3 | 新字段**不新增**任何对齐度计算 | RT-10 |
| AC-4 | `[xshape]` 有独立预算，撞限只打一次汇总 | 读代码 + 探针 |
| AC-5 | `diagLogging=false` 时 `[xshape]` 零输出，额外开销只是一个 boolean 判断 | 探针 + 读代码 |
| AC-6 | A~F 六组动作各有 `[xshape]` 证据表 | REPORT §4 |
| AC-7 | G-1 ~ G-5 都算了；算不出写「未验证」并说明缺什么 | REPORT §4 |
| AC-8 | 结论落在 §6.3 判定表的某一行，**未替用户判定观感** | REPORT §1 |
| AC-9 | 镜像输入给出镜像 rank 排列（R1） | RT-1 / RT-2 |
| AC-10 | 确定性保住（R2），且不依赖历史 | RT-3 / RT-4 |
| AC-11 | 四档仍互不相同（R3），未退回 rank 塌缩 | RT-5 |
| AC-12 | 退化情况（零位移、次级键也平）有明确兜底且有注释 | RT-6 + 读代码 |
| AC-13 | 平局判定用显式 epsilon 命名常量，不是 `==` | RT-7 + 读代码 |
| AC-14 | **七组**变异测试都做了：改坏 → 对应断言红 → 恢复 `ALL PASS` | REPORT §4 |
| **AC-15a** | **块 A（吸附）行为层零消费点**：`grep -rnE "shouldSnap\|snapPending\|lostSinceSnap\|snapThisTrail" src/main/java/` 剥注释后为 **0** | §8.3 + 探针 |
| **AC-15b** | **块 B（强制活跃档）仍在且仍被调度读取**：`wantsActiveTier()` 存在，且 `CaretAnimator` 调度判据里仍调用它（**贴出命中行**）；`focusListener` 的定义/挂载/卸载三处都还在 | §8.3 + 读代码 |
| AC-16 | `VFocusSnap.java` **未删**，32 条出**三类去向表**（①反向 / ②原方向不动 / ③保留），①类逐条写明「契约变更非缺陷」 | 读探针源码 + REPORT §3 |
| AC-17 | **两组**焦点变异都做了：①「加回吸附 → ①类断言红」②「去掉 `wantsActiveTier()` 调用 → ②类断言红」；若②一条都不红则已补断言并说明理由 | REPORT §4 |
| AC-18 | 两个 jar 都已备份后安装，SHA 与备份路径写进 REPORT | REPORT §4 |
| AC-19 | 门禁 `ALL PASS`、`GATE_EXIT=0`、`D0_EXIT=0`；探针数三处文档一致 | §8.1 / §8.4 |
| AC-20 | 未改 §3 非目标里任何一项（尤其四档系数、20ms、`A_LIKE_VELOCITY_RESET_THRESHOLD`） | `git diff` 逐文件核对 |
| AC-21 | `velocity-rootfix/PROMPT.md` 顶部已加「暂挂」状态行，文件未删 | 读文件 |

---

## 10. 禁止事项

1. 不改 §3 非目标里任何一项。
2. **不删任何探针文件**；不改既有断言方向，**唯一例外**是 §5.2 授权的 `VFocusSnap`
   （必须逐条写明「契约变更（功能回退，用户 2026-11-10 判定），非缺陷」）。
3. **不猜「焦点修复引入的其他 bug」是什么、不顺手修别的东西**（§5.2 末尾）。
   **也不要把块 B（`FOCUS_ACTIVE_FRAMES` 强制活跃档）一起删** —— 用户只要删吸附。
4. 不做 bug2；不做 velocity 定向复位。
5. 不并发跑门禁；每次变异后必须删 classes 全量重编译。
6. 不吞退出码；不写未核实的数字；算不出写「未验证」。
7. 不 push、不建 PR、不删 worktree / 分支。
8. 装 jar 前必须备份 jar + 配置 XML。
9. **§6.3 落在「停下」那几行时立刻停**，不许自己换假设继续改（但 §5.2 仍要做完）。
10. 不替用户判定观感、不替用户选形状方案、不替用户改任何配置项。
11. 不往 `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` 写 commit hash（D-3）。
12. 不静默吞异常；`catch` 必须回滚状态 + 打 warn；`build/` 下不新增一次性脚本。
13. 不加 UI 控件 / State 字段（要加先问用户）。

---

## 11. 分支与版本

- 从当前 `main` 新建 worktree，分支名 `fix/rank-tiebreak`。
- 取证包 `0.9.157-rankdiag`；修复包 `0.9.158-rankfix`。
- 本地提交，建议分四个：
  ① `[xshape]` 补 `dirAlign`/`tie`/`dxpx`/`dypx`/`branch` + 全分支接通 + 独立预算；
  ② tiebreak 方向相关化 + `VRankTiebreak`；
  ③ 删焦点修复 + `VFocusSnap` 断言反向；
  ④ 文档数字与 `velocity-rootfix` 暂挂标注。
- **不 push。**

---

## 12. 报告要求

写到 `docs/sessions/2026-11-10-rank-tiebreak/REPORT.md`，按 `docs/SESSION-PROTOCOL.md` §四 模板，并额外满足：

1. **§1 结论**：§6.3 落在哪一行；T1~T5 各自达成与否。
2. **§2 根因**：写清「平局 → 索引 tiebreak → 斜度方向不随运动方向翻转」这条链，
   并说明中文/英文差异的量化依据（G-3）。
   **同时写明本轮没治什么**：bug2（绘制层）、velocity 判据（已暂挂）、
   §1.5 的「纯平滑输入」到底是不是触发条件。
3. **§3 改动清单**：逐文件「改了什么 + 为什么」。
   `VFocusSnap` 的 32 条断言要出**逐条去向表**，每条标明属于 **①反向 / ②原方向不动 / ③保留**
   哪一类（三类的定义见 §5.2.3）。
   焦点那块还要写清**块 A 删了什么、块 B 留了什么**，并贴 §8.3 分块核对的两条 grep 输出。
4. **§4 证据**：门禁与 D0 原始输出、**七组**变异、六组动作的 `[xshape]` 表、G-1~G-5、
   两个 jar 的 SHA 与备份路径、探针计数、「纯平滑输入」的字段定位结果。
5. **§5 未验证 / 遗留**，至少含：
   - **bug2**（中文相邻字符被绘制一半 / 辉光溢出；最易在「IDEA 进去第一次动键盘」时出现）**未治**，
     并写明它在绘制层、与 bug1 不同根因；
   - 用户说焦点修复「引入了一些 bug」，只指名了「鼠标点击第一次没有动画」（已随块 A 删除），
     **其余未指名的残留是否还在，未知**；块 B 保留，若「切回来动画变慢」复现要回报；
   - 纯滞后「漂」（固定时间后缘 × 大位移）**未治**，需要用户给参考形状；
   - velocity 判据（`TrailCorner.java:528`）**暂挂**，等本轮结果再定；
   - `fork/main` 与本地的分叉（用 `git rev-list --left-right --count fork/main...main`
     **实测后写，不要抄旧数字**），是否 push 待用户决定。
6. **§6 阻塞与偏离**：逐条写原因；没有就写「无」。
7. **§7 验收记录**：摆好「A~F 六组动作 × `0.9.157-rankdiag` / `0.9.158-rankfix`」对照表，
   把「**上下方向对不对**」「**反向跨行顺不顺**」「**屏幕右侧下拖有没有变差**」**分成三列**，
   各留 0–5 分给用户填。
   > 第三列是**回归列**：用户说那个场景本来丝滑，必须确认没被改坏。

---

## 13. 停止线

- **提前停**：§6.3 落在「停下」那几行 → 停在 T2，**但 T4（删焦点修复）仍要做完**。
- **正常停**：AC-1~AC-21 全部达成、两个包都已安装、REPORT 写完 → 停止。

**不做**：bug2、形状方案、velocity 定向复位、push。
等用户按 §12 第 7 条的三列表格验收，再定下一轮。
