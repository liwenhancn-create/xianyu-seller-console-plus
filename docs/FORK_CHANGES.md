# 本分支改动说明（相对上游 v3.5.27 / 合入 v3.5.29 加固）

上游基线：`yuchen0x1/Xianyu-Assistant` tag `v3.5.27`（commit `748b5694`，Apache-2.0）。
当前源码版本：`3.5.29`，另按提交合入上游三个未发布加固提交（保留原作者提交信息）：

| 原提交 | 作者 | 内容 |
|---|---|---|
| `c7bfae5` | yuchen0x1（冷漠不是神） | 出站请求公网地址策略（SSRF/DNS 重绑定加固）+ 无回溯发货文案扫描器 |
| `dd61bbd` | yuchen0x1 | 安全响应头、请求编号追踪、备份导入预检（含前端） |
| `e5a5864` | yuchen0x1 | AI 润色超长输出 ReDoS 修复（其正则改动已被无回溯扫描器取代，仅保留其超长输出回归场景） |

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

## 5. 合入上游出站请求与文案解析加固（原提交 c7bfae5）

- **`PublicAddressPolicy`**：统一判定公网单播地址，排除回环、私网、CGNAT、链路本地、组播、文档/基准测试/保留段、IPv4-mapped IPv6 等；校验结果作为固定 DNS 答案用于实际连接，禁止重定向，并强制 `Proxy.NO_PROXY`，防止系统代理绕过校验（SSRF / DNS 重绑定）。
- **`ImageUploadServiceImpl` / `WebhookService`**：先解析并校验全部地址均为公网，再用 `OkHttpClient` 派生客户端绑定该校验结果建立连接；Webhook 关闭 HTTPS 重定向跟随。
- **`DeliveryContentScanner` + `AIChatController`**：用线性、无回溯扫描器替换 AI 发货文案保护与敏感片段检查中的回溯正则；超长模型输出在令牌还原/敏感片段扫描之前按长度上限拦截。

## 6. 合入安全响应头、请求追踪与备份导入预检（原提交 dd61bbd）

- **`SecurityHeadersFilter`**：全站注入 CSP（`script-src 'self'`，不允许内联脚本）、`X-Content-Type-Options: nosniff`、`X-Frame-Options: DENY`、`Referrer-Policy: no-referrer`、`Permissions-Policy`、`Cross-Origin-Opener-Policy`。
- **`RequestCorrelationFilter`**：每个请求生成/沿用经过字符校验的 `X-Request-Id`，写入响应头与日志 MDC（请求结束清理），便于按故障编号定位日志。
- **备份导入预检**：新增 `POST /api/backup/preflight`（管理员 + `backup:write`），只读解析备份，返回可导入模块、顺序、记录数、缺失字段与告警；前端设置页加入预检展示与故障编号复制。不写库、不解密凭据。

## 7. 本分支追加修复与测试

- **备份预检缺失字段确定性排序**：`DataBackupServiceImpl.resolveModulesToImport()` 先收集全部缺失必需字段，排序后一次性写入报错；`findMissingListKeys()` 返回的缺失列表同样排序，避免 `Set.of(...)` 随机遍历顺序导致预检界面/报错抖动。修复了上游 `DataBackupPreflightTest.reportsMissingRequiredFieldsAsError` 因顺序随机而失败的问题。
- **ReDoS 回归守卫**：`AIChatControllerPolishDeliveryContentTest.rejectsPathologicallyLongModelOutputBeforeAnyFragmentScanning` 使用 12 万字符纯字母模型输出，断言 2 秒内返回「超过220字」，防止未来重构把长度检查移回扫描之后。

## 8. 选中账号跨页面记忆

- 新增 `vue-code/src/composables/useSelectedAccount.ts`：选中账号改为模块级单例并持久化到 `localStorage`（`xianyu_selected_account_id`）。
- 在商品管理、自动发货、自动回复、消息管理、发货记录、操作日志、待发货订单、发货模板、卡密仓库、商品发布、评价中心、连接管理、计划任务之间切换时保留上次选择的账号，不再回到第一个账号；刷新/重启后同样恢复。
- 仅当已选账号被删除或不在当前账号列表中时回落到第一个账号；列表为空时清空选择。
- 新增 `vue-code/tests/selected-account-persistence.test.ts`（5 项）。

