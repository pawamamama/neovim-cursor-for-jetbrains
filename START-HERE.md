# 开发档案 —— 从这里开始

> **版本：v0.9.168**（0.9.164 + detail-painted 遥测流 / 跨行对照取证 / 拉伸上限对齐上游 100 · 最后更新：2026-12-03）
>
> **这一页是导航页，不是状态真值。** 版本 / 探针数 / 工作区 / main 状态一律看 `docs/STATE.md`（P0 实测）与 `CLAUDE.md` §二（门禁守卫）；P1 已落地。
> 本页只保留 `VDocCheck` D-1/D-2 要求的版本号与探针数两行，其余数字不在此维护（防漂移）。
>
> 如果你是新会话，读完这一页就知道该干什么。

---

## 使用入口（先读这 12 行）

你只需要对主会话说清四件事：

1. **目标**：要改什么、要看到什么。
2. **验收**：怎么算做好（哪个场景、哪条命令、什么观感）。
3. **禁止**：这轮不能碰什么（安装 / 提交 / 改 Java / 联网 / 动配置……）。
4. **是否安装**：只改文档、只打包、还是打完要装。

PROMPT、文件白名单、子代理分工由主决策写；你只做最终验收（`accepted` 只能由你触发）。
**预检 ≠ 测试 ≠ 打包 ≠ 安装**：预检是只读体检，测试是全量探针，打包只产 jar，安装才动 IDE。
命令一律先用 `$repo = git rev-parse --show-toplevel` 定位当前树。`-Repo` 只传给支持它的入口
（`workspace-check.ps1`、`build-v-probes.ps1`、`offline-build.ps1`）；`install.ps1` **没有** `-Repo` 参数，
用 `Join-Path $repo 'build/install.ps1'` 定位。不要把 `main` 当成所有命令的默认目标。
构建/打包的唯一用法见 [docs/BUILDING.md](docs/BUILDING.md)；阶段进度见桌面计划 §10，本页不抄表。

---

## 0. 三十秒了解这个项目

**是什么**：JetBrains IDE 插件的光标拖尾动画（Neovide 风格）。
光标移动时不是简单平移，而是四角各自挂阻尼弹簧、按运动方向分配不同时长，
把矩形拉成平行四边形 —— 视觉上就是「拖尾」，不是叠加残影。

**技术栈**：Java 21。日常编译 / 打包走离线 `javac` + `jar`（`build/offline-build.ps1`，
唯一用法见 `docs/BUILDING.md`）。Gradle 文件仍在库（`build.gradle.kts` / `gradlew` / `gradle/wrapper/`），
但本地 IDE 路径、旧版本号和 wrapper 缓存都**未验证** —— 只作备用方向，不是可用路径。

**规模**（2026-12-02 实测，`wc -l` 口径）：
```
生产代码   src/main/java/.../neovidecursor/   56 文件 / 29,834 行
探针       tools/settings-probe/*.java        149 文件 / 46,035 行（134 个 V*.java）
基准程序   tools/bench/Bench*.java            16 个
```

**探针比生产代码还多** —— 这个项目的惯例是「改任何行为都要有守门探针」。

---

## 1. 开工预检与三道门禁（改完必跑）

**开工时手动跑一次只读预检；改完仍必须跑下面的 D0 + 全量门禁。**

```powershell
# 0) 解析当前 Git 工作树根（根目录 / src 子目录都指向同一棵树；任务树里不要退回主库）
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

# ⓪ 手动只读预检（默认离线、不跑全量、不加锁、不联网、不读用户配置）
#   文档任务用 -Type docs；工具任务用 -Type tooling；源码任务用 -Type source 并显式 -Libs
#   -Json 取完整结果
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/workspace-check.ps1') -Repo $repo -Type docs

# ① D0：core/NeovideConfig.java 必须零 diff
git -C $repo diff --exit-code HEAD -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# ② 全量探针（从文件读清单，不要手写副本）
#    ⚠️ 显式传 -Repo $repo；漏传会默认编译主仓库 → 假绿
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo
```

