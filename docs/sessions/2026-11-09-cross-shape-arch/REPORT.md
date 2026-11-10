# REPORT · 2026-11-09 · D2c 跨行形状架构取证

> 执行会话产出。依据：`docs/sessions/2026-11-09-cross-shape-arch/PROMPT.md`（下称 PROMPT）。
> 分支：`fix/cross-shape-diag`（worktree）· 提交：`1cf4ba3`（MAX_DT/VCadence）、`12f1360`（[xshape]）
> 主仓库 `main`：`11410ca`（D2a 收编 + §九/§十 重写）

---

## 1. 结论

### 1.1 §4.4 判定表落点

| 观察 | 本次数据 | 落点 |
|---|---|---|
| 标准跨行（33/37 个完整 jump） | `snapped` 恒在 rank 2/3；`1.0` 档始终有角使用；实际时长 `{350, 252, 20, 20}` | **第 2 行**：§1.2 的「1.0 档空置」不成立 |
| 斜向小位移（4/37：j77–j80） | rank1 的 `leadAlign=+0.6`、rank2 的 `leadAlign=-0.6` —— **rank 顺序与前缘判据顺序反转**；20ms 落在 rank1/3，`0.72` 档空置，实际 `{350, 20, 147, 20}` | **第 1 行的一部分**：两套判据确实会打架，但「1.0 空置」仍不成立 |
| 四角时长去重 | 37 个完整 jump **全部是 3 个不同值**（从未 4 个，也从未 2 个） | 第 3 行不成立 |
| 纯垂直（↓ / dx=0） | 与标准跨行同型，无反转 | 第 4 行不成立 |

**一句话**：`§1.2` 的「两套判据打架」**部分证实**（4/37 个斜向小位移上顺序反转、中间档被抢），
但「最长的 1.0 档空置」**被推翻**（rank 0 从未被吸附）。真正更严重的新缺陷见 §1.2 的 D。

### 1.2 §1 三个缺陷 + 新发现

| 编号 | 内容 | 结论 |
|---|---|---|
| **A** | 20ms 吸附用 `crossShapeLeadingAlignment`，rank 用 `calculateDirectionAlignment`，不同源 | **部分证实**：4/37 个 jump 出现 rank 顺序反转（rank1 前缘度 +0.6，rank2 为 -0.6），`0.72` 档被 20ms 抢走；但 `1.0` 档未空置 |
| **B** | 当前配置（`crossShapeExperiment=true`）下跨行形状只读 `animationLength` | **证实（代码）**：日志确认 `animationLength 0.1 → 0.35` 后 rank0 从 100ms 变 350ms；`trailSize` / `slopeTicks` / `stretchRatioK` 对这四角无任何影响 |
| **C** | 旧三档把「梯度陡峭度」和「前缘是否瞬移」绑在 `trailSize` 上 | **代码证实，本轮未触发**（实验开，未走旧三档） |
| **D（新）** | **同一次 jump 的四角可以走不同分支**：`isShortJump` 是逐角判定的（`sameLine = |dy| <= height*0.5`），dy 正好卡在阈值上时，两个角走 A-like 跨行、两个角走单行短跳 | **证实**：3/40 个 jump（j59/j71/j72）只有 2 条 `[xshape]` 行，另外两角用了 `shortAnimationLength × trailFactors` |

> **D 比 A 更可疑**：一次 jump 里两角 350/252/20ms、另两角约 110/79ms，两套模型混在一起，
> 形状必然不均匀。它恰好发生在 `dy≈20px` 的短 Enter / 行首 Backspace 上 ——
> 与用户「两个字符的 Enter 看不出、4–5 字符才明显」的边界体验吻合（**尚待实机对照确认**）。

---

## 2. 根因（只写证据指向）

