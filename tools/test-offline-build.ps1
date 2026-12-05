#Requires -Version 7.0
<#
  W5 工具自检：build/offline-build.ps1（review-fix-v2）

  角色：测试 writer（tdd-guide）。本文件只做「可观察行为」断言，不复制被测实现。
  - 无 Pester、无新依赖；外部进程一律捕获真实 exit / stdout / stderr。
  - 所有夹具在本次唯一运行目录下新建；本脚本不删除、不覆盖任何既有文件。
  - 只调用 build/offline-build.ps1，不调用安装脚本，不读取 APPDATA / 用户配置。
  - 失败用例保留现场（夹具、输出、日志）供人工复核。

  相对 d537 版（review-fix-v2）的加强（只加强、不放宽）：
  - C09/C10 只认本次输出目录的 <OutName>.manifest.json，解析 JSON 核 root/runId/mode/
    version/outName/jar/jarSha256（overlay 另核 baseJarSha256）；不再从共享 .scratch
    递归搜索旧 manifest。
  - 启动守卫（任何目录创建之前）：RunId 只允许 basename 字符 [A-Za-z0-9._-]，
    拒绝 . / .. / 含 .. / 路径分隔符 / ADS / 通配符；ResultJson 若已存在立即拒绝。
  - 新增回归：C17 Until 主版本 < Since 必须失败；C18 fixture 内 .scratch 为 junction
    （指向同 run 另一新目录）时写入前必须拒绝（链接不清理，整目录保留）；C19 两个连续
    构建的 manifest 必须各自绑定自己的 jar SHA/root；C20 静态检查 install 编译段唯一
    OutputDirectory（明确标注「静态，不是真实安装」）；C21 启动守卫零写拒绝。

  受信任边界（明确写在这里，不靠口头约定）：
  - RunId 由调用方给出，只当 basename 用；本脚本在做任何 I/O 前先校验，非法即退出。
  - RunRootBase / ResultJson 是调用方受信任的显式路径，允许指向仓库外；本脚本不维护
    「全机根白名单」，只保证「RunId 不逃逸」「已存在的 ResultJson 不被覆盖」。
  - 不执行 build/install.ps1；C20 只读它的文本做静态断言，不代表安装已验证。

  用法：
    pwsh -NoProfile -ExecutionPolicy Bypass -File tools/test-offline-build.ps1 `
      -Repo D:/deepseekwork/_w5 -JdkHome D:/java_learning/jdk25 `
      -Libs D:/deepseekwork/_idea-anim/idea-libs `
      -RunId review-regression-red-v1 `
      -RunRootBase D:/deepseekwork/_w5/.scratch/workspace-w5/tests/review-fix-v1 `
      -ResultJson D:/deepseekwork/_w5/.scratch/workspace-w5/tests/review-fix-v1/regression-red.json
#>
[CmdletBinding()]
param(
  [string]$Repo = (Split-Path -Parent $PSScriptRoot),
  [string]$JdkHome = $env:JAVA_HOME,
  [string]$Libs = $env:NEOVIDE_IDEA_LIBS,
  [string]$ResultJson,
  [string]$RunId,
  # 调用方受信任的显式目录；默认沿用历史位置。
  [string]$RunRootBase
)

$ErrorActionPreference = 'Stop'

# 只允许 basename 字符；拒绝 . / .. / 任何 .. 片段 / 分隔符 / ADS / 通配符。
function Test-SafeRunId([string]$Id) {
  if ([string]::IsNullOrWhiteSpace($Id)) { return $false }
  if ($Id -eq '.' -or $Id -eq '..') { return $false }
  if ($Id.Contains('..')) { return $false }
  if ($Id -notmatch '^[A-Za-z0-9._-]+$') { return $false }
  if ($Id.EndsWith('.')) { return $false }
  return $true
}

if ([string]::IsNullOrWhiteSpace($RunId)) {
  $RunId = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss') + '-' + ([guid]::NewGuid().ToString('N').Substring(0, 8))
}
# —— 任何目录创建之前：先拒非法 RunId ——
if (-not (Test-SafeRunId $RunId)) {
  throw "拒绝不安全的 RunId：'$RunId'（只允许 basename 字符 [A-Za-z0-9._-]，且不得为 . / .. 或含 ..）"
}

$script:TargetRepo = (Resolve-Path -LiteralPath $Repo).Path
$script:Target     = Join-Path $script:TargetRepo 'build/offline-build.ps1'
$script:SelfPath   = $PSCommandPath
if ([string]::IsNullOrWhiteSpace($script:SelfPath)) { $script:SelfPath = $MyInvocation.MyCommand.Path }

if ([string]::IsNullOrWhiteSpace($RunRootBase)) { $RunRootBase = Join-Path $script:TargetRepo '.scratch/workspace-w5/tests' }
$script:RunRootBase = [System.IO.Path]::GetFullPath($RunRootBase)
$script:RunRoot     = Join-Path $script:RunRootBase ('run-' + $RunId)
$script:FixtureRoot = Join-Path $script:RunRoot 'fixtures'
$script:Results     = [System.Collections.Generic.List[object]]::new()
$script:PwshExe     = (Get-Command pwsh -ErrorAction Stop).Source

if (-not (Test-Path -LiteralPath $script:Target)) { throw "被测脚本不存在：$($script:Target)" }

# —— 任何目录创建之前：ResultJson 已存在即拒绝 ——
$script:ResultPath = $ResultJson
if ([string]::IsNullOrWhiteSpace($script:ResultPath)) { $script:ResultPath = Join-Path $script:RunRoot 'results.json' }
$script:ResultPath = [System.IO.Path]::GetFullPath($script:ResultPath)
if (Test-Path -LiteralPath $script:ResultPath) { throw "拒绝覆盖既有结果文件：$($script:ResultPath)" }

if (Test-Path -LiteralPath $script:RunRoot) { throw "拒绝复用已存在的运行目录：$($script:RunRoot)" }
New-Item -ItemType Directory -Path $script:FixtureRoot | Out-Null

$script:GoodJava = @'
package demo;

public final class Demo {
    private Demo() {
    }

    public static int add(int a, int b) {
        return a + b;
    }
}
'@

$script:BrokenJava = @'
package demo;

public class Demo {
    this is not valid java
}
'@

$script:GoodPluginXml = @'
<?xml version="1.0" encoding="UTF-8"?>
<idea-plugin>
    <id>demo.w5.fixture</id>
    <name>W5 Fixture</name>
    <extensions defaultExtensionNs="com.intellij">
        <editorFactoryListener implementation="demo.Demo"/>
    </extensions>
</idea-plugin>
'@

# ---------------- 基础工具 ----------------

function New-UniqueDir([string]$Path) {
  if (Test-Path -LiteralPath $Path) { throw "拒绝复用已存在目录：$Path" }
  New-Item -ItemType Directory -Path $Path | Out-Null
  return (Resolve-Path -LiteralPath $Path).Path
}

function Write-TextFile([string]$Root, [string]$Rel, [string]$Text) {
  $full = Join-Path $Root $Rel
  $dir  = Split-Path -Parent $full
  if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
  [System.IO.File]::WriteAllText($full, $Text, [System.Text.UTF8Encoding]::new($false))
}

function New-Fixture([string]$Name, [string]$JavaSource, [string]$PluginXml) {
  $root = New-UniqueDir (Join-Path $script:FixtureRoot $Name)
  Write-TextFile $root 'src/main/java/demo/Demo.java' $JavaSource
  Write-TextFile $root 'src/main/resources/META-INF/plugin.xml' $PluginXml
  Write-TextFile $root 'src/main/resources/messages/DemoBundle.properties' "greeting=你好，世界`nsecond=第二行`n"
  Write-TextFile $root 'src/main/resources/extra.txt' "extra-resource-内容`n"
  return $root
}

