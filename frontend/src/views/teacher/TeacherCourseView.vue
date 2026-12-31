<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Collection,
  Delete,
  EditPen,
  Plus,
  Refresh,
  Search,
  User,
} from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import {
  createChapterApi,
  createCourseApi,
  deleteChapterApi,
  getCourseApi,
  listCoursesApi,
  updateChapterApi,
  updateCourseApi,
  updateTeachingTeamApi,
} from '@/api/course'
import { useAuthStore } from '@/stores/auth'
import type {
  ChapterStatus,
  CourseChapter,
  CourseDetail,
  CourseStatus,
  CourseSummary,
  TeachingTeamRole,
} from '@/types/course'
import { getErrorMessage } from '@/utils/request'
import { useRoleView, type RoleViewMode } from '@/config/roleView'

const props = defineProps<{ mode?: RoleViewMode }>()
const roleView = useRoleView(() => props.mode)

interface ChapterTreeNode extends CourseChapter {
  children: ChapterTreeNode[]
}

interface TeamDraftRow {
  userId: number | undefined
  teamRole: TeachingTeamRole
}

const auth = useAuthStore()
const courses = ref<CourseSummary[]>([])
const loading = ref(false)
const error = ref('')
const keyword = ref('')
const selectedCourseId = ref<number | null>(null)
const detail = ref<CourseDetail | null>(null)
const detailLoading = ref(false)
const activeTab = ref<'basic' | 'chapters' | 'team'>('basic')

const createVisible = ref(false)
const creating = ref(false)
const createForm = reactive({
  courseCode: '',
  title: '',
  summary: '',
  description: '',
})

const courseForm = reactive({
  title: '',
  summary: '',
  description: '',
  status: 'DRAFT' as CourseStatus,
})
const savingCourse = ref(false)

const chapterVisible = ref(false)
const chapterSaving = ref(false)
const editingChapterId = ref<number | null>(null)
const chapterForm = reactive({
  parentKey: 0,
  title: '',
  content: '',
  sortOrder: 0,
  status: 'DRAFT' as ChapterStatus,
})

const teamVisible = ref(false)
const teamSaving = ref(false)
const teamDraft = ref<TeamDraftRow[]>([])

const statusLabels: Record<CourseStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
}
const statusTypes: Record<CourseStatus, 'info' | 'success' | 'warning'> = {
  DRAFT: 'info',
  PUBLISHED: 'success',
  ARCHIVED: 'warning',
}
const chapterStatusLabels: Record<ChapterStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
}
const teamRoleLabels: Record<TeachingTeamRole, string> = {
  LEAD_TEACHER: '课程负责人',
  TEACHER: '授课教师',
  ASSISTANT: '助教',
}

const pageTitle = computed(() => (roleView.value.isAdmin ? '全部课程与教学团队' : '课程与教学团队'))
const pageSubtitle = computed(() =>
  roleView.value.isAdmin
    ? '管理平台全部课程、章节与教学团队；发布状态直接决定学员是否可见。'
    : '创建课程草稿、维护 Markdown 章节与教学团队；发布状态直接决定学员是否可见。',
)
const listTitle = computed(() => (roleView.value.isAdmin ? '全部课程' : '我的课程'))
const listHint = computed(() =>
  roleView.value.isAdmin
    ? '管理员拥有全量课程范围，可维护任意课程的章节与教学团队。'
    : '教师只看到自己教学团队所属课程；管理员可查看全部课程。',
)
const emptyListText = computed(() =>
  roleView.value.isAdmin
    ? '没有找到课程。可点击“新建课程”创建课程草稿，或调整查询关键字。'
    : '没有找到课程。可点击“新建课程”创建草稿，或确认当前教师是否已加入教学团队。',
)

const chapterTree = computed<ChapterTreeNode[]>(() => {
  const rows = detail.value?.chapters ?? []
  const nodes = new Map<number, ChapterTreeNode>()
  rows.forEach((chapter) => nodes.set(chapter.id, { ...chapter, children: [] }))
  const roots: ChapterTreeNode[] = []
  rows.forEach((chapter) => {
    const node = nodes.get(chapter.id)
    if (!node) return
    const parent = chapter.parentId == null ? undefined : nodes.get(chapter.parentId)
    if (parent) {
      parent.children.push(node)
    } else {
      roots.push(node)
    }
  })
  const sortNodes = (items: ChapterTreeNode[]): void => {
    items.sort((left, right) => left.sortOrder - right.sortOrder || left.id - right.id)
    items.forEach((item) => sortNodes(item.children))
  }
  sortNodes(roots)
  return roots
})

