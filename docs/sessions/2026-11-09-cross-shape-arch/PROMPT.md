# PROMPT · 2026-11-09 · D2c：跨行形状架构缺陷取证（两套判据打架 + 形状不可调）

> 状态：待执行
> 角色：执行会话。**本轮只取证 + 出方案，不改形状行为。**
> 仓库：`D:\deepseekwork\neovim-cursor-pr`
> 自包含：本文件就是全部依据。引用处都给了文件 + 行号。

---

## 0. 这一轮为什么又换方向（必读）

前两轮的目标都被用户当场否决，原因都是**决策会话定错了**：

| 轮次 | 定的目标 | 用户否决原话 |
|---|---|---|
| D2a（`docs/sessions/2026-11-09-delete-lag/`） | 「删除时拖尾跟不上」 | 「不是解决我的痛点吗（断带不流畅）？怎么修复一个我不关心的了」 |
| D2b（`docs/sessions/2026-11-09-breakband-maxdt/`） | 帧节奏 / `MAX_DT` | 「40也没改善啊但是我同意改回去」 |

**D2b 的 PROMPT 作废**（§3 第 3 条要给它加作废标注）：它的 §3 测试清单被用户指出
设计有误 —— 两个字符的 Enter 位移太小，看不出断没断。

用户 2026-11-09 第三次把范围讲清楚了（逐字）：

> 「测试有问题，只有enter拖尾在拉长时候不稳定假如就两个字符enter下一行很难看出来断了至少有4-5字符给他拉长时间吧我越来越怀疑是形状和密度和斜度公式绑死在一起的问题了（就是那个跨行密度实际是两个跨行斜度和跨行密度拖尾）调小了很难看 你这轮重新看一下架构吧」

拆成约束：

| # | 用户说的 | 本轮怎么对待 |
|---|---|---|
| 1 | **只有 Enter**，拖尾**在拉长时候**不稳定 | 范围锁定「跨行 / 大跨度」那一条分支，不碰单行短跳 |
| 2 | 两个字符的 Enter **看不出来**，至少 4–5 字符 | §4.2 的取证动作必须给足水平位移；D2b §3 的测试清单**作废** |
| 3 | 「给他拉长时间吧」 | 取证时把 `animationLength` 临时调长（§4.2 第 2 步），让形状慢放可见 |
| 4 | 怀疑**形状 / 密度 / 斜度公式绑死** | §1 已查实，比「绑死」更严重：当前配置下这三个参数**全都不生效** |
| 5 | 「调小了很难看」 | 已查实原因（§1.4）；**不得建议降 `trailSize`**（`PROJECT-DECISIONS` §九 禁止） |
| 6 | 「重新看一下架构」 | §1 就是架构诊断；本轮产出是**取证 + 方案选项**，不是直接改形状 |

**本轮不做任何形状行为改动。** 形状是观感决策，必须用户看过方案再定（`CLAUDE.md` §8.4 四-L）。

---

## 1. 架构诊断（决策会话已查实，附行号；执行会话开工先逐条复核）

### 1.1 跨行走哪条分支，取决于一个实验开关

`core/TrailCorner.java` 的 `jump()` 里有三条互斥路径（单行短跳已提前 `return`，不在本轮范围）：

```
476  } else if (crossShapeExperiment) {      // ← 用户当前配置走这条
491        animationLength = crossShapeExperimentLength(width, height, centerX, centerY, rank);
496  } else {                                 // ← 旧三档（实验关时才走）
501        double leading = config.animationLength * clamp(1f - config.trailSize, 0f, 1f);
```

用户当前配置 `crossShapeExperiment=true`
（`%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml`）
→ **走 A-like 分支**。

### 1.2 缺陷 A（主）：两套对齐度判据打架，且有两段注释互相矛盾

`jump()` 内 487–490 行的注释：

> 为什么对齐度用生产方法 `calculateDirectionAlignment`：它正是 `SpringTrail.assignRanks()`
> 给本角定 rank 时用的同一份对齐度。用它判断「是不是前缘」**保证吸附角与最高 rank 角一致，
> 不会出现「rank 说它最靠前、吸附判据说它不是」的两套判据打架**。

而它实际调用的 `crossShapeExperimentLength`（605–613 行）用的是另一个方法，
其注释（596–600 行）写：

