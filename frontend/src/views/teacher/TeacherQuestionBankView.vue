<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Delete,
  EditPen,
  Memo,
  Plus,
  Refresh,
  Search,
  Upload,
  View,
} from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listCoursesApi } from '@/api/course'
import {
  archiveQuestionApi,
  assemblePaperApi,
  createQuestionApi,
  getPaperApi,
  importQuestionsApi,
  listQuestionsApi,
  updateQuestionApi,
} from '@/api/question'
import type { CourseSummary } from '@/types/course'
import type {
  ChoiceMode,
  PaperData,
  PaperRatioRuleInput,
  QuestionCreatePayload,
  QuestionData,
  QuestionImportResult,
  QuestionType,
} from '@/types/question'
import { getErrorMessage } from '@/utils/request'
import { useRoleView, type RoleViewMode } from '@/config/roleView'

const props = defineProps<{ mode?: RoleViewMode }>()
const roleView = useRoleView(() => props.mode)

interface EditableOption {
  optionKey: string
  optionText: string
  isCorrect: boolean
}

const courses = ref<CourseSummary[]>([])
const coursesLoading = ref(false)
const selectedCourseId = ref<number | undefined>(undefined)
const error = ref('')
const activeTab = ref<'bank' | 'assemble'>('bank')

const pageSubtitle = computed(() =>
  roleView.value.isAdmin
    ? '管理全部课程的选择题与简答题、按模板批量导入，并在题量与分值比例约束下组卷、固化快照。'
    : '维护选择题与简答题、按模板批量导入，并在题量与分值比例约束下组卷、固化快照。',
)
const courseScopeHint = computed(() =>
  roleView.value.isAdmin
    ? '题库与比例组卷均以课程为边界；管理员可管理全部课程。'
    : '题库与比例组卷均以课程为边界；只显示当前教师可管理的课程。',
)
const emptyCourseTitle = computed(() =>
  roleView.value.isAdmin
    ? '还没有课程。请先到“全部课程”新建课程，再维护题库与组卷。'
    : '还没有可管理的课程。请先到“课程与教学团队”新建课程，或由管理员将当前教师加入教学团队。',
)
const referencePlaceholder = computed(() =>
  roleView.value.isAdmin ? '仅供人工批改参考，不参与自动评分' : '仅供教师人工批改参考，不参与自动评分',
)

const questions = ref<QuestionData[]>([])
const questionsLoading = ref(false)
const questionTypeFilter = ref<QuestionType | ''>('')
const keyword = ref('')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)

const questionVisible = ref(false)
const editingQuestionId = ref<number | null>(null)
const savingQuestion = ref(false)
const questionForm = reactive({
  questionType: 'CHOICE' as QuestionType,
  choiceMode: 'SINGLE' as ChoiceMode,
  stem: '',
  referenceAnswer: '',
  defaultScore: 2,
  analysis: '',
  options: [] as EditableOption[],
})

const importVisible = ref(false)
const importing = ref(false)
const importFile = ref<File | null>(null)
const importResult = ref<QuestionImportResult | null>(null)
const importInput = ref<HTMLInputElement | null>(null)

const paperForm = reactive({
  title: '',
  description: '',
  totalQuestionCount: 3,
  totalScore: 30,
  useCountRatio: true,
  useScoreRatio: true,
  countChoicePercent: 60,
  countShortPercent: 40,
  scoreChoicePercent: 60,
  scoreShortPercent: 40,
})
const assembling = ref(false)
const paper = ref<PaperData | null>(null)
const paperLookupId = ref('')
const paperLoading = ref(false)

const selectedCourse = computed(
  () => courses.value.find((course) => course.id === selectedCourseId.value) ?? null,
)

const questionTypeLabels: Record<QuestionType, string> = {
  CHOICE: '选择题',
  SHORT_ANSWER: '简答题',
}
const choiceModeLabels: Record<ChoiceMode, string> = {
  SINGLE: '单选',
  MULTIPLE: '多选',
}
const importStatusLabels: Record<QuestionImportResult['status'], string> = {
  COMPLETED: '全部成功',
  PARTIAL: '部分成功',
  FAILED: '全部失败',
}

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

function formatPercent(value: number): string {
  return `${(value * 100).toFixed(2)}%`
}

function correctOptionCount(options: Array<{ isCorrect: boolean }>): number {
  return options.filter((option) => option.isCorrect).length
}

function questionTypeLabel(type: string): string {
  return questionTypeLabels[type as QuestionType] ?? type
}

function choiceModeLabel(mode: string | null): string {
  return mode ? choiceModeLabels[mode as ChoiceMode] ?? mode : '主观题'
}

function nextOptionKey(): string {
  const used = new Set(questionForm.options.map((option) => option.optionKey.toUpperCase()))
  for (let index = 0; index < 26; index += 1) {
    const key = String.fromCharCode(65 + index)
    if (!used.has(key)) return key
  }
  return ''
}

