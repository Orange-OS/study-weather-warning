package com.example.weatherwarning.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.entity.SysMenu;
import com.example.weatherwarning.base.entity.SysPermission;
import com.example.weatherwarning.base.entity.SysRole;
import com.example.weatherwarning.base.mapper.SysMenuMapper;
import com.example.weatherwarning.base.mapper.SysPermissionMapper;
import com.example.weatherwarning.base.mapper.SysRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthzService {

    public static final String SUPER_ADMIN = "super_admin";

    private final SysRoleMapper roleMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysMenuMapper menuMapper;

    public List<SysRole> enabledRoles(Long userId) {
        return roleMapper.selectEnabledByUserId(userId);
    }

    public List<String> roleCodes(Long userId) {
        return enabledRoles(userId).stream().map(SysRole::getCode).collect(Collectors.toList());
    }

    public boolean isSuperAdmin(Long userId) {
        return enabledRoles(userId).stream().anyMatch(role -> SUPER_ADMIN.equals(role.getCode()));
    }

    public Set<String> permissionCodes(Long userId) {
        if (isSuperAdmin(userId)) {
            // 通配符使超级管理员不受权限停用/删除影响，避免把自己锁在系统管理之外。
            Set<String> wildcard = new LinkedHashSet<>();
            wildcard.add("*");
            return wildcard;
        }
        return permissionMapper.selectEnabledByUserId(userId).stream()
                .map(SysPermission::getCode)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public List<SysMenu> enabledMenus() {
        return menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getEnabled, 1)
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId));
    }

    public List<SysMenu> allMenus() {
        return menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId));
    }

    public List<SysMenu> grantedMenus(Long userId) {
        return menuMapper.selectEnabledByUserId(userId);
    }

    /**
     * 非超级管理员只能授予自己当前有效权限范围内的权限。
     * targetCodes 必须包含目标角色绑定的全部权限（含当前停用的权限）。
     */
    public void ensurePermissionSubset(Long actorId, Set<String> targetCodes) {
        if (isSuperAdmin(actorId)) {
            return;
        }
        Set<String> actorCodes = permissionCodes(actorId);
        if (!actorCodes.containsAll(targetCodes)) {
            throw ApiException.forbidden("FORBIDDEN", "不能授予自己未拥有的权限");
        }
    }
}
