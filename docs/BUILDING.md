# 构建与移植 CalcTool

[首页](../README.md) · [测试记录](TESTING.md)

## 环境

- 使用 JDK 25、26 或 27 运行仓库内的 Gradle 9.9.4 Wrapper。各版本的编译目标由 `versions/<游戏版本>/gradle.properties` 中的 `java_release` 决定。
- 只有构建 1.12.2 LiteLoader 时才需要本地的 `liteloader-1.12.2-SNAPSHOT.jar`。所需文件的 SHA-256 见依赖锁中的 `lite.jar`。设置环境变量 `LITELOADER_JAR`，也可以在命令末尾加 `"-PliteLoader=完整路径"`。
- 第一次运行时，Wrapper 下载 Gradle。构建按需把游戏与依赖缓存到 `.gradle/minecraft/`。校验值来自各版本的配置和 [依赖锁](../gradle/dependencies.lock.json)。缓存齐备后可以加 `--offline`。

## 常用命令

在仓库根目录执行。以下使用 PowerShell，macOS 和 Linux 将 `.\gradlew.bat` 换为 `./gradlew`。使用类 Unix 系统时可以用 `export LITELOADER_JAR=/path/to/liteloader-1.12.2-SNAPSHOT.jar` 设置本地库。

```powershell
.\gradlew.bat targets                  # 列出所有目标及任务名
.\gradlew.bat test                     # 运行快速检查
.\gradlew.bat :1.20.1:buildFabric      # 只构建指定版本的 Fabric 包
.\gradlew.bat :1.20.1:build            # 构建该版本的所有加载器
.\gradlew.bat buildNeoforge            # 构建所有支持 NeoForge 的版本

$env:LITELOADER_JAR = 'D:\libs\liteloader-1.12.2-SNAPSHOT.jar'
.\gradlew.bat buildAndGather           # 全部目标与测试
.\gradlew.bat bundle                   # 另生成含说明与校验清单的 ZIP
```

单独构建的文件在 `build/versions/<游戏版本>/libs/`。完整执行 `buildAndGather` 或 `build` 后，从 `dist/` 取安装包及 `SHA256SUMS.txt`。`bundle` 的 ZIP 在 `build/gradle/distributions/`。单目标构建不会刷新 `dist/`，批量更新前请运行完整构建。

`clean` 会清理 Gradle 的工作目录，保留下载缓存、上次汇总的 `dist/` 和本地更新器备份。构建本身不会向游戏实例安装文件。

## 如何定位代码

[settings.json](../settings.json) 列出游戏版本。[settings.gradle](../settings.gradle) 为每个版本注册一个 Gradle 子项目，共用 [common.gradle](../common.gradle)。根目录的 [gradle.properties](../gradle.properties) 维护模组版本，打包名称和加载器元数据从这里读取。

| 位置 | 负责的内容 |
| --- | --- |
| [src/main/java](../src/main/java/ca/calctool) | Java 8 共享核心。`math` 求值，`text` 处理按键与预览，`command` 解析命令，`config` 读写配置 |
| [ChatBridge](../src/main/java/ca/calctool/platform/ChatBridge.java) | 连接客户端、聊天会话与绘制接口 |
| [src/legacy](../src/legacy) | 1.12.2 的 Forge 事件、LiteLoader 入口和聊天 Mixin |
| [src/modern](../src/modern) | 1.14.4 起的 Java 模板和加载器描述 |
| [gradle/adapters.gradle](../gradle/adapters.gradle) | 按游戏 API 选择输入事件、文本组件、坐标与渲染调用 |
| [src/tools/java](../src/tools/java) | `Names` 生成签名和转换运行时名称，`LinkCheck` 校验成品引用 |
| [src/test](../src/test) · [src/integrationTest](../src/integrationTest) | 独立测试、游戏类与加载器测试。游戏内的 `/c testcases` 保留在共享核心 |

## 增加游戏版本

1. 在 [versions](../versions) 下复制相近版本的目录，修改目录名并加入 `settings.json`。例如 [1.16.5](../versions/1.16.5/gradle.properties) 同时支持 Fabric 与 Forge，[26.1.2](../versions/26.1.2/gradle.properties) 同时支持 Fabric 与 NeoForge。
2. 更新 `loaders`、Java 目标、资源包格式、客户端校验值及对应加载器版本。游戏校验值取自 Mojang 版本清单中该版本的 `downloads.client` 和可选的 `downloads.client_mappings`。资源格式有主、次版本时写成 `104,0` 这样的两个整数。
3. 旧版本按加载器补齐 intermediary 或 MCP 映射，更新 [依赖锁](../gradle/dependencies.lock.json) 中相应的 URL 与 SHA-256。只有在该版本开始变更签名时，才需要修改模板或适配条件。
4. 先执行单版本构建，核对 `build/versions/<游戏版本>/generated/` 内的生成源码。再执行全量构建，检查 Tab、左右 Shift、回车、点击帮助、命令历史、聊天补全与坐标分享。

### 验证范围

`test` 只需要 JDK 和 Gradle，不下载客户端。每个版本的 `build` 还会验证成品的游戏引用、Shadow 字段和注入目标。26.x Fabric 自动执行按键检查。

```powershell
.\gradlew.bat testKeys                 # 全部 26.x 按键
.\gradlew.bat :26.4.1:testKeys         # 只测一个版本
.\gradlew.bat translationKit           # 校验全部包内语言，生成资源包模板 ZIP
```

下面是可选的 Windows 集成检查。需要 PowerShell 7、已有启动器实例以及各版本对应的 JDK。脚本使用独立工作目录，不启动图形窗口。`Test-Fabric.ps1` 默认读取 `$env:ProgramFiles/Java` 下的 `dragonwell-8`、`zulu17`、`zulu21` 和 `zulu25`，可用 `-JavaRoot` 指向另一个包含同名目录的安装根目录。

```powershell
$clients = 'D:\游戏实例'
./src/integrationTest/Test-Fabric.ps1 -Instances $clients
./src/integrationTest/Test-Fabric.ps1 -Instances $clients -NewLoader
./src/integrationTest/Test-ForgePacks.ps1 -Libraries "$clients/模组端/libraries"
./src/integrationTest/Test-ResourcePacks.ps1 -InstanceJson "$clients/高版本/versions/26.4.1 Fabric/26.4.1 Fabric.json"
```

`Test-Fabric.ps1` 可加 `-Version '1.16.5,1.18.2'` 缩小范围。默认按 `<版本号> Fabric.json` 查找实例，26.1、26.1.1、26.2 复用 26.1.2 的依赖表，游戏 JAR 仍按版本读取。`-NewLoader` 用 1.18.2 实例的加载器测试原本使用旧 Loader 的三个目标。Forge 检查读取与 `libraries/` 同级的 `versions/<版本号> Forge/`。

`Test-ResourcePacks.ps1` 优先读取启动器 JSON 的 `clientVersion`，缺失时按 `<版本号> Fabric.json` 识别。测试会用对应的客户端加载同版本的翻译模板。

## 从旧版构建脚本迁移

`build.ps1 -TestOnly` 对应 `gradlew test`，`build.ps1 -All` 对应 `gradlew buildAndGather`。依赖下载、静态引用检查、按键检查和语言包生成都已移入 Gradle。请勿把 `.gradle/`、签名 JAR 或中间类文件放进 `mods/`。
