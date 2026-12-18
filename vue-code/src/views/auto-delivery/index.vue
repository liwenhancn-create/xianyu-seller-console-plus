<script setup lang="ts">
import { inject, defineComponent, h, onMounted, ref, computed, type Component } from 'vue'
import { accountDisplayName } from '@/utils'
import { useAutoDelivery } from './useAutoDelivery'
import './auto-delivery.css'
import '@/styles/header-selectors.css'

import IconTruck from '@/components/icons/IconTruck.vue'
import IconChevronDown from '@/components/icons/IconChevronDown.vue'
import IconChevronLeft from '@/components/icons/IconChevronLeft.vue'
import IconText from '@/components/icons/IconText.vue'
import IconRobot from '@/components/icons/IconRobot.vue'
import IconImage from '@/components/icons/IconImage.vue'
import IconSparkle from '@/components/icons/IconSparkle.vue'
import IconCheck from '@/components/icons/IconCheck.vue'
import IconPackage from '@/components/icons/IconPackage.vue'
import IconCopy from '@/components/icons/IconCopy.vue'
import IconChat from '@/components/icons/IconChat.vue'
import IconShield from '@/components/icons/IconShield.vue'
import IconClose from '@/components/icons/IconClose.vue'
import IconAlert from '@/components/icons/IconAlert.vue'
import IconKey from '@/components/icons/IconKey.vue'

import GoodsDetail from '../goods/components/GoodsDetail.vue'
import MultiImageUploader from '@/components/MultiImageUploader.vue'

const goodsPanelCollapsed = ref(true)
const isDesktopCollapsed = computed(() => !isMobile.value && goodsPanelCollapsed.value)

const {
  saving,
  polishingDeliveryContent,
  accounts,
  selectedAccountId,
  goodsList,
  selectedGoods,
  currentConfig,
  isDirty,
  deliveryRules,
  deliveryRulesLoading,
  deliveryRulesSaving,
  deliveryRulePanelOpen,
  deliveryTemplates,
  configForm,
  skuList,
  selectedSkuId,
  skuConfigs,
  hasMultipleSku,
  goodsTotal,
  goodsLoading,
  goodsListRef,
  onlyOnSale,
  detailDialogVisible,
  selectedGoodsId,
  isMobile,
  mobileView,
  confirmDialog,
  openDeliveryRulePanel,
  closeDeliveryRulePanel,
  saveDeliveryRules,
  toggleRuleExcludedItem,
  handleAccountChange,
  selectGoods,
  saveConfig,
  setDeliveryMode,
  polishDeliveryContent,
  toggleAutoDelivery,
  toggleAutoConfirmShipment,
  viewGoodsDetail,
  goToAutoReply,
  handleDialogConfirm,
  handleDialogCancel,
  handleSkuChange,
  handleGoodsScroll,
  goBackToGoods,
  toggleOnlyOnSale,
  formatTime,
  formatPrice,
  getStatusText,
  getStatusClass,
  kamiConfigOptions,
  selectedKamiConfigId,
  apiHintUrl,
  apiHintParamsJson,
  confirmShipmentUrl,
  confirmShipmentParamsJson,
  copyApiUrl,
  copyApiParams,
  copyConfirmShipmentUrl,
  copyConfirmShipmentParams,
  batchMode,
  batchSelectedCount,
  batchAllSelected,
  batchIndeterminate,
  copyConfigDialogVisible,
  copyConfigSourceId,
  copyConfigExecuting,
  copyConfigTargetCount,
  enterBatchMode,
  exitBatchMode,
  toggleBatchSelect,
  isBatchSelected,
  toggleBatchSelectAll,
  batchEnableDelivery,
  batchDisableDelivery,
  batchEnableReply,
  batchDisableReply,
  openCopyConfigDialog,
  executeCopyConfig
} = useAutoDelivery()

const showCustomDelivery = ref(false)
const enabledDeliveryRuleCount = computed(() => deliveryRules.value.filter(rule => rule.enabled === 1).length)

// 注入导航栏内容 — inject 必须在 setup 顶层
const setHeaderContent = inject<(content: Component | null) => void>('setHeaderContent')

const HeaderSelectors = defineComponent({
  setup() {
    return () => h('div', { class: 'header-selectors' }, [
      h('div', { class: 'header-select-wrap' }, [
        h('select', {
          class: 'header-select',
          onChange: (e: Event) => {
            const val = (e.target as HTMLSelectElement).value
            selectedAccountId.value = val ? parseInt(val) : null
            handleAccountChange()
          }
        }, [
          h('option', { value: '', disabled: true, selected: !selectedAccountId.value }, '账号'),
          ...accounts.value.map(acc =>
            h('option', {
              value: acc.id.toString(),
              selected: selectedAccountId.value === acc.id
            }, accountDisplayName(acc))
          )
        ]),
        h(IconChevronDown, { class: 'header-select-icon' })
      ])
    ])
  }
})

onMounted(() => {
  if (setHeaderContent) {
    setHeaderContent(HeaderSelectors)
  }
})
</script>

