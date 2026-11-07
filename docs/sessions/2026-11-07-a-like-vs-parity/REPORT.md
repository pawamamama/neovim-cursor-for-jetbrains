# REPORT · 2026-11-07 · A-like 对齐 VS Code 1.0.1（实验开关开启后的非短跳路径）

> 执行会话报告。依据：`docs/sessions/2026-11-07-a-like-vs-parity/PROMPT.md`（自包含）。
> **观感是否「90% 相似」由用户实机 A/B 验收，本报告不自评。**

---

## 1. 结论

**完成。**

- `crossShapeExperiment == true` 且非短跳时，两处与 VS Code 1.0.1 的语义差异已对齐：
  1. 吸附判定的方向基准 = 「新目标 − 上一目标」并按 `width/height` 归一；
  2. velocity 复位 = `animationLength > 0.075` 才 reset。
- 实验关与单行短跳**逐位不变**（无条件复位、旧三档公式原样保留）。
- 默认值仍为 `false`；未删开关、未转正、未安装、未 push、未建 PR。
- 全量门禁 `V-PROBES RESULT: ALL PASS`，D0 `D0_EXIT=0`。
- 已产出默认关的 jar：`dist/neovide-cursor-0.9.139-a-like-parity.jar`。

---

## 2. 基线与关系

| 项 | 值 |
|---|---|
| worktree | `D:\deepseekwork\neovim-cursor-pr\.claude\worktrees\a-like-parity-1eb6f8` |
| 分支 | `claude/a-like-parity-1eb6f8`（从 `main` 新建） |
| 基线 HEAD | `6a4fddc docs: 补充 0.9.138-a1 发布执行报告` |
| 基线确认 | `git merge-base --is-ancestor 1733c11 fork/main` → `BASE_OK` |
| 与 `1733c11` 的关系 | 同一个 `crossShapeExperiment` 开关、同一条 A-like 分支；本轮只修正其中两处与 VS 1.0.1 的语义差异，不新增机制、不改判据、不改默认值 |

---

## 3. 改动清单

只改了两个白名单文件（`git status --porcelain` 复核）：

### 3.1 `src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java`

| 位置 | 改动 | 为什么 |
|---|---|---|
| 常量区 | 新增 `A_LIKE_VELOCITY_RESET_THRESHOLD = 0.075` | 逐字取自 VS 1.0.1 `animationResetThreshold` |
| `jump()` 局部变量 | 新增 `boolean resetVelocity = true;` | 默认保持旧的「无条件复位」；只有实验路径改写它 |
| `jump()` 实验分支 | `resetVelocity = animationLength > A_LIKE_VELOCITY_RESET_THRESHOLD;` | 复刻 VS 的 `if (len > animationResetThreshold) reset()` |
| `jump()` 结尾 | `springX/Y.reset()` 包进 `if (resetVelocity)` | 实验关 / 短跳仍无条件复位 |
| `crossShapeExperimentLength()` | 对齐度来源改为 `crossShapeLeadingAlignment(...)` | 方向基准改为「新目标 − 上一目标」 |
| 新增私有方法 | `crossShapeLeadingAlignment(width, height, centerX, centerY)` | 先除以 `width/height` 再归一化，与 VS `jv` 同式 |

**没有改**：`calculateDirectionAlignment(...)`（rank 排序与单行路径仍用它）、短跳分支的时长公式、`SpringTrail.assignRanks()`、`AnimationPreview`、任何 State / UI / 预设 / D0 文件。

### 3.2 `tools/settings-probe/VAddSetting.java`

在既有顶层类 `VCrossShapeExperiment` 内新增 10 条断言（33 → 43），未新增 `V*.java`
（避免触发 `VDocCheck.D-2`）：

| 断言 | 抓什么 |
|---|---|
| X-8a | 实验开、当前位置滞后于上一目标时，按 VS 基准下方两角成对 20ms |
| X-8b | 吸附角数量 = 2（旧基准只有 1 个） |
| X-8c | 实验关、同一滞后场景仍走旧三档 `[100, 50, 0, 0] ms` |
| X-9a | 实验开：100ms 角复位 velocity |
| X-9b | 实验开：72ms 角保留 velocity（0.072 ≤ 0.075） |
| X-9c | 实验开：42ms 角保留 velocity |
| X-9d | 实验开：22ms 角保留 velocity |
| X-9e | 生产复位阈值 = 0.075 |
| X-9f | 实验关：四档全部无条件复位 |
| X-9g | 实验开但单行短跳：仍无条件复位（VS 语义不进短跳分支） |