function defaultOptions(count = 4): EditableOption[] {
  return Array.from({ length: count }, (_, index) => ({
    optionKey: String.fromCharCode(65 + index),
    optionText: '',
    isCorrect: index === 0,
  }))
}

function resetQuestionForm(): void {
  questionForm.questionType = 'CHOICE'
  questionForm.choiceMode = 'SINGLE'
  questionForm.stem = ''
  questionForm.referenceAnswer = ''
  questionForm.defaultScore = 2
  questionForm.analysis = ''
  questionForm.options = defaultOptions()
}

async function loadCourses(): Promise<void> {
  coursesLoading.value = true
  error.value = ''
  try {
    const data = await listCoursesApi({ page: 1, size: 100 })
    courses.value = data.records
    if (!data.records.some((course) => course.id === selectedCourseId.value)) {
      selectedCourseId.value = data.records[0]?.id
    }
    if (selectedCourseId.value == null) {
      questions.value = []
      total.value = 0
      paper.value = null
    } else {
      await loadQuestions()
    }
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载可管理的课程')
  } finally {
    coursesLoading.value = false
  }
}

async function handleCourseChange(): Promise<void> {
  page.value = 1
  keyword.value = ''
  questionTypeFilter.value = ''
  paper.value = null
  paperLookupId.value = ''
  await loadQuestions()
}

async function loadQuestions(): Promise<void> {
  if (selectedCourseId.value == null) {
    questions.value = []
    total.value = 0
    return
  }
  questionsLoading.value = true
  error.value = ''
  try {
    const data = await listQuestionsApi({
      courseId: selectedCourseId.value,
      questionType: questionTypeFilter.value || undefined,
      keyword: keyword.value.trim() || undefined,
      page: page.value,
      size: pageSize.value,
    })
    questions.value = data.records
    total.value = data.total
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载题库')
  } finally {
    questionsLoading.value = false
  }
}

function searchQuestions(): void {
  page.value = 1
  void loadQuestions()
}

function handlePageChange(value: number): void {
  page.value = value
  void loadQuestions()
}

function handlePageSizeChange(value: number): void {
  pageSize.value = value
  page.value = 1
  void loadQuestions()
}

function openCreateQuestion(): void {
  if (selectedCourseId.value == null) {
    ElMessage.warning('请先选择课程')
    return
  }
  editingQuestionId.value = null
  resetQuestionForm()
  questionVisible.value = true
}

function openEditQuestion(question: QuestionData): void {
  editingQuestionId.value = question.id
  questionForm.questionType = question.questionType
  questionForm.choiceMode = question.choiceMode ?? 'SINGLE'
  questionForm.stem = question.stem
  questionForm.referenceAnswer = question.referenceAnswer ?? ''
  questionForm.defaultScore = question.defaultScore
  questionForm.analysis = question.analysis ?? ''
  questionForm.options = [...question.options]
    .sort((left, right) => left.sortOrder - right.sortOrder)
    .map((option) => ({
      optionKey: option.optionKey,
      optionText: option.optionText,
      isCorrect: option.isCorrect,
    }))
  if (question.questionType === 'CHOICE' && questionForm.options.length === 0) {
    questionForm.options = defaultOptions()
  }
  questionVisible.value = true
}

function onQuestionTypeChange(): void {
  if (questionForm.questionType === 'CHOICE') {
    questionForm.referenceAnswer = ''
    if (questionForm.options.length < 2) questionForm.options = defaultOptions()
  } else {
    questionForm.choiceMode = 'SINGLE'
    questionForm.options = []
  }
}

function onChoiceModeChange(): void {
  const correctIndexes = questionForm.options
    .map((option, index) => (option.isCorrect ? index : -1))
    .filter((index) => index >= 0)
  if (questionForm.choiceMode === 'SINGLE') {
    const keep = correctIndexes[0] ?? 0
    questionForm.options.forEach((option, index) => {
      option.isCorrect = index === keep
    })
  } else if (correctIndexes.length === 0) {
    questionForm.options[0].isCorrect = true
  }
}

function onCorrectChange(index: number): void {
  if (questionForm.choiceMode !== 'SINGLE') return
  questionForm.options.forEach((option, optionIndex) => {
    if (optionIndex !== index) option.isCorrect = false
  })
  if (!questionForm.options[index].isCorrect) {
    questionForm.options[index].isCorrect = true
  }
}

function addOption(): void {
  if (questionForm.options.length >= 8) {
    ElMessage.warning('选择题最多 8 个选项')
    return
  }
  const key = nextOptionKey()
  if (!key) {
    ElMessage.warning('没有可用的选项标识')
    return
  }
  questionForm.options.push({ optionKey: key, optionText: '', isCorrect: false })
}

function removeOption(index: number): void {
  if (questionForm.options.length <= 2) {
    ElMessage.warning('选择题至少保留 2 个选项')
    return
  }
  questionForm.options.splice(index, 1)
  if (
    questionForm.choiceMode === 'SINGLE'
    && !questionForm.options.some((option) => option.isCorrect)
  ) {
    questionForm.options[0].isCorrect = true
  }
}