const parentOptions = computed(() => {
  const rows = detail.value?.chapters ?? []
  const excluded = new Set<number>()
  if (editingChapterId.value != null) {
    excluded.add(editingChapterId.value)
    const byId = new Map(rows.map((chapter) => [chapter.id, chapter]))
    rows.forEach((chapter) => {
      let cursor: CourseChapter | undefined = chapter
      while (cursor?.parentId != null) {
        if (cursor.parentId === editingChapterId.value) {
          excluded.add(chapter.id)
          break
        }
        cursor = byId.get(cursor.parentId)
      }
    })
  }
  return rows.filter((chapter) => !excluded.has(chapter.id))
})

function formatDate(value: string | null | undefined): string {
  if (!value) return '—'
  return new Date(value).toLocaleString('zh-CN', { hour12: false })
}

function courseStatusLabel(status: string): string {
  return statusLabels[status as CourseStatus] ?? status
}

function courseStatusType(status: string): 'info' | 'success' | 'warning' {
  return statusTypes[status as CourseStatus] ?? 'info'
}

function chapterStatusLabel(status: string): string {
  return chapterStatusLabels[status as ChapterStatus] ?? status
}

function teamRoleLabel(role: string): string {
  return teamRoleLabels[role as TeachingTeamRole] ?? role
}

function handleCourseRowClick(row: CourseSummary): void {
  void selectCourse(row.id)
}

function courseRowClass({ row }: { row: CourseSummary }): string {
  return row.id === selectedCourseId.value ? 'selected-course-row' : ''
}

function fillCourseForm(course: CourseDetail): void {
  courseForm.title = course.title
  courseForm.summary = course.summary ?? ''
  courseForm.description = course.description ?? ''
  courseForm.status = course.status
}

async function loadCourses(preferId?: number): Promise<void> {
  loading.value = true
  error.value = ''
  try {
    const data = await listCoursesApi({
      keyword: keyword.value.trim() || undefined,
      page: 1,
      size: 100,
    })
    courses.value = data.records
    const preferred = preferId ?? selectedCourseId.value
    selectedCourseId.value = data.records.some((course) => course.id === preferred)
      ? preferred ?? null
      : data.records[0]?.id ?? null
    if (selectedCourseId.value == null) {
      detail.value = null
    } else {
      await loadDetail()
    }
  } catch (err) {
    error.value = getErrorMessage(err, '无法加载课程列表')
  } finally {
    loading.value = false
  }
}

async function selectCourse(courseId: number): Promise<void> {
  if (selectedCourseId.value === courseId && detail.value) return
  selectedCourseId.value = courseId
  await loadDetail()
}

async function loadDetail(): Promise<void> {
  if (selectedCourseId.value == null) {
    detail.value = null
    return
  }
  detailLoading.value = true
  error.value = ''
  try {
    detail.value = await getCourseApi(selectedCourseId.value)
    fillCourseForm(detail.value)
  } catch (err) {
    detail.value = null
    error.value = getErrorMessage(err, '无法加载课程详情')
  } finally {
    detailLoading.value = false
  }
}

function openCreateCourse(): void {
  createForm.courseCode = ''
  createForm.title = ''
  createForm.summary = ''
  createForm.description = ''
  createVisible.value = true
}

async function submitCreateCourse(): Promise<void> {
  if (!createForm.courseCode.trim()) {
    ElMessage.warning('请填写课程编码')
    return
  }
  if (!createForm.title.trim()) {
    ElMessage.warning('请填写课程标题')
    return
  }
  creating.value = true
  try {
    const created = await createCourseApi({
      courseCode: createForm.courseCode.trim(),
      title: createForm.title.trim(),
      summary: createForm.summary.trim() || null,
      description: createForm.description.trim() || null,
    })
    ElMessage.success(`已创建课程草稿 #${created.id}`)
    createVisible.value = false
    keyword.value = ''
    selectedCourseId.value = created.id
    activeTab.value = 'basic'
    await loadCourses(created.id)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '创建课程失败'))
  } finally {
    creating.value = false
  }
}

