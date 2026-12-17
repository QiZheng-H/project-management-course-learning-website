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
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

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
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2");

        List<MigrationInfo> applied = Arrays.stream(flyway.info().applied()).toList();
        assertThat(applied).hasSize(2);
        assertThat(applied).allMatch(info -> info.getState() == MigrationState.SUCCESS);
        assertThat(applied.stream().map(info -> info.getScript()).toList())
                .containsExactly("V1__init.sql", "V2__dev_seed.sql");
    }

    @Test
    void healthEndpointIsPublicAndReportsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void runtimeSwaggerOnlyExposesImplementedAuthSlice() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode paths = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("paths");

        assertThat(paths.has("/api/v1/auth/login")).isTrue();
        assertThat(paths.has("/api/v1/auth/me")).isTrue();
        assertThat(paths.has("/api/v1/auth/admin/access-check")).isTrue();
        assertThat(paths.has("/api/v1/courses")).isFalse();
        assertThat(paths.has("/api/v1/questions")).isFalse();
        assertThat(paths.has("/api/v1/grades")).isFalse();
    }

    @Test
    void swaggerUiIsReachableWithoutLogin() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());
    }
}
