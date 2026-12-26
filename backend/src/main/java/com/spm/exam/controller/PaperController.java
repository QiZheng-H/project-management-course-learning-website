package com.spm.exam.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.exam.dto.PaperDtos.PaperAssembleRequest;
import com.spm.exam.dto.PaperDtos.PaperData;
import com.spm.exam.service.PaperService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/papers")
@Tag(name = "题库与组卷（M1）")
@SecurityRequirement(name = "bearerAuth")
public class PaperController {

    private final PaperService paperService;

    public PaperController(PaperService paperService) {
        this.paperService = paperService;
    }

    @PostMapping("/assemble")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "按比例约束组卷并固化快照")
    public ResponseEntity<ApiResponse<PaperData>> assemblePaper(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody PaperAssembleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(paperService.assemblePaper(principal, request)));
    }

    @GetMapping("/{paperId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "查看试卷与组卷比例校验")
    public ApiResponse<PaperData> getPaper(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long paperId) {
        return ApiResponse.success(paperService.getPaper(principal, paperId));
    }
}
