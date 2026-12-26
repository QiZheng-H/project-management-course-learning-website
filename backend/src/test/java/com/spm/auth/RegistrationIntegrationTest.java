package com.spm.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class RegistrationIntegrationTest {

    private static final String PASSWORD = "Student@456";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void registerCreatesLowercaseStudentWithBcryptAndReturnsSafe201Response() throws Exception {
        String suffix = suffix();
        String username = "RegUser_" + suffix;
        String rawBody = """
                {"username":"%s","password":"%s","displayName":"  新同学  "}
                """.formatted(username, PASSWORD);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(rawBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.username").value(username.toLowerCase()))
                .andExpect(jsonPath("$.data.displayName").value("新同学"))
                .andExpect(jsonPath("$.data.roles", hasSize(1)))
                .andExpect(jsonPath("$.data.roles[0]").value("STUDENT"))
                .andExpect(jsonPath("$.data.token").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andReturn();

        String responseBody = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(responseBody).doesNotContain(PASSWORD).doesNotContain("passwordHash").doesNotContain("$2");

        Long id = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_user WHERE username = ?", Long.class, username.toLowerCase());
        assertThat(id).isNotNull();
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT password_hash, display_name, enabled, created_by, updated_by FROM sys_user WHERE id = ?", id);
        String hash = (String) row.get("PASSWORD_HASH");
        assertThat(hash).isNotEqualTo(PASSWORD).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
        assertThat(row.get("DISPLAY_NAME")).isEqualTo("新同学");
        assertThat(row.get("ENABLED")).isEqualTo(true);
        assertThat(((Number) row.get("CREATED_BY")).longValue()).isEqualTo(id);
        assertThat(((Number) row.get("UPDATED_BY")).longValue()).isEqualTo(id);
        List<String> roles = jdbcTemplate.queryForList("""
                SELECT r.role_code FROM sys_role r JOIN sys_user_role ur ON ur.role_id = r.id WHERE ur.user_id = ?
                """, String.class, id);
        assertThat(roles).containsExactly("STUDENT");

        String token = login(username.toUpperCase(), PASSWORD);
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value(username.toLowerCase()))
                .andExpect(jsonPath("$.data.roles[0]").value("STUDENT"));
    }

    @Test
    void requestCannotOverrideRoleOrInjectPrivilegedFields() throws Exception {
        String username = "role_" + suffix();
        String body = """
                {"username":"%s","password":"%s","displayName":"想当管理员","role":"ADMIN","roles":["ADMIN"],
                 "enabled":true,"id":1,"passwordHash":"attacker-controlled"}
                """.formatted(username, PASSWORD);
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.roles", hasSize(1)))
                .andExpect(jsonPath("$.data.roles[0]").value("STUDENT"));

        List<String> roles = jdbcTemplate.queryForList("""
                SELECT r.role_code FROM sys_role r JOIN sys_user_role ur ON ur.role_id = r.id
                JOIN sys_user u ON u.id = ur.user_id WHERE u.username = ?
                """, String.class, username);
        assertThat(roles).containsExactly("STUDENT");
        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM sys_user WHERE username = ?", String.class, username);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();

        String token = login(username, PASSWORD);
        mockMvc.perform(get("/api/v1/auth/admin/access-check").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    void duplicateUsernameIgnoringCaseReturns409AndDoesNotOverwritePassword() throws Exception {
        String username = "dup_" + suffix();
        register(username, PASSWORD).andExpect(status().isCreated());
        String originalHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM sys_user WHERE username = ?", String.class, username.toLowerCase());

        String newPassword = "Another@789";
        register(username.toUpperCase(), newPassword)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901))
                .andExpect(jsonPath("$.message").value("用户名已存在"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE LOWER(username) = ?", Integer.class, username.toLowerCase());
        assertThat(count).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT password_hash FROM sys_user WHERE username = ?", String.class, username.toLowerCase()))
                .isEqualTo(originalHash);
    }

    @Test
    void validationRejectsInvalidFieldsWithUnified400Response() throws Exception {
        Integer usersBefore = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class);
        List<Map<String, Object>> invalidRequests = new ArrayList<>();
        for (String username : List.of("", "abc", "1abcd", "ab cd", "a".repeat(33), "用户abc", "abc-def")) {
            invalidRequests.add(validRequest().with("username", username).build());
        }
        for (String password : List.of("short1a", "allletters", "12345678", "abc 12345", "A1" + "x".repeat(63), "密码密码密码1a")) {
            invalidRequests.add(validRequest().with("password", password).build());
        }
        invalidRequests.add(validRequest().with("displayName", "   ").build());
        invalidRequests.add(validRequest().with("displayName", "名".repeat(101)).build());
        invalidRequests.add(validRequest().without("username").build());
        invalidRequests.add(validRequest().without("password").build());
        invalidRequests.add(validRequest().without("displayName").build());

        for (Map<String, Object> request : invalidRequests) {
            mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001))
                    .andExpect(jsonPath("$.data").value(nullValue()));
        }
        Integer usersAfter = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class);
        assertThat(usersAfter).isEqualTo(usersBefore);
    }

    @Test
    void malformedJsonReturns400AndWrongMediaTypeReturns415() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));

        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.TEXT_PLAIN)
                        .content(objectMapper.writeValueAsString(validRequest().build())))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(41501));
    }

    @Test
    void usernameBoundaryLengthsAreAcceptedAfterTrimOfDisplayNameOnly() throws Exception {
        String minUsername = "a" + suffix().substring(0, 3);
        assertThat(minUsername).hasSize(4);
        register(minUsername, "Abcdefg1", "  边界同学  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.username").value(minUsername))
                .andExpect(jsonPath("$.data.displayName").value("边界同学"));

        String maxUsername = "A" + suffix() + suffix() + suffix() + "1234567";
        assertThat(maxUsername).hasSize(32);
        register(maxUsername, "Abcdefg1", "最长用户名")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.username").value(maxUsername.toLowerCase()));
    }

    private org.springframework.test.web.servlet.ResultActions register(String username, String password)
            throws Exception {
        return register(username, password, "注册测试用户");
    }

    private org.springframework.test.web.servlet.ResultActions register(String username, String password, String displayName)
            throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "username", username, "password", password, "displayName", displayName))));
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return body.path("data").path("token").asText();
    }

    private static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static RequestBuilder validRequest() {
        return new RequestBuilder()
                .with("username", "valid_" + suffix())
                .with("password", PASSWORD)
                .with("displayName", "校验测试");
    }

    private static final class RequestBuilder {
        private final Map<String, Object> values = new LinkedHashMap<>();

        RequestBuilder with(String key, Object value) {
            values.put(key, value);
            return this;
        }

        RequestBuilder without(String key) {
            values.remove(key);
            return this;
        }

        Map<String, Object> build() {
            return new LinkedHashMap<>(values);
        }
    }
}
