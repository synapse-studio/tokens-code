# Isolated GitHub Windows runner only.
$ErrorActionPreference='Stop'
if ($env:GITHUB_ACTIONS -ne 'true' -or $env:RUNNER_ENVIRONMENT -ne 'github-hosted') {throw 'Use a disposable Windows runner'}
$file = (Get-Item release/Tokens-Code-*-x64.exe).FullName
$stage = Join-Path $env:RUNNER_TEMP 'tokens-smoke'
7z e "$file" 'app-64.7z' -r "-o$stage" -y | Out-Null
if ($LASTEXITCODE) {throw 'Could not extract installer'}
7z x "$stage/app-64.7z" "-o$stage/app" -y | Out-Null
if ($LASTEXITCODE) {throw 'Could not extract desktop'}
Get-ChildItem "$stage/app" -File -Recurse | Group-Object Extension | Sort-Object Count -Descending | Format-Table Count,Name
$exe=Get-Item "$stage/app/Tokens Code (Beta).exe"
$proc=Start-Process -FilePath $exe.FullName -ArgumentList '--remote-debugging-port=19279' -WindowStyle Hidden -PassThru
try {
  for($i=0;$i -lt 60;$i++){
    if ($proc.HasExited) {throw 'Desktop terminated early'}
    try {$pages=Invoke-RestMethod 'http://127.0.0.1:19279/json/list' -TimeoutSec 2} catch {$pages=@()}
    if ($pages | Where-Object { $_.title -eq 'Tokens Code' -and $_.url -like '*tokens/index.html' }) { break }
    Start-Sleep -Seconds 1
  }
  if ($i -eq 60) {throw 'No account window'}
  node tokens/smoke.cjs
  if ($LASTEXITCODE) {throw 'Account smoke test failed'}
} finally {
  if (!$proc.HasExited) {[void]$proc.CloseMainWindow()}
}
