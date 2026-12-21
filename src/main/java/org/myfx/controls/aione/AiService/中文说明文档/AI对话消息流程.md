# AI 对话消息流程（全链路）

> 范围：一条 AI 消息从 HTTP 请求进入、排队、拼上下文、调用模型、切分、流式推送、Redis 缓存、落库，到历史消息查询与清理的完整机制。
>
> 当前实际主链路（用户网页聊天）：
>
> `POST /ai/chat/send` → Redis 队列 → `FluxChatServiceImpl.summarySlidingWindowChatForAiActive()` → Advisor 链 → `MySmartSplitterAdvisor` 切句 → `ConversationStoreAdvisor` 落库 → WebSocket 推送。
>
> 相关类、表、脚本都是后端代码；前端文件只用来核对协议，不在本文档修改范围内。

---

## 一、先看结论

1. **一问一答两条消息**：用户消息一条 `role=1`，AI 回复一条 `role=2`；两条消息各自有雪花 `message_id`，共享同一个 `parent_msg_id` 和同一个 `task_id`。
2. **AI 回复先占位、后回填**：发送时先插入 AI 占位消息（`is_temp=1`、`content='[AI_STREAM_PLACEHOLDER]'`），流式结束后用同一条 `message_id` 更新为最终内容并置 `is_temp=0`。
3. **两份内容**：`content` 保存模型原始全文；`split_content` 保存切句后的 JSON（`{"total":N,"segments":{"1":{"content":"...","timestamp":...}}}`）。
4. **切分永远开启**：主链路固定使用 `new MySmartSplitterAdvisor(20)`；`ai_config.split_ai_message` 开关没有被消息链路读取。
5. **先存用户消息 + 占位消息，再调模型**：`ConversationStoreAdvisor` 的 `before()` 负责保存；`SummarySlidingWindowAdvisor` 的历史上下文在外层先读取，因此本次用户消息不会重复出现在历史里。
6. **历史窗口上限约 20 条消息**（10 轮），每多出 10 条消息（5 轮）触发一次“总结”；当前总结实现只返回固定字符串 `"总结完毕"`，且读取摘要后的赋值三目写反，实际摘要不会进入模型提示词。
7. **查询排序按 `message_id`**，不是 `create_time`；前端展示层再按 `sortTimestamp` 排序。
8. **历史 API 过滤 `is_temp=1`，但模型上下文查询不过滤**：落库失败残留的占位消息对聊天历史接口隐藏，却可能进入模型上下文并被计入总结窗口。
9. **`is_temp` 只在消息 Controller 转 VO 时过滤**，`AiChatMessageMapper.xml` 的查询、计数、最新消息、滑动窗口查询都没有 `is_temp != 1` 条件。
10. **首帧是元数据帧**：第一句文本不单独作为普通文本帧发送，而是作为首帧 `ChatStreamMetaDTO` 的载体；`meta.aiReplyContent` 是发出首句时的 `rawBuffer` 快照（通常是第一句原始文本）。
11. **错误帧字段名有出入**：`ChatChunkDTO` 的 `isError` 是原始 `boolean`，用 `com.fasterxml.jackson` 序列化后字段名是 `"error"`，不是 `"isError"`；详见第九节已知问题。

---

## 二、消息相关文件地图

| 层 | 文件 |
| --- | --- |
| 请求入口 | `AiService/controller/AiChatController.java` |
| 消息查询入口 | `AiService/controller/AiChatMessageController.java` |
| 请求/响应 DTO | `AiService/dto/AiChatDTO.java`、`StopAiChatDTO.java`、`ChatChunkDTO.java`、`ChatMessageCombineDTO.java` |
| 流式协议内部 VO | `AiService/aiClient/advisor/dto/ChatStreamMetaDTO.java`、`ChatStreamContentMetaVO.java`、`ChatStreamErrorMetaVO.java` |
| 任务队列 | `AiService/service/facade/impl/ChatTaskServiceImpl.java`、`AiService/utils/AiChatQueueRedisUtil.java`、`AiService/dto/redis/AiChatQueueTask.java` |
| 流式执行器 | `AiService/service/facade/impl/FluxChatServiceImpl.java` |
| 核心 DTO（贯穿整条链路） | `AiService/aiClient/advisor/dto/ChatInformationDTO.java` |
| Advisor | `AiService/aiClient/advisor/*.java`、`AiService/aiClient/business/TokenCountingAdvisor.java`、`MarkdownCleanAdvisor` 使用的 `utils/AiMarkdownStreamCleaner.java` |
| 会话前置校验 | `AiService/service/upper/impl/UpperChatPreCheckServiceImpl.java` |
| 历史与摘要 | `AiService/engineering/summary_sliding_window/**`、`AiService/aiClient/SpringAiPromptConvertUtil.java`、`utils/PromptTemplateReader.java` |
| 提示词模板 | `src/main/resources/prompts/PromptTemplate.txt` |
| 消息与切分工具 | `AiService/utils/TextSplitterUtils.java`、`SplitContentUtils.java` |
| 消息入库 | `AiService/service/upper/impl/ChatMessageStoreServiceImpl.java`、`AiService/service/base/ai_chat_db/impl/AiChatMessageServiceImpl.java`、`AiService/mapper/ai_chat_db/AiChatMessageMapper.java`、`resources/mybatis/mapper/AiService/ai_chat_db/AiChatMessageMapper.xml` |
| 会话联动 | `AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java`、`AiChatSessionMapper.xml` |
| 表结构 | `src/main/resources/sql/AiService/ai_chat_schema.sql` |
| WebSocket | `ConnectService/dto/WebSocketMessage.java`、`FluxChatServiceImpl` 中的 Channel 推送 |
| 模型 | `AiService/aiClient/llmModels/MainLlmClient.java`、`AiService/llm/channel/MockChatModel.java` |

---

## 三、消息表与字段实际语义

表：`ai_chat_message`

建表核心列：

```sql
message_id          BIGINT       主键，雪花 ID
session_id          BIGINT       所属会话 ID
user_id             INT          所属用户 ID
role                TINYINT      1=USER，2=ASSISTANT，3=SPRINGBOOT
content             TEXT         消息全文
parent_msg_id       BIGINT       同轮问答的关联 ID
task_id             VARCHAR(64)  一次流式回复的任务 ID
is_temp             TINYINT      1=流式临时占位，0=正常消息
normal_unread_count INT          老未读字段，已无业务使用
split_unread_count  INT          老未读字段，已无业务使用
split_content       JSON         切句结果 JSON（可空）
summary_content     TEXT         老字段，实体与消息链路均未使用
sort_timestamp      BIGINT       排序时间戳（毫秒）
create_time         DATETIME     记录创建时间（默认 CURRENT_TIMESTAMP）
```

### 1. 角色枚举 `ChatRoleEnum`

| 枚举 | 数据库值 | 含义 |
| --- | --- | --- |
| `USER` | 1 | 用户消息 |
| `ASSISTANT` | 2 | AI 回复 |
| `SPRINGBOOT` | 3 | 系统内部消息，不传给模型；在 API 输出时会被过滤 |

`AiChatMessageVO.role` 直接序列化为枚举名 `"USER"` / `"ASSISTANT"` / `"SPRINGBOOT"`。

### 2. `parent_msg_id` 的实际用法

旧字段注释写的是“用户消息为 null，AI 消息指向用户消息 ID”，但当前主链路不是这样：

- `AiChatMessageServiceImpl.addUserChatMessage()` 先用雪花生成一个新的 `parentMsgId`，赋给用户消息 `parent_msg_id`，并写回 `ChatInformationDTO.parentMsgId`；
- 随后的 `createAiStreamPlaceholder()` 把同一个 `parentMsgId` 写到 AI 占位消息上；
- 所以正常情况下：**用户消息与 AI 回复共享同一个非空 `parent_msg_id`**，用来把同一轮问答关联起来。

### 3. `task_id`

- 一次发送请求对应一个 UUID 格式的 `taskId`（前端未传时由 `AiChatController` 生成）；
- 用户消息和 AI 占位消息都写入同一个 `task_id`；
- 取消任务、WebSocket 帧、队列任务都用 `sessionUuid + taskId` 定位；
- 业务上没有按 `task_id` 做唯一约束，也没有按 `task_id` 查询消息的接口。

