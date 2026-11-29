-- 任务顺序索引/转审辅助列（SEQUENCE 依次审批）
ALTER TABLE wf_task ADD COLUMN IF NOT EXISTS target_id VARCHAR(64);
