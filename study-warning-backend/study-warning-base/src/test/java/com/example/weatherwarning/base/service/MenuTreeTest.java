package com.example.weatherwarning.base.service;

import com.example.weatherwarning.base.dto.AuthDtos;
import com.example.weatherwarning.base.entity.SysMenu;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuTreeTest {

    @Test
    void normalRoleOnlySeesGrantedPagesAndAncestorDirectories() {
        List<SysMenu> menus = Arrays.asList(
                menu(1L, null, "group", null, 1),
                menu(2L, 1L, "users", "admin-users", 1),
                menu(3L, 1L, "roles", "admin-roles", 1)
        );

        List<AuthDtos.MenuNode> tree = MenuTree.buildAccessible(menus,
                new HashSet<>(Collections.singletonList(2L)), false);

        assertEquals(1, tree.size());
        assertEquals("group", tree.get(0).getCode());
        assertEquals(1, tree.get(0).getChildren().size());
        assertEquals("admin-users", tree.get(0).getChildren().get(0).getRouteName());
    }

    @Test
    void disabledParentHidesItsGrantedChildren() {
        List<SysMenu> menus = Arrays.asList(
                menu(1L, null, "group", null, 0),
                menu(2L, 1L, "users", "admin-users", 1)
        );

        List<AuthDtos.MenuNode> tree = MenuTree.buildAccessible(menus,
                new HashSet<>(Collections.singletonList(2L)), false);

        assertTrue(tree.isEmpty());
    }

    @Test
    void superAdminSeesDisabledMenusSoItCannotLockItselfOut() {
        List<SysMenu> menus = Arrays.asList(
                menu(1L, null, "users", "admin-users", 0),
                menu(2L, null, "roles", "admin-roles", 1)
        );

        List<AuthDtos.MenuNode> tree = MenuTree.buildAccessible(menus, Collections.emptySet(), true);

        assertEquals(2, tree.size());
    }

    @Test
    void managementTreeKeepsDisabledNodes() {
        List<SysMenu> menus = Arrays.asList(
                menu(1L, null, "users", "admin-users", 0)
        );

        List<AuthDtos.MenuNode> tree = MenuTree.buildAll(menus);

        assertEquals(1, tree.size());
        assertEquals(0, tree.get(0).getEnabled());
    }

    @Test
    void grantedScreenEntryWithoutRouteIsKept() {
        SysMenu screen = menu(9L, null, "screen.service", null, 1);
        screen.setScope("SCREEN");

        List<AuthDtos.MenuNode> tree = MenuTree.buildAccessible(
                Collections.singletonList(screen),
                new HashSet<>(Collections.singletonList(9L)), false);

        assertEquals(1, tree.size());
        assertEquals("screen.service", tree.get(0).getCode());
        assertEquals("SCREEN", tree.get(0).getScope());
    }

    private SysMenu menu(Long id, Long parentId, String code, String routeName, int enabled) {
        SysMenu menu = new SysMenu();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setCode(code);
        menu.setName(code);
        menu.setRouteName(routeName);
        menu.setEnabled(enabled);
        menu.setSortNo(0);
        return menu;
    }
}
