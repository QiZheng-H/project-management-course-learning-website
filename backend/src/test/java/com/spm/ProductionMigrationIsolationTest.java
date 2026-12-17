package com.spm;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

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

        assertThat(result.migrationsExecuted).isEqualTo(1);
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1");
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            assertThat(queryInt(statement, "SELECT COUNT(*) FROM sys_user")).isZero();
            assertThat(queryInt(statement, "SELECT COUNT(*) FROM sys_role")).isEqualTo(3);
            assertThat(queryInt(statement, """
                    SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES
                    WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_TYPE = 'BASE TABLE' AND LOWER(TABLE_NAME) <> 'flyway_schema_history'
                    """)).isEqualTo(19);
        }
    }

    private int queryInt(Statement statement, String sql) throws Exception {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }
}
