<script setup lang="ts">
import TeacherQuestionBankView from '@/views/teacher/TeacherQuestionBankView.vue'
</script>

<template>
  <!-- 管理员复用教师题库视图：mode="admin" 使“前往创建测验”指向 admin-exams，并展示管理员语义与课程范围。 -->
  <TeacherQuestionBankView mode="admin" />
</template>