<template>
  <div class="ad">
    <!-- Header -->
    <div class="ad__header">
      <div class="ad__title-row">
        <div class="ad__title-icon">
          <IconTruck />
        </div>
        <h1 class="ad__title">自动发货</h1>
      </div>
      <div class="ad__actions">
        <button
          type="button"
          class="btn btn--ghost ad__risk-button"
          title="配置当前账号的发货风控规则"
          @click="openDeliveryRulePanel"
        >
          <IconShield />
          <span>发货风控</span>
          <span v-if="enabledDeliveryRuleCount > 0" class="ad__risk-count">{{ enabledDeliveryRuleCount }}</span>
        </button>
        <div class="ad__select-wrap">
          <select
            :value="selectedAccountId"
            class="ad__select"
            @change="(e: Event) => { selectedAccountId = (e.target as HTMLSelectElement).value ? parseInt((e.target as HTMLSelectElement).value) : null; handleAccountChange() }"
          >
            <option :value="null" disabled>选择账号</option>
            <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
              {{ accountDisplayName(acc) }}
            </option>
          </select>
          <span class="ad__select-icon">
            <IconChevronDown />
          </span>
        </div>
      </div>
    </div>

    <!-- Body -->
    <div class="ad__body">
      <!-- Goods Panel -->
      <div
        class="ad__goods-panel"
        :class="{ 'ad__goods-panel--hidden': isMobile && mobileView === 'config', 'ad__goods-panel--collapsed': isDesktopCollapsed }"
      >
        <template v-if="!isDesktopCollapsed">
          <div class="ad__goods-toolbar">
            <span class="ad__goods-toolbar-title">商品列表</span>
            <span v-if="goodsTotal > 0" class="ad__goods-toolbar-count">共 {{ goodsTotal }} 件</span>
            <button v-if="isMobile && !batchMode" class="ad__toolbar-icon" title="发货风控" @click="openDeliveryRulePanel">
              <IconShield />
              <span v-if="enabledDeliveryRuleCount > 0">{{ enabledDeliveryRuleCount }}</span>
            </button>
            <button
              v-if="!batchMode"
              class="ad__batch-btn"
              :disabled="!goodsList.length"
              @click="enterBatchMode"
            >
              <IconCheck />
              <span>批量配置</span>
            </button>
            <button v-else class="ad__batch-btn ad__batch-btn--active" @click="exitBatchMode">
              <IconClose />
              <span>退出批量</span>
            </button>
            <button class="ad__only-on-sale-btn" :class="{ 'ad__only-on-sale-btn--active': onlyOnSale }" @click="toggleOnlyOnSale">
              {{ onlyOnSale ? '在售' : '全部' }}
            </button>
          </div>

          <!-- 批量操作条 -->
          <div v-if="batchMode" class="ad__batch-bar">
            <div class="ad__batch-head">
              <label class="ad__batch-check" @click.stop>
                <input
                  type="checkbox"
                  :checked="batchAllSelected"
                  :indeterminate="batchIndeterminate"
                  @change="toggleBatchSelectAll"
                />
                <span class="ad__batch-check-box"></span>
              </label>
              <span class="ad__batch-count">已选 <strong>{{ batchSelectedCount }}</strong> 件<em v-if="batchSelectedCount === 0" class="ad__batch-hint">先勾选商品再操作</em></span>
            </div>
            <div class="ad__batch-actions">
              <button class="ad__batch-action" :disabled="batchSelectedCount === 0" @click="batchEnableDelivery">开启自动发货</button>
              <button class="ad__batch-action" :disabled="batchSelectedCount === 0" @click="batchDisableDelivery">关闭自动发货</button>
              <button class="ad__batch-action" :disabled="batchSelectedCount === 0" @click="batchEnableReply">开启自动回复</button>
              <button class="ad__batch-action" :disabled="batchSelectedCount === 0" @click="batchDisableReply">关闭自动回复</button>
              <button class="ad__batch-action ad__batch-action--copy" :disabled="batchSelectedCount === 0" @click="openCopyConfigDialog">套用配置</button>
            </div>
          </div>

          <div
            class="ad__goods-list"
            ref="goodsListRef"
            @scroll="handleGoodsScroll"
          >
            <!-- Loading first page -->
            <div v-if="goodsLoading && goodsList.length === 0" class="ad__loading">
              <div class="ad__spinner"></div>
              <span>加载中...</span>
            </div>

            <!-- Goods items -->
            <div
              v-for="goods in goodsList"
              :key="goods.item.xyGoodId"
              class="ad__goods-item"
              :class="{ 'ad__goods-item--active': !batchMode && selectedGoods?.item.xyGoodId === goods.item.xyGoodId, 'ad__goods-item--offline': goods.item.status !== 0, 'ad__goods-item--batch-selected': batchMode && isBatchSelected(goods.item.xyGoodId) }"
              @click="batchMode ? toggleBatchSelect(goods.item.xyGoodId) : selectGoods(goods)"
            >
              <label v-if="batchMode" class="ad__goods-check" @click.stop>
                <input
                  type="checkbox"
                  :checked="isBatchSelected(goods.item.xyGoodId)"
                  @change="toggleBatchSelect(goods.item.xyGoodId)"
                />
                <span class="ad__goods-check-box"></span>
              </label>
              <img
                :src="goods.item.coverPic"
                :alt="goods.item.title"
                class="ad__goods-cover"
              />
              <div class="ad__goods-info">
                <div class="ad__goods-title">{{ goods.item.title }}</div>
                <div class="ad__goods-meta">
                  <span class="ad__goods-price">{{ formatPrice(goods.item.soldPrice) }}</span>
                  <span v-if="goods.item.skuCount > 1" class="ad__goods-sku-tag">{{ goods.item.skuCount }}规格</span>
                  <span
                    class="ad__goods-status"
                    :class="`ad__goods-status--${getStatusClass(goods.item.status)}`"
                  >
                    {{ getStatusText(goods.item.status) }}
                  </span>
                  <span
                    v-if="goods.xianyuAutoDeliveryOn === 1"
                    class="ad__goods-auto-badge ad__goods-auto-badge--on"
                  >
                    <IconSparkle />
                    {{ goods.autoDeliveryType === 2 ? '卡密' : '文本' }}
                  </span>
                </div>
              </div>
            </div>

            <!-- Loading more -->
            <div v-if="goodsLoading && goodsList.length > 0" class="ad__loading">
              <div class="ad__spinner"></div>
              <span>加载中...</span>
            </div>

            <!-- No more data -->
            <div
              v-if="!goodsLoading && goodsList.length > 0 && goodsList.length >= goodsTotal"
              class="ad__no-more"
            >
              已加载全部
            </div>

            <!-- Empty -->
            <div v-if="!goodsLoading && goodsList.length === 0" class="ad__empty">
              <IconPackage />
              <span class="ad__empty-text">暂无商品</span>
            </div>
          </div>
        </template>
        <template v-else>
          <div class="ad__goods-icons">
            <div
              v-for="goods in goodsList"
              :key="goods.item.xyGoodId"
              class="ad__goods-icon-item"
              :class="{ 'ad__goods-icon-item--active': selectedGoods?.item.xyGoodId === goods.item.xyGoodId }"
              :title="goods.item.title"
              @click="selectGoods(goods)"
            >
              <img :src="goods.item.coverPic" class="ad__goods-icon-img" />
            </div>
          </div>
        </template>
        <button
          class="ad__goods-toggle"
          :title="goodsPanelCollapsed ? '展开商品列表' : '折叠商品列表'"
          @click="goodsPanelCollapsed = !goodsPanelCollapsed"
        >
          <svg v-if="goodsPanelCollapsed" xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18l6-6-6-6"/></svg>
          <svg v-else xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M15 18l-6-6 6-6"/></svg>
        </button>
      </div>

      <!-- Config Panel -->
      <div
        class="ad__config-panel"
        :class="{ 'ad__config-panel--hidden': isMobile && mobileView === 'goods' }"
      >
        <!-- Mobile back button -->
        <div v-if="isMobile && selectedGoods" class="ad__config-header">
          <button class="ad__back-btn" @click="goBackToGoods">
            <IconChevronLeft />
            返回
          </button>
          <img
            v-if="selectedGoods"
            :src="selectedGoods.item.coverPic"
            :alt="selectedGoods.item.title"
            class="ad__config-goods-cover"
          />
          <div class="ad__config-goods-info">
            <div class="ad__config-goods-title">{{ selectedGoods.item.title }}</div>
            <div class="ad__config-goods-sub">{{ formatPrice(selectedGoods.item.soldPrice) }}</div>
          </div>
          <button class="btn btn--ghost btn--sm" @click="viewGoodsDetail">
            <IconImage />
            <span class="mobile-hidden">详情</span>
          </button>
          <button class="btn btn--ghost btn--sm ad__custom-delivery-btn" @click="showCustomDelivery = !showCustomDelivery">
            <IconRobot />
            <span class="mobile-hidden">自定义发货</span>
          </button>
          <button class="btn btn--ghost btn--sm" @click="goToAutoReply">
            <IconChat />
            <span class="mobile-hidden">配置回复</span>
          </button>
        </div>

        <!-- Desktop config header -->
        <div v-if="!isMobile && selectedGoods" class="ad__config-header">
          <img
            :src="selectedGoods.item.coverPic"
            :alt="selectedGoods.item.title"
            class="ad__config-goods-cover"
          />
          <div class="ad__config-goods-info">
            <div class="ad__config-goods-title">{{ selectedGoods.item.title }}</div>
            <div class="ad__config-goods-sub">{{ formatPrice(selectedGoods.item.soldPrice) }}</div>
          </div>
          <button class="btn btn--ghost btn--sm" @click="viewGoodsDetail">
            <IconImage />
            <span class="mobile-hidden">详情</span>
          </button>
          <button class="btn btn--ghost btn--sm ad__custom-delivery-btn" @click="showCustomDelivery = !showCustomDelivery">
            <IconRobot />
            <span class="mobile-hidden">自定义发货</span>
          </button>
          <button class="btn btn--ghost btn--sm" @click="goToAutoReply">
            <IconChat />
            <span class="mobile-hidden">配置回复</span>
          </button>
        </div>

        <!-- Empty state -->
        <div v-if="!selectedGoods" class="ad__config-empty">
          <IconPackage />
          <span class="ad__config-empty-text">选择商品以配置自动发货</span>
        </div>

        <!-- Config content -->
        <div v-if="selectedGoods" class="ad__config-scroll">
          <!-- Master Toggles: 自动发货 + 自动确认发货 -->
          <div class="ad__config-section ad__config-section--no-pad-bottom">
            <div class="ad__master-toggles">
              <div class="ad__master-toggle">
                <div class="ad__toggle-label">自动发货</div>
                <label class="ad__switch ad__switch--sm">
                  <input
                    type="checkbox"
                    :checked="selectedGoods.xianyuAutoDeliveryOn === 1"
                    @change="toggleAutoDelivery(($event.target as HTMLInputElement).checked)"
                  />
                  <span class="ad__switch-track"></span>
                  <span class="ad__switch-thumb"></span>
                </label>
              </div>
              <div class="ad__master-toggle">
                <div class="ad__toggle-label">自动确认发货</div>
                <label class="ad__switch ad__switch--sm">
                  <input
                    type="checkbox"
                    :checked="configForm.autoConfirmShipment === 1"
                    :disabled="selectedGoods.xianyuAutoDeliveryOn !== 1"
                    @change="toggleAutoConfirmShipment(($event.target as HTMLInputElement).checked)"
                  />
                  <span class="ad__switch-track"></span>
                  <span class="ad__switch-thumb"></span>
                </label>
              </div>
            </div>
          </div>

          <!-- SKU Selector -->
          <div v-if="hasMultipleSku" class="ad__config-section ad__config-section--no-pad-bottom">
            <div class="ad__config-section-title">选择规格</div>
            <div class="ad__sku-tabs">
              <button
                v-for="sku in skuList"
                :key="sku.skuId || sku.id"
                class="ad__sku-tab"
                :class="{ 'ad__sku-tab--active': selectedSkuId === sku.skuId, 'ad__sku-tab--configured': skuConfigs.has(sku.skuId || '') }"
                @click="selectedSkuId = sku.skuId || null; handleSkuChange()"
              >
                <span class="ad__sku-tab__name">{{ sku.valueText || `规格${sku.skuId}` }}</span>
                <span class="ad__sku-tab__price">¥{{ (sku.price / 100).toFixed(2) }}</span>
              </button>
            </div>
          </div>

          <!-- Top Tab Switch -->
          <div class="ad__config-section ad__config-section--template-picker">
            <div class="ad__config-section-title">多段发货模板</div>
            <div class="ad__template-picker-row">
              <select v-model="configForm.deliveryTemplateId" class="native-select">
                <option :value="null">不使用模板（沿用下方单段配置）</option>
                <option v-for="template in deliveryTemplates" :key="template.id" :value="template.id">
                  {{ template.name }} · {{ template.messages?.length || 0 }} 段
                </option>
              </select>
              <router-link class="ad__template-manage-link" to="/delivery-templates">管理发货模板</router-link>
            </div>
            <div v-if="configForm.deliveryTemplateId" class="ad__template-picker-hint">
              已选择多段模板，保存后会按模板顺序逐段发送；下方旧内容仅作为未选择模板时的兼容配置。
            </div>
          </div>

          <div class="ad__config-section ad__config-section--no-pad-bottom">
            <div class="ad__tab-group">
              <button
                class="ad__tab-btn"
                :class="{ 'ad__tab-btn--active': configForm.deliveryMode === 1 }"
                @click="setDeliveryMode(1)"
              >
                <IconText />
                文本发货
              </button>
              <button
                class="ad__tab-btn"
                :class="{ 'ad__tab-btn--active': configForm.deliveryMode === 2 }"
                @click="setDeliveryMode(2)"
              >
                <IconKey aria-hidden="true" />
                卡密发货
              </button>
            </div>
          </div>

          <!-- ====== 自动发货视图 ====== -->
          <template v-if="configForm.deliveryMode === 1">
            <!-- Content Section -->
            <div class="ad__config-section">
              <div class="ad__config-section-title">发货内容</div>

              <textarea
                v-model="configForm.autoDeliveryContent"
                class="ad__textarea"
                placeholder="请输入自动发货内容，买家下单后将自动发送此内容（最多220字）"
                maxlength="220"
              ></textarea>
              <div class="ad__textarea-footer">
                <span class="ad__textarea-hint">支持文本、链接、卡密等内容，最多220字</span>
                <div class="ad__textarea-meta">
                  <button
                    type="button"
                    class="btn btn--ghost btn--sm ad__polish-btn"
                    :class="{ 'btn--loading': polishingDeliveryContent }"
                    :disabled="polishingDeliveryContent || !configForm.autoDeliveryContent.trim()"
                    :aria-busy="polishingDeliveryContent"
                    title="使用系统设置中的 AI 润色发货文案"
                    @click="polishDeliveryContent"
                  >
                    <IconSparkle />
                    {{ polishingDeliveryContent ? '润色中' : 'AI 润色' }}
                  </button>
                  <span class="ad__textarea-count">{{ configForm.autoDeliveryContent.length }} / 220</span>
                </div>
              </div>

              <div class="ad__image-section">
                <div class="ad__image-section-title">发货图片</div>
                <div class="ad__image-section-hint">可选，最多3张，买家下单后先发送图片再发送文本</div>
                <MultiImageUploader
                  v-if="selectedAccountId"
                  :account-id="selectedAccountId"
                  :max="3"
                  v-model="configForm.autoDeliveryImageUrl"
                />
              </div>

              <div class="ad__save-row">
                <button
                  class="btn btn--primary"
                  :class="{ 'btn--loading': saving }"
                  :disabled="saving || !isDirty"
                  @click="saveConfig"
                >
                  <IconCheck />
                  {{ saving ? '保存中...' : isDirty ? '保存配置' : '已保存' }}
                </button>
                <span class="ad__save-state" :class="{ 'ad__save-state--dirty': isDirty }">
                  {{ isDirty ? '有未保存的修改' : '当前配置已保存，无未保存修改' }}
                </span>
                <span v-if="currentConfig" class="ad__save-time">
                  更新于 {{ formatTime(currentConfig.updateTime) }}
                </span>
              </div>
            </div>
          </template>

          <!-- ====== 卡密发货视图 ====== -->
          <template v-if="configForm.deliveryMode === 2">
            <div class="ad__config-section">
              <div class="ad__config-section-title">卡密配置绑定</div>
              <div style="margin-bottom: 12px;">
                <select
                  v-model="selectedKamiConfigId"
                  class="native-select"
                  style="width: 280px; max-width: 100%;"
                >
                  <option value="" disabled>请选择卡密配置</option>
                  <option
                    v-for="opt in kamiConfigOptions"
                    :key="opt.id"
                    :value="String(opt.id)"
                  >
                    {{ opt.aliasName || `配置#${opt.id}` }}（可用 {{ opt.availableCount ?? 0 }}）
                  </option>
                </select>
                <div v-if="selectedKamiConfigId && (kamiConfigOptions.find(o => String(o.id) === selectedKamiConfigId)?.availableCount ?? 0) <= 0" class="ad__kami-empty-warn">
                  该卡密仓库当前没有可用卡密，保存会被拦截；请先到「卡密仓库」补充卡密或更换仓库。
                </div>
                <div v-if="kamiConfigOptions.length === 0" style="color: var(--text-3); font-size: 13px; margin-top: 8px;">
                  暂无卡密配置，请先在「卡密配置」页面创建
                </div>
              </div>

              <div style="margin-bottom: 12px;">
                <div style="display: flex; align-items: center; gap: 6px; margin-bottom: 6px;">
                  <span style="font-size: 13px; color: var(--text-3);">发货文案</span>
                  <span class="tag tag--info" style="font-size: 11px;">占位符 {kmKey}</span>
                </div>
                <textarea
                  v-model="configForm.kamiDeliveryTemplate"
                  class="native-input"
                  :rows="3"
                  placeholder="可选，填写后发货时将用卡密替换{kmKey}发送，不填则直接发送卡密内容。例：您的卡密为：{kmKey}，请妥善保管"
                ></textarea>
              </div>

              <div class="ad__image-section">
                <div class="ad__image-section-title">发货图片</div>
                <div class="ad__image-section-hint">可选，最多3张，买家下单后先发送图片再发送卡密</div>
                <MultiImageUploader
                  v-if="selectedAccountId"
                  :account-id="selectedAccountId"
                  :max="3"
                  v-model="configForm.autoDeliveryImageUrl"
                />
              </div>

              <div class="ad__save-row">
                <button
                  class="btn btn--primary"
                  :class="{ 'btn--loading': saving }"
                  :disabled="saving || !isDirty"
                  @click="saveConfig"
                >
                  <IconCheck />
                  {{ saving ? '保存中...' : isDirty ? '保存配置' : '已保存' }}
                </button>
                <span class="ad__save-state" :class="{ 'ad__save-state--dirty': isDirty }">
                  {{ isDirty ? '有未保存的修改' : '当前配置已保存，无未保存修改' }}
                </span>
                <span v-if="currentConfig" class="ad__save-time">
                  更新于 {{ formatTime(currentConfig.updateTime) }}
                </span>
              </div>
            </div>
          </template>
        </div>
      </div>
    </div>

    <Transition name="overlay-fade">
      <div
        v-if="deliveryRulePanelOpen"
        class="ad__risk-overlay"
        @click.self="closeDeliveryRulePanel"
      >
        <section class="ad__risk-panel" role="dialog" aria-modal="true" aria-labelledby="delivery-risk-title">
          <header class="ad__risk-header">
            <div class="ad__risk-heading">
              <span class="ad__risk-heading-icon"><IconShield /></span>
              <div>
                <h2 id="delivery-risk-title">发货风控</h2>
                <p>规则按优先级顺序检查，首条命中后停止发货</p>
              </div>
            </div>
            <button
              type="button"
              class="ad__icon-button"
              title="关闭"
              aria-label="关闭发货风控配置"
              :disabled="deliveryRulesSaving"
              @click="closeDeliveryRulePanel"
            >
              <IconClose />
            </button>
          </header>

          <div class="ad__risk-notice">
            <IconAlert />
            <span>规则只阻止自动发货并记录原因，不会自动关闭订单；平台查询异常时放行。</span>
          </div>

          <div v-if="deliveryRulesLoading" class="ad__risk-loading">
            <span class="ad__spinner"></span>
            正在加载规则
          </div>

          <div v-else class="ad__risk-list">
            <article v-for="rule in deliveryRules" :key="rule.ruleCode" class="ad__risk-rule">
              <div class="ad__risk-rule-top">
                <div class="ad__risk-rule-copy">
                  <div class="ad__risk-rule-title">{{ rule.ruleName }}</div>
                  <div class="ad__risk-rule-description">{{ rule.ruleDescription }}</div>
                </div>
                <label class="ad__switch ad__switch--sm">
                  <input v-model="rule.enabled" type="checkbox" :true-value="1" :false-value="0" />
                  <span class="ad__switch-track"></span>
                  <span class="ad__switch-thumb"></span>
                </label>
              </div>

              <div class="ad__risk-fields" :class="{ 'ad__risk-fields--disabled': rule.enabled !== 1 }">
                <label class="ad__risk-field ad__risk-field--priority">
                  <span>优先级</span>
                  <input v-model.number="rule.priority" type="number" min="0" max="999" />
                </label>

                <label v-if="rule.ruleCode === 'buyer_credit_zero'" class="ad__risk-field">
                  <span>评价数阈值</span>
                  <input v-model.number="rule.config.threshold" type="number" min="0" max="100" />
                </label>

                <label v-if="rule.ruleCode === 'buyer_unconfirmed'" class="ad__risk-field">
                  <span>最少未确认订单</span>
                  <input v-model.number="rule.config.min_count" type="number" min="1" max="100" />
                </label>

                <label v-if="rule.ruleCode !== 'buyer_credit_zero'" class="ad__risk-scope">
                  <input v-model="rule.config.same_item_only" type="checkbox" />
                  <span>仅检查同一商品</span>
                </label>
              </div>

              <label class="ad__risk-reason" :class="{ 'ad__risk-fields--disabled': rule.enabled !== 1 }">
                <span>拦截备注</span>
                <input v-model="rule.blockReason" maxlength="500" placeholder="可选，仅记入发货失败原因，不自动发送给买家" />
              </label>

              <details class="ad__risk-exclusions" :disabled="rule.enabled !== 1">
                <summary>排除商品 <span v-if="rule.excludedItemIds.length">{{ rule.excludedItemIds.length }}</span></summary>
                <div class="ad__risk-goods">
                  <label v-for="goods in goodsList" :key="goods.item.xyGoodId" class="ad__risk-goods-item">
                    <input
                      type="checkbox"
                      :checked="rule.excludedItemIds.includes(goods.item.xyGoodId)"
                      @change="toggleRuleExcludedItem(rule, goods.item.xyGoodId)"
                    />
                    <img :src="goods.item.coverPic" alt="" />
                    <span>{{ goods.item.title }}</span>
                  </label>
                  <div v-if="goodsList.length === 0" class="ad__risk-goods-empty">当前账号暂无可选商品</div>
                </div>
              </details>
            </article>
          </div>

          <footer class="ad__risk-footer">
            <button type="button" class="btn btn--ghost" :disabled="deliveryRulesSaving" @click="closeDeliveryRulePanel">取消</button>
            <button
              type="button"
              class="btn btn--primary"
              :class="{ 'btn--loading': deliveryRulesSaving }"
              :disabled="deliveryRulesSaving || deliveryRulesLoading"
              @click="saveDeliveryRules"
            >
              <IconCheck />
              {{ deliveryRulesSaving ? '保存中' : '保存规则' }}
            </button>
          </footer>
        </section>
      </div>
    </Transition>

    <!-- Goods Detail Dialog -->
    <GoodsDetail
      v-model="detailDialogVisible"
      :goods-id="selectedGoodsId"
      :account-id="selectedAccountId"
    />

    <!-- Confirm Dialog -->
    <Transition name="overlay-fade">
      <div
        v-if="confirmDialog.visible"
        class="ad__dialog-overlay"
        @click.self="handleDialogCancel"
      >
        <div class="ad__dialog">
          <div class="ad__dialog-header">
            <h3 class="ad__dialog-title">{{ confirmDialog.title }}</h3>
          </div>
          <div class="ad__dialog-body">
            <p class="ad__dialog-text" :class="{ 'ad__dialog-text--danger': confirmDialog.type === 'danger' }" style="white-space: pre-line;">{{ confirmDialog.message }}</p>
          </div>
          <div class="ad__dialog-footer">
            <button
              class="ad__dialog-btn ad__dialog-btn--cancel"
              @click="handleDialogCancel"
            >
              取消
            </button>
            <button
              class="ad__dialog-btn"
              :class="confirmDialog.type === 'danger' ? 'ad__dialog-btn--danger' : 'ad__dialog-btn--primary'"
              @click="handleDialogConfirm"
            >
              确定
            </button>
          </div>
        </div>
      </div>
    </Transition>

    <!-- 批量套用配置 Dialog -->
    <Transition name="overlay-fade">
      <div
        v-if="copyConfigDialogVisible"
        class="ad__dialog-overlay"
        @click.self="copyConfigDialogVisible = false"
      >
        <div class="ad__dialog">
          <div class="ad__dialog-header">
            <h3 class="ad__dialog-title">批量套用配置</h3>
          </div>
          <div class="ad__dialog-body">
            <p class="ad__dialog-text">选择参考商品，将其自动发货配置（发货内容/卡密/自动确认等）套用到已选的 {{ batchSelectedCount }} 个商品。</p>
            <label class="ad__copy-label">参考商品</label>
            <select v-model="copyConfigSourceId" class="ad__copy-select">
              <option v-for="goods in goodsList" :key="goods.item.xyGoodId" :value="goods.item.xyGoodId">
                {{ goods.item.title }}
              </option>
            </select>
            <p class="ad__copy-tip">将套用至 <strong>{{ copyConfigTargetCount }}</strong> 个目标商品（参考商品自身不计入），覆盖其基础配置。</p>
          </div>
          <div class="ad__dialog-footer">
            <button
              class="ad__dialog-btn ad__dialog-btn--cancel"
              :disabled="copyConfigExecuting"
              @click="copyConfigDialogVisible = false"
            >
              取消
            </button>
            <button
              class="ad__dialog-btn ad__dialog-btn--primary"
              :disabled="copyConfigExecuting || !copyConfigSourceId || copyConfigTargetCount <= 0"
              @click="executeCopyConfig"
            >
              {{ copyConfigExecuting ? '处理中...' : '确定套用' }}
            </button>
          </div>
        </div>
      </div>
    </Transition>

    <!-- Custom Delivery API Hint Dialog -->
    <Transition name="overlay-fade">
      <div v-if="showCustomDelivery" class="ad__overlay" @click.self="showCustomDelivery = false">
        <div class="ad__dialog ad__dialog--wide">
          <div class="ad__dialog-header">
            <h3 class="ad__dialog-title">API 接入指南</h3>
            <button class="ad__dialog-close" @click="showCustomDelivery = false">&times;</button>
          </div>
          <div class="ad__dialog-body">
            <div class="ad__api-hint-desc">
              自定义发货需调用 <code>/api/order/list</code> 获取待发货订单，再调用 <code>/api/order/confirmShipment</code> 确认发货。
            </div>
            <div class="ad__api-hint-cols">
              <div class="ad__api-hint-col">
                <div class="ad__api-hint-col-title">获取订单列表</div>
                <div class="ad__api-hint-section">
                  <div class="ad__api-hint-label">
                    接口地址
                    <button class="ad__api-hint-copy-btn" @click="copyApiUrl"><IconCopy /> 复制</button>
                  </div>
                  <div class="ad__api-hint-code">POST {{ apiHintUrl }}</div>
                </div>
                <div class="ad__api-hint-section">
                  <div class="ad__api-hint-label">
                    请求参数
                    <button class="ad__api-hint-copy-btn" @click="copyApiParams"><IconCopy /> 复制</button>
                  </div>
                  <pre class="ad__api-hint-pre"><code>{{ apiHintParamsJson }}</code></pre>
                </div>
                <div class="ad__api-hint-params-desc">
                  <div class="ad__api-hint-params-title">参数说明</div>
                  <table class="ad__api-hint-table">
                    <thead><tr><th>参数</th><th>类型</th><th>必填</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>xianyuAccountId</td><td>number</td><td>否</td><td>闲鱼账号ID</td></tr>
                      <tr><td>xyGoodsId</td><td>string</td><td>否</td><td>闲鱼商品ID</td></tr>
                      <tr><td>orderStatus</td><td>number</td><td>否</td><td>1=待付款 2=待发货 3=已发货 4=已完成 5=已关闭</td></tr>
                      <tr><td>pageNum</td><td>number</td><td>是</td><td>页码</td></tr>
                      <tr><td>pageSize</td><td>number</td><td>是</td><td>每页条数</td></tr>
                    </tbody>
                  </table>
                </div>
              </div>
              <div class="ad__api-hint-col">
                <div class="ad__api-hint-col-title">确认发货</div>
                <div class="ad__api-hint-section">
                  <div class="ad__api-hint-label">
                    接口地址
                    <button class="ad__api-hint-copy-btn" @click="copyConfirmShipmentUrl"><IconCopy /> 复制</button>
                  </div>
                  <div class="ad__api-hint-code">POST {{ confirmShipmentUrl }}</div>
                </div>
                <div class="ad__api-hint-section">
                  <div class="ad__api-hint-label">
                    请求参数
                    <button class="ad__api-hint-copy-btn" @click="copyConfirmShipmentParams"><IconCopy /> 复制</button>
                  </div>
                  <pre class="ad__api-hint-pre"><code>{{ confirmShipmentParamsJson }}</code></pre>
                </div>
                <div class="ad__api-hint-params-desc">
                  <div class="ad__api-hint-params-title">参数说明</div>
                  <table class="ad__api-hint-table">
                    <thead><tr><th>参数</th><th>类型</th><th>必填</th><th>说明</th></tr></thead>
                    <tbody>
                      <tr><td>xianyuAccountId</td><td>number</td><td>是</td><td>闲鱼账号ID</td></tr>
                      <tr><td>orderId</td><td>string</td><td>是</td><td>订单ID</td></tr>
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.overlay-fade-enter-active,
.overlay-fade-leave-active {
  transition: opacity 0.2s ease;
}

