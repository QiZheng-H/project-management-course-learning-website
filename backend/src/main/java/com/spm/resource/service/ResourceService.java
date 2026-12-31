package com.spm.resource.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.PageResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.service.CourseAccessActor;
import com.spm.course.service.CourseAccessDecision;
import com.spm.course.service.CourseAccessService;
import com.spm.resource.dto.ResourceDtos.ResourceData;
import com.spm.resource.dto.ResourceDtos.ResourceDeleteData;
import com.spm.resource.dto.ResourceDtos.ResourcePolicyData;
import com.spm.resource.dto.ResourceDtos.ResourceUpdateRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 1.3.2 资源服务：资源元数据、直接上传、下载和管理接口。
 *
 * <p>文件内容与元数据分离：内容按 SHA-256 存入本地持久化目录，元数据及相对 storage_key 存 H2；
 * 学生仅在已选且课程 PUBLISHED 时可见/下载 PUBLISHED 资源，教师/ADMIN 通过 CourseAccessService
 * 判断当前课程教学范围。</p>
 */
@Service
public class ResourceService {

    private static final Set<String> RESOURCE_STATUSES = Set.of("DRAFT", "PUBLISHED", "ARCHIVED");
    private static final int MAX_DESCRIPTION_LENGTH = 2000;

    private final JdbcTemplate jdbcTemplate;
    private final CourseAccessService courseAccessService;
    private final ResourceFileStore fileStore;
    private final ApplicationEventPublisher eventPublisher;

