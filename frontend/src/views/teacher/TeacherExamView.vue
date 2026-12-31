<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, View } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listCoursesApi } from '@/api/course'
import {
  createExamApi,
  gradeShortAnswerApi,
  listExamAttemptsApi,
  listExamsApi,
  publishGradesApi,
  reviewAttemptApi,
  updateExamStatusApi,
} from '@/api/exam'
import type {
  AttemptReviewData,
  AttemptSummary,
  ExamData,
  ExamStatus,
  GradeStatus,
  ReviewAnswerData,
} from '@/types/exam'
import type { CourseSummary } from '@/types/course'
import { getErrorMessage } from '@/utils/request'
import { useRoleView, type RoleViewMode } from '@/config/roleView'

const props = defineProps<{ mode?: RoleViewMode }>()
const roleView = useRoleView(() => props.mode)

interface GradeDraft {
  score: number
  comment: string
  reason: string
  saving: boolean
}

const courses = ref<CourseSummary[]>([])
const coursesLoaded = ref(false)
const courseFilter = ref<number | undefined>(undefined)
const exams = ref<ExamData[]>([])
const loading = ref(false)
const error = ref('')
const statusFilter = ref<ExamStatus | ''>('')
const createVisible = ref(false)
const creating = ref(false)
const createForm = reactive({
  courseId: 1,
  paperId: 1,
  title: '',
  description: '',
  durationMinutes: 30 as number | null,
})
const selectedExam = ref<ExamData | null>(null)
const attempts = ref<AttemptSummary[]>([])
const attemptsLoading = ref(false)
const gradeFilter = ref<GradeStatus | ''>('')
const reviewVisible = ref(false)
const reviewLoading = ref(false)
const review = ref<AttemptReviewData | null>(null)
const gradeDrafts = reactive<Record<number, GradeDraft>>({})
const publishing = ref(false)

const pageTitle = computed(() => (roleView.value.isAdmin ? '测验与成绩' : '在线测验与批阅'))
const pageSubtitle = computed(() =>
  roleView.value.isAdmin
    ? '管理全部课程的小测验，查看已提交答卷，批改简答题并控制成绩发布。'
    : '管理所授课程的小测验，查看已提交答卷，批改简答题并控制成绩发布。',
)
const publishOwnerLabel = computed(() => (roleView.value.isAdmin ? '管理员' : '教师'))

function courseLabel(courseId: number): string {
  const course = courses.value.find(item => item.id === courseId)
  return course ? `${course.title}（${course.courseCode}）` : `课程 #${courseId}`
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

function gradeLabel(status: GradeStatus): string {
  return {
    PENDING_REVIEW: '待批改',
    PENDING_PUBLISH: '待发布',
    PUBLISHED: '已发布',
  }[status]
}

function gradeTag(status: GradeStatus): 'warning' | 'primary' | 'success' {
  return {
    PENDING_REVIEW: 'warning',
    PENDING_PUBLISH: 'primary',
    PUBLISHED: 'success',
  }[status] as 'warning' | 'primary' | 'success'
}

async function loadExams(): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    if (roleView.value.isAdmin && !coursesLoaded.value) {
      courses.value = (await listCoursesApi({ page: 1, size: 100 })).records
      coursesLoaded.value = true
    }
    exams.value = (
      await listExamsApi({
        courseId: roleView.value.isAdmin ? courseFilter.value : undefined,
        status: statusFilter.value || undefined,
        page: 1,
        size: 100,
      })
    ).records
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载测验列表')
  } finally {
    loading.value = false
  }
}

async function handleCourseFilterChange(): Promise<void> {
  selectedExam.value = null
  attempts.value = []
  await loadExams()
}

function openCreateDialog(): void {
  if (roleView.value.isAdmin && !courses.value.some(course => course.id === createForm.courseId)) {
    createForm.courseId = courses.value[0]?.id ?? 0
  }
  createVisible.value = true
}

async function createExam(): Promise<void> {
  if (!createForm.title.trim()) {
    ElMessage.warning('请填写测验标题')
    return
  }
  if (roleView.value.isAdmin && !courses.value.some(course => course.id === createForm.courseId)) {
    ElMessage.warning('请选择课程')
    return
  }
  creating.value = true
  try {
    const exam = await createExamApi({
      courseId: createForm.courseId,
      paperId: createForm.paperId,
      title: createForm.title,
      description: createForm.description || undefined,
      durationMinutes: createForm.durationMinutes,
    })
    ElMessage.success(`已创建测验草稿 #${exam.id}`)
    createVisible.value = false
    createForm.title = ''
    createForm.description = ''
    await loadExams()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '创建测验失败'))
  } finally {
    creating.value = false
  }
}

