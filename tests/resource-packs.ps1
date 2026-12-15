param([Parameter(Mandatory)][string]$InstanceJson)
$ErrorActionPreference='Stop'
$instance=Get-Item -LiteralPath $InstanceJson
Set-Location "$PSScriptRoot/.."
$libs=$instance.Directory.Parent.Parent.FullName+'/libraries'
$mod=(Get-ChildItem dist -Filter '*-mc26.4-fabric.jar'|Sort-Object LastWriteTime -Descending |Select-Object -First 1).FullName
$cp=@($mod,(Resolve-Path build/deps/26.4.jar).Path)
foreach($lib in (Get-Content -Raw -LiteralPath $instance.FullName|ConvertFrom-Json).libraries){
 $a=$lib.name.Split(':')
 if($a.Length -ne 3){continue}
 $path="$libs/$($a[0].Replace('.','/'))/$($a[1])/$($a[2])/$($a[1])-$($a[2]).jar"
 if(Test-Path -LiteralPath $path){$cp+=$path}
}
$kit=(Get-ChildItem release -Filter '*-translation-kit.zip'|Sort-Object LastWriteTime -Descending|Select-Object -First 1).FullName
java -D"file.encoding=UTF-8" -cp ($cp -join ';') tests/ResourcePacks.java $mod $kit
if($LASTEXITCODE){throw 'Resource pack check failed'}
