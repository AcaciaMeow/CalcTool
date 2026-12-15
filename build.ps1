#requires -Version 7
param([string]$Minecraft,[string]$Loader,[switch]$All,[switch]$TestOnly)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$ver='5.0.0-alpha.9'
$targets=[ordered]@{
 fabric='1.14.4 1.15.2 1.16.5 1.17.1 1.18.2 1.19.4 1.20.1 1.20.4 1.21.1 1.21.11 26.1 26.1.1 26.1.2 26.2 26.3 26.4'
 forge='1.12.2 1.16.5 1.18.2 1.20.1'
 neoforge='1.21.1 26.1.2'
 liteloader='1.12.2'
}
$tools='.;asm-9.9.1.jar;asm-tree-9.9.1.jar;asm-commons-9.9.1.jar;srgutils-0.5.6.jar'
function Invoke-Checked($program,[string[]]$arguments){
 & $program @arguments
 if($LASTEXITCODE){throw "$program exited $LASTEXITCODE"}
}
function Write-Template($name){
 $source=Get-Content -Raw "platforms/$name.java.in"
 foreach($key in $vars.Keys){$source=$source.Replace("@$key@",[string]$vars[$key])}
 if($source -match '@[A-Z_]+@'){throw "Unknown template key $($Matches[0])"}
 $source|Set-Content "$work/$name.java"
}
function New-ModernSources {
 $fabric=$kind -eq 'fabric'
 $neo=$kind -eq 'neoforge'
 $key=$num -ge 12111
 $new=$num -ge 26000
 $pose=$num -ge 11600 -and $num -lt 12000
 $gui=$num -ge 12000
 $graphics=$new ? 'net.minecraft.client.gui.GuiGraphicsExtractor':($gui ? 'net.minecraft.client.gui.GuiGraphics':($pose ? 'com.mojang.blaze3d.vertex.PoseStack':''))
 $renderArgs=if($graphics){"$graphics g, "}else{''}
 $pending=$num -lt 12004 -and $num -ne 11404
 $literal=$num -ge 11900?'Component.literal':'new TextComponent'
 # Named keyboard constants first appear in the 1.17 mappings. 26.3 changed
 # both the physical key codes and the left/right modifier masks.
 $keys='com.mojang.blaze3d.platform.InputConstants'
 $tab=if($key){"key.key() == $keys.KEY_TAB"}elseif($num -ge 11700){"key == $keys.KEY_TAB"}else{'key == 258'}
 $confirm=if($key){'key.isConfirmation()'}elseif($num -ge 11700){"key == $keys.KEY_RETURN || key == $keys.KEY_NUMPADENTER"}else{'key == 257 || key == 335'}
 $vars=@{
  FORMAT=$num -lt 11600?'String':'net.minecraft.util.FormattedCharSequence'
  PLAIN=$num -lt 11600?'visible':'net.minecraft.util.FormattedCharSequence.forward(visible,net.minecraft.network.chat.Style.EMPTY)'
  LEGACY_FORMAT=$num -eq 11404?(Get-Content -Raw platforms/LegacyFormat.java.in):''
  KEY_ARGS=$key ? 'net.minecraft.client.input.KeyEvent key':'int key, int scan, int mods'
  TAB=$tab
  CONFIRM=$confirm
  SHIFT=$key ? 'key.hasShiftDown()':'(mods & 1) != 0'
  RENDER=$new ? 'extractRenderState':'render'
  RENDER_ARGS=$renderArgs+($num -ge 26400?'':'int mx, int my, float tick, ')
  PASS=$graphics ? ', g':''
  GRAPHICS_ARG=$graphics ? ", $graphics g":''
  SUGGEST_FIELD=$num -eq 11404?'@Shadow private java.util.concurrent.CompletableFuture<?> pendingSuggestions;':'@Shadow private net.minecraft.client.gui.components.CommandSuggestions commandSuggestions;'
  BUSY=$num -eq 11404?'Game.busy(pendingSuggestions)':($pending ? 'commandSuggestions != null && ((Game.Pending)(Object)commandSuggestions).calctool$busy()':'commandSuggestions != null && commandSuggestions.isVisible()')
  CONFIG=$fabric ? 'net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()':'mc().gameDirectory.toPath().resolve("config")'
  DIMENSION=$num -lt 11600 ? 'net.minecraft.world.level.dimension.DimensionType.getName(mc().level.getDimension().getType())' : ($key ? 'mc().level.dimension().identifier()':'mc().level.dimension().location()')
  CHAT_WIDTH=$key ? 'net.minecraft.client.gui.components.ChatComponent.getWidth(mc().options.chatWidth().get())':'mc().gui.getChat().getWidth()'
  CHAT_SCALE=$key ? 'mc().options.chatScale().get()':'mc().gui.getChat().getScale()'
  HUD=$num -ge 26200?'.hud':''
  SEND_COMMAND=$num -ge 11900?'mc().getConnection().sendCommand(command)':'mc().player.chat("/"+command)'
  ONLINE_PLAYERS=$num -ge 26400?'onlinePlayerNames':'getOnlinePlayerNames'
  LEGACY_END=$num -lt 11600?'true':'false'
  SEND=$num -ge 11900?'connection.sendChat':'chat'
  HINT=$new ? 'sendOverlayMessage(Component.literal(s))':"displayClientMessage($literal(s),true)"
  ADD=$new ? 'addClientSystemMessage':'addMessage'
  COMPONENT=$num -ge 11600?'MutableComponent':'TextComponent'
  LITERAL=$literal
  CLICK=$key ? 'link.setStyle(link.getStyle().withClickEvent(new ClickEvent.CopyToClipboard(copy)));':($num -ge 11600?'link.setStyle(link.getStyle().withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD,copy)));':'')
  X=$num -lt 11500?'x':'getX()'
  Y=$num -lt 11500?'y':'getY()'
  Z=$num -lt 11500?'z':'getZ()'
  YAW=$num -lt 11700?'yRot':'getYRot()'
  PITCH=$num -lt 11700?'xRot':'getXRot()'
  TOP=$num -lt 11900?'y':'getY()'
  FILL=$gui ? 'g.fill(x,y,r,b,color)':($pose ? 'net.minecraft.client.gui.GuiComponent.fill(g,x,y,r,b,color)':'net.minecraft.client.gui.GuiComponent.fill(x,y,r,b,color)')
  DRAW=$new ? 'g.text(mc().font,text,x,y,0xFFFFFFFF,true)':($gui ? 'g.drawString(mc().font,text,x,y,0xFFFFFFFF,true)':($pose ? 'mc().font.drawShadow(g,text,x,y,0xFFFFFFFF)':'mc().font.drawShadow(text,x,y,0xFFFFFFFF)'))
 }
 if($num -lt 11600){
  $click=if($num -eq 11404){'SUGGEST_COMMAND'}else{'COPY_TO_CLIPBOARD'}
  $vars.CLICK="link.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.$click,copy));"
 }
 $vars.HELP_LINK=if($key){
  'link.setStyle(link.getStyle().withClickEvent(new ClickEvent.SuggestCommand(part.suggestion)).withHoverEvent(new HoverEvent.ShowText(Component.literal(part.hover))));'
 }elseif($num -ge 11600){
  "link.setStyle(link.getStyle().withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,part.suggestion)).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,$literal(part.hover))));"
 }else{
  'link.getStyle().setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,part.suggestion)).setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,new TextComponent(part.hover)));'
 }
 Write-Template Game
 Write-Template ChatMixin
 $mixins=@('ChatMixin')
 if($num -ne 11404){Write-Template SuggestionsMixin;$mixins+='SuggestionsMixin'}
 @{required=$true;minVersion='0.8';package='ca.calctool.hooks';client=$mixins;injectors=@{defaultRequire=1};compatibilityLevel='JAVA_8'}|ConvertTo-Json -Depth 4|Set-Content "$out/calctool.mixins.json"
 if($fabric){
  $min=$num -lt 11700?'0.14.25':'0.20.1'
  @{schemaVersion=1;id='calctool';name='Calc Tool';version=$ver;authors=@('RTTV','Emirlol','rewrite');license='MPL-2.0';environment='client';mixins=@('calctool.mixins.json');depends=@{fabricloader=">=$min";minecraft="=$v";java=">=$release"}}|ConvertTo-Json -Depth 4|Set-Content "$out/fabric.mod.json"
  $script:extra='fabric-loader-0.14.25.jar'
 }else{
  $pkg=$neo ? 'net.neoforged':'net.minecraftforge'
  $attr=$neo ? 'value="calctool",dist=net.neoforged.api.distmarker.Dist.CLIENT':'"calctool"'
  $init=if($v -eq '1.16.5'){'public CalcTool() {
 net.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(net.minecraftforge.fml.ExtensionPoint.DISPLAYTEST,
    () -> org.apache.commons.lang3.tuple.Pair.of(() -> net.minecraftforge.fml.network.FMLNetworkConstants.IGNORESERVERONLY, (version, remote) -> true));
}'}else{''}
  "package ca.calctool.client; @$pkg.fml.common.Mod($attr) public final class CalcTool {$init}"|Set-Content "$work/CalcTool.java"
  $script:extra=switch($v){
   '1.16.5'{'../proxy/forge-1.16.5-36.2.34-universal.jar'}
   '1.18.2'{'javafmllanguage-1.18.2-40.3.12.jar'}
   '1.20.1'{'javafmllanguage-1.20.1-47.4.23.jar'}
   '1.21.1'{'loader-4.0.44.jar'}
   '26.1.2'{'../proxy/loader-11.0.15.jar'}
  }
  $min=switch($v){'1.16.5'{36};'1.18.2'{40};'1.20.1'{47};'1.21.1'{4};'26.1.2'{11}}
  New-Item -ItemType Directory "$out/META-INF"|Out-Null
  $toml=$neo ? 'neoforge.mods.toml':'mods.toml'
  $req=$neo ? 'type="required"':'mandatory=true'
  $mix=$neo ? "[[mixins]]`nconfig=`"calctool.mixins.json`"":""
  @"
modLoader="javafml"
loaderVersion="[$min,)"
license="MPL-2.0"
[[mods]]
modId="calctool"
version="$ver"
displayName="Calc Tool"
authors="RTTV, Emirlol, rewrite"
displayTest="IGNORE_ALL_VERSION"
description="Client chat calculator"
[[dependencies.calctool]]
modId="minecraft"
$req
versionRange="[$v]"
ordering="NONE"
side="CLIENT"
$mix
"@|Set-Content "$out/META-INF/$toml"
  if(!$neo){
   "MixinConfigs: calctool.mixins.json`n"|Set-Content "$work/MANIFEST.MF"
   # Forge opens the JAR itself as a resource pack. 1.18.2 uses different
   # versions for client resources and server data.
   $pack=switch($v){
    '1.16.5' { @{pack_format=6} }
    '1.18.2' { @{pack_format=8;'forge:resource_pack_format'=8;'forge:data_pack_format'=9} }
    '1.20.1' { @{pack_format=15} }
    default { throw "Missing Forge pack format for $v" }
   }
   $pack.description='CalcTool resources'
   @{pack=$pack}|ConvertTo-Json -Depth 4|Set-Content -Encoding utf8NoBOM "$out/pack.mcmeta"
  }
 }
}
function Write-Languages([string]$destination,[bool]$legacy) {
 $lang=Join-Path $destination 'assets/calctool/lang'
 New-Item -ItemType Directory -Force $lang|Out-Null
 foreach($file in Get-ChildItem 'src/main/resources/assets/calctool/lang/*.json'){
  if($legacy){
   $data=Get-Content -Raw -LiteralPath $file.FullName -Encoding utf8|ConvertFrom-Json -AsHashtable
   $lines=foreach($key in $data.Keys){
    if($data[$key] -match '[\r\n]'){throw "Legacy translations must fit on one line: $key"}
    "$key=$($data[$key])"
   }
   $lines|Set-Content -Encoding utf8NoBOM -LiteralPath "$lang/$($file.BaseName).lang"
  }else{Copy-Item -LiteralPath $file.FullName -Destination $lang}
 }
}
function Build-Target($kind,$v){
 $parts=$v.Split('.')
 $num=[int]$parts[0]*1000+[int]$parts[1]*100+[int]$parts[2]
 if($parts[0] -eq '1'){$num+=9000}
 $release=if($num -lt 11700){8}elseif($num -lt 11800){16}elseif($num -lt 12100){17}elseif($num -lt 26000){21}else{25}
 $work="build/$run/$kind-$v"
 $out="$work/classes"
 New-Item -ItemType Directory -Force $out|Out-Null
 $script:extra=''
 if($v -eq '1.12.2'){. ./platforms/legacy.ps1}else{New-ModernSources}
 $game=$num -lt 26000?"$v-named.jar":"$v.jar"
 $files=(Get-ChildItem "$work/*.java").FullName
 $dest=(Resolve-Path $out).Path
 Push-Location build/deps
 try{
  if(!(Test-Path $game) -or (Get-Item $game).Length -lt 1000){Invoke-Checked java @('-cp',$tools,'Names',$v)}
  if($v -eq '1.12.2'){$script:extra+=';authlib-1.5.25.jar'}
  $cp="$game;../../$core;$script:extra;sponge-mixin-0.12.5+mixin.0.8.5.jar;brigadier-1.3.10.jar;datafixerupper-8.0.16.jar;mergetool-2.0.0-api.jar;guava-33.5.0-jre.jar;commons-lang3-3.5.jar;fastutil.jar;joml-1.10.8.jar;lwjgl-2.9.4-nightly-20150209.jar"
  Invoke-Checked javac (@('-J-Duser.language=en','-Xlint:-options','-proc:none','-encoding','UTF-8','--release',$release,'-cp',$cp,'-d',$dest)+$files)
  if($num -lt 26000 -and $kind -ne 'neoforge' -and !($kind -eq 'forge' -and $v -eq '1.12.2')){
   $map=if($kind -eq 'forge'){(Get-ChildItem "./mcp_config-$v-*.zip","../proxy/mcp_config-$v-*.zip"|Select-Object -First 1).FullName}else{'-'}
   Invoke-Checked java @('-cp',$tools,'Names',$v,$kind,$dest,$map)
  }
 }finally{Pop-Location}
 Write-Languages $out ($v -eq '1.12.2')
 $ext=$kind -eq 'liteloader'?'litemod':'jar'
 $file="dist/calctool-$ver-mc$v-$kind.$ext"
 $argsList=@('--create','--file',$file)
 if(Test-Path "$work/MANIFEST.MF"){$argsList+=@('--manifest',"$work/MANIFEST.MF")}
 Invoke-Checked jar ($argsList+@('-C',$out,'.','-C',$core,'.','LICENSE'))
 Write-Output "OK $file"
}
$run=[guid]::NewGuid().ToString('N').Substring(0,8)
$core="build/$run/core"
New-Item -ItemType Directory -Force $core,dist|Out-Null
Invoke-Checked javac (@('-J-Duser.language=en','-Xlint:-options','-encoding','UTF-8','--release','8','-d',$core)+(Get-ChildItem src/main/java -Recurse -Filter *.java).FullName)
foreach($test in 'math.Testcases','text.TextTests','command.CommandDemo'){
 Invoke-Checked java @('-cp',"$core;src/main/resources","ca.calctool.$test")|Select-Object -Last 1
}
Invoke-Checked javac @('-Xlint:-options','-encoding','UTF-8','--release','8','-cp',$core,'-d',"build/$run/tests",'tests/Regression.java','tests/Localization.java')
Invoke-Checked java @('-cp',"$core;src/main/resources;build/$run/tests",'Regression')
Invoke-Checked java @('-cp',"$core;src/main/resources;build/$run/tests",'Localization')
if($TestOnly){return}
Push-Location build/deps
try{Invoke-Checked javac @('-cp',$tools,'-d','.','../../tools/Names.java')}finally{Pop-Location}
$failed=@()
$count=0
foreach($kind in $targets.Keys){
 if($Loader -and $Loader -ne $kind){continue}
 foreach($v in $targets[$kind].Split()){
  if($Minecraft -and $Minecraft -ne $v){continue}
  $count++
  try{Build-Target $kind $v}catch{Write-Output "FAIL $kind $v $_ $($_.InvocationInfo.ScriptLineNumber)";$failed+="$kind-$v"}
 }
}
if(!$count -or $failed.Count){throw "Failed: $failed"}
Get-ChildItem dist/* -File -Include *.jar,*.litemod|Get-FileHash|ForEach-Object {"$($_.Hash)  $(Split-Path $_.Path -Leaf)"}|Set-Content dist/SHA256SUMS.txt
