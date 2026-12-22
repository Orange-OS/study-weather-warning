package com.example.weatherwarning.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.weatherwarning.base.entity.SysRole;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SysRoleMapper extends BaseMapper<SysRole> {

    @Select("SELECT r.* FROM sys_role r " +
            "JOIN sys_user_role ur ON ur.role_id = r.id " +
            "WHERE ur.user_id = #{userId} AND r.enabled = 1 " +
            "ORDER BY r.sort_no, r.id")
    List<SysRole> selectEnabledByUserId(@Param("userId") Long userId);

    @Select("SELECT r.* FROM sys_role r " +
            "JOIN sys_user_role ur ON ur.role_id = r.id " +
            "WHERE ur.user_id = #{userId} " +
            "ORDER BY r.sort_no, r.id")
    List<SysRole> selectByUserId(@Param("userId") Long userId);

    @Select("SELECT COUNT(DISTINCT u.id) FROM sys_user u " +
            "JOIN sys_user_role ur ON ur.user_id = u.id " +
            "JOIN sys_role r ON r.id = ur.role_id " +
            "WHERE u.enabled = 1 AND r.enabled = 1 AND r.code = 'super_admin' AND u.id <> #{userId}")
    int countOtherEnabledSuperAdmins(@Param("userId") Long userId);
}
