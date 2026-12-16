#requires -Version 7
# Embed the local config path only in the standalone executable, never in source.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$build = Join-Path $root 'build'
New-Item -ItemType Directory -Force -Path $build | Out-Null
$config = Join-Path $PSScriptRoot 'instances.txt'
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$resource = Join-Path $build 'updater-config-path.txt'
try {
    Set-Content -LiteralPath $resource -Value $config -Encoding utf8NoBOM
    & $compiler /nologo /optimize+ /target:exe "/resource:$resource,default-config" "/out:$build\CalcToolUpdater.exe" "$PSScriptRoot\CalcToolUpdater.cs"
    if ($LASTEXITCODE) { throw 'CalcToolUpdater compilation failed' }
} finally {
    Remove-Item -LiteralPath $resource -ErrorAction SilentlyContinue
}
