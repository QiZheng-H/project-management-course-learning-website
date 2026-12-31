package com.spm.resource.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.resource.dto.ResourceDtos.ResourceData;
import com.spm.resource.dto.ResourceDtos.ResourceDeleteData;
import com.spm.resource.dto.ResourceDtos.ResourcePolicyData;
import com.spm.resource.dto.ResourceDtos.ResourceUpdateRequest;
import com.spm.resource.service.ResourceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/resources")
@Tag(name = "课程资源与分片上传（M2 已实现）")
@SecurityRequirement(name = "bearerAuth")
public class ResourceController {

    private final ResourceService resourceService;

    public ResourceController(ResourceService resourceService) {
        this.resourceService = resourceService;
    }

    @GetMapping("/policy")
    @Operation(summary = "查看资源上传策略")
    public ApiResponse<ResourcePolicyData> getResourcePolicy() {
        return ApiResponse.success(resourceService.getPolicy());
    }

    @GetMapping
    @Operation(summary = "分页查询课程资源")
    public ApiResponse<PageResponse<ResourceData>> listResources(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long courseId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(
                resourceService.listResources(principal, courseId, keyword, status, page, size));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "直接上传课程资源")
    public ResponseEntity<ApiResponse<ResourceData>> createResource(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long courseId,
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestPart("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(
                        resourceService.createResource(principal, courseId, title, description, file)));
    }

    @GetMapping("/{resourceId}")
    @Operation(summary = "查看课程资源详情")
    public ApiResponse<ResourceData> getResource(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId) {
        return ApiResponse.success(resourceService.getResource(principal, resourceId));
    }

    @PutMapping("/{resourceId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "编辑资源元数据与发布状态")
    public ApiResponse<ResourceData> updateResource(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId,
            @RequestBody ResourceUpdateRequest request) {
        return ApiResponse.success(resourceService.updateResource(principal, resourceId, request));
    }

    @DeleteMapping("/{resourceId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "删除课程资源")
    public ApiResponse<ResourceDeleteData> deleteResource(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId) {
        return ApiResponse.success(resourceService.deleteResource(principal, resourceId));
    }

    @GetMapping("/{resourceId}/download")
    @Operation(summary = "下载课程资源原文件")
    public ResponseEntity<org.springframework.core.io.Resource> downloadResource(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId) {
        ResourceService.ResourceDownload download = resourceService.openDownload(principal, resourceId);
        FileSystemResource body = new FileSystemResource(download.path());
        MediaType mediaType = MediaType.parseMediaType(download.resource().mimeType());
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.resource().fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(download.resource().fileSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(body);
    }

}
