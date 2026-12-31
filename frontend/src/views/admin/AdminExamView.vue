<script setup lang="ts">
import TeacherExamView from '@/views/teacher/TeacherExamView.vue'
</script>

<template>
  <!-- 管理员复用教师测验视图：新建/发布/关闭测验、查看答卷、批阅简答与发布成绩；后端均允许 ADMIN。 -->
  <TeacherExamView mode="admin" />
</template>
