# AI 任务队列与取消机制说明

> 范围：用户发送消息后，任务如何进入队列、如何被调度执行、如何被取消，以及“取消时不能把一句话说一半”这条要求为什么把代码搞复杂。
>
> 依据代码：`AiChatController.java`、`ChatTaskServiceImpl.java`、`ChatTaskService.java`、`AiChatQueueRedisUtil.java`、`AiChatQueueTask.java`、`FluxChatServiceImpl.java`、`MySmartSplitterAdvisor.java`、`TextSplitterUtils.java`。
>
> 说明：本文只按当前代码现状做分析，不改业务代码；引用行号以当前工作区为准。

---

## 一、先看结论

1. **这里的“消息队列”不是 MQ，而是“Redis List + 会话级懒启动消费器”**：
   - 每个 `(userId, sessionUuid)` 一个 Redis List：`ai:chat:queue:{userId}:{sessionUuid}`；
   - 队列没有常驻消费者线程，也没有定时轮询；只有 `POST /ai/chat/send` 入队时，发现该会话“当前没有执行任务”，才会启动一次消费循环；
   - 一个会话同一时刻只允许一个队列消费循环，靠 Redisson 锁 `lock:ai:chat:queue:{userId}:{sessionUuid}` 串行化；
   - 队列里只存 `AiChatQueueTask`，连 `userId`、`sessionUuid` 都不在任务对象里，而是放在 Redis Key 上。

2. **代码复杂的主要来源不是队列本身，而是四件事叠在一起**：
   - **取消写了两层**：任务层 `ChatTaskServiceImpl` 有 `POST_CANCEL_CHUNKS = 1` + `takeWhile`，切句层 `MySmartSplitterAdvisor` 又有一套 `stopState`（0/1/2）+ `filter` + `takeUntil`；
   - **状态一半在 Redis、一半在 JVM 本地**：队列和锁在 Redis，取消信号、当前任务、取消锁、完成信号全在 `ConcurrentHashMap`；分布式锁和本地内存状态互相不匹配；
   - **消费循环用了 `Mono.usingWhen` + `expand` + `doFinally` 多层响应式组合**，理解成本高，而且失败、空队列、并发入队的边界不直观；
   - **正式链路里混了历史代码和死代码**：主动消息任务、测试入口、未使用的 Map/常量、未使用的完成信号都还在。

3. **关于你说的“下游必须说两句话才行、不能一句说一半”**：
   - 代码里**没有**字面上的“必须输出两句”判断；能对应上的，是两处“取消后再放行一次”的设计：
     - 任务层 `takeWhile` + `POST_CANCEL_CHUNKS = 1`：取消后允许**再多放行 1 个 `ChatChunkDTO` 帧**，再下一个帧到来时才取消上游；
     - 切句层 `MySmartSplitterAdvisor.stopState`：`doOnCancel` 时置 1，下一句通过后置 2，`takeUntil` 结束，注释写的是“用户取消，准备补完最后一节”。
   - 这两层不是同一个粒度：**任务层数的是“帧”，不是字符，也不是句子**；切句层数的才是句子。当前外层取消会一路 cancel 到模型源，`doOnCancel` 触发时整条订阅已经在取消，内层 `stopState` 基本等不到“下一句”再置 2，所以“补完最后一节”这条路径并不可靠。
   - 因此，当前实现**不能严格保证“取消时一定说完完整句”**，也不能保证“说两句”；真正把“残余尾巴补进数据库分段”的逻辑也不完整（见第四章）。
   - **能简化**。如果“不能半句”是硬要求，这件事应该只在**切句层**实现一次：用一个“不直接取消订阅”的停止信号，让切句器吐完当前完整句后再结束流；任务层只负责等待流结束，不再自己数分片。如果“不能半句”不是硬要求，就只保留任务层立即取消，把切句层的 `stopState` 删掉。两套不要同时存在。

4. **当前最值得先注意的功能问题**（详见第五章）：
   - 队列刚排空、新任务恰好入队时，有概率出现“新任务留在 Redis 队列里，但没有执行器来消费”的丢失唤醒竞态；
   - 新消息只取消“正在执行的任务”，**不会取消已经排在队列里的旧任务**；快速连续发 A、B、C 时，B 仍可能在 A 结束后被回答，然后才轮到 C；
   - 任务失败被 `onErrorResume` 吞掉，随后队首任务照样被删除；失败没有重试、没有死信，甚至可能没有给前端发结束/错误帧；
   - `POST /ai/chat/send` 的入队是 fire-and-forget `.subscribe()`，入队失败时接口仍会返回“消息已提交”；
   - `/ai/chat/stop` 不带 `userId`，只按 `sessionUuid:taskId` 找取消信号，没有归属校验；找不到时也返回成功；
   - 多个本地 Map 和 Redisson 分布式锁并存，多实例下取消和调度状态不互通（代码自己的 TODO 也写了）。

---

## 二、参与文件与职责

