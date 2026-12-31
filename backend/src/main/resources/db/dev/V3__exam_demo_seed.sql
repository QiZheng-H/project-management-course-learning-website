-- 仅 dev/test 加载的在线小测验演示数据；生产环境不加载本目录。
-- 该迁移由 1.3.3 测试与成绩模块使用，提供课程、教学团队、选课、题库、固化试卷和 ACTIVE 测验。

INSERT INTO course (course_code, title, summary, description, status, created_by, updated_by)
SELECT 'SPM-DEMO', '软件项目管理（演示课程）', '用于在线小测验与成绩发布闭环演示',
       'SPM-8 在线学习平台演示课程', 'PUBLISHED', t.id, t.id
FROM sys_user t WHERE t.username = 'teacher01';

INSERT INTO course_teaching_team (course_id, user_id, team_role, created_by, updated_by)
SELECT c.id, t.id, 'LEAD_TEACHER', t.id, t.id
FROM course c CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND t.username = 'teacher01';

INSERT INTO course_enrollment (course_id, student_id, created_by, updated_by)
SELECT c.id, s.id, s.id, s.id
FROM course c CROSS JOIN sys_user s
WHERE c.course_code = 'SPM-DEMO' AND s.username = 'student01';

INSERT INTO question (
    course_id, question_type, choice_mode, stem, reference_answer, default_score, analysis,
    status, created_by, updated_by
)
SELECT c.id, 'CHOICE', 'SINGLE', '范围基准不包括下列哪一项？', NULL, 10.00,
       '范围基准包括范围说明书、WBS 与 WBS 字典。', 'ACTIVE', t.id, t.id
FROM course c CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND t.username = 'teacher01';

INSERT INTO question (
    course_id, question_type, choice_mode, stem, reference_answer, default_score, analysis,
    status, created_by, updated_by
)
SELECT c.id, 'CHOICE', 'MULTIPLE', '下列哪些属于项目进度管理过程？', NULL, 10.00,
       '定义活动、排列活动顺序、估算持续时间、制定进度计划和控制进度均属于进度管理。',
       'ACTIVE', t.id, t.id
FROM course c CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND t.username = 'teacher01';

INSERT INTO question (
    course_id, question_type, choice_mode, stem, reference_answer, default_score, analysis,
    status, created_by, updated_by
)
SELECT c.id, 'SHORT_ANSWER', NULL, '简述 WBS 的 100% 原则。', '同一层级各子项之和应完整覆盖上一级全部工作范围，不遗漏、不重复。',
       10.00, '简答题必须由教师人工批改。', 'ACTIVE', t.id, t.id
FROM course c CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND t.username = 'teacher01';

INSERT INTO question_option (question_id, option_key, option_text, is_correct, sort_order, created_by, updated_by)
SELECT q.id, 'A', '范围说明书', FALSE, 0, t.id, t.id
FROM question q JOIN course c ON c.id = q.course_id
CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND q.stem = '范围基准不包括下列哪一项？' AND t.username = 'teacher01';

INSERT INTO question_option (question_id, option_key, option_text, is_correct, sort_order, created_by, updated_by)
SELECT q.id, 'B', '仅项目章程', TRUE, 1, t.id, t.id
FROM question q JOIN course c ON c.id = q.course_id
CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND q.stem = '范围基准不包括下列哪一项？' AND t.username = 'teacher01';

INSERT INTO question_option (question_id, option_key, option_text, is_correct, sort_order, created_by, updated_by)
SELECT q.id, 'C', 'WBS 字典', FALSE, 2, t.id, t.id
FROM question q JOIN course c ON c.id = q.course_id
CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND q.stem = '范围基准不包括下列哪一项？' AND t.username = 'teacher01';

INSERT INTO question_option (question_id, option_key, option_text, is_correct, sort_order, created_by, updated_by)
SELECT q.id, v.option_key, v.option_text, v.is_correct, v.sort_order, t.id, t.id
FROM question q JOIN course c ON c.id = q.course_id
CROSS JOIN sys_user t
CROSS JOIN (
    SELECT 'A' AS option_key, '定义活动' AS option_text, TRUE AS is_correct, 0 AS sort_order
    UNION ALL SELECT 'B', '排列活动顺序', TRUE, 1
    UNION ALL SELECT 'C', '控制成本', FALSE, 2
    UNION ALL SELECT 'D', '制定进度计划', TRUE, 3
) v
WHERE c.course_code = 'SPM-DEMO' AND q.stem = '下列哪些属于项目进度管理过程？' AND t.username = 'teacher01';