## 验证记录（3.5.29 合并后）

- 后端：全量单元测试见 Release 说明（本轮按新增/安全/回归用例先跑 74 项全部通过，随后执行全量 `mvnw package`）。
- 前端：`npm test` 11 个测试文件 50 项通过；`npm run build` 通过（Vue 3 + Vite）。
- 前端构建在受限环境中若因 Vite `emptyOutDir` 一次删除超过 50 个旧构建产物被拦截，可先删除 `src/main/resources/static/assets`（未跟踪的构建产物）再执行 `npm run build`。

## 9. 2026-12-17 本机增强：220 字上限、账号失效熔断、告警去重

- **自动发货内容上限 200 → 220 字**：前端输入框/计数/保存校验、后端配置 DTO `@Size(max=220)`、虚拟发货兜底常量（`OrderServiceImpl`、`AutoDeliveryServiceImpl`）、AI 润色入参与出参上限（`AIChatController`、`AIServiceImpl` 提示词）同步改为 220。WS 在线时正常发货走聊天消息通道，不受虚拟发货 `tradeText` 的 200 字限制；仅断线兜底的虚拟发货 API 在 201–220 字时由平台实际校验决定是否接受，失败会按原逻辑标记失败并释放卡密预占/发告警。
- **Cookie 失效熔断**：`TokenRefreshServiceImpl` 定期保活前检查最新 Cookie 状态，已标记过期(2)/失效(3) 的账号直接跳过 hasLogin 与浏览器兜底，不再每轮空转；`WebSocketServiceImpl.scheduleReconnectLocked` 对非手动重连同样校验，Cookie 非有效状态时停止自动重连，等待用户重新扫码（扫码成功会把状态恢复为 1）。
- **账号告警邮件冷却**：`EmailNotifyServiceImpl` 对同一账号的「WebSocket 掉线 / Cookie 过期 / 风控验证」三类邮件增加 6 小时冷却，发送失败时释放冷却允许重试；避免单个失效账号一天发送数十封重复提醒（实测账号 1 单日 36 封）。
- **更新检查默认仓库**改为本分支 `liwenhancn-create/xianyu-seller-console-plus`（更新检查默认仍关闭）。
- 测试：新增 `EmailNotifyCooldownTest`、`WebSocketServiceImplTest.scheduleReconnectStopsAutomaticallyWhenCookieIsExpired/StillRunsWhenCookieIsValid`、`TokenRefreshServiceCaptchaTest.keepAliveSkipsAccountWhoseCookieIsAlreadyExpired`；字数边界测试同步至 221 拒绝 / 220 通过。

## 10. 修复 3.5.29 CSP 导致商品图/账号头像全部不显示

- **根因**：上游安全头 `dd61bbd` 把 CSP 收紧为 `img-src 'self' data: blob: https:`，而闲鱼返回的商品封面 `cover_pic`、详情图 `info_pic`、账号头像 `avatar_url` 均为 `http://img.alicdn.com/...`，被浏览器直接拦截（页面显示裂图/白图）。
- **修复**：`SecurityHeadersFilter` 的 `img-src` 补回 `http:` 兜底；前端新增 `normalizeImageUrl()`，在 `getGoodsList` / `getGoodsDetail` / `getAccountList` 把阿里 CDN（alicdn/taobaocdn/tbcdn）的 http 图片自动升级为 https（实测返回同一图片 200）。
- 测试：`SecurityHeadersFilterTest` 更新断言；前端 50 项测试通过、`npm run build` 通过。


## 11. 2026-12-17 Plus 增强：每日经营日报与品牌标识

- **每日经营日报**（新增）：`DailyReportService` 按自然日汇总订单总数 / 自动发货成功 / 待发货 / 发货失败 / 成交额、自动回复成功与失败、账号健康度与异常账号清单、当日站内通知数，渲染为 HTML 邮件；默认每天 22:00 发送到已配置邮箱（`app.daily-report.cron`，可用环境变量 `XIANYU_ASSISTANT_DAILY_REPORT_CRON` 覆盖）。
  - 开关：系统设置新增 `daily_report_enabled`（缺省视为开启）；设置页「邮箱通知 → 通知开关」新增「每日经营日报」开关与「立即发送今日日报」按钮（`POST /api/setting/testDailyReport`，需 `settings:write` 权限）。
  - 新增 Mapper 方法：`XianyuGoodsOrderMapper.selectByCreateTimeRange`、`XianyuGoodsAutoReplyRecordMapper.selectByCreateTimeRange`。
  - 备份键 `daily_report_enabled` 已加入系统设置备份。
  - 测试：`DailyReportServiceImplTest`（3 项）、`EmailNotifyDailyReportTest`（1 项）。
