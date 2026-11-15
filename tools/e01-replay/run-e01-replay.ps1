# run-e01-replay.ps1 —— C1.1 离线重放：编译生产源码 + E01Replay，headless 运行。
#
# 用法：
#   pwsh -NoProfile -ExecutionPolicy Bypass -File tools\e01-replay\run-e01-replay.ps1 `
#        -Repo <worktree> -InputCsv synthetic -FixedDt 0.008333333333333333 -OutputDir <新目录>
#   pwsh ... -InputCsv <...\detail-trails.csv> -OutputDir <另一个新目录>
#
# 它不安装、不启动 IDE、不联网；输出目录已存在同名文件时会失败（不覆盖）。
# 平台 jar 只用于加载 core / settings 的既有依赖（TrailCorner → CursorDiag）。

param(
    [Parameter(Mandatory = $true)][string]$Repo,
    [Parameter(Mandatory = $true)][string]$InputCsv,
    [double]$FixedDt = 0.008333333333333333,
    [Parameter(Mandatory = $true)][string]$OutputDir,
    [string]$Libs = 'D:\deepseekwork\_idea-anim\idea-libs'
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $Libs)) { throw "idea-libs 不存在：$($Libs)" }
$srcMain = Join-Path $Repo 'src\main\java'
$toolDir = Join-Path $Repo 'tools\e01-replay'
$classes = Join-Path $Repo 'build\e01-replay\classes'
if (-not (Test-Path -LiteralPath $srcMain)) { throw "源码目录不存在：$($srcMain)" }
if (-not (Test-Path -LiteralPath (Join-Path $toolDir 'E01Replay.java'))) {
    throw "E01Replay.java 不存在：$toolDir"
}

$cp = (Get-ChildItem -LiteralPath $Libs -Filter '*.jar' |
    ForEach-Object { $_.FullName }) -join ';'

# 全量重编译：不复用旧字节码（变异测试/对照都要求干净产物）。
if (Test-Path -LiteralPath $classes) { Remove-Item -LiteralPath $classes -Recurse -Force }
New-Item -ItemType Directory -Force -Path $classes | Out-Null

$srcs = @(Get-ChildItem -Recurse -File -Filter *.java $srcMain |
    ForEach-Object { $_.FullName })
$argFile = Join-Path $classes 'srcs.args'
$srcs | ForEach-Object { '"' + ($_ -replace '\\', '\\') + '"' } |
    Set-Content -LiteralPath $argFile -Encoding UTF8

Write-Host "==> javac 源码树（$($srcs.Count) 个 .java）"
& javac --release 21 -nowarn -g -encoding UTF-8 -classpath $cp -d $classes "@$argFile" `
    (Join-Path $toolDir 'E01Replay.java')
if ($LASTEXITCODE -ne 0) { throw '编译失败' }

$fixedText = $FixedDt.ToString([System.Globalization.CultureInfo]::InvariantCulture)
$runCp = $classes + ';' + $cp
if ($InputCsv -eq 'synthetic') {
    $inputArgs = @('--synthetic')
} else {
    if (-not (Test-Path -LiteralPath $InputCsv)) { throw "输入 CSV 不存在：$InputCsv" }
    $inputArgs = @('--input', $InputCsv)
}

Write-Host "==> java E01Replay（headless）"
# 用数组 splatting 传 JVM 参数：PowerShell 会把裸 `-Djava.awt.headless=true`
# 拆成 `-Djava` + `.awt.headless=true`（LESSONS 坑 15 的同类问题）。
$javaArgs = @(
    '-Djava.awt.headless=true',
    '-Dfile.encoding=UTF-8',
    '-cp', $runCp,
    'E01Replay'
) + $inputArgs + @('--fixed-dt', $fixedText, '--out', $OutputDir)
& java @javaArgs
if ($LASTEXITCODE -ne 0) { throw '重放失败' }

Write-Host "==> 输出：$OutputDir"
