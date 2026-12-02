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
| `baymcdupe.bypass.cooldown` | 默认关闭 | 绕过冷却限制 |
| `baymcdupe.reload` | OP | 重载插件配置和语言文件 |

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
