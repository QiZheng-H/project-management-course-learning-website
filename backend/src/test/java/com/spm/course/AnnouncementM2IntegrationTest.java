package com.spm.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AnnouncementM2IntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long courseId;
    private long teacherId;
    private long studentId;
    private long otherTeacherId;
    private long outsiderId;

    @BeforeEach
    void setUp() {
        teacherId = userId("teacher01");
        studentId = userId("student01");
        otherTeacherId = createTeacher("m2annteacher01", "公告协作教师");
        outsiderId = createTeacher("m2annoutsider01", "公告无关教师");
        courseId = insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, 'M2 公告集成测试课程', 'announcement integration test', 'PUBLISHED', ?, ?)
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
    void announcementLifecyclePinsPublishedOnlyAndPreservesOrResetsPublishedAt() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String otherTeacher = login("m2annteacher01", "Teacher@123");

        MvcResult createdA = createAnnouncement(teacher, "A 公告", "第一版内容", "DRAFT", null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.pinned").value(false))
                .andExpect(jsonPath("$.data.publishedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.createdBy").value(teacherId))
                .andReturn();
        long aId = body(createdA).path("data").path("id").asLong();
        assertThat(body(createdA).path("data").path("publishedAt").isNull()).isTrue();
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/announcements/{id}", aId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());

        // 普通团队成员可编辑/发布；publishedAt 首次发布写入，保持 PUBLISHED 的后续编辑不刷新它。
        String firstPublishedAt = body(updateAnnouncement(otherTeacher, aId, "A 公告（已发布）", "已发布内容",
                "PUBLISHED", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(aId))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
                .andReturn()).path("data").path("publishedAt").asText();
        assertThat(firstPublishedAt).isNotBlank();
        String stillPublishedAt = body(updateAnnouncement(teacher, aId, "A 公告（再编辑）", "已发布内容 v2",
                "PUBLISHED", false).andExpect(status().isOk()).andReturn())
                .path("data").path("publishedAt").asText();
        assertThat(stillPublishedAt).isEqualTo(firstPublishedAt);
        mockMvc.perform(get("/api/v1/announcements/{id}", aId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("A 公告（再编辑）"));

        // 第二位团队成员发布 B；置顶 A 后学员列表首位必须是 A（不受发布时间先后影响）。
        long bId = body(createAnnouncement(otherTeacher, "B 公告", "较早/较晚都不影响置顶测试",
                "PUBLISHED", false).andExpect(status().isCreated()).andReturn())
                .path("data").path("id").asLong();
        mockMvc.perform(patch("/api/v1/announcements/{id}/pin", aId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pinned\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pinned").value(true))
                .andExpect(jsonPath("$.data.publishedAt").value(firstPublishedAt));
        MvcResult studentList = mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(2)))
                .andReturn();
        assertThat(body(studentList).path("data").path("records").get(0).path("id").asLong()).isEqualTo(aId);
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId)).param("status", "DRAFT")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2));
        mockMvc.perform(patch("/api/v1/announcements/{id}/pin", aId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pinned\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pinned").value(false));

        // 草稿可以被置顶，但置顶不绕过发布门槛，学员看不到；发布后才对学员置顶显示。
        long cId = body(createAnnouncement(teacher, "C 草稿", "草稿正文", "DRAFT", true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.pinned").value(true))
                .andReturn()).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2));
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId)).param("status", "DRAFT")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(cId));
        mockMvc.perform(get("/api/v1/announcements/{id}", cId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        updateAnnouncement(teacher, cId, "C 已发布", "C 正文", "PUBLISHED", true)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.publishedAt").isNotEmpty());
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.records[0].id").value(cId));

        // 归档清空 publishedAt 并对学员不可见；重新发布写新时间。
        String archived = updateAnnouncement(teacher, aId, "A 公告", "已发布内容 v2", "ARCHIVED", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ARCHIVED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(archived).path("data").path("publishedAt").isNull()).isTrue();
        mockMvc.perform(get("/api/v1/announcements/{id}", aId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2));
        updateAnnouncement(teacher, aId, "A 公告（再发布）", "content", "PUBLISHED", false)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.publishedAt").isNotEmpty());

        // 删除 C 后学员总数减一，原 id 详情不可达。
        mockMvc.perform(delete("/api/v1/announcements/{id}", cId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.announcementId").value(cId))
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/v1/announcements/{id}", cId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(2));
        assertThat(bId).isPositive();
    }

    @Test
    void announcementValidationPermissionsAndPageScopeAreEnforced() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String outsider = login("m2annoutsider01", "Teacher@123");
        String admin = login("admin01", "Admin@123");

        mockMvc.perform(get("/api/v1/announcements").param("courseId", String.valueOf(courseId)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/announcements")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementCreateJson("学员越权", "正文", null, null)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(post("/api/v1/announcements")
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementCreateJson("外团队越权", "正文", null, null)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/announcements").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/announcements").param("courseId", "99999999")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/announcements").param("courseId", String.valueOf(courseId))
                        .param("page", "0").header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/announcements").param("courseId", String.valueOf(courseId))
                        .param("status", "DELETED").header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));

        long id = body(createAnnouncement(teacher, "合法公告", "合法正文", null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.pinned").value(false))
                .andReturn()).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/announcements/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/announcements").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/announcements/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/announcements/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementUpdateJson("越权修改", "正文", "DRAFT", false)))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/announcements/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementUpdateJson("学员修改", "正文", "PUBLISHED", false)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/announcements/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider)))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/announcements/{id}/pin", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(outsider))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"pinned\":true}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/announcements")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementCreateJson("", "正文", null, null)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post("/api/v1/announcements")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementCreateJson("标题", "   ", null, null)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post("/api/v1/announcements")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(announcementCreateJson("标题", "正文", "DELETED", null)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(put("/api/v1/announcements/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"缺 pinned\",\"content\":\"正文\",\"status\":\"DRAFT\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/announcements/{id}/pin", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));

        // 课程不在 PUBLISHED 时，即使已有选课，学员也不可见公告（课程访问服务统一判定）。
        jdbcTemplate.update("UPDATE course SET status = 'DRAFT' WHERE id = ?", courseId);
        mockMvc.perform(get("/api/v1/announcements")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/announcements").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void databaseConstraintPairsPublishedAtWithPublishedStatus() {
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO announcement (course_id, title, content, status)
                VALUES (?, '非法已发布', '缺少 published_at', 'PUBLISHED')
                """, courseId))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO announcement (course_id, title, content, status, published_at)
                VALUES (?, '非法草稿', '草稿却有发布时间', 'DRAFT', CURRENT_TIMESTAMP)
                """, courseId))
                .isInstanceOf(DataIntegrityViolationException.class);
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE'
                """, String.class);
        assertThat(tables).contains("resource", "resource_upload_session", "resource_upload_part", "announcement");
        assertThat(outsiderId).isPositive();
    }

    private ResultActions createAnnouncement(
            String token, String title, String content, String status, Boolean pinned) throws Exception {
        return mockMvc.perform(post("/api/v1/announcements")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(announcementCreateJson(title, content, status, pinned)));
    }

    private ResultActions updateAnnouncement(
            String token, long id, String title, String content, String status, boolean pinned) throws Exception {
        return mockMvc.perform(put("/api/v1/announcements/{id}", id)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(announcementUpdateJson(title, content, status, pinned)));
    }

    private String announcementCreateJson(String title, String content, String status, Boolean pinned)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("courseId", courseId);
        payload.put("title", title);
        payload.put("content", content);
        payload.put("status", status);
        payload.put("pinned", pinned);
        return objectMapper.writeValueAsString(payload);
    }

    private String announcementUpdateJson(String title, String content, String status, boolean pinned)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("content", content);
        payload.put("status", status);
        payload.put("pinned", pinned);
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

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String uniqueCode() {
        return "AN-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
