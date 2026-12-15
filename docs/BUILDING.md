# 编译与移植

本次采用 PowerShell 7 和 JDK 27 的 javac、jar、java。核心以 --release 8 编译。使用已缓存依赖时可直接运行 build.ps1。全新工作区需先准备依赖，LiteLoader 需提供本地的 1.12.2-SNAPSHOT 开发库。没有将游戏、加载器或第三方依赖打入源码包。首次下载可选参数 -Proxy http://proxy.example.org:8080，只对下载命令生效。

```powershell
./build.ps1 -TestOnly
./deps.ps1 -LiteLoader '路径/liteloader-1.12.2-SNAPSHOT.jar'
./build.ps1 -All
./build.ps1 -Minecraft 1.20.1
./build.ps1 -Loader neoforge
./build.ps1 -Minecraft 1.16.5 -Loader fabric
```

deps.ps1 与 tools/deps.lock.json 固定依赖。-Record 只供维护者在确认库来源后更新校验值。fetch.ps1 按 Mojang 版本清单校验客户端和映射的 SHA-1。当前机器使用了本地游戏库缓存和官方仓库，未经空缓存全量下载复测。

## 代码路径

- src/main/java/ca/calctool 下的 math、text、config、command、platform 为 Java 8 共享代码。ChatBridge.Client 提供世界数据、聊天与提示，Canvas 负责界面绘制。预览使用独立运算环境，50 ms 防抖，100 ms 协作式预算。Tab 和本地命令仍同步执行，求值预算并非强制中断。
- platforms 里是各平台 Java 模板。build.ps1 按游戏签名选择绘制、按键、文本、命令及加载器元数据，legacy.ps1 单独生成 1.12.2 两种入口。普通聊天命令补全不依赖 Fabric API。添加新版本时，先核对 ChatScreen、输入框、文本组件与聊天历史方法签名。
- tools/Names.java 用 ASM、srgutils 生成仅供 javac 的签名 JAR，并将适配器与 Mixin 目标转换到发布环境符号。禁止把签名 JAR 或 build/deps 当作游戏模组。中间文件保存在 build，安装文件在 dist。修改映射时请用新缓存验证。
- 新版构建脚本取代原有单版 Gradle 工程。无须运行旧的 gradle build。各版本的映射表、游戏库和工具链不在 dist 内。

## 加载验证

smoke.ps1 是本地集成测试，要求 Windows、JDK 安装位置与本机类似，以及已有独立的 Fabric 启动器实例。仅读取版本 JSON 和 libraries，测试在工作区 build/smoke-* 生成独立环境。它调用 Knot.init 后加载聊天类，检查 ChatScreen 的按键、帮助导航、绘制、关闭以及命令着色处理方法的注入，初始化 ChatBridge，使用模拟画布检查命令尾空格、Tab 前后的三行输出，并测试斜杠命令的按键分流，不打开 Minecraft 窗口。26.1、26.1.1、26.2 使用 26.1.2 实例的依赖列表和各自正式版游戏 JAR。1.17.1 用 Java 17 测试，编译目标 16。

```powershell
./smoke.ps1 -Instances '本机实例根目录' -Version '1.14.4,1.15.2,1.16.5'
./smoke.ps1 -Instances '本机实例根目录' -Version '1.14.4,1.15.2,1.16.5' -NewLoader
./links.ps1
```

links.ps1 依赖完整构建和全版本 Fabric 缓存。它检查游戏字段与方法名、描述符、Shadow 字段、注入目标。Forge、NeoForge 与 LiteLoader 仍需各自的实际启动与联机测试。

## 语言资源

`src/main/resources/assets/calctool/lang/*.json` 是翻译源。通用代码调用 `Lang.tr`，客户端适配层绑定原版 I18n。新译文直接添加 JSON。构建时会为 1.12.2 生成相应的 UTF-8 .lang，其他版本保留 JSON。发布前执行以下检查。

```powershell
./build.ps1 -All
./tools/LanguagePacks.ps1 -Version 5.0.0-alpha.9
./tests/resource-packs.ps1 -InstanceJson '本机26.4 Fabric实例的版本JSON文件路径'
```

Localization.java 检查键名、占位符、语言回退、函数帮助覆盖和示例值。ResourcePacks.java 使用实际 26.4 客户端类，在 build 下创建临时资源包，测试覆盖、局部翻译、英文回退和重新切换。只把原版语言文件放进测试目录，不把它放进发布包。


1.12.2 编译阶段使用游戏自带的 authlib 1.5.25 读取在线玩家名，依赖清单和锁定哈希已包含该库。后续版本使用原版在线玩家建议接口。1.19.4 起的目标版本使用连接的 sendCommand 方法发送私聊，较早版本走带斜杠的聊天命令。移植时请同时检查补全接口和命令签名流程。

## 按键回归

运行 `./tests/keys.ps1` 检查 26.x 的客户端 Fabric 包。它用各版本游戏 JAR 的 KeyEvent、InputConstants 和发布包里的 ChatMixin 处理方法，模拟窗口组件与聊天输出。还会调用 insertText 注入方法检查帮助导航、示例回填和聊天历史。用 `./tests/keys.ps1 -Versions 26.3` 可只测一个版本。运行前先构建对应包。构建新版本时需同时检查主键盘回车、小键盘回车、Tab 和左右 Shift。

## Forge 资源包回归检查

完成全版本构建后，在 PowerShell 中执行以下命令。传入本机包含对应游戏依赖的 libraries 目录。

```powershell
./tests/forge-packs.ps1 -Libraries '本机模组端/libraries'
```

脚本核对 1.16.5、1.18.2 和 1.20.1 三个成品包根目录的 pack.mcmeta、游戏资源格式和 Mixin 最低版本，并调用各版游戏的 FilePackResources 读取元数据。1.18.2 还检查 Forge 分开的资源和数据格式。加上 -Previous 指向仅包含旧版同名目标 JAR 的目录，可以验证这些旧包确实缺少元数据。

## Windows 测试客户端更新器

将 [配置模板](../deploy/instances.example.txt) 复制为 `deploy/instances.txt`，修改 `root` 和实例行。每行指定游戏版本、加载器和已有的 mods 目录。`dual` 仅适用于 Forge 与 LiteLoader 共存的 1.12.2，会保留上次启用的加载器，首次默认启用 LiteLoader。只安装一个版本时请指定 `forge` 或 `liteloader`。

先完成模组构建，再用 PowerShell 7 和 .NET Framework 编译更新器。

```powershell
./deploy/Build-Updater.ps1
./build/CalcToolUpdater.exe --dry-run --no-wait
./deploy/Test-Updater.ps1
```

测试脚本使用临时实例和示例配置，需先构建全部版本。确认预览后关闭游戏，运行 `./build/CalcToolUpdater.exe`。安装前会校验 `dist/SHA256SUMS.txt` 并备份旧包。复制到项目外的 EXE 仍使用编译时的本机配置路径，移动项目后请重新编译或指定 `--config`。请勿分发个人更新器或实例清单。
