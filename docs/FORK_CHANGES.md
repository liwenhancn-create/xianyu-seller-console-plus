# 本分支相对上游 v3.5.27 的改动说明

上游基线：`yuchen0x1/Xianyu-Assistant` tag `v3.5.27`（commit `748b56949f3e9d288d07417c54aa38696d09d6da`，Apache-2.0）。

本分支只做低风险加固，不新增数据库表、不改变自动发货/自动回复的业务判定。

## 1. 修复旧库升级时 schema.sql 先于迁移执行导致的启动失败

### 现象

从 3.4.x 旧库直接启动 3.5.27 时，首次启动失败并抛出：

```
SQLiteException: no such column: delivered_time
```

### 根因

- `DatabaseConfig.initDatabase()` 在创建 `DataSource` 时就会把 `sql/schema.sql` 全文执行一遍。
- 3.5.27 的 `schema.sql` 包含：
  ```sql
  CREATE INDEX IF NOT EXISTS idx_kami_item_pending
      ON xianyu_kami_item(status, delivered_time, used_time);
  ```
- 但旧库的 `xianyu_kami_item` 没有 `delivered_time` 列；该列要到之后 `DatabaseInitListener` 调用 `SchemaMigrator` 执行 `V3_25__kami_delivered_time.sql` 才会被 `ALTER TABLE` 添加。
- 于是升级启动顺序为：`schema.sql`（失败）→ 迁移（根本走不到）。

### 修复

`src/main/java/com/feijimiao/xianyuassistant/config/DatabaseConfig.java`：

- 执行 `schema.sql` 的每条语句时，若语句是 `CREATE INDEX` 且 SQLite 报错信息为 `no such column`，记录 WARN 并跳过本条，不再中断启动。
- 其余任何 SQL 异常仍然抛出，不掩盖真正的问题。
- 随后 `SchemaMigrator` 正常执行迁移补列；`DatabaseInitListener.checkAndCreateIndexes()` 在迁移之后补建缺失索引。

### 测试

新增 `src/test/java/com/feijimiao/xianyuassistant/config/DatabaseConfigLegacyUpgradeTest.java`：

1. 用当前代码建出完整库并完成迁移；
2. 回退为旧库状态（删除 `idx_kami_item_pending` 等索引、`DROP COLUMN delivered_time / lease_token / delivery_template_id`、删除 `schema_version` 里 `3_25/3_26/3_27` 三条记录）；
3. 再次调用 `DatabaseConfig.dataSource()`，验证不再抛异常；
4. 运行 `DatabaseInitListener`，验证列、索引与迁移版本记录全部补齐。

## 2. Token 刷新失败日志可诊断

### 现象

Token 接口失败时，上游日志只有：

```
【账号1】获取accessToken失败，响应长度: 114
```

无法区分是会话过期、需要滑块验证、风控还是服务端繁忙。

### 修复

`src/main/java/com/feijimiao/xianyuassistant/service/impl/WebSocketTokenServiceImpl.java`：

- `ret` 列表解析后生成摘要（最多 3 项、仅保留去重后的状态项、截断到 180 字符），失败日志改为：
  ```log
  【账号1】获取accessToken失败，ret=FAIL_SYS_SESSION_EXPIRED::Session过期，响应长度: 114
  ```
- HTTP 非 2xx 分支补充读取响应体并输出截断摘要（220 字符），同时将该响应体传入原有失败处理流程，使 `handleTokenFailure` 的风控/过期关键字判断也能命中。
- 不输出 Cookie、accessToken、完整响应体；控制字符会被压缩为空格，避免日志注入或超长行。

## 3. 更新检查与自更新默认关闭

`src/main/resources/application.yaml` 默认值调整：

| 配置 | 原默认 | 新默认 |
|---|---|---|
| `update-check.enabled` | `true` | `false` |
| `self-update.enabled` | `true` | `false` |
| `self-update.auto-update` | `true` | `false` |

原因：

- 自更新会替换 JAR 文件名，外部守护脚本（如按固定 JAR 名启动）会在下次重启时找不到文件；社区分支也不应默认自动替换成上游产物。
- 上游发布过只打 tag 未上传 JAR 资产的版本时，自动更新会周期性失败并写错误日志。
- 需要恢复原行为时设置环境变量：
  `XIANYU_ASSISTANT_UPDATE_CHECK_ENABLED=true`、`XIANYU_ASSISTANT_SELF_UPDATE_ENABLED=true`、`XIANYU_ASSISTANT_AUTO_UPDATE_ENABLED=true`。

## 验证记录

- `DatabaseConfigLegacyUpgradeTest`：通过（修复前抛 `no such column: delivered_time`）
- `ApplicationYamlSecurityDefaultsTest`、`VersionConsistencyTest`、`SensitiveMessageLoggingTest`：通过
- 其余测试与完整打包结果见本仓库提交说明 / Release

## 4. 新增 `ops/guardian.pyw`：账号看门狗 + 安全快照守护（可选）

上游只提供程序本身的运行能力，不监控“进程活着但账号已离线”。本分支新增一个零依赖（Python 标准库）的 Windows 可选守护脚本：

- 掉线看门狗：读取 `xianyu_cookie.cookie_status` + 扫描当日 `logs/<date>/all.log`；Cookie 过期/停止保活 → `offline`，15 分钟内 ≥3 次 Token/重连失败 → `unstable`；桌面置顶弹窗 + 蜂鸣 + 独立 `guardian-alerts.log`，同一问题 2 小时内最多提醒一次；恢复记 `ACCOUNT RECOVERED`。
- 服务自愈：60 秒探测 `http://127.0.0.1:<port>/`；无响应时先 clean 残留控制台 JVM 防双开，再以 `javaw` 拉起并等待恢复；JVM 开启 `ExitOnOutOfMemoryError`，OOM 后可被拉起。
- 一致性快照：每 6 小时使用 SQLite Online Backup API（不是直接复制正在写入的库文件），并备份 `delivery-content.txt`、`credential-secret.key`、`jwt-secret.key`，按类别轮换。
- 维护：清理 14 天前日志目录、轮转超过 1 MiB 的 `guardian.log`；拉起时默认注入 `XIANYU_ASSISTANT_AUTO_UPDATE_ENABLED=false`。
- 用法见 `ops/README.md`；只读自检：`python guardian.pyw --console-dir <部署目录> --watch 2 --check`。
