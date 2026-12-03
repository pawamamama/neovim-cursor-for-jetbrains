# tools/workspace-check.ps1 —— 工作树只读开工预检（W2）
#
# 用法：
#   pwsh -NoProfile -File tools/workspace-check.ps1 [-Repo path] [-Type observe|docs|tooling|source|refactor|packaging|behavior]
#        [-Contract path] [-Evidence path] [-Libs path] [-Javac path] [-BaseJar path] [-Json]
#
# 边界：默认只读、离线、无第三方依赖。不写文件、不刷新 Git index、不编译、不运行门禁、
#       不联网、不加锁、不修复。检查结果不是 gatePassed，也不证明产品行为或用户验收。
#       全量门禁仍须由唯一验证负责人串行执行。
# 类型口径：observe/docs 只做轻量观察；缺 gate 或 gate 不可分析只登记 absent/WARN，
#       不作为源码开工通过。tooling/source/refactor/packaging/behavior 严格 FAIL。
# AST 口径：注册数只分析现有 gate 的常量数组子集；Set/New/Remove/Clear-Variable（含别名与
#       计算名）、Set-Item/si、显式 variable: 的 Item 写入一律保守 FAIL，不实现通用解释器，
#       也不保证任意 PowerShell 程序的静态安全。

[CmdletBinding()]
param(
    [string]$Repo = '',
    [string]$Type = 'observe',
    [string]$Contract = '',
    [string]$Evidence = '',
    [string]$Libs = '',
    [string]$Javac = '',
    [string]$BaseJar = '',
    [switch]$Json,
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$Rest = @()
)

$ErrorActionPreference = 'Stop'
$script:Utf8 = [System.Text.UTF8Encoding]::new($false)
$script:JsonMode = [bool]$Json
$script:Findings = [System.Collections.Generic.List[object]]::new()
$script:Checks = [System.Collections.Generic.List[object]]::new()
$script:HadError = $false
$script:HadFail = $false
$script:Root = ''
$script:Head = ''
$script:Branch = ''
$script:Type = $Type
$script:Mode = if ($Contract) { 'strict' } else { 'observe' }
$script:DirtyCount = 0
$script:UntrackedCount = 0
$script:RuntimeCount = 0
$script:UntrackedDocs = [System.Collections.Generic.List[string]]::new()
$script:Registered = 0
$script:VFiles = 0
$script:JavaFiles = 0
$script:CacheState = 'not_checked'
$script:EvidenceObj = [ordered]@{ state = 'not_checked'; self_reported = $false }
$script:CheckedScope = @()
$script:Deps = [ordered]@{
    jdk = [ordered]@{ required = $false; state = 'not_required'; path = ''; version = '' }
    libs = [ordered]@{ required = $false; state = 'not_required'; path = ''; jars = 0 }
    baseJar = [ordered]@{ required = $false; state = 'not_required'; path = ''; bytes = 0 }
}

function Add-Finding {
    param([string]$Level, [string]$Id, [string]$Message)
    $script:Findings.Add([pscustomobject]@{ level = $Level; id = $Id; message = $Message })
    if ($Level -eq 'ERROR') { $script:HadError = $true }
    elseif ($Level -eq 'FAIL') { $script:HadFail = $true }
}
function Add-Check {
    param([string]$Name, [string]$State)
    $script:Checks.Add([pscustomobject]@{ name = $Name; state = $State })
}
function Get-ExitCode {
    if ($script:HadError) { return 2 }
    if ($script:HadFail) { return 1 }
    return 0
}

function Write-Human {
    param($O)
    $lines = [System.Collections.Generic.List[string]]::new()
    $lines.Add('workspace-check schema=1 (read-only, offline)')
    $lines.Add("root: $($O.root)")
    $lines.Add("head: $($O.head)  branch: $($O.branch)")
    $lines.Add("type: $($O.type)  mode: $($O.mode)  exit: $($O.exit)")
    $lines.Add("changes: $($O.counts.dirty) tracked, $($O.counts.untracked) untracked ($($O.counts.runtime) runtime, $($O.counts.untrackedDocs) docs)")
    if ($O.counts.untrackedDocs -gt 0) {
        $all = @($script:UntrackedDocs)
        $shown = @($all | Select-Object -First 8)
        $suffix = if ($all.Count -gt 8) { " (+$($all.Count - 8) more)" } else { '' }
        $lines.Add("untracked docs: $($shown -join ', ')$suffix")
    }
    $lines.Add("dependencies: jdk=$($O.dependencies.jdk.state) libs=$($O.dependencies.libs.state) baseJar=$($O.dependencies.baseJar.state)")
    $lines.Add("gate: registered=$($O.counts.registered) vFiles=$($O.counts.vFiles) javaFiles=$($O.counts.javaFiles) cache=$($script:CacheState)")
    $evState = if ($O.evidence -is [System.Collections.IDictionary]) { $O.evidence.state } else { 'not_checked' }
    $lines.Add("evidence: $evState (caller self-reported; not an execution proof)")
    $lines.Add('remote: checked=false sync=unknown')
    $lines.Add('concurrency: not_locked (serialize the authoritative full gate; no lock file)')
    $lines.Add("findings: $($O.counts.fail) FAIL, $($O.counts.warn) WARN, $($O.counts.error) ERROR")
    $fails = @($O.findings | Where-Object { $_.level -in @('ERROR', 'FAIL') } | Select-Object -First 4)
    foreach ($f in $fails) { $lines.Add("  $($f.level) $($f.id): $($f.message)") }
    $res = if ($O.exit -eq 0) { 'PASS' } elseif ($O.exit -eq 1) { 'FAIL' } else { 'ERROR' }
    $lines.Add("RESULT: $res")
    $lines.Add('Full detail: run with -Json')
    foreach ($l in $lines) { [Console]::Out.WriteLine($l) }
}

function Write-Result {
    param([int]$Code)
    $failCount = @($script:Findings | Where-Object { $_.level -eq 'FAIL' }).Count
    $warnCount = @($script:Findings | Where-Object { $_.level -eq 'WARN' }).Count
    $infoCount = @($script:Findings | Where-Object { $_.level -eq 'INFO' }).Count
    $errorCount = @($script:Findings | Where-Object { $_.level -eq 'ERROR' }).Count
    $obj = [ordered]@{
        schema = 1
        exit = $Code
        ok = ($Code -eq 0)
        root = $script:Root
        head = $script:Head
        branch = $script:Branch
        mode = $script:Mode
        type = $script:Type
        counts = [ordered]@{
            dirty = $script:DirtyCount
            untracked = $script:UntrackedCount
            runtime = $script:RuntimeCount
            untrackedDocs = @($script:UntrackedDocs).Count
            fail = $failCount
            warn = $warnCount
            info = $infoCount
            error = $errorCount
            registered = $script:Registered
            vFiles = $script:VFiles
            javaFiles = $script:JavaFiles
        }
        checks = @($script:Checks)
        findings = @($script:Findings)
        dependencies = $script:Deps
        evidence = $script:EvidenceObj
        checkedScope = @($script:CheckedScope)
        untrackedDocs = @($script:UntrackedDocs)
        remote = [ordered]@{ checked = $false; sync = 'unknown' }
        concurrency = 'not_locked'
    }
    if ($script:Type -eq 'behavior') {
        $obj['privateConfig'] = 'not_read'
        $obj['behaviorAcceptance'] = 'manual_required'
    }
    if ($script:JsonMode) {
        [Console]::Out.WriteLine(($obj | ConvertTo-Json -Depth 12 -Compress))
    }
    else {
        Write-Human $obj
    }
    exit $Code
}

