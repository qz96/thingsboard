--
-- 属性下发（设备配置下发）任务记录表：存量库独立迁移脚本（幂等，可重复执行）
-- 执行方式：psql -U postgres -d thingsboard -f attribute-push-schema.sql
-- 说明：
--   1. 两张表在有无 TimescaleDB 扩展的环境下均可创建（自适应）；
--   2. 检测到 timescaledb 扩展时，attribute_push_task_item 自动转换为 hypertable，
--      数据保留策略（retention policy）由应用启动时的迁移器按配置写入（attribute.push.retention-days）；
--   3. 未检测到扩展时保持普通表，清理由应用内定时任务兜底。
--

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'attribute_push_task') THEN
        CREATE TABLE attribute_push_task (
            id                uuid NOT NULL CONSTRAINT attribute_push_task_pkey PRIMARY KEY,
            tenant_id         uuid NOT NULL,                          -- 租户隔离
            name              varchar(255) NOT NULL,                  -- 任务名
            scope             varchar(32) NOT NULL,                   -- 属性 scope：SHARED_SCOPE=共享属性（下发设备）/ SERVER_SCOPE=服务端属性（仅平台存储）
            attributes        jsonb NOT NULL,                         -- 本次下发的属性内容（JSON 对象，每个 key 一个属性）
            device_filter     jsonb,                                  -- 设备筛选条件快照（deviceProfileId/type/active/textSearch/customerId 等）
            only_keys         jsonb,                                  -- 仅覆盖指定 key 列表，NULL=全部覆盖
            auto_inc_version  boolean NOT NULL DEFAULT false,         -- 是否对 configVersion 自动递增（按设备当前值+1，无该属性的设备从1开始）
            total_cnt         int NOT NULL DEFAULT 0,                 -- 目标设备总数
            success_cnt       int NOT NULL DEFAULT 0,                 -- 成功台数
            fail_cnt          int NOT NULL DEFAULT 0,                 -- 失败台数
            status            int NOT NULL DEFAULT 0,                 -- 任务状态：0=待执行 1=执行中 2=已完成 3=已取消
            creator           varchar(255),                           -- 发起人（用户名/邮箱）
            created_time      bigint NOT NULL,                        -- 创建时间（毫秒时间戳）
            updated_time      bigint                                  -- 更新时间（毫秒时间戳）
        );
        CREATE INDEX idx_attribute_push_task_tenant ON attribute_push_task(tenant_id, created_time DESC);
        RAISE NOTICE '表 [attribute_push_task] 创建成功';
    ELSE
        RAISE NOTICE '表 [attribute_push_task] 已存在，跳过创建';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'attribute_push_task_item') THEN
        CREATE TABLE attribute_push_task_item (
            id            uuid NOT NULL,
            task_id       uuid NOT NULL,                         -- 关联 attribute_push_task.id
            tenant_id     uuid NOT NULL,                         -- 租户隔离
            device_id     uuid NOT NULL,                         -- 目标设备 id
            device_name   varchar(255),                          -- 设备名快照（设备被删后记录仍可读）
            status        int NOT NULL DEFAULT 0,                -- 状态：0=待执行 1=执行中 2=成功 3=失败
            error_msg     varchar(1024),                         -- 失败原因
            attempts      int NOT NULL DEFAULT 0,                -- 执行次数（重发累计）
            created_time  bigint NOT NULL,                       -- 创建时间（毫秒时间戳，hypertable 分区列）
            last_time     bigint,                                -- 最近执行时间（毫秒时间戳）
            CONSTRAINT attribute_push_task_item_pkey PRIMARY KEY (id, created_time)
        );
        CREATE INDEX idx_ap_item_task_status ON attribute_push_task_item(task_id, status);
        CREATE INDEX idx_ap_item_tenant_task ON attribute_push_task_item(tenant_id, task_id, status);
        RAISE NOTICE '表 [attribute_push_task_item] 创建成功';
    ELSE
        RAISE NOTICE '表 [attribute_push_task_item] 已存在，跳过创建';
    END IF;
END $$;

-- TimescaleDB 自适应：检测到扩展时将明细表转换为 hypertable（幂等）
-- 注意：主键 (id, created_time) 已包含分区列，满足 hypertable 唯一约束要求；
--       created_time 为 bigint 毫秒，chunk 间隔按毫秒单位设置（7 天 = 604800000）。
DO $$
DECLARE
    has_tsdb boolean := EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'timescaledb');
BEGIN
    IF has_tsdb THEN
        PERFORM create_hypertable('attribute_push_task_item', 'created_time',
                                  chunk_time_interval => 604800000,
                                  if_not_exists => TRUE,
                                  migrate_data => TRUE);
        -- created_time 为整型毫秒维度，retention policy 要求先注册 integer_now 函数
        CREATE OR REPLACE FUNCTION attribute_push_int_now() RETURNS bigint STABLE AS $f$
            SELECT (extract(epoch from now()) * 1000)::bigint
        $f$ LANGUAGE sql;
        PERFORM set_integer_now_func('attribute_push_task_item', 'attribute_push_int_now', replace_if_exists => TRUE);
        RAISE NOTICE 'TimescaleDB: 表 [attribute_push_task_item] 已确认为 hypertable（chunk 间隔 7 天，integer_now 已注册）';
    ELSE
        RAISE NOTICE '未检测到 TimescaleDB 扩展：表 [attribute_push_task_item] 保持普通表，数据保留由应用定时任务兜底';
    END IF;
END $$;

DO $$
BEGIN
    RAISE NOTICE '属性下发表结构迁移完成';
END $$;
