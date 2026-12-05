<img src="https://avatars.githubusercontent.com/u/359742412" alt="4V4D Logo" width="64" align="right">

# BayMcDupe

BayMcDupe 是适用于无规则服务器的物品复制插件。支持  Paper 和 Folia 26.1.2。玩家可以对手持物品进行复制。

## 功能

- 复制手持物品时保留物品属性和容器内容。
- 背包空间不足时进行舍弃，一个都放不下时免扣冷却。
- 可按玩家权限设置复制冷却时长或免除冷却。
- 支持物品黑名单，触发时阻止复制并记录日志。
- 可自定义提示和音效，支持在线重载配置和语言文件。

## 使用方法

| 命令 | 作用 |
| --- | --- |
| `/baymcdupe` | 主命令 |
| `/baymcdupe help` | 显示命令列表和用法 |
| `/dupe [数量]` | 复制主手物品 |
| `/baymcdupe dupe [数量]` | 复制主手物品 |
| `/baymcdupe reload` | 重载配置和语言文件 |

## 安装要求

1. 最低使用 Java 25。
2. 最低使用 Paper 或 Folia 26.1.2 服务器。

## 权限与冷却

| 权限 | 默认授权 | 作用 |
| --- | --- | --- |
| `baymcdupe.dupe` | 所有玩家 | 使用复制命令 |
| `baymcdupe.cooldown.<秒数>` | 默认关闭 | 自定义冷却时间 |
| `baymcdupe.bypass.cooldown` | OP | 绕过冷却时间限制 |
| `baymcdupe.bypass.blacklist` | OP | 绕过黑名单限制 |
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