function Invoke-Git {
    param([string]$Root, [string[]]$GitArgs)
    $psi = [System.Diagnostics.ProcessStartInfo]::new('git')
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = $script:Utf8
    $psi.StandardErrorEncoding = $script:Utf8
    $psi.WorkingDirectory = $Root
    $psi.Environment['GIT_OPTIONAL_LOCKS'] = '0'
    # W2 review fix: 所有 pathspec 一律按字面量处理，禁止 ':(exclude)' 等魔法让 scope 少算文件。
    $psi.Environment['GIT_LITERAL_PATHSPECS'] = '1'
    foreach ($a in (@('-C', $Root, '--no-optional-locks') + $GitArgs)) { [void]$psi.ArgumentList.Add([string]$a) }
    $p = [System.Diagnostics.Process]::Start($psi)
    $o = $p.StandardOutput.ReadToEndAsync()
    $e = $p.StandardError.ReadToEndAsync()
    $p.WaitForExit()
    [pscustomobject]@{ Exit = $p.ExitCode; Out = $o.Result; Err = $e.Result }
}

function Resolve-WorkspaceRoot {
    param([string]$Requested)
    $probe = if ($Requested) { $Requested } else { (Get-Location).Path }
    $full = [IO.Path]::GetFullPath($probe)
    if (-not [IO.Directory]::Exists($full)) { return $null }
    $r = Invoke-Git $full @('rev-parse', '--show-toplevel')
    if ($r.Exit -ne 0) { return $null }
    $top = $r.Out.TrimEnd([char]13, [char]10)
    if ([string]::IsNullOrWhiteSpace($top)) { return $null }
    return [IO.Path]::GetFullPath($top)
}

function Get-GitHeadBranch {
    $h = Invoke-Git $script:Root @('rev-parse', 'HEAD')
    if ($h.Exit -ne 0) { throw "git rev-parse HEAD failed: $($h.Err.Trim())" }
    $head = $h.Out.TrimEnd([char]13, [char]10)
    $b = Invoke-Git $script:Root @('symbolic-ref', '--short', 'HEAD')
    if ($b.Exit -eq 0) {
        $branch = $b.Out.TrimEnd([char]13, [char]10)
    }
    else {
        $b2 = Invoke-Git $script:Root @('rev-parse', '--abbrev-ref', 'HEAD')
        $branch = if ($b2.Exit -eq 0) { $b2.Out.TrimEnd([char]13, [char]10) } else { '' }
    }
    [pscustomobject]@{ Head = $head; Branch = $branch }
}

function Get-StatusEntries {
    $r = Invoke-Git $script:Root @('status', '--porcelain=v1', '-z', '--untracked-files=all')
    if ($r.Exit -ne 0) { throw "git status failed: $($r.Err.Trim())" }
    $tokens = $r.Out.Split([char]0)
    $list = [System.Collections.Generic.List[object]]::new()
    $i = 0
    while ($i -lt $tokens.Count) {
        $t = $tokens[$i]
        if ([string]::IsNullOrEmpty($t)) { $i++; continue }
        $x = $t.Substring(0, 1)
        $y = $t.Substring(1, 1)
        $path = if ($t.Length -gt 3) { $t.Substring(3) } else { '' }
        $i++
        $original = $null
        if ($x -in @('R', 'C') -or $y -in @('R', 'C')) {
            if ($i -lt $tokens.Count) { $original = $tokens[$i]; $i++ }
        }
        $list.Add([pscustomobject]@{ X = $x; Y = $y; Path = $path; Original = $original })
    }
    $list
}

function Test-RuntimePath {
    param([string]$Path)
    foreach ($pre in @('.scratch/', '.deja/', 'build/', 'dist/', 'diag/', '.claude/')) {
        if ($Path.StartsWith($pre, [StringComparison]::OrdinalIgnoreCase)) { return $true }
    }
    if ($Path -match '^_backup-') { return $true }
    return $false
}
function Test-DocsMarkdownPath {
    param([string]$Path)
    return ($Path -match '^docs/.+\.md$')
}

