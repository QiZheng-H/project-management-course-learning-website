package com.spm.preview;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.preview.service.PreviewCache;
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
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.util.Comparator;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 有界队列、超时失败、删除取消等资源受限路径的集成测试。
 *
 * <p>独立 Spring 上下文：max-concurrency=1、queue-capacity=1、timeout=350ms、max-attempts=1，
 * 使用可阻塞/挂起的 Fake 转换器，不依赖 LibreOffice。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@Import(PreviewQueueIntegrationTest.FakeConverterConfig.class)
class PreviewQueueIntegrationTest {

    private static final Path STORAGE_ROOT = createTempDirectory("spm-preview-q-storage-");
    private static final Path CACHE_ROOT = createTempDirectory("spm-preview-q-cache-");
    private static final Path WORK_ROOT = createTempDirectory("spm-preview-q-work-");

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

    private long courseId;

    @DynamicPropertySource
    static void previewProperties(DynamicPropertyRegistry registry) {
        registry.add("SPM_STORAGE_ROOT", STORAGE_ROOT::toString);
        registry.add("SPM_STORAGE_MAX_FILE_SIZE_BYTES", () -> "1000000");
        registry.add("SPM_STORAGE_CHUNK_SIZE_BYTES", () -> "65536");
        registry.add("app.preview.cache-root", CACHE_ROOT::toString);
        registry.add("app.preview.work-root", WORK_ROOT::toString);
        registry.add("app.preview.max-source-bytes", () -> "100000");
        registry.add("app.preview.max-concurrency", () -> "1");
        registry.add("app.preview.queue-capacity", () -> "1");
        registry.add("app.preview.timeout", () -> "350ms");
        registry.add("app.preview.max-attempts", () -> "1");
    }

