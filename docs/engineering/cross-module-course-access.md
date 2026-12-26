# 跨模块接口提案：课程访问 `CourseAccessService`（B-05）

> **状态：提案 + 1.3.3 初始实现已落地（2026-12-26），待黄琦铮（1.3.2）评审确认。** 本文约定接口名、入参、返回语义和错误口径；`com.spm.course.service.CourseAccessServiceImpl` 已按提案提供初始实现供 1.3.3 调用。归属规则执行《工程约定》与启动会 v1.3：模块只写自己的表，1.3.3 业务服务不直接查询或写入 `course`、`course_chapter`、`course_teaching_team`、`course_enrollment`。

## 0. 当前实现状态（2026-12-26）

- **已落地**：`course/service/CourseAccessServiceImpl.java` 实现 `evaluate(Long, CourseAccessActor)`，每次按数据库事实实时判断，不缓存跨请求结果；`ExamAccessService` 通过它做题库、试卷、测验、答卷、批改、发布等操作的课程范围校验。
- **已覆盖语义**：`ADMIN` 全课程 `canManageCourse/canTeach/canView`；教学团队教师 `canTeach`（含 `LEAD_TEACHER`、`TEACHER`、`ASSISTANT`）；`LEAD_TEACHER` `canManageCourse`；已选且课程 `PUBLISHED` 的 `STUDENT` `canAttempt/canView`；课程不存在时全 false。
- **对提案的补充**：接口额外提供 `String courseTitle(Long courseId)`，用于 `GET /api/v1/grades/me` 展示学员成绩所属课程名。该方法只读 `course.title`，不返回课程实体；属于对 B-05 的扩展，需 1.3.2 负责人确认。若课程模块后续提供正式课程摘要查询，应改为调用其接口。
- **边界**：课程表读取只发生在 `com.spm.course.service` 包内；`exam`、`grade` 包的 SQL 不直接查询课程表，跨模块协作通过注入 `CourseAccessService` 完成。
- **仍需课程模块负责**：完整的 `evaluate` 测试矩阵（普通 `TEACHER`、`ASSISTANT`、课程状态变更后复算等）、课程列表/详情/选课接口与课程侧的写操作权限校验。1.3.3 现有测试覆盖管理员、教学团队教师、已选/未选学生、草稿课程与未知课程等核心情形，见 `ExamGradeFlowIntegrationTest`。

## 1. 背景

1.3.3 的题库维护、组卷、测验创建、答卷查看、简答批改、成绩发布和教师端成绩查询都需要知道“当前用户对某门课程能做什么”；学员选课、作答和查成绩又需要知道“课程是否发布、是否已选”。这些事实属于 1.3.2，不能由 1.3.3 跨表 JOIN 或复制一份判断。

## 2. 建议接口（包 `com.spm.course.service`，由 1.3.2 提供实现，1.3.3 只读调用）

```java
package com.spm.course.service;

import java.util.List;

/** 值对象；roleCodes 取当前登录主体的角色码（STUDENT/TEACHER/ADMIN），不含 ROLE_ 前缀。 */
public record CourseAccessActor(Long userId, List<String> roleCodes) { }

/** 只读判断结果；不携带课程实体或教学团队成员明细，避免跨模块泄露内部数据。 */
public record CourseAccessDecision(
        boolean courseExists,
        boolean canManageCourse,
        boolean canTeach,
        boolean canView,
        boolean canAttempt) { }

public interface CourseAccessService {

    /**
     * @param courseId 课程主键，非空
     * @param actor    服务端由 UserPrincipal 构造，绝不接受前端传入 userId/roles
     */
    CourseAccessDecision evaluate(Long courseId, CourseAccessActor actor);

    /** 1.3.3 增补：成绩列表展示课程名；只读单列，不返回课程实体。待课程模块确认。 */
    String courseTitle(Long courseId);
}
```

可选的事务内重载（同一实现、只读）：`evaluateForUpdate` 不需要；写操作归属校验在同一事务内调用 `evaluate` 即可；跨模块不写对方表，不需要分布式事务。

## 3. 语义（按当前数据库事实计算，不缓存跨请求结果）

| 字段 | 为 true 的条件 |
|:---|:---|
| `courseExists` | `course.id = courseId` 存在（不论状态） |
| `canManageCourse` | `ADMIN`；或 `TEACHER` 且在该课程教学团队中角色为 `LEAD_TEACHER`（课程元数据、章节、团队全量替换等“负责人级”操作） |
| `canTeach` | `ADMIN`；或 `TEACHER` 且在该课程教学团队中（`LEAD_TEACHER`/`TEACHER`/`ASSISTANT` 均视为本课程教师，可维护题库、组卷、建测验、批改与发布） |
| `canView` | `ADMIN` 或 `canTeach`；或 `STUDENT` 且已选该课程且课程为 `PUBLISHED`（或按契约允许选课的可见状态） |
| `canAttempt` | `STUDENT` 且已选、课程为 `PUBLISHED`；`ADMIN` 不变更作答权限（通常为 false，除非后续契约明确管理员可试考） |

