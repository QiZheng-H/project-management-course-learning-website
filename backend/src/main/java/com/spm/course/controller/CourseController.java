package com.spm.course.controller;

import com.spm.auth.security.UserPrincipal;
import com.spm.common.api.ApiResponse;
import com.spm.common.api.PageResponse;
import com.spm.course.dto.CourseDtos.ChapterDeleteData;
import com.spm.course.dto.CourseDtos.ChapterUpsertRequest;
import com.spm.course.dto.CourseDtos.CourseChapterData;
import com.spm.course.dto.CourseDtos.CourseCreateRequest;
import com.spm.course.dto.CourseDtos.CourseDetailData;
import com.spm.course.dto.CourseDtos.CourseSummaryData;
import com.spm.course.dto.CourseDtos.CourseUpdateRequest;
import com.spm.course.dto.CourseDtos.TeachingTeamData;
import com.spm.course.dto.CourseDtos.TeachingTeamUpdateRequest;
import com.spm.course.service.CourseService;
import com.spm.course.service.TeachingTeamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/courses")
@Tag(name = "课程与教师内容（M1）")
@SecurityRequirement(name = "bearerAuth")
public class CourseController {

    private final CourseService courseService;
    private final TeachingTeamService teachingTeamService;

    public CourseController(CourseService courseService, TeachingTeamService teachingTeamService) {
        this.courseService = courseService;
        this.teachingTeamService = teachingTeamService;
    }

    @GetMapping
    @Operation(summary = "分页浏览课程")
    public ApiResponse<PageResponse<CourseSummaryData>> listCourses(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(courseService.listCourses(principal, keyword, page, size));
    }

    @PostMapping
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "创建课程草稿")
    public ResponseEntity<ApiResponse<CourseDetailData>> createCourse(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody CourseCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(courseService.createCourse(principal, request)));
    }

    @GetMapping("/{courseId}")
    @Operation(summary = "查看课程详情")
    public ApiResponse<CourseDetailData> getCourse(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long courseId) {
        return ApiResponse.success(courseService.getCourse(principal, courseId));
    }

    @PutMapping("/{courseId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "编辑课程基本信息与发布状态")
    public ApiResponse<CourseDetailData> updateCourse(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long courseId,
            @RequestBody CourseUpdateRequest request) {
        return ApiResponse.success(courseService.updateCourse(principal, courseId, request));
    }

    @PostMapping("/{courseId}/chapters")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "新增课程章节")
    public ResponseEntity<ApiResponse<CourseChapterData>> createChapter(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long courseId,
            @RequestBody ChapterUpsertRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(courseService.createChapter(principal, courseId, request)));
    }

    @PutMapping("/{courseId}/chapters/{chapterId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "编辑课程章节")
    public ApiResponse<CourseChapterData> updateChapter(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long courseId,
            @PathVariable long chapterId,
            @RequestBody ChapterUpsertRequest request) {
        return ApiResponse.success(courseService.updateChapter(principal, courseId, chapterId, request));
    }

    @DeleteMapping("/{courseId}/chapters/{chapterId}")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "删除课程章节及其后代子树")
    public ApiResponse<ChapterDeleteData> deleteChapter(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long courseId,
            @PathVariable long chapterId) {
        long deletedId = courseService.deleteChapter(principal, courseId, chapterId);
        return ApiResponse.success(new ChapterDeleteData(deletedId, true));
    }

    @PutMapping("/{courseId}/teaching-team")
    @PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")
    @Operation(summary = "全量更新课程教学团队")
    public ApiResponse<TeachingTeamData> updateTeachingTeam(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable long courseId,
            @RequestBody TeachingTeamUpdateRequest request) {
        return ApiResponse.success(teachingTeamService.updateTeachingTeam(principal, courseId, request));
    }
}