- **品牌标识**：侧栏、登录页、关于页与浏览器标题统一显示 “XianYu Seller Console Plus”；关于页新增「本分支增强了什么」清单，并标注上游 yuchen0x1/Xianyu-Assistant、原作者 IAMLZY2018、Apache-2.0。

## 12. 2026-12-18 3.5.32 Plus 增强：上手清单、国内更新加速、一键诊断包

- **首次上手清单**：`GET /api/system/onboarding` 返回账号数、正常 Cookie 数、自动发货配置数；`SetupChecklist.vue` 挂在仪表盘“入门导航”顶部，按真实数据展示三步进度并提供直达按钮，可点“不再显示”（`localStorage` 键 `xianyu_setup_checklist_dismissed_v1`）收起；注册页补充唯一管理员账号/无默认密码/忘记只能清空 `dbdata` 的提示。
- **国内更新加速**：新增 `app.update-check.github-proxy-prefix`（`XIANYU_ASSISTANT_GITHUB_PROXY_PREFIX`，示例 `https://gh-proxy.com`）。`UpdateCheckService.resolveUpdateApiUrl()` 与 `SelfUpdateService.resolveAssets()` 把 GitHub API 地址包成 `前缀/https://api.github.com/...`；下载依次尝试 `jar-base-url` → 加速前缀 → 官方源。安全约束：前缀必须 HTTPS、无凭据/查询串、非 GitHub 官方域；`isTrustedProxiedGithubApiUri` / `isAllowedProxiedGithubApiUri` 仅放行「已配置前缀 + 受信任 GitHub 路径」，非官方主机仍拒绝；内容仍强制 SHA-256 校验。售卖版启动脚本默认开启。
- **一键诊断包**：`DiagnosticBundleService` 生成 zip（`README.txt` / `summary.json` / `recent-log.txt`），`GET /api/system/diagnostics/export`（`settings:read`）下载；summary 只含版本/环境/DB 大小/统计计数/账号与 Cookie 状态（不含昵称、凭据明文），日志取最近日期 `all.log` 末尾最多 600 行并脱敏（Authorization、cookie 键值、Cookie 分段、password/token/secret/api_key/webhook、sk- 密钥、邮箱）；不含数据库文件。
- 测试：`DiagnosticBundleServiceTest`（7 项）、`SelfUpdateServiceTest` 新增加速前缀/API 校验用例、`UpdateCheckServiceTest` 新增前缀包装与合法性用例、前端 `tests/onboarding-and-diagnostics.test.ts`（5 项）；后端全量 807 项通过（2 项条件跳过），前端 56 项通过。

## 13. 2026-12-18 3.5.33：诊断包补充最近发货失败原因

- `summary.json` 新增 `recentFailedOrders`（最多 10 条 `state=-1` 订单）：`createTime`、`accountId`、`orderIdMasked`/`goodsIdMasked`（`****` + 末 4 位，长度 ≤ 4 一律 `****`）、`failReason`（`sanitize` 后截断 300 字，超出加 `...`）；不输出买家昵称、金额、聊天内容。`counts.failedOrders` 为失败总数。
- 查询异常降级为 `recentFailedOrders: [{"error": "..."}]` 与 `failedOrders: "error:..."`，整包仍可生成。
- 新增 `XianyuGoodsOrderMapper.selectRecentFailed`；`DiagnosticBundleServiceTest` 3 项新用例。
- 背景：生产（2026-12-18）升级 3.5.32 时同步清理了停用账号 1 名下的 10 条自动发货配置（删前已导出 JSON、快照 `pre-3.5.32-20261218-1132.db`）。

## 14. 2026-12-18 3.5.34：Windows 包瘦身与运行时参数

