-- 2026-12-24 会话唯一性约束迁移（手动执行，不会被 spring.sql.init 自动执行）
-- 目标：
-- 1. 每个用户最多一条系统会话；
-- 2. 每个用户最多一条 ACTIVE 会话；
-- 3. 匿名会话（user_id = 0）不参与唯一约束。
--
-- 执行前先清理重复系统会话（保留每个用户最早的一条系统会话）：
-- DELETE FROM ai_chat_session
-- WHERE is_system_session = 1 AND user_id > 0
--   AND session_id NOT IN (
--       SELECT keep_id FROM (
--           SELECT MIN(session_id) AS keep_id
--           FROM ai_chat_session
--           WHERE is_system_session = 1 AND user_id > 0
--           GROUP BY user_id
--       ) t
--   );
-- 注意：若被删除的重复系统会话下已有消息/提示词/关键词，需先按 session_id 级联清理。
--
-- 执行前再确认没有同一用户多条 ACTIVE 会话：
-- SELECT user_id, COUNT(*) FROM ai_chat_session WHERE status = 1 AND user_id > 0 GROUP BY user_id HAVING COUNT(*) > 1;

ALTER TABLE `ai_chat_session`
    ADD COLUMN `system_user_id` BIGINT
        GENERATED ALWAYS AS (CASE WHEN `is_system_session` = 1 AND `user_id` > 0 THEN `user_id` ELSE NULL END) STORED
        COMMENT '系统会话唯一约束辅助列（每个用户仅一条系统会话）',
    ADD COLUMN `active_user_id` BIGINT
        GENERATED ALWAYS AS (CASE WHEN `status` = 1 AND `user_id` > 0 THEN `user_id` ELSE NULL END) STORED
        COMMENT '活跃会话唯一约束辅助列（每个用户仅一条活跃会话）',
    ADD UNIQUE INDEX `uk_user_system_session` (`system_user_id`),
    ADD UNIQUE INDEX `uk_user_active_session` (`active_user_id`);