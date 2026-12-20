import http from './http'

// ── 认证 ──
export const login = (d: any) => http.post('/api/web/auth/login', d)
export const logout = () => http.post('/api/web/auth/logout')
export const me = () => http.get('/api/web/auth/me')
export const changePwd = (d: any) => http.put('/api/web/auth/password', d)

// ── 员工 ──
export const empPage = (p: any) => http.get('/api/web/org/employees', { params: p })
export const empCreate = (d: any) => http.post('/api/web/org/employees', d)
export const empDetail = (id: string) => http.get(`/api/web/org/employees/${id}`)
export const empUpdate = (id: string, d: any) => http.put(`/api/web/org/employees/${id}`, d)
export const empChangeName = (id: string, d: any) => http.put(`/api/web/org/employees/${id}/name`, d)
export const empChangeNo = (id: string, d: any) => http.post(`/api/web/org/employees/${id}/change-no`, d)
export const empTransfer = (id: string, d: any) => http.post(`/api/web/org/employees/${id}/transfer`, d)
export const empResign = (id: string, d: any) => http.post(`/api/web/org/employees/${id}/resign`, d)
export const empResignCancel = (id: string) => http.post(`/api/web/org/employees/${id}/resign-cancel`)
/** 离职前预检：未办结待办数（不执行任何变更） */
export const empTodoCount = (id: string) => http.get(`/api/web/org/employees/${id}/todo-count`)
export const empNoHistory = (id: string) => http.get(`/api/web/org/employees/${id}/no-history`)
export const empTransferHistory = (id: string) => http.get(`/api/web/org/employees/${id}/transfer-history`)
export const empSearch = (keyword: string, limit = 20) =>
  http.get('/api/web/org/users/search', { params: { keyword, limit } })
/** 批量取姓名（平台人员 ID → 姓名），页面把 ID 显示成姓名用 */
export const empNames = (ids: string[]) =>
  http.get(`/api/web/org/users/names?empIds=${ids.map(encodeURIComponent).join(',')}`)

// ── 批量/导入 ──
export const batchValidateChangeNo = (fd: FormData) =>
  http.post('/api/web/org/change-no/batch-validate', fd, { headers: { 'Content-Type': 'multipart/form-data' } })
export const batchExecuteChangeNo = (batchNo: string) =>
  http.post(`/api/web/org/change-no/batch-execute?batchNo=${batchNo}`)
export const importValidate = (fd: FormData) =>
  http.post('/api/web/org/import/validate', fd, { headers: { 'Content-Type': 'multipart/form-data' } })
export const importExecute = (batchNo: string) =>
  http.post(`/api/web/org/import/execute?batchNo=${batchNo}`)
export const importTasks = (bizType?: string) =>
  http.get('/api/web/org/import-tasks', { params: { bizType } })
export const importTemplateUrl = (bizType: string) => `/api/web/org/import-template?bizType=${bizType}`
/** 换工号管理：全公司换号记录（最新在前，已带员工/操作人姓名） */
export const changeNoRecords = (p: any) => http.get('/api/web/org/change-no/records', { params: p })
/** 离职转岗：全公司转岗记录（已带姓名、部门、岗位名称） */
export const transferRecords = (p: any) => http.get('/api/web/org/transfer/records', { params: p })

// ── 部门/岗位/群组 ──
export const deptTree = () => http.get('/api/web/org/departments/tree')
export const deptCreate = (d: any) => http.post('/api/web/org/departments', d)
export const deptUpdate = (id: any, d: any) => http.put(`/api/web/org/departments/${id}`, d)
export const deptDelete = (id: any) => http.delete(`/api/web/org/departments/${id}`)
export const deptHierarchy = (id: any, depth?: number) =>
  http.get(`/api/web/org/departments/${id}/hierarchy`, { params: { depth } })
export const deptManagers = (id: any) => http.get(`/api/web/org/departments/${id}/managers`)
export const deptMembers = (id: any, includeChildren: boolean) =>
  http.get(`/api/web/org/departments/${id}/members`, { params: { includeChildren } })
