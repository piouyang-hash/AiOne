-- [2026-05-19 21:39:14]
INSERT INTO user (password, email) VALUES (?, ?);;

-- [2026-05-19 21:39:14]
DELETE FROM ai_chat_session WHERE user_id = ?;;

-- [2026-05-19 21:39:14]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-19 21:39:14]
INSERT INTO user_profile (user_id, app_type, nickname, bio, avatar_url) VALUES (?, ?, ?, ?, ?);

-- [2026-05-19 21:39:14]
INSERT INTO user_feature_score (id, user_id, activity_score, favor_score, familiar_score) VALUES (?, ?, ?, ?, ?);

-- [2026-05-19 21:39:14]
INSERT INTO ai_emotion_real_state (id, user_id, like_value, activity_value, familiarity, is_valid) VALUES (?, ?, ?, ?, ?, ?);

-- [2026-05-19 21:39:14]
INSERT INTO user_ai_role_bind (id, user_id, role_id) VALUES (?, ?, ?);

-- [2026-05-19 21:39:14]
INSERT INTO ai_config ( user_id, active_chat_mode, split_ai_message ) VALUES ( ?, ?, ? );

-- [2026-05-20 16:54:25]
INSERT INTO user (password, email) VALUES (?, ?);;

-- [2026-05-20 16:54:25]
DELETE FROM ai_chat_session WHERE user_id = ?;;

-- [2026-05-20 16:54:25]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-20 16:54:25]
INSERT INTO user_profile (user_id, app_type, nickname, bio, avatar_url) VALUES (?, ?, ?, ?, ?);

-- [2026-05-20 16:54:26]
INSERT INTO user_feature_score (id, user_id, activity_score, favor_score, familiar_score) VALUES (?, ?, ?, ?, ?);

-- [2026-05-20 16:54:26]
INSERT INTO ai_emotion_real_state (id, user_id, like_value, activity_value, familiarity, is_valid) VALUES (?, ?, ?, ?, ?, ?);

-- [2026-05-20 16:54:26]
INSERT INTO user_ai_role_bind (id, user_id, role_id) VALUES (?, ?, ?);

-- [2026-05-20 16:54:26]
INSERT INTO ai_config ( user_id, active_chat_mode, split_ai_message ) VALUES ( ?, ?, ? );

-- [2026-05-20 16:54:26]
INSERT INTO ai_user_token_balance (user_id, type_id, total_consumed) VALUES (?, ?, ?);

-- [2026-05-20 16:54:26]
INSERT INTO ai_user_token_balance (user_id, type_id, total_consumed) VALUES (?, ?, ?);

-- [2026-05-20 16:54:26]
INSERT INTO ai_user_point_balance (user_id, total_point) VALUES (?, ?);

