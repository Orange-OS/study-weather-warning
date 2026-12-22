package com.example.weatherwarning.base.system;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/system/users")
@RequiredArgsConstructor
public class SystemUserController {

    private final UserService userService;

    @GetMapping
    @SaCheckPermission("system:user:query")
    public SystemDtos.PageResult<SystemDtos.UserView> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return userService.page(keyword, page, size);
    }

    @PostMapping
    @SaCheckPermission("system:user:create")
    public SystemDtos.UserView create(@Valid @RequestBody SystemDtos.UserCreateRequest request) {
        return userService.create(request);
    }

    @PutMapping("/{userId}")
    @SaCheckPermission("system:user:update")
    public SystemDtos.UserView update(@PathVariable Long userId,
                                      @Valid @RequestBody SystemDtos.UserUpdateRequest request) {
        return userService.update(StpUtil.getLoginIdAsLong(), userId, request);
    }

    @DeleteMapping("/{userId}")
    @SaCheckPermission("system:user:delete")
    public void delete(@PathVariable Long userId) {
        userService.delete(StpUtil.getLoginIdAsLong(), userId);
    }

    @PutMapping("/{userId}/roles")
    @SaCheckPermission("system:user:assign-role")
    public SystemDtos.UserView assignRoles(@PathVariable Long userId,
                                           @Valid @RequestBody SystemDtos.UserRolesRequest request) {
        return userService.assignRoles(StpUtil.getLoginIdAsLong(), userId, request);
    }

    @PutMapping("/{userId}/password/reset")
    @SaCheckPermission("system:user:reset-password")
    public void resetPassword(@PathVariable Long userId,
                              @Valid @RequestBody SystemDtos.ResetPasswordRequest request) {
        userService.resetPassword(StpUtil.getLoginIdAsLong(), userId, request);
    }

    @GetMapping("/role-options")
    @SaCheckPermission("system:user:assign-role")
    public List<AuthDtos.RoleBrief> roleOptions() {
        return userService.roleOptions();
    }
}
