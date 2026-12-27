package org.myfx.controls.aione.AiService.service.facade;

/**
 * AI业务服务接口
 * 【重要注释】：不要在其他类中注入该服务的实例，避免造成循环依赖！
 * 仅允许该服务单方面注入其他Service（如订单、用户、调度等业务Service）处理业务逻辑。
 */
public interface AiService {

    /**
     * 公共AI对话（无需登录，无用户关联）
     * @param msg 用户输入的对话消息
     * @return AI返回的内容
     */
    String handlePublicAiChat(String msg);

    /**
     * 用户AI对话（重载：关联会话ID，便于追踪对话链路）
     * @param msg 用户输入的对话消息
     * @param sessionId 对话会话ID（用于日志追踪/会话上下文关联）
     * @return AI返回的内容
     */
    String respondToUserPureChatWithMemory(String msg, Long sessionId);

    /**
     * 与主模型聊天（关联会话ID，便于追踪对话链路）
     * @param msg 用户输入的对话消息
     * @param sessionId 对话会话ID（用于日志追踪/会话上下文关联）
     * @return AI返回的内容
     */
    String chatWithMainModel(String msg, Long sessionId);

    /**
     * 与事件驱动模型聊天（关联会话ID，便于追踪对话链路）
     * @param msg 用户输入的对话消息
     * @param sessionId 对话会话ID（用于日志追踪/会话上下文关联）
     * @return AI返回的内容
     */
    String chatWithEDModel(String msg, Long sessionId);

}