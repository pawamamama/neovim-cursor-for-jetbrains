# REPORT · <YYYY-MM-DD> · <主题>

> 模板来源：`D:\claudework\_templates\claude-workspace-workflow.md` §4.5 + 本项目补充。
> 报告路径：`docs/sessions/<YYYY-MM-DD>-<主题>/REPORT.md`（与 PROMPT 同目录）。
> 每一条结论都要附命令或输出；没有输出的，写「未验证」。

---

## 1. 结论

<一句话：完成 / 部分完成 / 被阻塞。>

## 2. 根因（如果是修 bug）

<真正的原因，不是现象。不是修 bug 就写「不适用」。>

## 3. 改动清单

| 文件 | 改了什么 | 行数变化 |
|---|---|---|
| `<path>` | <说明> | +N / -M |

## 4. 证据

跑了哪些命令：

```bash
<命令>
```

关键输出：

```
<贴关键行，不要整屏>
```

## 5. 门禁数字

- 全量门禁最后一行：`<V-PROBES RESULT: ...>`
- 新增探针：`<名字> PASS=<n> FAIL=<n>`
- 失败名单（完整，不要只写「几个失败」）：<逐个列；没有写「无」>
- D0 退出码：`<0 / 非 0>`
- `git diff --check`：`<0 / 非 0>`

已知环境敏感红（`VSleep` / `VSleep2`）按既有口径单独标注，**不得因此写 `ALL PASS`**。

## 6. 反证 / 变异测试

| # | 怎么改坏 | 哪个检查红 | 怎么恢复 |
|---|---|---|---|
| 1 | <操作> | <检查名> | <恢复动作> |

没有做就写「未做」，不要留空。

## 7. 未验证项

- <没跑到的场景>
- <需要真机 / 网络 / 特定环境的>
- <需要用户验收的>

## 8. 遗留

- <下一轮要处理的>
- <需要用户裁决的点>

## 9. 建议下一轮 PROMPT 的重点

1. <一到三条>

## 10. 会话状态

交付后把同目录 `SESSION-STATUS.md` 改为 `delivered`；用户验收后改为 `accepted` / `partially-accepted`，并填 `accepted_date`、`accepted_version`、`accepted_scope`、`evidence`（`partially-accepted` 还要填 `open_scope`）。

- [ ] `SESSION-STATUS.md` 的 `state` 与本节结论一致
- [ ] 若写 `accepted`，证据是用户原话或验收记录，不是「已安装 / 已发版」