async function changeExamStatus(exam: ExamData, target: 'ACTIVE' | 'CLOSED'): Promise<void> {
  try {
    await ElMessageBox.confirm(
      target === 'ACTIVE'
        ? '发布后学员即可在开放时间参加测验；发布测验不代表发布成绩。'
        : '关闭后测验为终态，不能重新开放。',
      target === 'ACTIVE' ? '确认发布测验' : '确认关闭测验',
      { type: 'warning', confirmButtonText: '确认', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await updateExamStatusApi(exam.id, target)
    ElMessage.success(target === 'ACTIVE' ? '测验已发布' : '测验已关闭')
    await loadExams()
    if (selectedExam.value?.id === exam.id) {
      selectedExam.value = { ...selectedExam.value, status: target }
    }
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '状态更新失败'))
  }
}

async function selectExam(exam: ExamData): Promise<void> {
  selectedExam.value = exam
  await loadAttempts()
}

async function loadAttempts(): Promise<void> {
  if (!selectedExam.value) return
  attemptsLoading.value = true
  error.value = ''
  try {
    attempts.value = (
      await listExamAttemptsApi(selectedExam.value.id, {
        gradeStatus: gradeFilter.value || undefined,
        page: 1,
        size: 100,
      })
    ).records
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载答卷')
  } finally {
    attemptsLoading.value = false
  }
}

function initGradeDrafts(data: AttemptReviewData): void {
  for (const key of Object.keys(gradeDrafts)) delete gradeDrafts[Number(key)]
  for (const answer of data.answers) {
    if (answer.questionType === 'SHORT_ANSWER') {
      gradeDrafts[answer.answerId] = {
        score: answer.awardedScore ?? 0,
        comment: answer.teacherComment ?? '',
        reason: '',
        saving: false,
      }
    }
  }
}

async function openReview(attempt: AttemptSummary): Promise<void> {
  reviewVisible.value = true
  reviewLoading.value = true
  review.value = null
  try {
    review.value = await reviewAttemptApi(attempt.attemptId)
    initGradeDrafts(review.value)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '无法加载答卷批改详情'))
    reviewVisible.value = false
  } finally {
    reviewLoading.value = false
  }
}

async function saveShortAnswer(answer: ReviewAnswerData): Promise<void> {
  if (!review.value) return
  const draft = gradeDrafts[answer.answerId]
  if (draft.score < 0 || draft.score > answer.fullScore) {
    ElMessage.warning(`分数必须在 0 到 ${answer.fullScore} 之间`)
    return
  }
  if (answer.gradingStatus === 'MANUALLY_GRADED' && !draft.reason.trim()) {
    ElMessage.warning('修改已给分数时必须填写改分原因')
    return
  }
  draft.saving = true
  try {
    await gradeShortAnswerApi(review.value.attemptId, answer.answerId, {
      score: draft.score,
      comment: draft.comment || null,
      reason: draft.reason || null,
    })
    ElMessage.success('评分已保存；全部简答题批改后才进入待发布')
    review.value = await reviewAttemptApi(review.value.attemptId)
    initGradeDrafts(review.value)
    await loadAttempts()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '保存评分失败'))
  } finally {
    draft.saving = false
  }
}

async function publishAllPending(): Promise<void> {
  if (!selectedExam.value) return
  let reason = ''
  try {
    const result = await ElMessageBox.prompt(
      '将发布该测验下全部“待发布”成绩；学员发布后即可查询。可填写发布说明：',
      '确认发布成绩',
      {
        confirmButtonText: '确认发布',
        cancelButtonText: '取消',
        inputPlaceholder: '例如：已核对批改，确认发布',
      },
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
    if (review.value) {
      review.value = await reviewAttemptApi(review.value.attemptId)
      initGradeDrafts(review.value)
    }
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '发布成绩失败'))
  } finally {
    publishing.value = false
  }
}

onMounted(loadExams)
</script>

