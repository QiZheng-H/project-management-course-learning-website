package com.spm.exam;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.course.service.CourseAccessActor;
import com.spm.course.service.CourseAccessDecision;
import com.spm.course.service.CourseAccessService;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ExamGradeFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private CourseAccessService courseAccessService;

    private long courseId;
    private long teacherId;
    private long studentId;
    private long adminId;

    @BeforeEach
    void setUpCourse() {
        teacherId = userId("teacher01");
        studentId = userId("student01");
        adminId = userId("admin01");
        courseId = insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, '软件项目管理实践', 'exam integration test', 'PUBLISHED', ?, ?)
                """, "EXAM-" + UUID.randomUUID().toString().substring(0, 8), teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
                VALUES (?, ?, 'LEAD_TEACHER', ?, ?)
                """, courseId, teacherId, teacherId, teacherId);
        jdbcTemplate.update("""
                INSERT INTO course_enrollment (course_id, student_id, created_by, updated_by)
                VALUES (?, ?, ?, ?)
                """, courseId, studentId, studentId, studentId);
    }

    @Test
    void fullExamAttemptGradingPublishAndStudentQueryFlow() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        String student = login("student01", "Student@123");
        String choiceId = createChoiceQuestion(teacher);
        String shortId = createShortQuestion(teacher);

        mockMvc.perform(get("/api/v1/questions")
                        .param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[0].options").isArray());

        String assemble = """
                {
                  "courseId": %d,
                  "title": "范围与进度小测",
                  "description": "M1 核心闭环",
                  "totalQuestionCount": 2,
                  "totalScore": 30.00,
                  "ratioRules": [
                    {"metric":"QUESTION_COUNT","questionType":"CHOICE","targetRatio":0.5},
                    {"metric":"QUESTION_COUNT","questionType":"SHORT_ANSWER","targetRatio":0.5},
                    {"metric":"SCORE","questionType":"CHOICE","targetRatio":0.3333},
                    {"metric":"SCORE","questionType":"SHORT_ANSWER","targetRatio":0.6667}
                  ]
                }
                """.formatted(courseId);
        MvcResult paperResult = mockMvc.perform(post("/api/v1/papers/assemble")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content(assemble))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.questionCount").value(2))
                .andExpect(jsonPath("$.data.ratioRules[0].satisfied").value(true))
                .andExpect(jsonPath("$.data.questions[0].options[0].isCorrect").exists())
                .andReturn();
        JsonNode paper = body(paperResult).path("data");
        long paperId = paper.path("id").asLong();
        long choicePaperQuestionId = paper.path("questions").get(0).path("id").asLong();
        long shortPaperQuestionId = paper.path("questions").get(1).path("id").asLong();

        String createExam = """
                {"courseId":%d,"paperId":%d,"title":"范围与进度小测",
                 "description":"限时小测","durationMinutes":30}
                """.formatted(courseId, paperId);
        MvcResult examResult = mockMvc.perform(post("/api/v1/exams")
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content(createExam))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.fullScore").value(30.0))
                .andReturn();
        long examId = body(examResult).path("data").path("id").asLong();

        mockMvc.perform(get("/api/v1/exams").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(patch("/api/v1/exams/{id}/status", examId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        mockMvc.perform(get("/api/v1/exams").param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/api/v1/exams/{id}/attempts", examId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/exams/{id}/attempts", examId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isForbidden());

        MvcResult attemptResult = mockMvc.perform(post("/api/v1/exams/{id}/attempts", examId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.questions[0].options[0].isCorrect").doesNotExist())
                .andReturn();
        long attemptId = body(attemptResult).path("data").path("id").asLong();
        String submit = """
                {"answers":[
                  {"paperQuestionId":%d,"selectedOptionKeys":["B"]},
                  {"paperQuestionId":%d,"answerText":"范围基准包括范围说明书、WBS 和 WBS 字典。"}
                ]}
                """.formatted(choicePaperQuestionId, shortPaperQuestionId);
        MvcResult submitOne = mockMvc.perform(post("/api/v1/attempts/{id}/submit", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content(submit))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
                .andReturn();
        String firstSubmittedAt = body(submitOne).path("data").path("submittedAt").asText();
        mockMvc.perform(post("/api/v1/attempts/{id}/submit", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"answers\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submittedAt").value(firstSubmittedAt));

        mockMvc.perform(get("/api/v1/grades/me").header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/exams/{id}/attempts", examId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].gradeStatus").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.data.records[0].totalScore").doesNotExist());

        MvcResult review = mockMvc.perform(get("/api/v1/attempts/{id}/review", attemptId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answers[0].gradingStatus").value("AUTO_GRADED"))
                .andExpect(jsonPath("$.data.answers[1].gradingStatus").value("PENDING_REVIEW"))
                .andReturn();
        long choiceAnswerId = body(review).path("data").path("answers").get(0).path("answerId").asLong();
        long shortAnswerId = body(review).path("data").path("answers").get(1).path("answerId").asLong();

        mockMvc.perform(put("/api/v1/attempts/{aid}/answers/{ans}/grade", attemptId, choiceAnswerId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"score\":10}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(put("/api/v1/attempts/{aid}/answers/{ans}/grade", attemptId, shortAnswerId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":15,\"comment\":\"要点完整\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gradeStatus").value("PENDING_PUBLISH"))
                .andExpect(jsonPath("$.data.totalScore").value(25.0));

        mockMvc.perform(post("/api/v1/exams/{id}/grades/publish", examId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"核对无误\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.publishedCount").value(1));
        mockMvc.perform(get("/api/v1/grades/me").header(HttpHeaders.AUTHORIZATION, bearer(student)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].totalScore").value(25.0))
                .andExpect(jsonPath("$.data.records[0].fullScore").value(30.0));
        mockMvc.perform(put("/api/v1/attempts/{aid}/answers/{ans}/grade", attemptId, shortAnswerId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":16,\"reason\":\"复核加一分\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grading_audit_log WHERE attempt_id = ?", Integer.class, attemptId))
                .isEqualTo(2);

        mockMvc.perform(put("/api/v1/questions/{id}", choiceId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionJson(courseId, "CHOICE", "SINGLE",
                                "更新后的题干", null, 10, List.of(
                                        Map.of("optionKey", "A", "optionText", "错误", "isCorrect", false, "sortOrder", 0),
                                        Map.of("optionKey", "B", "optionText", "正确", "isCorrect", true, "sortOrder", 1)))))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/questions/{id}", shortId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ARCHIVED"));
    }

    @Test
    void importSupportsPartialSuccessAndReportsRowErrors() throws Exception {
        String teacher = login("teacher01", "Teacher@123");
        byte[] xlsx = workbookBytes();
        MockMultipartFile file = new MockMultipartFile(
                "file", "questions.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx);
        mockMvc.perform(multipart("/api/v1/questions/import")
                        .file(file).param("courseId", String.valueOf(courseId))
                        .header(HttpHeaders.AUTHORIZATION, bearer(teacher)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PARTIAL"))
                .andExpect(jsonPath("$.data.totalRows").value(2))
                .andExpect(jsonPath("$.data.successRows").value(1))
                .andExpect(jsonPath("$.data.failedRows").value(1))
                .andExpect(jsonPath("$.data.errors[0].rowNumber").value(3));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM question WHERE course_id = ?", Integer.class, courseId)).isEqualTo(1);
    }

    @Test
    void outOfScopeTeacherGets404AndStudentWriteGets403() throws Exception {
        createOtherTeacher();
        String otherTeacher = login("teacher02", "Teacher@123");
        String student = login("student01", "Student@123");
        String create = questionJson(courseId, "SHORT_ANSWER", null, "题干", "参考要点", 5, null);
        mockMvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, bearer(otherTeacher))
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student))
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    void examListWithoutCourseIdOnlyShowsCoursesUserCanAccess() throws Exception {
        long otherTeacherId = createOtherTeacher();
        long otherCourseId = insertAndReturnId("""
                INSERT INTO course (course_code, title, summary, status, created_by, updated_by)
                VALUES (?, '其他教师的小测课程', 'scope isolation', 'PUBLISHED', ?, ?)
                """, "OTHER-" + UUID.randomUUID().toString().substring(0, 8),
                otherTeacherId, otherTeacherId);
        long otherPaperId = insertAndReturnId("""
                INSERT INTO paper (course_id, title, description, total_score, status, created_by, updated_by)
                VALUES (?, '隔离试卷', 'scope isolation', 10.00, 'DRAFT', ?, ?)
                """, otherCourseId, otherTeacherId, otherTeacherId);
        insertAndReturnId("""
                INSERT INTO exam (
                    course_id, paper_id, title, description, start_at, end_at,
                    duration_minutes, status, created_by, updated_by
                ) VALUES (?, ?, '其他课程的小测', 'scope isolation', NULL, NULL, 30, 'ACTIVE', ?, ?)
                """, otherCourseId, otherPaperId, otherTeacherId, otherTeacherId);
        long demoCourseId = jdbcTemplate.queryForObject(
                "SELECT id FROM course WHERE course_code = 'SPM-DEMO'", Long.class);

        String student = login("student01", "Student@123");
        String teacher = login("teacher01", "Teacher@123");
        String admin = login("admin01", "Admin@123");

        List<Long> studentVisible = examCourseIds(student);
        assertThat(studentVisible).contains(demoCourseId).doesNotContain(otherCourseId);
        assertThat(examCourseIds(teacher)).doesNotContain(otherCourseId);
        assertThat(examCourseIds(admin)).contains(otherCourseId);
    }

    @Test
    void courseAccessServiceImplementsB05Semantics() {
        CourseAccessDecision admin = courseAccessService.evaluate(
                courseId, new CourseAccessActor(adminId, List.of("ADMIN")));
        assertThat(admin.canManageCourse()).isTrue();
        assertThat(admin.canTeach()).isTrue();
        CourseAccessDecision teacher = courseAccessService.evaluate(
                courseId, new CourseAccessActor(teacherId, List.of("TEACHER")));
        assertThat(teacher.canTeach()).isTrue();
        assertThat(teacher.canManageCourse()).isTrue();
        CourseAccessDecision student = courseAccessService.evaluate(
                courseId, new CourseAccessActor(studentId, List.of("STUDENT")));
        assertThat(student.canAttempt()).isTrue();
        assertThat(student.canTeach()).isFalse();
        assertThat(courseAccessService.evaluate(
                99999999L, new CourseAccessActor(adminId, List.of("ADMIN"))).courseExists()).isFalse();
        jdbcTemplate.update("UPDATE course SET status = 'DRAFT' WHERE id = ?", courseId);
        assertThat(courseAccessService.evaluate(
                courseId, new CourseAccessActor(studentId, List.of("STUDENT"))).canAttempt()).isFalse();
    }

    private String createChoiceQuestion(String token) throws Exception {
        String json = questionJson(courseId, "CHOICE", "SINGLE", "范围基准不包括哪项？", null, 10,
                List.of(
                        Map.of("optionKey", "A", "optionText", "范围说明书", "isCorrect", false, "sortOrder", 0),
                        Map.of("optionKey", "B", "optionText", "仅项目章程", "isCorrect", true, "sortOrder", 1),
                        Map.of("optionKey", "C", "optionText", "WBS 字典", "isCorrect", false, "sortOrder", 2)));
        MvcResult result = mockMvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn();
        return body(result).path("data").path("id").asText();
    }

    private String createShortQuestion(String token) throws Exception {
        String json = questionJson(courseId, "SHORT_ANSWER", null, "简述范围基准的组成。", "范围说明书、WBS 与 WBS 字典", 20, null);
        MvcResult result = mockMvc.perform(post("/api/v1/questions")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated()).andReturn();
        return body(result).path("data").path("id").asText();
    }

    private String questionJson(
            long targetCourseId,
            String type,
            String mode,
            String stem,
            String reference,
            int score,
            List<Map<String, Object>> options) throws Exception {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("courseId", targetCourseId);
        body.put("questionType", type);
        if (mode != null) {
            body.put("choiceMode", mode);
        }
        body.put("stem", stem);
        if (reference != null) {
            body.put("referenceAnswer", reference);
        }
        body.put("defaultScore", score);
        if (options != null) {
            body.put("options", options);
        }
        return objectMapper.writeValueAsString(body);
    }

    private byte[] workbookBytes() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("questions");
            String[] headers = {"questionType", "choiceMode", "stem", "referenceAnswer", "defaultScore",
                    "analysis", "options", "correctOptions"};
            var header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            var row1 = sheet.createRow(1);
            row1.createCell(0).setCellValue("CHOICE");
            row1.createCell(1).setCellValue("SINGLE");
            row1.createCell(2).setCellValue("导入的选择题");
            row1.createCell(4).setCellValue("2");
            row1.createCell(6).setCellValue("A:错误|B:正确");
            row1.createCell(7).setCellValue("B");
            var row2 = sheet.createRow(2);
            row2.createCell(0).setCellValue("CHOICE");
            row2.createCell(1).setCellValue("SINGLE");
            row2.createCell(2).setCellValue("错误的选择题");
            row2.createCell(4).setCellValue("2");
            row2.createCell(6).setCellValue("A:甲|B:乙");
            row2.createCell(7).setCellValue("A,B");
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private long createOtherTeacher() {
        long id = insertAndReturnId("""
                INSERT INTO sys_user (username, password_hash, display_name, enabled)
                SELECT 'teacher02', password_hash, '其他教师', TRUE FROM sys_user WHERE username = 'teacher01'
                """);
        jdbcTemplate.update("""
                INSERT INTO sys_user_role (user_id, role_id)
                SELECT ?, id FROM sys_role WHERE role_code = 'TEACHER'
                """, id);
        return id;
    }

    private List<Long> examCourseIds(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/exams")
                        .param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn();
        List<Long> courseIds = new ArrayList<>();
        body(result).path("data").path("records")
                .forEach(node -> courseIds.add(node.path("courseId").asLong()));
        return courseIds;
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
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk()).andReturn();
        return body(result).path("data").path("token").asText();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