| 文件 | 当前职责 |
| --- | --- |
| `AiService/controller/AiChatController.java` | 对外入口：`POST /ai/chat/send` 补齐 `taskId`、`userMessageId`、`userSendTimestamp`、`userId`、`isActiveMessage`，调用入队后立即返回；`POST /ai/chat/stop` 调停止方法 |
| `AiService/service/facade/ChatTaskService.java` | 任务服务接口：入队、测试用提交、执行流式任务、停止任务、主动消息流式任务 |
| `AiService/service/facade/impl/ChatTaskServiceImpl.java` | 核心实现：取消当前任务、入 Redis 队列、Redisson 锁、队列消费、注册取消信号、流式 `takeWhile`、取消帧、清理状态 |
| `AiService/utils/AiChatQueueRedisUtil.java` | 对 Redis List 的封装：`rightPush` 入队、`index(0)` 看队首、`leftPop` 出队、`size`、`range`、`delete`、刷新 2 小时 TTL |
| `AiService/dto/redis/AiChatQueueTask.java` | 队列任务 DTO：`taskId`、`message`、`roleId`、`userSendTimestamp`、`userMessageId`、`isActiveMessage` |
| `AiService/service/facade/impl/FluxChatServiceImpl.java` | 把模型流包装成 `ChatChunkDTO`：首帧元数据、普通文本帧、结束帧；每帧写 Redis 流缓存并推 WebSocket；提供取消结束帧 `sendCancellationFrame()` |
| `AiService/aiClient/advisor/MySmartSplitterAdvisor.java` | 对模型原始字符流做切句；维护 `rawBuffer`、`allSentencesWithTime`、`stopState`，流结束/取消时回填 `ChatInformationDTO` |
| `AiService/utils/TextSplitterUtils.java` | 真正的切句规则：标点、换行、代码块/引号/表格等保护、`minLength = 20`、流结束时输出剩余 buffer |

---

## 三、全链路：一条用户消息是怎么被回答的

### 3.1 `POST /ai/chat/send`

`AiChatController.sendChatMessage()`（`AiChatController.java:48-67`）：

1. 接收 `AiChatDTO`，`message` 做 `@NotBlank` 校验；
2. 生成 `taskId = UUID.randomUUID().toString()`；
3. `userMessageId` 前端没传就生成雪花 ID；
4. `userSendTimestamp` 没传就填当前毫秒；
5. `userId` 强制从 `UserContext.getUserId()` 取；
6. `isActiveMessage` 强制设为 `FALSE`；
7. 调用 `chatTaskService.addAiChatTaskToQueue(aiChatDTO)`；
8. **立刻返回** `AppResponse.success(sessionUuid + ":" + taskId + ":" + userMessageId, "消息已提交")`。

所以 HTTP 返回只代表“任务提交动作被调用”，不代表模型已经开始回答，也不代表入 Redis 成功。

### 3.2 `addAiChatTaskToQueue()`：取消旧任务 + 入队 + 决定是否启动消费

`ChatTaskServiceImpl.addAiChatTaskToQueue()`（`ChatTaskServiceImpl.java:95-135`）：

```text
userSessionKey = "{userId}:{sessionUuid}"

① cancelCurrentTaskIfRunning(userSessionKey)
     ├─ 用 CANCEL_LOCK_MAP.putIfAbsent 防重入
     ├─ 查 CURRENT_EXECUTING_TASK 找当前正在执行的任务 uniqueKey
     ├─ 从 CHAT_CANCELLER_MAP 取 cancelSink
     └─ cancelSink.tryEmitEmpty() 发取消信号，不等待旧任务结束
         doFinally 里立刻移除 CANCEL_LOCK_MAP

② aiChatQueueRedisUtil.enqueueTask(userId, sessionUuid, task)
     Redis LIST rightPush，随后 expire 2 小时

③ 检查 CURRENT_EXECUTING_TASK.containsKey(userSessionKey)
     ├─ 已有执行中任务 → 不启动新的消费循环，只等当前循环处理
     └─ 没有执行中任务 → executeChatQueueReactive(userId, sessionUuid)

④ 整个 Mono 链最后直接 .subscribe()，方法立即返回
```

关键细节：

- 队列任务 `AiChatQueueTask` 只从 `AiChatDTO` 拷了 6 个字段：`taskId`、`message`、`roleId`、`userSendTimestamp`、`userMessageId`、`isActiveMessage`；`userId`、`sessionUuid` 由 Redis Key 携带，后续 `executeSingleTask` 再拼回 `AiChatDTO`；
- `roleId == null` 时在这里补成 `1`；
- 取消只针对 `CURRENT_EXECUTING_TASK` 当前指向的任务，**不会清空或取消队列里已经排着的其他任务**（代码注释明确写了“不再调用 clearQueue，直接入队新任务”）；
- 第 ③ 步的“检查 `CURRENT_EXECUTING_TASK`”和后面的消费循环抢锁不是原子操作，存在竞态（第五章详述）。

### 3.3 `executeChatQueueReactive()`：拿会话级锁，启动消费循环

`ChatTaskServiceImpl.executeChatQueueReactive()`（`ChatTaskServiceImpl.java:217-258`）：

```text
lockKey = "lock:ai:chat:queue:{userId}:{sessionUuid}"
lock = redissonReactiveClient.getLock(lockKey)

Mono.usingWhen(
    资源获取：lock.tryLock(0, -1, TimeUnit.SECONDS)
             成功 → 返回 lock
             失败 → Mono.empty()，直接不执行
    业务执行：processQueue(userId, sessionUuid)
    正常释放：safeUnlock(lock, "正常完成")
    异常释放：safeUnlock(lock, "执行异常")
    取消释放：safeUnlock(lock, "流程取消")
)
.onErrorResume(全局异常兜底 → 只打日志，返回 Mono.empty())
.doFinally(移除 CURRENT_EXECUTING_TASK[userSessionKey])
```