function Resolve-ContractPath {
    param([string]$Value, [switch]$MustBeFile)
    if ($null -eq $Value -or -not ($Value -is [string])) { throw 'path must be a string' }
    if ([string]::IsNullOrWhiteSpace($Value)) { throw 'path must not be empty' }
    if ($Value.IndexOf([char]0) -ge 0) { throw 'path contains NUL' }
    # W2 review fix: 冒号在 Windows 上可能表示 ADS 或 git pathspec 魔法；一律拒绝，不做任何求值。
    if ($Value.Contains(':')) { throw "colon/ADS path rejected: $Value" }
    if ([IO.Path]::IsPathRooted($Value)) { throw "absolute path rejected: $Value" }
    $q = $Value.Replace('\', '/')
    $segments = @($q.Split('/'))
    $out = [System.Collections.Generic.List[string]]::new()
    foreach ($seg in $segments) {
        if ($seg -eq '' -or $seg -eq '.') { continue }
        if ($seg -eq '..') { throw "path escape rejected: $Value" }
        if ($seg -ieq '.git') { throw "git metadata path rejected: $Value" }
        # Windows 会静默去掉尾点和尾空格；拒绝别名，保证契约路径精确。
        if ($seg.EndsWith('.') -or $seg.EndsWith(' ')) { throw "trailing dot/space rejected: $Value" }
        if ([regex]::IsMatch($seg, '[*?\[]')) { throw "wildcard rejected: $Value" }
        $out.Add($seg)
    }
    if ($out.Count -eq 0) { throw 'path resolves to empty' }
    $cur = $script:Root
    for ($idx = 0; $idx -lt $out.Count; $idx++) {
        $cur = Join-Path $cur $out[$idx]
        $isLast = ($idx -eq ($out.Count - 1))
        $isDir = [IO.Directory]::Exists($cur)
        $isFile = [IO.File]::Exists($cur)
        if ($isDir -or $isFile) {
            $attrs = [IO.File]::GetAttributes($cur)
            if (($attrs -band [IO.FileAttributes]::ReparsePoint) -ne 0) { throw "reparse point rejected: $Value" }
            if ($isDir) {
                $gitChild = Join-Path $cur '.git'
                if ([IO.Directory]::Exists($gitChild) -or [IO.File]::Exists($gitChild)) { throw "nested worktree rejected: $Value" }
                if ($MustBeFile -and $isLast) { throw "writer path is a directory: $Value" }
            }
        }
    }
    return ($out -join '/')
}

# W2 review fix: 哈希 / ParseFile 之前重新走一遍父路径与文件本身，拒绝静态可见的 reparse point
# 和嵌套工作树。工具不加锁、不能证明主动敌手不会在检查与读取之间瞬时替换；这不是形式安全边界，
# 只能尽力拒绝静态 / 可见的重解析路径。调用方仍须让所有写者停写后再串行验证。
function Test-SafeRelativePath {
    param([string]$Rel)
    if ([string]::IsNullOrWhiteSpace($Rel)) { return [pscustomobject]@{ Ok = $false; Reason = 'empty path' } }
    if ($Rel.Contains(':')) { return [pscustomobject]@{ Ok = $false; Reason = 'colon/ADS path' } }
    $cur = $script:Root
    $segs = @($Rel.Replace('\', '/').Split('/'))
    for ($i = 0; $i -lt $segs.Count; $i++) {
        $seg = $segs[$i]
        if ($seg -eq '' -or $seg -eq '.') { continue }
        if ($seg -eq '..') { return [pscustomobject]@{ Ok = $false; Reason = 'parent traversal' } }
        if ($seg -ieq '.git') { return [pscustomobject]@{ Ok = $false; Reason = 'git metadata path' } }
        $cur = Join-Path $cur $seg
        $isDir = [IO.Directory]::Exists($cur)
        $isFile = [IO.File]::Exists($cur)
        if (-not ($isDir -or $isFile)) { continue }
        try { $attrs = [IO.File]::GetAttributes($cur) }
        catch { return [pscustomobject]@{ Ok = $false; Reason = "cannot read attributes: $seg" } }
        if (($attrs -band [IO.FileAttributes]::ReparsePoint) -ne 0) { return [pscustomobject]@{ Ok = $false; Reason = "reparse point: $seg" } }
        if ($isDir) {
            $gitChild = Join-Path $cur '.git'
            if ([IO.Directory]::Exists($gitChild) -or [IO.File]::Exists($gitChild)) { return [pscustomobject]@{ Ok = $false; Reason = 'nested worktree' } }
        }
        elseif ($i -lt ($segs.Count - 1)) {
            return [pscustomobject]@{ Ok = $false; Reason = "non-directory parent: $seg" }
        }
    }
    return [pscustomobject]@{ Ok = $true; Reason = '' }
}

function Test-CoveredPath {
    param([string]$Path, [string[]]$Prefixes)
    $p = $Path.Replace('\', '/')
    foreach ($pre in $Prefixes) {
        if ($p.Equals($pre, [StringComparison]::OrdinalIgnoreCase)) { return $true }
        if ($p.StartsWith($pre + '/', [StringComparison]::OrdinalIgnoreCase)) { return $true }
    }
    return $false
}
function Test-IntOne {
    param($Value)
    if ($Value -is [int] -or $Value -is [long] -or $Value -is [int16] -or $Value -is [uint16] -or $Value -is [uint32] -or $Value -is [uint64] -or $Value -is [byte]) {
        return ([int64]$Value -eq 1)
    }
    return $false
}

function Read-Contract {
    param([string]$Path)
    $full = [IO.Path]::GetFullPath($Path)
    if (-not [IO.File]::Exists($full)) { throw "contract not found: $Path" }
    # W2 review fix: 与 evidence 同一上限，异常大输入不整文件读入。
    if (([IO.FileInfo]::new($full)).Length -gt 2097152) { throw 'contract exceeds 2 MiB' }
    $text = [IO.File]::ReadAllText($full, $script:Utf8)
    $o = $text | ConvertFrom-Json -AsHashtable
    if (-not ($o -is [System.Collections.IDictionary])) { throw 'contract must be a JSON object' }
    $allowedKeys = @('schema', 'expectedBranch', 'expectedHead', 'allowedPaths', 'declaredDirty', 'writers')
    foreach ($k in @($o.Keys)) { if ($allowedKeys -notcontains $k) { throw "unknown contract field: $k" } }
    foreach ($k in $allowedKeys) { if (-not $o.Contains($k)) { throw "missing contract field: $k" } }
    if (-not (Test-IntOne $o['schema'])) { throw 'schema must be integer 1' }
    if (-not ($o['expectedBranch'] -is [string]) -or [string]::IsNullOrWhiteSpace($o['expectedBranch'])) { throw 'expectedBranch must be a non-empty string' }
    if (-not ($o['expectedHead'] -is [string]) -or -not ([regex]::IsMatch($o['expectedHead'], '^[0-9a-fA-F]{40}$'))) { throw 'expectedHead must be 40 hex characters' }
    if (-not ($o['allowedPaths'] -is [System.Array])) { throw 'allowedPaths must be a JSON array' }
    if (-not ($o['declaredDirty'] -is [System.Array])) { throw 'declaredDirty must be a JSON array' }
    if (-not ($o['writers'] -is [System.Array])) { throw 'writers must be a JSON array' }

    $allowed = [System.Collections.Generic.List[string]]::new()
    foreach ($p in @($o['allowedPaths'])) { $allowed.Add((Resolve-ContractPath $p)) }
    $declared = [System.Collections.Generic.List[string]]::new()
    foreach ($p in @($o['declaredDirty'])) { $declared.Add((Resolve-ContractPath $p)) }

    $writerNames = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    $writerPaths = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    $writers = [System.Collections.Generic.List[object]]::new()
    foreach ($w in @($o['writers'])) {
        if (-not ($w -is [System.Collections.IDictionary])) { throw 'writer must be a JSON object' }
        foreach ($k in @($w.Keys)) { if ($k -notin @('name', 'paths')) { throw "unknown writer field: $k" } }
        if (-not $w.Contains('name') -or -not $w.Contains('paths')) { throw 'writer requires name and paths' }
        $name = $w['name']
        if (-not ($name -is [string]) -or [string]::IsNullOrWhiteSpace($name)) { throw 'writer name must be a non-empty string' }
        if (-not $writerNames.Add($name)) { throw "duplicate writer name: $name" }
        if (-not ($w['paths'] -is [System.Array]) -or @($w['paths']).Count -eq 0) { throw "writer '$name' paths must be a non-empty array" }
        $paths = [System.Collections.Generic.List[string]]::new()
        foreach ($p in @($w['paths'])) {
            $rp = Resolve-ContractPath $p -MustBeFile
            if (-not $writerPaths.Add($rp)) { throw "writer path overlap: $rp" }
            $paths.Add($rp)
        }
        $writers.Add([pscustomobject]@{ Name = $name; Paths = $paths.ToArray() })
    }

    [pscustomobject]@{
        ExpectedBranch = $o['expectedBranch']
        ExpectedHead = $o['expectedHead'].ToLowerInvariant()
        AllowedPaths = $allowed.ToArray()
        DeclaredDirty = $declared.ToArray()
        Writers = $writers.ToArray()
        WriterPaths = @($writerPaths)
    }
}

function Read-Evidence {
    param([string]$Path)
    $full = [IO.Path]::GetFullPath($Path)
    if (-not [IO.File]::Exists($full)) { throw "evidence not found: $Path" }
    if (([IO.FileInfo]::new($full)).Length -gt 2097152) { throw 'evidence exceeds 2 MiB' }
    $text = [IO.File]::ReadAllText($full, $script:Utf8)
    $o = $text | ConvertFrom-Json -AsHashtable
    if (-not ($o -is [System.Collections.IDictionary])) { throw 'evidence must be a JSON object' }
    $allowedKeys = @('schema', 'root', 'head', 'command', 'exit', 'inputs')
    foreach ($k in @($o.Keys)) { if ($allowedKeys -notcontains $k) { throw "unknown evidence field: $k" } }
    foreach ($k in $allowedKeys) { if (-not $o.Contains($k)) { throw "missing evidence field: $k" } }
    if (-not (Test-IntOne $o['schema'])) { throw 'evidence schema must be integer 1' }
    if (-not ($o['root'] -is [string]) -or [string]::IsNullOrWhiteSpace($o['root'])) { throw 'evidence root must be a non-empty string' }
    if (-not [IO.Path]::IsPathRooted($o['root'])) { throw 'evidence root must be absolute' }
    if (-not ($o['head'] -is [string]) -or -not ([regex]::IsMatch($o['head'], '^[0-9a-fA-F]{40}$'))) { throw 'evidence head must be 40 hex characters' }
    if (-not ($o['command'] -is [string])) { throw 'evidence command must be a string' }
    if (-not ($o['exit'] -is [int] -or $o['exit'] -is [long] -or $o['exit'] -is [int16] -or $o['exit'] -is [uint16] -or $o['exit'] -is [uint32] -or $o['exit'] -is [uint64] -or $o['exit'] -is [byte])) { throw 'evidence exit must be an integer' }
    if (-not ($o['inputs'] -is [System.Collections.IDictionary])) { throw 'evidence inputs must be a JSON object' }
    $inputs = $o['inputs']
    foreach ($k in @($inputs.Keys)) { if ($k -notin @('algorithm', 'scope', 'files')) { throw "unknown evidence input field: $k" } }
    if (-not $inputs.Contains('algorithm') -or -not $inputs.Contains('scope') -or -not $inputs.Contains('files')) { throw 'evidence inputs requires algorithm, scope and files' }
    if ($inputs['algorithm'] -isnot [string] -or $inputs['algorithm'] -cne 'sha256-files-v1') { throw 'evidence algorithm must be sha256-files-v1' }
    if (-not ($inputs['scope'] -is [System.Array]) -or @($inputs['scope']).Count -eq 0) { throw 'evidence scope must be a non-empty array' }
    if (-not ($inputs['files'] -is [System.Collections.IDictionary]) -or @($inputs['files'].Keys).Count -eq 0) { throw 'evidence files must be a non-empty object' }

    $scope = [System.Collections.Generic.List[string]]::new()
    foreach ($s in @($inputs['scope'])) { $scope.Add((Resolve-ContractPath $s)) }
    $files = [System.Collections.Generic.Dictionary[string, string]]::new([StringComparer]::OrdinalIgnoreCase)
    foreach ($k in @($inputs['files'].Keys)) {
        $rp = Resolve-ContractPath ([string]$k)
        $raw = $inputs['files'][$k]
        # W2 review fix: 只接受 JSON 字符串；数组/数字不得被 [string] 强转后通过。
        if (-not ($raw -is [string])) { throw "evidence hash must be a string: $k" }
        $v = $raw
        if (-not ([regex]::IsMatch($v, '^[0-9a-f]{64}$'))) { throw "evidence hash must be 64 lowercase hex characters: $k" }
        if ($files.ContainsKey($rp)) { throw "duplicate evidence path: $rp" }
        $files[$rp] = $v
    }
    [pscustomobject]@{ Root = $o['root']; Head = $o['head'].ToLowerInvariant(); Exit = [int64]$o['exit']; Scope = $scope.ToArray(); Files = $files }
}

function Get-FileSha {
    param([string]$Path)
    $sha = [System.Security.Cryptography.SHA256]::Create()
    try {
        $fs = [IO.File]::OpenRead($Path)
        try { return ([BitConverter]::ToString($sha.ComputeHash($fs))).Replace('-', '').ToLowerInvariant() }
        finally { $fs.Dispose() }
    }
    finally { $sha.Dispose() }
}

function Get-VariableLeafName {
    param($VariablePath)
    $user = $VariablePath.UserPath
    if ($VariablePath.IsUnscopedVariable) { return $user }
    $idx = $user.LastIndexOf(':')
    if ($idx -ge 0 -and $idx -lt ($user.Length - 1)) { return $user.Substring($idx + 1) }
    return $user
}

function Get-BaseVariablePath {
    param($Node)
    $x = $Node
    $guard = 0
    while ($guard -lt 20) {
        $guard++
        if ($x -is [System.Management.Automation.Language.ConvertExpressionAst]) { $x = $x.Child; continue }
        if ($x -is [System.Management.Automation.Language.IndexExpressionAst]) { $x = $x.Target; continue }
        if ($x -is [System.Management.Automation.Language.MemberExpressionAst]) { $x = $x.Expression; continue }
        if ($x -is [System.Management.Automation.Language.ParenExpressionAst]) { $x = $x.Pipeline; continue }
        break
    }
    if ($x -is [System.Management.Automation.Language.VariableExpressionAst]) { return $x.VariablePath }
    return $null
}

function Test-PlainVariableTarget {
    param($Left)
    $x = $Left
    if ($x -is [System.Management.Automation.Language.ConvertExpressionAst]) { $x = $x.Child }
    return ($x -is [System.Management.Automation.Language.VariableExpressionAst])
}

function Test-TopLevelAssignment {
    param($Node, $RootAst)
    # 只支持脚本 EndBlock 的直接语句。函数 / 脚本块 / if 内一律视为不可分析并保守 FAIL。
    if (-not ($Node.Parent -is [System.Management.Automation.Language.NamedBlockAst])) { return $false }
    return ($Node.Parent.Parent -eq $RootAst)
}

# W2 review fix: PowerShell 变量名大小写不敏感。这里只分析 $mains / $informational 的
# 「可分析子集」：顶层、未限定、单次、=、常量字符串数组。任何可能改变登记的写法
# （scoped 重绑定、Set/New-Variable、foreach 绑定、索引/成员写、++/--、方法调用、
# 函数/脚本块内同名赋值、Invoke-Expression）都保守 FAIL，不静默忽略，也不做任意
# PowerShell 解释器。限制：合法但不在该子集内的 gate 会被拒绝，而不是假装绿。
function Get-GateAssignmentInfo {
    param($Ast, [string]$Name)
    $legal = [System.Collections.Generic.List[object]]::new()
    $problems = [System.Collections.Generic.List[string]]::new()
    foreach ($a in @($Ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.AssignmentStatementAst] }, $true))) {
        $vp = Get-BaseVariablePath $a.Left
        if (-not $vp) { continue }
        if ((Get-VariableLeafName $vp) -ine $Name) { continue }
        if (-not $vp.IsUnscopedVariable) { $problems.Add("scoped assignment to `$$($vp.UserPath)"); continue }
        if (-not (Test-TopLevelAssignment $a $Ast)) { $problems.Add("non-top-level assignment to `$$Name"); continue }
        if (-not (Test-PlainVariableTarget $a.Left)) { $problems.Add("index/member assignment to `$$Name"); continue }
        if ($a.Operator -ne [System.Management.Automation.Language.TokenKind]::Equals) { $problems.Add("non-equals assignment to `$$Name"); continue }
        $legal.Add($a)
    }
    foreach ($f in @($Ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.ForEachStatementAst] }, $true))) {
        if ((Get-VariableLeafName $f.Variable.VariablePath) -ieq $Name) { $problems.Add("foreach binding of `$$Name") }
    }
    $incTokens = @(
        [System.Management.Automation.Language.TokenKind]::PlusPlus,
        [System.Management.Automation.Language.TokenKind]::MinusMinus,
        [System.Management.Automation.Language.TokenKind]::PostfixPlusPlus,
        [System.Management.Automation.Language.TokenKind]::PostfixMinusMinus
    )
    foreach ($u in @($Ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.UnaryExpressionAst] }, $true))) {
        if ($u.TokenKind -notin $incTokens) { continue }
        $vp = Get-BaseVariablePath $u.Child
        if ($vp -and ((Get-VariableLeafName $vp) -ieq $Name)) { $problems.Add("increment/decrement of `$$Name") }
    }
    foreach ($m in @($Ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.InvokeMemberExpressionAst] }, $true))) {
        $vp = Get-BaseVariablePath $m.Expression
        if ($vp -and ((Get-VariableLeafName $vp) -ieq $Name)) { $problems.Add("method call on `$$Name") }
    }
    # W2 review round2: 这是「可分析子集」，不是通用 PowerShell 解释器，也不保证任意程序的静态安全。
    # 变量写入类命令（Set/New/Remove/Clear-Variable 及常见默认别名、Set-Item/si）一律保守拒绝：
    # 目标名可能是计算值，命令名本身是字符串常量并不代表已经解析出 -Name；因此不按字面名求值。
    # New/Remove/Clear-Item 只在出现显式 variable: 路径时拒绝（同样不求值），避免误伤真实 gate 的普通 New-Item。
    foreach ($c in @($Ast.FindAll({ param($n) $n -is [System.Management.Automation.Language.CommandAst] }, $true))) {
        $cn = $c.GetCommandName()
        if (-not $cn) { continue }
        $leaf = ($cn.ToLowerInvariant() -split '\\')[-1]
        if ($leaf -in @('set-variable', 'new-variable', 'remove-variable', 'clear-variable', 'sv', 'nv', 'rv', 'clv')) {
            $problems.Add("variable command '$cn' is not analyzable; refusing to guess its target")
            continue
        }
        if ($leaf -in @('set-item', 'si')) {
            $problems.Add("item command '$cn' may write a variable; refusing to analyze")
            continue
        }
        if ($leaf -in @('new-item', 'remove-item', 'clear-item', 'ni', 'ri', 'cli')) {
            $varPath = @($c.CommandElements | Where-Object { $_ -is [System.Management.Automation.Language.StringConstantExpressionAst] -and $_.Value -match '^variable:' })
            if ($varPath.Count -gt 0) { $problems.Add("item command '$cn' writes a variable path; refusing to analyze") }
            continue
        }
        if ($leaf -in @('invoke-expression', 'iex')) { $problems.Add('dynamic expression execution') }
    }
    [pscustomobject]@{ Legal = $legal; Problems = $problems }
}
function ConvertTo-StringList {
    param($Node)
    $e = $Node
    $guard = 0
    $wrapped = $false
    while ($true) {
        $guard++
        if ($guard -gt 10) { return [pscustomobject]@{ Ok = $false; Values = @() } }
        if ($e -is [System.Management.Automation.Language.CommandExpressionAst]) { $e = $e.Expression; continue }
        if ($e -is [System.Management.Automation.Language.PipelineAst]) {
            $els = @($e.PipelineElements)
            if ($els.Count -eq 1) { $e = $els[0]; continue }
            return [pscustomobject]@{ Ok = $false; Values = @() }
        }
        if ($e -is [System.Management.Automation.Language.ArrayExpressionAst]) {
            $wrapped = $true
            $stmts = @($e.SubExpression.Statements)
            if ($stmts.Count -eq 0) { return [pscustomobject]@{ Ok = $true; Values = @() } }
            if ($stmts.Count -ne 1) { return [pscustomobject]@{ Ok = $false; Values = @() } }
            $e = $stmts[0]; continue
        }
        break
    }
    # 单元素 @('V1') 在 AST 里会被压缩成裸 StringConstantExpressionAst，不是 ArrayLiteralAst。
    if ($wrapped -and $e -is [System.Management.Automation.Language.StringConstantExpressionAst]) {
        return [pscustomobject]@{ Ok = $true; Values = @($e.Value) }
    }
    if ($e -is [System.Management.Automation.Language.ArrayLiteralAst]) {
        $vals = [System.Collections.Generic.List[string]]::new()
        foreach ($el in @($e.Elements)) {
            if ($el -is [System.Management.Automation.Language.StringConstantExpressionAst]) { $vals.Add($el.Value) }
            else { return [pscustomobject]@{ Ok = $false; Values = @() } }
        }
        return [pscustomobject]@{ Ok = $true; Values = $vals.ToArray() }
    }
    return [pscustomobject]@{ Ok = $false; Values = @() }
}
function Get-GateLibsDefault {
    param($Ast)
    if ($null -eq $Ast.ParamBlock) { return $null }
    foreach ($p in @($Ast.ParamBlock.Parameters)) {
        if ((Get-VariableLeafName $p.Name.VariablePath) -ieq 'Libs') {
            $d = $p.DefaultValue
            if ($d -is [System.Management.Automation.Language.StringConstantExpressionAst]) { return $d.Value }
            return $null
        }
    }
    return $null
}

