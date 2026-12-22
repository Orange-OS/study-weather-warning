package com.example.weatherwarning.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.base.entity.SysPermission;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SysPermissionMapper extends BaseMapper<SysPermission> {

    @Select("SELECT DISTINCT p.* FROM sys_permission p " +
            "JOIN sys_role_permission rp ON rp.permission_id = p.id " +
            "JOIN sys_role r ON r.id = rp.role_id " +
            "JOIN sys_user_role ur ON ur.role_id = r.id " +
            "WHERE ur.user_id = #{userId} AND r.enabled = 1 AND p.enabled = 1 " +
            "ORDER BY p.id")
    List<SysPermission> selectEnabledByUserId(@Param("userId") Long userId);
}
