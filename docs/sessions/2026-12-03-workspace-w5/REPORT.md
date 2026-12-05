---
status: reference
authority: 5
scope: W5 可移植离线打包与日常使用补遗的交付事实、失败分类、验证边界与未完成项
---

# W5 交付报告：可移植离线打包与日常使用补遗

> 会话：2026-12-03-workspace-w5。状态：delivered，不是 accepted。
> 实施树 `D:/deepseekwork/_w5`，分支 `tooling/workspace-w5`，base `ffa841b0307fb630e09564f8ae254e96b4743367`。
> 本轮未 commit/push/merge、未安装、未发布；用户验收未代填。

## 1. 用户先得到什么

- 以后只需说明目标、验收、禁止项和是否安装；任务树、白名单与验证顺序由主决策处理，不必自己管理所有工作树。
- 打包入口从“必须找本机旧 .orig 底包、改脚本里的绝对路径”改为“当前源码树 + 显式 JDK/平台 jar 目录”，在中文和空格路径也能执行。
- 可移植的准确含义：不再依赖本机 AppData 旧底包或 dist 底包；仍需用户提供 JDK 21+、PowerShell 7 和平台 SDK jar。不是任意新机零依赖，也不是 Gradle 已可用。
- 本轮只改构建与使用入口，不改光标手感、默认值或产品 Java。

## 2. 当前文件在哪里

- 构建脚本：[build/offline-build.ps1](../../../build/offline-build.ps1)。
- 安装脚本：[build/install.ps1](../../../build/install.ps1)，仅编译段新增唯一输出目录与参数转发，安装流程未实跑。
- 工具测试：[tools/test-offline-build.ps1](../../../tools/test-offline-build.ps1)。
- 用户入口：[START-HERE.md](../../../START-HERE.md)；打包用法：[BUILDING.md](../../BUILDING.md)。
- 最终构建证据在本树 `.scratch/workspace-w5/verification/final-portable-v1/`；主决策复核在 `.scratch/workspace-w5/decision/`。
- 真实 main、W0、D1、D2 和旧证据树未改产品文件，未搬移旧资料。

## 3. 怎么用（最终命令与外部依赖）

当前功能只在 W5 任务树，main 尚未集成；在这棵树内使用下列入口。外部依赖是 JDK 21+、PowerShell 7、平台 SDK jar 目录。本轮显式使用 `D:/java_learning/jdk25` 与 `D:/deepseekwork/_idea-anim/idea-libs`（381 jar），不是通用默认，也不会下载。

```powershell
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

$version = '<x.y.z>'
$libs    = '<平台jar目录>'
$jdk     = '<JDK21+目录>'
$stamp   = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss')
$guid    = [guid]::NewGuid().ToString('N').Substring(0, 8)
$outDir  = [System.IO.Path]::GetFullPath((Join-Path $repo "dist/offline-$stamp-$guid"))

pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'build/offline-build.ps1') `
  -Repo $repo `
  -Version $version `
  -OutName "neovide-cursor-$version.jar" `
  -Libs $libs `
  -JdkHome $jdk `
  -FromScratch `
  -OutputDirectory $outDir