### 4. `is_temp` 与占位消息

- 用户消息正常插入后 `is_temp=0`；
- AI 占位消息固定 `is_temp=1`，`content='[AI_STREAM_PLACEHOLDER]'`；
- AI 流式结束、正常保存时，把占位记录更新为最终 `content`、`split_content`、`sort_timestamp`，并置 `is_temp=0`；
- 若流式过程没有产生任何有效内容，或后置保存失败，占位消息会一直保留 `is_temp=1`。

### 5. `content` 与 `split_content`

- `content`：本次 AI 模型输出的**原始全文**（`MySmartSplitterAdvisor` 的 `rawBuffer`），包含 Markdown 符号和原始标点；
- `split_content`：切句器产出的清洗后句子 JSON，供分段展示 / 历史回放：
  ```json
  {
    "total": 2,
    "segments": {
      "1": { "content": "第一句", "timestamp": 1775566794837 },
      "2": { "content": "第二句", "timestamp": 1775566795120 }
    }
  }
  ```
- 实体中有一个非数据库字段 `splitContent`，在 MyBatis 把 `split_content` 映射到 `splitContentJson` 时解析成有序的 `List<SegmentItem>`，按 key 数字顺序排列；
- `AiChatMessageVO` 返回给前端时，`splitContent` 是通过 `AiChatMessageVO.setSplitContent(AiChatMessage.SplitContent)` 从实体拷过来的 `List<SegmentItem>`（已用实际运行验证 `BeanUtils.copyProperties` 会走到这个重载 setter），序列化结果是 `[{content, timestamp}, ...]`。

### 6. 时间字段

| 字段 | 实际含义 |
| --- | --- |
| `create_time` | 插入记录的时间；AI 占位消息的 `create_time` 是**请求开始时**插入占位的时间，不是回复完成时间 |
| `sort_timestamp`（用户消息） | 前端传来的 `userSendTimestamp`，未传时 Controller 兜底 `System.currentTimeMillis()` |
| `sort_timestamp`（AI 消息） | 占位时为 `0`；最终保存时写入 `aiReplyStartTimestamp`，即 `ConversationStoreAdvisor` 收到第一条分句时记录的时间（不是模型原始第一个字符到达的时间） |
| `top_at`（会话表） | 置顶时间戳，与消息无关 |

### 7. 查询排序的实际口径

- Mapper 查询 `selectBySessionId`、`selectLatestMessagesBySessionId`、`selectMoreHistoryMessages` 都按 `message_id` 排序 / 游标分页，**不是 `create_time`**；
- 雪花的 `message_id` 通常随插入时间递增：用户消息先插入，AI 占位随后插入，所以正常落库后按 `message_id` 排序等价于“先用户、后 AI”；
- 前端拿到消息列表后会按 `sortTimestamp` 再排序（用户消息的时间戳可能由前端传入，AI 是首句时间），所以后端顺序与前端最终顺序口径不同。

---

## 四、请求消息：入口与任务队列

### 1. `POST /ai/chat/send`

控制器：`AiService.controller.AiChatController.sendChatMessage()`

- 路径：`POST /ai/chat/send`
- 注解：`@CheckJwt`、`@AiAppCors`、`@RateLimit(seconds = 60, maxCount = 10)`
- 请求体：`AiChatDTO`
  - `message`：`@NotBlank`，必填
  - `sessionUuid`：前端会话 UUID，必填（代码未加 `@NotBlank`，服务层/前置校验会使用它）
  - `roleId`：可不传，处理时默认 `1`
  - `taskId`：可不传，Controller 自动生成 UUID
  - `userSendTimestamp`：可不传，Controller 填当前毫秒
  - `userMessageId`：可不传，Controller 生成雪花 ID
  - `userId`：Controller 强制从 `UserContext.getUserId()` 取值，不接受前端伪造
  - `isActiveMessage`：Controller 强制设为 `FALSE`
- 返回：`AppResponse<String>`，字符串格式：
  ```text
  {sessionUuid}:{taskId}:{userMessageId}
  ```
- Controller 只做参数准备并调用 `chatTaskService.addAiChatTaskToQueue(dto)`，立即返回；真正的模型调用是异步的。

### 2. `POST /ai/chat/stop`

控制器同一文件：

- 请求体：`StopAiChatDTO { sessionUuid, taskId }`，两者均 `@NotBlank`
- 调用 `chatTaskService.stopAiStreamChatTask(sessionUuid, taskId)`
- 实际就是通过本地 `CHAT_CANCELLER_MAP` 找到 `Sinks.Empty<Void>` 并 `tryEmitEmpty()`；
- 找不到任务（已结束 / taskId 不对 / 在另一个实例）时什么都不做，接口仍返回成功。

### 3. 入队 `ChatTaskServiceImpl.addAiChatTaskToQueue()`

```text
AiChatDTO
  → 计算 userSessionKey = "{userId}:{sessionUuid}"
  → cancelCurrentTaskIfRunning(userSessionKey)
       如果该会话当前有正在执行的任务：
         - 从 CHAT_CANCELLER_MAP 找到它的取消信号
         - 发出取消信号（不等待旧任务结束）
  → aiChatQueueRedisUtil.enqueueTask(userId, sessionUuid, task)
       Redis Key：ai:chat:queue:{userId}:{sessionUuid}
       使用 Redis List 做 FIFO 队列，TTL 2 小时
  → 如果 CURRENT_EXECUTING_TASK 里没有该 userSessionKey：
       executeChatQueueReactive(userId, sessionUuid)
     否则只入队，等当前队列执行器处理完当前任务后继续取队首
```

`AiChatQueueTask` 只包含：`taskId`、`message`、`roleId`、`userSendTimestamp`、`userMessageId`、`isActiveMessage`。

### 4. 队列消费与分布式锁

`executeChatQueueReactive`：

- Redisson 锁 key：`lock:ai:chat:queue:{userId}:{sessionUuid}`；
- `tryLock(0, -1, TimeUnit.SECONDS)`：立即尝试抢锁，成功则拿锁（`-1` 表示开启 Redisson 看门狗自动续期）；
- 抢锁成功后 `processQueue()` 循环：`peekFirstTask` → `executeSingleTask` → `leftPop` 删除队首 → 队列 size > 0 继续；
- 锁一直持有到整个队列排空才释放；
- 队列为空或任务执行异常都会走到清理逻辑。

`executeSingleTask`：

1. `peekFirstTask(userId, sessionUuid)` 取队首任务；
2. 把 `sessionUuid:taskId` 写入 `CURRENT_EXECUTING_TASK`；
3. 组装 `AiChatDTO`，调用 `startAiStreamChatTask(dto)`；
4. `executeSingleTask` 内 `onErrorResume` 吞掉任务异常只打日志；
5. 无论成功失败都执行 `removeFirstTask` 删除队首（因此失败任务不会重试）；
6. `processQueue` 继续检查队列。

> 注意：`CHAT_CANCELLER_MAP`、`CURRENT_EXECUTING_TASK`、`CANCEL_LOCK_MAP`、`TASK_COMPLETION_MAP` 都是 JVM 本地 `ConcurrentHashMap`；Redis 锁是分布式锁。多实例情况下取消、状态判断、队列调度会互相看不到，这是代码注释里标明的集群隐患。

### 5. 取消一个正在运行的流式任务

`startAiStreamChatTask(dto)`：

- 注册 `cancelSink` 和 `completionSink`，key 为 `sessionUuid:taskId`；
- 主任务消费 `newStreamChatWithStorageAndPushAndTelegram(dto)`；
- `takeWhile` 在取消信号到达后：
  - 置 `cancelRequested = true`，设置 `POST_CANCEL_CHUNKS = 1`；
  - 允许**再多处理 1 个分片**，再下一个分片时返回 `false`，取消上游流；
- 流终止后如果 `cancelRequested` 为真，再调用 `sendCancellationFrame(uniqueKey, userId)` 发一个额外的“取消结束帧”；
- 这个取消结束帧直接走 WebSocket Channel 推送，**不写入 Redis 流式缓存**；
- 取消结束帧与正常结束帧结构相同：`sessionUuid` 为原会话，`content` 为 `taskId`，`isFirst=false`，`isEnd=true`，`error=false`。

### 6. 两个容易忽略的点

