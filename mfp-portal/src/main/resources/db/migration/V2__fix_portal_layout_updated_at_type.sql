-- =============================================================================
-- V2: 修正 portal_layout.updated_at 列类型，对齐 Java 实体 java.time.LocalDateTime
--
-- 【背景 / 故障复盘】
-- V1__init.sql 把 portal_layout.updated_at 定义成了 TIMESTAMPTZ（timestamp with
-- time zone），而实体 com.mfp.portal.entity.Layout 中该字段声明为
-- java.time.LocalDateTime（不带时区）。
--
-- 写入（INSERT）时 PostgreSQL 会做隐式转换，所以问题没有暴露；一旦读取该行，
-- PostgreSQL JDBC 驱动直接抛异常：
--   org.postgresql.util.PSQLException:
--     Cannot convert the column of type TIMESTAMPTZ to requested type java.time.LocalDateTime.
-- 表现为 GET /api/web/portal/layout?slot=DEFAULT 返回 500。
--
-- 【修复策略】
-- 把该列从 TIMESTAMPTZ 改为 timestamp（timestamp without time zone），
-- 与 LocalDateTime 语义一致，也与本库其余 5 个 schema（auth/org/wf/msg/portal）
-- 中所有时间列的既有约定一致（均为 timestamp without time zone）。
--
-- 【幂等性】
-- 生产库曾做过一次人工热修（ALTER TABLE ... TYPE timestamp），因此本脚本首次
-- 执行时该列很可能已经是 timestamp。为避免 Flyway 迁移失败，这里先查
-- information_schema.columns 判断 data_type，仅在仍为
-- 'timestamp with time zone' 时才执行 ALTER；否则跳过。
-- 重复执行、多环境执行（全新库 / 已热修库）都安全。
--
-- 【类型转换语义】
-- timestamptz -> timestamp 的隐式转换按当前会话 TimeZone 解释，与人工热修时
-- 的转换口径一致，保证本脚本在"全新重建的库"和"已热修的库"上得到相同的值。
--
-- 【全库排查结论】
-- 执行：
--   SELECT table_schema, table_name, column_name FROM information_schema.columns
--   WHERE data_type = 'timestamp with time zone'
--     AND table_schema NOT IN ('pg_catalog', 'information_schema');
-- 结果：全库仅 portal.portal_layout.updated_at 这一列，已由本脚本修正，
-- 无其它 TIMESTAMPTZ 列与 Java LocalDateTime 不匹配的隐患。
--
-- 【注意】不要修改 V1__init.sql：Flyway 会对已应用的迁移做 checksum 校验，
-- 改动 V1 会导致启动时校验失败（Validate failed）。
-- =============================================================================

DO
$$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = 'portal'
           AND table_name   = 'portal_layout'
           AND column_name  = 'updated_at'
           AND data_type    = 'timestamp with time zone'
    ) THEN
        -- 仍是 TIMESTAMPTZ：改为不带时区的 timestamp，对齐 LocalDateTime
        ALTER TABLE portal.portal_layout
            ALTER COLUMN updated_at TYPE timestamp;

        RAISE NOTICE 'V2: portal.portal_layout.updated_at 已从 timestamptz 改为 timestamp';
    ELSE
        -- 已是 timestamp（例如生产库做过人工热修）：无需变更，直接跳过
        RAISE NOTICE 'V2: portal.portal_layout.updated_at 已是 timestamp，跳过变更';
    END IF;
END
$$;

-- -----------------------------------------------------------------------------
-- 收尾自检：确认列类型确实不再带时区，否则让迁移直接失败（fail-fast），
-- 避免"迁移显示成功但故障依旧"的假阳性。
-- -----------------------------------------------------------------------------
DO
$$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = 'portal'
           AND table_name   = 'portal_layout'
           AND column_name  = 'updated_at'
           AND data_type    = 'timestamp with time zone'
    ) THEN
        RAISE EXCEPTION 'V2 自检失败：portal.portal_layout.updated_at 仍为 timestamp with time zone';
    END IF;
END
$$;
