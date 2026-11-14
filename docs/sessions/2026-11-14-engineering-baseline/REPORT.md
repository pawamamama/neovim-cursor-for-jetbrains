# REPORT · 2026-11-14 · Phase 0/1：0.9.160 收编与可迭代工程基线

> 状态：**待用户验收**
> 提交：`git log -1`（本轮文档提交）　分支：`main`
> 任务书：[PROMPT.md](PROMPT.md)　基线清单：[BASELINE-MANIFEST.md](BASELINE-MANIFEST.md)
> 工作区清单：[WORKSPACE-INVENTORY.md](WORKSPACE-INVENTORY.md)

---

## 1. 结论

**Phase 0/1 完成；生产代码、探针、构建、安装、UI 行为零改动；未 push、未建 PR、未装 jar。**

- 0.9.160 已以 `git merge --ff-only` 收编进 `main`，无 merge 提交，未夹带 rank-tiebreak 等实验。
- 安装 jar 与来源分支的 `dist/neovide-cursor-0.9.160.jar` **逐字节一致**（SHA256 相同）。
- 安装 jar、完整 XML、来源清单已复制到仓库外新备份目录，回读哈希一致。
- 建立了 7 份长期活文档：架构、改动契约、场景目录、上游三份、下一轮 UI 绘制调查设计。
- 三份旧 PROMPT 已按 §5.6 标记：shape-golden 已作废 / rank-tiebreak 已作废 / velocity-rootfix 暂挂。
- 工作区只盘点，未删除、未移动、未清理。

**门禁结果必须如实说明：**

| 项 | 结果 |
|---|---|
| `VDocCheck` | **4/4 PASS**（版本三处一致 = 0.9.160；探针数三处一致 = 124；无写死 hash） |
| 硬门禁探针 | **118 / 120 通过**（123 个注册探针，其中 3 个 informational：`VOrder`/`VOrtho`/`VRegr2`）；失败 2 个：`VSleep`、`VSleep2` |
| `VRegr2` | informational，13 通过 / 2 失败（R-5/R-6，既有 `typingSmoothness` 缺口，本轮未动） |
| 全量门禁最后一行 | `V-PROBES RESULT: FAILED（2 个探针未通过）` |

失败现象：`VSleep` / `VSleep2` 量的是**本机 Thread.sleep / Swing Timer 的计时器分辨率**。
本次运行观测到部分档位被抬高：`sleep(5)=5.67ms`、`sleep(8)=8.31ms` 正常，
`sleep(12)=15.35ms`、`sleep(16)=30.98ms`、`Timer(5)=15.93ms` 偏高，与 15.6ms 档计时行为一致。
**但这只是现象，具体机制尚未查明，留待 UI/计时器调查。**
历史输出（同一 JDK 25.0.2）在 1ms 粒度下这些断言全绿。
两个探针文件相对 0.9.160 基线 **零 diff**（`git diff --exit-code 907b1bb -- tools/settings-probe/VSleep.java tools/settings-probe/VSleep2.java` 退出码 0）。
**本次门禁结果：环境敏感失败；与本轮文档改动无关；具体机制留待 UI/计时器调查。**
按 PROMPT §7.3，本轮不修改探针或生产代码去强行修绿；**不把 FAILED 写成 ALL PASS**。

---

## 2. 根因

不适用（本轮不是 bug 修复）。构建/门禁失败的机制见 §1 与 §4.5。

---

## 3. 改动清单

