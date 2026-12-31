package com.spm.course.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.course.dto.MessageDtos.MessageCreateRequest;
import com.spm.course.dto.MessageDtos.MessageData;
import com.spm.course.dto.MessageDtos.MessageDeleteData;
import com.spm.course.service.MessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 1.3.2 课程留言板接口。任何已登录且能查看该课程的用户均可查看/发表/回复留言；
 * 删除权限（作者本人或课程管理者）由服务层按课程访问规则判定。
 */
@RestController
@RequestMapping("/api/v1/messages")
@Tag(name = "课程留言板（M2 已实现）")
@SecurityRequirement(name = "bearerAuth")
public class MessageController {

    private final MessageService messageService;

    public MessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    @GetMapping
    @Operation(summary = "分页查询课程留言（主留言内嵌回复）")
    public ApiResponse<PageResponse<MessageData>> listMessages(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long courseId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(messageService.listMessages(principal, courseId, page, size));
    }

    @PostMapping
    @Operation(summary = "发表课程留言或回复")
    public ResponseEntity<ApiResponse<MessageData>> createMessage(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody MessageCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(messageService.createMessage(principal, request)));
    }

    @DeleteMapping("/{messageId}")
    @Operation(summary = "删除课程留言")
    public ApiResponse<MessageDeleteData> deleteMessage(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long messageId) {
        return ApiResponse.success(messageService.deleteMessage(principal, messageId));
    }
}
