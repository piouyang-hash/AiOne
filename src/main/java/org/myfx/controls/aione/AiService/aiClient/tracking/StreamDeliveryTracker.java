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
 * 流式任务实际交付内容追踪器。
 * 记录真正通过取消闸门、即将写入 Redis / 推送给前端的可见内容；
 * 当后续分片被拦截时，供 ConversationStoreAdvisor 按“所见即所存”落库，避免数据库保存未展示的完整原文。
 */
public class StreamDeliveryTracker {

    private final StringBuilder deliveredContent = new StringBuilder();
    private final List<Map<String, Object>> deliveredSegments = new ArrayList<>();
    private boolean truncated = false;

    /**
     * 记录一个已放行的内容分片（结束帧、错误帧不记录内容）
     */
    public synchronized void recordChunk(ChatChunkDTO chunk) {
        if (chunk == null || Boolean.TRUE.equals(chunk.getIsEnd()) || Boolean.TRUE.equals(chunk.getIsError())) {
            return;
        }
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

    /**
     * 标记后续有分片被取消闸门拦截，说明当前落库内容必须截断为已交付内容
     */
    public synchronized void markTruncated() {
        this.truncated = true;
    }

    public synchronized boolean isTruncated() {
        return truncated;
    }

    public synchronized String getDeliveredContent() {
        return deliveredContent.toString();
    }

    public synchronized String getDeliveredSplitContentJson() {
        return TextSplitterUtils.generateJsonFromList(new ArrayList<>(deliveredSegments));
    }
}