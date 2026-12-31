<script setup lang="ts">
import TeacherGradeView from '@/views/teacher/TeacherGradeView.vue'
</script>

<template>
  <!-- 管理员复用教师成绩视图：mode="admin" 以只读方式按课程查询全部小测成绩；批改与发布统一在 admin-exams 完成。 -->
  <TeacherGradeView mode="admin" />
</template>
