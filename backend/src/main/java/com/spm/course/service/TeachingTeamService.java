package com.spm.course.service;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.course.dto.CourseDtos.TeachingTeamData;
import com.spm.course.dto.CourseDtos.TeachingTeamMemberInput;
import com.spm.course.dto.CourseDtos.TeachingTeamUpdateRequest;
import com.spm.user.service.UserAccountLookup;
import com.spm.user.service.UserAccountService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 教学团队全量替换。成员资格依赖用户模块的只读账号摘要，不在课程模块直接读取 sys_user* 表。
 */
@Service
public class TeachingTeamService {

    private static final Set<String> TEAM_ROLES = Set.of("LEAD_TEACHER", "TEACHER", "ASSISTANT");

    private final JdbcTemplate jdbcTemplate;
    private final CourseService courseService;
    private final UserAccountService userAccountService;

    public TeachingTeamService(JdbcTemplate jdbcTemplate, CourseService courseService,
                               UserAccountService userAccountService) {
        this.jdbcTemplate = jdbcTemplate;
        this.courseService = courseService;
        this.userAccountService = userAccountService;
    }

    @Transactional
    public TeachingTeamData updateTeachingTeam(
            UserPrincipal principal, long courseId, TeachingTeamUpdateRequest request) {
        courseService.requireManage(principal, courseId);
        List<TeachingTeamMemberInput> members = validateShape(request);
        long leadCount = members.stream().filter(member -> "LEAD_TEACHER".equals(member.teamRole())).count();
        if (leadCount == 0) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "教学团队至少包含一名 LEAD_TEACHER");
        }

        Map<Long, UserAccountLookup> accounts = userAccountService
                .findAccountsByIds(members.stream().map(TeachingTeamMemberInput::userId).toList())
                .stream()
                .collect(Collectors.toMap(UserAccountLookup::id, Function.identity(), (left, right) -> left));
        for (TeachingTeamMemberInput member : members) {
            UserAccountLookup account = accounts.get(member.userId());
            if (account == null || !account.enabled() || !account.roles().contains("TEACHER")) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "教学团队成员必须是启用的 TEACHER 账号");
            }
        }

        LocalDateTime now = CourseJdbcSupport.now();
        jdbcTemplate.update("DELETE FROM course_teaching_team WHERE course_id = ?", courseId);
        for (TeachingTeamMemberInput member : members) {
            jdbcTemplate.update("""
                    INSERT INTO course_teaching_team (
                        course_id, user_id, team_role, created_at, updated_at, created_by, updated_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, courseId, member.userId(), member.teamRole(), now, now,
                    principal.id(), principal.id());
        }
        return new TeachingTeamData(courseId, courseService.loadTeachingTeam(courseId));
    }

    private List<TeachingTeamMemberInput> validateShape(TeachingTeamUpdateRequest request) {
        if (request == null || request.members() == null || request.members().isEmpty()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "members 不能为空");
        }
        Set<Long> seen = new HashSet<>();
        List<TeachingTeamMemberInput> result = new ArrayList<>();
        for (TeachingTeamMemberInput member : request.members()) {
            if (member == null || member.userId() == null || member.userId() <= 0) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "members.userId 必须是正整数");
            }
            if (!seen.add(member.userId())) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "members.userId 不能重复");
            }
            String role = member.teamRole() == null
                    ? "" : member.teamRole().trim().toUpperCase(java.util.Locale.ROOT);
            if (!TEAM_ROLES.contains(role)) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                        "teamRole 只能是 LEAD_TEACHER、TEACHER 或 ASSISTANT");
            }
            result.add(new TeachingTeamMemberInput(member.userId(), role));
        }
        return result;
    }
}