    public ResourceService(JdbcTemplate jdbcTemplate, CourseAccessService courseAccessService,
                           ResourceFileStore fileStore, ApplicationEventPublisher eventPublisher) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseAccessService = courseAccessService;
        this.fileStore = fileStore;
        this.eventPublisher = eventPublisher;
    }

    public ResourcePolicyData getPolicy() {
        return new ResourcePolicyData(fileStore.allowedExtensions(),
                fileStore.maxFileSizeBytes(), fileStore.chunkSizeBytes());
    }

    public PageResponse<ResourceData> listResources(
            UserPrincipal principal, long courseId, String keyword, String status, int page, int size) {
        validatePage(page, size);
        if (courseId <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "courseId 必须是正整数");
        }
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        String normalizedKeyword = normalizeKeyword(keyword);
        String normalizedStatus = null;
        if (access.canTeach()) {
            if (status != null && !status.isBlank()) {
                normalizedStatus = normalizeStatus(status);
            }
        } else {
            // 学员无论是否传入 status 都只看已发布资源；草稿/归档状态不泄露。
            normalizedStatus = "PUBLISHED";
        }

        StringBuilder where = new StringBuilder(" WHERE course_id = ?");
        List<Object> args = new ArrayList<>();
        args.add(courseId);
        if (normalizedStatus != null) {
            where.append(" AND status = ?");
            args.add(normalizedStatus);
        }
        if (normalizedKeyword != null) {
            where.append("""
                     AND (
                         LOCATE(LOWER(?), LOWER(title)) > 0
                         OR LOCATE(LOWER(?), LOWER(original_file_name)) > 0
                     )
                    """);
            args.add(normalizedKeyword);
            args.add(normalizedKeyword);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resource" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((page - 1) * size);
        List<ResourceRow> rows = jdbcTemplate.query("""
                SELECT * FROM resource
                """ + where + " ORDER BY updated_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapRow(rs), pageArgs.toArray());
        return new PageResponse<>(rows.stream().map(this::toData).toList(),
                total == null ? 0 : total, page, size);
    }

    public ResourceData getResource(UserPrincipal principal, long resourceId) {
        return toData(requireVisibleResource(principal, resourceId));
    }

    @Transactional
    public ResourceData updateResource(
            UserPrincipal principal, long resourceId, ResourceUpdateRequest request) {
        ResourceRow row = requireManageableResource(principal, resourceId);
        if (request == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "请求体不能为空");
        }
        String title = normalizeTitle(request.title());
        String description = normalizeDescription(request.description());
        String status = normalizeStatus(request.status());
        LocalDateTime now = ResourceJdbcSupport.now();
        jdbcTemplate.update("""
                UPDATE resource
                SET title = ?, description = ?, status = ?, updated_at = ?, updated_by = ?
                WHERE id = ?
                """, title, description, status, now, principal.id(), resourceId);
        return toData(loadRow(resourceId));
    }

    @Transactional
    public ResourceDeleteData deleteResource(UserPrincipal principal, long resourceId) {
        ResourceRow row = requireManageableResource(principal, resourceId);
        jdbcTemplate.update("DELETE FROM resource WHERE id = ?", resourceId);
        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resource WHERE storage_key = ?", Integer.class, row.storageKey());
        if (remaining == null || remaining == 0) {
            fileStore.deleteStorageKeyIfExists(row.storageKey());
        }
        eventPublisher.publishEvent(new ResourceDeletedEvent(resourceId));
        return new ResourceDeleteData(resourceId, true);
    }

    public ResourceDownload openDownload(UserPrincipal principal, long resourceId) {
        ResourceRow row = requireVisibleResource(principal, resourceId);
        return new ResourceDownload(toData(row), resolveAvailableFile(row));
    }

    /**
     * 在线预览入口：复用与下载完全一致的可见性/权限判定，并确认源文件仍完整可用。
     * 预览服务只依赖该入口获取源文件，不复制任何访问控制逻辑。
     */
    public PreviewSource openPreviewSource(UserPrincipal principal, long resourceId) {
        ResourceRow row = requireVisibleResource(principal, resourceId);
        return new PreviewSource(toData(row), resolveAvailableFile(row));
    }

    private Path resolveAvailableFile(ResourceRow row) {
        Path path = fileStore.resolveStorageKey(row.storageKey());
        try {
            if (!Files.isRegularFile(path) || Files.size(path) != row.fileSize()) {
                throw new BusinessException(ErrorCode.CONFLICT, "资源文件暂不可用，请稍后重试");
            }
        } catch (IOException exception) {
            throw new IllegalStateException("无法读取资源文件", exception);
        }
        return path;
    }

    /**
     * 普通小文件直接 multipart 上传入口。大文件请使用 /resource-uploads 分片会话。
     */
    @Transactional
    public ResourceData createResource(
            UserPrincipal principal, long courseId, String rawTitle, String rawDescription,
            MultipartFile file) {
        requireTeach(principal, courseId);
        String title = normalizeTitle(rawTitle);
        String description = normalizeDescription(rawDescription);
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "上传文件不能为空");
        }
        String fileName = fileStore.sanitizeFileName(file.getOriginalFilename());
        String extension = fileStore.requireSupportedExtension(fileName);
        if (file.getSize() > fileStore.maxFileSizeBytes()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "文件大小不能超过 " + fileStore.maxFileSizeBytes() + " 字节");
        }

        Path temp = null;
        try {
            temp = fileStore.copyToTemp(file);
            long actualSize = Files.size(temp);
            if (actualSize != file.getSize()) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "上传文件大小不一致，请重试");
            }
            fileStore.validateContent(temp, extension);
            String sha256 = fileStore.sha256(temp);
            String storageKey = fileStore.publishBlob(temp, sha256);
            temp = null;
            LocalDateTime now = ResourceJdbcSupport.now();
            long resourceId = ResourceJdbcSupport.insert(jdbcTemplate, """
                    INSERT INTO resource (
                        course_id, title, description, status, original_file_name, storage_key,
                        extension, mime_type, file_size, sha256,
                        created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, courseId, title, description, fileName, storageKey, extension,
                    fileStore.mimeType(extension), actualSize, sha256,
                    now, now, principal.id(), principal.id());
            return toData(loadRow(resourceId));
        } catch (IOException exception) {
            throw new IllegalStateException("无法读取上传文件", exception);
        } finally {
            if (temp != null) {
                fileStore.deleteQuietly(temp);
            }
        }
    }

    private ResourceRow requireVisibleResource(UserPrincipal principal, long resourceId) {
        ResourceRow row = loadRow(resourceId);
        CourseAccessDecision access = evaluate(principal, row.courseId());
        if (!access.courseExists() || !access.canView()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        if (!access.canTeach() && !"PUBLISHED".equals(row.status())) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        return row;
    }

    private ResourceRow requireManageableResource(UserPrincipal principal, long resourceId) {
        ResourceRow row = loadRow(resourceId);
        requireTeach(principal, row.courseId());
        return row;
    }

    private void requireTeach(UserPrincipal principal, long courseId) {
        CourseAccessDecision access = evaluate(principal, courseId);
        if (!access.courseExists() || !access.canTeach()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
    }

    private CourseAccessDecision evaluate(UserPrincipal principal, long courseId) {
        return courseAccessService.evaluate(courseId,
                new CourseAccessActor(principal.id(), principal.roles()));
    }

    private ResourceRow loadRow(long resourceId) {
        List<ResourceRow> rows = jdbcTemplate.query(
                "SELECT * FROM resource WHERE id = ?", (rs, rowNum) -> mapRow(rs), resourceId);
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
        }
        return rows.get(0);
    }

    private ResourceRow mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ResourceRow(
                rs.getLong("id"),
                rs.getLong("course_id"),
                rs.getString("title"),
                rs.getString("description"),
                rs.getString("status"),
                rs.getString("original_file_name"),
                rs.getString("storage_key"),
                rs.getString("extension"),
                rs.getString("mime_type"),
                rs.getLong("file_size"),
                rs.getString("sha256"),
                (Long) rs.getObject("created_by", Long.class),
                ResourceJdbcSupport.toOffset(rs.getTimestamp("created_at")),
                ResourceJdbcSupport.toOffset(rs.getTimestamp("updated_at")));
    }

    private ResourceData toData(ResourceRow row) {
        return new ResourceData(
                row.id(), row.courseId(), row.title(), row.description(), row.originalFileName(),
                row.extension(), row.mimeType(), row.fileSize(), row.sha256(), row.status(),
                row.createdBy(), row.createdAt(), row.updatedAt());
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

    private static String normalizeStatus(String raw) {
        String value = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (!RESOURCE_STATUSES.contains(value)) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "资源状态只能是 DRAFT、PUBLISHED 或 ARCHIVED");
        }
        return value;
    }

    private static String normalizeKeyword(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        if (value.length() > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "keyword 不能超过 100 个字符");
        }
        return value.toLowerCase(Locale.ROOT);
    }

    private static void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "page 必须大于等于 1，size 必须在 1–100 之间");
        }
    }

    public record ResourceDownload(ResourceData resource, Path path) {
    }

    /**
     * 预览源文件：资源元数据 + 已通过可见性校验且大小一致的存储文件路径。
     */
    public record PreviewSource(ResourceData resource, Path path) {
    }

    private record ResourceRow(
            long id,
            long courseId,
            String title,
            String description,
            String status,
            String originalFileName,
            String storageKey,
            String extension,
            String mimeType,
            long fileSize,
            String sha256,
            Long createdBy,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {
    }
}
