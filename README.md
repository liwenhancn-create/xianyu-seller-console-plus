# 闲鱼卖家运营控制台 · 社区加固版

> 面向自有闲鱼账号的本地化运营工具：统一管理账号、商品、消息、发货、库存与自动化任务。
> 本仓库基于上游 [yuchen0x1/Xianyu-Assistant](https://github.com/yuchen0x1/Xianyu-Assistant) **v3.5.27**，并合入上游未正式发布的加固分支（`codex/v3.5.29-hardening`、`security/outbound-url-and-content-boundaries`、`fix/redos-delivery-polish`），源码版本为 **3.5.29**。在保持数据与功能兼容的前提下，新增 **旧库升级修复、Token 故障诊断、默认安全配置** 以及可选组件 **Guardian 账号看门狗**。

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
[![Base](https://img.shields.io/badge/base-v3.5.27%20%2B%20v3.5.29%20hardening-blue.svg)](https://github.com/yuchen0x1/Xianyu-Assistant)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](#环境要求)

## 原作者与来源（请先读）

| 角色 | 作者 / 仓库 |
|---|---|
| 原始项目作者 | **IAMLZY2018** — [IAMLZY2018/XianYuAssistant](https://github.com/IAMLZY2018/XianYuAssistant) |
| v3 主线维护者 | **yuchen0x1** — [yuchen0x1/Xianyu-Assistant](https://github.com/yuchen0x1/Xianyu-Assistant)（本分支从 `v3.5.27` commit `748b5694` 起步，并逐提交合入其 3.5.29 加固分支改动） |
| 本分支 | **liwenhancn-create / 社区加固版** — 非官方分支，整合上游待发布的安全加固并增加下方列出的增强，遵循 Apache-2.0 |

本分支不代表原作者立场，也不替原作者承接问题；与上游相同的功能、界面和缺陷均归功于原作者。

## 本分支新增了什么（功能增强）

1. **Guardian 账号看门狗（`ops/guardian.pyw`，全新可选组件）**
   - 监控主账号是否离线：Cookie 过期 / 自动重连停止 → 桌面置顶弹窗 + 蜂鸣 + `guardian-alerts.log`，2 小时冷却；15 分钟内 ≥3 次 Token/重连失败提前预警「连接异常」；恢复后记录 `ACCOUNT RECOVERED`
   - 服务自愈：60 秒探测端口，无响应时先清理残留 JVM 再拉起，避免双开写同一 SQLite；JVM 启用 `ExitOnOutOfMemoryError`
   - 一致性快照：每 6 小时用 SQLite Online Backup API 备份数据库（不再直接拷贝正在写入的文件），同时归档 `delivery-content.txt` 与两个密钥文件，按类型轮换
   - 日志维护：清理 14 天前日志目录、轮转守护日志；拉起时默认禁用程序内自动更新
2. **Token 失败中文诊断结论（`WebSocketTokenServiceImpl`）**
   - 产生 `ret` 摘要的同时输出可执行建议，例如「会话或令牌已过期：先尝试自动续期，仍失败需在控制台重新扫码登录」「需要滑块验证：请按控制台提示完成人工验证」「触发平台风控：已转入人工验证/暂停流程」等；附单元测试 `TokenFailureDiagnosisTest`
3. **HTTP 非 2xx 时记录错误响应摘要，并将其交给风控/过期关键字判断流程**（原先直接丢掉了错误响应体）
4. **合入上游 3.5.29 待发布安全加固**
   - **安全响应头**：全站启用 CSP（脚本仅同源，不放开 `unsafe-inline`/`unsafe-eval`）、`X-Content-Type-Options`、`X-Frame-Options`、`Referrer-Policy`、`Permissions-Policy`、`Cross-Origin-Opener-Policy`
   - **请求编号追踪**：每个请求返回 `X-Request-Id` 并写入 MDC 日志，报障时可用编号在日志里精确定位单次请求
   - **备份导入预检**：导入前先只读解析备份，展示模块、记录条数、缺失字段与告警，确认后再导入；仅管理员可用
   - **出站请求加固**：图片下载与 Webhook 仅允许解析到公网地址，校验后的 DNS 结果固定用于实际连接，禁止重定向，防 SSRF/DNS 重绑定；代理环境强制直连避免绕过校验
   - **文案扫描防 ReDoS**：AI 润色保护改用零回溯的确定性扫描器，并在令牌还原/敏感片段扫描之前限制模型输出长度

## 优化了哪些缺陷

| # | 缺陷（上游 v3.5.27） | 本分支修复 |
|---|---|---|
| 1 | **旧库升级首次启动失败**：`schema.sql` 先于迁移脚本执行，旧库缺少 `delivered_time` 列时 `CREATE INDEX idx_kami_item_pending` 抛 `no such column: delivered_time`，应用起不来（3.4.x → 3.5.27 实测复现） | `DatabaseConfig` 仅对「`CREATE INDEX` + `no such column`」的语句记录 WARN 并延迟到迁移后由初始化流程补建索引；其他 SQL 错误仍照常抛出。附回归测试 `DatabaseConfigLegacyUpgradeTest` |
| 2 | **Token 刷新失败无法定位原因**：日志只有 `获取accessToken失败，响应长度: 114`，分不清会话过期、滑块还是风控 | 输出脱敏截断的 `ret` 状态摘要（最多 3 项、≤180 字符）与中文诊断；不写 Cookie、accessToken 或完整响应体 |
| 3 | **在线更新/自更新默认开启**：会替换 JAR 文件名、绕过外部守护脚本；上游只打 tag 未上传安装包的版本（v3.5.28）会让自动更新每 6 小时空跑一次失败 | `update-check` / `self-update` / `auto-update` 默认关闭，可用环境变量显式恢复（见下方配置表） |
| 4 | **备份预检缺失字段顺序不确定**：处理器返回的 `Set.of(...)` 遍历顺序随机，同一份备份的报错/缺失字段顺序可能每次不同 | `preflightImport` 对缺失必需字段排序后再输出，报错一次列出全部缺失字段；补回归用例 `reportsMissingRequiredFieldsAsError` |
| 5 | **AI 润色超长输出会进入回溯正则**（上游 CodeQL `java/polynomial-redos`） | 采用零回溯扫描器 + 长度闸门前置；额外加入 12 万字符纯字母输出的 2 秒时限回归测试 |

详细根因、代码位置与验证记录见 [`docs/FORK_CHANGES.md`](docs/FORK_CHANGES.md)。

## 产品简介

「闲鱼卖家运营控制台」历史名称为「闲鱼自动发货助手」，是一套部署在自己电脑或服务器上的卖家运营工具，把账号连接、商品资料、消息处理、自动回复、自动发货、卡密库存、任务调度、Webhook、备份和监控集中到一个本地控制台中。

- 仅提供网页版，电脑和手机通过浏览器访问同一个控制台
- 默认只监听 `127.0.0.1:12400`，数据全部存在本机 SQLite（`dbdata/`）
- AI、邮件、Webhook、代理池等能力是否启用由你的配置决定

<p align="center">
  <img src="docs/images/xianyu-seller-console-dashboard-v3.5.21.png" alt="闲鱼卖家运营控制台数据面板" width="1200">
</p>

> **使用边界**：请仅用于你有权管理的账号和数据，并遵守闲鱼及相关第三方服务的用户协议、隐私政策和适用法律。本项目不鼓励绕过平台安全机制或实施滥发、欺诈等违规行为。

## 技术栈

| 组件 | 技术 / 说明 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.5.16、MyBatis-Plus、SQLite、WebSocket、Playwright、OkHttp、JJWT、EasyExcel |
| Web 前端 | Vue 3.5、TypeScript、Vite、Vitest |
| AI | Spring AI，支持 OpenAI 兼容接口（默认关闭，需自行配置 Key） |
| 可观测性 | Spring Boot Actuator、Micrometer、Prometheus |
| 部署 | Release JAR、源码构建 JAR、Docker、本机开发、systemd + Nginx |
| 数据 | 本地 SQLite，默认位于 `dbdata/` |
| 外部看护 | `ops/guardian.pyw`（Python 标准库，可选） |

## 核心能力

- 账号管理与扫码登录、多账号隔离
- 商品、SKU、订单同步与导出（Excel）
- 自动发货、多段模板、卡密库存、失败补偿、自动确认发货
- 自动回复、关键词规则、AI 回复（可选）与人工接管
- 商品擦亮、发布模板、议价策略、定时任务
- Webhook、备份恢复、监控告警、操作审计、RBAC

完整功能说明见 [`docs/`](docs/)，更多上游文档见上游仓库。

## 快速开始

### 环境要求

- Java 21
- 源码构建 JAR 还需要 Node.js `20.19+` 或 `22.12+`
- Guardian 需要 Python 3.10+（只用标准库）

### 方式一：使用 Release JAR

1. 从本仓库 Releases 下载 `XianYuSellerConsole-<版本>.jar` 与对应 `.sha256`
2. 校验 SHA-256 后运行：

```bash
java -Xms256m -Xmx1024m -Dserver.port=12400 -jar XianYuSellerConsole-3.5.29.jar
```

3. 浏览器打开 <http://localhost:12400>

### 方式二：从源码构建

```bash
cd vue-code
npm ci
npm run build

cd ..
./mvnw -B -ntp -DskipTests clean package
java -jar target/XianYuSellerConsole-3.5.29.jar
```

Windows 下 Maven 使用 `mvnw.cmd`。前端构建产物不提交到仓库，打包前必须先执行 `npm run build`。

### 首次使用

1. 启动后在浏览器打开 <http://localhost:12400>，按提示创建管理员账号（数据库为空时，第一个注册账号为 `ADMIN`）
2. 在「账号管理 / 连接管理」中扫码登录闲鱼账号
3. 在「自动发货」中为商品配置发货内容（纯文本 / 网盘链接 / 卡密模板）
4. 用小号拍一单实测自动发货，再正式使用
5. 可选：复制 `ops/guardian.pyw` 到部署目录，按 [`ops/README.md`](ops/README.md) 启用掉线弹窗告警

## 数据、备份与升级

- `dbdata/xianyu_assistant.db`：SQLite 主库
- `dbdata/credential-secret.key`、`dbdata/jwt-secret.key`：加密密钥，**丢失后 Cookie 无法解密，必须与数据库一起备份**
- `dbdata/backups/`：备份目录（Guardian 每 6 小时自动生成一致性快照）
- 升级步骤：停止程序 → 备份整个 `dbdata/` → 替换 JAR → 启动并检查日志 → 用测试单验证自动发货

## 配置变更速查

| 环境变量 | 上游默认 | 本分支默认 | 说明 |
|---|---|---|---|
| `XIANYU_ASSISTANT_UPDATE_CHECK_ENABLED` | `true` | `false` | 启动后检查 GitHub 新版本 |
| `XIANYU_ASSISTANT_SELF_UPDATE_ENABLED` | `true` | `false` | 允许应用内替换 JAR |
| `XIANYU_ASSISTANT_AUTO_UPDATE_ENABLED` | `true` | `false` | 每 6 小时自动检查并升级 |

需要恢复自动更新时，把对应环境变量设为 `true` 即可。

## 与上游的关系

- 基线：`yuchen0x1/Xianyu-Assistant` tag `v3.5.27`（commit `748b5694`，Apache-2.0）；另按提交合入了上游 3.5.29 加固分支的 3 个提交（出站请求/DNS 固定、安全响应头/请求追踪/备份预检、文案 ReDoS 修复），上游尚未正式发布这些提交
- 本项目是独立维护的社区分支，不代表上游官方；上游的 QQ 群、Telegram、Star History 等渠道归上游所有，本分支问题请在本仓库提 Issue
- 欢迎把本分支的修复以 PR 反馈给上游；上游若合并同一修复，本分支会跟进同步
- 详细根因、文件位置与测试记录见 [`docs/FORK_CHANGES.md`](docs/FORK_CHANGES.md)

## 许可证与致谢

- 沿用 **Apache License 2.0**，详见 [`LICENSE`](LICENSE)
- 原始项目：**闲鱼卖家运营控制台（XianYuSellerConsole）**，作者 [yuchen0x1](https://github.com/yuchen0x1)，<https://github.com/yuchen0x1/Xianyu-Assistant>
- 使用和再分发时请保留上游版权声明、本说明与 `LICENSE`
