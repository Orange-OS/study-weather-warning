package com.example.weatherwarning.base.service;

import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.entity.SysRole;
import com.example.weatherwarning.base.mapper.SysRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

@Component
@RequiredArgsConstructor
public class SuperAdminGuard {

    private final SysRoleMapper roleMapper;
    private final AuthzService authzService;

    public boolean containsEnabledSuperAdmin(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return false;
        }
        List<SysRole> roles = roleMapper.selectBatchIds(roleIds);
        return roles.stream().anyMatch(role -> AuthzService.SUPER_ADMIN.equals(role.getCode())
                && role.getEnabled() != null && role.getEnabled() == 1);
    }

    /**
     * 在停用、删除用户或撤销用户角色前调用，保证系统仍保留一个启用的超级管理员。
     */
    public void ensureNotRemovingLastSuperAdmin(Long userId, boolean willHoldSuperAdmin) {
        if (willHoldSuperAdmin || !authzService.isSuperAdmin(userId)) {
            return;
        }
        if (roleMapper.countOtherEnabledSuperAdmins(userId) == 0) {
            throw ApiException.conflict("必须保留至少一个启用的超级管理员");
        }
    }
}