- `tryLock(0, -1, SECONDS)`：`waitTime = 0` 表示不等待，立即抢锁；`leaseTime = -1` 表示交给 Redisson 看门狗续期；
- 锁一直持有到**整个队列处理完**才释放，不是每个任务释放一次；
- `safeUnlock()` 对 `IllegalMonitorStateException` 做了忽略（认为锁可能已超时自动释放），其他解锁异常也只打日志。

### 3.4 `processQueue()` + `executeSingleTask()`：用 `expand` 循环消费

`processQueue()`（`ChatTaskServiceImpl.java:278-299`）：

```text
getQueueSize(userId, sessionUuid)
  .filter(size -> size > 0)
  .flatMap(size -> executeSingleTask(userId, sessionUuid))
  .expand(lastResult ->
      getQueueSize(...)
        .flatMap(size -> size > 0 ? executeSingleTask(...) : Mono.empty())
  )
  .then()
  .doFinally(移除 CURRENT_EXECUTING_TASK[userSessionKey])
```

`executeSingleTask()`（`ChatTaskServiceImpl.java:304-353`）：

1. `peekFirstTask()`：用 `index(key, 0)` 读队首，**只看不删**，同时刷新 TTL；
2. 把任务还原成 `AiChatDTO`；
3. `CURRENT_EXECUTING_TASK.put(userSessionKey, sessionUuid + ":" + taskId)`；
4. 调用 `startAiStreamChatTask(dto)`；
5. 任务异常时 `.onErrorResume` 只打 `log.error`，返回空；
6. **无论成功还是失败**，都执行 `removeFirstTask()`：`leftPop` 删除队首并刷新 TTL；
7. 返回 `true`，`expand` 再查队列大小，直到队列为空。

也就是说，消费循环的实际单位是：

```text
看队首(peek) → 执行(startAiStreamChatTask) → 删队首(leftPop) → 再看队首...
```

每一步是独立的 Redis 请求；`peek` 和 `leftPop` 之间不是原子操作。

### 3.5 `startAiStreamChatTask()`：注册取消信号 + 消费流 + 取消后发结束帧

`ChatTaskServiceImpl.startAiStreamChatTask()`（`ChatTaskServiceImpl.java:359-412`）：

```text
uniqueKey = sessionUuid + ":" + taskId

1) 创建 cancelSink = Sinks.empty()           → 放入 CHAT_CANCELLER_MAP[uniqueKey]
   创建 completionSink = Sinks.one()         → 放入 TASK_COMPLETION_MAP[uniqueKey]

2) 状态：
   AtomicBoolean cancelRequested = false
   POST_CANCEL_CHUNKS = 1
   AtomicInteger producerRemaining = 0

3) cancelHandler = cancelSink.asMono()
       .doOnSuccess(v -> {
           cancelRequested.set(true);
           producerRemaining.set(1);
       })

4) mainTask = fluxChatService.newStreamChatWithStorageAndPushAndTelegram(aiChatDTO)
       .takeWhile(chunk -> {
           if (!cancelRequested.get()) return true;
           int left = producerRemaining.getAndDecrement();
           return left > 0;   // 取消后最多再放行 1 个帧
       })
       .then(Mono.defer(() -> {
           if (cancelRequested.get()) {
               fluxChatService.sendCancellationFrame(uniqueKey, userId);
           }
           return Mono.empty();
       }))
       .doOnSubscribe(subscription -> cancelHandler.subscribe())
       .then()

5) return mainTask.doFinally(signal -> {
       CHAT_CANCELLER_MAP.remove(uniqueKey);
       TASK_COMPLETION_MAP.remove(uniqueKey);
       completionSink.tryEmitEmpty();
   })
```

几个容易误读的点：

- `newStreamChatWithStorageAndPushAndTelegram()` 返回的是 `Flux<String>`，每个元素是一个 **序列化后的 `ChatChunkDTO` JSON 字符串**；所以 `takeWhile` 里的 `chunk` 是“一帧”，不是模型的一个字符；
- `cancelHandler` 是在 `doOnSubscribe` 时单独订阅到 `cancelSink` 的，和主任务并行；主任务完成时 `doFinally` 并没有主动终止 `cancelSink`；
- `completionSink` / `TASK_COMPLETION_MAP` 只被写入、清理、`tryEmitEmpty()`，整个代码里**没有任何地方等待它**；
- 正常结束或异常结束时，`doFinally` 都会移除 `CHAT_CANCELLER_MAP` 与 `TASK_COMPLETION_MAP`。

### 3.6 `POST /ai/chat/stop`

`AiChatController.stopChatMessage()`（`AiChatController.java:69-79`）→ `ChatTaskServiceImpl.stopAiStreamChatTask()`（`ChatTaskServiceImpl.java:419-428`）：

```text
uniqueKey = sessionUuid + ":" + taskId
sink = CHAT_CANCELLER_MAP.get(uniqueKey)
if (sink != null) {
    sink.tryEmitEmpty();   // 发取消信号
}
// 找不到也不报错，Controller 固定返回 "AI流式对话已停止"
```

这里没有校验这个 `taskId` 是否属于当前登录用户，也没有校验 `userId`；只要能提供 `sessionUuid + taskId`，就能对对应任务发出取消信号。

### 3.7 下游 Advisors 与帧输出

`FluxChatServiceImpl.summarySlidingWindowChatForAiActive()`（约 `FluxChatServiceImpl.java:271-283`）组装 Advisor 链，其中包含 `new MySmartSplitterAdvisor(20)`。模型原始流先经过各 Advisor，最终由 `MySmartSplitterAdvisor` 输出**一句一个元素**的文本流。