.overlay-fade-enter-from,
.overlay-fade-leave-to {
  opacity: 0;
}
</style>

<style>
.kami-config-select-popper {
  min-width: 180px !important;
}
.kami-option {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
}
.kami-option__name {
  font-size: 14px;
  color: var(--text-1);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.kami-option__stats {
  display: flex;
  align-items: center;
  gap: 2px;
  font-size: 11px;
  white-space: nowrap;
  flex-shrink: 0;
}
.kami-option__avail {
  color: var(--success-500);
  font-weight: 600;
}
.kami-option__divider {
  color: var(--text-3);
}
.kami-option__total {
  color: var(--text-3);
}
.ad__record-action-btn--manual {
  color: var(--warning-500);
  border-color: var(--warning-500);
  margin-left: 4px;
}
@media (hover: hover) {
  .ad__record-action-btn--manual:hover {
    background: rgba(255, 149, 0, 0.06);
  }
}
.ad__overlay {
  position: fixed;
  top: 0; left: 0; right: 0; bottom: 0;
  background: rgba(0,0,0,0.20);
  z-index: 950;
  backdrop-filter: blur(28px) saturate(1.8);
  -webkit-backdrop-filter: blur(28px) saturate(1.8);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
}
.ad__dialog {
  width: 100%;
  max-width: 480px;
  max-height: 80vh;
  background: var(--glass-bg);
  backdrop-filter: blur(40px) saturate(2);
  -webkit-backdrop-filter: blur(40px) saturate(2);
  border: 1px solid var(--glass-bg-strong);
  border-radius: 20px;
  box-shadow: 0 16px 48px rgba(0,0,0,0.16), 0 2px 8px rgba(0,0,0,0.08);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.ad__dialog--wide {
  max-width: 720px;
}
.ad__dialog-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-1);
}
.ad__dialog-title { font-size: 16px; font-weight: 600; color: var(--text-1); margin: 0; }
.ad__dialog-close {
  width: 28px; height: 28px; display: flex; align-items: center; justify-content: center;
  font-size: 20px; color: var(--text-3); background: none; border: none; cursor: pointer; border-radius: 6px;
}
.ad__dialog-close:hover { background: rgba(0,0,0,0.04); }
.ad__dialog-body { flex: 1; overflow-y: auto; padding: 16px 20px; text-align: left; }
.ad__dialog-rows { display: flex; flex-direction: column; gap: 10px; }
.ad__dialog-row { display: flex; align-items: flex-start; gap: 12px; font-size: 13px; }
.ad__dialog-label { color: var(--text-3); min-width: 60px; flex-shrink: 0; line-height: 1.5; }
.ad__dialog-value { color: var(--text-1); word-break: break-all; line-height: 1.5; }
.ad__manual-textarea {
  width: 100%; padding: 10px 12px; font-size: 13px; line-height: 1.5;
  border: 1px solid var(--border-1); border-radius: 8px; resize: vertical;
  font-family: inherit; color: var(--text-1); background: transparent; box-sizing: border-box;
}
.ad__manual-textarea:focus { outline: none; border-color: var(--brand-500); background: var(--glass-bg-soft); }
.ad__manual-btn {
  height: 32px; padding: 0 16px; font-size: 13px; font-weight: 500;
  border-radius: 8px; border: none; cursor: pointer; transition: all 0.2s ease;
}
.ad__manual-btn--cancel { background: var(--border-1); color: var(--text-3); }
.ad__manual-btn--confirm { background: var(--brand-500); color: var(--glass-bg-soft); }
.ad__manual-btn--confirm:disabled { opacity: 0.5; cursor: not-allowed; }

