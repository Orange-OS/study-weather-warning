package com.example.weatherwarning.base.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

public final class SystemDtos {

    private SystemDtos() {
    }

    public static final String USERNAME_PATTERN = "^[A-Za-z0-9_.-]{3,32}$";
    public static final String CODE_PATTERN = "^[a-z][a-z0-9_.-]{1,63}$";
    public static final String PERMISSION_PATTERN = "^[a-z][a-z0-9_-]*(:[a-z][a-z0-9_-]*)+$";
    public static final String SCOPE_PATTERN = "^(ADMIN|SCREEN)$";
    public static final String ROUTE_PATTERN = "^[a-z][a-z0-9-]*$";

    @Data
    public static class UserCreateRequest {
        @NotBlank(message = "请输入账号")
        @Pattern(regexp = USERNAME_PATTERN, message = "账号需为 3-32 位字母、数字、下划线、点或短横线")
        private String username;

        @NotBlank(message = "请输入初始密码")
        @Size(max = 64, message = "密码长度不正确")
        private String password;

        @NotBlank(message = "请输入显示名称")
        @Size(max = 64, message = "显示名称不能超过 64 个字符")
        private String nickname;

        private Boolean enabled;
    }

    @Data
    public static class UserUpdateRequest {
        @NotBlank(message = "请输入显示名称")
        @Size(max = 64, message = "显示名称不能超过 64 个字符")
        private String nickname;

        @NotNull(message = "请选择启用状态")
        private Boolean enabled;
    }

    @Data
    public static class UserRolesRequest {
        @NotNull(message = "请选择角色")
        private Set<Long> roleIds;
    }

    @Data
    public static class ResetPasswordRequest {
        @NotBlank(message = "请输入新密码")
        @Size(max = 64, message = "密码长度不正确")
        private String newPassword;
    }

    @Data
    @AllArgsConstructor
    public static class UserView {
        private Long id;
        private String username;
        private String nickname;
        private Integer enabled;
        private boolean mustChangePassword;
        private LocalDateTime lastLoginAt;
        private LocalDateTime createTime;
        private List<AuthDtos.RoleBrief> roles;
    }

    @Data
    @AllArgsConstructor
    public static class PageResult<T> {
        private long total;
        private int page;
        private int size;
        private List<T> records;
    }

    @Data
    public static class RoleCreateRequest {
        @NotBlank(message = "请输入角色编码")
        @Pattern(regexp = CODE_PATTERN, message = "角色编码需以小写字母开头，仅含小写字母、数字、下划线、点或短横线")
        @Size(max = 64, message = "角色编码不能超过 64 个字符")
        private String code;

        @NotBlank(message = "请输入角色名称")
        @Size(max = 64, message = "角色名称不能超过 64 个字符")
        private String name;

        private Integer sortNo;
        private Boolean enabled;
    }

    @Data
    public static class RoleUpdateRequest {
        @NotBlank(message = "请输入角色名称")
        @Size(max = 64, message = "角色名称不能超过 64 个字符")
        private String name;

        private Integer sortNo;
        private Boolean enabled;
    }

    @Data
    public static class RoleMenusRequest {
        @NotNull(message = "请选择菜单")
        private Set<Long> menuIds;
    }

    @Data
    public static class RolePermissionsRequest {
        @NotNull(message = "请选择权限")
        private Set<Long> permissionIds;
    }

    @Data
    @AllArgsConstructor
    public static class RoleView {
        private Long id;
        private String code;
        private String name;
        private Integer enabled;
        private Integer sortNo;
        private boolean builtin;
        private List<Long> menuIds;
        private List<Long> permissionIds;
    }

    @Data
    public static class MenuCreateRequest {
        @NotBlank(message = "请输入菜单编码")
        @Pattern(regexp = CODE_PATTERN, message = "菜单编码需以小写字母开头，仅含小写字母、数字、下划线、点或短横线")
        @Size(max = 100, message = "菜单编码不能超过 100 个字符")
        private String code;

        private Long parentId;

        @NotBlank(message = "请选择所属布局")
        @Pattern(regexp = SCOPE_PATTERN, message = "所属布局只能是 ADMIN 或 SCREEN")
        private String scope;

        @NotBlank(message = "请输入菜单名称")
        @Size(max = 64, message = "菜单名称不能超过 64 个字符")
        private String name;

        @Pattern(regexp = ROUTE_PATTERN, message = "路由名称格式不正确")
        @Size(max = 100, message = "路由名称不能超过 100 个字符")
        private String routeName;

        @Size(max = 64, message = "图标名称不能超过 64 个字符")
        private String icon;

        private Integer sortNo;
        private Boolean enabled;
    }

    @Data
    public static class MenuUpdateRequest {
        private Long parentId;

        @NotBlank(message = "请输入菜单名称")
        @Size(max = 64, message = "菜单名称不能超过 64 个字符")
        private String name;

        @Size(max = 64, message = "图标名称不能超过 64 个字符")
        private String icon;

        private Integer sortNo;
        private Boolean enabled;
    }

    @Data
    public static class PermissionCreateRequest {
        @NotBlank(message = "请输入权限标识")
        @Pattern(regexp = PERMISSION_PATTERN, message = "权限标识格式应为 模块:资源:操作")
        @Size(max = 100, message = "权限标识不能超过 100 个字符")
        private String code;

        @NotBlank(message = "请输入权限名称")
        @Size(max = 64, message = "权限名称不能超过 64 个字符")
        private String name;

        @NotBlank(message = "请输入所属模块")
        @Size(max = 64, message = "模块名称不能超过 64 个字符")
        private String module;

        @Size(max = 255, message = "说明不能超过 255 个字符")
        private String description;

        private Integer sortNo;
        private Boolean enabled;
    }

    @Data
    public static class PermissionUpdateRequest {
        @NotBlank(message = "请输入权限名称")
        @Size(max = 64, message = "权限名称不能超过 64 个字符")
        private String name;

        @NotBlank(message = "请输入所属模块")
        @Size(max = 64, message = "模块名称不能超过 64 个字符")
        private String module;

        @Size(max = 255, message = "说明不能超过 255 个字符")
        private String description;

        private Integer sortNo;
        private Boolean enabled;
    }
}
