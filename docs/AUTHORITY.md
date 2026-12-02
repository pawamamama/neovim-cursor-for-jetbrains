---
status: contract
authority: 4
verified: 2026-12-02
scope: 定义文档权威层级、状态机、frontmatter 契约与 grandfather 政策
supersedes: -
superseded_by: -
implementation: built
---

# 文档权威模型（AUTHORITY）

> 这份文档回答三个问题：**两条说法冲突时信谁？**、**一份文档是「现状」还是「历史」？**、
> **新文档要写哪些元数据才算合规？**
>
> 它由 `tools/settings-probe/VDocMeta.java` 守门（M-0 ~ M-6）。规则写在文档里，
> 但**会不会红由探针决定** —— 这样做是为了避免「规范只写在文档里，实际没人执行」。

---

## 1. 权威层级（1 最高，5 最低）

**高层级覆盖低层级。** 低层级文档与高层级证据冲突时，以高层级为准，并把低层级文档改到
`historical` / `superseded`，或修正它。

| 层级 | 来源 | 为什么可信 |
|---|---|---|
| **1** | 代码 / 探针输出、安装 jar 内 `META-INF/plugin.xml` 的版本、提交 SHA | 可执行、可复现、可逐字节核对；不依赖人的记忆 |
| **2** | 全量门禁最后一行 `RESULT`、D0 退出码 | 是层级 1 的批量投影；一次运行给出该源码快照的检查结论（**不证明安装、发布或用户验收**） |
| **3** | `docs/STATE.md` 与 `CLAUDE.md` §二 | 状态快照，数字附复核命令；但**快照会过期**，冲突时回层级 1/2 复核 |
| **4** | `docs/ARCHITECTURE.md`、`docs/PARAMETER-MAP.md`、ADR / 契约类文档（含本文件） | 描述结构与规则；改代码后可能滞后，需按注释标记判断新鲜度 |
| **5** | `docs/sessions/` 的 PROMPT / REPORT、`docs/reference` 类资料、`docs/design/` 调研 | 过程与建议；**PROMPT / 设计文档不是「已实现」证据** |

**归档不在层级内。** 带 `historical` / `superseded` / `abandoned` 状态的文档
**永远不覆盖** `current` 文档，无论它写在哪个目录、由谁写的。

---

## 2. 文档状态机

六种状态，互斥：

| 状态 | 含义 | 典型位置 |
|---|---|---|
| `current` | 当前事实，可被当作现状引用 | `docs/*.md`、`docs/upstream/*.md` |
| `contract` | 规则 / 契约，约束后续行为（如本文件、变更契约） | `docs/*.md` |
| `reference` | 参考资料 / 调研 / 设计，不承诺是现状 | `docs/design/*.md`、`docs/*.md` |
| `historical` | 当时有效、现已过期，保留作历史 | `docs/archive/**` |
| `superseded` | 已被另一份文档取代，`superseded_by` 指向新文档 | `docs/archive/**` |
| `abandoned` | 已放弃的方向 / 作废的 PROMPT，不要重试 | `docs/archive/**` |

允许的流转：

```
reference ──验证并确认为现状──> current
current ──被新事实取代──> superseded（填 superseded_by）
current / contract ──过期──> historical
任意 ──放弃──> abandoned
```

**禁止**：`historical` / `superseded` / `abandoned` 出现在活跃扫描范围（M-3）；
`current` / `contract` 出现在 `docs/archive/**`（M-4）。
状态改为 `historical` / `superseded` / `abandoned` 后，**必须把文件移入 `docs/archive/`**，否则 M-3 会红。
状态转换后要同步 `supersedes` / `superseded_by`，不要把旧文档直接删掉。

---

## 3. frontmatter 契约

### 3.1 字段

| 字段 | 必填 | 合法值 | 说明 |
|---|---|---|---|
| `status` | **是** | `current` / `contract` / `reference` / `historical` / `superseded` / `abandoned` | 见第 2 节 |
| `authority` | **是** | 整数 `1..5` | 见第 1 节；数字越小越权威 |
| `scope` | **是** | 非空字符串 | 一句话说清「这份文档拥有什么事实」；`current` 文档的 `scope` 是唯一性判据 |
| `verified` | 条件必填 | `YYYY-MM-DD`（真解析，不是正则） | `status` 为 `current` / `contract` 时必填；其他状态若写了也要合法 |
| `supersedes` | 否 | 非空值；`-` 表示无 | 本文档取代了谁 |
| `superseded_by` | 否 | 非空值；`-` 表示无 | 本文档被谁取代 |
| `implementation` | 否 | `specified` / `built` / `installed` / `accepted` | 只允许用在「已落地」的判定上，见 3.3 |

未知字段（如 `title`、`tags`）允许存在，探针不会因此报错；但核心字段必须齐全。

### 3.2 语法

```yaml
---
status: reference
authority: 5
verified: 2026-12-02
scope: 一句话说明这份文档拥有什么事实
supersedes: -
superseded_by: -
implementation: specified
---
```

解析规则（`VDocMeta` 自己实现，不引入 YAML 库）：