| 文件 | 改了什么 | 为什么 |
|---|---|---|
| `CLAUDE.md` | 版本 0.9.153→0.9.160；规模数字按实测更新；worktree 8→7；字段数 28→29；`matchAnimPreset` 条件 9→13；文档地图加入新活文档 | 状态收敛；数字必须实测 |
| `START-HERE.md` | 版本 0.9.160；规模数字；新文档入口 | 同上 |
| `docs/INDEX.md` | 登记 7 份新活文档、4 个会话目录；md 总数与分布按实测更新；任务表加真上游/UI 调查入口 | 索引不再漂 |
| `docs/WORKFLOW.md` | 开工不再依赖已 @stale 的 `CURRENT-STATE-2026-11-04.md`；改为 `CLAUDE.md` §二 + 架构 + 改动契约 | 消除误导入口 |
| `docs/NEXT-STEPS.md` | 版本 0.9.160；下一阶段指向 UI 绘制调查；tag 说明更正 | 不保留误导性的当前版本描述 |
| `docs/ARCHITECTURE.md` | **新建**：真实调用链、模块边界、统一模型/多手感、`MAX_DT` 职责、已验证 vs 待验证、抽离顺序 | T2 交付物 |
| `docs/CHANGE-CONTRACT.md` | **新建**：任务契约字段、类型语义、必跑检查、停止条件、硬规则 | T2 交付物 |
| `docs/SCENARIOS.md` | **新建**：S01–S08 真实场景、配置快照、预期不变量、用户验收问题 | T2 交付物；未声称自动化 |
| `docs/upstream/SOURCE.md` | **新建**：真上游身份、文件哈希、复核命令、与 fork/Neovide 的区别 | T2 交付物 |
| `docs/upstream/BEHAVIOR.md` | **新建**：真上游参数、`jump()`、弹簧、`dt`、rank、两套对齐度 | T2 交付物 |
| `docs/upstream/DEVIATIONS.md` | **新建**：15 条偏差，逐条分类为源码事实/产品选择/平台必需/待验证/已知缺陷 | T2 交付物 |
| `docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md` | **新建**：下一轮研究设计（资料入口、测量分层、指标、实验 E1–E5、完成标准） | T2 交付物；本轮未执行 |
| `docs/design/UPSTREAM-TRUTH-VS-1.0.1.md` | 顶部加登记：结论已分拆到 `docs/upstream/` 三份 | 避免来源与结论互相污染 |
| `docs/design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md` | 状态改为 Phase 0/1 已授权执行；更正"尚未合并"等两处事实 | PROMPT §5.2 允许的状态/事实校正 |
| `docs/sessions/2026-11-10-shape-golden/PROMPT.md` | 顶部标 **已作废/被 0.9.160 替代** | PROMPT §5.6 |
| `docs/sessions/2026-11-10-rank-tiebreak/PROMPT.md` | 顶部标 **已作废**（根因被证伪、用户否定、删吸附已完成） | PROMPT §5.6 |
| `docs/sessions/2026-11-10-velocity-rootfix/PROMPT.md` | 状态保持 **暂挂**，补充"未复现前不得据此改生产代码" | PROMPT §5.6 |
| `docs/sessions/2026-11-14-engineering-baseline/` | 新建 PROMPT（已存在）、本 REPORT、BASELINE-MANIFEST、WORKSPACE-INVENTORY | T0/T4/T5 |
| 旧决策文档（shape-golden 的 DECISION-STATE / MERGE-PLAN、rank-tiebreak HANDOFF） | **保持未跟踪、未改内容**（只对 §5.6 授权的三份 PROMPT 加顶部状态行） | 不扩大 §5 的允许路径；文件不丢 |
| 本轮审查修正（kimi3.1 只读审查） | `BEHAVIOR` 的 `this.rp` 释义；`ARCHITECTURE` 的 `charsMoved` 主路径与配置快照表述；`DEVIATIONS` D-08；`SCENARIOS` 的「验收目标（待验证）」；`REPORT` / `BASELINE-MANIFEST` / `CLAUDE.md` 的 VSleep 表述收紧 | 只改文档；不改生产/探针/构建/安装 |

**未改动**：`src/main/java/**`、`tools/settings-probe/**`、`build/**`、`gradle*`、`plugin.xml`、任何安装/构建脚本、用户配置、IDE 安装目录。

---

## 4. 证据

### 4.1 起点盘点

- main 起点：`ed8ed79`；待收编分支 tip：`907b1bb`；`main...branch` = `0 2`，可快进。
- `git worktree list` 实测 **7 条**（不是旧文档写的 8 个）。
- 未跟踪路径与分支新增文件**无同名冲突**（分支只新增 `docs/sessions/2026-11-10-shape-golden/REPORT-0.9.160.md` 与 `tools/settings-probe/VShapeGolden.java`）。
- 无其他会话在跑门禁：检查 `java/javac/pwsh` 命令行匹配 `v2-probe|build-v-probes` 为空。

### 4.2 收编

```
git -C D:\deepseekwork\neovim-cursor-pr merge --ff-only claude/maxdt-upstream-1over30-8c768b
Updating ed8ed79..907b1bb
Fast-forward
12 files changed, 564 insertions(+), 303 deletions(-)
```

