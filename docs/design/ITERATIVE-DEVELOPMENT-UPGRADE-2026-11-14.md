# 可迭代开发与工程升级方案（Phase 0/1 已授权执行）

> 日期：2026-11-14  
> 状态：**Phase 0 + Phase 1 已获用户授权并执行**（见 `docs/sessions/2026-11-14-engineering-baseline/PROMPT.md`
> 与 `REPORT.md`）；Phase 2 起尚未批准。本文仍是方案，不是施工任务书。
> 本轮（Phase 0/1）不改生产代码、不改探针、不改构建/安装、不装 jar、不 push。
> 用户目标：先看真实架构和成熟开发做法，整理一次再开发；**不能让 AI 乱改，不能重蹈覆辙**。
>
> **2026-11-14 用户批注已纳入**：统一模型是目标，多家手感是该模型中的可配置策略；用户是深度使用者并会全面实测，不再假定其“测试不到路径”；0.9.160 已通过相对旧版的可用性验收并指定为新 main，但整体尚未达到最终手感目标；下一阶段须补做 IntelliJ/Swing 绘制瓶颈调查。
>
> 本方案取代「遇到观感问题就直接调参数/改公式/加一次性探针」的工作方式，**不取代**既有用户决定、真上游事实、BUG 复现纪律和 REPORT 证据。
> 与 `REFACTOR-FEASIBILITY.md` 的关系：后者只讨论设置字段和面板重构，保留；本文是它的上层工程方案。
>
> 后续入口（批准后才添加）：`CLAUDE.md` §九、`docs/INDEX.md`、工作区升级任务的 `PROMPT.md`。

---

## 0. 一句话决定

**先升级工程体系，再升级手感；不再用一版版盲调充当架构迭代。**

一次升级不等于一次大规模重写，也不等于让 AI 自由重构。建议建立一个明确的 **1.0 工程化轨道**，分成六个小阶段，每阶段只有一个目的、一个变更契约、一个可回退结果：

```
冻结基线 → 工作区与真相源 → 真实场景与测量 → 架构接缝 → 行为不变的拆分
         → 经对照后再改手感/功能
```

**没有基线和真实场景对照，不进入手感优化；没有可复现问题，不修 bug。**

---

## 1. 探查结论：现在缺的不是更多“修补”，而是开发系统

### 1.1 代码的真实热点

本轮实测（`wc -l`，main 当前磁盘，未改）：

| 文件 | 行数 | 当前承担的事情 |
|---|---:|---|
| `ui/settings/NeovideCursorConfigurable.java` | 4613 | 设置布局、控件、预设交互、应用/重置、预览协调 |
| `ui/CaretAnimator.java` | 3784 | 平台事件、坐标读取、多光标、调度、物理推进、重绘、恢复、诊断 |
| `ui/CursorDiag.java` | 1676 | 多类日志、聚合、预算、格式与运行统计 |
| `ui/NeovideCaretManager.java` | 1325 | 生命周期、编辑器/光标接入 |
| `settings/NeovideCursorSettings.java` | 1245 | 持久化、同步、迁移、字段默认值语义 |
| `ui/CaretTrailPanel.java` | 1240 | 四边形、辉光、残影、绘制诊断 |
| `core/TrailCorner.java` | 805 | 分支判定、rank 后时长、对齐度、速度复位、诊断 |

`CaretAnimator.refreshTargetInReadAction(long)` 本身约 860 行（`CaretAnimator.java:2116` 起至下一方法前）。
**文件长不是唯一问题；真正的问题是平台 I/O、时间、物理决策、绘制和观测互相耦合，改一点不知道影响哪一层。**

### 1.2 目标：一个统一的四角弹簧模型，在其上尽量还原多家手感

**用户的产品思路（必须保留，不得误读为“只能有一种形状”）**：
物理基础始终是四角独立弹簧驱动的四边形；在这个统一模型下，用参数和策略覆盖短跳、跨行、前缘等行为，尽量还原多家上游手感。早期想做多形状受这个物理模型限制；现在的任务不是另造几套互不相干的动画系统。

**当前实现与该目标的距离**：`TrailCorner.jump()` 的短跳、实验跨行、默认跨行各有独立时长公式，配置的作用域不同，因而不能清楚表达“同一个模型的不同手感”。这不表示用户不会测试：用户是深度使用者，会实际操作并反馈所有能感知到的差异；体验不到的改动对用户而言没有可验收效果。

