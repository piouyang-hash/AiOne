package org.myfx.controls.aione.AiService.llm.channel;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * 本地假模型（Mock AI）：不走网络，当前所有用途（main / summary / tool / test）都路由到它。
 * <ul>
 *   <li>call()：直接返回一段模拟回复</li>
 *   <li>stream()：按字流式吐出同一段回复，用于测试流式 / 切句 / WebSocket 推送链路</li>
 * </ul>
 * 回复内容来自 replyFile 指向的 txt 文件，<b>每次调用都重新读一次</b>，改文件保存后下一条消息立即生效，
 * 不需要重新编译或重启。文件不存在 / 为空 / 读不出来时用内置兜底文案。
 */
@Slf4j
public class MockChatModel implements ChatModel {

    /** 流式输出时每个字的间隔 */
    private static final Duration STREAM_DELAY = Duration.ofMillis(1);

    /** 回复文件缺失或为空时的兜底文案 */
    private static final String FALLBACK_REPLY = "（Mock AI 模拟回复）你好，我是当前运行的本地假模型，还没有接真正的 AI。所有消息现在都走我，每次回复都从 mock-ai-reply.txt 里实时读取。你可以在程序运行的时候直接改这个文件，保存之后下一条消息就会生效，不用重新编译，也不用重启后端。";

    /** 回复文本文件路径（来自配置 llm.models.mock.reply-file） */
    private final String replyFile;

    /** 测试副本专用：用于触发空回复/流异常/末尾延迟分支，不改变正常文本行为 */
    private static final String TEST_EMPTY_MARKER = "__EMPTY__";
    private static final String TEST_ERROR_MARKER = "__ERROR__";
    /** 前缀标记：先输出一段内容，再在流中途抛异常，用于测试“已输出部分内容后失败” */
    private static final String TEST_ERROR_AFTER_PREFIX = "__ERROR_AFTER__";
    /** 前缀标记：吐出全部内容后延迟 300ms 再完成，用于测试“取消时下一帧正好是 END” */
    private static final String TEST_TAIL_DELAY_PREFIX = "__TAIL_DELAY__";
    private static final Duration TEST_TAIL_DELAY = Duration.ofMillis(300);
    /** 前缀标记：开始输出前延迟 800ms，用于测试“AI 还没输出任何内容就被取消” */
    private static final String TEST_START_DELAY_PREFIX = "__START_DELAY__";
    private static final Duration TEST_START_DELAY = Duration.ofMillis(800);

    public MockChatModel(String replyFile) {
        this.replyFile = replyFile;
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        String text = normalizeText(loadReply());
        if (TEST_EMPTY_MARKER.equals(text)) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(""))));
        }
        if (TEST_ERROR_MARKER.equals(text)) {
            throw new RuntimeException("MockChatModel test error");
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return Flux.defer(() -> {
            String raw = loadReply();
            boolean startDelay = raw.startsWith(TEST_START_DELAY_PREFIX);
            if (startDelay) {
                raw = raw.substring(TEST_START_DELAY_PREFIX.length()).stripLeading();
            }
            boolean tailDelay = raw.startsWith(TEST_TAIL_DELAY_PREFIX);
            String text = normalizeText(raw);
            if (TEST_EMPTY_MARKER.equals(text)) {
                return Flux.empty();
            }
            if (TEST_ERROR_MARKER.equals(text)) {
                return Flux.error(new RuntimeException("MockChatModel test error"));
            }
            Flux<ChatResponse> content = Flux.fromStream(text.codePoints().mapToObj(cp -> new String(Character.toChars(cp))))
                    .delayElements(STREAM_DELAY)
                    .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk)))));
            if (raw.startsWith(TEST_ERROR_AFTER_PREFIX)) {
                String partial = raw.substring(TEST_ERROR_AFTER_PREFIX.length()).stripLeading();
                Flux<ChatResponse> prefix = Flux.fromStream(partial.codePoints().mapToObj(cp -> new String(Character.toChars(cp))))
                        .delayElements(STREAM_DELAY)
                        .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk)))));
                return prefix.concatWith(Flux.error(new RuntimeException("MockChatModel test error after partial content")));
            }
            if (startDelay) {
                content = Mono.delay(TEST_START_DELAY).thenMany(content);
            }
            if (tailDelay) {
                content = content.concatWith(Mono.delay(TEST_TAIL_DELAY).thenMany(Flux.<ChatResponse>empty()));
            }
            return content;
        });
    }

    private String normalizeText(String text) {
        if (text.startsWith(TEST_TAIL_DELAY_PREFIX)) {
            return text.substring(TEST_TAIL_DELAY_PREFIX.length()).stripLeading();
        }
        return text;
    }

    /**
     * 实时读取回复文件；UTF-8 读取并去掉 BOM 和首尾空白。
     */
    private String loadReply() {
        if (replyFile == null || replyFile.isBlank()) {
            return FALLBACK_REPLY;
        }
        try {
            String text = Files.readString(Path.of(replyFile), StandardCharsets.UTF_8).replace("\uFEFF", "").strip();
            if (!text.isEmpty()) {
                return text;
            }
            log.warn("Mock AI 回复文件内容为空，使用内置兜底文案: {}", replyFile);
        } catch (Exception e) {
            log.warn("读取 Mock AI 回复文件失败（{}），使用内置兜底文案: {}", replyFile, e.getMessage());
        }
        return FALLBACK_REPLY;
    }
}