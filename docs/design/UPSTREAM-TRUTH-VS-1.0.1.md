# 真上游 VS Code 版 1.0.1 —— 本机实测逐行事实

> **2026-11-14 登记**：本文的结论已分拆为长期活文档
> [`docs/upstream/SOURCE.md`](../upstream/SOURCE.md)（来源/哈希）、
> [`BEHAVIOR.md`](../upstream/BEHAVIOR.md)（规则表）、
> [`DEVIATIONS.md`](../upstream/DEVIATIONS.md)（偏差分类）。
> 本文继续作为逐行考证与血缘依据，不重复维护那三份的摘要。

> `@verified 2026-11-10`：本文**全部**结论来自本机实际安装、用户实际在用的扩展源码：
>
> ```
> C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\neovide-cursor.js   659 行
> C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\extension.js        183 行（只注册命令，无物理逻辑）
> ```
>
> 用户逐字：「**主要这个插件就是对齐真上游vscode（不是fork上游）**」
> 「没有 VS Code 原版的 . 有吧还有调查报告没有你就拉取下来，**vscode我装了是个插件**」

---

## 零、本文的地位（先读这节，否则会和另两份文档搞混）

本项目有三份名字都带 "UPSTREAM" 的文档，**说的是三个不同的东西**：

| 文档 | 讲什么 | 和「真上游」的关系 |
|---|---|---|
| **本文** | 用户本机装的 VS Code 扩展 `30d98f9b2.neovide-cursor-1.0.1` 的源码事实 | ✅ **这就是真上游**，用户要对齐的对象 |
| `docs/design/UPSTREAM-VSCODE-RESEARCH.md`（2026-10-26） | 网络调研 5 个 VS Code 侧仓库（A/B/C/D/E），逐条回应用户的 5 个观察 | ⚠️ 仍然有效，但它的「版本 A」就是本文的对象，且**有 3 处血缘搞反**（见 §四） |
| `docs/UPSTREAM-COMPARE-2026-11-02.md`（32 KB） | **JetBrains 侧 fork 上游 v0.6.0** 的相似度/血缘调查 | ❌ 无关。这正是用户说的「**不是** fork 上游」 |

`D:\deepseekwork\_upstream-compare`（git 仓库，含 PR #11 settings-page）也是 **fork 上游**，不是本文对象。

**本文不取代前两份，只更正它们。** 更正项集中在 §四，每条都带 `file:line`。

---

## 一、血缘：本项目到底抄的哪一版

`UPSTREAM-VSCODE-RESEARCH.md` §一 列了四个 VS Code 侧版本。把它和本机实测对上之后：

| # | 仓库 | 行数 | 本项目与它的关系 |
|---|---|---|---|
| **A** | `30d98f9b2/Neovide-Cursor` | 659 | ✅ **用户本机在用 = 真上游 = 本文对象**。原作者版，`version 1.0.1` |
| B | `LengineerC/vscode-neovide-cursor` | 518 | ⚠️ **本项目的跨行三档公式抄的是这一版**（见下） |
| C | `yyyyolo7a79-sketch/neocursor-fix` | 698 | 本项目的字段名来自它（包名 `com.github.yyyolo7a79` 同源） |
| D | `Tasomei/vscode-neovide-cursor-lite` | 1102 | 无关 |

**判别证据**：`core/TrailCorner.java:293` 写「移植自原版 `Corner.jump()`（**第 149-173 行**）」。
- 真上游 A 的 `jump()` 在 **`:225-267`**，不在 149-173。
- `UPSTREAM-VSCODE-RESEARCH.md:21` 实测记录：**B 的 `jump` 在 149-173 行**。

→ **本项目的跨行公式来自 B，不是用户在用的 A。** 这是「越改越不对齐上游」的血缘根源。

### 1.1 用户已经把 A 的参数调成了 IDEA 侧的值

真上游那份 js **已被用户自己改过**，注释里留了原默认值：

| 常量 | 用户现值 | 原作者默认 | 用户的注释原文 |
|---|---|---|---|
| `animationLength` | `0.1` | `0.125` | — |
| `shortAnimationLength` | `0.11` | `0.05` | 「0.05 会让同行打字像光标瞬移，改成 0.11」 |
| `rank1TrailFactor` | `0.72` | `0.9` | — |
| `rank2TrailFactor` | `0.42` | `0.5` | — |
| `rank3TrailFactor` | `0.22` | `0.3` | — |
| `shadowBlurFactor` | `0.2` | `0.5` | 「已按 IDEA 侧调成 0.2（辉光更集中）」 |

