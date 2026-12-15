#requires -Version 7
param([string]$Version='5.0.0-alpha.9')
$ErrorActionPreference='Stop'
Set-Location "$PSScriptRoot/.."
# Resource versions from Minecraft version.json, with the pre-version.json 1.12.2 format.
$formats=[ordered]@{
 '1.12.2'=3; '1.14.4'=4; '1.15.2'=5; '1.16.5'=6; '1.17.1'=7; '1.18.2'=8
 '1.19.4'=13; '1.20.1'=15; '1.20.4'=22; '1.21.1'=34
 '1.21.11'=@(75,0); '26.1'=@(84,0); '26.1.1'=@(84,0); '26.1.2'=@(84,0)
 '26.2'=@(88,0); '26.3'=@(97,1); '26.4'=@(104,0)
}
$folder=New-Item -ItemType Directory -Force -Path "build/pack-kit-$([guid]::NewGuid().ToString('N').Substring(0,8))"
$checked=0
foreach($v in $formats.Keys){
 $name="CalcTool-$v"
 $root=Join-Path $folder.FullName $name
 $lang=New-Item -ItemType Directory -Force -Path "$root/assets/calctool/lang"
 $meta=@{description="CalcTool translations ($v)"}
 if($formats[$v] -is [array]){
  $meta.min_format=$formats[$v]
  $meta.max_format=$formats[$v]
 }else{$meta.pack_format=$formats[$v]}
 @{pack=$meta}|ConvertTo-Json -Depth 5|Set-Content -Encoding utf8NoBOM "$root/pack.mcmeta"
 $legacy=$v -eq '1.12.2'
 $mods=Get-ChildItem dist -File -Filter "calctool-$Version-mc$v-*"
 if(!$mods){throw "Missing builds for $v"}
 foreach($mod in $mods){
  $zip=[IO.Compression.ZipFile]::OpenRead($mod.FullName)
  try{
   foreach($file in Get-ChildItem src/main/resources/assets/calctool/lang -Filter '*.json'){
    $code=$file.BaseName
    $filename=if($legacy){"$code.lang"}else{"$code.json"}
    $entry=$zip.GetEntry("assets/calctool/lang/$filename")
    if(!$entry){throw "$filename missing in $mod"}
    $reader=[IO.StreamReader]::new($entry.Open(),[Text.Encoding]::UTF8)
    try{$actual=$reader.ReadToEnd()}finally{$reader.Dispose()}
    $expected=Get-Content -Raw -Encoding utf8 -LiteralPath $file.FullName
    if($legacy){
     $table=$expected|ConvertFrom-Json -AsHashtable
     $expected=($table.Keys|ForEach-Object {"$_=$($table[$_])"}) -join [Environment]::NewLine
    }
    if($actual.TrimEnd() -cne $expected.TrimEnd()){throw "$filename mismatch in $mod"}
    [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,(Join-Path $lang.FullName $filename),$true)
   }
   $checked++
  }finally{$zip.Dispose()}
 }
}
Copy-Item -LiteralPath 'docs/翻译指南.md' -Destination $folder.FullName
New-Item -ItemType Directory -Force 'release'|Out-Null
$out=Join-Path $PWD.Path "release/CalcTool-$Version-translation-kit.zip"
$stream=[IO.File]::Open($out,[IO.FileMode]::Create)
$archive=[IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create,$false,[Text.Encoding]::UTF8)
try{
 foreach($file in Get-ChildItem -LiteralPath $folder.FullName -File -Recurse){
  $path=[IO.Path]::GetRelativePath($folder.FullName,$file.FullName).Replace('\','/')
  [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$file.FullName,$path)|Out-Null
 }
}finally{$archive.Dispose();$stream.Dispose()}
"Verified $checked mods. Generated $($formats.Count) templates in $out."
