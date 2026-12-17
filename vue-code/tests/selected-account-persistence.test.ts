import { nextTick } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'

async function importComposable() {
  vi.resetModules()
  return import('@/composables/useSelectedAccount')
}

beforeEach(() => {
  localStorage.clear()
})

describe('选中账号跨页面持久化', () => {
  it('默认选中第一个账号并写入 localStorage', async () => {
    const { useSelectedAccount, SELECTED_ACCOUNT_STORAGE_KEY } = await importComposable()
    const { selectedAccountId, ensureSelectedAccount } = useSelectedAccount()

    expect(ensureSelectedAccount([{ id: 11 }, { id: 22 }])).toBe(11)
    expect(selectedAccountId.value).toBe(11)
    expect(localStorage.getItem(SELECTED_ACCOUNT_STORAGE_KEY)).toBe('11')
  })

  it('切换账号后其他页面沿用同一选择而不是回到第一个账号', async () => {
    const { useSelectedAccount, SELECTED_ACCOUNT_STORAGE_KEY } = await importComposable()
    const { selectedAccountId } = useSelectedAccount()

    selectedAccountId.value = 22
    await nextTick()

    // 新页面拿到的仍是同一个模块级状态；即使使用新列表初始化也保留 22
    const { selectedAccountId: otherPageSelected, ensureSelectedAccount } = useSelectedAccount()
    expect(ensureSelectedAccount([{ id: 11 }, { id: 22 }])).toBe(22)
    expect(otherPageSelected.value).toBe(22)
    expect(localStorage.getItem(SELECTED_ACCOUNT_STORAGE_KEY)).toBe('22')
  })

  it('刷新/重启后从 localStorage 恢复上次选择', async () => {
    localStorage.setItem('xianyu_selected_account_id', '22')
    const { useSelectedAccount, SELECTED_ACCOUNT_STORAGE_KEY } = await importComposable()
    const { selectedAccountId, ensureSelectedAccount } = useSelectedAccount()

    expect(SELECTED_ACCOUNT_STORAGE_KEY).toBe('xianyu_selected_account_id')
    expect(selectedAccountId.value).toBe(22)
    expect(ensureSelectedAccount([{ id: 11 }, { id: 22 }])).toBe(22)
  })

  it('已选账号被删除时回落到第一个账号并持久化', async () => {
    localStorage.setItem('xianyu_selected_account_id', '99')
    const { useSelectedAccount } = await importComposable()
    const { selectedAccountId, ensureSelectedAccount } = useSelectedAccount()

    expect(ensureSelectedAccount([{ id: 11 }, { id: 22 }])).toBe(11)
    await nextTick()
    expect(selectedAccountId.value).toBe(11)
    expect(localStorage.getItem('xianyu_selected_account_id')).toBe('11')
  })

  it('账号列表为空时清空选中账号', async () => {
    localStorage.setItem('xianyu_selected_account_id', '22')
    const { useSelectedAccount } = await importComposable()
    const { selectedAccountId, ensureSelectedAccount } = useSelectedAccount()

    expect(ensureSelectedAccount([])).toBeNull()
    await nextTick()
    expect(selectedAccountId.value).toBeNull()
    expect(localStorage.getItem('xianyu_selected_account_id')).toBeNull()
  })
})
