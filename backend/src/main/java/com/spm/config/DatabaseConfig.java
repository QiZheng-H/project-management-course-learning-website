package com.spm.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * dev / prod 运行时只使用 H2 2.x 嵌入式文件数据库；test 配置使用独立内存库，不走本类。
 */
@Configuration(proxyBeanMethods = false)
@Profile({"dev", "prod"})
public class DatabaseConfig {

    @Bean(destroyMethod = "close")
    public DataSource dataSource(Environment environment) {
        Path workingDirectory = Paths.get(System.getProperty("user.dir", "."));
        Path databasePath = DatabasePathResolver.resolve(workingDirectory, environment.getProperty("SPM_DB_PATH"));
        String username = environment.getProperty("SPM_DB_USERNAME");
        String password = environment.getProperty("SPM_DB_PASSWORD");
        if (!StringUtils.hasText(username)) {
            throw new IllegalStateException("缺少环境变量 SPM_DB_USERNAME；请参考 deploy/.env.example");
        }
        if (password == null) {
            throw new IllegalStateException("缺少环境变量 SPM_DB_PASSWORD；请参考 deploy/.env.example");
        }

        try {
            Path parent = databasePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("无法创建 H2 数据目录: " + databasePath.getParent(), exception);
        }

        String h2Path = databasePath.toString().replace('\\', '/');
        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("spm-hikari");
        hikari.setDriverClassName("org.h2.Driver");
        hikari.setJdbcUrl("jdbc:h2:file:" + h2Path + ";DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE");
        hikari.setUsername(username);
        hikari.setPassword(password);
        hikari.setMaximumPoolSize(5);
        hikari.setMinimumIdle(1);
        hikari.setConnectionTimeout(10_000);
        return new HikariDataSource(hikari);
    }
}
