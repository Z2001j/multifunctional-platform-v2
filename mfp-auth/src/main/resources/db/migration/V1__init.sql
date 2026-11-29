-- 认证授权域（schema: auth）
CREATE TABLE auth_account (
  id            BIGSERIAL PRIMARY KEY,
  emp_id        VARCHAR(11)  NOT NULL UNIQUE,
  login_name    VARCHAR(32)  NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  pwd_changed   BOOLEAN      NOT NULL DEFAULT FALSE,
  status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  fail_count    INT          NOT NULL DEFAULT 0,
  lock_until    TIMESTAMPTZ,
  last_login_at TIMESTAMPTZ,
  last_login_ip VARCHAR(64),
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sys_role (
  id         BIGSERIAL PRIMARY KEY,
  code       VARCHAR(32)  NOT NULL UNIQUE,
  name       VARCHAR(50)  NOT NULL,
  remark     VARCHAR(200),
  status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sys_permission (
  id        BIGINT PRIMARY KEY,
  parent_id BIGINT       NOT NULL DEFAULT 0,
  type      VARCHAR(16)  NOT NULL,   -- MENU / BUTTON / API
  code      VARCHAR(64)  NOT NULL,
  name      VARCHAR(50)  NOT NULL,
  path      VARCHAR(100),
  sort_no   INT          NOT NULL DEFAULT 0,
  status    VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
);

CREATE TABLE sys_role_permission (
  role_id       BIGINT NOT NULL,
  permission_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE sys_user_role (
  emp_id  VARCHAR(11) NOT NULL,
  role_id BIGINT      NOT NULL,
  PRIMARY KEY (emp_id, role_id)
);

CREATE TABLE sys_dict_type (
  id   BIGSERIAL PRIMARY KEY,
  code VARCHAR(32) NOT NULL UNIQUE,
  name VARCHAR(50) NOT NULL
);

CREATE TABLE sys_dict_item (
  id        BIGSERIAL PRIMARY KEY,
  type_code VARCHAR(32) NOT NULL,
  label     VARCHAR(50) NOT NULL,
  value     VARCHAR(50) NOT NULL,
  sort_no   INT         NOT NULL DEFAULT 0,
  status    VARCHAR(16) NOT NULL DEFAULT 'ENABLED'
);

CREATE TABLE sys_login_log (
  id         BIGSERIAL PRIMARY KEY,
  login_name VARCHAR(32),
  emp_id     VARCHAR(11),
  success    BOOLEAN     NOT NULL,
  ip         VARCHAR(64),
  user_agent VARCHAR(200),
  message    VARCHAR(100),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_login_log_emp ON sys_login_log (emp_id, created_at DESC);

-- ─────────────────── 种子数据：角色 ───────────────────
INSERT INTO sys_role (id, code, name, remark) VALUES
 (1, 'SYS_ADMIN',  '系统管理员', '平台全局配置与人员管理'),
 (2, 'HR',         '人事管理员', '员工录入/换号/离职/转岗/导入导出'),
 (3, 'DEPT_ADMIN', '部门管理员', '本部门及下级部门维护'),
 (4, 'WF_ADMIN',   '流程管理员', '流程定义/发布/实例监控/问卷'),
 (5, 'STAFF',      '普通员工',   '待办处理/发起流程/工作台');

-- ─────────────────── 种子数据：菜单树 ───────────────────
INSERT INTO sys_permission (id, parent_id, type, code, name, path, sort_no) VALUES
 (1,  0,  'MENU', 'menu:dashboard',      '工作台',   '/dashboard', 1),
 (10, 0,  'MENU', 'menu:todo',           '待办中心', '/todo',      2),
 (11, 10, 'MENU', 'menu:todo-list',      '待办',     '/todo',      1),
 (12, 10, 'MENU', 'menu:todo-done',      '已办',     '/todo/done', 2),
 (13, 10, 'MENU', 'menu:todo-initiated', '我发起的', '/todo/initiated', 3),
 (14, 10, 'MENU', 'menu:todo-cc',        '抄送我的', '/todo/cc',   4),
 (20, 0,  'MENU', 'menu:org',            '人员管理', '/org',       3),
 (21, 20, 'MENU', 'menu:org-employee',   '员工管理', '/org/employee', 1),
 (22, 20, 'MENU', 'menu:org-change-no',  '换工号管理', '/org/change-no', 2),
 (23, 20, 'MENU', 'menu:org-transfer',   '离职转岗', '/org/transfer-leave', 3),
 (24, 20, 'MENU', 'menu:org-import',     '导入导出', '/org/import', 4),
 (30, 0,  'MENU', 'menu:dept',           '部门管理', '/org/department', 4),
 (40, 0,  'MENU', 'menu:wf',             '流程管理', '/wf',        5),
 (41, 40, 'MENU', 'menu:wf-def',         '流程定义', '/wf/definition', 1),
 (42, 40, 'MENU', 'menu:wf-instance',    '流程实例', '/wf/instance', 2),
 (43, 40, 'MENU', 'menu:wf-survey',      '问卷管理', '/wf/survey', 3),
 (50, 0,  'MENU', 'menu:sys',            '系统管理', '/sys',       6),
 (51, 50, 'MENU', 'menu:sys-role',       '角色权限', '/sys/role',  1),
 (52, 50, 'MENU', 'menu:sys-perm',       '权限管理', '/sys/permission', 2),
 (53, 50, 'MENU', 'menu:sys-group',      '群组管理', '/sys/group', 3),
 (54, 50, 'MENU', 'menu:sys-dict',       '字典管理', '/sys/dict',  4),
 (55, 50, 'MENU', 'menu:sys-template',   '消息模板', '/sys/template', 5),
 (56, 50, 'MENU', 'menu:sys-log',        '操作日志', '/sys/log',   6),
 (60, 0,  'MENU', 'menu:me',             '个人中心', '/me',        7);

-- ─────────────────── 种子数据：按钮权限 ───────────────────
INSERT INTO sys_permission (id, parent_id, type, code, name, sort_no) VALUES
 (2101, 21, 'BUTTON', 'emp:create',          '新增员工', 1),
 (2102, 21, 'BUTTON', 'emp:update',          '编辑员工', 2),
 (2103, 21, 'BUTTON', 'emp:change-no',       '单个换工号', 3),
 (2104, 21, 'BUTTON', 'emp:batch-change-no', '批量换工号', 4),
 (2105, 21, 'BUTTON', 'emp:transfer',        '转岗',   5),
 (2106, 21, 'BUTTON', 'emp:resign',          '离职处理', 6),
 (2107, 21, 'BUTTON', 'emp:import',          '员工导入', 7),
 (2108, 21, 'BUTTON', 'emp:export',          '员工导出', 8),
 (3001, 30, 'BUTTON', 'dept:create',         '新增部门', 1),
 (3002, 30, 'BUTTON', 'dept:update',         '编辑部门', 2),
 (3003, 30, 'BUTTON', 'dept:delete',         '删除部门', 3),
 (3004, 30, 'BUTTON', 'dept:export',         '部门导出', 4),
 (4101, 41, 'BUTTON', 'wf:def:create',       '新建流程', 1),
 (4102, 41, 'BUTTON', 'wf:def:publish',      '发布流程', 2),
 (4103, 41, 'BUTTON', 'wf:def:offline',      '下线流程', 3),
 (4201, 42, 'BUTTON', 'wf:instance:terminate', '撤单', 1),
 (4202, 42, 'BUTTON', 'wf:instance:urge',      '催办', 2),
 (4301, 43, 'BUTTON', 'wf:survey:send',      '发送问卷', 1),
 (4302, 43, 'BUTTON', 'wf:survey:export',    '问卷导出', 2),
 (5101, 51, 'BUTTON', 'sys:role:manage',     '角色管理', 1),
 (5201, 52, 'BUTTON', 'sys:perm:manage',     '权限管理', 1),
 (5301, 53, 'BUTTON', 'sys:group:manage',    '群组管理', 1),
 (5401, 54, 'BUTTON', 'sys:dict:manage',     '字典管理', 1),
 (5501, 55, 'BUTTON', 'sys:template:manage', '模板管理', 1),
 (5601, 56, 'BUTTON', 'sys:log:query',       '日志查询', 1);

-- ─────────────────── 角色-权限绑定 ───────────────────
-- SYS_ADMIN：全部
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 1, id FROM sys_permission;

-- HR：工作台/待办/人员管理/部门管理/个人中心 + 人员与部门按钮
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 2, id FROM sys_permission WHERE id IN (1,10,11,12,13,14,20,21,22,23,24,30,60)
UNION SELECT 2, id FROM sys_permission WHERE id BETWEEN 2101 AND 2108
UNION SELECT 2, id FROM sys_permission WHERE id BETWEEN 3001 AND 3004;

-- DEPT_ADMIN：工作台/待办/部门管理 + 部门按钮
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 3, id FROM sys_permission WHERE id IN (1,10,11,12,13,14,30,60)
UNION SELECT 3, id FROM sys_permission WHERE id BETWEEN 3001 AND 3004;

-- WF_ADMIN：工作台/待办/流程管理/个人中心 + 流程按钮
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 4, id FROM sys_permission WHERE id IN (1,10,11,12,13,14,40,41,42,43,60)
UNION SELECT 4, id FROM sys_permission WHERE id BETWEEN 4101 AND 4103
UNION SELECT 4, id FROM sys_permission WHERE id IN (4201,4202,4301,4302);

-- STAFF：工作台/待办/个人中心
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT 5, id FROM sys_permission WHERE id IN (1,10,11,12,13,14,60);

-- ─────────────────── 种子数据：内置管理员账号 ───────────────────
-- emp_id=10000000001（工号00000001，a00000001），初始密码由应用启动器以 BCrypt 写入：a00000001!
INSERT INTO auth_account (emp_id, login_name, password_hash, pwd_changed, status)
VALUES ('10000000001', 'a00000001', '__INIT__', FALSE, 'ACTIVE');

INSERT INTO sys_user_role (emp_id, role_id) VALUES ('10000000001', 1);

-- ─────────────────── 种子数据：字典 ───────────────────
INSERT INTO sys_dict_type (id, code, name) VALUES
 (1, 'biz_category', '业务分类'),
 (2, 'urgency',      '紧急程度'),
 (3, 'resign_reason', '离职原因');

INSERT INTO sys_dict_item (type_code, label, value, sort_no) VALUES
 ('biz_category', '采购',   'PURCHASE', 1),
 ('biz_category', '行政',   'ADMIN',    2),
 ('biz_category', '人事',   'HR',       3),
 ('biz_category', '手动发起', 'MANUAL',  4),
 ('urgency',      '普通',   'NORMAL',   1),
 ('urgency',      '紧急',   'URGENT',   2),
 ('resign_reason','个人原因', 'PERSONAL', 1),
 ('resign_reason','合同到期', 'CONTRACT', 2),
 ('resign_reason','组织调整', 'ORG',      3);