-- [2026-05-20 17:20:40]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-20 17:22:39]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-20 17:41:25]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-20 17:41:25]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:41:25]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-20 17:41:25]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:41:25]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-20 17:41:25]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-20 17:41:25]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-20 17:41:41]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-20 17:41:41]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-20 17:41:41]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-20 17:41:41]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-20 17:41:41]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:41:41]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-20 17:41:41]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:48:59]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-20 17:48:59]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:48:59]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-20 17:48:59]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:48:59]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-20 17:48:59]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-20 17:48:59]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-20 17:49:15]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-20 17:49:15]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-20 17:49:15]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-20 17:49:15]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-20 17:49:15]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 17:49:15]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-20 17:49:15]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 19:59:09]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-20 20:00:08]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-20 20:00:08]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 20:00:08]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-20 20:00:08]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 20:00:08]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-20 20:00:08]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-20 20:00:08]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-20 20:00:24]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-20 20:00:24]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-20 20:00:24]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-20 20:00:24]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-20 20:00:24]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 20:00:24]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-20 20:00:24]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-20 20:00:38]
INSERT INTO ai_recharge_order ( id, user_id, amount, point, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-20 20:01:55]
INSERT INTO ai_recharge_order ( id, user_id, amount, point, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-20 20:02:08]
INSERT INTO ai_recharge_order ( id, user_id, amount, point, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-20 20:39:42]
INSERT INTO ai_recharge_order ( id, user_id, amount, point, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 08:07:20]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-21 12:28:43]
INSERT INTO ai_recharge_order ( id, user_id, amount, point, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 12:33:58]
INSERT INTO ai_recharge_order ( id, user_id, amount, point, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 17:38:51]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 20:31:47]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 20:31:50]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 20:31:59]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 20:32:44]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 20:32:47]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 20:33:38]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 20:33:49]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 20:36:26]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 20:36:29]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 20:36:35]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 20:38:57]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 20:38:59]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 21:36:10]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 21:36:13]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 21:44:39]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 21:44:53]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-21 21:52:42]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-21 21:52:44]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 08:39:31]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:39:31]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:39:31]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:39:31]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:39:31]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 08:39:31]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:39:31]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 08:39:48]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 08:39:48]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:39:48]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 08:39:48]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:39:48]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:39:48]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:39:48]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:40:38]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:40:38]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:40:38]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:40:38]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:40:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 08:40:38]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:40:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 08:40:54]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 08:40:54]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:40:54]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 08:40:54]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:40:54]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:40:54]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:40:54]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:42:43]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:42:43]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:42:43]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:42:43]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:42:43]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 08:42:43]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:42:43]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 08:42:59]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 08:42:59]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:42:59]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 08:42:59]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:42:59]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:42:59]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:42:59]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:43:04]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:43:04]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:43:04]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:43:04]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:43:04]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 08:43:04]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:43:04]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 08:43:20]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 08:43:20]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 08:43:20]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 08:43:20]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 08:43:20]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 08:43:20]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 08:43:20]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:47:26]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 09:47:26]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:47:26]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 09:47:27]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:47:27]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 09:47:27]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 09:47:27]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 09:47:44]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 09:47:44]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 09:47:44]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 09:47:44]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 09:47:44]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:47:44]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 09:47:44]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:49:43]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 09:49:43]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:49:43]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 09:49:43]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:49:43]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 09:49:43]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 09:49:43]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 09:49:59]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 09:49:59]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 09:49:59]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 09:49:59]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 09:49:59]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:49:59]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 09:49:59]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 09:50:58]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 10:03:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 10:03:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:03:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 10:03:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:03:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 10:03:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 10:03:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 10:04:04]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 10:04:04]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 10:04:04]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 10:04:04]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 10:04:04]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:04:04]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 10:04:04]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:05:09]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 10:05:09]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:05:09]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 10:05:09]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:05:09]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 10:05:09]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 10:05:09]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 10:05:25]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 10:05:25]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 10:05:25]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 10:05:25]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 10:05:25]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:05:25]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 10:05:25]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:05:25]
INSERT INTO ai_chat_session_system_prompt (id, session_id, user_id, serial_number, system_prompt) VALUES (?, ?, ?, ?, ?);

-- [2026-05-22 10:17:38]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-22 10:17:38]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-22 10:17:38]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 10:17:38]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:17:38]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 10:17:38]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:17:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 10:17:38]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 10:17:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 10:17:55]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 10:17:55]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 10:17:55]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 10:17:55]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 10:17:55]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:17:55]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 10:17:55]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 10:18:08]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-22 10:18:10]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-22 11:14:22]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 11:17:41]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 16:03:30]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-22 16:03:31]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 16:03:35]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-22 16:04:01]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 16:10:43]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-22 16:11:04]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 16:11:06]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-22 16:20:25]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 16:21:16]
UPDATE ai_recharge_order SET status = ?, update_time = CURRENT_TIMESTAMP WHERE id = ? AND user_id = ? AND status = ?;