export const positions = () => http.get('/api/web/org/positions')
export const groupList = () => http.get('/api/web/org/groups')
export const groupMembers = (id: any) => http.get(`/api/web/org/groups/${id}/members`)
export const groupSave = (group: any, empIds: string[]) => http.post('/api/web/org/groups', { group, empIds })
export const groupUpdate = (id: any, group: any, empIds: string[]) =>
  http.put(`/api/web/org/groups/${id}`, { group, empIds })
export const groupResolve = (id: any) => http.get(`/api/web/org/groups/${id}/resolve`)

// ── 流程定义 ──
export const defPage = (p: any) => http.get('/api/web/wf/definitions', { params: p })
export const defDetail = (id: any) => http.get(`/api/web/wf/definitions/${id}`)
export const defCreate = (d: any) => http.post('/api/web/wf/definitions', d)
export const defSave = (id: any, d: any) => http.put(`/api/web/wf/definitions/${id}`, d)
export const defPublish = (id: any) => http.post(`/api/web/wf/definitions/${id}/publish`)
export const defOffline = (id: any) => http.post(`/api/web/wf/definitions/${id}/offline`)
export const defVersions = (id: any) => http.get(`/api/web/wf/definitions/${id}/versions`)
export const defCopy = (id: any) => http.post(`/api/web/wf/definitions/${id}/copy`)
export const defValidate = (content: string) => http.post('/api/web/wf/definitions/validate', { content })
export const defBindings = (id: any) => http.get(`/api/web/wf/definitions/${id}/bindings`)
export const defSaveBindings = (id: any, list: any) => http.put(`/api/web/wf/definitions/${id}/bindings`, list)
export const defBindForm = (id: any, formId: any) => http.put(`/api/web/wf/definitions/${id}/form`, { formId })

// ── 表单模板 ──
export const formList = () => http.get('/api/web/wf/forms')
export const formOverview = () => http.get('/api/web/wf/forms/overview')
export const formVersions = (formKey: string) => http.get('/api/web/wf/forms/versions', { params: { formKey } })
export const formDetail = (id: any) => http.get(`/api/web/wf/forms/${id}`)
export const formCreate = (d: any) => http.post('/api/web/wf/forms', d)
export const formSave = (id: any, d: any) => http.put(`/api/web/wf/forms/${id}`, d)
export const formPublish = (id: any) => http.post(`/api/web/wf/forms/${id}/publish`)
export const formCopy = (id: any) => http.post(`/api/web/wf/forms/${id}/copy`)
export const formDelete = (id: any) => http.delete(`/api/web/wf/forms/${id}`)
export const formDeleteGroup = (formKey: string) => http.delete('/api/web/wf/forms', { params: { formKey } })

// ── 实例/任务 ──
export const startInstance = (d: any) => http.post('/api/web/wf/instances', d)
export const instanceAll = (p: any) => http.get('/api/web/wf/instances/all', { params: p })
/** 我发起的（服务端按当前登录人过滤；不要用 instanceAll 代替，那是管理员的全部实例） */
export const instanceInitiated = (p: any) => http.get('/api/web/wf/instances/initiated', { params: p })
export const instanceDetail = (id: string) => http.get(`/api/web/wf/instances/${id}`)
export const instanceTerminate = (id: string, reason: string) =>
  http.post(`/api/web/wf/instances/${id}/terminate`, { reason })
export const instanceUrge = (id: string) => http.post(`/api/web/wf/instances/${id}/urge`)
export const instanceRecall = (id: string) => http.post(`/api/web/wf/instances/${id}/recall`)
export const todoPage = (p: any) => http.get('/api/web/wf/tasks/todo', { params: p })
export const donePage = (p: any) => http.get('/api/web/wf/tasks/done', { params: p })
export const ccPage = (p: any) => http.get('/api/web/wf/tasks/cc', { params: p })
export const taskDetail = (id: string) => http.get(`/api/web/wf/tasks/${id}`)
export const taskComplete = (id: string, d: any) => http.post(`/api/web/wf/tasks/${id}/complete`, d)
export const taskSaveDraft = (id: string, d: any) => http.post(`/api/web/wf/tasks/${id}/save`, d)

