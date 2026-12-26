package com.spm.course.service;

import java.util.List;

/** 服务端构造的只读访问主体；角色码不含 ROLE_ 前缀。 */
public record CourseAccessActor(Long userId, List<String> roleCodes) {

    public CourseAccessActor {
        roleCodes = roleCodes == null ? List.of() : List.copyOf(roleCodes);
    }
}