function Invoke-Process {
  param(
    [string]$FilePath,
    [string[]]$Arguments,
    [string]$WorkingDirectory,
    [int]$TimeoutSec = 180
  )
  $psi = [System.Diagnostics.ProcessStartInfo]::new()
  $psi.FileName               = $FilePath
  $psi.UseShellExecute        = $false
  $psi.RedirectStandardOutput = $true
  $psi.RedirectStandardError  = $true
  $psi.CreateNoWindow         = $true
  $psi.WorkingDirectory       = $WorkingDirectory
  foreach ($a in $Arguments) { $psi.ArgumentList.Add([string]$a) }

  $p = [System.Diagnostics.Process]::Start($psi)
  $outTask = $p.StandardOutput.ReadToEndAsync()
  $errTask = $p.StandardError.ReadToEndAsync()
  $timedOut = $false
  if (-not $p.WaitForExit($TimeoutSec * 1000)) {
    $timedOut = $true
    try { $p.Kill($true) } catch { }
  }
  $p.WaitForExit()
  $exit = -1
  try { $exit = $p.ExitCode } catch { }
  return [pscustomobject]@{
    ExitCode = $exit
    StdOut   = $outTask.Result
    StdErr   = $errTask.Result
    TimedOut = $timedOut
  }
}

function Invoke-Target {
  param([string[]]$Arguments, [string]$WorkingDirectory)
  $all = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $script:Target) + $Arguments
  $r = Invoke-Process -FilePath $script:PwshExe -Arguments $all -WorkingDirectory $WorkingDirectory
  $shown = ($Arguments | ForEach-Object { if ($_ -eq '') { "''" } else { '"' + $_ + '"' } }) -join ' '
  $r | Add-Member -NotePropertyName Command -NotePropertyValue ('pwsh -File "' + $script:Target + '" ' + $shown)
  return $r
}

function Test-BindingError([string]$Text) {
  return ($Text -match '(?i)parameter cannot be found|找不到与参数名称.*匹配的参数|无法找到与参数名.*匹配的参数')
}

function New-Failures {
  $list = [System.Collections.Generic.List[string]]::new()
  return ,$list
}

function Add-Assert($Failures, [bool]$Condition, [string]$Message) {
  if (-not $Condition) { $Failures.Add($Message) }
}

function Add-Case([string]$Id, [string]$Name, $Failures, [string]$Command) {
  $arr = @($Failures)
  $status = 'PASS'
  if ($arr.Count -gt 0) { $status = 'FAIL' }
  $cause = ''
  if ($status -eq 'FAIL') {
    $cause = 'other'
    foreach ($x in $arr) { if ($x.Contains('[MISSING-NEW-PARAM]')) { $cause = 'missing-new-parameter-or-interface' } }
  }
  $script:Results.Add([pscustomobject]@{
    id     = $Id
    name   = $Name
    status = $status
    cause  = $cause
    failures = $arr
    command  = $Command
  })
}

function Add-UnverifiedCase([string]$Id, [string]$Name, [string]$Cause, [string]$Note) {
  $script:Results.Add([pscustomobject]@{
    id       = $Id
    name     = $Name
    status   = 'UNVERIFIED'
    cause    = $Cause
    failures = @($Note)
    command  = ''
  })
}

function Read-Manifest([string]$Path) {
  if (-not (Test-Path -LiteralPath $Path)) { return $null }
  try { return ([System.IO.File]::ReadAllText($Path) | ConvertFrom-Json) } catch { return $null }
}