→ `[1.0, 0.72, 0.42, 0.22]` 与本项目 `deriveTrailFactors(k=4.5, smooth=0, slope=100)` 的输出**逐位相同**。
**两边是用户手工对齐过的**，不是巧合 —— 这就是「对齐真上游」的具体含义。

---

## 二、真上游的完整物理（只有一套公式）

### 2.1 `Corner.jump()` —— `neovide-cursor.js:225-267` 原文

```js
jump(c, dim, rank) {
    this.targetDim = { ...dim };
    const t = this.getDest(c, dim);
    const jv = {
        x: (t.x - this.pd.x) / dim.width,      // 单帧位移 ÷ 光标宽
        y: (t.y - this.pd.y) / dim.height,     // 单帧位移 ÷ 光标高
    };
    const isShortMove =
        Math.abs(jv.x) <= shortMoveThreshold && Math.abs(jv.y) <= 0.001;
    const baseTime = isShortMove ? shortAnimationLength : animationLength;
    const leadingAlignment =
        normalize(jv).x * normalize(this.rp).x +
        normalize(jv).y * normalize(this.rp).y;

    let finalFactor;
    if (useHardSnap && leadingAlignment > leadingSnapThreshold) {
        finalFactor = leadingSnapFactor;
    } else {
        const factors = [rank0TrailFactor, rank1TrailFactor,
                         rank2TrailFactor, rank3TrailFactor];
        finalFactor = factors[rank] || 1.0;
    }

    let len =
        leadingAlignment > leadingSnapThreshold && useHardSnap
            ? snapAnimationLength                        // 0.02 = 20ms
            : baseTime * clamp(finalFactor, 0, 1);

    this.ax.animationLength = len;
    this.ay.animationLength = len;

    if (len > animationResetThreshold) {                 // 0.075
        this.ax.reset();
        this.ay.reset();
    }
}
```

### 2.2 三条必须记住的事实

**(1) 真上游没有「跨行三档公式」。**
短跳与跨行的**唯一**区别是 `baseTime`：`shortAnimationLength(0.11)` vs `animationLength(0.1)`。
之后**两条路径都乘同一组 `factors[rank]`**。

所以真上游的跨行四角 = `0.1 × [1.0, 0.72, 0.42, 0.22]` = **100 / 72 / 42 / 22 ms**。
**最短角是 22ms，从不为 0。**

**(2) 真上游没有 `trailSize`。** 全文无此概念。
本项目的 `leading = animationLength × (1 - trailSize)` 来自版本 B。

**(3) 两条分支几乎等价 → 判据错了也无所谓。**
`0.11` 与 `0.10` 只差 10%，四角比例完全相同。所以真上游即使把短跳误判成跨行，
视觉差异也只有 10% 的时长缩放 —— **这是它健壮的根本原因**。

### 2.3 `dt` 上限 = `1/30` —— `neovide-cursor.js:401`

```js
const dt = Math.min((now - lastT) / 1000, 1 / 30);     // 33.33 ms
```

本项目在 `1/20`（50 ms，0.9.138）与 `1/60`（16.67 ms，main）之间来回摇摆过四次，
**两档都不是上游值**。上游是 `1/30`。§五 证明这个差别正是本轮全部症状的根源。

### 2.4 弹簧本体与 `DampedSpring.java` 逐行等价

```js
update(dt) {
    if (this.animationLength <= dt || Math.abs(this.position) < 0.001) {
        this.reset(); return false;
    }
    const o = 4.0 / this.animationLength, a = this.position,
          b = this.position * o + this.velocity, c = Math.exp(-o * dt);
    this.position = (a + b * dt) * c;
    this.velocity = c * (-a * o - b * dt * o + b);
    return Math.abs(this.position) >= 0.01;
}
```

对照 `core/DampedSpring.java:96-132`：**公式逐字相同**，本项目多了 NaN 守卫（`:89-93`）
与探针访问器。**那个「一帧归零」短路 `animationLength <= dt` 真上游也有** ——
它不是本项目引入的缺陷，但本项目的时长取值让它频繁命中（§五）。

