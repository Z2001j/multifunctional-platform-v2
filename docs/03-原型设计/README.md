# 页面原型设计

> 全部页面的静态 HTML 原型。**浏览器直接打开** [prototype/index.html](./prototype/index.html) 或任一页面文件即可，无需构建、无 JavaScript 依赖。

## 1. 原型说明

- 本原型为**中保真静态原型**：还原页面布局、信息结构、控件形态与关键状态，不实现真实交互。
- **多状态展示**：一个页面文件内按「状态/场景」纵向堆叠展示（如对话框打开态、向导各步骤），每个状态上方有黄色说明条（`.proto-note`）标注触发条件与交互要点。
- 无任何 JavaScript：所有"打开后的状态"直接平铺展示，评审时从上往下看。
- 视觉令牌（颜色/字号/间距）与 [UX 交互设计规范](../04-UX交互设计/UX交互设计规范.md) 保持一致。

## 2. 页面清单与交互要点（共 15 个原型文件 · 48 个编号页面 · 71 个交互状态）

### 2.1 通用

| 文件 | 页面 | 交互要点 |
|---|---|---|
| login.html | 1 登录页 | 短工号+密码；记住我；错误提示（账号不存在/密码错误/锁定）；首次登录强制改密态 |
| login.html | 2 强制改密页 | 初始密码为 短工号+`!`；新密码强度校验；改密后进入工作台 |
| dashboard.html | 3 工作台·查看态 | 组件栅格布局；待办/快捷入口/公告/常用流程/通讯录/申请统计组件 |
| dashboard.html | 4 工作台·编辑态 | 顶部进入编辑模式；组件拖拽/缩放/删除；保存/取消/恢复默认 |
| dashboard.html | 5 默认模板选择 | 按功能/按角色/按岗位三套模板卡片，一键应用 |

### 2.2 人员管理

| 文件 | 页面 | 交互要点 |
|---|---|---|
| employee-list.html | 6 员工列表 | 搜索区（关键字/部门树/状态）；长工号主展示+姓名(短工号)副展示；工具栏：新增/导入导出/换号；行操作 |
| employee-list.html | 7 新增员工抽屉 | 基本信息+部门岗位分区；姓名必填；提交后展示生成的工号体系结果 |
| employee-list.html | 8 员工详情抽屉 | 档案+换号历史+转岗历史 Tab；操作：编辑/换工号/转岗/离职 |
| employee-list.html | 9 员工编辑抽屉 | 可编辑字段置灰规则；姓名修改二次确认提示 |
| employee-change-no.html | 10 换工号记录列表 | 换号历史：旧/新工号、原因、操作人、批次号；不可删除 |
| employee-change-no.html | 11 单个换工号对话框 | 当前号→新号；系统自动预览新长/短工号；红色不可逆提示；需填写原因 |
| employee-change-no.html | 12 批量换工号·上传 | 模板下载；Excel 上传区 |
| employee-change-no.html | 13 批量换工号·校验报告 | 逐行 ok/失败原因；失败行标红；可导出报告 |
| employee-change-no.html | 14 批量换工号·预览确认 | 仅展示可执行行；确认执行 |
| employee-change-no.html | 15 批量换工号·执行结果 | 成功 N/失败 M 汇总；每条生成换号记录 |
| employee-transfer-leave.html | 16 离职转岗列表 | 近期转岗/离职记录；离职员工有未办结流程的提醒标记 |
| employee-transfer-leave.html | 17 转岗对话框 | 原部门/岗位 → 新部门/岗位（部门树选择器+岗位下拉）；生效日期 |
| employee-transfer-leave.html | 18 离职处理对话框 | 离职日期/原因；未办结流程提醒（转交/终止选择）；二次确认文案 |
| employee-import.html | 19 导入导出页 | 模板下载卡片；上传→校验报告→预览→执行结果（员工导入与批量换号共用向导模式） |
| employee-import.html | 20 任务记录列表 | 异步任务：状态/进度/成功失败数/失败报告下载 |

### 2.3 部门管理

| 文件 | 页面 | 交互要点 |
|---|---|---|
| department.html | 21 部门结构（树+详情） | 左树右详情；树节点层级≤8；新增子部门/停用/删除（有成员禁删）；负责人展示 |
| department.html | 22 新增/编辑部门对话框 | 名称必填；上级部门；层级校验失败提示（第9层被阻断） |
| department.html | 23 部门成员 Tab | 含子部门开关；成员列表（长工号展示） |
| department.html | 24 层级查询 Tab | 完整上级路径面包屑+指定深度子树 |
| department.html | 25 管理层查询 Tab | 负责人链条（本部门→顶级）时间线 |
| department.html | 26 导出 | 部门树/成员导出入口 |

### 2.4 流程管理