1. 文件**第一行必须恰好是** `---`；向下找第一行恰好 `---` 作为结束；找不到 = 非法。
2. 中间每行按**第一个** `:` 拆成 key / value；空行和以 `#` 开头的行忽略。
3. value 去掉两端空白和成对引号。
4. **重复 key = 非法。**
5. `status` 为 `current` / `contract` 且缺 `verified`，或用 `java.time.LocalDate.parse`
   解析失败 = 非法。

### 3.3 `implementation` 的升级门槛

`implementation` 描述的是「落地到了哪一步」，**不允许凭 PROMPT 或设计文档往上升**：

```
specified   只有规格 / 设计 / PROMPT
built       代码或文档已落地，但还没经过用户验收
installed   已打进 jar 并安装（以 jar 内 META-INF/plugin.xml 版本为准）
accepted    用户已验收（口头或书面）
```

证据边界（**实现、安装、发布、用户验收是四件事**）：

| 升级到 | 能支撑的证据 | 不能支撑 |
|---|---|---|
| `built` | 当前源码 + 探针 / 门禁输出；REPORT 里可复现的实测数据 | 已安装、已发布、用户观感 |
| `installed` | jar 内 `META-INF/plugin.xml` 版本 + 安装记录 | 用户已接受观感 |
| `accepted` | 用户明确验收的原话 / 记录 | 门禁绿、已安装、REPORT 写完、tag / Release |

**结构校验只证明格式合法，不证明事实真实。** `VDocMeta` / `VDocIndex` 通过只说明
frontmatter、路径、计数符合规则；文档里的散文结论仍要按第 1 节的层级核对。
REPORT 写「已修复」不等于用户已验收；安装脚本自检通过也不等于用户已接受。

---

## 4. 冲突处理

1. **先按层级**：高层级覆盖低层级（见第 1 节）。
2. **同层且没有明确替代关系时，不要猜。** 在结论里显式输出：
   - `NEEDS_VERIFICATION`：能通过跑命令 / 读代码解决，但本轮没做；
   - `USER DECISION REQUIRED`：属于产品决策，必须由用户裁决。
3. **PROMPT / 设计文档不是「已实现」证据。** 代码、探针、门禁、jar 能支撑 `built` / `installed`；
   `accepted` 只能由用户明确验收记录支撑。
4. 两份 `current` 文档声明同一个 `scope` = 冲突，`VDocMeta` 的 M-5 会直接判红。
   处理方式：合并、给其中一份改 `scope`，或把旧的一份改为 `superseded`。

---

## 5. grandfather 政策

- `docs/_meta/grandfather.txt` 是**豁免清单**，只列 P2（2026-12-02）起点**已经存在**的
  扫描范围文档。这些文档不要求 frontmatter，免得为了过门禁而给 43 份旧文档补元数据。
- **新文档不要把路径追加进 grandfather。** 新建文档必须自带 frontmatter；
  追加路径 = 绕过门禁，属于违规。
- grandfather 清单只减不增：某份旧文档被归档 / 删除后，可以把它从清单里删掉；
  想「临时放行」一份新文档，正确做法是补 frontmatter，不是改清单。
- 清单文件缺失时 M-1 直接 FAIL —— **不允许门禁在没有豁免清单的情况下空转**。

---

## 6. VDocMeta 当前扫描范围

| 范围 | 是否扫描 | 说明 |
|---|---|---|
| `docs/*.md` | 是 | 排除 `docs/INDEX.md`；`docs/AUTHORITY.md` 必须合规 |
| `docs/design/*.md` | 是 | — |
| `docs/upstream/*.md` | 是 | — |
| `docs/_templates/**` | 否 | 模板本身不参与校验 |
| `docs/_meta/**` | 否 | 元数据文件不是文档 |
| `docs/sessions/**` | 否 | 会话 PROMPT / REPORT，暂不强制 |
| `docs/archive/**` | 只查 M-4 | 不得声明 `current` / `contract`；解析失败也红 |
| `plans/`、`build/`、`tools/` | 否 | 暂不强制 |

---

## 7. 本文件的元数据

```yaml
---
status: contract
authority: 4
verified: 2026-12-02
scope: 定义文档权威层级、状态机、frontmatter 契约与 grandfather 政策
supersedes: -
superseded_by: -
implementation: built
---
```

`implementation: built` 表示这套模型和 `VDocMeta` 已落地，但**尚未经用户验收**；
用户明确验收后，由主决策**据用户确认**登记 `accepted`（不得自行改判验收结论或扩大范围）。本轮不要写 `accepted`。

---

## 8. 复核命令

```powershell
# 0) 解析当前 Git 工作树根（根目录 / src 子目录都指向同一棵树；主库只读时不要写死主库）
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

# 单独跑元数据门禁（需先跑过一次全量门禁，生成 build/v2-probe/probe）
java -Dfile.encoding=UTF-8 "-Dneovide.repo=$repo" `
     -cp (Join-Path $repo 'build/v2-probe/probe') VDocMeta

# 全量门禁（唯一权威入口）
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo
```
