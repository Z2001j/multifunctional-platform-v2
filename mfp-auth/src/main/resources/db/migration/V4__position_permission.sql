-- 岗位新增/修改接口此前没有权限校验（任何登录用户都能调用）。
-- 补「岗位维护」按钮权限，挂在部门管理下；授予 SYS_ADMIN / HR / DEPT_ADMIN（与部门维护同范围）。
INSERT INTO sys_permission (id, parent_id, type, code, name, path, sort_no) VALUES
 (3101, 30, 'BUTTON', 'org:position:manage', '岗位维护', NULL, 5);

INSERT INTO sys_role_permission (role_id, permission_id) VALUES
 (1, 3101),
 (2, 3101),
 (3, 3101);
