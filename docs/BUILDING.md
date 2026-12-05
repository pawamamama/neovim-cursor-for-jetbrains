---
status: reference
authority: 5
scope: 离线打包入口 build/offline-build.ps1 的唯一用法：外部依赖、参数、输出与验证边界
supersedes: -
superseded_by: -
implementation: built
---

# 离线打包（BUILDING）

> 本文是 `build/offline-build.ps1` 的**唯一用法说明**。
> 2026-12-03 W5 定稿：接口已实现并完成最终验证。最终脚本（SHA256 `d6a804e91733ab7fc29ceecbad0f79010327c038caff9e3793bb98f311485c5d`）
> 与最终测试（SHA256 `54ab0852ab8487a8d1b0abdc16ab03d04e6919066370b1cf4ad683753ec10d17`）在强化版 21 用例上 GREEN 21/0、exit 0；
> 原树与 650 tracked 干净 clone 均从源码打包成功，逐 entry SHA 无增删差。安装脚本的**编译段**已实现，
> 但本轮**没有执行安装**，即使 `-DryRun` 也未读取个人配置。本文**不宣称**已安装、已发布或 IDE 实机通过。

## 1. 它解决什么

不需要 Gradle，也不需要旧 `.orig` 底包，更不需要改脚本里的本机绝对路径：
从当前源码树 + 外部提供的平台 jar 目录，直接编译并用 `jar --create` 生成插件 jar。
旧底包只保留一个**显式**兼容入口（`-BaseJar`），供现有安装脚本调用。

## 2. 前置条件（全部是外部输入，不下载、不安装）

| 项 | 要求 | 怎么给 |
|---|---|---|
| PowerShell | 7.x（`pwsh`） | 由本机提供，脚本不安装 |
| JDK | 21 或更高，含 `javac` / `jar` | `-JdkHome '<目录>'`；省略时按 `JAVA_HOME`、再按 `PATH` 定位 |
| IntelliJ 平台 jar | 一个包含平台 `*.jar` 的目录 | `-Libs '<目录>'`；或环境变量 `NEOVIDE_IDEA_LIBS`；或 `IDEA_HOME` 指向 IDE 安装目录时取 `<IDEA_HOME>/lib` |
| 源码与资源 | 当前树的 `src/main/java`、`src/main/resources` | 由 `-Repo` 指向 |

- **无网络**：脚本不下载 JDK、SDK、Gradle 或平台构件。
- **不安装**：不写 IDE 插件目录，不读 `APPDATA` / 用户配置。
- **路径**：含中文或空格的目录可用；编译参数走 UTF-8 无 BOM 的 argfile，不拼超长命令行。
- **不写死主库**：`-Repo` 省略时取脚本所属树的根；显式给了无效路径直接失败，**不会退回主仓库**。
- **`-Repo` 只在预检 / 测试 / 打包这些入口存在**；`install.ps1` 没有 `-Repo` 参数，见第 8 节。

## 3. 先看计划，零写入（DryRun）

`-DryRun` 只校验参数、依赖和输出计划，**不创建任何目录、argfile、jar 或 manifest**。
下面的变量都是占位符，**必须替换**；`-Version` 只接受数字 `x.y.z`，不含 `v` / `beta`。

```powershell
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

$version = '<x.y.z>'          # 必须替换：数字 x.y.z
$libs    = '<平台jar目录>'    # 必须替换：绝对目录
$jdk     = '<JDK21+目录>'     # 必须替换：含 bin/javac 与 bin/jar

pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'build/offline-build.ps1') `
  -Repo $repo `
  -Version $version `
  -OutName "neovide-cursor-$version.jar" `
  -Libs $libs `
  -JdkHome $jdk `
  -DryRun
```

## 4. 从源码打包（默认，无底包）

源码模式是默认行为；`-FromScratch` 只是把意图写成显式开关。`-OutputDirectory` **必须是绝对路径且尚不存在**；
用时间戳 + GUID 生成新目录，避免复跑撞上已有目录。

