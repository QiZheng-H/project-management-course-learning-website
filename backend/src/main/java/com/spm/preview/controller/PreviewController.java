package com.spm.preview.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.preview.dto.PreviewDtos.ResourcePreviewData;
import com.spm.preview.service.PreviewService;
import com.spm.preview.service.PreviewService.PreviewContent;
import com.spm.preview.service.PreviewService.PreviewStart;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 1.3.4 资源在线预览接口：状态查询、触发/重试转换、读取 Markdown 原文或 PDF 流。
 *
 * <p>所有接口均要求登录，可见性/数据范围与资源下载保持一致；不新增匿名入口。</p>
 */
@RestController
@RequestMapping("/api/v1/resources/{resourceId}/preview")
@Tag(name = "资源在线预览（1.3.4 已实现）")
public class PreviewController {

    private final PreviewService previewService;

    public PreviewController(PreviewService previewService) {
        this.previewService = previewService;
    }

    @GetMapping
    @Operation(summary = "获取资源预览状态",
            description = "只读查询，不触发转换。Markdown 直接 READY；Office 文档返回 NOT_STARTED/QUEUED/CONVERTING/READY/FAILED。")
    public ApiResponse<ResourcePreviewData> getResourcePreview(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId) {
        return ApiResponse.success(previewService.getPreview(principal, resourceId));
    }

    @PostMapping
    @Operation(summary = "开始或重试资源预览转换",
            description = "Markdown 返回 200 READY；Office 首次/重试请求入队返回 202，已就绪返回 200 READY，转换中重复请求幂等返回 202。")
    public ResponseEntity<ApiResponse<ResourcePreviewData>> startResourcePreview(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId) {
        PreviewStart start = previewService.startPreview(principal, resourceId);
        HttpStatus status = start.accepted() ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(ApiResponse.success(start.data()));
    }

    @GetMapping("/content")
    @Operation(summary = "获取资源预览内容",
            description = "Markdown 返回原始 Markdown 文本（UTF-8，前端安全渲染）；Office 文档仅在转换 READY 后返回 application/pdf 流。")
    public ResponseEntity<Resource> getResourcePreviewContent(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long resourceId) {
        PreviewContent content = previewService.openPreviewContent(principal, resourceId);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(content.dispositionFileName(), StandardCharsets.UTF_8)
                .build();
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.size())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore().cachePrivate());
        if (content.contentType().startsWith("text/markdown")) {
            builder.header("Content-Security-Policy", "default-src 'none'; sandbox");
        }
        return builder.body(new FileSystemResource(content.path()));
    }
}
