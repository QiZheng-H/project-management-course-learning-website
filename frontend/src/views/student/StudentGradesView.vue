<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listMyGradesApi } from '@/api/exam'
import type { StudentGradeData } from '@/types/exam'
import { getErrorMessage } from '@/utils/request'

const records = ref<StudentGradeData[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const error = ref('')

function formatDate(value: string): string {
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

async function loadGrades(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const data = await listMyGradesApi({ page: page.value, size: size.value })
    records.value = data.records
    total.value = data.total
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载已发布成绩')
  } finally {
    loading.value = false
  }
}

function handlePageChange(value: number): void {
  page.value = value
  void loadGrades()
}

onMounted(loadGrades)
</script>

<template>
  <ExamShell
    role-label="学员"
    title="我的小测成绩"
    subtitle="只显示当前账号本人、且已由教师确认发布的小测验成绩；未发布记录不会返回。"
    back-to="/student"
    active="grade"
  >
    <el-alert
      v-if="error"
      :title="error"
      type="error"
      :closable="false"
      show-icon
      style="margin-bottom: 16px"
    />
    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>已发布成绩</h2>
          <span class="exam-muted">共 {{ total }} 条；按发布时间倒序</span>
        </div>
        <el-button :icon="Refresh" :loading="loading" @click="loadGrades">刷新</el-button>
      </div>
      <el-table v-loading="loading" :data="records" stripe>
        <el-table-column prop="courseTitle" label="课程" min-width="150" />
        <el-table-column prop="examTitle" label="小测验" min-width="190" />
        <el-table-column prop="objectiveScore" label="客观分" width="92" align="center" />
        <el-table-column prop="subjectiveScore" label="主观分" width="92" align="center" />
        <el-table-column label="总分 / 满分" width="124" align="center">
          <template #default="{ row }">
            <strong>{{ row.totalScore }}</strong> / {{ row.fullScore }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="95" align="center">
          <template #default><el-tag type="success" effect="plain">已发布</el-tag></template>
        </el-table-column>
        <el-table-column label="发布时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.publishedAt) }}</template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">暂无已发布的小测成绩。教师确认发布后会显示在这里。</div>
        </template>
      </el-table>
      <div style="display: flex; justify-content: flex-end; margin-top: 16px">
        <el-pagination
          v-if="total > size"
          background
          layout="prev, pager, next"
          :current-page="page"
          :page-size="size"
          :total="total"
          @current-change="handlePageChange"
        />
      </div>
    </section>
  </ExamShell>
</template>
