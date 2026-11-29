-- 流程域（schema: wf）
CREATE TABLE wf_process_definition (
  id           BIGSERIAL PRIMARY KEY,
  proc_key     VARCHAR(64)  NOT NULL,
  name         VARCHAR(64)  NOT NULL,
  version      INT          NOT NULL DEFAULT 1,
  biz_type     VARCHAR(32)  NOT NULL DEFAULT 'MANUAL',
  content      JSONB        NOT NULL,          -- 定义模型（节点/连线/节点配置）
  status       VARCHAR(16)  NOT NULL,          -- DRAFT/PUBLISHED/OFFLINE
  form_id      BIGINT,
  survey_config JSONB,
  publisher_id VARCHAR(11),
  published_at TIMESTAMPTZ,
  created_by   VARCHAR(11),
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  UNIQUE (proc_key, version)
);

CREATE TABLE wf_form_definition (
  id         BIGSERIAL PRIMARY KEY,
  form_key   VARCHAR(64)  NOT NULL,
  name       VARCHAR(64)  NOT NULL,
  version    INT          NOT NULL DEFAULT 1,
  schema     JSONB        NOT NULL,
  status     VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
  creator_id VARCHAR(11),
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE wf_process_instance (
  id            VARCHAR(20) PRIMARY KEY,     -- PI + 雪花式序号
  definition_id BIGINT      NOT NULL,
  biz_type      VARCHAR(32)  NOT NULL,
  biz_id        VARCHAR(64),
  title         VARCHAR(100) NOT NULL,
  initiator_id  VARCHAR(11)  NOT NULL,
  status        VARCHAR(16)  NOT NULL,        -- RUNNING/COMPLETED/TERMINATED/CANCELLED
  current_node  VARCHAR(64),
  prev_node     VARCHAR(64),
  form_data_id  BIGINT,
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  completed_at  TIMESTAMPTZ
);
CREATE INDEX idx_pi_initiator ON wf_process_instance (initiator_id, status);
CREATE INDEX idx_pi_status ON wf_process_instance (status);

CREATE TABLE wf_task (
  id           VARCHAR(20) PRIMARY KEY,       -- TK + 序号
  instance_id  VARCHAR(20)  NOT NULL,
  node_key     VARCHAR(64)  NOT NULL,
  node_name    VARCHAR(64),
  assignee_id  VARCHAR(11)  NOT NULL,
  status       VARCHAR(16)  NOT NULL,         -- PENDING/AGREED/REJECTED/TRANSFERRED/RECALLED/VOIDED
  buttons      JSONB,                         -- 生成时解析出的可用按钮快照
  deadline     TIMESTAMPTZ,
  urge_count   INT          NOT NULL DEFAULT 0,
  form_data_id BIGINT,
  opinion      VARCHAR(500),
  finished_at  TIMESTAMPTZ,
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_task_assignee ON wf_task (assignee_id, status);
CREATE INDEX idx_task_instance ON wf_task (instance_id);

CREATE TABLE wf_instance_log (
  id          BIGSERIAL PRIMARY KEY,
  instance_id VARCHAR(20)  NOT NULL,
  node_key    VARCHAR(64),
  node_name   VARCHAR(64),
  action      VARCHAR(20)  NOT NULL,           -- CREATE/SUBMIT/AGREE/REJECT/TRANSFER/RECALL/TERMINATE/URGE/SAVE/CC
  operator_id VARCHAR(11),
  target_id   VARCHAR(64),
  opinion     VARCHAR(500),
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_log_instance ON wf_instance_log (instance_id);

CREATE TABLE wf_form_data (
  id         BIGSERIAL PRIMARY KEY,
  form_id    BIGINT,
  instance_id VARCHAR(20),
  task_id    VARCHAR(20),
  data       JSONB        NOT NULL DEFAULT '{}',
  version    INT          NOT NULL DEFAULT 0,
  updated_by VARCHAR(11),
  updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE wf_meta_binding (
  id            BIGSERIAL PRIMARY KEY,
  definition_id BIGINT      NOT NULL,
  form_key      VARCHAR(64)  NOT NULL,
  field_key     VARCHAR(64)  NOT NULL,
  biz_table     VARCHAR(64)  NOT NULL,
  biz_column    VARCHAR(64)  NOT NULL,
  sync_mode     VARCHAR(16)  NOT NULL DEFAULT 'ON_APPROVE',  -- ON_APPROVE / ON_NODE
  status        VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
);

CREATE TABLE wf_meta_sync_log (
  id          BIGSERIAL PRIMARY KEY,
  instance_id VARCHAR(20) NOT NULL,
  binding_id  BIGINT,
  status      VARCHAR(16) NOT NULL,             -- SENT / SYNC_OK / SYNC_FAIL
  retry_count INT         NOT NULL DEFAULT 0,
  payload     JSONB,
  error       VARCHAR(500),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE wf_survey_target (
  id          BIGSERIAL PRIMARY KEY,
  instance_id VARCHAR(20) NOT NULL,
  emp_id      VARCHAR(11) NOT NULL,
  status      VARCHAR(16) NOT NULL DEFAULT 'PENDING',  -- PENDING/SUBMITTED
  submitted_at TIMESTAMPTZ,
  UNIQUE (instance_id, emp_id)
);

-- ─────────────── 种子数据：采购申请表单模板 ───────────────
INSERT INTO wf_form_definition (form_key, name, version, schema, status, creator_id) VALUES
 ('f_purchase', '采购申请表单', 1,
  '{"fields":[{"key":"title","label":"申请标题","type":"TEXT","required":true,"placeholder":"请输入申请标题"},'
  || '{"key":"amount","label":"申请金额","type":"AMOUNT","required":true,"min":0},'
  || '{"key":"reason","label":"申请理由","type":"TEXTAREA","required":true},'
  || '{"key":"expectUser","label":"期望交付人","type":"USER","required":false},'
  || '{"key":"attachments","label":"采购清单","type":"ATTACHMENT","required":false}]}',
  'PUBLISHED', '10000000001');

-- ─────────────── 种子数据：采购申请流程（已发布 v1，演示可用） ───────────────
-- start → 部门经理审批 → [金额>5000? 财务审批] → end
INSERT INTO wf_process_definition (proc_key, name, version, biz_type, content, status, form_id, publisher_id, published_at, created_by) VALUES
 ('purchase_apply', '采购申请', 1, 'MANUAL',
  '{"nodes":['
  || '{"key":"start","type":"START","name":"发起"},'
  || '{"key":"approve1","type":"APPROVAL","name":"部门经理审批","formKey":"f_purchase",'
  || '"assignee":{"type":"ROLE","value":"SYS_ADMIN","policy":"ANY"},'
  || '"buttons":["AGREE","REJECT","SAVE"],'
  || '"todo":true,"message":{"template":"todo_arrive","channels":["INBOX"]},'
  || '"fieldPerm":{"amount":{"view":"related","edit":"related"}},'
  || '"timeoutHours":48},'
  || '{"key":"gateway1","type":"EXCLUSIVE_GATEWAY","name":"金额判断"},'
  || '{"key":"approve2","type":"APPROVAL","name":"财务审批","formKey":"f_purchase",'
  || '"assignee":{"type":"ROLE","value":"WF_ADMIN","policy":"ANY"},'
  || '"buttons":["AGREE","REJECT","URGE"],'
  || '"todo":true,"message":{"template":"todo_arrive","channels":["INBOX"]},'
  || '"fieldPerm":{"amount":{"view":"related","edit":"related"}},'
  || '"timeoutHours":72},'
  || '{"key":"end","type":"END","name":"结束"}'
  || '],"flows":['
  || '{"from":"start","to":"approve1"},'
  || '{"from":"approve1","to":"gateway1"},'
  || '{"from":"gateway1","to":"approve2","condition":"amount > 5000"},'
  || '{"from":"gateway1","to":"end"}'
  || ']}',
  'PUBLISHED', 1, '10000000001', now(), '10000000001');