```powershell
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

$version = '<x.y.z>'          # 必须替换
$libs    = '<平台jar目录>'    # 必须替换
$jdk     = '<JDK21+目录>'     # 必须替换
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

- 省略 `-OutputDirectory` 时，源码模式在 `dist/offline-<唯一ID>` 下创建本次唯一的新目录。
- 显式 `-OutputDirectory` **必须尚不存在**；脚本独占创建，**已有输出不覆盖、不 Force**。
- `-OutputDirectory` 是**受信输入**：脚本只校验绝对路径、尚不存在与重解析逃逸；允许指向仓库外目录，
  但路径选择由用户自控。不要把它当不可信外部数据传给自动化流程。
- 失败时产物、日志和退出码保留在本次唯一运行目录（`.scratch/offline-build/run-<唯一ID>`），
  不删除、不覆盖、不为追绿重跑。

## 5. 旧底包 overlay（只给安装脚本的显式兼容）

```powershell
$repo = git rev-parse --show-toplevel
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($repo)) { throw '当前目录不在 Git 工作树中' }
$repo = $repo.Trim()

$version = '<x.y.z>'          # 必须替换
$libs    = '<平台jar目录>'    # 必须替换
$jdk     = '<JDK21+目录>'     # 必须替换
$baseJar = '<显式底包.jar>'   # 必须替换

pwsh -NoProfile -ExecutionPolicy Bypass -File (Join-Path $repo 'build/offline-build.ps1') `
  -Repo $repo -Version $version -OutName "neovide-cursor-$version.jar" `
  -Libs $libs -JdkHome $jdk `
  -BaseJar $baseJar
```

- 这是 **legacy_overlay**：在给定底包上 `jar --update`，manifest 与输出会标清该模式。
- **可保留旧 class**：overlay 只替换本次编译的条目，**不宣称**能去掉底包里的陈旧条目或测试 class。
  要干净产物请走第 4 节的源码模式。
- 源码模式（默认）**不允许**混入底包陈旧类；`-FromScratch` 与非空 `-BaseJar` 互斥。
- 不要为「老用户」另写迁移逻辑；本模式只为现有安装调用保留。

## 6. 参数

| 参数 | 必填 | 说明 |
|---|---|---|
| `-Version '<x.y.z>'` | 是 | 注入 `plugin.xml` 的 `<version>`；只接受数字 `x.y.z`，不接受 `v` / `beta` / 空值 |
| `-OutName '<basename>.jar'` | 是 | 输出 jar 文件名，**只能是 basename.jar**；拒绝路径分隔符、`..`、ADS、通配符和重解析逃逸 |
| `-Repo '<目录>'` | 否 | 当前树根；默认脚本所属树，**不退回主库** |
| `-Libs '<目录>'` | 条件 | 平台 jar 目录；也可用 `NEOVIDE_IDEA_LIBS` 或 `IDEA_HOME/lib` |
| `-JdkHome '<目录>'` | 否 | JDK 21+ 目录；省略时用 `JAVA_HOME` / `PATH` |
| `-FromScratch` | 否 | 显式声明从源码新建；与非空 `-BaseJar` 互斥 |
| `-OutputDirectory '<绝对路径>'` | 否 | 输出目录；**必须绝对且尚不存在**，独占创建 |
| `-BaseJar '<jar>'` | 否 | 显式底包，仅 legacy overlay；不给则走源码模式 |
| `-SinceBuild '<数字>'` | 否 | 默认 `242`；必须非空且为数字 |
| `-UntilBuild '<大版本>.*'` | 否 | 默认 `261.*`；必须非空，且上界主版本不得小于 `SinceBuild` |
| `-DryRun` | 否 | 只校验/预览，不写任何文件 |

参数值建议一律加引号，尤其是含中文 / 空格的目录和以 `-` 开头的占位符。

## 7. 产物与校验

- 产物：一个插件 jar；**两种模式都生成**构建 manifest（root/HEAD、mode、声明的 JDK/平台库输入 SHA、
  源码/资源 SHA、命令与退出码、jar SHA/条目、校验结果）。HEAD 取不到时明确 warn 并写 `unknown`，不静默吞异常。
- 校验：XML 中 `<version>` 与 `<idea-version>` 唯一；版本与 since/until 上下界匹配；
  资源齐全；class 目标 major 65；XML 引用的实现类能在 jar 内定位；
  jar 内不含 argfile、日志或测试 class；源码模式不混入底包陈旧类。
- 失败：保留现场与原始日志，退出码非零；**不要用删除目录的方式重跑**。

