#Requires -Version 7.0
<#
  Neovide Cursor —— 离线编译 + 打包（不依赖 Gradle）

  两种模式：
    1) 源码模式（默认；也可 -FromScratch 显式声明）：
       从 <Repo>/src/main/java + src/main/resources 全量编译，`jar --create` 产出，
       不依赖任何旧底包，也不会混入底包里的陈旧 class。
    2) legacy overlay（显式 -BaseJar <jar>）：
       复制底包后 `jar --update`，只替换本次编译的条目。保留给 build/install.ps1
       的现有调用；manifest 标记 legacy_overlay，不宣称清掉底包里的陈旧条目。

  外部依赖全部显式，不写本机用户路径：
    -Repo             源码树根（默认本脚本所属树根；显式给了但无效时直接失败，不回退）
    -Libs             IntelliJ 平台 jar 目录（显式 / NEOVIDE_IDEA_LIBS / IDEA_HOME/lib）
    -JdkHome          JDK 根（显式 / JAVA_HOME / PATH 中的 javac）
    -OutputDirectory  可选；显式目录必须尚不存在，创建独占输出
    -DryRun           只校验并打印计划，不创建目录 / argfile / jar / manifest

  安全边界：
    - 不读 APPDATA / 用户配置，不联网，不删除任何文件；
    - 失败产物与日志留在 <Repo>/.scratch/offline-build/<唯一运行ID>/；
    - 只有全部校验通过后才把 jar 发布到新目标，已有目标一律拒绝覆盖。