function hasAtMostTwoDecimals(value: number): boolean {
  return Number.isFinite(value) && Math.abs(value * 100 - Math.round(value * 100)) < 0.000001
}

function validateQuestion(): string | null {
  if (!questionForm.stem.trim()) return '题干不能为空'
  const score = Number(questionForm.defaultScore)
  if (!Number.isFinite(score) || score <= 0 || score > 999999.99 || !hasAtMostTwoDecimals(score)) {
    return '默认分值必须大于 0、不超过 999999.99 且最多两位小数'
  }
  if (questionForm.questionType === 'CHOICE') {
    if (questionForm.options.length < 2 || questionForm.options.length > 8) {
      return '选择题必须有 2–8 个选项'
    }
    const keys = new Set<string>()
    for (const option of questionForm.options) {
      const key = option.optionKey.trim().toUpperCase()
      if (!/^[A-Z][A-Z0-9]{0,7}$/.test(key)) {
        return '选项标识须以大写字母开头，只含大写字母或数字，长度 1–8'
      }
      if (keys.has(key)) return '选项标识在题内不能重复'
      keys.add(key)
      if (!option.optionText.trim()) return '选项文本不能为空'
    }
    const correctCount = questionForm.options.filter((option) => option.isCorrect).length
    if (questionForm.choiceMode === 'SINGLE' && correctCount !== 1) {
      return '单选题必须且只能有一个正确选项'
    }
    if (
      questionForm.choiceMode === 'MULTIPLE'
      && (correctCount < 1 || correctCount === questionForm.options.length)
    ) {
      return '多选题至少一个正确选项，且不能全部选项都正确'
    }
  }
  return null
}

function buildQuestionPayload(): QuestionCreatePayload {
  const isChoice = questionForm.questionType === 'CHOICE'
  return {
    courseId: selectedCourseId.value as number,
    questionType: questionForm.questionType,
    choiceMode: isChoice ? questionForm.choiceMode : null,
    stem: questionForm.stem.trim(),
    referenceAnswer: isChoice ? null : questionForm.referenceAnswer.trim() || null,
    defaultScore: Number(questionForm.defaultScore),
    analysis: questionForm.analysis.trim() || null,
    options: isChoice
      ? questionForm.options.map((option, index) => ({
          optionKey: option.optionKey.trim().toUpperCase(),
          optionText: option.optionText.trim(),
          isCorrect: option.isCorrect,
          sortOrder: index,
        }))
      : null,
  }
}

async function saveQuestion(): Promise<void> {
  if (selectedCourseId.value == null) return
  const validationError = validateQuestion()
  if (validationError) {
    ElMessage.warning(validationError)
    return
  }
  savingQuestion.value = true
  try {
    const payload = buildQuestionPayload()
    if (editingQuestionId.value == null) {
      const created = await createQuestionApi(payload)
      ElMessage.success(`已新增题目 #${created.id}`)
    } else {
      const updatePayload = {
        questionType: payload.questionType,
        choiceMode: payload.choiceMode,
        stem: payload.stem,
        referenceAnswer: payload.referenceAnswer,
        defaultScore: payload.defaultScore,
        analysis: payload.analysis,
        options: payload.options,
      }
      await updateQuestionApi(editingQuestionId.value, updatePayload)
      ElMessage.success('题目已更新，已固化试卷不受影响')
    }
    questionVisible.value = false
    await loadQuestions()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '保存题目失败'))
  } finally {
    savingQuestion.value = false
  }
}

async function archiveQuestion(question: QuestionData): Promise<void> {
  try {
    await ElMessageBox.confirm(
      '归档后该题不再出现在题库与后续组卷中；已固化试卷和历史成绩不受影响。',
      '确认归档题目',
      { type: 'warning', confirmButtonText: '归档', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await archiveQuestionApi(question.id)
    ElMessage.success('题目已归档')
    await loadQuestions()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '归档题目失败'))
  }
}

function openImportDialog(): void {
  if (selectedCourseId.value == null) {
    ElMessage.warning('请先选择课程')
    return
  }
  importFile.value = null
  importResult.value = null
  importVisible.value = true
  void nextTick(() => {
    if (importInput.value) importInput.value.value = ''
  })
}

function chooseImportFile(): void {
  importInput.value?.click()
}

function onImportFileChange(event: Event): void {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0] ?? null
  if (!file) return
  if (!file.name.toLowerCase().endsWith('.xlsx')) {
    ElMessage.warning('只支持 .xlsx 题库模板')
    importFile.value = null
    target.value = ''
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.warning('题库模板不能超过 5 MB')
    importFile.value = null
    target.value = ''
    return
  }
  importFile.value = file
  importResult.value = null
}

