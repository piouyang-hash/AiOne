# AI 会话请求流程

> 说明范围：当前前端“发送消息 → 后端排队 → AI 流式生成 → 落库 → WebSocket 推送到网页”的完整链路。
> 当前状态：主模型走 Mock AI（读取 `AiOne/mock-ai-reply.txt`），Telegram 推送与机器人注册已暂时关闭，仅保留网页端。

## 一、参与者与关键文件

| 位置 | 文件 / 类 | 作用 |
| --- | --- | --- |
| 前端 | `src/components/AiSession/AiChat/AIChat.vue` | 发送入口，负责创建用户等待消息、记录任务 |
| 前端 | `src/services/ai_chat.service.js` | 组装请求参数、解析流式分片 |
| 前端 | `src/api/ai_chat/ai_chat.api.js` | 调用 `POST /ai/chat/send`、`POST /ai/chat/stop` |
| 前端 | `src/stores/aiMessageReceiver.js` | 复用全局 WebSocket 接收 `AI_PUSH`，更新消息状态 |
| 后端 | `AiService/controller/AiChatController.java` | 唯一正式聊天控制器 |
| 后端 | `AiService/service/facade/impl/ChatTaskServiceImpl.java` | 任务入队、排队、取消、队列执行 |
| 后端 | `AiService/utils/AiChatQueueRedisUtil.java` | Redis List 队列操作 |
| 后端 | `AiService/service/facade/impl/FluxChatServiceImpl.java` | AI 流式调用、Redis 缓存、WebSocket 推送、落库 |
| 后端 | `AiService/service/facade/ChatTaskService.java` | 队列执行与流式任务接口 |
| 后端 | `ConnectService/dto/WebSocketMessage.java` | WebSocket 统一消息体（`AI_PUSH`） |

## 二、总流程

```text
前端 AIChat.vue
  │  handleAIInputSendMessage()
  ▼
POST /ai/chat/send
  │  校验 JWT、限流、参数校验
  ▼
AiChatController.sendChatMessage()
  │  生成 taskId，补 userId / userMessageId / 时间戳
  │  立即返回 sessionUuid:taskId:userMessageId
  ▼
ChatTaskServiceImpl.addAiChatTaskToQueue()
  │  取消当前执行中的旧任务
  │  新任务入 Redis 队列
  ▼
执行队列（同一用户+会话串行）
  │  Redisson 分布式锁
  ▼
FluxChatServiceImpl.newStreamChatWithStorageAndPushAndTelegram()
  │  调用主模型客户端开始流式生成
  ▼
Advisor 链（会话前置、角色/人设、摘要、模板、Token、落库、切分等）
  │
  ▼
ChatChunkDTO 分片流
  ├─ 写入 Redis 流式缓存：ai:chat:stream:{sessionUuid}:{taskId}
  ├─ WebSocket 推送给前端（AI_PUSH）
  ├─ 落库（ConversationStoreAdvisor / TokenCountingAdvisor）
  └─ 结束帧推送，前端结束任务
```

## 三、前端发送阶段

1. 用户在聊天页输入内容，`AIChat.vue` 调用 `handleAIInputSendMessage({ content, sessionUuid })`。
2. 前端激活当前会话，滚动到底部。
3. 调用 `sendChatMessage(content, sessionUuid)`，实际请求：

```http
POST /ai/chat/send
Content-Type: application/json
Authorization: Bearer <token>
Origin: http://localhost:5175

{
  "message": "你好",
  "sessionUuid": "ce4e20e5-d016-49ac-9410-570816b19042",
  "roleId": 1
}
```

4. 后端返回 `AppResponse<String>`，其中 `data` 是：

```text
{resSessionUuid}:{taskId}:{userMessageId}
```

5. 前端拆分出三个值，并创建“用户等待消息”和会话任务记录：

```js
aiMessageStore.createUserWaitingMessage(sessionUuid, content, taskId, userMessageId)
aiMessageTaskStore.addSessionTask(sessionUuid, taskId)
```