然后 `FluxChatServiceImpl.executeChatStreamWithContext()`（`FluxChatServiceImpl.java:363-437`）把它包装成 `ChatChunkDTO` 流：

| 帧 | `isFirst` | `isEnd` | `content` |
| --- | --- | --- | --- |
| 首帧 | `true` | `false` | `ChatStreamMetaDTO`，其中 `aiReplyContent` 是**发出首句时 `rawBuffer` 的快照**，通常就是第一句原始文本 |
| 文本帧 | `false` | `false` | `ChatStreamContentMetaVO { taskId, aiReplyContent }`，一句一个帧 |
| 结束帧 | `false` | `true` | `taskId`（`buildEndChunk()`） |
| 错误帧 | `false` | `false` | `ChatStreamErrorMetaVO { taskId, errorType, errorMsg }`，`isError=true` |

注意：**第一句文本不是单独的普通文本帧，而是塞在首帧 meta 的 `aiReplyContent` 里**；第二句开始才是普通文本帧。这也是“下游帧数量”和“句数”并不直接相等的原因。

`newStreamChatWithStorageAndPushAndTelegram()`（`FluxChatServiceImpl.java:195-251`）对每个帧：

1. `publishOn(Schedulers.boundedElastic())`；
2. `concatMap` 写 Redis List `ai:chat:stream:{sessionUuid}:{taskId}`，并刷新 10 分钟 TTL；Redis 失败时 `.onErrorResume` 打日志继续；
3. `doOnNext` 直接按 `userId` 找本机 Netty Channel 推 WebSocket；用户不在线只记日志；
4. 序列化成 JSON 字符串继续往后传；
5. Telegram 推送代码块已被注释，当前不生效。

---

## 四、核心问题：取消与“完整句”为什么绕

### 4.1 任务层看到的“分片”是什么

`ChatTaskServiceImpl` 的 `takeWhile` 作用在 `Flux<String>` 上，元素是 `ChatChunkDTO` JSON。流里的帧顺序是：

```text
第 1 帧：首帧 meta（内容里带第一句原始文本）
第 2 帧：第二句（普通文本帧）
第 3 帧：第三句
...
最后：结束帧（isEnd=true）
```

所以：

- `POST_CANCEL_CHUNKS = 1` 的 “1 个分片” 是 **1 个帧**；
- 这个帧可能是下一句文本帧，也可能是结束帧，甚至在还没出首句时是首帧 meta；
- 它不代表“1 个字符”，也不严格等于“1 句完整的话”。

### 4.2 两层“取消后多放行一次”

#### 第一层：任务层 `ChatTaskServiceImpl`

```text
取消信号到达：
  cancelRequested = true
  producerRemaining = 1

takeWhile 收到第 N 帧：
  cancelRequested=true → getAndDecrement() 返回 1 → 放行该帧（返回 true）

takeWhile 收到第 N+1 帧：
  getAndDecrement() 返回 0 → 返回 false
  → takeWhile 终止下游并取消上游
```

结果：

- 从**前端收到的帧**看：取消后最多再收到 1 个完整帧，然后收到 `sendCancellationFrame()` 直接推的取消结束帧（`isEnd=true`，`content=taskId`，不写 Redis 流缓存）；
- 但如果“第 N 帧”正好已经是正常结束帧，`takeWhile` 会把它放行，流随后正常完成，`.then` 里又会因为 `cancelRequested=true` 再发一个取消结束帧，于是**可能出现两个 `isEnd=true` 的结束帧**（一个来自正常流，一个来自取消帧）；
- 如果模型流在取消后一直不再产出帧，`takeWhile` 要等到下一个帧到来才会返回 `false` 取消上游；取消能否及时结束依赖上游还会不会继续吐数据（或依赖底层模型超时）。

#### 第二层：切句层 `MySmartSplitterAdvisor`

`MySmartSplitterAdvisor.adviseStream()`（`MySmartSplitterAdvisor.java:51-113`）：

```text
stopState 初值 = 0

chain.nextStream(request)
  .doOnNext(res -> {
      if (stopState < 2) {
          lastResponseRef.set(res);
          rawBuffer.append(text);       // 原始字符进 rawBuffer
      }
  })
  .doOnCancel(() -> {
      log.info("用户取消，准备补完最后一节...");
      stopState.compareAndSet(0, 1);    // 取消 → 1
  })
  .transform(upstream -> TextSplitterUtils.splitStream(
          upstream.mapNotNull(text), minLength=20))
  .filter(_ -> stopState.get() < 2)
  .doOnNext(sentence -> {
      allSentencesWithTime.add(sentence, timestamp);
      chatInfoDTO.setAiReplyContent(rawBuffer.toString());
      chatInfoDTO.setSplitContentJson(json);
      if (stopState.get() == 1) {       // 取消后放行的这一句
          stopState.set(2);             // → 2
      }
  })
  .map(sentence -> copyResponseWithNewContent(...))
  .takeUntil(res -> stopState.get() == 2)
  .doOnTerminate(() -> handleFinalStorage(..., SignalType.ON_COMPLETE))
  .doOnCancel(() -> handleFinalStorage(..., SignalType.CANCEL))
```

设计意图写得很清楚：`stopState=1` 表示“已收到取消，但还没吐完最后一句”；下一句完整句子通过时置 `2`，`takeUntil` 放行这一句后结束流，也就是“把当前这一节补完”。

**但按当前算子顺序，这层实际很难生效：**

