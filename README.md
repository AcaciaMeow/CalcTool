# CalcTool

[![License: MPL-2.0](https://img.shields.io/badge/License-MPL--2.0-blue.svg)](LICENSE)

在 Minecraft 聊天栏里计算、换算坐标、查询红石信号。输入 `1/3+1/6` 就能预览 `0.5` 和 `1/2`，按 **Tab** 在结果与原式间切换。

[命令手册](docs/COMMANDS.md) · [翻译指南](docs/TRANSLATING.md) · [多版本构建](docs/BUILDING.md) · [测试记录](docs/TESTING.md)

## 快速上手

| 想做什么 | 在聊天栏输入 |
| --- | --- |
| 浏览七页帮助 | `/c` 或 `/c help` |
| 查询函数的参数和例子 | `/c help log` |
| 按每组 16 个整理 100 个物品 | `/c item(100,16)` |
| 显示脚下坐标，保留两位小数 | `/c here 2` |
| 查询准星指向的位置 | `/c look` |
| 在其他命令里计算一个参数 | 输入 `/tp @s (128 + 64)*8 64 -200`，将光标放进第一个坐标，按 **Shift+Tab** |

普通聊天里的 **Enter** 仍会发消息。`/c` 和 `/calctool` 在客户端执行。显式加 `@a` 会把结果发到公聊，坐标命令后加玩家名会调用服务器的 `/msg`。

如果服务器已占用 `/c`，执行 `/calctool config short_command false`，之后使用完整命令。

## 安装

从发布压缩包或本地构建的 `dist/` 中选一个与**游戏版本和加载器同时匹配**的文件，放进实例的 `mods/`。1.12.2 同时使用两个加载器时，只装 Forge 版。无需额外数学库或 Fabric API。

| 加载器 | Minecraft |
| --- | --- |
| Fabric Loader ≥ 0.14.25 | 1.14.4、1.15.2、1.16.5 |
| Fabric Loader ≥ 0.20.1 | 1.17.1、1.18.2、1.19.4、1.20.1、1.20.4、1.21.1、1.21.11、26.1、26.1.1、26.1.2、26.2、26.3、26.4、26.4.1 |
| Forge | 1.12.2、1.16.5、1.18.2、1.20.1 |
| NeoForge | 1.21.1、26.1.2 |
| LiteLoader | 1.12.2 |

## 开发

[共享代码](src/main/java/ca/calctool) 负责计算、命令和输入。加载器差异放在 [1.12.2 适配层](src/legacy) 和 [现代版适配层](src/modern)。每个游戏版本的依赖、加载器和资源格式见 [versions](versions)。

使用 JDK 25–27。在 Windows 上将 `./gradlew` 换成 `.\gradlew.bat`。

```sh
./gradlew test
./gradlew :1.20.1:buildFabric
```

完整构建覆盖 18 个游戏版本、24 个目标。LiteLoader 需要本地开发库，详见[构建说明](docs/BUILDING.md)。

## 许可

[AcaciaMeow](https://github.com/AcaciaMeow) 在 RTTV 和 Emirlol 的 Calc Tool 基础上继续开发本项目。

项目源码采用 [Mozilla Public License 2.0](LICENSE)（`MPL-2.0`）。新构建的模组包附带许可证全文和[作者及源码说明](NOTICE)。Gradle Wrapper 等第三方组件沿用各自的许可证。

可在 [Releases](https://github.com/AcaciaMeow/CalcTool/releases) 中选择对应版本，下载 **Source code** 归档。
