package com.spm.grade.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.grade.dto.GradeDtos.AttemptSummary;
import com.spm.grade.dto.GradeDtos.PublishGradesRequest;
import com.spm.grade.dto.GradeDtos.PublishGradesResult;
import com.spm.grade.dto.GradeDtos.StudentGradeData;
import com.spm.grade.service.GradeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "学员成绩查询（M1）")
@SecurityRequirement(name = "bearerAuth")
public class GradeController {

    private final GradeService gradeService;

    public GradeController(GradeService gradeService) {
        this.gradeService = gradeService;
    }

    @GetMapping("/exams/{examId}/attempts")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "分页查看已提交答卷及成绩状态")
    public ApiResponse<PageResponse<AttemptSummary>> listExamAttempts(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long examId,
            @RequestParam(required = false) String gradeStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(
                gradeService.listExamAttempts(principal, examId, gradeStatus, page, size));
    }

    @PostMapping("/exams/{examId}/grades/publish")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "教师确认发布小测验成绩")
    public ApiResponse<PublishGradesResult> publishGrades(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long examId,
            @RequestBody(required = false) PublishGradesRequest request) {
        return ApiResponse.success(gradeService.publishGrades(principal, examId, request));
    }

    @GetMapping("/grades/me")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "查询我已发布的小测验成绩")
    public ApiResponse<PageResponse<StudentGradeData>> listMyGrades(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(gradeService.listMyGrades(principal, page, size));
    }
}