function Read-Gate {
    $gateRel = 'tools/settings-probe/build-v-probes.ps1'
    $gatePath = Join-Path $script:Root $gateRel
    # W2 review fix: gate 路径先过 reparse / 嵌套工作树预检，避免 ParseFile 读取根外目标。
    $safeGate = Test-SafeRelativePath $gateRel
    if (-not $safeGate.Ok) {
        return [pscustomobject]@{ Exists = $true; Ok = $false; Reason = "gate path unsafe: $($safeGate.Reason)"; Ast = $null; Mains = @(); Informational = @(); VFiles = 0; JavaFiles = 0 }
    }
    if (-not [IO.File]::Exists($gatePath)) {
        return [pscustomobject]@{ Exists = $false; Ok = $false; Reason = 'build-v-probes.ps1 not found'; Ast = $null; Mains = @(); Informational = @(); VFiles = 0; JavaFiles = 0 }
    }
    $tokens = $null
    $errors = $null
    $ast = [System.Management.Automation.Language.Parser]::ParseFile($gatePath, [ref]$tokens, [ref]$errors)
    if ($errors.Count -gt 0) {
        return [pscustomobject]@{ Exists = $true; Ok = $false; Reason = "parse errors: $($errors.Count)"; Ast = $ast; Mains = @(); Informational = @(); VFiles = 0; JavaFiles = 0 }
    }
    $probeDir = Join-Path $script:Root 'tools/settings-probe'
    $vCount = if ([IO.Directory]::Exists($probeDir)) { @(Get-ChildItem -LiteralPath $probeDir -Filter 'V*.java' -File).Count } else { 0 }
    $jCount = if ([IO.Directory]::Exists($probeDir)) { @(Get-ChildItem -LiteralPath $probeDir -Filter '*.java' -File).Count } else { 0 }
    $base = [pscustomobject]@{ Exists = $true; Ok = $false; Reason = ''; Ast = $ast; Mains = @(); Informational = @(); VFiles = $vCount; JavaFiles = $jCount }
    $mInfo = Get-GateAssignmentInfo $ast 'mains'
    if ($mInfo.Problems.Count -gt 0) { $base.Reason = $mInfo.Problems[0]; return $base }
    if ($mInfo.Legal.Count -eq 0) { $base.Reason = '$mains assignment not found'; return $base }
    if ($mInfo.Legal.Count -gt 1) { $base.Reason = 'multiple assignments of $mains'; return $base }
    $mains = ConvertTo-StringList $mInfo.Legal[0].Right
    if (-not $mains.Ok) { $base.Reason = '$mains is not a constant string array'; return $base }
    if (@($mains.Values).Count -eq 0) { $base.Reason = '$mains must not be empty'; return $base }
    $uniq = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($n in @($mains.Values)) { if (-not $uniq.Add($n)) { $base.Reason = "duplicate probe registration: $n"; return $base } }

    $iInfo = Get-GateAssignmentInfo $ast 'informational'
    if ($iInfo.Problems.Count -gt 0) { $base.Reason = $iInfo.Problems[0]; return $base }
    $informational = @()
    if ($iInfo.Legal.Count -gt 1) { $base.Reason = 'multiple assignments of $informational'; return $base }
    if ($iInfo.Legal.Count -eq 1) {
        $inf = ConvertTo-StringList $iInfo.Legal[0].Right
        if (-not $inf.Ok) { $base.Reason = '$informational is not a constant string array'; return $base }
        $informational = @($inf.Values)
    }
    foreach ($n in $informational) {
        if (-not $uniq.Contains($n)) { $base.Reason = "informational probe not registered in `$mains: $n"; return $base }
    }
    $base.Ok = $true
    $base.Mains = @($mains.Values)
    $base.Informational = $informational
    $base
}

