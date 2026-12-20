-- 种子数据用显式 id 插入，但没有推进自增序列：新增部门/岗位时 nextval 从 1 开始，主键冲突报 500。
-- 把序列对齐到当前最大 id。幂等，可在任何环境重复执行。
SELECT setval('org.org_department_id_seq',
               GREATEST((SELECT COALESCE(MAX(id), 0) FROM org.org_department), 1));
SELECT setval('org.org_position_id_seq',
               GREATEST((SELECT COALESCE(MAX(id), 0) FROM org.org_position), 1));