## 四、后端接收与入队

入口类：`AiService.controller.AiChatController`

### 1. 发送接口

`POST /ai/chat/send` → `sendChatMessage(AiChatDTO)`

处理步骤：

1. `@CheckJwt`：认证用户，`UserContext.getUserId()` 取当前用户 ID。
2. `@RateLimit(seconds = 60, maxCount = 10)`：发送频率限制。
3. 生成 `taskId = UUID.randomUUID()`。
4. 如果前端没有传 `userMessageId`，用雪花算法自动生成。
5. 补 `userSendTimestamp`、`isActiveMessage = false`。
6. 调用 `chatTaskService.addAiChatTaskToQueue(aiChatDTO)`。
7. 立刻返回 `sessionUuid:taskId:userMessageId`，此时还没开始生成 AI 内容。

### 2. 停止接口

`POST /ai/chat/stop` → `stopChatMessage(StopAiChatDTO)`

入参为 `sessionUuid`、`taskId`，后端按：

```text
uniqueKey = sessionUuid + ":" + taskId
```

查找 `CHAT_CANCELLER_MAP` 中的取消信号器并发出取消信号。当前任务不会立刻硬中断，而是“再生成 1 个分片后终止”，并发送取消结束帧。

## 五、队列与串行控制

入口类：`ChatTaskServiceImpl`

### 1. 会话唯一键

```text
userSessionKey = userId + ":" + sessionUuid
```

### 2. 新消息到来时

`addAiChatTaskToQueue()` 中：

1. 调用 `cancelCurrentTaskIfRunning(userSessionKey)`：
   - 如果该用户当前会话已有任务在执行，发送取消信号；
   - 使用 `CANCEL_LOCK_MAP` 防止同一会话同时执行多次取消；
   - 不等待任务结束，立即继续。
2. 把新任务写入 Redis 队列尾部。
3. 检查 `CURRENT_EXECUTING_TASK`：
   - 如果当前已有任务执行中：只入队，等待当前任务自然结束；
   - 如果当前没有任务：启动 `executeChatQueueReactive(userId, sessionUuid)`。

### 3. Redis 队列

`AiChatQueueRedisUtil`：

- 队列 Key：`ai:chat:queue:{userId}:{sessionUuid}`
- 数据结构：Redis List，FIFO 先进先出
- 过期时间：2 小时
- 执行前 `peekFirstTask` 只读取不删除
- 成功执行完才 `removeFirstTask`（`leftPop`）删除队首
- 队列长度可通过 `getQueueSize` 检查

### 4. 分布式锁和串行消费

`executeChatQueueReactive()`：

- 锁 Key：`lock:ai:chat:queue:{userId}:{sessionUuid}`
- 使用 Redisson 的 `RLockReactive`
- 抢锁成功后进入 `processQueue()`
- 队列任务通过 `expand()` 递归处理，直到队列为空
- 所有任务处理完后：
  - 释放 Redisson 锁
  - 清理 `CURRENT_EXECUTING_TASK`
  - 记录“所有任务处理完毕，清理状态”

## 六、单任务执行

`executeSingleTask()` 从队首读取 `AiChatQueueTask`，还原成 `AiChatDTO`，调用：

```java
startAiStreamChatTask(dto)
```

内部逻辑：

1. 生成 `uniqueKey = sessionUuid + ":" + taskId`。
2. 注册取消信号器 `CHAT_CANCELLER_MAP` 和完成信号器 `TASK_COMPLETION_MAP`。
3. 订阅 `FluxChatServiceImpl.newStreamChatWithStorageAndPushAndTelegram(aiChatDTO)`。
4. 通过 `takeWhile` 检查取消标记：
   - 未取消：继续消费流；
   - 收到取消：再消费 1 个分片后终止；
   - 若取消后终止，则调用 `sendCancellationFrame()` 推送取消结束帧。
5. 主任务结束后清理信号器，并完成任务。

任务完成后，`executeSingleTask` 依次：

