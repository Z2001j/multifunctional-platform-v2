-- 文件分片上传（wf_file）与流程附件（wf_process_attachment）
-- 仅新增表，不改动任何已有表的列。

CREATE TABLE wf_file (
  id           BIGSERIAL PRIMARY KEY,
  file_name    VARCHAR(255) NOT NULL,              -- 原始文件名
  file_type    VARCHAR(128),                       -- 扩展名 / mime
  file_size    BIGINT       NOT NULL DEFAULT 0,    -- 文件总字节数
  storage_path VARCHAR(512),                       -- 合并后落盘路径
  chunk_total  INT          NOT NULL DEFAULT 0,    -- 分片总数
  chunk_size   BIGINT       NOT NULL DEFAULT 0,    -- 单片大小（字节）
  status       VARCHAR(16)  NOT NULL DEFAULT 'UPLOADING',  -- UPLOADING/MERGED
  uploader_id  VARCHAR(32),
  created_at   TIMESTAMP    NOT NULL DEFAULT now(),
  merged_at    TIMESTAMP
);
CREATE INDEX idx_file_uploader ON wf_file (uploader_id);

CREATE TABLE wf_process_attachment (
  id          BIGSERIAL PRIMARY KEY,
  instance_id VARCHAR(20)  NOT NULL,               -- 流程单号
  node_key    VARCHAR(64),                         -- 提交节点 key
  field_key   VARCHAR(128),                        -- 表单字段 key（ATTACHMENT 型）
  file_id     BIGINT       NOT NULL,               -- → wf_file.id
  uploader_id VARCHAR(32),
  uploaded_at TIMESTAMP    NOT NULL DEFAULT now()
);
CREATE INDEX idx_attach_instance ON wf_process_attachment (instance_id);
CREATE INDEX idx_attach_file ON wf_process_attachment (file_id);
