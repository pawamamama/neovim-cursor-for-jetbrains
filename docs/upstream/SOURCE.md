# 真上游来源（VS Code 扩展 `neovide-cursor` 1.0.1）

> 建立：2026-11-14 · `@verified 2026-11-14`（文件哈希与元数据本轮实测）
> 本文只回答："真上游到底是哪一个、在哪、哈希是多少、怎么复核"。
> 行为规则表见 [BEHAVIOR.md](BEHAVIOR.md)；本项目与它的差异见 [DEVIATIONS.md](DEVIATIONS.md)；
> 逐行事实与血缘考证见 [design/UPSTREAM-TRUTH-VS-1.0.1.md](../design/UPSTREAM-TRUTH-VS-1.0.1.md)。

---

## 1. 身份

| 项 | 值 |
|---|---|
| 扩展名 | `neovide-cursor` |
| 显示名 | Neovide Cursor |
| 版本 | **1.0.1** |
| 发布者 | `30d98f9b2` |
| 描述 | A Neovide-like Cursor Animation Plugin |
| 许可证 | **MIT**（`LICENSE.txt`） |
| 本机路径 | `C:\Users\wangw\.vscode\extensions\30d98f9b2.neovide-cursor-1.0.1\` |
| 获取日期 | 扩展目录文件时间 2025-10-20 / 2025-10-21（本机安装时间，不是上游发布日期） |

## 2. 文件与哈希（2026-11-14 实测）

| 文件 | 大小 | 行数（`wc -l`） | SHA256 |
|---|---:|---:|---|
| `neovide-cursor.js` | 23,362 B | 659 | `a9fa8a02264e92974784d9dea2c8be96ad9304c900bdbdbf312a789c0c7bb916` |
| `extension.js` | 6,513 B | 182 | `33a86d2db6eacb21a952ae200b7a33989846411b966c7ff0b0717cfa578a7b4c` |
| `package.json` | 1,489 B | — | （元数据见 §1） |
| `LICENSE.txt` | 1,056 B | — | MIT |
| `readme.md` | 6,391 B | — | 用户说明 |

> 行数口径：`wc -l`。`UPSTREAM-TRUTH-VS-1.0.1.md` 旧文写 `extension.js 183 行`，
> 那是按"最后一行无换行也算一行"的另一种口径；本表以 `wc -l` 为准。

**唯一物理逻辑在 `neovide-cursor.js`**；`extension.js` 只注册命令（激活、打开配置），不含动画算法。

## 3. 它不是什么（三份"上游"别搞混）

| 名字 | 是什么 | 与本项目的关系 |
|---|---|---|
| **本文对象**：`30d98f9b2.neovide-cursor-1.0.1` | 用户本机安装、正在使用的 VS Code 扩展 | ✅ **真上游**；用户明确要求对齐它 |
| JetBrains fork 上游 v0.6.0（`D:\deepseekwork\_upstream-compare`） | JetBrains 侧另一个派生项目的源码 | ❌ 不是真上游；只作血缘/实现对照 |
| Neovide 本体（Rust 项目） | 原始 Neovide 编辑器 | ❌ 不是本扩展；只作概念来源 |
| `UPSTREAM-VSCODE-RESEARCH.md` 里的版本 B | `LengineerC/vscode-neovide-cursor` | ⚠️ 本项目的跨行三档公式实际抄的是它，不是 1.0.1 |

**用户原话**：「主要这个插件就是对齐真上游vscode（不是fork上游）」。

## 4. 复核命令

```bash
# 文件是否还在、版本是否还是 1.0.1
cat "/c/Users/wangw/.vscode/extensions/30d98f9b2.neovide-cursor-1.0.1/package.json" | grep '"version"'
# 哈希是否与本文一致
sha256sum "/c/Users/wangw/.vscode/extensions/30d98f9b2.neovide-cursor-1.0.1/neovide-cursor.js" \
          "/c/Users/wangw/.vscode/extensions/30d98f9b2.neovide-cursor-1.0.1/extension.js"
# 行数
wc -l "/c/Users/wangw/.vscode/extensions/30d98f9b2.neovide-cursor-1.0.1/neovide-cursor.js"
```

## 5. 纳入方式

- **本轮只记录本机路径，不把上游源码复制进仓库。**
- 若要长期纳入：MIT 许可允许复制，但必须同时保留 `LICENSE.txt` 与版权声明，
  并在纳入提交里说明来源、版本、哈希。
- 上游源码是**行为参照**，不是本项目的构建依赖；不得在运行时加载它。
