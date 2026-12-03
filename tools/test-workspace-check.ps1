# test-workspace-check.ps1 —— W2 TDD 自检（无 Pester）
# 用法: pwsh -NoProfile -ExecutionPolicy Bypass -File tools/test-workspace-check.ps1 [-Repo <树>] [-Tool <主工具>] [-Output <新目录>]
# 约定: 主工具缺失 => 调用类断言记 MISSING_TOOL/FAIL，不跳过；Output 已存在 => exit 2（不覆盖/不删除）；
#       每次调用前后核对夹具 tracked 字节 + 实际 git index（rev-parse --git-path index）+ status -z；夹具 git 身份只用 -c；
#       退出码 0=全绿 1=有失败(含缺实现 RED) 2=测试参数/环境错误。测试自身可写夹具，主工具不得写文件。
#
# W2 测试底座修正意图（2026-12-02；不放宽断言，只修测试自身的实现缺陷）：
#  1 Write-NewFile 返回真实路径；Contract/Evidence 生成后立刻断言路径存在；Invoke-Case 断言 -Contract/-Evidence 参数非空。
#  2 Get-TreeState 用 git rev-parse --git-path index 解析 linked worktree 的真实 index；NUL/中文/空格路径不做 Trim。
#  3 Invoke-Case -NoJson 仍执行 Then（A7/A7b 的人类摘要断言不再被提前 return 跳过）。
#  4 S0.repo-git 要求 exit 0 且输出精确为 true（不再把字符串 false 强转成 $true）。
#  5 B20 把 writer 路径同时放进 allowedPaths（PROMPT 规定 writer 只能 allowed；用例只测 dirty∩writer 的 WARN）。
#  6 D9 用 deps-gate-default 自己的 Repo（fd9），不再复用指向 fd 的 $src。
#  7 E9 改 class 文件 mtime，并新增 probe 目录缺失的 E9b。
#  8 新增 rename 双路径（status -z 实测为 新路径\0旧路径）黑盒用例 B24/B24b/B24c，以及未知 schema 键拒绝 B25/F13。
#  9 所有 Invoke-Case 调用赋 $null，避免返回对象混入自检 stdout（-Json 自检输出只有 PASS/FAIL/RESULT）。

[CmdletBinding()]
param([string]$Repo = '', [string]$Tool = '', [string]$Output = '')

$ErrorActionPreference = 'Stop'
$script:Utf8 = [System.Text.UTF8Encoding]::new($false)
$script:Checks = [System.Collections.Generic.List[object]]::new()
function Abs([string]$P, [string]$B) { if ([IO.Path]::IsPathRooted($P)) { return [IO.Path]::GetFullPath($P) }; return [IO.Path]::GetFullPath($P, $B) }
function Check([string]$Id, [bool]$Ok, [string]$Detail = '') {
    $d = ($Detail -replace '\s+', ' ').Trim()
    $script:Checks.Add([pscustomobject]@{ Id = $Id; Ok = $Ok; Detail = $d })
    Write-Host ("{0,-4} {1,-32} {2}" -f $(if ($Ok) { 'PASS' } else { 'FAIL' }), $Id, $d)
}
function Skip([string]$Id, [string]$Why) { Write-Host ("SKIP {0,-32} {1}" -f $Id, $Why) }

