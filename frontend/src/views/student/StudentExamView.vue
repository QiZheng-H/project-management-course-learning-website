<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Clock, EditPen, Refresh, View } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listExamsApi, startAttemptApi, submitAttemptApi } from '@/api/exam'
import type { AttemptData, AttemptSubmitResult, ExamData } from '@/types/exam'
import { getErrorMessage } from '@/utils/request'

interface AnswerDraft {
  selected: string[]
  text: string
}

const exams = ref<ExamData[]>([])
const loading = ref(false)
const error = ref('')
const currentAttempt = ref<AttemptData | null>(null)
const receipt = ref<AttemptSubmitResult | null>(null)
const submitting = ref(false)
const answers = reactive<Record<number, AnswerDraft>>({})

function formatDate(value: string | null): string {
  if (!value) return '不限'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

async function loadExams(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    exams.value = (await listExamsApi({ page: 1, size: 100 })).records
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载在线测验')
  } finally {
    loading.value = false
  }
}

function resetAnswers(attempt: AttemptData): void {
  for (const key of Object.keys(answers)) {
    delete answers[Number(key)]
  }
  for (const question of attempt.questions) {
    answers[question.paperQuestionId] = { selected: [], text: '' }
  }
}

async function startExam(exam: ExamData): Promise<void> {
  error.value = ''
  try {
    if (exam.status !== 'ACTIVE') {
      ElMessage.warning('该测验当前不可作答')
      return
    }
    receipt.value = null
    currentAttempt.value = await startAttemptApi(exam.id)
    resetAnswers(currentAttempt.value)
    if (currentAttempt.value.status === 'SUBMITTED') {
      ElMessage.info('该测验已提交，当前为只读状态')
    } else {
      ElMessage.success('已进入答题，交卷前请检查所有答案')
    }
  } catch (err) {
    error.value = getErrorMessage(err, '无法开始测验')
  }
}

