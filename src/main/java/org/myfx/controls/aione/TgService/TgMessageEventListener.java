package org.myfx.controls.aione.TgService;

import jakarta.annotation.Resource;
import org.myfx.controls.aione.AiService.dto.AiChatDTO;
import org.myfx.controls.aione.AiService.service.facade.ChatTaskService;
import org.myfx.controls.aione.ServiceCommon.utils.SnowflakeGenerator;
import org.myfx.controls.aione.TgService.entity.TgUserChatRel;
import org.myfx.controls.aione.TgService.entity.event.TelegramMessageReceivedEvent;
import org.myfx.controls.aione.TgService.service.TgUserChatRelService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public class TgMessageEventListener {

    @Resource
    private TgUserChatRelService tgUserChatRelService;

    @Resource
    private ChatTaskService chatTaskService;

    /**
     * 监听TG普通文本消息事件，组装AiChatDTO调用AI对话入队方法
     */
    @EventListener(TelegramMessageReceivedEvent.class)
    public void onTelegramMessageEvent(TelegramMessageReceivedEvent event) {
        Long chatId = event.getChatId();
        String userText = event.getMessage();

        // 1、根据chatId查询绑定记录，拿到userId、sessionUuid
        TgUserChatRel rel = tgUserChatRelService.findByChatId(chatId);
        if (rel == null) {
            // 理论上onUpdateReceived已经执行bindUserChat(chatId)，不会为空，兜底判断
            return;
        }
        Integer userId = rel.getUserId();
        String sessionUuid = rel.getSessionUuid();

        // 2、组装AiChatDTO，补齐所有必填字段
        AiChatDTO aiChatDTO = new AiChatDTO();
        // 基础会话用户信息
        aiChatDTO.setUserId(userId);
        aiChatDTO.setSessionUuid(sessionUuid);
        aiChatDTO.setMessage(userText);
        // 系统自动生成字段
        String taskId = UUID.randomUUID().toString();
        aiChatDTO.setTaskId(taskId);
        Long userMsgId = SnowflakeGenerator.generateId();
        aiChatDTO.setUserMessageId(userMsgId);
        aiChatDTO.setUserSendTimestamp(System.currentTimeMillis());
        // 业务标记
        aiChatDTO.setIsActiveMessage(Boolean.FALSE);
        // 角色默认1
        aiChatDTO.setRoleId(1);

        // 3、调用AI消息入队核心方法
        chatTaskService.addAiChatTaskToQueue(aiChatDTO);
    }
}