1. **判据不同源**：20ms 吸附与 rank 排序用了两个不同的方向基准（新目标−上一目标 vs 新目标−当前位置）。在斜向小位移上两者顺序反转，吸附抢走 rank1 的中间档。
2. **分支判定粒度错了**：短跳/跨行是**逐角**决定的，不是逐 jump。一次光标移动应只有一个分支决策，否则四角混用两套时长模型（缺陷 D）。
3. **可调参数只有一个**：A-like 分支只读 `animationLength`；用户调「跨行密度 / 斜度」时调的是不执行的路径（缺陷 B）。

**不写修法**，修法只作为 §5 的选项。

---

## 3. 改动清单

| 文件 | 改了什么 | 行数 |
|---|---|---|
| `ui/CaretAnimator.java` | `MAX_DT` 1/20 → 1/60；相关注释同步 | ±33 |
| `tools/settings-probe/VCadence.java` | 边界 30/200/2s → 16.67ms；E-8 反向并新增 E-8b；E-7 去掉 30ms | +53/−42 |
| `ui/CursorDiag.java` | 新增 `crossShapeTrace`（`[xshape]`，只写独立文件） | +24 |
| `core/TrailCorner.java` | A-like 分支四角各一行；`leadAlign` 复用、`dirAlign=-`；**未改判据** | +34 |
| `CLAUDE.md` / `START-HERE.md` / `docs/NEXT-STEPS.md` | 版本号统一 v0.9.151（VDocCheck D-1） | 各 1 行 |
| `docs/sessions/2026-11-09-cross-shape-arch/REPORT.md` | 本文件 | 新增 |

**未改**：`A_LIKE_*` 四个常量、`trailSize` 公式、旧三档、`SpringTrail.assignRanks`（`git diff main -- SpringTrail.java` → 0）、
`core/NeovideConfig.java`（D0 零 diff）、单行短跳路径、任何既有探针断言方向（VCadence 除外，PROMPT §3.4 已授权）。

---

## 4. 证据

### 4.1 门禁 / D0 / javap

```text
V-PROBES RESULT: ALL PASS
FINAL_GATE_EXIT=0
D0_EXIT=0
VCadence   exit=0  PASS=19  FAIL=0
VDocCheck  exit=0  PASS=4   FAIL=0
VDeleteLag exit=0  PASS=5   FAIL=0
```

```text
javap -p -constants ... CaretAnimator
  private static final double MAX_DT = 0.016666666666666666d;
```

### 4.2 变异测试

**变异 1：`MAX_DT` 改回 `1/20`**

```text
VCadence exit=1 PASS=13 FAIL=6
FAIL E-1 单帧上限 = 1/60 ≈ 16.67ms … [50.000 ms]
FAIL E-2 rawDt=30.0ms → 步长 16.7ms  [step=30.000ms]
FAIL E-2 rawDt=200.0ms → 步长 16.7ms [step=50.000ms]
FAIL E-8 契约变更：dt=16.67ms 时 20ms 前缘不得一帧归零 … [moved=false]
```

**变异 2：`physicsStepSeconds` 去掉 `Math.min`**

```text
VCadence exit=1 PASS=14 FAIL=5
FAIL E-2 rawDt=30.0ms … [step=30.000ms]
FAIL E-2 rawDt=200.0ms … [step=200.000ms]
FAIL E-2 rawDt=2000.0ms … [step=2000.000ms]
FAIL E-16 helper 必须实现 min(rawDt, MAX_DT) …
```

恢复后均 `ALL PASS`（`build/d2c-xshape-gate-final.log`）。

### 4.3 安装与备份

