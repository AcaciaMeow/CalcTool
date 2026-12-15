param([string]$Proxy)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force build/deps|Out-Null
function Get-Artifact($url,$name,$hash) {
 $file="build/deps/$name"
 if((Test-Path $file) -and (!$hash -or (Get-FileHash $file -Algorithm SHA1).Hash -eq $hash)){return}
 $options=if($Proxy){@('--proxy',$Proxy)}else{@()}
 curl.exe @options -fsSL --max-time 180 --retry 2 $url -o "$file.download"
 if($LASTEXITCODE -or ($hash -and (Get-FileHash "$file.download" -Algorithm SHA1).Hash -ne $hash)){throw "$url failure"}
 Move-Item -LiteralPath "$file.download" -Destination $file -Force
}
Get-Artifact https://piston-meta.mojang.com/mc/game/version_manifest_v2.json manifest.json
$versions=(Get-Content build/deps/manifest.json -Raw|ConvertFrom-Json).versions
foreach($v in '1.12.2 1.14.4 1.15.2 1.16.5 1.17.1 1.18.2 1.19.4 1.20.1 1.20.4 1.21.1 1.21.11 26.1 26.1.1 26.1.2 26.2 26.3 26.4'.Split()){
 $item=$versions|Where-Object id -eq $v
 Get-Artifact $item.url "$v.json" $item.sha1
 $d=(Get-Content "build/deps/$v.json" -Raw|ConvertFrom-Json).downloads
 if($d.client_mappings){Get-Artifact $d.client_mappings.url "$v.txt" $d.client_mappings.sha1}
 Get-Artifact $d.client.url "$v.jar" $d.client.sha1
}
