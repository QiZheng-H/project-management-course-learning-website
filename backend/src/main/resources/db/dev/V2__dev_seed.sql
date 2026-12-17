-- 仅由 dev / test 环境的 Flyway locations 加载；生产环境不加载 db/dev，因此不会写入演示账号。
-- 演示口令仅写在 README，本脚本只存 BCrypt 哈希（strength=10），每个账号使用独立盐。

INSERT INTO sys_user (username, password_hash, display_name, email, enabled) VALUES
    ('admin01', '$2a$10$YAS7aXTJANVyW0qxWZDEtuskGo7vYi8IOh6wPdrfyT3ds1fwK165K', '演示管理员', 'admin01@spm.local', TRUE);

INSERT INTO sys_user (username, password_hash, display_name, email, enabled, created_by) VALUES
    ('teacher01', '$2a$10$x4Rp2xqq8/iJ382nkpVRKuV.ZvYvHTgYltRvTxgA6Zm/gUB/Atqcu', '演示教师', 'teacher01@spm.local', TRUE,
        (SELECT id FROM sys_user WHERE username = 'admin01')),
    ('student01', '$2a$10$jUUUGhNJPjBr/qJkehadEOySoPPBELbSoFtvA8UwHR/vorkOYNhWq', '演示学员', 'student01@spm.local', TRUE,
        (SELECT id FROM sys_user WHERE username = 'admin01'));

UPDATE sys_user
SET created_by = (SELECT id FROM sys_user WHERE username = 'admin01'),
    updated_by = (SELECT id FROM sys_user WHERE username = 'admin01')
WHERE username = 'admin01';

INSERT INTO sys_user_role (user_id, role_id, created_by, updated_by)
SELECT u.id, r.id, admin.id, admin.id
FROM sys_user u
JOIN sys_role r ON r.role_code = 'ADMIN'
CROSS JOIN sys_user admin
WHERE u.username = 'admin01' AND admin.username = 'admin01';

INSERT INTO sys_user_role (user_id, role_id, created_by, updated_by)
SELECT u.id, r.id, admin.id, admin.id
FROM sys_user u
JOIN sys_role r ON r.role_code = 'TEACHER'
CROSS JOIN sys_user admin
WHERE u.username = 'teacher01' AND admin.username = 'admin01';

INSERT INTO sys_user_role (user_id, role_id, created_by, updated_by)
SELECT u.id, r.id, admin.id, admin.id
FROM sys_user u
JOIN sys_role r ON r.role_code = 'STUDENT'
CROSS JOIN sys_user admin
WHERE u.username = 'student01' AND admin.username = 'admin01';