// ── 文件分片上传 ──
export const fileUploadInit = (d: { fileName: string; fileSize: number; chunkTotal: number; chunkSize: number }) =>
  http.post('/api/web/wf/files/upload/init', d)
export const fileUploadChunk = (fd: FormData) =>
  http.post('/api/web/wf/files/upload/chunk', fd, { headers: { 'Content-Type': 'multipart/form-data' }, timeout: 120000 })
export const fileUploadMerge = (uploadId: string) =>
  http.post('/api/web/wf/files/upload/merge', { uploadId })
export const fileMeta = (fileId: string | number) => http.get(`/api/web/wf/files/${fileId}`)
/** ignoreError：从表单移除已提交流程的附件时后端会拒绝删除（流程留痕），此时静默即可 */
export const fileDelete = (fileId: string | number, ignoreError = false) =>
  http.delete(`/api/web/wf/files/${fileId}`, ignoreError ? { skipErrorToast: true } : undefined)
export const fileDownloadUrl = (fileId: string | number) => `/api/web/wf/files/${fileId}/download`

// ── 问卷 ──
export const surveySend = (d: any) => http.post('/api/web/wf/surveys/send', d)
export const surveyList = (p: any) => http.get('/api/web/wf/surveys', { params: p })
export const surveyStats = (id: string) => http.get(`/api/web/wf/surveys/${id}/statistics`)
export const surveySubmit = (taskId: string, d: any) =>
  http.post(`/api/web/wf/tasks/${taskId}/survey-submit`, d)

// ── 门户 ──
export const portalComponents = () => http.get('/api/web/portal/components')
export const portalLayout = (slot = 'DEFAULT') => http.get('/api/web/portal/layout', { params: { slot } })
export const portalSaveLayout = (d: any) => http.put('/api/web/portal/layout', d)
export const portalTemplates = (scope?: string) => http.get('/api/web/portal/templates', { params: { scope } })
export const portalApplyTemplate = (d: any) => http.post('/api/web/portal/layout/apply-template', d)
export const widgetData = (code: string) => http.get('/api/web/portal/widget-data', { params: { code } })

// ── 消息 ──
export const msgList = (p: any) => http.get('/api/web/msg/messages', { params: p })
export const msgUnread = () => http.get('/api/web/msg/unread-count')
export const msgRead = (id: any) => http.put(`/api/web/msg/${id}/read`)
export const msgReadAll = () => http.put('/api/web/msg/read-all')

// ── 系统管理 ──
export const roleList = () => http.get('/api/web/sys/roles')
export const roleSave = (d: any) => http.post('/api/web/sys/roles', d)
export const roleUpdate = (id: any, d: any) => http.put(`/api/web/sys/roles/${id}`, d)
export const roleDelete = (id: any) => http.delete(`/api/web/sys/roles/${id}`)
export const rolePerms = (id: any) => http.get(`/api/web/sys/roles/${id}/permissions`)
export const roleBindPerms = (id: any, permIds: any) => http.post(`/api/web/sys/roles/${id}/permissions`, { permIds })
export const roleUsers = (id: any) => http.get(`/api/web/sys/roles/${id}/users`)
export const roleBindUsers = (id: any, empIds: any) => http.post(`/api/web/sys/roles/${id}/users`, { empIds })
export const permList = () => http.get('/api/web/sys/permissions')
export const permSave = (d: any) => http.post('/api/web/sys/permissions', d)
export const permUpdate = (id: any, d: any) => http.put(`/api/web/sys/permissions/${id}`, d)
export const permDelete = (id: any) => http.delete(`/api/web/sys/permissions/${id}`)
export const dictTypes = () => http.get('/api/web/sys/dicts')
export const dictItems = (code: string) => http.get(`/api/web/sys/dicts/${code}/items`)
export const dictSaveItems = (code: string, items: any) => http.put(`/api/web/sys/dicts/${code}/items`, items)
export const tplList = () => http.get('/api/web/msg/templates')
export const tplSave = (d: any) => http.post('/api/web/msg/templates', d)
export const opLogs = (p: any) => http.get('/api/web/msg/operation-logs', { params: p })
export const loginLogs = (p: any) => http.get('/api/web/sys/login-logs', { params: p })