工程上仍须让每条分支及其配置作用域显式可见，使 AI 的改动说明能和用户实际测试对应。**目标不是减少可选手感，而是统一状态、输入、时间推进和策略接口；多家手感以明确策略存在，不再散落为互相覆盖的分支补丁。**

真上游 VS Code 版的行为对照已逐行核实（见 `UPSTREAM-TRUTH-VS-1.0.1.md`）；它是重要参照之一，不排除其他上游手感进入同一模型。

### 1.3 现有“测试很多”不等于“体验可验证”

探针体系保住了字段链路和若干数值契约，这是资产；但已出现：

- 形状改了多次，门禁仍 ALL PASS；
- 断言数量代替真实场景通过标准；
- 以单次金表数字代表完整动画，未固定“事件 → 目标 → 每帧几何 → 屏幕像素”；
- 用户被要求凭记忆比较版本，导致验收不可重复；应保留其实机体验裁决权，并补充可重复的代码/绘制证据。

因此，**不再以增加动画探针数作为 KPI**。保留有明确防回归价值的探针，新增验证只回答一个真实场景问题。

### 1.4 已有的“真实 FPS”是局部指标，不是显示流畅度

`CaretAnimator.recordFrameStats()`（`:1879-1944`）在 active tick 计数；`CursorDiag` 输出 `fps=`。它能帮助看调度，但不能证明屏幕按这个频率呈现：

```
目标到期 → 调度线程投递 → EDT 排队 → tick → repaint 请求 → paintComponent → 屏幕呈现
```

当前测量主要覆盖 tick 和局部 paint 日志，**没有最后“真实显示”的证据**。Swing/IDE 的绘制还可能合并，不能把每次 tick 当作一个显示帧。

→ FPS 功能必须清楚标注测量层级，不能写一个“真实 FPS”就把 tick 频率冒充显示器帧率。

### 1.5 配置与版本缺少可回放的完整快照

`stateVersion` 存在，但当前主要用于旧键迁移（`NeovideCursorSettings.java:72-73`、`:170-176`）；并不是所有字段语义、默认值和预设内容都受统一版本迁移保护。  
IntelliJ 的 XML 通常只保存非默认值；字段默认值改变时，旧 XML 的缺字段可能获得新含义。

现有 XML 还证实用户实际调整过参数，所以**任何以某个手算配置为前提的方案，都必须先读取当次快照**。

### 1.6 工作区与文档不是同一条交付链

本轮只读核实：

- 当前装着 `0.9.160`，代码已在 `main`（2026-11-14 ff-only 收编 `claude/maxdt-upstream-1over30-8c768b`）；
  **用户已于 2026-11-14 验收通过并指定它作为新 main 的基线**，比此前版本好，但整体尚未达到目标；
- 主仓库的决策文档已在本轮登记状态，仍为未跟踪或随本轮提交入库；
- 实测 7 个 worktree，其中含已否定方案、未合并方案和基线；清单见
  `docs/sessions/2026-11-14-engineering-baseline/WORKSPACE-INVENTORY.md`；
- `WORKFLOW.md` 仍指向已标 `@stale` 的 `CURRENT-STATE-2026-11-04.md`；
- `INDEX.md` 的上游入口仍指向旧调研，没有登记新真上游实测文档；
- Gradle 虽存在，但平台指向另一台目录的 IDEA 2025.2.1，版本属性旧且未验证，日常依赖手写 javac；
- `build/install.ps1` 设计为“清空再全量还原 XML”；这轮手工覆盖 jar 又形成另一条安装路径。

**所以 AI 看到的 main、用户运行的 jar、会话写下的状态可能不是一回事。** 这是流程问题，不是代码质量问题。

---

## 2. 目标架构：把平台、时间、动画、呈现、配置分开

采用“**端口与适配器**”的轻量版（不是引入 Spring，不是依赖注入框架）：