async function saveCourse(): Promise<void> {
  if (selectedCourseId.value == null || !detail.value) return
  if (!courseForm.title.trim()) {
    ElMessage.warning('课程标题不能为空')
    return
  }
  savingCourse.value = true
  try {
    detail.value = await updateCourseApi(selectedCourseId.value, {
      title: courseForm.title.trim(),
      summary: courseForm.summary.trim() || null,
      description: courseForm.description.trim() || null,
      status: courseForm.status,
    })
    fillCourseForm(detail.value)
    ElMessage.success('课程信息已保存')
    await loadCourses(selectedCourseId.value)
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '保存课程失败'))
  } finally {
    savingCourse.value = false
  }
}

function openCreateChapter(parentId: number | null): void {
  editingChapterId.value = null
  chapterForm.parentKey = parentId ?? 0
  chapterForm.title = ''
  chapterForm.content = ''
  chapterForm.sortOrder = (detail.value?.chapters ?? []).filter(
    (chapter) => chapter.parentId === parentId,
  ).length
  chapterForm.status = 'DRAFT'
  chapterVisible.value = true
}

function openEditChapter(chapter: CourseChapter): void {
  editingChapterId.value = chapter.id
  chapterForm.parentKey = chapter.parentId ?? 0
  chapterForm.title = chapter.title
  chapterForm.content = chapter.content ?? ''
  chapterForm.sortOrder = chapter.sortOrder
  chapterForm.status = chapter.status
  chapterVisible.value = true
}

async function saveChapter(): Promise<void> {
  if (!detail.value) return
  if (!chapterForm.title.trim()) {
    ElMessage.warning('请填写章节标题')
    return
  }
  if (!Number.isInteger(chapterForm.sortOrder) || chapterForm.sortOrder < 0) {
    ElMessage.warning('排序值必须是非负整数')
    return
  }
  chapterSaving.value = true
  const payload = {
    parentId: chapterForm.parentKey === 0 ? null : chapterForm.parentKey,
    title: chapterForm.title.trim(),
    content: chapterForm.content.trim() ? chapterForm.content : null,
    sortOrder: chapterForm.sortOrder,
    status: chapterForm.status,
  }
  try {
    if (editingChapterId.value == null) {
      await createChapterApi(detail.value.id, payload)
      ElMessage.success('章节已新增')
    } else {
      await updateChapterApi(detail.value.id, editingChapterId.value, payload)
      ElMessage.success('章节已保存')
    }
    chapterVisible.value = false
    await loadDetail()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '保存章节失败'))
  } finally {
    chapterSaving.value = false
  }
}

async function removeChapter(chapter: CourseChapter): Promise<void> {
  if (!detail.value) return
  try {
    await ElMessageBox.confirm(
      `将删除“${chapter.title}”及其所有子章节；已发布章节需先改为草稿。`,
      '确认删除章节',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await deleteChapterApi(detail.value.id, chapter.id)
    ElMessage.success('章节及其子章节已删除')
    await loadDetail()
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '删除章节失败'))
  }
}

function openTeamDialog(): void {
  if (!detail.value) return
  const existing = detail.value.teachingTeam.map((member) => ({
    userId: member.userId,
    teamRole: member.teamRole,
  }))
  if (existing.length === 0 && auth.user && !roleView.value.isAdmin && auth.roles.includes('TEACHER')) {
    existing.push({ userId: auth.user.id, teamRole: 'LEAD_TEACHER' })
  }
  teamDraft.value = existing.length ? existing : [{ userId: undefined, teamRole: 'LEAD_TEACHER' }]
  teamVisible.value = true
}

function addTeamRow(): void {
  teamDraft.value.push({ userId: undefined, teamRole: 'TEACHER' })
}

function removeTeamRow(index: number): void {
  teamDraft.value.splice(index, 1)
}

