package com.spm;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 prod 的共享迁移位置不会加载仅限 dev/test 的演示账号。
 */
class ProductionMigrationIsolationTest {

    @Test
    void sharedMigrationLocationDoesNotCreateDemoAccounts() throws Exception {
        String url = "jdbc:h2:mem:spm_prod_migration_check;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .load();

        MigrateResult result = flyway.migrate();

        assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(1);
        assertThat(flyway.info().current()).isNotNull();
        assertThat(Integer.parseInt(flyway.info().current().getVersion().getVersion())).isGreaterThanOrEqualTo(1);
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            assertThat(queryInt(statement, "SELECT COUNT(*) FROM sys_user")).isZero();
            assertThat(queryInt(statement, "SELECT COUNT(*) FROM sys_role")).isEqualTo(3);
            List<String> tables = queryStrings(statement, """
                    SELECT LOWER(TABLE_NAME) FROM INFORMATION_SCHEMA.TABLES
                    WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE'
                    """);
            assertThat(tables).contains(
                    "sys_user", "sys_role", "sys_user_role",
                    "course", "course_chapter", "course_teaching_team", "course_enrollment",
                    "question_import_batch", "question_import_error", "question", "question_option",
                    "paper", "paper_ratio_rule", "paper_question",
                    "exam", "exam_attempt", "attempt_answer", "grade", "grading_audit_log",
                    "resource", "resource_upload_session", "resource_upload_part", "announcement",
                    "message");
        }
    }

    private int queryInt(Statement statement, String sql) throws Exception {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }

    private List<String> queryStrings(Statement statement, String sql) throws Exception {
        List<String> values = new ArrayList<>();
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            while (resultSet.next()) {
                values.add(resultSet.getString(1));
            }
        }
        return values;
    }
}