```
 IntelliJ / Swing                         VS Code 上游规格
      │                                       │
      ▼                                       ▼
 platform adapter                    upstream reference
 光标事件 / 坐标 / 可见性                行为表 + 偏差清单
      │                                       │
      ▼                                       │
 CaretTarget / InputEvent                      │
      │                                       │
      ▼                                       │
 animation core（纯 Java、显式 dt）              │
 MoveClassifier → ShapePolicySet → SpringState   │
      │                                       │
      ▼                                       │
 FrameSnapshot（不可变）                        │
      │                                       │
      ├────────► scenario runner / golden trace │
      │                                       │
      ▼                                       │
 render model → Swing renderer                 │
      │                                       │
      └────────► frame metrics / session report ┘

 settings schema + migration + preset domain（独立模块）
```

### 2.1 五个必须守住的边界

| 边界 | 负责 | 不允许做 |
|---|---|---|
| `platform` | 把 IntelliJ 光标/文档/可见性读成输入快照；处理 EDT/read action | 不决定动画时长；不读 Spring 内部状态 |
| `animation` | 统一四角状态与弹簧；分类、rank、可配置 ShapePolicy、显式 `dt` 和配置快照 | **不 import IntelliJ/Swing/CursorDiag；不读系统时钟** |
| `render` | 消费不可变帧快照，画四边形/辉光；测量 paint 时间 | 不推进动画；不改变物理状态 |
| `settings` | 字段表、持久化、迁移、预设作用域 | 不包含布局/编辑器事件/调度 |
| `telemetry` | 统一事件 ID、时间戳、帧指标、场景报告 | 不参与分支判据；关闭时不得改变行为 |

### 2.2 时间策略：先显式化，后决定是否改算法

**本项目已经是闭式解弹簧**，`DampedSpring.update(dt)` 给定 `(position, velocity, animationLength, dt)` 可直接求值。它与需要数值稳定性的显式积分器不同。

因此：

- 第一阶段只把 `dt`、恢复策略和动画状态变成显式输入输出；
- 为相同输入、相同 `dt` 序列保留逐帧结果；
- 不因为网上说“固定步长好”就改固定步长；
- 不因为“子步进”听起来能解决问题就上线：中间子步不被绘制，且原短路语义会改变结果；
- 后续若改时钟，单独用 A/B 场景验证“墙钟跟随、视觉连续、恢复行为”。

**目标不是选一个流行的 dt，而是让时钟决策只存在于一个地方，并可以用录制的 dt 序列重放。**

### 2.3 帧与场景数据结构（设计示意，非本轮代码）

```java
record CaretTarget(int caretId, int visualLine, int column,
                   long documentStamp, double x, double y,
                   double width, double height) {}

record AnimationInput(CaretTarget target, long rawDtNanos,
                      ClockPolicy clockPolicy, StyleSnapshot style) {}

record FrameSnapshot(long sequence, double simulationSeconds,
                     double[] quadX, double[] quadY,
                     boolean animating) {}
```

每个可变动画状态只属于一个 cursor；跨帧交换用新快照。  
**设置、预览和真机必须调用同一个 animation core，不允许预览复制算法。**

---

## 3. 防止 AI 乱改：把权限变成机器可验证的契约

### 3.1 每个任务先有 Change Contract（变更契约）

```yaml
change_id: <日期>-<主题>
base: <可复现的 commit + jar SHA256>
type: refactor | behavior | docs | tooling
allowed_paths: [ ... ]
forbidden_paths: [ ... ]
behavior_change: none | described-exactly
scenario_ids: [ ... ]
required_checks: [ ... ]
acceptance_owner: user
stop_conditions: [ ... ]
```

- `refactor` 默认 **行为完全不变**；若必须改默认行为，就改成 `behavior` 任务，不能混在重构里。
- 清单外文件要改 → 停止并回到决策，不得“顺手修”。
- 任务书、用户决定、实测证据冲突 → 停止；不得挑一个继续。
- 执行会话不得自行改验收标准、把红测试改绿、把推测写成根因。
- 用户只裁决产品体验；实现细节由书面契约约束，不靠模型记忆。

### 3.2 用架构测试代替口头“不要依赖”

在 Gradle 验证建立后，引入 ArchUnit（或先用等价的源码/字节码依赖检查，避免为工具而工具）：