function Get-TreeSnapshot([string]$Root) {
  if (-not (Test-Path -LiteralPath $Root)) { return '<missing>' }
  $rootFull = (Resolve-Path -LiteralPath $Root).Path
  $lines = [System.Collections.Generic.List[string]]::new()
  Get-ChildItem -LiteralPath $rootFull -Recurse -Force | ForEach-Object {
    $rel = $_.FullName.Substring($rootFull.Length).TrimStart('\', '/')
    if ($_.PSIsContainer) {
      $lines.Add('D|' + $rel)
    } else {
      $hash = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash
      $lines.Add('F|' + $rel + '|' + $_.Length + '|' + $hash)
    }
  }
  return (($lines | Sort-Object) -join "`n")
}

function Get-BytesSha([byte[]]$Bytes) {
  return [Convert]::ToHexString([System.Security.Cryptography.SHA256]::HashData($Bytes))
}

function Get-FileSha([string]$Path) {
  if (-not (Test-Path -LiteralPath $Path)) { return '' }
  return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

function Get-JarEntries([string]$JarPath) {
  $zip = [System.IO.Compression.ZipFile]::OpenRead($JarPath)
  try { return @($zip.Entries | ForEach-Object { $_.FullName }) }
  finally { $zip.Dispose() }
}

function Get-JarEntryBytes([string]$JarPath, [string]$EntryName) {
  $zip = [System.IO.Compression.ZipFile]::OpenRead($JarPath)
  try {
    $e = $zip.GetEntry($EntryName)
    if ($null -eq $e) { return $null }
    $ms = [System.IO.MemoryStream]::new()
    $s = $e.Open()
    try { $s.CopyTo($ms) } finally { $s.Dispose() }
    return ,$ms.ToArray()
  } finally { $zip.Dispose() }
}

function Get-JarEntryText([string]$JarPath, [string]$EntryName) {
  $bytes = Get-JarEntryBytes $JarPath $EntryName
  if ($null -eq $bytes) { return $null }
  $hasBom = ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF)
  return [pscustomobject]@{ Text = [System.Text.Encoding]::UTF8.GetString($bytes); HasBom = $hasBom }
}

function New-BaseJar([string]$FixtureRoot) {
  $baseSrc = New-UniqueDir (Join-Path $FixtureRoot 'legacy-base-src')
  Write-TextFile $baseSrc 'stale/Old.class' 'legacy-stale-class-bytes'
  $baseJar = Join-Path $FixtureRoot 'legacy-base.jar'
  if (Test-Path -LiteralPath $baseJar) { throw "拒绝覆盖已存在底包：$baseJar" }
  $jarExe = Join-Path $JdkHome 'bin/jar.exe'
  $r = Invoke-Process -FilePath $jarExe -Arguments @('--create', '--file', $baseJar, '-C', $baseSrc, '.') -WorkingDirectory $FixtureRoot
  if ($r.ExitCode -ne 0) { throw "构造夹具底包失败：$($r.StdErr)" }
  return $baseJar
}

function Invoke-SelfGuard {
  param([string[]]$ExtraArgs)
  $all = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $script:SelfPath,
    '-Repo', $script:TargetRepo, '-JdkHome', $JdkHome, '-Libs', $Libs,
    '-RunRootBase', $script:RunRootBase) + $ExtraArgs
  return (Invoke-Process -FilePath $script:PwshExe -Arguments $all -WorkingDirectory $script:RunRoot)
}

# ---------------- 用例 ----------------

# C01 DryRun 零写入：不建目录 / argfile / jar / manifest，输入树指纹不变
$f = New-Failures
$fx = New-Fixture 'c01-dryrun' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c01-dry'
$before = Get-TreeSnapshot $fx
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'dry.jar', '-FromScratch', '-OutputDirectory', $outDir, '-DryRun') -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -eq 0) "DryRun 期望 exit 0，实得 $($r.ExitCode)"
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] DryRun 参数未被识别（参数绑定错误）'
Add-Assert $f ($before -eq (Get-TreeSnapshot $fx)) 'DryRun 改动了被测树（文件/目录指纹变化）'
Add-Assert $f (-not (Test-Path -LiteralPath $outDir)) "DryRun 创建了输出目录：$outDir"
Add-Case 'C01' 'DryRun 零写入' $f $r.Command

# C02 无效版本拒绝
$f = New-Failures
$fx = New-Fixture 'c02-bad-version' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c02'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', 'abc', '-OutName', 'v.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '无效版本 abc 未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
Add-Assert $f (-not (Test-Path -LiteralPath $outDir)) '无效版本仍创建了输出目录'
Add-Case 'C02' '无效版本拒绝' $f $r.Command

# C03 OutName 路径逃逸 / ADS / 通配符拒绝，且不产生外部文件
$f = New-Failures
$escapeValues = @('..\evil.jar', 'sub/evil.jar', 'evil:ads.jar', '*.jar')
$idx = 0
$lastCmd = ''
foreach ($value in $escapeValues) {
  $idx++
  $fx = New-Fixture ("c03-escape-$idx") $script:GoodJava $script:GoodPluginXml
  $outDir = Join-Path $script:RunRoot ("out/c03-$idx")
  $r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', $value, '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
  $lastCmd = $r.Command
  Add-Assert $f ($r.ExitCode -ne 0) "OutName '$value' 未被拒绝（exit 0）"
  Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
}
$leaks = @(Get-ChildItem -LiteralPath $script:RunRoot -Recurse -File -Force -ErrorAction SilentlyContinue | Where-Object { $_.Name -eq 'evil.jar' -or $_.Name -eq 'evil' })
Add-Assert $f ($leaks.Count -eq 0) ("OutName 逃逸产生了文件：" + (($leaks | ForEach-Object { $_.FullName }) -join '; '))
Add-Case 'C03' 'OutName 逃逸拒绝' $f $lastCmd

