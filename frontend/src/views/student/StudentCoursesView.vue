<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowRight, Collection, Refresh, RefreshLeft, Search } from '@element-plus/icons-vue'
import ExamShell from '@/components/exam/ExamShell.vue'
import { listCoursesApi, listMyEnrollmentsApi } from '@/api/course'
import type { CourseSummary, EnrollmentData } from '@/types/course'
import { getErrorMessage } from '@/utils/request'
import {
  courseStatusLabel,
  courseStatusTagType,
  fetchAllMyEnrollments,
  formatDateTime,
} from '@/utils/studentCourse'

type CourseTab = 'browse' | 'mine'

const route = useRoute()
const router = useRouter()

const activeTab = ref<CourseTab>(route.query.tab === 'mine' ? 'mine' : 'browse')

// 浏览课程
const keywordInput = ref('')
const appliedKeyword = ref('')
const courses = ref<CourseSummary[]>([])
const browseTotal = ref(0)
const browsePage = ref(1)
const browsePageSize = 9
const browseLoading = ref(false)
const browseError = ref('')
const browseLoaded = ref(false)
let browseRequestId = 0

// 我的选课
const enrollments = ref<EnrollmentData[]>([])
const enrollTotal = ref(0)
const enrollPage = ref(1)
const enrollPageSize = 6
const enrollLoading = ref(false)
const enrollError = ref('')
const enrollLoaded = ref(false)
let enrollRequestId = 0

// 选课概览：仅用于课程卡片“已选”徽标与页签计数，不影响主流程
const enrolledCourseIds = ref<Set<number>>(new Set())
const overviewCount = ref<number | null>(null)

const browseEmptyText = computed(() =>
  appliedKeyword.value
    ? `没有找到与“${appliedKeyword.value}”匹配的已发布课程，请更换关键字后重试。`
    : '暂无可浏览的已发布课程，请稍后再来查看。',
)

function goDetail(courseId: number): void {
  void router.push({
    name: 'student-course-detail',
    params: { courseId: String(courseId) },
    query: activeTab.value === 'mine' ? { from: 'mine' } : {},
  })
}

function syncTabQuery(): void {
  const hasMineTab = route.query.tab === 'mine'
  if (activeTab.value === 'mine') {
    if (!hasMineTab) {
      void router.replace({ query: { ...route.query, tab: 'mine' } })
    }
    return
  }
  if (hasMineTab) {
    const rest = { ...route.query }
    delete rest.tab
    void router.replace({ query: rest })
  }
}

function handleTabChange(name: string | number): void {
  const nextTab: CourseTab = name === 'mine' ? 'mine' : 'browse'
  if (activeTab.value === nextTab) return
  activeTab.value = nextTab
  syncTabQuery()
  if (nextTab === 'mine') {
    if (!enrollLoaded.value) void loadMyEnrollments()
    return
  }
  if (!browseLoaded.value) void loadBrowse()
  if (overviewCount.value === null) void loadOverview()
}

async function loadOverview(): Promise<void> {
  try {
    const all = await fetchAllMyEnrollments()
    enrolledCourseIds.value = new Set(all.map((item) => item.courseId))
    overviewCount.value = all.length
  } catch {
    // 选课概览只用于徽标与计数，失败时保持静默，不阻塞课程浏览与选课列表。
  }
}

async function loadBrowse(): Promise<void> {
  const requestId = ++browseRequestId
  browseLoading.value = true
  browseError.value = ''
  try {
    const keyword = appliedKeyword.value.trim()
    const data = await listCoursesApi({
      page: browsePage.value,
      size: browsePageSize,
      ...(keyword ? { keyword } : {}),
    })
    if (requestId !== browseRequestId) return
    courses.value = data.records
    browseTotal.value = data.total
    browseLoaded.value = true
  } catch (err) {
    if (requestId !== browseRequestId) return
    courses.value = []
    browseTotal.value = 0
    browseError.value = getErrorMessage(err, '无法加载课程列表，请稍后重试')
    browseLoaded.value = true
  } finally {
    if (requestId === browseRequestId) browseLoading.value = false
  }
}