INSERT INTO paper (
    course_id, title, description, total_score, status, created_by, updated_by
)
SELECT c.id, 'SPM-8 小测演示试卷', '用于演示选择题自动评分、简答题人工批改与成绩发布',
       30.00, 'DRAFT', t.id, t.id
FROM course c CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND t.username = 'teacher01';

INSERT INTO paper_ratio_rule (paper_id, metric, question_type, target_ratio, created_by, updated_by)
SELECT p.id, 'QUESTION_COUNT', 'CHOICE', 0.6667, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷' AND t.username = 'teacher01';

INSERT INTO paper_ratio_rule (paper_id, metric, question_type, target_ratio, created_by, updated_by)
SELECT p.id, 'QUESTION_COUNT', 'SHORT_ANSWER', 0.3333, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷' AND t.username = 'teacher01';

INSERT INTO paper_ratio_rule (paper_id, metric, question_type, target_ratio, created_by, updated_by)
SELECT p.id, 'SCORE', 'CHOICE', 0.6667, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷' AND t.username = 'teacher01';

INSERT INTO paper_ratio_rule (paper_id, metric, question_type, target_ratio, created_by, updated_by)
SELECT p.id, 'SCORE', 'SHORT_ANSWER', 0.3333, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷' AND t.username = 'teacher01';

INSERT INTO paper_question (
    paper_id, question_id, question_type, choice_mode, stem_snapshot, reference_answer_snapshot,
    options_snapshot, score, sort_order, created_by, updated_by
)
SELECT p.id, q.id, 'CHOICE', 'SINGLE', q.stem, NULL,
       '[{"optionKey":"A","optionText":"范围说明书","isCorrect":false,"sortOrder":0},{"optionKey":"B","optionText":"仅项目章程","isCorrect":true,"sortOrder":1},{"optionKey":"C","optionText":"WBS 字典","isCorrect":false,"sortOrder":2}]',
       10.00, 0, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id
JOIN question q ON q.course_id = c.id
CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷'
  AND q.stem = '范围基准不包括下列哪一项？' AND t.username = 'teacher01';

INSERT INTO paper_question (
    paper_id, question_id, question_type, choice_mode, stem_snapshot, reference_answer_snapshot,
    options_snapshot, score, sort_order, created_by, updated_by
)
SELECT p.id, q.id, 'CHOICE', 'MULTIPLE', q.stem, NULL,
       '[{"optionKey":"A","optionText":"定义活动","isCorrect":true,"sortOrder":0},{"optionKey":"B","optionText":"排列活动顺序","isCorrect":true,"sortOrder":1},{"optionKey":"C","optionText":"控制成本","isCorrect":false,"sortOrder":2},{"optionKey":"D","optionText":"制定进度计划","isCorrect":true,"sortOrder":3}]',
       10.00, 1, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id
JOIN question q ON q.course_id = c.id
CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷'
  AND q.stem = '下列哪些属于项目进度管理过程？' AND t.username = 'teacher01';

INSERT INTO paper_question (
    paper_id, question_id, question_type, choice_mode, stem_snapshot, reference_answer_snapshot,
    options_snapshot, score, sort_order, created_by, updated_by
)
SELECT p.id, q.id, 'SHORT_ANSWER', NULL, q.stem, q.reference_answer,
       NULL, 10.00, 2, t.id, t.id
FROM paper p JOIN course c ON c.id = p.course_id
JOIN question q ON q.course_id = c.id
CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷'
  AND q.stem = '简述 WBS 的 100% 原则。' AND t.username = 'teacher01';

INSERT INTO exam (
    course_id, paper_id, title, description, start_at, end_at, duration_minutes,
    status, created_by, updated_by
)
SELECT c.id, p.id, '项目范围与进度小测', '演示测验：选择题自动判分，简答题需教师批改并发布成绩',
       NULL, NULL, 30, 'ACTIVE', t.id, t.id
FROM course c JOIN paper p ON p.course_id = c.id CROSS JOIN sys_user t
WHERE c.course_code = 'SPM-DEMO' AND p.title = 'SPM-8 小测演示试卷' AND t.username = 'teacher01';
