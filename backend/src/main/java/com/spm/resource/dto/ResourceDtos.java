package com.spm.resource.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 课程资源与分片上传的对外 DTO，字段与 OpenAPI 的 Resource* Schema 对齐。
 */
public final class ResourceDtos {

    private ResourceDtos() {
    }

    public record ResourcePolicyData(
            List<String> allowedExtensions,
            long maxFileSizeBytes,
            long chunkSizeBytes) {
    }

    public record ResourceData(
            Long id,
            Long courseId,
            String title,
            String description,
            String fileName,
            String extension,
            String mimeType,
            long fileSize,
            String sha256,
            String status,
            Long createdBy,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }

    public record ResourceUpdateRequest(
            String title,
            String description,
            String status) {
    }

    public record ResourceDeleteData(Long resourceId, boolean deleted) {
    }

    public record ResourceUploadInitRequest(
            Long courseId,
            String title,
            String description,
            String fileName,
            Long fileSize,
            String sha256) {
    }

    public record ResourceUploadData(
            Long uploadId,
            Long courseId,
            String title,
            String description,
            String fileName,
            String extension,
            long fileSize,
            String sha256,
            String status,
            long chunkSize,
            int totalParts,
            List<Integer> uploadedParts,
            long uploadedBytes,
            Long resourceId,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime finishedAt) {
    }
}
