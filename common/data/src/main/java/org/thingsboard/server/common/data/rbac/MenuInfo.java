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
package org.thingsboard.server.common.data.rbac;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.thingsboard.server.common.data.validation.Length;
import org.thingsboard.server.common.data.validation.NoXss;

import java.io.Serializable;
import java.util.UUID;

/**
 * 菜单目录项（RBAC 配置化改造）。
 * <p>
 * menuId 与前端 MenuId 枚举一一对应（如 'devices'），路由/组件映射保留在前端，
 * 本表仅管理菜单目录（名称/排序/显隐）与角色-菜单分配。
 */
@Data
@Schema
public class MenuInfo implements Serializable {

    private static final long serialVersionUID = -9043165967662541835L;

    @Schema(description = "菜单记录 id（tb_menu 主键）")
    private UUID id;

    @Schema(description = "创建时间戳，毫秒")
    private long createdTime;

    @Schema(description = "与前端 MenuId 枚举对应的菜单标识", example = "devices")
    private String menuId;

    @Schema(description = "父级菜单 id，NULL 为顶级")
    private UUID parentId;

    @NoXss
    @Length(fieldName = "name")
    private String name;

    @Schema(description = "路由路径", example = "/entities/devices")
    private String path;

    @Schema(description = "图标")
    private String icon;

    @Schema(description = "菜单类型：1=目录(toggle) 2=页面(link)", allowableValues = "1,2")
    private int menuType;

    @Schema(description = "排序号，小的在前")
    private int sortOrder;

    @Schema(description = "状态：1=启用 0=停用 -1=已删除(逻辑删除)", allowableValues = "1,0,-1")
    private int status;

}
