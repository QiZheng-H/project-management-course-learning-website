package com.spm.course.dto;

import java.time.OffsetDateTime;

/**
 * 课程公告的对外 DTO，字段与 OpenAPI 的 Announcement* Schema 对齐。
 */
public final class AnnouncementDtos {

    private AnnouncementDtos() {
    }

    public record AnnouncementCreateRequest(
            Long courseId,
            String title,
            String content,
            String status,
            Boolean pinned) {
    }

    public record AnnouncementUpdateRequest(
            String title,
            String content,
            String status,
            Boolean pinned) {
    }

    public record AnnouncementPinRequest(Boolean pinned) {
    }

    public record AnnouncementData(
            Long id,
            Long courseId,
            String title,
            String content,
            String status,
            boolean pinned,
            OffsetDateTime publishedAt,
            Long createdBy,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record AnnouncementDeleteData(Long announcementId, boolean deleted) {
    }
}
