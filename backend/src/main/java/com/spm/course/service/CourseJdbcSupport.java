package com.spm.course.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * 课程模块的 JDBC 小工具，与 1.3.3 的 {@code ExamJdbcSupport} 保持相同的时区与生成主键口径。
 */
final class CourseJdbcSupport {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private CourseJdbcSupport() {
    }

    static OffsetDateTime toOffset(Timestamp timestamp) {
        if (timestamp == null) {
            return null;
        }
        LocalDateTime local = timestamp.toLocalDateTime();
        return local.atZone(BUSINESS_ZONE).toOffsetDateTime();
    }

    static LocalDateTime now() {
        return LocalDateTime.now(BUSINESS_ZONE);
    }

    static long insert(JdbcTemplate jdbcTemplate, String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, new String[]{"id"});
            for (int index = 0; index < args.length; index++) {
                statement.setObject(index + 1, args[index]);
            }
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Insert did not return a generated key");
        }
        return key.longValue();
    }
}
