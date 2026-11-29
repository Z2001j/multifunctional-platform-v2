-- 门户域（schema: portal）
CREATE TABLE portal_component (
  id            BIGSERIAL PRIMARY KEY,
  code          VARCHAR(64)  NOT NULL UNIQUE,
  name          VARCHAR(50)  NOT NULL,
  category      VARCHAR(32)  NOT NULL DEFAULT '协同',
  default_w     INT          NOT NULL DEFAULT 4,   -- 栅格宽度（12 列制）
  thumb_url     VARCHAR(200),
  data_source   VARCHAR(32)  NOT NULL,             -- TODO/STAT/LINK/NOTICE/CONTACT/PROCESS
  config_schema JSONB,
  status        VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
);

CREATE TABLE portal_layout (
  id          BIGSERIAL PRIMARY KEY,
  emp_id      VARCHAR(11)  NOT NULL,
  slot        VARCHAR(32)  NOT NULL DEFAULT 'DEFAULT',  -- DEFAULT/FOCUS/REPORT
  layout_json JSONB        NOT NULL,
  is_current  BOOLEAN      NOT NULL DEFAULT TRUE,
  updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  UNIQUE (emp_id, slot)
);

CREATE TABLE portal_template (
  id          BIGSERIAL PRIMARY KEY,
  name        VARCHAR(50)  NOT NULL,
  scope       VARCHAR(16)  NOT NULL,   -- FUNCTION / ROLE / POSITION
  scope_value VARCHAR(64),             -- ROLE 型存角色编码
  layout_json JSONB        NOT NULL,
  status      VARCHAR(16)  NOT NULL DEFAULT 'ENABLED'
);

-- ─────────────── 种子数据：组件市场（FR-HOME-01） ───────────────
INSERT INTO portal_component (code, name, category, default_w, data_source) VALUES
 ('my_todo',     '我的待办',   '协同', 6, 'TODO'),
 ('month_stat',  '本月概览',   '数据', 3, 'STAT'),
 ('quick_links', '快捷入口',   '协同', 3, 'LINK'),
 ('common_flow', '常用流程',   '协同', 4, 'PROCESS'),
 ('notice',      '公告栏',     '协同', 4, 'NOTICE'),
 ('contacts',    '部门通讯录', '组织', 4, 'CONTACT'),
 ('my_apply',    '我的申请',   '数据', 4, 'STAT');

-- ─────────────── 种子数据：默认布局模板（FR-HOME-03 按功能/角色/岗位） ───────────────
INSERT INTO portal_template (name, scope, scope_value, layout_json) VALUES
 ('按功能（人事/管理员）', 'FUNCTION', NULL,
  '{"cols":12,"widgets":[{"code":"my_todo","w":6},{"code":"month_stat","w":3},{"code":"quick_links","w":3},{"code":"common_flow","w":4},{"code":"notice","w":4},{"code":"contacts","w":4}]}'),
 ('按角色（普通员工）', 'ROLE', 'STAFF',
  '{"cols":12,"widgets":[{"code":"my_todo","w":6},{"code":"month_stat","w":3},{"code":"quick_links","w":3},{"code":"common_flow","w":6},{"code":"notice","w":6}]}'),
 ('按岗位（管理岗）', 'POSITION', NULL,
  '{"cols":12,"widgets":[{"code":"my_todo","w":6},{"code":"contacts","w":6},{"code":"month_stat","w":4},{"code":"notice","w":4},{"code":"quick_links","w":4}]}');
