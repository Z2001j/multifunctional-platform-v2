import { reactive } from 'vue'
import { defineStore } from 'pinia'
import { empNames } from '../api'

/**
 * 平台人员 ID → 姓名缓存。接口只返回 empId，页面统一经这里换成姓名显示；
 * 取不到姓名（服务不可用、人员已删除）时原样显示 ID。
 */
export const useNamesStore = defineStore('names', () => {
  const names = reactive<Record<string, string>>({})
  /** 已请求过的 ID：请求失败也不反复重试，避免列表滚动时打爆接口 */
  const requested = new Set<string>()

  /** 批量补齐姓名；可传任意值，空值会被忽略。返回 Promise 便于渲染前等待 */
  async function ensure(ids: Array<string | number | null | undefined>): Promise<void> {
    const missing = [...new Set(ids.filter(id => id !== null && id !== undefined && id !== '').map(String))]
      .filter(id => !(id in names) && !requested.has(id))
    if (!missing.length) return
    missing.forEach(id => requested.add(id))
    try {
      Object.assign(names, await empNames(missing))
    } catch {
      // 姓名服务不可用时保留 ID 显示
    }
  }

  function of(id: string | number | null | undefined): string {
    if (id === null || id === undefined || id === '') return ''
    return names[String(id)] || String(id)
  }

  return { names, ensure, of }
})