| 文件 | 页面 | 交互要点 |
|---|---|---|
| process-list.html | 27 流程定义列表 | 状态标签（草稿/已发布/已下线）；版本号；操作：设计/复制/发布/下线/版本历史 |
| process-list.html | 28 版本历史对话框 | 各版本状态与发布人；查看画布快照 |
| process-list.html | 29 发布/下线确认 | 发布前校验结果清单（必须全部通过）；下线影响提示（在途实例继续） |
| process-designer.html | 30 流程设计器 | 左节点库-中画布-右属性面板；节点类型图例；条件连线；保存/校验/发布 |
| process-designer.html | 31 节点属性面板 | Tab：处理人（5 类+策略）/ 表单 / 按钮（8 种+显隐规则）/ 消息待办（模板+渠道）/ 字段权限（view/edit 规则） |
| process-designer.html | 32 表单设计器 | 控件库/画布/属性面板；13 种控件；字段 key 与必填 |
| process-designer.html | 33 元数据绑定 | 表单字段↔业务表字段映射行；同步时机选择 |
| process-instance.html | 34 流程实例列表 | 管理员视角全量实例；状态筛选；操作：详情/催办/撤单 |
| process-instance.html | 35 实例详情 | 表单数据（字段级权限：无权字段整行隐藏的对照说明）；流转轨迹时间线；可用按钮随状态 |

### 2.5 待办中心与问卷

| 文件 | 页面 | 交互要点 |
|---|---|---|
| my-tasks.html | 36 待办/已办/我发起的/抄送（Tab） | 待办含时限/催办次数；我发起的支持撤回/撤单/催办；撤回按钮置灰示例 |
| my-tasks.html | 37 审批处理页 | 表单渲染（部分字段对无权者隐藏）、处理意见、按钮区（同意/驳回/转审/保存）、轨迹 |
| survey.html | 38 问卷列表与发送向导 | 选择表单模板→选择人群（人员/部门/角色/群组）→截止时间/匿名→发送 |
| survey.html | 39 问卷填写页 + 统计 | 填写表单态；提交率与字段统计视图 |
| message-center.html | 40 消息中心 | 未读/已读筛选；全部已读；待办消息直达处理页；铃铛角标联动说明 |

### 2.6 系统管理与个人中心

| 文件 | 页面 | 交互要点 |
|---|---|---|
| system-admin.html | 41 角色管理 | 角色列表+分配用户+绑定权限（权限树勾选） |
| system-admin.html | 42 权限管理 | 菜单/按钮/接口三级树维护 |
| system-admin.html | 43 群组管理 | 手动/规则圈选两类群组；成员管理 |
| system-admin.html | 44 字典管理 | 字典类型+字典项 |
| system-admin.html | 45 消息模板管理 | 模板编码/渠道/内容（${变量}高亮）/启停 |
| system-admin.html | 46 操作日志 | 换号/离职/发布等敏感操作留痕查询 |
| profile.html | 47 个人中心 | 长/短工号、部门岗位展示；手机邮箱本人可改 |
| profile.html | 48 修改密码 | 旧密码+新密码强度校验 |

## 3. 原型实现约定（供后续开发对照）

| 约定 | 说明 |
|---|---|
| 无 JavaScript | 纯静态 HTML+CSS；交互态平铺堆叠 |
| `.proto-note` | 黄色说明条：标注该状态的触发条件与交互规则 |
| 侧边栏 | 按当前页面所属模块渲染，当前项高亮；其他模块可简化 |
| 示例数据 | 统一使用：张三 `zhang san 00000001`、李四 `li si 00000002`、王五 `wang wu 00000003`、赵六 `z00000004` 等（短工号 = 姓首字母 + 唯一工号，天然不冲突） |
| 组件风格 | 仿 Element Plus：主色 `#2563EB`、卡片白底圆角、表格斑马纹 hover |

### CSS 类速查（style.css）

`.app/.sidebar/.menu-item/.topbar/.page/.breadcrumb` 布局骨架 ｜ `.card` 卡片 ｜ `.btn(-primary/success/danger/warning/plain/text/sm)` 按钮 ｜ `.tag(--success/warning/danger/info/primary)` 状态标签 ｜ `.table` 表格 ｜ `.search-bar/.form-item/.input/.select` 表单 ｜ `.toolbar/.pagination` 列表件 ｜ `.tabs/.tab` 选项卡 ｜ `.steps/.step` 向导步骤 ｜ `.timeline/.tl-item` 审批轨迹 ｜ `.tree` 树 ｜ `.demo-overlay/.dialog/.drawer-mock` 对话框与抽屉态 ｜ `.canvas/.wf-node(.start/approval/gateway/end)/.edge-note` 流程画布 ｜ `.grid-demo/.widget` 工作台栅格 ｜ `.empty-state` 空态 ｜ `.proto-note` 说明条 ｜ `.badge` 角标
