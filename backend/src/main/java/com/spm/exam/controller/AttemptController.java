package com.spm.exam.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.exam.dto.ExamDtos.AttemptSubmitResult;
import com.spm.exam.dto.ExamDtos.SubmitAttemptRequest;
import com.spm.exam.service.ExamService;
import com.spm.grade.dto.GradeDtos.AttemptReviewData;
import com.spm.grade.dto.GradeDtos.GradeShortAnswerRequest;
import com.spm.grade.dto.GradeDtos.ShortAnswerGradeResult;
import com.spm.grade.service.GradeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/attempts")
@Tag(name = "教师批改与成绩发布（M1）")
@SecurityRequirement(name = "bearerAuth")
public class AttemptController {

    private final ExamService examService;
    private final GradeService gradeService;

    public AttemptController(ExamService examService, GradeService gradeService) {
        this.examService = examService;
        this.gradeService = gradeService;
    }

    @PostMapping("/{attemptId}/submit")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "学员交卷（服务端自动评分选择题）")
    public ApiResponse<AttemptSubmitResult> submitAttempt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long attemptId,
            @RequestBody SubmitAttemptRequest request) {
        return ApiResponse.success(examService.submitAttempt(principal, attemptId, request));
    }

    @GetMapping("/{attemptId}/review")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "查看答卷与逐题批改信息")
    public ApiResponse<AttemptReviewData> reviewAttempt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long attemptId) {
        return ApiResponse.success(gradeService.reviewAttempt(principal, attemptId));
    }

    @PutMapping("/{attemptId}/answers/{answerId}/grade")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "教师给简答题评分或改分")
    public ApiResponse<ShortAnswerGradeResult> gradeShortAnswer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long attemptId,
            @PathVariable long answerId,
            @RequestBody GradeShortAnswerRequest request) {
        return ApiResponse.success(
                gradeService.gradeShortAnswer(principal, attemptId, answerId, request));
    }
}