> **2026-11-07 起实验路径的方向基准换成 `crossShapeLeadingAlignment`（新目标 − 上一目标）**，
> 与 VS Code 1.0.1 的 `jump()` 一致；不再使用 `calculateDirectionAlignment`。
> 后者仍是 rank 排序与单行路径的判据，语义不动。

**两段注释直接矛盾**：487–490 声称用同一份判据来避免打架；596–600 说 2026-11-07 已换成
不同基准，而 rank 仍用旧基准。即**那个被明确担心过的「两套判据打架」已被重新引入，
且上面那段注释没有同步更新。**

实际代码（605–613 行）：

```java
double leadingAlignment = crossShapeLeadingAlignment(...);   // 基准：新目标 − 上一目标
if (leadingAlignment > A_LIKE_LEADING_ALIGNMENT_THRESHOLD) { // 0.5
    return A_LIKE_LEADING_ANIMATION_LENGTH;                  // 20ms
}
int i = clamp(rank, 0, 3);
return config.animationLength * A_LIKE_TRAIL_FACTORS[i];     // rank 来自 calculateDirectionAlignment
```

**后果（待取证确认）**：「哪个角拿 20ms」与「哪个角拿 `1.0 / 0.72 / 0.42 / 0.22`」
由两套判据决定。两者不一致时，可能 rank 0 的角拿了 20ms，于是 `1.0`（最长）
这一档**没有任何角使用**，四角实际时长乱序 → 拉伸期形状不可预测。
这与用户「只有 Enter、拉长时候不稳定、位移要够大才看得出」**完全吻合**：
Enter 是斜向位移（x 回行首 + y 下一行），两套判据最容易分叉。

### 1.3 缺陷 B：当前配置下跨行形状在面板上**完全不可调**

`crossShapeExperimentLength`（605–613 行）只读 `config.animationLength`，
加两个硬编码常量。592–593 行注释自认「**刻意不读 `trailSize`，也不读单行参数**」。

| 面板控件 | A-like 开（当前） | A-like 关（旧三档） |
|---|---|---|
| 「跨行密度」`trailSize` | **不读** | 读：`leading = animationLength × (1 − trailSize)` |
| 「斜度」`slopeTicks` | **不读** | 不读（只服务单行短跳） |
| 「拉伸强度」`stretchRatioK` | **不读** | 不读（只服务单行短跳） |
| 「动画时长」`animationLength` | 读（整体缩放） | 读 |

→ **用户调「跨行密度 / 斜度」时，调的是一条当前不执行的代码路径。** 这是「调了没反应」
与「调小了很难看」的根源之一。

### 1.4 缺陷 C：旧三档本身把两个语义绑在一个参数上（= 用户的怀疑）

旧三档（501–536 行）：

```
leading  = animationLength × (1 − trailSize)
rank >= 2 → leading
rank == 1 → (leading + trailing) / 2
rank == 0 → trailing = animationLength
```

两个问题：

1. **四角只有 3 个不同时长** —— `rank 2` 与 `rank 3` 共用 `leading`。
   所以旧三档的形状是「两角并在一起」的梯形，不是四档梯度。
2. **`trailSize` 同时决定两件事**：
   - 梯度陡峭程度（= 用户说的「斜度」）；
   - 前缘是否瞬移（`trailSize=1.0` → `leading=0` → `rank>=2` 两角 **0ms**，
     `core/DampedSpring.java:96` 的 `animationLength <= dt` 必然命中 → 每帧瞬移）。

   调小 `trailSize` 会把四角拉向同一时长 → 梯度消失 → 纯平移（用户：「调小了很难看」）。
   **这正是 `CLAUDE.md` 陷阱 1「一个字段承担两个职责」。**

### 1.5 已被实测否决、本轮不要再碰

| 方向 | 否决依据 |
|---|---|
| 改帧率 / `targetFps` / 降帧率 | 用户零代码实验：125fps 与 ≈64fps 观感无差异（`PROJECT-DECISIONS` §十 P12） |
| `MAX_DT = 16.67ms` 作为断带解 | 用户：「40也没改善啊」 |
| 固定物理步长 | 0.9.147 无收益，已撤回 |
| **降 `trailSize` 修形状** | 用户拍板禁止（`PROJECT-DECISIONS` §九） |
| 半边拖尾 / 前缘硬吸附 | 2026-11-01 三版实机全部不可行 |
| 撤回 A1 精确等待 | 用户判定有用（P13） |

---

## 2. 目标