1. `animation` 不得依赖 `com.intellij.*`、`javax.swing.*`、`ui.CursorDiag`；
2. `render` 不得调用 `DampedSpring.update()`；
3. `platform` 不得包含时长分配公式；
4. 禁止 `core ↔ ui` 循环依赖；
5. 配置字段必须经字段表/迁移注册，而不是在多个类中散落字符串 key。

ArchUnit 官方支持以代码声明包依赖、反向依赖与循环规则；**这些规则失败就是构建失败**，不靠 AI 自觉。

### 3.3 状态与构建也要自动防漂移

- CI/本地脚本校验：`git status` 是否干净、分支基线、jar 内版本、源码树 SHA256、配置快照 SHA256。
- 交付物旁写 `MANIFEST`：源 commit、构建时间、平台 classpath、参数快照、验证报告链接。
- 文档只生成/引用这些事实，禁止手工复制版本号、探针数到多个地方。
- `main` 是已审核源码；`installed` 是明确记录的运行基线；`experiment` 是一次只能有一个的行为实验。
- **不允许当前安装版本未在版本库中可复现。**

---

## 4. 真实开发验证：不是再加一批“动画探针”

### 4.1 四层验证，各司其职

| 层 | 验证内容 | 工具/形式 | 能通过意味着什么 |
|---|---|---|---|
| L0 静态/构建 | 可复现编译、依赖边界、manifest | Gradle + 架构规则 | 结构和交付链没坏 |
| L1 纯计算 | 弹簧、分类、时长、配置迁移；显式 dt | JUnit 5，少量高价值用例 | 数学/规则符合契约 |
| L2 场景回放 | 录制输入 + dt → 每帧四角几何/不变量 | 场景 runner + golden trace | 同一操作可重复、改动可定位 |
| L3 真机呈现 | Swing 实际 paint、EDT、屏幕对照、用户体验 | IDE 集成测试/受控脚本/录屏 + 用户 | 真正“能用” |

IntelliJ 官方推荐在真实平台实现上跑 headless 模型测试，light test 复用项目、heavy test 独立项目；Swing UI 另有 UI Test Robot。**本项目不追求一开始全自动点击 IDE，先用真实平台 + 可回放场景 + 受控手动验收。**

### 4.2 场景库就是产品规格，不是测试附属品

每个场景包含：

```text
场景 ID / 目的 / 初始文本与光标 / 字体与行高 / 操作序列 / 时间戳
完整配置快照 / jar manifest / 期望不变量 / 需要人工看的截图或短录像
```

首版只做 8 个，对应真实使用，而非凑数：

| ID | 场景 | 首先回答什么 |
|---|---|---|
| S01 | 单行连续输入 ASCII | 前缘/后缘是否按预期跟随；无突跳 |
| S02 | 单行连续输入中文 | 字符宽变化下分支与几何是否稳定 |
| S03 | 按住退格连续删除 | 拖尾是否越过当前光标覆盖未删字符；“吞字”是否可复现 |
| S04 | 左右方向键跨行回绕 | 跨行形状、时间序列与“弹回” |
| S05 | 中文长行上下跨行 | 与 S04 是否受文本宽度影响 |
| S06 | 鼠标点击 + 首次输入 | 不应吞掉首次动画；事件来源明确 |
| S07 | 切换窗口后回来 | 空闲恢复/焦点不覆盖第一次操作 |
| S08 | 多光标/滚动/隐藏编辑器 | 生命周期、性能、不错误串光标 |

**S03 未复现前，不允许以“吞字已定位”为由改弹簧、前缘或渲染。**

### 4.3 重构保护与行为变更分开记录

- **Characterization（特征化）**：在 untouched baseline 上记录现有行为，即使其中疑似 bug 也先固定，不用“理想值”覆盖它。
- **Golden trace**：记录输入、dt、四角坐标/状态序列；不是只记一次 `duration[4]`。
- **Approval/snapshot**：输出 `.received` 与已审核 `.approved`，差异必须被明确接受，不能脚本自动更新。
- **行为变更**：另建对照，说明“旧行为 → 新行为 → 用户裁决”，不能顺手改金表令它变绿。

### 4.4 性能报告：帧间隔优先，平均 FPS 只做辅助

每段操作输出：

