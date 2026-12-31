package com.spm.exam.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.exam.dto.QuestionDtos.QuestionCreateRequest;
import com.spm.exam.dto.QuestionDtos.QuestionData;
import com.spm.exam.dto.QuestionDtos.QuestionImportResult;
import com.spm.exam.dto.QuestionDtos.QuestionUpdateRequest;
import com.spm.exam.service.QuestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/questions")
@Tag(name = "题库与组卷（M1）")
@SecurityRequirement(name = "bearerAuth")
public class QuestionController {

    private final QuestionService questionService;

    public QuestionController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "分页查询题库")
    public ApiResponse<PageResponse<QuestionData>> listQuestions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long courseId,
            @RequestParam(required = false) String questionType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(
                questionService.listQuestions(principal, courseId, questionType, keyword, page, size));
    }

    @PostMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "新增题目")
    public ResponseEntity<ApiResponse<QuestionData>> createQuestion(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody QuestionCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(questionService.createQuestion(principal, request)));
    }

    @PutMapping("/{questionId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "编辑题目")
    public ApiResponse<QuestionData> updateQuestion(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long questionId,
            @RequestBody QuestionUpdateRequest request) {
        return ApiResponse.success(questionService.updateQuestion(principal, questionId, request));
    }

    @DeleteMapping("/{questionId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "归档题目")
    public ApiResponse<QuestionData> archiveQuestion(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long questionId) {
        return ApiResponse.success(questionService.archiveQuestion(principal, questionId));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "按模板批量导入题库")
    public ApiResponse<QuestionImportResult> importQuestions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long courseId,
            @RequestPart("file") MultipartFile file) {
        return ApiResponse.success(questionService.importQuestions(principal, courseId, file));
    }
}
