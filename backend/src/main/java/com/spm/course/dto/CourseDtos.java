package com.spm.course.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 课程与选课模块的对外 DTO。字段与 docs/api/openapi-v1.yaml 中的课程 Schema 对齐。
 */
public final class CourseDtos {

    private CourseDtos() {
    }

    public record CourseCreateRequest(
            String courseCode,
            String title,
            String summary,
            String description) {
    }

    public record CourseUpdateRequest(
            String title,
            String summary,
            String description,
            String status) {
    }

    public record ChapterUpsertRequest(
            Long parentId,
            String title,
            String content,
            Integer sortOrder,
            String status) {
    }

    public record TeachingTeamMemberInput(
            Long userId,
            String teamRole) {
    }

    public record TeachingTeamUpdateRequest(List<TeachingTeamMemberInput> members) {
    }

    public record EnrollmentCreateRequest(Long courseId) {
    }

    public record CourseSummaryData(
            Long id,
            String courseCode,
            String title,
            String summary,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record CourseChapterData(
            Long id,
            Long courseId,
            Long parentId,
            String title,
            String content,
            int sortOrder,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record CourseDetailData(
            Long id,
            String courseCode,
            String title,
            String summary,
            String description,
            String status,
            List<CourseChapterData> chapters,
            List<TeachingTeamMemberData> teachingTeam,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record TeachingTeamMemberData(
            Long userId,
            String username,
            String displayName,
            String teamRole) {
    }

    public record TeachingTeamData(
            Long courseId,
            List<TeachingTeamMemberData> members) {
    }

    public record EnrollmentData(
            Long id,
            Long courseId,
            Long studentId,
            OffsetDateTime enrolledAt,
            CourseSummaryData course) {
    }

    public record ChapterDeleteData(Long chapterId, boolean deleted) {
    }
}
