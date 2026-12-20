import { ElMessage } from 'element-plus'

/**
 * 带登录态下载文件。
 * 后端约定业务失败也返回 HTTP 200 + JSON（{code,message}），不能直接当 blob 保存，
 * 否则用户会得到一个以文件名命名的 JSON 垃圾文件。遇到 JSON 响应按错误提示处理。
 */
export async function downloadWithToken(url: string, fileName: string): Promise<void> {
  const token = localStorage.getItem('mfp_token') || ''
  let resp: Response
  try {
    resp = await fetch(url, { headers: token ? { Authorization: token } : {} })
  } catch {
    ElMessage.error('网络异常，文件下载失败')
    return
  }
  const contentType = resp.headers.get('content-type') || ''
  if (!resp.ok || contentType.includes('application/json')) {
    let message = '文件下载失败'
    try {
      const body = await resp.json()
      message = body?.message || message
    } catch {
      // 错误体不是 JSON（如网关 502 的 HTML），保留默认文案
    }
    ElMessage.error(message)
    return
  }
  const blob = await resp.blob()
  const objUrl = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = objUrl
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(objUrl)
}
