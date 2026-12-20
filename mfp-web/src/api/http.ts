import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import { HttpBusinessError } from '../utils/error'

/** 请求级开关：页面已用 PageState 呈现错误态时不弹 Toast，避免双提示 */
declare module 'axios' {
  interface AxiosRequestConfig {
    skipErrorToast?: boolean
  }
}

export { HttpBusinessError }

const http = axios.create({ baseURL: '', timeout: 30000 })

http.interceptors.request.use(cfg => {
  const token = localStorage.getItem('mfp_token')
  if (token) cfg.headers.Authorization = token
  return cfg
})

http.interceptors.response.use(
  resp => {
    const body = resp.data
    if (body && typeof body.code !== 'undefined') {
      if (body.code === 0) return body.data
      if (body.code === 10003) {
        localStorage.removeItem('mfp_token')
        if (!location.hash.includes('/login')) location.hash = '#/login'
        ElMessage.error(body.message || '未登录')
        return Promise.reject(new HttpBusinessError(body))
      }
      if (!resp.config.skipErrorToast) {
        ElMessage.error(body.message || `操作失败(${body.code})`)
      }
      return Promise.reject(new HttpBusinessError(body))
    }
    return body
  },
  err => {
    const message = err.code === 'ECONNABORTED'
      ? '请求超时，请稍后重试'
      : (err.message || '网络异常')
    if (!err.config?.skipErrorToast) {
      ElMessage.error(message)
    }
    return Promise.reject(err)
  }
)

/** 供需要抑制全局 Toast 的页面调用 */
export function silent<T>(config: AxiosRequestConfig): AxiosRequestConfig {
  return { ...config, skipErrorToast: true }
}

export default http