-- [2026-05-22 16:21:16]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 16:29:58]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 16:51:34]
INSERT INTO ai_recharge_order ( id, user_id, goods_id, business_type, status, pay_type, remark ) VALUES ( ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 17:25:09]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:25:09]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:09]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:25:09]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:09]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 17:25:09]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:25:09]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 17:25:18]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:25:18]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:18]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:25:18]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:18]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 17:25:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:25:18]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 17:25:18]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:25:18]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:18]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:25:18]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 17:25:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:25:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 17:25:34]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 17:25:34]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:25:34]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 17:25:34]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:25:34]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:25:34]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:25:34]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:33:18]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 17:47:31]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-22 17:48:04]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-22 17:48:10]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-22 17:50:53]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-22 17:58:53]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:58:53]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:58:53]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:58:53]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:58:53]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 17:58:53]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:58:53]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 17:59:02]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:59:02]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:59:02]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:59:02]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:59:02]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 17:59:02]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:59:02]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 17:59:02]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:59:02]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:59:02]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:59:02]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:59:02]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 17:59:02]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:59:02]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 17:59:18]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 17:59:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 17:59:18]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 17:59:18]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 17:59:18]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 17:59:18]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 17:59:18]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:05:54]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 18:05:54]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:05:54]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 18:05:54]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:05:54]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 18:05:54]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 18:05:54]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 18:06:02]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 18:06:02]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:06:02]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 18:06:02]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:06:02]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 18:06:02]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 18:06:02]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 18:06:03]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 18:06:03]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:06:03]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 18:06:03]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:06:03]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 18:06:03]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 18:06:03]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 18:06:18]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 18:06:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 18:06:19]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 18:06:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 18:06:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:06:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 18:06:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:16:59]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 18:17:02]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 18:17:02]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:17:02]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 18:17:02]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:17:02]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 18:17:02]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 18:17:02]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 18:17:18]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 18:17:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 18:17:19]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 18:17:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 18:17:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 18:17:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 18:17:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:34:44]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:35:14]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:35:14]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:35:14]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:35:14]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:35:14]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:35:14]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:35:14]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:35:30]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:35:30]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:35:30]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:35:30]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:35:30]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:35:30]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:35:30]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:37:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:37:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:37:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:37:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:37:56]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:37:56]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:56]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:37:56]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:56]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:37:56]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:37:56]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:37:56]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:37:56]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:56]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:37:56]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:37:56]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:37:56]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:37:56]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:38:12]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:38:12]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:38:12]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:38:12]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:38:12]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:38:12]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:38:12]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:04]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:41:04]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:04]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:41:04]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:04]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:41:04]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:41:04]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:41:13]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:41:13]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:13]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:41:13]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:13]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:41:13]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:41:13]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:41:13]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:41:13]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:13]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:41:13]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:13]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:41:13]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:41:13]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:41:28]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:41:28]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:41:28]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:41:28]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:41:29]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:41:29]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:41:29]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:32]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:59:32]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:32]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:59:32]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:32]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:59:32]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:59:32]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:59:41]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:59:41]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:41]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:59:41]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:41]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:59:41]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:59:41]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:59:41]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:59:41]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:41]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:59:41]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:41]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-22 19:59:41]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:59:41]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-22 19:59:57]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-22 19:59:57]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-22 19:59:57]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-22 19:59:57]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-22 19:59:57]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 19:59:57]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-22 19:59:57]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-22 20:06:59]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-22 20:07:09]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-22 21:20:22]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-22 21:20:25]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-23 17:24:26]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-24 13:44:51]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:48:42]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:48:44]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:48:45]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:49:40]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:49:40]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:49:40]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:49:41]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:49:41]
INSERT INTO rag_vector (vector) VALUES (?);

-- [2026-05-24 13:56:54]
INSERT INTO rag_vector (content, vector) VALUES (?, ?);

-- [2026-05-24 13:58:03]
INSERT INTO rag_vector (content, vector) VALUES (?, ?);

