# PROMPT · <YYYY-MM-DD> · <主题>

> 执行（子代理或手工会话）只读本文件，不要回翻对话。过程草稿写 `.scratch/<change-id>/`，**不创建正式 REPORT**；
> 报告定稿时才写 `docs/sessions/<YYYY-MM-DD>-<主题>/REPORT.md`（与 PROMPT 同目录），并同步同目录 `SESSION-STATUS.md` 为 `delivered`。
> 执行必须创建 / 更新同目录 `SESSION-STATUS.md`：初始 `state: planned`，交付后改 `delivered`。
> 工作树：<用 `git rev-parse --show-toplevel` 核实；主库只读时写任务树>。
> 逻辑角色：主决策写 PROMPT 并编排；执行 writer 只改白名单；唯一验证负责人由 PROMPT 明确指派（同一执行代理可停写、冻结 diff 后担任）；独立审查必须是未参与实现的只读方。
>
> 模板来源：`D:\claudework\_templates\claude-workspace-workflow.md` §4.4 + 本项目补充。

---

## 0. 背景与证据

- 现状：<一句话>
- 已确认的事实：<日志 / 配置值 / 复现步骤 / 文件行号 / 探针输出>
- 相关文件：<路径列表>
- 基线：分支 `<名字>`，HEAD 用 `git rev-parse HEAD` 核实（不写死），版本 `<x.y.z>`（读 jar 内 `META-INF/plugin.xml`）
- 契约：`type: docs|tooling|refactor|behavior`；`behavior_change: none|<逐条>`；`acceptance_owner: user`；`verification_owner: main-or-one-explicit-verifier`

## 1. 目标（可验收）

<完成后应达到的状态。每条都要能用命令或文件检查。>

1. <目标 1，附验收方法>
2. <目标 2，附验收方法>

## 2. 非目标（明确不做）

1. <不做的事 1>
2. <不做的事 2>

## 3. 允许改的文件

**新建：**

- `<path>`

**修改：**

- `<path>`

**报告（与 PROMPT 同目录，随仓库跟踪）：**

- `docs/sessions/<YYYY-MM-DD>-<主题>/REPORT.md`
- `docs/sessions/<YYYY-MM-DD>-<主题>/SESSION-STATUS.md`

其余文件只读。需要改清单外文件，先停下，在 REPORT 里写「阻塞：需要改 X，因为 Y」。

## 4. 验收标准

1. <可检查的条件>
2. <可检查的条件>
3. 变异测试全部做过并恢复，最终工作区无残留。

## 5. 必跑命令

```powershell
# 0) 解析当前 Git 工作树根（根目录 / src 子目录都指向同一棵树）
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

# 1) 全量门禁（唯一权威；不要并发跑；只由唯一验证负责人跑）
pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'tools/settings-probe/build-v-probes.ps1') -Repo $repo

# 2) D0：核心配置必须零 diff（HEAD 覆盖暂存 + 未暂存）
git -C $repo diff --exit-code HEAD -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 3) 空白检查
git -C $repo diff --check

# 4) 计数复核（写进文档的数字必须来自这里；从根目录或 src 子目录执行都指向同一棵树）
(Get-ChildItem -LiteralPath (Join-Path $repo 'tools/settings-probe') -Filter 'V*.java' -File).Count
(Get-ChildItem -LiteralPath (Join-Path $repo 'tools/settings-probe') -Filter '*.java' -File).Count
# 行数口径 = wc -l：数换行符，不用 Measure-Object -Line（会漏空行）
(Get-ChildItem -LiteralPath (Join-Path $repo 'tools/settings-probe') -Filter '*.java' -File |
    ForEach-Object { ([regex]::Matches((Get-Content -LiteralPath $_.FullName -Raw), "`n")).Count } |
    Measure-Object -Sum).Sum
(git -C $repo ls-files '*.md' | Measure-Object -Line).Lines
```

把关键输出贴在 REPORT 里。**不要手抄上一版的数字。**

## 6. 禁止事项

- 不扩大范围；不改需求。
- 不为了让门禁绿而改断言、放宽校验或删检查。
- 不并发跑两次门禁（共用 `build\v2-probe\classes`，会假红）。
- 不 push、不发布、不打 tag；`commit` 默认不授权，只有本 PROMPT 明确授权时才在本地提交。
- 不改 `core/NeovideConfig.java`（D0）。
- 不在 `build/` 下新增一次性脚本。
- 不引入新依赖。
- 执行代理不得再生成子代理；主决策可按白名单编排一名执行 writer + 一名只读 reviewer。
- `commit` / `push` / 安装 / 删除 / 移动默认不做，除非本 PROMPT 明确授权。

## 7. 分支与版本

- 分支：`<名字>`
- 基于：`<commit>`
- 版本号：<需要改就写，不需要写「不改」>
- 远程：不 push；tag 不动。
- 验证负责人：`<主决策本人 / 唯一指定验证人>`；独立审查：`<只读，不参与实现>`

## 8. 报告要求

按 `REPORT-TEMPLATE.md` 写，放到 `docs/sessions/<YYYY-MM-DD>-<主题>/REPORT.md`。必须包含：
结论 / 改动清单 / 证据 / 门禁数字 / 反证或变异测试 / 未验证项 / 遗留 / 下一轮建议。
交付后把同目录 `SESSION-STATUS.md` 改为 `delivered`；`accepted` 只能由用户验收触发。

> 报告里不要写「已完成」却没有命令输出。门禁日志与最终文档检查要分别绑定各自的文件指纹。
