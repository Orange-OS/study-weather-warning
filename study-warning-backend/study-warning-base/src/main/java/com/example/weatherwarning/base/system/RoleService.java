package com.example.weatherwarning.base.system;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.dto.SystemDtos;
import com.example.weatherwarning.base.entity.SysMenu;
import com.example.weatherwarning.base.entity.SysPermission;
import com.example.weatherwarning.base.entity.SysRole;
import com.example.weatherwarning.base.entity.SysRoleMenu;
import com.example.weatherwarning.base.entity.SysRolePermission;
import com.example.weatherwarning.base.entity.SysUserRole;
import com.example.weatherwarning.base.mapper.SysMenuMapper;
import com.example.weatherwarning.base.mapper.SysPermissionMapper;
import com.example.weatherwarning.base.mapper.SysRoleMapper;
import com.example.weatherwarning.base.mapper.SysRoleMenuMapper;
import com.example.weatherwarning.base.mapper.SysRolePermissionMapper;
import com.example.weatherwarning.base.mapper.SysUserRoleMapper;
import com.example.weatherwarning.base.service.AuthzService;
import com.example.weatherwarning.base.service.MenuTree;
import com.example.weatherwarning.base.service.RoleGrantLookup;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RoleService {

    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final SysPermissionMapper permissionMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysRolePermissionMapper rolePermissionMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final AuthzService authzService;
    private final RoleGrantLookup roleGrantLookup;

    public List<SystemDtos.RoleView> list() {
        return roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                        .orderByAsc(SysRole::getSortNo)
                        .orderByAsc(SysRole::getId))
                .stream()
                .map(this::toView)
                .collect(Collectors.toList());
    }

    @Transactional
    public SystemDtos.RoleView create(SystemDtos.RoleCreateRequest request) {
        String code = request.getCode().trim();
        if (AuthzService.SUPER_ADMIN.equals(code)) {
            throw ApiException.badRequest("super_admin 是保留角色编码");
        }
        if (roleMapper.selectCount(Wrappers.<SysRole>lambdaQuery().eq(SysRole::getCode, code)) > 0) {
            throw ApiException.conflict("角色编码已存在");
        }
        SysRole role = new SysRole();
        role.setCode(code);
        role.setName(request.getName().trim());
        role.setSortNo(request.getSortNo() == null ? 0 : request.getSortNo());
        role.setEnabled(request.getEnabled() == null || request.getEnabled() ? 1 : 0);
        roleMapper.insert(role);
        return toView(roleMapper.selectById(role.getId()));
    }

    @Transactional
    public SystemDtos.RoleView update(Long actorId, Long roleId, SystemDtos.RoleUpdateRequest request) {
        SysRole role = requireRole(roleId);
        ensureCanManageRole(actorId, role);
        if (isBuiltin(role) && request.getEnabled() != null && !request.getEnabled()) {
            throw ApiException.badRequest("不能停用超级管理员角色");
        }
        role.setName(request.getName().trim());
        if (request.getSortNo() != null) {
            role.setSortNo(request.getSortNo());
        }
        if (request.getEnabled() != null) {
            role.setEnabled(request.getEnabled() ? 1 : 0);
        }
        roleMapper.updateById(role);
        return toView(roleMapper.selectById(roleId));
    }

    @Transactional
    public void delete(Long actorId, Long roleId) {
        SysRole role = requireRole(roleId);
        if (isBuiltin(role)) {
            throw ApiException.badRequest("不能删除超级管理员角色");
        }
        ensureCanManageRole(actorId, role);
        long userCount = userRoleMapper.selectCount(
                Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getRoleId, roleId));
        if (userCount > 0) {
            throw ApiException.conflict("仍有用户使用该角色，请先解除用户角色关系");
        }
        roleMenuMapper.delete(Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getRoleId, roleId));
        rolePermissionMapper.delete(
                Wrappers.<SysRolePermission>lambdaQuery().eq(SysRolePermission::getRoleId, roleId));
        roleMapper.deleteById(roleId);
    }

    @Transactional
    public void assignMenus(Long actorId, Long roleId, SystemDtos.RoleMenusRequest request) {
        SysRole role = requireRole(roleId);
        ensureCanManageRole(actorId, role);
        ensureNotBuiltin(role);
        Set<Long> menuIds = normalizeIds(request.getMenuIds(), "菜单");
        if (!menuIds.isEmpty()) {
            List<SysMenu> menus = menuMapper.selectBatchIds(menuIds);
            if (menus.size() != menuIds.size()) {
                throw ApiException.badRequest("包含不存在的菜单");
            }
        }
        roleMenuMapper.delete(Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getRoleId, roleId));
        for (Long menuId : menuIds) {
            roleMenuMapper.insert(new SysRoleMenu(roleId, menuId));
        }
    }

    @Transactional
    public void assignPermissions(Long actorId, Long roleId, SystemDtos.RolePermissionsRequest request) {
        SysRole role = requireRole(roleId);
        ensureCanManageRole(actorId, role);
        ensureNotBuiltin(role);
        Set<Long> permissionIds = normalizeIds(request.getPermissionIds(), "权限");
        Set<String> targetCodes = new LinkedHashSet<>();
        if (!permissionIds.isEmpty()) {
            List<SysPermission> permissions = permissionMapper.selectBatchIds(permissionIds);
            if (permissions.size() != permissionIds.size()) {
                throw ApiException.badRequest("包含不存在的权限");
            }
            targetCodes = permissions.stream().map(SysPermission::getCode)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }
        authzService.ensurePermissionSubset(actorId, targetCodes);
        rolePermissionMapper.delete(
                Wrappers.<SysRolePermission>lambdaQuery().eq(SysRolePermission::getRoleId, roleId));
        for (Long permissionId : permissionIds) {
            rolePermissionMapper.insert(new SysRolePermission(roleId, permissionId));
        }
    }

    public List<com.example.weatherwarning.base.dto.AuthDtos.MenuNode> menuOptions() {
        return MenuTree.buildAll(menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId)));
    }

    public List<SysPermission> permissionOptions() {
        return permissionMapper.selectList(Wrappers.<SysPermission>lambdaQuery()
                .orderByAsc(SysPermission::getModule)
                .orderByAsc(SysPermission::getSortNo)
                .orderByAsc(SysPermission::getId));
    }

    private void ensureCanManageRole(Long actorId, SysRole role) {
        if (isBuiltin(role)) {
            if (!authzService.isSuperAdmin(actorId)) {
                throw ApiException.forbidden("FORBIDDEN", "只有超级管理员可以维护超级管理员角色");
            }
            return;
        }
        Set<String> roleCodes = roleGrantLookup.permissionCodesForRoles(Collections.singleton(role.getId()));
        authzService.ensurePermissionSubset(actorId, roleCodes);
    }

    private void ensureNotBuiltin(SysRole role) {
        if (isBuiltin(role)) {
            throw ApiException.badRequest("超级管理员角色自动拥有全部菜单和权限，不能手工调整");
        }
    }

    private boolean isBuiltin(SysRole role) {
        return AuthzService.SUPER_ADMIN.equals(role.getCode());
    }

    private SysRole requireRole(Long roleId) {
        SysRole role = roleMapper.selectById(roleId);
        if (role == null) {
            throw ApiException.notFound("角色不存在");
        }
        return role;
    }

    private Set<Long> normalizeIds(Set<Long> ids, String field) {
        if (ids == null) {
            throw ApiException.badRequest("请选择" + field);
        }
        Set<Long> result = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id == null) {
                throw ApiException.badRequest("包含无效的" + field);
            }
            result.add(id);
        }
        return result;
    }

    private SystemDtos.RoleView toView(SysRole role) {
        boolean builtin = isBuiltin(role);
        List<Long> menuIds;
        List<Long> permissionIds;
        if (builtin) {
            menuIds = menuMapper.selectList(null).stream().map(SysMenu::getId).collect(Collectors.toList());
            permissionIds = permissionMapper.selectList(null).stream()
                    .map(SysPermission::getId).collect(Collectors.toList());
        } else {
            menuIds = roleMenuMapper.selectList(
                            Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getRoleId, role.getId()))
                    .stream().map(SysRoleMenu::getMenuId).collect(Collectors.toList());
            permissionIds = rolePermissionMapper.selectList(
                            Wrappers.<SysRolePermission>lambdaQuery()
                                    .eq(SysRolePermission::getRoleId, role.getId()))
                    .stream().map(SysRolePermission::getPermissionId).collect(Collectors.toList());
        }
        return new SystemDtos.RoleView(role.getId(), role.getCode(), role.getName(), role.getEnabled(),
                role.getSortNo(), builtin, menuIds, permissionIds);
    }
}
