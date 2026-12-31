package com.spm.course.service;

/** 课程模块对外提供的只读访问判定结果。 */
public record CourseAccessDecision(
        boolean courseExists,
        boolean canManageCourse,
        boolean canTeach,
        boolean canView,
        boolean canAttempt) {
}
