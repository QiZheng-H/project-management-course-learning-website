package com.spm.resource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ResourceM2IntegrationTest {

    private static final long TEST_MAX_FILE_SIZE = 1_000_000L;
    private static final long TEST_CHUNK_SIZE = 65_536L;
    private static final Path STORAGE_ROOT = createStorageRoot();

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long courseId;
    private long teacherId;
    private long studentId;
    private long adminId;
    private long otherTeacherId;
    private long outsiderId;

    @DynamicPropertySource
    static void storageProperties(DynamicPropertyRegistry registry) {
        registry.add("SPM_STORAGE_ROOT", () -> STORAGE_ROOT.toString());
        registry.add("SPM_STORAGE_CHUNK_SIZE_BYTES", () -> String.valueOf(TEST_CHUNK_SIZE));
        registry.add("SPM_STORAGE_MAX_FILE_SIZE_BYTES", () -> String.valueOf(TEST_MAX_FILE_SIZE));
    }

    @AfterAll
    static void cleanStorage() {
        if (!Files.exists(STORAGE_ROOT)) {
            return;
        }
        try (var paths = Files.walk(STORAGE_ROOT)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 测试临时目录清理失败不影响断言结果。
                }
            });
        } catch (IOException ignored) {
            // 系统临时目录由操作系统回收。
        }
    }

    @BeforeEach
    void setUp() {
        teacherId = userId("teacher01");
        studentId = userId("student01");
        adminId = userId("admin01");
        otherTeacherId = createTeacher("m2teacher01", "课程协作教师");
        outsiderId = createTeacher("m2outsider01", "无关教师");
        courseId = insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, 'M2 资源集成测试课程', 'resource integration test', 'PUBLISHED', ?, ?)
                """, uniqueCode(), teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'LEAD_TEACHER', ?, ?), (?, ?, 'TEACHER', ?, ?)
                """, courseId, teacherId, teacherId, teacherId,
                courseId, otherTeacherId, teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_enrollment (course_id, student_id, created_by, updated_by)
                VALUES (?, ?, ?, ?)
                """, courseId, studentId, studentId, studentId);
    }

    @Test
    void directUploadListDownloadVisibilityAndUpdateFlow() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String otherTeacher = login("m2teacher01", "Teacher@123");
        String outsider = login("m2outsider01", "Teacher@123");
        String admin = login("admin01", "Admin@123");
        byte[] content = "# 范围管理\n\n课程资源正文，用于下载完整性验证。\n".getBytes(StandardCharsets.UTF_8);
        String sha = sha256(content);

        MvcResult created = uploadDirect(teacher, "范围管理讲义", "指南.md", content)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.courseId").value(courseId))
                .andExpect(jsonPath("$.data.title").value("范围管理讲义"))
                .andExpect(jsonPath("$.data.description").value("直接上传测试"))
                .andExpect(jsonPath("$.data.fileName").value("指南.md"))
                .andExpect(jsonPath("$.data.extension").value(".md"))
                .andExpect(jsonPath("$.data.mimeType").value("text/markdown"))
                .andExpect(jsonPath("$.data.fileSize").value(content.length))
                .andExpect(jsonPath("$.data.sha256").value(sha))
                .andExpect(jsonPath("$.data.createdBy").value(teacherId))
                .andReturn();
        long resourceId = body(created).path("data").path("id").asLong();
        String storageKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM resource WHERE id = ?", String.class, resourceId);
        assertThat(storageKey).isEqualTo("blobs/" + sha.substring(0, 2) + "/" + sha);
        assertThat(created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .doesNotContain("blobs/").doesNotContain(STORAGE_ROOT.toString());

        // 直接上传默认 DRAFT：学员看不到、下载不了；团队外教师也不可见。
        mockMvc.perform(get("/api/v1/resources").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/resources/{id}/download", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/resources").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/resources").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/resources").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));

        // 普通团队成员（非负责人）也可以维护资源；团队外教师与学员不能改。
        String update = resourceUpdateJson("范围管理讲义（修订）", "更新后的描述", "PUBLISHED");
        mockMvc.perform(put("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider))
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(put("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("范围管理讲义（修订）"))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId))
                        .param("keyword", "讲义")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId))
                        .param("status", "DRAFT")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));

        MvcResult download = mockMvc.perform(get("/api/v1/resources/{id}/download", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(content);
        assertThat(download.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION)).contains("attachment");
        assertThat(download.getResponse().getContentType()).startsWith("text/markdown");
        mockMvc.perform(get("/api/v1/resources/{id}/download", resourceId))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));

        // 学员只读；课程仍 PUBLISHED 且已选。删除后原下载链接不再可用。
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resource WHERE id = ?", Integer.class, resourceId)).isEqualTo(1);
        mockMvc.perform(delete("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resourceId").value(resourceId))
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/v1/resources/{id}/download", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
    }

    @Test
    void directUploadEnforcesWhiteListContentMagicSizeAndRoleGuards() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String outsider = login("m2outsider01", "Teacher@123");

        uploadDirect(teacher, "非法扩展名", "notes.txt", "plain".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        uploadDirect(teacher, "空文件", "empty.md", new byte[0])
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        uploadDirect(teacher, "坏 UTF-8", "bad.md", new byte[]{(byte) 0xC3, 0x28, 0x41})
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        uploadDirect(teacher, "伪装 Word", "fake.docx", "not a zip".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        uploadDirect(teacher, "缺少主部件", "missing.docx",
                zipBytes(Map.of("[Content_Types].xml", "<Types/>".getBytes(StandardCharsets.UTF_8))))
                .andExpect(status().isUnprocessableEntity());
        uploadDirect(teacher, "超限文件", "too-big.md", new byte[(int) TEST_MAX_FILE_SIZE + 1])
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        MvcResult docx = uploadDirect(teacher, "合法 Word", "valid.docx",
                zipBytes(ooxmlEntries("word/document.xml")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.extension").value(".docx"))
                .andReturn();
        uploadDirect(teacher, "合法 PPT", "valid.pptx",
                zipBytes(ooxmlEntries("ppt/presentation.xml")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.extension").value(".pptx"));
        uploadDirect(teacher, "清理文件名", "../../资料/指南.md",
                "# 指南".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fileName").value("指南.md"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resource WHERE title IN ('合法 Word', '合法 PPT') AND status = 'DRAFT'",
                Integer.class)).isEqualTo(2);

        MockMultipartFile validFile = new MockMultipartFile(
                "file", "guide.md", "text/markdown", "content".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/resources")
                        .file(validFile).param("courseId", String.valueOf(courseId)).param("title", "无令牌"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/v1/resources")
                        .file(validFile).param("courseId", String.valueOf(courseId)).param("title", "学员越权")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(multipart("/api/v1/resources")
                        .file(validFile).param("courseId", String.valueOf(courseId)).param("title", "外团队越权")
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        assertThat(docx.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("\"status\":\"DRAFT\"");
        mockMvc.perform(get("/api/v1/resources/policy")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowedExtensions", contains(".docx", ".md", ".pptx")))
                .andExpect(jsonPath("$.data.maxFileSizeBytes").value(TEST_MAX_FILE_SIZE))
                .andExpect(jsonPath("$.data.chunkSizeBytes").value(TEST_CHUNK_SIZE));
    }

    @Test
    void chunkUploadResumesRejectsMissingPartsAndSupportsInstantCompletion() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String otherTeacher = login("m2teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String outsider = login("m2outsider01", "Teacher@123");
        byte[] content = chunkContent();
        String sha = sha256(content);
        int totalParts = (int) ((content.length + TEST_CHUNK_SIZE - 1) / TEST_CHUNK_SIZE);
        assertThat(totalParts).isGreaterThanOrEqualTo(3);

        MvcResult initialized = initUpload(teacher, "分片资源", "分片上传测试说明", "chunk.md", content, sha)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UPLOADING"))
                .andExpect(jsonPath("$.data.chunkSize").value(TEST_CHUNK_SIZE))
                .andExpect(jsonPath("$.data.totalParts").value(totalParts))
                .andExpect(jsonPath("$.data.uploadedParts", hasSize(0)))
                .andExpect(jsonPath("$.data.uploadedBytes").value(0))
                .andExpect(jsonPath("$.data.resourceId").value(nullValue()))
                .andReturn();
        long uploadId = body(initialized).path("data").path("uploadId").asLong();

        // 暂停后再次 init：同一文件指纹复用会话，不新建 uploadId。
        initUpload(teacher, "分片资源", "分片上传测试说明", "chunk.md", content, sha)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadId").value(uploadId));
        putPart(teacher, uploadId, 1, part(content, 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadedParts", contains(1)))
                .andExpect(jsonPath("$.data.uploadedBytes").value(TEST_CHUNK_SIZE));
        mockMvc.perform(get("/api/v1/resource-uploads/{id}", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/resource-uploads/{id}", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/resource-uploads/{id}", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());

        // 页面刷新后再次选择同一文件：init 返回已有第 1 片；缺片时 complete 不创建残缺资源。
        initUpload(teacher, "分片资源", "更新后的说明", "chunk.md", content, sha)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.uploadId").value(uploadId))
                .andExpect(jsonPath("$.data.uploadedParts", contains(1)))
                .andExpect(jsonPath("$.data.description").value("更新后的说明"));
        mockMvc.perform(post("/api/v1/resource-uploads/{id}/complete", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        assertThat(resourceCountByTitle("分片资源")).isZero();
        putPart(teacher, uploadId, 2, Arrays.copyOf(part(content, 2), (int) TEST_CHUNK_SIZE - 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        for (int partNumber = 2; partNumber <= totalParts; partNumber++) {
            putPart(teacher, uploadId, partNumber, part(content, partNumber))
                    .andExpect(status().isOk());
        }
        MvcResult completed = mockMvc.perform(post("/api/v1/resource-uploads/{id}/complete", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.uploadedParts", hasSize(0)))
                .andExpect(jsonPath("$.data.uploadedBytes").value(0))
                .andReturn();
        long resourceId = body(completed).path("data").path("resourceId").asLong();
        assertThat(resourceId).isPositive();
        assertThat(Files.exists(STORAGE_ROOT.resolve("uploads").resolve(String.valueOf(uploadId)))).isFalse();
        mockMvc.perform(get("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.title").value("分片资源"))
                .andExpect(jsonPath("$.data.description").value("更新后的说明"))
                .andExpect(jsonPath("$.data.fileSize").value(content.length))
                .andExpect(jsonPath("$.data.sha256").value(sha));
        MvcResult download = mockMvc.perform(get("/api/v1/resources/{id}/download", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(content);

        // 幂等 complete：返回同一资源，不重复插入。
        mockMvc.perform(post("/api/v1/resource-uploads/{id}/complete", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resourceId").value(resourceId));
        assertThat(resourceCountByTitle("分片资源")).isEqualTo(1);

        // 秒传：相同 sha/大小/扩展名的新元数据直接 COMPLETED；复用同一个物理 blob。
        MvcResult instant = initUpload(teacher, "秒传副本", null, "chunk-copy.md", content, sha)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn();
        long instantUploadId = body(instant).path("data").path("uploadId").asLong();
        long instantResourceId = body(instant).path("data").path("resourceId").asLong();
        assertThat(instantUploadId).isNotEqualTo(uploadId);
        assertThat(instantResourceId).isNotEqualTo(resourceId).isPositive();
        mockMvc.perform(get("/api/v1/resources/{id}", instantResourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("秒传副本"))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.sha256").value(sha));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT storage_key) FROM resource WHERE id IN (?, ?)",
                Integer.class, resourceId, instantResourceId)).isEqualTo(1);
    }

    @Test
    void chunkUploadRejectsTamperingCancelsAndIsolatesOwners() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String otherTeacher = login("m2teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String outsider = login("m2outsider01", "Teacher@123");
        byte[] content = chunkContent();
        String sha = sha256(content);
        int totalParts = (int) ((content.length + TEST_CHUNK_SIZE - 1) / TEST_CHUNK_SIZE);

        mockMvc.perform(post("/api/v1/resource-uploads")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(uploadInitJson("学员不能初始化", "chunk.md", content, sha)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/resource-uploads")
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(uploadInitJson("外团队不能初始化", "chunk.md", content, sha)))
                .andExpect(status().isNotFound());

        long uploadId = body(initUpload(teacher, "会被篡改的分片", null, "chunk.md", content, sha)
                .andExpect(status().isOk()).andReturn()).path("data").path("uploadId").asLong();

        mockMvc.perform(get("/api/v1/resource-uploads/{id}", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isNotFound());
        putPart(otherTeacher, uploadId, 1, part(content, 1))
                .andExpect(status().isNotFound());
        putPart(student, uploadId, 1, part(content, 1))
                .andExpect(status().isForbidden());

        for (int partNumber = 1; partNumber <= totalParts; partNumber++) {
            byte[] chunk = part(content, partNumber);
            if (partNumber == 2) {
                chunk[0] = (byte) (chunk[0] ^ 0x01);
            }
            putPart(teacher, uploadId, partNumber, chunk).andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/v1/resource-uploads/{id}/complete", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        assertThat(resourceCountByTitle("会被篡改的分片")).isZero();

        mockMvc.perform(delete("/api/v1/resource-uploads/{id}", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertThat(Files.exists(STORAGE_ROOT.resolve("uploads").resolve(String.valueOf(uploadId)))).isFalse();
        mockMvc.perform(delete("/api/v1/resource-uploads/{id}", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CANCELLED"));
        putPart(teacher, uploadId, 1, part(content, 1))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40901));
        mockMvc.perform(post("/api/v1/resource-uploads/{id}/complete", uploadId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40901));
    }

    @Test
    void deletingOneOfTwoResourcesSharingBlobKeepsOtherDownloadable() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        byte[] content = "# 共享 blob\n\n同内容上传会产生相同 SHA-256。\n".getBytes(StandardCharsets.UTF_8);
        long firstId = body(uploadDirect(teacher, "共享资源 A", "shared.md", content)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long secondId = body(uploadDirect(teacher, "共享资源 B", "shared.md", content)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        String firstKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM resource WHERE id = ?", String.class, firstId);
        String secondKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM resource WHERE id = ?", String.class, secondId);
        assertThat(firstKey).isEqualTo(secondKey);
        Path blobPath = STORAGE_ROOT.resolve(firstKey);
        assertThat(Files.isRegularFile(blobPath)).isTrue();

        mockMvc.perform(delete("/api/v1/resources/{id}", firstId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
        assertThat(Files.isRegularFile(blobPath)).isTrue();
        MvcResult download = mockMvc.perform(get("/api/v1/resources/{id}/download", secondId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(content);

        mockMvc.perform(delete("/api/v1/resources/{id}", secondId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
        assertThat(Files.exists(blobPath)).isFalse();
        mockMvc.perform(get("/api/v1/resources/{id}", secondId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isNotFound());
    }

    @Test
    void resourceListHandlesPaginationKeywordErrorsAndCourseScope() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String outsider = login("m2outsider01", "Teacher@123");
        String teacher2 = login("m2teacher01", "Teacher@123");
        byte[] content = "list test".getBytes(StandardCharsets.UTF_8);
        long publicId = body(uploadDirect(teacher, "公开资源", "public.md", content)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long draftId = body(uploadDirect(teacher, "草稿资源", "draft.md", content)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        mockMvc.perform(put("/api/v1/resources/{id}", publicId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(resourceUpdateJson("公开资源", null, "PUBLISHED")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId))
                        .param("status", "PUBLISHED").param("page", "1").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(1));
        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId)).param("page", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId)).param("size", "101")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId)).param("keyword", "k".repeat(101))
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/resources")
                        .param("courseId", String.valueOf(courseId)).param("status", "DELETED")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/resources").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/resources").param("courseId", String.valueOf(courseId)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/resources/policy"))
                .andExpect(status().isUnauthorized());
        assertThat(draftId).isPositive();
    }

    private ResultActions uploadDirect(String token, String title, String fileName, byte[] bytes)
            throws Exception {
        return mockMvc.perform(multipart("/api/v1/resources")
                .file(new MockMultipartFile("file", fileName, "application/octet-stream", bytes))
                .param("courseId", String.valueOf(courseId))
                .param("title", title)
                .param("description", "直接上传测试")
                .header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private ResultActions initUpload(String token, String title, String description, String fileName,
                                     byte[] content, String sha) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("courseId", courseId);
        payload.put("title", title);
        payload.put("description", description);
        payload.put("fileName", fileName);
        payload.put("fileSize", content.length);
        payload.put("sha256", sha);
        return mockMvc.perform(post("/api/v1/resource-uploads")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)));
    }

    private String uploadInitJson(String title, String fileName, byte[] content, String sha)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("courseId", courseId);
        payload.put("title", title);
        payload.put("description", null);
        payload.put("fileName", fileName);
        payload.put("fileSize", content.length);
        payload.put("sha256", sha);
        return objectMapper.writeValueAsString(payload);
    }

    private ResultActions putPart(String token, long uploadId, int partNumber, byte[] bytes)
            throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT,
                        "/api/v1/resource-uploads/{uploadId}/parts/{partNumber}", uploadId, partNumber)
                .file(new MockMultipartFile("file", "part-" + partNumber + ".bin",
                        "application/octet-stream", bytes))
                .header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private String resourceUpdateJson(String title, String description, String status) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("description", description);
        payload.put("status", status);
        return objectMapper.writeValueAsString(payload);
    }

    private long createTeacher(String username, String displayName) {
        long id = insertAndReturnId("""
                INSERT INTO sys_user (username, password_hash, display_name, enabled)
                SELECT ?, password_hash, ?, TRUE FROM sys_user WHERE username = 'teacher01'
                """, username, displayName);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT ?, id FROM sys_role WHERE role_code = 'TEACHER'
                """, id);
        return id;
    }

    private long insertAndReturnId(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, new String[]{"id"});
            for (int index = 0; index < args.length; index++) {
                statement.setObject(index + 1, args[index]);
            }
            return statement;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private long userId(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = ?", Long.class, username);
    }

    private int resourceCountByTitle(String title) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resource WHERE title = ?", Integer.class, title);
        return count == null ? 0 : count;
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", password))))
                .andExpect(status().isOk()).andReturn();
        return body(result).path("data").path("token").asText();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private byte[] chunkContent() {
        return ("# Chunk test\n\n" + "0123456789abcdef0123456789abcdef\n".repeat(5000))
                .getBytes(StandardCharsets.UTF_8);
    }

    private byte[] part(byte[] content, int partNumber) {
        int from = (int) ((partNumber - 1) * TEST_CHUNK_SIZE);
        int to = (int) Math.min(content.length, from + TEST_CHUNK_SIZE);
        return Arrays.copyOfRange(content, from, to);
    }

    private byte[] zipBytes(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return output.toByteArray();
    }

    private Map<String, byte[]> ooxmlEntries(String mainPart) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="xml" ContentType="application/xml"/>
                </Types>
                """.getBytes(StandardCharsets.UTF_8));
        entries.put(mainPart, """
                <?xml version="1.0" encoding="UTF-8"?>
                <document><body>M2 test</body></document>
                """.getBytes(StandardCharsets.UTF_8));
        return entries;
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String uniqueCode() {
        return "M2-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static Path createStorageRoot() {
        try {
            return Files.createTempDirectory("spm-m2-resource-test-");
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