1. 打印“准备删除队列首任务”；
2. 调用 `removeFirstTask()` 删除 Redis 队首；
3. 返回 `true`，继续判断队列中下一任务。

## 七、流式生成链路

入口类：`FluxChatServiceImpl`

方法：

```java
public Flux<String> newStreamChatWithStorageAndPushAndTelegram(AiChatDTO aiChatDTO)
```

### 1. 主模型调用

调用：

```java
summarySlidingWindowChatForAiActive(aiChatDTO)
```

内部核心是 `executeChatStreamWithContext()`，通过 `MainLlmClient.getClient()` 获取 ChatClient，使用流式接口：

```java
mainLlmClient.getClient()
        .prompt()
        .user(userMessage)
        .advisors(...)
        .stream()
        .chatClientResponse()
```

当前 MainLlmClient 底层由 `LlmGateway.resolve(Purpose.MAIN_CHAT)` 解析，当前测试阶段返回 Mock AI，读取 `AiOne/mock-ai-reply.txt`。

### 2. Advisor 链

当前正式流式链路的 Advisor 顺序：

1. `singleActiveSessionAdvisor`
   - 把 `sessionUuid` 转成数据库会话 ID；
   - 校验会话；
   - 会话不存在则创建，存在但未激活则关闭其他会话并激活当前会话。
2. `personaFillAdvisor`
   - 填充角色/人设相关提示词。
3. `summarySlidingWindowAdvisor`
   - 处理历史摘要相关上下文。
4. `promptTemplateRenderAdvisor`
   - 渲染提示词模板，组装系统提示词、用户画像、用户爱好等。
5. `tokenCountingAdvisor`
   - Token 统计与计费相关处理。
6. `conversationStoreAdvisor`
   - 消息落库相关处理。
7. `new MySmartSplitterAdvisor(20)`
   - 对 AI 回复进行分片/切句处理。
8. `new MarkdownCleanAdvisor()`
   - Markdown 清理。
9. `new SimpleLoggerAdvisor(1000)`
   - 日志记录。

### 3. 分片结构

模型输出经过转换后形成 `ChatChunkDTO`：

- 首帧：
  - `isFirst = true`
  - `content` 是 `ChatStreamMetaDTO`，包含 `sessionUuid`、`taskId` 等元数据；
- 普通文本帧：
  - `isFirst = false`
  - `content` 是 `ChatStreamContentMetaVO`，包含 `taskId`、`aiReplyContent`；
- 结束帧：
  - `isEnd = true`
  - `content` 是 `taskId`；
- 错误帧：
  - `isError = true`
  - `content` 是 `ChatStreamErrorMetaVO`。

### 4. 流式处理

`newStreamChatWithStorageAndPushAndTelegram()` 对 `originalFlux` 做以下处理：

1. 每个 `ChatChunkDTO` 先写入 Redis 流式缓存：

```text
Key: ai:chat:stream:{sessionUuid}:{taskId}
类型: Redis List
过期时间: 10 分钟
```

2. 通过 `ChannelManager.getChannel(userId)` 获取该用户的 Netty WebSocket Channel：

```java
if (userChannel != null && userChannel.isActive()) {
    userChannel.writeAndFlush(WebSocketMessage.aiPush(chunk));
}
```

3. Telegram 推送当前已注释关闭，不再阻塞流。

4. 将 `ChatChunkDTO` 转成 JSON 字符串，作为 Flux 的元素继续向下游传递。

5. 结束帧到达后，流完成，任务出队，队列锁释放，等待下一条消息。

## 八、WebSocket 推送协议

后端推送的 WebSocket 消息统一封装为 `WebSocketMessage`：

```json
{
  "msgType": "AI_PUSH",
  "message": {
    "sessionUuid": "ce4e20e5-d016-49ac-9410-570816b19042",
    "content": {
      "taskId": "d994e71e-f1f5-43ec-930d-7be5188877e6",
      "aiReplyContent": "（Mock AI 模拟回复）..."
    },
    "isFirst": false,
    "isEnd": false,
    "error": false
  }
}
```