**⓪ 不是门禁**：exit 0 只表示声明的契约 / 依赖 / 证据没有失败（可能有 WARN），
exit 1 表示这些声明不满足，参数 / 解析错误 exit 2；**都不证明产品行为或用户验收**。
它不替代下面的全量门禁，也不设为自动 hook；预检是否通过以当轮实际运行输出为准。

**当前基线**：本文不预先给出通过结论，以本轮全量门禁最后一行 `RESULT` 与完整日志为准。
计时 / 环境敏感项（如 `VSleep` / `VSleep2`）和 informational（`VRegr2` 的 R-5/R-6）
若当次未通过，按真实名单与数字披露，不追绿、不预测本轮结果；也不把「多数探针 exit 0」
简称为整个门禁通过。门禁结果与探针数见 `CLAUDE.md` §二。

---

## 2. 现在能做什么 / 什么不能做

### 已实现（不要重做）

| 功能 | 版本 | 守门探针 |
|---|---|---|
| 四角弹簧拖尾 | 0.9.0 | `PhysicsParity` |
| 设置面板（14 滑块 + 9 复选框 + 4 下拉） | 0.9.62 | 组件树比对 |
| 3 动画预设 + 6 颜色预设 | 0.9.62 | `VPreset` |
| 多光标 | 0.9.32 | `VMulti` |
| rank 塌缩修复（单行斜缎带） | 0.9.77 | `VRankCollapse` |
| 斜度参数（0=纯矩形 / 100=上游） | 0.9.81 | `VSlopePreset` |
| 光标渐变（双拼） | 0.9.85 | `VRgbWash` |
| 彩虹 / 双拼互斥 | 0.9.86 | `VRainbowSep` |
| 设备级字段不跟自定义预设 | 0.9.87 | `VSwitchKeysGap` |

### 已验证做不到（不要再试）

| 想法 | 为什么不行 | 出处 |
|---|---|---|
| 前缘硬吸附产生「左半边」 | **能做到，但和「锁两个角」是一回事**（见 §5） | `UPSTREAM-VSCODE-RESEARCH.md` §3.1 |
| 描边替代多层 fill 画辉光 | 实测 0.94x（更慢） | `PERFORMANCE-FPS.md` |
| `timeBeginPeriod` 提帧率 | 无收益 | 同上 |
| 忙等 / `parkNanos` | 更差（180 vs 221 / 8.65ms vs 4.09ms） | 同上 |
| 自适应辉光降级 | 用户否决（与多光标开关语义重复） | `NEXT-STEPS.md` |

---

## 3. 文档地图

### 必读（按顺序）

| 文档 | 什么时候读 |
|---|---|
| **本页** | 任何时候，先读 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | **接手 / 改代码前**：真实调用链、模块边界、MAX_DT |
| [docs/CHANGE-CONTRACT.md](docs/CHANGE-CONTRACT.md) | **每个非平凡任务开工前**：允许改什么、什么算停 |
| [docs/WORK-DISCIPLINE.md](docs/WORK-DISCIPLINE.md) | **动手前必读**，747 行 / 13 条编号纪律 + 13 个专题 |
| [docs/SCENARIOS.md](docs/SCENARIOS.md) | 想知道"真实用户动作怎么验收" |
| [docs/PARAMETER-MAP.md](docs/PARAMETER-MAP.md) | 改任何参数归属前 |
| [docs/NEXT-STEPS.md](docs/NEXT-STEPS.md) | 想知道下一步做什么 |

### 按任务查

| 任务 | 读这个 |
|---|---|
| 改物理 / rank / 斜度 | [docs/design/RANK-COLLAPSE-FIX.md](docs/design/RANK-COLLAPSE-FIX.md) |
| 对齐真上游手感 | [docs/upstream/SOURCE.md](docs/upstream/SOURCE.md) / [BEHAVIOR.md](docs/upstream/BEHAVIOR.md) / [DEVIATIONS.md](docs/upstream/DEVIATIONS.md) |
| 调查绘制 / 帧率瓶颈 | [docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md](docs/design/INTELLIJ-UI-RENDERING-RESEARCH-PLAN.md) |
| 改颜色 / 渐变 / 彩虹 | [docs/COLOR-STATE-DECISIONS.md](docs/COLOR-STATE-DECISIONS.md) |
| 优化性能 | [docs/PERFORMANCE-FPS.md](docs/PERFORMANCE-FPS.md) |
| 发版 | [docs/RELEASE-SAFETY.md](docs/RELEASE-SAFETY.md) |
| 改设置面板 | [docs/IDEA-PLATFORM-OPTIMIZATION.md](docs/IDEA-PLATFORM-OPTIMIZATION.md) |
| 接手这个项目 | [docs/SKILL-neovide-cursor-plugin-handoff.md](docs/SKILL-neovide-cursor-plugin-handoff.md) |