function handleSearch(): void {
  if (browseLoading.value) return
  const keyword = keywordInput.value.trim()
  if (keyword.length > 100) {
    ElMessage.warning('搜索关键字不能超过 100 个字符')
    return
  }
  appliedKeyword.value = keyword
  browsePage.value = 1
  void loadBrowse()
}

function handleReset(): void {
  if (browseLoading.value) return
  keywordInput.value = ''
  appliedKeyword.value = ''
  browsePage.value = 1
  void loadBrowse()
}

function handleBrowsePageChange(value: number): void {
  if (browseLoading.value || value === browsePage.value) return
  browsePage.value = value
  void loadBrowse()
}

async function loadMyEnrollments(): Promise<void> {
  const requestId = ++enrollRequestId
  enrollLoading.value = true
  enrollError.value = ''
  try {
    const data = await listMyEnrollmentsApi({ page: enrollPage.value, size: enrollPageSize })
    if (requestId !== enrollRequestId) return
    enrollments.value = data.records
    enrollTotal.value = data.total
    enrollLoaded.value = true
    if (overviewCount.value === null) overviewCount.value = data.total
  } catch (err) {
    if (requestId !== enrollRequestId) return
    enrollments.value = []
    enrollTotal.value = 0
    enrollError.value = getErrorMessage(err, '无法加载我的选课，请稍后重试')
    enrollLoaded.value = true
  } finally {
    if (requestId === enrollRequestId) enrollLoading.value = false
  }
}

function handleEnrollPageChange(value: number): void {
  if (enrollLoading.value || value === enrollPage.value) return
  enrollPage.value = value
  void loadMyEnrollments()
}

function refreshMine(): void {
  if (enrollLoading.value) return
  void loadMyEnrollments()
  void loadOverview()
}

// 兼容外部导航改变 ?tab=mine（如从课程详情“查看我的选课”或菜单重新进入课程中心）。
watch(
  () => route.query.tab,
  (tab) => {
    const nextTab: CourseTab = tab === 'mine' ? 'mine' : 'browse'
    if (nextTab === activeTab.value) return
    activeTab.value = nextTab
    if (nextTab === 'mine') {
      if (!enrollLoaded.value) void loadMyEnrollments()
      return
    }
    if (!browseLoaded.value) void loadBrowse()
  },
)

onMounted(() => {
  void loadOverview()
  if (activeTab.value === 'mine') {
    void loadMyEnrollments()
  } else {
    void loadBrowse()
  }
})
</script>

