# ops/guardian.pyw — 本地守护与账号看门狗（可选）

`guardian.pyw` 是一个零依赖（仅 Python 标准库）的 Windows 守护脚本，解决“程序活着但店已经离线”这种静默故障。它不修改程序、不改数据库结构，只做外部看护。

## 它能做什么

| 能力 | 说明 |
|---|---|
| 服务存活拉起 | 每 60 秒访问 `http://127.0.0.1:<port>/`；无响应则清理残留的控制台 JVM，再用 `javaw` 拉起 JAR 并等待恢复 |
| 账号掉线看门狗 | 读 SQLite `xianyu_cookie.cookie_status` + 扫描当日 `logs/<date>/all.log`。Cookie 过期/出现停止保活标记 → `offline`；15 分钟内 ≥3 次 Token/重连失败 → `unstable`；弹出置顶桌面窗 + 蜂鸣 + 写 `guardian-alerts.log`，同一问题每 2 小时最多提醒一次；恢复在线后记 `ACCOUNT RECOVERED` |
| 一致性快照 | 每 6 小时用 SQLite Online Backup API 生成数据库一致性快照，并备份 `delivery-content.txt`、`credential-secret.key`、`jwt-secret.key` 到 `dbdata/backups/`，按类别轮换（库 20 / 内容 6 / 密钥各 4） |
| 维护 | 每 24 小时清理 14 天前的 `logs/<date>` 目录、轮转超过 1 MiB 的 `guardian.log` |
| 默认安全 | 拉起时显式设置 `XIANYU_ASSISTANT_AUTO_UPDATE_ENABLED=false`，避免运行中 jar 被自更新替换；单实例锁 `guardian.pid` 防止重复运行 |

## 部署

1. 安装 Python 3.10+（Windows 可用官方安装包，或用 `py` 启动器）。
2. 把 `guardian.pyw` 复制到控制台部署目录（与 `XianYuSellerConsole-*.jar`、`dbdata\` 同级）。
3. 先做只读自检，确认账号识别是否正确：

```powershell
python guardian.pyw --check --watch 2
# 例：{'account': 2, 'nickname': '...', 'state': 'online', 'cookie_status': 1, 'fail_count': 0}
```

4. 后台常驻启动（无窗口）：

```powershell
Start-Process pythonw -ArgumentList '"D:\xianyu-console\guardian.pyw" --watch 2' -WorkingDirectory "D:\xianyu-console" -WindowStyle Hidden
```

5. 如需开机自启，把上面的命令加入“任务计划程序”（登录时触发）即可。

### 参数

| 参数 | 默认值 | 说明 |
|---|---|---|
| `--console-dir` | 脚本所在目录 | 部署目录（JAR、`dbdata`、`logs` 所在处） |
| `--port` | `12400` | 控制台端口 |
| `--watch` | `2` | 监控的账号 ID，多个用逗号分隔；只对主账号告警时填一个即可 |
| `--interval` | `60` | 探测间隔（秒） |
| `--no-popup` | 关闭 | 不弹窗，只写日志和蜂鸣 |
| `--check` | — | 只评估一次并打印当前状态后退出（只读） |
| `--self-test` | — | 弹一个 3 秒自动关闭的测试窗后退出 |

## 排障

- 看 `guardian.log`（守护动作/状态迁移）、`guardian-alerts.log`（每次告警留痕，单独保留不受 guardian.log 轮转影响）
- 退出守护：结束对应 `pythonw` 进程即可；`guardian.pid` 只是防重复锁
- 弹窗 2 小时冷却：同一账号仍处于异常时不会每次循环都弹；状态变化或恢复后会重新计数
