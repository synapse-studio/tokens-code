# Run on clean master. Builds a new merge commit in a temporary Git index.
param([string]$Tag, [switch]$Apply)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
function Invoke-SourceGit {
  $result = & git @args
  if ($LASTEXITCODE) {throw "Git failed: $args"}
  return $result
}
$old = (Get-Content tokens/UPSTREAM -Raw).Trim()
if (!$Tag) {
  $Tag = gh api repos/pingdotgg/t3code/releases/latest --jq .tag_name
  if ($LASTEXITCODE) {throw "Specify a stable upstream tag or sign into gh"}
}
if ($Tag -notmatch '^v\d+\.\d+\.\d+$' -or [version]$Tag.Substring(1) -lt [version]$old.Substring(1)) {
  throw "Expected a stable version at or after $old"
}
if ($Tag -eq $old) {Write-Host "Already on $old"; return}
if ((Invoke-SourceGit branch --show-current) -ne 'master' -or (Invoke-SourceGit status --porcelain)) {
  throw 'Start on clean master'
}
if ($env:GIT_INDEX_FILE) {throw 'Use the standard Git index'}
$head = Invoke-SourceGit rev-parse HEAD
$upstream = 'https://github.com/pingdotgg/t3code.git'
Invoke-SourceGit fetch --no-tags --depth=1 $upstream "refs/tags/$Tag"
$target = Invoke-SourceGit rev-parse 'FETCH_HEAD^{commit}'
$prior = git rev-parse --verify --quiet "refs/tags/$old^{commit}"
if (!$prior) {
  Invoke-SourceGit fetch --no-tags --depth=1 $upstream "refs/tags/${old}:refs/tags/$old"
  $prior = Invoke-SourceGit rev-parse "refs/tags/$old^{commit}"
}
$custom = @(Invoke-SourceGit diff --name-only $prior $head | Where-Object {$_ -notmatch '^(\.github/(upstream-)?workflows/|tokens/|README\.md$|knip\.jsonc$)'})
if ($custom.Count) {throw "Move local work under tokens/ first: $custom"}
foreach ($p in @('tokens','.github/upstream-workflows')) {
  if (Invoke-SourceGit ls-tree $target '--' $p) {throw "Upstream now owns $p. Review before merging"}
}
Invoke-SourceGit diff --shortstat $prior $target
Invoke-SourceGit diff --stat $prior $target '--' apps/desktop/src/app/DesktopApp.ts apps/desktop/src/preload.ts scripts/build-desktop-artifact.ts apps/web/src/components/sidebar/SidebarChrome.tsx .github/workflows/release-desktop.yml
Write-Host "https://github.com/pingdotgg/t3code/compare/$old...$Tag"
Write-Host "Target $target"
if (!$Apply) { Write-Host "Review changes, then run ./tokens/sync.ps1 -Tag $Tag -Apply"; return }
$index = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
try {
  $env:GIT_INDEX_FILE=$index
  Invoke-SourceGit read-tree $target
  # Carry only the extra workflow search path. Reject upstream conflicts.
  Invoke-SourceGit diff "--output=$index.patch" $prior $head '--' knip.jsonc
  if ((Get-Item -LiteralPath "$index.patch").Length) {
    Invoke-SourceGit apply --cached "$index.patch"
  }
  Invoke-SourceGit restore --source=HEAD --staged '--' .github/workflows
  Invoke-SourceGit read-tree --prefix=.github/upstream-workflows/ "${target}:.github/workflows"
  Invoke-SourceGit read-tree --prefix=tokens/ 'HEAD:tokens'
  Invoke-SourceGit restore --source=HEAD --staged '--' README.md
  foreach ($entry in @('UPSTREAM','VERSION')) {
    $value = if ($entry -eq 'UPSTREAM') {$Tag} else {$Tag.Substring(1)}
    $blob = ($value | git hash-object -w --stdin)
    if ($LASTEXITCODE) {throw 'Version write failed'}
    Invoke-SourceGit update-index --add --cacheinfo "100644,$blob,tokens/$entry"
  }
  $tree = Invoke-SourceGit write-tree
  $commit = Invoke-SourceGit commit-tree $tree -p $head -p $target -m "chore(upstream): import $Tag and retain Windows integration"
}
finally {
  Remove-Item Env:GIT_INDEX_FILE
  if (Test-Path -LiteralPath "$index.patch") {Remove-Item -LiteralPath "$index.patch"}
  if (Test-Path -LiteralPath $index) {Remove-Item -LiteralPath $index}
}
if ((Invoke-SourceGit rev-parse HEAD) -ne $head -or (Invoke-SourceGit status --porcelain)) {
  throw 'Worktree changed during preparation'
}
$known = git rev-parse --verify --quiet "refs/tags/$Tag^{commit}"
if (!$known) {Invoke-SourceGit tag $Tag $target}
elseif ($known -ne $target) {throw 'Tag changed upstream'}
Invoke-SourceGit merge --ff-only --quiet $commit
Write-Host "Local master updated. Review, then push master to trigger the Windows build."
