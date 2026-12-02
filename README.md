<img src="https://avatars.githubusercontent.com/u/359742412" alt="4V4D Logo" width="64" align="right">

# BayMcDupe

BayMcDupe 是适用于 Paper 和 Folia 26.1.2 的物品复制插件。玩家可以复制主手的手持物品，物品只放入屏幕底部的 9 格物品栏。物品栏空间不足时候，多余的会被舍弃。复制会保留物品的名称、附魔、耐久和容器内容。

## 使用方法

| 命令 | 作用 |
| --- | --- |
| `/baymcdupe` | 提示如何查看帮助 |
| `/baymcdupe help` | 显示命令列表和用法 |
| `/dupe [数量]` | 复制主手物品 |
| `/baymcdupe dupe [数量]` | 通过主命令复制 |
| `/baymcdupe reload` | 重载配置和语言文件，并将缺失的字段补写到文件中 |

## 安装要求

1. 最低使用 Java 25。
2. 最低使用 Paper 或 Folia 26.1.2 服务器。

## 权限与冷却

| 权限 | 默认授权 | 作用 |
| --- | --- | --- |
| `baymcdupe.dupe` | 所有玩家 | 使用复制命令 |
| `baymcdupe.cooldown.<秒数>` | 默认关闭 | 设置复制后的冷却，例如 `baymcdupe.cooldown.45` 表示 45 秒 |
| `baymcdupe.bypass.cooldown` | 默认关闭 | 绕过冷却限制 |
| `baymcdupe.reload` | OP | 重载插件配置和语言文件 |

玩家直接获得或通过组继承多个时长权限时，取其中最短的秒数。例如同时拥有 `baymcdupe.cooldown.45` 和 `baymcdupe.cooldown.20` 时，冷却为 20 秒。没有时长权限的玩家使用 `config.yml` 中的 `cooldown-seconds`，默认 600 秒。免冷却权限优先。配置值为 0 时对所有玩家关闭冷却。

两个复制命令共享冷却，每次成功复制时确定本轮到期时间。`baymcdupe.cooldown.0` 表示此次复制后即可再次使用。要立即跳过已开始的冷却，请授予 `baymcdupe.bypass.cooldown`。

原先使用 `baymcdupe.cooldown.short` 的玩家或权限组，升级后请改授具体秒数，例如 `baymcdupe.cooldown.20`。已有服务器保留原有的普通冷却配置，要调整为 10 分钟，请设置 `cooldown-seconds: 600` 后执行 `/baymcdupe reload`。

## 从源码构建

安装 JDK 25 后，在项目根目录运行以下命令。

```powershell
.\gradlew.bat build
```

Linux 和 macOS 使用 `./gradlew build`。

## 许可证

本项目使用 GPL-3.0，详情见 [LICENSE](LICENSE)。


## bStats

[![bStats](https://bstats.org/signatures/bukkit/BayMcDupe.svg)](https://bstats.org/plugin/bukkit/BayMcDupe/35828)