- **JAR 瘦身**：新增 `scripts/slim-jar.py`（仅标准库）。在 `mvnw package` 之后对 `target/XianYuSellerConsole-<版本>.jar` 原地改写，把 `BOOT-INF/lib/driver-bundle-*.jar` 里非 Windows 的 Node 运行时裁掉，仅保留 `driver/win32_x64/node.exe` 与 `META-INF/`，并重写 `.jar.sha256`；脚本幂等。实测 JAR 302,634,982 → 约 133 MB（省约 169.5 MB），售卖包 zip 341.4 MB → 约 172 MB。Playwright 用精简 bundle 启动系统 Chrome 验证通过（`Playwright.create()` 约 1.6s）。
- **JVM 参数**：生产 `guardian.pyw`/`start.bat`/`launcher.vbs` 与售卖包 `0_点我启动.bat`/`1_后台启动(无窗口).vbs` 改为 `-Xms128m -Xmx512m -XX:+UseSerialGC`；隔离实测线程 99→49、工作集 431→290 MB、私有内存 567→323 MB（当前堆实际使用约 84 MB）。
- **日志**：`logback-spring.xml` 删除 `INFO_FILE` appender（`info.log` 与 `all.log` 内容重复）；保留 `ALL_FILE`、`ERROR_FILE`、`CONSOLE`。
- **gzip**：`application.yaml` 的 `server.compression`（默认开启，min-response-size 1024）。静态资源 1348.7 KB → gzip 367.9 KB（27%）。SSE 的 `text/event-stream` 不在默认压缩类型内。
- 版本号 3.5.33 → 3.5.34；无库结构变更。

## 15. 2026-12-18 3.5.35：仪表盘/消息页界面细节

- **FAQ 柔和化**：`dashboard.css` 的 `.faq-item` 改为独立圆角玻璃卡片（10px 间距、`0 18px` 内边距）；`.faq-item__body` 展开/收起改 280ms 缓动 + 透明度过渡，`.faq-item__chevron` 旋转并加 `brand-50` 圆形底；模板把答案改为 `.faq-item__answer > p`（原来 `.faq-item__answer p` 选择器命不中，展开后是无样式文字）。
- **快速开始四卡对齐**：`.step-card` 纵向 flex，`.step-card__btn` 加 `margin-top:auto` 统一按钮基线；`SetupChecklist.vue` 的 `.setup__step-btn` 加 `white-space:nowrap` 防止「去配置」被挤成竖排。
- **消息管理聊天窗**：`useMsgSessions.ts` 的 `loadContext` 对后端返回的倒序消息按 `messageTime` 升序排序（兼容数字/字符串时间）；`index.vue` 给 `.ms__detail-body` 加 ref，桌面/移动端在加载完成、消息数变化时滚到底部；`messages.css` 聊天底改柔和径向渐变、气泡 16px 圆角 + 轻投影、己方蓝色渐变白字。
- 版本号 3.5.34 → 3.5.35；无库结构变更。


## 16. 2026-12-18 3.5.36：控制器异常处理收口

- **背景**：源码审查发现 27 个控制器共 152 个 `catch (Exception e)`，其中 146 处把 `e.getMessage()` 直接拼给前端；`GlobalExceptionHandler` 虽然存在，但多数路径被控制器 catch 绕过。
- **改造**：按固定形态（`log.*` + `return ResultObject.failed("…: " + e.getMessage())`）机械拆壳 107 处、摘除 try 链里的多余分支 11 处；异常统一冒泡至 `GlobalExceptionHandler`（`BusinessException` → 业务文案；其余 → 记堆栈 + 「系统繁忙，请稍后再试」）。
- **保留并脱敏的特殊路径**：`LoginController` 注册/登录失败计数改为 `catch (RuntimeException e) { recordFailure(...); throw e; }`；WebSocket Cookie/Token 更新的审计日志保留、返回文案固定化；`OrderController` 批量确认发货逐条原因仅 `BusinessException` 原样展示；`AIChatController` 模型列表错误分类保留但兜底文案固定；`ItemController` 参数解析、`ImageUploadController` 读文件失败改为固定文案；`PublishController` 写操作日志失败详情留待后续审计脱敏。
- **契约测试**：新增 `src/test/.../controller/ControllerErrorDisclosureTest.java`，扫描控制器源码，泛化 catch 中把 `getMessage()/getLocalizedMessage()` 用于 `return/failed/addFailItem/setMessage/sendError/getWriter/setStatus` 即失败；同时禁 `printStackTrace`。CI 的 `mvn test` 与 release preflight 自动执行。
- **测试修正**：`AccountControllerTest` 补齐 `webSocketTokenService/cookieRefreshService/tokenRefreshService` 三个 mock（原代码该 NPE 被 catch 吞掉）。
- 版本 3.5.35 → 3.5.36；后端 812 通过 / 0 失败 / 2 跳过。


