package com.example.weatherwarning.base.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import java.util.List;
import java.util.Set;

public final class AuthDtos {

    private AuthDtos() {
    }

    @Data
    public static class LoginRequest {
        @NotBlank(message = "请输入账号")
        @Size(max = 64, message = "账号长度不正确")
        private String username;

        @NotBlank(message = "请输入密码")
        @Size(max = 64, message = "密码长度不正确")
        private String password;

        private boolean rememberMe;
    }

    @Data
    public static class ChangePasswordRequest {
        @NotBlank(message = "请输入原密码")
        private String oldPassword;

        @NotBlank(message = "请输入新密码")
        private String newPassword;
    }

    @Data
    @AllArgsConstructor
    public static class UserProfile {
        private Long id;
        private String username;
        private String nickname;
        private boolean mustChangePassword;
    }

    @Data
    @AllArgsConstructor
    public static class RoleBrief {
        private Long id;
        private String code;
        private String name;
    }

    @Data
    @AllArgsConstructor
    public static class LoginResponse {
        private String token;
        private long expiresIn;
        private UserProfile user;
    }

    @Data
    @AllArgsConstructor
    public static class MenuNode {
        private Long id;
        private String code;
        private Long parentId;
        private String scope;
        private String name;
        private String routeName;
        private String icon;
        private Integer sortNo;
        private Integer enabled;
        private List<MenuNode> children;
    }

    @Data
    @AllArgsConstructor
    public static class MeResponse {
        private UserProfile user;
        private List<RoleBrief> roles;
        private Set<String> permissions;
        private List<MenuNode> menus;
    }
}
