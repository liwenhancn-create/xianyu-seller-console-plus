<script setup lang="ts">
import { ref } from 'vue'
import { getLastRequestId } from '@/utils/request'
import { exportDiagnostics } from '@/api/system'

declare const __APP_VERSION__: string

defineOptions({ name: 'AboutPanel' })

const appVersion = typeof __APP_VERSION__ !== 'undefined' ? __APP_VERSION__ : '3.5.34'
// 动态绑定资源路径，避免测试环境（Windows jsdom）对静态 src 的 file URL 解析问题
const brandMark = '/brand-mark.svg'

const lastRequestId = ref(getLastRequestId())
const copied = ref(false)
const exporting = ref(false)
const exportError = ref('')

async function copyDiagnostics() {
  const lines = [
    `版本: v${appVersion}`,
    `故障编号: ${lastRequestId.value ?? '暂无（本次会话还没有失败的请求）'}`,
    `页面: ${window.location.origin}${window.location.pathname}`,
  ]
  try {
    await navigator.clipboard.writeText(lines.join('\n'))
    copied.value = true
    window.setTimeout(() => { copied.value = false }, 2000)
  } catch {
    copied.value = false
  }
}

async function downloadDiagnostics() {
  if (exporting.value) return
  exporting.value = true
  exportError.value = ''
  try {
    const blob = await exportDiagnostics()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `xianyu-diagnostics-v${appVersion}.zip`
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
  } catch (e) {
    exportError.value = e instanceof Error ? e.message : '导出诊断包失败'
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="settings__panel">
    <div class="settings__panel-title">关于</div>

    <section class="about-hero" aria-labelledby="about-title">
      <img class="about-hero__mark" :src="brandMark" alt="XianYu Seller Console Plus" />
      <div class="about-hero__content">
        <p class="about-hero__eyebrow">PLUS COMMUNITY EDITION</p>
        <h2 id="about-title" class="about-hero__title">XianYu Seller Console <span class="about-plus-tag">Plus</span></h2>
        <p class="about-hero__desc">在开源原版之上持续修补与增强的自托管闲鱼卖家控制台 · Apache-2.0 开源</p>
        <div class="about-hero__meta">
          <span class="about-version">当前版本 v{{ appVersion }} · Plus</span>
          <span class="about-status"><span class="about-status__dot" aria-hidden="true"></span>本地服务运行中</span>
        </div>
      </div>
    </section>

    <div class="about-grid">
      <section class="about-card" aria-labelledby="about-capabilities-title">
        <div class="about-card__kicker">WORKFLOWS</div>
        <h3 id="about-capabilities-title" class="about-card__title">已覆盖的工作流</h3>
        <p class="about-card__desc">从账号连接到售后跟进，常用操作都可以在左侧菜单完成。</p>
        <ul class="about-list">
          <li><strong>账号与连接</strong><span>扫码登录、Cookie/Token 管理、WebSocket 连接状态</span></li>
          <li><strong>商品管理</strong><span>同步商品资料、编辑商品信息、维护在售状态</span></li>
          <li><strong>消息与自动化</strong><span>消息查看、关键词回复、AI 客服、自动发货</span></li>
          <li><strong>数据与运维</strong><span>数据面板、操作日志、备份恢复、邮箱告警</span></li>
        </ul>
      </section>

      <section class="about-card" aria-labelledby="about-start-title">
        <div class="about-card__kicker">GET STARTED</div>
        <h3 id="about-start-title" class="about-card__title">三步开始使用</h3>
        <p class="about-card__desc">首次部署或新增账号时，按这个顺序操作最稳妥。</p>
        <ol class="about-steps">
          <li><span class="about-step__number">1</span><span><strong>添加账号</strong><small>在“闲鱼账号”中扫码登录，并确认账号状态正常。</small></span></li>
          <li><span class="about-step__number">2</span><span><strong>确认连接</strong><small>系统会在后台自动保持 WebSocket 连接，可在“连接管理”中确认状态。</small></span></li>
          <li><span class="about-step__number">3</span><span><strong>配置自动化</strong><small>同步商品后，再按需开启自动回复或自动发货。</small></span></li>
        </ol>
      </section>
    </div>

    <section class="about-card" aria-labelledby="about-plus-title" style="margin-top:14px;">
      <div class="about-card__kicker">PLUS ENHANCEMENTS</div>
      <h3 id="about-plus-title" class="about-card__title">本分支增强了什么</h3>
      <p class="about-card__desc">原版之外，由社区分支新增与修复的能力；上游提交的加固仅做合入与验证。</p>
      <ul class="about-list">
        <li><strong>每日经营日报</strong><span>每天 22:00 邮件汇总订单、自动发货、自动回复与账号状态，可在设置页手动触发</span></li>
        <li><strong>跨页面记住账号</strong><span>切换功能或刷新页面后保持上次所选账号</span></li>
        <li><strong>发货内容 220 字</strong><span>前端输入、后端校验、配置保存与 AI 润色上限同步放宽到 220 字</span></li>
        <li><strong>账号失效熔断</strong><span>Cookie 失效后停止空转重连与保活，等待重新扫码恢复</span></li>
        <li><strong>告警邮件去重</strong><span>同一账号同类提醒 6 小时内只发一封，发送失败自动释放重试</span></li>
        <li><strong>稳定性修复</strong><span>旧库升级索引报错、Token 失效诊断信息、商品图/头像 http 被 CSP 拦截</span></li>
        <li><strong>投递历史分页</strong><span>Webhook 投递记录按游标继续加载更早记录，状态筛选由服务端执行</span></li>
        <li><strong>SQLite 日常保养</strong><span>每天凌晨截断 WAL、按空闲页比例 VACUUM，剩余磁盘不足时发出告警</span></li>
        <li><strong>异步日志关联</strong><span>异步任务日志沿用发起请求的 reqId，排查问题可按编号串起整条链路</span></li>
        <li><strong>在线自动更新</strong><span>定时检查 GitHub 发布，SHA-256 校验后自动替换并重启；支持手动检查与更新</span></li>
        <li><strong>国内更新加速</strong><span>可配置 GitHub 加速前缀，检查更新与下载安装包不再直连 GitHub；内容仍强制 SHA-256 校验</span></li>
        <li><strong>首次上手清单</strong><span>仪表盘按真实数据提示“绑定账号 / 配置自动发货”还差哪一步，完成后可收起</span></li>
        <li><strong>一键诊断包</strong><span>本页可下载诊断 zip（版本、环境、账号状态、最近失败原因与脱敏日志），反馈问题不用来回截图</span></li>
        <li><strong>安全加固（合入上游）</strong><span>出站地址校验防 SSRF、ReDoS 防护、安全响应头、请求编号与备份导入预检</span></li>
      </ul>
    </section>

    <section class="about-note" aria-labelledby="about-safety-title">
      <div class="about-note__icon" aria-hidden="true">i</div>
      <div>
        <h3 id="about-safety-title" class="about-note__title">账号与数据使用提醒</h3>
        <ul class="about-note__list">
          <li>请只管理您本人有权使用的账号，并遵守闲鱼平台规则。</li>
          <li>Cookie、Token 和 AI 密钥属于敏感信息，不要截图、转发或提交到公共仓库。</li>
          <li>遇到滑块验证、掉线或状态异常时，请先在闲鱼 App 完成验证，再回到“连接管理”重试。</li>
          <li>重要配置请定期在“备份与恢复”中导出，升级前先确认备份可用。</li>
        </ul>
      </div>
    </section>

    <section class="about-footer" aria-label="应用信息">
      <span>XianYu Seller Console Plus · Self-hosted Edition</span>
      <span>上游 yuchen0x1/Xianyu-Assistant · 原作者 IAMLZY2018 · Apache-2.0</span>
    </section>

    <section class="about-diagnostics" aria-labelledby="about-diagnostics-title">
      <div>
        <h3 id="about-diagnostics-title" class="about-note__title">故障诊断信息</h3>
        <p class="about-diagnostics__desc">
          遇到报错时可复制这组信息反馈。服务端日志按同一编号记录，能直接定位到出错的那一次请求。
        </p>
        <dl class="about-diagnostics__list">
          <div>
            <dt>版本</dt>
            <dd>v{{ appVersion }}</dd>
          </div>
          <div>
            <dt>最近一次故障编号</dt>
            <dd>{{ lastRequestId ?? '暂无（本次会话还没有失败的请求）' }}</dd>
          </div>
        </dl>
        <button type="button" class="about-diagnostics__copy" @click="copyDiagnostics">
          {{ copied ? '已复制' : '复制诊断信息' }}
        </button>
        <button
          type="button"
          class="about-diagnostics__copy"
          :disabled="exporting"
          @click="downloadDiagnostics"
        >
          {{ exporting ? '正在打包…' : '下载诊断包' }}
        </button>
        <p v-if="exportError" class="about-diagnostics__hint">{{ exportError }}</p>
        <p v-if="lastRequestId" class="about-diagnostics__hint">
          若在日志目录中检索，可搜索 <code>reqId={{ lastRequestId }}</code>。
        </p>
        <p class="about-diagnostics__hint">
          遇到问题请先点“下载诊断包”再反馈：压缩包含版本、运行环境、账号连接状态、最近 10 条发货失败原因（脱敏、订单号只留末 4 位）与最近日志，Cookie/Token/密码/邮箱已自动脱敏，不包含数据库文件。
        </p>
      </div>
    </section>
  </div>
</template>