## 17. 2026-12-18 3.5.37：全量巡查 P0 修复

- **发货记录详情**：`OrderServiceImpl` 的 `new ObjectMapper()` 换成注入 Spring 全局 mapper（带 `JavaTimeModule`），修复本地详情含 `LocalDateTime` 时抛 `InvalidDefinitionException` 报「获取订单详情失败」；`ObjectMapperProvider` 抽 `buildMapper()` 统一兜底配置；`OrderController` 失败文案区分本地缺记录与闲鱼登录失效。
- **消息**：`MsgContextReqDTO` 增加 `xianyuAccountId`，`findRecentBySId` 按账号限定；`getMessageList/getContextMessages` 统一 `filterSelfEchoDuplicates` 过滤自己发出消息的同步回执；`ChatMessageEventSaveListener` 写入前跳过重复回执，`SentMessageSaveServiceImpl` 命中回执时升级为带标签本地回执；`findSessions` 只取文本/图片/回复类消息并回填真实买家名；前端 `MessageList.vue` 修正方向判定与标签，会话气泡加发送者标注。
- **账号状态**：`XianyuAccount` 增补非持久化实时字段并在 `AccountController.getAccountList` 补充；前端 `getAccountPresence()` 统一状态判定，`AccountTable.vue` 使用之。
- **通知**：`XianyuNotificationMapper.countRecentDuplicate` + `NotificationServiceImpl` 24h 去重；`NotificationBell.vue` 点击跳转。
- **待办**：`todo/index.vue` 默认非空分类 + 按等待时长排序；会话待回复只认最后一条真实消息。
- **自动发货**：`useAutoDelivery.ts` 增 `isDirty` 快照、空卡密仓库保存拦截、保存失败 toast；模板禁用 0 项批量按钮、显示已保存/未保存状态与卡密可用数；CSS 补 `.ad__save-state` / `.ad__batch-hint` / `.ad__kami-empty-warn`。
- **视觉**：`ad/ol` 分页当前页与 `only-on-sale-btn--active` 改为品牌蓝底白字。
- 新增测试 `MessageSelfEchoDedupTest`、`OrderDetailLocalSerializationTest`；版本 3.5.36 → 3.5.37。


## 18. 2026-12-18 3.5.38：全量巡查 P1 修复与消息同步

- **消息同步**：`ChatMessageServiceImpl.getSessions` 的 `pendingReply` 改为读取 `findSessions` 新增的 `lastSenderUserId/lastContentType`，仅当最新一条为买家文本/图片（type 1/2 且 sender≠自身 UNB）才置待回复；`useMsgSessions.ts` 新增 `refreshSessionsSilently` / `refreshContextSilently`，会话视图 3 秒静默刷新列表与当前聊天窗；`messages/index.vue` 顶栏切号改调 `handleAccountChangeWithSessions`（关闭旧会话并重载会话），刷新按钮按当前视图分派，支持 `?xianyuAccountId=&sid=` 从待办中心直达会话；`todo/index.vue` 的待回复「处理」携带该参数，卡片标签改为「买家 / 消息」。
- **数据面板**：`dashboard/index.vue` 补统计日期与口径 chip、成交/咨询 TOP 商品 ID、操作类型中文映射与默认「其他操作」、失败原因中文摘要、健康度成功率入口；关键词/健康度/失败原因/账号对比按 `selectedDate` 取数并加竞态保护；新增 `.dp__title-wrap/.dp__date-caption/.dp__chart-title-row/.dp__scope-chip/.dp__rank-id/.dp__rank-badge--link` 样式；`operation-log/useOperationLog.ts` 读取 `?status=0` 初始筛选失败。
- **UI 修复**：`orders/index.vue + orders.css` 头部改纵向两行、工具栏 `flex-wrap`、记录数移入标题行、搜索框自适应；`pending-orders/index.vue` 账号选择/自动刷新/间隔/自动发货合并为单卡片工具栏并统一控件尺寸；`todo/index.vue` 汇总网格改 `repeat(4,minmax(0,1fr)) 104px`；自动回复开启前 AI 配置与知识资料校验、上传 5000 字上限与去重；连接详情卡网格 `minmax(0,1fr)` 防溢出；自动发货批量条双层三列；账号表格 `table-layout: fixed` + 窄屏隐藏创建时间/统计列；Webhook 复选框样式隔离；命令面板补 9 个页面（共 21 项）；删除顶栏重复主题按钮；路由切换滚动归零；Toast 下移 `calc(var(--header-height, 56px) + 12px)`。
- 版本 3.5.37 → 3.5.38。