**把跨行（Enter / 大跨度）那一帧四角实际拿到的时长测出来，证实或推翻 §1.2 的
「两套判据打架导致时长乱序」，并给用户 2–3 个形状方案选项（含各自代价），不改行为。**

---

## 3. 第一步：收尾前两轮的遗留

1. 合并 D2a 分支 `fix/delete-lag-diag`（`1ff2007`）到 `main`（带 `VDeleteLag` 与 `[dlag]` 诊断）。
   应为快进；要求真实 merge → **停下报告**（P19）。合并后重量探针数并更新 `CLAUDE.md` §二。
2. **不要** cherry-pick `c888cba`（基于旧 `CLAUDE.md`，会写回已不成立的话）。
   从 `git show c888cba:docs/PROJECT-DECISIONS.md` 取内容，手工重写 §九 / §十 到 `main`，
   搬运时订正四处：
   - P12 补注：禁止范围仅限「拿帧率 / 节奏参数试错」；
   - P12 补实测：用户「0.9.140（`MAX_DT=16.67ms`）也没改善」→ **单帧塌缩不是主因**；
   - P16 改为：「删除跟不上」已被用户否决，降级为次要项；
   - 删掉「代码不在 main 上」相关表述（D1 已完成）。
3. 把 `docs/sessions/2026-11-09-delete-lag/PROMPT.md`、
   `docs/sessions/2026-11-09-breakband-maxdt/PROMPT.md`（**在其顶部加一行
   「状态：已作废 —— 测试设计有误（两字符 Enter 位移太小），见 2026-11-09-cross-shape-arch §0」**）
   与本文件一并提交进 `main`。
4. **`MAX_DT` 恢复到 `1.0 / 60` 照做**（用户已授权「我同意改回去」），但：
   - 报告里**不得**写成「断带修复」；
   - `tools/settings-probe/VCadence.java` 的边界断言从 `1/8/30/50/50ms` 改回
     `1/8/30/200ms(+2s)` 口径；**E-8 反向**（原断言「50ms 上限下 `dt≥20ms` 时前缘一帧归零」
     是期望行为 → 改为断言「`dt = 20ms` 时 A-like 20ms 前缘**不得**一帧归零」），
     旁边写清「契约变更，非缺陷：把断带登记成『已知取舍』是错的，用户 2026-11-09 授权改回」；
   - **E-16 保留不动**（禁止固定步长常量复活）；
   - 两组变异测试照做：改回 `1/20` → E-8 必须红；`physicsStepSeconds` 去掉 `Math.min` →
     边界断言必须红；恢复后均 `ALL PASS`。

---

## 4. 第二步：跨行四角时长取证（**本轮核心**）

### 4.1 要加的诊断（只加日志，不改判据）

在 `TrailCorner.jump()` 走 **A-like 分支**时，每次 `jump` 对**四个角各输出一行**，
门控在现有 `diagLogging`，写进 D2a 已有的独立诊断文件（不要刷 `idea.log`）：

```
[xshape] <时间戳> jumpId=<同一次 jump 的序号> corner=<relX,relY> rank=<0..3>
         leadAlign=<crossShapeLeadingAlignment 的值> dirAlign=<calculateDirectionAlignment 的值>
         snapped=<0|1> len=<本角最终 animationLength ms>
         dx=<destX-previousDestX> dy=<destY-previousDestY>
```

硬约束：

1. **不得新增任何对齐度计算** —— `leadAlign` / `dirAlign` 必须复用本帧已经算出的值；
   若 `dirAlign` 在 `jump()` 里拿不到（它在 `ui/SpringTrail.java` 的 `assignRanks()` 里算），
   则**把已算好的值传进来或缓存**，不要重算（会改变调用次数契约，一批既有探针会红）。
   做不到就输出 `dirAlign=-`，并在 REPORT §5 写明缺口。
2. `jumpId` 必须让四行能聚成一组。
3. `diagLogging=false` 时额外开销只能是一个 boolean 判断（不许先拼字符串再判断）。
4. **不改** `A_LIKE_TRAIL_FACTORS` / `A_LIKE_LEADING_ANIMATION_LENGTH` /
   `A_LIKE_LEADING_ALIGNMENT_THRESHOLD` / `A_LIKE_VELOCITY_RESET_THRESHOLD` / 任何判据。

### 4.2 实机取证（动作按用户的要求重新设计）

> D2b §3 的测试清单**作废** —— 用户指出两个字符的 Enter 位移太小看不出来。

