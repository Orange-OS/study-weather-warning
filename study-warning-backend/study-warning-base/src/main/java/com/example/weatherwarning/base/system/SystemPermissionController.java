package com.example.weatherwarning.base.system;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.example.weatherwarning.base.dto.SystemDtos;
import com.example.weatherwarning.base.entity.SysPermission;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/system/permissions")
@RequiredArgsConstructor
public class SystemPermissionController {

    private final PermissionService permissionService;

    @GetMapping
    @SaCheckPermission("system:permission:query")
    public List<SysPermission> list() {
        return permissionService.list();
    }

    @PostMapping
    @SaCheckPermission("system:permission:create")
    public void create(@Valid @RequestBody SystemDtos.PermissionCreateRequest request) {
        permissionService.create(request);
    }

    @PutMapping("/{permissionId}")
    @SaCheckPermission("system:permission:update")
    public void update(@PathVariable Long permissionId,
                       @Valid @RequestBody SystemDtos.PermissionUpdateRequest request) {
        permissionService.update(permissionId, request);
    }

    @DeleteMapping("/{permissionId}")
    @SaCheckPermission("system:permission:delete")
    public void delete(@PathVariable Long permissionId) {
        permissionService.delete(permissionId);
    }
}