$cwd = (Get-Location).Path
if (-not $Repo) { $Repo = Split-Path -Parent $PSScriptRoot }
if (-not (Test-Path -LiteralPath $Repo -PathType Container)) { Write-Host "ENV: Repo not found: $Repo"; exit 2 }
$Repo = (Resolve-Path -LiteralPath $Repo).Path
if (-not $Tool) { $Tool = Join-Path $Repo 'tools/workspace-check.ps1' }
$Tool = Abs $Tool $Repo
if (-not $Output) { $Output = Join-Path $Repo ('.scratch/workspace-w2/test-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 6)) }
else { $Output = Abs $Output $Repo }
if (Test-Path -LiteralPath $Output) { Write-Host "REFUSE: Output already exists: $Output"; exit 2 }
New-Item -ItemType Directory -Force -Path $Output | Out-Null
$script:FixtureRoot = Join-Path $Output 'fixtures'
$script:ContractRoot = Join-Path $Output 'contracts'
$script:EvidenceRoot = Join-Path $Output 'evidence'
New-Item -ItemType Directory -Force -Path $script:FixtureRoot, $script:ContractRoot, $script:EvidenceRoot | Out-Null
$script:ToolMissing = -not (Test-Path -LiteralPath $Tool -PathType Leaf)

function Invoke-Process {
    param([string]$FilePath, [string[]]$Arguments, [string]$WorkDir = $cwd, [hashtable]$Environment)
    $psi = [System.Diagnostics.ProcessStartInfo]::new($FilePath)
    $psi.UseShellExecute = $false; $psi.RedirectStandardOutput = $true; $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = $script:Utf8; $psi.StandardErrorEncoding = $script:Utf8; $psi.WorkingDirectory = $WorkDir
    foreach ($a in $Arguments) { [void]$psi.ArgumentList.Add([string]$a) }
    if ($Environment) { foreach ($k in $Environment.Keys) { if ($null -eq $Environment[$k]) { [void]$psi.Environment.Remove($k) } else { $psi.Environment[$k] = [string]$Environment[$k] } } }
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $p = [System.Diagnostics.Process]::Start($psi)
    $o = $p.StandardOutput.ReadToEndAsync(); $e = $p.StandardError.ReadToEndAsync(); $p.WaitForExit(); $sw.Stop()
    [pscustomobject]@{ Exit = $p.ExitCode; Stdout = $o.Result; Stderr = $e.Result; DurationMs = $sw.ElapsedMilliseconds; Missing = $false }
}
function Invoke-Tool {
    param([string[]]$Arguments = @(), [string]$WorkDir = $Repo, [hashtable]$Environment)
    if ($script:ToolMissing) { return [pscustomobject]@{ Exit = -1; Stdout = ''; Stderr = ''; DurationMs = 0; Missing = $true } }
    return Invoke-Process 'pwsh' (@('-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', $Tool) + @($Arguments)) $WorkDir $Environment
}
function Read-Json($Run) {
    if ($Run.Missing) { return $null }
    $s = $Run.Stdout.Trim(); if (-not $s) { return $null }
    try { $null = [System.Text.Json.JsonDocument]::Parse($s); return ($s | ConvertFrom-Json -AsHashtable) } catch { return $null }
}
function Get-Sha([string]$Path) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try { $fs = [System.IO.File]::OpenRead($Path); try { return ([BitConverter]::ToString($sha.ComputeHash($fs))).Replace('-', '').ToLowerInvariant() } finally { $fs.Dispose() } } finally { $sha.Dispose() }
}
function Get-TextSha([string]$Text) {
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try { return ([BitConverter]::ToString($sha.ComputeHash($script:Utf8.GetBytes($Text)))).Replace('-', '').ToLowerInvariant() } finally { $sha.Dispose() }
}
# W2 fix: 用 ProcessStartInfo.ArgumentList + --no-optional-locks 取原始 stdout；
# 不再用 Out-String（它会追加换行，且会把含 NUL 的路径输出弄脏）。
function Invoke-GitText([string]$Root, [string[]]$GitArgs) {
    $run = Invoke-Process 'git' (@('-C', $Root, '--no-optional-locks') + $GitArgs) $Root
    return ($run.Stdout -replace "`r", '')
}
# W2 fix: linked worktree 的 Root/.git 是文件，index 在 git rev-parse --git-path index 指向的位置。
# git 在 -C Root 下输出的相对路径以 Root 为基准；绝对路径直接取。只剥行尾 CR/LF，不 Trim 路径本身。
function Get-GitIndexPath([string]$Root) {
    $raw = Invoke-GitText $Root @('rev-parse', '--git-path', 'index')
    $rel = $raw.TrimEnd([char]13, [char]10)
    if ([string]::IsNullOrWhiteSpace($rel)) { return $null }
    if ([IO.Path]::IsPathRooted($rel)) { return [IO.Path]::GetFullPath($rel) }
    return [IO.Path]::GetFullPath($rel, [IO.Path]::GetFullPath($Root))
}
function Get-TreeState([string]$Root, [switch]$TrackedOnly) {
    $index = Get-GitIndexPath $Root
    $idx = if ($index -and (Test-Path -LiteralPath $index -PathType Leaf)) { Get-Sha $index } else { 'none' }
    $status = Invoke-GitText $Root @('status', '--porcelain=v1', '-z')
    $head = (Invoke-GitText $Root @('rev-parse', 'HEAD')).Trim()
    $rows = [System.Collections.Generic.List[string]]::new()
    if ($TrackedOnly) {
        # W2 fix: -z 已是 NUL 分隔；路径原样保留（中文/空格/NUL 双路径都不 Trim）。
        $tracked = @((Invoke-GitText $Root @('ls-files', '-z')).Split([char]0) | Where-Object { $_ -ne '' })
        foreach ($rel in $tracked) { $p = Join-Path $Root $rel; if (Test-Path -LiteralPath $p -PathType Leaf) { $rows.Add($rel + '=' + (Get-Sha $p)) } }
    } else {
        $rootFull = [IO.Path]::GetFullPath($Root); $gitPrefix = (Join-Path $rootFull '.git') + [IO.Path]::DirectorySeparatorChar
        foreach ($f in (Get-ChildItem -LiteralPath $Root -Recurse -File -Force)) {
            if ($f.FullName.StartsWith($gitPrefix, [StringComparison]::OrdinalIgnoreCase)) { continue }
            $rows.Add(([IO.Path]::GetRelativePath($rootFull, $f.FullName) -replace '\\', '/') + '=' + (Get-Sha $f.FullName))
        }
    }
    $arr = [string[]]$rows.ToArray(); [Array]::Sort($arr, [StringComparer]::Ordinal)
    return (Get-TextSha ((@($head, $idx, (Get-TextSha $status)) + $arr) -join "`n"))
}
function PathEq([string]$A, [string]$B) {
    $na = ([IO.Path]::GetFullPath($A).TrimEnd('\', '/') -replace '\\', '/'); $nb = ([IO.Path]::GetFullPath($B).TrimEnd('\', '/') -replace '\\', '/')
    return [string]::Equals($na, $nb, [StringComparison]::OrdinalIgnoreCase)
}
function Same-Set($A, $B) { return ((@($A) | Sort-Object) -join "`n") -eq ((@($B) | Sort-Object) -join "`n") }
function Invoke-Case {
    param([string]$Id, [string]$Dir, [string[]]$Arguments, [int]$WantExit, [scriptblock]$Then, [string]$WorkDir, [switch]$NoJson, [switch]$TrackedOnly, [hashtable]$Environment)
    if (-not $WorkDir) { $WorkDir = $Dir }
    # W2 fix: 先验证 -Contract/-Evidence 的值真的传进来了（Write-NewFile 曾返回空，GREEN 会假失败）。
    for ($i = 0; $i -lt $Arguments.Count - 1; $i++) {
        if ($Arguments[$i] -in @('-Contract', '-Evidence')) {
            Check "$Id.arg$($Arguments[$i])" (-not [string]::IsNullOrWhiteSpace([string]$Arguments[$i + 1])) "$($Arguments[$i])='$($Arguments[$i + 1])'"
        }
    }
    $before = Get-TreeState $Dir -TrackedOnly:$TrackedOnly
    $run = Invoke-Tool -Arguments $Arguments -WorkDir $WorkDir -Environment $Environment
    $after = Get-TreeState $Dir -TrackedOnly:$TrackedOnly
    if ($run.Missing) {
        Skip "$Id.readonly" 'tool missing; read-only invariant not exercised'
        Check "$Id.exit" $false "MISSING_TOOL: $Tool"
        return $null
    }
    Check "$Id.readonly" ($before -eq $after) $(if ($before -eq $after) { 'unchanged' } else { 'fixture bytes/index/status changed by tool' })
    Check "$Id.exit" ($run.Exit -eq $WantExit) "exit=$($run.Exit) want=$WantExit; stderr=$($run.Stderr.Trim())"
    $j = $null
    if (-not $NoJson) {
        $j = Read-Json $run
        Check "$Id.json" ($null -ne $j) 'stdout is not exactly one JSON object'
    }
    # W2 fix: -NoJson 也要执行 Then；A7/A7b 的断言依赖 $run.Stdout，不能提前 return。
    # JSON 分支保持原保护：解析失败时不拿 $null 去跑字段断言，避免掩盖真正的 json FAIL。
    if ($Then -and ($NoJson -or $j)) { & $Then $Id $j $run }
    return [pscustomobject]@{ Run = $run; Json = $j }
}

# ---------- 夹具 ----------
$script:Gates = @{
    ok      = "`$mains = @('V1', 'V2')`n`$informational = @('V2')`n"
    dup     = "`$mains = @('V1', 'V1')`n`$informational = @()`n"
    info    = "`$mains = @('V1')`n`$informational = @('V2')`n"
    dynamic = "`$mains = Get-Probes`n`$informational = @()`n"
    multi   = "`$a = `$mains = @('V1', 'V2')`n`$informational = @('V2')`n"
    append  = "`$mains = @('V1')`n`$mains += 'V2'`n`$informational = @()`n"
    typed   = "[string[]]`$mains = @('V1', 'V2')`n`$informational = @()`n"
}
function Get-Gate([string]$Kind = 'ok', [string]$LibsDefault = 'y') { return ("param([string]`$Repo = 'x', [string]`$Libs = '$LibsDefault', [switch]`$Quiet)`n" + $script:Gates[$Kind]) }
function Base-Files([string]$GateKind = 'ok', [string]$LibsDefault = 'y') {
    return @{
        'tools/settings-probe/build-v-probes.ps1' = (Get-Gate $GateKind $LibsDefault); 'tools/settings-probe/V1.java' = "class V1 {}`n"
        'tools/settings-probe/V2.java' = "class V2 {}`n"; 'tools/settings-probe/Helper.java' = "class Helper {}`n"
        'src/main/java/Example.java' = "class Example {}`n"; 'docs/README.md' = "# docs`n"
    }
}
function New-Fixture {
    param([string]$Id, [hashtable]$Extra = @{}, [string]$GateKind = 'ok', [string]$LibsDefault = 'y', [string[]]$Omit = @())
    $dir = Join-Path $script:FixtureRoot $Id
    if (Test-Path -LiteralPath $dir) { throw "fixture exists: $dir" }
    New-Item -ItemType Directory -Path $dir | Out-Null
    & git -C $dir init -q --initial-branch=main 2>$null | Out-Null
    $files = Base-Files $GateKind $LibsDefault; foreach ($k in $Extra.Keys) { $files[$k] = $Extra[$k] }
    foreach ($rel in $files.Keys) {
        if ($Omit -contains $rel) { continue }
        $p = Join-Path $dir $rel; New-Item -ItemType Directory -Force -Path (Split-Path -Parent $p) | Out-Null
        [IO.File]::WriteAllText($p, [string]$files[$rel], $script:Utf8)
    }
    & git -C $dir add -A 2>$null | Out-Null
    & git -C $dir -c user.name=W2Test -c user.email=w2@example.invalid commit -q -m init 2>$null | Out-Null
    return $dir
}
function Add-Untracked([string]$Dir, [string]$Rel, [string]$Text = '') { $p = Join-Path $Dir $Rel; New-Item -ItemType Directory -Force -Path (Split-Path -Parent $p) | Out-Null; [IO.File]::WriteAllText($p, $Text, $script:Utf8) }
function Set-Text([string]$Dir, [string]$Rel, [string]$Text) { [IO.File]::WriteAllText((Join-Path $Dir $Rel), $Text, $script:Utf8) }
function Get-Head([string]$Dir) { return ((& git -C $Dir rev-parse HEAD 2>$null) | Out-String).Trim() }
function Get-Branch([string]$Dir) { return ((& git -C $Dir symbolic-ref --short HEAD 2>$null) | Out-String).Trim() }
# W2 fix: 必须返回真实路径；否则 New-Contract/New-Evidence 返回空，GREEN 时 -Contract/-Evidence 收到空串。
function Write-NewFile([string]$Path, [string]$Text) {
    if (Test-Path -LiteralPath $Path) { throw "file exists: $Path" }
    $parent = Split-Path -Parent $Path
    if (-not (Test-Path -LiteralPath $parent -PathType Container)) { throw "parent missing: $parent" }
    [IO.File]::WriteAllText($Path, $Text, $script:Utf8)
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "write failed: $Path" }
    return $Path
}
function Assert-GeneratedPath([string]$Kind, [string]$Id, [string]$Path) {
    Check "gen.$Kind.$Id" ((-not [string]::IsNullOrWhiteSpace($Path)) -and (Test-Path -LiteralPath $Path -PathType Leaf)) "$Kind path='$Path'"
}
function New-Contract([string]$Id, $Object) {
    $r = Write-NewFile (Join-Path $script:ContractRoot "$Id.json") ($Object | ConvertTo-Json -Depth 10)
    Assert-GeneratedPath 'contract' $Id $r
    return $r
}
function New-RawContract([string]$Id, [string]$Text) {
    $r = Write-NewFile (Join-Path $script:ContractRoot "$Id.json") $Text
    Assert-GeneratedPath 'contract' $Id $r
    return $r
}
function Base-Contract([string]$Dir) { return [ordered]@{ schema = 1; expectedBranch = (Get-Branch $Dir); expectedHead = (Get-Head $Dir); allowedPaths = @('tools/workspace-check.ps1'); declaredDirty = @(); writers = @() } }
function Get-ScopeFiles([string]$Dir, [string[]]$Scope) {
    # W2 fix: -z 输出按 NUL 切分；路径原样使用，不 Trim（中文/空格合法）。
    $raw = Invoke-GitText $Dir (@('ls-files', '-z', '--') + @($Scope))
    $map = [ordered]@{}
    foreach ($rel in @($raw.Split([char]0) | Where-Object { $_ -ne '' })) { $map[$rel] = Get-Sha (Join-Path $Dir $rel) }
    return $map
}
function New-Evidence([string]$Id, [string]$Dir, [string[]]$Scope, [hashtable]$Override = @{}) {
    $obj = [ordered]@{ schema = 1; root = [IO.Path]::GetFullPath($Dir); head = (Get-Head $Dir); command = 'offline example; not executed'; exit = 0
        inputs = [ordered]@{ algorithm = 'sha256-files-v1'; scope = $Scope; files = (Get-ScopeFiles $Dir $Scope) } }
    foreach ($k in $Override.Keys) { if ($k -eq 'files') { $obj.inputs.files = $Override[$k] } elseif ($k -eq 'inputs') { $obj.inputs = $Override[$k] } else { $obj[$k] = $Override[$k] } }
    $r = Write-NewFile (Join-Path $script:EvidenceRoot "$Id.json") ($obj | ConvertTo-Json -Depth 10)
    Assert-GeneratedPath 'evidence' $Id $r
    return $r
}
function New-FakeJdk([string]$Name, [string]$Version, [switch]$NoRelease) {
    $d = Join-Path $Output "deps/$Name"; New-Item -ItemType Directory -Force -Path (Join-Path $d 'bin') | Out-Null
    [IO.File]::WriteAllBytes((Join-Path $d 'bin/javac'), [byte[]]@())
    if (-not $NoRelease) { [IO.File]::WriteAllText((Join-Path $d 'release'), "JAVA_VERSION=`"$Version`"`n", $script:Utf8) }
    return $d
}
function New-FakeLibs([string]$Name, [switch]$Empty) {
    $d = Join-Path $Output "deps/$Name"; New-Item -ItemType Directory -Force -Path $d | Out-Null
    if (-not $Empty) { [IO.File]::WriteAllBytes((Join-Path $d 'platform.jar'), [byte[]](1, 2, 3)) }
    return $d
}

Write-Host "== W2 test-workspace-check self-test =="
Write-Host "repo=$Repo tool=$Tool output=$Output"
# W2 fix: 精确要求 exit 0 且 stdout 为 true；[bool]'false' 会得到 $true，不能用强制转换。
$repoProbe = Invoke-Process 'git' @('-C', $Repo, 'rev-parse', '--is-inside-work-tree') $Repo
$repoProbeOut = $repoProbe.Stdout.TrimEnd([char]13, [char]10)
Check 'S0.repo-git' ($repoProbe.Exit -eq 0 -and $repoProbeOut -ceq 'true') "exit=$($repoProbe.Exit) out='$repoProbeOut'"
Check 'S0.tool-present' (-not $script:ToolMissing) "MISSING_TOOL: $Tool (expected RED before implementation)"

# ---------- A. 基本 API / observe ----------
$fa = New-Fixture 'basic'; $h = Get-Head $fa
$null = Invoke-Case A1 $fa @('-Json') 0 {
    param($id, $j)
    Check "$id.root" (PathEq $j.root $fa) "root=$($j.root)"; Check "$id.head" ($j.head -eq $h) "head=$($j.head)"
    Check "$id.branch" ($j.branch -eq 'main') "branch=$($j.branch)"; Check "$id.mode" ($j.mode -eq 'observe') "mode=$($j.mode)"
    Check "$id.type" ($j.type -eq 'observe') "type=$($j.type)"; Check "$id.schema" ($j.schema -eq 1) "schema=$($j.schema)"
    Check "$id.remote" ($j.remote.checked -eq $false -and $j.remote.sync -eq 'unknown') "remote=$($j.remote | ConvertTo-Json -Compress)"
    Check "$id.concurrency" ($j.concurrency -eq 'not_locked') "concurrency=$($j.concurrency)"
    Check "$id.evidence" ($j.evidence -eq 'not_checked' -or $j.evidence.state -eq 'not_checked') "evidence=$($j.evidence | ConvertTo-Json -Compress)"
    Check "$id.no-gatePassed" ($j.Keys -notcontains 'gatePassed') 'gatePassed must not exist'
} -WorkDir (Join-Path $fa 'src/main/java')
$fb2 = New-Fixture 'explicit'
$null = Invoke-Case A2 $fb2 @('-Repo', $fb2, '-Json') 0 { param($id, $j) Check "$id.root" (PathEq $j.root $fb2) "root=$($j.root)" } -WorkDir $Output
$null = Invoke-Case A2b $fb2 @('-Repo', (Join-Path $fb2 'src'), '-Json') 0 { param($id, $j) Check "$id.root" (PathEq $j.root $fb2) "root=$($j.root)" } -WorkDir $Output
$fb3 = New-Fixture 'invalid-repo'
$null = Invoke-Case A3 $fb3 @('-Repo', (Join-Path $fb3 'missing-subdir'), '-Json') 2
$fb4 = New-Fixture 'repo-file'
$null = Invoke-Case A4 $fb4 @('-Repo', (Join-Path $fb4 'docs/README.md'), '-Json') 2
$plain = Join-Path $Output 'plain-dir'; New-Item -ItemType Directory -Force -Path $plain | Out-Null
# W2 fix: 该夹具位于任务树的 .scratch 内，Git 默认会向上解析到任务根（PROMPT 允许子目录解析 toplevel）。
# 用 GIT_CEILING_DIRECTORIES 让 Git 在 Output 处停止，才真正测到「不在任何工作树里的普通目录」。
$null = Invoke-Case A5 $plain @('-Repo', $plain, '-Json') 2 -Environment @{ GIT_CEILING_DIRECTORIES = $Output }
$fb6 = New-Fixture '中文 目录-带 空格'
$null = Invoke-Case A6 $fb6 @('-Repo', $fb6, '-Json') 0 { param($id, $j) Check "$id.root" (PathEq $j.root $fb6) "root=$($j.root)" } -WorkDir $Output
$fb7 = New-Fixture 'human'
# W2 review fix: 人类摘要不只数行数，固定关键字段与 RESULT，防止字段被删仍绿。
$null = Invoke-Case A7 $fb7 @() 0 {
    param($id, $j, $r)
    $lines = @($r.Stdout -split "\r?\n" | Where-Object { $_.Trim() -ne '' }).Count
    Check "$id.summary-lines" ($lines -ge 1 -and $lines -le 20) "lines=$lines"
    foreach ($pat in @('root: ', 'head: ', 'branch: ', 'type: observe', 'evidence: ', 'remote: checked=false sync=unknown', 'concurrency: not_locked', 'RESULT: PASS')) {
        # W2 review round2: Detail 改为中性匹配值；条件不变，PASS 行不再出现误导性的 missing。
        Check "$id.field:$pat" ($r.Stdout -match [regex]::Escape($pat)) "pattern='$pat'"
    }
} -NoJson
$fb7b = New-Fixture 'human-many-docs'; 1..15 | ForEach-Object { Add-Untracked $fb7b "docs/note-$_.md" "# note $_`n" }
# W2 review fix: 15 个未跟踪文档只显示 8 个，必须明确截断总数 +7，而不是静默吞掉。
$null = Invoke-Case A7b-human $fb7b @('-Repo', $fb7b) 0 {
    param($id, $j, $r)
    Check "$id.json-hint" ($r.Stdout -match '-Json') 'human summary must point to -Json for the full list'
    Check "$id.truncated" ($r.Stdout -match 'untracked docs:' -and $r.Stdout -match '\(\+7 more\)') 'must show 8 of 15 and the remaining count'
 } -NoJson -WorkDir $Output
$null = Invoke-Case A7b-json $fb7b @('-Repo', $fb7b, '-Json') 0 {
    param($id, $j, $r) $n = @(1..15 | Where-Object { $r.Stdout -match "docs/note-$_\.md" }).Count; Check "$id.all-untracked" ($n -eq 15) "matched=$n"
} -WorkDir $Output
$null = Invoke-Case A8 $fb7 @('-Repo', $fb7, '-Type', 'bogus', '-Json') 2 { param($id, $j) Check "$id.exitfield" ($j.exit -eq 2) "json.exit=$($j.exit)" }
# W2 review fix: 未知命名参数必须走 args.unknown -> exit2 且 stdout 仍是单个 JSON（不是 PowerShell 绑定错误文本）。
$null = Invoke-Case A9 $fb7 @('-Repo', $fb7, '-Bogus', '-Json') 2 {
    param($id, $j) Check "$id.finding" (@($j.findings | Where-Object { $_.id -eq 'args.unknown' }).Count -eq 1) 'expected exactly one args.unknown finding'
}

# ---------- B. 严格契约 ----------
$fb = New-Fixture 'contract-clean'
$null = Invoke-Case B1 $fb @('-Repo', $fb, '-Contract', (New-Contract 'b1' (Base-Contract $fb)), '-Json') 0 { param($id, $j) Check "$id.mode" ($j.mode -eq 'strict') "mode=$($j.mode)" }
$c = Base-Contract $fb; $c.expectedBranch = 'other'; $null = Invoke-Case B2 $fb @('-Repo', $fb, '-Contract', (New-Contract 'b2' $c), '-Json') 1
$c = Base-Contract $fb; $c.expectedHead = ('0' * 40); $null = Invoke-Case B3 $fb @('-Repo', $fb, '-Contract', (New-Contract 'b3' $c), '-Json') 1
$fb4 = New-Fixture 'declared-dirty'; Set-Text $fb4 'docs/README.md' '# changed'
$c = Base-Contract $fb4; $c.declaredDirty = @('docs/README.md')
$null = Invoke-Case B4 $fb4 @('-Repo', $fb4, '-Contract', (New-Contract 'b4' $c), '-Json') 0 { param($id, $j) Check "$id.warn" ($j.counts.warn -ge 1) "warn=$($j.counts.warn)" }
$fb5 = New-Fixture 'undeclared-dirty'; Set-Text $fb5 'docs/README.md' '# changed'
$null = Invoke-Case B5 $fb5 @('-Repo', $fb5, '-Contract', (New-Contract 'b5' (Base-Contract $fb5)), '-Json') 1
$fb6 = New-Fixture 'untracked-doc'; Add-Untracked $fb6 'docs/new.md' '# new'
$null = Invoke-Case B6 $fb6 @('-Repo', $fb6, '-Contract', (New-Contract 'b6' (Base-Contract $fb6)), '-Json') 0 { param($id, $j, $r) Check "$id.warn-names-file" ($j.counts.warn -ge 1 -and $r.Stdout -match 'docs/new\.md') "warn=$($j.counts.warn)" }
$fb7 = New-Fixture 'untracked-src'; Add-Untracked $fb7 'src/main/java/New.java' 'class New {}'
$null = Invoke-Case B7 $fb7 @('-Repo', $fb7, '-Contract', (New-Contract 'b7' (Base-Contract $fb7)), '-Json') 1
$fb7b = New-Fixture 'untracked-src-allowed'; Add-Untracked $fb7b 'src/main/java/New.java' 'class New {}'
$c = Base-Contract $fb7b; $c.allowedPaths = @('src/main/java/New.java')
$null = Invoke-Case B7b $fb7b @('-Repo', $fb7b, '-Contract', (New-Contract 'b7b' $c), '-Json') 0
function Contract-Variant([string]$Id, [scriptblock]$Mutate) { $x = Base-Contract $fb; & $Mutate $x; return (New-RawContract $Id ($x | ConvertTo-Json -Depth 10)) }
$invalid = [ordered]@{
    B8 = (New-RawContract 'b8' '{bad json')
    B9 = (Contract-Variant 'b9' { param($x) $x.allowedPaths = 'tools/x' }); B10 = (Contract-Variant 'b10' { param($x) $x.schema = 2 })
    B11 = (Contract-Variant 'b11' { param($x) $x.allowedPaths = @('') }); B15 = (Contract-Variant 'b15' { param($x) $x.allowedPaths = @('../outside') })
    B16 = (Contract-Variant 'b16' { param($x) $x.allowedPaths = @('.git/config') }); B13 = (Contract-Variant 'b13' { param($x) $x.writers = @(@{name='w';paths=@('tools')}) })
    B14 = (Contract-Variant 'b14' { param($x) $x.writers = @(@{name='w';paths=@('tools/*.ps1')}) })
    B12 = (Contract-Variant 'b12' { param($x) $x.writers = @(@{name='a';paths=@('tools/X.ps1')}, @{name='b';paths=@('TOOLS/x.ps1')}) })
    B22 = (Contract-Variant 'b22' { param($x) $x.writers = @(@{name='w';paths=@('tools/a.ps1')}, @{name='W';paths=@('tools/b.ps1')}) })
    B25 = (Contract-Variant 'b25' { param($x) $x['unexpectedField'] = 'x' })
}
foreach ($id in $invalid.Keys) { $null = Invoke-Case $id $fb @('-Repo', $fb, '-Contract', $invalid[$id], '-Json') 2 }
# W2 review fix: 路径魔法 / Windows ADS / 尾点尾空格 / 驱动相对都必须 exit2，不能被当成可分析相对路径。
$c = Base-Contract $fb; $c.allowedPaths = @('tools/x:y.ps1'); $null = Invoke-Case B27 $fb @('-Repo', $fb, '-Contract', (New-Contract 'b27' $c), '-Json') 2
$c = Base-Contract $fb; $c.allowedPaths = @('docs/README.md.'); $null = Invoke-Case B27b $fb @('-Repo', $fb, '-Contract', (New-Contract 'b27b' $c), '-Json') 2
$c = Base-Contract $fb; $c.allowedPaths = @('docs/README.md '); $null = Invoke-Case B27c $fb @('-Repo', $fb, '-Contract', (New-Contract 'b27c' $c), '-Json') 2
$c = Base-Contract $fb; $c.declaredDirty = @('C:docs/README.md'); $null = Invoke-Case B27d $fb @('-Repo', $fb, '-Contract', (New-Contract 'b27d' $c), '-Json') 2
# W2 review fix: writer 在 allowedPaths 之外必须精确 exit1 且带 contract.writer-not-allowed。
$fbw = New-Fixture 'writer-not-allowed'
$c = Base-Contract $fbw; $c.writers = @(@{name='w';paths=@('tools/other.ps1')})
$null = Invoke-Case B26 $fbw @('-Repo', $fbw, '-Contract', (New-Contract 'b26' $c), '-Json') 1 {
    param($id, $j) Check "$id.finding" (@($j.findings | Where-Object { $_.id -eq 'contract.writer-not-allowed' }).Count -eq 1) 'expected exactly one writer-not-allowed finding'
}
# W2 review fix: declaredDirty 目录前缀必须检查「实际路径被声明前缀覆盖」，tracked 与 untracked 都不能虚假 declared-missing。
$fb30 = New-Fixture 'declared-dir-tracked'; Set-Text $fb30 'docs/README.md' '# changed'
$c = Base-Contract $fb30; $c.declaredDirty = @('docs')
$null = Invoke-Case B30 $fb30 @('-Repo', $fb30, '-Contract', (New-Contract 'b30' $c), '-Json') 0 {
    param($id, $j) Check "$id.no-missing-warn" (@($j.findings | Where-Object { $_.id -eq 'contract.declared-missing' }).Count -eq 0) 'directory declaration must not report declared-missing'
}
$fb31 = New-Fixture 'declared-dir-untracked'; Add-Untracked $fb31 'src/main/java/New.java' 'class New {}'
$c = Base-Contract $fb31; $c.declaredDirty = @('src/main/java')
$null = Invoke-Case B31 $fb31 @('-Repo', $fb31, '-Contract', (New-Contract 'b31' $c), '-Json') 0 {
    param($id, $j) Check "$id.no-missing-warn" (@($j.findings | Where-Object { $_.id -eq 'contract.declared-missing' }).Count -eq 0) 'untracked directory declaration must not report declared-missing'
}
# W2 review fix: Contract 也要有 2 MiB 上限，防止异常输入被整文件读入。
$bigContract = Join-Path $script:ContractRoot 'b29.json'
$null = Write-NewFile $bigContract (' ' * 2097153)
$null = Invoke-Case B29 $fb @('-Repo', $fb, '-Contract', $bigContract, '-Json') 2
$fb17 = New-Fixture 'allowed-dir'; Add-Untracked $fb17 'src/gen/New.java' 'class New {}'
$c = Base-Contract $fb17; $c.allowedPaths = @('src/gen'); $null = Invoke-Case B17 $fb17 @('-Repo', $fb17, '-Contract', (New-Contract 'b17' $c), '-Json') 0
$fb18 = New-Fixture 'allowed-boundary'; Add-Untracked $fb18 'src/generated/X.java' 'class X {}'
$c = Base-Contract $fb18; $c.allowedPaths = @('src/gen'); $null = Invoke-Case B18 $fb18 @('-Repo', $fb18, '-Contract', (New-Contract 'b18' $c), '-Json') 1
$fb19 = New-Fixture 'writer-new-file'
$c = Base-Contract $fb19; $c.writers = @(@{name='w';paths=@('tools/workspace-check.ps1')}); $null = Invoke-Case B19 $fb19 @('-Repo', $fb19, '-Contract', (New-Contract 'b19' $c), '-Json') 0
$fb20 = New-Fixture 'writer-dirty-overlap'; Set-Text $fb20 'tools/settings-probe/V1.java' 'class V1 { /* changed */ }'
$c = Base-Contract $fb20
$c.declaredDirty = @('tools/settings-probe/V1.java')
# W2 fix: PROMPT 规定 writer 只能在 allowedPaths 内；把同一路径放进 allowed，才能合法测「dirty∩writer -> WARN」。
$c.allowedPaths = @('tools/workspace-check.ps1', 'tools/settings-probe/V1.java')
$c.writers = @(@{name='w';paths=@('tools/settings-probe/V1.java')})
$null = Invoke-Case B20 $fb20 @('-Repo', $fb20, '-Contract', (New-Contract 'b20' $c), '-Json') 0 { param($id, $j) Check "$id.warn" ($j.counts.warn -ge 1) "warn=$($j.counts.warn)" }
$null = Invoke-Case B21 $fb @('-Repo', $fb, '-Contract', (Join-Path $script:ContractRoot 'does-not-exist.json'), '-Json') 2
$target = Join-Path $Output 'junction-target'; New-Item -ItemType Directory -Force -Path $target | Out-Null
try {
    New-Item -ItemType Junction -Path (Join-Path $fb 'junction-link') -Target $target -ErrorAction Stop | Out-Null
    $c = Base-Contract $fb; $c.allowedPaths = @('junction-link'); $null = Invoke-Case B23 $fb @('-Repo', $fb, '-Contract', (New-Contract 'b23' $c), '-Json') 2
} catch { Skip 'B23' "cannot create junction: $($_.Exception.Message)" }

# W2 fix: rename 在 status --porcelain=v1 -z 里的两个路径顺序是 新路径\0旧路径（git 2.54 实测），必须两段都处理。
$fbr = New-Fixture 'rename-double-path'
& git -C $fbr mv 'docs/README.md' 'docs/RENAMED.md' 2>$null | Out-Null
$c = Base-Contract $fbr
$c.declaredDirty = @('docs/README.md', 'docs/RENAMED.md')
$null = Invoke-Case B24 $fbr @('-Repo', $fbr, '-Contract', (New-Contract 'b24' $c), '-Json') 0
$c = Base-Contract $fbr
# 只声明新路径：旧路径是 NUL 第二段，未声明必须让 strict 失败（证明没漏掉第二段）。
$c.declaredDirty = @('docs/RENAMED.md')
$null = Invoke-Case B24b $fbr @('-Repo', $fbr, '-Contract', (New-Contract 'b24b' $c), '-Json') 1
$c = Base-Contract $fbr
# 只声明旧路径：新路径是 NUL 第一段，未声明同样必须失败（证明第一段也没被跳过）。
$c.declaredDirty = @('docs/README.md')
$null = Invoke-Case B24c $fbr @('-Repo', $fbr, '-Contract', (New-Contract 'b24c' $c), '-Json') 1

# ---------- C. 运行物只统计 ----------
$fc = New-Fixture 'runtime-artifacts'
Add-Untracked $fc '.scratch/run.bin' 'x'; Add-Untracked $fc 'build/v2-probe/classes/X.class' 'x'; Add-Untracked $fc 'dist/local.jar' 'x'; Add-Untracked $fc '.claude/tmp' 'x'
# W2 review fix: 运行物必须精确计数 4，且不能出现在 findings 里（只统计、不哈希、不点名成生产文件）。
$null = Invoke-Case C1 $fc @('-Repo', $fc, '-Json') 0 {
    param($id, $j)
    Check "$id.clean" ($j.counts.fail -eq 0) "fail=$($j.counts.fail)"
    Check "$id.runtime-count" ($j.counts.runtime -eq 4) "runtime=$($j.counts.runtime)"
    Check "$id.no-runtime-findings" (@($j.findings | Where-Object { $_.message -match '\.scratch/run\.bin|build/v2-probe/classes/X\.class|dist/local\.jar|\.claude/tmp' }).Count -eq 0) 'runtime artifacts must not leak into findings'
}

# ---------- D. 依赖 ----------
$fd = New-Fixture 'deps'
$jdk21 = New-FakeJdk 'jdk21' '21.0.1'; $jdk17 = New-FakeJdk 'jdk17' '17.0.9'; $jdkNoRel = New-FakeJdk 'jdk-norel' '21' -NoRelease
$libs = New-FakeLibs 'libs'; $libsEmpty = New-FakeLibs 'libs-empty' -Empty
$null = Invoke-Case D1 $fd @('-Repo', $fd, '-Type', 'docs', '-Json') 0
$null = Invoke-Case D2 $fd @('-Repo', $fd, '-Type', 'tooling', '-Json') 0
$src = @('-Repo', $fd, '-Type', 'source', '-Json')
$depCases = @(
    @{ id = 'D3'; args = @('-Javac', (Join-Path $fd 'no-javac'), '-Libs', $libs); code = 1 }
    @{ id = 'D4'; args = @('-Javac', (Join-Path $jdk17 'bin/javac'), '-Libs', $libs); code = 1 }
    @{ id = 'D5'; args = @('-Javac', (Join-Path $jdkNoRel 'bin/javac'), '-Libs', $libs); code = 1 }
    @{ id = 'D6'; args = @('-Javac', (Join-Path $jdk21 'bin/javac'), '-Libs', $libs); code = 0 }
    @{ id = 'D7'; args = @('-Javac', (Join-Path $jdk21 'bin/javac'), '-Libs', $libsEmpty); code = 1 }
)
foreach ($d in $depCases) { $null = Invoke-Case $d.id $fd ($src + $d.args) $d.code }
$null = Invoke-Case D8 $fd ($src + @('-Javac', (Join-Path $jdk21 'bin/javac'))) 0 -Environment @{ NEOVIDE_IDEA_LIBS = $libs }
$fd9 = New-Fixture 'deps-gate-default' -LibsDefault $libs
# W2 fix: 必须用 fd9 自己的 Repo；原来的 $src 指向 fd，测不到 gate param 默认 Libs。
$src9 = @('-Repo', $fd9, '-Type', 'source', '-Json')
$null = Invoke-Case D9 $fd9 ($src9 + @('-Javac', (Join-Path $jdk21 'bin/javac'))) 0 { param($id, $j) Check "$id.root" (PathEq $j.root $fd9) "root=$($j.root)" } -Environment @{ NEOVIDE_IDEA_LIBS = $null }
$pkg = @('-Repo', $fd, '-Type', 'packaging', '-Json', '-Javac', (Join-Path $jdk21 'bin/javac'), '-Libs', $libs)
$null = Invoke-Case D10 $fd $pkg 1
$emptyJar = Join-Path $Output 'deps/empty-base.jar'; [IO.File]::WriteAllBytes($emptyJar, [byte[]]@()); $null = Invoke-Case D11 $fd ($pkg + @('-BaseJar', $emptyJar)) 1
$goodJar = Join-Path $Output 'deps/base.jar'; [IO.File]::WriteAllBytes($goodJar, [byte[]](1, 2, 3)); $null = Invoke-Case D12 $fd ($pkg + @('-BaseJar', $goodJar)) 0
$null = Invoke-Case D13 $fd @('-Repo', $fd, '-Type', 'packaging', '-Json', '-Javac', (Join-Path $fd 'no-javac'), '-Libs', $libs, '-BaseJar', $goodJar) 1
$null = Invoke-Case D14 $fd @('-Repo', $fd, '-Type', 'behavior', '-Json', '-Javac', (Join-Path $jdk21 'bin/javac'), '-Libs', $libs) 0
$null = Invoke-Case D15 $fd @('-Repo', $fd, '-Type', 'refactor', '-Json', '-Javac', (Join-Path $jdk21 'bin/javac'), '-Libs', $libs) 0
# W2 review fix: gate 参数名大小写不敏感；$libs 必须和 $Libs 一样能提供默认值。
$fd16 = New-Fixture 'deps-gate-libs-lower' -Extra @{ 'tools/settings-probe/build-v-probes.ps1' = ("param([string]`$Repo = 'x', [string]`$libs = '$libs')`n" + $script:Gates['ok']) }
$null = Invoke-Case D16 $fd16 @('-Repo', $fd16, '-Type', 'source', '-Json', '-Javac', (Join-Path $jdk21 'bin/javac')) 0 {
    param($id, $j) Check "$id.libs" ($j.dependencies.libs.state -eq 'ok') "libs=$($j.dependencies.libs.state)"
} -Environment @{ NEOVIDE_IDEA_LIBS = $null }

# ---------- E. 注册数 / AST 常量 ----------
function Count-Checks([string]$Id, $J) {
    Check "$Id.registered" ($J.counts.registered -eq 2) "registered=$($J.counts.registered)"
    Check "$Id.vFiles" ($J.counts.vFiles -eq 2) "vFiles=$($J.counts.vFiles)"
    Check "$Id.javaFiles" ($J.counts.javaFiles -eq 3) "javaFiles=$($J.counts.javaFiles)"
}
$fe1 = New-Fixture 'gate-ok'
$null = Invoke-Case E1 $fe1 @('-Repo', $fe1, '-Type', 'tooling', '-Json') 0 { param($id, $j) Count-Checks $id $j; Check "$id.cache-warn" ($j.counts.warn -ge 1) "warn=$($j.counts.warn)" }
$fe2 = New-Fixture 'gate-dup' -GateKind 'dup'; $null = Invoke-Case E2 $fe2 @('-Repo', $fe2, '-Type', 'tooling', '-Json') 1
$fe3 = New-Fixture 'gate-info' -GateKind 'info'; $null = Invoke-Case E3 $fe3 @('-Repo', $fe3, '-Type', 'tooling', '-Json') 1
$fe4 = New-Fixture 'gate-dynamic' -GateKind 'dynamic'; $null = Invoke-Case E4 $fe4 @('-Repo', $fe4, '-Type', 'tooling', '-Json') 1
$fe5 = New-Fixture 'gate-multi' -GateKind 'multi'; $null = Invoke-Case E5 $fe5 @('-Repo', $fe5, '-Type', 'tooling', '-Json') 1
$fe6 = New-Fixture 'gate-append' -GateKind 'append'; $null = Invoke-Case E6 $fe6 @('-Repo', $fe6, '-Type', 'tooling', '-Json') 1
$fe7 = New-Fixture 'gate-missing' -Omit @('tools/settings-probe/build-v-probes.ps1'); $null = Invoke-Case E7 $fe7 @('-Repo', $fe7, '-Type', 'tooling', '-Json') 1
$fe8 = New-Fixture 'gate-typed' -GateKind 'typed'; $null = Invoke-Case E8 $fe8 @('-Repo', $fe8, '-Type', 'tooling', '-Json') 0 { param($id, $j) Count-Checks $id $j }
$fe9 = New-Fixture 'gate-stale-cache'
$classes9 = Join-Path $fe9 'build/v2-probe/classes'; $probe9 = Join-Path $fe9 'build/v2-probe/probe'
New-Item -ItemType Directory -Force -Path $classes9, $probe9 | Out-Null
$class9 = Join-Path $classes9 'X.class'
[IO.File]::WriteAllText($class9, 'x', $script:Utf8)
# W2 review fix: 改 class 文件 mtime（不是目录 mtime），证明「缓存比源码旧」判据看的是文件。
[IO.File]::SetLastWriteTimeUtc($class9, [datetime]'2000-01-01')
# W2 review fix: probe 目录也放一个 class，确保 stale 不是被「probe 目录缺失」的另一条 WARN 掩盖。
[IO.File]::WriteAllText((Join-Path $probe9 'Y.class'), 'y', $script:Utf8)
$null = Invoke-Case E9 $fe9 @('-Repo', $fe9, '-Type', 'tooling', '-Json') 0 {
    param($id, $j)
    Check "$id.cache-stale" (@($j.findings | Where-Object { $_.id -eq 'cache.stale' }).Count -eq 1) 'expected exactly one cache.stale finding'
    Check "$id.no-cache-missing" (@($j.findings | Where-Object { $_.id -eq 'cache.missing' }).Count -eq 0) 'probe dir exists with class; must not report cache.missing'
}
$fe9b = New-Fixture 'gate-missing-probe'
$classes9b = Join-Path $fe9b 'build/v2-probe/classes'
New-Item -ItemType Directory -Force -Path $classes9b | Out-Null
[IO.File]::WriteAllText((Join-Path $classes9b 'X.class'), 'x', $script:Utf8)
# W2 review fix: 覆盖 probe 目录缺失（缓存不完整）也必须 WARN，且 finding id 精确为 cache.missing。
$null = Invoke-Case E9b $fe9b @('-Repo', $fe9b, '-Type', 'tooling', '-Json') 0 {
    param($id, $j)
    Check "$id.cache-missing" (@($j.findings | Where-Object { $_.id -eq 'cache.missing' }).Count -eq 1) 'expected exactly one cache.missing finding'
    Check "$id.no-cache-stale" (@($j.findings | Where-Object { $_.id -eq 'cache.stale' }).Count -eq 0) 'incomplete cache must not be reported as stale'
}

# ---------- E2. AST 变量名 / 动态重绑定（W2 review fix） ----------
function New-CustomGate([string]$Id, [string]$GateText) {
    $d = New-Fixture $Id
    Set-Text $d 'tools/settings-probe/build-v-probes.ps1' $GateText
    return $d
}
$multiGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @(",
        "    'V1',  # first",
        "    # a comment line",
        "    'V2'",
        ")",
        "`$informational = @('V2')",
        ''
    ) -join "`n")
$fe10 = New-CustomGate 'gate-multiline' $multiGate
$null = Invoke-Case E10 $fe10 @('-Repo', $fe10, '-Type', 'tooling', '-Json') 0 { param($id, $j) Count-Checks $id $j }
$upperGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$MAINS = @('V1', 'V2')",
        "`$INFORMATIONAL = @('V2')",
        ''
    ) -join "`n")
$fe11 = New-CustomGate 'gate-uppercase' $upperGate
$null = Invoke-Case E11 $fe11 @('-Repo', $fe11, '-Type', 'tooling', '-Json') 0 { param($id, $j) Count-Checks $id $j }
$scopedGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$script:mains = @('V9')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe12 = New-CustomGate 'gate-scoped' $scopedGate
$null = Invoke-Case E12 $fe12 @('-Repo', $fe12, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'scoped rebound must FAIL gate.ast' }
$indexGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$mains[0] = 'V3'",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe13 = New-CustomGate 'gate-index-write' $indexGate
$null = Invoke-Case E13 $fe13 @('-Repo', $fe13, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'index write must FAIL gate.ast' }
$memberGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$mains.Count = 1",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe13b = New-CustomGate 'gate-member-write' $memberGate
$null = Invoke-Case E13b $fe13b @('-Repo', $fe13b, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'member write must FAIL gate.ast' }
$funcGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "function f { `$mains = @('V1', 'V2') }",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe14 = New-CustomGate 'gate-function-local' $funcGate
$null = Invoke-Case E14 $fe14 @('-Repo', $fe14, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'function-local assignment must FAIL gate.ast' }
$setVarGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "Set-Variable -Name mains -Value @('V9')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe15 = New-CustomGate 'gate-set-variable' $setVarGate
$null = Invoke-Case E15 $fe15 @('-Repo', $fe15, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'Set-Variable must FAIL gate.ast' }
$newVarGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "New-Variable -Name mains -Value @('V9')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe15b = New-CustomGate 'gate-new-variable' $newVarGate
$null = Invoke-Case E15b $fe15b @('-Repo', $fe15b, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'New-Variable must FAIL gate.ast' }
# W2 review round2: -Name 是计算出来的变量名时，不能因为命令名本身是字符串常量就当作已解析 Name。
$computedVarGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$n = 'mains'",
        "Set-Variable -Name `$n -Value @('V9')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe15c = New-CustomGate 'gate-set-variable-computed' $computedVarGate
$null = Invoke-Case E15c $fe15c @('-Repo', $fe15c, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'computed Set-Variable name must FAIL gate.ast' }
# W2 review round2: 变量写入类命令的默认别名同样保守拒绝，不按别名去求值目标。
$svAliasGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "sv -Name mains -Value @('V9')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe23 = New-CustomGate 'gate-sv-alias' $svAliasGate
$null = Invoke-Case E23 $fe23 @('-Repo', $fe23, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'sv alias must FAIL gate.ast' }
# W2 review round2: Set-Item 可以写 variable: 驱动器；无法安全分析时一律保守拒绝。
$setItemGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "Set-Item -Path variable:\mains -Value @('V9')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe24 = New-CustomGate 'gate-set-item-variable' $setItemGate
$null = Invoke-Case E24 $fe24 @('-Repo', $fe24, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'Set-Item variable: must FAIL gate.ast' }
# W2 review round2: New/Remove/Clear-Item 只在显式 variable: 路径时拒绝（真实 gate 的正常 New-Item 不受影响）。
$newItemVarGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "New-Item -Path variable:\mains -Value @('V9') -Force",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe24b = New-CustomGate 'gate-new-item-variable' $newItemVarGate
$null = Invoke-Case E24b $fe24b @('-Repo', $fe24b, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'New-Item variable: must FAIL gate.ast' }
$foreachGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "foreach (`$mains in @('V9')) { }",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe16 = New-CustomGate 'gate-foreach-bind' $foreachGate
$null = Invoke-Case E16 $fe16 @('-Repo', $fe16, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'foreach binding must FAIL gate.ast' }
$emptyGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @()",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe17 = New-CustomGate 'gate-empty-mains' $emptyGate
$null = Invoke-Case E17 $fe17 @('-Repo', $fe17, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'empty mains must FAIL gate.ast' }
$methodGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$mains.Add('V3')",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe18 = New-CustomGate 'gate-method-mutate' $methodGate
$null = Invoke-Case E18 $fe18 @('-Repo', $fe18, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'method mutation must FAIL gate.ast' }
$incGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$mains++",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe19 = New-CustomGate 'gate-increment' $incGate
$null = Invoke-Case E19 $fe19 @('-Repo', $fe19, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'increment must FAIL gate.ast' }
# W2 review fix: 大小写不同的第二次赋值是同一个变量；动态 RHS 不能因为第一次是常量就被当成 2 个登记。
$dynOverrideGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "`$MAINS = Get-Probes",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe21 = New-CustomGate 'gate-uppercase-dynamic' $dynOverrideGate
$null = Invoke-Case E21 $fe21 @('-Repo', $fe21, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'case-insensitive dynamic override must FAIL gate.ast' }
# W2 review fix: 未知动态执行（Invoke-Expression）保守拒绝。
$dynExprGate = (@(
        "param([string]`$Repo = 'x', [string]`$Libs = 'y')",
        "`$mains = @('V1', 'V2')",
        "Invoke-Expression '`$mains = 1'",
        "`$informational = @()",
        ''
    ) -join "`n")
$fe22 = New-CustomGate 'gate-invoke-expression' $dynExprGate
$null = Invoke-Case E22 $fe22 @('-Repo', $fe22, '-Type', 'tooling', '-Json') 1 { param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'Invoke-Expression must FAIL gate.ast' }
# W2 review fix: gate 路径本身是重解析点时保守拒绝，绝不 ParseFile 读取外部目标。
$fe20 = New-Fixture 'gate-reparse' -Omit @('tools/settings-probe/build-v-probes.ps1', 'tools/settings-probe/V1.java', 'tools/settings-probe/V2.java', 'tools/settings-probe/Helper.java')
$tgt20 = Join-Path $Output 'gate-reparse-target'; New-Item -ItemType Directory -Force -Path $tgt20 | Out-Null
[IO.File]::WriteAllText((Join-Path $tgt20 'build-v-probes.ps1'), (Get-Gate 'ok'), $script:Utf8)
[IO.File]::WriteAllText((Join-Path $tgt20 'V1.java'), "class V1 {}`n", $script:Utf8)
[IO.File]::WriteAllText((Join-Path $tgt20 'V2.java'), "class V2 {}`n", $script:Utf8)
[IO.File]::WriteAllText((Join-Path $tgt20 'Helper.java'), "class Helper {}`n", $script:Utf8)
try {
    New-Item -ItemType Directory -Force -Path (Join-Path $fe20 'tools') | Out-Null
    New-Item -ItemType Junction -Path (Join-Path $fe20 'tools/settings-probe') -Target $tgt20 -ErrorAction Stop | Out-Null
    $null = Invoke-Case E20 $fe20 @('-Repo', $fe20, '-Type', 'tooling', '-Json') 1 {
        param($id, $j) Check "$id.gate-ast" (@($j.findings | Where-Object { $_.id -eq 'gate.ast' }).Count -eq 1) 'reparse gate path must FAIL gate.ast'
    }
} catch { Skip 'E20' "cannot create junction: $($_.Exception.Message)" }

# ---------- F. 证据 schema1 ----------
$fv = New-Fixture 'evidence'; $scope = @('src/main/java', 'tools/settings-probe'); $ev1 = New-Evidence 'f1' $fv $scope
$null = Invoke-Case F1 $fv @('-Repo', $fv, '-Evidence', $ev1, '-Json') 0 {
    param($id, $j)
    Check "$id.checkedScope" (Same-Set $j.checkedScope $scope) "checkedScope=$($j.checkedScope -join ',')"
    Check "$id.evidence-state" ($j.evidence.state -ne 'not_checked') "state=$($j.evidence.state)"
    Check "$id.no-gatePassed" ($j.Keys -notcontains 'gatePassed') 'gatePassed must not exist'
}
Set-Text $fv 'src/main/java/Example.java' 'class Example { int x; }'; [IO.File]::SetLastWriteTime((Join-Path $fv 'src/main/java/Example.java'), (Get-Date))
$null = Invoke-Case F2 $fv @('-Repo', $fv, '-Evidence', $ev1, '-Json') 1
$map7 = Get-ScopeFiles $fv $scope; $map7.Remove('src/main/java/Example.java')
$map8 = Get-ScopeFiles $fv $scope; $map8['src/main/java/Nope.java'] = ('a' * 64)
$map10 = Get-ScopeFiles $fv $scope; $map10['../outside.java'] = ('a' * 64)
$map12 = Get-ScopeFiles $fv $scope; $first = @($map12.Keys)[0]; $map12[$first] = $map12[$first].ToUpperInvariant()
$evCases = @(
    @{ id = 'F3'; ov = @{ root = $Output }; code = 1 }
    @{ id = 'F4'; ov = @{ head = ('0' * 40) }; code = 1 }
    @{ id = 'F5'; ov = @{ exit = 1 }; code = 1 }
    @{ id = 'F7'; ov = @{ files = $map7 }; code = 1 }
    @{ id = 'F8'; ov = @{ files = $map8 }; code = 1 }
    @{ id = 'F10'; ov = @{ files = $map10 }; code = 2 }
    @{ id = 'F12'; ov = @{ files = $map12 }; code = 2 }
)
foreach ($x in $evCases) { $null = Invoke-Case $x.id $fv @('-Repo', $fv, '-Evidence', (New-Evidence $x.id $fv $scope $x.ov), '-Json') $x.code }
$null = Invoke-Case F6 $fv @('-Repo', $fv, '-Evidence', (Write-NewFile (Join-Path $script:EvidenceRoot 'f6.json') '{"schema":1,'), '-Json') 2
Add-Untracked $fv 'src/main/java/Extra.java' 'class Extra {}'
$null = Invoke-Case F9 $fv @('-Repo', $fv, '-Evidence', (New-Evidence 'f9' $fv $scope), '-Json') 1
$null = Invoke-Case F11 $fv @('-Repo', $fv, '-Evidence', (New-Evidence 'f11' $fv @()), '-Json') 2
# W2 fix: 未知 schema 关键字段不能静默忽略（契约 B25 / 证据 F13 都应 exit 2）。
$fvu = New-Fixture 'evidence-unknown-key'
$evU = New-Evidence 'f13' $fvu $scope @{ unexpectedField = 'x' }
$null = Invoke-Case F13 $fvu @('-Repo', $fvu, '-Evidence', $evU, '-Json') 2
# W2 review fix: 证据 scope 必须 literal；:(exclude) 魔法不能拿到 verified（旧实现会漏掉被排除的 tracked 文件）。
$fvm = New-Fixture 'evidence-pathspec-magic' -Extra @{ 'src/main/java/Other.java' = "class Other {}`n" }
$otherHash = Get-Sha (Join-Path $fvm 'src/main/java/Other.java')
$magicFiles = [ordered]@{ 'src/main/java/Other.java' = $otherHash }
$evMagic = New-Evidence 'f14' $fvm @('src/main/java', ':(exclude)src/main/java/Example.java') @{ files = $magicFiles }
$null = Invoke-Case F14 $fvm @('-Repo', $fvm, '-Evidence', $evMagic, '-Json') 2
# W2 review fix: 空 tracked 展开必须 FAIL，不能因为 files 非空就绿。
$emptyFiles = [ordered]@{ 'src/main/java/Example.java' = ('a' * 64) }
$evEmpty = New-Evidence 'f15' $fv @('src/nonexistent') @{ files = $emptyFiles }
$null = Invoke-Case F15 $fv @('-Repo', $fv, '-Evidence', $evEmpty, '-Json') 1 {
    param($id, $j) Check "$id.scope-empty" (@($j.findings | Where-Object { $_.id -eq 'evidence.scope-empty' }).Count -eq 1) 'empty tracked scope must FAIL evidence.scope-empty'
}
# W2 review fix: 证据 hash 必须是字符串，不能把单元素数组强转成字符串后通过。
$arrFiles = [ordered]@{ 'src/main/java/Other.java' = @(('b' * 64)) }
$evArr = New-Evidence 'f16' $fvm @('src/main/java') @{ files = $arrFiles }
$null = Invoke-Case F16 $fvm @('-Repo', $fvm, '-Evidence', $evArr, '-Json') 2
# W2 review fix: scope 下被 .git/info/exclude 隐藏的生产输入也必须 FAIL；只按 scope 枚举，不递归全库。
$fvi = New-Fixture 'evidence-ignored'
[IO.File]::AppendAllText((Join-Path $fvi '.git/info/exclude'), "src/main/java/Ignored.java`n", $script:Utf8)
Add-Untracked $fvi 'src/main/java/Ignored.java' 'class Ignored {}'
$evIgnored = New-Evidence 'f17' $fvi @('src/main/java')
$null = Invoke-Case F17 $fvi @('-Repo', $fvi, '-Evidence', $evIgnored, '-Json') 1 {
    param($id, $j) Check "$id.ignored-input" (@($j.findings | Where-Object { $_.id -eq 'evidence.ignored-input' }).Count -eq 1) 'ignored production input must FAIL evidence.ignored-input'
}
# W2 review fix: 有效 evidence + 更早 deps FAIL，evidence.state 必须仍是 verified（只看本块新增 FAIL）。
$fve = New-Fixture 'evidence-deps'
$evDep = New-Evidence 'f18' $fve @('src/main/java')
$null = Invoke-Case F18 $fve @('-Repo', $fve, '-Type', 'source', '-Javac', (Join-Path $fve 'no-javac'), '-Libs', $libs, '-Evidence', $evDep, '-Json') 1 {
    param($id, $j)
    Check "$id.state" ($j.evidence.state -eq 'verified') "state=$($j.evidence.state)"
    Check "$id.deps-fail" (@($j.findings | Where-Object { $_.id -eq 'deps.jdk' }).Count -eq 1) 'deps.jdk FAIL must still exist'
}
# W2 review fix: 证据文件路径经过 junction 时拒绝，避免 OpenRead 读穿到根外。
$fj = New-Fixture 'evidence-reparse'
$tgtR = Join-Path $Output 'reparse-target'; New-Item -ItemType Directory -Force -Path $tgtR | Out-Null
try {
    New-Item -ItemType Junction -Path (Join-Path $fj 'src/main/java/link') -Target $tgtR -ErrorAction Stop | Out-Null
    $reparseFiles = Get-ScopeFiles $fj @('src/main/java')
    $reparseFiles['src/main/java/link/External.java'] = ('c' * 64)
    $evReparse = New-Evidence 'f19' $fj @('src/main/java') @{ files = $reparseFiles }
    $null = Invoke-Case F19 $fj @('-Repo', $fj, '-Evidence', $evReparse, '-Json') 2
} catch { Skip 'F19' "cannot create junction: $($_.Exception.Message)" }
# W2 review fix: scope 里带冒号/ADS 必须 exit2（与契约路径同一规则）。
$evColon = New-Evidence 'f20' $fvm @('src/main/java:ads') @{ files = [ordered]@{ 'src/main/java/Other.java' = $otherHash } }
$null = Invoke-Case F20 $fvm @('-Repo', $fvm, '-Evidence', $evColon, '-Json') 2

# ---------- G/H. 真实树 + 静态 AST ----------
$isGit = ((& git -C $Repo rev-parse --is-inside-work-tree 2>$null) | Out-String).Trim() -eq 'true'
if ($isGit) {
    $null = Invoke-Case R1 $Repo @('-Repo', $Repo, '-Json') 0 { param($id, $j) Check "$id.root" (PathEq $j.root $Repo) "root=$($j.root)" } -TrackedOnly -WorkDir $Output
    $null = Invoke-Case R2 $Repo @('-Repo', $Repo, '-Type', 'tooling', '-Json') 0 {
        param($id, $j)
        Check "$id.type" ($j.type -eq 'tooling') "type=$($j.type)"
        # W2 review fix: 真实 gate 必须仍解析出 133 个登记 / 134 个 V* / 149 个 java；多行带注释数组是常态。
        Check "$id.registered" ($j.counts.registered -eq 133) "registered=$($j.counts.registered)"
        Check "$id.vFiles" ($j.counts.vFiles -eq 134) "vFiles=$($j.counts.vFiles)"
        Check "$id.javaFiles" ($j.counts.javaFiles -eq 149) "javaFiles=$($j.counts.javaFiles)"
    } -TrackedOnly -WorkDir $Output
} else { Skip 'R1' 'Repo is not a git work tree'; Skip 'R2' 'Repo is not a git work tree' }
if ($script:ToolMissing) {
    Check 'H1.no-write-net-exec' $false "MISSING_TOOL: $Tool"; Check 'H2.argv-readonly' $false "MISSING_TOOL: $Tool"; Check 'H3.ast-parse' $false "MISSING_TOOL: $Tool"
} else {
    $toks = $null; $errs = $null; $ast = [System.Management.Automation.Language.Parser]::ParseFile($Tool, [ref]$toks, [ref]$errs)
    Check 'H3.ast-parse' ($errs.Count -eq 0) "parse errors=$($errs.Count)"
    $cmds = @($ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.CommandAst] }, $true) | ForEach-Object { $_.GetCommandName() } | Where-Object { $_ })
    $blocked = @('Set-Content', 'Add-Content', 'Out-File', 'New-Item', 'Remove-Item', 'Move-Item', 'Copy-Item', 'Rename-Item', 'Set-Item', 'Clear-Content', 'Start-Process', 'Invoke-WebRequest', 'Invoke-RestMethod', 'Invoke-Expression', 'curl', 'wget')
    $bad = @($cmds | Where-Object { $blocked -contains $_ }); Check 'H1.no-write-net-exec' ($bad.Count -eq 0) "blocked commands: $($bad -join ',')"
    $txt = [IO.File]::ReadAllText($Tool)
    Check 'H2.argv-readonly' ($txt -match 'ArgumentList' -and $txt -match '--no-optional-locks' -and $txt -match 'ls-files') 'must use ProcessStartInfo.ArgumentList and --no-optional-locks'
}

# ---------- K. 测试脚本自身 ----------
$k = Invoke-Process 'pwsh' @('-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', $PSCommandPath, '-Output', $Output) $Repo
Check 'K1.refuse-existing-output' ($k.Exit -eq 2 -and $k.Stdout -match 'REFUSE') "exit=$($k.Exit)"
Check 'K2.fixtures-retained' (@(Get-ChildItem -LiteralPath $script:FixtureRoot -Directory).Count -ge 5) 'fixtures must be kept'
Check 'K3.no-local-git-identity' ([string]::IsNullOrWhiteSpace((& git -C $fa config --local --get user.name 2>$null))) 'fixture must not set repo-local user.name'

# ---------- 汇总 ----------
$failed = @($script:Checks | Where-Object { -not $_.Ok })
Write-Host ''
if ($failed.Count -eq 0) { Write-Host "RESULT: GREEN ($($script:Checks.Count) checks)"; exit 0 }
$suffix = if ($script:ToolMissing) { ", tool missing: $Tool" } else { '' }
Write-Host "RESULT: RED ($($failed.Count)/$($script:Checks.Count) checks failed$suffix)"
foreach ($f in $failed) { Write-Host ("  FAIL  {0}  {1}" -f $f.Id, $f.Detail) }
exit 1
