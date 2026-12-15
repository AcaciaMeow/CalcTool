#requires -Version 7
param([string]$LiteLoader,[string]$Proxy,[switch]$Record)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force build/deps,build/proxy|Out-Null
$items=[ordered]@{}
$forge="https://maven.minecraftforge.net"
$neo="https://maven.neoforged.net/releases/net/neoforged"
$fabric="https://maven.fabricmc.net/net/fabricmc"
$mc="https://libraries.minecraft.net"
$central="https://repo.maven.apache.org/maven2"
foreach($a in 'asm','asm-commons','asm-tree'){$items["deps/$a-9.9.1.jar"]="$central/org/ow2/asm/$a/9.9.1/$a-9.9.1.jar"}
foreach($p in @(
 "com/mojang/authlib/1.5.25/authlib-1.5.25.jar"
 "com/mojang/brigadier/1.3.10/brigadier-1.3.10.jar"
 "com/mojang/datafixerupper/8.0.16/datafixerupper-8.0.16.jar"
 "org/lwjgl/lwjgl/lwjgl/2.9.4-nightly-20150209/lwjgl-2.9.4-nightly-20150209.jar"
 "org/apache/commons/commons-lang3/3.5/commons-lang3-3.5.jar"
 "com/google/guava/guava/33.5.0-jre/guava-33.5.0-jre.jar"
 "org/joml/joml/1.10.8/joml-1.10.8.jar"
)){$items['deps/'+$p.Split('/')[-1]]="$mc/$p"}
$items['deps/fastutil.jar']="$central/it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar"
$items['deps/lite.jar']=$LiteLoader
$items['deps/mergetool-2.0.0-api.jar']="$neo/mergetool/2.0.0/mergetool-2.0.0-api.jar"
$items['deps/srgutils-0.5.6.jar']="$forge/net/minecraftforge/srgutils/0.5.6/srgutils-0.5.6.jar"
$items['deps/fabric-loader-0.14.25.jar']="$fabric/fabric-loader/0.14.25/fabric-loader-0.14.25.jar"
$items['deps/sponge-mixin-0.12.5+mixin.0.8.5.jar']="$fabric/sponge-mixin/0.12.5+mixin.0.8.5/sponge-mixin-0.12.5+mixin.0.8.5.jar"
$items['deps/forge-1.12.2-14.23.5.2860.jar']="$forge/net/minecraftforge/forge/1.12.2-14.23.5.2860/forge-1.12.2-14.23.5.2860-universal.jar"
$items['proxy/forge-1.16.5-36.2.34-universal.jar']="$forge/net/minecraftforge/forge/1.16.5-36.2.34/forge-1.16.5-36.2.34-universal.jar"
$items['proxy/mcp-1.12.2-srg.zip']="$forge/de/oceanlabs/mcp/mcp/1.12.2/mcp-1.12.2-srg.zip"
foreach($v in '1.16.5-20210115.111550','1.18.2-20220404.173914','1.20.1-20230612.114412'){
 $dir=if($v.StartsWith('1.16.5')){'proxy'}else{'deps'}
 $items["$dir/mcp_config-$v.zip"]="$forge/de/oceanlabs/mcp/mcp_config/$v/mcp_config-$v.zip"
}
foreach($v in '1.18.2-40.3.12','1.20.1-47.4.23'){
 $items["deps/javafmllanguage-$v.jar"]="$forge/net/minecraftforge/javafmllanguage/$v/javafmllanguage-$v.jar"
}
$items['deps/loader-4.0.44.jar']="$neo/fancymodloader/loader/4.0.44/loader-4.0.44.jar"
$items['proxy/loader-11.0.15.jar']="$neo/fancymodloader/loader/11.0.15/loader-11.0.15.jar"
foreach($v in '1.14.4 1.15.2 1.16.5 1.17.1 1.18.2 1.19.4 1.20.1 1.20.4 1.21.1 1.21.11'.Split()){
 $items["deps/$v-fabric.zip"]="$fabric/intermediary/$v/intermediary-$v.jar"
}
if($Record){
 $lock=[ordered]@{}
 foreach($name in $items.Keys){$lock[$name]=(Get-FileHash "build/$name").Hash}
 $lock|ConvertTo-Json|Set-Content tools/deps.lock.json
 return
}
$lock=Get-Content tools/deps.lock.json -Raw|ConvertFrom-Json -AsHashtable
foreach($name in $items.Keys){
 $file="build/$name"
 if((Test-Path $file) -and (Get-FileHash $file).Hash -eq $lock[$name]){continue}
 if($name -eq 'deps/lite.jar'){
  if(!$LiteLoader){throw 'Specify -LiteLoader path to liteloader-1.12.2-SNAPSHOT.jar'}
  Copy-Item -LiteralPath $LiteLoader -Destination "$file.download"
 }else{
  $options=if($Proxy){@('--proxy',$Proxy)}else{@()}
  curl.exe @options -fsSL --retry 2 --max-time 180 $items[$name] -o "$file.download"
  if($LASTEXITCODE){throw "Failed $name"}
 }
 if((Get-FileHash "$file.download").Hash -ne $lock[$name]){throw "SHA256 mismatch $name"}
 Move-Item -LiteralPath "$file.download" -Destination $file -Force
}
& ./fetch.ps1 -Proxy $Proxy
