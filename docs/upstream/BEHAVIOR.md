# 真上游行为表（VS Code `neovide-cursor` 1.0.1）

> 建立：2026-11-14 · 依据：`neovide-cursor.js`（659 行，哈希见 [SOURCE.md](SOURCE.md)）
> 逐行考证见 [design/UPSTREAM-TRUTH-VS-1.0.1.md](../design/UPSTREAM-TRUTH-VS-1.0.1.md)。
>
> **标注规则**：
> - `源码事实` = 直接读自上游文件，可复现；
> - `用户产品选择` = 用户明确要的差异，不是缺陷；
> - `待验证` = 机制推断或尚未实机对照，不得当结论。

---

## 1. 参数（用户本机版本的实际值）

上游 JS 已被用户手工改过；下表同时记录"当前值"和注释里的"原作者默认值"。

| 常量 | 用户现值 | 原作者默认 | 说明 |
|---|---:|---:|---|
| `animationLength` | 0.1 | 0.125 | 跨行/大跨度基数 |
| `shortAnimationLength` | 0.11 | 0.05 | 单行短跳基数（用户注释：0.05 会让同行打字像瞬移） |
| `rank0TrailFactor` | 1.0 | — | |
| `rank1TrailFactor` | 0.72 | 0.9 | |
| `rank2TrailFactor` | 0.42 | 0.5 | |
| `rank3TrailFactor` | 0.22 | 0.3 | |
| `shadowBlurFactor` | 0.2 | 0.5 | 用户注释：已按 IDEA 侧调成 0.2 |
| `useHardSnap` | **true** | true | 默认开 |
| `leadingSnapFactor` | 0.1 | 0.1 | |
| `leadingSnapThreshold` | 0.5 | 0.5 | |
| `snapAnimationLength` | 0.02 | 0.02 | 20ms 正时长，不是 0 |
| `animationResetThreshold` | 0.075 | 0.075 | 仅 `len > 0.075` 才复位速度 |
| `shortMoveThreshold` | 8 | 8 | 单位是"光标宽的倍数"，不是像素 |

## 2. 单次移动的完整规则（`Corner.jump()`，`:225-267`）

```
输入：目标 dim、rank、本角上一目标 pd、当前实际位置 cp
1. jv = ((target - pd) / dim)                     // 归一化单帧位移
2. isShortMove = |jv.x| <= shortMoveThreshold && |jv.y| <= 0.001
3. baseTime = isShortMove ? shortAnimationLength : animationLength
4. leadingAlignment = normalize(jv) · normalize(this.rp)
   // this.rp = 本角相对光标中心的固定位置系数（角点方向），不是"上一帧目标"
5. if (useHardSnap && leadingAlignment > 0.5):
       len = snapAnimationLength (20ms)
   else:
       len = baseTime * factors[rank]             // {1.0, .72, .42, .22}
6. springX/Y.animationLength = len
7. if (len > animationResetThreshold) resetVelocity()
```

**关键源码事实**：

1. **只有一套公式。** 短跳与跨行只差 `baseTime`（0.11 vs 0.10），之后都乘同一组
   `factors[rank]`。上游**没有**"跨行三档公式"。
2. **最短角从不为 0。** 跨行四角 = `0.1 × [1.0,.72,.42,.22]` = **100/72/42/22 ms**。
3. **`trailSize` 不存在。** 上游没有"前缘 = 基数 × (1 - trailSize)"这个概念。
4. **`shortMoveThreshold` 的量纲是"光标宽倍数"**，不是像素（源码注释写"像素"是错的）。
5. **分支判据是纯几何、单帧**；上游没有 `charsMoved` 字符计数。
6. **`leadingAlignment` 的第二项是 `this.rp`（本角固定相对位置方向）**，
   不是"上一帧目标相对方向"；不要与 `jv`（`目标 − 上一帧目标`）混为一谈。

## 3. 弹簧积分（`:136-146`）

```js
update(dt) {
  if (this.animationLength <= dt || Math.abs(this.position) < 0.001) { reset(); return false; }
  const o = 4.0 / this.animationLength;
  const a = this.position, b = this.position * o + this.velocity, c = Math.exp(-o * dt);
  this.position = (a + b * dt) * c;
  this.velocity = c * (-a * o - b * dt * o + b);
  return Math.abs(this.position) >= 0.01;
}
```

与 `core/DampedSpring.java` 的公式**逐行等价**（本项目多了 NaN 守卫与探针访问器）。
`animationLength <= dt` 的"一帧归零"短路两边都有。

## 4. 单帧时间步长（`:401`）

```js
const dt = Math.min((now - lastT) / 1000, 1 / 30);   // 33.33 ms
```

**源码事实**：上游 `MAX_DT = 1/30`。本项目 0.9.160 已对齐。
**待验证**：这是深思熟虑还是随手写的，无法从本机这份 JS 判断；本项目采用它的理由是
"它同时满足四个数值约束"（见 [DEVIATIONS.md](DEVIATIONS.md) §4）。

## 5. rank 排序（`:406-419`）

```js
const ranks = corners
  .map((c, i) => ({ i, v: c.calculateDirectionAlignment(cursorDimensions, centerDest) }))
  .sort((a, b) => a.v - b.v)      // 升序：对齐度最低 → rank 0 → factor 1.0（最长）
  ...
```

- 升序；对齐度最小拿最长时长。
- `Array.prototype.sort` 在 ES2019+ 保证稳定 → 平局按原数组顺序（TL/TR/BR/BL）拆开。
- 与本项目 `SpringTrail.assignRanks()` 的稳定插入排序**逐位等价**（`源码事实`）。

## 6. 两套对齐度（`:211-219` vs `:228-238`）

| 用途 | 上游方法 | 方向基准 |
|---|---|---|
| rank 排序 | `calculateDirectionAlignment()` | `cornerDest − 当前实际位置` |
| hardSnap 判定 | `jump()` 里的 `jv` | `目标 − 上一帧锁定目标`，且各除 width/height |

本项目 `TrailCorner.calculateDirectionAlignment` 与 `crossShapeLeadingAlignment`
分别对应这两套，**刻意不统一**（`源码事实` + 本项目注释同源）。

## 7. 本表未覆盖/未验证

| 项 | 状态 |
|---|---|
| VS Code 的 `requestAnimationFrame` 实际调度行为 | 未实测；浏览器 Canvas 与 Swing 呈现链路不同 |
| 上游在不同字体/缩放下的光标宽高来源 | 只读到 `getBoundingClientRect()`；未做本机对照 |
| 上游 `useHardSnap` 的真实观感 | 未在 VS Code 里逐场景录制；用户已表态 A-like 在 IDEA 下"明显不舒服" |
| 1/30 的意图 | 未知（无 git 历史） |