1. 打包 `0.9.153-xshape`，备份当前 jar 与配置 XML 后安装（文件名必须是
   `jetbrains-neovide-cursor-0.9.8.jar`），启动后读 jar 内 `plugin.xml` 确认版本。
2. **临时把动画时长调长**（用户要求「给他拉长时间吧」）：在设置页把
   `animationLength` 调到 **0.35s**（走派生副本，**不要改内置预设**）。
   REPORT 要记下调整前后的值，并提醒用户测完可以改回。
3. `crossShapeExperiment` 保持**开**（当前配置），`diagLogging` 保持开，
   `alwaysHighFps` **不要替用户改**（当前为 `false`，照原样）。
4. 动作序列，每个之间停 2 秒：
   - 光标放在一行的**第 20 列以后**，按 Enter（水平位移 ≥ 20 字符，远超用户说的 4–5）；
   - 第 10 列按 Enter；
   - 第 5 列按 Enter；
   - 第 2 列按 Enter（用户说这个看不出来，作对照）；
   - 行末按 Enter 连续 3 次；
   - ↓ 连按 5 次（纯垂直、无水平位移，作对照组）。
5. 导出诊断日志（`neovide-cursor-diag-<pid>.log`）。

### 4.3 必须给出的数字

| 编号 | 要给的 | 判什么 |
|---|---|---|
| X-1 | 每次 Enter 的四行 `[xshape]`：`rank` / `leadAlign` / `dirAlign` / `snapped` / `len` | 原始证据 |
| X-2 | **每次 jump 里四角实际用到了 `A_LIKE_TRAIL_FACTORS` 的哪几档**（例如「只用了 0.42 / 0.22，1.0 与 0.72 空置」） | 直接判定 §1.2 的乱序 |
| X-3 | `snapped=1` 的角的 `rank` 分布 | 20ms 若落在 rank 0/1 上，说明两套判据分叉 |
| X-4 | `leadAlign` 与 `dirAlign` 的符号 / 大小是否一致（按角统计不一致比例） | 量化「打架」程度 |
| X-5 | 四角最终 `len` 去重后有几个不同值 | 旧三档只有 3 个；A-like 理论上 ≤4，实测是几个 |
| X-6 | 水平位移（第 20 / 10 / 5 / 2 列）与乱序是否相关 | 对上用户「4–5 字符才看得出」 |

### 4.4 判定表（REPORT §1 必须说明落在哪一行）

| 观察 | 结论 | 下一轮方向 |
|---|---|---|
| `snapped=1` 常落在 rank 0 或 1 上，且 `1.0` / `0.72` 档空置 | **§1.2 成立**：两套判据打架导致时长乱序 | §5 方案一或二 |
| `snapped=1` 恒落在 rank 3（或 2、3），`1.0` 档始终有角使用 | §1.2 推翻 | 转查 `SpringTrail.assignRanks()` 的稳定性与 tiebreak |
| 四角 `len` 去重后只有 2 个值 | 梯度几乎消失 | §5 方案三（形状公式重设计） |
| 纯垂直（↓ 连按）也乱序 | 与水平位移无关 | 查 `crossShapeLeadingAlignment` 的归一化（除以 width/height 那一步） |

**不要替用户判定观感。**

---

## 5. 第三步：出方案，不实施

基于 §4 的数字，在 REPORT 里给用户 **2–3 个方案**，每个都要写
「改什么 / 观感会怎样变 / 代价 / 要动哪些探针契约」。候选（可增补，**不得自行实施**）：

| 方案 | 内容 | 已知代价 |
|---|---|---|
| **一（最小）** | 让 20ms 吸附判据与 rank 判据同源（两者都用 `crossShapeLeadingAlignment`，或都用 `calculateDirectionAlignment`），消除乱序 | 会改变形状；`A_LIKE_*` 相关探针契约要改；与 VS 1.0.1 的逐行对应关系可能被打破（596–600 行给的理由要重新评估） |
| **二（拆参数）** | 把跨行形状从硬编码常量改成**两个独立的跨行参数**：跨行斜度（梯度陡峭度）+ 跨行前缘时长（是否瞬移），与单行参数、与 `trailSize` 彻底解耦 | 加 2 个 State 字段 = `CLAUDE.md` §7.0 的约 12 个落点 × 2；要加 UI 控件（**必须先问用户**，§8.3）；`VAddSetting` / `VerifyPanel` / `VPreset` / `VDefaultFreeze` 的计数契约都要改 |
| **三（重设计）** | 跨行四角时长改成「四档独立梯度」的显式表（类似单行的 `deriveTrailFactors`），不再有「rank 2/3 共用一个值」和「硬编码 20ms」 | 工作量最大；要先定「跨行的期望形状到底长什么样」—— 这是产品决策，必须用户给参考（`PROJECT-DECISIONS` P3：以上游参考实现 + 用户批注为准，纯文字描述不作唯一依据） |

