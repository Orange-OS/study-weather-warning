package com.example.weatherwarning.base.service;

import com.example.weatherwarning.base.dto.AuthDtos;
import com.example.weatherwarning.base.entity.SysMenu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 菜单树只负责整理导航结构，不承担 API 授权。
 */
public final class MenuTree {

    private static final Comparator<SysMenu> ORDER = Comparator
            .comparing((SysMenu m) -> m.getSortNo() == null ? 0 : m.getSortNo())
            .thenComparing(SysMenu::getId);

    private MenuTree() {
    }

    public static List<AuthDtos.MenuNode> buildAll(List<SysMenu> menus) {
        return build(menus, null, true, true);
    }

    public static List<AuthDtos.MenuNode> buildAccessible(List<SysMenu> allMenus, Set<Long> grantedIds, boolean superAdmin) {
        return build(allMenus, grantedIds, superAdmin, superAdmin);
    }

    private static List<AuthDtos.MenuNode> build(List<SysMenu> menus, Set<Long> grantedIds,
                                                 boolean includeAll, boolean includeDisabled) {
        List<SysMenu> ordered = new ArrayList<>(menus);
        ordered.sort(ORDER);
        Map<Long, SysMenu> byId = new LinkedHashMap<>();
        for (SysMenu menu : ordered) {
            if (menu.getId() != null) {
                byId.put(menu.getId(), menu);
            }
        }
        Map<Long, List<SysMenu>> children = new HashMap<>();
        List<SysMenu> roots = new ArrayList<>();
        for (SysMenu menu : ordered) {
            if (menu.getParentId() == null) {
                roots.add(menu);
            } else if (byId.containsKey(menu.getParentId())) {
                children.computeIfAbsent(menu.getParentId(), key -> new ArrayList<>()).add(menu);
            }
        }
        List<AuthDtos.MenuNode> result = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (SysMenu root : roots) {
            AuthDtos.MenuNode node = buildNode(root, children, grantedIds, includeAll, includeDisabled, visited);
            if (node != null) {
                result.add(node);
            }
        }
        return result;
    }

    private static AuthDtos.MenuNode buildNode(SysMenu menu, Map<Long, List<SysMenu>> children,
                                               Set<Long> grantedIds, boolean includeAll,
                                               boolean includeDisabled, Set<Long> visited) {
        if (!visited.add(menu.getId())) {
            return null;
        }
        if (!includeDisabled && (menu.getEnabled() == null || menu.getEnabled() != 1)) {
            return null;
        }
        List<AuthDtos.MenuNode> childNodes = new ArrayList<>();
        for (SysMenu child : children.getOrDefault(menu.getId(), new ArrayList<>())) {
            AuthDtos.MenuNode node = buildNode(child, children, grantedIds, includeAll, includeDisabled, visited);
            if (node != null) {
                childNodes.add(node);
            }
        }
        boolean grantedHere = grantedIds != null && grantedIds.contains(menu.getId());
        // 大屏入口允许没有页面路由（待接入的大屏卡片），因此授权节点即使没有子节点也要保留。
        boolean keepSelf = includeAll || grantedHere;
        if (!keepSelf && childNodes.isEmpty()) {
            return null;
        }
        return toNode(menu, childNodes);
    }

    public static AuthDtos.MenuNode toNode(SysMenu menu, List<AuthDtos.MenuNode> children) {
        return new AuthDtos.MenuNode(menu.getId(), menu.getCode(), menu.getParentId(), menu.getScope(), menu.getName(),
                menu.getRouteName(), menu.getIcon(), menu.getSortNo(), menu.getEnabled(), children);
    }
}
