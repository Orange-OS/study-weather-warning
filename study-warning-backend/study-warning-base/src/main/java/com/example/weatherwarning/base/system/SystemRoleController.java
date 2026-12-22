package com.example.weatherwarning.base.system;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.example.weatherwarning.base.dto.AuthDtos;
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
@RequestMapping("/api/system/roles")
@RequiredArgsConstructor
public class SystemRoleController {

    private final RoleService roleService;

    @GetMapping
    @SaCheckPermission("system:role:query")
    public List<SystemDtos.RoleView> list() {
        return roleService.list();
    }

    @PostMapping
    @SaCheckPermission("system:role:create")
    public SystemDtos.RoleView create(@Valid @RequestBody SystemDtos.RoleCreateRequest request) {
        return roleService.create(request);
    }

    @PutMapping("/{roleId}")
    @SaCheckPermission("system:role:update")
    public SystemDtos.RoleView update(@PathVariable Long roleId,
                                      @Valid @RequestBody SystemDtos.RoleUpdateRequest request) {
        return roleService.update(StpUtil.getLoginIdAsLong(), roleId, request);
    }

    @DeleteMapping("/{roleId}")
    @SaCheckPermission("system:role:delete")
    public void delete(@PathVariable Long roleId) {
        roleService.delete(StpUtil.getLoginIdAsLong(), roleId);
    }

    @PutMapping("/{roleId}/menus")
    @SaCheckPermission("system:role:assign")
    public void assignMenus(@PathVariable Long roleId,
                            @Valid @RequestBody SystemDtos.RoleMenusRequest request) {
        roleService.assignMenus(StpUtil.getLoginIdAsLong(), roleId, request);
    }

    @PutMapping("/{roleId}/permissions")
    @SaCheckPermission("system:role:assign")
    public void assignPermissions(@PathVariable Long roleId,
                                  @Valid @RequestBody SystemDtos.RolePermissionsRequest request) {
        roleService.assignPermissions(StpUtil.getLoginIdAsLong(), roleId, request);
    }

    @GetMapping("/options/menus")
    @SaCheckPermission("system:role:assign")
    public List<AuthDtos.MenuNode> menuOptions() {
        return roleService.menuOptions();
    }

    @GetMapping("/options/permissions")
    @SaCheckPermission("system:role:assign")
    public List<SysPermission> permissionOptions() {
        return roleService.permissionOptions();
    }
}
