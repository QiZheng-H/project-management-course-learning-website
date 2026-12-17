package com.spm.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spm.auth.dto.LoginRequest;
import com.spm.config.JwtProperties;
import com.spm.support.TestExceptionController;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestExceptionController.class)
class AuthFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtProperties jwtProperties;

    @ParameterizedTest
    @CsvSource({
            "student01, Student@123, STUDENT",
            "teacher01, Teacher@123, TEACHER",
            "admin01, Admin@123, ADMIN"
    })
    void loginReturnsTokenAndCurrentUserForEachDemoRole(String username, String password, String role) throws Exception {
        String token = loginAndExpectUser(username, password, role);

        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.username").value(username))
                .andExpect(jsonPath("$.data.displayName").isNotEmpty())
                .andExpect(jsonPath("$.data.roles", hasSize(1)))
                .andExpect(jsonPath("$.data.roles[0]").value(role));
    }

    @Test
    void loginSucceedsForStudentWithCompleteResponseContract() throws Exception {
        MvcResult result = mockMvc.perform(loginRequest("student01", "Student@123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(1800))
                .andExpect(jsonPath("$.data.user.username").value("student01"))
                .andExpect(jsonPath("$.data.user.displayName").value("演示学员"))
                .andExpect(jsonPath("$.data.user.roles[0]").value("STUDENT"))
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = body.path("data").path("token").asText();
        assertThat(token).isNotBlank();
        assertThat(token.split("\\.")).hasSize(3);
        assertThat(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("Student@123");
    }

    @Test
    void wrongPasswordAndUnknownUserShareTheSameSafe401Response() throws Exception {
        mockMvc.perform(loginRequest("student01", "WrongPassword!"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40102))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"))
                .andExpect(jsonPath("$.data").value(nullValue()));

        mockMvc.perform(loginRequest("no-such-user", "WrongPassword!"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40102))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void meWithoutTokenReturns401InUnifiedEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101))
                .andExpect(jsonPath("$.message").value("未登录、登录已过期或令牌无效"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-jwt", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzdHVkZW50MDEifQ.invalid", "Basic dXNlcjpwYXNz"})
    void meWithMalformedOrNonBearerTokenReturns401(String authorizationValue) throws Exception {
        String headerValue = authorizationValue.startsWith("Basic ") ? authorizationValue : "Bearer " + authorizationValue;
        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, headerValue))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101))
                .andExpect(jsonPath("$.message").value("未登录、登录已过期或令牌无效"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void meWithExpiredTokenReturns401() throws Exception {
        Instant now = Instant.now();
        String expiredToken = Jwts.builder()
                .issuer("spm-backend")
                .subject("student01")
                .issuedAt(Date.from(now.minusSeconds(180)))
                .expiration(Date.from(now.minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8)))
                .compact();

        mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @ParameterizedTest
    @CsvSource({
            "student01, Student@123",
            "teacher01, Teacher@123"
    })
    void authenticatedNonAdminIsDeniedByMethodSecurityOnAdminProbe(String username, String password) throws Exception {
        String token = loginAndExpectUser(username, password, username.equals("student01") ? "STUDENT" : "TEACHER");

        mockMvc.perform(get("/api/v1/auth/admin/access-check")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301))
                .andExpect(jsonPath("$.message").value("无权访问该资源"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void adminPassesMethodSecurityOnAdminProbe() throws Exception {
        String token = loginAndExpectUser("admin01", "Admin@123", "ADMIN");

        mockMvc.perform(get("/api/v1/auth/admin/access-check")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.authorized").value(true))
                .andExpect(jsonPath("$.data.userId").isNumber())
                .andExpect(jsonPath("$.data.username").value("admin01"))
                .andExpect(jsonPath("$.data.roles[0]").value("ADMIN"));
    }

    @Test
    void databaseStoresOnlyBcryptHashesForDemoAccounts() {
        Map<String, String> accounts = Map.of(
                "student01", "Student@123",
                "teacher01", "Teacher@123",
                "admin01", "Admin@123");
        accounts.forEach((username, plainPassword) -> {
            String storedHash = jdbcTemplate.queryForObject(
                    "SELECT password_hash FROM sys_user WHERE username = ?", String.class, username);
            assertThat(storedHash).isNotNull().startsWith("$2").hasSize(60);
            assertThat(storedHash).isNotEqualTo(plainPassword);
            assertThat(passwordEncoder.matches(plainPassword, storedHash)).isTrue();
        });
    }

    @Test
    void validationFailureReturns400UnifiedEnvelope() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message", containsString("用户名不能为空")))
                .andExpect(jsonPath("$.message", containsString("密码不能为空")))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void malformedJsonReturns400WithoutParserOrSqlDetails() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"student01\","))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002))
                .andExpect(jsonPath("$.message").value("请求参数格式错误"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void businessNotFoundReturns404UnifiedEnvelope() throws Exception {
        String token = loginAndExpectUser("student01", "Student@123", "STUDENT");

        mockMvc.perform(get("/api/v1/test-support/not-found")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401))
                .andExpect(jsonPath("$.message").value("测试资源不存在"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void unknownRouteReturns404UnifiedEnvelopeForAuthenticatedUser() throws Exception {
        String token = loginAndExpectUser("student01", "Student@123", "STUDENT");

        mockMvc.perform(get("/api/v1/not-a-real-resource")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401))
                .andExpect(jsonPath("$.message").value("请求的资源不存在"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    void unexpectedExceptionReturns500WithoutLeakingSqlOrStack() throws Exception {
        String token = loginAndExpectUser("student01", "Student@123", "STUDENT");

        MvcResult result = mockMvc.perform(get("/api/v1/test-support/boom")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(50001))
                .andExpect(jsonPath("$.message").value("系统繁忙，请稍后重试"))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body)
                .doesNotContain("SQL", "SELECT", "password_hash", "IllegalStateException", "com.spm", "at java");
        assertThat(result.getResponse().getHeader("X-Request-Id")).isNotBlank();
    }

    private String loginAndExpectUser(String username, String password, String role) throws Exception {
        MvcResult result = mockMvc.perform(loginRequest(username, password))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresIn").value(1800))
                .andExpect(jsonPath("$.data.user.username").value(username))
                .andExpect(jsonPath("$.data.user.roles", hasSize(1)))
                .andExpect(jsonPath("$.data.user.roles[0]").value(role))
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return body.path("data").path("token").asText();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder loginRequest(
            String username, String password) throws Exception {
        LoginRequest request = new LoginRequest(username, password);
        return post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request));
    }
}