- `startAiStreamChatTaskForAiActive()` 目前整个方法体被注释掉，只剩一行日志，AI 主动消息流式任务实际不可用；
- `createAndSubmitAiChatTask(String message)` 是测试/内部方法：硬编码用户 ID `2`、会话 UUID `f8b12087-...`、角色 `1`、时间戳当前时间，正常请求不经过它。

---

## 五、流式执行链：Advisor 顺序与各自职责

入口方法：

```java
summarySlidingWindowChatForAiActive(AiChatDTO aiChatDTO)
  → executeChatStreamWithContext(aiChatDTO, advisors, "AI主动消息-总结型滑动窗口")
```

Spring AI 用 `OrderComparator.sort()` 按 `getOrder()` 升序排序后，从最低 order 开始层层包裹（数字越小越靠外层）：

| 阶段 | Advisor | order | 职责 |
| --- | --- | --- | --- |
| 1 | `SingleActiveSessionAdvisor` | 0 | `before()` 调用 `upperChatPreCheckService.chatPreCheck(userId, sessionUuid, roleId)`，懒创建或激活会话，把 `sessionId` 写回 DTO |
| 2 | `PersonaFillAdvisor` | 5 | `before()` 按 `roleId` 查 `AiRole`，把 `personaCore` 写进 DTO 的 `persona` |
| 3 | `SummarySlidingWindowAdvisor` | 20 | `before()` 加载历史消息与已有摘要；流终止/取消后触发摘要计算 |
| 4 | `PromptTemplateRenderAdvisor` | 30 | `before()` 用 Mustache 渲染 `PromptTemplate.txt`，组装 `[SystemMessage, 历史消息..., UserMessage]`，并把拼接后的全文放进 DTO 的 `fullPromptText` |
| 5 | `TokenCountingAdvisor` | 40 | `before()` 统计输入 token 并扣用户输入 token；流终止/取消后统计输出 token 并扣 AI 回复 token |
| 6 | `MarkdownCleanAdvisor` | 49 | 对**下游要发给前端的句子**做 Markdown 清洗；不改 DTO，不改数据库 |
| 7 | `ConversationStoreAdvisor` | 50 | `before()` 保存用户消息 + 更新会话预览 + 插入 AI 占位；流终止/取消时把 AI 最终内容回填数据库并更新会话预览 |
| 8 | `MySmartSplitterAdvisor` | 60 | 接收模型原始流，累积 `rawBuffer`，按规则切句，写 DTO 的 `aiReplyContent` / `splitContentJson`，发出句子 |
| 9 | `SimpleLoggerAdvisor` | 1000 | 贴近模型，打印请求与响应日志 |

### 执行方向

因为数字小的在外层：

```text
订阅时 before() 执行顺序：
SingleActive(0) → Persona(5) → Summary(20) → PromptTemplate(30) → TokenCounting(40)
  → ConversationStore(50) → MySmartSplitter(60) → SimpleLogger(1000) → 模型

模型输出方向：
模型 → SimpleLogger → MySmartSplitter 切句发句子
  → ConversationStore doOnNext 累积（doOnTerminate/doOnCancel 保存）
  → MarkdownClean 清洗每个句子
  → TokenCounting（doOnTerminate/doOnCancel 结算输出 token）
  → SummarySlidingWindow（doOnTerminate/doOnCancel 生成摘要）
  → FluxChatServiceImpl 组装 ChatChunkDTO → Redis + WebSocket
```

由此导致的一个重要事实：

- `ConversationStoreAdvisor` 的 `doOnNext` 在 `MarkdownCleanAdvisor` **之前**拿到句子；并且最终保存读取的是 DTO 里的 `aiReplyContent`（模型原文 `rawBuffer`）和 `splitContentJson`（切句器基础清洗后的句子），所以 **数据库里的文本不经过 `MarkdownCleanAdvisor` 的二次清洗**；
- 只有发往 WebSocket / Redis 的文本帧经过了 `MarkdownCleanAdvisor`；
- `TokenCountingAdvisor` 在 `ConversationStoreAdvisor` 外层，所以输出 token 结算发生在保存之后。

### 入参 DTO `ChatInformationDTO`

贯穿全程的共享可变对象，通过 `ChatClient` 的 advisor context 传递，主要字段：

- 基础：`userId`、`sessionUuid`、`sessionId`、`taskId`、`roleId`
- 请求：`userMessage`、`userSendTimestamp`、`userMessageId`、`isActiveMessage`
- 提示词：`persona`、`historySummary`、`historyMessagesFormatted`、`promptTemplate`、`fullPromptText`
- 消息/落库：`parentMsgId`、`aiMessageId`、`aiReplyContent`、`splitContentJson`、`lastSegment`
- 流式元数据：`aiReplyStartTimestamp`
- Token：`inputTypeId`、`outputTypeId`、`inputTokens`、`outputTokens`

---

## 六、上下文、提示词与滑动窗口

### 1. 历史上下文加载（请求进入模型前）

`SummarySlidingWindowAdvisor.before()`：

```text
preLoadConversationHistory(userId, sessionId)
  → queryAllConversationHistory(userId, sessionId)
      countBySessionIdAndUserId(userId, sessionId)
      limitNum = compute...（窗口上限 20、每步 10）
      listLatestChatMessages(userId, sessionId, limitNum)
        Mapper.selectLatestMessagesBySessionId:
          SELECT * FROM ai_chat_message
          WHERE user_id=? AND session_id=?
          ORDER BY message_id DESC LIMIT ?
        然后 Collections.reverse，变成正序（最早→最新）
  → SpringAiPromptConvertUtil.convertToMessageList(historyMessages)
       USER      → new UserMessage(content)
       ASSISTANT → new AssistantMessage(content)
       SPRINGBOOT→ 跳过
  → 写入 DTO.historyMessagesFormatted
```

窗口计算逻辑：

```text
maxWindowLimit = 20      // 默认配置，对应约 10 轮问答
summaryMessageNum = 10   // 每次按 10 条消息（5 轮）为步长
while (limitNum > maxWindowLimit) limitNum -= summaryMessageNum
```

- 结果始终取**最新的不超过 20 条**消息作为上下文；
- 若消息总数是奇数，`limitNum` 可能也是奇数，而 `listLatestChatMessages` 内部 `Assert.isTrue(limitNum % 2 == 0)` 会抛 `IllegalArgumentException`；
- `countBySessionIdAndUserId` 与 `selectLatestMessagesBySessionId` **不过滤 `is_temp`、不过滤角色**：残留占位消息和 `SPRINGBOOT` 消息都会被计入总数，占位消息在转换时不会被过滤（只有 `SPRINGBOOT` 被跳过），会以 `[AI_STREAM_PLACEHOLDER]` 文本进入历史；
- 历史读取发生在 `ConversationStoreAdvisor.before()` 保存本次用户消息之前，因此本次用户消息只由 `PromptTemplateRenderAdvisor` 作为最后一条 `UserMessage` 加入，不会在历史里重复。

### 2. 提示词模板渲染

文件：`src/main/resources/prompts/PromptTemplate.txt`

活跃链路实际填充的变量：

| 模板变量 | 填充者 | 实际状态 |
| --- | --- | --- |
| `persona` | `PersonaFillAdvisor` | 从 `ai_role` 表按 `roleId` 取 `persona_core`，角色不存在时为 null |
| `historySummary` | `SummarySlidingWindowAdvisor` | 代码写了 `StringUtils.hasText(historySummary) ? null : historySummary`，**有摘要时反被置为 null**，实际始终不进入模板 |
| `userBasicInfo` | 活跃链中没有填充者 | `StructuredDataAdvisor` 未加入当前 Advisor 列表，模板为空 |
| `userHobby` | 活跃链中没有填充者 | 同上 |
| `longTermMemories` | 活跃链中没有填充者 | 模板为空 |
| `currentExecutingEvent` | 活跃链中没有填充者 | 模板为空 |

`PromptTemplateRenderAdvisor.before()`：

1. 调 `chatInfoDTO.fillPromptTemplateParams()` 组装参数 Map；
2. 读 `PromptTemplate.txt`，用 Mustache 渲染出 `systemPromptStr`；
3. 取原请求的 `ChatOptions`；
4. 组装消息列表：
   ```text
   [SystemMessage(渲染后的模板)]
   + [历史 USER/ASSISTANT 消息 ...]
   + [UserMessage(当前用户消息)]
   ```
