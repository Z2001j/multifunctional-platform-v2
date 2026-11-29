-- 组织域（schema: org）
CREATE TABLE emp_employee (
  id            VARCHAR(11)  PRIMARY KEY,        -- 平台人员ID: 1位类型码+10位序列，终身不变
  emp_no        BIGINT       NOT NULL UNIQUE,    -- 当前工号（数值，展示%08d）
  long_no       VARCHAR(64)  NOT NULL,
  short_no      VARCHAR(32)  NOT NULL UNIQUE,
  name          VARCHAR(20)  NOT NULL,
  name_pinyin   VARCHAR(100) NOT NULL,
  birth_date    DATE,
  address       VARCHAR(100),
  phone         VARCHAR(11)  UNIQUE,
  email         VARCHAR(64)  UNIQUE,
  dept_id       BIGINT,
  position_id   BIGINT,
  status        VARCHAR(16)  NOT NULL,           -- WAIT_ASSIGN/ACTIVE/RESIGNED
  hire_date     DATE,
  leave_date    DATE,
  leave_reason  VARCHAR(200),
  type_code     VARCHAR(2)   NOT NULL DEFAULT '1',
  version       INT          NOT NULL DEFAULT 0,
  created_by    VARCHAR(11),
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_by    VARCHAR(11),
  updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
  deleted       BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_emp_dept ON emp_employee (dept_id, status);
CREATE INDEX idx_emp_name_py ON emp_employee (name_pinyin);

CREATE TABLE emp_no_history (
  id            BIGSERIAL PRIMARY KEY,
  emp_id        VARCHAR(11)  NOT NULL,
  old_emp_no    BIGINT       NOT NULL,
  new_emp_no    BIGINT       NOT NULL,
  old_long_no   VARCHAR(64),
  new_long_no   VARCHAR(64),
  old_short_no  VARCHAR(32),
  new_short_no  VARCHAR(32),
  reason        VARCHAR(200) NOT NULL,
  operator_id   VARCHAR(11)  NOT NULL,
  batch_no      VARCHAR(32),
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_enh_emp ON emp_no_history (emp_id);

CREATE TABLE emp_transfer_log (
  id              BIGSERIAL PRIMARY KEY,
  emp_id          VARCHAR(11)  NOT NULL,
  old_dept_id     BIGINT,
  new_dept_id     BIGINT,
  old_position_id BIGINT,
  new_position_id BIGINT,
  effective_date  DATE,
  operator_id     VARCHAR(11)  NOT NULL,
  created_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_tl_emp ON emp_transfer_log (emp_id);

CREATE TABLE org_department (
  id         BIGSERIAL PRIMARY KEY,
  parent_id  BIGINT       NOT NULL DEFAULT 0,
  name       VARCHAR(50)  NOT NULL,
  code       VARCHAR(32)  UNIQUE,
  path       VARCHAR(200) NOT NULL,             -- /1/2/5/
  level      INT          NOT NULL,             -- 1~8
  manager_id VARCHAR(11),
  sort_no    INT          NOT NULL DEFAULT 0,
  status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
  remark     VARCHAR(200),
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_dept_path ON org_department (path);

CREATE TABLE org_position (
  id      BIGSERIAL PRIMARY KEY,
  name    VARCHAR(50)  NOT NULL,
  code    VARCHAR(32)  UNIQUE,
  status  VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
  remark  VARCHAR(200)
);

CREATE TABLE org_group (
  id         BIGSERIAL PRIMARY KEY,
  name       VARCHAR(50)  NOT NULL,
  code       VARCHAR(32)  UNIQUE,
  type       VARCHAR(16)  NOT NULL,             -- MANUAL / RULE
  rule_expr  JSONB,                             -- RULE型圈选条件 {"deptId":3,"positionId":2,"includeChildren":true}
  owner_id   VARCHAR(11),
  status     VARCHAR(16)  NOT NULL DEFAULT 'ENABLED',
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE org_group_member (
  group_id BIGINT      NOT NULL,
  emp_id   VARCHAR(11) NOT NULL,
  PRIMARY KEY (group_id, emp_id)
);

CREATE TABLE emp_import_log (
  id         BIGSERIAL PRIMARY KEY,
  batch_no   VARCHAR(32)  NOT NULL UNIQUE,
  biz_type   VARCHAR(32)  NOT NULL,            -- IMPORT_EMP / BATCH_CHANGE_NO / EXPORT_EMP
  total      INT          NOT NULL DEFAULT 0,
  success    INT          NOT NULL DEFAULT 0,
  fail       INT          NOT NULL DEFAULT 0,
  status     VARCHAR(16)  NOT NULL,            -- VALIDATED / EXECUTED / FAILED / EXECUTING
  payload    JSONB,                             -- 校验通过的行数据（执行时读取）
  errors     JSONB,                             -- 校验失败行
  operator_id VARCHAR(11) NOT NULL,
  created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- 全局序列：工号（一个一个递增，永不复用）与平台人员ID
CREATE SEQUENCE IF NOT EXISTS org.seq_emp_no START 1;
CREATE SEQUENCE IF NOT EXISTS org.seq_person_id START 1;

-- ─────────────── 种子数据：部门（≤8层） ───────────────
INSERT INTO org_department (id, parent_id, name, code, path, level, sort_no) VALUES
 (1, 0, '总公司',     'D0001',  '/1/',       1, 1),
 (2, 1, '技术部',     'D0002',  '/1/2/',     2, 1),
 (3, 2, '后端组',     'D0003',  '/1/2/3/',   3, 1),
 (4, 2, '前端组',     'D0004',  '/1/2/4/',   3, 2),
 (5, 2, '平台组',     'D0005',  '/1/2/5/',   3, 3),
 (6, 1, '产品部',     'D0006',  '/1/6/',     2, 2),
 (7, 1, '人事行政部', 'D0007',  '/1/7/',     2, 3),
 (8, 1, '财务部',     'D0008',  '/1/8/',     2, 4);

-- ─────────────── 种子数据：岗位 ───────────────
INSERT INTO org_position (id, name, code) VALUES
 (1, '部门经理',   'P01'),
 (2, '后端开发',   'P02'),
 (3, '前端开发',   'P03'),
 (4, '测试工程师', 'P04'),
 (5, '人事专员',   'P05'),
 (6, '产品经理',   'P06'),
 (7, '财务专员',   'P07');

-- ─────────────── 种子数据：内置管理员档案（对应 auth 账号 a00000001） ───────────────
-- 工号 00000001 = seq_emp_no 首个值已"预占"，此处直接指定并把序列推进到下一个
INSERT INTO emp_employee (id, emp_no, long_no, short_no, name, name_pinyin, dept_id, position_id, status, hire_date, type_code)
VALUES ('10000000001', 1, 'zhang san 00000001', 'z00000001', '张三', 'zhang san', 2, 1, 'ACTIVE', '2023-03-01', '1');
SELECT setval('org.seq_emp_no', 1, true);
SELECT setval('org.seq_person_id', 1, true);

UPDATE org_department SET manager_id = '10000000001' WHERE id = 2;
