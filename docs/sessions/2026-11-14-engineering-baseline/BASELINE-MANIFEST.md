# 运行基线清单（0.9.160 · 2026-11-14）

> 本文件记录"用户当前运行的东西"与"仓库里的源码"如何一一对应。
> 门禁与零 diff 的原始输出见 [REPORT.md](REPORT.md) §4；本文件只给可复核的事实。
>
> 相关：[WORKSPACE-INVENTORY.md](WORKSPACE-INVENTORY.md) · [PROMPT.md](PROMPT.md) ·
> [docs/upstream/SOURCE.md](../../upstream/SOURCE.md)

---

## 1. 基线身份

| 项 | 值 |
|---|---|
| 版本 | **0.9.160**（读 jar 内 `META-INF/plugin.xml`，不是文件名） |
| 安装路径 | `%APPDATA%\JetBrains\IntelliJIdea2026.1\plugins\neovide-cursor-pawamamama\lib\jetbrains-neovide-cursor-0.9.8.jar` |
| 安装 jar 大小 | 262,425 bytes |
| 安装 jar SHA256 | `bf84f0b5519680ffdd394a8c25e6dfdd640102e7108dd94c9924a9f9d3fd30e5` |
| 构建产物 | `.claude/worktrees/maxdt-upstream-1over30-8c768b/dist/neovide-cursor-0.9.160.jar` |
| 构建产物 SHA256 | 与安装 jar **相同**（逐字节一致） |
| 配置 XML | `%APPDATA%\JetBrains\IntelliJIdea2026.1\options\NeovideCursorSettings.xml` |
| 配置 XML 大小 | 1,386 bytes |
| 配置 XML SHA256 | `f515bbe1f6ad8992fcc58f47dabd918c54ed39c933c28bf494d4b4f29d96d0a3` |
| IDE | IntelliJ IDEA 2026.1（平台 261） |

## 2. 备份位置（仓库外）

```
D:\deepseekwork\_config-backup\engineering-baseline-20261114-114645\
├── jetbrains-neovide-cursor-0.9.8.jar     （262,425 B，哈希同上）
├── NeovideCursorSettings.xml              （1,386 B，哈希同上）
└── BASELINE-SOURCES.txt                   （来源、哈希、恢复步骤）
```

- 备份是**新目录**，未覆盖任何既有备份。
- 只复制 jar + 完整 XML + 文本清单，**没有复制整个 IDE 配置目录**。
- 复制后已回读校验：两个文件哈希与源文件一致（见 REPORT §4）。

## 3. 源码对应

| 项 | 值 |
|---|---|
| 来源分支 | `claude/maxdt-upstream-1over30-8c768b` |
| 分支 tip | `907b1bb`（docs: 补 0.9.160 执行报告） |
| 功能提交 | `7ecc44e`（MAX_DT 1/30 + 删焦点吸附 + 新增形状金表） |
| 收编方式 | `git merge --ff-only` → **无 merge 提交**，main 直接快进到 `907b1bb` |
| 收编后 main 是否包含两个提交 | 是（`git log --oneline` 可见） |
| 是否夹带其他实验 | 否（分支 diff 只涉及 0.9.160 的 12 个文件） |

**生产代码零改动证明（本轮文档提交后执行）**：

```bash
git diff --exit-code 907b1bb..main -- src/main/java tools/settings-probe
# 要求：无输出，退出码 0
```

## 4. 门禁与 D0（本轮实测，详见 REPORT）

| 检查 | 结果 |
|---|---|
| `git diff --exit-code 907b1bb..main -- src/main/java tools/settings-probe` | **退出码 0**（无输出） |
| D0 `core/NeovideConfig.java` 零 diff | **退出码 0** |
| 全量门禁 `build-v-probes.ps1` | `V-PROBES RESULT: FAILED（2 个探针未通过）`；`VDocCheck` 4/4 绿；**118/120 硬门禁通过**（123 个注册探针，3 个 informational）；失败的是 `VSleep`/`VSleep2`（本次环境敏感失败，观测到部分档位被抬高；具体机制未查明，留待 UI/计时器调查；探针文件零 diff，与本轮文档改动无关）。**审查后复跑结果相同**（仍 2 个失败，`VDocCheck` 4/4、`VShapeGolden` 5/5）。原始输出见本轮 REPORT §4.5 |
| 探针数量 | 124 个 `V*.java` / 139 个 `*.java` / 38 个源码文件 / 123 个注册探针 |

## 5. 本轮**未**证明的事

- **未**证明 main 能重新构建出 bit-for-bit 等价 jar。本轮不重打包、不安装；
  生产等价由"源码零 diff"证明。可复现构建验证留给后续构建升级任务。
- **未**证明 Gradle 构建可用（平台版本与属性未验证）。
- **未**证明屏幕呈现帧率达到目标（现有 `fps=` 是 tick 口径）。
- **未**做 0.9.160 的实机动画验收（用户已在此之前验收过该版本；本轮只做工程基线验收）。

## 6. 恢复方式

1. 关闭 IDE。
2. 把备份目录的 `jetbrains-neovide-cursor-0.9.8.jar` 复制回安装路径的 `lib/`。
3. 把 `NeovideCursorSettings.xml` 复制回 `options/`。
4. 重启 IDE；读 jar 内 `META-INF/plugin.xml` 确认版本为 `0.9.160`。

恢复前先确认当前配置已另行备份，避免覆盖用户新调的值。
