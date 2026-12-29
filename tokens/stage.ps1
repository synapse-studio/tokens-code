$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
$dist = 'apps/desktop/dist-electron'
Copy-Item tokens/account "$dist/tokens" -Recurse
$boot = (Resolve-Path "$dist/boot.cjs").Path
$source = [IO.File]::ReadAllText($boot)
if (!$source.Contains('main.cjs') -or ![IO.File]::ReadAllText((Resolve-Path "$dist/main.cjs").Path).Contains('tokensLogin')) { throw 'Review desktop startup changes' }
$head = @"
process.env.T3CODE_HOME = require("node:path").join(require("node:os").homedir(), ".tokens-code");
process.env.T3CODE_DISABLE_AUTO_UPDATE="true";
process.env.T3CODE_PORT="4873";
globalThis.tokensLogin=require("./tokens/auth.cjs").connect;
"@
[IO.File]::WriteAllText($boot,$head+[char]10+$source,[Text.UTF8Encoding]::new($false))