5. 用 `new Prompt(messageList)` + 原 `ChatOptions` 生成最终 `Prompt`；
6. 把 `finalPrompt.getContents()` 拼成的文本写到 `chatInfoDTO.fullPromptText`，供 `TokenCountingAdvisor` 统计输入 token。

### 3. “总结型滑动窗口”的真实行为

两个配置（默认值）：

```text
sliding.window.summary.window-max-round = 10   // 模型上下文保留最大轮数（×2 = 20 条消息）
sliding.window.summary.summary-round    = 5    // 每次总结的轮数（×2 = 10 条消息）
```

`SummarySlidingWindowAdvisor.handleAfterLogic()` 在流终止/取消时调用 `summarySlidingWindowAopEnhanceService.postSummaryConversationContext(...)`：

1. `countBySessionIdAndUserId` 拿到会话总消息数 `totalMessageNum`；
2. 查最近一条摘要的 `serialNumber`（没有则 0）；
3. 计算减法次数 `subtractCount`（`SummarySlidingSpringAiPromptBuildUtil.calculateSlidingWindowSubtractCount`）：
   ```text
   currentNum = totalMessageNum
   while (currentNum > maxWindowLimit) {   // maxWindowLimit = 10 × 2 = 20
       currentNum -= summaryMessageNum;    // summaryMessageNum = 5 × 2 = 10
       subtractCount++;
   }
   ```
   对正常偶数总数而言：
   - 总数 ≤ 20：`subtractCount = 0`，不总结；
   - 22 条：`subtractCount = 1`；
   - 32 条：`subtractCount = 2`；
   - 即每超过窗口 10 条消息（5 轮）触发一次。
4. 仅当 `subtractCount > (serialNumber 为空 ? 0 : serialNumber)` 才准备总结；
5. `querySummaryTargetConversationHistory()`：
   - 再计算一次“最新不超过 20 条”的 `queryLimitNum`（`calculateSlidingWindowLimitNum`）；
   - 调 `listLatestChatMessages(userId, sessionId, queryLimitNum)` 取最新窗口（正序）；
   - `endIndex = min(summaryLimitNum, allMessages.size())`，其中 `summaryLimitNum = summaryRound × 2 = 10`；
   - `allMessages.subList(0, endIndex)` 取最新窗口中的**最老 10 条**做总结材料（不是从全量历史最老处取被淘汰的 10 条）；
6. `generateSummaryConversationModel(userId, sessionId)`：当前实现是占位方法——`SparkSummarySlidingWindowBusinessService` 中真正调用总结模型的代码被注释掉，直接返回字符串 `"总结完毕"`；
7. `saveConversationSummary`：把摘要文本写入 `ai_chat_session_system_prompt`，`serial_number` 按次数递增；
8. 读取摘要时 `preGetLatestHistorySummary` 会查最新一条并拼成 `<聊天历史摘要>：{内容}\n`，但回到 Advisor 后被 `StringUtils.hasText(historySummary) ? null : historySummary` 覆盖成 null，实际不进入提示词。

小结：滑动窗口确实把历史上下文限制在约 20 条消息；但“总结”没有真实总结，存储的 `"总结完毕"` 也没有真正参与后续提示词。

### 4. Token 计数与积分扣减（消息的副作用）

- Tokenizer：`DeepSeekTokenizer` 启动时从 `deepseek.tokenizer.path` 加载本地 HuggingFace tokenizer，`countTokens(text)` 返回编码后的 token ID 数量（包含特殊 token）；
- 输入侧：`TokenCountingAdvisor.before()` 用 `chatInfoDTO.fullPromptText`（系统提示词 + 历史消息 + 当前用户消息拼成的完整 prompt 文本）计算输入 token，调用 `aiTokenTransactionService.consumeTokenByUserChat(userId, inputTypeId, inputTokens)`：
  - 前置检查：按 `inputTokens + MAX_TOKEN_OUTPUT(2000)` 预估所需积分，当前积分不足直接抛 `TokenInsufficientException`；
  - 校验通过后扣实际输入 token 对应积分、写积分流水和 token 消耗流水、累计 `total_consumed`；
  - 积分计算公式当前代码是 `pricePerMillion.multiply(consumeAmount).longValue()`，**没有再除以 1,000,000**，实际扣减量以 `ai_token_type.price_per_million` 的线下配置口径为准；
- 输出侧：`TokenCountingAdvisor` 在流 `doOnTerminate` / `doOnCancel` 时用 `chatInfoDTO.aiReplyContent`（模型原始全文）计算输出 token，调用 `consumeTokenByAiReply(userId, outputTypeId, outputTokens)` 扣减并写流水；输出扣减没有像输入那样做余额预检查；
- `inputTypeId` / `outputTypeId` 来自 `MainLlmClient.getAiModelClient()` 当前主模型档案，不是前端传入；
- `TokenCountingAdvisor.before()` 里 `consumeTokenByUserChat` 返回的 boolean 只用于日志，不会因为 false 阻断流式调用；
- Token 结算的流回调在 `ConversationStoreAdvisor` 外层，因此正常结束是先落库再扣输出 token，取消时也会触发扣减。

---

## 七、消息切分与 Markdown 清洗

### 1. 切分器 `MySmartSplitterAdvisor(20)`

构造参数 `20` 是 `minLength`，传给 `TextSplitterUtils.splitStream(stringFlux, 20, ...)`。

处理流程：

```text
模型原始流 Flux<String>（Mock 模型按字符产出）
  → doOnNext：rawBuffer.append(chunk)
  → doOnCancel：stopState = 1（取消）
  → TextSplitterUtils.splitStream(...)：字符流按规则切句
  → filter(sentence -> 非空且 !stopState == 2)
  → doOnNext(sentence):
        sentenceWithTime.add(sentence, 当前毫秒)
        把句子列表生成 splitContentJson
        dto.aiReplyContent = rawBuffer 全文
        dto.splitContentJson = splitContentJson
        如果 stopState == 1 则置 stopState = 2
  → map(sentence -> 把模型响应替换成该句子的 ChatClientResponse)
  → takeUntil(stopState == 2)
  → doOnTerminate → handleFinalStorage("流结束")
  → doOnCancel   → handleFinalStorage("流取消")
```

`handleFinalStorage`：

- 把剩余 buffer 取出清空；
- 正常结束/错误终止：如果还有剩余文本，清理后追加为一个句子并写入 `splitContentJson`；
- 取消（`CANCEL`）：只有当前 `allSentences` 为空时才把剩余 buffer 作为唯一句子；如果已经有过句子，取消后的尾段**不补进** `splitContentJson`，但 `aiReplyContent`（rawBuffer）仍包含这段尾文本。

时间戳：每个句子的 `timestamp` 是 `MySmartSplitterAdvisor` 收到/发出该句子时的 `System.currentTimeMillis()`。

### 2. `TextSplitterUtils` 切句规则

核心状态机（`SplitState`）：

- `inTable`：检测到 Markdown 表格后不切分；
- `inUrl`：进入 `http://` / `https://` 后直到非法 URL 字符前不切分；
- `inInlineCode` / `inCodeBlock`：反引号 `` ` `` / ```` ``` ```` 内不切分，代码块优先；
- `inBold`：`**` 成对包裹内不切分；
- `inQuote`：英文/中文双引号内不切分；
- `inSingleQuote`：单引号内不切分（单词内撇号不算）；
- `inParentheses`：`(` `（` 到 `)` `）` 内不切分。

具体切分时机：

1. 每次处理新字符前，先剥掉 buffer 开头残留的 `---\n` 或 `---\r\n` 分隔行；
2. 从左到右扫描 buffer 更新上述保护状态；
3. 遇到换行 `\n`：直接作为切分点，并标记 `isNewlineSplit = true`（不要求达到 `minLength`）；
4. 遇到句末标点 `. 。 ? ？ ! ！`：要求 `i + 1 >= minLength` 才切：
   - `.` 有额外判断：连续多个点会合并；如果点在 buffer 末尾则等待更多字符；如果后面紧跟字母/数字/下划线/`/`/`\`，或者是 `j + 1 < minLength`，不切；否则从点串末尾切；
5. 逗号 `,` / `，` 在代码中被注释掉，**不作为切分点**；
6. 处于任何保护状态（代码块、行内代码、加粗、引号、括号、URL、表格）时，即使遇到换行或句末标点也不切；
7. 找到切分位置后 `sentence = raw.substring(0, splitIndex + 1)`，再 `cleanSingleSentence`：
   - 去掉行首 Markdown 标题标记 `^#{1,6}\s*`；
   - `trim()`；
   - 去掉行尾 `,`、`，`、`。`；
   - 去掉行尾单独的一个 `.`（不误删 `...` 省略号）；
