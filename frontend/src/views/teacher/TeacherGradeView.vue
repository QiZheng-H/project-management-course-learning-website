<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Finished, Refresh } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listExamAttemptsApi, listExamsApi, publishGradesApi } from '@/api/exam'
import type { AttemptSummary, ExamData } from '@/types/exam'
import { getErrorMessage } from '@/utils/request'

const exams = ref<ExamData[]>([])
const selectedExamId = ref<number | undefined>(undefined)
const attempts = ref<AttemptSummary[]>([])
const loadingExams = ref(false)
const loadingAttempts = ref(false)
const publishing = ref(false)
const error = ref('')
const gradeFilter = ref<'' | 'PENDING_PUBLISH' | 'PUBLISHED'>('')

const selectedExam = computed(() => exams.value.find(exam => exam.id === selectedExamId.value) || null)
const pendingCount = computed(() => attempts.value.filter(item => item.gradeStatus === 'PENDING_PUBLISH').length)
const publishedCount = computed(() => attempts.value.filter(item => item.gradeStatus === 'PUBLISHED').length)

function formatDate(value: string | null): string {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '—'
}

function statusLabel(status: string): string {
  return { PENDING_REVIEW: '待批改', PENDING_PUBLISH: '待发布', PUBLISHED: '已发布' }[status] || status
}

async function loadExams(): Promise<void> {
  loadingExams.value = true
  error.value = ''
  try {
    exams.value = (await listExamsApi({ page: 1, size: 100 })).records
    if (selectedExamId.value && !exams.value.some(exam => exam.id === selectedExamId.value)) {
      selectedExamId.value = undefined
    }
    if (selectedExamId.value === undefined && exams.value.length) {
      selectedExamId.value = exams.value[0].id
    }
    await loadAttempts()
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载测验与成绩')
  } finally {
    loadingExams.value = false
  }
}

async function loadAttempts(): Promise<void> {
  if (selectedExamId.value === undefined) {
    attempts.value = []
    return
  }
  loadingAttempts.value = true
  error.value = ''
  try {
    attempts.value = (
      await listExamAttemptsApi(selectedExamId.value, {
        gradeStatus: gradeFilter.value || undefined,
        page: 1,
        size: 100,
      })
    ).records
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载成绩列表')
  } finally {
    loadingAttempts.value = false
  }
}

async function publishAll(): Promise<void> {
  if (!selectedExam.value) return
  let reason = ''
  try {
    const result = await ElMessageBox.prompt(
      '将发布当前测验下全部“待发布”成绩，发布后学员立即可以查询。',
      '确认发布成绩',
      { confirmButtonText: '确认发布', cancelButtonText: '取消', inputPlaceholder: '发布说明（可选）' },
    )
    reason = result.value || ''
  } catch {
    return
  }
  publishing.value = true
  try {
    const result = await publishGradesApi(selectedExam.value.id, { reason: reason || null })
    ElMessage.success(`已发布 ${result.publishedCount} 条成绩`)
    await loadAttempts()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '发布失败'))
  } finally {
    publishing.value = false
  }
}

onMounted(loadExams)
</script>

<template>
  <ExamShell
    role-label="教师"
    title="小测成绩核定与发布"
    subtitle="只管理在线小测验成绩；确认发布后学员端才可查询，不含期末成绩、统计导出或预警。"
    back-to="/teacher"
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
          <h2>选择小测验</h2>
          <span class="exam-muted">查看批改进度并确认发布成绩</span>
        </div>
        <div class="exam-actions">
          <el-select v-model="selectedExamId" placeholder="请选择测验" style="width: 260px" @change="loadAttempts">
            <el-option
              v-for="exam in exams"
              :key="exam.id"
              :label="`${exam.title} · ${exam.status}`"
              :value="exam.id"
            />
          </el-select>
          <el-select v-model="gradeFilter" placeholder="全部状态" clearable style="width: 140px" @change="loadAttempts">
            <el-option label="待发布" value="PENDING_PUBLISH" />
            <el-option label="已发布" value="PUBLISHED" />
          </el-select>
          <el-button :icon="Refresh" :loading="loadingExams" @click="loadExams">刷新</el-button>
          <el-button
            type="primary"
            :icon="Finished"
            :loading="publishing"
            :disabled="!selectedExam || pendingCount === 0"
            @click="publishAll"
          >
            发布全部待发布
          </el-button>
        </div>
      </div>
      <div v-if="selectedExam" class="exam-summary-grid">
        <div class="exam-summary-card"><small>当前测验</small><strong style="font-size: 15px">{{ selectedExam.title }}</strong></div>
        <div class="exam-summary-card"><small>当前筛选结果</small><strong>{{ attempts.length }} 条</strong></div>
        <div class="exam-summary-card"><small>待发布</small><strong>{{ pendingCount }} 条</strong></div>
        <div class="exam-summary-card"><small>已发布</small><strong>{{ publishedCount }} 条</strong></div>
      </div>
      <el-table v-loading="loadingAttempts" :data="attempts" stripe>
        <el-table-column prop="studentUsername" label="学号/用户名" min-width="120" />
        <el-table-column prop="studentDisplayName" label="姓名" min-width="110" />
        <el-table-column label="提交时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.submittedAt) }}</template>
        </el-table-column>
        <el-table-column label="批改状态" width="104" align="center">
          <template #default="{ row }">
            <el-tag :type="row.gradeStatus === 'PUBLISHED' ? 'success' : 'primary'" effect="plain">
              {{ statusLabel(row.gradeStatus) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="objectiveScore" label="客观分" width="90" align="center" />
        <el-table-column label="主观分" width="90" align="center">
          <template #default="{ row }">{{ row.subjectiveScore ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="总分" width="90" align="center">
          <template #default="{ row }"><strong>{{ row.totalScore ?? '—' }}</strong></template>
        </el-table-column>
        <el-table-column label="发布时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.publishedAt) }}</template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">
            请选择测验；若列表为空，需先在“在线测验与批阅”完成答卷提交和简答题批改。
          </div>
        </template>
      </el-table>
    </section>
  </ExamShell>
</template>