辅助：`driveLagged(...)` 走真实 `SpringTrail → assignRanks → TrailCorner.jump` 链路；
`velocityAfterJump(...)` 直接调生产 `TrailCorner.jump()` 并在前后读
`springX.getVelocityForProbe()`（不经 `update()`，否则 velocity 立刻被推进、观测不到复位）。

---

## 4. 两处差异的代码级对照

### 4.1 吸附判定的方向基准

VS Code 1.0.1 `neovide-cursor.js:225-238`（`Corner.jump`）：

```js
const t = this.getDest(c, dim);
const jv = {
  x: (t.x - this.pd.x) / dim.width,
  y: (t.y - this.pd.y) / dim.height,
};
const leadingAlignment =
  normalize(jv).x * normalize(this.rp).x +
  normalize(jv).y * normalize(this.rp).y;
```

本地改动前：`crossShapeExperimentLength()` 调 `calculateDirectionAlignment()`，
内部是 `dest - current`（当前位置），且直接用像素差归一。

本地改动后（`TrailCorner.crossShapeLeadingAlignment`）：

```java
if (!(width > 0) || !(height > 0)) {           // 零/NaN 尺寸不除法
    return calculateDirectionAlignment(width, height, centerX, centerY);
}
double destX = destX(centerX, width);
double destY = destY(centerY, height);
double jumpX = (destX - previousDestX) / width;
double jumpY = (destY - previousDestY) / height;
double len = Math.hypot(jumpX, jumpY);
if (!(len > 0)) { return 0; }                  // 0 与 NaN 都不吸附
return (jumpX / len) * relativeNormX + (jumpY / len) * relativeNormY;
```

`previousDestX/Y` 与 VS 的 `pd` 同义、更新时机相同：都只在「目标变化」的
`update()` 里写入，而 `jump()` 发生在其之前，因此读到的是「上一帧锁定的目标」。

**为什么不能改 `calculateDirectionAlignment`**：VS 的 rank 排序
（`updateLoop` 里 `c.calculateDirectionAlignment(cursorDimensions, centerDest)`）
用的就是「当前位置」基准，所以本地 `SpringTrail.assignRanks()` 继续用它才是
与 VS 同源。VS 属于「rank 用当前位置、吸附用上一目标」的两套判据，本地现在一致。

### 4.2 velocity 复位条件

VS Code 1.0.1 `neovide-cursor.js:254-266`：

```js
let len = leadingAlignment > leadingSnapThreshold && useHardSnap
    ? snapAnimationLength
    : baseTime * clamp(finalFactor, 0, 1);

this.ax.animationLength = len;
this.ay.animationLength = len;

if (len > animationResetThreshold) {   // 0.075
  this.ax.reset();
  this.ay.reset();
}
```

本地改动前：`jump()` 结尾无条件 `springX.reset(); springY.reset();`。

本地改动后：`resetVelocity` 默认 `true`；只有
`crossShapeExperiment && !isShortJump` 分支按 `animationLength > 0.075` 决定。

于是实验路径：

| 角 | 时长 | 是否复位 velocity |
|---|---|---|
| 吸附角 | 20ms | 否 |
| rank 3 | 22ms | 否 |
| rank 2 | 42ms | 否 |
| rank 1 | 72ms | 否（0.072 ≤ 0.075） |
| rank 0 | 100ms | 是 |

> 说明：**真实链路里 rank 2 角是否拿 42ms 取决于方向**。四角相对方向为
> ±0.707；当 `|c−s|·0.707 > 0.5`（斜向较陡）时同侧两角都吸附，rank 2/3 被
> 20ms 覆盖；当方向接近 45°（`|c−s|·0.707 ≤ 0.5`）时 rank 2 角不吸附、拿 42ms。
> X-9c 用「直接调 `jump()` + rank=2 + 不吸附角」覆盖该档位的复位契约，
> 不依赖某种特定斜向能否在真实编辑器中复现。

---

## 5. 探针证据（先红后绿）

### 5.1 改生产代码之前（预期红）

```
VCrossShapeExperiment exit=1  PASS=37  FAIL=6
  FAIL X-8a 实验开 · 滞后场景：按 VS 基准（上一目标→新目标=纯垂直）下方两角成对 20ms
        实际=[0.10000000149011612, 0.07200000107288361, 0.02, 0.04200000062584877]
  FAIL X-8b 吸附角数量 = 2（「新目标−当前位置」基准只会有 1 个）  [20ms 角数=1]
  FAIL X-9b 实验开：72ms 角（rank1）保留 velocity  [velocity=0.0]
  FAIL X-9c 实验开：42ms 角（rank2）保留 velocity  [velocity=0.0]
  FAIL X-9d 实验开：22ms 角（rank3）保留 velocity  [velocity=0.0]
  FAIL X-9e 生产复位阈值 = VS 1.0.1 的 0.075  [生产常量=NaN]
V-PROBES RESULT: FAILED（1 个探针未通过）
```