<template>
  <ExamShell
    role-label="学员"
    title="课程与选课"
    subtitle="浏览已发布课程、搜索感兴趣的内容，并在“我的选课”中进入已选课程查看介绍、章节与教学团队。"
    back-to="/student"
    eyebrow="SPM · 课程中心"
    :icon="Collection"
  >
    <section class="exam-panel">
      <div class="exam-panel__head">
        <div>
          <h2>课程中心</h2>
          <span class="exam-muted">
            {{
              activeTab === 'browse'
                ? '以下为当前全部已发布课程；选课后可在课程详情中查看介绍、章节与教学团队。'
                : '这里只显示当前账号本人的选课记录；按选课时间倒序排列。'
            }}
          </span>
        </div>
        <el-button
          v-if="activeTab === 'mine'"
          :icon="Refresh"
          :loading="enrollLoading"
          @click="refreshMine"
        >
          刷新
        </el-button>
      </div>

      <el-tabs :model-value="activeTab" class="course-tabs" @tab-change="handleTabChange">
        <el-tab-pane name="browse">
          <template #label>
            <span class="course-tab-label">
              <el-icon><Search /></el-icon>
              浏览课程
            </span>
          </template>

          <div class="exam-toolbar">
            <el-input
              v-model="keywordInput"
              clearable
              maxlength="100"
              placeholder="按课程标题或课程编码搜索"
              style="width: 320px; max-width: 100%"
              @keyup.enter="handleSearch"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-button type="primary" :icon="Search" :loading="browseLoading" @click="handleSearch">
              搜索
            </el-button>
            <el-button :icon="RefreshLeft" :disabled="browseLoading" @click="handleReset">
              重置
            </el-button>
          </div>

          <div v-loading="browseLoading" class="course-body" element-loading-text="正在加载课程...">
            <div v-if="browseError" class="course-state">
              <el-alert :title="browseError" type="error" :closable="false" show-icon />
              <div class="course-state__action">
                <el-button type="primary" plain :icon="Refresh" @click="loadBrowse">
                  重新加载
                </el-button>
              </div>
            </div>
            <el-empty
              v-else-if="!browseLoading && courses.length === 0"
              :image-size="96"
              :description="browseEmptyText"
            >
              <el-button v-if="appliedKeyword" :icon="RefreshLeft" @click="handleReset">
                清空搜索条件
              </el-button>
            </el-empty>
            <template v-else>
              <div class="course-grid">
                <router-link
                  v-for="course in courses"
                  :key="course.id"
                  :to="{ name: 'student-course-detail', params: { courseId: String(course.id) } }"
                  class="course-card"
                >
                  <div class="course-card__head">
                    <span class="course-card__code">{{ course.courseCode }}</span>
                    <el-tag :type="courseStatusTagType(course.status)" size="small" effect="plain">
                      {{ courseStatusLabel(course.status) }}
                    </el-tag>
                    <el-tag
                      v-if="enrolledCourseIds.has(course.id)"
                      type="success"
                      size="small"
                      effect="plain"
                      round
                    >
                      已选
                    </el-tag>
                  </div>
                  <h3 class="course-card__title">{{ course.title }}</h3>
                  <p class="course-card__summary">
                    {{ course.summary || '教师暂未填写课程简介。' }}
                  </p>
                  <div class="course-card__foot">
                    <span class="course-card__time">更新于 {{ formatDateTime(course.updatedAt) }}</span>
                    <span class="course-card__link">
                      {{ enrolledCourseIds.has(course.id) ? '进入课程' : '查看详情' }}
                      <el-icon><ArrowRight /></el-icon>
                    </span>
                  </div>
                </router-link>
              </div>
              <div v-if="browseTotal > browsePageSize" class="course-pagination">
                <el-pagination
                  background
                  layout="total, prev, pager, next"
                  :current-page="browsePage"
                  :page-size="browsePageSize"
                  :total="browseTotal"
                  @current-change="handleBrowsePageChange"
                />
              </div>
            </template>
          </div>
        </el-tab-pane>

        <el-tab-pane name="mine">
          <template #label>
            <span class="course-tab-label">
              <el-icon><Collection /></el-icon>
              我的选课
              <span v-if="overviewCount !== null" class="course-tab-count">{{ overviewCount }}</span>
            </span>
          </template>

          <div v-loading="enrollLoading" class="course-body" element-loading-text="正在加载我的选课...">
            <div v-if="enrollError" class="course-state">
              <el-alert :title="enrollError" type="error" :closable="false" show-icon />
              <div class="course-state__action">
                <el-button type="primary" plain :icon="Refresh" @click="loadMyEnrollments">
                  重新加载
                </el-button>
              </div>
            </div>
            <template v-else>
              <el-table :data="enrollments" row-key="id" stripe>
                <el-table-column label="课程编码" width="150">
                  <template #default="{ row }">
                    <span class="course-card__code">{{ row.course.courseCode }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="课程" min-width="250">
                  <template #default="{ row }">
                    <div class="enroll-course">
                      <strong>{{ row.course.title }}</strong>
                      <span v-if="row.course.summary" class="enroll-course__summary">
                        {{ row.course.summary }}
                      </span>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="课程状态" width="104" align="center">
                  <template #default="{ row }">
                    <el-tag :type="courseStatusTagType(row.course.status)" effect="plain">
                      {{ courseStatusLabel(row.course.status) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="选课时间" min-width="170">
                  <template #default="{ row }">{{ formatDateTime(row.enrolledAt) }}</template>
                </el-table-column>
                <el-table-column label="操作" width="110" align="center">
                  <template #default="{ row }">
                    <el-button link type="primary" @click="goDetail(row.courseId)">
                      进入课程
                    </el-button>
                  </template>
                </el-table-column>
                <template #empty>
                  <div class="exam-empty">
                    <p class="enroll-empty__text">还没有选课记录，先去看看有哪些已发布课程吧。</p>
                    <el-button type="primary" plain :icon="Search" @click="handleTabChange('browse')">
                      去浏览课程
                    </el-button>
                  </div>
                </template>
              </el-table>
              <div v-if="enrollTotal > enrollPageSize" class="course-pagination">
                <el-pagination
                  background
                  layout="total, prev, pager, next"
                  :current-page="enrollPage"
                  :page-size="enrollPageSize"
                  :total="enrollTotal"
                  @current-change="handleEnrollPageChange"
                />
              </div>
            </template>
          </div>
        </el-tab-pane>
      </el-tabs>
    </section>
  </ExamShell>
</template>

<style scoped>
.course-tabs :deep(.el-tabs__header) {
  margin-bottom: 18px;
}

.course-tabs :deep(.el-tabs__item) {
  font-weight: 600;
}

.course-tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.course-tab-count {
  display: inline-grid;
  place-items: center;
  min-width: 20px;
  height: 18px;
  padding: 0 6px;
  margin-left: 2px;
  color: #0f766e;
  font-size: 11px;
  font-weight: 700;
  line-height: 1;
  background: #e6f7f5;
  border-radius: 999px;
}

.course-body {
  min-height: 200px;
}

.course-state {
  padding: 12px 0 4px;
}

.course-state__action {
  display: flex;
  justify-content: center;
  margin-top: 16px;
}

.course-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(290px, 1fr));
  gap: 14px;
}

.course-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 18px;
  color: inherit;
  text-decoration: none;
  background: #fbfcfd;
  border: 1px solid #e2e9f0;
  border-radius: 11px;
  transition:
    border-color 0.18s ease,
    box-shadow 0.18s ease,
    transform 0.18s ease;
}