1. 任务层 `takeWhile` 返回 `false` 时，是从**下游**取消整条订阅；
2. 取消信号从 `takeWhile` 一路向上游传：`publishOn` → `concatMap` → `doOnNext(WS)` → `FluxChatServiceImpl` 的 `map` → `MySmartSplitterAdvisor` 的 `doOnCancel(handleFinalStorage)` → `takeUntil` → `doOnNext(sentence)` → `filter` → `splitStream` → `doOnCancel(stopState=1)` → 原始模型流；
3. 等 `doOnCancel(stopState=1)` 执行时，整条链已经处于取消状态，上游不会再送新的原始字符进来，`splitStream` 也不会再吐下一句；
4. 所以 `doOnNext(sentence)` 里把 `stopState` 从 1 改成 2 的分支，在“外部取消”这条路径下基本没有机会执行。它更像是早期设计留下的第二套保险，和现在外层的取消方式并不匹配。

另外 `TextSplitterUtils.splitStream()`（`TextSplitterUtils.java:174-183`）在正常结束时会 `concatWith(handleRemainingBuffer(buffer))`，把未到切分条件的残余文本作为最后一句输出；但取消是直接 cancel 上游，`concatWith` 不会执行，所以残余文本不会自动成为一句。

### 4.3 取消收尾：数据库里的内容可能仍是半句

`MySmartSplitterAdvisor.handleFinalStorage()`（`MySmartSplitterAdvisor.java:119-140`）：

```text
if (signalType == SignalType.CANCEL
        && allSentencesWithTime.isEmpty()
        && !rawBuffer.isEmpty()) {
    // 只有“还没产出过任何句子”时，才把 rawBuffer 清洗后补成唯一一句
    allSentencesWithTime.add(cleanSingleSentence(rawBuffer));
}

if (!allSentencesWithTime.isEmpty()) {
    chatInfoDTO.setSplitContentJson(...);
    chatInfoDTO.setAiReplyContent(rawBuffer.toString());
}
```

也就是说：

- 取消时如果**一句都还没说出**：`rawBuffer` 会被补进 `splitContentJson`；
- 取消时**已经说出过句子**：后面的残余尾巴不会再补进 `splitContentJson`，但 `aiReplyContent` / 数据库 `content` 仍然是完整的 `rawBuffer`（包含半句尾巴）；
- 所以最终可能是：前端通过 WebSocket 收到的是完整句子帧 + 结束帧，但数据库里 `content` 末尾有半句、`split_content` 里没有这半句，两者口径不一致。

### 4.4 “两句话”这个说法对应到代码是什么

- 代码里**没有**“至少两句才结束/必须说两句”的判断；
- 能对应“两次”的，是上面两处各自写了“取消后再放行一次”：
  - 任务层多放行 1 个 `ChatChunkDTO` 帧；
  - 切句层多放行 1 个完整句子；
- 但它们既不是同一层，也不是同一种计数单位，实际叠加结果并不是稳定“两句”：按当前外层取消路径，通常最多只多出任务层的 1 帧，切句层基本没机会补句；如果碰到尾帧，还会出现重复结束帧；
- 如果业务要求是“取消时必须把当前正在说的这句话补完整”，正确做法不是任务层数帧 + 切句层次数，而是**只在切句层建立一个可等待句尾的停止机制**（见第六章）。如果业务要求只是“前端不要收到半句帧”，那么现在切句器本身已经保证正常帧是完整句，问题主要在数据库收尾和重复结束帧。

---

## 五、当前设计的主要问题

### 5.1 功能/正确性风险

