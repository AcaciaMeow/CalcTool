$vars=@{VERSION=$ver}
Write-Template Legacy
if($kind -eq 'forge'){
 $script:extra='forge-1.12.2-14.23.5.2860.jar'
 Write-Template Forge112
}else{
 $script:extra='lite.jar'
 Write-Template LiteModCalcTool
 Write-Template LiteChat
 @{name="calctool";displayName="Calc Tool";version=$ver;mcversion="1.12.2";author="RTTV, Emirlol, rewrite";mixinConfigs=@("mixins.calctool.json")}|ConvertTo-Json|Set-Content "$out/litemod.json"
 @{required=$true;package='ca.calctool.hooks';compatibilityLevel='JAVA_8';client=@('LiteChat');refmap='calctool.refmap.json';injectors=@{defaultRequire=1}}|ConvertTo-Json -Depth 5|Set-Content "$out/mixins.calctool.json"
 $srg=@{'ca/calctool/hooks/LiteChat'=@{'a(III)V'='func_73864_a(III)V';'a(CI)V'='func_73869_a(CI)V';'a(IIF)V'='func_73863_a(IIF)V';'m()V'='func_146281_b()V'}}
 @{mappings=@{};data=@{searge=$srg}}|ConvertTo-Json -Depth 6|Set-Content "$out/calctool.refmap.json"
}