8. 消费 buffer 前段；如果是换行切分，再删掉紧随的 `\n` / `\r`；
9. 流结束时剩余 buffer 用同样规则清理，非空则作为最后一句输出。

注意：`splitStream` 内部用 `flatMap` 把每个上游 chunk 映射成该 chunk 可能产出的句子流，没有显式的 `concatMap` 保序；模型是逐字符低延迟输出时通常按序，但并发/重新订阅不属于此处保障范围。

### 3. `split_content` JSON 生成

`SplitContentUtils.generateJsonFromList(List<AiChatMessage.SentenceWithTime>)`：

```json
{
  "total": 3,
  "segments": {
    "1": { "content": "第一句", "timestamp": 1775566794837 },
    "2": { "content": "第二句", "timestamp": 1775566795120 },
    "3": { "content": "第三句", "timestamp": 1775566795401 }
  }
}
```

- 实现内部 root 和 segments 用的是 `HashMap` / `HashMap<Integer, ...>`，再交给 Jackson 序列化；读取时 `SplitContent.fromJson` 用 `TreeMap`/有序方式整理，VO 里再按数字 key 排序输出数组。

### 4. 文本清洗 `MarkdownCleanAdvisor` 与 `AiMarkdownStreamCleaner`

`MarkdownCleanAdvisor`（order 49）的 `adviseStream` 对下层（即 ConversationStore + Splitter）输出的**每个 `ChatClientResponse`** 的文本做 `cleanSingleFragment` 清洗，然后把清洗后的文本写回响应再发给上层。

`AiMarkdownStreamCleaner.cleanSingleFragment()` 的规则：

- 保护范围：只有双引号 `"` 与反引号 `` ` `` 成对包裹的区域，保护符本身保留，内部字符原样输出；中文引号 `“”` 不在保护范围；
- 保护区外：直接删除所有 `*` 和 `_`（斜体、加粗、列表符号都会被删）；
- 后处理整段文本：
  - 删除链接语法 `[text](url)` 的方括号和 URL，留下 `text`；
  - 图片语法 `![alt](url)` 只留下 `alt`；
  - 去掉每行行首的标题 `#`、引用 `>`、无序列表 `-`/`*`/`+`、有序列表 `1.` 等前缀；
  - 删除单独成行的 `---` / `***` / `___` 分割线；
- 状态按单个句子/片段重新开始，跨句子的引号或代码块不会保持保护状态；
- 注意：保护区是在删 `*`/`_` 之前判断的，而后处理链接/标题的正则是在拼接完成后统一执行的，不受保护状态影响。

作用范围：**只影响实时推给前端的句子文本**。因为 `ConversationStoreAdvisor` 在这个 Advisor 内层，且最终落库使用的是 DTO 的 `rawBuffer` 与 `splitContentJson`，所以数据库不保存这层清洗结果。

### 5. 三种文本形态对照

| 形态 | 来源 | 是否去 Markdown | 去向 |
| --- | --- | --- | --- |
| 模型原文 `rawBuffer` | 模型输出累积 | 否 | `ai_chat_message.content`、首帧 meta 的 `aiReplyContent` 快照、Token 输出统计 |
| 切句文本 | `TextSplitterUtils` 句子 + 基础清理（标题、行尾标点） | 部分 | `ai_chat_message.split_content`、后续文本帧（再经 MarkdownClean 清洗） |
| 推送文本 | 切句文本再经 `AiMarkdownStreamCleaner` | 是（去 `*`/`_`/链接语法等） | WebSocket `ChatStreamContentMetaVO.aiReplyContent`、Redis 流式缓存 |

### 6. `splitAiMessage` 开关

- `ai_config` 表和 `AiConfigController` 中有 `split_ai_message` 字段与翻转接口；
- 但 `FluxChatServiceImpl`、`MySmartSplitterAdvisor`、消息服务中**没有任何代码读取该开关**；
- 因此当前无论开关是 0 还是 1，主链路都会切分。

---

## 八、消息落库、更新与失败行为

### 1. 发送阶段：保存用户消息 + AI 占位

`ConversationStoreAdvisor.adviseStream()` 在 `before()` 中调用：

```java
chatMessageStoreService.saveUserMessageAndCreateAiPlaceholder(dto)
```

对应 `ChatMessageStoreServiceImpl` 的 `@Transactional(rollbackFor = Exception.class)` 方法：

```text
1. aiChatMessageService.addUserChatMessage(dto)
   - messageId 用 Controller/DTO 里传入的 userMessageId
   - 若不是主动消息：role = USER；若是主动消息：role = SPRINGBOOT（当前 /send 强制 false）
   - 生成新的雪花 parentMsgId，写入用户消息的 parent_msg_id
   - content = dto.userMessage
   - taskId = dto.taskId
   - sort_timestamp = dto.userSendTimestamp
   - 调 Mapper.insertIgnore 插入
      * 注意：addUserChatMessage 没有显式设置 isTemp，
        INSERT IGNORE 对 NOT NULL 的 is_temp 列会使用默认值 0（依赖 MySQL 的 INSERT IGNORE 行为）
2. aiChatSessionService.updateLastMessageByUserIdAndSessionId(userId, sessionId, userMessage)
   - 会话列表预览先更新成用户刚发的内容
   - 要求 userMessage 非空白，否则 Assert 抛异常回滚整个事务
3. aiChatMessageService.createAiStreamPlaceholder(dto)
   - 生成新的雪花 aiMessageId，写入 dto，并作为占位消息 message_id
   - role = ASSISTANT
   - content = '[AI_STREAM_PLACEHOLDER]'
   - parent_msg_id = 上一步的 parentMsgId
   - task_id = dto.taskId
   - is_temp 在 XML 中固定写 1
   - sort_timestamp 在 XML 中写 IFNULL(#{sortTimestamp}, 0)
   - 调 Mapper.insertAiStreamPlaceholder 插入（INSERT IGNORE）
```

补充：

- 用户消息先插入，AI 占位后插入；因为雪花 ID 单调递增，正常情况下 `user.message_id < assistant.message_id`；
- 如果 `insertIgnore` 遇到主键冲突会静默忽略，但代码没有检查返回值，DTO 里仍然保留生成的 `aiMessageId`，后续更新会 UPDATE 0 行；
- `saveUserMessageAndCreateAiPlaceholder` 是独立事务，任何一步抛异常都会回滚本次的用户消息/占位/会话预览更新，然后流式任务报错。

### 2. 流式进行中的内存状态

- `ChatInformationDTO.aiReplyContent` 由 `MySmartSplitterAdvisor` 每次句子变化时更新为 `rawBuffer.toString()`；
- `ChatInformationDTO.splitContentJson` 同步更新；
- `ChatInformationDTO.lastSegment` 在最终保存时由 `SplitContentUtils.getLastSegment(splitContentJson)` 得到最后一个 `content`；
- 只有推给前端的首帧元数据会在第一句产出时拍一份 `ChatStreamMetaDTO` 快照。

### 3. 结束/取消阶段：回填 AI 消息 + 更新会话预览

`ConversationStoreAdvisor` 在 `doOnNext` 记录 `aiReplyStartTimestamp`（仅第一次），在 `doOnTerminate` / `doOnCancel` 调 `handleFinalLogic()`：

```text
handleFinalLogic():
  fallbackBuffer = 从 doOnNext 累积到的文本（实际保存不依赖它，仅日志兜底）
  若 StringUtils.hasText(dto.aiReplyContent):
      executeSave(dto)
  否则：日志“AI未生成有效内容”，跳过保存，占位消息保持 is_temp=1
```

`executeSave(dto)`：