-- [2026-05-24 13:58:03]
INSERT INTO rag_vector (content, vector) VALUES (?, ?);

-- [2026-05-24 13:58:03]
INSERT INTO rag_vector (content, vector) VALUES (?, ?);

-- [2026-05-24 13:58:03]
INSERT INTO rag_vector (content, vector) VALUES (?, ?);

-- [2026-05-24 13:58:04]
INSERT INTO rag_vector (content, vector) VALUES (?, ?);

-- [2026-05-24 17:13:52]
INSERT INTO simulate_event_record ( record_id, sequence_id, event_code, location_code, actual_start, actual_end, default_duration, exec_status, version, seq_num ) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-24 18:15:19]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-24 18:15:20]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-24 18:15:21]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-24 18:15:23]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-24 19:30:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-24 19:30:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 19:30:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-24 19:30:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 19:30:19]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-24 19:30:19]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-24 19:30:19]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-24 19:30:37]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-24 19:30:37]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-24 19:30:37]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-24 19:30:38]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-24 19:30:38]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 19:30:38]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-24 19:30:38]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 19:35:32]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-24 20:47:30]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-24 20:47:33]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-24 20:48:01]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-24 20:48:01]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 20:48:01]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-24 20:48:01]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 20:48:01]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-24 20:48:01]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-24 20:48:01]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-24 20:53:07]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-24 20:53:07]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 20:53:07]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-24 20:53:07]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-24 20:53:07]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-24 20:53:07]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-24 20:53:08]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 12:29:30]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:29:30]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:29:30]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:29:30]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:29:30]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-25 12:29:30]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:29:30]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 12:29:35]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-25 12:29:35]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:29:35]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:29:35]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:29:35]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:29:35]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:29:35]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:30:45]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-25 12:30:45]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-25 12:30:45]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:30:45]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:30:45]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:30:45]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:30:45]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-25 12:30:45]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:30:45]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 12:30:51]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:31:01]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-25 12:31:01]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:31:01]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:31:01]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:31:01]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:31:01]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:31:01]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:36:36]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:36:36]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:36:36]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:36:36]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:36:36]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-25 12:36:36]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:36:36]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 12:36:37]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-25 12:36:37]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:36:37]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:36:37]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:36:37]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:36:37]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:36:37]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:27]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:37:27]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:27]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:37:27]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:27]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-25 12:37:27]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:37:27]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 12:37:28]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-25 12:37:28]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:37:28]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:37:28]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:37:28]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:28]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:37:28]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:41]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:37:41]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:41]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:37:41]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:41]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-25 12:37:41]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:37:41]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 12:37:42]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-25 12:37:42]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 12:37:42]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:37:42]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 12:37:42]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:37:42]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 12:37:42]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 12:50:34]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 12:52:00]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:52:03]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 12:52:05]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 12:59:06]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 12:59:30]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 12:59:36]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 12:59:53]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 12:59:59]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 13:00:00]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 13:02:49]
UPDATE ai_chat_session SET is_top = 1 - is_top, top_at = ? WHERE session_id = ? AND user_id = ? AND is_top = ? AND is_deleted = 0;;

-- [2026-05-25 13:02:52]
UPDATE ai_chat_session SET is_recycle = 1 - is_recycle -- 核心：0→1 / 1→0 切换回收站状态 WHERE session_id = ? AND user_id = ? -- userId是Integer，数据库BIGINT可兼容Integer AND is_recycle = ? -- 匹配新枚举的数值 AND is_deleted = 0; -- 新增：不操作系统逻辑删除的记录;