```text
有效操作时长 / tick 数 / paint 数 / repaint 请求数
tick 间隔 p50 / p95 / p99 / max
EDT 等待 p50 / p95 / max
paint 自身耗时 p50 / p95 / max
>16.7ms、>33.3ms、>50ms、>80ms 的空洞数量与累计时间
重绘面积 / 光标数 / 是否空闲与可见 / 配置快照
```

`fps=1000/帧间隔` 只能用于同一口径的采样；屏幕显示 FPS 若要宣称，需要明确的呈现层证据，否则叫 **tick FPS / paint FPS**。

状态栏实时读数可做后续小工具，**先交付可复现的测量报告**；读数本身不能成为“手感已修好”的验收。用户对当前观感的实测判断是“绝对没有 120/144”，下一阶段应优先验证 tick/paint 的实际频率及长空洞，而不是默认目标帧率已经实现。

### 4.5 下一阶段必做：IntelliJ IDEA UI 绘制瓶颈调查

以下为用户指定资料与问题。**本轮尚未完成这些链接的正式核实**（后续检索被用户中断）；因此只登记研究任务，不能把其中具体结论当已证实事实：

| 资料 | 用户给定入口 | 要回答的问题 |
|---|---|---|
| JetBrains 官方 UI freeze 技术博客 | `https://blog.jetbrains.com/`（需定位 *Investigating IntelliJ Platform UI Freezes* 原文） | 如何区分 EDT 阻塞、长任务和绘制瓶颈；官方建议用什么工具 |
| IntelliJ Platform Threading Model | `https://plugins.jetbrains.com/docs/intellij/threading-model.html` | EDT、read/write action、后台任务与绘制之间的约束 |
| JetBrains 插件性能指南 | `https://plugins.jetbrains.com/docs/intellij/performance.html` | 插件 UI freeze 的诊断与性能守则；若链接迁移需记录新地址 |

**调查范围**：
1. AWT/Swing 绘制机制：哪些工作必须在 EDT，`repaint()` 如何排队、合并与触发 `paintComponent()`；
2. `RepaintManager`：重复 repaint 合并、 dirty region、双缓冲、绘制频率与显示刷新率的区别；
3. Timer 与实际刷新：请求 144Hz 不等于调度/tick/paint 任一层达到 144Hz；测每层实际时间；
4. `paintComponent()` 实际 FPS、每次 paint 耗时、调用来源、被合并/跳过的帧；
5. tick/paint 间隔的 P95/P99、最大值、长空洞的持续时间与占比；
6. 165Hz/240Hz 高刷显示器上的调度、Swing 呈现、Windows 计时器行为；**没有实测前不承诺支持某个显示帧率**。

**产物要求**：在 `docs/design/` 形成一份带来源与实验命令的 UI 绘制调查；把结论映射到本项目调用链。不能只摘抄资料；必须能解释当前插件在哪个阶段达不到目标。调查完成后才设计屏幕可见读数，读数须标明是 tick、paint 还是经外部工具观测的呈现帧。

---

## 5. 上游对齐：从“参考某段代码”升级为规格与偏差管理

### 5.1 固化唯一的真上游基线

用户本机正在用的 `30d98f9b2.neovide-cursor-1.0.1` 是行为参照；其 js 是用户修改过参数的版本，不是 Neovide 本体，也不是 JetBrains fork 上游。

批准后建立 `docs/upstream/`：

- `SOURCE.md`：扩展版本、来源、文件哈希、本地路径、获取日期；
- `BEHAVIOR.md`：rank、short/cross、hardSnap、reset、dt、scroll 等规则表；
- `DEVIATIONS.md`：每个本项目差异是“平台必需 / 用户产品选择 / 未决缺陷”；
- `SCENARIOS.md`：同一动作在 VS Code 与 IDEA 如何对照。

若需把上游源复制进仓库作长期基准，先核实 LICENSE/版权与纳入方式；当前只记录本机路径，不复制、不下载。

### 5.2 不再用“比旧版好”作为唯一验收

- 真上游和其他被选择的手感来源是可以现场重新操作的**行为参照**，不要求用户回忆旧版；
- 同文本、同字号/行高、同动作、同时间长度做 VS Code / IDEA 对照；多家手感分别登记，不合并成模糊的“上游感”；
- 记录可测量差异（例如前缘越过 caret 的最大距离），同时保留用户对“更像/更怪/更好用”的实机描述；两者不能相互替代；
- 最终以用户实际体验裁决；参数与上游相同不自动等于手感正确，IDE 呈现链路与浏览器 Canvas 不同。