- HEAD 现为 `907b1bb`；`git log --oneline` 可见 `7ecc44e` 与 `907b1bb`。
- **无 merge 提交**；分支内容只含 0.9.160 的 12 个文件，无 rank-tiebreak 实验。
- 未跟踪决策文档全部保留（`git status --porcelain` 可见）。

### 4.3 生产代码 / 探针零 diff

```bash
git diff --exit-code 907b1bb..main -- src/main/java tools/settings-probe
SRC_DIFF_EXIT=0
```

本轮文档提交后再次执行，要求输出为空、退出码 0（见 §4.6 最终复核）。

### 4.4 D0

```bash
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
D0_EXIT=0
```

### 4.5 全量门禁（首跑 + 审查后复跑，不并发）

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File D:\deepseekwork\neovim-cursor-pr\tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr
```

关键输出：

```
V-PROBES RESULT: FAILED（2 个探针未通过）
  VSleep2    exit=1  PASS=1  FAIL=2
  VSleep     exit=1  PASS=2  FAIL=2
    FAIL S-2 sleep(8) 中位 8.31ms、sleep(12) 中位 15.35ms、sleep(16) 中位 30.98ms [偏差 +0.31/+3.35/+14.98]
    FAIL S-4 Timer(delay=5ms) 实测 15.93ms [本机处于 15.6ms 时钟粒度]
    FAIL W-2 Timer(5)=15.63ms Timer(16)=31.00ms
    FAIL W-3 sleep 中位 15.51ms，偏差 +10.51ms
  VDocCheck  0 4 0  === V-DOC 结果：PASS 4，FAIL 0 === | V-DOC RESULT: ALL PASS
  VShapeGolden 0 5 0 === V-SHAPE-GOLDEN 结果：PASS 5，FAIL 0 === | V-SHAPE-GOLDEN RESULT: ALL PASS
  VRegr2     exit=1  PASS=13 FAIL=2（informational，R-5/R-6 既有缺口）
```

**审查后复跑（2026-11-14，文档修正完成后；仓库外 `gate-review-2026-11-14.log`）**：

```
V-PROBES RESULT: FAILED（2 个探针未通过）
  VSleep2    exit=1  PASS=1  FAIL=2
  VSleep     exit=1  PASS=2  FAIL=2
    FAIL S-2 sleep(8)=8.51ms、sleep(12)=15.48ms、sleep(16)=30.94ms [偏差 +0.51/+3.48/+14.94]
    FAIL S-4 Timer(delay=5ms) 实测 15.57ms
    FAIL W-2 Timer(5)=15.59ms Timer(16)=31.04ms
    FAIL W-3 sleep 中位 15.58ms，偏差 +10.58ms
  VDocCheck  0 4 0  PASS 4，FAIL 0
  VShapeGolden 0 5 0  PASS 5，FAIL 0
```

两次运行现象一致：同样的 2 个探针失败、同样的档位被抬高；`VDocCheck` 与 `VShapeGolden` 均全绿。
探针输出里的「本机处于 15.6ms 时钟粒度」是探针自身的解释，不是本轮独立证明的根因；
**具体机制尚未查明，留待 UI/计时器调查**。

- 探针计数：124 个 `V*.java` 文件 / 139 个 `*.java` / 38 个源码 / **123 个注册探针**
  （其中 3 个 informational：`VOrder`/`VOrtho`/`VRegr2`）。门禁总断言：1490 PASS / 6 FAIL
  （6 = `VRegr2` 2 + `VSleep` 2 + `VSleep2` 2）。
- **历史对照**：`build/run/VSleep.txt` 显示同一 JDK 25.0.2 在 1ms 粒度下 S-1/S-2/S-3 全绿
  （sleep(12)=12.49ms、sleep(16)=16.47ms、Timer(5)=5.67ms）；本次运行观测到部分档位被抬高
  （现象；具体机制未查明，留待 UI/计时器调查）。探针输出里的「本机处于 15.6ms 时钟粒度」
  是探针自身的解释，不是本轮独立证明的根因。
- 本轮未修改 `VSleep.java` / `VSleep2.java`（`git diff --exit-code 907b1bb -- ...` 退出码 0）。
- 结论：**环境敏感失败**；不修改探针/生产代码去强行修绿。

### 4.6 最终复核（提交前预跑；提交后再跑一次 `git status`）

```bash
git diff --exit-code 907b1bb..main -- src/main/java tools/settings-probe
SRC_DIFF_EXIT=0