# C04 错误 Repo 拒绝
$f = New-Failures
$badRepo = Join-Path $script:RunRoot 'no-such-repo-c04'
$outDir = Join-Path $script:RunRoot 'out/c04'
$r = Invoke-Target -Arguments @('-Repo', $badRepo, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'x.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '错误 Repo 未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] Repo 参数未被识别（参数绑定错误）'
Add-Case 'C04' '错误 Repo 拒绝' $f $r.Command

# C05 缺 Libs 拒绝
$f = New-Failures
$fx = New-Fixture 'c05-missing-libs' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c05'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', (Join-Path $script:RunRoot 'no-such-libs'), '-Version', '1.0.0', '-OutName', 'x.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '缺失 Libs 未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] Libs 参数未被识别（参数绑定错误）'
Add-Case 'C05' '缺失 Libs 拒绝' $f $r.Command

# C06 缺 JDK 拒绝
$f = New-Failures
$fx = New-Fixture 'c06-missing-jdk' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c06'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', (Join-Path $script:RunRoot 'no-such-jdk'), '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'x.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '缺失 JDK 未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] JdkHome 参数未被识别（参数绑定错误）'
Add-Case 'C06' '缺失 JDK 拒绝' $f $r.Command

# C07 输出已存在：拒绝且原文件字节不变
$f = New-Failures
$fx = New-Fixture 'c07-output-exists' $script:GoodJava $script:GoodPluginXml
$outDir = New-UniqueDir (Join-Path $script:RunRoot 'out/c07')
$existing = Join-Path $outDir 'keep.jar'
[System.IO.File]::WriteAllText($existing, 'ORIGINAL-EVIDENCE-DO-NOT-OVERWRITE', [System.Text.UTF8Encoding]::new($false))
$hashBefore = (Get-FileHash -LiteralPath $existing -Algorithm SHA256).Hash
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'keep.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '输出已存在时未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
Add-Assert $f ((Get-FileHash -LiteralPath $existing -Algorithm SHA256).Hash -eq $hashBefore) '既有输出文件被覆盖'
Add-Case 'C07' '输出已存在拒绝且保留原件' $f $r.Command

# C08 无底包从源码构建：资源 / XML / major65 / 条目纯净
$f = New-Failures
$fx = New-Fixture 'c08-from-scratch' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c08'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '7.7.7', '-OutName', 'ok.jar', '-SinceBuild', '242', '-UntilBuild', '261.*', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -eq 0) "从源码构建期望 exit 0，实得 $($r.ExitCode)"
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
$jar = Join-Path $outDir 'ok.jar'
Add-Assert $f (Test-Path -LiteralPath $jar) "未生成 jar：$jar"
if (Test-Path -LiteralPath $jar) {
  $entries = Get-JarEntries $jar
  Add-Assert $f ($entries -contains 'demo/Demo.class') 'jar 缺少 demo/Demo.class'
  Add-Assert $f ($entries -contains 'META-INF/plugin.xml') 'jar 缺少 META-INF/plugin.xml'
  Add-Assert $f ($entries -contains 'messages/DemoBundle.properties') 'jar 缺少 messages/DemoBundle.properties'
  Add-Assert $f ($entries -contains 'extra.txt') 'jar 缺少 extra.txt'
  $impure = @($entries | Where-Object { $_ -match '(?i)\.(args|log)$' -or $_ -match '(^|/)OffsetTest\.class$' -or $_ -match '(^|/)build/' })
  Add-Assert $f ($impure.Count -eq 0) ("jar 含不应打包的条目：" + ($impure -join ', '))
  $classBytes = Get-JarEntryBytes $jar 'demo/Demo.class'
  $major = -1
  if ($null -ne $classBytes -and $classBytes.Length -ge 8) { $major = ([int]$classBytes[6] -shl 8) -bor [int]$classBytes[7] }
  Add-Assert $f ($major -eq 65) "class major 期望 65，实得 $major"
  $xmlEntry = Get-JarEntryText $jar 'META-INF/plugin.xml'
  Add-Assert $f ($null -ne $xmlEntry) '无法读取 jar 内 plugin.xml'
  if ($null -ne $xmlEntry) {
    Add-Assert $f (-not $xmlEntry.HasBom) 'jar 内 plugin.xml 带 UTF-8 BOM'
    Add-Assert $f ($xmlEntry.Text.Contains('<version>7.7.7</version>')) 'plugin.xml 未注入版本 7.7.7'
    Add-Assert $f ($xmlEntry.Text.Contains('since-build="242"')) 'plugin.xml 缺少 since-build="242"'
    Add-Assert $f ($xmlEntry.Text.Contains('until-build="261.*"')) 'plugin.xml 缺少 until-build="261.*"'
    $xmlOk = $true
    try { [void][xml]$xmlEntry.Text } catch { $xmlOk = $false }
    Add-Assert $f $xmlOk 'jar 内 plugin.xml 不是合法 XML'
  }
  $fixtureRes = [System.IO.File]::ReadAllBytes((Join-Path $fx 'src/main/resources/messages/DemoBundle.properties'))
  $jarRes = Get-JarEntryBytes $jar 'messages/DemoBundle.properties'
  Add-Assert $f ($null -ne $jarRes -and (Get-BytesSha $jarRes) -eq (Get-BytesSha $fixtureRes)) '中文资源字节与夹具不一致（UTF-8 未保真）'
}
Add-Case 'C08' '无底包源码构建（资源/XML/major65）' $f $r.Command