function Resolve-JavacPath {
    if (-not [string]::IsNullOrWhiteSpace($Javac)) { return [IO.Path]::GetFullPath($Javac) }
    $jh = [Environment]::GetEnvironmentVariable('JAVA_HOME')
    if (-not [string]::IsNullOrWhiteSpace($jh)) {
        $candidate = Join-Path $jh 'bin/javac.exe'
        if ([IO.File]::Exists($candidate)) { return $candidate }
    }
    $cmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($null -ne $cmd) { return $cmd.Source }
    return $null
}
function Test-Jdk {
    param([string]$Path)
    if ([string]::IsNullOrWhiteSpace($Path)) { return [pscustomobject]@{ State = 'missing'; Path = ''; Version = ''; Reason = 'javac not resolved' } }
    $full = [IO.Path]::GetFullPath($Path)
    if (-not [IO.File]::Exists($full)) { return [pscustomobject]@{ State = 'missing'; Path = $full; Version = ''; Reason = 'javac not found' } }
    $jdkHome = Split-Path -Parent (Split-Path -Parent $full)
    $release = Join-Path $jdkHome 'release'
    if (-not [IO.File]::Exists($release)) { return [pscustomobject]@{ State = 'unconfirmed'; Path = $full; Version = ''; Reason = 'adjacent release metadata not found' } }
    $text = [IO.File]::ReadAllText($release, $script:Utf8)
    $m = [regex]::Match($text, 'JAVA_VERSION\s*=\s*"([^"]+)"')
    if (-not $m.Success) { return [pscustomobject]@{ State = 'unconfirmed'; Path = $full; Version = ''; Reason = 'JAVA_VERSION missing' } }
    $version = $m.Groups[1].Value
    $parts = $version.Split('.')
    $majorText = if ($parts[0] -eq '1' -and $parts.Length -gt 1) { $parts[1] } else { $parts[0] }
    $major = 0
    if (-not [int]::TryParse($majorText, [ref]$major)) { return [pscustomobject]@{ State = 'unconfirmed'; Path = $full; Version = $version; Reason = 'JAVA_VERSION unparsable' } }
    if ($major -lt 21) { return [pscustomobject]@{ State = 'too-old'; Path = $full; Version = $version; Reason = "JDK $major < 21" } }
    return [pscustomobject]@{ State = 'ok'; Path = $full; Version = $version; Reason = '' }
}
function Test-Libs {
    param([string]$Path)
    if ([string]::IsNullOrWhiteSpace($Path)) { return [pscustomobject]@{ State = 'missing'; Path = ''; Jars = 0; Reason = 'libs path not resolved' } }
    $full = [IO.Path]::GetFullPath($Path)
    if (-not [IO.Directory]::Exists($full)) { return [pscustomobject]@{ State = 'missing'; Path = $full; Jars = 0; Reason = 'libs directory not found' } }
    $jars = @(Get-ChildItem -LiteralPath $full -Filter '*.jar' -File)
    if ($jars.Count -eq 0) { return [pscustomobject]@{ State = 'empty'; Path = $full; Jars = 0; Reason = 'no jar files' } }
    return [pscustomobject]@{ State = 'ok'; Path = $full; Jars = $jars.Count; Reason = '' }
}
function Test-BaseJar {
    param([string]$Path)
    if ([string]::IsNullOrWhiteSpace($Path)) { return [pscustomobject]@{ State = 'missing'; Path = ''; Bytes = 0; Reason = 'base jar not provided' } }
    $full = [IO.Path]::GetFullPath($Path)
    if (-not [IO.File]::Exists($full)) { return [pscustomobject]@{ State = 'missing'; Path = $full; Bytes = 0; Reason = 'base jar not found' } }
    if ([IO.Path]::GetExtension($full) -ine '.jar') { return [pscustomobject]@{ State = 'invalid'; Path = $full; Bytes = ([IO.FileInfo]::new($full)).Length; Reason = 'not a .jar file' } }
    $len = ([IO.FileInfo]::new($full)).Length
    if ($len -le 0) { return [pscustomobject]@{ State = 'empty'; Path = $full; Bytes = 0; Reason = 'base jar is empty' } }
    return [pscustomobject]@{ State = 'ok'; Path = $full; Bytes = $len; Reason = '' }
}