.course-card:hover {
  border-color: #9ad9d2;
  box-shadow: 0 10px 24px rgba(16, 35, 63, 0.08);
  transform: translateY(-2px);
}

.course-card:focus-visible {
  outline: 2px solid #0f766e;
  outline-offset: 2px;
}

.course-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.course-card__code {
  display: inline-block;
  padding: 2px 8px;
  color: #0f766e;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.03em;
  word-break: break-all;
  background: #eef8f7;
  border: 1px solid #cfeae7;
  border-radius: 6px;
}

.course-card__title {
  margin: 0;
  color: #16253b;
  font-size: 17px;
  line-height: 1.5;
  word-break: break-word;
}

.course-card__summary {
  display: -webkit-box;
  flex: 1;
  min-height: 44px;
  margin: 0;
  overflow: hidden;
  color: #5f7184;
  font-size: 13px;
  line-height: 1.7;
  word-break: break-word;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
}

.course-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-top: 10px;
  margin-top: 2px;
  border-top: 1px dashed #e4eaf0;
}

.course-card__time {
  color: #7a8999;
  font-size: 12px;
  line-height: 1.5;
}

.course-card__link {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 4px;
  color: #0f766e;
  font-size: 13px;
  font-weight: 600;
  white-space: nowrap;
}

.course-pagination {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  margin-top: 18px;
}

.enroll-course {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.enroll-course strong {
  color: #16253b;
  font-size: 14px;
  font-weight: 600;
  word-break: break-word;
}

.enroll-course__summary {
  display: block;
  max-width: 100%;
  overflow: hidden;
  color: #7a8999;
  font-size: 12px;
  line-height: 1.5;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.enroll-empty__text {
  margin: 0 0 12px;
}

@media (max-width: 720px) {
  .course-card__foot {
    align-items: flex-start;
    flex-direction: column;
    gap: 6px;
  }

  .course-pagination {
    justify-content: center;
  }
}
</style>
