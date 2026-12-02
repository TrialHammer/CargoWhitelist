# CargoWhitelist

把腾讯文档中的在册名单用作 Minecraft 登录白名单。单服可以直接读表，多服可以让一台主节点写入 MediaWiki，其余节点从 Wiki 读取。

## 快速开始

1. 用 JDK 21 或更新版本和 Maven 运行 `bash build.sh`，把 `target/CargoWhitelist-1.0-SNAPSHOT.jar` 放进 Paper 或 Folia 服务端的 `plugins/`。
2. 启动后从控制台运行 `cw add <玩家>`，给首位管理员保留登录入口。登录拦截默认开启，名单尚未同步时不要只靠游戏内权限。
3. 在生成的 `plugins/CargoWhitelist/config.yml` 选定节点角色并填入真实接口，再运行 `cw reload`。[同步配置](docs/configuration.md)

## 命令

所有命令均需 `cargowhitelist.admin`，默认给 OP。游戏内使用 `/cw`，完整别名为 `/cargowhitelist`。

| 命令 | 作用 |
| --- | --- |
| `/cw add <玩家>` | 手动放行，立即作用于本服 |
| `/cw remove <玩家>` | 撤销手动放行。仍在同步名单的玩家可以登录 |
| `/cw list` | 查看本服手动名单 |
| `/cw reload` | 重读本地配置和数据 |

构建脚本跳过测试。开发时可直接运行 `mvn test`。
