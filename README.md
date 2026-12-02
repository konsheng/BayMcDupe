<img src="https://avatars.githubusercontent.com/u/359742412" alt="4V4D Logo" width="64" align="right">

# BayMcDupe

BayMcDupe 是适用于 Paper 和 Folia 26.1.2 的物品复制插件。玩家可以复制主手的手持物品，物品只放入屏幕底部的 9 格物品栏。物品栏空间不足时候，多余的会被舍弃。复制会保留物品的名称、附魔、耐久和容器内容。

## 使用方法

主命令 `/baymcdupe [份数]`，别名 `/dupe`。

## 安装要求

1. 最低使用 Java 25。
2. 最低使用 Paper 或 Folia 26.1.2 服务器。

## 权限与冷却

| 权限 | 默认授权 | 作用 |
| --- | --- | --- |
| `baymcdupe.use` | 所有玩家 | 使用复制命令 |
| `baymcdupe.bypass.cooldown` | 默认关闭 | 跳过已有冷却，本次复制也不产生新冷却。玩家仍需使用权限，并遵守份数上限和黑名单 |
| `baymcdupe.reload` | OP | 重载插件配置和语言文件，可独立于复制权限授予 |

冷却按玩家单独计算，默认 30 秒。重新登录或服务器正常重启后，剩余时间继续计算。物品栏已满导致副本全部舍弃时也计入冷却。命中黑名单、空手或参数无效时不消耗冷却。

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
