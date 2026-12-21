--
-- SPDX-FileCopyrightText: Copyright The Thingsboard Authors
-- SPDX-License-Identifier: Apache-2.0
--

-- Runs before schema-entities.sql and the LTS schema migrations: reference only tables a released version already has.

-- UPDATE TENANT PROFILE CONFIGURATION START

UPDATE tenant_profile
SET profile_data = jsonb_set(
    profile_data,
    '{configuration}',
    jsonb_build_object(
        'minAllowedScheduledUpdateIntervalInSecForCF', 10,
        'maxRelationLevelPerCfArgument', 2,
        'maxRelatedEntitiesToReturnPerCfArgument', 100,
        'minAllowedDeduplicationIntervalInSecForCF', 10,
        'minAllowedAggregationIntervalInSecForCF', 60,
        'intermediateAggregationIntervalInSecForCF', 300,
        'cfReevaluationCheckInterval', 60,
        'alarmsReevaluationInterval', 60
    )
    ||
    jsonb_strip_nulls(profile_data -> 'configuration')
)
WHERE NOT (
    jsonb_strip_nulls(profile_data -> 'configuration') ?& ARRAY[
        'minAllowedScheduledUpdateIntervalInSecForCF',
        'maxRelationLevelPerCfArgument',
        'maxRelatedEntitiesToReturnPerCfArgument',
        'minAllowedDeduplicationIntervalInSecForCF',
        'minAllowedAggregationIntervalInSecForCF',
        'intermediateAggregationIntervalInSecForCF',
        'cfReevaluationCheckInterval',
        'alarmsReevaluationInterval'
    ]
);

-- UPDATE TENANT PROFILE CONFIGURATION END

-- CALCULATED FIELD UNIQUE CONSTRAINT UPDATE START

ALTER TABLE calculated_field DROP CONSTRAINT IF EXISTS calculated_field_unq_key;
ALTER TABLE calculated_field ADD CONSTRAINT calculated_field_unq_key UNIQUE (entity_id, type, name);

-- CALCULATED FIELD UNIQUE CONSTRAINT UPDATE END

-- CALCULATED FIELD OUTPUT STRATEGY UPDATE START

UPDATE calculated_field
SET configuration = jsonb_set(
        configuration::jsonb,
        '{output}',
        (configuration::jsonb -> 'output')
            || jsonb_build_object(
                'strategy',
                jsonb_build_object(
                        'type', 'RULE_CHAIN'
                )
               ),
        false
                    )
WHERE (configuration::jsonb -> 'output' -> 'strategy') IS NULL;

-- CALCULATED FIELD OUTPUT STRATEGY UPDATE END

-- REMOVAL OF CALCULATED FIELD LINKS PERSISTENCE START

DROP TABLE IF EXISTS calculated_field_link;
ANALYZE calculated_field;

-- REMOVAL OF CALCULATED FIELD LINKS PERSISTENCE END

-- SSO ACCOUNT MAPPING START

CREATE TABLE IF NOT EXISTS tb_sso_account (
    water_user_id varchar(64) NOT NULL,
    project_id varchar(128) NOT NULL,
    tb_user_id uuid NOT NULL,
    role varchar(32) NOT NULL,
    created_time bigint NOT NULL,
    synced_time bigint,
    CONSTRAINT tb_sso_account_pkey PRIMARY KEY (water_user_id, project_id),
    CONSTRAINT tb_sso_account_user_unq UNIQUE (tb_user_id)
);

-- SSO ACCOUNT MAPPING END

-- SSO ONE TENANT PER WATER PROJECT START

CREATE UNIQUE INDEX IF NOT EXISTS idx_tenant_water_project_id
    ON tenant ((additional_info::jsonb ->> 'waterProjectId'))
    WHERE additional_info IS NOT NULL
      AND NULLIF(additional_info, '') IS NOT NULL
      AND (additional_info::jsonb ->> 'waterProjectId') IS NOT NULL;

-- SSO ONE TENANT PER WATER PROJECT END

-- SL651 STATION MAPPING START

CREATE TABLE IF NOT EXISTS sl651_station (
    station_code            varchar(16) PRIMARY KEY,
    tenant_id               uuid NOT NULL,
    device_id               uuid NOT NULL,
    gateway_device_id       uuid,
    password_hmac           varchar(64),
    previous_password_hmac  varchar(64),
    password_state          varchar(16) NOT NULL DEFAULT 'PENDING',
    password_rotated_time   bigint,
    ip_allowlist            text,
    echo_capable            smallint NOT NULL DEFAULT 0,
    echo_checked_at         bigint,
    enabled                 boolean NOT NULL DEFAULT true,
    version                 bigint NOT NULL DEFAULT 0,
    created_time            bigint NOT NULL,
    updated_time            bigint NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_sl651_station_device ON sl651_station(device_id);
CREATE INDEX IF NOT EXISTS ix_sl651_station_tenant ON sl651_station(tenant_id);
CREATE INDEX IF NOT EXISTS ix_sl651_station_gateway ON sl651_station(gateway_device_id);
-- 网关归属以 TB Created 关系与 device.additionalInfo.lastConnectedGateway 为准，本列仅作查询索引
COMMENT ON COLUMN sl651_station.gateway_device_id IS '仅作查询索引；网关归属以 TB Created 关系与 device.additionalInfo.lastConnectedGateway 为准';

-- SL651 STATION MAPPING END
