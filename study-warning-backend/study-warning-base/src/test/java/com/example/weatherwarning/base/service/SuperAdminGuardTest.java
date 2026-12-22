package com.example.weatherwarning.base.service;

import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.mapper.SysRoleMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SuperAdminGuardTest {

    @Test
    void blocksRemovingTheLastEnabledSuperAdmin() {
        SysRoleMapper roleMapper = mock(SysRoleMapper.class);
        AuthzService authzService = mock(AuthzService.class);
        when(authzService.isSuperAdmin(1L)).thenReturn(true);
        when(roleMapper.countOtherEnabledSuperAdmins(1L)).thenReturn(0);
        SuperAdminGuard guard = new SuperAdminGuard(roleMapper, authzService);

        assertThrows(ApiException.class, () -> guard.ensureNotRemovingLastSuperAdmin(1L, false));
    }

    @Test
    void allowsWhenAnotherSuperAdminRemainsOrRoleStays() {
        SysRoleMapper roleMapper = mock(SysRoleMapper.class);
        AuthzService authzService = mock(AuthzService.class);
        when(authzService.isSuperAdmin(1L)).thenReturn(true);
        when(roleMapper.countOtherEnabledSuperAdmins(1L)).thenReturn(1);
        SuperAdminGuard guard = new SuperAdminGuard(roleMapper, authzService);

        assertDoesNotThrow(() -> guard.ensureNotRemovingLastSuperAdmin(1L, false));
        assertDoesNotThrow(() -> guard.ensureNotRemovingLastSuperAdmin(1L, true));
    }
}
