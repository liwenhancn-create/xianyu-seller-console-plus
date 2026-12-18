# 闲鱼卖家控制台 · Plus

> 面向自有闲鱼账号的本地化运营工具：统一管理账号、商品、消息、发货、库存与自动化任务。
> 本仓库是基于上游 [yuchen0x1/Xianyu-Assistant](https://github.com/yuchen0x1/Xianyu-Assistant) `v3.5.27` 与其 3.5.29 加固分支起步的**独立演进分支（Plus 线）**，当前版本 **3.5.41**。在保持数据与功能兼容的前提下，持续打磨桌面端完整 UI 体系、消息同步可靠性、AI 自动回复、账号连接健壮性与开箱体验，并提供可选组件 **Guardian 账号看门狗**。

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
[![Version](https://img.shields.io/badge/version-3.5.41-blue.svg)](../../releases)
[![Base](https://img.shields.io/badge/base-v3.5.27%20%2B%203.5.29%20hardening-blue.svg)](https://github.com/yuchen0x1/Xianyu-Assistant)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](#环境要求)

## 原作者与来源（请先读）

| 角色 | 作者 / 仓库 |
|---|---|
| 原始项目作者 | **IAMLZY2018** — [IAMLZY2018/XianYuAssistant](https://github.com/IAMLZY2018/XianYuAssistant) |
| v3 主线维护者 | **yuchen0x1** — [yuchen0x1/Xianyu-Assistant](https://github.com/yuchen0x1/Xianyu-Assistant)（本分支从 `v3.5.27` commit `748b5694` 起步，并逐提交合入其 3.5.29 加固分支改动） |
| 本分支 | **liwenhancn-create / Plus 版** — 非官方独立分支，自 3.5.29 社区加固版起独立演进，遵循 Apache-2.0 |

本分支不代表原作者立场，也不替原作者承接问题；与上游相同的功能、界面和缺陷均归功于原作者。

## 核心能力

- 账号管理与扫码登录、多账号隔离、Cookie 过期识别与扫码引导
- 商品、SKU、订单同步与导出（Excel）
- 自动发货、多段模板、卡密库存、失败补偿、自动确认发货
- 自动回复、关键词规则、AI 回复（可选）与人工接管
- 实时消息中心、待办汇总、数据面板、每日经营日报（22:00 可选邮件推送）
- 商品擦亮、发布模板、议价策略、定时任务
- Webhook、备份恢复、监控告警、操作审计、RBAC
- 一键诊断包（自动脱敏）与首次上手清单

仅提供网页版，电脑和手机通过浏览器访问同一个控制台；默认只监听 `127.0.0.1:12400`，数据全部存在本机 SQLite（`dbdata/`）。AI、邮件、Webhook、代理池等能力是否启用由你的配置决定。

<p align="center">
  <img src="docs/images/xianyu-seller-console-dashboard-v3.5.21.png" alt="闲鱼卖家控制台数据面板" width="1200">
</p>

> **使用边界**：请仅用于你有权管理的账号和数据，并遵守闲鱼及相关第三方服务的用户协议、隐私政策和适用法律。本项目不鼓励绕过平台安全机制或实施滥发、欺诈等违规行为。

## Plus 线相对上游的增强

### 继承自 3.5.29 社区加固版

1. **Guardian 账号看门狗（`ops/guardian.pyw`，可选组件）**：离线弹窗告警、服务自愈（60 秒端口探测、清理残留 JVM 再拉起）、每 6 小时 SQLite Online Backup 一致性快照、日志轮转清理
2. **Token 失败中文诊断**：`WebSocketTokenServiceImpl` 输出可执行建议（会话过期/滑块验证/平台风控分类提示），附单元测试 `TokenFailureDiagnosisTest`
3. **HTTP 非 2xx 错误响应摘要**进入风控/过期关键字判断（上游直接丢弃）
4. **安全响应头**：全站 CSP（脚本仅同源）、`X-Content-Type-Options`、`X-Frame-Options`、`Referrer-Policy`、`Permissions-Policy`、`Cross-Origin-Opener-Policy`
5. **请求编号追踪**：每个请求返回 `X-Request-Id` 并写入 MDC 日志，报障可精确定位
6. **备份导入预检**：导入前只读解析备份，展示模块、条数、缺失字段与告警（缺失字段排序输出）
7. **出站请求加固**：图片下载与 Webhook 仅允许公网地址、DNS 校验结果固定复用、禁重定向，防 SSRF/DNS 重绑定
8. **文案扫描防 ReDoS**：AI 润色保护改用零回溯确定性扫描器 + 长度闸门前置
9. **旧库升级修复**：旧库缺列时索引延迟补建，3.4.x → 3.5.x 可直接升级

详细根因、代码位置与验证记录见 [`docs/FORK_CHANGES.md`](docs/FORK_CHANGES.md)。

### Plus 线独立演进（3.5.30 → 3.5.41）

- **桌面 UI 体系**：22 个页面全部打磨（消息中心、待办、订单、商品、连接管理、数据面板、运营日志等），经 22 路由 × 3 档视口全量巡检，无横向溢出、无控制台报错
- **消息可靠性**：会话待回复判定重写、会话列表静默轮询、切号即时刷新、消息去重与方向修正
- **连接健壮性**：Cookie 过期/失效与"未配置"区分提示（引导扫码更新）、连接失败提示去重
- **AI 自动回复**：启用前置校验（未配置 AI 时给出明确引导）、配置查重、回复就绪校验
- **每日经营日报**：22:00 自动汇总（邮件 + 设置页开关 + 手动发送）
- **工程化发布**：Windows 包瘦身（Playwright 仅保留 Windows 运行时）、JVM 参数与 gzip 调优、SQLite 日常保养（VACUUM/磁盘告警）、投递历史游标分页、国内更新加速前缀
- **质量基建**：控制器异常统一收口（不向前端透传内部信息）+ 泄露守卫契约测试；后端 814 项、前端 56 项测试全通过

## 技术栈

| 组件 | 技术 / 说明 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.5.x、MyBatis-Plus、SQLite、WebSocket、Playwright、OkHttp、JJWT、EasyExcel |
| Web 前端 | Vue 3.5、TypeScript、Vite、Vitest |
| AI | Spring AI，支持 OpenAI 兼容接口（默认关闭，需自行配置 Key） |
| 可观测性 | Spring Boot Actuator、Micrometer、Prometheus |
| 部署 | Release JAR、源码构建 JAR、Docker、本机开发、systemd + Nginx |
| 数据 | 本地 SQLite，默认位于 `dbdata/` |
| 外部看护 | `ops/guardian.pyw`（Python 标准库，可选） |

## 快速开始

### 环境要求

- Java 21
- 源码构建 JAR 还需要 Node.js `20.19+` 或 `22.12+`
- Guardian 需要 Python 3.10+（只用标准库）

### 方式一：使用 Release JAR

1. 从本仓库 [Releases](../../releases) 下载 `XianYuSellerConsole-<版本>.jar` 与对应 `.sha256`
2. 校验 SHA-256 后运行：

```bash
java -Xms256m -Xmx1024m -Dserver.port=12400 -jar XianYuSellerConsole-3.5.41.jar
```

3. 浏览器打开 <http://localhost:12400>

### 方式二：从源码构建

```bash
cd vue-code
npm ci
npm run build

cd ..
./mvnw -B -ntp -DskipTests clean package
java -jar target/XianYuSellerConsole-3.5.41.jar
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

- 基线：`yuchen0x1/Xianyu-Assistant` tag `v3.5.27`（commit `748b5694`，Apache-2.0）；另按提交合入了上游 3.5.29 加固分支的 3 个提交（出站请求/DNS 固定、安全响应头/请求追踪/备份预检、文案 ReDoS 修复）
- 本项目是独立维护的社区分支（Plus 线），不代表上游官方；上游的 QQ 群、Telegram、Star History 等渠道归上游所有，本分支问题请在本仓库提 Issue
- 欢迎把本分支的修复以 PR 反馈给上游；上游若合并同一修复，本分支会跟进同步
- 详细根因、文件位置与测试记录见 [`docs/FORK_CHANGES.md`](docs/FORK_CHANGES.md)

## 许可证与致谢

- 沿用 **Apache License 2.0**，详见 [`LICENSE`](LICENSE)
- 原始项目：**闲鱼卖家运营控制台（XianYuSellerConsole）**，作者 [yuchen0x1](https://github.com/yuchen0x1)，<https://github.com/yuchen0x1/Xianyu-Assistant>
- 使用和再分发时请保留上游版权声明、本说明与 `LICENSE`
