#requires -Version 7
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$tool=Join-Path $project 'build\CalcToolUpdater.exe'
$testRoot = Join-Path $project 'build\gradle\integration'
$fixture = Join-Path $testRoot ('deploy-test-' + [guid]::NewGuid().ToString('N'))
$client=Join-Path $fixture '模拟客户端'
$source=Join-Path $fixture 'dist'
$backup=Join-Path $fixture 'backup'
$conf=Join-Path $fixture 'instances.txt'
New-Item -ItemType Directory -Path $fixture | Out-Null
Copy-Item -LiteralPath (Join-Path $project 'dist') -Destination $source -Recurse
$lines=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'instances.example.txt') -Encoding UTF8 |Where-Object {$_ -match '^\d+\.'}
$paths=@()
foreach($row in $lines){
    $p=Join-Path $client ($row.Split('|')[2].Trim())
    New-Item -ItemType Directory -Path $p -Force|Out-Null
    $paths+=$p
}
@("source=$source","backup=$backup","root=$client")+$lines |Set-Content -LiteralPath $conf -Encoding UTF8
function Invoke-TestUpdate([int]$Result=0,[switch]$Preview){
    $params=@('--no-wait','--config',$conf)
    if($Preview){$params+='--dry-run'}
    $message=& $tool @params
    if($LASTEXITCODE -ne $Result){throw ($message -join [Environment]::NewLine)}
    $message|Where-Object {$_ -match '共 \d+ 个实例|失败\]'}
}
$dual=$paths[0]
$fab=$paths[1]
$old='calctool-5.0.0-alpha.2-mc1.14.4-fabric.jar'
$legacy=$paths|Where-Object {$_ -like '*1.21.11 Fabric*'}|Select-Object -First 1
$disabled='calctool-5.0.0-alpha.2-mc1.12.2-forge.jar.disabled'
$lite='calctool-5.0.0-alpha.2-mc1.12.2-liteloader.litemod'
foreach($n in @("$fab\$old","$fab\ChatCalc-v2.2.jar","$fab\calctool-helper.jar","$legacy\calc-tool-4.0.2.jar","$dual\$disabled","$dual\$lite")){Set-Content -LiteralPath $n -Value 'old'}
Invoke-TestUpdate -Preview
if(Test-Path -LiteralPath $backup){throw 'preview wrote files'}
Invoke-TestUpdate
if((Get-ChildItem -LiteralPath $backup -Recurse -File | Where-Object Name -ne 'original-folder.txt').Count -ne 4){throw 'backups'}
if(!(Test-Path -LiteralPath "$fab\ChatCalc-v2.2.jar") -or !(Test-Path -LiteralPath "$fab\calctool-helper.jar") -or (Test-Path -LiteralPath "$legacy\calc-tool-4.0.2.jar")){throw 'matching'}
foreach($row in $lines){
    $mc,$kind,$rel=$row.Split('|')|ForEach-Object {$_.Trim()}
    foreach($loader in $(if($kind -eq 'dual'){'liteloader','forge'}else{$kind})){
        $pkg=Get-ChildItem -LiteralPath $source -Filter "calctool-*-mc$mc-$loader.*"|Select-Object -First 1
        $dest=Join-Path (Join-Path $client $rel) $pkg.Name
        if($kind -eq 'dual' -and $loader -eq 'forge'){$dest+='.disabled'}
        if((Get-FileHash -LiteralPath $dest).Hash -ne (Get-FileHash -LiteralPath $pkg.FullName).Hash){throw "hash $dest"}
    }
}
Invoke-TestUpdate
if(@(Get-ChildItem -LiteralPath $backup -Directory).Count -ne 1){throw 'unchanged'}
$forgeFile=Get-ChildItem -LiteralPath $dual -Filter '*.jar.disabled'
$liteFile=Get-ChildItem -LiteralPath $dual -Filter '*.litemod'
Rename-Item -LiteralPath $forgeFile.FullName -NewName $forgeFile.BaseName
Rename-Item -LiteralPath $liteFile.FullName -NewName ($liteFile.Name+'.disabled')
Set-Content -LiteralPath (Join-Path $dual $forgeFile.BaseName) -Value 'outdated'
Invoke-TestUpdate
if(!(Test-Path -LiteralPath (Join-Path $dual $forgeFile.BaseName)) -or !(Test-Path -LiteralPath ($liteFile.FullName+'.disabled'))){throw 'dual switch'}
$bad=Get-ChildItem -LiteralPath $source -Filter '*-mc1.14.4-fabric.jar'|Select-Object -First 1
Set-Content -LiteralPath $bad.FullName -Value 'damaged'
Set-Content -LiteralPath "$fab\$old" -Value 'keep'
Invoke-TestUpdate 1
if(!(Test-Path -LiteralPath "$fab\$old")){throw 'bad hash removed working mod'}
Copy-Item -LiteralPath (Join-Path "$project\dist" $bad.Name) -Destination $bad.FullName -Force
$lock=[System.IO.File]::Open("$fab\$old",'Open','ReadWrite','None')
try{Invoke-TestUpdate 1}finally{$lock.Dispose()}
if(!(Test-Path -LiteralPath "$fab\$old") -or !(Test-Path -LiteralPath (Join-Path $fab $bad.Name)) -or @(Get-ChildItem -LiteralPath $fab -Filter '*.tmp').Count){throw 'rollback'}
Invoke-TestUpdate
# Keep failed fixtures for diagnosis. Remove only this run's successful sandbox.
$saved = Get-Item -LiteralPath $fixture
if ($saved.Parent.FullName -ne (Resolve-Path -LiteralPath $testRoot).Path -or
    $saved.Name -notmatch '^deploy-test-[0-9a-f]{32}$' -or $saved.LinkType) {
    throw "Unexpected fixture path: $fixture"
}
Remove-Item -LiteralPath $saved.FullName -Recurse -Force
'PASS deployment, preservation, idempotence, dual switch, corrupt source, file lock, retry'
