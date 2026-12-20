package org.myfx.controls.aione.TgService.service;

import org.myfx.controls.aione.TgService.entity.TgUserChatRel;


public interface TgUserChatRelService {

    /**
     * 新建用户绑定，自动生成UUIDv4会话标识
     * @param userId 业务用户ID
     * @param chatId TG会话ID
     */
    void bindUserChat(Integer userId, Long chatId);

    /**
     * 新建用户绑定，自定义传入会话UUID
     * @param userId 业务用户ID
     * @param chatId TG会话ID
     * @param sessionUuid AI会话唯一UUID
     */
    void bindUserChat(Integer userId, Long chatId, String sessionUuid);

    /**
     * 仅传入chatId绑定（待实现，参数逻辑后续补充）
     * @param chatId TG会话ID
     */
    void bindUserChat(Long chatId);

    /**
     * 解除用户绑定（按chatId删除）
     * @param chatId TG会话ID
     */
    void unbindByChatId(Long chatId);

    /**
     * 根据chatId查找绑定信息
     * @param chatId TG会话ID
     * @return 绑定记录
     */
    TgUserChatRel findByChatId(Long chatId);

    /**
     * 根据userId获取chatId
     */
    Long getChatIdByUserId(Integer userId);

    /**
     * 根据chatId获取绑定的AI会话UUID
     * @param chatId TG聊天ID
     * @return sessionUuid
     */
    String getSessionUuidByChatId(Long chatId);
}