-- [2026-05-25 13:10:32]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-25 13:10:32]
UPDATE ai_chat_session SET status = 1 WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-25 13:10:32]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 13:10:32]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 13:10:32]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 13:10:32]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 13:10:32]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-25 13:10:32]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 13:10:32]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-25 13:10:37]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-25 13:10:37]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-25 13:10:37]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 13:10:37]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-25 13:10:37]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 13:10:37]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-25 13:10:37]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-25 13:19:44]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:51]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:54]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:55]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:55]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:56]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:56]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 13:19:56]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-05-25 16:18:13]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-25 20:55:57]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-25 21:05:18]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-26 19:25:17]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-26 19:25:17]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-26 19:25:17]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:25:17]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:25:17]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:25:17]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:25:17]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:25:17]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:25:17]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:25:33]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:25:33]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:25:33]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:25:33]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:25:33]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:25:33]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:25:33]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:28:27]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-26 19:28:27]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-26 19:28:27]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:28:27]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:28:27]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:28:27]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:28:27]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:28:27]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:28:27]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:29:37]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:29:37]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:29:37]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:29:37]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:29:37]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:29:37]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:29:37]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:29:38]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:29:38]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:29:38]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:29:38]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:29:38]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:29:38]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:29:38]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:30:28]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-26 19:30:39]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:30:39]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:30:39]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:30:39]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:30:39]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:30:39]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:30:39]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:30:46]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:30:46]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:30:46]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:30:46]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:30:46]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:30:46]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:30:46]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:31:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:31:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:31:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:31:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:31:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:31:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:31:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:31:52]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:31:52]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:31:52]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:31:52]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:31:52]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:31:52]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:31:52]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:33:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:33:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:33:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:33:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:33:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:33:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:33:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:33:56]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:33:56]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:33:56]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:33:56]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:33:56]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:33:56]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:33:56]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:41:09]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-26 19:41:09]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-26 19:41:09]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:41:09]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:41:09]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:41:09]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:41:09]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:41:09]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:41:09]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:41:25]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:41:25]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:41:25]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:41:25]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:41:25]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:41:25]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:41:25]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:18]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-05-26 19:50:18]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-05-26 19:50:18]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:50:18]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:18]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:50:18]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:50:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:50:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:50:19]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:50:19]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:50:19]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:50:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:50:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:50:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:46]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:50:46]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:46]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:50:46]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:46]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:50:46]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:50:46]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:50:47]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:50:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:50:47]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:50:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:50:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:50:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:50:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:55:38]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:55:38]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:55:38]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:55:38]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:55:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 19:55:38]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:55:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 19:55:54]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 19:55:54]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 19:55:54]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 19:55:54]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 19:55:54]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 19:55:54]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 19:55:54]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 20:16:13]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 20:16:17]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 20:16:17]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 20:16:17]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 20:16:17]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 20:16:17]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-26 20:16:17]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 20:16:17]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-26 20:16:33]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-26 20:16:33]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-26 20:16:33]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 20:16:33]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-26 20:16:33]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 20:16:33]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-26 20:16:33]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-26 20:38:49]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 20:39:00]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 20:39:02]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-26 20:39:04]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-28 20:04:07]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 20:04:08]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 20:04:08]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 20:04:08]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 20:04:08]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-28 20:04:08]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 20:04:08]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-28 20:04:11]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-05-28 20:04:24]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-28 20:04:24]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 20:04:24]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-28 20:04:24]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 20:04:24]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 20:04:24]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 20:04:24]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:14:48]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:14:48]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:14:48]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:14:48]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:14:48]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-28 21:14:48]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:14:48]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-28 21:15:04]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-28 21:15:04]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:15:04]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-28 21:15:04]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:15:04]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:15:04]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:15:04]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:16:44]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:16:44]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:16:44]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:16:44]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:16:45]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-28 21:16:45]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:16:45]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-28 21:16:46]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-28 21:16:46]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:16:46]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-28 21:16:46]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:16:46]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:16:46]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:16:46]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:17:55]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:17:55]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:17:55]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:17:55]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:17:55]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-28 21:17:55]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:17:55]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-28 21:18:05]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-28 21:18:05]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:18:05]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-28 21:18:05]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:18:05]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:18:05]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:18:05]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:21:18]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:21:18]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:21:18]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:21:18]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:21:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-05-28 21:21:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:21:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-05-28 21:21:37]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-05-28 21:21:37]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-05-28 21:21:37]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-05-28 21:21:37]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-05-28 21:21:37]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-05-28 21:21:37]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-05-28 21:21:37]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:03]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-06-03 20:53:03]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-06-03 20:53:03]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:53:03]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:03]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:53:03]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:03]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 20:53:03]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:53:03]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 20:53:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:53:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:53:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:19]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 20:53:19]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 20:53:19]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:53:19]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 20:53:19]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:53:19]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 20:53:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:53:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:53:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:19]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:53:19]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:19]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:53:19]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:19]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 20:53:19]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:53:19]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 20:53:35]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 20:53:35]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:53:35]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 20:53:35]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:53:35]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:35]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:53:35]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:56]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:53:56]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:56]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:53:56]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:53:56]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 20:53:56]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:53:56]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 20:54:04]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:54:04]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:54:04]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:54:04]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:54:04]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 20:54:04]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:54:04]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 20:54:04]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:54:04]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:54:04]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:54:05]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:54:05]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 20:54:05]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:54:05]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 20:54:20]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 20:54:20]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 20:54:20]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 20:54:20]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 20:54:20]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 20:54:20]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 20:54:20]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:06]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:04:11]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:11]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:11]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:11]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:11]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 21:04:11]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:11]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 21:04:20]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:20]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:20]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:20]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:20]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 21:04:20]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:20]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:04:20]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:20]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:20]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:20]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:20]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 21:04:20]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:20]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 21:04:36]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:36]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:36]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:36]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:36]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 21:04:36]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:36]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 21:04:36]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:04:36]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:36]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:04:36]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:36]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:36]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:36]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:36]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:36]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:36]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:36]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:36]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 21:04:36]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:36]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 21:04:52]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 21:04:52]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:04:52]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:04:52]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:04:52]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:04:52]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:04:52]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:34]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:26:37]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:26:37]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:37]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:26:38]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 21:26:38]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:26:38]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 21:26:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:26:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:26:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:47]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 21:26:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:26:47]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:26:47]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:26:47]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:47]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:26:47]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:26:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-03 21:26:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:26:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-03 21:27:03]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-03 21:27:03]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-03 21:27:03]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-03 21:27:03]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-03 21:27:03]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-03 21:27:03]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-03 21:27:03]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 11:33:36]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-04 12:57:03]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-04 12:57:42]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-06-04 14:09:30]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-06-04 17:49:06]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-04 17:49:06]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:49:06]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-04 17:49:06]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:49:06]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-04 17:49:06]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-04 17:49:06]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-04 17:49:23]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-04 17:49:23]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-04 17:49:23]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-04 17:49:23]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-04 17:49:23]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:49:23]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-04 17:49:23]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:49:45]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-04 17:49:45]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:49:45]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-04 17:49:45]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:49:45]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-04 17:49:45]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-04 17:49:45]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-04 17:50:01]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-04 17:50:01]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-04 17:50:01]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-04 17:50:02]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-04 17:50:02]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:50:02]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-04 17:50:02]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:51:15]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-04 17:51:15]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:51:15]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-04 17:51:15]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:51:15]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-04 17:51:15]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-04 17:51:15]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-04 17:51:31]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-04 17:51:31]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-04 17:51:31]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-04 17:51:31]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-04 17:51:31]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 17:51:31]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-04 17:51:31]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-04 19:02:39]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 13:55:10]
INSERT INTO user (password, email) VALUES (?, ?);;

