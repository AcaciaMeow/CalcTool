#requires -Version 7
# SPDX-License-Identifier: MPL-2.0

param([Parameter(Mandatory)][string]$Libraries, [string]$Previous)
$ErrorActionPreference = 'Stop'
Import-Module "$PSScriptRoot/Launcher.psm1"

function Read-ArchiveJson {
    param([string]$File, [string]$Entry)

    $zip = [IO.Compression.ZipFile]::OpenRead($File)
    try {
        $item = $zip.GetEntry($Entry)
        if (!$item) { throw "Missing $Entry in $File" }
        $reader = [IO.StreamReader]::new($item.Open())
        try {
            $reader.ReadToEnd() | ConvertFrom-Json
        } finally {
            $reader.Dispose()
        }
    } finally {
        $zip.Dispose()
    }
}

# FilePackResources, MetadataSectionSerializer, PackMetadataSection in the original clients.
$classes = [ordered]@{
    '1.16.5' = @('abh', 'abn', 'abo')
    '1.18.2' = @('aey', 'afe', 'aff')
    '1.20.1' = @('ajk', 'ajx', 'ajz')
}
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../..").Path
$homeDir = Split-Path -Parent (Resolve-Path -LiteralPath $Libraries).Path
$work = New-Item -ItemType Directory -Force -Path "$root/build/gradle/integration/forge-packs"
javac -encoding UTF-8 --release 8 -Xlint:-options -d $work.FullName "$PSScriptRoot/java/ForgePackCheck.java"
if ($LASTEXITCODE) { throw 'ForgePackCheck compilation failed' }

foreach ($mc in $classes.Keys) {
    $jar = "$root/.gradle/minecraft/$mc.jar"
    $formats = (Read-ArchiveJson $jar 'version.json').pack_version
    $resource = if ($formats.resource) { $formats.resource } else { $formats }
    $mod = Get-CalcToolBuild $mc forge
    $pack = (Read-ArchiveJson $mod 'pack.mcmeta').pack
    if (!$pack.description -or $pack.pack_format -ne $resource) { throw "Wrong pack metadata for $mc" }
    if ($formats.data -and $formats.data -ne $resource) {
        if ($pack.'forge:resource_pack_format' -ne $resource -or $pack.'forge:data_pack_format' -ne $formats.data) {
            throw "Wrong Forge formats for $mc"
        }
    }
    if (!(Read-ArchiveJson $mod 'calctool.mixins.json').minVersion) { throw "No minVersion for $mc" }

    $classpath = @($work.FullName, $jar)
    $profile = Join-Path $homeDir "versions/$mc Forge/$mc Forge.json"
    foreach ($lib in (Get-Content -Raw -LiteralPath $profile | ConvertFrom-Json).libraries) {
        if (!$lib.downloads.artifact.path) { continue }
        $path = Join-Path $Libraries $lib.downloads.artifact.path
        if (Test-Path -LiteralPath $path) { $classpath += (Resolve-Path -LiteralPath $path).Path }
    }
    $params = $classes[$mc] + @($resource, $mod)
    if ($Previous) {
        $old = @(Get-ChildItem -LiteralPath $Previous -File -Filter "*-mc$mc-forge.jar")
        if ($old.Count -ne 1) { throw "Expected exactly one previous Forge artifact for $mc" }
        $params += $old[0].FullName
    }
    Push-Location -LiteralPath $work.FullName
    try {
        java '-Djava.awt.headless=true' -cp ($classpath -join ';') calctooltest.ForgePackCheck @params
        if ($LASTEXITCODE) { throw "Pack read failed for $mc" }
    } finally {
        Pop-Location
    }
}
