package com.spm.course.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.course.dto.CourseDtos.EnrollmentCreateRequest;
import com.spm.course.dto.CourseDtos.EnrollmentData;
import com.spm.course.service.EnrollmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/enrollments")
@Tag(name = "课程与选课（M1）")
@SecurityRequirement(name = "bearerAuth")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;

    public EnrollmentController(EnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    @PostMapping
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "学员选课")
    public ResponseEntity<ApiResponse<EnrollmentData>> createEnrollment(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody EnrollmentCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(enrollmentService.createEnrollment(principal, request)));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('STUDENT')")
    @Operation(summary = "查询我的选课")
    public ApiResponse<PageResponse<EnrollmentData>> listMyEnrollments(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(enrollmentService.listMyEnrollments(principal, page, size));
    }
}