#>
param(
  # 插件版本号，用于注入 plugin.xml（Gradle 原本代劳，手工打包必须自己补）
  [Parameter(Mandatory = $true)][string]$Version,
  # 产出的 jar 文件名（只允许 basename.jar）
  [Parameter(Mandatory = $true)][string]$OutName,
  # 容器 jar：显式给出时走 legacy overlay；留空则从源码全量构建。
  [string]$BaseJar = '',
  # 兼容区间下界：2024.2 平台的 build 号。
  [string]$SinceBuild = '242',
  # 兼容区间上界：261.* = 2026.1 全系放行，262 起必须出新版本。
  [string]$UntilBuild = '261.*',
  # 源码树根；默认本脚本所属树根。
  [string]$Repo = '',
  # IntelliJ 平台 jar 目录。
  [string]$Libs = '',
  # JDK 根目录。
  [string]$JdkHome = '',
  # 可选输出目录；显式目录必须尚不存在。
  [string]$OutputDirectory = '',
  # 显式声明「从源码构建」，与 -BaseJar 互斥。
  [switch]$FromScratch,
  # 只校验并打印计划，不写任何文件。
  [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem -ErrorAction SilentlyContinue

$script:runId = ''
$script:runDir = ''
$script:buildLog = ''
# ZIP / XML 解压硬上限：拒绝异常描述符与压缩炸弹（正常插件描述符 < 100KB）。
$script:MaxDescriptorBytes = 2MB
$script:MaxZipEntries = 20000

function Fail([string]$Message) {
  Write-Host "ERROR: $Message" -ForegroundColor Red
  exit 1
}

function Fail-Stage([string]$Stage, [string]$Message) {
  Write-Failure $Stage $Message
  Fail $Message
}

function Info([string]$Message) {
  Write-Host $Message
}

function Get-FullPath([string]$Path) {
  return [System.IO.Path]::GetFullPath($Path)
}

function Write-Utf8([string]$Path, [string]$Text) {
  [System.IO.File]::WriteAllText($Path, $Text, (New-Object System.Text.UTF8Encoding($false)))
}

function Write-Log([string]$Message) {
  if (-not $script:buildLog) { return }
  $line = (Get-Date).ToString('o') + ' ' + $Message + "`n"
  [System.IO.File]::AppendAllText($script:buildLog, $line, (New-Object System.Text.UTF8Encoding($false)))
}

function Write-Failure([string]$Stage, [string]$Message) {
  if (-not $script:runDir -or -not (Test-Path -LiteralPath $script:runDir)) { return }
  try {
    $obj = [ordered]@{
      schema  = 'w5-offline-build-failure/v1'
      runId   = $script:runId
      stage   = $Stage
      message = $Message
      time    = (Get-Date).ToUniversalTime().ToString('o')
      runDir  = $script:runDir
    }
    Write-Utf8 (Join-Path $script:runDir 'failure.json') ($obj | ConvertTo-Json -Depth 4)
  } catch {
    Write-Host "WARN: 无法写 failure.json：$($_.Exception.Message)" -ForegroundColor Yellow
  }
}

# 拒绝重解析点（symlink / junction）逃逸：路径自身及所有已存在的祖先都要检查。
function Test-Reparse([string]$Path) {
  $p = [System.IO.Path]::GetFullPath($Path)
  while ($p) {
    if (Test-Path -LiteralPath $p) {
      $item = Get-Item -LiteralPath $p -Force -ErrorAction SilentlyContinue
      if ($null -ne $item -and (($item.Attributes -band [System.IO.FileAttributes]::ReparsePoint) -ne 0)) {
        return $true
      }
    }
    $parent = [System.IO.Path]::GetDirectoryName($p)
    if ([string]::IsNullOrEmpty($parent) -or $parent -eq $p) { break }
    $p = $parent
  }
  return $false
}

function Get-Sha256([string]$Path) {
  return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}

# 对一组文件做「相对路径 + SHA256」的稳定摘要，用于 manifest 记录输入。
function Get-FileSetSha([string[]]$Paths, [string]$Base) {
  $parts = foreach ($p in ($Paths | Sort-Object)) {
    $rel = if ($Base) { $p.Substring($Base.Length).TrimStart('\', '/') } else { [System.IO.Path]::GetFileName($p) }
    $rel + '|' + (Get-FileHash -LiteralPath $p -Algorithm SHA256).Hash
  }
  $bytes = [System.Text.Encoding]::UTF8.GetBytes(($parts -join "`n"))
  return [Convert]::ToHexString([System.Security.Cryptography.SHA256]::HashData($bytes)).ToLowerInvariant()
}

function Get-ZipEntryNames([string]$JarPath) {
  $zip = [System.IO.Compression.ZipFile]::OpenRead($JarPath)
  try { return @($zip.Entries | ForEach-Object { $_.FullName }) }
  finally { $zip.Dispose() }
}

function Get-ZipEntryText([string]$JarPath, [string]$EntryName) {
  $zip = [System.IO.Compression.ZipFile]::OpenRead($JarPath)
  try {
    $entry = $zip.GetEntry($EntryName)
    if ($null -eq $entry) { return $null }
    $ms = [System.IO.MemoryStream]::new()
    $s = $entry.Open()
    try {
      # 边读边计数：中央目录声明的 Length 不可信，必须按真实解压字节设上限。
      $buf = [byte[]]::new(8192)
      $total = 0
      while (($n = $s.Read($buf, 0, $buf.Length)) -gt 0) {
        $total += $n
        if ($total -gt $script:MaxDescriptorBytes) {
          Fail-Stage 'verify' "条目 $EntryName 解压后超过 $($script:MaxDescriptorBytes) 字节硬上限"
        }
        $ms.Write($buf, 0, $n)
      }
    } finally { $s.Dispose() }
    return [System.Text.Encoding]::UTF8.GetString($ms.ToArray())
  } finally { $zip.Dispose() }
}

function Get-ClassMajor([string]$Path) {
  $bytes = [System.IO.File]::ReadAllBytes($Path)
  if ($bytes.Length -lt 8) { return -1 }
  return ([int]$bytes[6] -shl 8) -bor [int]$bytes[7]
}

# 外部进程：完整日志落盘，返回真实 exit code（不吞输出）。
function Invoke-Native([string]$Exe, [string[]]$Arguments, [string]$LogPath) {
  & $Exe @Arguments *> $LogPath
  $code = $LASTEXITCODE
  if (Test-Path -LiteralPath $LogPath) {
    Get-Content -LiteralPath $LogPath | ForEach-Object { Write-Host ('  ' + $_) }
  }
  return $code
}

function Copy-Resources([string]$ResRoot, [string]$ClassesRoot) {
  $root = (Resolve-Path -LiteralPath $ResRoot).Path
  $files = @(Get-ChildItem -LiteralPath $root -Recurse -File)
  foreach ($f in $files) {
    # 复制前逐个拒绝重解析点（含文件本身与已存在祖先）。
    if (Test-Reparse $f.FullName) { Fail-Stage 'resources' "资源文件含重解析点，拒绝复制：$($f.FullName)" }
    $rel = $f.FullName.Substring($root.Length).TrimStart('\', '/')
    $dst = Join-Path $ClassesRoot $rel
    $dir = Split-Path -Parent $dst
    if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    Copy-Item -LiteralPath $f.FullName -Destination $dst -Force
  }
  return $files.Count
}

function Inject-PluginXml([string]$TemplatePath, [string]$ClassesRoot, [string]$Version, [string]$SinceBuild, [string]$UntilBuild) {
  if (Test-Reparse $TemplatePath) { Fail-Stage 'inject' "plugin.xml 模板含重解析点，拒绝读取：$TemplatePath" }
  $xml = [System.IO.File]::ReadAllText($TemplatePath)
  if ($xml -match '(?i)<!DOCTYPE') { Fail-Stage 'inject' 'plugin.xml 模板含 DOCTYPE，拒绝注入' }
  if (([regex]::Matches($xml, '<version>')).Count -ne 0) { Fail-Stage 'inject' 'plugin.xml 模板已含 <version>，拒绝重复注入' }
  if (([regex]::Matches($xml, '<idea-version')).Count -ne 0) { Fail-Stage 'inject' 'plugin.xml 模板已含 <idea-version>，拒绝重复注入' }
  if (([regex]::Matches($xml, '<idea-plugin>')).Count -ne 1) { Fail-Stage 'inject' 'plugin.xml 模板必须恰好有一个 <idea-plugin> 开标签' }
  $inject = "<idea-plugin>`r`n    <version>$Version</version>`r`n    <idea-version since-build=`"$SinceBuild`" until-build=`"$UntilBuild`" />"
  $xml = $xml.Replace('<idea-plugin>', $inject)
  $out = Join-Path $ClassesRoot 'META-INF/plugin.xml'
  $dir = Split-Path -Parent $out
  if (-not (Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
  Write-Utf8 $out $xml
}

function New-Artifact([string]$JarExe, [string]$ClassesRoot, [string]$BaseJarPath, [string]$OutJar, [string]$LogPath) {
  if ($BaseJarPath) {
    Copy-Item -LiteralPath $BaseJarPath -Destination $OutJar
    return (Invoke-Native -Exe $JarExe -Arguments @('--update', '--file', $OutJar, '-C', $ClassesRoot, '.') -LogPath $LogPath)
  }
  return (Invoke-Native -Exe $JarExe -Arguments @('--create', '--file', $OutJar, '-C', $ClassesRoot, '.') -LogPath $LogPath)
}

function Test-Artifact([string]$JarPath, [string]$ClassesRoot, [string]$Version, [string]$Since, [string]$Until) {
  $names = Get-ZipEntryNames $JarPath
  if (@($names).Count -gt $script:MaxZipEntries) {
    Fail-Stage 'verify' "jar 条目数 $(@($names).Count) 超过硬上限 $($script:MaxZipEntries)"
  }
  $set = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
  foreach ($n in $names) { [void]$set.Add($n) }

  $xmlText = Get-ZipEntryText $JarPath 'META-INF/plugin.xml'
  if ($null -eq $xmlText) { Fail-Stage 'verify' 'jar 缺 META-INF/plugin.xml' }
  if ($xmlText -match '(?i)<!DOCTYPE') { Fail-Stage 'verify' 'plugin.xml 含 DOCTYPE，拒绝解析' }
  $doc = New-Object System.Xml.XmlDocument
  # 禁止外部实体解析（XXE）：显式置空 resolver，配合上面的 DOCTYPE 拒绝。
  $doc.XmlResolver = $null
  try { $doc.LoadXml($xmlText) } catch { Fail-Stage 'verify' ("plugin.xml 非法：" + $_.Exception.Message) }
  $vNodes = $doc.SelectNodes('//version')
  if ($vNodes.Count -ne 1) { Fail-Stage 'verify' "version 节点数=$($vNodes.Count)，期望 1" }
  if ($vNodes[0].InnerText.Trim() -ne $Version) { Fail-Stage 'verify' "版本不匹配：$($vNodes[0].InnerText)" }
  $iNodes = $doc.SelectNodes('//idea-version')
  if ($iNodes.Count -ne 1) { Fail-Stage 'verify' "idea-version 节点数=$($iNodes.Count)，期望 1" }
  if ($iNodes[0].GetAttribute('since-build') -ne $Since) { Fail-Stage 'verify' 'since-build 不匹配' }
  if ($iNodes[0].GetAttribute('until-build') -ne $Until) { Fail-Stage 'verify' 'until-build 不匹配' }

  $root = (Resolve-Path -LiteralPath $ClassesRoot).Path
  $classFiles = @(Get-ChildItem -LiteralPath $root -Recurse -File -Filter '*.class')
  if ($classFiles.Count -eq 0) { Fail-Stage 'verify' '没有编译出 class' }
  foreach ($cf in $classFiles) {
    $major = Get-ClassMajor $cf.FullName
    if ($major -ne 65) { Fail-Stage 'verify' "class major=$major，期望 65：$($cf.FullName)" }
  }
  foreach ($f in Get-ChildItem -LiteralPath $root -Recurse -File) {
    $rel = $f.FullName.Substring($root.Length).TrimStart('\', '/') -replace '\\', '/'
    if (-not $set.Contains($rel)) { Fail-Stage 'verify' "jar 缺条目：$rel" }
  }
  $nodes = $doc.SelectNodes('//*[@implementation or @serviceImplementation or @instance or @class]')
  foreach ($n in $nodes) {
    foreach ($a in @('implementation', 'serviceImplementation', 'instance', 'class')) {
      if (-not $n.HasAttribute($a)) { continue }
      $cls = $n.GetAttribute($a)
      if ([string]::IsNullOrWhiteSpace($cls)) { continue }
      $entry = ($cls -replace '\.', '/') + '.class'
      if (-not $set.Contains($entry)) { Fail-Stage 'verify' "XML 实现类不在 jar：$cls" }
    }
  }
  return $names
}

function Publish-Artifact([string]$TempJar, [string]$OutRoot, [string]$Target, [string]$ManifestPath, [string]$ManifestJson, [bool]$ExclusiveRoot) {
  # 发布前复查目标祖先：即使前面已查过，创建/编译期间也可能出现重解析点。
  if (Test-Reparse $OutRoot) { Fail-Stage 'publish' "输出路径含重解析点，拒绝发布：$OutRoot" }
  if (Test-Path -LiteralPath $Target) { Fail-Stage 'publish' "目标已存在，拒绝覆盖：$Target" }
  if (Test-Path -LiteralPath $ManifestPath) { Fail-Stage 'publish' "manifest 已存在，拒绝覆盖：$ManifestPath" }
  if ($ExclusiveRoot -and (Test-Path -LiteralPath $OutRoot)) { Fail-Stage 'publish' "输出目录已存在，拒绝复用：$OutRoot" }
  try {
    if (-not (Test-Path -LiteralPath $OutRoot)) { New-Item -ItemType Directory -Force -Path $OutRoot | Out-Null }
    if (Test-Reparse $OutRoot) { Fail-Stage 'publish' "创建后输出路径含重解析点，拒绝发布：$OutRoot" }
    [System.IO.File]::Copy($TempJar, $Target, $false)
    # manifest 用 CreateNew：任何已存在文件（包括并发写出的）都拒绝，而不是静默覆盖。
    $fs = [System.IO.FileStream]::new($ManifestPath, [System.IO.FileMode]::CreateNew, [System.IO.FileAccess]::Write, [System.IO.FileShare]::None)
    try {
      $bytes = [System.Text.UTF8Encoding]::new($false).GetBytes($ManifestJson)
      $fs.Write($bytes, 0, $bytes.Length)
    } finally { $fs.Dispose() }
  } catch {
    Fail-Stage 'publish' ("发布失败：" + $_.Exception.Message)
  }
}

# ==================== 参数校验（全部在任何写入之前） ====================

if ($Version -notmatch '^\d+\.\d+\.\d+$') { Fail "Version 非法：'$Version'（期望 x.y.z）" }
if ([string]::IsNullOrWhiteSpace($OutName)) { Fail 'OutName 为空' }
if ($OutName -notmatch '\.jar$') { Fail "OutName 必须以 .jar 结尾：'$OutName'" }
if ($OutName -match '[\\/:*?"<>|]') { Fail "OutName 含路径分隔符 / ADS / 通配符：'$OutName'" }
if ($OutName -match '\.\.') { Fail "OutName 含 ..：'$OutName'" }
if ([System.IO.Path]::GetFileName($OutName) -ne $OutName) { Fail "OutName 只能是不含目录的 basename：'$OutName'" }

if ([string]::IsNullOrWhiteSpace($SinceBuild) -or $SinceBuild -notmatch '^\d+$') { Fail "SinceBuild 非法：'$SinceBuild'" }
if ([string]::IsNullOrWhiteSpace($UntilBuild)) { Fail 'UntilBuild 为空：发布必须显式声明兼容上界' }
if ($UntilBuild -notmatch '^\d+\.\*$') { Fail "UntilBuild 非法：'$UntilBuild'（必须写成大版本.*）" }
# 兼容区间不得倒置：Until 主版本必须 >= Since（否则产物一发布就没有可用平台）。
$sinceMajor = [int]$SinceBuild
$untilMajor = [int]($UntilBuild -replace '\.\*$', '')
if ($untilMajor -lt $sinceMajor) {
  Fail "兼容区间倒置：UntilBuild '$UntilBuild' 的主版本 $untilMajor 小于 SinceBuild '$SinceBuild'（$sinceMajor）"
}

$useBase = -not [string]::IsNullOrWhiteSpace($BaseJar)
if ($FromScratch -and $useBase) { Fail 'FromScratch 与非空 BaseJar 互斥' }

$scriptRepo = Split-Path -Parent $PSScriptRoot
if ([string]::IsNullOrWhiteSpace($Repo)) { $Repo = $scriptRepo }
$Repo = Get-FullPath $Repo
if (-not (Test-Path -LiteralPath $Repo -PathType Container)) { Fail "Repo 不存在：$Repo" }
if (Test-Reparse $Repo) { Fail "Repo 路径含重解析点，拒绝：$Repo" }
$srcJava = Join-Path $Repo 'src/main/java'
$srcRes = Join-Path $Repo 'src/main/resources'
$resXml = Join-Path $srcRes 'META-INF/plugin.xml'
if (-not (Test-Path -LiteralPath $srcJava -PathType Container)) { Fail "Repo 缺少 src/main/java：$Repo" }
if (-not (Test-Path -LiteralPath $resXml -PathType Leaf)) { Fail "plugin.xml 不存在：$resXml" }

# 读取 / 编译 / 复制之前先拒重解析点：源目录、资源目录与每一个输入文件。
foreach ($p in @($srcJava, $srcRes, $resXml)) {
  if (Test-Reparse $p) { Fail "源码 / 资源路径含重解析点，拒绝：$p" }
}
$sources = @(Get-ChildItem -LiteralPath $srcJava -Recurse -File -Filter '*.java' | ForEach-Object { $_.FullName })
if ($sources.Count -eq 0) { Fail "没有找到 .java：$srcJava" }
$resourceFiles = @(Get-ChildItem -LiteralPath $srcRes -Recurse -File | ForEach-Object { $_.FullName })
foreach ($p in (@($sources) + @($resourceFiles))) {
  if (Test-Reparse $p) { Fail "源码 / 资源文件含重解析点，拒绝：$p" }
}

if ([string]::IsNullOrWhiteSpace($Libs)) { $Libs = $env:NEOVIDE_IDEA_LIBS }
if ([string]::IsNullOrWhiteSpace($Libs) -and -not [string]::IsNullOrWhiteSpace($env:IDEA_HOME)) {
  $ideaLib = Join-Path $env:IDEA_HOME 'lib'
  if (Test-Path -LiteralPath $ideaLib -PathType Container) { $Libs = $ideaLib }
}
if ([string]::IsNullOrWhiteSpace($Libs)) { Fail '未声明 Libs：请显式传 -Libs、设置 NEOVIDE_IDEA_LIBS 或 IDEA_HOME/lib' }
$Libs = Get-FullPath $Libs
if (-not (Test-Path -LiteralPath $Libs -PathType Container)) { Fail "Libs 不存在：$Libs" }
if (Test-Reparse $Libs) { Fail "Libs 路径含重解析点，拒绝：$Libs" }
$libJars = @(Get-ChildItem -LiteralPath $Libs -Filter '*.jar' -File)
if ($libJars.Count -eq 0) { Fail "Libs 下没有 jar：$Libs" }
foreach ($j in $libJars) {
  if (Test-Reparse $j.FullName) { Fail "SDK jar 含重解析点，拒绝读取：$($j.FullName)" }
}

if ([string]::IsNullOrWhiteSpace($JdkHome)) {
  if (-not [string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    $JdkHome = $env:JAVA_HOME
  } else {
    $javacCmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($javacCmd) { $JdkHome = Split-Path -Parent (Split-Path -Parent $javacCmd.Source) }
  }
}
if ([string]::IsNullOrWhiteSpace($JdkHome)) { Fail '未声明 JdkHome：请显式传 -JdkHome、设置 JAVA_HOME 或把 javac 放进 PATH' }
$JdkHome = Get-FullPath $JdkHome
$javacExe = Join-Path $JdkHome 'bin/javac.exe'
$jarExe = Join-Path $JdkHome 'bin/jar.exe'
if (-not (Test-Path -LiteralPath $javacExe -PathType Leaf)) { Fail "JDK 缺少 javac：$javacExe" }
if (-not (Test-Path -LiteralPath $jarExe -PathType Leaf)) { Fail "JDK 缺少 jar：$jarExe" }
if (Test-Reparse $JdkHome) { Fail "JdkHome 路径含重解析点，拒绝：$JdkHome" }

if ($useBase) {
  $BaseJar = Get-FullPath $BaseJar
  if (-not (Test-Path -LiteralPath $BaseJar -PathType Leaf)) { Fail "BaseJar 不存在：$BaseJar" }
  if (Test-Reparse $BaseJar) { Fail "BaseJar 路径含重解析点，拒绝：$BaseJar" }
}

$runId = (Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss') + '-' + ([guid]::NewGuid().ToString('N').Substring(0, 8))
$script:runId = $runId
$mode = if ($useBase) { 'legacy_overlay' } else { 'from_source' }

$exclusiveRoot = $true
if (-not [string]::IsNullOrWhiteSpace($OutputDirectory)) {
  if (-not [System.IO.Path]::IsPathRooted($OutputDirectory)) { Fail "OutputDirectory 必须是绝对路径：$OutputDirectory" }
  $outRoot = Get-FullPath $OutputDirectory
  if (Test-Path -LiteralPath $outRoot) { Fail "输出目录已存在，拒绝复用：$outRoot" }
} elseif ($useBase) {
  $outRoot = Join-Path $Repo 'dist'
  $exclusiveRoot = $false
} else {
  $outRoot = Join-Path $Repo ('dist/offline-' + $runId)
}
$target = Join-Path $outRoot $OutName
$manifestPath = Join-Path $outRoot ($OutName + '.manifest.json')
if (Test-Reparse $outRoot) { Fail "输出路径含重解析点，拒绝：$outRoot" }
if (Test-Path -LiteralPath $target) { Fail "目标已存在，拒绝覆盖：$target" }
if (Test-Path -LiteralPath $manifestPath) { Fail "manifest 已存在，拒绝覆盖：$manifestPath" }

$scratchRoot = Join-Path $Repo '.scratch/offline-build'
$runDir = Join-Path $scratchRoot ('run-' + $runId)
$classes = Join-Path $runDir 'classes'
# 建目录之前先查已存在的祖先（fixture 里的 .scratch 可能是 junction）。
foreach ($p in @($scratchRoot, $runDir, $classes)) {
  if (Test-Reparse $p) { Fail "scratch 路径含重解析点，拒绝写入：$p" }
}

# ==================== DryRun：只校验、只打印 ====================

if ($DryRun) {
  Info '== DryRun：只校验输入与输出计划，不写任何文件 =='
  Info "  Repo            = $Repo"
  Info "  Libs            = $Libs（$($libJars.Count) 个 jar）"
  Info "  JdkHome         = $JdkHome"
  Info "  模式            = $mode"
  Info "  Version         = $Version"
  Info "  OutName         = $OutName"
  Info "  since/until     = $SinceBuild / $UntilBuild"
  Info "  输出目标        = $target（已存在：$(Test-Path -LiteralPath $target)）"
  Info "  输出目录独占    = $exclusiveRoot"
  Info "  scratch 计划    = $runDir（DryRun 不创建）"
  Info 'DryRun OK：参数 / 依赖 / 路径均可解析。'
  exit 0
}

# ==================== 唯一运行目录（失败证据保留，不删除） ====================

if (Test-Path -LiteralPath $runDir) { Fail "拒绝复用已存在的运行目录：$runDir" }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
New-Item -ItemType Directory -Force -Path $classes | Out-Null
# 创建后再查一次：防止创建期间出现/被替换成重解析点。
foreach ($p in @($runDir, $classes)) {
  if (Test-Reparse $p) { Fail "创建后路径含重解析点，拒绝继续：$p" }
}
$script:runDir = $runDir
$script:buildLog = Join-Path $runDir 'build.log'
Write-Log "repo=$Repo mode=$mode version=$Version outName=$OutName"
Write-Log "libs=$Libs jdk=$JdkHome baseJar=$BaseJar"
Write-Host "运行目录：$runDir"

# ==================== 1) javac ====================

# 读取前再核一次（前置校验与编译之间文件可能被替换成重解析点）。
foreach ($s in $sources) { if (Test-Reparse $s) { Fail-Stage 'compile' "源文件含重解析点，拒绝读取：$s" } }
$cp = (($libJars | ForEach-Object { $_.FullName -replace '\\', '/' }) -join ';')
$argLines = [System.Collections.Generic.List[string]]::new()
$argLines.Add('-classpath')
$argLines.Add('"' + $cp + '"')
$argLines.Add('-d')
$argLines.Add('"' + ($classes -replace '\\', '/') + '"')
foreach ($s in $sources) { $argLines.Add('"' + ($s -replace '\\', '/') + '"') }
$argFile = Join-Path $runDir 'javac.args'
Write-Utf8 $argFile ($argLines -join "`n")

Write-Host "[1/4] javac：$($sources.Count) 个 .java，classpath $($libJars.Count) 个 jar"
$javacLog = Join-Path $runDir 'javac.log'
$javacCode = Invoke-Native -Exe $javacExe -Arguments @('--release', '21', '-nowarn', '-g', '-encoding', 'UTF-8', '-proc:none', "@$argFile") -LogPath $javacLog
Write-Log "javac exit=$javacCode log=$javacLog"
if ($javacCode -ne 0) { Fail-Stage 'compile' "javac 失败 exit $javacCode；完整日志：$javacLog" }

# ==================== 2) 资源 + 注入 plugin.xml ====================

$resCount = Copy-Resources $srcRes $classes
Write-Log "resources copied=$resCount"
Write-Host "[2/4] 资源已拷入 classes：$resCount 个文件"
Inject-PluginXml $resXml $classes $Version $SinceBuild $UntilBuild
Write-Host "[2/4] plugin.xml 已注入 version=$Version since-build=$SinceBuild until-build=$UntilBuild"

# ==================== 3) 打包 ====================

$tempJar = Join-Path $runDir 'artifact.jar'
$jarLog = Join-Path $runDir 'jar.log'
$jarCode = New-Artifact -JarExe $jarExe -ClassesRoot $classes -BaseJarPath $(if ($useBase) { $BaseJar } else { '' }) -OutJar $tempJar -LogPath $jarLog
Write-Log "jar exit=$jarCode log=$jarLog"
if ($jarCode -ne 0) { Fail-Stage 'package' "jar 打包失败 exit $jarCode；完整日志：$jarLog" }
Write-Host "[3/4] 已打包（$mode）：$tempJar（$((Get-Item -LiteralPath $tempJar).Length) 字节）"

# ==================== 4) 校验（失败不发布） ====================

$entries = Test-Artifact -JarPath $tempJar -ClassesRoot $classes -Version $Version -Since $SinceBuild -Until $UntilBuild
Write-Host "[4/4] 自检通过：version / idea-version / class major 65 / 条目 / 实现类"

# ==================== 5) manifest + 发布（仅成功后） ====================

$head = ''
$gitWarn = ''
$oldLocks = $env:GIT_OPTIONAL_LOCKS
try {
  # 安全 argv（不经 shell 拼接）+ 不写 index 锁；失败必须留痕，不静默吞。
  $env:GIT_OPTIONAL_LOCKS = '0'
  $h = & git --no-optional-locks -C $Repo rev-parse HEAD 2>&1
  $gitExit = $LASTEXITCODE
  if ($gitExit -eq 0 -and $h) {
    $head = ([string]($h | Select-Object -First 1)).Trim()
  } else {
    $gitWarn = "git rev-parse HEAD exit $gitExit"
  }
} catch {
  $gitWarn = $_.Exception.Message
} finally {
  if ($null -eq $oldLocks) { $env:GIT_OPTIONAL_LOCKS = $null } else { $env:GIT_OPTIONAL_LOCKS = $oldLocks }
}
if (-not $head) {
  $head = 'unknown'
  Write-Host "WARN: 无法取得 HEAD（$gitWarn）；manifest head=unknown" -ForegroundColor Yellow
  Write-Log "head=unknown reason=$gitWarn"
}

$jdkTools = @($javacExe, $jarExe)
$manifest = [ordered]@{
  schema         = 'w5-offline-build/v1'
  generatedAt    = (Get-Date).ToUniversalTime().ToString('o')
  runId          = $runId
  root           = $Repo
  head           = $head
  mode           = $mode
  source         = $(if ($useBase) { 'base_jar+src/main/java+src/main/resources' } else { 'src/main/java+src/main/resources' })
  version        = $Version
  outName        = $OutName
  sinceBuild     = $SinceBuild
  untilBuild     = $UntilBuild
  jdkHome        = $JdkHome
  jdkToolsSha256 = (Get-FileSetSha $jdkTools '')
  libs           = $Libs
  libsJarCount   = $libJars.Count
  libsSha256     = (Get-FileSetSha @($libJars | ForEach-Object { $_.FullName }) $Libs)
  baseJar        = $(if ($useBase) { $BaseJar } else { '' })
  baseJarSha256  = $(if ($useBase) { Get-Sha256 $BaseJar } else { '' })
  sourceTreeSha256 = (Get-FileSetSha (@($sources) + @(Get-ChildItem -LiteralPath $srcRes -Recurse -File | ForEach-Object { $_.FullName })) $Repo)
  commands       = @(
    "javac --release 21 -nowarn -g -encoding UTF-8 -proc:none @$argFile",
    $(if ($useBase) { "jar --update --file $tempJar -C $classes ." } else { "jar --create --file $tempJar -C $classes ." })
  )
  exit           = 0
  jar            = $target
  jarSha256      = (Get-Sha256 $tempJar)
  entryCount     = @($entries).Count
  entries        = @($entries | Sort-Object)
  verification   = @(
    'plugin.xml version / idea-version 唯一且与参数匹配',
    '全部本次编译 class major=65',
    '全部 staging 条目已进入 jar',
    'plugin.xml 引用的实现类均可在 jar 定位'
  )
  logs           = @($script:buildLog, $javacLog, $jarLog)
}
$manifestJson = $manifest | ConvertTo-Json -Depth 8

Publish-Artifact -TempJar $tempJar -OutRoot $outRoot -Target $target -ManifestPath $manifestPath -ManifestJson $manifestJson -ExclusiveRoot $exclusiveRoot
Write-Log "published=$target manifest=$manifestPath"
Write-Host ''
Write-Host "完成（$mode）：$target"
Write-Host "manifest：$manifestPath"
Write-Host "日志：$runDir"