| 级别 | 问题 | 代码依据与后果 |
| --- | --- | --- |
| 高 | **队列丢失唤醒竞态**：新任务入队时，旧消费循环刚好检查完“队列为空”但还没清理执行标记/释放锁，新入队请求会认为“已有任务执行中”而不启动新消费循环；旧循环随后退出，新任务留在 Redis 队列中无人消费，直到用户再发一条消息或服务重启 | `addAiChatTaskToQueue` 的 `CURRENT_EXECUTING_TASK.containsKey()` 判断（`ChatTaskServiceImpl.java:126-133`）与 `processQueue` 最后一次 `getQueueSize`（`:287-293`）、`doFinally` 清理（`:254-257`、`:295-298`）之间没有原子保护；`executeChatQueueReactive` 抢锁失败直接返回 `Mono.empty()`，也不会重试 |
| 高 | **只取消当前任务，不处理排队中的旧任务**：A 正在执行时来 B，B 取消 A 后入队；在 A 还没彻底结束前又来 C，C 再次给 A 发取消信号，B 留在队列；A 结束后队列会继续执行 B，再执行 C。用户可能只想保留最新一条消息，但 B 仍会被回答 | `cancelCurrentTaskIfRunning` 只看 `CURRENT_EXECUTING_TASK`（`:181`）；队列是 FIFO，且注释明确“不再调用 clearQueue”（`:121-123`） |
| 高 | **“取消后补完整句”没有被真正保证**：任务层按帧计数，可能多放行的是结束帧/首帧；切句层 `stopState` 在外部取消时基本等不到下一句；数据库 `content` 可能带半句，`split_content` 不补尾巴 | `ChatTaskServiceImpl.java:370-399`、`MySmartSplitterAdvisor.java:61-112`、`:119-140`；`TextSplitterUtils.splitStream` 的 `concatWith` 在取消时不执行 |
| 高 | **取消时可能重复结束帧**：取消信号到达时，下一个被 `takeWhile` 放行的帧如果正好是正常结束帧，流正常结束，`.then` 又会 `sendCancellationFrame()` 发一个 `isEnd=true` 帧 | `FluxChatServiceImpl.java:414` 固定 `concatWith(buildEndChunk)`；`ChatTaskServiceImpl.java:394-399` 在 `cancelRequested` 时无条件发取消帧 |
| 高 | **失败被吞掉且任务照样删除**：`executeSingleTask` 的 `onErrorResume` 只打日志；之后仍 `removeFirstTask()`；没有重试、没有死信、没有任务状态。若在产出任何错误帧之前失败（例如 `executeChatStreamWithContext` 初始化直接返回 `Flux.error`），前端可能收不到错误/结束帧，界面一直停在等待状态 | `ChatTaskServiceImpl.java:328-344`；`FluxChatServiceImpl.java:433-436` |
| 高 | **入队是 fire-and-forget，接口仍返回成功**：`.subscribe()` 没有错误消费者；取消/入队 Redis 异常可能只被 Reactor 丢弃或打默认日志，但 HTTP 已返回“消息已提交” | `ChatTaskServiceImpl.java:121-134` |
| 高 | **`/ai/chat/stop` 没有归属校验**：只按 `sessionUuid:taskId` 取本地 `cancelSink`，不验证 `userId`；且接口不传 `UserContext` 的 userId。知道/猜到 key 的其他用户可以对任务发取消；找不到任务也返回成功 | `AiChatController.java:69-79`、`ChatTaskServiceImpl.java:419-428` |
| 中 | **本地状态 + 分布式锁混用，多实例失效**：队列和 Redisson 锁在 Redis，`CHAT_CANCELLER_MAP`、`CURRENT_EXECUTING_TASK`、`CANCEL_LOCK_MAP`、`TASK_COMPLETION_MAP` 都是 JVM 本地；A 实例执行任务、B 实例收到 `/stop` 或新消息时看不到 A 的取消信号和当前任务 | 字段定义 `ChatTaskServiceImpl.java:37-66`；注释 TODO `:42-48` 已标出 |
| 中 | **`peek + leftPop` 非原子、Redis 往返多**：`getQueueSize`、`peekFirstTask`、`removeFirstTask` 每轮多次请求；若执行中进程崩溃，任务仍留在队列，重启后若被触发会重复执行；若在删除后崩溃则丢失。当前没有幂等/任务状态表 | `AiChatQueueRedisUtil.java:42-88`、`ChatTaskServiceImpl.java:308-344` |
| 中 | **`CANCEL_LOCK_MAP` 实际保护很弱**：`cancelCurrentTaskIfRunning` 在发完信号的 `doFinally` 里马上移除锁，并不等待旧任务完成；“不可重入”只覆盖发信号的一瞬间。并发新消息可能给同一个已终止 sink 重复发信号，`tryEmitEmpty()` 失败只打日志 | `ChatTaskServiceImpl.java:174-211` |
| 中 | **应用重启后队列不会自动恢复执行**：队列没有常驻消费者/定时扫描；只有新消息入队且判定“无执行中任务”时才会启动 `executeChatQueueReactive`。Redis 里遗留的队列只能等下一次发送或过期（2 小时 TTL） | `addAiChatTaskToQueue` 是唯一启动入口 |
| 中 | **锁覆盖整个队列排空过程**：一次消费循环持有 Redisson 锁直到队列全部处理完；任务多时锁长期占用。Redisson 看门狗会续期，但语义上把“会话串行”做成了“队列 drain 互斥” | `executeChatQueueReactive` 的 `usingWhen`（`:224-248`） |
| 中 | **正常完成时 `cancelSink` 未终止**：`cancelHandler` 订阅在 `cancelSink.asMono()` 上，主任务正常结束后只清理 Map 和 `completionSink`，没有结束 `cancelSink`；`cancelHandler` 订阅悬空，依赖对象回收 | `ChatTaskServiceImpl.java:363-411` |
| 低 | **`TASK_COMPLETION_MAP` / `completionSink` 无实际用途**：只写、只删、只 `tryEmitEmpty()`，没有任何等待方 | `ChatTaskServiceImpl.java:65-66、365-366、408-410` |
| 低 | **`CHAT_STREAM_TASK_MAP` 在主链路未使用**；`AI_CHAT_STREAM_KEY_PREFIX`、`CACHE_EXPIRE_TIME` 已迁移到 `FluxChatServiceImpl`，此处成死常量 | `ChatTaskServiceImpl.java:37、73-78` |
| 低 | **死方法/测试入口混在正式服务**：`startAiStreamChatTaskForAiActive()` 方法体全部注释只剩一行日志；`createAndSubmitAiChatTask()` 硬编码 `userId=2`、固定 `sessionUuid`、`roleId=1`，是测试/历史入口，但仍在接口上暴露 | `ChatTaskServiceImpl.java:138-169、433-474` |
| 低 | **`AiChatQueueTask` 字段同步成本**：新增任何模型/上下文/开关字段时，必须同时改 `AiChatQueueTask`、`addAiChatTaskToQueue` 拷贝、`executeSingleTask` 还原；否则前端传了也会在排队时静默丢失。当前只有 6 个字段，且 `isActiveMessage` 在主链路恒为 false | `AiChatQueueTask.java`、`ChatTaskServiceImpl.java:113-119、318-326` |

### 5.2 代码复杂度评价

