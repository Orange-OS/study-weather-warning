package com.example.weatherwarning.base.system;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.dto.AuthDtos;
import com.example.weatherwarning.base.dto.SystemDtos;
import com.example.weatherwarning.base.entity.SysMenu;
import com.example.weatherwarning.base.entity.SysRoleMenu;
import com.example.weatherwarning.base.mapper.SysMenuMapper;
import com.example.weatherwarning.base.mapper.SysRoleMenuMapper;
import com.example.weatherwarning.base.service.MenuTree;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MenuService {

    private final SysMenuMapper menuMapper;
    private final SysRoleMenuMapper roleMenuMapper;

    public List<AuthDtos.MenuNode> tree() {
        return MenuTree.buildAll(allMenus());
    }

    @Transactional
    public void create(SystemDtos.MenuCreateRequest request) {
        String code = request.getCode().trim();
        if (menuMapper.selectCount(Wrappers.<SysMenu>lambdaQuery().eq(SysMenu::getCode, code)) > 0) {
            throw ApiException.conflict("菜单编码已存在");
        }
        Long parentId = request.getParentId() != null && request.getParentId() == 0 ? null : request.getParentId();
        if ("SCREEN".equals(request.getScope()) && parentId != null) {
            throw ApiException.badRequest("大屏菜单是独立入口，不支持分组");
        }
        SysMenu parent = resolveParent(parentId, null, request.getScope());
        String routeName = StringUtils.hasText(request.getRouteName()) ? request.getRouteName().trim() : null;
        if (routeName != null && menuMapper.selectCount(Wrappers.<SysMenu>lambdaQuery()
                .eq(SysMenu::getScope, request.getScope())
                .eq(SysMenu::getRouteName, routeName)) > 0) {
            throw ApiException.conflict("该布局下已存在相同路由的菜单");
        }
        SysMenu menu = new SysMenu();
        menu.setCode(code);
        menu.setParentId(parent == null ? null : parent.getId());
        menu.setScope(request.getScope());
        menu.setName(request.getName().trim());
        menu.setRouteName(routeName);
        menu.setIcon(trimToNull(request.getIcon()));
        menu.setSortNo(request.getSortNo() == null ? 0 : request.getSortNo());
        menu.setEnabled(request.getEnabled() == null || request.getEnabled() ? 1 : 0);
        menuMapper.insert(menu);
    }

    @Transactional
    public void update(Long menuId, SystemDtos.MenuUpdateRequest request) {
        SysMenu menu = requireMenu(menuId);
        Long newParentId = request.getParentId() != null && request.getParentId() == 0 ? null : request.getParentId();
        if ("SCREEN".equals(menu.getScope()) && newParentId != null) {
            throw ApiException.badRequest("大屏菜单是独立入口，不支持分组");
        }
        SysMenu parent = resolveParent(newParentId, menu, menu.getScope());
        if (parent != null && isDescendant(parent, menu)) {
            throw ApiException.badRequest("不能把菜单移动到自己的子菜单下");
        }
        menu.setParentId(parent == null ? null : parent.getId());
        menu.setName(request.getName().trim());
        menu.setIcon(trimToNull(request.getIcon()));
        if (request.getSortNo() != null) {
            menu.setSortNo(request.getSortNo());
        }
        if (request.getEnabled() != null) {
            menu.setEnabled(request.getEnabled() ? 1 : 0);
        }
        menuMapper.updateById(menu);
    }

    @Transactional
    public void delete(Long menuId) {
        requireMenu(menuId);
        long childCount = menuMapper.selectCount(
                Wrappers.<SysMenu>lambdaQuery().eq(SysMenu::getParentId, menuId));
        if (childCount > 0) {
            throw ApiException.conflict("请先删除该菜单下的子菜单");
        }
        long roleCount = roleMenuMapper.selectCount(
                Wrappers.<SysRoleMenu>lambdaQuery().eq(SysRoleMenu::getMenuId, menuId));
        if (roleCount > 0) {
            throw ApiException.conflict("仍有角色绑定该菜单，请先解除授权");
        }
        menuMapper.deleteById(menuId);
    }

    private SysMenu resolveParent(Long parentId, SysMenu self, String scope) {
        if (parentId == null) {
            return null;
        }
        if (self != null && parentId.equals(self.getId())) {
            throw ApiException.badRequest("菜单不能作为自己的父级");
        }
        SysMenu parent = menuMapper.selectById(parentId);
        if (parent == null) {
            throw ApiException.badRequest("父菜单不存在");
        }
        if (!scope.equals(parent.getScope())) {
            throw ApiException.badRequest("父菜单与当前菜单必须属于同一布局");
        }
        if (StringUtils.hasText(parent.getRouteName())) {
            throw ApiException.badRequest("页面菜单不能作为父级，请选择目录");
        }
        return parent;
    }

    private boolean isDescendant(SysMenu candidate, SysMenu menu) {
        Map<Long, SysMenu> byId = new HashMap<>();
        for (SysMenu item : allMenus()) {
            byId.put(item.getId(), item);
        }
        Set<Long> visited = new HashSet<>();
        SysMenu current = candidate;
        while (current != null && visited.add(current.getId())) {
            if (menu.getId().equals(current.getId())) {
                return true;
            }
            current = current.getParentId() == null ? null : byId.get(current.getParentId());
        }
        return false;
    }

    private List<SysMenu> allMenus() {
        return menuMapper.selectList(Wrappers.<SysMenu>lambdaQuery()
                .orderByAsc(SysMenu::getSortNo)
                .orderByAsc(SysMenu::getId));
    }

    private SysMenu requireMenu(Long menuId) {
        SysMenu menu = menuMapper.selectById(menuId);
        if (menu == null) {
            throw ApiException.notFound("菜单不存在");
        }
        return menu;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