**每个方案必须附一句「它能不能解释用户观察到的『只有 Enter、拉长时不稳定』」** ——
解释不了的方案不要列。

---

## 6. 验收标准

| 编号 | 标准 | 怎么验 |
|---|---|---|
| AC-1 | D2a 分支并入 `main`，非真实 merge | `git rev-list --left-right --count main...fix/delete-lag-diag` → `0 0` |
| AC-2 | `c888cba` 未被 cherry-pick；§九/§十 以重写方式进入 `main`，四处订正都做了 | `git log main --oneline` + 读文件 |
| AC-3 | D2b 的 PROMPT 顶部已加作废标注 | 读文件 |
| AC-4 | `MAX_DT == 1.0 / 60`；`PHYSICS_STEP_SECONDS` 不存在 | `grep` + `javap` 确认常量 `0.016666…` |
| AC-5 | `VCadence` E-8 已反向并写明理由；两组变异输出已贴 | 读探针 + REPORT §4 |
| AC-6 | `[xshape]`：A-like 分支每次 jump 输出四行，可按 `jumpId` 聚组 | 日志样本 |
| AC-7 | **未新增任何对齐度计算**；`dirAlign` 拿不到就输出 `-` 并在 §5 写缺口 | 代码审查 + 既有探针全绿 |
| AC-8 | X-1~X-6 六个数字都给了；算不出的写「未验证」并说明缺什么 | REPORT §4 |
| AC-9 | REPORT §1 说明 §4.4 判定表落在哪一行 | REPORT |
| AC-10 | §5 给了 2–3 个方案，每个含「改什么/观感/代价/探针契约」+ 能否解释用户观察 | REPORT |
| AC-11 | 全量门禁 `ALL PASS`、`GATE_EXIT=0`、`D0_EXIT=0` | §7.1 |
| AC-12 | **未改任何形状行为**：`A_LIKE_TRAIL_FACTORS` / `A_LIKE_LEADING_ANIMATION_LENGTH` / `A_LIKE_LEADING_ALIGNMENT_THRESHOLD` / `trailSize` 公式 / 旧三档 / `assignRanks` 全部零改动 | `git diff main -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/ src/main/java/com/github/yyyolo7a79/neovidecursor/ui/SpringTrail.java` |
| AC-13 | `0.9.153-xshape` 已打包、备份、安装，SHA 与路径写进 REPORT | REPORT §4 |

---

## 7. 必跑命令

### 7.1 门禁 + D0（**不许并发**）

```bash
R="D:/deepseekwork/neovim-cursor-pr"
git -C "$R" branch --show-current
git -C "$R" log -1 --oneline
pwsh -NoProfile -ExecutionPolicy Bypass -File "$R/tools/settings-probe/build-v-probes.ps1" -Repo "$R" > "$R/build/d2c-xshape-gate.log" 2>&1
G=$?; grep -E 'V-PROBES RESULT|FAIL' "$R/build/d2c-xshape-gate.log"; printf 'GATE_EXIT=%s\n' "$G"
git -C "$R" diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java; printf 'D0_EXIT=%s\n' "$?"
```

### 7.2 复核 §1 的诊断（开工第一件事）

```bash
cd /d/deepseekwork/neovim-cursor-pr
sed -n '476,537p' src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java
sed -n '583,614p' src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java
grep -n "A_LIKE_TRAIL_FACTORS\|A_LIKE_LEADING_ANIMATION_LENGTH\|A_LIKE_LEADING_ALIGNMENT_THRESHOLD\|A_LIKE_VELOCITY_RESET_THRESHOLD" src/main/java/com/github/yyyolo7a79/neovidecursor/core/TrailCorner.java
grep -rn "calculateDirectionAlignment" src/main/java --include=*.java
```

### 7.3 基线核对

