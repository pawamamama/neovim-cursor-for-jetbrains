# run-cross-shape-diff.ps1 —— 一键跑全部场景的 T-A/T-B 对照（2026-11-17，阶段 B）。
#
# 用法（PowerShell 7）：
#   pwsh -NoProfile -ExecutionPolicy Bypass -File tools\cross-shape-diff\run-cross-shape-diff.ps1 `
#        -Repo <仓库根> -OutRoot <新输出目录>
#
# 它不安装、不启动 IDE、不联网。输出目录已有同名文件时失败（不覆盖）。
# 编译产物放 build\cross-shape-diff\classes（与门禁的 build\v2-probe 分开，可并行编译，
# 但**不要与门禁同时跑 java**——共享 CPU 会让时序敏感探针偶发误报）。

param(
    [Parameter(Mandatory = $true)][string]$Repo,
    [Parameter(Mandatory = $true)][string]$OutRoot,
    [string]$Libs = 'D:\deepseekwork\_idea-anim\idea-libs',
    [string]$Scenarios = 'C1,C2,C3,C4,C5,G1,G2,G3,L1'
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $Libs)) { throw "idea-libs 不存在：$Libs" }
$srcMain = Join-Path $Repo 'src\main\java'
$toolDir = Join-Path $Repo 'tools\cross-shape-diff'
$classes = Join-Path $Repo 'build\cross-shape-diff\classes'
if (-not (Test-Path -LiteralPath (Join-Path $toolDir 'CrossShapeDiff.java'))) {
    throw "CrossShapeDiff.java 不存在：$toolDir"
}

$cp = (Get-ChildItem -LiteralPath $Libs -Filter '*.jar' | ForEach-Object { $_.FullName }) -join ';'

# 全量重编译（不复用旧字节码：对照必须干净产物）
if (Test-Path -LiteralPath $classes) { Remove-Item -LiteralPath $classes -Recurse -Force }
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$srcs = @(Get-ChildItem -Recurse -File -Filter *.java $srcMain | ForEach-Object { $_.FullName })
$argFile = Join-Path $classes 'srcs.args'
$srcs | ForEach-Object { '"' + ($_ -replace '\\', '\\') + '"' } |
    Set-Content -LiteralPath $argFile -Encoding UTF8
Write-Host "==> javac 源码树（$($srcs.Count) 个 .java）+ CrossShapeDiff"
& javac --release 21 -nowarn -g -encoding UTF-8 -classpath $cp -d $classes "@$argFile" `
    (Join-Path $toolDir 'CrossShapeDiff.java')
if ($LASTEXITCODE -ne 0) { throw '编译失败' }

$runCp = $classes + ';' + $cp
New-Item -ItemType Directory -Force -Path $OutRoot | Out-Null
$taDir = Join-Path $OutRoot 'ta'
$tbDir = Join-Path $OutRoot 'tb'
New-Item -ItemType Directory -Force -Path $taDir, $tbDir | Out-Null

foreach ($s in $Scenarios.Split(',')) {
    Write-Host "==> 场景 $s"
    & java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp $runCp `
        CrossShapeDiff --scenario $s --mode ta --out $taDir
    if ($LASTEXITCODE -ne 0) { throw "驱动器失败：$s ta" }
    & node (Join-Path $toolDir 'upstream-oracle.mjs') `
        --frames (Join-Path $taDir "$s-ta-frames.csv") `
        --out (Join-Path $taDir "$s-ta-upstream.csv")
    if ($LASTEXITCODE -ne 0) { throw "上游对照器失败：$s" }
    & node (Join-Path $toolDir 'compare.mjs') `
        --ours (Join-Path $taDir "$s-ta-ours.csv") `
        --upstream (Join-Path $taDir "$s-ta-upstream.csv") `
        --out (Join-Path $taDir "$s-cmp")
    if ($LASTEXITCODE -ne 0) { throw "对照汇总失败：$s" }
    & java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp $runCp `
        CrossShapeDiff --scenario $s --mode tb --out $tbDir
    if ($LASTEXITCODE -ne 0) { throw "驱动器失败：$s tb" }
    & node (Join-Path $toolDir 'compare.mjs') `
        --a (Join-Path $taDir "$s-ta-ours.csv") `
        --b (Join-Path $tbDir "$s-tb-ours.csv") `
        --out (Join-Path $tbDir "$s-ab")
    if ($LASTEXITCODE -ne 0) { throw "T-B−T-A 汇总失败：$s" }
}
Write-Host "==> 完成：$OutRoot"