### 2.5 rank 排序：`updateLoop` `:406-419`

```js
const ranks = corners
    .map((c, i) => ({ i, v: c.calculateDirectionAlignment(cursorDimensions, centerDest) }))
    .sort((a, b) => a.v - b.v)        // 升序：对齐度最低 → rank 0 → factor 1.0（最长）
    .map((it, r) => ({ i: it.i, r }))
    .reduce((acc, cur) => { acc[cur.i] = cur.r; return acc; }, []);
```

- **升序**，对齐度最小得 rank 0 拿最长时长 → 与 `SpringTrail.java:320-322` 一致 ✅
- `Array.prototype.sort` 在 ES2019+ **保证稳定** → 平局时按原数组顺序（TL/TR/BR/BL）拆开
  → 与 `SpringTrail.java:385-393` 的手写插入排序（`alignment[order[j]] > alignment[key]`，
  严格大于 → 相等不交换）**逐位等价** ✅

**→ main 上的 `assignRanks()` 已经是真上游行为，不需要"修"。**（§四 更正 2）

### 2.6 两套对齐度刻意不同 —— 本项目的注释这次是对的

| 用途 | 真上游 | 方向基准 |
|---|---|---|
| **rank 排序** | `calculateDirectionAlignment()` `:211-219` | `cornerDest − this.cp`（**当前实际位置**） |
| **hardSnap 判定** | `jump()` 里的 `jv` `:228-238` | `t − this.pd`（**上一帧锁定的目标**），且先各除 `width/height` |

`core/TrailCorner.java:649-671` 对这两者的区分与理由**与真上游完全吻合**，
`crossShapeLeadingAlignment()` 是 `jv` 的精确移植。**不要"统一"它们。**

### 2.7 `useHardSnap` 在真上游是**默认开**的

```js
const useHardSnap = true;          // :54 注释：「起稳定器的作用, 关闭会影响上方拖尾角点, 需重新调参」
const leadingSnapFactor = 0.1;     // :55
const leadingSnapThreshold = 0.5;  // :56
const snapAnimationLength = 0.02;  // :59  ← 20ms 正时长，不是 0
const animationResetThreshold = 0.075;  // :57
```

本项目的四个 A-like 常量与它**逐值吻合**（`core/TrailCorner.java:117/126/129/145`）：

```java
A_LIKE_TRAIL_FACTORS               = {1.0, 0.72, 0.42, 0.22}   ↔  rank0..3TrailFactor
A_LIKE_LEADING_ANIMATION_LENGTH    = 0.02                      ↔  snapAnimationLength
A_LIKE_LEADING_ALIGNMENT_THRESHOLD = 0.5                       ↔  leadingSnapThreshold
A_LIKE_VELOCITY_RESET_THRESHOLD    = 0.075                     ↔  animationResetThreshold
```

→ **`crossShapeExperiment`（A-like）分支才是真上游的忠实移植**，而它默认关闭；
默认走的那条三档分支是版本 B 的移植。**默认值和"对齐真上游"的目标是反的。**

### 2.8 `shortMoveThreshold = 8` 的真实量纲

`:45` 注释写「短距离位移阈值 (**像素/px**) | 默认: 8」—— **注释错了**。
`jv.x` 已经除过 `dim.width`，所以 8 的单位是「**光标宽的倍数**」。
真上游初值 `width: 8`、实际取 DOM 的 `getBoundingClientRect().width`。
本项目 `core/TrailCorner.java:410` 的兜底分支 `|jumpX| <= shortMoveThreshold && |jumpY| <= 0.001`
**就是**真上游的判据；而主判据（`:386` 的 `charsMoved <= typingMaxChars` + `sameLine` 半行高）
是本项目自创的。真上游**没有字符计数概念**，纯几何、纯单帧。

---

## 三、逐项对照表（用户当前配置下的实际数值）

用户配置（`tools/settings-probe/VDefaultFreeze.java:40` 的金表）：
`animationLength=0.1`、`shortAnimationLength=0.11`、`trailSize=1.0`、
**`slopeTicks=0`**、`leadingSnap=false`、`crossShapeExperiment=false`。

