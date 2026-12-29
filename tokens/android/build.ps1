# Windows, PowerShell 7, JDK 21, Android SDK 35. Keep the release key outside Git.
param([string]$Out = "$HOME\Downloads", [string]$Zxing, [switch]$CreateKey)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\build-tools\35.0.0;$env:PATH"
$android = "$env:ANDROID_HOME\platforms\android-35\android.jar"
if (!(Test-Path -LiteralPath $android)) { throw 'Set ANDROID_HOME and install Android SDK 35' }
$version = (Get-Content "$PSScriptRoot\..\VERSION" -Raw).Trim()
$v = [Version]$version
$code = ($v.Major+1)*1000000 + $v.Minor*1000 + $v.Build
$work = Join-Path ([IO.Path]::GetTempPath()) ("tokens-build-" + [guid]::NewGuid().ToString('N'))
$keys = "$HOME\.android"
$store = "$keys\tokens-code-release.p12"
$pass = "$keys\tokens-code-release.dpapi"
New-Item -ItemType Directory -Force -Path $work,$Out,$keys | Out-Null
$outfile = Join-Path (Resolve-Path $Out) "Tokens-Code-$version-android.apk"
Push-Location $work
try {
  if (!$Zxing) {
    $Zxing = "$work\zxing.jar"
    Invoke-WebRequest "https://repo.maven.apache.org/maven2/com/google/zxing/core/3.6.0/core-3.6.0.jar" -OutFile $Zxing
  }
  if ((Get-FileHash $Zxing).Hash -ne '79F35EDDFE9D72B3A0C84324A712D6FD4C14263E34CFF15CB2AB1F3FAD6E5392') {throw 'ZXing checksum failed'}
  Copy-Item "$PSScriptRoot\res" . -Recurse
  New-Item -ItemType Directory -Path classes,gen,dex,res/drawable,assets | Out-Null
  Copy-Item "$PSScriptRoot\..\icon.png" res/drawable/icon.png
  Copy-Item "$PSScriptRoot\NOTICE.txt" assets
  aapt2.exe compile --dir res -o compiled.zip
  aapt2.exe link -I $android --manifest "$PSScriptRoot\AndroidManifest.xml" --min-sdk-version 28 --target-sdk-version 35 --version-code $code --version-name $version --java gen -A assets -o base.apk compiled.zip
  $src = (Get-ChildItem "$PSScriptRoot\src",gen -File -Recurse -Filter *.java).FullName
  javac.exe -encoding UTF-8 --release 11 -classpath "$android;$Zxing" -d classes $src
  jar.exe cf app.jar -C classes .
  d8.bat --release --min-api 28 --lib $android --output dex app.jar $Zxing
  jar.exe uf base.apk -C dex classes.dex
  zipalign.exe -f 4 base.apk aligned.apk
  if ($CreateKey) {
    if ((Test-Path $store) -or (Test-Path $pass)) {throw 'Signing identity already exists'}
    $bytes = [byte[]]::new(32)
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    $env:TOKENS_SIGN_PASS = [Convert]::ToBase64String($bytes)
    ConvertTo-SecureString $env:TOKENS_SIGN_PASS -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $pass
    keytool.exe -genkeypair -keystore $store -storetype PKCS12 -storepass:env TOKENS_SIGN_PASS -alias tokens -dname "CN=Tokens Code, O=Synapse Studio" -keyalg RSA -keysize 3072 -validity 10000
  }
  $env:TOKENS_SIGN_PASS = [Net.NetworkCredential]::new('',(Get-Content $pass | ConvertTo-SecureString)).Password
  apksigner.bat sign --ks $store --ks-pass env:TOKENS_SIGN_PASS --ks-key-alias tokens --out $outfile aligned.apk
  apksigner.bat verify --verbose --print-certs $outfile
  Get-FileHash $outfile | Format-List
} finally {
  Remove-Item Env:TOKENS_SIGN_PASS -ErrorAction SilentlyContinue
  Pop-Location
  if ((Split-Path $work -Leaf) -match '^tokens-build-[0-9a-f]{32}$' -and (Split-Path $work -Parent) -eq [IO.Path]::GetTempPath().TrimEnd('\')) {
    Remove-Item -LiteralPath $work -Force -Recurse
  }
}
