---
# 【模板说明】直接复制本文件到 docs/ 下改名使用。
# status 默认 reference（安全默认：不声称是现状）。按实际情况改成 current / contract 等。
# 改成 current 或 contract 时，verified 必填，且必须是真实复核日期。
status: reference
authority: 5
verified: 2026-12-02
scope: 一句话说明这份文档拥有什么事实（写成可被搜索、可被比较的短句）
supersedes: -
superseded_by: -
implementation: specified
---

# <标题>

> 一句话说明这份文档解决什么问题。**读之前先看状态**：见文末 frontmatter 说明。

---

## 1. 这份文档拥有什么事实

<!-- 只写你真正掌握、能给出证据的事实。一条事实一行，尽量给文件路径 / 行号 / 命令 / 数字。 -->

- <事实 1>（证据：`path:line` / 命令输出 / 探针名）
- <事实 2>（证据：…）

## 2. 这份文档不拥有什么

<!-- 明确边界，防止别人把这里的推测当现状。 -->

- 不包含 <X>；那属于 `<另一份文档>`。
- 不承诺 <Y> 已验证；验证方式见第 3 节。
- 不覆盖 <Z> 的结论；冲突时按 `docs/AUTHORITY.md` 的层级处理。

## 3. 来源与复核命令

```bash
# 证据来源 / 复核命令（能直接粘贴执行）
```

关键输出：

```
<贴关键行，不要整屏>
```

## 4. 最后验证

- 日期：<YYYY-MM-DD>
- 方式：<跑过什么 / 读了哪些文件>
- 结论：<@verified / @stale / 未核对>

## 5. 替代关系

- 取代：<文档路径> / `-`
- 被取代：<文档路径> / `-`
- 相关：<同主题但不同层级的文档>

---

## frontmatter 字段速查

| 字段 | 取值 |
|---|---|
| `status` | `current` / `contract` / `reference` / `historical` / `superseded` / `abandoned` |
| `authority` | 整数 1..5（1 最权威） |
| `verified` | `YYYY-MM-DD`；`current` / `contract` 必填 |
| `implementation` | `specified` / `built` / `installed` / `accepted` |

完整规则见 `docs/AUTHORITY.md`。
