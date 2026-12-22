package com.example.weatherwarning.base.system;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.example.weatherwarning.base.dto.AuthDtos;
import com.example.weatherwarning.base.dto.SystemDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/system/menus")
@RequiredArgsConstructor
public class SystemMenuController {

    private final MenuService menuService;

    @GetMapping
    @SaCheckPermission("system:menu:query")
    public List<AuthDtos.MenuNode> tree() {
        return menuService.tree();
    }

    @PostMapping
    @SaCheckPermission("system:menu:create")
    public void create(@Valid @RequestBody SystemDtos.MenuCreateRequest request) {
        menuService.create(request);
    }

    @PutMapping("/{menuId}")
    @SaCheckPermission("system:menu:update")
    public void update(@PathVariable Long menuId,
                       @Valid @RequestBody SystemDtos.MenuUpdateRequest request) {
        menuService.update(menuId, request);
    }

    @DeleteMapping("/{menuId}")
    @SaCheckPermission("system:menu:delete")
    public void delete(@PathVariable Long menuId) {
        menuService.delete(menuId);
    }
}
