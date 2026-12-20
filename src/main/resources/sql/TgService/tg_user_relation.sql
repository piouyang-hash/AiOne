CREATE TABLE IF NOT EXISTS tg_user_chat_rel
(
    id          BIGINT AUTO_INCREMENT COMMENT '主键自增ID',
    user_id     INT    NOT NULL COMMENT '业务系统用户ID',
    chat_id     BIGINT NOT NULL COMMENT 'Telegram聊天ID',
    session_uuid  CHAR(36) NOT NULL COMMENT 'AI会话唯一UUID',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_user_id (user_id),
    UNIQUE KEY uk_chat_id (chat_id),
    UNIQUE KEY uk_session_uuid (session_uuid),
    PRIMARY KEY (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4 COMMENT 'TG用户与ChatId关联表';

SELECT * FROM tg_user_chat_rel;