# C09 构建 manifest：只认本次输出目录的 <OutName>.manifest.json，并解析核对身份
$f = New-Failures
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
$manifestPath = Join-Path $outDir 'ok.jar.manifest.json'
Add-Assert $f (Test-Path -LiteralPath $manifestPath) "本次输出目录缺少 manifest：$manifestPath"
$script:C08Manifest = Read-Manifest $manifestPath
if (Test-Path -LiteralPath $manifestPath) {
  Add-Assert $f ($null -ne $script:C08Manifest) 'manifest 不是合法 JSON'
}
if ($null -ne $script:C08Manifest) {
  $m = $script:C08Manifest
  $actualJar = Join-Path $outDir 'ok.jar'
  $actualSha = Get-FileSha $actualJar
  Add-Assert $f ($m.schema -eq 'w5-offline-build/v1') "manifest schema 不符：$($m.schema)"
  Add-Assert $f ([System.IO.Path]::GetFullPath([string]$m.root) -eq [System.IO.Path]::GetFullPath($fx)) "manifest root 不是本次 fixture：$($m.root)"
  Add-Assert $f (-not [string]::IsNullOrWhiteSpace([string]$m.runId)) 'manifest 缺 runId'
  Add-Assert $f ($m.mode -eq 'from_source') "manifest mode 期望 from_source，实得 $($m.mode)"
  Add-Assert $f ($m.version -eq '7.7.7') "manifest version 期望 7.7.7，实得 $($m.version)"
  Add-Assert $f ($m.outName -eq 'ok.jar') "manifest outName 期望 ok.jar，实得 $($m.outName)"
  Add-Assert $f (-not [string]::IsNullOrWhiteSpace($actualSha)) "jar 不存在，无法核对 manifest：$actualJar"
  Add-Assert $f (([string]$m.jarSha256).ToLowerInvariant() -eq $actualSha) "manifest jarSha256 与本次 jar 不符：$($m.jarSha256) vs $actualSha"
  Add-Assert $f ([System.IO.Path]::GetFullPath([string]$m.jar) -eq [System.IO.Path]::GetFullPath($actualJar)) "manifest jar 路径不是本次产物：$($m.jar)"
}
Add-Case 'C09' '构建 manifest（本次输出唯一来源）' $f ($r.Command + ' [manifest: ' + $manifestPath + ']')

# C10 显式 BaseJar 的 legacy overlay 兼容：保留陈旧条目 + manifest 标记 + 本次产物的 SHA/root
$f = New-Failures
$fx = New-Fixture 'c10-overlay' $script:GoodJava $script:GoodPluginXml
$baseJar = New-BaseJar $fx
$outDir = Join-Path $script:RunRoot 'out/c10'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '2.2.2', '-OutName', 'over.jar', '-BaseJar', $baseJar, '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -eq 0) "overlay 构建期望 exit 0，实得 $($r.ExitCode)"
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
$jar = Join-Path $outDir 'over.jar'
Add-Assert $f (Test-Path -LiteralPath $jar) "未生成 overlay jar：$jar"
if (Test-Path -LiteralPath $jar) {
  $entries = Get-JarEntries $jar
  Add-Assert $f ($entries -contains 'stale/Old.class') 'overlay 未保留底包条目 stale/Old.class'
  Add-Assert $f ($entries -contains 'demo/Demo.class') 'overlay 缺少本次编译的 demo/Demo.class'
}
$manifestPath = Join-Path $outDir 'over.jar.manifest.json'
Add-Assert $f (Test-Path -LiteralPath $manifestPath) "本次输出目录缺少 overlay manifest：$manifestPath"
$script:C10Manifest = Read-Manifest $manifestPath
if (Test-Path -LiteralPath $manifestPath) {
  Add-Assert $f ($null -ne $script:C10Manifest) 'overlay manifest 不是合法 JSON'
}
if ($null -ne $script:C10Manifest) {
  $m = $script:C10Manifest
  $actualSha = Get-FileSha $jar
  Add-Assert $f ($m.mode -eq 'legacy_overlay') "overlay manifest mode 期望 legacy_overlay，实得 $($m.mode)"
  Add-Assert $f ([System.IO.Path]::GetFullPath([string]$m.root) -eq [System.IO.Path]::GetFullPath($fx)) "overlay manifest root 不是本次 fixture：$($m.root)"
  Add-Assert $f ($m.version -eq '2.2.2') "overlay manifest version 期望 2.2.2，实得 $($m.version)"
  Add-Assert $f ($m.outName -eq 'over.jar') "overlay manifest outName 期望 over.jar，实得 $($m.outName)"
  Add-Assert $f (([string]$m.jarSha256).ToLowerInvariant() -eq $actualSha) "overlay manifest jarSha256 与本次 jar 不符：$($m.jarSha256) vs $actualSha"
  Add-Assert $f (([string]$m.baseJarSha256).ToLowerInvariant() -eq (Get-FileSha $baseJar)) 'overlay manifest baseJarSha256 与本次底包不符'
}
Add-Case 'C10' '显式 BaseJar overlay 兼容（本次 manifest 身份）' $f $r.Command