```bash
cd /d/deepseekwork/neovim-cursor-pr
git rev-list --left-right --count main...fix/delete-lag-diag
ls tools/settings-probe/V*.java | wc -l
ls tools/settings-probe/*.java | wc -l
find src/main/java -name '*.java' | wc -l
unzip -p "$APPDATA/JetBrains/IntelliJIdea2026.1/plugins/neovide-cursor-pawamamama/lib/jetbrains-neovide-cursor-0.9.8.jar" META-INF/plugin.xml | grep -o "<version>[^<]*"
cat "$APPDATA/JetBrains/IntelliJIdea2026.1/options/NeovideCursorSettings.xml"
```

### 7.4 打包

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File build\offline-build.ps1 `
  -Version 0.9.153-xshape `
  -OutName neovide-cursor-0.9.153-xshape.jar `
  -BaseJar D:\deepseekwork\neovim-cursor-pr\dist\jetbrains-neovide-cursor-0.9.14-conclusion.jar
```

---

## 8. 非目标

1. **不改任何形状行为**（见 AC-12）。
2. 不实施 §5 的任何方案 —— 等用户选。
3. 不加 UI 控件（方案二若被选中，加控件前必须问用户，`CLAUDE.md` §8.3）。
4. 不动 `trailSize` 的值，也不建议降低它（`PROJECT-DECISIONS` §九）。
5. 不改单行短跳路径 / `deriveTrailFactors` / `slopeTicks` / `stretchRatioK` / `typingSmoothness`。
6. 不改 A1 精确等待、不改 `targetFps`、不接线 `fpsAlignedToRefresh`。
7. 不修 M2 空洞 / M3 死区（D2b 记录的两个伴生缺陷）—— 本轮不出数据也不修。
8. 不修「删除时跟不上」。
9. 不做「弹簧改成时间的纯函数」那个架构重构。
10. 不删 worktree；不碰 `core/NeovideConfig.java`（D0）。

---

## 9. 禁止事项

1. 不改既有探针断言方向 —— **唯一例外**：`VCadence` 的 E-8 与边界断言（§3 第 4 条已授权，必须写明「契约变更，非缺陷」的理由）。
2. 不为了打日志而新增昂贵调用或改变调用次数契约（AC-7）。
3. 不并发跑门禁；不吞退出码；不写未核实的数字。
4. 不 push、不建 PR（本地提交可以）。
5. 装 jar 前必须备份 jar + 配置 XML，路径写进 REPORT。
6. 不替用户判定观感；不替用户选方案；不替用户改 `alwaysHighFps`。
7. 不静默吞异常；`build/` 下不新增一次性脚本。
8. 遇到 §1 的诊断与代码实际不符 —— **停下**，在 REPORT §6 写清，不要按错的前提继续做。

---

## 10. 分支与版本

- §3 第 1~3 条（合并与文档）在**主仓库 `main`** 上做。
- §3 第 4 条（`MAX_DT`）与 §4 的诊断在从 `main` 新建的 worktree 上做，
  分支名 `fix/cross-shape-diag`。
- 版本 `0.9.153-xshape`。本地提交；不 push。

---

## 11. 报告要求

写到 `docs/sessions/2026-11-09-cross-shape-arch/REPORT.md`，按
`docs/SESSION-PROTOCOL.md` §四 模板，并额外满足：

1. **§1 结论**：§4.4 判定表落在哪一行；§1 的三个缺陷（A / B / C）各自是「证实 / 推翻 / 未验证」。
2. **§2 根因**：只写证据指向，不写修法（修法只作为 §5 的选项）。
3. **§4 证据**：X-1~X-6、门禁与 D0 原始输出、`MAX_DT` 的 `javap` 确认、两组变异、
   备份路径、jar SHA、`animationLength` 调整前后的值。
4. **§5 未验证**必须含：M2 空洞、M3 死区、「删除跟不上」、以及断带是否已被本轮诊断解释。
5. **§6 偏离**：逐条写原因；没有就写「无」。
6. **§7 验收记录**：留空；摆好「第 20 / 10 / 5 / 2 列 Enter + 行末连按 3 次 + ↓ 连按 5 次」
   六个动作的表格，每行留一列「观感是否不稳定（0–5）」。

---

## 12. 停止线

遗留收尾（§3）+ `[xshape]` 诊断 + X-1~X-6 + 2–3 个方案 + 门禁/D0 + 变异 +
`0.9.153-xshape` 安装完毕后**停止**。

**不实施任何形状方案、不 push。** 等用户选方案，再由决策会话出下一轮 PROMPT。