- **`ChatTaskServiceImpl` 一个类同时承担 6 件事**：入队/取消调度、Redis 队列循环、分布式锁管理、流式任务注册与取消、取消帧发送、本地资源清理；还携带了主动消息和测试入口。职责过重，所以看起来“逆天”。
- **两套取消语义没有统一协议**：任务层不知道切句器内部什么时候算“一句完整”，切句层也不知道任务层会额外放行几个帧；两边各自维护一个计数器/状态机，逻辑必然互相打架。
- **响应式算子用了较难的组合**：`Mono.usingWhen` 管理锁、`expand` 做递归、`takeWhile` 做取消放行、`doFinally` 清理、`Sinks` 做跨流信号，多个“生命周期钩子”叠在一起，读代码时很难一眼看出谁先谁后。
- **日志噪音大**：大量 `====` 分隔和同类日志，排查真正问题时反而被淹没（不是功能问题，但增加维护成本）。

---

## 六、能不能简化：可以，但要先定语义

### 6.1 先拍板的 4 个业务问题

这几件事不定清楚，代码怎么改都会返工：

| 问题 | 选项 | 现状 |
| --- | --- | --- |
| 新消息到达时，当前正在执行的旧任务怎么办？ | A. 取消当前，旧任务立即止住；B. 不取消，等旧任务答完再答新消息 | 现状是 A |
| 已经排在队列里、还没开始执行的旧消息怎么办？ | A. 全部丢弃，只保留最新一条（latest wins）；B. 保留 FIFO，依次回答 | 现状是 B（**只取消当前，不清理队列**） |
| “不能把一句话说一半”具体约束到哪一层？ | A. 只要求前端收到的 WebSocket 帧是完整句；B. 数据库 `content` / `split_content` 也必须是完整句；C. 取消时允许丢弃半句，只保存已经完整的句子 | 现状：前端帧大致完整；数据库 `content` 可能带半句，`split_content` 丢尾巴；没有严格保证 |
| 取消后如果模型一直不吐新标点/新帧，怎么办？ | A. 一直等到下一句边界；B. 等一个最大时长后强制停，并明确丢弃/保留残余；C. 直接立即停，接受半句 | 现状：取决定任务层“等下一帧”，无显式超时；如果上游卡住，取消也就卡住 |
| 单实例还是多实例部署？ | A. 单实例：本地状态 + 本地 WS 推送即可；B. 多实例：状态、取消、WebSocket 路由都要跨实例设计 | 现状代码既有 Redisson 分布式锁，又用本地 Map 存取消状态，还依赖本机 `ChannelManager` 推 WS，实际上**多实例推流本身也不成立**（见《长连接配置与实现说明》），属于“假分布式” |

### 6.2 推荐简化方向

总原则：**一个会话一个执行器，一个取消信号，切句层负责“完整句”，任务层不数分片，队列入队和出队语义清晰。**

#### 1）取消只保留一层，放在切句层

如果“不能半句”是硬要求：

```text
任务层 startAiStreamChatTask：
  创建 cancelSignal（不是直接取消 Flux 的 cancel，而是一个独立信号）
  调用 fluxChatService.newStream...(dto, cancelSignal)
  只等待整个流 Mono 完成/error
  不再有 POST_CANCEL_CHUNKS，不再 takeWhile 数帧

切句层 MySmartSplitterAdvisor：
  订阅 cancelSignal（或由 FluxChatServiceImpl 透传）
  收到取消信号时：
      stopState = 1（只置标记，不 cancel 上游订阅）
      继续消费模型原始字符流，直到 splitStream 吐出下一句完整句子
      doOnNext 看到 stopState==1 → 置 2
      takeUntil(stopState==2) → 放行这一句，然后结束下游并 cancel 上游
  handleFinalStorage：
      明确约定取消时残余 buffer 是否补成最后一句；
      如果要求“不能半句”，就不要把半句写进 split_content，content 也只保留完整句

FluxChatServiceImpl 输出：
  只在真正完成/取消时输出一个结束帧，不要在正常结束时再叠一个取消帧
```

这样“补完整句”由唯一知道句子边界的切句器负责，任务层不再猜“1 个分片是不是一句”。需要配套定义：如果取消后模型再也不吐标点/新字符，是否设置最大等待时间；这个阈值或策略要明确，不要静默兜底。

如果“不能半句”不是硬要求，只是希望取消快：

```text
任务层直接 cancel 上游（或者 cancelSignal 直接终止流）
切句层删除 stopState / doOnCancel 补句逻辑
明确接受：数据库残余尾巴可能只有半句；前端只收到已经产出的完整句帧 + 结束帧
```

两种方案选一种即可，**不要任务层放行一次、切句层又放行一次**。

#### 2）队列消费改成一个直白循环

```text
executeChatQueueReactive(userId, sessionUuid):
  获取会话级执行权（单实例可用本地 Map/AtomicBoolean；多实例才用 Redis 锁）
  try:
      while (true):
          task = queue.leftPop(key)   // 直接出队；不再 peek + 删除两步
          if task == null: break
          try:
              runStreamTask(task)     // 阻塞等待 Mono 完成
          catch e:
              log.error(...)
              // 如需重试再设计 processing list/状态表；不需要就明确丢弃
  finally:
      释放执行权
      释放执行权后再检查一次队列 size
      if size > 0:
          再次尝试启动执行器   // 修复丢失唤醒竞态
```

说明：