---

## 6. 工作区一次升级（只列计划，批准后才执行）

### 6.1 先盘点，后合并；不删除、不覆盖

| 当前项 | 实测状态 | 批准后的处理建议 |
|---|---|---|
| 已装 `0.9.160` | jar 已核实；用户已验收并指定为新基线 | **作为新 main 的开发基线**；记录 manifest 与配置快照；保留旧版只作回退/历史对照 |
| main | 尚未包含 0.9.160 | 审核已有 diff 后收编 0.9.160；更新状态与文档入口；不 push |
| `claude/maxdt-upstream-1over30-8c768b` | 2 提交、含新探针和文档 | 审核后收编；不 push |
| `fix/rank-tiebreak` | 用户已否定 tiebreak；含其他历史内容 | **不合入**；只保留证据，未经清单确认不删 |
| `_wt-v138` | 旧手感基线源码 | 保留为对照，不作为新开发根 |
| `_wt-maxdt50` | 已否定实验 | 列为归档候选，先列清单 |
| `nc-upstream-pr` | 未合并 wakeup 修复 | 独立评估，不与工程升级混在一起 |
| `cross-shape-diag` | 历史诊断分支 | 与 main 关系复核后归档候选 |
| 未跟踪文档 | 真上游报告、合并方案、旧任务书等 | 标记 `active / superseded / historical`，只提交有效事实；旧 PROMPT 标作废，不继续执行 |

### 6.2 文档收敛为四类真相

```text
CLAUDE.md           入口与硬规则（短，不能成为第二份架构百科）
docs/ARCHITECTURE   当前模块图、依赖方向、状态/时间流
docs/CURRENT        由脚本生成的运行/源码/构建状态，不手抄多份
docs/decisions      为什么这样决定（ADR，一条决定一份）
docs/upstream       真上游规格与偏差
docs/scenarios      可回放的真实场景及验收记录
docs/sessions       仅当次任务书与报告；验收后归档
```

`WORKFLOW.md` 中指向 `CURRENT-STATE-2026-11-04.md` 的开工入口，应在升级任务中改为生成的当前状态与架构入口；`INDEX.md` 同步登记新文档。  
**不移动、删除、归档任何现有文件，直到列出路径清单并获用户确认。**

### 6.3 构建与交付只有一条正式路径

1. 修正并验证 Gradle：平台版本、JDK、依赖缓存、`pluginVerifier`、测试任务；
2. 保留 `offline-build.ps1` 作为过渡，直到同一份源码产出等价 jar；
3. 安装只走一个脚本：默认备份、DryRun、记录源 commit、jar SHA256、配置 SHA256；
4. 删除“清空再恢复”作为日常唯一安装方式之前，先验证无损升级与降级；不能因工程化改坏用户预设；
5. 不 push、不建 PR，除非用户另行明确要求。

---

## 7. 六阶段执行路线（批准后才分别写 PROMPT）

### Phase 0：冻结与留档（零行为）

- 保存当前安装 jar、完整 XML、自定义预设、源码分支、manifest；
- 跑现有门禁，记录真实结果；
- 建立基线标签/分支（不打乱现有未提交文档）；
- 运行基线已由用户确定为 **0.9.160**；确认对应源码与安装包一致，不再反复切换基线。

**出口**：当前运行的东西能从指定源码重新构建；能一键回退。

### Phase 1：工作区与文档升级（零行为）

- 按 §6 清单收编/标作废；
- 写架构、依赖规则、配置作用域、上游规格与偏差；
- 统一状态生成与安装记录；
- 明确单实验规则、Change Contract、执行权限。

**出口**：新会话只看入口和架构，不会把 main/已装 jar/过期 PROMPT 搞混。

### Phase 2：场景与性能底座（不改动画）

- **先完成 §4.5 的 IntelliJ/Swing UI 绘制瓶颈调查**，明确测量层级和工具；
- 测量并报告真实 tick/paint 帧率、P95/P99 与长空洞，验证 144/165/240Hz 目标是否在任一阶段成立；
- 建立 S01–S08 的输入记录与回放格式；
- 录制现有版本的输入/dt/几何，生成 golden trace；
- 用 S03 验证“吞字”是否复现、是否覆盖未删字符；
- 场景通过标准是真实不变量 + 用户实测体验，不是探针数量。

