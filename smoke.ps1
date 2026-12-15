param([string]$Instances,[string]$Version='1.21.11',[switch]$NewLoader,[string]$JavaRoot="$env:ProgramFiles/Java")
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
# Match only launcher version files, not unrelated data under the instance root.
$patterns=@("$Instances/*/versions/*/* Fabric.json")
if(Test-Path -LiteralPath "$Instances/versions"){$patterns+="$Instances/versions/*/* Fabric.json"}
$src=Get-ChildItem -Path $patterns -File | Where-Object {$_.Directory.Parent.Parent.Name -ne '.minecraft' -and $_.Directory.Parent.Name -eq 'versions'}
javac -encoding UTF-8 -Xlint:-options --release 8 -proc:none -cp build/deps/fabric-loader-0.14.25.jar -d build/smoke tools/KnotSmoke.java
if($LASTEXITCODE){throw 'javac'}
$failures=@()
foreach($v in $Version.Split(',')){
 $name=if($v -in '26.1','26.1.1','26.2'){'26.1.2'}else{$v}
 $file=$src|Where-Object BaseName -eq "$name Fabric"|Sort-Object {if($_.Directory.Parent.Parent.Name -in '低版本','高版本'){0}else{1}}|Select-Object -First 1
 if(!$file){throw "Missing $v"}
 $data=Get-Content -LiteralPath $file.FullName -Raw|ConvertFrom-Json
 $libs=$file.Directory.Parent.Parent.FullName+'/libraries'
 $cp=@((Resolve-Path build/smoke).Path,(Resolve-Path "build/deps/$v.jar").Path)
 $libraries=$data.libraries
 if($NewLoader){
  $newFile=$src|Where-Object BaseName -eq '1.18.2 Fabric'|Where-Object {$_.Directory.Parent.Parent.FullName -eq $file.Directory.Parent.Parent.FullName}|Select-Object -First 1
  $replace='^(net.fabricmc:(fabric-loader|sponge-mixin)|org.ow2.asm:)'
  $libraries=@($libraries|Where-Object name -NotMatch $replace)+@((Get-Content -LiteralPath $newFile.FullName -Raw|ConvertFrom-Json).libraries|Where-Object name -Match $replace)
 }
 foreach($lib in $libraries){
  $a=$lib.name.Split(':')
  if($a.Length -ne 3){continue}
  $path="$libs/$($a[0].Replace('.','/'))/$($a[1])/$($a[2])/$($a[1])-$($a[2]).jar"
  if(Test-Path -LiteralPath $path){$cp+=$path}
 }
 $dir=if($NewLoader){"build/newloader-$v"}else{"build/smoke-$v"}
 New-Item -ItemType Directory -Force "$dir/mods"|Out-Null
 Copy-Item "dist/*-mc$v-fabric.jar" "$dir/mods" -Force
 $java=if($v -in '1.14.4','1.15.2','1.16.5'){'dragonwell-8'}elseif($v -match '^26'){'zulu25'}elseif($v -like '1.21.*'){'zulu21'}else{'zulu17'}
 $target=if($v -like '26.*'){'net.minecraft.client.gui.screens.ChatScreen'}else{'net.minecraft.class_408'}
 Push-Location $dir
 try{
 & "$JavaRoot/$java/bin/java.exe" -Xmx1G '-Djava.awt.headless=true' -cp ($cp -join ';') KnotSmoke $target *> smoke.log
 if($LASTEXITCODE){$failures+=$v}
 "$v exit=$LASTEXITCODE"
 Get-Content smoke.log |Select-String 'CALCTOOL PASS|Caused by:|^java.lang.'|ForEach-Object Line|Select-Object -Last 4
 }finally{Pop-Location}
}
if($failures.Count){throw "Failed smoke: $failures"}