```text
1. finalAiReply = dto.aiReplyContent（模型原始全文）
2. 若 finalAiReply 非空白：
     lastSegment = SplitContentUtils.getLastSegment(dto.splitContentJson)
     dto.setLastSegment(lastSegment)
     chatMessageStoreService.updateAiMessageAndSession(dto)
3. 异常全部 catch，仅 log.error("后置存储失败...")
```

`updateAiMessageAndSession(dto)` 是 `@Transactional(rollbackFor = Exception.class)`：

```text
1. aiChatMessageService.updateAiStreamFinalContent(dto)
   - 断言 content 非空白、aiReplyContent 非空白、aiReplyStartTimestamp 非空
   - UPDATE ai_chat_message SET
       content = #{content},
       split_content = 若 splitContentJson 非空则更新，否则不改这一列,
       sort_timestamp = #{aiReplyStartTimestamp},
       is_temp = 0
     WHERE message_id = aiMessageId
       AND session_id = sessionId
       AND user_id = userId
   - 不检查 affected rows；即使更新 0 行也不报错
2. aiChatSessionService.updateLastMessageByUserIdAndSessionId(userId, sessionId, dto.lastSegment)
   - 要求 lastSegment 非空白（Assert.hasText），否则抛异常触发事务回滚
   - 成功后会话列表最后消息变为 AI 回复的最后一个句子
```

最终数据库状态（正常完成时）：

- 用户消息：`role=1`, `is_temp=0`, `content=用户输入`, `parent_msg_id=本轮 parentId`, `task_id=taskId`, `sort_timestamp=userSendTimestamp`；
- AI 消息：`role=2`, `is_temp=0`, `content=模型原文全文`, `split_content=切句 JSON`, `parent_msg_id=同一个 parentId`, `task_id=同一个 taskId`, `sort_timestamp=首句时间`。

### 4. 失败与边缘情况

| 场景 | 实际行为 |
| --- | --- |
| 模型直接报错 | `FluxChatServiceImpl` 构造错误帧 + 结束帧；若 `aiReplyContent` 为空，`ConversationStoreAdvisor` 跳过保存，AI 占位保持 `is_temp=1` |
| 模型报错但已产出部分文本 | `doOnTerminate` 会按已有 `aiReplyContent` 走一次保存；能否成功取决于 `splitContentJson` 和 `lastSegment` 是否有效 |
| 用户点停止 / 发新消息取消旧任务 | 取消信号触发 `doOnCancel`，`MySmartSplitterAdvisor` 做取消收尾；有输出则回填部分内容；但若已有句子，尾部残留文本只保留在 `content`，不补进 `split_content` |
| 模型输出为空或纯空白 | 跳过保存，占位消息永久 `is_temp=1` |
| `lastSegment` 为空（例如输出只有空句子标记导致 splitContent 无有效段） | `updateLastMessage` 的 `Assert.hasText` 抛异常，整个 `updateAiMessageAndSession` 事务回滚，AI 消息更新也被撤销，占位仍 `is_temp=1`；异常被 `executeSave` 吞掉，只留日志 |
| Redis push 失败 | `onErrorResume` 吞异常继续推送 WS，不阻断流 |
| 用户离线 | `channelManager.getChannel(userId)` 为 null 或 inactive 时跳过 WS，仍写 Redis 缓存 |
| 保存事务失败 | 只记录日志，流式帧已发出，数据库无最终 AI 消息（留占位） |

### 5. 残留占位消息对后续请求的影响

- 消息接口 `listChatMessages` / `listLatestChatMessages` / `listMoreHistoryMessages` 在 Controller 原地过滤 `isTemp != 1`，所以前端历史里看不到占位消息；
- 但模型上下文的历史查询（`countBySessionIdAndUserId`、`selectLatestMessagesBySessionId`）不过滤 `is_temp`，`SpringAiPromptConvertUtil` 也只过滤 `SPRINGBOOT`；
- 因此只要曾经保存失败留下占位消息，后续请求可能把 `[AI_STREAM_PLACEHOLDER]` 当作 `ASSISTANT` 历史发给模型，且它也会占用滑动窗口条数。

### 6. 未被主链路使用的旧消息写入方法

`AiChatMessageServiceImpl` 中还保留：

- `chatPostProcess(ChatMessageCombineDTO)`（`ChatMessageStoreServiceImpl` 里也保留，但没有调用方）；
- `handleChatMessage(ChatMessageCombineDTO)`；
- `addAIReplyMessage(AiReplyMessageDTO)`。

这些是历史/合并方案，当前 `ChatTaskServiceImpl` 主链路不会调用。它们调用的是 `Mapper.insertIgnore`，且没有显式填写 `taskId`、`isTemp`、`sortTimestamp` 等，依赖 MySQL `INSERT IGNORE` 对 NULL 填默认值；维护时不要把它们当成现行落库入口。

---

## 九、流式输出、WebSocket 与缓存

### 1. `ChatChunkDTO` 帧类型

`ChatChunkDTO` 字段：

```text
sessionUuid  String   会话 UUID
content      Object   帧内容：Meta / ContentMeta / ErrorMeta / 结束用 taskId 字符串
isFirst      Boolean  首帧标记
isEnd        Boolean  结束帧标记
isError      boolean  错误帧标记（原始 boolean，见下方字段名问题）
```

按顺序出现：

| 帧 | content 类型 | 包在 `ChatChunkDTO` 里的字段 | 说明 |
| --- | --- | --- | --- |
| 首帧 | `ChatStreamMetaDTO` | `isFirst=true`, `isEnd=false` | 只有第一帧携带，后续都是文本帧 |
| 文本帧 | `ChatStreamContentMetaVO { taskId, aiReplyContent }` | `isFirst=false`, `isEnd=false` | `aiReplyContent` 是清洗后的一个句子 |
| 正常结束帧 | `String taskId` | `isEnd=true`, `isFirst=false` | 来自 `buildEndChunk()` |
| 取消结束帧 | `String taskId` | `isEnd=true`, `isFirst=false` | 取消后由 `sendCancellationFrame` 直接发 WS，不写 Redis |
| 错误帧 | `ChatStreamErrorMetaVO { taskId, errorType, errorMsg }` | `isFirst=false`, `isEnd=false`, `error=true` | 后跟一个结束帧（Token 不足分支）或后跟结束帧再抛错（通用异常分支） |

### 2. 首帧 `ChatStreamMetaDTO` 的真实内容

`FluxChatServiceImpl.executeChatStreamWithContext()`：

1. 用 `ChatClient.stream().chatClientResponse()` 接收经过整条 Advisor 链的响应；
2. 每个响应到达时，立即从上下文取 `ChatInformationDTO`，用 `BeanUtils.copyProperties` 拷贝到新的 `ChatStreamMetaDTO`；
3. 第一帧把 `sendContent` 设为该 `metaDTO` 快照，`isFirst=true`；
4. 后续帧才使用 `ChatStreamContentMetaVO`。

`ChatStreamMetaDTO` 实际字段：

```text
userId
taskId
userMessageId   (Long → String 字符串)
aiMessageId     (Long → String 字符串)
userMessage
aiReplyContent
```

重点：

- 拷贝发生在第一句从切句器输出之后，所以 `meta.aiReplyContent` 不是最终全文，而是**第一句产出时刻 `rawBuffer` 的快照**（Mock 逐字符流时通常就是第一句原始文本；真实模型一次吐多句时可能包含多句）；
- 第一句不再以普通文本帧发送；前端 `createAiReplyMessage` 用 `meta.aiReplyContent` 初始化内容，并把它作为首个 `splitContent` 项；第二句开始才由文本帧追加；
- 首句携带的是 `rawBuffer`（未经 `MarkdownCleanAdvisor` 清洗），后续文本帧是清洗后的句子；所以前端实时显示的“第一句 vs 后续句”以及“实时 vs 历史”可能存在符号/标点差异；
- `ChatStreamMetaDTO` 本身没有 `sessionUuid` 字段；`sessionUuid` 在 `ChatChunkDTO` 外层。

### 3. 推送顺序与缓存

`FluxChatServiceImpl.newStreamChatWithStorageAndPush()` / `newStreamChatWithStorageAndPushAndTelegram()` 对每个 `ChatChunkDTO`：

