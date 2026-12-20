/**
 * 统一异步请求三态（loading / error / data）
 *
 * 行为契约：
 * 1. 并发竞态：内部 seq 计数器，仅最后一次 run 的结果写回 data（防快速切页串数据）
 * 2. 错误处理：error.value = toAppError(e)，不 rethrow（避免未捕获 rejection）
 * 3. Toast：不弹（http 拦截器已弹）；页面用 PageState 呈现错误态
 * 4. loading 收尾：finally 置 false；reset() 同时清 error 与 data
 * 5. immediate：true 时 setup 内同步调 run()，不 await
 * 6. 参数透传：run(...args) 全部透传给 loader（兼容 @current-change="load"）
 */
import { ref, shallowRef, type Ref, type ShallowRef } from 'vue'
import { toAppError, type AppError } from '../utils/error'

export interface UseAsyncOptions {
  immediate?: boolean
  initialData?: unknown
}

export interface UseAsyncReturn<T> {
  data: ShallowRef<T | null>
  loading: Ref<boolean>
  error: ShallowRef<AppError | null>
  run: (...args: any[]) => Promise<T | null>
  reset: () => void
}

export function useAsync<T>(
  loader: (...args: any[]) => Promise<T>,
  options: UseAsyncOptions = {},
): UseAsyncReturn<T> {
  const data = shallowRef<T | null>((options.initialData as T) ?? null)
  const loading = ref(false)
  const error = shallowRef<AppError | null>(null)
  let seq = 0

  const run = async (...args: any[]): Promise<T | null> => {
    const current = ++seq
    loading.value = true
    error.value = null
    try {
      const result = await loader(...args)
      // 仅最后一次调用允许写回，防止旧响应覆盖新数据
      if (current === seq) {
        data.value = result
      }
      return result
    } catch (e) {
      if (current === seq) {
        error.value = toAppError(e)
      }
      return null
    } finally {
      if (current === seq) {
        loading.value = false
      }
    }
  }

  const reset = () => {
    seq++
    data.value = (options.initialData as T) ?? null
    error.value = null
    loading.value = false
  }

  if (options.immediate) {
    // 同步触发，不 await（避免阻塞 setup）
    void run()
  }

  return { data, loading, error, run, reset }
}
