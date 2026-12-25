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
package org.thingsboard.server.service.attributepush.model;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.deser.ContextualDeserializer;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.common.data.id.EntityIdFactory;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.UUID;

/**
 * 属性下发筛选条件专用的实体 id 反序列化器。
 * <p>
 * TB 原生 {@link org.thingsboard.server.common.data.id.EntityIdDeserializer} 只接受
 * {"entityType","id"} 对象形式，遇到纯 UUID 字符串会抛
 * "TextNode cannot be cast to ObjectNode"。本反序列化器同时兼容：
 * <ul>
 *     <li>纯 UUID 字符串（按声明字段的目标类型构造，如 DeviceProfileId / CustomerId / TenantId）；</li>
 *     <li>{"entityType":"...","id":"uuid"} 对象形式（与 TB 原生行为一致）。</li>
 * </ul>
 */
public class UuidOrEntityIdDeserializer extends JsonDeserializer<EntityId> implements ContextualDeserializer {

    private Class<?> targetType;

    @Override
    public JsonDeserializer<?> createContextual(DeserializationContext ctxt, BeanProperty property) {
        UuidOrEntityIdDeserializer d = new UuidOrEntityIdDeserializer();
        d.targetType = ctxt.getContextualType() != null ? ctxt.getContextualType().getRawClass() : EntityId.class;
        return d;
    }

    @Override
    public EntityId deserialize(JsonParser parser, DeserializationContext ctxt) throws IOException {
        JsonNode node = parser.getCodec().readTree(parser);
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            if (node.isTextual()) {
                UUID uuid = UUID.fromString(node.asText().trim());
                Constructor<?> constructor = targetType.getConstructor(UUID.class);
                return (EntityId) constructor.newInstance(uuid);
            }
            if (node.isObject() && node.has("entityType") && node.has("id")) {
                EntityId id = EntityIdFactory.getByTypeAndId(
                        node.get("entityType").asText(), node.get("id").asText());
                if (!targetType.isInstance(id)) {
                    throw new IOException("Expected " + targetType.getSimpleName() + " but got " + id.getClass().getSimpleName());
                }
                return id;
            }
            throw new IOException("Unsupported entity id format (expected UUID string or {entityType,id} object): " + node);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to deserialize entity id: " + node, e);
        }
    }

}
