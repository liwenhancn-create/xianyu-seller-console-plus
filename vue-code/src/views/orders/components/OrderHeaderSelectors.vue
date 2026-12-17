<script setup lang="ts">
import { accountDisplayName } from '@/utils'
import type { Account } from '@/types'
import IconChevronDown from '@/components/icons/IconChevronDown.vue'
import IconRefresh from '@/components/icons/IconRefresh.vue'
import IconFilter from '@/components/icons/IconFilter.vue'

defineProps<{
  accounts: Account[]
  loading: boolean
  modelValue: number | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: number | null): void
  (e: 'refresh'): void
  (e: 'filter'): void
}>()

const onAccountChange = (event: Event) => {
  const val = (event.target as HTMLSelectElement).value
  emit('update:modelValue', val ? parseInt(val) : null)
}
</script>

<template>
  <div class="header-selectors">
    <div class="header-select-wrap">
      <select class="header-select" :value="modelValue ?? ''" @change="onAccountChange">
        <option value="" disabled>账号</option>
        <option v-for="acc in accounts" :key="acc.id" :value="acc.id">{{ accountDisplayName(acc) }}</option>
      </select>
      <IconChevronDown class="header-select-icon" />
    </div>
    <button
      class="header-refresh-btn"
      :class="{ 'header-refresh-btn--loading': loading }"
      :disabled="loading"
      @click="emit('refresh')"
    >
      <IconRefresh class="header-refresh-icon" />
    </button>
    <button class="header-filter-btn" @click="emit('filter')">
      <IconFilter class="header-filter-icon" />
    </button>
  </div>
</template>