# C11 失败保留原件：scratch 证据存在、二次失败不删除首次证据
$f = New-Failures
$fx = New-Fixture 'c11-failure-evidence' $script:BrokenJava $script:GoodPluginXml
$outDirA = Join-Path $script:RunRoot 'out/c11-a'
$outDirB = Join-Path $script:RunRoot 'out/c11-b'
$scratchA = Join-Path $fx '.scratch/offline-build'
$scratchB = Join-Path $script:TargetRepo '.scratch/offline-build'
$snapA0 = Get-TreeSnapshot $scratchA
$snapB0 = Get-TreeSnapshot $scratchB
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'bad.jar', '-FromScratch', '-OutputDirectory', $outDirA) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '编译失败仍返回 exit 0'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
$snapA1 = Get-TreeSnapshot $scratchA
$snapB1 = Get-TreeSnapshot $scratchB
$evidence1 = "FX`n$snapA1`nREPO`n$snapB1"
Add-Assert $f (($snapA1 -ne $snapA0) -or ($snapB1 -ne $snapB0)) '失败未在 .scratch/offline-build 保留证据'
$r2 = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'bad.jar', '-FromScratch', '-OutputDirectory', $outDirB) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r2.ExitCode -ne 0) '二次失败仍返回 exit 0'
$evidence2 = "FX`n$(Get-TreeSnapshot $scratchA)`nREPO`n$(Get-TreeSnapshot $scratchB)"
foreach ($line in ($evidence1 -split "`n")) {
  if ($line -eq '' -or $line -eq '<missing>') { continue }
  Add-Assert $f ($evidence2.Contains($line)) "二次失败删除了首次证据：$line"
}
if (Test-Path -LiteralPath $outDirA) {
  $jars = @(Get-ChildItem -LiteralPath $outDirA -File -Filter '*.jar' -ErrorAction SilentlyContinue)
  Add-Assert $f ($jars.Count -eq 0) '失败仍发布了 jar 到输出目录'
}
Add-Case 'C11' '失败保留原件且不覆盖' $f ($r.Command + ' || ' + $r2.Command)

# C12 中文 / 空格路径可执行
$f = New-Failures
$fx = New-Fixture 'c12-夹具 空格 W5' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c12-输出 目录'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '4.4.4', '-OutName', 'zh.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -eq 0) "中文/空格路径构建期望 exit 0，实得 $($r.ExitCode)"
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
$jar = Join-Path $outDir 'zh.jar'
Add-Assert $f (Test-Path -LiteralPath $jar) "中文/空格路径未生成 jar：$jar"
if (Test-Path -LiteralPath $jar) { Add-Assert $f ((Get-JarEntries $jar) -contains 'demo/Demo.class') '中文/空格路径 jar 缺 demo/Demo.class' }
Add-Case 'C12' '中文/空格路径' $f $r.Command

# C13 legacy 默认输出位置 + 已存在拒绝
$f = New-Failures
$fx = New-Fixture 'c13-legacy-default' $script:GoodJava $script:GoodPluginXml
$baseJar = New-BaseJar $fx
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '3.3.3', '-OutName', 'legacy.jar', '-BaseJar', $baseJar) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -eq 0) "legacy 默认输出期望 exit 0，实得 $($r.ExitCode)"
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
$legacyJar = Join-Path $fx 'dist/legacy.jar'
Add-Assert $f (Test-Path -LiteralPath $legacyJar) "legacy 模式未在 dist/ 生成 jar：$legacyJar"
$hashBefore = ''
if (Test-Path -LiteralPath $legacyJar) { $hashBefore = (Get-FileHash -LiteralPath $legacyJar -Algorithm SHA256).Hash }
$r2 = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '3.3.3', '-OutName', 'legacy.jar', '-BaseJar', $baseJar) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r2.ExitCode -ne 0) 'legacy 输出已存在时未拒绝（exit 0）'
if ($hashBefore -ne '') {
  Add-Assert $f ((Get-FileHash -LiteralPath $legacyJar -Algorithm SHA256).Hash -eq $hashBefore) 'legacy 既有 jar 被覆盖'
}
Add-Case 'C13' 'legacy 默认输出与拒绝覆盖' $f ($r.Command + ' || ' + $r2.Command)

# C14 无 BaseJar 且无 FromScratch：默认走源码构建
$f = New-Failures
$fx = New-Fixture 'c14-default-source' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c14'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '5.5.5', '-OutName', 'default.jar', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -eq 0) "默认源码构建期望 exit 0，实得 $($r.ExitCode)"
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
Add-Assert $f (Test-Path -LiteralPath (Join-Path $outDir 'default.jar')) '默认模式未生成 jar'
Add-Case 'C14' '无底包默认源码构建' $f $r.Command

# C15 FromScratch 与非空 BaseJar 互斥
$f = New-Failures
$fx = New-Fixture 'c15-exclusive' $script:GoodJava $script:GoodPluginXml
$baseJar = New-BaseJar $fx
$outDir = Join-Path $script:RunRoot 'out/c15'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'x.jar', '-FromScratch', '-BaseJar', $baseJar, '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) 'FromScratch 与 BaseJar 同时给出时未拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
Add-Assert $f (-not (Test-Path -LiteralPath (Join-Path $outDir 'x.jar'))) '互斥冲突仍生成了 jar'
Add-Case 'C15' 'FromScratch 与 BaseJar 互斥' $f $r.Command

# C16 空 UntilBuild 拒绝
$f = New-Failures
$fx = New-Fixture 'c16-empty-until' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c16'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'x.jar', '-UntilBuild', '', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) '空 UntilBuild 未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
Add-Case 'C16' '空 UntilBuild 拒绝' $f $r.Command

# C17 Until 主版本低于 Since：必须在编译/发布前失败
$f = New-Failures
$fx = New-Fixture 'c17-until-lt-since' $script:GoodJava $script:GoodPluginXml
$outDir = Join-Path $script:RunRoot 'out/c17'
$r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'bounds.jar', '-SinceBuild', '261', '-UntilBuild', '242.*', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
Add-Assert $f ($r.ExitCode -ne 0) 'Until 主版本 242 < Since 261 未被拒绝（exit 0）'
Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
Add-Assert $f (-not (Test-Path -LiteralPath (Join-Path $outDir 'bounds.jar'))) '兼容区间倒置仍发布了 jar'
Add-Case 'C17' 'Until 主版本低于 Since 必须失败' $f $r.Command

