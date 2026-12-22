package com.example.weatherwarning.base.auth;

import cn.dev33.satoken.stp.SaLoginModel;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.common.PasswordPolicy;
import com.example.weatherwarning.base.config.AuthProperties;
import com.example.weatherwarning.base.dto.AuthDtos;
import com.example.weatherwarning.base.entity.SysMenu;
import com.example.weatherwarning.base.entity.SysRole;
import com.example.weatherwarning.base.entity.SysUser;
import com.example.weatherwarning.base.mapper.SysUserMapper;
import com.example.weatherwarning.base.service.AuthzService;
import com.example.weatherwarning.base.service.MenuTree;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties authProperties;
    private final LoginThrottle loginThrottle;
    private final AuthzService authzService;

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request, String clientAddress) {
        String key = throttleKey(request.getUsername(), clientAddress);
        loginThrottle.checkAllowed(key);
        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, request.getUsername().trim()));
        boolean credentialsMatch = user != null
                && user.getPasswordHash() != null
                && passwordEncoder.matches(request.getPassword(), user.getPasswordHash());
        if (!credentialsMatch || user.getEnabled() == null || user.getEnabled() != 1) {
            loginThrottle.recordFailure(key);
            throw ApiException.unauthorized("LOGIN_FAILED", "账号或密码错误");
        }
        loginThrottle.clear(key);

        long timeout = request.isRememberMe()
                ? authProperties.getRememberTimeoutSeconds()
                : authProperties.getTokenTimeoutSeconds();
        StpUtil.login(user.getId(), new SaLoginModel().setTimeout(timeout));

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(update);

        AuthDtos.UserProfile profile = profile(user);
        return new AuthDtos.LoginResponse(StpUtil.getTokenValue(), timeout, profile);
    }

    public AuthDtos.MeResponse me() {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = requireActiveUser(userId);
        List<SysRole> roles = authzService.enabledRoles(userId);
        Set<String> permissions = authzService.permissionCodes(userId);
        Set<Long> grantedIds = authzService.grantedMenus(userId).stream()
                .map(SysMenu::getId)
                .collect(Collectors.toSet());
        List<SysMenu> allMenus = authzService.allMenus();
        List<AuthDtos.MenuNode> menus = MenuTree.buildAccessible(
                allMenus, grantedIds, authzService.isSuperAdmin(userId));
        List<AuthDtos.RoleBrief> roleBriefs = roles.stream()
                .map(role -> new AuthDtos.RoleBrief(role.getId(), role.getCode(), role.getName()))
                .collect(Collectors.toList());
        return new AuthDtos.MeResponse(profile(user), roleBriefs, permissions, menus);
    }

    public void logout() {
        StpUtil.logout();
    }

    @Transactional
    public void changePassword(AuthDtos.ChangePasswordRequest request) {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = requireActiveUser(userId);
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("原密码不正确");
        }
        PasswordPolicy.validate(request.getNewPassword());
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("新密码不能与原密码相同");
        }
        updatePassword(userId, request.getNewPassword(), false);
        StpUtil.logout(userId);
    }

    private void updatePassword(Long userId, String rawPassword, boolean mustChange) {
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPasswordHash(passwordEncoder.encode(rawPassword));
        update.setMustChangePassword(mustChange ? 1 : 0);
        userMapper.updateById(update);
    }

    private SysUser requireActiveUser(long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            throw ApiException.unauthorized("ACCOUNT_DISABLED", "账号不存在或已停用");
        }
        return user;
    }

    private AuthDtos.UserProfile profile(SysUser user) {
        return new AuthDtos.UserProfile(user.getId(), user.getUsername(), user.getNickname(),
                user.getMustChangePassword() != null && user.getMustChangePassword() == 1);
    }

    private String throttleKey(String username, String address) {
        String name = username == null ? "" : username.trim().toLowerCase();
        return name + "|" + (address == null ? "" : address);
    }
}
