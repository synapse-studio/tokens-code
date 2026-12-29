param([Parameter(Mandatory)][string]$Unsigned,[Parameter(Mandatory)][string]$SHA256,[string]$Out="$HOME\Downloads")
$ErrorActionPreference="Stop"
$PSNativeCommandUseErrorActionPreference=$true
$env:PATH="$env:JAVA_HOME\bin;$env:ANDROID_HOME\build-tools\35.0.0;$env:PATH"
$version=(Get-Content "$PSScriptRoot\VERSION" -Raw).Trim()
$store="$HOME\.android\tokens-code-release.p12"
$pass="$HOME\.android\tokens-code-release.dpapi"
$expectedCert="809695522a0856ff80b37abf0a2a0b9d66cab22ffd8f9ee584a285efe5898380"
if($SHA256 -notmatch '^[a-f0-9]{64}$' -or (Get-FileHash -LiteralPath $Unsigned).Hash -ne $SHA256){throw 'Unexpected unsigned APK. Check the Actions summary.'}
$info = (aapt2.exe dump badging $Unsigned) -join [Environment]::NewLine
if(!$info.Contains("package: name='studio.synapse.tokenscode'") -or !$info.Contains("versionName='$version'") -or $info.Contains("application-debuggable")) {throw 'Unexpected Android package'}
if(!(Test-Path -LiteralPath $Out)) {New-Item -ItemType Directory -Path $Out | Out-Null}
$name="Tokens-Code-$version-android.apk"
$apk=Join-Path $Out $name
if(Test-Path -LiteralPath $apk){throw 'Build in a new directory to preserve the previous APK'}
zipalign.exe -c -P 16 4 $Unsigned
$work = Join-Path ([IO.Path]::GetTempPath()) ("tokens-android-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $work | Out-Null
$staged=Join-Path $work 'configured.apk'
$aligned=Join-Path $work 'aligned.apk'
try {
 # The native Expo Observe module reads the project identifier before JS starts.
 # Keep the fork's local ID and reserved .invalid endpoint. Drop unrelated iOS extension metadata.
 Copy-Item -LiteralPath $Unsigned -Destination $staged
 $zip=[IO.Compression.ZipFile]::Open($staged,[IO.Compression.ZipArchiveMode]::Update)
 try {
   $entry=$zip.GetEntry('assets/app.config')
   $reader=[IO.StreamReader]::new($entry.Open())
   try { $cfg=$reader.ReadToEnd() | ConvertFrom-Json -AsHashtable } finally {$reader.Dispose()}
   if ($cfg.android.package -ne 'studio.synapse.tokenscode' -or $cfg.updates.enabled -ne $false) {throw 'Check native configuration'}
   $cfg.extra=Get-Content "$PSScriptRoot\extra.json" -Raw | ConvertFrom-Json -AsHashtable
   if ($cfg.extra.eas.observe.endpointUrl -ne 'https://observe.invalid' -or !$cfg.extra.eas.projectId) {throw 'Check offline diagnostics configuration'}
   $bytes=[Text.Encoding]::UTF8.GetBytes(($cfg|ConvertTo-Json -Depth 80 -Compress))
   $stream=$entry.Open()
   try {$stream.SetLength(0); $stream.Write($bytes,0,$bytes.Length)} finally {$stream.Dispose()}
 } finally {$zip.Dispose()}
 zipalign.exe -P 16 4 $staged $aligned
 zipalign.exe -c -P 16 4 $aligned
 $env:TOKENS_SIGN_PASS=[Net.NetworkCredential]::new('',(Get-Content $pass | ConvertTo-SecureString)).Password
 apksigner.bat sign --ks $store --ks-pass env:TOKENS_SIGN_PASS --ks-key-alias tokens --out $apk $aligned
} finally {
 Remove-Item Env:TOKENS_SIGN_PASS -ErrorAction SilentlyContinue
 foreach($temp in $staged,$aligned){if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp}}
 if(Test-Path -LiteralPath $work){Remove-Item -LiteralPath $work}
}
$verify=apksigner.bat verify --verbose --print-certs $apk
if(!($verify -match "certificate SHA-256 digest: $expectedCert$")){throw 'Wrong signing certificate'}
$verify | Select-String 'Verifies|certificate SHA-256|scheme \(APK'
$sum=(Get-FileHash -LiteralPath $apk).Hash.ToLowerInvariant()
"$sum  $name" | Set-Content -LiteralPath "$apk.sha256" -Encoding ascii
Write-Output "$sum  $name"