-- [2026-06-20 13:55:10]
INSERT INTO tg_user_chat_rel (user_id, chat_id, session_uuid) VALUES (?, ?, ?);

-- [2026-06-20 13:55:10]
DELETE FROM ai_chat_session WHERE user_id = ?;;

-- [2026-06-20 13:55:10]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-06-20 13:55:10]
INSERT INTO user_profile (user_id, app_type, nickname, bio, avatar_url) VALUES (?, ?, ?, ?, ?);

-- [2026-06-20 13:55:10]
INSERT INTO user_feature_score (id, user_id, activity_score, favor_score, familiar_score) VALUES (?, ?, ?, ?, ?);

-- [2026-06-20 13:55:10]
INSERT INTO ai_emotion_real_state (id, user_id, like_value, activity_value, familiarity, is_valid) VALUES (?, ?, ?, ?, ?, ?);

-- [2026-06-20 13:55:10]
INSERT INTO user_ai_role_bind (id, user_id, role_id) VALUES (?, ?, ?);

-- [2026-06-20 13:55:10]
INSERT INTO ai_config ( user_id, active_chat_mode, split_ai_message ) VALUES ( ?, ?, ? );

-- [2026-06-20 13:55:11]
INSERT INTO ai_user_token_balance (user_id, type_id, total_consumed) VALUES (?, ?, ?);

