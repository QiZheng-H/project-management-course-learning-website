package com.spm.exam.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.exam.dto.ExamDtos.AttemptData;
import com.spm.exam.dto.ExamDtos.ExamCreateRequest;
import com.spm.exam.dto.ExamDtos.ExamData;
import com.spm.exam.dto.ExamDtos.ExamStatusUpdateRequest;
import com.spm.exam.service.ExamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/exams")
@Tag(name = "在线测验与答卷（M1）")
@SecurityRequirement(name = "bearerAuth")
public class ExamController {

    private final ExamService examService;

    public ExamController(ExamService examService) {
        this.examService = examService;
    }

    @GetMapping
    @Operation(summary = "分页查询在线小测验")
    public ApiResponse<PageResponse<ExamData>> listExams(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(examService.listExams(principal, courseId, status, page, size));
    }

    @PostMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "创建在线小测验草稿")
    public ResponseEntity<ApiResponse<ExamData>> createExam(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody ExamCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(examService.createExam(principal, request)));
    }

    @PatchMapping("/{examId}/status")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "发布或关闭在线小测验")
    public ApiResponse<ExamData> updateExamStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long examId,
            @RequestBody ExamStatusUpdateRequest request) {
        return ApiResponse.success(examService.updateExamStatus(principal, examId, request));
    }

    @PostMapping("/{examId}/attempts")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "学员开始或继续答题")
    public ApiResponse<AttemptData> startOrResumeAttempt(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long examId) {
        return ApiResponse.success(examService.startOrResumeAttempt(principal, examId));
    }
}
