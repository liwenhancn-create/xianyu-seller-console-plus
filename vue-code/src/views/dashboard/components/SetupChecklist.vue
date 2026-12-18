<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getOnboardingStatus, type OnboardingStatus } from '@/api/system'
import IconCheck from '@/components/icons/IconCheck.vue'
import IconArrowRight from '@/components/icons/IconArrowRight.vue'

/**
 * 首次上手清单：用真实数据（账号是否绑定、自动发货是否配置）告诉买家还差哪一步，
 * 比静态的“快速开始”四步更直接。可点“不再显示”永久收起（存 localStorage）。
 */
defineOptions({ name: 'SetupChecklist' })

const DISMISS_KEY = 'xianyu_setup_checklist_dismissed_v1'

const status = ref<OnboardingStatus | null>(null)
const dismissed = ref(false)

interface SetupStep {
  key: string
  title: string
  desc: string
  done: boolean
  to?: string
  action?: string
}

const steps = computed<SetupStep[]>(() => {
  const s = status.value
  if (!s) return []
  return [
    {
      key: 'account',
      title: '创建管理员账号',
      desc: '已创建本机唯一的管理员账号，密码由你自行设置并加密保存。忘记密码无法找回，可在“设置 → 系统账号”里修改。',
      done: true,
    },
    {
      key: 'bind',
      title: '扫码绑定闲鱼账号',
      desc: s.accountBound
        ? s.onlineCount > 0
          ? `已绑定 ${s.accountCount} 个账号，其中 ${s.onlineCount} 个连接正常。`
          : `已添加 ${s.accountCount} 个账号，但当前没有连接正常的账号，请到“闲鱼账号”重新扫码。`
        : '在“闲鱼账号”里用闲鱼 App 扫码登录，登录后系统会自动保持连接。',
      done: s.accountBound,
      to: '/accounts',
      action: s.accountBound ? '查看账号' : '去扫码',
    },
    {
      key: 'delivery',
      title: '配置第一条自动发货',
      desc: s.autoDeliveryConfigured
        ? `已配置 ${s.autoDeliveryConfigCount} 条自动发货规则，买家付款后会自动发出内容。`
        : '先同步商品，再为商品填好发货内容（文本/卡密/图片均可），付款后自动发出，不用手动发。',
      done: s.autoDeliveryConfigured,
      to: '/auto-delivery',
      action: '去配置',
    },
  ]
})

const completedCount = computed(() => steps.value.filter(step => step.done).length)
const visible = computed(() => !dismissed.value && status.value !== null)

function dismiss() {
  dismissed.value = true
  try {
    window.localStorage.setItem(DISMISS_KEY, '1')
  } catch {
    // 隐私模式等场景下 localStorage 不可用，本次会话内隐藏即可
  }
}

onMounted(async () => {
  try {
    if (window.localStorage.getItem(DISMISS_KEY) === '1') {
      dismissed.value = true
      return
    }
  } catch {
    // ignore
  }
  try {
    const res = await getOnboardingStatus()
    if (res && res.data) {
      status.value = res.data
    }
  } catch {
    // 拿不到状态就不显示清单，不影响仪表盘其他内容
  }
})
</script>

<template>
  <section v-if="visible" class="setup" aria-labelledby="setup-title">
    <header class="setup__head">
      <div>
        <p class="setup__kicker">首次上手 · {{ completedCount }}/{{ steps.length }}</p>
        <h2 id="setup-title" class="setup__title">
          {{ status?.completed ? '三步都完成了，控制台可以开始替你干活了' : '完成这三步，让控制台帮你自动发货' }}
        </h2>
      </div>
      <button type="button" class="setup__dismiss" @click="dismiss">不再显示</button>
    </header>

    <ol class="setup__steps">
      <li
        v-for="(step, index) in steps"
        :key="step.key"
        class="setup__step"
        :class="{ 'setup__step--done': step.done }"
      >
        <span class="setup__step-index" aria-hidden="true">
          <IconCheck v-if="step.done" />
          <template v-else>{{ index + 1 }}</template>
        </span>
        <div class="setup__step-body">
          <h3 class="setup__step-title">
            {{ step.title }}
            <span v-if="step.done" class="setup__step-done">已完成</span>
          </h3>
          <p class="setup__step-desc">{{ step.desc }}</p>
        </div>
        <RouterLink v-if="step.to" :to="step.to" class="setup__step-btn">
          <span>{{ step.action }}</span>
          <IconArrowRight />
        </RouterLink>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.setup {
  margin: 0 0 16px;
  padding: 16px 18px;
  background: var(--glass-bg);
  border: 1px solid var(--glass-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--glass-shadow);
}

.setup__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.setup__kicker {
  margin: 0 0 4px;
  color: var(--brand-600);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.04em;
}

.setup__title {
  margin: 0;
  color: var(--text-1);
  font-size: 16px;
  font-weight: 700;
  line-height: 1.4;
}

.setup__dismiss {
  flex: 0 0 auto;
  padding: 4px 8px;
  color: var(--text-3);
  font-size: 12px;
  background: transparent;
  border: 1px solid var(--glass-border);
  border-radius: 6px;
  cursor: pointer;
}

.setup__dismiss:hover {
  color: var(--text-1);
  background: var(--glass-bg-soft);
}

.setup__steps {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.setup__step {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  background: var(--glass-bg-soft);
  border: 1px solid var(--glass-border);
  border-radius: 10px;
}

.setup__step--done {
  opacity: 0.82;
}

.setup__step-index {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 26px;
  width: 26px;
  height: 26px;
  color: var(--text-2);
  font-size: 12px;
  font-weight: 700;
  background: var(--glass-bg);
  border: 1px solid var(--glass-border);
  border-radius: 50%;
}

.setup__step--done .setup__step-index {
  color: var(--success-600);
  border-color: color-mix(in srgb, var(--success-500) 40%, transparent);
}

.setup__step-body {
  flex: 1 1 auto;
  min-width: 0;
}

.setup__step-title {
  margin: 0 0 2px;
  color: var(--text-1);
  font-size: 13px;
  font-weight: 650;
  line-height: 1.4;
}

.setup__step-done {
  margin-left: 6px;
  padding: 1px 6px;
  color: var(--success-600);
  font-size: 11px;
  font-weight: 600;
  background: color-mix(in srgb, var(--success-500) 10%, transparent);
  border-radius: 999px;
}

.setup__step-desc {
  margin: 0;
  color: var(--text-2);
  font-size: 12px;
  line-height: 1.55;
}

.setup__step-btn {
  white-space: nowrap;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex: 0 0 auto;
  padding: 6px 11px;
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  text-decoration: none;
  background: var(--brand-600);
  border-radius: 8px;
}

.setup__step-btn:hover {
  background: var(--brand-700, var(--brand-600));
}

@media (max-width: 640px) {
  .setup__step {
    flex-wrap: wrap;
  }

  .setup__step-btn {
    margin-left: 36px;
  }
}
</style>
