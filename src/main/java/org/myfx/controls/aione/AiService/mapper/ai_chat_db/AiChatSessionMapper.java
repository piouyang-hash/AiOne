package org.myfx.controls.aione.AiService.mapper.ai_chat_db;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.myfx.controls.aione.AiService.entity.ai_chat_db.AiChatSession;

import java.util.List;

/**
 * AI对话会话主表Mapper接口
 *
 * @author xxx
 */
@Mapper
public interface AiChatSessionMapper {

    /**
     * 按用户ID查询系统级别（is_system_session=1）的会话（仅1条，不区分是否活跃，无则返回null）
     * 同一用户应只有一条系统会话，由数据库唯一约束保证
     * @param userId 用户ID
     * @return 系统级别会话（null=无）
     */
    AiChatSession selectSystemSessionByUser(
            @Param("userId") Integer userId
    );

    /**
     * 按用户ID+会话ID查询status=1的活跃会话（仅1条，无则返回null）
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @return 活跃会话（null=无）
     */
    AiChatSession selectActiveSessionByUserAndSession(
            @Param("userId") Integer userId,
            @Param("sessionId") Long sessionId
    );

    /**
     * 检查指定用户是否有任意活跃会话（status=1）
     * @param userId 用户ID
     * @return 符合条件的会话数（0=无，≥1=有）
     */
    int checkUserHasActiveSession(@Param("userId") Integer userId);

    /**
     * 检查指定用户+指定会话是否为活跃状态（status=1）
     * @param userId 用户ID
     * @param sessionId 会话ID
     * @return 1=活跃，0=非活跃/不存在
     */
    int checkSessionIsActive(
            @Param("userId") Integer userId,
            @Param("sessionId") Long sessionId
    );

    /**
     * 根据用户ID查询当前激活的会话（仅返回1条激活的会话）
     * @param userId 用户ID
     * @return 激活的会话实体（无激活会话则返回null）
     */
    AiChatSession selectActiveSessionByUserId(@Param("userId") Integer userId);

    /**
     * 批量查询多个用户的激活会话
     * @param userIds 用户ID列表
     * @return 会话列表
     */
    List<AiChatSession> selectActiveSessionByUserIds(@Param("userIds") List<Integer> userIds);

    /**
     * 按用户ID批量修改会话状态为0（关闭）
     * @param userId 用户ID（Integer类型，0=匿名）
     * @return 影响行数
     */
    int updateStatusToClosedByUserId(@Param("userId") Integer userId);

    /**
     * 按用户ID+会话ID精准修改会话状态为1（活跃）
     * @param userId 用户ID（Integer类型，0=匿名）
     * @param sessionId 会话ID
     * @return 影响行数
     */
    int updateStatusToActiveByUserAndSession(
            @Param("userId") Integer userId,
            @Param("sessionId") Long sessionId
    );

    /**
     * 根据userId和sessionId更新会话最后一条消息内容
     * @param userId 归属用户ID
     * @param sessionId 会话ID（主键）
     * @param lastMessageContent 最后一条消息内容（预览用）
     * @return 影响行数
     */
    int updateSessionByUserIdAndSessionId(
            @Param("userId") Integer userId,
            @Param("sessionId") Long sessionId,
            @Param("lastMessageContent") String lastMessageContent
    );

    /**
     * 插入会话（幂等：存在则忽略）
     */
    int insertIgnore(AiChatSession session);

    /**
     * 切换会话置顶状态（0↔1）
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @param currentIsTop 当前置顶状态
     * @param topAt 置顶时间戳（置顶传毫秒值，取消置顶传null）
     * @return 影响行数
     */
    int toggleTopStatusBySessionIdAndUserId(
            @Param("sessionId") Long sessionId,
            @Param("userId") Integer userId,
            @Param("currentIsTop") Integer currentIsTop,
            @Param("topAt") Long topAt
    );

    /**
     * 查询会话（按sessionId+userId）
     * @param sessionId 会话ID
     * @param userId 用户ID
     * @return 会话信息（null=无匹配数据）
     */
    AiChatSession selectBySessionIdAndUserId(
            @Param("sessionId") Long sessionId,
            @Param("userId") Integer userId);

    /**
     * 查询会话（按sessionUuid+userId）
     * @param sessionUuid 会话UUID
     * @param userId 用户ID
     * @return 会话信息（null=无匹配数据）
     */
    AiChatSession selectBySessionUuidAndUserId(
            @Param("sessionUuid") String sessionUuid,
            @Param("userId") Integer userId);

    /**
     * 批量根据sessionUuid数组和userId查询会话
     * @param sessionUuids 会话UUID集合
     * @param userId 用户ID
     * @return 会话列表
     */
    List<AiChatSession> selectBySessionUuidsAndUserId(
            @Param("sessionUuids") List<String> sessionUuids,
            @Param("userId") Integer userId
    );

    /**
     * 查询会话（仅按sessionUuid）
     * @param sessionUuid 会话UUID
     * @return 会话信息（null=无匹配数据）
     */
    AiChatSession selectBySessionUuid(
            @Param("sessionUuid") String sessionUuid);

    /**
     * 按用户ID查询会话列表
     * @param userId 用户ID
     * @return 会话列表（无数据返回空列表）
     */
    List<AiChatSession> selectListByUserId(@Param("userId") Integer userId);

    /**
     * 按用户ID查询所有会话
     * @param userId 用户ID（Integer类型）
     * @return 该用户的所有会话列表（无数据返回空列表）
     */
    List<AiChatSession> SelectUserAllSessions(@Param("userId") Integer userId);

    /**
     * 物理删除1：按userId+sessionId删除创建时间<5分钟的会话
     * @param userId 用户ID（Integer类型）
     * @param sessionId 会话ID
     * @return 影响行数（0=无数据，1=删除成功）
     */
    int physicalDeleteByUserIdAndCreateTimeLess5Min(
            @Param("userId") Integer userId,
            @Param("sessionId") Long sessionId
    );

    /**
     * 物理删除2：按userId+sessionId删除单个会话
     * @param userId 用户ID（Integer类型）
     * @param sessionId 会话ID
     * @return 影响行数
     */
    int deleteBySessionIdAndUserId(
            @Param("userId") Integer userId,
            @Param("sessionId") Long sessionId
    );

    /**
     * 物理删除3：按userId+sessionId集合批量删除会话
     * @param userId 用户ID（Integer类型）
     * @param sessionIds 会话ID集合
     * @return 影响行数
     */
    int batchDeleteByUserIdAndSessionIds(
            @Param("userId") Integer userId,
            @Param("sessionIds") List<Long> sessionIds
    );

    /**
     * 物理删除：按userId删除该用户下所有会话（注册初始化/账号注销等场景）
     * @param userId 用户ID（Integer类型）
     * @return 影响行数（0=无数据，>0=物理删除的条数）
     */
    int physicalDeleteAllByUserId(@Param("userId") Integer userId);
}