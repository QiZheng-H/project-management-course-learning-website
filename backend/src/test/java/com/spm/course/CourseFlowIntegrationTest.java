package com.spm.course;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.course.service.CourseAccessActor;
import com.spm.course.service.CourseAccessDecision;
import com.spm.course.service.CourseAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CourseFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private CourseAccessService courseAccessService;

    private long teacherId;
    private long studentId;
    private long adminId;
    private long teacher02Id;

    @BeforeEach
    void setUp() {
        teacherId = userId("teacher01");
        studentId = userId("student01");
        adminId = userId("admin01");
        teacher02Id = createTeacher("teacher02", "协作教师");
    }

    @Test
    void createCourseAutoRegistersLeadAndRoleScopedListDetailFollowPublishState() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String otherTeacher = login("teacher02", "Teacher@123");
        String student = login("student01", "Student@123");
        String admin = login("admin01", "Admin@123");
        String code = uniqueCode();

        MvcResult created = createCourse(teacher, code, "软件项目管理实践", "课程摘要", "课程描述")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseCode").value(code))
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.chapters").isArray())
                .andExpect(jsonPath("$.data.chapters.length()").value(0))
                .andExpect(jsonPath("$.data.teachingTeam[0].userId").value(teacherId))
                .andExpect(jsonPath("$.data.teachingTeam[0].teamRole").value("LEAD_TEACHER"))
                .andExpect(jsonPath("$.data.teachingTeam[0].username").value("teacher01"))
                .andReturn();
        long courseId = body(created).path("data").path("id").asLong();

        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(courseId));
        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(courseId));

        String update = courseUpdateJson("软件项目管理实践（修订）", "新的摘要", "新的描述", "PUBLISHED");
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("软件项目管理实践（修订）"))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));

        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].title").value("软件项目管理实践（修订）"));
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));
    }

    @Test
    void createUpdateValidationAndRoleGuardsUseUnifiedEnvelopes() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String code = uniqueCode();

        mockMvc.perform(post("/api/v1/courses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseCreateJson(code, "未登录课程", null, null)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(post("/api/v1/courses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseCreateJson(code, "学员越权课程", null, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(post("/api/v1/courses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseCreateJson("含 空格", "非法编码", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post("/api/v1/courses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseCreateJson(code, "   ", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        createCourse(teacher, code, "可创建课程", null, null).andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/courses")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseCreateJson(code.toLowerCase(), "重复课程", null, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
        mockMvc.perform(get("/api/v1/courses").param("keyword", "x".repeat(101))
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/courses").param("page", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/courses").param("size", "101")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/courses/{id}", 99999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(put("/api/v1/courses/{id}", 99999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("不存在", null, null, "DRAFT")))
                .andExpect(status().isNotFound());
        long existingCourseId = jdbcTemplate.queryForObject(
                "SELECT id FROM course WHERE LOWER(course_code) = LOWER(?)", Long.class, code);
        mockMvc.perform(put("/api/v1/courses/{id}", existingCourseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("", null, null, "PUBLISHED")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(put("/api/v1/courses/{id}", existingCourseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("非法状态", null, null, "OFFLINE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void chapterTreeSupportsCrudCycleGuardAndBlockedPublishedDeletion() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String code = uniqueCode();
        long courseId = body(createCourse(teacher, code, "章节树课程", null, null)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long otherCourseId = body(createCourse(teacher, uniqueCode(), "另一门课程", null, null)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();

        MvcResult rootResult = createChapter(teacher, courseId, null, "第一章", "## 范围基准", 0, "DRAFT")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.parentId").doesNotExist())
                .andReturn();
        long rootId = body(rootResult).path("data").path("id").asLong();
        long childId = body(createChapter(teacher, courseId, rootId, "1.1 范围说明书", "内容", 0, "DRAFT")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long grandchildId = body(createChapter(teacher, courseId, childId, "1.1.1 WBS", "内容", 0, "DRAFT")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long secondRootId = body(createChapter(teacher, courseId, null, "第二章", "内容", 1, "DRAFT")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();

        MvcResult detail = mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chapters.length()").value(4))
                .andReturn();
        List<Long> orderedIds = new ArrayList<>();
        body(detail).path("data").path("chapters").forEach(item -> orderedIds.add(item.path("id").asLong()));
        assertThat(orderedIds).containsExactly(rootId, childId, grandchildId, secondRootId);

        MvcResult otherRoot = createChapter(teacher, otherCourseId, null, "其他课程章节", null, 0, "DRAFT")
                .andExpect(status().isCreated()).andReturn();
        long otherChapterId = body(otherRoot).path("data").path("id").asLong();
        mockMvc.perform(put("/api/v1/courses/{cid}/chapters/{chid}", courseId, childId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(grandchildId, "形成环", null, 0, "DRAFT")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(put("/api/v1/courses/{cid}/chapters/{chid}", courseId, rootId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(rootId, "指向自身", null, 0, "DRAFT")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(put("/api/v1/courses/{cid}/chapters/{chid}", courseId, childId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(otherChapterId, "跨课程父章节", null, 0, "DRAFT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(post("/api/v1/courses/{id}/chapters", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(otherChapterId, "跨课程挂载", null, 0, "DRAFT")))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/api/v1/courses/{cid}/chapters/{chid}", courseId, rootId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(null, "第一章（已发布）", "## 已发布内容", 0, "PUBLISHED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));
        mockMvc.perform(delete("/api/v1/courses/{cid}/chapters/{chid}", courseId, rootId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
        mockMvc.perform(put("/api/v1/courses/{cid}/chapters/{chid}", courseId, rootId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(null, "第一章（草稿）", "## 内容", 0, "DRAFT")))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/courses/{cid}/chapters/{chid}", courseId, childId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chapterId").value(childId))
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chapters.length()").value(2));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course_chapter WHERE id IN (?, ?)", Integer.class, childId, grandchildId))
                .isZero();
        mockMvc.perform(delete("/api/v1/courses/{cid}/chapters/{chid}", courseId, childId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isNotFound());
    }

    @Test
    void teachingTeamReplacementValidatesAccountsAndControlsManagementPermission() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String otherTeacher = login("teacher02", "Teacher@123");
        String admin = login("admin01", "Admin@123");
        long courseId = body(createCourse(teacher, uniqueCode(), "教学团队课程", null, null)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();

        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacherId, "LEAD_TEACHER"), member(teacher02Id, "ASSISTANT")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseId").value(courseId))
                .andExpect(jsonPath("$.data.members.length()").value(2))
                .andExpect(jsonPath("$.data.members[0].userId").value(teacherId))
                .andExpect(jsonPath("$.data.members[1].displayName").value("协作教师"));

        mockMvc.perform(get("/api/v1/courses").param("keyword", "教学团队课程")
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("无权编辑", null, null, "DRAFT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(post("/api/v1/courses/{id}/chapters", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON).content(chapterJson(null, "越权章节", null, 0, "DRAFT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacher02Id, "LEAD_TEACHER")))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacher02Id, "TEACHER")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(studentId, "TEACHER"), member(teacherId, "LEAD_TEACHER")))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacherId, "LEAD_TEACHER"), member(teacherId, "TEACHER")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"members\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacher02Id, "LEAD_TEACHER"),
                                member(teacherId, "TEACHER")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.members[0].userId").value(teacher02Id))
                .andExpect(jsonPath("$.data.members[0].teamRole").value("LEAD_TEACHER"));
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("原负责人已无权限", null, null, "DRAFT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("新负责人可编辑", null, null, "DRAFT")))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacherId, "LEAD_TEACHER")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.members.length()").value(1));
    }

    @Test
    void studentEnrollmentIsIdempotentByGuardAndFiltersPublishedChapters() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String admin = login("admin01", "Admin@123");
        long courseId = body(createCourse(teacher, uniqueCode(), "选课流程课程", "选课摘要", null)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long otherCourseId = body(createCourse(teacher, uniqueCode(), "无权选课课程", null, null)
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long draftChapterId = body(createChapter(teacher, courseId, null, "草稿章节", "草稿内容", 0, "DRAFT")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long publishedChapterId = body(createChapter(teacher, courseId, null, "已发布章节", "已发布内容", 1, "PUBLISHED")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("选课流程课程", "选课摘要", null, "PUBLISHED")))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/enrollments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":" + courseId + "}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":" + courseId + "}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/enrollments/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"courseId\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"courseId\":99999999}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/courses").param("keyword", "选课流程课程")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"courseId\":" + otherCourseId + "}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        MvcResult enrollment = mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"courseId\":" + courseId + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.studentId").value(studentId))
                .andExpect(jsonPath("$.data.courseId").value(courseId))
                .andExpect(jsonPath("$.data.course.title").value("选课流程课程"))
                .andReturn();
        long enrollmentId = body(enrollment).path("data").path("id").asLong();
        mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"courseId\":" + courseId + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
        mockMvc.perform(post("/api/v1/enrollments")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"courseId\":" + courseId + "}"))
                .andExpect(status().isForbidden());

        MvcResult mine = mockMvc.perform(get("/api/v1/enrollments/me")
                        .param("page", "1").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(100))
                .andReturn();
        JsonNode records = body(mine).path("data").path("records");
        assertThat(records.size()).isGreaterThanOrEqualTo(1);
        assertThat(records.findValuesAsText("id")).contains(String.valueOf(enrollmentId));
        assertThat(body(mine).path("data").path("total").asLong()).isEqualTo(records.size());

        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.chapters.length()").value(1))
                .andExpect(jsonPath("$.data.chapters[0].id").value(publishedChapterId))
                .andExpect(jsonPath("$.data.chapters[0].title").value("已发布章节"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course_chapter WHERE id = ?", Integer.class, draftChapterId)).isEqualTo(1);

        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("选课流程课程", "选课摘要", null, "ARCHIVED")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/enrollments/me").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanCreateAndManageCoursesWithoutBeingATeacherAccount() throws Exception {
        String admin = login("admin01", "Admin@123");
        String teacher = login("teacher01", "Teacher@123");
        String code = uniqueCode();
        MvcResult created = createCourse(admin, code, "管理员创建课程", null, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.teachingTeam.length()").value(0))
                .andReturn();
        long courseId = body(created).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(put("/api/v1/courses/{id}", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseUpdateJson("管理员发布课程", "管理员可管理全部课程", null, "PUBLISHED")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));
        mockMvc.perform(post("/api/v1/courses/{id}/chapters", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(chapterJson(null, "管理员章节", "内容", 0, "PUBLISHED")))
                .andExpect(status().isCreated());
        mockMvc.perform(put("/api/v1/courses/{id}/teaching-team", courseId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(teamJson(List.of(member(teacherId, "LEAD_TEACHER")))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/courses").param("keyword", code)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void courseAccessDecisionMatrixUsesCurrentDatabaseAndDoesNotCache() {
        long courseId = insertCourseDraft(teacherId, uniqueCode());
        long outsiderId = createTeacher("outsider01", "无关教师");
        long assistantId = createTeacher("assistant01", "助教教师");
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'LEAD_TEACHER', ?, ?)
                """, courseId, teacherId, teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'TEACHER', ?, ?), (?, ?, 'ASSISTANT', ?, ?)
                """, courseId, teacher02Id, teacherId, teacherId, courseId, assistantId, teacherId, teacherId);

        CourseAccessDecision admin = evaluate(courseId, adminId, List.of("ADMIN"));
        assertThat(admin).isEqualTo(new CourseAccessDecision(true, true, true, true, false));
        assertThat(evaluate(courseId, teacherId, List.of("TEACHER")))
                .isEqualTo(new CourseAccessDecision(true, true, true, true, false));
        assertThat(evaluate(courseId, teacher02Id, List.of("TEACHER")))
                .isEqualTo(new CourseAccessDecision(true, false, true, true, false));
        assertThat(evaluate(courseId, assistantId, List.of("TEACHER")))
                .isEqualTo(new CourseAccessDecision(true, false, true, true, false));
        assertThat(evaluate(courseId, outsiderId, List.of("TEACHER")))
                .isEqualTo(new CourseAccessDecision(true, false, false, false, false));
        assertThat(evaluate(courseId, studentId, List.of("STUDENT")))
                .isEqualTo(new CourseAccessDecision(true, false, false, false, false));

        jdbcTemplate.update("UPDATE course SET status = 'PUBLISHED' WHERE id = ?", courseId);
        assertThat(evaluate(courseId, studentId, List.of("STUDENT")).canView()).isFalse();
        jdbcTemplate.update("""
                INSERT INTO course_enrollment (course_id, student_id, created_by, updated_by)
                VALUES (?, ?, ?, ?)
                """, courseId, studentId, studentId, studentId);
        assertThat(evaluate(courseId, studentId, List.of("STUDENT")))
                .isEqualTo(new CourseAccessDecision(true, false, false, true, true));

        jdbcTemplate.update("UPDATE course SET status = 'DRAFT' WHERE id = ?", courseId);
        assertThat(evaluate(courseId, studentId, List.of("STUDENT")).canAttempt()).isFalse();
        jdbcTemplate.update("UPDATE course SET status = 'PUBLISHED' WHERE id = ?", courseId);
        assertThat(evaluate(courseId, studentId, List.of("STUDENT")).canAttempt()).isTrue();
        jdbcTemplate.update("""
                UPDATE course_teaching_team SET team_role = 'LEAD_TEACHER'
                WHERE course_id = ? AND user_id = ?
                """, courseId, teacher02Id);
        assertThat(evaluate(courseId, teacher02Id, List.of("TEACHER")).canManageCourse()).isTrue();
        jdbcTemplate.update("""
                UPDATE course_teaching_team SET team_role = 'TEACHER'
                WHERE course_id = ? AND user_id = ?
                """, courseId, teacher02Id);
        assertThat(evaluate(courseId, teacher02Id, List.of("TEACHER")).canManageCourse()).isFalse();
        jdbcTemplate.update("DELETE FROM course_enrollment WHERE course_id = ? AND student_id = ?",
                courseId, studentId);
        assertThat(evaluate(courseId, studentId, List.of("STUDENT")).canView()).isFalse();

        CourseAccessDecision missing = evaluate(99999999L, adminId, List.of("ADMIN"));
        assertThat(missing).isEqualTo(new CourseAccessDecision(false, false, false, false, false));
        assertThat(courseAccessService.courseTitle(courseId)).isNotNull();
        assertThat(courseAccessService.courseTitle(99999999L)).isNull();
    }

    private CourseAccessDecision evaluate(long courseId, long userId, List<String> roles) {
        return courseAccessService.evaluate(courseId, new CourseAccessActor(userId, roles));
    }

    private ResultActions createCourse(
            String token, String code, String title, String summary, String description) throws Exception {
        return mockMvc.perform(post("/api/v1/courses")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(courseCreateJson(code, title, summary, description)));
    }

    private org.springframework.test.web.servlet.ResultActions createChapter(
            String token, long courseId, Long parentId, String title, String content,
            int sortOrder, String status) throws Exception {
        return mockMvc.perform(post("/api/v1/courses/{id}/chapters", courseId)
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(chapterJson(parentId, title, content, sortOrder, status)));
    }

    private String courseCreateJson(String code, String title, String summary, String description) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("courseCode", code);
        payload.put("title", title);
        payload.put("summary", summary);
        payload.put("description", description);
        return objectMapper.writeValueAsString(payload);
    }

    private String courseUpdateJson(String title, String summary, String description, String status)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("summary", summary);
        payload.put("description", description);
        payload.put("status", status);
        return objectMapper.writeValueAsString(payload);
    }

    private String chapterJson(Long parentId, String title, String content, int sortOrder, String status)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("parentId", parentId);
        payload.put("title", title);
        payload.put("content", content);
        payload.put("sortOrder", sortOrder);
        payload.put("status", status);
        return objectMapper.writeValueAsString(payload);
    }

    private Map<String, Object> member(long userId, String role) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", userId);
        payload.put("teamRole", role);
        return payload;
    }

    private String teamJson(List<Map<String, Object>> members) throws Exception {
        return objectMapper.writeValueAsString(Map.of("members", members));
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

    private long insertCourseDraft(long creatorId, String code) {
        return insertAndReturnId("""
                INSERT INTO course (course_code, title, status, created_by, updated_by)
                VALUES (?, '访问矩阵课程', 'DRAFT', ?, ?)
                """, code, creatorId, creatorId);
    }

    private long userId(String username) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = ?", Long.class, username);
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
        return "CRS-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