-- [2026-06-20 13:55:11]
INSERT INTO ai_user_token_balance (user_id, type_id, total_consumed) VALUES (?, ?, ?);

-- [2026-06-20 13:55:11]
INSERT INTO ai_user_point_balance (user_id, total_point) VALUES (?, ?);

-- [2026-06-20 13:56:39]
UPDATE tg_user_chat_rel SET chat_id = ? WHERE user_id = ?;

-- [2026-06-20 13:56:39]
UPDATE tg_user_chat_rel SET session_uuid = ? WHERE user_id = ?;

-- [2026-06-20 13:58:29]
UPDATE tg_user_chat_rel SET chat_id = ? WHERE user_id = ?;

-- [2026-06-20 13:58:29]
UPDATE tg_user_chat_rel SET session_uuid = ? WHERE user_id = ?;

-- [2026-06-20 15:07:07]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-06-20 15:07:07]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-06-20 15:11:16]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:11:16]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:11:16]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:11:16]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:11:16]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:11:16]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:11:16]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:11:31]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:11:31]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:11:31]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:11:31]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:11:31]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:11:31]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:11:31]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:12:56]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:12:56]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:12:56]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:12:56]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:12:56]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:12:56]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:12:56]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:13:05]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:13:05]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:13:05]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:13:05]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:13:05]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:13:05]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:13:05]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:13:05]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:13:05]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:13:05]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:13:05]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:13:05]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:13:05]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:13:05]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:13:20]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:13:20]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:13:20]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:13:20]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:13:20]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:13:20]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:13:20]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:17:18]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:17:18]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:17:18]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:17:18]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:17:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:17:18]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:17:18]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:17:23]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:17:23]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:17:23]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:17:23]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:17:23]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:17:23]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:17:23]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:27:06]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:27:06]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:27:06]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:27:06]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:27:06]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:27:06]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:27:06]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:27:10]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:27:10]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:27:10]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:27:11]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:27:11]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:27:11]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:27:11]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:31:20]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:31:20]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:31:20]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:31:20]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:31:20]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:31:20]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:31:20]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:32:13]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:32:13]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:32:13]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:32:13]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:32:13]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:32:13]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:32:13]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:36:13]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:36:13]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:36:13]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:36:13]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:36:13]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-06-20 15:36:13]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:36:13]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-06-20 15:36:14]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-06-20 15:36:14]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-06-20 15:36:14]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-06-20 15:36:14]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-06-20 15:36:14]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-06-20 15:36:14]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-06-20 15:36:15]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-11-01 17:08:38]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-11-01 17:08:39]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-11-01 17:08:39]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-11-01 17:08:39]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-11-01 17:08:41]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-11-01 17:12:26]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-11-01 17:14:12]
UPDATE ai_user_point_balance SET total_point = ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ?;

-- [2026-11-01 17:14:12]
INSERT INTO ai_user_point_record (record_id, user_id, change_type, change_amount, change_way, before_point, after_point, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-11-01 17:14:12]
UPDATE ai_user_token_balance SET total_consumed = total_consumed + ?, update_time = CURRENT_TIMESTAMP WHERE user_id = ? AND type_id = ?;