### 历史留痕（不要当现状）

已移入归档：[`docs/archive/`](docs/archive/) 下的
`PROGRESS.md` / `VERSIONS.md` / `ROADMAP.md` /
`0.9.8-TASKS.md` / `AUTONOMOUS-TASKS.md` / `ASSERTIONS.md` /
`MANUAL-ACCEPTANCE-0.9.5.md` / `USER-FEEDBACK-0.9.5.md` / `TONIGHT-*.md`

这些停在 0.9.5 ~ 0.9.33 期间，只保留历史价值。

**例外：[LESSONS.md](LESSONS.md) 仍在根目录** —— 612 行踩坑记录，
自称「权威汇总·遇到问题先查这里」，是活文档（只是内容停在 0.9.5），不要归档。

---

## 4. 项目地形

```
src/main/java/com/github/yyyolo7a79/neovidecursor/
  core/            物理引擎（DampedSpring / TrailCorner / NeovideConfig）
                   ⚠️ NeovideConfig 零 diff（D0 门禁）
  settings/        State / 预设 / 字段表
  ui/              绘制 + 帧调度
  ui/settings/     设置面板（~2700 行）
```

### 关键类

| 类 | 职责 |
|---|---|
| `TrailCorner` | 一个角点的 X/Y 双弹簧 + 按 rank 分配时长 |
| `SpringTrail` | 四个角的管理 + `assignRanks()` 排序 |
| `DampedSpring` | 阻尼弹簧积分（`update()` 首句时长 <= dt 就归零） |
| `CaretTrailPanel` | Java2D 绘制（辉光 + 主体填充） |
| `CaretAnimator` | 每帧驱动 + 从 State 同步设置 |
| `RenderScheduler` | 固定频率渲染线程（自愈：3 次异常置空线程） |
| `NeovideCursorSettings` | State（30 个字段）+ 四层持久化拷贝（完整链路是**六层**，见 CLAUDE.md 陷阱 2） |

---

## 5. 最近的关键发现（0.9.87）

### 「左半边」的真相

之前记的是「做不到，因为上游 2 角、我们 4 角」。**实测后发现更精确的结论**：

```
锁住的角        左边缘斜  右边缘斜  拉伸px
基线            2.11     4.06     8.26
TR+BR（前缘）   2.11     0.00    11.58   ← 前缘完全直 + 后缘斜 = 左半边
TL+BL（后缘）   0.00     4.06     6.16   ← 后缘直 + 前缘斜 = 右半边
```

**锁「运动方向那一侧的两个角」，前缘斜度精确为 0.00，就是「左半边」。**
而且拉伸从 8.26 涨到 11.58，效果更强。

**不需要新机制** —— `DampedSpring.setAnimationLength()` 是 public，物理层本来就支持。
缺的只是「锁哪两个角」的判断（按 alignment 选 rank 2/3）。

**用户已定形态（2026-10-25）：做成开关，默认关。**
**2026-10-31 已实现；2026-11-01 实机验收不可行后回退；2026-11-08 已重新接线。**
当前三路径：短跳前缘 20ms；跨行且非 A-like 时对齐度 >0.5 的前缘角 0ms；
A-like 实验不读该开关。源码见 `CaretAnimator` → `SpringTrail` → `TrailCorner.jump`，
守门 `VLeadingSnap` L-21/L-22/L-23；完整说明见 `docs/ARCHITECTURE.md` §5.4。
以下「实现要点」是 2026-10-29 的历史方案记录，细节以当前代码为准。

