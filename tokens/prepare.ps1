# Run in a disposable, clean checkout. Fail on drift instead of silently publishing upstream.
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
function Update-Source([string]$Path, [string]$Find, [string]$Replacement) {
  $full = (Resolve-Path -LiteralPath $Path).Path
  $original = [IO.File]::ReadAllText($full)
  if (!$original.Contains($Find)) { throw "Review upstream change in $Path ($Find)" }
  [IO.File]::WriteAllText($full,$original.Replace($Find,$Replacement),[Text.UTF8Encoding]::new($false))
}
$app = 'apps/desktop/src/app'
Update-Source "$app/DesktopApp.ts" 'yield* logStartupInfo("app ready");' 'yield* Effect.promise(() => (globalThis as typeof globalThis & {tokensLogin: () => Promise<void>}).tokensLogin());'
Update-Source "$app/DesktopLegacyLocalStorage.ts" 'const V1_PROFILE_NAMES = ["T3 Code (Alpha)", "t3code"];' 'const V1_PROFILE_NAMES: string[] = [];'
Update-Source "$app/DesktopUserData.ts" '"t3code-v2"' '"tokens-code-profile"'
Update-Source "$app/DesktopUserData.ts" '"t3code", "Local State"' '"tokens-code-legacy", "Local State"'
Update-Source "$app/DesktopEnvironment.ts" 'com.t3tools.t3code' 'studio.synapse.tokenscode'
Update-Source "$app/DesktopStatePaths.ts" '".t3"' '".tokens-code"'
Update-Source 'apps/desktop/src/preload.ts' 'import { exposeClerkBridge } from "@clerk/electron/preload";' ''
Update-Source 'apps/desktop/src/preload.ts' 'exposeClerkBridge({ passkeys: true });' 'window.addEventListener("tokens-account", () => ipcRenderer.send("tokens:show"));'
Update-Source 'apps/web/src/components/sidebar/SidebarChrome.tsx' '<SidebarBrand onBackdrop={backdropVariant !== null} />' '<SidebarBrand onBackdrop={backdropVariant !== null} />{isElectron && <button type="button" className="no-drag rounded-md px-2 py-1 text-xs text-muted-foreground hover:bg-accent" style={{ WebkitAppRegion: "no-drag" } as React.CSSProperties} onClick={() => window.dispatchEvent(new Event("tokens-account"))}>Аккаунт</button>}'
Update-Source 'apps/web/src/components/sidebar/SidebarChrome.tsx' '{"Code"}' '{"Tokens Code"}'
Update-Source 'apps/web/src/components/sidebar/SidebarChrome.tsx' 'aria-label="T3"' 'aria-label="Tokens"'
Update-Source 'apps/web/src/components/T3Wordmark.tsx' 'viewBox="15.5309 37 94.3941 56.96"' 'viewBox="0 0 42 42"'
Update-Source 'apps/web/src/components/T3Wordmark.tsx' '<path d={T3_WORDMARK_PATH} fill="currentColor" />' '<path d="M17 11 7 21l10 10M25 11l10 10-10 10" fill="none" stroke="currentColor" strokeWidth="4"/>'
# The native Windows packager emits more loose files than the upstream Linux cross-build.
# Keep the size guard finite, and retain every sidecar, executable and native module test.
Update-Source 'scripts/build-desktop-artifact.ts' 'WINDOWS_PACKAGED_PAYLOAD_FILE_LIMIT = 90;' 'WINDOWS_PACKAGED_PAYLOAD_FILE_LIMIT = 400;'
Update-Source 'scripts/build-desktop-artifact.ts' 'com.t3tools.t3code' 'studio.synapse.tokenscode'
Update-Source 'scripts/build-desktop-artifact.ts' 'name: "t3code",' 'name: "tokens-code",'
Update-Source 'scripts/build-desktop-artifact.ts' 'homepage: "https://t3.codes"' 'homepage: "https://github.com/synapse-studio/tokens-code"'
Update-Source 'scripts/build-desktop-artifact.ts' 'author: "T3 Tools"' 'author: "Synapse Studio"'
Update-Source 'scripts/build-desktop-artifact.ts' 'T3-Code-' 'Tokens-Code-'

foreach ($file in @('apps/desktop/package.json','apps/desktop/resources/installer.nsh','apps/web/index.html','scripts/build-desktop-artifact.ts')) {
  Update-Source $file 'T3 Code' 'Tokens Code'
}
Get-ChildItem apps/desktop/src,apps/web/src -File -Recurse -Include *.ts,*.tsx,*.json | Where-Object { $_.Name -notmatch '\.test\.' } | ForEach-Object {
  $source = [IO.File]::ReadAllText($_.FullName)
  if ($source.Contains('T3 Code')) {
    [IO.File]::WriteAllText($_.FullName, $source.Replace('T3 Code','Tokens Code'),[Text.UTF8Encoding]::new($false))
  }
}
Copy-Item tokens/icon.ico assets/prod/t3-black-windows.ico
Copy-Item tokens/icon.ico apps/web/public/favicon.ico
foreach($file in 'apple-touch-icon.png','favicon-16x16.png','favicon-32x32.png','icon-192x192.png','icon-512x512.png') {
  Copy-Item tokens/icon.png "apps/web/public/$file"
}
