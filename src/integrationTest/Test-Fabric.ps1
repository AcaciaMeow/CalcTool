#requires -Version 7
# SPDX-License-Identifier: MPL-2.0

param(
    [Parameter(Mandatory)][string]$Instances,
    [string]$Version,
    [switch]$NewLoader,
    [string]$JavaRoot = "$env:ProgramFiles/Java"
)
$ErrorActionPreference = 'Stop'
Import-Module "$PSScriptRoot/Launcher.psm1"

function Get-FabricLibraries {
    param([System.IO.FileInfo]$Profile, [switch]$ReplaceLoader)

    $profileRoot = $Profile.Directory.Parent.Parent.FullName
    $libraries = (Get-Content -LiteralPath $Profile.FullName -Raw | ConvertFrom-Json).libraries
    if ($ReplaceLoader) {
        # Keep the game's original dependencies. Swap only Loader, Mixin and ASM.
        $other = Join-Path $profileRoot 'versions/1.18.2 Fabric/1.18.2 Fabric.json'
        $new = (Get-Content -LiteralPath $other -Raw | ConvertFrom-Json).libraries
        $replace = '^(net.fabricmc:(fabric-loader|sponge-mixin)|org.ow2.asm:)'
        $libraries = @($libraries | Where-Object name -NotMatch $replace) +
            @($new | Where-Object name -Match $replace)
    }
    Get-LauncherLibraries -Root "$profileRoot/libraries" -Libraries $libraries
}

function Get-TestJava {
    param([string]$Minecraft)

    if ($Minecraft -in '1.14.4', '1.15.2', '1.16.5') { return 'dragonwell-8' }
    if ($Minecraft -like '26.*') { return 'zulu25' }
    if ($Minecraft -like '1.21.*') { return 'zulu21' }
    return 'zulu17'
}

$homeDir = (Resolve-Path -LiteralPath $Instances).Path
$patterns = @("$homeDir/*/versions/*/* Fabric.json")
if (Test-Path -LiteralPath "$homeDir/versions") {
    $patterns += "$homeDir/versions/*/* Fabric.json"
}
$profiles = Get-ChildItem -Path $patterns -File | Where-Object {
    $_.Directory.Parent.Parent.Name -ne '.minecraft' -and $_.Directory.Parent.Name -eq 'versions'
}

$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../..").Path
$versions = (Get-Content -Raw -LiteralPath "$root/settings.json" | ConvertFrom-Json).versions
$targets = $versions | Where-Object {
    $config = Get-Content -Raw -LiteralPath "$root/versions/$_/gradle.properties" | ConvertFrom-StringData
    'fabric' -in $config.loaders.Split(',') -and (!$NewLoader -or $config.fabric_loader -eq '0.14.25')
}
if ($Version) {
    $requested = $Version.Split(',').Trim()
    foreach ($mc in $requested) {
        if ($mc -notin $targets) { throw "Unsupported Fabric test target $mc" }
    }
    $targets = $requested
}

$work = New-Item -ItemType Directory -Force -Path "$root/build/gradle/integration/knot"
$cache = Join-Path $root '.gradle/minecraft'
javac -encoding UTF-8 -Xlint:-options --release 8 -proc:none -cp "$cache/fabric-loader-0.14.25.jar" -d "$work/classes" "$PSScriptRoot/java/KnotSmoke.java"
if ($LASTEXITCODE) { throw 'KnotSmoke compilation failed' }

$failures = @()
foreach ($mc in $targets) {
    # These client jars share a launcher library list but have different game classes.
    $profileVersion = if ($mc -in '26.1', '26.1.1', '26.2') { '26.1.2' } else { $mc }
    $profile = $profiles | Where-Object BaseName -eq "$profileVersion Fabric" |
        Sort-Object { if ($_.Directory.Parent.Parent.Name -in '低版本', '高版本') { 0 } else { 1 } } |
        Select-Object -First 1
    if (!$profile) { throw "Missing Fabric profile for $mc" }

    $classpath = @("$work/classes", "$cache/$mc.jar")
    $classpath += Get-FabricLibraries -Profile $profile -ReplaceLoader:$NewLoader
    $dir = if ($NewLoader) { "$work/$mc-new-loader" } else { "$work/$mc" }
    New-Item -ItemType Directory -Force -Path "$dir/mods" | Out-Null
    Copy-Item -LiteralPath (Get-CalcToolBuild $mc fabric) -Destination "$dir/mods/calctool.jar" -Force

    $java = Join-Path $JavaRoot "$(Get-TestJava $mc)/bin/java.exe"
    $chat = if ($mc -like '26.*') { 'net.minecraft.client.gui.screens.ChatScreen' } else { 'net.minecraft.class_408' }
    Push-Location -LiteralPath $dir
    try {
        & $java -Xmx1G '-Djava.awt.headless=true' -cp ($classpath -join ';') KnotSmoke $chat *> smoke.log
        $exitCode = $LASTEXITCODE
        if ($exitCode -or !(Select-String -LiteralPath smoke.log -Pattern 'CALCTOOL PASS' -Quiet)) {
            $failures += $mc
        }
        "$mc exit=$exitCode"
        Select-String -LiteralPath smoke.log -Pattern 'CALCTOOL PASS|Caused by:|^java.lang.' |
            Select-Object -Last 4 -ExpandProperty Line
    } finally {
        Pop-Location
    }
}
if ($failures.Count) { throw "Fabric smoke check failed for $failures" }
