/**
 * 导航工具：流程单详情统一在新标签页打开（独立页面，左侧为流程节点导航）。
 * 应用使用 hash 路由，URL 形如 {origin}{pathname}#/instance/{id}。
 */
export function openInstancePage(instanceId: string) {
  if (!instanceId) return
  const url = `${window.location.origin}${window.location.pathname}#/instance/${encodeURIComponent(instanceId)}`
  window.open(url, '_blank')
}
