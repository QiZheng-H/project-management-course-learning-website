package com.spm.preview;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.preview.service.PreviewCache;
import com.spm.resource.service.ResourceFileStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1.3.4 在线预览集成测试：使用可编程 Fake 转换器，默认不依赖本机 LibreOffice。
 *
 * <p>覆盖：登录/角色/课程可见范围、Markdown 原文与安全响应头、Office 转换单飞与缓存、
 * 失败降级与重试、非法/不支持/超限输入、删除资源后的缓存失效。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@Import(PreviewIntegrationTest.FakeConverterConfig.class)
class PreviewIntegrationTest {

    private static final Path STORAGE_ROOT = createTempDirectory("spm-preview-it-storage-");
    private static final Path CACHE_ROOT = createTempDirectory("spm-preview-it-cache-");
    private static final Path WORK_ROOT = createTempDirectory("spm-preview-it-work-");
    private static final long PREVIEW_MAX_SOURCE_BYTES = 100_000L;

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeConverterConfig {
        @Bean
        @Primary
        FakeOfficePreviewConverter fakeOfficePreviewConverter() {
            return new FakeOfficePreviewConverter();
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private FakeOfficePreviewConverter fakeConverter;
    @Autowired
    private PreviewCache previewCache;
    @Autowired
    private ResourceFileStore fileStore;

    private long courseId;
    private long teacherId;
    private long studentId;
    private long otherTeacherId;
    private long outsiderId;

    @DynamicPropertySource
    static void previewProperties(DynamicPropertyRegistry registry) {
        registry.add("SPM_STORAGE_ROOT", STORAGE_ROOT::toString);
        registry.add("SPM_STORAGE_MAX_FILE_SIZE_BYTES", () -> "1000000");
        registry.add("SPM_STORAGE_CHUNK_SIZE_BYTES", () -> "65536");
        registry.add("app.preview.cache-root", CACHE_ROOT::toString);
        registry.add("app.preview.work-root", WORK_ROOT::toString);
        registry.add("app.preview.max-source-bytes", () -> String.valueOf(PREVIEW_MAX_SOURCE_BYTES));
        registry.add("app.preview.timeout", () -> "10s");
        registry.add("app.preview.max-attempts", () -> "2");
    }

    @BeforeEach
    void setUp() {
        fakeConverter.reset();
        teacherId = userId("teacher01");
        studentId = userId("student01");
        otherTeacherId = createTeacher("m2teacher01", "课程协作教师");
        outsiderId = createTeacher("m2outsider01", "无关教师");
        courseId = createCourse("PUBLISHED", "预览集成测试课程");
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

    @AfterAll
    static void cleanUp() {
        deleteRecursivelyQuietly(CACHE_ROOT);
        deleteRecursivelyQuietly(WORK_ROOT);
        deleteRecursivelyQuietly(STORAGE_ROOT);
    }

    @Test
    void previewEnforcesAuthenticationAndResourceVisibilityScopes() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String teamTeacher = login("m2teacher01", "Teacher@123");
        String outsider = login("m2outsider01", "Teacher@123");
        String admin = login("admin01", "Admin@123");
        String outsiderStudent = createStudent("m2previewstudent", "Student@123");
        String outsiderStudentToken = login("m2previewstudent", "Student@123");

        long published = upload(teacher, courseId, "公开讲义", "lecture.md", markdownBytes());
        updateStatus(teacher, published, "PUBLISHED");
        long draft = upload(teacher, courseId, "草稿讲义", "draft.md", markdownBytes());
        updateStatus(teacher, draft, "DRAFT");
        long archived = upload(teacher, courseId, "归档讲义", "archived.md", markdownBytes());
        updateStatus(teacher, archived, "ARCHIVED");

        long draftCourse = createCourse("DRAFT", "未发布课程");
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'LEAD_TEACHER', ?, ?)
                """, draftCourse, teacherId, teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_enrollment (course_id, student_id, created_by, updated_by)
                VALUES (?, ?, ?, ?)
                """, draftCourse, studentId, studentId, studentId);
        long unpublishedCourseResource = upload(teacher, draftCourse, "未发布课程资源", "hidden.md", markdownBytes());

        // 未登录：状态、触发转换、内容三类接口均在安全层返回 401。
        mockMvc.perform(get("/api/v1/resources/{id}/preview", published))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/resources/{id}/preview", published))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/resources/{id}/preview/content", published))
                .andExpect(status().isUnauthorized());

        // 已发布课程 + PUBLISHED 资源：选课学员、教学团队教师、管理员可读；无关教师/未选课学员 404。
        assertThat(getPreview(student, published).getResponse().getStatus()).isEqualTo(200);
        assertThat(getPreview(teamTeacher, published).getResponse().getStatus()).isEqualTo(200);
        assertThat(getPreview(admin, published).getResponse().getStatus()).isEqualTo(200);
        assertThat(getPreview(outsider, published).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreview(outsiderStudentToken, published).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreviewContent(outsider, published).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreviewContent(outsiderStudentToken, published).getResponse().getStatus()).isEqualTo(404);
        assertThat(startPreview(outsider, published).getResponse().getStatus()).isEqualTo(404);
        assertThat(startPreview(outsiderStudentToken, published).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreviewContent(student, published).getResponse().getStatus()).isEqualTo(200);

        // 草稿/归档资源：学员不可见（404），教师与管理员可见（200）。
        for (long hiddenFromStudent : new long[]{draft, archived}) {
            assertThat(getPreview(student, hiddenFromStudent).getResponse().getStatus()).isEqualTo(404);
            assertThat(startPreview(student, hiddenFromStudent).getResponse().getStatus()).isEqualTo(404);
            assertThat(getPreviewContent(student, hiddenFromStudent).getResponse().getStatus()).isEqualTo(404);
            assertThat(getPreview(teacher, hiddenFromStudent).getResponse().getStatus()).isEqualTo(200);
            assertThat(getPreview(teamTeacher, hiddenFromStudent).getResponse().getStatus()).isEqualTo(200);
            assertThat(getPreview(admin, hiddenFromStudent).getResponse().getStatus()).isEqualTo(200);
            assertThat(getPreview(outsider, hiddenFromStudent).getResponse().getStatus()).isEqualTo(404);
        }

        // 未发布课程中的 PUBLISHED 资源：已选课学员仍不可见；教学团队与管理员可见。
        assertThat(getPreview(student, unpublishedCourseResource).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreviewContent(student, unpublishedCourseResource).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreview(teacher, unpublishedCourseResource).getResponse().getStatus()).isEqualTo(200);
        assertThat(getPreview(admin, unpublishedCourseResource).getResponse().getStatus()).isEqualTo(200);

        // 不存在的资源返回 404。
        assertThat(getPreview(admin, 999999L).getResponse().getStatus()).isEqualTo(404);
        assertThat(startPreview(admin, 999999L).getResponse().getStatus()).isEqualTo(404);
        // 外部学员账号自身无法访问该课程任何预览。
        assertThat(getPreview(outsiderStudentToken, unpublishedCourseResource).getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void markdownPreviewIsServedRawWithSecurityHeadersAndNoConverterCall() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        byte[] markdown = markdownBytes();
        long id = upload(teacher, courseId, "Markdown 安全预览", "课程讲义.md", markdown);
        updateStatus(teacher, id, "PUBLISHED");

        MvcResult start = startPreview(student, id);
        assertThat(start.getResponse().getStatus()).isEqualTo(200);
        JsonNode startData = data(start);
        assertThat(startData.path("status").asText()).isEqualTo("READY");
        assertThat(startData.path("renderMode").asText()).isEqualTo("MARKDOWN");
        assertThat(startData.path("errorCode").isNull()).isTrue();
        assertThat(startData.path("retryable").asBoolean()).isFalse();
        assertThat(startData.path("fileName").asText()).isEqualTo("课程讲义.md");
        assertThat(fakeConverter.calls()).isZero();

        MvcResult status = getPreview(student, id);
        assertThat(status.getResponse().getStatus()).isEqualTo(200);
        JsonNode statusData = data(status);
        assertThat(statusData.path("status").asText()).isEqualTo("READY");
        assertThat(statusData.path("renderMode").asText()).isEqualTo("MARKDOWN");

        MvcResult content = getPreviewContent(student, id);
        assertThat(content.getResponse().getStatus()).isEqualTo(200);
        assertThat(content.getResponse().getContentType()).startsWith("text/markdown");
        assertThat(content.getResponse().getContentType().toLowerCase()).contains("utf-8");
        assertThat(content.getResponse().getContentAsByteArray()).isEqualTo(markdown);
        assertThat(content.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(content.getResponse().getHeader("Content-Security-Policy")).contains("sandbox");
        String cacheControl = content.getResponse().getHeader(HttpHeaders.CACHE_CONTROL);
        assertThat(cacheControl).contains("no-store").contains("private");
        String disposition = content.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION);
        assertThat(disposition).startsWith("inline");
        assertThat(disposition).contains("filename*=UTF-8''");

        // 原件下载保持 attachment，不受预览影响。
        MvcResult download = mockMvc.perform(get("/api/v1/resources/{id}/download", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andReturn();
        assertThat(download.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION)).startsWith("attachment");
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(markdown);
    }

    @Test
    void officePreviewConvertsOnceCachesAndServesPdfToAuthorizedReaders() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String teamTeacher = login("m2teacher01", "Teacher@123");
        String outsider = login("m2outsider01", "Teacher@123");
        String admin = login("admin01", "Admin@123");
        String outsiderStudent = createStudent("m2previewstudent", "Student@123");
        String outsiderStudentToken = login("m2previewstudent", "Student@123");

        byte[] docx = ooxml("word/document.xml");
        long id = upload(teacher, courseId, "Word 讲义", "讲义.docx", docx);
        updateStatus(teacher, id, "PUBLISHED");
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.BLOCK);
        fakeConverter.armGate();

        MvcResult firstStart = startPreview(student, id);
        assertThat(firstStart.getResponse().getStatus()).isEqualTo(202);
        JsonNode firstData = data(firstStart);
        assertThat(firstData.path("status").asText()).isIn("QUEUED", "CONVERTING");
        assertThat(firstData.path("renderMode").asText()).isEqualTo("PDF");
        assertThat(firstData.path("errorCode").isNull()).isTrue();
        assertThat(fakeConverter.awaitEntered(5000)).isTrue();
        assertThat(fakeConverter.calls()).isEqualTo(1);

        // 转换进行中：重复触发幂等合并到同一任务，不占用新队列名额，也不再调用转换器。
        MvcResult repeatedStart = startPreview(teacher, id);
        assertThat(repeatedStart.getResponse().getStatus()).isEqualTo(202);
        assertThat(data(repeatedStart).path("status").asText()).isIn("QUEUED", "CONVERTING");
        assertThat(fakeConverter.calls()).isEqualTo(1);

        MvcResult queuedStatus = getPreview(student, id);
        assertThat(data(queuedStatus).path("status").asText()).isIn("QUEUED", "CONVERTING");
        // 尚未就绪时读取内容返回 409 PREVIEW_NOT_READY，稳定错误码。
        MvcResult earlyContent = getPreviewContent(student, id);
        assertThat(earlyContent.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(earlyContent).path("code").asInt()).isEqualTo(40902);

        fakeConverter.releaseGate();
        JsonNode ready = awaitTerminal(student, id);
        assertThat(ready.path("status").asText()).isEqualTo("READY");
        assertThat(ready.path("renderMode").asText()).isEqualTo("PDF");
        assertThat(ready.path("extension").asText()).isEqualTo(".docx");
        assertThat(ready.path("fileName").asText()).isEqualTo("讲义.docx");
        assertThat(ready.path("errorCode").isNull()).isTrue();
        assertThat(fakeConverter.calls()).isEqualTo(1);

        // 成功后再次 POST 直接返回 200 READY，命中缓存且不重复转换。
        MvcResult cachedStart = startPreview(teacher, id);
        assertThat(cachedStart.getResponse().getStatus()).isEqualTo(200);
        assertThat(data(cachedStart).path("status").asText()).isEqualTo("READY");
        assertThat(fakeConverter.calls()).isEqualTo(1);

        for (String token : new String[]{student, teacher, teamTeacher, admin}) {
            MvcResult content = getPreviewContent(token, id);
            assertThat(content.getResponse().getStatus()).isEqualTo(200);
            assertThat(content.getResponse().getContentType()).startsWith("application/pdf");
            assertThat(content.getResponse().getContentAsByteArray()).startsWith("%PDF-".getBytes(StandardCharsets.ISO_8859_1));
            assertThat(content.getResponse().getContentAsByteArray().length).isGreaterThan(100);
            assertThat(content.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(content.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
            assertThat(content.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                    .startsWith("inline")
                    .contains("preview-" + id + ".pdf");
        }
        assertThat(getPreviewContent(outsider, id).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreviewContent(outsiderStudentToken, id).getResponse().getStatus()).isEqualTo(404);

        // PPTX 走同一条转换链路并成功输出 PDF。
        long pptxId = upload(teacher, courseId, "PPT 课件", "课件.pptx", ooxml("ppt/presentation.xml"));
        updateStatus(teacher, pptxId, "PUBLISHED");
        assertThat(startPreview(teacher, pptxId).getResponse().getStatus()).isIn(200, 202);
        JsonNode pptxReady = awaitTerminal(teacher, pptxId);
        assertThat(pptxReady.path("status").asText()).isEqualTo("READY");
        assertThat(pptxReady.path("renderMode").asText()).isEqualTo("PDF");
        assertThat(pptxReady.path("extension").asText()).isEqualTo(".pptx");
        assertThat(fakeConverter.calls()).isEqualTo(2);
        assertThat(getPreviewContent(teacher, pptxId).getResponse().getContentAsByteArray())
                .startsWith("%PDF-".getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void failedConversionReportsStableErrorAndFallsBackToOriginalDownload() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        byte[] docx = ooxml("word/document.xml");

        // 结构校验失败（转换器输出非 PDF）：不重试、无缓存产物、返回稳定错误码，原件仍可下载。
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.INVALID_OUTPUT);
        long invalidOutputId = upload(teacher, courseId, "异常输出", "broken-output.docx", docx);
        updateStatus(teacher, invalidOutputId, "PUBLISHED");
        startPreview(student, invalidOutputId);
        JsonNode failed = awaitTerminal(student, invalidOutputId);
        assertThat(failed.path("status").asText()).isEqualTo("FAILED");
        assertThat(failed.path("errorCode").asText()).isEqualTo("PREVIEW_OUTPUT_INVALID");
        assertThat(failed.path("retryable").asBoolean()).isFalse();
        assertThat(failed.path("message").asText()).contains("下载原文件");
        assertThat(fakeConverter.calls()).isEqualTo(1);
        assertThat(countCachePdfs(invalidOutputId)).isZero();
        MvcResult failedContent = getPreviewContent(student, invalidOutputId);
        assertThat(failedContent.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(failedContent).path("code").asInt()).isEqualTo(40903);
        assertThat(body(failedContent).path("message").asText()).contains("下载原文件");
        assertOriginalDownloadable(student, invalidOutputId, docx);

        // 可重试失败（转换器异常）：按 max-attempts=2 自动重试一次后 FAILED，retryable=true。
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.FAIL_RETRYABLE);
        long retryFailedId = upload(teacher, courseId, "重试失败", "retry-failed.docx", docx);
        updateStatus(teacher, retryFailedId, "PUBLISHED");
        startPreview(teacher, retryFailedId);
        JsonNode retryFailed = awaitTerminal(teacher, retryFailedId);
        assertThat(retryFailed.path("status").asText()).isEqualTo("FAILED");
        assertThat(retryFailed.path("errorCode").asText()).isEqualTo("PREVIEW_CONVERTER_FAILED");
        assertThat(retryFailed.path("retryable").asBoolean()).isTrue();
        assertThat(fakeConverter.calls()).isEqualTo(3);
        assertThat(countCachePdfs(retryFailedId)).isZero();
        assertOriginalDownloadable(student, retryFailedId, docx);

        // 一次瞬时失败后自动重试成功：READY 且只产出一份缓存。
        fakeConverter.reset();
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.RETRY_THEN_VALID);
        long retryOkId = upload(teacher, courseId, "重试成功", "retry-ok.docx", docx);
        updateStatus(teacher, retryOkId, "PUBLISHED");
        startPreview(teacher, retryOkId);
        JsonNode retryOk = awaitTerminal(teacher, retryOkId);
        assertThat(retryOk.path("status").asText()).isEqualTo("READY");
        assertThat(retryOk.path("errorCode").isNull()).isTrue();
        assertThat(fakeConverter.calls()).isEqualTo(2);
        assertThat(countCachePdfs(retryOkId)).isEqualTo(1);

        // 显式重试：FAILED 后再次 POST 会新建任务；转换器恢复后成功。
        fakeConverter.reset();
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.FAIL_NON_RETRYABLE);
        long retriedId = upload(teacher, courseId, "显式重试", "explicit-retry.docx", docx);
        updateStatus(teacher, retriedId, "PUBLISHED");
        startPreview(teacher, retriedId);
        assertThat(awaitTerminal(teacher, retriedId).path("status").asText()).isEqualTo("FAILED");
        assertThat(fakeConverter.calls()).isEqualTo(1);
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.VALID);
        MvcResult retriedStart = startPreview(teacher, retriedId);
        assertThat(retriedStart.getResponse().getStatus()).isIn(200, 202);
        assertThat(awaitTerminal(teacher, retriedId).path("status").asText()).isEqualTo("READY");
        assertThat(fakeConverter.calls()).isEqualTo(2);
        assertThat(getPreviewContent(student, retriedId).getResponse().getStatus()).isEqualTo(200);

        // 转换器不可用：POST 返回 503 PREVIEW_CONVERTER_UNAVAILABLE；GET 保持 NOT_STARTED；下载不受影响。
        fakeConverter.reset();
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.UNAVAILABLE);
        long unavailableId = upload(teacher, courseId, "转换器不可用", "no-converter.docx", docx);
        updateStatus(teacher, unavailableId, "PUBLISHED");
        MvcResult unavailable = startPreview(student, unavailableId);
        assertThat(unavailable.getResponse().getStatus()).isEqualTo(503);
        assertThat(body(unavailable).path("code").asInt()).isEqualTo(50302);
        assertThat(body(unavailable).path("message").asText()).contains("下载原文件");
        JsonNode notStarted = data(getPreview(student, unavailableId));
        assertThat(notStarted.path("status").asText()).isEqualTo("NOT_STARTED");
        assertThat(notStarted.path("renderMode").asText()).isEqualTo("PDF");
        assertThat(notStarted.path("errorCode").isNull()).isTrue();
        MvcResult notReady = getPreviewContent(student, unavailableId);
        assertThat(notReady.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(notReady).path("code").asInt()).isEqualTo(40902);
        assertOriginalDownloadable(student, unavailableId, docx);
    }

    @Test
    void invalidUnsupportedAndOversizedSourcesAreRejected() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");

        // 1) 不支持的类型（.doc 未放行）：GET/POST/Content 均返回 422 PREVIEW_UNSUPPORTED_TYPE。
        byte[] legacyBytes = "legacy .doc payload".getBytes(StandardCharsets.UTF_8);
        long legacyId = insertResourceRow(teacher, "历史 .doc 文档", ".doc", "application/msword",
                legacyBytes, "blobs/legacy-" + UUID.randomUUID() + ".doc");
        for (MvcResult result : new MvcResult[]{
                getPreview(teacher, legacyId), startPreview(teacher, legacyId), getPreviewContent(teacher, legacyId)}) {
            assertThat(result.getResponse().getStatus()).isEqualTo(422);
            assertThat(body(result).path("code").asInt()).isEqualTo(42202);
        }

        // 2) 超过预览大小限制的 Markdown：422 PREVIEW_SOURCE_TOO_LARGE，但原件仍可下载。
        byte[] oversized = "a".repeat((int) PREVIEW_MAX_SOURCE_BYTES + 20_000).getBytes(StandardCharsets.UTF_8);
        long oversizedId = upload(teacher, courseId, "超大 Markdown", "oversized.md", oversized);
        updateStatus(teacher, oversizedId, "PUBLISHED");
        for (MvcResult result : new MvcResult[]{
                getPreview(student, oversizedId), startPreview(student, oversizedId), getPreviewContent(student, oversizedId)}) {
            assertThat(result.getResponse().getStatus()).isEqualTo(422);
            assertThat(body(result).path("code").asInt()).isEqualTo(42204);
        }
        assertOriginalDownloadable(student, oversizedId, oversized);

        // 3) 上传后被篡改/损坏的 .docx（大小一致但非 OOXML）：POST 返回 422 PREVIEW_SOURCE_INVALID。
        byte[] docx = ooxml("word/document.xml");
        long corruptedId = upload(teacher, courseId, "损坏的 Word", "corrupted.docx", docx);
        updateStatus(teacher, corruptedId, "PUBLISHED");
        String storageKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM resource WHERE id = ?", String.class, corruptedId);
        Path blob = fileStore.resolveStorageKey(storageKey);
        byte[] garbage = new byte[(int) Files.size(blob)];
        Arrays.fill(garbage, (byte) 'x');
        Files.write(blob, garbage);
        MvcResult corruptedStart = startPreview(student, corruptedId);
        assertThat(corruptedStart.getResponse().getStatus()).isEqualTo(422);
        assertThat(body(corruptedStart).path("code").asInt()).isEqualTo(42203);
        assertThat(data(getPreview(student, corruptedId)).path("status").asText()).isEqualTo("NOT_STARTED");
        assertThat(fakeConverter.calls()).isZero();

        // 4) 存储文件缺失（大小与元数据不一致）：GET/POST 返回 409 CONFLICT，不泄露内部路径。
        long missingId = upload(teacher, courseId, "文件丢失", "missing.md", markdownBytes());
        updateStatus(teacher, missingId, "PUBLISHED");
        String missingKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM resource WHERE id = ?", String.class, missingId);
        Files.delete(fileStore.resolveStorageKey(missingKey));
        MvcResult missing = startPreview(student, missingId);
        assertThat(missing.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(missing).path("code").asInt()).isEqualTo(40901);
        assertThat(body(missing).path("message").asText()).doesNotContain("storage").doesNotContain("blobs");
        assertThat(getPreview(student, missingId).getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void deletingResourceEvictsPreviewCacheAndInvalidatesAccess() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        byte[] docx = ooxml("word/document.xml");
        long id = upload(teacher, courseId, "待删除资源", "to-delete.docx", docx);
        updateStatus(teacher, id, "PUBLISHED");
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.BLOCK);
        fakeConverter.armGate();
        assertThat(startPreview(teacher, id).getResponse().getStatus()).isEqualTo(202);
        assertThat(fakeConverter.awaitEntered(5000)).isTrue();
        fakeConverter.releaseGate();
        assertThat(awaitTerminal(teacher, id).path("status").asText()).isEqualTo("READY");
        assertThat(countCachePdfs(id)).isEqualTo(1);
        assertThat(getPreviewContent(student, id).getResponse().getStatus()).isEqualTo(200);

        mockMvc.perform(delete("/api/v1/resources/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());

        // 删除后：缓存目录被清理、预览与内容均 404（不泄露已删除资源），无法再触发转换。
        assertThat(Files.exists(previewCache.resourceCacheDirectory(id))).isFalse();
        assertThat(getPreview(student, id).getResponse().getStatus()).isEqualTo(404);
        assertThat(startPreview(student, id).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreviewContent(student, id).getResponse().getStatus()).isEqualTo(404);
        assertThat(fakeConverter.calls()).isEqualTo(1);
    }

    // ---------------------------------------------------------------- helpers

    private ResultActions uploadDirect(String token, long targetCourseId, String title, String fileName, byte[] bytes)
            throws Exception {
        return mockMvc.perform(multipart("/api/v1/resources")
                .file(new MockMultipartFile("file", fileName, "application/octet-stream", bytes))
                .param("courseId", String.valueOf(targetCourseId))
                .param("title", title)
                .param("description", "预览测试资源")
                .header(HttpHeaders.AUTHORIZATION, bearer(token)));
    }

    private long upload(String token, long targetCourseId, String title, String fileName, byte[] bytes)
            throws Exception {
        MvcResult result = uploadDirect(token, targetCourseId, title, fileName, bytes)
                .andExpect(status().isCreated()).andReturn();
        return body(result).path("data").path("id").asLong();
    }

    private void updateStatus(String token, long resourceId, String targetStatus) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "状态切换-" + targetStatus);
        payload.put("description", "预览状态测试");
        payload.put("status", targetStatus);
        mockMvc.perform(put("/api/v1/resources/{id}", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());
    }

    private MvcResult startPreview(String token, long resourceId) throws Exception {
        return mockMvc.perform(post("/api/v1/resources/{id}/preview", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andReturn();
    }

    private MvcResult getPreview(String token, long resourceId) throws Exception {
        return mockMvc.perform(get("/api/v1/resources/{id}/preview", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andReturn();
    }

    private MvcResult getPreviewContent(String token, long resourceId) throws Exception {
        return mockMvc.perform(get("/api/v1/resources/{id}/preview/content", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andReturn();
    }

    private JsonNode awaitTerminal(String token, long resourceId) throws Exception {
        long deadline = System.nanoTime() + 10_000_000_000L;
        JsonNode last = null;
        while (System.nanoTime() < deadline) {
            MvcResult result = getPreview(token, resourceId);
            assertThat(result.getResponse().getStatus()).isEqualTo(200);
            last = data(result);
            String status = last.path("status").asText();
            if ("READY".equals(status) || "FAILED".equals(status)) {
                return last;
            }
            Thread.sleep(40L);
        }
        throw new AssertionError("预览任务未在 10 秒内进入终态，最后状态: " + last);
    }

    private void assertOriginalDownloadable(String token, long resourceId, byte[] expected) throws Exception {
        MvcResult download = mockMvc.perform(get("/api/v1/resources/{id}/download", resourceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk()).andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(expected);
    }

    private long countCachePdfs(long resourceId) throws IOException {
        Path directory = previewCache.resourceCacheDirectory(resourceId);
        if (!Files.isDirectory(directory)) {
            return 0;
        }
        try (var files = Files.list(directory)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".pdf")).count();
        }
    }

    private long insertResourceRow(String token, String title, String extension, String mimeType,
                                   byte[] bytes, String storageKey) throws Exception {
        long uploaderId = userId("teacher01");
        String sha = sha256(bytes);
        Path blob = fileStore.resolveStorageKey(storageKey);
        Files.createDirectories(blob.getParent());
        Files.write(blob, bytes);
        return insertAndReturnId("""
                INSERT INTO resource (course_id, title, description, status, original_file_name, storage_key,
                    extension, mime_type, file_size, sha256, created_by, updated_by)
                VALUES (?, ?, '预览测试资源', 'PUBLISHED', ?, ?, ?, ?, ?, ?, ?, ?)
                """, courseId, title, "legacy.doc", storageKey, extension, mimeType, bytes.length, sha,
                uploaderId, uploaderId);
    }

    private long createCourse(String status, String title) {
        return insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, ?, 'preview integration test', ?, ?, ?)
                """, uniqueCode(), title, status, teacherId, teacherId);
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

    private String createStudent(String username, String password) {
        long id = insertAndReturnId("""
                INSERT INTO sys_user (username, password_hash, display_name, enabled)
                SELECT ?, password_hash, ?, TRUE FROM sys_user WHERE username = 'student01'
                """, username, "未选课学员");
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT ?, id FROM sys_role WHERE role_code = 'STUDENT'
                """, id);
        try {
            return login(username, password);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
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
        return jdbcTemplate.queryForObject("SELECT id FROM sys_user WHERE username = ?", Long.class, username);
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

    private JsonNode data(MvcResult result) throws Exception {
        return body(result).path("data");
    }

    private static byte[] markdownBytes() {
        return ("# 课程预览安全测试\n\n"
                + "<script>alert('xss')</script>\n\n"
                + "<img src=x onerror=\"alert('xss')\">\n\n"
                + "[危险链接](javascript:alert('xss'))\n\n"
                + "正常内容：**加粗**、`代码`、[课程主页](https://example.com/course)。\n")
                .getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] ooxml(String mainPart) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="xml" ContentType="application/xml"/>
                </Types>
                """.getBytes(StandardCharsets.UTF_8));
        entries.put(mainPart, """
                <?xml version="1.0" encoding="UTF-8"?>
                <document><body>preview test</body></document>
                """.getBytes(StandardCharsets.UTF_8));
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

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String uniqueCode() {
        return "PV-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static Path createTempDirectory(String prefix) {
        try {
            return Files.createTempDirectory(prefix).toAbsolutePath().normalize();
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static void deleteRecursivelyQuietly(Path root) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (var paths = Files.walk(root)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 清理失败不影响断言结果。
                }
            });
        } catch (IOException ignored) {
            // 临时目录由系统回收。
        }
    }
}