# C18 fixture 内 .scratch 是 junction（指向同 run 另一新目录）：写入前必须拒绝
$f = New-Failures
$fx = New-Fixture 'c18-scratch-junction' $script:GoodJava $script:GoodPluginXml
$junctionTarget = New-UniqueDir (Join-Path $script:RunRoot 'out/c18-junction-target')
$junctionPath = Join-Path $fx '.scratch'
$junctionOk = $true
$junctionNote = ''
try {
  New-Item -ItemType Junction -Path $junctionPath -Target $junctionTarget -ErrorAction Stop | Out-Null
} catch {
  $junctionOk = $false
  $junctionNote = $_.Exception.Message
}
if (-not $junctionOk) {
  Add-UnverifiedCase 'C18' 'fixture 内 .scratch junction 写入前拒绝' 'junction-unavailable' "本机无法创建 junction，未测（不绕过、不清理）：$junctionNote"
} else {
  $before = Get-TreeSnapshot $junctionTarget
  $outDir = Join-Path $script:RunRoot 'out/c18'
  $r = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.0.0', '-OutName', 'x.jar', '-FromScratch', '-OutputDirectory', $outDir) -WorkingDirectory $script:RunRoot
  Add-Assert $f ($r.ExitCode -ne 0) '.scratch junction 未被拒绝（exit 0）'
  Add-Assert $f (-not (Test-BindingError ($r.StdOut + $r.StdErr))) '[MISSING-NEW-PARAM] 参数未被识别（参数绑定错误）'
  Add-Assert $f ($before -eq (Get-TreeSnapshot $junctionTarget)) '写入前未拒绝：junction 目标目录被写入'
  Add-Assert $f (-not (Test-Path -LiteralPath (Join-Path $outDir 'x.jar'))) 'junction 未被拒绝但仍发布了 jar'
  Add-Case 'C18' 'fixture 内 .scratch junction 写入前拒绝' $f $r.Command
}

# C19 两个连续构建的 manifest 必须各自绑定自己的 jar SHA / root，不是别次
$f = New-Failures
$fx = New-Fixture 'c19-manifest-identity' $script:GoodJava $script:GoodPluginXml
$outA = Join-Path $script:RunRoot 'out/c19-a'
$outB = Join-Path $script:RunRoot 'out/c19-b'
$rA = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.1.1', '-OutName', 'm1.jar', '-FromScratch', '-OutputDirectory', $outA) -WorkingDirectory $script:RunRoot
$rB = Invoke-Target -Arguments @('-Repo', $fx, '-JdkHome', $JdkHome, '-Libs', $Libs, '-Version', '1.1.2', '-OutName', 'm2.jar', '-FromScratch', '-OutputDirectory', $outB) -WorkingDirectory $script:RunRoot
Add-Assert $f ($rA.ExitCode -eq 0) "第一次构建期望 exit 0，实得 $($rA.ExitCode)"
Add-Assert $f ($rB.ExitCode -eq 0) "第二次构建期望 exit 0，实得 $($rB.ExitCode)"
$jarA = Join-Path $outA 'm1.jar'
$jarB = Join-Path $outB 'm2.jar'
$shaA = Get-FileSha $jarA
$shaB = Get-FileSha $jarB
$mA = Read-Manifest (Join-Path $outA 'm1.jar.manifest.json')
$mB = Read-Manifest (Join-Path $outB 'm2.jar.manifest.json')
Add-Assert $f ($null -ne $mA) '第一次构建缺本次 manifest'
Add-Assert $f ($null -ne $mB) '第二次构建缺本次 manifest'
if ($null -ne $mA -and $null -ne $mB) {
  Add-Assert $f (-not [string]::IsNullOrWhiteSpace($shaA)) "第一次 jar 不存在：$jarA"
  Add-Assert $f (-not [string]::IsNullOrWhiteSpace($shaB)) "第二次 jar 不存在：$jarB"
  Add-Assert $f (([string]$mA.jarSha256).ToLowerInvariant() -eq $shaA) '第一次 manifest 的 jarSha256 不是自己的 jar'
  Add-Assert $f (([string]$mB.jarSha256).ToLowerInvariant() -eq $shaB) '第二次 manifest 的 jarSha256 不是自己的 jar'
  Add-Assert $f (([string]$mA.jarSha256).ToLowerInvariant() -ne $shaB) '第一次 manifest 指向了第二次的 jar'
  Add-Assert $f ([System.IO.Path]::GetFullPath([string]$mA.root) -eq [System.IO.Path]::GetFullPath($fx)) '第一次 manifest root 不是本次 fixture'
  Add-Assert $f ([System.IO.Path]::GetFullPath([string]$mB.root) -eq [System.IO.Path]::GetFullPath($fx)) '第二次 manifest root 不是本次 fixture'
  Add-Assert $f ($mA.version -eq '1.1.1' -and $mB.version -eq '1.1.2') '两次 manifest version 未各自绑定'
  Add-Assert $f ([string]$mA.runId -ne [string]$mB.runId) '两次构建的 manifest runId 相同（疑似复用旧 manifest）'
}
Add-Case 'C19' 'manifest 绑定本次 jar/root 而非别次' $f ($rA.Command + ' || ' + $rB.Command)

# C20（静态，不是真实安装）install 编译段必须声明唯一 OutputDirectory 并转发给构建
$f = New-Failures
$installPath = Join-Path $script:TargetRepo 'build/install.ps1'
Add-Assert $f (Test-Path -LiteralPath $installPath) "install 脚本不存在：$installPath"
$installText = ''
if (Test-Path -LiteralPath $installPath) { $installText = [System.IO.File]::ReadAllText($installPath) }
$blockMatch = [regex]::Match($installText, '(?s)\$buildArgs\s*=\s*@\(.*?\r?\n\)')
$buildBlock = ''
if ($blockMatch.Success) { $buildBlock = $blockMatch.Value }
Add-Assert $f (-not [string]::IsNullOrWhiteSpace($buildBlock)) '静态：未找到 $buildArgs 构建参数块'
Add-Assert $f ($buildBlock -match 'offline-build\.ps1') '静态：构建参数块未调用 offline-build.ps1'
Add-Assert $f ($buildBlock -match '-OutputDirectory') '静态：构建参数块未转发 -OutputDirectory（重复同版本会失败）'
Add-Assert $f ($buildBlock -match '-Repo') '静态：构建参数块未转发 -Repo'
Add-Assert $f ($installText -match 'install-') '静态：未构造每次安装唯一的 dist/install-<ID> 目录'
Add-Case 'C20' '静态：install 编译段唯一输出目录（非真实安装）' $f '[static inspect build/install.ps1；未执行安装]'