**出口**：能回答“问题发生在哪段输入、哪一帧、哪一层”。

### Phase 3：抽出 animation core（行为不变）

- 先抽 `DampedSpring` 的显式输入/输出与 `ShapePolicy`；
- 把 `TrailCorner` 的 UI 诊断依赖移到端口；
- 将分类/rank/时长/弹簧状态从 `CaretAnimator` 拆出；
- 预览与真机共用；
- 每一步跑同一 golden trace；任何差异先停止，不自动批准。

**出口**：不启动 IDE 就能重放完整动画；默认行为不变。

### Phase 4：平台、渲染、配置拆分（行为不变）

- `CaretAnimator` 缩为协调器；平台 I/O 与恢复/可见性策略分接口；
- `CaretTrailPanel` 只消费帧快照；
- 设置 schema、迁移、预设归属单独验证；
- 再拆设置页（按页/按组），不为了“文件短”一次重写 4613 行。

**出口**：架构规则可执行；设置和真机状态可回放、可迁移、可回退。

### Phase 5：一次只改一个体验问题

按证据排序，不预设一定改哪个：

1. 若 S03 证实前缘覆盖未删字符 → 对齐 short/leading 的具体规则；
2. 若跨行时间序列证实弹回来源 → 单独评估跨行 ShapePolicy；
3. 若帧报告证实调度空洞 → 改时钟/调度，而非形状；
4. 性能、真实 FPS 展示、新功能分别独立变更。

**出口**：每次交付只回答一个问题，带前后场景对照与用户验收。

---

## 8. 本轮方案的取舍与不做的事

| 选择 | 理由 |
|---|---|
| **不大重写** | 现有弹簧、字段表、诊断、持久化有大量已修历史；一次重写最容易丢行为 |
| **不先拆 4613 行设置页** | 它不解释当前手感主诉；先建立底座后按页拆，收益更可控 |
| **不先升级 Gradle 就宣布工程化完成** | 构建只是底座；不改到真实场景与权限，AI 仍可乱改 |
| **不引入大量框架** | 项目一个人维护；纯 Java 接口 + JUnit + ArchUnit/轻量检查已够 |
| **不继续堆金表** | 金表只能固定数字，不能替代输入/时间/屏幕的完整因果链 |
| **不承诺“真实 FPS”就是显示帧率** | Swing 绘制与屏幕呈现不同；报告必须标明口径 |
| **不把上游公式当绝对正确** | 它是对照基准；平台差异与用户体验仍需实测 |
| **不把统一模型误解为单一形状** | 四角弹簧与状态/时间流统一；多家手感通过明确策略与参数保留，可独立验收 |
| **不自动删除旧分支/文档/探针** | 先标有效、作废、历史，用户确认清单后处理 |
| **不并行推进多个行为实验** | 这正是最近无法归因、越改越乱的主要原因 |

---

## 9. 完成标准：什么才算“这次升级成功”

不是“类少了”“探针多了”“文档厚了”，而是：

1. **可复现**：指定 jar、源码 commit、配置快照、平台版本一一对应；
2. **可回放**：S01–S08 可重复跑，输入、时间、输出几何完整；
3. **可证明没乱改**：行为不变重构与旧 trace 一致；行为变化有独立批准记录；
4. **可定位**：bug 能落到 platform/classifier/shape/spring/render/scheduler 中一层；
5. **可验收**：不靠用户记忆，和真上游或同机前后场景对照；
6. **可回退**：默认配置、个人预设、jar、源码都有备份与恢复路径；
7. **可接手**：新会话只读少量活文档和当次 PROMPT，不需读所有历史；
8. **低成本执行**：机械任务交小模型，架构/验收由决策会话复核；不靠超长会话维持记忆。

---

## 10. 风险与尚未验证的事项

