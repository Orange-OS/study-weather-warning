package com.example.weatherwarning.base.system;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.dto.SystemDtos;
import com.example.weatherwarning.base.entity.SysPermission;
import com.example.weatherwarning.base.entity.SysRolePermission;
import com.example.weatherwarning.base.mapper.SysPermissionMapper;
import com.example.weatherwarning.base.mapper.SysRolePermissionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PermissionService {

    private final SysPermissionMapper permissionMapper;
    private final SysRolePermissionMapper rolePermissionMapper;

    public List<SysPermission> list() {
        return permissionMapper.selectList(Wrappers.<SysPermission>lambdaQuery()
                .orderByAsc(SysPermission::getModule)
                .orderByAsc(SysPermission::getSortNo)
                .orderByAsc(SysPermission::getId));
    }

    @Transactional
    public void create(SystemDtos.PermissionCreateRequest request) {
        String code = request.getCode().trim();
        if (permissionMapper.selectCount(Wrappers.<SysPermission>lambdaQuery()
                .eq(SysPermission::getCode, code)) > 0) {
            throw ApiException.conflict("权限标识已存在");
        }
        SysPermission permission = new SysPermission();
        permission.setCode(code);
        permission.setName(request.getName().trim());
        permission.setModule(request.getModule().trim());
        permission.setDescription(trimToNull(request.getDescription()));
        permission.setSortNo(request.getSortNo() == null ? 0 : request.getSortNo());
        permission.setEnabled(request.getEnabled() == null || request.getEnabled() ? 1 : 0);
        permissionMapper.insert(permission);
    }

    @Transactional
    public void update(Long permissionId, SystemDtos.PermissionUpdateRequest request) {
        SysPermission permission = requirePermission(permissionId);
        permission.setName(request.getName().trim());
        permission.setModule(request.getModule().trim());
        permission.setDescription(trimToNull(request.getDescription()));
        if (request.getSortNo() != null) {
            permission.setSortNo(request.getSortNo());
        }
        if (request.getEnabled() != null) {
            permission.setEnabled(request.getEnabled() ? 1 : 0);
        }
        permissionMapper.updateById(permission);
    }

    @Transactional
    public void delete(Long permissionId) {
        requirePermission(permissionId);
        long roleCount = rolePermissionMapper.selectCount(
                Wrappers.<SysRolePermission>lambdaQuery().eq(SysRolePermission::getPermissionId, permissionId));
        if (roleCount > 0) {
            throw ApiException.conflict("仍有角色绑定该权限，请先解除授权");
        }
        permissionMapper.deleteById(permissionId);
    }

    private SysPermission requirePermission(Long permissionId) {
        SysPermission permission = permissionMapper.selectById(permissionId);
        if (permission == null) {
            throw ApiException.notFound("权限不存在");
        }
        return permission;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