前端全局 WebSocket 接收入口：`src/stores/aiMessageReceiver.js`

- 收到 JSON 后判断 `data.msgType === 'AI_PUSH'`
- 取出 `data.message` 作为 `ChatChunkDTO`
- 调用 `parseChatChunk()` 分发：
  - 首帧：`createAiReplyMessage()`、`fillTempMessage()`
  - 文本帧：`updateAiReplyMessage()`
  - 结束帧：`updateSessionTaskStatus(..., 'finished')`、清理等待消息和流式消息
  - 错误帧：任务标记 `error`，清理等待消息

## 九、消息落库与未读

流式过程中的持久化主要由 Advisor 与服务层完成：

- `SingleActiveSessionAdvisor` / `UpperChatPreCheckServiceImpl`
  - 校验用户和会话；
  - 将 `sessionUuid` 转为 `sessionId`；
  - 必要时创建会话、切换活跃会话。
- `ConversationStoreAdvisor`
  - 在流结束时保存用户消息、AI 回复、更新会话最后一条消息。
- `AiChatSessionServiceImpl`
  - 更新会话最后消息；
  - 累加未读消息数（`normal` 和 `split` 两类计数）。
- `TokenCountingAdvisor`
  - 统计输出 Token，走 Token 交易服务扣费相关逻辑。

## 十、完整时序（文字版）

```text
用户点击发送
  → AIChat.vue
  → sendChatMessageApi()
  → POST /ai/chat/send
  → AiChatController.sendChatMessage()
  → ChatTaskService.addAiChatTaskToQueue()
      → 取消旧任务（如有）
      → Redis 队列入队
      → 无执行中任务则开始调度
  → executeChatQueueReactive()
      → Redisson 抢锁
      → processQueue()
      → executeSingleTask()
      → startAiStreamChatTask()
      → FluxChatService.newStreamChatWithStorageAndPushAndTelegram()
      → MainLlmClient（当前 Mock AI）
      → Advisor 链处理
      → ChatChunkDTO
      → Redis 流缓存 + Netty WebSocket AI_PUSH
  → 前端全局 WS 收到 AI_PUSH
      → aiMessageReceiver
      → parseChatChunk()
      → Pinia 消息状态更新
      → 页面渲染流式内容
  → 结束帧
      → 消息落库、会话未读更新
      → 前端标记任务 finished 并清理等待消息
      → 后端删除队首任务、释放队列锁
```

## 十一、当前已关闭 / 注意事项

1. **Telegram 推送已关闭**
   - `FluxChatServiceImpl` 中 `telegramPushService.pushAiMessageToTelegram(chunk)` 已注释；
   - `TelegramBotConfig` 中机器人注册已注释，启动不会再连接 Telegram；
   - 目前只有网页 WebSocket 推送。

2. **首条消息需要前端 WebSocket 在线**
   - 后端只通过 `ChannelManager.getChannel(userId)` 推送；
   - 如果发送消息时前端 WebSocket 尚未连接，该条流式内容不会补发到 WebSocket，只能通过数据库或 Redis 流缓存查看；
   - 因此测试前先确认页面已登录且全局 WebSocket 已连接，再发送消息。

3. **同一用户 + 同一会话串行执行**
   - 同一会话新消息会取消正在执行的旧任务并排队；
   - 不同会话之间按各自的 `userSessionKey` 独立控制。

4. **队列任务执行成功后才出队**
   - 若流式处理卡住，任务不会删除，队列锁也不会释放；
   - 排查时重点看 `ChatTaskServiceImpl` 是否出现“准备删除队列首任务”“所有任务处理完毕，清理状态”“队列调度·解锁”等日志。

5. **Mock AI 测试**
   - 直接修改 `C:\Users\Administrator\IdeaProjects\AiOne\mock-ai-reply.txt` 后保存，下一条消息生效，无需重启后端。