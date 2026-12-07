--
-- RBAC 菜单与角色配置化：存量库独立迁移脚本（幂等，可重复执行）
-- 执行方式：psql -U postgres -d thingsboard -f rbac-schema.sql
--

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'tb_menu') THEN
        CREATE TABLE tb_menu (
            id            uuid NOT NULL CONSTRAINT tb_menu_pkey PRIMARY KEY,
            created_time  bigint NOT NULL,
            updated_time  bigint,
            menu_id       varchar(64) NOT NULL,     -- 与前端 MenuId 枚举对应，如 'devices'
            parent_id     uuid,                     -- 父级菜单 id，NULL 为顶级
            name          varchar(255) NOT NULL,    -- 显示名（i18n key）
            path          varchar(255),             -- 路由路径
            icon          varchar(64),
            menu_type     int NOT NULL DEFAULT 2,   -- 菜单类型：1=目录(toggle) 2=页面(link)
            sort_order    int NOT NULL DEFAULT 0,   -- 排序号，小的在前
            status        int NOT NULL DEFAULT 1,   -- 状态：1=启用 0=停用 -1=已删除(逻辑删除)
            CONSTRAINT uq_tb_menu_menu_id UNIQUE (menu_id)
        );
        RAISE NOTICE '表 [tb_menu] 创建成功';
    ELSE
        RAISE NOTICE '表 [tb_menu] 已存在，跳过创建';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'tb_role') THEN
        CREATE TABLE tb_role (
            id             uuid NOT NULL CONSTRAINT tb_role_pkey PRIMARY KEY,
            created_time   bigint NOT NULL,
            updated_time   bigint,
            tenant_id      uuid,                    -- NULL = 系统预置角色（全租户共享）
            name           varchar(255) NOT NULL,
            description    varchar(1024),
            role_type      int NOT NULL DEFAULT 0,  -- 角色类型：0=自定义 1=系统预置(权限矩阵由种子数据搬迁而来)
            base_authority varchar(32) NOT NULL,    -- 角色归属基础身份：SYS_ADMIN/TENANT_ADMIN/CUSTOMER_USER/TENANT_VIEWER
            status         int NOT NULL DEFAULT 1,  -- 状态：1=启用 0=停用 -1=已删除(逻辑删除)
            CONSTRAINT fk_tb_role_tenant FOREIGN KEY (tenant_id) REFERENCES tenant(id)
        );
        CREATE INDEX idx_tb_role_tenant_id ON tb_role(tenant_id);
        RAISE NOTICE '表 [tb_role] 创建成功';
    ELSE
        RAISE NOTICE '表 [tb_role] 已存在，跳过创建';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'tb_role_menu') THEN
        CREATE TABLE tb_role_menu (
            role_id uuid NOT NULL,
            menu_id uuid NOT NULL,
            CONSTRAINT tb_role_menu_pkey PRIMARY KEY (role_id, menu_id)
        );
        RAISE NOTICE '表 [tb_role_menu] 创建成功';
    ELSE
        RAISE NOTICE '表 [tb_role_menu] 已存在，跳过创建';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'tb_role_permission') THEN
        CREATE TABLE tb_role_permission (
            role_id   uuid NOT NULL,
            resource  varchar(64) NOT NULL,         -- 对应 Resource 枚举名，如 'DEVICE'
            operation varchar(64) NOT NULL,         -- 对应 Operation 枚举名，如 'READ'
            CONSTRAINT tb_role_permission_pkey PRIMARY KEY (role_id, resource, operation)
        );
        RAISE NOTICE '表 [tb_role_permission] 创建成功';
    ELSE
        RAISE NOTICE '表 [tb_role_permission] 已存在，跳过创建';
    END IF;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'tb_user_role') THEN
        CREATE TABLE tb_user_role (
            user_id uuid NOT NULL,
            role_id uuid NOT NULL,
            CONSTRAINT tb_user_role_pkey PRIMARY KEY (user_id, role_id)
        );
        RAISE NOTICE '表 [tb_user_role] 创建成功';
    ELSE
        RAISE NOTICE '表 [tb_user_role] 已存在，跳过创建';
    END IF;
END $$;

DO $$
BEGIN
    RAISE NOTICE 'RBAC 表结构迁移完成';
END $$;
