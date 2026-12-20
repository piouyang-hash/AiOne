package org.myfx.controls.aione.TgService.mapper;

import org.myfx.controls.aione.TgService.entity.TgUserChatRel;
import org.apache.ibatis.annotations.Param;

/**
 * TG用户Chat关联Mapper
 */
public interface TgUserChatRelMapper {

    /**
     * 新增用户绑定
     * @param rel 绑定实体
     * @return 影响行数
     */
    int insert(TgUserChatRel rel);

    /**
     * 根据chatId解除绑定（删除）
     * @param chatId TG会话ID
     * @return 影响行数
     */
    int deleteByChatId(@Param("chatId") Long chatId);

    /**
     * 根据chatId查询完整绑定记录
     * @param chatId TG会话ID
     * @return 绑定实体
     */
    TgUserChatRel selectByChatId(@Param("chatId") Long chatId);

    /**
     * 根据chatId仅查询sessionUuid
     * @param chatId TG会话ID
     * @return AI会话UUID
     */
    String selectSessionUuidByChatId(@Param("chatId") Long chatId);

    /**
     * 根据userId查询绑定记录
     */
    TgUserChatRel selectByUserId(@Param("userId") Integer userId);

    /**
     * 根据userId更新chatId
     */
    int updateChatIdByUserId(@Param("userId") Integer userId, @Param("newChatId") Long newChatId);

    /**
     * 根据userId更新绑定的sessionUuid
     */
    int updateSessionUuidByUserId(@Param("userId") Integer userId, @Param("newSessionUuid") String newSessionUuid);
}