```

占位符必须替换；先加 `-DryRun` 只看计划。输出目录必须是绝对且尚不存在的受信任路径，已有文件不覆盖。install 自身没有 `-Repo` 参数，不可把打包命令直接换脚本名当安装。本轮连 install 的 DryRun 也未执行，未读取个人配置。

## 4. 最终构建与工具验证

- 最终构建脚本 SHA256：`d6a804e91733ab7fc29ceecbad0f79010327c038caff9e3793bb98f311485c5d`。
- 最终测试脚本 SHA256：`54ab0852ab8487a8d1b0abdc16ab03d04e6919066370b1cf4ad683753ec10d17`。
- 两版 TDD 都保留：原 d537 版 16 用例对旧实现 RED 16/16，对首版新实现 GREEN 16/16；独审发现弱点后加强为 21 用例，强化版对 A800 构建 RED 18/3（C17 上下界倒置、C18 scratch junction、C20 静态 install），对最终 D6 GREEN 21/0、exit 0。加强不是放宽断言追绿。
- 原树与 650 tracked 本地中文空格 clone 各自从源码打包成功；产物为 109 class + 3 源资源 + MANIFEST = 113 真实文件，ZIP 124 条含目录，class major 65；无 OffsetTest、argfile、日志或测试桩，逐文件 entry SHA 增/删/差均为 0，descriptor 的 9 个实现类引用均存在。
- 两 jar 整体 SHA 不同，entry 时间戳不同，内容未分叉。原树产物 `.scratch/workspace-w5/verification/final-portable-v1/original-output/w5-final.jar`：`dbf5338b93937da1e4e28ee3e362b284b319d9b2fbab139ed456763b303d8b63`；clone 产物：`c22601f2c3e656a14962256f3d7c46f753909de6fdf90593160eaf9094891e02`。
- 最终 VBuildDecl 补测 9/0、exit 0；这是补充证据，不是第二份产品全量。

## 5. 唯一产品全量（不是全绿）

唯一真实产品全量在 `.scratch/workspace-w5/verification/product-gate-v1/gate-result.json`，绑定首版 A800 构建与 d537 测试：133 个唯一主类，PASS 1816 / FAIL 9，最后 FAILED3、exit 1。

| 类型 | 完整失败项 | 处理 |
|---|---|---|
| 硬失败：计时 | VSleep2 W-2/W-3；VSleep S-2/S-4，共4断言 | 实际 Timer/sleep 精度与断言不符，保留真实计时，不追绿 |
| 硬失败：文档集成状态 | VDocIndex P-2/P-3/P-8，共3断言 | BUILDING/W5三文档未真实tracked、旧INDEX尚未生成；不偷偷add或改断言 |
| informational | VRegr2 R-5/R-6，共2断言 | typingSmoothness真实既有缺口，本轮不修 |

VSleep 与 VSleep2 独立计数；VRegr2 不计入最终硬失败数。生产源码、资源与既有探针冻结无改；最终构建修正由工具21/0、干净clone和VBuildDecl9/0补充证明，不假称该全量已运行最终脚本。

## 6. 失败与修正完整保留

1. 实施 buildwriter 出现 API Server error，journal 无正常 result；其磁盘成果已按源码/测试SHA核对恢复。多个空返回也如实记为空，不冒称正常调用成功。
2. 比较包装出现 OrderedDictionary 错误，旧日志保留；没有删除旧目录来重跑。
3. 首版 portable-v1 夹具649漏一个tracked但ignored的SHA文本；补齐650后新建clone v2，旧clone与产物保留。
4. 最终原记录 `entryCompare.pass=false` 来自正反斜杠字面比较；父决策规范化 Windows 路径，并独立重算两jar、manifestSHA、9引用、650tracked清单，11项成立，见 `.scratch/workspace-w5/decision/final-portable-independent-check.json`。原false不覆盖。
5. 最终JSON的 `initialHasScratch=true` 是build后采样，不能当作clone初始观察。能证明650tracked明细无scratch/dist/basejar，以及从这些输入构建成功；不夸大为逐时刻原子证明。
6. 原两版RED/GREEN、强化回归、旧A800与最终D6结果均保留，不用新GREEN覆盖旧RED。

## 7. 独立审查与集中修正

code-reviewer 与 security-reviewer 未参与实施，只读批量核查。已集中修正 manifest 误用共享旧JSON、RunId逃逸、scratch重解析漏核、兼容区间倒置、HEAD静默失败、XML/ZIP边界和manifest覆盖风险。

最终复核无新增CRITICAL/HIGH/MEDIUM阻塞。仍不保证主动并发替换路径的TOCTOU安全；绝对OutputDirectory是受信任调用方输入；C20安装检查是静态/合成片段，不等于真实安装。

main/W0/D1/D2原tracked与35项旧保护证据独核未漂移，W5实际index亦与起点匹配；最终文档核验还会检查端点。覆盖率未测，不拿21用例当80%覆盖率。

## 8. 安装边界

install 仅新增Libs/JdkHome参数与编译段的新唯一 `dist/install-GUID` 输出，从该新目录定位jar，旧dist产物不删除或改名。关闭IDE、个人配置备份/全量还原、dropFields与目标IDE流程逐字未改，证据为 `.scratch/workspace-w5/decision/installer-preservation-check.json`。

**本轮没有运行安装、发布或IDE实机验收**；不把打包成功说成安装成功。Gradle文件未修改、未实跑，仍是未验证备用。

## 9. 最终文档与交付边界

最终文件SHA、文档三门、链接差集和保护结果以本树 `.scratch/workspace-w5/verification/final-docs-v1/verification.json` 的实际输出为准。该记录在本报告停止写入后生成，不预填尚未运行的数字。

新文档与工具脚本仍未跟踪，真实Git index和INDEX不写；只在精确文件快照中生成INDEX检查完整输入集。真实W5 VDocIndex未暂存集成态红与完整快照结果分开记录，不冒称已入库。

W3原严格actual-index未达、D1未提交注释以及W4配置读取/验证产物删除事故均保留，W4事故未逆转；W4资料仍在W0未跟踪，不复制进W5，不升为accepted。

## 10. 收尾

W5的源码打包路径与日常使用补遗已实现、构建实测及独审已回收，正式文档快照另绑定最终字节。新机器仍需明确外部JDK和平台SDK，安装/全平台兼容/实机观感/Gradle均未验证。

本轮没有真实commit/push/merge，修改只在 `tooling/workspace-w5` 任务树，不能说main已集成。交付状态delivered，用户是唯一accepted裁决人，不强升L2/L3。