async function submitAnswers(): Promise<void> {
  const attempt = currentAttempt.value
  if (!attempt || attempt.status === 'SUBMITTED') return
  const unansweredChoice = attempt.questions.filter(
    q => q.questionType === 'CHOICE' && (answers[q.paperQuestionId]?.selected.length ?? 0) === 0,
  )
  const unansweredShort = attempt.questions.filter(
    q => q.questionType === 'SHORT_ANSWER' && !answers[q.paperQuestionId]?.text.trim(),
  )
  if (unansweredChoice.length || unansweredShort.length) {
    try {
      await ElMessageBox.confirm(
        `还有 ${unansweredChoice.length + unansweredShort.length} 道题未作答，未作答将按空答案提交。`,
        '确认交卷',
        { confirmButtonText: '仍然交卷', cancelButtonText: '继续检查', type: 'warning' },
      )
    } catch {
      return
    }
  }
  submitting.value = true
  error.value = ''
  try {
    const payload = attempt.questions.map((question) => {
      const draft = answers[question.paperQuestionId]
      if (question.questionType === 'CHOICE') {
        return {
          paperQuestionId: question.paperQuestionId,
          selectedOptionKeys: [...draft.selected],
        }
      }
      return {
        paperQuestionId: question.paperQuestionId,
        answerText: draft.text.trim() || null,
      }
    })
    receipt.value = await submitAttemptApi(attempt.id, payload)
    currentAttempt.value = { ...attempt, status: 'SUBMITTED', submittedAt: receipt.value.submittedAt }
    ElMessage.success('交卷成功，成绩需等待教师批改并确认发布')
    await loadExams()
  } catch (err) {
    error.value = getErrorMessage(err, '交卷失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

onMounted(loadExams)
</script>

<template>
  <ExamShell
    role-label="学员"
    title="在线小测验"
    subtitle="仅显示已选且已发布课程中当前开放的测验；交卷后不直接显示分数。"
    back-to="/student"
    active="exam"
  >
    <el-alert
      v-if="error"
      :title="error"
      type="error"
      :closable="false"
      show-icon
      style="margin-bottom: 16px"
    />

    <section v-if="!currentAttempt" class="exam-panel">
      <div class="exam-panel__head">
        <h2>可参加的测验</h2>
        <el-button :icon="Refresh" :loading="loading" @click="loadExams">刷新</el-button>
      </div>
      <div v-if="loading" class="exam-empty">正在加载测验…</div>
      <div v-else-if="!exams.length" class="exam-empty">
        暂无已发布课程中的开放测验。请确认已选课且教师已将测验发布为 ACTIVE。
      </div>
      <div v-else class="exam-actions" style="display: grid; gap: 12px">
        <article v-for="exam in exams" :key="exam.id" class="exam-summary-card">
          <div class="exam-panel__head" style="margin-bottom: 8px">
            <div>
              <h2 style="font-size: 16px">{{ exam.title }}</h2>
              <span class="exam-muted">{{ exam.description || '暂无说明' }}</span>
            </div>
            <el-tag type="success" effect="plain">{{ exam.status }}</el-tag>
          </div>
          <div class="exam-summary-grid" style="margin-bottom: 10px">
            <div><small>课程 ID</small><strong>#{{ exam.courseId }}</strong></div>
            <div><small>题量</small><strong>{{ exam.questionCount }} 题</strong></div>
            <div><small>满分</small><strong>{{ exam.fullScore }} 分</strong></div>
            <div><small>限时</small><strong>{{ exam.durationMinutes ? `${exam.durationMinutes} 分钟` : '不限' }}</strong></div>
          </div>
          <p class="exam-muted">
            开始：{{ formatDate(exam.startAt) }}　截止：{{ formatDate(exam.endAt) }}
          </p>
          <el-button type="primary" :icon="EditPen" @click="startExam(exam)">开始 / 继续答题</el-button>
        </article>
      </div>
    </section>

    <template v-else>
      <section class="exam-panel">
        <div class="exam-panel__head">
          <div>
            <h2>{{ currentAttempt.examTitle }}</h2>
            <span class="exam-muted">
              答卷 #{{ currentAttempt.id }} · 开始于 {{ formatDate(currentAttempt.startedAt) }}
            </span>
          </div>
          <div class="exam-actions">
            <el-tag :type="currentAttempt.status === 'SUBMITTED' ? 'info' : 'success'" effect="plain">
              {{ currentAttempt.status === 'SUBMITTED' ? '已提交' : '作答中' }}
            </el-tag>
            <el-button @click="currentAttempt = null">返回列表</el-button>
          </div>
        </div>
        <el-alert
          v-if="currentAttempt.status === 'SUBMITTED'"
          title="本答卷已提交，不能再次修改。成绩由教师批改并确认发布后，可在“我的小测成绩”中查看。"
          type="info"
          :closable="false"
          show-icon
        />
        <el-alert
          v-else
          title="本页只展示题目快照，不包含正确答案、参考要点或分数；所有判分在服务端完成。"
          type="info"
          :closable="false"
          show-icon
          style="margin-bottom: 14px"
        />
      </section>

      <section v-if="currentAttempt.status === 'IN_PROGRESS'" class="exam-panel">
        <div
          v-for="(question, index) in currentAttempt.questions"
          :key="question.paperQuestionId"
          style="padding: 15px 0; border-bottom: 1px solid #edf1f5"
        >
          <div class="exam-panel__head" style="margin-bottom: 9px">
            <strong>{{ index + 1 }}. {{ question.stem }}</strong>
            <el-tag effect="plain">
              {{ question.questionType === 'CHOICE' ? `${question.choiceMode === 'SINGLE' ? '单选' : '多选'} · ${question.score} 分` : `简答 · ${question.score} 分` }}
            </el-tag>
          </div>
          <template v-if="question.questionType === 'CHOICE'">
            <el-radio-group
              v-if="question.choiceMode === 'SINGLE'"
              v-model="answers[question.paperQuestionId].selected[0]"
              style="display: grid; gap: 9px"
            >
              <el-radio
                v-for="option in question.options"
                :key="option.optionKey"
                :value="option.optionKey"
              >
                {{ option.optionKey }}. {{ option.optionText }}
              </el-radio>
            </el-radio-group>
            <el-checkbox-group
              v-else
              v-model="answers[question.paperQuestionId].selected"
              style="display: grid; gap: 9px"
            >
              <el-checkbox
                v-for="option in question.options"
                :key="option.optionKey"
                :value="option.optionKey"
              >
                {{ option.optionKey }}. {{ option.optionText }}
              </el-checkbox>
            </el-checkbox-group>
          </template>
          <el-input
            v-else
            v-model="answers[question.paperQuestionId].text"
            type="textarea"
            :rows="4"
            maxlength="5000"
            show-word-limit
            placeholder="请输入简答题答案；简答题不会自动评分，提交后等待教师批改。"
          />
        </div>
        <div style="display: flex; justify-content: flex-end; margin-top: 18px">
          <el-button type="primary" :icon="EditPen" :loading="submitting" @click="submitAnswers">
            提交答卷
          </el-button>
        </div>
      </section>

      <section v-if="currentAttempt.status === 'SUBMITTED'" class="exam-panel">
        <div class="exam-panel__head">
          <h2>提交回执</h2>
          <el-icon><Clock /></el-icon>
        </div>
        <p>提交时间：{{ formatDate(currentAttempt.submittedAt) }}</p>
        <el-alert
          title="交卷成功。选择题已由服务端自动评分，简答题等待教师批改；教师确认发布前不会显示成绩。"
          type="success"
          :closable="false"
          show-icon
        />
        <div style="margin-top: 15px">
          <router-link to="/student/grades">
            <el-button :icon="View">查看我的已发布成绩</el-button>
          </router-link>
        </div>
      </section>
    </template>
  </ExamShell>
</template>