```text
publishOn(Schedulers.boundedElastic())
  → concatMap(chunk ->
        Redis LIST rightPush("ai:chat:stream:{sessionUuid}:{taskId}", chunk)
        → expire(key, 10 分钟)
        → 返回 chunk
        （Redis 异常时 log 并返回 chunk，不中断）
    )
  → doOnNext(chunk ->
        WebSocket 查 channelManager.getChannel(userId)
        → channel.writeAndFlush(WebSocketMessage.aiPush(chunk))
        （用户离线时只打印 warning）
    )
  → map(chunk -> 序列化为字符串，返回给调用方 Flux<String>)
```

- 写入 Redis 的 key 实际由 `uniqueKey = sessionUuid:taskId` 拼成：`ai:chat:stream:{sessionUuid}:{taskId}`，TTL 10 分钟，每帧刷新过期时间；Redis 用 `ReactiveRedisTemplate<String, ChatChunkDTO>` 默认序列化器；
- **只写不读**：代码中没有读取这个 Redis 列表的接口或重放逻辑（截断的旧实现也没有接回来），断线重连拿不到缓存；
- WebSocket 外层统一包成 `WebSocketMessage`：
  ```json
  {
    "msgType": "AI_PUSH",
    "message": { "sessionUuid": "...", "content": ..., "isFirst": false, "isEnd": false, "error": false }
  }
  ```
  `msgType` 为 `AI_PUSH` 字符串（`WsMsgTypeEnum.AI_PUSH.getCode()`）；`message` 就是 `ChatChunkDTO` 对象；
- 取消结束帧绕过 Redis，直接 `userChannel.writeAndFlush(WebSocketMessage.aiPush(cancelFrame))`；
- Telegram 推送代码已注释，当前只推送网页 WebSocket；
- 新任务在旧任务取消后入队，队列串行执行；旧任务在取消后的额外 1 个分片也会正常写入 Redis 和 WS。

### 4. 真实序列化字段（已实际运行验证）

用项目中的 `com.fasterxml.jackson.databind.ObjectMapper` 序列化 `ChatChunkDTO`，真实输出：

```json
{"sessionUuid":"sid","content":"tid","isFirst":false,"isEnd":true,"error":true}
```

- `isFirst`、`isEnd` 是包装类型 `Boolean`，Lombok 生成 `getIsFirst()` / `getIsEnd()`，Jackson 输出 `"isFirst"`、`"isEnd"`；
- `isError` 是原始类型 `boolean`，Lombok 生成 `isError()` / `setError(boolean)`，Jackson 识别出的属性名是 **`"error"`**；
- 前端 `aiMessageReceiver.js` 的 `parseChatChunk` 读取的是 `chunk.isError === true`，与后端输出的 `"error"` 不一致。

---

## 十、消息查询接口

控制器：`AiService.controller.AiChatMessageController`
统一前缀：`/ai/chat/message`
全部要求登录（`@CheckJwt`）且带 `@AiAppCors`；用户 ID 从 `UserContext` 取，不信任前端。

| 方法 | 路径 | 作用 |
| --- | --- | --- |
| GET | `/ai/chat/message/{sessionUuid}` | 查询该会话全部消息（按 `message_id` 升序） |
| GET | `/ai/chat/message/latest/{sessionUuid}` | 查询最新 N 条消息（N 默认 20） |
| GET | `/ai/chat/message/history/{sessionUuid}` | 游标上拉加载更早历史 |

### 1. 查询全部消息 `GET /{sessionUuid}`

```text
Controller:
  getSessionIdFromUuid(sessionUuid)
  → aiChatMessageService.listChatMessagesBySessionId(userId, sessionId)
  → Mapper.selectBySessionId(userId, sessionId)
      SELECT * FROM ai_chat_message
      WHERE user_id = ? AND session_id = ?
      ORDER BY message_id ASC
  → 转换 VO：
      过滤 role == SPRINGBOOT
      过滤 isTemp == 1
      BeanUtils.copyProperties(message, vo)
        - role：ChatRoleEnum
        - content：原始全文
        - splitContent：由自定义重载 setter 把 SplitContent 转成 List<SegmentItem>
        - sortTimestamp：String 格式（雪花/毫秒时间戳转字符串）
        - createTime、messageId、parentMsgId、taskId、isTemp 等
```

返回 `AppResponse<List<AiChatMessageVO>>`。

### 2. 查询最新 N 条 `GET /latest/{sessionUuid}`

参数：`limitNum`，默认 `20`，可传。

- 服务层要求 `limitNum` 必须是**偶数**（内部 `Assert.isTrue(limitNum % 2 == 0, "...必须为偶数")`），传奇数会抛 `IllegalArgumentException`；
- `limitNum <= 0` 返回空列表；
- Mapper `selectLatestMessagesBySessionId`：内层 `ORDER BY message_id DESC LIMIT #{limitNum}`，外层再 `ORDER BY t.message_id` 升序，所以 Mapper 直接返回的就是正序（最早→最新），Service 不再反转；
- Controller 转换 VO 时同样过滤 `SPRINGBOOT` 和 `isTemp == 1`。

### 3. 上拉加载历史 `GET /history/{sessionUuid}`

参数：

- `minMessageId`：**必填** `@RequestParam Long`，当前列表的最小消息 ID（游标）；
- `limitNum`：默认 `20`，只要求 `> 0`，不要求偶数。

行为：

- `Mapper.selectMoreHistoryMessages` 查 `message_id < minMessageId` 且按 `message_id DESC LIMIT`；
- 服务层 `Collections.reverse` 反转为正序（旧→新）后返回；
- 同样在 Controller 转 VO 时过滤 `SPRINGBOOT` 与 `isTemp == 1`；
- 客户端需要把返回列表的 `messageId` 最小值作为下一页 `minMessageId`。

### 4. 查询层的实际注意点

1. 三个接口都是先按 `user_id + session_id` 查，防越权；
2. 排序和分页游标全用 `message_id`，不是 `create_time`、也不是 `sort_timestamp`；
3. `SPRINGBOOT` 和 `isTemp == 1` 的过滤是在 Controller 里用 Java stream 做的，不是 SQL 条件；所以“全量查询”的 SQL 仍会读出这些消息再被丢掉；
4. `isTemp` 是 `Integer`，过滤写法是 `message.getIsTemp() != 1`；若历史脏数据为 null 会触发拆箱 NPE（当前建表列 NOT NULL DEFAULT 0，正常不会为 null）；
5. 默认最新 20 条是偶数、历史每页 20 条不校验偶数，所以默认调用不会踩“最新接口奇数报错”；`/latest` 自定义 `limitNum` 必须传偶数；
6. Swagger 里“按创建时间排序”“1 分钟最多 5 次”是旧文案；实际 SQL 按 `message_id`，`/latest`、`/history`、`/{sessionUuid}` 三个接口的 `@RateLimit` 都是 60 秒 20 次。

### 5. 其他消息服务方法（当前无 Controller 入口）

`AiChatMessageService` 里还有：

- `deleteMessageByParentMsgId(parentMsgId, sessionId)`：物理删除同一 `parent_msg_id + session_id + user_id` 的消息；
- `getLatestUserMessageBySessionId(sessionId)`：查该会话最近一条用户消息（`role=1`，Mapper 按 `create_time DESC LIMIT 1`，不是按 `message_id`）；
- `getUniqueParentAssociatedMessage(...)`：按 `parentMsgId + sessionId + userId` 查关联消息；
- `getLastChatTimestamp(userId, sessionId)`：注释说返回“最新两条中第二条”的时间，实际实现取 `listLatestChatMessages(userId, sessionId, 2)` 的索引 1（正序列表里是**最新**那条），并按 `UTC` 把 `LocalDateTime` 转毫秒，与本地时区口径不一致；目前没有调用方。

这些都不在当前聊天的 `ChatTaskService` 链路里，属于历史/扩展方法。

### 6. 消息删除

没有单独的消息删除 HTTP 接口。当前删除发生在会话层（详见 `AI会话请求流程.md` 第七节）：

- 删除会话：同一事务内删除 `ai_chat_session`、该会话全部 `ai_chat_message`、`ai_chat_session_system_prompt`、`ai_chat_keyword`；
- 账号注销：`deleteByUserId` 物理删除该用户全部消息；
- 注册初始化清理旧数据：物理删除该用户全部旧消息后重建系统会话；
- 角色聊天记录清理：按会话逐个物理删除消息。

---

## 十一、当前实现里的已知问题 / 与直觉不一致处