`slopeTicks=0` → `deriveTrailFactors(4.5, 0, 0)` = `[0.86, 0.86, 0.32, 0.32]`（纯矩形档）。

| 维度 | 真上游 A | 本项目 main（用户配置） | 偏离性质 |
|---|---|---|---|
| 形状公式条数 | **1 条**（短跳/跨行只换基数） | **3 条**（短跳 `trailFactors` / 跨行三档 / A-like 固定四档） | ❌ 自创 |
| 短跳四角 | `0.11 × [1.0,.72,.42,.22]` = **110/79/46/24 ms** | `0.11 × [.86,.86,.32,.32]` = **94.6/94.6/35.2/35.2 ms** | ⚠️ slope=0 是本项目特性 |
| 跨行四角 | `0.1 × [1.0,.72,.42,.22]` = **100/72/42/22 ms** | `trailSize=1` → **100/50/0/0 ms** | ❌ 公式不同源（版本 B） |
| 跨行前缘 | **22 ms**（走弹簧） | **0 ms**（每帧瞬移） | ❌ 「弹回来 / 漂」的来源 |
| 跨行读斜度 | ✅ 读（同一组 factors） | ❌ 不读（`slopeTicks` 只进短跳） | ❌ 「跨行被带斜 / 调了没反应」的来源 |
| `dt` 上限 | **1/30 = 33.3 ms** | `1/60`（main）或 `1/20`（0.9.138） | ❌ 见 §五 |
| hardSnap | 默认**开**，判据 = **对齐度** > 0.5，吸附后 **20 ms** | 默认**关**；短跳分支判据是 **rank ≥ 2**（`:430`），跨行分支给 **0 ms**（`:562`） | ❌ 判据与值都不同 |
| 分支判据 | 单帧位移比值（纯几何） | `charsMoved ≤ typingMaxChars` 且 `Δy ≤ height × 0.5` | ⚠️ 自创（为修中文） |
| 速度复位 | `len > 0.075` 才清 | 恒清（实验路径按上游条件清） | ⚠️ 0.9.88 刻意修复，见 `:580-609` |
| 弹簧积分 | 临界阻尼闭式解 | **逐行相同** | ✅ 对齐 |
| rank 排序 + tiebreak | 升序 + 稳定排序 | **逐位等价** | ✅ 对齐 |
| 两套对齐度分工 | rank 用当前位置 / snap 用上一目标 | **同源同理由** | ✅ 对齐 |

---

## 四、必须更正的四处既有结论

### 更正 1（最严重）：`TrailCorner.java:292-305` 把血缘说反了

现注释原文：

> **【忠实还原原版】**本方法的时长分配已按 VS Code 原版 `neovide-cursor.js` 的
> `Corner.jump()`（第 149-173 行）对齐：…… `rank ≥ 2 → leading` / `rank = 1 → (leading+trailing)/2` / `rank = 0 → trailing`
> 原版**没有**「至少跨 N 帧」的低帧率补偿，也**没有** `trailFactors` 四档系数 —— **那是本插件早期自创的。**

**实测相反**：真上游 A `:245-251` 有 `factors[rank]` 四档系数，**而且短跳与跨行都用它**；
真上游**没有** `trailSize`，也没有 `leading / 中间 / trailing` 三档。

→ **`trailFactors` 是上游的；三档公式才是"自创"的（准确说是版本 B 的）。**

这条注释的危害是实际发生过的：它让 `:542-547` 得出「原公式的 leading 精确为 0，
**那不是 bug，是缎带形状的来源**」—— 这个"不是 bug"的论断建立在错误的上游归属上。
真上游那个位置是 22 ms，不是 0。

### 更正 2：rank 的「索引 tiebreak」不是缺陷，改它才是偏离上游

`ui/SpringTrail.java:361-363` 的注释（「tiebreak 方向恒定 → 斜度方向稳定」）此前被当成
「把缺陷写成优点」。**实测它说的是对的**：真上游 `.sort((a,b) => a.v - b.v)` 的稳定排序
给出完全相同的结果。

按真上游逐步推演纯轴向移动（角点序 TL/TR/BR/BL = 索引 0/1/2/3）：