async function submitImport(): Promise<void> {
  if (selectedCourseId.value == null) return
  if (!importFile.value) {
    ElMessage.warning('请选择 .xlsx 文件')
    return
  }
  importing.value = true
  try {
    importResult.value = await importQuestionsApi(selectedCourseId.value, importFile.value)
    const result = importResult.value
    if (result.status === 'COMPLETED') {
      ElMessage.success(`导入完成：${result.successRows} 行全部成功`)
    } else if (result.status === 'PARTIAL') {
      ElMessage.warning(`部分成功：成功 ${result.successRows} 行，失败 ${result.failedRows} 行`)
    } else {
      ElMessage.error(`导入失败：${result.failedRows} 行均未入库，请查看错误明细`)
    }
    page.value = 1
    await loadQuestions()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '导入题库失败'))
  } finally {
    importing.value = false
  }
}

function validatePercentPair(choice: number, short: number, label: string): string | null {
  const choiceRatio = Number((choice / 100).toFixed(4))
  const shortRatio = Number((short / 100).toFixed(4))
  if (
    !Number.isFinite(choiceRatio)
    || !Number.isFinite(shortRatio)
    || choiceRatio <= 0
    || shortRatio <= 0
    || choiceRatio > 1
    || shortRatio > 1
  ) {
    return `${label}的比例必须大于 0，并按百分比填写`
  }
  if (Math.abs(choice + short - 100) > 0.000001) {
    return `${label}的两种题型比例之和必须等于 100%`
  }
  if (Math.abs(choiceRatio + shortRatio - 1) > 0.000001) {
    // 四位小数舍入后仍应尽量保持总和为 1；超差时让教师微调百分比。
    return `${label}的比例按四位小数舍入后之和不为 100%，请调整百分比`
  }
  return null
}

function buildRatioRules(): { rules: PaperRatioRuleInput[]; error: string | null } {
  const rules: PaperRatioRuleInput[] = []
  if (paperForm.useCountRatio) {
    const message = validatePercentPair(
      Number(paperForm.countChoicePercent),
      Number(paperForm.countShortPercent),
      '题量',
    )
    if (message) return { rules, error: message }
    rules.push(
      {
        metric: 'QUESTION_COUNT',
        questionType: 'CHOICE',
        targetRatio: Number((Number(paperForm.countChoicePercent) / 100).toFixed(4)),
      },
      {
        metric: 'QUESTION_COUNT',
        questionType: 'SHORT_ANSWER',
        targetRatio: Number((Number(paperForm.countShortPercent) / 100).toFixed(4)),
      },
    )
  }
  if (paperForm.useScoreRatio) {
    const message = validatePercentPair(
      Number(paperForm.scoreChoicePercent),
      Number(paperForm.scoreShortPercent),
      '分值',
    )
    if (message) return { rules, error: message }
    rules.push(
      {
        metric: 'SCORE',
        questionType: 'CHOICE',
        targetRatio: Number((Number(paperForm.scoreChoicePercent) / 100).toFixed(4)),
      },
      {
        metric: 'SCORE',
        questionType: 'SHORT_ANSWER',
        targetRatio: Number((Number(paperForm.scoreShortPercent) / 100).toFixed(4)),
      },
    )
  }
  if (rules.length === 0) {
    return { rules, error: '至少启用题量比例或分值比例中的一种' }
  }
  return { rules, error: null }
}

async function submitPaper(): Promise<void> {
  if (selectedCourseId.value == null) {
    ElMessage.warning('请先选择课程')
    return
  }
  if (!paperForm.title.trim()) {
    ElMessage.warning('请填写试卷标题')
    return
  }
  const count = Number(paperForm.totalQuestionCount)
  const score = Number(paperForm.totalScore)
  if (!Number.isInteger(count) || count < 1 || count > 200) {
    ElMessage.warning('总题量必须是 1–200 的整数')
    return
  }
  if (!Number.isFinite(score) || score <= 0 || score > 999999.99 || !hasAtMostTwoDecimals(score)) {
    ElMessage.warning('总分必须大于 0、不超过 999999.99 且最多两位小数')
    return
  }
  const built = buildRatioRules()
  if (built.error) {
    ElMessage.warning(built.error)
    return
  }
  assembling.value = true
  try {
    paper.value = await assemblePaperApi({
      courseId: selectedCourseId.value,
      title: paperForm.title.trim(),
      description: paperForm.description.trim() || null,
      totalQuestionCount: count,
      totalScore: score,
      ratioRules: built.rules,
    })
    ElMessage.success(`组卷成功：试卷 #${paper.value.id}，已固化题目快照`)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '组卷失败；未创建残缺试卷'))
  } finally {
    assembling.value = false
  }
}

async function loadPaperById(): Promise<void> {
  const id = Number(paperLookupId.value.trim())
  if (!Number.isInteger(id) || id < 1) {
    ElMessage.warning('请输入正确的试卷编号')
    return
  }
  paperLoading.value = true
  try {
    paper.value = await getPaperApi(id)
    ElMessage.success(`已加载试卷 #${id}`)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '无法加载试卷'))
  } finally {
    paperLoading.value = false
  }
}

onMounted(() => {
  void loadCourses()
})
</script>

