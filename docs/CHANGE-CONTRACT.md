# 变更契约（AI 与人类执行会话共用）

> 建立：2026-11-14 · 状态：活文档
> 目的：**把"AI 不许乱改"变成可检查的书面条件**，而不是靠模型记忆或口头提醒。
> 本文不取代 `docs/SESSION-PROTOCOL.md` 的 PROMPT/REPORT 模板；它规定的是**每轮任务必须写清、
> 执行会话必须遵守、审查会话必须核对**的最小契约。
>
> 相关：[ARCHITECTURE.md](ARCHITECTURE.md) · [SCENARIOS.md](SCENARIOS.md) ·
> [WORKFLOW.md](WORKFLOW.md) · [WORK-DISCIPLINE.md](WORK-DISCIPLINE.md) ·
> [design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md](design/ITERATIVE-DEVELOPMENT-UPGRADE-2026-11-14.md)

---

## 1. 一句话

**没有变更契约，不开工；契约里没写的文件，不改；契约里没批的行为变化，不做。**

---

## 2. 每轮任务的最小契约

每个非平凡任务（改代码、改探针、改构建、改安装、改写行为）都必须在 `PROMPT.md`
或独立契约文件里写明下面这些字段。字段缺一不可；缺了就停下问决策会话。

```yaml
change_id: <日期>-<主题>
base:
  commit: <可复现的提交；不写死过期 hash，写清如何取得>
  jar_sha256: <当前安装 jar 的哈希，或指向 BASELINE-MANIFEST>
  xml_sha256: <当前配置快照的哈希，或指向 BASELINE-MANIFEST>
type: refactor | behavior | docs | tooling
allowed_paths: [ ... ]
forbidden_paths: [ ... ]
behavior_change: none | <逐条描述旧行为 → 新行为 → 用户可见差异>
scenario_ids: [ S01, S03, ... ]
required_checks: [ ... ]
acceptance_owner: user
stop_conditions: [ ... ]
```

### 2.1 `type` 的语义（不许混用）

| 类型 | 允许改什么 | 行为变化 | 典型任务 |
|---|---|---|---|
| `docs` | 只改 `.md` / 文档目录 | 必须为 none | 状态更新、架构文档、索引 |
| `tooling` | 构建/安装/门禁脚本、诊断工具 | 必须为 none（工具本身不算产品行为） | 修 Gradle、加测量脚本 |
| `refactor` | 生产代码结构 | **必须为 none** | 抽接口、拆类、去重复 |
| `behavior` | 生产代码行为 | **必须单独审批并逐条列出** | 改时长公式、改默认值、加开关 |

**把行为变化混进 `refactor` 是最危险的做法。** 如果重构过程中发现必须改默认行为，
立即停止，把任务改成 `behavior`，重新走审批；不得"顺手改一下"。

### 2.2 `allowed_paths` / `forbidden_paths`

- `allowed_paths` 必须写到**文件或目录级**，不能写"相关文件"。
- 清单外的文件要改 → **停止并回到决策**，不得自行扩大。
- 永久禁区（除非任务书逐条列出并说明理由）：
  - `src/main/java/.../core/NeovideConfig.java`（D0 零 diff）
  - `tools/settings-probe/**` 的既有断言方向
  - `build/install.ps1` 的"备份 + 全量还原"语义
  - 用户配置目录（`%APPDATA%\JetBrains\...`）

### 2.3 `behavior_change`

必须能回答三个问题：

1. **旧行为是什么**（可复现的输入 + 可观测的输出）。
2. **新行为是什么**（同一输入下的新输出）。
3. **用户会看到什么差异**（不是"应该更好"，而是"哪个场景、哪一帧、哪个开关"）。

`none` 不是"我觉得没变"，而是"有命令/场景证明没变"。

### 2.4 `scenario_ids`

指向 [SCENARIOS.md](SCENARIOS.md) 的 S01–S08。行为任务必须至少绑定一个场景；
重构任务必须说明哪些场景用于证明"行为不变"。

### 2.5 `required_checks`

按任务类型至少包含：

| 类型 | 必跑 |
|---|---|
| `docs` | 文档链接检查；涉及三份状态文档时跑 `VDocCheck`；不强制全量门禁 |
| `tooling` | 工具自身自检；不得改变生产 jar |
| `refactor` | D0 + 全量门禁 + 至少一个"行为不变"场景/金表；改动探针时做变异测试 |
| `behavior` | D0 + 全量门禁 + 场景前后对照 + 用户实机验收 |

