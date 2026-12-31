package com.spm.resource.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.resource.dto.ResourceDtos.ResourceUploadData;
import com.spm.resource.dto.ResourceDtos.ResourceUploadInitRequest;
import com.spm.resource.service.ResourceUploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 分片上传会话独立挂在 /api/v1/resource-uploads，避免与 /resources/{resourceId}/download
 * 的路径变量形状产生歧义（OpenAPI 无歧义路径规则与 Spring 静态路径优先级双保险）。
 */
@RestController
@RequestMapping("/api/v1/resource-uploads")
@Tag(name = "课程资源与分片上传（M2 已实现）")
@SecurityRequirement(name = "bearerAuth")
public class ResourceUploadController {

    private final ResourceUploadService resourceUploadService;

    public ResourceUploadController(ResourceUploadService resourceUploadService) {
        this.resourceUploadService = resourceUploadService;
    }

    @PostMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "初始化分片上传或秒传")
    public ApiResponse<ResourceUploadData> initUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody ResourceUploadInitRequest request) {
        return ApiResponse.success(resourceUploadService.init(principal, request));
    }

    @GetMapping("/{uploadId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "查询分片上传状态与已有分片")
    public ApiResponse<ResourceUploadData> getUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long uploadId) {
        return ApiResponse.success(resourceUploadService.getUpload(principal, uploadId));
    }

    @PutMapping(value = "/{uploadId}/parts/{partNumber}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "上传一个分片")
    public ApiResponse<ResourceUploadData> uploadPart(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long uploadId,
            @PathVariable int partNumber,
            @RequestPart("file") MultipartFile file) {
        return ApiResponse.success(resourceUploadService.uploadPart(principal, uploadId, partNumber, file));
    }

    @PostMapping("/{uploadId}/complete")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "合并分片并完成上传")
    public ApiResponse<ResourceUploadData> completeUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long uploadId) {
        return ApiResponse.success(resourceUploadService.complete(principal, uploadId));
    }

    @DeleteMapping("/{uploadId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "取消未完成的分片上传")
    public ApiResponse<ResourceUploadData> cancelUpload(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long uploadId) {
        return ApiResponse.success(resourceUploadService.cancel(principal, uploadId));
    }
}