- **直接 `leftPop` 而不是 `peek + leftPop`**：当前 `peek` 后执行、执行完再 `leftPop` 也不是可靠 ack（失败一样删除，崩溃则重复执行），但多了一轮 Redis 请求和“非原子”的心智负担。若确实要“至少执行一次”，应该用 `BLMOVE`/处理中列表 + 任务状态表；否则简单 `leftPop` 更诚实。
- **执行权释放后再复查一次队列**：解决“旧循环刚判断为空、新任务刚入队但没启动消费者”的丢失唤醒问题；不是靠 `CURRENT_EXECUTING_TASK.containsKey` 这种先检查后启动的非原子判断。
- **新任务入队后总是尝试唤醒执行器**，让执行器自己用锁/本地状态决定“是否已经有执行器在跑”，而不是入队线程先查本地 Map 再决定是否调用。
- **去掉 `expand`**：用上面的 `while` 或 `Mono.defer` 递归即可；`expand` 把“循环”写成了响应式递归，没必要。
- **不再需要 `TASK_COMPLETION_MAP`、`completionSink`、`CHAT_STREAM_TASK_MAP`、`CANCEL_LOCK_MAP`**：完成信号没有等待方就直接删；取消只要一个 `Sinks.Empty`/`Mono<Void>` 信号 + 清理即可。

#### 3）队列语义二选一

- **最新消息优先（推荐对话场景）**：每个会话只保留一个“待执行任务槽位”，新消息到达时取消当前任务并**覆盖/清空旧待执行任务**，只执行最新一条。Redis 可以用 String/Hash 存单条 pending task，而不是 List；实现和心智都更简单。
- **纯 FIFO 队列（批量问答场景）**：新消息不要取消当前任务，按顺序全部回答；如果确实要取消当前，那就要接受“旧队列仍会执行”的现状，并写清楚这不是“最新消息优先”。

当前“取消当前 + 保留全部旧排队任务”是混合语义，最容易让用户和调试者困惑。

#### 4）清理和入口修正

- `addAiChatTaskToQueue()` 改为返回 `Mono<Void>`，Controller 串联：入队成功才返回“消息已提交”，入队失败返回错误；消费循环的启动可以异步触发，但要带 `.subscribe(null, e -> log.error(...))`，不能裸 `.subscribe()`。
- `stopAiStreamChatTask` 的调用方传入 `UserContext.getUserId()`，取消 key 或校验逻辑验证任务归属；找不到任务时返回 `false`，Controller 按实际结果返回提示。
- 删除/移走：`startAiStreamChatTaskForAiActive()`（整段注释）、`createAndSubmitAiChatTask()`（硬编码测试入口）、死 Map/常量。
- 如果只考虑单实例：可以去掉 Redisson 分布式锁和本地/Redis 双状态，改成本地会话级执行器；若以后要多实例，需要同时设计“任务状态共享 + 取消信号跨实例 + WebSocket 推送跨实例”，只换锁没有意义。
- 任务失败：当前中间状态最差（吞异常 + 删除任务 + 可能无结束帧）。最小修正是在 `executeSingleTask` 的失败分支确保给前端补一个错误帧/结束帧；如果不需要重试就明确记录“失败即丢弃”。

### 6.3 建议的简化后骨架

```text
POST /ai/chat/send
  → Controller 补齐 DTO
  → chatTaskService.submit(dto) 返回 Mono
      ├─ 若队列语义是“最新优先”：取消当前 + 覆盖 pending 槽位
      ├─ 若队列语义是 FIFO：直接入队
      └─ 总是尝试唤醒该会话执行器
  → 入队/提交成功后才返回 sessionUuid:taskId:userMessageId

会话执行器（同一 (userId, sessionUuid) 单实例）
  loop:
     task = leftPop(queue) 或 取 pending 槽位
     if task == null: break
     runAiStream(task, cancelSignal)
        └─ 取消信号只在切句层处理：
             收到取消 → 等当前完整句输出 → 结束流 → 清理
  finally:
    释放执行权
    再检查一次队列/槽位，有则重新启动执行器

POST /ai/chat/stop
  → Controller 从 UserContext 取 userId
  → 校验任务归属 → 触发对应 cancelSignal → 返回是否找到
```

---

## 七、改造优先级建议

如果后面要动手，建议按这个顺序，不要一次全推倒：

1. **先定语义**：回答 6.1 的 4 个问题（尤其“取消时半句怎么处理”和“旧排队消息是否保留”）。
2. **低风险修正**：
   - `/stop` 增加 `userId` 归属校验并返回真实结果；
   - `addAiChatTaskToQueue` 的 `.subscribe()` 补错误日志/改为返回 `Mono`；
   - 任务异常时保证前端能收到错误/结束帧；
   - 删除死代码、死 Map、测试入口。
3. **收敛取消**：在任务层 `POST_CANCEL_CHUNKS` 与切句层 `stopState` 中二选一，最好只保留切句层“响应取消信号并补完当前句”的一套；同时修掉重复结束帧和数据库半句尾巴。
4. **重写队列循环**：`leftPop` 直出、去掉 `expand`、修复丢失唤醒竞态、按业务选择 latest-only 或 FIFO。
5. **最后再考虑多实例**：如果 WebSocket 推送仍是本机 `ChannelManager`，队列和取消做分布式没有实际收益；要么明确单实例部署并简化，要么连同长连接跨实例路由一起设计。

---

## 八、和已有文档的关系

- `AI对话消息流程.md` 第四章、第七章已经概览了 `POST /ai/chat/send`、队列消费、取消和切句流程；
- 本文是**任务机制专项深入版**：把队列调度、分布式锁、取消信号、两层“多放行一次”、失败/竞态问题和简化方案单独拆开说明；
- 本文只做现状分析和改造建议，**尚未修改任何业务代码**。