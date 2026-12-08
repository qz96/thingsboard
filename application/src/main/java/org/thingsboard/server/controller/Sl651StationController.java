/*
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
package org.thingsboard.server.controller;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.exception.DataValidationException;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.sl651.Sl651StationAdminService;

import java.util.List;
import java.util.UUID;

/**
 * SL651 站码管理接口。
 */
@RestController
@RequestMapping("/api/sl651/stations")
@RequiredArgsConstructor
public class Sl651StationController extends BaseController {

    private final Sl651StationAdminService stationAdminService;

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @GetMapping
    public List<Sl651StationAdminService.StationView> list(@RequestParam UUID tenantId,
                                                           @RequestParam(required = false) String search)
            throws Exception {
        checkTenantId(new TenantId(tenantId), Operation.READ);
        return stationAdminService.listStations(tenantId, search);
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @PostMapping
    public Device createStation(@RequestBody Sl651StationAdminService.CreateStationRequest request)
            throws Exception {
        if (request.getTenantId() == null) {
            throw new DataValidationException("tenantId 不能为空");
        }
        checkTenantId(new TenantId(request.getTenantId()), Operation.WRITE);
        return stationAdminService.createStation(request, getCurrentUser());
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @PutMapping("/{stationCode}/password")
    public void rotatePassword(@PathVariable String stationCode,
                               @RequestBody PasswordRequest request) {
        stationAdminService.rotatePassword(stationCode, request.getPassword());
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @PostMapping("/{stationCode}/password/confirm")
    public void confirmPassword(@PathVariable String stationCode) {
        stationAdminService.confirmPassword(stationCode);
    }

    @Data
    public static class PasswordRequest {
        private Integer password;
    }
}
