package com.example.weatherwarning.base.auth;

import cn.dev33.satoken.stp.StpUtil;
import com.example.weatherwarning.base.common.ApiException;
import com.example.weatherwarning.base.entity.SysUser;
import com.example.weatherwarning.base.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 在权限注解之前校验登录、账号状态和必须改密限制。
 */
@Component
@RequiredArgsConstructor
public class AccountGuardInterceptor implements HandlerInterceptor {

    private static final Set<String> ALLOWED_WHEN_PASSWORD_MUST_CHANGE = new HashSet<>(Arrays.asList(
            "/api/auth/me", "/api/auth/password", "/api/auth/logout"
    ));

    private final SysUserMapper userMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        StpUtil.checkLogin();
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userMapper.selectById(userId);
        if (user == null || user.getEnabled() == null || user.getEnabled() != 1) {
            StpUtil.logout(userId);
            throw ApiException.unauthorized("ACCOUNT_DISABLED", "账号不存在或已停用");
        }
        boolean mustChange = user.getMustChangePassword() != null && user.getMustChangePassword() == 1;
        if (mustChange && !ALLOWED_WHEN_PASSWORD_MUST_CHANGE.contains(request.getServletPath())) {
            throw ApiException.forbidden("PASSWORD_CHANGE_REQUIRED", "请先修改初始密码");
        }
        return true;
    }
}
