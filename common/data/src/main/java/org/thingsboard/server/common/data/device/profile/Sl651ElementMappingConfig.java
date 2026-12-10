/**
 * Copyright © 2016-2025 The Thingsboard Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.thingsboard.server.common.data.device.profile;

import lombok.Data;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * SL651 型号级要素映射。
 *
 * 优先于 {@code sl_element_mapping} 表生效：命中则使用本配置的业务键与类型/缩放/枚举，
 * 未命中回退数据库映射，再回退原始标识符键。
 */
@Data
public class Sl651ElementMappingConfig implements Serializable {

    private static final long serialVersionUID = 6328130473184866975L;

    /** 要素标识（帧内 4 位十六进制，如 FF97），大小写不敏感 */
    private String identifier;

    /** 业务键（不含遥测前缀） */
    private String key;

    /** 值类型：number（默认）/ string / boolean */
    private String type = "number";

    /** 数值缩放系数，仅 number 生效，默认 1 */
    private Double scale = 1.0;

    /** 单位（仅配置留档，遥测键不带单位，可由规则链/仪表板使用） */
    private String unit;

    /** 枚举映射：原始值文本 → 展示值（如 0=正常、1=故障），仅 string 生效 */
    private Map<String, String> enumMap = new LinkedHashMap<>();

}
