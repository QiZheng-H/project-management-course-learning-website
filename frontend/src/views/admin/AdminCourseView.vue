<script setup lang="ts">
import TeacherCourseView from '@/views/teacher/TeacherCourseView.vue'
</script>

<template>
  <!-- 管理员复用教师课程视图：mode="admin" 切换为“管理员端 / 返回 /admin / 全量课程”语义，接口按 ADMIN 角色返回全部课程。 -->
  <TeacherCourseView mode="admin" />
</template>
