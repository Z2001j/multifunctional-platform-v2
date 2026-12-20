-- 子流程导航：流程实例关联父子关系（内接子流程挂到触发节点下）
ALTER TABLE wf_process_instance
  ADD COLUMN IF NOT EXISTS parent_instance_id VARCHAR(20),
  ADD COLUMN IF NOT EXISTS root_instance_id   VARCHAR(20),
  ADD COLUMN IF NOT EXISTS trigger_node_key   VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_pi_parent ON wf_process_instance (parent_instance_id);
CREATE INDEX IF NOT EXISTS idx_pi_root ON wf_process_instance (root_instance_id);
