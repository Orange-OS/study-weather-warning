package com.example.weatherwarning.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.entity.SysPermission;
import com.example.weatherwarning.base.entity.SysRolePermission;
import com.example.weatherwarning.base.entity.SysUserRole;
import com.example.weatherwarning.base.mapper.SysPermissionMapper;
import com.example.weatherwarning.base.mapper.SysRolePermissionMapper;
import com.example.weatherwarning.base.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 查询角色绑定的全部权限编码，包含停用的角色和权限，用于授权边界判断。
 */
@Component
@RequiredArgsConstructor
public class RoleGrantLookup {

    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysUserRoleMapper userRoleMapper;

    public Set<String> permissionCodesForRoles(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Collections.emptySet();
        }
        List<SysRolePermission> bindings = rolePermissionMapper.selectList(
                Wrappers.<SysRolePermission>lambdaQuery().in(SysRolePermission::getRoleId, roleIds));
        Set<Long> permissionIds = bindings.stream()
                .map(SysRolePermission::getPermissionId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (permissionIds.isEmpty()) {
            return Collections.emptySet();
        }
        return permissionMapper.selectBatchIds(permissionIds).stream()
                .map(SysPermission::getCode)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public Set<String> permissionCodesForUser(Long userId) {
        List<SysUserRole> bindings = userRoleMapper.selectList(
                Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUserId, userId));
        Set<Long> roleIds = bindings.stream()
                .map(SysUserRole::getRoleId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return permissionCodesForRoles(roleIds);
    }
}
