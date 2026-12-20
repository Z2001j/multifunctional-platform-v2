-- 种子数据用显式 id 插入，但没有推进自增序列：新增角色/字典类型时 nextval 从 1 开始，主键冲突报 500。
-- 把序列对齐到当前最大 id。幂等，可在任何环境重复执行。
SELECT setval('auth.sys_role_id_seq',
               GREATEST((SELECT COALESCE(MAX(id), 0) FROM auth.sys_role), 1));
SELECT setval('auth.sys_dict_type_id_seq',
               GREATEST((SELECT COALESCE(MAX(id), 0) FROM auth.sys_dict_type), 1));