git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java
D0_EXIT=0
```

- 相对链接检查：本轮新增/修改文档中的 `.md` 相对链接逐个核对目标，**0 断链**。
- `git status --porcelain`：提交前只剩本轮文档改动与 4 个按 §3 保持未跟踪的旧决策文档；
  提交后应无**已跟踪文件**的未提交改动，4 个旧决策文档仍按 §3 保持未跟踪（提交指针以 `git log -1` 为准）。

### 4.7 基线备份与哈希

```
D:\deepseekwork\_config-backup\engineering-baseline-20261114-114645\
  jetbrains-neovide-cursor-0.9.8.jar   262,425 B  sha256 bf84f0b5519680ffdd394a8c25e6dfdd640102e7108dd94c9924a9f9d3fd30e5
  NeovideCursorSettings.xml            1,386 B    sha256 f515bbe1f6ad8992fcc58f47dabd918c54ed39c933c28bf494d4b4f29d96d0a3
  BASELINE-SOURCES.txt
  gate-2026-11-14.log                              本次门禁原始输出（仓库外）
```

- 安装 jar 与 `dist/neovide-cursor-0.9.160.jar` 哈希**相同**。
- 复制后对备份文件重算哈希，与源文件一致。
- jar 内 `META-INF/plugin.xml` 的 `<version>` = `0.9.160`。

### 4.8 链接检查

本轮新增/修改文档中的相对链接逐个核对目标存在（见 §4.6 最终复核命令）。无断链。

---

## 5. 未验证 / 未覆盖

1. **未重打包、未安装**：本轮不证明 main 能重新构建出 bit-for-bit 等价 jar；生产等价由源码零 diff 证明。可复现构建验证留给后续构建升级任务。
2. **未证明 Gradle 可构建**：现有 Gradle 属性与平台版本未验证。
3. **未做 0.9.160 的实机动画验收**：用户此前已验收该版本；本轮只做工程基线验收，不要求重新验收手感。
4. **未测真实屏幕呈现帧率**：现有 `fps=` 是 tick 口径；UI 绘制调查是下一轮任务，本轮只写设计。
5. **未复现 S03"吞字"**：场景已登记，未做录屏/日志对照。
6. **未验证 165/240Hz 高刷行为**。
7. **未验证预览与真机 rank 两份实现的一致性**：只登记为结构风险。
8. **门禁未全绿**：`VSleep`/`VSleep2` 环境敏感失败，见 §1/§4.5；未在本轮修绿。

---

## 6. 阻塞与偏离

- **阻塞**：无（任务完成）。
- **偏离**：无（未改验收标准、未扩大范围）。
- **只读审查记录（PROMPT §9）**：
  - `java-reviewer`：**无 CRITICAL / HIGH**。MEDIUM 2 条：① REPORT 写作时点尚未提交（提交后成立）；
    ② 审查期间文档仍在修正（同一执行会话，最终已冻结）。LOW 3 条：`DampedSpring` 引用位置、
    “15.6ms 粒度”表述、并发读取差异——前两项已按源码修正，第三项即本说明。
  - `code-reviewer`：**无 CRITICAL**；HIGH 1 条（REPORT 缺审查段——本节即为补齐）；
    MEDIUM 2 条（ITERATIVE 旧行号 3819/2143 → 已改 3784/2116；INDEX/CLAUDE 行数标注 → 已按 `wc -l` 更新）；
    LOW 3 条（rank-tiebreak 正文残留“待执行” → 已改；§4.6 时态 → 已改；分支计数 → 已改为本地 28 / 含远程 39）。
    该审查同时确认：21 个暂存文件全部在 §5 允许路径内，AC-0~AC-10、AC-12 证据可复现，链接 0 断链。
  - `kimi3.1决策 (fork)`（只读审查）：Git 收编、备份哈希、源码/探针零 diff、D0、21 个允许路径、
    链接与实验排除均通过；提出 6 项文档修正（`this.rp` 释义、`charsMoved` 主路径、配置快照表述、
    SCENARIOS 目标/现状混淆、VSleep 表述收紧、同步索引/报告），已逐条处理。
    未改生产代码/探针，未安装、未 push。
- **需要说明的一点**：全量门禁最后一行是 `FAILED`，不符合 `docs/SESSION-PROTOCOL.md` §七"门禁最后一行是 ALL PASS"的常规自检。现象是两个系统计时器探针在本次运行中部分档位被抬高；**具体机制未查明，留待 UI/计时器调查**。本轮不允许改探针/环境，按 PROMPT §7.3 如实报告。**这不是本轮文档改动造成的回归**：两个探针文件零 diff，`VDocCheck` 与本轮相关探针全绿。
- **`CLAUDE.md` §7.0 字段数修正**：旧文档写 28，实测 `SettingsField.build()` 为 29（`bools 9 + boolsGlobal 1 + enums 1 + floats 9 + floatsGlobal 1 + hexColors 2 + ints 5 + presetPointer 1`）。`install.ps1` 的静态说明仍写 28，本轮按禁止事项未改安装脚本；下次安装若告警，先按本数法复核。

---

## 7. 验收记录（用户填）

- 实机环境：IntelliJ IDEA 2026.1（平台 261），已装 0.9.160
- 本轮验收对象：**工程基线**（文档、备份、收编、工作区清单），**不是动画手感**
- 结论：待用户填写（通过 / 不通过 + 现象）
- 用户原话（2026-11-14）：「1.6 用09160 当新main 我验收通过了比之前好但是整体不是我目标」
  「重要的是不能重蹈之前的覆辙，不能让ai乱改」

---

## 8. 工作区建议

见 [WORKSPACE-INVENTORY.md](WORKSPACE-INVENTORY.md)。本轮**未删除/移动/清理**任何 worktree、分支或文件。
要点：

- `claude/maxdt-upstream-1over30-8c768b` 已并入 main，可作为后续清理候选（本轮不动）。
- `_wt-v138` 是形状金表基准，**保留**。
- `_wt-maxdt50` 有 16 行未提交实验，清理前先读。
- `fix/rank-tiebreak` 不合入；`fix/wakeup-reset-lastnanos` 独立评估；`fix/cross-shape-diag` 归档候选。

---

## 9. 下一轮

独立 PROMPT：阅读 JetBrains UI 绘制资料（R1–R3），按
[design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](../../design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md)
做本机 tick/EDT/repaint/paint 帧间隔测量设计。**先研究、测量和报告，不改动画**；
由用户决定之后才实现可见 FPS 工具或修调度。

---

## 10. 验收标准逐条核对（PROMPT §8）

| 编号 | 状态 | 证据 |
|---|---|---|
| AC-0 | ✅ | §4.1：起点盘点、无覆盖/丢失未跟踪文档 |
| AC-1 | ✅ | §4.7：新备份目录、jar/XML 哈希一致 |
| AC-2 | ✅ | §4.2：ff-only 收编，无 merge，无实验夹带 |
| AC-3 | ✅ | §4.3：`git diff --exit-code 907b1bb..main -- src/main/java tools/settings-probe` 退出码 0 |
| AC-4 | ✅（真实结果） | §4.4 D0=0；§4.5 门禁 118/120 硬门禁通过，2 个环境敏感失败已如实记录 |
| AC-5 | ✅ | §3：架构/契约/场景/上游/UI 计划均已建立并互相链接 |
| AC-6 | ✅ | `ARCHITECTURE.md` §2.4 与 `DEVIATIONS.md` §2 明确"统一模型承载多手感" |
| AC-7 | ✅ | `CLAUDE.md` §二、`START-HERE`、`NEXT-STEPS` 版本均为 v0.9.160；构建未验证项已保留 |
| AC-8 | ✅ | 三份旧 PROMPT 顶部状态已按 §5.6 标记，未执行 |
| AC-9 | ✅ | `WORKSPACE-INVENTORY.md` 只列清单，无删除/移动/清理 |
| AC-10 | ✅ | 未改生产/探针/构建/安装/UI；未装 jar、未 push、未建 PR |
| AC-11 | ✅ | 本 REPORT 含全部改动、命令证据、审查结果、偏离与未验证项 |
| AC-12 | ✅ | 本轮只做工程基线验收，不要求重新验收动画手感 |
