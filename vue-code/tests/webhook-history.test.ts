import { createApp, h, nextTick, ref, type App } from 'vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import WebhookDeliveryHistory from '@/views/webhooks/WebhookDeliveryHistory.vue'

const api = vi.hoisted(() => ({ getWebhookDeliveryPage: vi.fn() }))
vi.mock('@/api/webhooks', () => api)
vi.mock('@/utils', () => ({ formatTime: (value: string) => value }))
let app: App | undefined
let host: HTMLDivElement
const flush = async () => { await Promise.resolve(); await nextTick(); await Promise.resolve(); await nextTick() }
const record = (id: number, status: string) => ({ id, webhookId: 1, event: `event-${id}`, status, attempts: 2, httpStatus: 500, lastError: status === 'FAILED' ? 'HTTP 500' : null, createdTime: '2026-11-13', nextAttemptAt: null, payloadSummary: 'orderId' })
const page = (items: ReturnType<typeof record>[], hasMore = false, nextBeforeId: number | null = null) =>
  ({ code: 200, data: { items, hasMore, nextBeforeId, limit: 100, status: null } })
function mount(id = ref(1)) {
  host = document.createElement('div')
  document.body.appendChild(host)
  app = createApp({ render: () => h(WebhookDeliveryHistory, { webhookId: id.value }) })
  app.mount(host)
  return id
}
afterEach(() => { app?.unmount(); host?.remove(); vi.resetAllMocks() })

describe('Webhook 投递历史', () => {
  it('loads first page from paged API and filters by status on the server', async () => {
    api.getWebhookDeliveryPage
      .mockResolvedValueOnce(page([record(1, 'SUCCESS'), record(2, 'FAILED')]))
      .mockResolvedValueOnce(page([record(2, 'FAILED')]))
    mount()
    await flush()
    expect(api.getWebhookDeliveryPage).toHaveBeenCalledWith(1, { limit: 100, status: undefined })
    expect(host.querySelectorAll('li')).toHaveLength(2)
    const select = host.querySelector('select')!
    select.value = 'FAILED'
    select.dispatchEvent(new Event('change'))
    await flush()
    expect(api.getWebhookDeliveryPage).toHaveBeenLastCalledWith(1, { limit: 100, status: 'FAILED' })
    expect(host.querySelectorAll('li')).toHaveLength(1)
    expect(host.textContent).toContain('自动重试已停止')
    expect(host.textContent).toContain('累计尝试 2 次')
  })

  it('loads older records with cursor pagination', async () => {
    api.getWebhookDeliveryPage
      .mockResolvedValueOnce(page([record(5, 'SUCCESS'), record(4, 'FAILED')], true, 4))
      .mockResolvedValueOnce(page([record(3, 'SUCCESS')], false, null))
    mount()
    await flush()
    expect(host.querySelectorAll('li')).toHaveLength(2)
    const more = [...host.querySelectorAll('button')].find(b => b.textContent?.includes('加载更早的记录'))!
    expect(more).toBeTruthy()
    more.click()
    await flush()
    expect(api.getWebhookDeliveryPage).toHaveBeenLastCalledWith(1, { limit: 100, beforeId: 4, status: undefined })
    expect(host.querySelectorAll('li')).toHaveLength(3)
    expect(host.textContent).toContain('已到最早一条记录')
  })

  it('displays failure and allows refresh recovery', async () => {
    api.getWebhookDeliveryPage.mockRejectedValueOnce(new Error('网络中断')).mockResolvedValueOnce(page([]))
    mount()
    await flush()
    expect(host.querySelector('[role="alert"]')?.textContent).toContain('网络中断')
    host.querySelector('button')!.click()
    await flush()
    expect(host.querySelector('[role="alert"]')).toBeNull()
    expect(host.textContent).toContain('暂无投递记录')
  })

  it('ignores an old endpoint response after switching', async () => {
    let resolveOld!: (value: unknown) => void
    api.getWebhookDeliveryPage.mockReturnValueOnce(new Promise(resolve => { resolveOld = resolve }))
      .mockResolvedValueOnce(page([record(22, 'SUCCESS')]))
    const id = mount()
    id.value = 2
    await flush()
    resolveOld(page([record(11, 'FAILED')]))
    await flush()
    expect(host.textContent).toContain('event-22')
    expect(host.textContent).not.toContain('event-11')
  })
})