- 本方案是探查后的设计，**尚未验证 Gradle 能构建、JUnit 能接入、场景 runner 能在真实平台采集数据**；
- 场景 golden trace 是否足以反映“吞字”仍需 S03 的真实屏幕对照；
- 固定/可变 dt、子步进等不在本方案预选，必须由回放与实机结果决定；
- 设置 XML 的平台序列化细节、默认值迁移策略要单独做兼容性实验；
- 工作区列表只盘点，没有删除、合并或归档；
- 真上游源码在 VS Code 扩展目录中已读；第三方联网资料仅用于工程方法，不作为本项目手感证据；
- 用户指定的三份 UI 绘制资料已列入 §4.5，**本轮未完成原文核实**；不得据此声称某绘制瓶颈已定位；
- 0.9.160 的新 main 基线地位是用户决定；**2026-11-14 已执行 ff-only 收编并更新状态文档**
  （见 `docs/sessions/2026-11-14-engineering-baseline/REPORT.md`）。Phase 2 的测量与场景自动化仍未开始。

---

## 11. 外部资料与本轮采用方式

### 一手/官方资料（联网检索；WebFetch 受本机安全策略限制，未声称逐页读取）

- [JetBrains：Testing Overview](https://plugins.jetbrains.com/docs/intellij/testing-plugins.html)：真实平台实现上的模型测试，不是全面 mock。
- [JetBrains：Light and Heavy Tests](https://plugins.jetbrains.com/docs/intellij/light-and-heavy-tests.html)：测试项目复用与隔离。
- [ArchUnit User Guide](https://www.archunit.org/userguide/html/000_Index.html)：以可执行规则守包依赖、继承、循环等架构约束。
- [ApprovalTests.Java 架构](https://github.com/approvals/ApprovalTests.Java/blob/master/ARCHITECTURE.md)：received/approved 对照，差异由人批准。
- [Neovide 配置文档](https://neovide.dev/configuration.html)：动画参数原始参照；本项目指定真上游仍是本机 VS Code 扩展。
- [Neovide renderer 源目录](https://github.com/neovide/neovide/tree/main/src/renderer/cursor_renderer)：真实 Neovide 光标渲染实现位置，未把它与本扩展混为一谈。

### 用户指定、下一阶段正式核实的 UI 绘制资料

- [JetBrains 技术博客](https://blog.jetbrains.com/)：定位 *Investigating IntelliJ Platform UI Freezes* 原文，记录实际 URL 与核心实验方法。
- [IntelliJ Platform Threading Model](https://plugins.jetbrains.com/docs/intellij/threading-model.html)：EDT 与读写锁约束。
- [JetBrains 插件性能指南](https://plugins.jetbrains.com/docs/intellij/performance.html)：性能与 freeze 诊断；若地址失效需查迁移位置。
- 这些资料在本轮仅登记研究任务，未阅读全文；具体结论须来自后续原文阅读与本机实验。

### 工程方法参考

- [Characterization Tests: pin legacy behavior](https://developertoolkit.ai/en/workflows/test/characterization-tests)：重构前记录现有行为，区分保护与改变。
- [Gaffer on Games: Fix Your Timestep!](https://www.gafferongames.com/post/fix_your_timestep/)：固定步长累加器与插值的经典方案；**本项目闭式解弹簧不能照抄，故方案只采用“显式时间、分离仿真与呈现”**。
- [Android JankStats](https://developer.android.com/topic/performance/jankstats)：逐帧时长与 UI 状态共同分析卡顿的思路；本项目采集 Swing 对应阶段，不能直接套用其 API。
- [Frame time vs FPS](https://fpschecker.org/blog/frame-time-vs-fps)：平均 FPS 隐藏单帧停顿，帧间隔分布更接近卡顿；非官方工程参考，需以本机采集验证。
- [smear-cursor.nvim 动画设置](https://deepwiki.com/sphamba/smear-cursor.nvim/3.1-animation-settings)：同类弹簧光标实现的参考，未据此推断本项目行为。

---

## 12. 建议批准的范围

建议批准 **Phase 0 + Phase 1 的方案细化与执行准备**，不是直接批准全部重构：

- 基线已由用户定为 0.9.160；先给出收编它及工作区逐项处理清单；
- 再分别写零行为的 Phase 0 / Phase 1 PROMPT；
- Phase 2 先完成 UI 绘制瓶颈调查、真实帧间隔测量与场景设计，才允许进入动画核心抽取；
- 手感优化只能在 Phase 2 有真实证据之后开始。
