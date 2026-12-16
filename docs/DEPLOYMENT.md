# Windows 测试客户端更新器

[首页](../README.md) · [构建说明](BUILDING.md)

将 [配置模板](../deploy/instances.example.txt) 复制为 `deploy/instances.txt`，修改 `root` 和实例行。每行指定游戏版本、加载器和已有的 mods 目录。`dual` 仅适用于 Forge 与 LiteLoader 共存的 1.12.2，会保留上次启用的加载器，首次默认启用 LiteLoader。只安装一个版本时请指定 `forge` 或 `liteloader`。

先完成模组构建，再用 PowerShell 7 和 .NET Framework 编译更新器。

```powershell
./deploy/Build-Updater.ps1
./build/CalcToolUpdater.exe --dry-run --no-wait
./deploy/Test-Updater.ps1
```

测试脚本使用临时实例和示例配置，需先构建全部版本。确认预览后关闭游戏，运行 `./build/CalcToolUpdater.exe`。安装前会校验 `dist/SHA256SUMS.txt` 并备份旧包。复制到项目外的 EXE 仍使用编译时的本机配置路径，移动项目后请重新编译或指定 `--config`。请勿分发个人更新器或实例清单。

新版示例把备份放在 `deploy/backups/`。已有 `deploy/instances.txt` 保持原配置。Gradle 清理任务只处理自身的生成目录，不会删除 `build/CalcTool-backups/` 里的历史备份。
