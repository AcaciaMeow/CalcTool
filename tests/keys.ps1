#requires -Version 7
param([string]$Versions='26.1,26.1.1,26.1.2,26.2,26.3,26.4',[string]$Packages='dist')
$ErrorActionPreference='Stop'
Set-Location "$PSScriptRoot/.."
foreach($v in $Versions.Split(',')){
 $jar=Get-ChildItem -LiteralPath $Packages -File -Filter "*-mc$v-fabric.jar"|Sort-Object LastWriteTime -Descending|Select-Object -First 1
 if(!$jar){throw "Missing $v"}
 $out=New-Item -ItemType Directory "build/keys-$v-$([guid]::NewGuid().ToString('N').Substring(0,8))"
 $cp="$($jar.FullName);build/deps/$v.jar;build/deps/sponge-mixin-0.12.5+mixin.0.8.5.jar"
 javac -proc:none --release 25 -encoding UTF-8 -cp $cp -d $out.FullName (Get-ChildItem tests/keys/*.java).FullName
 if($LASTEXITCODE){throw 'Compile key harness'}
 $v
 java "-Dtest.config=$($out.FullName)/config" -cp "$($out.FullName);$cp" net.minecraft.client.gui.screens.ChatScreen
 if($LASTEXITCODE){throw "Key handling failed $v"}
}