<template>
  <ExamShell
    :role-label="roleView.roleLabel"
    title="题库与组卷"
    :subtitle="pageSubtitle"
    :back-to="roleView.backTo"
    eyebrow="SPM · 题库与组卷"
    :icon="Memo"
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
      <div class="bank-head">
        <div>
          <h2>选择课程</h2>
          <span class="exam-muted">{{ courseScopeHint }}</span>
        </div>
        <div class="exam-actions">
          <el-select
            v-model="selectedCourseId"
            :loading="coursesLoading"
            filterable
            placeholder="请选择课程"
            style="width: 320px"
            @change="handleCourseChange"
          >
            <el-option
              v-for="course in courses"
              :key="course.id"
              :value="course.id"
              :label="`${course.title}（${course.courseCode}）`"
            />
          </el-select>
          <el-button :icon="Refresh" :loading="coursesLoading" @click="loadCourses">刷新</el-button>
        </div>
      </div>
      <el-alert
        v-if="!coursesLoading && courses.length === 0"
        type="info"
        :closable="false"
        show-icon
        :title="emptyCourseTitle"
      />
      <div v-else-if="selectedCourse" class="bank-summary">
        <div>
          <small>当前课程</small>
          <strong>{{ selectedCourse.title }}</strong>
        </div>
        <div>
          <small>课程编码</small>
          <strong><code>{{ selectedCourse.courseCode }}</code></strong>
        </div>
        <div>
          <small>课程状态</small>
          <strong>{{ selectedCourse.status }}</strong>
        </div>
        <div>
          <small>当前题库题数</small>
          <strong>{{ total }}</strong>
        </div>
      </div>
    </section>

    <section class="exam-panel">
      <el-tabs v-model="activeTab">
        <el-tab-pane label="题库管理" name="bank">
          <div class="exam-toolbar">
            <el-input
              v-model="keyword"
              clearable
              placeholder="按题干关键字查询"
              style="width: 250px"
              @keyup.enter="searchQuestions"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-select v-model="questionTypeFilter" clearable placeholder="全部题型" style="width: 140px" @change="searchQuestions">
              <el-option label="选择题" value="CHOICE" />
              <el-option label="简答题" value="SHORT_ANSWER" />
            </el-select>
            <el-button :icon="Search" @click="searchQuestions">查询</el-button>
            <el-button :icon="Refresh" :loading="questionsLoading" @click="loadQuestions">刷新</el-button>
            <div class="toolbar-spacer" />
            <el-button :icon="Upload" @click="openImportDialog">批量导入</el-button>
            <el-button type="primary" :icon="Plus" :disabled="selectedCourseId == null" @click="openCreateQuestion">
              新增题目
            </el-button>
          </div>
          <el-table v-loading="questionsLoading" :data="questions" stripe>
            <el-table-column prop="id" label="题目编号" width="92" align="center" />
            <el-table-column label="题型" width="108" align="center">
              <template #default="{ row }">
                <el-tag :type="row.questionType === 'CHOICE' ? 'primary' : 'warning'" effect="plain">
                  {{ questionTypeLabel(row.questionType) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="题干" min-width="300">
              <template #default="{ row }">
                <div class="question-stem">{{ row.stem }}</div>
                <small v-if="row.choiceMode" class="question-sub">{{ choiceModeLabel(row.choiceMode) }}</small>
              </template>
            </el-table-column>
            <el-table-column label="默认分值" width="100" align="center">
              <template #default="{ row }">{{ row.defaultScore }}</template>
            </el-table-column>
            <el-table-column label="选项/参考" width="150" align="center">
              <template #default="{ row }">
                <template v-if="row.questionType === 'CHOICE'">
                  {{ row.options.length }} 项 · {{ correctOptionCount(row.options) }} 正确
                </template>
                <span v-else>人工批改</span>
              </template>
            </el-table-column>
            <el-table-column label="更新时间" min-width="170">
              <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="140" align="center" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" :icon="EditPen" @click="openEditQuestion(row)">编辑</el-button>
                <el-button link type="danger" size="small" :icon="Delete" @click="archiveQuestion(row)">归档</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <div class="exam-empty">当前课程还没有可用题目。可手工新增，或使用 .xlsx 模板批量导入。</div>
            </template>
          </el-table>
          <div class="bank-pagination">
            <span class="exam-muted">共 {{ total }} 题</span>
            <el-pagination
              :current-page="page"
              :page-size="pageSize"
              :page-sizes="[10, 20, 50]"
              :total="total"
              layout="sizes, prev, pager, next"
              background
              @current-change="handlePageChange"
              @size-change="handlePageSizeChange"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="比例组卷" name="assemble">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="组卷会从当前课程的启用题库中按题量、总分与比例约束自动选卷；无解时不会创建残缺试卷。"
            style="margin-bottom: 16px"
          />
          <el-form label-position="top" class="paper-form">
            <div class="paper-form__row">
              <el-form-item label="试卷标题" required class="paper-form__grow">
                <el-input v-model="paperForm.title" maxlength="200" show-word-limit placeholder="例如：软件项目管理基础小测" />
              </el-form-item>
              <el-form-item label="目标题量" required>
                <el-input-number v-model="paperForm.totalQuestionCount" :min="1" :max="200" :precision="0" />
              </el-form-item>
              <el-form-item label="目标总分" required>
                <el-input-number v-model="paperForm.totalScore" :min="0.01" :max="999999.99" :precision="2" :step="1" />
              </el-form-item>
            </div>
            <el-form-item label="试卷说明">
              <el-input v-model="paperForm.description" type="textarea" :rows="2" placeholder="可空" />
            </el-form-item>
            <div class="ratio-grid">
              <div class="ratio-card">
                <div class="ratio-card__head">
                  <div>
                    <strong>题量比例（QUESTION_COUNT）</strong>
                    <span>选择题与简答题各占总题量的百分比</span>
                  </div>
                  <el-switch v-model="paperForm.useCountRatio" active-text="启用" />
                </div>
                <div class="ratio-inputs">
                  <label>
                    <span>选择题</span>
                    <el-input-number v-model="paperForm.countChoicePercent" :disabled="!paperForm.useCountRatio" :min="0.01" :max="100" :precision="2" />
                    <em>%</em>
                  </label>
                  <label>
                    <span>简答题</span>
                    <el-input-number v-model="paperForm.countShortPercent" :disabled="!paperForm.useCountRatio" :min="0.01" :max="100" :precision="2" />
                    <em>%</em>
                  </label>
                </div>
                <p>当前两项之和：{{ (Number(paperForm.countChoicePercent) + Number(paperForm.countShortPercent)).toFixed(2) }}%</p>
              </div>
              <div class="ratio-card">
                <div class="ratio-card__head">
                  <div>
                    <strong>分值比例（SCORE）</strong>
                    <span>选择题与简答题各占总分的百分比</span>
                  </div>
                  <el-switch v-model="paperForm.useScoreRatio" active-text="启用" />
                </div>
                <div class="ratio-inputs">
                  <label>
                    <span>选择题</span>
                    <el-input-number v-model="paperForm.scoreChoicePercent" :disabled="!paperForm.useScoreRatio" :min="0.01" :max="100" :precision="2" />
                    <em>%</em>
                  </label>
                  <label>
                    <span>简答题</span>
                    <el-input-number v-model="paperForm.scoreShortPercent" :disabled="!paperForm.useScoreRatio" :min="0.01" :max="100" :precision="2" />
                    <em>%</em>
                  </label>
                </div>
                <p>当前两项之和：{{ (Number(paperForm.scoreChoicePercent) + Number(paperForm.scoreShortPercent)).toFixed(2) }}%</p>
              </div>
            </div>
            <div class="paper-form__actions">
              <el-button type="primary" :icon="Memo" :loading="assembling" :disabled="selectedCourseId == null" @click="submitPaper">
                按比例组卷并固化快照
              </el-button>
              <span class="exam-muted">同一口径下两种题型比例之和须为 100%；同时启用两种口径时须同时满足。</span>
            </div>
          </el-form>

          <div class="paper-lookup">
            <span>查看已有试卷：</span>
            <el-input v-model="paperLookupId" placeholder="输入试卷编号，例如 1" clearable style="width: 190px" @keyup.enter="loadPaperById" />
            <el-button :icon="View" :loading="paperLoading" @click="loadPaperById">查看试卷</el-button>
          </div>
        </el-tab-pane>
      </el-tabs>
    </section>

    <section v-if="paper" class="exam-panel paper-result">
      <div class="exam-panel__head">
        <div>
          <h2>试卷 #{{ paper.id }} · {{ paper.title }}</h2>
          <span class="exam-muted">
            状态 {{ paper.status }} · 共 {{ paper.questionCount }} 题 · 总分 {{ paper.totalScore }} · 创建于 {{ formatDate(paper.createdAt) }}
          </span>
        </div>
        <router-link :to="{ name: roleView.examRouteName }">
          <el-button type="primary" plain>前往创建测验</el-button>
        </router-link>
      </div>
      <h3 class="paper-section-title">比例复算</h3>
      <el-table :data="paper.ratioRules" size="small" stripe>
        <el-table-column label="口径" width="170">
          <template #default="{ row }">{{ row.metric === 'QUESTION_COUNT' ? '题量比例' : '分值比例' }}</template>
        </el-table-column>
        <el-table-column label="题型" width="120">
          <template #default="{ row }">{{ questionTypeLabel(row.questionType) }}</template>
        </el-table-column>
        <el-table-column label="目标比例" width="130">
          <template #default="{ row }">{{ formatPercent(row.targetRatio) }}</template>
        </el-table-column>
        <el-table-column label="实际比例" width="130">
          <template #default="{ row }">{{ formatPercent(row.actualRatio) }}</template>
        </el-table-column>
        <el-table-column label="满足约束" min-width="120">
          <template #default="{ row }">
            <el-tag :type="row.satisfied ? 'success' : 'danger'" effect="plain">
              {{ row.satisfied ? '满足' : '不满足' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <h3 class="paper-section-title">固化题目快照（{{ paper.questions.length }}）</h3>
      <el-collapse>
        <el-collapse-item v-for="item in paper.questions" :key="item.id" :name="item.id">
          <template #title>
            <span class="paper-question-title">
              <b>{{ item.sortOrder + 1 }}.</b>
              <el-tag size="small" effect="plain">{{ questionTypeLabel(item.questionType) }}{{ item.choiceMode ? ` · ${choiceModeLabel(item.choiceMode)}` : '' }}</el-tag>
              <span>{{ item.stem }}</span>
              <em>{{ item.score }} 分</em>
            </span>
          </template>
          <div class="paper-question-detail">
            <p v-if="item.questionType === 'CHOICE'">
              <strong v-for="option in item.options" :key="option.optionKey" :class="{ 'is-correct': option.isCorrect }">
                {{ option.optionKey }}. {{ option.optionText }} {{ option.isCorrect ? '✓' : '' }}
              </strong>
            </p>
            <p v-else><strong>参考答案 / 评分要点：</strong>{{ item.referenceAnswer || '未填写' }}</p>
            <small>来源题目 #{{ item.questionId }} · 快照题目 #{{ item.id }}</small>
          </div>
        </el-collapse-item>
      </el-collapse>
    </section>

    <el-dialog
      v-model="questionVisible"
      :title="editingQuestionId == null ? '新增题目' : '编辑题目'"
      width="760px"
      :close-on-click-modal="false"
    >
      <el-form label-position="top">
        <el-form-item label="所属课程">
          <span>{{ selectedCourse?.title }}（{{ selectedCourse?.courseCode }}）</span>
        </el-form-item>
        <div class="question-kind-row">
          <el-form-item label="题型" required>
            <el-radio-group v-model="questionForm.questionType" @change="onQuestionTypeChange">
              <el-radio-button value="CHOICE">选择题</el-radio-button>
              <el-radio-button value="SHORT_ANSWER">简答题</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="questionForm.questionType === 'CHOICE'" label="选择模式" required>
            <el-radio-group v-model="questionForm.choiceMode" @change="onChoiceModeChange">
              <el-radio-button value="SINGLE">单选</el-radio-button>
              <el-radio-button value="MULTIPLE">多选</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="默认分值" required>
            <el-input-number v-model="questionForm.defaultScore" :min="0.01" :max="999999.99" :precision="2" :step="0.5" />
          </el-form-item>
        </div>
        <el-form-item label="题干" required>
          <el-input v-model="questionForm.stem" type="textarea" :rows="3" placeholder="请输入题干" />
        </el-form-item>
        <template v-if="questionForm.questionType === 'CHOICE'">
          <div class="option-heading">
            <span>选项（2–8 个）与正确选项</span>
            <el-button link type="primary" :icon="Plus" @click="addOption">添加选项</el-button>
          </div>
          <div v-for="(option, index) in questionForm.options" :key="index" class="option-row">
            <el-input v-model="option.optionKey" maxlength="8" style="width: 78px" aria-label="选项标识" />
            <el-input v-model="option.optionText" maxlength="2000" placeholder="选项文本" />
            <el-checkbox v-model="option.isCorrect" @change="onCorrectChange(index)">正确</el-checkbox>
            <el-button link type="danger" :icon="Delete" :disabled="questionForm.options.length <= 2" @click="removeOption(index)">
              移除
            </el-button>
          </div>
          <p class="question-hint">
            单选恰有一个正确项；多选至少一个正确项，且不能全部选项都正确。整题全对得满分，否则 0 分。
          </p>
        </template>
        <el-form-item v-else label="参考答案 / 评分要点">
          <el-input v-model="questionForm.referenceAnswer" type="textarea" :rows="3" :placeholder="referencePlaceholder" />
        </el-form-item>
        <el-form-item label="答案解析（可选）">
          <el-input v-model="questionForm.analysis" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="questionVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingQuestion" @click="saveQuestion">保存题目</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importVisible" title="批量导入题库" width="760px" :close-on-click-modal="false">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 14px">
        <template #title>支持 UTF-8 的 .xlsx 文件，最大 5 MB；首行为表头，逐行校验并保存成功与失败明细。</template>
      </el-alert>
      <div class="import-file-row">
        <input
          ref="importInput"
          class="import-file-input"
          type="file"
          accept=".xlsx"
          @change="onImportFileChange"
        />
        <el-button :icon="Upload" @click="chooseImportFile">选择 .xlsx 文件</el-button>
        <span>{{ importFile ? importFile.name : '尚未选择文件' }}</span>
      </div>
      <div class="import-hints">
        <p><strong>必需表头：</strong><code>questionType</code>（题型）、<code>stem</code>（题干）、<code>defaultScore</code>（默认分值）。</p>
        <p><strong>可选表头：</strong><code>choiceMode</code>、<code>referenceAnswer</code>、<code>analysis</code>、<code>options</code>、<code>correctOptions</code>；也接受对应中文表头。</p>
        <p><strong>格式示例：</strong>选择题的 options 写作 <code>A:选项一|B:选项二</code>，correctOptions 写作 <code>B</code>（单选）或 <code>A,C</code>（多选）；简答题不填 options/correctOptions。</p>
      </div>
      <el-button type="primary" :icon="Upload" :loading="importing" :disabled="!importFile" @click="submitImport">
        开始导入
      </el-button>
      <template v-if="importResult">
        <el-divider />
        <div class="import-summary">
          <strong>批次 #{{ importResult.batchId }} · {{ importResult.fileName }}</strong>
          <el-tag
            :type="importResult.status === 'COMPLETED' ? 'success' : importResult.status === 'PARTIAL' ? 'warning' : 'danger'"
            effect="dark"
          >
            {{ importStatusLabels[importResult.status] }}
          </el-tag>
          <span>总行数 {{ importResult.totalRows }} · 成功 {{ importResult.successRows }} · 失败 {{ importResult.failedRows }}</span>
        </div>
        <el-table v-if="importResult.errors.length" :data="importResult.errors" size="small" stripe style="margin-top: 12px">
          <el-table-column prop="rowNumber" label="行号" width="70" />
          <el-table-column prop="columnName" label="列名" width="140" />
          <el-table-column prop="errorMessage" label="错误原因" min-width="240" />
          <el-table-column prop="rawValue" label="原值" min-width="130" />
        </el-table>
        <p v-else class="question-hint">没有错误行，所有有效题目均已入库。</p>
      </template>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </ExamShell>
</template>

<style scoped>
.bank-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
}

.bank-head h2 {
  margin: 0 0 4px;
  font-size: 18px;
}

.bank-summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 12px;
  margin-top: 16px;
}

.bank-summary > div {
  padding: 12px 14px;
  background: #f7f9fb;
  border: 1px solid #e4eaf0;
  border-radius: 9px;
}

.bank-summary small {
  display: block;
  margin-bottom: 5px;
  color: #7a8999;
}

.bank-summary strong {
  font-size: 15px;
}

.toolbar-spacer {
  flex: 1 1 auto;
}

.question-stem {
  display: -webkit-box;
  overflow: hidden;
  font-size: 13px;
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.question-sub {
  color: #8896a6;
  font-size: 11px;
}

.bank-pagination {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 14px;
}

.paper-form__row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 22px;
}

.paper-form__grow {
  flex: 1 1 280px;
  min-width: 240px;
}

.ratio-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 14px;
  margin: 2px 0 14px;
}

.ratio-card {
  padding: 15px;
  background: #f7f9fb;
  border: 1px solid #e1e9f0;
  border-radius: 10px;
}

.ratio-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 13px;
}

