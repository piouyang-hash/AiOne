package org.myfx.controls.aione.AiService.llm;

/**
 * 模型通道调用异常（通道不可用、超时、返回错误等）。
 */
public class LlmChannelException extends RuntimeException {

    public LlmChannelException(String message) {
        super(message);
    }

    public LlmChannelException(String message, Throwable cause) {
        super(message, cause);
    }
}