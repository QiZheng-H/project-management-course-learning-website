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
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 1.3.2 课程留言板端到端集成测试：覆盖鉴权、课程可见性、发布/回复/删除、课程管理者权限、
 * 父子同课程校验、参数校验与数据库约束。所有写入位于测试事务内并回滚。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MessageBoardIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long courseId;
    private long draftCourseId;
    private long teacherId;
    private long otherTeacherId;
    private long studentId;
    private long otherStudentId;

    @BeforeEach
    void setUp() {
        teacherId = userId("teacher01");
        studentId = userId("student01");
        otherTeacherId = createTeacher("msgteacher01", "留言板协作教师");
        createTeacher("msgteacher02", "留言板无关教师");
        otherStudentId = createStudent("msgstudent01", "留言板学员乙");
        createStudent("msgstudent02", "留言板学员丙");
        courseId = createCourse(uniqueCode(), "PUBLISHED");
        enroll(courseId, studentId);
        enroll(courseId, otherStudentId);
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'TEACHER', ?, ?)
                """, courseId, otherTeacherId, teacherId, teacherId);

        draftCourseId = createCourse("DRAFT-" + uniqueCode(), "DRAFT");
        enroll(draftCourseId, studentId);
    }

    @Test
    void enrolledStudentsCanPublishListReplyAndDeleteOwnMessages() throws Exception {
        String student = login("student01", "Student@123");
        String otherStudent = login("msgstudent01", "Student@123");
        String teacher = login("teacher01", "Teacher@123");
        String expectedStudentName = displayNameOf(studentId);
        String expectedOtherStudentName = displayNameOf(otherStudentId);

        // 初始空列表。
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.records", hasSize(0)));

        // 已选课学员发表主留言：作者取自登录主体，响应回显作者显示名。
        MvcResult root1Result = postMessage(student, courseId, null, "第一条主留言")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseId").value(courseId))
                .andExpect(jsonPath("$.data.authorId").value(studentId))
                .andExpect(jsonPath("$.data.authorDisplayName").value(expectedStudentName))
                .andExpect(jsonPath("$.data.content").value("第一条主留言"))
                .andExpect(jsonPath("$.data.parentId").value(nullValue()))
                .andExpect(jsonPath("$.data.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.data.replies", hasSize(0)))
                .andReturn();
        long root1Id = body(root1Result).path("data").path("id").asLong();
        assertThat(root1Id).isPositive();

        // 另一位已选课学员发表主留言并回复第一条。
        long root2Id = body(postMessage(otherStudent, courseId, null, "第二条主留言")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.authorId").value(otherStudentId))
                .andExpect(jsonPath("$.data.authorDisplayName").value(expectedOtherStudentName))
                .andReturn()).path("data").path("id").asLong();

        MvcResult reply1Result = postMessage(otherStudent, courseId, root1Id, "乙回复第一条")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.courseId").value(courseId))
                .andExpect(jsonPath("$.data.parentId").value(root1Id))
                .andExpect(jsonPath("$.data.authorId").value(otherStudentId))
                .andExpect(jsonPath("$.data.authorDisplayName").value(expectedOtherStudentName))
                .andExpect(jsonPath("$.data.replies", hasSize(0)))
                .andReturn();
        long reply1Id = body(reply1Result).path("data").path("id").asLong();

        long reply2Id = body(postMessage(student, courseId, root1Id, "学员本人回复第一条")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.parentId").value(root1Id))
                .andExpect(jsonPath("$.data.authorId").value(studentId))
                .andReturn()).path("data").path("id").asLong();

        // 列表只对主留言分页：主留言按时间倒序，回复内嵌且按时间正序；total 只统计主留言。
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(2)))
                .andExpect(jsonPath("$.data.records[0].id").value(root2Id))
                .andExpect(jsonPath("$.data.records[0].parentId").value(nullValue()))
                .andExpect(jsonPath("$.data.records[0].replies", hasSize(0)))
                .andExpect(jsonPath("$.data.records[1].id").value(root1Id))
                .andExpect(jsonPath("$.data.records[1].replies", hasSize(2)))
                .andExpect(jsonPath("$.data.records[1].replies[0].id").value(reply1Id))
                .andExpect(jsonPath("$.data.records[1].replies[0].parentId").value(root1Id))
                .andExpect(jsonPath("$.data.records[1].replies[0].authorId").value(otherStudentId))
                .andExpect(jsonPath("$.data.records[1].replies[0].replies", hasSize(0)))
                .andExpect(jsonPath("$.data.records[1].replies[1].id").value(reply2Id))
                .andExpect(jsonPath("$.data.records[1].replies[1].authorId").value(studentId))
                .andExpect(jsonPath("$.data.records[1].replies[1].authorDisplayName").value(expectedStudentName));

        // 分页：size=1 时第一页是较新的主留言，第二页是较旧主留言及其全部回复。
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .param("page", "1").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].id").value(root2Id));
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .param("page", "2").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].id").value(root1Id))
                .andExpect(jsonPath("$.data.records[0].replies", hasSize(2)));
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .param("page", "3").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records", hasSize(0)));

        // 团队成员（主讲教师）同样可以查看与回复。
        long teacherReplyId = body(postMessage(teacher, courseId, root2Id, "教师回复第二条")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.authorId").value(teacherId))
                .andExpect(jsonPath("$.data.parentId").value(root2Id))
                .andReturn()).path("data").path("id").asLong();

        // 未选课学员、无关教师均不可见，也不可发言或删除：统一 404/40401，不泄露课程与留言是否存在。
        for (String token : List.of(login("msgstudent02", "Student@123"), login("msgteacher02", "Teacher@123"))) {
            mockMvc.perform(get("/api/v1/messages")
                            .param("courseId", String.valueOf(courseId))
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
            postMessage(token, courseId, null, "越权发言")
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
            postMessage(token, courseId, root1Id, "越权回复")
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
            mockMvc.perform(delete("/api/v1/messages/{id}", root1Id)
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        }
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", "99999999")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));

        // 非作者学员不能删除他人的主留言或回复。
        mockMvc.perform(delete("/api/v1/messages/{id}", root1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherStudent)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(delete("/api/v1/messages/{id}", reply2Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherStudent)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(delete("/api/v1/messages/{id}", reply1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));

        // 作者删除自己的回复：仅该回复消失，主留言保留。
        mockMvc.perform(delete("/api/v1/messages/{id}", reply2Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.messageId").value(reply2Id))
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[1].replies", hasSize(1)))
                .andExpect(jsonPath("$.data.records[1].replies[0].id").value(reply1Id));

        // 作者删除自己的主留言：其下回复被级联删除。
        mockMvc.perform(delete("/api/v1/messages/{id}", root1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messageId").value(root1Id))
                .andExpect(jsonPath("$.data.deleted").value(true));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM message WHERE parent_id = ?", Long.class, root1Id)).isZero();
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].id").value(root2Id))
                .andExpect(jsonPath("$.data.records[0].replies", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].replies[0].id").value(teacherReplyId));

        // 另一位学员删除自己的主留言（含教师回复）后列表清空。
        mockMvc.perform(delete("/api/v1/messages/{id}", root2Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherStudent)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));
    }

    @Test
    void courseManagersCanManageMessagesWhileOtherMembersCannot() throws Exception {
        String student = login("student01", "Student@123");
        String otherStudent = login("msgstudent01", "Student@123");
        String teacher = login("teacher01", "Teacher@123");
        String otherTeacher = login("msgteacher01", "Teacher@123");
        String admin = login("admin01", "Admin@123");

        // 普通团队成员可以查看、发主留言与回复，但不能删除他人的留言（403/40301）。
        long root1Id = body(postMessage(student, courseId, null, "学员主留言")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long reply1Id = body(postMessage(otherStudent, courseId, root1Id, "学员乙回复")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long otherTeacherReplyId = body(postMessage(otherTeacher, courseId, root1Id, "协作教师回复")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.authorId").value(otherTeacherId))
                .andReturn()).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].replies", hasSize(2)));

        mockMvc.perform(delete("/api/v1/messages/{id}", root1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(delete("/api/v1/messages/{id}", reply1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(delete("/api/v1/messages/{id}", root1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherStudent)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(delete("/api/v1/messages/{id}", reply1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));

        // 非管理者的团队成员仍可删除自己发表的留言。
        mockMvc.perform(delete("/api/v1/messages/{id}", otherTeacherReplyId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messageId").value(otherTeacherReplyId))
                .andExpect(jsonPath("$.data.deleted").value(true));

        // 课程负责人（LEAD_TEACHER）可删除本课程任意留言，包括学员主留言，且回复级联删除。
        mockMvc.perform(delete("/api/v1/messages/{id}", reply1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/messages/{id}", root1Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records", hasSize(0)));

        // ADMIN 不是课程团队成员，但拥有全课程管理权限：可查看、发言、删除任意留言。
        long root2Id = body(postMessage(otherStudent, courseId, null, "待管理员删除的留言")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(root2Id));
        mockMvc.perform(delete("/api/v1/messages/{id}", root2Id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messageId").value(root2Id))
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(delete("/api/v1/messages/{id}", 99999999L)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));

        // 跨课程隔离：其他课程的留言对本课程团队成员不可见、不可删（404/40401）。
        long courseB = createCourse("MSGB-" + uniqueCode(), "PUBLISHED");
        enroll(courseB, otherStudentId);
        long courseBMessage = body(postMessage(otherStudent, courseB, null, "另一门课的留言")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseB))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete("/api/v1/messages/{id}", courseBMessage)
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete("/api/v1/messages/{id}", courseBMessage)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete("/api/v1/messages/{id}", courseBMessage)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk());
    }

    @Test
    void repliesMustTargetRootMessageInSameCourseAndDraftCourseIsHidden() throws Exception {
        String student = login("student01", "Student@123");
        String teacher = login("teacher01", "Teacher@123");
        String admin = login("admin01", "Admin@123");

        // 草稿课程：教学团队可查看并发留言；已选课学员在课程发布前不可见、不可发言、不可删除。
        long draftRootId = body(postMessage(teacher, draftCourseId, null, "草稿课程主留言")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.courseId").value(draftCourseId))
                .andReturn()).path("data").path("id").asLong();
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(draftCourseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        postMessage(student, draftCourseId, null, "草稿课程学员发言")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        postMessage(student, draftCourseId, draftRootId, "草稿课程学员回复")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete("/api/v1/messages/{id}", draftRootId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(draftCourseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(draftRootId));

        long rootId = body(postMessage(student, courseId, null, "公开课程主留言")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long replyId = body(postMessage(student, courseId, rootId, "公开课程回复")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.parentId").value(rootId))
                .andReturn()).path("data").path("id").asLong();

        // 父留言不存在：400/40001（不泄露具体存在性）。
        postMessage(student, courseId, 99999999L, "回复不存在的留言")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        // 只允许一层回复：不能回复一条回复。
        postMessage(student, courseId, replyId, "回复的回复")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value("仅支持回复主留言，不支持多级回复"));
        // 父留言属于另一门课程：即使教师同时能查看两门课，也返回 400/40001。
        postMessage(teacher, courseId, draftRootId, "跨课程回复父留言 A")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value("回复的父留言不存在或不属于该课程"));
        postMessage(teacher, draftCourseId, rootId, "跨课程回复父留言 B")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value("回复的父留言不存在或不属于该课程"));
        // parentId 非正：400/40001。
        postMessage(student, courseId, 0L, "parentId 为 0")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        postMessage(student, courseId, -5L, "parentId 为负数")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        // 课程不存在：404/40401。
        postMessage(student, 99999999L, null, "不存在课程发言")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", "99999999")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));

        // 成功与失败的回复都没有污染列表：公开课程仍只有 1 条主留言 + 1 条回复。
        mockMvc.perform(get("/api/v1/messages")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].id").value(rootId))
                .andExpect(jsonPath("$.data.records[0].replies", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].replies[0].id").value(replyId));
    }

    @Test
    void authValidationAndForgedAuthorFieldsAreRejectedOrIgnored() throws Exception {
        String student = login("student01", "Student@123");
        String teacher = login("teacher01", "Teacher@123");
        String base = "/api/v1/messages";

        // 未登录与无效令牌：401/40101。
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(post(base)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseId", courseId, "content", "未登录发言"))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(delete(base + "/{id}", 1L))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40101));

        // 列表查询参数校验。
        mockMvc.perform(get(base).header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40002));
        mockMvc.perform(get(base).param("courseId", "abc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40002));
        mockMvc.perform(get(base).param("courseId", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get(base).param("courseId", "-1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId)).param("page", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId)).param("size", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId)).param("size", "101")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId)).param("page", "abc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40002));
        // size=100 是允许的上界。
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId)).param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.size").value(100));

        // 发表留言请求体校验。
        mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40002));
        mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"缺少课程\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "courseId", 0, "content", "课程 ID 非正"))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("courseId", courseId))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        postMessage(student, courseId, null, null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        postMessage(student, courseId, null, "")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        postMessage(student, courseId, null, "   \n\t  ")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        postMessage(student, courseId, null, "留".repeat(1001))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(post(base).header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":" + courseId + ",\"parentId\":\"abc\",\"content\":\"父留言格式错误\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40002));

        // 伪造 authorId（及多余字段）被忽略：作者始终是登录学员；内容两端空白被裁剪。
        MvcResult forged = postMessage(student, courseId, null, "  伪造作者字段  ", teacherId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.authorId").value(studentId))
                .andExpect(jsonPath("$.data.authorDisplayName").value(displayNameOf(studentId)))
                .andExpect(jsonPath("$.data.content").value("伪造作者字段"))
                .andReturn();
        long forgedId = body(forged).path("data").path("id").asLong();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT author_id FROM message WHERE id = ?", Long.class, forgedId))
                .isEqualTo(studentId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT created_by FROM message WHERE id = ?", Long.class, forgedId))
                .isEqualTo(studentId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT updated_by FROM message WHERE id = ?", Long.class, forgedId))
                .isEqualTo(studentId);

        // 1000 个字符是允许的上界，且按字符而非字节计（中文 1000 字可保存）。
        String maxContent = "留".repeat(1000);
        postMessage(student, courseId, null, maxContent)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.content").value(maxContent));

        // 删除接口路径参数与不存在资源。
        mockMvc.perform(delete(base + "/abc").header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40002));
        mockMvc.perform(delete(base + "/99999999").header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete(base + "/0").header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value(40401));

        // 写入失败的请求没有留下多余数据：两条成功主留言。
        mockMvc.perform(get(base).param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    void databaseConstraintsEnforceContentSameCourseParentAndCascade() throws Exception {
        String student = login("student01", "Student@123");
        long rootId = body(postMessage(student, courseId, null, "数据库约束主留言")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();
        long replyId = body(postMessage(student, courseId, rootId, "数据库约束回复")
                .andExpect(status().isCreated()).andReturn()).path("data").path("id").asLong();

        List<String> tables = jdbcTemplate.queryForList("""
                SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE'
                """, String.class);
        assertThat(tables).contains("message");

        // 纯空白内容被 CHECK 约束拒绝。
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO message (course_id, parent_id, author_id, content,
                                     created_at, updated_at, created_by, updated_by)
                VALUES (?, NULL, ?, '   ', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, ?)
                """, courseId, studentId, studentId, studentId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 父子不同课程被复合外键拒绝（即使绕过服务层直接写入）。
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO message (course_id, parent_id, author_id, content,
                                     created_at, updated_at, created_by, updated_by)
                VALUES (?, ?, ?, '跨课程父留言直接写入', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, ?)
                """, draftCourseId, rootId, studentId, studentId, studentId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 作者必须是已存在的账号。
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO message (course_id, parent_id, author_id, content)
                VALUES (?, NULL, 99999999, '不存在的作者')
                """, courseId))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 直接删除主留言时，数据库外键级联删除其回复。
        jdbcTemplate.update("DELETE FROM message WHERE id = ?", rootId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM message WHERE id IN (?, ?)", Long.class, rootId, replyId))
                .isZero();
    }

    private ResultActions postMessage(String token, long courseId, Long parentId, String content)
            throws Exception {
        return postMessage(token, courseId, parentId, content, null);
    }

    private ResultActions postMessage(
            String token, long courseId, Long parentId, String content, Long forgedAuthorId)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("courseId", courseId);
        if (parentId != null) {
            payload.put("parentId", parentId);
        }
        payload.put("content", content);
        if (forgedAuthorId != null) {
            payload.put("authorId", forgedAuthorId);
        }
        return mockMvc.perform(post("/api/v1/messages")
                .header(HttpHeaders.AUTHORIZATION, bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)));
    }

    private long createCourse(String courseCode, String status) {
        long id = insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, '留言板集成测试课程', 'message board integration test', ?, ?, ?)
                """, courseCode, status, teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'LEAD_TEACHER', ?, ?)
                """, id, teacherId, teacherId, teacherId);
        return id;
    }

    private void enroll(long targetCourseId, long targetStudentId) {
        jdbcTemplate.update("""
                INSERT INTO course_enrollment (course_id, student_id, created_by, updated_by)
                VALUES (?, ?, ?, ?)
                """, targetCourseId, targetStudentId, targetStudentId, targetStudentId);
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

    private long createStudent(String username, String displayName) {
        long id = insertAndReturnId("""
                INSERT INTO sys_user (username, password_hash, display_name, enabled)
                SELECT ?, password_hash, ?, TRUE FROM sys_user WHERE username = 'student01'
                """, username, displayName);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT ?, id FROM sys_role WHERE role_code = 'STUDENT'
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

    private String displayNameOf(long targetUserId) {
        return jdbcTemplate.queryForObject(
                "SELECT display_name FROM sys_user WHERE id = ?", String.class, targetUserId);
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
        return "MSG-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
