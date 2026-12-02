--
-- 下线 IoT Hub 功能：清理存量库中的首页推荐组件与系统组件类型（幂等，可重复执行）
-- 执行方式：psql -U postgres -d <你的库> -f iot-hub-remove.sql
-- 说明：
--   1. 新版代码已移除 IoT Hub 菜单入口、/iot-hub 路由与首页推荐块（tenant_admin_home_page.json）；
--   2. 本脚本负责清理已升级环境中残留的组件类型、组件包引用以及首页仪表板里的组件实例；
--   3. 执行前建议备份 dashboard 表。
--

-- 1) 删除系统级「IoT Hub」首页组件类型
DELETE FROM widget_type
WHERE tenant_id IS NULL
  AND fqn = 'home_page_widgets.iot_hub';

-- 2) 从系统首页组件包中移除该组件
UPDATE widgets_bundle
SET fqns = (
    SELECT jsonb_agg(f)::text
    FROM jsonb_array_elements_text(fqns::jsonb) AS f
    WHERE f <> 'home_page_widgets.iot_hub'
)
WHERE tenant_id IS NULL
  AND alias = 'home_page_widgets'
  AND fqns::jsonb @> '"home_page_widgets.iot_hub"';

-- 3) 从所有仪表板配置中移除该组件实例及其布局项
DO $$
DECLARE
    r            record;
    cfg          jsonb;
    widgets      jsonb;
    layout       jsonb;
    layout_items jsonb;
BEGIN
    FOR r IN
        SELECT id, configuration::jsonb AS cfg
        FROM dashboard
        WHERE configuration LIKE '%home_page_widgets.iot_hub%'
    LOOP
        cfg := r.cfg;

        -- 组件实例
        widgets := COALESCE((
            SELECT jsonb_object_agg(k, v)
            FROM jsonb_each(cfg->'widgets') AS e(k, v)
            WHERE COALESCE(v->>'typeFullFqn', '') NOT IN
                  ('system.home_page_widgets.iot_hub', 'home_page_widgets.iot_hub')
        ), '{}'::jsonb);
        cfg := jsonb_set(cfg, '{widgets}', widgets);

        -- 布局项：只保留仍存在的组件
        IF cfg ? 'layout' THEN
            layout := cfg->'layout';
            IF layout ? 'widgets' THEN
                layout_items := COALESCE((
                    SELECT jsonb_object_agg(k, v)
                    FROM jsonb_each(layout->'widgets') AS e(k, v)
                    WHERE widgets ? k
                ), '{}'::jsonb);
                layout := jsonb_set(layout, '{widgets}', layout_items);
            END IF;
            cfg := jsonb_set(cfg, '{layout}', layout);
        END IF;

        UPDATE dashboard SET configuration = cfg::text WHERE id = r.id;
    END LOOP;
END $$;

-- 4) 兜底：如历史菜单表里存在 IoT Hub 记录，一并删除
DELETE FROM tb_role_menu
WHERE menu_id IN (SELECT id FROM tb_menu WHERE menu_id = 'iot_hub');

DELETE FROM tb_menu WHERE menu_id = 'iot_hub';