```
右移  对齐度 TL=-0.707  TR=+0.707  BR=+0.707  BL=-0.707
      升序稳定 → [TL(0), BL(3), TR(1), BR(2)]
      rank    → TL=0, BL=1, TR=2, BR=3        ranks = [0, 2, 3, 1]

左移  对齐度 TL=+0.707  TR=-0.707  BR=-0.707  BL=+0.707
      升序稳定 → [TR(1), BR(2), TL(0), BL(3)]
      rank    → TR=0, BR=1, TL=2, BL=3        ranks = [2, 0, 1, 3]   ← TR 拿 rank 0（最长）
```

对照 `docs/sessions/2026-11-10-rank-tiebreak/HANDOFF-TO-OPUS5.md` §3 的实机日志：

| 方向 | 真上游推演 | 0.9.157（改之前） | 0.9.158（tiebreak"修复"后） |
|---|---|---|---|
| 右移 | `[0,2,3,1]` | `[0,2,3,1]` ✅ | `[0,2,3,1]`（未变） |
| 左移 | `[2,0,1,3]` → **TR 最长** | **TR 最长** ✅ | `[3,1,0,2]` → **BR 最长** ❌ |

→ **改之前就与真上游一致；那次 tiebreak 改动把对的改成了偏离上游的。**
用户实机反馈「方向错了…**你固化了bug**，左方向键就是bug形状了」**与代码事实一致**。

**结论**：`assignRanks()` 不要动；`fix/rank-tiebreak` 分支上那个提交的 tiebreak 部分不要合并。

### 更正 3：「useHardSnap 做不到」要加限定条件

`UPSTREAM-VSCODE-RESEARCH.md` §3.1 的结论「左半边几何上不成立」，前提是
**版本 C 的 `snapAnimationLength = 0`（瞬移）**。
真上游 A 是 **`0.02`（20 ms 正时长）** —— 它**不追求**只吸附一个角：
纯轴向移动时前缘两角同为 `+0.707 > 0.5`，**两角一起拿 20 ms 是预期形状**（前缘成对咬住）。

`core/TrailCorner.java:289-290` 已经自行修正过这一点（「实验用的是 20ms 正时长，
前缘两角被拉成同速是**预期形状**」）。§3.1 的「斜度从 4.06 降到 2.11」是
**0 ms 瞬移方案**的数据，不能用来否定 A 的 20 ms 方案。

### 更正 4：`TrailCorner.java:378-381` 描述的修复不在代码里

注释称判据已改成「看**是否沿同一方向持续推进**」，而 `:386` 实际仍是
`charsMoved <= config.typingMaxChars`。**那个修复从未落地。**
（真上游的做法是纯几何单帧位移，根本没有累计量问题 —— 见 §2.8。）

---

## 五、`MAX_DT` 的数值碰撞 —— 本轮全部症状的统一解释

单帧归零短路（两边都有）：`if (animationLength <= dt) { position = 0; return false; }`

`dt = min(rawDt, MAX_DT)`，所以 **`MAX_DT` 实际上是"哪些角会被判定为已到位"的阈值**。
本机 Windows 定时器粒度 **15.625 ms**，真实帧间隔在 6.9 / 15.6 / 31.2 ms 之间跳。

把用户配置的四角时长与三个 `MAX_DT` 档逐一比：

| 路径 | 四角时长 | `1/20` = 50 ms | `1/30` = 33.3 ms | `1/60` = 16.67 ms |
|---|---|---|---|---|
| 短跳 | 94.6 / 94.6 / **35.2** / **35.2** | 35.2 ≤ 50 → **前缘两角塌缩→瞬移** | 35.2 > 33.3 → 全活（**差 1.9 ms**） | 全活 |
| 跨行 | 100 / **50** / 0 / 0 | **50 ≤ 50 → rank1 塌缩** | 50 > 33.3 → 活 | 活 |
| A-like | 100 / 72 / 20 / 20 | 20 ≤ 50 → 前缘瞬移 | 20 ≤ 33.3 → 前缘瞬移 | 20 > 16.67 → **不瞬移** |

### 5.1 三条用户反馈逐条对上

**① 「跨行缎带拖尾不如 16 ms，很快就没了」（0.9.138，50 ms 档）**

`trailSize=1.0` → `rank1 = (0 + animationLength)/2 = 0.05`，而 `MAX_DT = 1/20 = 0.05`。
**两个数完全相等** → `0.05 <= 0.05` 为 **true** → 只要有一帧 `rawDt` 触顶，
rank1 那个角就被归零 → 四角里唯一的中间档消失 → 只剩 100 ms 一个角在动。
**这是一次纯粹的数值碰撞，不是设计。**

