package com.spm.user.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SysUserRoleMapper {

    @Insert("""
            INSERT INTO sys_user_role (user_id, role_id, created_by, updated_by)
            VALUES (#{userId}, #{roleId}, #{operatorId}, #{operatorId})
            """)
    int insertAssignment(@Param("userId") Long userId, @Param("roleId") Long roleId,
                         @Param("operatorId") Long operatorId);
}