**门禁是唯一权威测试入口**：

```powershell
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr
```

看最后一行 `RESULT`，不要看中间某个探针的 PASS。**不得并发跑两次**（共用编译目录会假红）。

### 2.6 `stop_conditions`

至少包含下面这些；任务书可以再加：

- 起点与任务书不符（HEAD、分支、jar 版本、worktree 数量、未跟踪文件状态）。
- 清单外文件必须修改。
- 行为变化无法用场景/探针证明。
- 门禁出现"写死总数"表之外的新红（先分辨契约变更还是真回归；分辨不了就停）。
- 需要 push / 建 PR / 改 remote / 安装 jar，但任务书未授权。
- 用户配置、备份或安装目录出现预期外的改动。
- 两个会话同时操作同一仓库 / 同时跑门禁。

---

## 3. 硬规则（违反即返工）

1. **不为了让门禁变绿而改测试。**
   - 先分类：契约变更（功能确实变了，断言该改）还是真回归（代码坏了，不能改断言）。
   - 契约变更必须写清理由 + 做变异测试；真回归必须回代码查。
2. **不把注释、提交信息、文档、推测当源码事实。**
   - 结论必须来自当前源码、探针输出、实机日志或可复现命令。
   - 发现注释与代码不符，标 `@stale` 或 `ASK-HUMAN`，不要照注释改代码。
3. **当前运行 jar 必须可追溯到源码。**
   - 交付物记录：源提交、构建时间、平台 classpath、jar SHA256、配置 SHA256。
   - 安装版本读 jar 内 `META-INF/plugin.xml`，**不用文件名判断**（恒为 `0.9.8.jar`）。
4. **一次只做一个行为实验。**
   - 不同时改多个手感变量；不把"顺手修"混进主任务。
5. **用户保留最终体验裁决权。**
   - 探针绿 ≠ 手感对；参数相同 ≠ 体验相同。
   - 任何"更好/更顺/不土"的判断只能由用户实机给出。
6. **不静默吞异常、不静默降级。**
   - `catch` 必须回滚状态 + 打 warn；无法恢复就停止并报告。
7. **不删除、不移动、不归档任何文件/分支/worktree，除非任务书列出清单并获用户确认。**
8. **不 push、不建 PR、不改 remote，除非任务书明确授权。**
9. **不把"方案"写成"已完成"。**
   - 未验证项必须出现在 REPORT；未运行的命令不能写成结果。
10. **两个会话不得同时跑门禁。**
    - 共用 `build\v2-probe\classes`；并发会 ClassNotFoundException → 假红。

---

## 4. 当前基线（2026-11-14）

| 项 | 值 |
|---|---|
| 开发基线 | **0.9.160**（用户 2026-11-14 验收为"比之前好但整体不是最终目标"） |
| main | 已 ff-only 收编 `claude/maxdt-upstream-1over30-8c768b`，无 merge 提交 |
| 安装 jar | 0.9.160，SHA256 与分支 `dist/neovide-cursor-0.9.160.jar` 相同 |
| 配置快照 | 完整 XML 已备份，哈希见 [sessions/2026-11-14-engineering-baseline/BASELINE-MANIFEST.md](sessions/2026-11-14-engineering-baseline/BASELINE-MANIFEST.md) |
| 探针 | 124 个 `V*.java` / 139 个 `*.java` / 123 个注册 |
| D0 | 零 diff |
| 构建可复现性 | **未验证**：本轮不重打包，不声称能 bit-for-bit 重建 jar |

**基线地位**：0.9.160 是当前开发基线，**不是最终手感目标**。
用户已明确：目标是统一四角弹簧模型上尽量还原多家手感；不得把"用户可能没测到"当理由。

---

## 5. 契约与 PROMPT / REPORT 的关系

```
决策会话：写 PROMPT（含本文 §2 的契约字段）
   ↓
执行会话：按契约开工；越界即停；完成后写 REPORT（含契约核对表）
   ↓
审查会话：只读核对"做了什么 vs 契约允许什么"；不改文件
   ↓
用户：验收体验与交付物
```

- 契约字段不完整 → 执行会话停，不猜。
- 契约与用户当场决定冲突 → 停，记录冲突，不挑一个继续。
- 契约执行完毕 → REPORT 必须逐条回答：哪些字段满足、哪些偏离、为什么。

---

## 6. 本文不授权任何事

本文是**约束**，不是任务书。它不授权改任何代码、装任何 jar、跑任何破坏性命令。
具体做什么，永远看当轮 `PROMPT.md` 与用户指令。
