# 给 CalcTool 添加语言

[首页](../README.md) · [构建说明](BUILDING.md)

CalcTool 内置简体中文和美式英文。游戏选择其他语言时，每条缺失的翻译都回退到英文。汉化或翻译无需修改模组。

## 使用资源包模板

1. 解压翻译工具包，取出与游戏版本匹配的文件夹，例如 `CalcTool-1.21.1`。把这个文件夹放入当前实例的 `resourcepacks`。打开它应直接看到 `pack.mcmeta` 和 `assets`。
2. 进入 `assets/calctool/lang/`。复制 `zh_cn.json` 或 `en_us.json`，按游戏语言代码命名，例如 `ja_jp.json`。1.12.2 使用 `.lang`，扩展名保持不变。
3. 用 UTF-8 保存，只改右侧的译文。建议删去资源包中两个未修改的参考文件，避免将来覆盖模组更新的文字。
4. 在游戏的资源包列表中启用它，置于其他翻译包上方，选择对应语言。继续编辑后可按 **F3 + T** 重载资源，重新打开聊天输入 `/c`。命令 `/c reload` 只重读计算器设置和自定义函数。
5. 分发 ZIP 时，直接压缩该版本文件夹中的 `pack.mcmeta` 和 `assets`，不要多套一层目录。外层工具包包含多个版本，不能整体放入游戏。

也可以从安装包的 `assets/calctool/lang/` 提取文件放入已有资源包。要把翻译编入模组，在源码 `src/main/resources/assets/calctool/lang/` 添加相应 JSON 即可，构建时会自动生成旧版格式。

## 只翻译部分文字

例如给法语玩家翻译三个预览标题。创建 `assets/calctool/lang/fr_fr.json`，其余条目沿用英文。

```json
{
  "calctool.preview.decimal": "Décimal",
  "calctool.preview.fraction": "Fraction",
  "calctool.preview.source": "Expression"
}
```

1.12.2 的对应文件为 `assets/calctool/lang/fr_fr.lang`，每行一条，保存为 UTF-8 无 BOM。

```text
calctool.preview.decimal=Décimal
calctool.preview.fraction=Fraction
calctool.preview.source=Expression
```

## 翻译约定

- 保留键名及 `%1$s`、`%2$s` 等参数。可以调换顺序，编号要保持对应。要显示百分号，用 `%%`。单条译文保持在一行。
- `§7`、`§f`、`§e` 等控制游戏颜色。保留函数名、命令、设置键和算式。JSON 中反斜杠写成 `\\`。
- `calctool.pos.*` 对应坐标标题、维度、换算推算和操作提示。`calctool.command.conflict` 是仅在本地出现的重名提醒。
- `calctool.help.*` 对应目录、七页帮助和参数说明，`calctool.function.*` 对应函数查询。物品单位用 `.one` 和 `.many` 区分数量 1 与其他数量。
- 用户自定义函数、参数名和自定义容器名称按原文显示。切换语言无需改写配置。

## 快速验收

输入 `1/3+1/6` 检查小数、分数、原式。试用 `/c help all`、`/c help log`、`/c 1/0`、`/c signal 14` 和 `/c item(100,16)`，检查命令、报错、容器名和单位。
