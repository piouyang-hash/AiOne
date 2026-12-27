package org.myfx.controls.aione.AiService.aiClient.tracking;

import org.myfx.controls.aione.AiService.aiClient.advisor.dto.ChatStreamContentMetaVO;
import org.myfx.controls.aione.AiService.aiClient.advisor.dto.ChatStreamMetaDTO;
import org.myfx.controls.aione.AiService.dto.ChatChunkDTO;
import org.myfx.controls.aione.AiService.utils.TextSplitterUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 单个流式任务的流控与交付账本。
 *
 * 职责：
 * 1. 取消状态机：RUNNING -> GRACE（取消后允许最多两个内容分片收尾）-> STOPPED。
 * 2. 达到收尾上限时通知外层 takeUntil 立即取消上游订阅，真正停止模型继续产出。
 * 3. 记录真正放行给前端的可见分片，供取消场景按“前端所见即落库内容”保存。
 */
public class StreamFlowController {

    /** 取消后允许继续交付的内容分片数（不含 END / error 帧） */
    public static final int POST_CANCEL_CHUNKS = 2;

    private enum State {
        RUNNING,
        GRACE,
        STOPPED
    }

    private State state = State.RUNNING;
    private int remainingAfterCancel = 0;
    private boolean truncated = false;
    private boolean endDelivered = false;

    private final StringBuilder deliveredContent = new StringBuilder();
    private final List<Map<String, Object>> deliveredSegments = new ArrayList<>();

    /**
     * 收到取消信号：从 RUNNING 进入 GRACE，给旧回复留出最多两个分片自然收尾。
     * 重复取消幂等。
     */
    public synchronized void requestCancel() {
        if (state == State.RUNNING) {
            state = State.GRACE;
            remainingAfterCancel = POST_CANCEL_CHUNKS;
        }
    }

    /**
     * 预置取消/截断预算：用于任务在排队期间已经被后续用户消息顶掉、但尚未开始生成的场景。
     * 任务启动时就视为处于取消收尾态，最多再放行 maxSentences 个内容句，随后立即停止上游。
     * 若模型回复本身不足 maxSentences 句，会自然结束，不会额外补取消帧。
     */
    public synchronized void presetCancellationBudget(int maxSentences) {
        if (maxSentences <= 0) {
            throw new IllegalArgumentException("maxSentences 必须大于 0");
        }
        if (state == State.RUNNING) {
            state = State.GRACE;
            remainingAfterCancel = maxSentences;
        }
    }

    /**
     * 切句层每产出一个内容句子前调用：判断该句子是否允许交付。
     * 取消后的第 POST_CANCEL_CHUNKS 个内容分片允许通过，通过后状态变为 STOPPED，
     * 切句层的 takeUntil 会在该分片下发后立即取消上游模型订阅，避免模型继续生成下一个完整句子。
     */
    public synchronized boolean tryAllowContentSentence() {
        if (state == State.RUNNING) {
            return true;
        }

        if (state == State.GRACE && remainingAfterCancel > 0) {
            remainingAfterCancel--;
            if (remainingAfterCancel == 0) {
                state = State.STOPPED;
                truncated = true;
            }
            return true;
        }

        // 兜底：正常流程下 takeUntil 会在第 2 个收尾分片后立即取消上游，不应再走到这里
        state = State.STOPPED;
        truncated = true;
        return false;
    }

    /**
     * 外层流每交付一个帧时调用：记录实际送达前端的可见内容与结束帧状态。
     */
    public synchronized void recordDeliveredChunk(ChatChunkDTO chunk) {
        if (chunk == null) {
            return;
        }
        if (Boolean.TRUE.equals(chunk.getIsEnd())) {
            endDelivered = true;
            return;
        }
        if (Boolean.TRUE.equals(chunk.getIsError())) {
            return;
        }
        recordDeliveredContent(chunk);
    }

    /**
     * 供 takeUntil 在放行第 2 个收尾分片后立即取消上游模型订阅。
     */
    public synchronized boolean shouldStopUpstream() {
        return state == State.STOPPED;
    }

    public synchronized boolean isCancelled() {
        return state != State.RUNNING;
    }

    public synchronized boolean isTruncated() {
        return truncated;
    }

    public synchronized boolean isEndDelivered() {
        return endDelivered;
    }

    public synchronized String getDeliveredContent() {
        return deliveredContent.toString();
    }

    public synchronized String getDeliveredSplitContentJson() {
        return TextSplitterUtils.generateJsonFromList(new ArrayList<>(deliveredSegments));
    }

    private void recordDeliveredContent(ChatChunkDTO chunk) {
        String text = extractText(chunk.getContent());
        if (text == null || text.isEmpty()) {
            return;
        }
        deliveredContent.append(text);

        Map<String, Object> segment = new HashMap<>();
        segment.put("content", text);
        segment.put("timestamp", System.currentTimeMillis());
        deliveredSegments.add(segment);
    }

    private String extractText(Object content) {
        if (content instanceof ChatStreamMetaDTO meta) {
            return meta.getAiReplyContent();
        }
        if (content instanceof ChatStreamContentMetaVO vo) {
            return vo.getAiReplyContent();
        }
        if (content instanceof String text) {
            return text;
        }
        return null;
    }
}