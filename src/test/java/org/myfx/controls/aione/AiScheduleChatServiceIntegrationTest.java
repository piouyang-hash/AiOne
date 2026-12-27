package org.myfx.controls.aione;

import org.junit.jupiter.api.Test;
import org.myfx.controls.aione.AiService.dto.AiInternalChatDTO;
import org.myfx.controls.aione.AiService.service.base.ai_chat_db.AiChatSessionService;
import org.myfx.controls.aione.AiService.service.facade.AiScheduleChatService;
import org.myfx.controls.aione.SimulatorGameService.service.SimulatorGameService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 主动消息统一入口集成测试：使用测试账号 1001，不触碰 2 号账号。
 * 主模型切到 mock，只验证“唯一主动入口 -> 队列 -> 流式链路 -> 落库”闭环。
 */
@SpringBootTest(properties = {
        "llm.purposes.main=mock",
        "simulator-game.enabled=true",
        "simulator-game.http-enabled=false",
        "simulator-game.out-dir=target/simulator-game-smoke",
        "simulator-game.reset=true",
        "spring.sql.init.mode=never"
})
class AiScheduleChatServiceIntegrationTest {

    private static final int TEST_USER_ID = 1001;

    @Autowired
    private AiScheduleChatService aiScheduleChatService;

    @Autowired
    private AiChatSessionService aiChatSessionService;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SimulatorGameService simulatorGameService;

    @Test
    void simulatorEngine_shouldStartAndExposeStatus() {
        assertTrue(simulatorGameService.isEnabled(), "小世界服务应启用");
        Map<String, Object> status = simulatorGameService.status();
        assertNotNull(status, "小世界状态不能为空");
        assertEquals(Boolean.TRUE, status.get("ok"), "小世界引擎应正常启动");
    }

    @Test
    void triggerAiActiveMessage_withTestAccount_shouldStoreHiddenTriggerAndAiReply() throws Exception {
        String sessionUuid = UUID.randomUUID().toString();
        Long sessionId = aiChatSessionService.createUserChatSession(TEST_USER_ID, sessionUuid, 1);
        assertNotNull(sessionId, "测试账号会话创建失败");
        assertTrue(aiChatSessionService.checkSessionIsActive(TEST_USER_ID, sessionId), "测试会话应为激活状态");

        String eventId = "evt-it-" + UUID.randomUUID();
        String briefText = "清晨，豆包在家吃早饭；人有点低落、挺孤单的；外面下雪，挺冷的，想顺嘴跟他提一句。";

        AiInternalChatDTO dto = new AiInternalChatDTO();
        dto.setUserId(TEST_USER_ID);
        // sessionUuid 留空，验证“自动取当前激活会话”
        dto.setEventId(eventId);
        dto.setSource("INTEGRATION_TEST");
        dto.setMessage(briefText);

        String taskId = aiScheduleChatService.triggerAiActiveMessage(dto);
        assertNotNull(taskId, "主动消息应返回任务ID");

        // 同一个 eventId 重复触发应返回同一个任务ID，不重复提交
        String duplicateTaskId = aiScheduleChatService.triggerAiActiveMessage(dto);
        assertEquals(taskId, duplicateTaskId, "重复 eventId 应命中幂等");

        MessageResult result = waitForBothMessages(taskId, Duration.ofSeconds(30));
        assertNotNull(result, "等待AI回复超时，taskId=" + taskId);
        assertEquals(3, result.triggerRole(), "主动触发任务书应落库为 SPRINGBOOT(3) 隐藏角色");
        assertEquals(briefText, result.triggerContent(), "隐藏触发消息内容应与任务书一致");
        assertTrue(result.assistantContent() != null && !result.assistantContent().isBlank(),
                "AI主动回复内容不应为空");
        assertTrue(!result.assistantContent().contains("AI_STREAM_PLACEHOLDER"),
                "AI主动回复占位符应已被回填");
    }

    private MessageResult waitForBothMessages(String taskId, Duration timeout) throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            Integer triggerRole = null;
            String triggerContent = null;
            String assistantContent = null;
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(
                         "SELECT role, content, is_temp FROM ai_chat_message WHERE task_id = ? ORDER BY create_time, message_id")) {
                ps.setString(1, taskId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int role = rs.getInt("role");
                        String content = rs.getString("content");
                        if (role == 3) {
                            triggerRole = role;
                            triggerContent = content;
                        } else if (role == 2 && rs.getInt("is_temp") == 0
                                && content != null && !content.isBlank()
                                && !"[AI_STREAM_PLACEHOLDER]".equals(content)) {
                            assistantContent = content;
                        }
                    }
                }
            }
            if (triggerRole != null && triggerContent != null && assistantContent != null) {
                return new MessageResult(triggerRole, triggerContent, assistantContent);
            }
            Thread.sleep(300);
        }
        return null;
    }

    private record MessageResult(int triggerRole, String triggerContent, String assistantContent) {
    }
}