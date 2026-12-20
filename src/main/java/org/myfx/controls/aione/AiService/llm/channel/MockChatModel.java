package org.myfx.controls.aione.AiService.llm.channel;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;

/**
 * 本地假模型（Mock AI）：不走网络，当前所有用途（main / summary / tool / test）都路由到它。
 * <ul>
 *   <li>call()：直接返回一段模拟回复（引用最后一条用户消息）</li>
 *   <li>stream()：按字流式吐出同一段回复，用于测试流式 / 切句 / WebSocket 推送链路</li>
 * </ul>
 */
public class MockChatModel implements ChatModel {

    /** 流式输出时每个字的间隔 */
    private static final Duration STREAM_DELAY = Duration.ofMillis(50);

    /** 引用用户消息时最多保留的字数，避免回复过长 */
    private static final int ECHO_MAX_LENGTH = 60;

    @Override
    public ChatResponse call(Prompt prompt) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(reply(prompt)))));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        String text = reply(prompt);
        return Flux.fromStream(text.chars().mapToObj(c -> String.valueOf((char) c)))
                .delayElements(STREAM_DELAY)
                .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk)))));
    }

    /**
     * 生成模拟回复：引用最后一条用户消息（过长则截断），没有用户消息则返回固定文案。
     */
    private String reply(Prompt prompt) {
        String userText = lastUserText(prompt);
        if (userText == null || userText.isBlank()) {
            return "（Mock AI）这是一条本地模拟回复。";
        }
        String echo = userText.replaceAll("\\s+", " ").trim();
        if (echo.length() > ECHO_MAX_LENGTH) {
            echo = echo.substring(0, ECHO_MAX_LENGTH) + "…";
        }
        return "（Mock AI）收到你的消息：「" + echo + "」。这是一条本地假模型生成的模拟回复。";
    }

    private String lastUserText(Prompt prompt) {
        if (prompt == null || prompt.getInstructions() == null) {
            return null;
        }
        String result = null;
        for (Message message : prompt.getInstructions()) {
            if (message.getMessageType() == MessageType.USER) {
                result = message.getText();
            }
        }
        return result;
    }
}