以下均按当前后端代码实际行为记录，方便后续决定是否修，不代表已经修改：

1. **`isError` 序列化成 `error`**：WebSocket 错误帧字段名和前端读取不一致；前端按 `isError` 判断会漏掉错误帧，可能把错误 VO 对象当作正文文本传给 `updateAiReplyMessage`。需要统一字段名（后端注解 `@JsonProperty("isError")` 或改字段/前端适配，但前端只能在你明确要求时动）。
2. **滑动窗口摘要不会进提示词**：`SummarySlidingWindowAdvisor.handleBeforeLogic` 写了 `StringUtils.hasText(historySummary) ? null : historySummary`，有摘要时反而返回 null。
3. **摘要生成是占位**：`SparkSummarySlidingWindowBusinessService.generateSummaryConversationModel` 直接返回 `"总结完毕"`，没有调用模型；因此数据库里存的摘要没有实际语义。
4. **摘要取样位置可疑**：取的是“最新窗口的最老 10 条”，而不是被移出窗口的历史 10 条；结合上面两点，目前只影响计数和写库，不影响模型输入。
5. **`split_ai_message` 开关是摆设**：没有任何消息链路读取，切分始终开启。
6. **首帧与数据库清洗口径不一致**：首帧 `meta.aiReplyContent` 是未清洗的 `rawBuffer` 快照，且承载第一句文本；后续帧是 `MarkdownClean` 清洗后的句子；数据库 `content` 是原始全文、`split_content` 只做切句基础清洗。实时拼接结果可能和历史分段结果存在标点/符号差异。
7. **取消时尾部可能对不齐**：已有句子后取消，尾部未成句的文本保留在 `content`，不补进 `split_content`；`lastSegment` 仍取旧 `split_content` 最后一句，导致预览/分段与全文略有差异。
8. **占位消息会进入模型上下文和计数**：`is_temp=1` 只在消息 Controller 转 VO 时过滤；上下文查询和窗口计数不过滤，残留 `[AI_STREAM_PLACEHOLDER]` 可能被喂给模型或占用窗口。消息总数若因为残留/异常变成奇数，滑动窗口的偶数断言还会抛异常。
9. **保存异常被吞**：`ConversationStoreAdvisor.executeSave` 捕获所有异常只打日志；事务内 `updateAiStreamFinalContent` + `updateLastMessage` 任一步失败会整体回滚，但流式任务仍正常结束，前端看到回复，数据库可能仍是临时占位。
10. **Redis 流式缓存只写不读**：`ai:chat:stream:{sessionUuid}:{taskId}` 有写入和 10 分钟过期，但没有读取/重放接口；断线重连无法靠它恢复。
11. **集群状态在本地内存**：取消信号、当前任务、取消锁、完成信号都是 JVM 内 Map；多实例部署时取消与队列状态不同步（代码注释已标注）。
12. **`INSERT IGNORE` 掩盖问题**：消息插入用 `INSERT IGNORE` 且不检查返回值；重复主键、字段约束不满足可能静默忽略或填默认值（例如用户消息的 `is_temp` 依赖默认值 0），后续更新 0 行也不报错。
13. **查询/排序口径**：后端按 `message_id` 排，前端按 `sortTimestamp` 排，AI 消息 `sort_timestamp` 是首句时间而非首 token 到达时间；AI 占位 `create_time` 是请求开始时间而非完成时间。
14. **旧代码残留**：`addAIReplyMessage`、`handleChatMessage`、`chatPostProcess`、`getLastChatTimestamp`、`StructuredDataAdvisor`、`AppendOnlyAdvisor`、`CheckSplitContentJsonAdvisor`、`StreamOutputInspectorAdvisor`、`GetConversationContextAdvisor`、`SlidingWindowAdvisor` 等未接入当前主链路，部分注释/字段说明（如 `parent_msg_id`、`role 固定为3`）与实际不一致。
15. **数据库建表脚本与存量库可能不一致**：`ai_chat_message` 脚本里仍保留 `normal_unread_count`、`split_unread_count`、`summary_content` 等旧列，代码基本不用；`ai_chat_session` 的 `is_recycle` / `is_deleted` 脚本已删除，但已有 MySQL 表不会自动删列，需要手工迁移。

---

## 十二、一次完整请求时序（正常完成）

```text
[1] 前端 POST /ai/chat/send
      { sessionUuid, message, roleId, userSendTimestamp? }
    → AiChatController
       userId = UserContext.getUserId()
       taskId = UUID
       userMessageId = Snowflake
       isActiveMessage = false
    → 返回 "{sessionUuid}:{taskId}:{userMessageId}"
    → ChatTaskServiceImpl.addAiChatTaskToQueue()
       取消该会话当前执行任务（如有）
       Redis 队列 rightPush 新任务
       若该会话当前无执行器 → 抢 Redis 锁 → 开始消费队列

[2] 队列取出任务 startAiStreamChatTask()
    → FluxChatServiceImpl.newStreamChatWithStorageAndPushAndTelegram()
      → summarySlidingWindowChatForAiActive()
        → ChatClient + Advisor 链

[3] Advisor before（顺序 0 → 30 → 40 → 50）
      0   SingleActiveSession：创建/激活会话，得到 sessionId
      5   PersonaFill：加载角色 persona
      20  SummarySlidingWindow：读最新 ≤20 条历史消息，转成 Spring AI 消息
      30  PromptTemplateRender：渲染系统模板 + 历史 + 当前用户消息，设置 fullPromptText
      40  TokenCounting：统计输入 token，扣减输入 token
      50  ConversationStore.before：
            插入用户消息（role=1, parentMsgId, taskId, sort_timestamp=userSendTimestamp）
            更新会话 last_message_content = 用户消息
            插入 AI 占位消息（role=2, content='[AI_STREAM_PLACEHOLDER]', is_temp=1, sort_timestamp=0）
      60  MySmartSplitter 准备 rawBuffer/句子列表

[4] 模型流式输出（MockChatModel 当前按字符 + 延迟产出）
    → SimpleLogger → MySmartSplitter
      累积 rawBuffer；达到切分条件就产出一句
      更新 DTO.aiReplyContent = rawBuffer 全文
      更新 DTO.splitContentJson
      记录句子 timestamp
      向下游发句子

[5] 下游（内 → 外）
      ConversationStore.doOnNext：
        首次收到句子时设置 aiReplyStartTimestamp
        fallbackBuffer 追加
      MarkdownClean：
        清洗每个句子（去 markdown 符号）
      FluxChatServiceImpl：
        首帧：metaDTO 快照 → ChatChunkDTO(isFirst=true)
        后续帧：ChatStreamContentMetaVO → ChatChunkDTO
        正常结束：concatWith 结束帧（content=taskId, isEnd=true）
        → ChatTaskServiceImpl.takeWhile 透传（除非取消）
        → Redis rightPush + expire 10 分钟
        → WebSocket 推 AI_PUSH 帧

[6] 流终止
      MySmartSplitter.doOnTerminate：把剩余 buffer 作为最后一句 + 更新 splitContentJson
      ConversationStore.doOnTerminate：
        aiReplyContent 非空 → executeSave
        → updateAiMessageAndSession（事务）
            更新 AI 消息：content=原文、split_content=JSON、sort_timestamp=首句时间、is_temp=0
            更新会话 last_message_content = splitContent 最后一句
      TokenCounting.doOnTerminate：
        用 DTO.aiReplyContent（原始全文）统计输出 token 并扣减
      SummarySlidingWindow.doOnTerminate：
        计算并保存摘要（当前固定 "总结完毕"）
      ChatTaskServiceImpl.doFinally：
        清理取消/完成信号 Map
      队列 removeFirstTask，继续消费下一个任务直到队列空，释放 Redis 锁
```

取消时差异：

```text
取消信号 → cancelRequested=true，再放行 1 个分片后 takeWhile 取消上游
  → 各层 doOnCancel 触发：
      MySmartSplitter 取消收尾（已有句子时不补尾）
      ConversationStore 保存已有 aiReplyContent（可能为部分内容）
      TokenCounting 扣已有输出 token
      SummarySlidingWindow 触发摘要流程
  → 主任务 then 中 sendCancellationFrame 直接推 WS 取消结束帧
  → 队列继续处理新入队的下一条任务
```