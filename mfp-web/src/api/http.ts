import axios from 'axios'
import { ElMessage } from 'element-plus'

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
        return Promise.reject(body)
      }
      ElMessage.error(body.message || `操作失败(${body.code})`)
      return Promise.reject(body)
    }
    return body
  },
  err => {
    ElMessage.error(err.message || '网络异常')
    return Promise.reject(err)
  }
)

export default http