function Get-SafeChildFiles {
    param([string]$Dir, [string]$Filter)
    $rel = [IO.Path]::GetRelativePath($script:Root, $Dir).Replace('\', '/')
    $safe = Test-SafeRelativePath $rel
    if (-not $safe.Ok) { return [pscustomobject]@{ Ok = $false; Reason = $safe.Reason; Files = @() } }
    try {
        # W2 review fix: 缓存 / 源码扫描不跨 reparse。PS7 默认不跟随 symlink/junction，
        # 这里再过滤文件级 reparse，避免把外部 class 当成本地缓存证据。
        $files = @(Get-ChildItem -LiteralPath $Dir -Recurse -File -Filter $Filter | Where-Object { -not ($_.Attributes -band [IO.FileAttributes]::ReparsePoint) })
        return [pscustomobject]@{ Ok = $true; Reason = ''; Files = $files }
    }
    catch { return [pscustomobject]@{ Ok = $false; Reason = $_.Exception.Message; Files = @() } }
}

function Test-Cache {
    $classes = Join-Path $script:Root 'build/v2-probe/classes'
    $probe = Join-Path $script:Root 'build/v2-probe/probe'
    if (-not [IO.Directory]::Exists($classes) -or -not [IO.Directory]::Exists($probe)) {
        Add-Finding 'WARN' 'cache.missing' 'build/v2-probe cache is missing or incomplete; it is never proof of a passing gate'
        return 'missing'
    }
    $classScan = Get-SafeChildFiles $classes '*.class'
    if (-not $classScan.Ok) {
        Add-Finding 'WARN' 'cache.scan-skipped' "cache scan refused (reparse/unsafe path): $($classScan.Reason)"
        return 'unreadable'
    }
    $classFiles = @($classScan.Files)
    if ($classFiles.Count -eq 0) {
        Add-Finding 'WARN' 'cache.empty' 'build/v2-probe/classes has no class files; it is never proof of a passing gate'
        return 'empty'
    }
    $latest = ($classFiles | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1).LastWriteTimeUtc
    $srcs = [System.Collections.Generic.List[object]]::new()
    foreach ($dir in @((Join-Path $script:Root 'src/main/java'), (Join-Path $script:Root 'tools/settings-probe'))) {
        if ([IO.Directory]::Exists($dir)) {
            $srcScan = Get-SafeChildFiles $dir '*.java'
            if (-not $srcScan.Ok) {
                Add-Finding 'WARN' 'cache.scan-skipped' "source scan refused (reparse/unsafe path): $($srcScan.Reason)"
                return 'unreadable'
            }
            foreach ($f in @($srcScan.Files)) { $srcs.Add($f) }
        }
    }
    if ($srcs.Count -gt 0) {
        $newest = ($srcs | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1).LastWriteTimeUtc
        if ($latest -lt $newest) {
            Add-Finding 'WARN' 'cache.stale' 'cached classes are older than source; run the authoritative gate again'
            return 'stale'
        }
    }
    return 'ok'
}

# ---------------- 主流程 ----------------
try {
    if (@($Rest).Count -gt 0) {
        Add-Finding 'ERROR' 'args.unknown' "unknown argument(s): $($Rest -join ' ')"
        Add-Check 'args' 'error'
        Write-Result 2
    }
    $validTypes = @('observe', 'docs', 'tooling', 'source', 'refactor', 'packaging', 'behavior')
    if ($validTypes -notcontains $Type) {
        Add-Finding 'ERROR' 'args.type' "unknown type: $Type"
        Add-Check 'type' 'error'
        Write-Result 2
    }

    $script:Root = Resolve-WorkspaceRoot $Repo
    if (-not $script:Root) {
        Add-Finding 'ERROR' 'root.resolve' 'repo is not an existing Git work tree; no fallback to cwd or another repo'
        Add-Check 'root' 'error'
        Write-Result 2
    }
    Add-Check 'root' 'ok'
    $hb = Get-GitHeadBranch
    $script:Head = $hb.Head
    $script:Branch = $hb.Branch
    Add-Check 'status' 'pending'

    $contractData = $null
    if ($Contract) {
        try {
            $contractData = Read-Contract $Contract
            Add-Check 'contract' 'ok'
        }
        catch {
            Add-Finding 'ERROR' 'contract.invalid' $_.Exception.Message
            Add-Check 'contract' 'error'
            Write-Result 2
        }
    }

    $evidenceData = $null
    if ($Evidence) {
        try {
            $evidenceData = Read-Evidence $Evidence
            Add-Check 'evidence.schema' 'ok'
        }
        catch {
            Add-Finding 'ERROR' 'evidence.invalid' $_.Exception.Message
            Add-Check 'evidence.schema' 'error'
            Write-Result 2
        }
    }

    $entries = Get-StatusEntries
    $tracked = [System.Collections.Generic.List[object]]::new()
    $untracked = [System.Collections.Generic.List[object]]::new()
    foreach ($e in $entries) {
        if ($e.X -eq '?' -and $e.Y -eq '?') { $untracked.Add($e) }
        else {
            if (-not [string]::IsNullOrEmpty($e.Path)) { $tracked.Add([pscustomobject]@{ Path = $e.Path }) }
            if (-not [string]::IsNullOrEmpty($e.Original)) { $tracked.Add([pscustomobject]@{ Path = $e.Original }) }
        }
    }
    $dirtySet = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    foreach ($t in $tracked) { $null = $dirtySet.Add($t.Path) }
    $script:DirtyCount = $dirtySet.Count
    $script:UntrackedCount = $untracked.Count
    Add-Check 'status' 'ok'

    $allChangePaths = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
    foreach ($t in $tracked) { $null = $allChangePaths.Add($t.Path) }
    foreach ($u in $untracked) { $null = $allChangePaths.Add($u.Path) }

    $needGate = $Type -in @('tooling', 'source', 'refactor', 'packaging', 'behavior')
    $gate = Read-Gate
    $script:Registered = @($gate.Mains).Count
    $script:VFiles = $gate.VFiles
    $script:JavaFiles = $gate.JavaFiles
    if ($needGate) {
        if (-not $gate.Exists) { Add-Finding 'FAIL' 'gate.missing' $gate.Reason; Add-Check 'gate' 'fail' }
        elseif (-not $gate.Ok) { Add-Finding 'FAIL' 'gate.ast' $gate.Reason; Add-Check 'gate' 'fail' }
        else { Add-Check 'gate' 'ok' }
    }
    else {
        if ($gate.Exists -and -not $gate.Ok) { Add-Finding 'WARN' 'gate.ast' $gate.Reason }
        Add-Check 'gate' $(if ($gate.Ok) { 'ok' } elseif ($gate.Exists) { 'warn' } else { 'absent' })
    }

    if ($Type -in @('tooling', 'source', 'refactor', 'packaging', 'behavior')) {
        $script:CacheState = Test-Cache
    }

    $needDeps = $Type -in @('source', 'refactor', 'behavior', 'packaging')
    if ($needDeps) {
        $jdk = Test-Jdk (Resolve-JavacPath)
        $libsPath = $Libs
        if ([string]::IsNullOrWhiteSpace($libsPath)) { $libsPath = [Environment]::GetEnvironmentVariable('NEOVIDE_IDEA_LIBS') }
        if ([string]::IsNullOrWhiteSpace($libsPath) -and $gate.Ok) { $libsPath = Get-GateLibsDefault $gate.Ast }
        $libsCheck = Test-Libs $libsPath
        $script:Deps.jdk = [ordered]@{ required = $true; state = $jdk.State; path = $jdk.Path; version = $jdk.Version }
        $script:Deps.libs = [ordered]@{ required = $true; state = $libsCheck.State; path = $libsCheck.Path; jars = $libsCheck.Jars }
        if ($jdk.State -ne 'ok') { Add-Finding 'FAIL' 'deps.jdk' "$($jdk.State): $($jdk.Reason)" }
        if ($libsCheck.State -ne 'ok') { Add-Finding 'FAIL' 'deps.libs' "$($libsCheck.State): $($libsCheck.Reason)" }
        if ($Type -eq 'packaging') {
            $jar = Test-BaseJar $BaseJar
            $script:Deps.baseJar = [ordered]@{ required = $true; state = $jar.State; path = $jar.Path; bytes = $jar.Bytes }
            if ($jar.State -ne 'ok') { Add-Finding 'FAIL' 'deps.baseJar' "$($jar.State): $($jar.Reason)" }
        }
        Add-Check 'dependencies' $(if ($script:HadFail) { 'fail' } else { 'ok' })
    }

    if ($contractData) {
        if ($contractData.ExpectedBranch -cne $script:Branch) {
            Add-Finding 'FAIL' 'contract.branch' "expected branch '$($contractData.ExpectedBranch)' but current is '$($script:Branch)'"
        }
        if ($contractData.ExpectedHead -cne $script:Head.ToLowerInvariant()) {
            Add-Finding 'FAIL' 'contract.head' "expected head $($contractData.ExpectedHead) but current is $($script:Head)"
        }
        foreach ($wp in @($contractData.WriterPaths)) {
            if (-not (Test-CoveredPath $wp @($contractData.AllowedPaths))) {
                Add-Finding 'FAIL' 'contract.writer-not-allowed' "writer path not in allowedPaths: $wp"
            }
        }
        foreach ($d in @($contractData.DeclaredDirty)) {
            # W2 review fix: 声明可能是目录前缀；方向必须是「实际改动路径被声明前缀覆盖」。
            $hasChange = $false
            foreach ($p in @($allChangePaths)) {
                if (Test-CoveredPath $p @($d)) { $hasChange = $true; break }
            }
            if (-not $hasChange) {
                Add-Finding 'WARN' 'contract.declared-missing' "declaredDirty is not currently changed: $d"
            }
        }
        foreach ($p in @($dirtySet)) {
            $covered = (Test-CoveredPath $p @($contractData.AllowedPaths)) -or (Test-CoveredPath $p @($contractData.DeclaredDirty))
            if (-not $covered) { Add-Finding 'FAIL' 'contract.undeclared-dirty' "tracked change not declared/allowed: $p" }
            if (Test-CoveredPath $p @($contractData.DeclaredDirty)) { Add-Finding 'WARN' 'dirty.declared' "declared tracked change present: $p" }
            if ((Test-CoveredPath $p @($contractData.WriterPaths))) { Add-Finding 'WARN' 'writer.dirty-overlap' "writer path already dirty: $p" }
        }
        foreach ($u in $untracked) {
            if (Test-RuntimePath $u.Path) { $script:RuntimeCount++; continue }
            if (Test-DocsMarkdownPath $u.Path) {
                $script:UntrackedDocs.Add($u.Path)
                Add-Finding 'WARN' 'docs.untracked' "untracked docs file (not auto-added): $($u.Path)"
                continue
            }
            $covered = (Test-CoveredPath $u.Path @($contractData.AllowedPaths)) -or (Test-CoveredPath $u.Path @($contractData.DeclaredDirty))
            if (-not $covered) { Add-Finding 'FAIL' 'contract.untracked' "untracked production file not declared/allowed: $($u.Path)" }
            foreach ($wp in @($contractData.WriterPaths)) {
                if ($wp.Equals($u.Path, [StringComparison]::OrdinalIgnoreCase)) { Add-Finding 'WARN' 'writer.dirty-overlap' "writer path already untracked: $u.Path" }
            }
        }
        Add-Check 'contract.strict' $(if ($script:HadFail) { 'fail' } else { 'ok' })
    }
    else {
        if ($dirtySet.Count -gt 0) { Add-Finding 'WARN' 'dirty.observe' "$($dirtySet.Count) tracked change(s) in observe mode" }
        foreach ($u in $untracked) {
            if (Test-RuntimePath $u.Path) { $script:RuntimeCount++; continue }
            if (Test-DocsMarkdownPath $u.Path) {
                $script:UntrackedDocs.Add($u.Path)
                Add-Finding 'WARN' 'docs.untracked' "untracked docs file (not auto-added): $($u.Path)"
                continue
            }
            Add-Finding 'INFO' 'untracked.observe' "untracked file in observe mode: $($u.Path)"
        }
        Add-Check 'contract.strict' 'not_applied'
    }

    if ($evidenceData) {
        # W2 review fix: evidence.state 只看本块新增的 FAIL；更早的 contract/deps FAIL 不能把它染成 mismatch。
        $failBeforeEvidence = @($script:Findings | Where-Object { $_.level -eq 'FAIL' }).Count
        $script:CheckedScope = @($evidenceData.Scope)
        $rootFull = [IO.Path]::GetFullPath($evidenceData.Root)
        if (-not ([string]::Equals($rootFull.TrimEnd('\', '/'), $script:Root.TrimEnd('\', '/'), [StringComparison]::OrdinalIgnoreCase))) {
            Add-Finding 'FAIL' 'evidence.root' "evidence root '$rootFull' does not match current root '$script:Root'"
        }
        if ($evidenceData.Head -cne $script:Head.ToLowerInvariant()) {
            Add-Finding 'FAIL' 'evidence.head' "evidence head $($evidenceData.Head) does not match current head $script:Head"
        }
        if ($evidenceData.Exit -ne 0) {
            Add-Finding 'FAIL' 'evidence.exit' "evidence declares non-zero exit $($evidenceData.Exit)"
        }
        $trackedSet = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::OrdinalIgnoreCase)
        $ls = Invoke-Git $script:Root (@('ls-files', '-z', '--') + @($evidenceData.Scope))
        if ($ls.Exit -ne 0) { throw "git ls-files failed: $($ls.Err.Trim())" }
        foreach ($rel in @($ls.Out.Split([char]0) | Where-Object { $_ -ne '' })) { $null = $trackedSet.Add($rel) }
        # W2 review fix: 空展开不能绿；tracked 路径也要在哈希前过 reparse / 嵌套工作树预检。
        if ($trackedSet.Count -eq 0) { Add-Finding 'FAIL' 'evidence.scope-empty' 'evidence scope expands to no tracked files' }
        foreach ($t in @($trackedSet)) {
            $safety = Test-SafeRelativePath $t
            if (-not $safety.Ok) { Add-Finding 'FAIL' 'evidence.reparse' "tracked input path is unsafe: $t ($($safety.Reason))" }
        }
        foreach ($f in @($evidenceData.Files.Keys)) {
            if (-not $trackedSet.Contains($f)) { Add-Finding 'FAIL' 'evidence.not-tracked' "evidence lists a path that is not tracked in scope: $f" }
        }
        foreach ($t in $trackedSet) {
            if (-not $evidenceData.Files.ContainsKey($t)) { Add-Finding 'FAIL' 'evidence.scope-incomplete' "tracked input missing from evidence scope: $t" }
        }
        foreach ($f in @($evidenceData.Files.Keys)) {
            # W2 review fix: 哈希前立即重新检查父路径与文件本身；绝不通过 OpenRead 跟随 symlink。
            $safety = Test-SafeRelativePath $f
            if (-not $safety.Ok) { Add-Finding 'FAIL' 'evidence.reparse' "evidence input path is unsafe: $f ($($safety.Reason))"; continue }
            $abs = Join-Path $script:Root ($f.Replace('/', [IO.Path]::DirectorySeparatorChar))
            if (-not [IO.File]::Exists($abs)) { Add-Finding 'FAIL' 'evidence.missing-file' "evidence input is missing on disk: $f"; continue }
            $actual = Get-FileSha $abs
            if ($actual -cne $evidenceData.Files[$f]) { Add-Finding 'FAIL' 'evidence.hash' "evidence hash mismatch: $f" }
        }
        foreach ($u in $untracked) {
            if (Test-RuntimePath $u.Path) { continue }
            if (Test-CoveredPath $u.Path @($evidenceData.Scope)) {
                Add-Finding 'FAIL' 'evidence.untracked-input' "untracked input under evidence scope: $($u.Path)"
            }
        }
        # W2 review fix: status 不列 ignored 文件；只按 scope 用 ls-files 枚举，不递归全库。
        $ignored = Invoke-Git $script:Root (@('ls-files', '--others', '--ignored', '--exclude-standard', '-z', '--') + @($evidenceData.Scope))
        if ($ignored.Exit -ne 0) { throw "git ls-files --ignored failed: $($ignored.Err.Trim())" }
        foreach ($f in @($ignored.Out.Split([char]0) | Where-Object { $_ -ne '' })) {
            if (Test-RuntimePath $f) { continue }
            Add-Finding 'FAIL' 'evidence.ignored-input' "ignored input under evidence scope: $f"
        }
        $failAfterEvidence = @($script:Findings | Where-Object { $_.level -eq 'FAIL' }).Count
        $script:EvidenceObj = [ordered]@{
            state = $(if ($failAfterEvidence -gt $failBeforeEvidence) { 'mismatch' } else { 'verified' })
            self_reported = $true
            note = 'caller metadata plus declared inputs only; reparse checks are best-effort and require writers stopped; does not prove the command ran or that results are trustworthy'
        }
        Add-Check 'evidence' $script:EvidenceObj.state
    }

    Write-Result (Get-ExitCode)
}
catch {
    Add-Finding 'ERROR' 'unexpected' $_.Exception.Message
    if (-not $script:Root) { $script:Root = '' }
    Write-Result 2
}
