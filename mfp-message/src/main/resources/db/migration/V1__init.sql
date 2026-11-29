-- 消息域（schema: msg）
CREATE TABLE msg_template (
  id         BIGSERIAL PRIMARY KEY,
  code       VARCHAR(64)  NOT NULL UNIQUE,
  name       VARCHAR(64)  NOT NULL,
  channel    VARCHAR(16)  NOT NULL DEFAULT 'INBOX',  -- INBOX / EMAIL(预留)
  content    TEXT         NOT NULL,                  -- 支持 ${变量}
  status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE msg_message (
  id         BIGSERIAL PRIMARY KEY,
  template_code VARCHAR(64),
  title      VARCHAR(200) NOT NULL,
  content    TEXT         NOT NULL,
  biz_type   VARCHAR(32),
  biz_key    VARCHAR(64),
  sender_id  VARCHAR(11),
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE msg_message_receiver (
  id         BIGSERIAL PRIMARY KEY,
  message_id BIGSERIAL    NOT NULL,
  emp_id     VARCHAR(11)  NOT NULL,
  read_flag  BOOLEAN      NOT NULL DEFAULT FALSE,
  read_at    TIMESTAMPTZ
);
CREATE INDEX idx_msg_recv ON msg_message_receiver (emp_id, read_flag);
CREATE UNIQUE INDEX uq_msg_recv ON msg_message_receiver (message_id, emp_id);

CREATE TABLE msg_send_log (
  id          BIGSERIAL PRIMARY KEY,
  template_code VARCHAR(64),
  channel     VARCHAR(16),
  emp_id      VARCHAR(11),
  status      VARCHAR(16) NOT NULL,   -- SENT / FAILED
  retry_count INT         NOT NULL DEFAULT 0,
  error       VARCHAR(500),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE sys_operation_log (
  id         BIGSERIAL PRIMARY KEY,
  module     VARCHAR(32)  NOT NULL,
  action     VARCHAR(64)  NOT NULL,
  biz_key    VARCHAR(64),
  detail     VARCHAR(500),
  emp_id     VARCHAR(11),
  ip         VARCHAR(64),
  success    BOOLEAN      NOT NULL DEFAULT TRUE,
  error_msg  VARCHAR(500),
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_oplog_emp ON sys_operation_log (emp_id, created_at DESC);
CREATE INDEX idx_oplog_module ON sys_operation_log (module, created_at DESC);

-- ─────────────── 种子数据：默认消息模板（FR-WF-08） ───────────────
INSERT INTO msg_template (code, name, channel, content) VALUES
 ('todo_arrive', '待办到达', 'INBOX',
  '您有一条新的待办：${title} · ${nodeName}，请及时处理。'),
 ('approve_result', '审批结果通知', 'INBOX',
  '${message}'),
 ('urge', '催办提醒', 'INBOX',
  '您的待办【${title} · ${nodeName}】被催办，请尽快处理。'),
 ('survey_invite', '问卷邀请', 'INBOX',
  '您有一份问卷【${title}】待填写（截止：${deadline}），请及时完成。');
