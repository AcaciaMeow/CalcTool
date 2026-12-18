#requires -Version 7
# SPDX-License-Identifier: MPL-2.0

param([Parameter(Mandatory)][string]$InstanceJson)
$ErrorActionPreference = 'Stop'
Import-Module "$PSScriptRoot/Launcher.psm1"

$profile = Get-Item -LiteralPath $InstanceJson
$metadata = Get-Content -Raw -LiteralPath $profile.FullName | ConvertFrom-Json
$mc = $metadata.clientVersion ?? ($profile.BaseName -replace ' Fabric$', '')
if ($mc -notmatch '^26\.\d+(?:\.\d+)?$') { throw "Expected a 26.x Fabric profile, got $mc" }
$homeDir = $profile.Directory.Parent.Parent.FullName
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../..").Path
$mod = Get-CalcToolBuild $mc fabric
$classpath = @($mod, "$root/.gradle/minecraft/$mc.jar")
$classpath += Get-LauncherLibraries -Root "$homeDir/libraries" -Libraries $metadata.libraries

$version = (Get-Content -Raw -LiteralPath "$root/gradle.properties" | ConvertFrom-StringData).mod_version
$kit = "$root/build/gradle/distributions/CalcTool-$version-translation-kit.zip"
if (!(Test-Path -LiteralPath $kit)) { throw 'Run gradlew translationKit first' }
$work = New-Item -ItemType Directory -Force -Path "$root/build/gradle/integration/resource-packs/$mc"
Push-Location -LiteralPath $work.FullName
try {
    $options = @('-Djava.awt.headless=true', '-Dfile.encoding=UTF-8', "-Djava.io.tmpdir=$work")
    java @options -cp ($classpath -join ';') "$PSScriptRoot/java/ResourcePacks.java" $mod $kit
    if ($LASTEXITCODE) { throw 'Resource pack check failed' }
} finally {
    Pop-Location
}