.btn-glass { display: inline-flex; align-items: center; justify-content: center; gap: 6px; padding: 8px 16px; border-radius: 100px; font-size: 13px; font-weight: 590; cursor: pointer; transition: opacity .15s, transform .12s; border: none; font-family: inherit; user-select: none; white-space: nowrap; }
.btn-glass:active { opacity: .80; transform: scale(.96); }
.btn-glass--primary { background: var(--brand-500); color: #fff; border: 1px solid var(--glass-highlight); box-shadow: 0 4px 16px var(--brand-500), 0 8px 32px rgba(0,0,0,0.08); }
.btn-glass--default { background: var(--glass-bg-soft); color: var(--brand-500); border: 1px solid var(--glass-highlight-strong); box-shadow: 0 8px 32px rgba(0,0,0,0.08); }
.btn-glass--success { background: var(--success-500); color: #fff; border: 1px solid var(--glass-highlight); }
.btn-glass--warning { background: var(--warning-500); color: #fff; border: 1px solid var(--glass-highlight); }
.btn-glass--danger { color: var(--danger-500); background: var(--danger-50); border: 1px solid var(--danger-500); }
.tag { display: inline-flex; align-items: center; padding: 2px 10px; border-radius: 100px; font-size: 12px; font-weight: 500; }
.tag--success { background: var(--success-50); color: var(--success-500); }
.tag--warning { background: var(--warning-50); color: var(--warning-500); }
.tag--info { background: var(--bg-muted); color: var(--text-3); }
.tag--danger { background: var(--danger-50); color: var(--danger-500); }
.native-select { padding: 8px 12px; border: 1px solid var(--border-1); border-radius: 8px; background: var(--glass-bg-soft); color: var(--text-1); font-size: 13px; outline: none; cursor: pointer; font-family: inherit; }
.native-select:focus { border-color: var(--brand-500); }
.native-input { padding: 8px 12px; border: 1px solid var(--border-1); border-radius: 8px; background: var(--glass-bg-soft); color: var(--text-1); font-size: 13px; outline: none; font-family: inherit; box-sizing: border-box; width: 100%; resize: vertical; line-height: 1.5; }
.native-input:focus { border-color: var(--brand-500); }

</style>