async function saveTeam(): Promise<void> {
  if (!detail.value) return
  const ids = teamDraft.value.map((row) => row.userId)
  if (ids.some((id) => !id || id < 1)) {
    ElMessage.warning('请填写每条团队成员的教师用户编号')
    return
  }
  if (new Set(ids).size !== ids.length) {
    ElMessage.warning('同一教师用户编号不能重复')
    return
  }
  if (!teamDraft.value.some((row) => row.teamRole === 'LEAD_TEACHER')) {
    ElMessage.warning('教学团队至少需要一名课程负责人')
    return
  }
  teamSaving.value = true
  try {
    const updated = await updateTeachingTeamApi(
      detail.value.id,
      teamDraft.value.map((row) => ({ userId: row.userId as number, teamRole: row.teamRole })),
    )
    detail.value = { ...detail.value, teachingTeam: updated.members }
    ElMessage.success('教学团队已更新')
    teamVisible.value = false
  } catch (err) {
    ElMessage.error(getErrorMessage(err, '更新教学团队失败'))
  } finally {
    teamSaving.value = false
  }
}

function memberName(userId: number | undefined): string {
  if (!userId) return '未填写'
  const member = detail.value?.teachingTeam.find((item) => item.userId === userId)
  return member ? `${member.displayName}（${member.username}）` : `用户 #${userId}`
}

onMounted(() => {
  void loadCourses()
})
</script>

