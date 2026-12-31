package com.spm.resource.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.service.CourseAccessActor;
import com.spm.course.service.CourseAccessDecision;
import com.spm.course.service.CourseAccessService;
import com.spm.resource.dto.ResourceDtos.ResourceUploadData;
import com.spm.resource.dto.ResourceDtos.ResourceUploadInitRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 分片上传与断点续传。
 *
 * <p>协议：init → 补传 uploadedParts 之外的 PUT parts/{n} → complete。同一上传人再次用相同
 * 课程/文件名/大小/SHA-256/chunkSize init 时复用尚未完成的会话并返回已有分片，因此页面刷新或
 * 重新选择同一文件后只补缺失分片。相同内容已有可用 blob 时直接创建资源元数据（秒传）。</p>
 */
@Service
public class ResourceUploadService {

    private static final Pattern SHA256 = Pattern.compile("^[0-9a-fA-F]{64}$");
    private static final int MAX_PARTS = 100_000;
    private static final int MAX_DESCRIPTION_LENGTH = 2000;
    private static final String UPLOADING = "UPLOADING";
    private static final String COMPLETED = "COMPLETED";
    private static final String CANCELLED = "CANCELLED";

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccessService courseAccessService;
    private final ResourceFileStore fileStore;

    public ResourceUploadService(JdbcTemplate jdbcTemplate, CourseAccessService courseAccessService,
                                 ResourceFileStore fileStore) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseAccessService = courseAccessService;
        this.fileStore = fileStore;
    }

    @Transactional
    public ResourceUploadData init(UserPrincipal principal, ResourceUploadInitRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        if (request.courseId() == null || request.courseId() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        requireTeach(principal, request.courseId());
        String title = normalizeTitle(request.title());
        String description = normalizeDescription(request.description());
        if (request.fileSize() == null || request.fileSize() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "fileSize 必须是正整数");
        }
        if (request.fileSize() > fileStore.maxFileSizeBytes()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "文件大小不能超过 " + fileStore.maxFileSizeBytes() + " 字节");
        }
        String sha256 = normalizeSha256(request.sha256());
        String fileName = fileStore.sanitizeFileName(request.fileName());
        String extension = fileStore.requireSupportedExtension(fileName);
        long chunkSize = fileStore.chunkSizeBytes();
        long totalPartsLong = (request.fileSize() - 1) / chunkSize + 1;
        if (totalPartsLong > MAX_PARTS) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "分片数量超过系统限制，请增大分片大小或减小文件");
        }
        int totalParts = Math.toIntExact(totalPartsLong);
        LocalDateTime now = ResourceJdbcSupport.now();

        // 同一文件中断后再次 init：复用未完成会话，返回已有分片序号，实现断点续传。
        List<UploadRow> resumable = jdbcTemplate.query("""
                SELECT * FROM resource_upload_session
                WHERE uploader_id = ? AND course_id = ? AND original_file_name = ?
                  AND file_size = ? AND sha256 = ? AND chunk_size = ? AND status = 'UPLOADING'
                ORDER BY id DESC LIMIT 1
                """, (rs, rowNum) -> mapUploadRow(rs),
                principal.id(), request.courseId(), fileName, request.fileSize(), sha256, chunkSize);
        if (!resumable.isEmpty()) {
            long uploadId = resumable.get(0).id();
            jdbcTemplate.update("""
                    UPDATE resource_upload_session
                    SET title = ?, description = ?, original_file_name = ?, extension = ?,
                        mime_type = ?, updated_at = ?, updated_by = ?
                    WHERE id = ? AND status = 'UPLOADING'
                    """, title, description, fileName, extension, fileStore.mimeType(extension),
                    now, principal.id(), uploadId);
            return toData(loadUpload(uploadId));
        }

        // 秒传：相同 SHA/大小/扩展名已有可用 blob 时，直接新建独立资源元数据，不重复写文件。
        List<String> existingKeys = jdbcTemplate.query("""
                SELECT storage_key FROM resource
                WHERE sha256 = ? AND file_size = ? AND extension = ?
                ORDER BY id LIMIT 1
                """, (rs, rowNum) -> rs.getString("storage_key"), sha256, request.fileSize(), extension);
        if (!existingKeys.isEmpty() && fileStore.blobSize(existingKeys.get(0)) == request.fileSize()) {
            String storageKey = existingKeys.get(0);
            long resourceId = insertResource(principal.id(), request.courseId(), title, description,
                    fileName, storageKey, extension, request.fileSize(), sha256, now);
            long uploadId = ResourceJdbcSupport.insert(jdbcTemplate, """
                    INSERT INTO resource_upload_session (
                        course_id, title, description, original_file_name, extension, mime_type,
                        file_size, sha256, chunk_size, total_parts, status, resource_id, uploader_id,
                        created_at, updated_at, finished_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETED', ?, ?, ?, ?, ?, ?, ?)
                    """, request.courseId(), title, description, fileName, extension,
                    fileStore.mimeType(extension), request.fileSize(), sha256, chunkSize,
                    totalParts, resourceId, principal.id(), now, now, now, principal.id(), principal.id());
            return toData(loadUpload(uploadId));
        }

        long uploadId = ResourceJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO resource_upload_session (
                    course_id, title, description, original_file_name, extension, mime_type,
                    file_size, sha256, chunk_size, total_parts, status, resource_id, uploader_id,
                    created_at, updated_at, finished_at, created_by, updated_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'UPLOADING', NULL, ?, ?, ?, NULL, ?, ?)
                """, request.courseId(), title, description, fileName, extension,
                fileStore.mimeType(extension), request.fileSize(), sha256, chunkSize, totalParts,
                principal.id(), now, now, principal.id(), principal.id());
        return toData(loadUpload(uploadId));
    }

    public ResourceUploadData getUpload(UserPrincipal principal, long uploadId) {
        requireOwner(principal, loadUpload(uploadId));
        return toData(loadUpload(uploadId));
    }

    @Transactional
    public ResourceUploadData uploadPart(
            UserPrincipal principal, long uploadId, int partNumber, MultipartFile file) {
        UploadRow upload = requireOwner(principal, loadUpload(uploadId));
        if (!UPLOADING.equals(upload.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "当前上传会话已结束，不能继续上传分片");
        }
        requireTeach(principal, upload.courseId());
        if (partNumber < 1 || partNumber > upload.totalParts()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "partNumber 必须在 1–" + upload.totalParts() + " 之间");
        }
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "分片文件不能为空");
        }
        long expectedSize = expectedPartSize(upload, partNumber);
        if (file.getSize() != expectedSize) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "第 " + partNumber + " 个分片大小应为 " + expectedSize + " 字节");
        }
        fileStore.writePart(uploadId, partNumber, file);
        LocalDateTime now = ResourceJdbcSupport.now();
        int updated = jdbcTemplate.update("""
                UPDATE resource_upload_part
                SET part_size = ?, updated_at = ?
                WHERE upload_id = ? AND part_number = ?
                """, expectedSize, now, uploadId, partNumber);
        if (updated == 0) {
            try {
                jdbcTemplate.update("""
                        INSERT INTO resource_upload_part (
                            upload_id, part_number, part_size, created_at, updated_at
                        ) VALUES (?, ?, ?, ?, ?)
                        """, uploadId, partNumber, expectedSize, now, now);
            } catch (org.springframework.dao.DuplicateKeyException exception) {
                // 并发重复上传同一分片时，另一请求的插入已成功；文件内容由整体 SHA-256 最终校验。
                jdbcTemplate.update("""
                        UPDATE resource_upload_part SET part_size = ?, updated_at = ?
                        WHERE upload_id = ? AND part_number = ?
                        """, expectedSize, now, uploadId, partNumber);
            }
        }
        jdbcTemplate.update(
                "UPDATE resource_upload_session SET updated_at = ?, updated_by = ? WHERE id = ?",
                now, principal.id(), uploadId);
        return toData(loadUpload(uploadId));
    }

    @Transactional
    public ResourceUploadData complete(UserPrincipal principal, long uploadId) {
        UploadRow upload = requireOwner(principal, loadUpload(uploadId));
        if (COMPLETED.equals(upload.status())) {
            return toData(upload);
        }
        if (CANCELLED.equals(upload.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "上传会话已取消，不能完成");
        }
        requireTeach(principal, upload.courseId());
        List<Integer> uploaded = uploadedParts(upload);
        if (uploaded.size() != upload.totalParts()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "尚有未上传分片，已上传 " + uploaded.size() + "/" + upload.totalParts() + " 片");
        }

        Path merged = fileStore.newTempFile();
        try {
            try (OutputStream output = new BufferedOutputStream(Files.newOutputStream(merged))) {
                byte[] buffer = new byte[8192];
                for (int partNumber = 1; partNumber <= upload.totalParts(); partNumber++) {
                    try (InputStream input = Files.newInputStream(fileStore.partPath(uploadId, partNumber))) {
                        int read;
                        while ((read = input.read(buffer)) != -1) {
                            output.write(buffer, 0, read);
                        }
                    }
                }
            }
            long mergedSize = Files.size(merged);
            if (mergedSize != upload.fileSize()) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "合并后文件大小与初始化时不一致，请重新上传");
            }
            String actualSha = fileStore.sha256(merged);
            if (!actualSha.equalsIgnoreCase(upload.sha256())) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "文件整体 SHA-256 校验失败，请重新上传损坏的分片");
            }
            fileStore.validateContent(merged, upload.extension());
            String storageKey = fileStore.publishBlob(merged, upload.sha256());
            merged = null;
            LocalDateTime now = ResourceJdbcSupport.now();
            long resourceId = insertResource(principal.id(), upload.courseId(), upload.title(),
                    upload.description(), upload.originalFileName(), storageKey, upload.extension(),
                    upload.fileSize(), upload.sha256(), now);
            int changed = jdbcTemplate.update("""
                    UPDATE resource_upload_session
                    SET status = 'COMPLETED', resource_id = ?, updated_at = ?, finished_at = ?, updated_by = ?
                    WHERE id = ? AND status = 'UPLOADING'
                    """, resourceId, now, now, principal.id(), uploadId);
            if (changed == 0) {
                throw new BusinessException(ErrorCode.CONFLICT, "上传会话状态已改变，请重新查询");
            }
            jdbcTemplate.update("DELETE FROM resource_upload_part WHERE upload_id = ?", uploadId);
            fileStore.clearUpload(uploadId);
            return toData(loadUpload(uploadId));
        } catch (IOException exception) {
            throw new IllegalStateException("合并分片失败", exception);
        } finally {
            if (merged != null) {
                fileStore.deleteQuietly(merged);
            }
        }
    }

    @Transactional
    public ResourceUploadData cancel(UserPrincipal principal, long uploadId) {
        UploadRow upload = requireOwner(principal, loadUpload(uploadId));
        if (COMPLETED.equals(upload.status())) {
            throw new BusinessException(ErrorCode.CONFLICT, "已完成的上传不能取消");
        }
        if (CANCELLED.equals(upload.status())) {
            return toData(upload);
        }
        LocalDateTime now = ResourceJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE resource_upload_session
                SET status = 'CANCELLED', updated_at = ?, finished_at = ?, updated_by = ?
                WHERE id = ? AND status = 'UPLOADING'
                """, now, now, principal.id(), uploadId);
        jdbcTemplate.update("DELETE FROM resource_upload_part WHERE upload_id = ?", uploadId);
        fileStore.clearUpload(uploadId);
        return toData(loadUpload(uploadId));
    }

    private java.util.List<Integer> uploadedParts(UploadRow upload) {
        List<PartRow> parts = jdbcTemplate.query(
                "SELECT part_number, part_size FROM resource_upload_part WHERE upload_id = ? ORDER BY part_number",
                (rs, rowNum) -> new PartRow(rs.getInt("part_number"), rs.getLong("part_size")),
                upload.id());
        List<Integer> result = new ArrayList<>();
        for (PartRow part : parts) {
            if (part.partNumber() < 1 || part.partNumber() > upload.totalParts()) {
                continue;
            }
            long expected = expectedPartSize(upload, part.partNumber());
            if (part.partSize() == expected
                    && fileStore.partExists(upload.id(), part.partNumber(), expected)) {
                result.add(part.partNumber());
            }
        }
        return result;
    }

    private ResourceUploadData toData(UploadRow upload) {
        List<Integer> uploaded = uploadedParts(upload);
        long uploadedBytes = uploaded.stream()
                .mapToLong(part -> expectedPartSize(upload, part))
                .sum();
        return new ResourceUploadData(
                upload.id(), upload.courseId(), upload.title(), upload.description(),
                upload.originalFileName(), upload.extension(), upload.fileSize(), upload.sha256(),
                upload.status(), upload.chunkSize(), upload.totalParts(), List.copyOf(uploaded),
                uploadedBytes, upload.resourceId(), upload.createdAt(), upload.updatedAt(),
                upload.finishedAt());
    }

    private UploadRow requireOwner(UserPrincipal principal, UploadRow upload) {
        boolean admin = principal.roles().contains("ADMIN");
        if (!admin && upload.uploaderId() != principal.id()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "上传会话不存在或不可见");
        }
        return upload;
    }

    private void requireTeach(UserPrincipal principal, long courseId) {
        CourseAccessDecision access = courseAccessService.evaluate(courseId,
                new CourseAccessActor(principal.id(), principal.roles()));
        if (!access.courseExists() || !access.canTeach()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
    }

    private UploadRow loadUpload(long uploadId) {
        List<UploadRow> rows = jdbcTemplate.query(
                "SELECT * FROM resource_upload_session WHERE id = ?",
                (rs, rowNum) -> mapUploadRow(rs), uploadId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "上传会话不存在或不可见");
        }
        return rows.get(0);
    }

    private static UploadRow mapUploadRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new UploadRow(
                rs.getLong("id"),
                rs.getLong("course_id"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getString("original_file_name"),
                rs.getString("extension"),
                rs.getLong("file_size"),
                rs.getString("sha256"),
                rs.getLong("chunk_size"),
                rs.getInt("total_parts"),
                rs.getString("status"),
                (Long) rs.getObject("resource_id", Long.class),
                rs.getLong("uploader_id"),
                ResourceJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                ResourceJdbcSupport.toOffset(rs.getTimestamp("updated_at")),
                ResourceJdbcSupport.toOffset(rs.getTimestamp("finished_at")));
    }

    private long insertResource(long actorId, long courseId, String title, String description,
                                String fileName, String storageKey, String extension,
                                long fileSize, String sha256, LocalDateTime now) {
        return ResourceJdbcSupport.insert(jdbcTemplate, """
                INSERT INTO resource (
                    course_id, title, description, status, original_file_name, storage_key,
                    extension, mime_type, file_size, sha256,
                    created_at, updated_at, created_by, updated_by
                ) VALUES (?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, courseId, title, description, fileName, storageKey, extension,
                fileStore.mimeType(extension), fileSize, sha256, now, now, actorId, actorId);
    }

    private static long expectedPartSize(UploadRow upload, int partNumber) {
        if (partNumber < upload.totalParts()) {
            return upload.chunkSize();
        }
        return upload.fileSize() - (long) (upload.totalParts() - 1) * upload.chunkSize();
    }

    private static String normalizeTitle(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty() || value.length() > 200) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "资源标题不能为空且不超过 200 个字符");
        }
        return value;
    }

    private static String normalizeDescription(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "资源描述不能超过 2000 个字符");
        }
        return value.isEmpty() ? null : value;
    }

    private static String normalizeSha256(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!SHA256.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "sha256 必须是 64 位十六进制字符串");
        }
        return value;
    }

    private record UploadRow(
            long id,
            long courseId,
            String title,
            String description,
            String originalFileName,
            String extension,
            long fileSize,
            String sha256,
            long chunkSize,
            int totalParts,
            String status,
            Long resourceId,
            long uploaderId,
            java.time.OffsetDateTime createdAt,
            java.time.OffsetDateTime updatedAt,
            java.time.OffsetDateTime finishedAt) {
    }

    private record PartRow(int partNumber, long partSize) {
    }
}