## 8. 和预检、测试、安装的边界

```
预检 workspace-check.ps1  只读体检，不是测试，也不证明能打包；支持 -Repo
测试 build-v-probes.ps1   全量探针门禁，证明源码行为，不产 jar；支持 -Repo
打包 offline-build.ps1    只产 jar 和构建记录，不碰 IDE 插件目录；支持 -Repo
安装 install.ps1          写 IDE 插件目录并处理用户配置，是另一件事；没有 -Repo
```

`install.ps1` 的备份 / 全量还原 / 关闭 IDE / dropFields / 目标 IDE 流程不变；可选的 `-Libs` / `-JdkHome`
会转发给 `offline-build.ps1`。install 的**编译段**已实现：为每次安装生成唯一
`dist/install-<唯一ID>/`，从该目录定位新 jar，并转发 `-OutputDirectory` / `-Repo` 给构建；
**不删除、不改名、不覆盖旧 jar**。关闭 IDE、备份 / 全量还原、`dropFields`、目标 IDE 流程逐字未变
（父证据 `decision/installer-preservation-check.json`）。**但本轮没有运行 install，连 `-DryRun` 也没有运行；
安装流程本身未经实跑验证，本文不授权执行安装，也不读取个人配置。**

## 9. Gradle（未验证备用，不是前提）

Gradle 文件仍在库，但 `build.gradle.kts` 写死的本地 IDE 路径、`gradle.properties` 的旧版本，
以及缺失的 wrapper 缓存都**未验证**。本轮**不修改、不下载、不宣称可用**。
日常打包以本文件的离线 javac 路径为准；Gradle 只作为未来需要平台构件时的备用方向。

## 10. 最终验证结果与真实边界

- **工具测试（两版都保留）**：原 `d537` 版 16 用例对旧实现 RED 16/16，对修正实现 GREEN 16/16；
  独审发现真实弱点后加强为 21 用例，强化版对旧 `A800` RED 18/3（C17 上下界倒置、C18 资源 junction、C20 静态 install），
  对最终 `D6` GREEN 21/0、exit 0。加强是独立审查要求，不是放宽断言追绿。
- **干净副本打包**：最终 `D6` 原树与 650 tracked 本地中文空格 clone 各自从源码打包成功；
  产物为 109 个 class + 3 个源资源 + manifest = 113 个真实文件，ZIP 124 条（含目录），class major 65，
  不含 `OffsetTest`、argfile 或日志；逐文件 entry SHA 增 / 删 / 差全为 0，descriptor 的 9 个实现类引用均存在。
- **两个 jar 的整体 SHA 不同**，原因是 entry 时间戳不同，不代表内容分叉：
  原树 jar `D:/deepseekwork/_w5/.scratch/workspace-w5/verification/final-portable-v1/original-output/w5-final.jar`
  SHA256 `dbf5338b93937da1e4e28ee3e362b284b319d9b2fbab139ed456763b303d8b63`；
  clone jar SHA256 `c22601f2c3e656a14962256f3d7c46f753909de6fdf90593160eaf9094891e02`。
- **可移植的准确含义**：仍需用户显式提供 JDK 21+、PowerShell 7 和平台 SDK jar（本轮为 SDK 381 jar / JDK 25 声明）；
  不再需要本机 `AppData` 旧 `.orig` 或 `dist` 底包，但**不能称为任意新机零依赖**。
- **补测不是第二份全量**：最终 `VBuildDecl` 补测 9/0、exit 0，只证明最终脚本的声明仍匹配；产品全量仍只有一份。
- **唯一产品全量**（`verification/product-gate-v1/gate-result.json`，绑定首版 `A800` 构建 / `d537` 测试）：
  133 个唯一主类，PASS 1816 / FAIL 9，最后 `FAILED3`、exit 1。硬红为 VSleep2 W-2/W-3 与 VSleep S-2/S-4（4 条计时断言），
  以及 VDocIndex P-2/P-3/P-8（新增未 tracked / 旧 INDEX）；VRegr2 R-5/R-6 为 informational。**不称全量绿，也不编造 sleep 合并计数。**
- **未验证**：IDE 实机观感、各平台兼容性、安装执行、发布、Gradle、覆盖率。本文不写「安装已成功」或「已发布」。
