$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$cp='build/deps;build/deps/asm-9.9.1.jar;build/deps/asm-tree-9.9.1.jar'
javac -d build/deps -cp $cp tools/LinkCheck.java
if($LASTEXITCODE){throw 'javac'}
$bad=@()
foreach($file in Get-ChildItem dist/* -Include *.jar,*.litemod){
 if($file.Name -notmatch '-mc([.0-9]+)-(\w+)\.'){continue}
 $v=$Matches[1];$loader=$Matches[2]
 $game=if($v.StartsWith("26.") -or $loader -eq 'liteloader'){"build/deps/$v.jar"}
 elseif($loader -eq 'fabric'){(Get-ChildItem "build/smoke-$v/.fabric" -Recurse -Filter 'client-intermediary.jar'|Select-Object -First 1).FullName}
 elseif($loader -eq 'neoforge' -or $v -eq '1.12.2'){"build/deps/$v-named.jar"}
 else{"build/deps/$v-srg.jar"}
 if(!$game -or !(Test-Path $game)){Write-Output "MISSING $file";$bad+=$file;continue}
 java -cp $cp LinkCheck $game $file.FullName
 if($LASTEXITCODE){$bad+=$file}
}
if($bad.Count){throw "Unresolved $bad"}
