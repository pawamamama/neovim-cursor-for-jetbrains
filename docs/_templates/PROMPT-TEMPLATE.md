# PROMPT · <YYYY-MM-DD> · <主题>

> 执行会话只读本文件，不要回翻对话。完成后把 REPORT 写到
> `docs/sessions/<YYYY-MM-DD>-<主题>/REPORT.md`（与 PROMPT 同目录）。
> 执行会话必须创建 / 更新同目录 `SESSION-STATUS.md`：初始 `state: planned`，交付后改 `delivered`。
> 项目：`D:\deepseekwork\neovim-cursor-pr`
>
> 模板来源：`D:\claudework\_templates\claude-workspace-workflow.md` §4.4 + 本项目补充。

---

## 0. 背景与证据

- 现状：<一句话>
- 已确认的事实：<日志 / 配置值 / 复现步骤 / 文件行号 / 探针输出>
- 相关文件：<路径列表>
- 基线：分支 `<名字>`，commit `<用 git log -1 核实，不要写死>`，版本 `<x.y.z>`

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
# 1) 全量门禁（唯一权威；不要并发跑）
pwsh -NoProfile -ExecutionPolicy Bypass -File tools\settings-probe\build-v-probes.ps1 -Repo D:\deepseekwork\neovim-cursor-pr

# 2) D0：核心配置必须零 diff
git diff --exit-code -- src/main/java/com/github/yyyolo7a79/neovidecursor/core/NeovideConfig.java

# 3) 空白检查
git diff --check

# 4) 计数复核（写进文档的数字必须来自这里）
ls tools/settings-probe/V*.java | wc -l
ls tools/settings-probe/*.java | wc -l
cat tools/settings-probe/*.java | wc -l
git ls-files '*.md' | wc -l
```

把关键输出贴在 REPORT 里。**不要手抄上一版的数字。**

## 6. 禁止事项

- 不扩大范围；不改需求。
- 不为了让门禁绿而改断言、放宽校验或删检查。
- 不并发跑两次门禁（共用 `build\v2-probe\classes`，会假红）。
- 不 push、不发布、不打 tag；只在本地 commit。
- 不改 `core/NeovideConfig.java`（D0）。
- 不在 `build/` 下新增一次性脚本。
- 不引入新依赖。
- 不生成子代理；本任务由执行会话自己完成。

## 7. 分支与版本

- 分支：`<名字>`
- 基于：`<commit>`
- 版本号：<需要改就写，不需要写「不改」>
- 远程：不 push；tag 不动。

## 8. 报告要求

按 `REPORT-TEMPLATE.md` 写，放到 `docs/sessions/<YYYY-MM-DD>-<主题>/REPORT.md`。必须包含：
结论 / 改动清单 / 证据 / 门禁数字 / 反证或变异测试 / 未验证项 / 遗留 / 下一轮建议。

> 报告里不要写「已完成」却没有命令输出。
