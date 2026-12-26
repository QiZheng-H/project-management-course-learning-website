package com.spm.course.service;

/** 1.3.2 对外提供的跨模块课程访问只读接口（B-05）。 */
public interface CourseAccessService {

    CourseAccessDecision evaluate(Long courseId, CourseAccessActor actor);

    /** 返回课程展示标题；不存在时返回 null。用于成绩查询等只读展示，不暴露课程表实体。 */
    String courseTitle(Long courseId);
}
