import { request } from '@/utils/request'

export interface SysSetting {
  settingKey: string
  settingValue: string
  settingDesc: string
  hasSecret?: boolean
}

/** 获取配置 */
export function getSetting(data: { settingKey: string }) {
  return request<SysSetting>({
    url: '/setting/get',
    method: 'post',
    data
  })
}

/** 获取所有配置 */
export function getAllSettings() {
  return request<SysSetting[]>({
    url: '/setting/list',
    method: 'post',
    data: {}
  })
}

/** 保存配置 */
export function saveSetting(data: { settingKey: string; settingValue: string; settingDesc?: string; clearSecret?: boolean }) {
  return request<null>({
    url: '/setting/save',
    method: 'post',
    data
  })
}

/** 删除配置 */
export function deleteSetting(data: { settingKey: string }) {
  return request<null>({
    url: '/setting/delete',
    method: 'post',
    data
  })
}

/** 测试邮箱配置 */
export function testEmail() {
  return request<string>({
    url: '/setting/testEmail',
    method: 'post',
    data: {}
  })
}

/** 立即发送今日经营日报（Plus 增强） */
export function testDailyReport() {
  return request<string>({
    url: '/setting/testDailyReport',
    method: 'post',
    data: {}
  })
}

/** 向指定通知渠道发送测试推送 */
export function testNotifyChannel(channel: string) {
  return request<string>({
    url: '/setting/testNotify',
    method: 'post',
    data: { channel }
  })
}
