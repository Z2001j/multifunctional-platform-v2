/**
 * 错误分类与可读文案
 *
 * 职责边界：
 * - http.ts 拦截器负责「一次性全局 Toast + 10003 跳登录」
 * - 本模块负责「把任意异常归一化为页面可展示的 AppError」
 * - 二者不重复弹提示（useAsync 不弹 Toast）
 */
import axios from 'axios'

export type AppErrorKind = 'network' | 'server' | 'business' | 'auth' | 'unknown'

export interface AppError {
  kind: AppErrorKind
  code: number | string | null
  message: string
  raw: unknown
}

/** 面向用户的可读文案（已脱敏，禁止拼接错误码） */
const MESSAGES: Record<AppErrorKind, string> = {
  network: '网络连接失败，请检查网络后重试',
  server: '服务暂时不可用，请稍后重试',
  business: '操作失败，请重试',
  auth: '登录已失效，请重新登录',
  unknown: '操作失败，请重试',
}

function bodyOf(e: unknown): { code?: number | string; message?: string } | null {
  if (!e || typeof e !== 'object') return null
  const cand = e as { body?: unknown; response?: { data?: unknown } }
  if (cand.body && typeof cand.body === 'object') return cand.body as { code?: number | string; message?: string }
  if (cand.response?.data && typeof cand.response.data === 'object') {
    return cand.response.data as { code?: number | string; message?: string }
  }
  return e as { code?: number | string; message?: string }
}

export function toAppError(e: unknown): AppError {
  const body = bodyOf(e)
  const code = body?.code ?? null
  const rawErr = e as { code?: string; response?: { status?: number }; message?: string } | null

  // 认证失效（优先于网络判断，10003 走业务体返回）
  if (code === 10003 || rawErr?.response?.status === 401) {
    return { kind: 'auth', code, message: MESSAGES.auth, raw: e }
  }

  // 网络类：无响应 / 超时
  if (axios.isAxiosError(e) && !e.response) {
    const timeout = rawErr?.code === 'ECONNABORTED'
    return {
      kind: 'network',
      code: rawErr?.code ?? null,
      message: timeout ? '请求超时，请稍后重试' : MESSAGES.network,
      raw: e,
    }
  }

  const status = rawErr?.response?.status
  if (status === 403) {
    return { kind: 'business', code: 403, message: '暂无访问权限，请联系管理员开通', raw: e }
  }
  if (typeof status === 'number' && status >= 500) {
    return { kind: 'server', code: status, message: MESSAGES.server, raw: e }
  }

  // 业务错误码：直接用后端 message，不拼接错误码
  if (code !== null && code !== 0) {
    return {
      kind: 'business',
      code,
      message: body?.message || MESSAGES.business,
      raw: e,
    }
  }

  return { kind: 'unknown', code: null, message: MESSAGES.unknown, raw: e }
}

/** 供 http.ts 使用的错误包装类型（增量新增，不改原有契约） */
export class HttpBusinessError extends Error {
  /** 兼容旧代码直接读取 e.code 的写法 */
  public code: number
  constructor(public body: { code: number; message?: string }) {
    super(body.message || '操作失败')
    this.name = 'HttpBusinessError'
    this.code = body.code
  }
}