实现要点（不需要新机制）：
1. `TrailCorner` 加 `setLeadingSnap()` → `springX/springY.setAnimationLength(0.0)`（已是 public）
2. `SpringTrail.assignRanks()` 末尾按开关给 `order[2]/order[3]` 调它
3. State 加字段 —— **六层拷贝**（纪律四-B 的「四层」只覆盖持久化回路，缺 ⑤消费者/⑥UI 控件；见 CLAUDE.md 陷阱 2 与 §7.0）
4. 面板加复选框 —— **先问用户**
5. 探针断言「开时前缘斜度==0.00 且后缘>0」

### 参数归属的三套清单

```
AnimPreset                    14 个观感值（13 项生效 + smoothTicks；实例字段/构造参数 15 个，含 name）
SettingsField.PRESET_FIELDS   13 个（自定义预设快照；2026-10-28 由 26 收缩，只留会生效的）
applyAnimPresetFields 实写    13 个（给内置预设）
matchAnimPreset 比较          13 个（与上面同源）
```

**当前三份清单同源，都是 13 项。** 历史上的 `26 ≠ 14` 是两套机制，已统一；
详见 `PARAMETER-MAP.md` 与 `VFieldDomain`。

---

## 6. 已知遗留

### 6 个过期探针断言 —— ✅ 2026-10-28 已全部修绿

| 探针 | 原失败数 | 根因（两类） |
|---|---|---|
| `VSepBound` | 8 | 过期基线：`format` 改成「跳过非法名条目 + 写 warn」、`isValidName` 补了 XML 码点校验、颜色退出预设域 |
| `VReset2` | 2 | 索引契约破裂（启发式定位到「多光标不辉光」）+ 装置只写 8 个字段 |
| `VCustom` | 2 | 夹具用了已退出预设域的 `tailColor` + 装置只写 8 个字段 |
| `VTools` | 1 | 手抄的「预设域」只有 9 个键（漏 `slopeTicks` / `stretchRatioK`） |
| `VHints` | 1 | 索引契约破裂：`sliders.get(8)` 是 `cursorHeightRatio`，不是 `animationLength` |
| `VSleep` | 1 | 过期基线：15.6 ms 时钟台阶在本机 JDK 21 上不成立（实测 6.00 ms） |

> 生产代码零改动；5 组变异测试均已证明改后的断言抓得住。逐条证据见 `docs/NEXT-STEPS.md` §7.1.1。
> `VRegr2`（13 通过 / 2 失败）是 **informational**，本次未动 —— 但那两条是**真功能缺口**，不是过期断言。
> `VDefects` 与 `VSnap` 已于 2026-10-27 修绿（改断言方向，不删断言）。

### 技术债

| 项 | 说明 |
|---|---|
| `typingSmoothness` 是死数据 | 在 `AnimPreset` 里有字段但 `applyAnimPresetFields` 不写 |
| 颜色三字段双写 | `tailColor`/`shadowColor`/`rgbGradient` 同时被动画预设和颜色预设写 |
| 双拼强度是常量 | `DUAL_TONE_LUMA_FACTOR = 0.58f`，用户要求做成参数条（10 处改动） |

---

## 7. 工作方式（用户明确要求）

1. **语义不清晰先问，不许猜** —— 本项目在「RGB/彩虹/双拼/辉光」上连猜错 6 次
2. **看可维护性，不是最小改动** —— 两次「最小改动」累计产生 140 行死代码
3. **加 UI 控件前先问**
4. **删除/移动前先列清单确认**
5. **文档写「为什么」，不只写「是什么」** —— 用户是自学者

---

## 8. 常用命令

```powershell
# 0) 先解析当前树根；下面的命令都指向这棵树，不写死主库
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

# 全量门禁（唯一权威测试入口；看最后一行 RESULT，不要手写 javac 代替）
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo

# 只打包 / 安装是另外两件事，唯一用法见 docs/BUILDING.md 与 CLAUDE.md §三。
# 安装示例：install.ps1 没有 -Repo；-Version 必须是数字 x.y.z，占位符必须替换并加引号。
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'build/install.ps1') -Version '<x.y.z>' -NoStart
```
