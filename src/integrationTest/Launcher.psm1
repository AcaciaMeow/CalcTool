# SPDX-License-Identifier: MPL-2.0

# Helpers for the optional Windows integration checks. All writes go to build/.
function Get-CalcToolBuild {
    param([string]$Version, [string]$Loader)

    $dist = Join-Path $PSScriptRoot '../../dist'
    $mods = @(Get-ChildItem -LiteralPath $dist -File -Filter "calctool-*-mc$Version-$Loader.jar")
    if ($mods.Count -ne 1) {
        throw "Expected one $Version $Loader build in dist/. Run gradlew buildAndGather first."
    }
    $mods[0].FullName
}

function Get-LauncherLibraries {
    param([string]$Root, [object[]]$Libraries)

    foreach ($item in $Libraries) {
        # Use launcher coordinates. Native classifiers are not needed in headless mode.
        $parts = $item.name.Split(':')
        if ($parts.Length -ne 3) { continue }
        $group, $artifact, $version = $parts
        $path = Join-Path $Root "$($group.Replace('.', '/'))/$artifact/$version/$artifact-$version.jar"
        if (Test-Path -LiteralPath $path -PathType Leaf) { $path }
    }
}

Export-ModuleMember -Function Get-CalcToolBuild, Get-LauncherLibraries