- 若 `courseExists=false`，其余字段恒为 false。
- 角色以服务端登录态/数据库角色为准；前端菜单或 `meta.roles` 只是展示限制。
- 课程模块负责这些事实并写测试；1.3.3 不实现影子规则。测验的 `ACTIVE`/时间窗/次数、成绩是否 `PUBLISHED` 等属于 1.3.3 自己的状态，仍由 1.3.3 在通过课程校验后再校验。

## 4. HTTP 状态与错误码口径（与 OpenAPI 统一）

1. **未登录/无效令牌 → 401（40101）**：由 Security 过滤链统一处理，与业务接口无关。
2. **入口角色不符 → 403（40301）**：例如学员调用仅教师/管理员可用的写接口，由 `@PreAuthorize("hasRole('TEACHER') or hasRole('ADMIN')")` 在进入业务前拒绝；这表示“接口不对该角色开放”，不泄露具体课程数据。
3. **资源不存在或按数据范围不可见 → 404（40401）**：统一消息“资源不存在或不可见”。教师调用写接口但不在该课程教学团队、学员访问未选或未发布课程、学员访问他人答卷/成绩、教师访问非本团队课程下的测验/试卷 → 一律 404，不返回 403 也不回显课程/试卷是否存在。
4. **资源可见且角色入口允许，但细粒度动作不够 → 403（40301）**：例如普通团队成员（`TEACHER`/`ASSISTANT`）可见本课程，但尝试编辑课程元数据或全量替换教学团队，需要 `canManageCourse`（`LEAD_TEACHER` 或 `ADMIN`）→ 403；或已选学员访问非 `ACTIVE` 测验等属于资源状态不允许的动作 → 按契约使用 403/409/422 中对应业务规则码（不混用 404 掩盖已知资源）。
5. **映射方法**：1.3.3 调用 `evaluate` 后：
   - `!courseExists || !requiredFlag`：如果当前用户是本课程教师（`canTeach=true`）但仅是“负责人级动作”不够，返回 403；否则统一抛 `BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见")`。
   - `canTeach` 为 true 但 `canManageCourse` 为 false 的写操作 → 403。
   - 管理员始终 `canManageCourse=true`、`canTeach=true`、`canView=true`，可查看与管理全部课程（B-07）。
6. 列表查询不走“先逐个 evaluate 再报错”：课程列表由 1.3.2 按数据范围过滤；1.3.3 的测验/题库列表先用 `courseId` evaluate，不可见直接 404，过滤结果不包含不可见课程。

## 5. 调用示例（1.3.3 侧）

```java
CourseAccessDecision access = courseAccessService.evaluate(
        courseId, new CourseAccessActor(principal.id(), principal.roles()));
if (!access.canTeach()) {
    throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
}
// 通过后才操作 exam/paper/question 等本模块表
```

负责人级操作（课程信息修改、团队替换）：

```java
if (!access.courseExists() || (!access.canTeach() && !access.canManageCourse())) {
    throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可见");
}
if (!access.canManageCourse()) {
    throw new BusinessException(ErrorCode.FORBIDDEN, "仅课程负责人或管理员可操作");
}
```

## 6. 测试约定（实现 PR 必须覆盖）

- 课程模块：`evaluate` 对不存在课程、ADMIN、LEAD_TEACHER、普通 TEACHER、ASSISTANT、已选学员、未选学员、未发布课程分别返回预期布尔值；团队/选课/课程状态变化后下一次 evaluate 反映最新数据库事实。
- 考试/成绩模块：未登录 401、学员调用教师写接口 403、外团队教师访问 404、本团队普通教师改课程元数据 403、负责人/管理员成功、学员访问他人答卷/未发布成绩 404；并验证实际没有跨模块直接查 `course*` 表的 SQL。
- 契约同步：OpenAPI 中“非本课程教师”若原写 403 应改为本口径的 404；管理员“被授权”表述统一改为“ADMIN 可管理全部课程”。

**当前进展**：1.3.3 已在 `ExamGradeFlowIntegrationTest` 覆盖 `ADMIN`、`LEAD_TEACHER`、已选且课程已发布学生、草稿课程学生不可作答、未知课程，以及外团队教师 404、学员写接口 403、测验列表按课程隔离；课程模块侧的完整矩阵仍待 1.3.2 实现与评审。

## 7. 待评审点

- 教学团队中的 `ASSISTANT` 是否与 `TEACHER` 同样拥有题库/组卷/批改权限（上表按“属于教学团队即可教学”暂定，若只允许 `TEACHER` 及以上，需要 1.3.2 改 `canTeach` 条件并写测试）。
- 已选但课程被下架的学员是否仍 `canView`（契约暂按只有已发布课程可作答；查询历史成绩是否保留另行确认，不影响本接口返回事实）。