## 19. 2026-12-18 3.5.39：连接失败提示修正

- `connection/components/ConnectionDetail.vue`、`connection/ConnectionDetail.vue` 新增 `notifyActionError`：请求层 `messageShown` 已提示时页面不再二次弹 toast，且当服务端文案已以「WebSocket连接启动失败」开头时不重复拼前缀。
- `WebSocketServiceImpl` 新增 `buildMissingCookieException`：无有效 Cookie 时读取最新凭证记录，`cookie_status=2/3` 抛 `CookieExpiredException`（提示使用“扫码更新”），仅无记录或空文本才抛 `CookieNotFoundException`。
- 版本 3.5.38 → 3.5.39。

## 20. 2026-12-18 3.5.40：页面头部与顶栏选择器去重

- `AppLayout.vue` 的 `.workspace-header__actions` 默认 `display:none`，仅在 `@media (max-width:767.98px)` 显示；一次性清理 goods/messages/operation-log/auto-delivery/kami-config 等页面无条件 `setHeaderContent` 造成的桌面端双份账号/状态选择器（与页面内 `isMobile` 判断互补）。
- `goods/goods.css`、`.messages/messages.css` 头部改 `flex-wrap:wrap` + 标题 `white-space:nowrap`/`flex:0 0 auto`，操作区 `flex-wrap:wrap; justify-content:flex-end; min-width:0`，修复 1024 宽下标题竖排、按钮与开关被裁切。
- 验证：本机 Chromium CDP 巡检 22 个页面 × 1366/1024 两个宽度，整页横向溢出均为 0；发货记录/操作日志表格为容器内横向滚动（设计内），非错位。
- 版本 3.5.39 → 3.5.40。

## 20. 2026-12-18 3.5.40：页面头部与顶栏选择器去重

- `AppLayout.vue` 的 `.workspace-header__actions` 默认 `display:none`，仅在 `@media (max-width:767.98px)` 显示；一次性清理 goods/messages/operation-log/auto-delivery/kami-config 等页面无条件 `setHeaderContent` 造成的桌面端双份账号/状态选择器（与页面内 `isMobile` 判断互补）。
- `goods/goods.css`、`.messages/messages.css` 头部改 `flex-wrap:wrap` + 标题 `white-space:nowrap`/`flex:0 0 auto`，操作区 `flex-wrap:wrap; justify-content:flex-end; min-width:0`，修复 1024 宽下标题竖排、按钮与开关被裁切。
- 验证：本机 Chromium CDP 巡检 22 个页面 × 1366/1024 两个宽度，整页横向溢出均为 0；发货记录/操作日志表格为容器内横向滚动（设计内），非错位。
- 版本 3.5.39 → 3.5.40。

## 21. 2026-12-18 3.5.41：连接管理页控制台报错修复

- `connection/components/QRUpdateDialog.vue` 把 `stopPolling` 定义前移到 `watch(..., {immediate:true})` 之前，消除初始化时 `ReferenceError: Cannot access k before initialization`（CDP 巡检在 /connection 捕获）；页面可见功能不受影响。
- 验证：前端 type-check、56 项测试；后端 814 项测试；Chromium CDP 巡检 22 页 × 1366/1080/1024 三档宽度。
- 版本 3.5.40 → 3.5.41。
