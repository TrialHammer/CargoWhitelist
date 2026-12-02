# 接入白名单来源

在 `plugins/CargoWhitelist/` 编辑 `config.yml`。`data.yml` 由插件保存同步结果、手动名单和刷新的令牌。开始前先从控制台确认管理员已用 `cw add` 加入手动名单。[默认字段](../src/main/resources/config.yml)

## 单服或主节点

1. 保持 `mode: master`，在 `tencent` 下填写应用凭据、文档 ID 和表头对应关系。
2. `source: range` 读取普通在线表格，`smartsheet` 读取智能表。不了解文档类型时用 `auto`，它依次尝试普通表、智能表、导出。已知道类型就直接选它，避免无谓的导出请求。
3. 不向 Wiki 发布时设 `wiki.enabled: false`。要给从服供数时，配置 MediaWiki API、机器人凭据和目标页面，再执行 `/cw reload`。

若使用「是否发放」与「是否仍有效」两列，已发放且仍有效才在册，已发放且失效表示撤销，未发放的行忽略。同名多行以任一在册记录为准。表格中没有某一行并不等于撤销，Wiki 同步不会据此删人。

## 只读取 Wiki 的从节点

设 `mode: slave`。让 `verified-players` 和 `revoked-players` 分别指向两份 MediaWiki Cargo 导出结果。两份都要返回 `ID` 字段，并设置能覆盖完整名单的 `limit`。运行 `/cw reload`，观察两份结果都通过读取与校验后再测试登录。

从节点不主动向 Wiki 推送。若不希望从服的 `/cw add` 尝试写 Wiki，也要设 `wiki.enabled: false`。手动加人首先在本服生效。

## 排障与升级

| 现象 | 先检查 |
| --- | --- |
| 玩家在名单里却被拒 | 使用服务器实际收到的登录名，大小写和基岩版前缀也必须一致。 |
| 接口暂时失败或只取得半份数据 | 插件保留上次成功结果。查两条导出地址和条数，腾讯接口若限流则等冷却后再查。 |
| 改了令牌但仍用旧值 | 停服检查 `data.yml` 的非空 `access-token` 和 `refresh-token`，它们优先于配置。不要为换令牌删除手动名单和缓存。 |
| 升级后不能登入 | 配置或数据无法在启动时读取会暂时关闭登录。修复文件，从控制台执行 `cw reload`。重载失败时保留之前的名单。 |

`enabled: false` 关闭的是登录拦截，不是同步任务。升级前备份整个数据目录。插件只在数据文件还没有相应字段时迁入旧名单，写入新版本前保存同目录的 `.bak`。不需要手改 `config-version` 或 `data-version`。

真实凭据只填到服务端配置。仓库里的 `config.local.yml` 可作为本地副本，构建和服务器都不会自动读取它。
