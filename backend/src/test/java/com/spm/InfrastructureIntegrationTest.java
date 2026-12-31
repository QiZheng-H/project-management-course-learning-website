package com.spm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InfrastructureIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private Flyway flyway;

    @Autowired
    private DataSource dataSource;

    @Test
    void testProfileUsesDedicatedInMemoryH2Database() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        assertThat(hikari.getJdbcUrl()).startsWith("jdbc:h2:mem:spm_test");
        assertThat(hikari.getJdbcUrl()).doesNotContain("file:").doesNotContain("MODE=MySQL");
    }

    @Test
    void flywayAppliedSchemaAndDevSeedOnEmptyH2Database() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(Integer.parseInt(flyway.info().current().getVersion().getVersion())).isGreaterThanOrEqualTo(2);

        List<MigrationInfo> applied = Arrays.stream(flyway.info().applied()).toList();
        assertThat(applied).isNotEmpty();
        assertThat(applied).allMatch(info -> info.getState() == MigrationState.SUCCESS);
        assertThat(applied.stream().map(info -> info.getScript()).toList())
                .contains("V1__init.sql", "V2__dev_seed.sql",
                        "V4__resources_and_announcements.sql", "V5__course_messages.sql");
    }

    @Test
    void healthEndpointIsPublicAndReportsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void runtimeSwaggerMatchesImplementedPathsInContract() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode paths = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("paths");

        Set<String> runtimePaths = new HashSet<>();
        paths.fieldNames().forEachRemaining(runtimePaths::add);
        Set<String> implementedContractPaths = implementedPathsFromContract();

        assertThat(implementedContractPaths).contains(
                "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/me",
                "/api/v1/messages", "/api/v1/messages/{messageId}",
                "/api/v1/resources/{resourceId}/preview",
                "/api/v1/resources/{resourceId}/preview/content");
        assertThat(runtimePaths).containsExactlyInAnyOrderElementsOf(implementedContractPaths);
        assertThat(runtimePaths).noneMatch(path -> path.startsWith("/api/v1/test-support"));
    }

    @Test
    void contractDeclaresAllImplementedOperationsIncludingMessageBoard() throws Exception {
        List<String> lines = contractLines();
        long operationCount = lines.stream().filter(line -> line.matches("^\\s+operationId:\\s*\\S+\\s*$")).count();
        long implementedCount = lines.stream()
                .filter(line -> line.matches("^\\s+x-implementation-status:\\s*implemented\\s*$"))
                .count();
        // M1 31 个 + M2 资源/公告 18 个 + M2 留言板 3 个 + 1.3.4 在线预览 3 个 = 55 个已实现操作，契约不得残留未实现操作。
        assertThat(operationCount).isEqualTo(55);
        assertThat(implementedCount).isEqualTo(55);
        assertThat(lines).noneMatch(line -> line.matches("^\\s+x-implementation-status:\\s*pending.*$"));
        assertThat(lines).anyMatch(line -> line.trim().equals("/api/v1/messages:"));
        assertThat(lines).anyMatch(line -> line.trim().equals("/api/v1/messages/{messageId}:"));
        assertThat(lines).anyMatch(line -> line.trim().equals("/api/v1/resources/{resourceId}/preview:"));
        assertThat(lines).anyMatch(line -> line.trim().equals("/api/v1/resources/{resourceId}/preview/content:"));
    }

    private List<String> contractLines() throws IOException {
        Path contract = Path.of("..", "docs", "api", "openapi-v1.yaml");
        if (!Files.exists(contract)) {
            contract = Path.of("docs", "api", "openapi-v1.yaml");
        }
        return Files.readAllLines(contract, StandardCharsets.UTF_8);
    }

    private Set<String> implementedPathsFromContract() throws IOException {
        Path contract = Path.of("..", "docs", "api", "openapi-v1.yaml");
        if (!Files.exists(contract)) {
            contract = Path.of("docs", "api", "openapi-v1.yaml");
        }
        Pattern pathPattern = Pattern.compile("^  (/api/v1/\\S+):\\s*$");
        Pattern statusPattern = Pattern.compile("^\\s+x-implementation-status:\\s*(implemented|pending-m1)\\s*$");
        String currentPath = null;
        Set<String> implemented = new HashSet<>();
        for (String line : Files.readAllLines(contract, StandardCharsets.UTF_8)) {
            Matcher pathMatcher = pathPattern.matcher(line);
            if (pathMatcher.matches()) {
                currentPath = pathMatcher.group(1);
                continue;
            }
            Matcher statusMatcher = statusPattern.matcher(line);
            if (currentPath != null && statusMatcher.matches() && "implemented".equals(statusMatcher.group(1))) {
                implemented.add(currentPath);
            }
        }
        return implemented;
    }

    @Test
    void swaggerUiIsReachableWithoutLogin() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());
    }
}