X-8a 实际值 `[0.1, 0.072, 0.02, 0.042]` 正是「新目标 − 当前位置」基准的结果
（BL 拿 42ms），证明该场景确实能区分两种基准。

### 5.2 改生产代码之后（绿）

```
VCrossShapeExperiment exit=0  PASS=43  FAIL=0
VTypingSpan           exit=0  PASS=9   FAIL=0
VHints                exit=0  PASS=11  FAIL=0
VPreviewRank          exit=0  PASS=6   FAIL=0
V-PROBES RESULT: ALL PASS
```

---

## 6. 变异测试（5 组，全部有红证据）

每次变异后脚本自动删除 `build\v2-probe\classes` 全量重编译；跑完立即恢复源码。

| 变异 | 改法 | 结果 | 命中断言 |
|---|---|---|---|
| M1 | 实验吸附判定改回 `calculateDirectionAlignment`（当前位置基准） | exit=1，1 个探针失败 | X-8a、X-8b |
| M2 | 结尾改回无条件 `reset()` | exit=1，1 个探针失败 | X-9b、X-9c、X-9d |
| M3 | 短跳分支时长也走 `crossShapeExperimentLength` | exit=1，9 个探针失败 | X-5b、X-5c、X-6c |
| M4 | `State.crossShapeExperiment` 默认值 false → true | exit=1，4 个探针失败 | X-1c、X-7b、X-7c、X-7e、X-7f、X-7h |
| M5 | 实验关（旧三档）也按 `> 0.075` 复位 | exit=1，1 个探针失败 | X-9f |

恢复后复跑：`VCrossShapeExperiment 43/0`、`V-PROBES RESULT: ALL PASS`（§7）。
源码中已确认无 `MUT-M` 残留（`grep -r "MUT-M" src/main/java` 无输出）。

---

## 7. 门禁 / D0 / 编译 / 打包

### 7.1 全量门禁（唯一权威入口，串行执行）

```
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo <worktree> -Libs D:\libs
GATE_EXIT=0
V-PROBES RESULT: ALL PASS
```

### 7.2 D0

```
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
D0_EXIT=0
```

### 7.3 编译

打包脚本输出：`[1/4] javac：37 个 .java，classpath 381 个 jar`（退出码 0）。

### 7.4 打包（只打包，未安装）

```
pwsh -NoProfile -ExecutionPolicy Bypass -File build\offline-build.ps1 `
  -Version 0.9.139-a-like-parity `
  -OutName neovide-cursor-0.9.139-a-like-parity.jar `
  -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar
```

**worktree 路径过长导致 javac 命令行超限**（`文件名或扩展名太长`）。
按 PROMPT「不改脚本编译方式」的约束，解决办法是临时
`subst X: <worktree 根>` 后用 `X:\build\offline-build.ps1` 运行，
脚本自身一行未改；打包后已 `subst X: /D` 移除映射。

核对结果：

```
dist/neovide-cursor-0.9.139-a-like-parity.jar   254,207 字节
<version>0.9.139-a-like-parity
<idea-version since-build="242" until-build="261.*" /
SHA256 a17661e9044ed7e1b549e8758461232e307029c1a0e985941372f1bde08651c7
默认值 State.crossShapeExperiment = false（源码复核）
```

jar 在 `dist/` 下，被 `.gitignore` 忽略，未纳入提交。

---

## 8. 未验证项（如实列出）

1. **未安装**：未执行 `install.ps1`，未在 IDEA 2026.1 实机运行。
2. **未做用户实机 A/B**：IDEA 与 VS Code 1.0.1 的同路径对照由用户完成。
3. **其他 IDE 未验**：PyCharm / 其他平台版本本轮未冒烟。
4. **观感未验证**：本报告只证明「语义与参数正确、实验关零差异、短跳零伤」，
   形状是否达到用户要求的相似度由用户验收。
5. **预览**：`AnimationPreview` 通过同一 `TrailCorner.jump()` 自动传导，
   X-7h 已验证 `crossPreview` 开启态出现成对 20ms；但预览的滞后场景未单独构造
   （预览 `pushTarget` 时当前位置不会滞后，故 X-8 的滞后场景只在 `SpringTrail` 链路构造）。

---

## 9. 不自评声明

**「90% 相似」由用户实机对照 VS Code 1.0.1 验收，本报告不自评、不写「手感已像 VS」。**
执行会话只保证：默认关、实验开时两处语义与 VS 1.0.1 一致、实验关逐位不变、
单行短跳零伤、门禁全绿、D0 零 diff、五组变异有红证据、默认关 jar 已产出。
