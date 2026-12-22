package com.example.weatherwarning.base.service;

import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.entity.SysPermission;
import com.example.weatherwarning.base.entity.SysRole;
import com.example.weatherwarning.base.mapper.SysMenuMapper;
import com.example.weatherwarning.base.mapper.SysPermissionMapper;
import com.example.weatherwarning.base.mapper.SysRoleMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthzServiceTest {

    private SysRoleMapper roleMapper;
    private SysPermissionMapper permissionMapper;
    private AuthzService authzService;

    @BeforeEach
    void setUp() {
        roleMapper = mock(SysRoleMapper.class);
        permissionMapper = mock(SysPermissionMapper.class);
        authzService = new AuthzService(roleMapper, permissionMapper, mock(SysMenuMapper.class));
    }

    @Test
    void superAdminGetsWildcardEvenWhenPermissionsAreDisabled() {
        when(roleMapper.selectEnabledByUserId(1L)).thenReturn(Collections.singletonList(role("super_admin")));

        Set<String> codes = authzService.permissionCodes(1L);

        assertEquals(Collections.singleton("*"), codes);
    }

    @Test
    void normalRoleGetsOnlyEnabledGrantedPermissionsFromMapper() {
        when(roleMapper.selectEnabledByUserId(2L)).thenReturn(Collections.singletonList(role("operator")));
        SysPermission permission = new SysPermission();
        permission.setCode("system:user:query");
        when(permissionMapper.selectEnabledByUserId(2L)).thenReturn(Collections.singletonList(permission));

        Set<String> codes = authzService.permissionCodes(2L);

        assertTrue(codes.contains("system:user:query"));
        assertEquals(1, codes.size());
    }

    @Test
    void nonSuperAdminCannotGrantPermissionItDoesNotHold() {
        when(roleMapper.selectEnabledByUserId(3L)).thenReturn(Collections.singletonList(role("operator")));
        SysPermission own = new SysPermission();
        own.setCode("system:user:query");
        when(permissionMapper.selectEnabledByUserId(3L)).thenReturn(Collections.singletonList(own));

        assertThrows(ApiException.class, () -> authzService.ensurePermissionSubset(3L,
                new HashSet<>(Arrays.asList("system:user:query", "system:user:delete"))));
    }

    @Test
    void nonSuperAdminCanGrantPermissionSubset() {
        when(roleMapper.selectEnabledByUserId(4L)).thenReturn(Collections.singletonList(role("operator")));
        SysPermission own = new SysPermission();
        own.setCode("system:user:query");
        when(permissionMapper.selectEnabledByUserId(4L)).thenReturn(Collections.singletonList(own));

        authzService.ensurePermissionSubset(4L, Collections.singleton("system:user:query"));
    }

    private SysRole role(String code) {
        SysRole role = new SysRole();
        role.setCode(code);
        role.setEnabled(1);
        return role;
    }
}
