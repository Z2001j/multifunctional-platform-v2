-- 实例发起时快照表单版本：流程定义升级表单绑定后，在途实例仍按发起时的表单版本展示与校验
ALTER TABLE wf_process_instance ADD COLUMN IF NOT EXISTS form_id BIGINT;
