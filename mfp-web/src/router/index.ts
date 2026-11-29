import { createRouter, createWebHashHistory } from 'vue-router'

const routes = [
  { path: '/login', component: () => import('../views/Login.vue') },
  {
    path: '/',
    component: () => import('../layouts/MainLayout.vue'),
    redirect: '/dashboard',
    children: [
      { path: 'dashboard', component: () => import('../views/Dashboard.vue'), meta: { title: '工作台' } },
      { path: 'org/employee', component: () => import('../views/employee/EmployeeList.vue'), meta: { title: '员工管理' } },
      { path: 'org/change-no', component: () => import('../views/employee/ChangeNoManage.vue'), meta: { title: '换工号管理' } },
      { path: 'org/transfer-leave', component: () => import('../views/employee/TransferLeave.vue'), meta: { title: '离职转岗' } },
      { path: 'org/import', component: () => import('../views/employee/ImportExport.vue'), meta: { title: '导入导出' } },
      { path: 'org/department', component: () => import('../views/department/DepartmentView.vue'), meta: { title: '部门管理' } },
      { path: 'wf/definition', component: () => import('../views/wf/DefinitionList.vue'), meta: { title: '流程定义' } },
      { path: 'wf/designer/:id', component: () => import('../views/wf/ProcessDesigner.vue'), meta: { title: '流程设计器' } },
      { path: 'wf/form-designer/:id?', component: () => import('../views/wf/FormDesigner.vue'), meta: { title: '表单设计器' } },
      { path: 'wf/instance', component: () => import('../views/wf/InstanceList.vue'), meta: { title: '流程实例' } },
      { path: 'wf/survey', component: () => import('../views/wf/SurveyList.vue'), meta: { title: '问卷管理' } },
      { path: 'todo', component: () => import('../views/task/MyTasks.vue'), meta: { title: '待办中心' } },
      { path: 'todo/detail/:taskId', component: () => import('../views/task/TaskDetail.vue'), meta: { title: '任务处理' } },
      { path: 'todo/instance/:instanceId', component: () => import('../views/wf/InstanceDetail.vue'), meta: { title: '流程单详情' } },
      { path: 'sys', component: () => import('../views/sys/SystemAdmin.vue'), meta: { title: '系统管理' } },
      { path: 'me', component: () => import('../views/me/Profile.vue'), meta: { title: '个人中心' } },
      { path: 'msg', component: () => import('../views/msg/MessageCenter.vue'), meta: { title: '消息中心' } }
    ]
  }
]

const router = createRouter({ history: createWebHashHistory(), routes })

router.beforeEach(async (to, from, next) => {
  const token = localStorage.getItem('mfp_token')
  if (to.path === '/login') return next()
  if (!token) return next('/login')
  if (localStorage.getItem('mfp_need_change') === '1' && to.path !== '/me') {
    return next('/me')
  }
  next()
})

export default router