**② 「38 整体纯平滑输入、基础预设比最新版还要好」/ 最新版「正常输入很黏稠」**

50 ms 档下短跳的 35.2 ms 两角被判定为已到位 → **每帧瞬移到位** → 前缘咬住真光标
→ 正是真上游 hardSnap 想要的手感，而 0.9.138 是**免费拿到**的。
`1/60` 档下 35.2 > 16.67 → 前缘也走弹簧、跟着拖 → 黏。
加上 `1/60` 会把 31.2 ms 的真实帧间隔钳到 16.67 ms（物理每帧落后 14.5 ms）→ 更黏。

**③ 「59 有时候上下反有时候倒梯形」（形状不稳定）**

50 ms 档下 `dt` 在 15.6～50 ms 之间跳，而 rank1 恰好坐在 50 ms 这个边界上 ——
**被吞掉的角随帧间隔变化**，四角时长组合在两种形态间来回切。
这不是随机，是 `dt` 波动穿过了一个刚好相等的阈值。

### 5.2 为什么 `1/30` 同时解决 ① ② ③

```
33.3 ms  >  15.6 ms（典型帧间隔）  → 正常帧不被钳 → 物理与墙钟同步 → 不黏
33.3 ms  >  31.2 ms（掉一帧）      → 掉一帧也不被钳
33.3 ms  <  50 ms（跨行 rank1）    → rank1 永不塌缩 → 缎带活、形状稳定
33.3 ms  <  35.2 ms（短跳前缘）    → 差 1.9 ms，前缘仍走弹簧（不如 50 ms 跟手）
33.3 ms  >  20 ms（leadingSnap）   → 开 leadingSnap 则前缘真正瞬移
```

前四条是**白拿**的。第五条意味着：**`leadingSnap` 这个开关在 `1/30` 下的行为与
用户否决它时（`1/60` 档）完全不同** —— 当时 20 ms > 16.67 ms，它只是把 35.2 ms
缩短到 20 ms，形状变了却**没有**产生瞬移，所以观感是「黏稠」。
在 `1/30` 档下 20 ms ≤ 33.3 ms，它才真正瞬移。

这不需要改代码，是一个设置页的勾选。**是否重试由用户决定**，本文只负责说明
它的行为已随 `MAX_DT` 改变 —— 否决它的那次实验前提已经不成立。

### 5.3 已知会撞的探针

`tools/settings-probe/VCadence.java:37` 硬断言 `MAX_DT_S = 1.0 / 60.0`，
`:94` 记录「2026-11-09 用户授权把 MAX_DT 从 50 ms 恢复到 1/60」，E-8 在那次被反向过
（原断言「50 ms 上限下 dt≥20 ms 时前缘一帧归零」→ 改成「不得一帧归零」）。

改 `MAX_DT` **必然**让 E-8 与边界断言变红。这是**契约变更，不是回归** ——
按 `CLAUDE.md` §7.0-B 的规矩：改断言常数 + 在旁边写清理由 + 做变异测试。

---

## 六、可信度边界（照 `UPSTREAM-VSCODE-RESEARCH.md` §五 的规矩写）

- §一～§五 的**代码事实**全部来自本机文件直读，可复现：命令见文首路径。
- §三 的**数值**是按公式手算的（`0.11 × 0.86 = 0.0946` 等），
  **尚未用探针实测取数**。`VShapeGolden` 金表探针（见
  `docs/sessions/2026-11-10-shape-golden/PROMPT.md` T1/T2）落地后应把本表换成实测值。
- §五 对「用户观感 ↔ 数值碰撞」的因果归属是**机制推断 + 用户描述对照**，
  没有做逐帧录屏比对。它的强度在于：三条互不相关的反馈被同一个阈值比较解释，
  且每条都给出了可验算的数字。**但最终仍由用户实机裁决。**
- 真上游只有用户在用的这一个版本（1.0.1），本机没有它的 git 历史 ——
  无法判断 `1/30` 是深思熟虑还是随手写的。本项目采用它的理由是
  「它同时满足四个数值约束」，而不是「上游写了就照抄」。
