#requires -Version 7
param([Parameter(Mandatory)][string]$Libraries,[string]$Previous)
$ErrorActionPreference='Stop'
Set-Location "$PSScriptRoot/.."
# FilePackResources, MetadataSectionSerializer, PackMetadataSection
$classes=[ordered]@{'1.16.5'=@('abh','abn','abo');'1.18.2'=@('aey','afe','aff');'1.20.1'=@('ajk','ajx','ajz')}
function Read-ArchiveJson($file,$entry){
 $zip=[IO.Compression.ZipFile]::OpenRead($file)
 try{
  $item=$zip.GetEntry($entry)
  if(!$item){throw "Missing $entry in $file"}
  $stream=[IO.StreamReader]::new($item.Open())
  try{return ($stream.ReadToEnd()|ConvertFrom-Json)}finally{$stream.Dispose()}
 }finally{$zip.Dispose()}
}
$out=New-Item -ItemType Directory -Force build/forge-pack-check
javac -encoding UTF-8 --release 8 -Xlint:-options -d $out.FullName tests/ForgePackCheck.java
if($LASTEXITCODE){throw 'Test compilation failed'}
foreach($v in $classes.Keys){
 $jar=(Resolve-Path "build/deps/$v.jar").Path
 $formats=(Read-ArchiveJson $jar 'version.json').pack_version
 $resource=if($formats.resource){$formats.resource}else{$formats}
 $filter="*-mc$v-forge.jar"
 $mod=(Get-ChildItem dist -File -Filter $filter|Sort-Object LastWriteTime -Descending|Select-Object -First 1).FullName
 $pack=(Read-ArchiveJson $mod 'pack.mcmeta').pack
 if(!$pack.description -or $pack.pack_format -ne $resource){throw "Wrong pack metadata $v"}
 if($formats.data -and $formats.data -ne $resource){
  if($pack.'forge:resource_pack_format' -ne $resource -or $pack.'forge:data_pack_format' -ne $formats.data){throw "Wrong Forge formats $v"}
 }
 if(!(Read-ArchiveJson $mod 'calctool.mixins.json').minVersion){throw "No minVersion $v"}
 $cp=@($out.FullName,$jar)
 foreach($lib in (Get-Content -Raw "build/deps/$v.json"|ConvertFrom-Json).libraries){
  if(!$lib.downloads.artifact.path){continue}
  $path=Join-Path $Libraries $lib.downloads.artifact.path
  if(Test-Path -LiteralPath $path){$cp+=(Resolve-Path -LiteralPath $path).Path}
 }
 $params=$classes[$v]+@($resource,$mod)
 if($Previous){
  $old=Get-ChildItem -LiteralPath $Previous -File -Filter $filter
  if(@($old).Count -ne 1){throw "Expected one pre-fix Forge artifact for $v"}
  $params+=$old.FullName
 }
 Push-Location $out.FullName
 try{
  java '-Djava.awt.headless=true' -cp ($cp -join ';') calctooltest.ForgePackCheck @params
  if($LASTEXITCODE){throw "Pack read failed $v"}
 }finally{Pop-Location}
}