<template>
  <ExamShell
    :role-label="roleView.roleLabel"
    :title="pageTitle"
    :subtitle="pageSubtitle"
    :back-to="roleView.backTo"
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

    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>小测验列表</h2>
          <span class="exam-muted">支持 DRAFT → ACTIVE → CLOSED；CLOSED 为终态</span>
        </div>
        <div class="exam-actions">
          <el-select
            v-if="roleView.isAdmin"
            v-model="courseFilter"
            clearable
            filterable
            placeholder="全部课程"
            style="width: 220px"
            @change="handleCourseFilterChange"
          >
            <el-option
              v-for="course in courses"
              :key="course.id"
              :label="`${course.title}（${course.courseCode}）`"
              :value="course.id"
            />
          </el-select>
          <el-select v-model="statusFilter" clearable placeholder="全部状态" style="width: 130px" @change="loadExams">
            <el-option label="草稿" value="DRAFT" />
            <el-option label="可作答" value="ACTIVE" />
            <el-option label="已关闭" value="CLOSED" />
          </el-select>
          <el-button :icon="Refresh" :loading="loading" @click="loadExams">刷新</el-button>
          <el-button type="primary" :icon="Plus" @click="openCreateDialog">新建测验</el-button>
        </div>
      </div>
      <el-table v-loading="loading" :data="exams" highlight-current-row stripe @current-change="row => row && selectExam(row)">
        <el-table-column prop="id" label="ID" width="64" align="center" />
        <el-table-column prop="title" label="测验标题" min-width="190" />
        <el-table-column v-if="roleView.isAdmin" label="课程" min-width="180">
          <template #default="{ row }">{{ courseLabel(row.courseId) }}</template>
        </el-table-column>
        <el-table-column prop="courseId" label="课程 ID" width="86" align="center" />
        <el-table-column prop="paperId" label="试卷 ID" width="86" align="center" />
        <el-table-column label="状态" width="98" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 'ACTIVE' ? 'success' : row.status === 'DRAFT' ? 'info' : 'warning'" effect="plain">
              {{ row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="题量 / 满分" width="120" align="center">
          <template #default="{ row }">{{ row.questionCount }} 题 / {{ row.fullScore }}</template>
        </el-table-column>
        <el-table-column label="操作" width="175" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'DRAFT'" link type="primary" @click.stop="changeExamStatus(row, 'ACTIVE')">发布</el-button>
            <el-button v-if="row.status === 'ACTIVE'" link type="warning" @click.stop="changeExamStatus(row, 'CLOSED')">关闭</el-button>
            <el-button link :icon="View" @click.stop="selectExam(row)">答卷</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="exam-empty">暂无测验，请先创建测验草稿。</div></template>
      </el-table>
    </section>

    <section v-if="selectedExam" class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>{{ selectedExam.title }} · 已提交答卷</h2>
          <span class="exam-muted">测验 #{{ selectedExam.id }}；批改完成后先处于“待发布”，需{{ publishOwnerLabel }}确认发布</span>
        </div>
        <div class="exam-actions">
          <el-select v-model="gradeFilter" clearable placeholder="全部成绩状态" style="width: 155px" @change="loadAttempts">
            <el-option label="待批改" value="PENDING_REVIEW" />
            <el-option label="待发布" value="PENDING_PUBLISH" />
            <el-option label="已发布" value="PUBLISHED" />
          </el-select>
          <el-button type="primary" :loading="publishing" @click="publishAllPending">发布全部待发布成绩</el-button>
        </div>
      </div>
      <el-table v-loading="attemptsLoading" :data="attempts" stripe>
        <el-table-column prop="attemptId" label="答卷 ID" width="86" align="center" />
        <el-table-column prop="studentUsername" label="学号/用户名" min-width="110" />
        <el-table-column prop="studentDisplayName" label="姓名" min-width="100" />
        <el-table-column label="提交时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.submittedAt) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="gradeTag(row.gradeStatus)" effect="plain">{{ gradeLabel(row.gradeStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="objectiveScore" label="客观分" width="88" align="center" />
        <el-table-column label="主观分" width="88" align="center">
          <template #default="{ row }">{{ row.subjectiveScore ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="总分" width="88" align="center">
          <template #default="{ row }"><strong>{{ row.totalScore ?? '—' }}</strong></template>
        </el-table-column>
        <el-table-column label="操作" width="104" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="View" @click="openReview(row)">批改/查看</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="exam-empty">该测验暂无符合筛选条件的已提交答卷。</div></template>
      </el-table>
    </section>

    <el-dialog v-model="createVisible" title="新建在线小测验草稿" width="520px">
      <el-form label-width="104px">
        <el-form-item v-if="roleView.isAdmin" label="课程" required>
          <el-select v-model="createForm.courseId" filterable placeholder="请选择课程" style="width: 100%">
            <el-option
              v-for="course in courses"
              :key="course.id"
              :label="`${course.title}（${course.courseCode}）`"
              :value="course.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-else label="课程 ID" required>
          <el-input-number v-model="createForm.courseId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="已固化试卷 ID" required>
          <el-input-number v-model="createForm.paperId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="测验标题" required>
          <el-input v-model="createForm.title" maxlength="200" placeholder="例如：范围与进度小测" />
        </el-form-item>
        <el-form-item label="测验说明">
          <el-input v-model="createForm.description" type="textarea" :rows="3" maxlength="1000" />
        </el-form-item>
        <el-form-item label="限时（分钟）">
          <el-input-number v-model="createForm.durationMinutes" :min="1" :max="600" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createExam">创建草稿</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="reviewVisible" size="72%" :title="review ? `${review.examTitle} · ${review.studentDisplayName} 的答卷` : '答卷批改'">
      <div v-loading="reviewLoading">
        <template v-if="review">
          <div class="exam-summary-grid">
            <div class="exam-summary-card"><small>成绩状态</small><strong>{{ gradeLabel(review.gradeStatus) }}</strong></div>
            <div class="exam-summary-card"><small>客观分</small><strong>{{ review.objectiveScore }}</strong></div>
            <div class="exam-summary-card"><small>主观分</small><strong>{{ review.subjectiveScore ?? '—' }}</strong></div>
            <div class="exam-summary-card"><small>总分 / 满分</small><strong>{{ review.totalScore ?? '—' }} / {{ review.fullScore }}</strong></div>
          </div>
          <el-alert
            v-if="review.gradeStatus === 'PUBLISHED'"
            title="成绩已发布，不能继续改分。"
            type="success"
            :closable="false"
            show-icon
            style="margin-bottom: 14px"
          />
          <article
            v-for="(answer, index) in review.answers"
            :key="answer.answerId"
            class="exam-panel"
            style="padding: 16px"
          >
            <div class="exam-panel__head" style="margin-bottom: 8px">
              <strong>{{ index + 1 }}. {{ answer.stem }}</strong>
              <el-tag effect="plain">
                {{ answer.questionType === 'CHOICE' ? '选择题 · 自动评分' : '简答题 · 人工批改' }} · {{ answer.fullScore }} 分
              </el-tag>
            </div>
            <template v-if="answer.questionType === 'CHOICE'">
              <p class="exam-muted">
                正确答案：
                {{ answer.options.filter(o => o.isCorrect).map(o => `${o.optionKey}. ${o.optionText}`).join('；') }}
              </p>
              <p>
                学员选择：
                {{ answer.selectedOptionKeys?.length ? answer.selectedOptionKeys.join('、') : '未作答' }}
                <el-tag :type="answer.isCorrect ? 'success' : 'danger'" effect="plain" style="margin-left: 8px">
                  {{ answer.isCorrect ? '全对' : '错误' }}
                </el-tag>
              </p>
              <p class="exam-muted">得分：{{ answer.awardedScore ?? 0 }}</p>
            </template>
            <template v-else>
              <p class="exam-muted">参考要点：{{ answer.referenceAnswer || '未提供' }}</p>
              <p style="white-space: pre-wrap">学员答案：{{ answer.answerText || '（未作答）' }}</p>
              <p class="exam-muted">
                当前状态：{{ answer.gradingStatus === 'MANUALLY_GRADED' ? `已批改，得分 ${answer.awardedScore}` : '待批改' }}
              </p>
              <div v-if="review.gradeStatus !== 'PUBLISHED'" class="exam-toolbar" style="align-items: flex-end">
                <el-form-item label="分数" label-position="top" style="margin: 0; width: 120px">
                  <el-input-number v-model="gradeDrafts[answer.answerId].score" :min="0" :max="answer.fullScore" :step="0.5" />
                </el-form-item>
                <el-form-item label="评语" label-position="top" style="margin: 0; flex: 1; min-width: 180px">
                  <el-input v-model="gradeDrafts[answer.answerId].comment" maxlength="1000" placeholder="可选" />
                </el-form-item>
                <el-form-item
                  v-if="answer.gradingStatus === 'MANUALLY_GRADED'"
                  label="改分原因"
                  label-position="top"
                  style="margin: 0; flex: 1; min-width: 180px"
                >
                  <el-input v-model="gradeDrafts[answer.answerId].reason" maxlength="500" placeholder="改分时必填" />
                </el-form-item>
                <el-button type="primary" :loading="gradeDrafts[answer.answerId].saving" @click="saveShortAnswer(answer)">保存评分</el-button>
              </div>
            </template>
          </article>
        </template>
      </div>
    </el-drawer>
  </ExamShell>
</template>
