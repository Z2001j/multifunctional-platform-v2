-- 新增「表单管理」菜单（流程管理下）及按钮权限，并授予 SYS_ADMIN / WF_ADMIN
INSERT INTO sys_permission (id, parent_id, type, code, name, path, sort_no) VALUES
 (44,   40,   'MENU',   'menu:wf-form',    '表单管理', '/wf/forms', 4),
 (4401, 44,   'BUTTON', 'wf:form:manage',  '表单管理', NULL,        1);

INSERT INTO sys_role_permission (role_id, permission_id) VALUES
 (1, 44), (1, 4401),
 (4, 44), (4, 4401);