    @BeforeEach
    void setUp() {
        fakeConverter.reset();
        long teacherId = userId("teacher01");
        long studentId = userId("student01");
        courseId = insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, '预览队列集成测试课程', 'preview queue integration test', 'PUBLISHED', ?, ?)
                """, "PQ-" + UUID.randomUUID().toString().substring(0, 8), teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'LEAD_TEACHER', ?, ?)
                """, courseId, teacherId, teacherId, teacherId);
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
    void boundedQueueRejectsThirdDistinctResourceWhileSingleFlightRequestsReuseSlots() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        long first = upload(teacher, "队列一", "first.docx");
        long second = upload(teacher, "队列二", "second.docx");
        long third = upload(teacher, "队列三", "third.docx");

        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.BLOCK);
        fakeConverter.armGate();

        MvcResult firstStart = startPreview(teacher, first);
        assertThat(firstStart.getResponse().getStatus()).isEqualTo(202);
        assertThat(data(firstStart).path("status").asText()).isIn("QUEUED", "CONVERTING");
        assertThat(fakeConverter.awaitEntered(5000)).isTrue();

        // 唯一工作线程被占用，第二个资源进入容量为 1 的队列。
        MvcResult secondStart = startPreview(teacher, second);
        assertThat(secondStart.getResponse().getStatus()).isEqualTo(202);
        assertThat(data(secondStart).path("status").asText()).isEqualTo("QUEUED");

        // 队列已满时：同资源重复触发必须单飞复用（202），新的第三个资源才被拒绝（503 PREVIEW_QUEUE_FULL）。
        MvcResult firstAgain = startPreview(teacher, first);
        assertThat(firstAgain.getResponse().getStatus()).isEqualTo(202);
        MvcResult secondAgain = startPreview(teacher, second);
        assertThat(secondAgain.getResponse().getStatus()).isEqualTo(202);
        assertThat(fakeConverter.calls()).isEqualTo(1);

        MvcResult rejected = startPreview(teacher, third);
        assertThat(rejected.getResponse().getStatus()).isEqualTo(503);
        assertThat(body(rejected).path("code").asInt()).isEqualTo(50301);
        assertThat(body(rejected).path("message").asText()).contains("稍后重试");
        // 被拒绝的资源保持 NOT_STARTED，未产生缓存/队列残留；不阻塞 Web 线程（请求立即返回）。
        assertThat(data(getPreview(teacher, third)).path("status").asText()).isEqualTo("NOT_STARTED");
        assertThat(getPreviewContent(teacher, third).getResponse().getStatus()).isEqualTo(409);

        fakeConverter.releaseGate();
        assertThat(awaitTerminal(teacher, first).path("status").asText()).isEqualTo("READY");
        assertThat(awaitTerminal(teacher, second).path("status").asText()).isEqualTo("READY");
        assertThat(fakeConverter.calls()).isEqualTo(2);
        assertThat(getPreviewContent(teacher, first).getResponse().getStatus()).isEqualTo(200);
        assertThat(getPreviewContent(teacher, second).getResponse().getStatus()).isEqualTo(200);
        // 队列已空出后，之前被拒绝的资源可重新触发并成功。
        assertThat(startPreview(teacher, third).getResponse().getStatus()).isEqualTo(202);
        assertThat(awaitTerminal(teacher, third).path("status").asText()).isEqualTo("READY");
        assertThat(fakeConverter.calls()).isEqualTo(3);
        assertThat(awaitWorkRootEmpty()).isTrue();
    }

    @Test
    void timeoutMarksJobFailedWithStableCodeAndCleansAttemptDirectory() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        byte[] docx = ooxml();
        long id = uploadBytes(teacher, "超时文档", "timeout.docx", docx);
        jdbcTemplate.update("UPDATE resource SET status = 'PUBLISHED' WHERE id = ?", id);

        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.HANG);
        MvcResult start = startPreview(student, id);
        assertThat(start.getResponse().getStatus()).isEqualTo(202);
        JsonNode failed = awaitTerminal(student, id);
        assertThat(failed.path("status").asText()).isEqualTo("FAILED");
        assertThat(failed.path("errorCode").asText()).isEqualTo("PREVIEW_TIMEOUT");
        assertThat(failed.path("retryable").asBoolean()).isTrue();
        assertThat(failed.path("message").asText()).contains("超时").contains("下载原文件");
        assertThat(fakeConverter.calls()).isEqualTo(1);
        assertThat(countCachePdfs(id)).isZero();
        assertThat(awaitWorkRootEmpty()).isTrue();

        MvcResult content = getPreviewContent(student, id);
        assertThat(content.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(content).path("code").asInt()).isEqualTo(40903);
        // 失败不影响原件下载。
        MvcResult download = mockMvc.perform(get("/api/v1/resources/{id}/download", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andReturn();
        assertThat(download.getResponse().getContentAsByteArray()).isEqualTo(docx);
        // 失败后显式重试（转换器恢复）可成功。
        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.VALID);
        assertThat(startPreview(student, id).getResponse().getStatus()).isIn(200, 202);
        assertThat(awaitTerminal(student, id).path("status").asText()).isEqualTo("READY");
        assertThat(fakeConverter.calls()).isEqualTo(2);
        assertThat(getPreviewContent(student, id).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void deletingQueuedOrRunningResourceCancelsConversionAndPreventsCachePublish() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        long running = upload(teacher, "执行中资源", "running.docx");
        long queued = upload(teacher, "排队中资源", "queued.docx");

        fakeConverter.setMode(FakeOfficePreviewConverter.Mode.BLOCK);
        fakeConverter.armGate();
        assertThat(startPreview(teacher, running).getResponse().getStatus()).isEqualTo(202);
        assertThat(fakeConverter.awaitEntered(5000)).isTrue();
        assertThat(data(startPreview(teacher, queued)).path("status").asText()).isEqualTo("QUEUED");

        mockMvc.perform(delete("/api/v1/resources/{id}", queued)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/resources/{id}", running)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
        fakeConverter.releaseGate();

        // 被取消的任务不得写出缓存，也不得留下 attempt 目录。
        assertThat(awaitWorkRootEmpty()).isTrue();
        assertThat(countCachePdfs(running)).isZero();
        assertThat(countCachePdfs(queued)).isZero();
        assertThat(Files.exists(previewCache.resourceCacheDirectory(running))).isFalse();
        assertThat(getPreview(teacher, running).getResponse().getStatus()).isEqualTo(404);
        assertThat(getPreview(teacher, queued).getResponse().getStatus()).isEqualTo(404);
        assertThat(fakeConverter.calls()).isEqualTo(1);

        // 取消后线程池可继续处理新任务。
        long next = upload(teacher, "取消后新资源", "after-cancel.docx");
        assertThat(startPreview(teacher, next).getResponse().getStatus()).isEqualTo(202);
        assertThat(awaitTerminal(teacher, next).path("status").asText()).isEqualTo("READY");
        assertThat(fakeConverter.calls()).isEqualTo(2);
    }

    // ---------------------------------------------------------------- helpers

    private long upload(String token, String title, String fileName) throws Exception {
        return uploadBytes(token, title, fileName, ooxml());
    }

    private long uploadBytes(String token, String title, String fileName, byte[] bytes) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/v1/resources")
                        .file(new MockMultipartFile("file", fileName, "application/octet-stream", bytes))
                        .param("courseId", String.valueOf(courseId))
                        .param("title", title)
                        .param("description", "队列测试资源")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isCreated()).andReturn();
        return body(result).path("data").path("id").asLong();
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
            Thread.sleep(30L);
        }
        throw new AssertionError("预览任务未在 10 秒内进入终态，最后状态: " + last);
    }

    private boolean awaitWorkRootEmpty() throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            try (var entries = Files.list(WORK_ROOT)) {
                if (entries.findAny().isEmpty()) {
                    return true;
                }
            } catch (IOException exception) {
                return false;
            }
            Thread.sleep(40L);
        }
        return false;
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

    private static byte[] ooxml() throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="xml" ContentType="application/xml"/>
                </Types>
                """.getBytes(StandardCharsets.UTF_8));
        entries.put("word/document.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <document><body>queue test</body></document>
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

    private static String bearer(String token) {
        return "Bearer " + token;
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