# C21 启动守卫：非法 RunId 与已存在 ResultJson 必须在任何目录创建前零写拒绝
$f = New-Failures
$badIds = @('..\..\evil', 'a/b', 'a:b', '..')
foreach ($bad in $badIds) {
  $childOut = Join-Path $script:RunRoot ('out/c21-bad-' + [guid]::NewGuid().ToString('N').Substring(0, 8) + '.json')
  $r = Invoke-SelfGuard -ExtraArgs @('-RunId', $bad, '-ResultJson', $childOut)
  Add-Assert $f ($r.ExitCode -ne 0) "不安全 RunId '$bad' 未被拒绝（exit 0）"
  Add-Assert $f (-not (Test-Path -LiteralPath $childOut)) "不安全 RunId '$bad' 仍写出了结果文件"
}
Add-Assert $f (-not (Test-Path -LiteralPath (Join-Path $script:RunRootBase 'evil'))) 'RunId 逃逸在运行根创建了 evil 目录'
$existingResult = Join-Path $script:RunRoot 'out/c21-existing-result.json'
[System.IO.File]::WriteAllText($existingResult, 'KEEP-ME-DO-NOT-OVERWRITE', [System.Text.UTF8Encoding]::new($false))
$hashBefore = (Get-FileHash -LiteralPath $existingResult -Algorithm SHA256).Hash
$safeId = 'c21-resultjson-guard'
$r2 = Invoke-SelfGuard -ExtraArgs @('-RunId', $safeId, '-ResultJson', $existingResult)
Add-Assert $f ($r2.ExitCode -ne 0) 'ResultJson 已存在时未被提前拒绝（exit 0）'
Add-Assert $f ((Get-FileHash -LiteralPath $existingResult -Algorithm SHA256).Hash -eq $hashBefore) '既有 ResultJson 被改写'
Add-Assert $f (-not (Test-Path -LiteralPath (Join-Path $script:RunRootBase ('run-' + $safeId)))) 'ResultJson 已存在时仍创建了运行目录'
Add-Case 'C21' '启动守卫：RunId / ResultJson 零写拒绝' $f '[self-invoke startup guards]'

# ---------------- 汇总与结果 ----------------

$failed = @($script:Results | Where-Object { $_.status -eq 'FAIL' })
$passed = @($script:Results | Where-Object { $_.status -eq 'PASS' })
$unverified = @($script:Results | Where-Object { $_.status -eq 'UNVERIFIED' })
$exitCode = 0
if ($failed.Count -gt 0) { $exitCode = 1 }

Write-Host ''
foreach ($c in $script:Results) {
  Write-Host ("[{0}] {1} {2}" -f $c.status, $c.id, $c.name)
  foreach ($msg in $c.failures) { Write-Host ("       - " + $msg) }
}
Write-Host ''
Write-Host ("总计 {0}，通过 {1}，失败 {2}，未测 {3}，运行目录 {4}" -f $script:Results.Count, $passed.Count, $failed.Count, $unverified.Count, $script:RunRoot)

$payload = [pscustomobject]@{
  schema             = 'w5-test-offline-build/v1'
  testRevision       = 'review-fix-v2'
  runId              = $RunId
  runRoot            = $script:RunRoot
  runRootBase        = $script:RunRootBase
  targetScript       = $script:Target
  targetScriptSha256 = (Get-FileHash -LiteralPath $script:Target -Algorithm SHA256).Hash
  testFile           = $script:SelfPath
  testFileSha256     = (Get-FileHash -LiteralPath $script:SelfPath -Algorithm SHA256).Hash
  command            = [Environment]::CommandLine
  runIdPolicy        = 'basename 白名单 [A-Za-z0-9._-]；拒绝 . / .. / 含 .. / 分隔符 / ADS / 通配符；任何目录创建前校验'
  resultJsonPolicy   = '调用方受信任的显式路径（可指向仓库外）；已存在文件在运行目录创建前拒绝'
  manifestPolicy     = 'C09/C10/C19 只读本次输出目录的 <OutName>.manifest.json，不搜索共享 .scratch'
  exit               = $exitCode
  summary            = [pscustomobject]@{
    total      = $script:Results.Count
    passed     = $passed.Count
    failed     = $failed.Count
    unverified = $unverified.Count
  }
  failedCases        = @($failed | ForEach-Object { $_.id })
  unverifiedCases    = @($unverified | ForEach-Object { $_.id })
  greenRequired      = @($script:Results | ForEach-Object { $_.id })
  cases              = @($script:Results)
}

if (Test-Path -LiteralPath $script:ResultPath) { throw "拒绝覆盖既有结果文件：$($script:ResultPath)" }
$resultDir = Split-Path -Parent $script:ResultPath
if (-not (Test-Path -LiteralPath $resultDir)) { New-Item -ItemType Directory -Path $resultDir | Out-Null }
[System.IO.File]::WriteAllText($script:ResultPath, ($payload | ConvertTo-Json -Depth 10), [System.Text.UTF8Encoding]::new($false))
Write-Host ("结果 JSON：{0}" -f $script:ResultPath)

exit $exitCode
