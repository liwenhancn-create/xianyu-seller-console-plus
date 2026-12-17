import { ref, watch } from 'vue'

export const SELECTED_ACCOUNT_STORAGE_KEY = 'xianyu_selected_account_id'

function readPersistedAccountId(): number | null {
  try {
    const raw = localStorage.getItem(SELECTED_ACCOUNT_STORAGE_KEY)
    if (!raw) return null
    const parsed = Number(raw)
    return Number.isInteger(parsed) && parsed > 0 ? parsed : null
  } catch {
    return null
  }
}

// 模块级单例：所有页面共用同一个选中账号，并在刷新/重启后从 localStorage 恢复
const selectedAccountId = ref<number | null>(readPersistedAccountId())

watch(selectedAccountId, (accountId) => {
  try {
    if (accountId == null) localStorage.removeItem(SELECTED_ACCOUNT_STORAGE_KEY)
    else localStorage.setItem(SELECTED_ACCOUNT_STORAGE_KEY, String(accountId))
  } catch {
    /* storage unavailable */
  }
}, { flush: 'sync' })

export function useSelectedAccount() {
  /**
   * 账号列表就绪后调用：
   * - 已选账号仍在列表中则保留（跨页面不再回落到第一个账号）
   * - 已选账号不存在（被删除/切换账号）则回落到第一个账号并持久化
   */
  const ensureSelectedAccount = <T extends { id: number | string }>(accounts: T[]): number | null => {
    if (accounts.length === 0) {
      selectedAccountId.value = null
      return null
    }
    const availableIds = new Set(accounts.map(account => Number(account.id)))
    const current = selectedAccountId.value
    if (current != null && availableIds.has(current)) {
      return current
    }
    const fallback = Number(accounts[0].id)
    selectedAccountId.value = fallback
    return fallback
  }

  return { selectedAccountId, ensureSelectedAccount }
}