.ratio-card__head strong {
  display: block;
  font-size: 14px;
}

.ratio-card__head span {
  display: block;
  margin-top: 4px;
  color: #7e8c9c;
  font-size: 11px;
}

.ratio-inputs {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
}

.ratio-inputs label {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
}

.ratio-inputs em {
  color: #6d7e8f;
  font-style: normal;
}

.ratio-card p {
  margin: 12px 0 0;
  color: #0f766e;
  font-size: 12px;
}

.paper-form__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14px;
}

.paper-lookup {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding-top: 18px;
  margin-top: 20px;
  font-size: 13px;
  border-top: 1px dashed #dbe4ec;
}

.paper-result {
  margin-top: 2px;
}

.paper-section-title {
  margin: 20px 0 10px;
  font-size: 15px;
}

.paper-question-title {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  padding-right: 14px;
  font-size: 13px;
  font-weight: 400;
}

.paper-question-title > span:last-of-type {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.paper-question-title em {
  margin-left: auto;
  color: #12726a;
  font-style: normal;
  font-weight: 700;
  white-space: nowrap;
}

.paper-question-detail p {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 22px;
  margin: 0 0 8px;
  font-size: 13px;
}

.paper-question-detail strong {
  font-weight: 400;
  color: #526477;
}

.paper-question-detail strong.is-correct {
  color: #0f766e;
  font-weight: 700;
}

.paper-question-detail small {
  color: #8a98a8;
}

.question-kind-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 24px;
}

.option-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
  color: #506174;
  font-size: 13px;
}

.option-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.question-hint {
  margin: 2px 0 16px;
  color: #7a8b9c;
  font-size: 12px;
  line-height: 1.7;
}

.import-file-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  color: #6f8092;
  font-size: 12px;
}

.import-file-input {
  display: none;
}

.import-hints {
  padding: 12px 14px;
  margin: 14px 0;
  color: #607185;
  font-size: 12px;
  line-height: 1.75;
  background: #f7f9fb;
  border: 1px solid #e5ebf1;
  border-radius: 8px;
}

.import-hints p {
  margin: 0 0 5px;
}

.import-summary {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

@media (max-width: 640px) {
  .paper-form__row {
    gap: 0;
  }

  .ratio-inputs {
    flex-direction: column;
  }
}
</style>