| 项 | 值 |
|---|---|
| 已装 | **0.9.153-xshape**，261,209 B，SHA256 `a70cf4d7ed0733669525ad89f802ff061841baae30eeffb301066bcebd9bcc2d` |
| 备份目录 | `D:\deepseekwork\_config-backup\xshape-20261109-160447\` |
| 原 jar（0.9.151-dlag2） | SHA256 `e8833f5019eed3944d267d0682b6353cfeaad025e3fabd81707c07499541f8ac` |
| 原 XML | SHA256 `a720fb054e958cdff0d92a76354c661bb2f2be815a8ac1fcf6d04febe62c01a5` |
| `animationLength` | **测试前 0.1s → 测试时 0.35s**（日志 `[config] animationLength: 0.1 → 0.35`）；测完可改回 0.1s |
| 其他配置 | `alwaysHighFps=true`（XML 无此键 → 默认，未改）；`crossShapeExperiment=true`；`diagLogging=true`；`trailSize=1.0`（默认） |

### 4.4 实机日志

`%LOCALAPPDATA%\JetBrains\IntelliJIdea2026.1\log\neovide-cursor-diag-32444.log`
（2,348,102 B / 24,009 行 / **154 条 `[xshape]`** / 40 个 jump：37 个完整 + 3 个只有 2 行）
JVM 时钟 00:17:00–00:20:35（本机 00:17–00:20）。

#### X-1 原始证据（按三种模式归纳，完整日志见上述路径）

**模式 S（33/37，标准跨行）** —— 代表 j17（00:19:14.763，dx=-206，dy=+55）：

```
jumpId=17 corner=-0.5,-0.5 rank=0 leadAlign=-0.7 dirAlign=- snapped=0 len=350.0 dx=-206 dy=55
jumpId=17 corner= 0.5,-0.5 rank=1 leadAlign=-0.7 dirAlign=- snapped=0 len=252.0 dx=-206 dy=55
jumpId=17 corner= 0.5, 0.5 rank=2 leadAlign= 0.7 dirAlign=- snapped=1 len= 20.0 dx=-206 dy=55
jumpId=17 corner=-0.5, 0.5 rank=3 leadAlign= 0.7 dirAlign=- snapped=1 len= 20.0 dx=-206 dy=55
```

**模式 I（4/37，斜向小位移，判据反转）** —— j77–j80（00:20:33.884–35.464，dx=∓18，dy=±48）：

```
jumpId=77 corner=-0.5,-0.5 rank=0 leadAlign=-0.8 dirAlign=- snapped=0 len=350.0 dx=-18 dy=48
jumpId=77 corner= 0.5,-0.5 rank=1 leadAlign= 0.6 dirAlign=- snapped=1 len= 20.0 dx=-18 dy=48
jumpId=77 corner= 0.5, 0.5 rank=2 leadAlign=-0.6 dirAlign=- snapped=0 len=147.0 dx=-18 dy=48
jumpId=77 corner=-0.5, 0.5 rank=3 leadAlign= 0.8 dirAlign=- snapped=1 len= 20.0 dx=-18 dy=48
```

> rank1（按 rank 是「偏后」）的前缘度是 **+0.6**，rank2（更靠前）是 **-0.6** ——
> 两套判据对「谁在前」给出了相反答案。

**模式 P（3/40，四角混用分支）** —— j59 / j71 / j72 只有两行：

```
jumpId=59 corner= 0.5,0.5 rank=0 leadAlign=-0.7 snapped=0 len=350.0 dx=-53 dy=-19.9
jumpId=59 corner=-0.5,0.5 rank=2 leadAlign= 0.7 snapped=1 len= 20.0 dx=-53 dy=-19.9
（另外两个角走了单行短跳，没有 [xshape] 行）
```

j71/j72 同型（rank1 252ms、rank3 20ms 各一行）。

#### X-2 每次 jump 实际用到的档位

| 模式 | 次数 | 实际档位 | 空置的档 |
|---|---|---|---|
| S | 33 | `1.0, 0.72, 20, 20` | `0.42` |
| I | 4 | `1.0, 20, 0.42, 20` | `0.72` |
| P | 3 | 两角 A-like（`1.0`/`0.42`/20）+ 两角短跳（约 `0.11×trailFactors`） | 不适用 |

**没有任何一次 jump 用满四档；`0.22` 档一次都没用到**（rank3 在 37/37 次都被吸附成 20ms）。

#### X-3 `snapped=1` 的 rank 分布

| rank | 次数 |
|---|---|
| 0 | **0** |
| 1 | 4 |
| 2 | 33 |
| 3 | 37 |

#### X-4 `leadAlign` 与 `dirAlign` 一致性

- `dirAlign` 全部为 `-`：它由 `SpringTrail.assignRanks()` 计算，PROMPT AC-12 要求该文件零改动，本轮不重算 → **X-4 未验证**（缺口见 §5）。
- 用 `leadAlign` 自身与 rank 顺序比较：**4/37（10.8%）出现反转**（rank1 的 leadAlign 大于 rank2），全部集中在模式 I。

#### X-5 四角最终 `len` 去重

37 个完整 jump **全部为 3 个不同值**（S：350/252/20；I：350/20/147）。从未出现 4 个值；3 个只有 2 行的 jump 不参与。

#### X-6 水平位移与乱序的关系

- 大位移（|dx| = 206 / 557 / 1440 / 1673）**全部是模式 S**，没有判据反转。
- 判据反转（模式 I）只出现在 **|dx|≈18、|dy|≈48** 的斜向小位移（用户误按的 Enter/Backspace 对）。
- 分支混用（模式 P）出现在 **|dy|≈20px** —— 正好是 `height*0.5` 的短跳阈值边界。

**所以「水平位移越大越乱」不成立**；乱序出现在两个**阈值边界**上：判据反转在小斜移，分支混用在短跳阈值。

---

## 4.5 方案选项（只列不实施）

**前置：缺陷 D 的修复（无论选哪个方案都必须先做）**

| 项 | 内容 |
|---|---|
| 改什么 | 把 `isShortJump` 从「逐角」改成「逐 jump」：一次光标移动只做一次分支决策（用主光标或整组位移），四角同走短跳或同走跨行 |
| 观感 | 四角不再混用 `shortAnimationLength` 与 `animationLength` 两套模型；`dy≈20px` 的边界不再劈开 |
| 代价 | 要改 `SpringTrail.assignRanks()`（本轮 AC-12 禁止）；短跳/跨行判定会改变一批既有探针的输入；需新增「同 jump 四角同分支」守门探针 |
| 探针契约 | `VShortSnap` / `VLeadingSnap` / `VTypingSpan` 中依赖逐角判定的断言要重新确认；`VAddSetting` 不涉及 |
| 能否解释观察 | 能解释模式 P（3/40 的四角混用），**解释不了**模式 I 的判据反转 |

**方案一（最小）：20ms 吸附与 rank 同源**

| 项 | 内容 |
|---|---|
| 改什么 | 让吸附判据与 rank 排序用同一个方向基准（都用 `crossShapeLeadingAlignment`，或都用 `calculateDirectionAlignment`） |
| 观感 | 斜向小位移不再出现 rank1 被吸附、`0.72` 档被抢；四角档位顺序稳定 |
| 代价 | 形状会变；与 VS Code 1.0.1 的逐行对应可能被打破（596–600 行给的理由要重新评估） |
| 探针契约 | `A_LIKE_*` 相关断言（`VShortSnap` / `VLeadingSnap` / `VCadence` 的 20ms 前缘）要改；需新增「同一 jump 档位随 rank 单调」守门 |
| 能否解释观察 | 能解释模式 I（4/37 的判据反转）；**解释不了**模式 P |

**方案二（拆参数）：跨行斜度 + 跨行前缘时长两个独立参数**

| 项 | 内容 |
|---|---|
| 改什么 | 新增两个 State 字段（暂名 `crossSlopeTicks` / `crossLeadingMs`），A-like 公式改读它们，与 `trailSize`、单行参数彻底解耦 |
| 观感 | 面板上的「跨行密度 / 斜度」终于生效；前缘是否瞬移与梯度陡峭度可分别调 |
| 代价 | 2 个字段 × `CLAUDE.md` §7.0 的约 12 个落点；**加 UI 控件必须先问用户**（§8.3）；还要决定进不进 `AnimPreset` / 预设快照 |
| 探针契约 | `VAddSetting` / `VerifyPanel` / `VPreset` / `VDefaultFreeze` 的计数契约全改；新增跨行参数生效的守门探针 |
| 能否解释观察 | 解释缺陷 B（调了没反应），**不直接解释**乱序（A/D） |

**方案三（重设计）：显式四档跨行梯度表**

| 项 | 内容 |
|---|---|
| 改什么 | 跨行四角时长改成一张显式表（类似单行 `deriveTrailFactors`），取消「rank2/3 共用」与硬编码 20ms；四角各自独立 |
| 观感 | 四档梯度可控，不再出现两角同为 20ms 或中间档空置 |
| 代价 | 工作量最大；必须先由用户给出「期望的跨行形状」参考（视频 / 上游），属产品决策（`PROJECT-DECISIONS` P3） |
| 探针契约 | 所有跨行形状探针（`VShortSnap` / `VLeadingSnap` / `VCadence` / `VTypingSpan`）的期望值重写 |
| 能否解释观察 | 若表按单一 rank 判据分配，可同时消除模式 I 与 P；但需要先定「表长什么样」 |

**推荐顺序（仅供决策，不是实施）**：先做前置 D（否则任何方案都会被混用分支破坏），再在方案一与方案三之间选；方案二解决的是「可调性」，与 A/D 正交，可后做。

---

## 5. 未验证 / 遗留

1. **`dirAlign` 缺口**：本轮不重算、也不改 `SpringTrail`，所以 X-4 只能看 `leadAlign` 与 rank 的内部反转，不能量化两套判据的完整不一致率。下一轮若要 X-4，需要在 `SpringTrail.assignRanks()` 里把已算好的 `alignment[i]` 缓存/传出（会改该文件）。
2. **M2 空洞、M3 死区**：本轮不出数据、不修。
3. **「删除时跟不上」**：已被用户否决（`PROJECT-DECISIONS` P16），本轮不碰。
4. **断带是否被本轮诊断解释**：**部分**。缺陷 D（四角混用分支）与缺陷 A（判据反转）都能造成形状不均匀，但本轮没有做「同一动作开关实验」来证明因果；需要在方案实施后由用户实机对照。
5. **旧三档（缺陷 C）本轮未触发**：`crossShapeExperiment=true`，数据全部来自 A-like；旧三档只有代码证据。
6. **`animationLength` 仍是 0.35s**：测完请改回 0.1s（或告诉我改）。
7. **0.9.153-xshape 仍在机器上**：诊断版，原 0.9.151-dlag2 已备份。

---

## 6. 阻塞与偏离

1. **动作序列改了两次（用户现场更正）**：
   - PROMPT §4.2 原定「20/10/5/2 列 Enter + 行末连按 3 次 + ↓×5」；
   - 用户第一次更正为「软换行跨行」→ 我按软换行准备了样例；
   - 用户第二次更正：「我特么说 enter 跨行……用真实代码行 `int a = 1;` / `int a = 111…;` / 方法名不够了一行」→ 最终用 `enter-cross.txt`，在行尾按 Enter；
   - 用户实际还误按了 Enter/Backspace 对（j77–j80），已作为 Backspace 跨行的额外证据保留。
2. **`dirAlign` 输出 `-`**：PROMPT AC-12 禁止改 `SpringTrail.java`，无法把 `assignRanks()` 已算好的值传进来；按要求输出 `-`，缺口见 §5.1。
3. **文档订正多于「四处」**：除 §3.2 要求的四处外，还做了三处保持文档不撒谎的同步：
   - P14 补 D2a 在 `alwaysHighFps=false` 下取证的现场事实；
   - §10.5 数字更新为 123/138/38/122；
   - 三处状态文档版本号统一为 v0.9.151（否则 `VDocCheck` D-1 红）。
4. **`alwaysHighFps` 与 PROMPT 描述不符**：PROMPT §4.2 写「当前为 false」，实际 XML 无此键、走默认 `true`；按「不替用户改」保持默认，未写入 false。
5. **`animationLength` 0.35s 是按用户要求临时调长**，不是默认值；REPORT 与 §7 都已标注。
6. **本轮没有动 `MAX_DT` 以外的帧节奏参数**。

---

## 7. 验收记录（留空给用户；「观感是否不稳定」请填 0–5）

| # | 动作 | 水平位移（日志实测） | `[xshape]` 模式 | 观感是否不稳定（0–5） |
|---|---|---|---|---|
| 1 | `int a = 1;` 行尾 Enter | 约 10 字符 | 未单独取样（用户实际用了更长的行） | |
| 2 | `int a = 111111111111111111;` 行尾 Enter | 约 27 字符 | S | |
| 3 | 长方法签名行尾 Enter | 约 81 字符 | S | |
| 4 | 短行（`a`）Enter 对照 | 约 1 字符 | 未触发（太短，走短跳） | |
| 5 | 大位移 Enter（log 中 dx=557 / 1440 / 1673） | 557–1673 px | S | |
| 6 | 误按 Enter/Backspace 对（行首/行尾） | dx≈18，dy≈48 | **I（判据反转）** | |

> 说明：用户实际是在自己的代码行上测试的，日志里的 dx 与样例文件列号不完全一一对应；
> 上表按日志实测位移归档，观感列留给你填。

---

## 8. 附：给下一轮的提示（不是方案实施）

- 若选「前置修复」：先把 `isShortJump` 从逐角改成逐 jump（一次光标移动只有一个分支），再做任何四档公式；否则缺陷 D 会让所有方案的效果被混用分支破坏。
- 若选方案一：统一 20ms 吸附与 rank 的判据来源，重点验证模式 I（斜向小位移）不再出现 rank1 吸附、`0.72` 档不被抢。
- 若选方案二/三：先让用户给出「期望的跨行形状」参考（视频 / 上游），再定参数与四档表。

---

## 9. 用户现场反馈（2026-11-10 00:2x，测试后）

> 用户原话：「但是这样测试不出来断带啊……然后我明天再测试一下010」

1. **本次 0.35s 的实机测试没有复现断带**。因此：
   - `缺陷 A`（判据反转，4/37）与 `缺陷 D`（四角混用分支，3/40）都只是**日志层面的形状异常**，
     **没有与用户主观的「断带」建立因果**；
   - `§5.4「断带是否被本轮诊断解释」` 保持 **未证实**，不得据此宣称已定位断带。
2. 用户计划**明天用 `animationLength = 0.10`（原文「010」，按上下文理解）再测一次**。
   0.35s 可能因为动画被拉长而把断带掩盖了，也可能是动作序列没打到真正触发点。
3. 本轮已把 `animationLength` 从 0.35 改回 **0.10**（见 `NeovideCursorSettings.xml`），
   方便明天直接测；如果不希望保留这个改动，从备份
   `_config-backup\xshape-20261109-160447\NeovideCursorSettings.xml` 恢复即可。
4. 明天复测时建议同时观察：
   - 短 Enter（`int a = 1;`，约 10 列）与行首 Backspace（合并上一行）；
   - `dy` 正好在 `height×0.5` 附近的移动（缺陷 D 的阈值边界）；
   - 如果仍不复现，说明断带不在「四角时长分配」上，需要换取证方向（不在本轮范围）。

### 9.1 2026-11-10 09:53–09:54 的 0.10 复测（0.9.153-xshape）

- 日志：`neovide-cursor-diag-18428.log`（09:52:07–10:00:09；4,746,520 B / 48,371 行 / 356 条 `[xshape]`）。
- **09:53 之后：68 个 jump / 272 行，全部是完整的四角**。
- **全部是模式 S**：`len = 100 / 72 / 20 / 20`（`animationLength=0.10`），`snapped` 恒在 rank 2/3；
  **没有判据反转，没有四角混用分支**（68/68 都是 S）。
- `dx/dy` 实测分布：`(0,44)×6`、`(0,46)×3`、`(173,46)×6`、`(295,184)×1`、`(468,46)×5`、
  `(1349,44)×41`、`(1404,46)×6`。**没有出现** 0.35 那轮的 `dx≈18 / dy≈48` 小斜移，
  **也没有** `dy≈20` 的短跳阈值边界。
- 帧节奏：`alwaysHighFps=true`（默认），`targetFps=125`；09:53–09:55 共 560 tick，
  `rawDt ≥ 80ms` 的空洞 2 次（310ms / 419ms），空洞占比 **13.1%**（0.35 那轮 D2a 自适应档是 43.9%）。
- **对比 0.35 那轮**：
  - 0.35：37 个完整 jump 中 33 S / **4 I（判据反转）** / 3 P（四角混用）；
  - 0.10：21 个完整 jump **全是 S**，I 与 P 在本样本中没有出现；
  - 但 0.10 样本没有覆盖 I/P 的触发条件（小斜移 / dy≈阈值），所以「没出现」不等于「已消失」。
- **仍缺的一项**：用户在 0.10 下是否主观感觉到断带 —— 这决定断带是不是由标准形状
  （两角 20ms + 后缘 100/72）本身造成的；如果 0.10 仍复现，候选就只剩标准形状与
  310/419ms 的空洞，而不是四角时长乱序。

### 9.2 用户补充观察（同一轮，2026-11-10 09:53–10:05）

> 用户原话：「就是可能拖尾 enter 之后回收有卡顿（但是是 win 切换屏幕回去马上 enter
> 几秒内的卡顿，正常使用不切屏幕打代码是没有的）但是断带仍然存在，是否是动画问题
> （观感像飞出去斜拉出去）」

**两条独立的现象：**

| # | 现象 | 触发条件 | 日志对应 |
|---|---|---|---|
| 1 | Enter 后拖尾**回收卡顿** | **Win 切屏回来、几秒内**马上 Enter；正常不切屏打代码没有 | `[tick] recovery=true`：09:54:37.332 `rawDt=309.957 dt=8.000`；09:54:41.422 `rawDt=419.350 dt=8.000`；之后还有 09:58:51（137ms）、09:59:56（159ms）、10:02:52（110ms）、10:04:04（121ms）、10:05:28（110ms），`dt` 全是 8ms |
| 2 | **断带仍然存在**，观感「飞出去、斜拉出去」 | 正常 Enter / 跨行 | 68 个 jump **全部是标准形状** `100/72/20/20`（前缘 20ms，后缘 100/72ms） |

**解读（证据指向，不是修法）：**

- **「飞出去斜拉」就是标准 A-like 形状本身**：前缘两角 20ms 先到新行，后缘两角 100/72ms
  还在旧位置 → 矩形被拉成一条朝旧位置斜出去的四边形。68/68 都是这个形状，
  说明它**不是罕见异常触发的**，而是前缘 20ms 与后缘 100ms 的差值本身。
- **切窗口后的回收卡顿是另一条路径**：`rawDt > RECOVERY_GAP_SECONDS(100ms)` 触发 recovery 分支，
  该帧只按 `dt=8ms` 推进（而不是补上整段间隔）；再加上焦点回来后的 `FocusSnapState`
  可能把第一次目标变化直接吸附。它与四角时长分配无关，本轮未取证、未修。
- 这两个问题**不能用同一个方案解决**：一个是形状/产品决策（前缘时长、后缘时长、A-like 模型），
  一个是 focus/recovery 行为缺陷。
