package com.spm.course.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.course.dto.AnnouncementDtos.AnnouncementCreateRequest;
import com.spm.course.dto.AnnouncementDtos.AnnouncementData;
import com.spm.course.dto.AnnouncementDtos.AnnouncementDeleteData;
import com.spm.course.dto.AnnouncementDtos.AnnouncementPinRequest;
import com.spm.course.dto.AnnouncementDtos.AnnouncementUpdateRequest;
import com.spm.course.service.AnnouncementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/announcements")
@Tag(name = "课程公告（M2 已实现）")
@SecurityRequirement(name = "bearerAuth")
public class AnnouncementController {

    private final AnnouncementService announcementService;

    public AnnouncementController(AnnouncementService announcementService) {
        this.announcementService = announcementService;
    }

    @GetMapping
    @Operation(summary = "分页查询课程公告")
    public ApiResponse<PageResponse<AnnouncementData>> listAnnouncements(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long courseId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(
                announcementService.listAnnouncements(principal, courseId, status, page, size));
    }

    @PostMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "新建课程公告草稿")
    public ResponseEntity<ApiResponse<AnnouncementData>> createAnnouncement(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody AnnouncementCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(announcementService.createAnnouncement(principal, request)));
    }

    @GetMapping("/{announcementId}")
    @Operation(summary = "查看课程公告详情")
    public ApiResponse<AnnouncementData> getAnnouncement(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long announcementId) {
        return ApiResponse.success(announcementService.getAnnouncement(principal, announcementId));
    }

    @PutMapping("/{announcementId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "编辑课程公告内容与发布状态")
    public ApiResponse<AnnouncementData> updateAnnouncement(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long announcementId,
            @RequestBody AnnouncementUpdateRequest request) {
        return ApiResponse.success(
                announcementService.updateAnnouncement(principal, announcementId, request));
    }

    @DeleteMapping("/{announcementId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "删除课程公告")
    public ApiResponse<AnnouncementDeleteData> deleteAnnouncement(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long announcementId) {
        return ApiResponse.success(announcementService.deleteAnnouncement(principal, announcementId));
    }

    @PatchMapping("/{announcementId}/pin")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "置顶或取消置顶课程公告")
    public ApiResponse<AnnouncementData> pinAnnouncement(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long announcementId,
            @RequestBody AnnouncementPinRequest request) {
        return ApiResponse.success(
                announcementService.pinAnnouncement(principal, announcementId, request));
    }
}