<template>
  <ExamShell
    :role-label="roleView.roleLabel"
    :title="pageTitle"
    :subtitle="pageSubtitle"
    :back-to="roleView.backTo"
    eyebrow="SPM · 课程内容"
    :icon="Collection"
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
          <h2>{{ listTitle }}</h2>
          <span class="exam-muted">{{ listHint }}</span>
        </div>
        <el-button type="primary" :icon="Plus" @click="openCreateCourse">新建课程</el-button>
      </div>
      <div class="exam-toolbar">
        <el-input
          v-model="keyword"
          clearable
          placeholder="按课程标题或课程编码查询"
          style="width: 290px"
          @keyup.enter="loadCourses()"
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button :icon="Search" @click="loadCourses()">查询</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="loadCourses()">刷新</el-button>
      </div>
      <el-table
        v-loading="loading"
        :data="courses"
        row-key="id"
        :row-class-name="courseRowClass"
        @row-click="handleCourseRowClick"
      >
        <el-table-column prop="courseCode" label="课程编码" width="150" />
        <el-table-column prop="title" label="课程标题" min-width="210" />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="courseStatusType(row.status)" effect="plain">
              {{ courseStatusLabel(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" min-width="170">
          <template #default="{ row }">{{ formatDate(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="92" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="selectCourse(row.id)">维护</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="exam-empty">{{ emptyListText }}</div>
        </template>
      </el-table>
    </section>

    <el-skeleton v-if="detailLoading" :rows="8" animated />

    <template v-else-if="detail">
      <section class="exam-panel course-detail-head">
        <div>
          <p class="course-detail-head__eyebrow">CURRENT COURSE</p>
          <h2>{{ detail.title }}</h2>
          <span class="exam-muted">
            <code>{{ detail.courseCode }}</code>
            · 课程 #{{ detail.id }}
            · 最近更新 {{ formatDate(detail.updatedAt) }}
          </span>
        </div>
        <el-tag :type="courseStatusType(detail.status)" effect="dark" size="large">
          {{ courseStatusLabel(detail.status) }}
        </el-tag>
      </section>

      <section class="exam-panel">
        <el-tabs v-model="activeTab">
          <el-tab-pane label="基本信息" name="basic">
            <el-form label-position="top">
              <el-form-item label="课程标题">
                <el-input v-model="courseForm.title" maxlength="200" show-word-limit />
              </el-form-item>
              <el-form-item label="课程摘要">
                <el-input
                  v-model="courseForm.summary"
                  type="textarea"
                  :rows="2"
                  maxlength="1000"
                  show-word-limit
                  placeholder="用于课程列表展示的简短摘要"
                />
              </el-form-item>
              <el-form-item label="课程详细介绍（Markdown）">
                <el-input
                  v-model="courseForm.description"
                  type="textarea"
                  :rows="8"
                  placeholder="支持 Markdown 源文"
                />
              </el-form-item>
              <el-form-item label="发布状态">
                <el-radio-group v-model="courseForm.status">
                  <el-radio-button value="DRAFT">草稿</el-radio-button>
                  <el-radio-button value="PUBLISHED">已发布</el-radio-button>
                  <el-radio-button value="ARCHIVED">已归档</el-radio-button>
                </el-radio-group>
                <span class="course-form-hint">仅“已发布”课程出现在学员课程列表，选课后学员可见已发布章节。</span>
              </el-form-item>
              <div class="course-form-actions">
                <el-button type="primary" :icon="EditPen" :loading="savingCourse" @click="saveCourse">
                  保存课程信息
                </el-button>
                <el-button @click="fillCourseForm(detail)">还原</el-button>
              </div>
            </el-form>
          </el-tab-pane>

          <el-tab-pane :label="`章节内容（${detail.chapters.length}）`" name="chapters">
            <div class="chapter-toolbar">
              <span class="exam-muted">按父级与排序值组成章节树；删除会连同整个后代子树删除。</span>
              <el-button type="primary" :icon="Plus" @click="openCreateChapter(null)">新增顶层章节</el-button>
            </div>
            <el-empty v-if="detail.chapters.length === 0" description="还没有章节，先新增一个顶层章节。" />
            <el-tree
              v-else
              class="chapter-tree"
              :data="chapterTree"
              node-key="id"
              default-expand-all
              :expand-on-click-node="false"
              :props="{ label: 'title', children: 'children' }"
            >
              <template #default="{ data }">
                <div class="chapter-node">
                  <div class="chapter-node__main">
                    <strong>{{ data.title }}</strong>
                    <el-tag
                      size="small"
                      effect="plain"
                      :type="data.status === 'PUBLISHED' ? 'success' : 'info'"
                    >
                      {{ chapterStatusLabel(data.status) }}
                    </el-tag>
                    <span class="chapter-node__meta">排序 {{ data.sortOrder }} · #{{ data.id }}</span>
                  </div>
                  <div class="chapter-node__actions">
                    <el-button link type="primary" size="small" @click.stop="openCreateChapter(data.id)">
                      新增子章节
                    </el-button>
                    <el-button link type="primary" size="small" @click.stop="openEditChapter(data)">
                      编辑
                    </el-button>
                    <el-button link type="danger" size="small" @click.stop="removeChapter(data)">
                      删除
                    </el-button>
                  </div>
                </div>
              </template>
            </el-tree>
          </el-tab-pane>

          <el-tab-pane :label="`教学团队（${detail.teachingTeam.length}）`" name="team">
            <div class="chapter-toolbar">
              <span class="exam-muted">
                团队成员必须是启用的 TEACHER 账号；至少一名课程负责人，普通成员可维护题库但不能改课程基本信息。
              </span>
              <el-button type="primary" :icon="User" @click="openTeamDialog">编辑教学团队</el-button>
            </div>
            <el-table :data="detail.teachingTeam" stripe>
              <el-table-column prop="userId" label="用户编号" width="110" />
              <el-table-column prop="username" label="用户名" min-width="140" />
              <el-table-column prop="displayName" label="展示名称" min-width="150" />
              <el-table-column label="团队角色" width="150">
                <template #default="{ row }">
                  <el-tag :type="row.teamRole === 'LEAD_TEACHER' ? 'success' : 'info'" effect="plain">
                    {{ teamRoleLabel(row.teamRole) }}
                  </el-tag>
                </template>
              </el-table-column>
              <template #empty>
                <div class="exam-empty">该课程当前没有教学团队成员，可由管理员添加一名 TEACHER 账号。</div>
              </template>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </section>
    </template>

    <el-dialog v-model="createVisible" title="新建课程草稿" width="560px" :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="课程编码" required>
          <el-input
            v-model="createForm.courseCode"
            maxlength="32"
            show-word-limit
            placeholder="字母、数字、下划线或连字符，例如 SPM101"
          />
        </el-form-item>
        <el-form-item label="课程标题" required>
          <el-input v-model="createForm.title" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="课程摘要">
          <el-input v-model="createForm.summary" type="textarea" :rows="2" maxlength="1000" show-word-limit />
        </el-form-item>
        <el-form-item label="课程详细介绍（Markdown）">
          <el-input v-model="createForm.description" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreateCourse">创建草稿</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="chapterVisible"
      :title="editingChapterId == null ? '新增章节' : '编辑章节'"
      width="680px"
      :close-on-click-modal="false"
    >
      <el-form label-position="top">
        <el-form-item label="父章节">
          <el-select v-model="chapterForm.parentKey" style="width: 100%">
            <el-option :value="0" label="顶层章节（无父章节）" />
            <el-option
              v-for="chapter in parentOptions"
              :key="chapter.id"
              :value="chapter.id"
              :label="`#${chapter.id} ${chapter.title}`"
            />
          </el-select>
          <span class="course-form-hint">可选章节不能再挂到自身或自己的后代之下。</span>
        </el-form-item>
        <el-form-item label="章节标题" required>
          <el-input v-model="chapterForm.title" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="章节内容（Markdown）">
          <el-input
            v-model="chapterForm.content"
            type="textarea"
            :rows="10"
            placeholder="## 章节标题&#10;支持 Markdown 源文"
          />
        </el-form-item>
        <div class="chapter-form-row">
          <el-form-item label="同级排序值" required>
            <el-input-number v-model="chapterForm.sortOrder" :min="0" :precision="0" />
          </el-form-item>
          <el-form-item label="章节状态" required>
            <el-radio-group v-model="chapterForm.status">
              <el-radio-button value="DRAFT">草稿</el-radio-button>
              <el-radio-button value="PUBLISHED">已发布</el-radio-button>
            </el-radio-group>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="chapterVisible = false">取消</el-button>
        <el-button type="primary" :loading="chapterSaving" @click="saveChapter">保存章节</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="teamVisible" title="编辑教学团队" width="760px" :close-on-click-modal="false">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="全量替换：保存后列表之外的成员将失去该课程的教学权限。用户编号可从账号信息或管理员处获取。"
        style="margin-bottom: 14px"
      />
      <div v-for="(row, index) in teamDraft" :key="index" class="team-row">
        <el-input-number
          v-model="row.userId"
          :min="1"
          :precision="0"
          controls-position="right"
          placeholder="教师用户编号"
          style="width: 180px"
        />
        <span class="team-row__name">{{ memberName(row.userId) }}</span>
        <el-select v-model="row.teamRole" style="width: 170px">
          <el-option value="LEAD_TEACHER" label="课程负责人" />
          <el-option value="TEACHER" label="授课教师" />
          <el-option value="ASSISTANT" label="助教" />
        </el-select>
        <el-button
          link
          type="danger"
          :icon="Delete"
          :disabled="teamDraft.length === 1"
          @click="removeTeamRow(index)"
        >
          移除
        </el-button>
      </div>
      <el-button :icon="Plus" plain @click="addTeamRow">添加成员</el-button>
      <template #footer>
        <el-button @click="teamVisible = false">取消</el-button>
        <el-button type="primary" :loading="teamSaving" @click="saveTeam">保存教学团队</el-button>
      </template>
    </el-dialog>
  </ExamShell>
</template>

<style scoped>
.course-detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding-top: 18px;
  padding-bottom: 18px;
}

.course-detail-head h2 {
  margin: 3px 0 5px;
  font-size: 21px;
}

.course-detail-head__eyebrow {
  margin: 0;
  color: #0f766e;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.12em;
}

.course-form-actions {
  display: flex;
  gap: 10px;
  margin-top: 4px;
}

.course-form-hint {
  margin-left: 12px;
  color: #7d8b9c;
  font-size: 12px;
}

.chapter-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.chapter-tree {
  padding: 4px 0;
  background: transparent;
}

.chapter-tree :deep(.el-tree-node__content) {
  height: auto;
  min-height: 48px;
  padding-top: 5px;
  padding-bottom: 5px;
  border-bottom: 1px solid #edf1f5;
}

.chapter-node {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-width: 0;
  padding-right: 10px;
}

.chapter-node__main {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.chapter-node__main strong {
  font-size: 14px;
}

.chapter-node__meta {
  color: #8b99a9;
  font-size: 11px;
}

.chapter-node__actions {
  white-space: nowrap;
}

.chapter-form-row {
  display: flex;
  flex-wrap: wrap;
  gap: 26px;
}

.team-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px dashed #e6ecf2;
}

.team-row__name {
  flex: 1;
  min-width: 150px;
  color: #66788c;
  font-size: 12px;
}

.exam-panel :deep(.selected-course-row),
.exam-panel :deep(.el-table__row.selected-course-row > td.el-table__cell) {
  --el-table-tr-bg-color: #edf8f6;
  --el-table-row-hover-bg-color: #e4f4f1;
}

:deep(.el-table__row) {
  cursor: pointer;
}

@media (max-width: 680px) {
  .course-detail-head {
    align-items: flex-start;
  }

  .course-form-hint {
    display: block;
    margin: 6px 0 0;
  }
}
</style>
