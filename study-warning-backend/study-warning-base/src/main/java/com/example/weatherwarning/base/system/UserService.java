package com.example.weatherwarning.base.system;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.common.PasswordPolicy;
import com.example.weatherwarning.base.dto.AuthDtos;
import com.example.weatherwarning.base.dto.SystemDtos;
import com.example.weatherwarning.base.entity.SysRole;
import com.example.weatherwarning.base.entity.SysUser;
import com.example.weatherwarning.base.entity.SysUserRole;
import com.example.weatherwarning.base.mapper.SysRoleMapper;
import com.example.weatherwarning.base.mapper.SysUserMapper;
import com.example.weatherwarning.base.mapper.SysUserRoleMapper;
import com.example.weatherwarning.base.service.AuthzService;
import com.example.weatherwarning.base.service.RoleGrantLookup;
import com.example.weatherwarning.base.service.SuperAdminGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthzService authzService;
    private final SuperAdminGuard superAdminGuard;
    private final RoleGrantLookup roleGrantLookup;

    public SystemDtos.PageResult<SystemDtos.UserView> page(String keyword, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        LambdaQueryWrapper<SysUser> wrapper = Wrappers.<SysUser>lambdaQuery()
                .orderByAsc(SysUser::getId);
        if (StringUtils.hasText(keyword)) {
            String value = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, value).or().like(SysUser::getNickname, value));
        }
        List<SysUser> all = userMapper.selectList(wrapper);
        int from = Math.min(all.size(), (safePage - 1) * safeSize);
        int to = Math.min(all.size(), from + safeSize);
        List<SystemDtos.UserView> records = all.subList(from, to).stream()
                .map(this::toView)
                .collect(Collectors.toList());
        return new SystemDtos.PageResult<>(all.size(), safePage, safeSize, records);
    }

    @Transactional
    public SystemDtos.UserView create(SystemDtos.UserCreateRequest request) {
        String username = request.getUsername().trim();
        if (userMapper.selectCount(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username)) > 0) {
            throw ApiException.conflict("账号已存在");
        }
        PasswordPolicy.validate(request.getPassword());
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getNickname().trim());
        user.setEnabled(request.getEnabled() == null || request.getEnabled() ? 1 : 0);
        user.setMustChangePassword(1);
        userMapper.insert(user);
        return toView(userMapper.selectById(user.getId()));
    }

    @Transactional
    public SystemDtos.UserView update(Long actorId, Long userId, SystemDtos.UserUpdateRequest request) {
        SysUser user = requireUser(userId);
        boolean disabling = request.getEnabled() != null && !request.getEnabled();
        if (disabling && userId.equals(actorId)) {
            throw ApiException.badRequest("不能停用当前登录账号");
        }
        ensureCanManageTarget(actorId, userId);
        boolean wasEnabled = user.getEnabled() != null && user.getEnabled() == 1;
        if (disabling && wasEnabled) {
            superAdminGuard.ensureNotRemovingLastSuperAdmin(userId, false);
        }
        user.setNickname(request.getNickname().trim());
        user.setEnabled(request.getEnabled() ? 1 : 0);
        userMapper.updateById(user);
        if (disabling && wasEnabled) {
            StpUtil.logout(userId);
        }
        return toView(userMapper.selectById(userId));
    }

    @Transactional
    public void delete(Long actorId, Long userId) {
        if (userId.equals(actorId)) {
            throw ApiException.badRequest("不能删除当前登录账号");
        }
        requireUser(userId);
        ensureCanManageTarget(actorId, userId);
        superAdminGuard.ensureNotRemovingLastSuperAdmin(userId, false);
        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUserId, userId));
        userMapper.deleteById(userId);
        StpUtil.logout(userId);
    }

    @Transactional
    public SystemDtos.UserView assignRoles(Long actorId, Long userId, SystemDtos.UserRolesRequest request) {
        requireUser(userId);
        ensureCanManageTarget(actorId, userId);
        Set<Long> roleIds = normalizeIds(request.getRoleIds(), "角色");
        List<SysRole> roles = roleIds.isEmpty() ? Collections.emptyList() : roleMapper.selectBatchIds(roleIds);
        if (roles.size() != roleIds.size()) {
            throw ApiException.badRequest("包含不存在的角色");
        }
        boolean actorSuperAdmin = authzService.isSuperAdmin(actorId);
        if (!actorSuperAdmin && roles.stream().anyMatch(r -> AuthzService.SUPER_ADMIN.equals(r.getCode()))) {
            throw ApiException.forbidden("FORBIDDEN", "只有超级管理员可以授予超级管理员角色");
        }
        authzService.ensurePermissionSubset(actorId, roleGrantLookup.permissionCodesForRoles(roleIds));
        boolean willRemainSuperAdmin = superAdminGuard.containsEnabledSuperAdmin(roleIds);
        superAdminGuard.ensureNotRemovingLastSuperAdmin(userId, willRemainSuperAdmin);

        userRoleMapper.delete(Wrappers.<SysUserRole>lambdaQuery().eq(SysUserRole::getUserId, userId));
        for (Long roleId : roleIds) {
            userRoleMapper.insert(new SysUserRole(userId, roleId));
        }
        return toView(userMapper.selectById(userId));
    }

    @Transactional
    public void resetPassword(Long actorId, Long userId, SystemDtos.ResetPasswordRequest request) {
        if (userId.equals(actorId)) {
            throw ApiException.badRequest("请通过右上角账号菜单修改本人密码");
        }
        SysUser user = requireUser(userId);
        ensureCanManageTarget(actorId, userId);
        PasswordPolicy.validate(request.getNewPassword());
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        update.setMustChangePassword(1);
        userMapper.updateById(update);
        StpUtil.logout(userId);
    }

    public List<AuthDtos.RoleBrief> roleOptions() {
        return roleMapper.selectList(Wrappers.<SysRole>lambdaQuery()
                        .orderByAsc(SysRole::getSortNo)
                        .orderByAsc(SysRole::getId))
                .stream()
                .map(role -> new AuthDtos.RoleBrief(role.getId(), role.getCode(), role.getName()))
                .collect(Collectors.toList());
    }

    private void ensureCanManageTarget(Long actorId, Long userId) {
        if (actorId.equals(userId)) {
            return;
        }
        Set<String> targetCodes = roleGrantLookup.permissionCodesForUser(userId);
        authzService.ensurePermissionSubset(actorId, targetCodes);
    }

    private SysUser requireUser(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw ApiException.notFound("用户不存在");
        }
        return user;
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

    private SystemDtos.UserView toView(SysUser user) {
        List<AuthDtos.RoleBrief> roles = roleMapper.selectByUserId(user.getId()).stream()
                .map(role -> new AuthDtos.RoleBrief(role.getId(), role.getCode(), role.getName()))
                .collect(Collectors.toCollection(ArrayList::new));
        return new SystemDtos.UserView(user.getId(), user.getUsername(), user.getNickname(),
                user.getEnabled(), user.getMustChangePassword() != null && user.getMustChangePassword() == 1,
                user.getLastLoginAt(), user.getCreateTime(), roles);
    }
}