-- [2026-11-01 17:14:12]
INSERT INTO ai_user_token_record (record_id, user_id, type_id, change_type, change_amount, change_way, before_consumed, after_consumed, remark, create_time) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW());

-- [2026-11-01 17:14:12]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-11-01 17:14:12]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-11-01 17:14:12]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 20:54:47]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-12-20 20:54:47]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-12-20 20:54:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 20:54:47]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 20:54:47]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 20:54:51]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 20:54:51]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 20:54:51]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 20:55:05]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-12-20 20:55:05]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-12-20 20:55:05]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 20:55:05]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 20:55:05]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 20:55:09]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 20:55:09]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 20:55:09]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 20:58:24]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-12-20 20:58:24]
UPDATE ai_chat_session SET status = 1 WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-12-20 20:58:24]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 20:58:24]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 20:58:24]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 20:58:28]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 20:58:28]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 20:58:28]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 21:13:35]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 21:13:40]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 21:13:40]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 21:13:40]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 21:13:44]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 21:13:44]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 21:13:44]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 21:23:31]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-12-20 21:23:32]
UPDATE ai_config SET split_ai_message = 1 - split_ai_message WHERE user_id = ?;

-- [2026-12-20 21:23:33]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-12-20 21:23:35]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-12-20 21:23:36]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-12-20 21:23:52]
UPDATE ai_config SET active_chat_mode = 1 - active_chat_mode WHERE user_id = ?;

-- [2026-12-20 21:35:17]
UPDATE ai_chat_session SET status = 0 WHERE user_id = ? AND is_recycle = 0 AND is_deleted = 0;

-- [2026-12-20 21:35:17]
INSERT IGNORE INTO ai_chat_session (session_id, session_uuid, user_id, chat_title, status, is_system_session, is_deleted, is_recycle, role_id, last_message_content) VALUES ( ?, ?, ?, ?, ?, IFNULL(?, 0), 0, 0, IFNULL(?, 1), ? );

-- [2026-12-20 21:35:17]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 21:35:17]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 21:35:17]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 21:35:21]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 21:35:21]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 21:35:21]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 21:35:36]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 21:36:06]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 21:36:06]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 21:36:06]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 21:36:10]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 21:36:10]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 21:36:10]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 21:42:57]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 23:11:18]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 23:17:54]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 23:17:54]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 23:17:54]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 23:17:55]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 23:17:55]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 23:17:55]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 23:18:45]
UPDATE ai_chat_session SET normal_unread_count = 0, split_unread_count = 0 WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

-- [2026-12-20 23:22:54]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, ?, ?, ?, ? );

-- [2026-12-20 23:22:54]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 23:22:54]
INSERT IGNORE INTO ai_chat_message (message_id, session_id, parent_msg_id, task_id, user_id, role, content, split_content, is_temp, sort_timestamp) VALUES ( ?, ?, ?, ?, ?, ?, '[AI_STREAM_PLACEHOLDER]', ?, 1, IFNULL(?, 0) );

-- [2026-12-20 23:22:55]
UPDATE ai_chat_message SET content = ?, sort_timestamp = ?, is_temp = 0, split_content = ? WHERE message_id = ? AND session_id = ? AND user_id = ?;

-- [2026-12-20 23:22:55]
UPDATE ai_chat_session SET last_message_content = ?, update_time = NOW() -- 新增：同步更新更新时间字段（仅此处更新） WHERE user_id = ? AND session_id = ? AND is_recycle = 0 AND is_deleted = 0; -- 新增：排除系统逻辑删除的记录;

-- [2026-12-20 23:22:55]
UPDATE ai_chat_session SET normal_unread_count = ?, split_unread_count = ? WHERE session_id = ? AND user_id = ? AND is_deleted = 0;;

