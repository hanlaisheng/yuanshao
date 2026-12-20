-- 掌勺服务端 · 清理测试残留账号（SQL 版，供有 sqlite3 命令行的运维使用）
-- 等价于 tools/cleanup_test_accounts.php
-- ★ 执行前务必先备份：
--   php backup.php --db=/站点/zhuoshao/data/zhuoshao.sqlite --out=/私有路径/掌勺备份 --keep=30
-- 用法：sqlite3 /站点/zhuoshao/data/zhuoshao.sqlite < cleanup_test_accounts.sql

BEGIN IMMEDIATE;

-- 先看看会删哪些（只读输出）
SELECT '将要删除的账号' AS step, id, username, email, created FROM users WHERE username GLOB 'zs_test_*';

DELETE FROM tokens WHERE uid IN (SELECT id FROM users WHERE username GLOB 'zs_test_*');
DELETE FROM sync   WHERE uid IN (SELECT id FROM users WHERE username GLOB 'zs_test_*');
DELETE FROM users  WHERE username GLOB 'zs_test_*';

COMMIT;

-- 复核：下面两条都应返回 0
SELECT '剩余测试账号数' AS check_name, COUNT(*) AS n FROM users WHERE username GLOB 'zs_test_*';
SELECT '孤立令牌数' AS check_name, COUNT(*) AS n FROM tokens WHERE uid NOT IN (SELECT id FROM users);
SELECT '孤立同步数' AS check_name, COUNT(*) AS n FROM sync WHERE uid NOT IN (SELECT id FROM users);