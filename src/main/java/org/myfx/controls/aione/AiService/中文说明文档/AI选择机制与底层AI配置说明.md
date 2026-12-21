# AI 选择机制与底层 AI 配置说明

> 范围：当前后端“用哪个模型、走哪条通道、底层连接怎么配、计费怎么挂”的真实实现。
>
> 依据代码：`AiService/llm/**`、`AiService/aiClient/**`、`AiService/config/SparkX26Config.java`、`src/main/resources/application.properties`、`src/main/resources/application-example.properties`、`src/main/resources/sql/AiService/ai_chat_schema.sql`。
>
> 说明：本文按当前代码现状记录，包含已发现的不一致和待改进点；只做说明，不改代码。`application.properties` 中的真实密钥、密码、Token 不抄录到文档里。

---

## 一、先看结论

1. **当前没有“按用户选模型”或“按会话选模型”**。模型只在“用途（Purpose）”这一层做路由：`main / summary / tool / test` 四个用途各自在 `application.properties` 里映射到一个模型档案。
2. **当前四个用途全部指向 `mock` 档案**，所以线上跑的是本地假模型：
   - 不访问网络；
   - 回复内容实时读取 `mock-ai-reply.txt`；
   - `stream()` 按 Unicode 码点逐字吐出，每字间隔 1ms；
   - 没有配置 `input-type-id / output-type-id`，不触发 Token 扣费。
3. **真正的大模型档案已经写好但当前没有被路由到**：
   - `deepseek-web`：`CRAWLER` 通道，调本机 `http://127.0.0.1:8010` 的 DeepSeek Web 包装后端；
   - `spark-lite`：`API_KEY` 通道，复用 `spring.ai.openai.*`（讯飞星火 OpenAI 兼容连接），模型名 `Lite`。
4. **模型选择在启动时固定**。`DefaultLlmGateway` 在 `@PostConstruct` 里一次性构建所有模型档案和用途路由；改 `.properties` 需要重启后端才生效，只有 Mock 的 `reply-file` 是每次调用实时读取、改文件不用重启。
5. **当前主链路实际使用 `MAIN_CHAT` 的只有一个地方**：`FluxChatServiceImpl` 的流式聊天调用 `mainLlmClient.getClient()`。`SUMMARY` 路由虽然存在，但主聊天链路里的滑动窗口总结是占位实现（固定返回 `"总结完毕"`），并没有真正走 `SummaryLlmClient`。
6. **`TOOL_CALL` 和 `TEST` 只有枚举和路由配置，没有查到业务调用方**，属于预留用途。
7. **用户级 `ai_config` 表不参与模型选择**：它只有 `active_chat_mode`、`split_ai_message` 两个开关，而且当前代码里没有消息链路读取它们；这两个开关既不能切换模型，也没有真正控制主动聊天或切分。
8. **`SpringX26Config`（`xinghuo.maas.*`）目前是独立且未被调用的配置**：它只注册了 `sparkX26RestClient` 和 `sparkX26ModelName` 两个 Bean，没有查到注入方，也没有接入 `LlmGateway`。
9. **`application-example.properties` 的 LLM 段已经过期**：里面还是旧的 `llm.summary.active-model / llm.main.active-model`，而当前 `LlmProperties` 只认 `llm.models.*` 和 `llm.purposes.*`。

---

## 二、总体分层与文件地图

```text
业务调用方
  FluxChatServiceImpl（网页流式主链路）
  SyncChatServiceImpl（旧同步实现）
  SummarySlidingWindowAiBusinessServiceImpl（事件主动消息/普通同步实现）
        │
        ▼
门面（只按用途取模型）
  MainLlmClient      → llmGateway.resolve(Purpose.MAIN_CHAT)
  SummaryLlmClient   → llmGateway.resolve(Purpose.SUMMARY)
        │
        ▼
路由与档案构建
  DefaultLlmGateway.init()
    1) 遍历 llm.models.* 构建每个模型档案的 ChatClient + AiModelClient
    2) 遍历 Purpose.values()，按 llm.purposes.<用途alias> 建立 routes
    3) 启动时打印 LLM 路由表
        │
        ▼
通道实现
  CRAWLER → CrawlerChatModel → POST {endpoint}/chat/completions
  API_KEY → Spring AI 自动配置的 OpenAiChatModel（连接复用 spring.ai.openai.*）
  LOCAL   → Spring AI 自动配置的 OllamaChatModel（连接复用 spring.ai.ollama.*）
  MOCK    → MockChatModel（本地文件假回复）
```

| 层 | 文件 |
| --- | --- |
| 用途枚举 | `AiService/llm/Purpose.java` |
| 通道类型 | `AiService/llm/LlmChannelType.java` |
| 配置属性绑定 | `AiService/llm/LlmProperties.java`、`LlmModelSpec.java` |
| 路由接口与实现 | `AiService/llm/LlmGateway.java`、`DefaultLlmGateway.java` |
| 通道适配 | `AiService/llm/channel/CrawlerChatModel.java`、`MockChatModel.java` |
| 模型客户端包装 | `AiService/aiClient/AMTest/AiModelClient.java` |
| ChatClient 构建工具 | `AiService/aiClient/AiClientHelper.java` |
| 业务门面 | `AiService/aiClient/llmModels/MainLlmClient.java`、`SummaryLlmClient.java` |
| 旧星火 MaaS 配置 | `AiService/config/SparkX26Config.java` |
| 配置文件 | `src/main/resources/application.properties`、`application-example.properties` |
| 计费顾问 | `AiService/aiClient/business/TokenCountingAdvisor.java` |
| 用户级 AI 配置 | `AiService/entity/ai_chat_db/AiConfig.java`、`AiConfigController.java`、`AiConfigServiceImpl.java` |
| Token 类型/流水表 | `src/main/resources/sql/AiService/ai_chat_schema.sql` 中 `ai_token_type`、`ai_user_token_balance`、`ai_user_token_record` 等 |

---

## 三、当前生效配置快照

### 3.1 当前用途路由

来自 `application.properties` 的 `llm.purposes.*`：

| 用途枚举 | 配置 alias | 当前指向档案 | 当前实际模型 | 当前状态 |
| --- | --- | --- | --- | --- |
| `MAIN_CHAT` | `main` | `mock` | `mock-ai` | 网页主聊天实际调用 |
| `SUMMARY` | `summary` | `mock` | `mock-ai` | 主聊天链路没有真正调用总结模型 |
| `TOOL_CALL` | `tool` | `mock` | `mock-ai` | 未查到调用方 |
| `TEST` | `test` | `mock` | `mock-ai` | 未查到调用方 |

### 3.2 当前模型档案

| 档案 id | 通道类型 | 模型名 | 地址/文件 | 超时 | 计费 typeId（输入/输出） | 当前是否被路由 |
| --- | --- | --- | --- | --- | --- | --- |
| `deepseek-web` | `crawler` | `deepseek-web` | `http://127.0.0.1:8010` | `960s` | `1 / 2` | 否 |
| `spark-lite` | `api-key` | `Lite` | 复用 `spring.ai.openai.base-url` | 未单独配置 | `11 / 12` | 否 |
| `mock` | `mock` | `mock-ai` | `C:\Users\Administrator\IdeaProjects\AiOne\mock-ai-reply.txt` | 无 | 未配置（`null / null`） | 是（四个用途全部） |

注意：

- 三个档案都会在启动时被 `DefaultLlmGateway.init()` 构建，**即使当前没有任何用途指向它**。
- `spark-lite` 的构建依赖 Spring 容器里的 `OpenAiChatModel`；当前 `application.properties` 配了 `spring.ai.openai.*`，所以能构建成功。将来如果加入 `LOCAL` 档案但容器里没有 `OllamaChatModel`，启动会直接失败。
- 档案 id、模型名、计费 typeId 是三个独立概念：`archives id` 用来写 `llm.purposes.*`，`model` 才是发给模型服务/爬虫端的模型名，typeId 只影响计费。

---

## 四、AI 选择机制详解

### 4.1 配置绑定：`llm.models.*` 与 `llm.purposes.*`

`LlmProperties` 通过 `@ConfigurationProperties(prefix = "llm")` 绑定两个 Map：

```properties
llm.models.<档案id>.type=...
llm.models.<档案id>.model=...
llm.models.<档案id>.endpoint=...
llm.models.<档案id>.timeout=...
llm.models.<档案id>.reply-file=...
llm.models.<档案id>.input-type-id=...
llm.models.<档案id>.output-type-id=...

llm.purposes.<用途alias>=<档案id>
```

`LlmModelSpec` 字段：

| 字段 | 含义 | 使用通道 | 备注 |
| --- | --- | --- | --- |
| `type` | 通道类型 | 全部 | `CRAWLER / API_KEY / LOCAL / MOCK`，忽略大小写，允许 `api-key` / `api_key` |
| `model` | 模型名 | 全部 | 为空时回退使用档案 id |
| `endpoint` | 爬虫后端地址 | `CRAWLER` | 必填；为空构造时抛异常 |
| `timeout` | 等待回复最长时间 | `CRAWLER` | `Duration`；为空时 `CrawlerChatModel` 默认 960 秒 |
| `replyFile` | Mock 回复文本路径 | `MOCK` | 每次 `call()/stream()` 实时读取 |
| `inputTypeId` | 输入 Token 类型 ID | 计费 | 可空；空表示不扣输入 Token |
| `outputTypeId` | 输出 Token 类型 ID | 计费 | 可空；空表示不扣输出 Token |

`Purpose` 枚举固定四个值，alias 分别是 `main / summary / tool / test`。`llm.purposes.*` 里写其他 alias 不会生效。

### 4.2 启动时如何建立路由

`DefaultLlmGateway.init()` 的顺序：

1. 遍历 `llm.models.*`：
   - 逐个调用 `build(id, spec)`；
   - 解析通道类型；未知/空类型直接抛异常；
   - 构建对应的 `ChatClient`；
   - 包装成 `AiModelClient(chatClient, id, inputTypeId, outputTypeId)` 放进 `clients`；
   - 任意档案构建失败，外层会抛 `IllegalStateException("初始化模型档案失败 [档案id]: 原因")`，**启动直接失败**。
2. 遍历 `Purpose.values()` 四个用途：
   - 读取 `llm.purposes.<alias>`；
   - 没配置或空字符串：跳过，不进入 `routes`；
   - 指向了不存在的档案 id：抛 `IllegalStateException("用途 [alias] 指向了不存在的模型档案: ...")`，**启动直接失败**；
   - 成功则 `routes.put(purpose, client)`。
3. 打印路由表日志：
   - 每个档案输出“档案 id / 通道 / 模型名”；
   - 每个用途输出 `用途 -> client.getModelName()`；未配置的用途显示“未配置，调用会报错”。

### 4.3 运行时如何取模型

- `MainLlmClient.getClient()` → `getAiModelClient()` → `llmGateway.resolve(Purpose.MAIN_CHAT)` → `routes.get(MAIN_CHAT)` → 返回 `AiModelClient.getChatClient()`。
- `SummaryLlmClient` 同理，取 `Purpose.SUMMARY`。
- 如果某个用途未配置，调用 `resolve()` 时抛 `LlmChannelException`；在流式聊天初始化阶段会被外层 catch 成 `Flux.error("初始化失败")`。
- 路由表在启动后不再变化，**没有运行时切换接口，也没有配置热刷新**。
- `MainLlmClient` / `SummaryLlmClient` 本身不缓存 `AiModelClient`，只是每次调用 `resolve()` 查一次 `EnumMap`；当前没有性能问题，但也没有“当前激活模型可动态修改”的能力。

### 4.4 当前业务调用方

| 调用方 | 取哪个用途 | 调用方式 | 当前是否主要链路 |
| --- | --- | --- | --- |
| `FluxChatServiceImpl.executeChatStreamWithContext()` | `MainLlmClient` → `MAIN_CHAT` | `getClient().prompt()...stream().chatClientResponse()` | 是，网页聊天流式主链路 |
| `SyncChatServiceImpl.executeChat()` | `MainLlmClient` → `MAIN_CHAT` | `getClient().prompt()...call()` | 否，未查到外部注入调用方 |
| `SummarySlidingWindowAiBusinessServiceImpl.handlePublicAiChat()` | `MainLlmClient` → `MAIN_CHAT` | `.prompt().user(msg).call()` | 否，未见有效调用方；该类本身还带 `@Primary` 占位实现性质 |
| `SummarySlidingWindowAiBusinessServiceImpl.eventEndActiveMessage()` | `MainLlmClient` → `MAIN_CHAT` | `.prompt()...call()` | 该类的旧事件主动消息方法；主网页链路不经过这里 |
| `SmallLlmBusinessServiceImpl` | `SummaryLlmClient` → `SUMMARY` | `summaryLlmClient.getClient().prompt(...).call()` | 只在 `GetConversationContextAdvisor` 中被调用；主聊天 Advisor 链没有挂 `GetConversationContextAdvisor` |
| `Purpose.TOOL_CALL` | — | — | 未查到调用方 |
| `Purpose.TEST` | — | — | 未查到调用方 |

补充：主聊天 Advisor 链在 `FluxChatServiceImpl.summarySlidingWindowChatForAiActive()` 中固定拼装，包含 `singleActiveSessionAdvisor`、`personaFillAdvisor`、`summarySlidingWindowAdvisor`、`promptTemplateRenderAdvisor`、`tokenCountingAdvisor`、`conversationStoreAdvisor`、`new MySmartSplitterAdvisor(20)`、`new MarkdownCleanAdvisor()`、`new SimpleLoggerAdvisor(1000)`。其中没有 `GetConversationContextAdvisor`，因此主聊天目前既不会调用 `SmallLlmBusinessService`，也不会消耗 `SUMMARY` 路由。

### 4.5 当前“选择”包含哪些维度

| 维度 | 是否支持 | 具体实现 |
| --- | --- | --- |
| 按用途选择模型 | 支持 | `llm.purposes.main/summary/tool/test = 档案id` |
| 按通道类型选择 | 支持 | 档案的 `type`: `CRAWLER / API_KEY / LOCAL / MOCK` |
| 按档案选择模型名/地址/超时 | 支持 | `llm.models.<id>.*` |
| 按用户选择模型 | 不支持 | 没有用户→模型配置表；`ai_config` 没有模型字段；`resolve()` 不接收 userId |
| 按会话/角色选择模型 | 不支持 | `AiChatDTO` / `ChatInformationDTO` 没有模型字段；`ai_role` 只有人设，不绑定模型 |
| 运行时切换/降级 | 不支持 | 启动时构建完不可变；没有切换接口、重试降级或多模型并联 |
| 多厂商多 Key 并存 | 有限支持 | 多个 `API_KEY` 档案会共用同一个 `OpenAiChatModel` 和 `spring.ai.openai.*` 连接；`LOCAL` 同理；只有 `CRAWLER`/`MOCK` 是每个档案独立 `ChatClient` |

### 4.6 `AiModelClient` 与 `modelName` 的真实含义

`AiModelClient` 保存四个字段：

```java
ChatClient chatClient;
String modelName;
Long inputTypeId;
Long outputTypeId;
```

但 `DefaultLlmGateway.build()` 构造时写的是：

```java
return new AiModelClient(chatClient, id, spec.getInputTypeId(), spec.getOutputTypeId());
```

这里的 `modelName` 传的是**档案 id**，不是 `spec.model`。例如 `mock` 档案的 `AiModelClient.getModelName()` 实际是 `"mock"`，不是 `"mock-ai"`。

影响：

- 启动日志中 `用途 [main] -> mock` 显示的是档案 id；
- 业务代码若用 `AiModelClient.getModelName()` 判断/展示真实模型名，会看到档案 id；当前查到的主要是日志用途，尚未发现依赖它做真实业务判断的地方；
- 实际请求体里的模型名由 `ChatClient` 的 `defaultOptions(ChatOptions.builder().model(modelName))` 决定，那里使用的是 `spec.model`（为空才回退 id）。

---

## 五、底层 AI 配置详解

### 5.1 配置文件中的 LLM 相关配置项

`src/main/resources/application.properties` 当前与 AI 相关的键：

| 配置键 | 当前状态/用途 | 是否进入 `LlmGateway` |
| --- | --- | --- |
| `spring.ai.openai.base-url` | 讯飞星火 OpenAI 兼容地址 `https://spark-api-open.xf-yun.com/v1` | 是，`API_KEY` 通道通过 `OpenAiChatModel` 使用 |
| `spring.ai.openai.api-key` | 已配置真实讯飞星火 key（不在本文抄录） | 是，决定 `OpenAiChatModel` 能否构建 |
| `spring.ai.ollama.base-url` | `http://localhost:11434` | 是，`LOCAL` 通道通过 `OllamaChatModel` 使用；当前没有 `LOCAL` 档案 |
| `xinghuo.maas.base-url` | 星辰 MaaS 地址 `https://maas-api.cn-huabei-1.xf-yun.com` | 否，只被 `SparkX26Config` 读取 |
| `xinghuo.maas.api-key` | 已配置真实 key（不在本文抄录） | 否，同上 |
| `xinghuo.maas.model` | `spark-x2.6` | 否，同上 |
| `deepseek.tokenizer.path` | 本地 DeepSeek tokenizer 路径 `D:\deepseekTokenizer\deepseek_v3_tokenizer` | 否，供 `DeepSeekTokenizer` 统计 Token |
| `sliding.window.summary.window-max-round` | `10`（滑动窗口最大轮数） | 否，消息上下文窗口配置 |
| `sliding.window.summary.summary-round` | `5`（触发总结间隔轮数） | 否，同上 |
| `logging.level.org.springframework.ai.chat.client.advisor` | `DEBUG` | 否，仅日志级别 |
| `llm.models.*` | 模型档案定义 | 是 |
| `llm.purposes.*` | 用途到档案的路由 | 是 |

说明：

- Spring AI 版本为 `2.0.0-M7`，项目引入 `spring-ai-starter-model-openai` 和 `spring-ai-starter-model-ollama`；`OpenAiChatModel`、`OllamaChatModel` 由 Spring AI 自动配置提供，`LlmGateway` 通过 `ObjectProvider` 取用。
- `AiClientHelper.buildChatClient(ChatModel, modelName)` 只做两件事：`ChatClient.builder(chatModel)` + `defaultOptions(ChatOptions.builder().model(modelName))`。**没有设置 temperature、topP、maxTokens、toolCallbacks、retry 等参数**；模型其他参数取各自 Spring AI 模型默认值或自动配置默认值。

### 5.2 `xinghuo.maas.*` 与 `SparkX26Config`

`SparkX26Config` 是一个 `@Configuration`，读取 `xinghuo.maas.base-url / api-key / model`，注册：

- `RestClient sparkX26RestClient`：`baseUrl=maas.base-url`，默认 Header `Authorization: Bearer <api-key>`、`Content-Type: application/json`，connect 超时 30s、read 超时 120s；
- `String sparkX26ModelName`：返回 `xinghuo.maas.model`。

在 `src/main/java` 中检索 `sparkX26RestClient`、`sparkX26ModelName`、`xinghuo.maas`，除了 `SparkX26Config` 自身没有其他引用。因此：

- 这套配置**当前不参与聊天、不参与总结、不参与 `LlmGateway` 路由**；
- 它与 `spring.ai.openai.*`（讯飞星火 OpenAI 兼容）是两套独立配置；
- 类注释也写了“先用 RestClient 直接调 HTTP 接口测试，跑通后再考虑集成进 Spring AI ChatClient 体系”，属于遗留测试配置。

### 5.3 `application-example.properties` 的过期配置

`application-example.properties` 里 LLM 模型段仍是：

```properties
# 总结专用模型
llm.summary.active-model=sparkChatClient
# 主对话模型
llm.main.active-model=deepseekClient
```

而当前代码：

- `LlmProperties` 只绑定 `llm.models` 和 `llm.purposes`；
按当前代码，这两个旧键没有任何读取方。照这份示例配置启动时，`LlmProperties` 的 `models` 和 `purposes` 都为空：应用本身可以启动（`DefaultLlmGateway.init()` 只是遍历空集合），但一旦业务调用 `MainLlmClient` / `SummaryLlmClient`，`resolve()` 会抛 `LlmChannelException("未配置用途 ...")`。

结论：**示例配置文件需要后续同步成新的 `llm.models.* / llm.purposes.*` 模板**，否则别人照示例改配置会完全配不出模型路由。

---

## 六、四类通道的底层行为

### 6.1 `CRAWLER` 通道（`CrawlerChatModel`）

用途：对接本地 DeepSeek Web 包装后端（Python 侧，OpenAI 兼容 `POST /chat/completions`）。

请求构造：

```json
POST {endpoint}/chat/completions
{
  "model": "<档案的 model 名>",
  "messages": [
    {"role": "system|assistant|user", "content": "..."}
  ],
  "stream": false,
  "rid": "<UUID>",
  "timeout": 960
}
```

细节：

- `endpoint` 末尾 `/` 会被去掉；为空时构造直接抛异常；
- `connectTimeout` 固定 10 秒；
- `readTimeout` 取 `timeout.toMillis()`（上限 `Integer.MAX_VALUE`），`timeout` 为空时默认 `Duration.ofSeconds(960)`；
- 没有设置任何 `Authorization` 或其他鉴权 Header，默认信任本地爬虫后端；
- `Prompt.getInstructions()` 的消息映射：
  - `SYSTEM` → `system`
  - `ASSISTANT` → `assistant`
  - `USER` / `TOOL` 及其他 → `user`（TOOL 没有单独的 tool 角色处理）
- 响应解析 `choices[0].message.content`；缺少或为空抛 `LlmChannelException`；
- HTTP 错误会被包装成 `LlmChannelException("爬虫模型返回错误(HTTP xxx): ...")`；网络异常包装成 `LlmChannelException("爬虫模型调用失败(...): ...")`；
- 日志：发送时打印 `rid / 消息数 / 等待上限`，收到后打印 `耗时 / 字数`，最多截断 300 字错误响应体。

流式行为：

```java
public Flux<ChatResponse> stream(Prompt prompt) {
    return Mono.fromCallable(() -> call(prompt))
            .subscribeOn(Schedulers.boundedElastic())
            .flux();
}
```

也就是说：

- **不是增量流**：整段回复生成完成后一次性 emit 一个 `ChatResponse`；
- 请求体里固定 `"stream": false`；
- 调用阻塞发生在 `boundedElastic` 线程；
- 前端依然看到“逐句冒出”，是因为后面 `MySmartSplitterAdvisor` 对整段文本做了切句，不是爬虫端真流式。

当前注释说明：爬虫端单浏览器串行、请求会排队，Python 手动模式默认等 900 秒，所以 Java 侧超时配了 960 秒；`system` 消息由爬虫端自己拼进首轮，这里原样透传。

### 6.2 `API_KEY` 通道

- 依赖 Spring AI 自动配置的 `OpenAiChatModel`（要求容器里有该 Bean，否则启动报 `API_KEY 通道依赖 OpenAiChatModel（请检查 spring.ai.openai.* 配置）`）；
- 连接信息全部复用全局 `spring.ai.openai.*`：`base-url` 指向讯飞星火 OpenAI 兼容地址，`api-key` 为全局唯一 key；
- `DefaultLlmGateway` 通过 `aiClientHelper.buildChatClient(openAiChatModel, modelName)` 构建 `ChatClient`，只设置 `ChatOptions.model = spec.model`；
- 多个 `API_KEY` 档案共享同一个 `OpenAiChatModel` 实例和同一套 base-url/key，只能靠模型名区分；
- 当前 `spark-lite` 配置为：`type=api-key`、`model=Lite`、`input-type-id=11`、`output-type-id=12`，但当前没有被任何用途路由到。

### 6.3 `LOCAL` 通道

- 依赖 Spring AI 自动配置的 `OllamaChatModel`（`spring.ai.ollama.base-url`）；
- 与 `API_KEY` 一样，多个 `LOCAL` 档案共用全局 Ollama 连接，只在 `ChatOptions.model` 上区分模型名；
- 当前 `application.properties` 没有配置任何 `LOCAL` 档案；如果后续配置，要求容器里存在 `OllamaChatModel`，否则启动失败。

### 6.4 `MOCK` 通道（`MockChatModel`）

- 不访问网络，不依赖外部服务；
- `call(Prompt)`：直接返回回复全文；
- `stream(Prompt)`：把回复按 Unicode code point 拆成单字符，`delayElements(Duration.ofMillis(1))`，每个字符包装成一个 `ChatResponse`；
- 回复来源：
  - 每次 `call()/stream()` 时实时读取 `replyFile`；
  - UTF-8 读取，去掉 BOM（`\uFEFF`）并 `strip()`；
  - 文件为空、读失败或未配置时使用内置 `FALLBACK_REPLY`（一段“本地假模型”说明文案）；
  - 修改 `mock-ai-reply.txt` 保存后，下一条消息立即生效，不需要重启/编译；
- `MockChatModel` **完全忽略 Prompt 内容**：无论用户发什么、历史上下文是什么、system 提示词是什么，都返回同一段文件内容；
- 没有 Token usage 元数据；当前 `mock` 档案也没有配置 `inputTypeId / outputTypeId`，所以主链路即使统计了 Token 数量，也不会调用扣费。

当前 `mock` 配置：

```properties
llm.models.mock.type=mock
llm.models.mock.model=mock-ai
llm.models.mock.reply-file=C:\Users\Administrator\IdeaProjects\AiOne\mock-ai-reply.txt
```

---

## 七、与消息链路、计费的耦合

### 7.1 主链路如何拿计费 typeId

`FluxChatServiceImpl.buildChatInformationDTO()` 在发起流式调用前：

```java
AiModelClient mainModel = mainLlmClient.getAiModelClient();
dto.setInputTypeId(mainModel.getInputTypeId());
dto.setOutputTypeId(mainModel.getOutputTypeId());
```

也就是说：

- 计费类型跟随 `MAIN_CHAT` 当前指向的模型档案；
- 前端不能传 typeId，也不存在按用户覆盖；
- 当前 `MAIN_CHAT -> mock`，`mock` 未配置 typeId，所以 `inputTypeId = null`、`outputTypeId = null`。

### 7.2 `TokenCountingAdvisor` 的扣费条件

主链路 Advisor 链中包含 `TokenCountingAdvisor`（order=40）：

- 输入侧 `before()`：如果 `fullPromptText` 非空，用 `DeepSeekTokenizer.countTokens(...)` 算出 `inputTokens`；只有 `userId != null && inputTypeId != null && inputTokens > 0` 才调用 `consumeTokenByUserChat(userId, inputTypeId, inputTokens)`；
- 输出侧流式 `doOnTerminate/doOnCancel`：用 `chatInfoDTO.aiReplyContent` 统计 `outputTokens`；只有 `userId != null && outputTypeId != null && outputTokens > 0` 才调用 `consumeTokenByAiReply(userId, outputTypeId, outputTokens)`；
- `consume...` 返回的 boolean 只写日志，不会阻断流式调用。

所以当前实际效果：

| 当前路由 | 是否统计 token 数量日志 | 是否落库扣费 |
| --- | --- | --- |
| `main -> mock`（未配 typeId） | 会统计并打日志（如果 fullPromptText / aiReplyContent 有内容） | 不会扣费（typeId 为 null） |

如果后续把 `llm.purposes.main` 切回 `deepseek-web`：

- `inputTypeId=1`、`outputTypeId=2` 会被写入 `ChatInformationDTO`；
- 输入、输出 Token 满足条件时会走 `consumeTokenByUserChat / consumeTokenByAiReply`；
- 这两类 typeId 对应 `ai_token_type` 表中的记录，**建表脚本里只建了 `ai_token_type` 表，没有看到初始化 INSERT 数据**；实际库里必须有对应 `type_id` 的配置记录，否则扣费逻辑可能因查不到类型而失败或无效（需结合 `AiTokenTransactionService` 实现和实际库数据核对）。

### 7.3 总结用途与计费的关系

- `SummaryLlmClient` 直接返回 `ChatClient`，没有经过主链路的 `TokenCountingAdvisor`；
- `SmallLlmBusinessServiceImpl` 只是 `.prompt(...).call().content()`，没有把 `inputTypeId/outputTypeId` 传给任何计费顾问；
- 当前主聊天链路也没有调用 `SmallLlmBusinessService`，所以 `summary` 路由目前既不产生主链路扣费，也没有实际业务效果；
- 如果以后真正启用总结模型，需要明确“总结调用是否计费、用哪个用户的余额、走哪套顾问链”三件事。

---

## 八、用户级 `ai_config` 配置（不是模型选择）

表 `ai_config`（`ai_chat_schema.sql`）：

| 字段 | 含义 | 默认值 |
| --- | --- | --- |
| `config_id` | 主键 | 自增 |
| `user_id` | 用户 ID，唯一 | — |
| `active_chat_mode` | 主动聊天模式 0 关闭 / 1 开启 | `0` |
| `split_ai_message` | AI 消息切分 0 不切分 / 1 切分 | `0` |
| `create_time` / `update_time` | 时间 | 自动 |

相关接口（`AiConfigController`，`/ai/config`）：

- `GET /ai/config/info`：查询当前用户配置；
- `POST /ai/config/toggle/active-chat`：翻转 `active_chat_mode`；
- `POST /ai/config/toggle/split-ai-message`：翻转 `split_ai_message`。

初始化：`UserEventListener` 在用户注册事件里调用 `aiConfigService.initConfig(userId)`，插入一条默认配置。

当前代码事实：

- `activeChatMode` 没有查到任何业务读取方（只有实体、Controller、Service、Mapper 的读写）；
- `splitAiMessage` 同样没有查到主消息链路读取；主聊天固定使用 `new MySmartSplitterAdvisor(20)`，切分始终开启；
- `AiConfig` 中没有任何 `model / channel / provider` 字段，**它不参与本文的 AI 模型选择**。

结论：这两个开关更像是未接完产品的“配置占位”；不要把它们误认为模型选择机制的一部分。

---

## 九、已发现的问题与改进切入点（仅分析，未改代码）

### 9.1 模型选择层

1. **只有用途级路由，没有用户/会话级选择**。
   - 如果产品上需要“不同用户不同模型”或“某会话换模型”，当前 `Llmgateway.resolve(Purpose)` 的签名不够用，需要引入类似“解析上下文 → 选档案”的选择层，而不是把 if-else 散落到 Controller/Service。
   - 如果暂时不需要，就应保持现在“按用途选模型”的简单模型，不要为了配置而配置。

2. **路由配置只在启动时生效，没有运行时切换/降级**。
   - 改模型必须改 `.properties` 重启；
   - 没有“主模型失败切备用模型”的 fallback；
   - `Mock` 的 `reply-file` 是唯一支持热改的配置，适合联调，但不适合表达真实模型路由。

3. **`TOOL_CALL` / `TEST` 用途空转，`SUMMARY` 用途未真正接入主链**。
   - 要么后续补调用方（工具调用、总结小模型），要么在整理架构时删除或标记，避免看路由表以为“总结已经独立走星火了”，实际主链仍在使用占位总结。

4. **`AiModelClient.modelName` 存的是档案 id，不是实际模型名**。
   - 启动日志和任何依赖该字段的地方看到的都是档案 id；
   - 如果后续有“展示当前模型给用户/管理端”的需求，建议区分 `profileId` 和 `modelName`，避免语义混淆。

### 9.2 通道层

5. **`CRAWLER` 不是增量流，且同步 RestClient 占线程**。
   - 当前依赖 `MySmartSplitterAdvisor` 后置切句模拟流式；
   - 每个请求通过 `boundedElastic` 执行阻塞 HTTP；爬虫端还是单浏览器串行，长回复会长期占用请求/线程；
   - 超时配置 960s 很长，没有取消时主动中断下游 HTTP 的机制（`subscribeOn` + `Mono.fromCallable` 取消流时不能可靠中断正在进行的 RestClient 请求——如需可改进）。

6. **`API_KEY` / `LOCAL` 共用全局连接配置**。
   - 多档案只能换模型名，不能换 base-url / api-key / 超时；
   - 想同时接多个厂商或多个 Key，需要扩展档案配置（例如给档案独立的连接参数）或增加独立 `ChatModel` 构建逻辑；
   - 当前 `spark-lite` 能构建，依赖的是全局 `spring.ai.openai.*` 已配置。

7. **`MOCK` 忽略 Prompt，回复固定**。
   - 只适合验证路由、流式切句、落库和 WebSocket；
   - 不能用来验证上下文、提示词、工具调用；
   - 文件不存在/为空会静默回退 `FALLBACK_REPLY`，排查“为什么回复一直是假模型文案”时要先看 `reply-file` 路径和文件内容。

8. **`SparkX26Config` 是遗留的未使用配置**。
   - 如果短期不接 `spark-x2.6`，后续可以评估删除或归档，避免误以为 `xinghuo.maas.*` 正在参与聊天；
   - 如果要接，应该明确它作为新的通道/独立 ChatModel，而不是和 `LlmGateway` 两套并存。

### 9.3 配置与计费

9. **`application-example.properties` 过期**。
   - 现在仍是旧 `llm.summary.active-model / llm.main.active-model`，与代码不匹配；
   - 后续应同步为 `llm.models.* / llm.purposes.*` 的脱敏模板。

10. **计费 typeId 依赖数据库实际记录**。
    - `deepseek-web` 的 `1/2`、`spark-lite` 的 `11/12` 只是配置的数字；
    - 当前 SQL 脚本只建 `ai_token_type` 表，没有初始化数据；切换真实模型前要核对 `ai_token_type` 里的 type_id、token_side、vendor、price 是否和配置一致；
    - `mock` 故意不配 typeId → 不扣费；切换真实模型后扣费逻辑会立即生效，这是切模型时最容易被忽略的副作用。

11. **没有“当前生效模型”的可观测入口**。
    - 目前只有启动日志打印路由表；
    - 如果后续要排查“为什么现在回复是 mock”，除了看日志/配置文件，没有只读接口可查当前 route、profile、typeId；可以考虑加一个只读诊断入口，而不是靠猜。

---

## 十、后续配置示例（脱敏模板）

当前代码实际可用的格式：

```properties
# ===================== LLM 模型档案 =====================
# type 可选：crawler / api-key / local / mock

# 爬虫型 DeepSeek Web
llm.models.deepseek-web.type=crawler
llm.models.deepseek-web.endpoint=http://127.0.0.1:8010
llm.models.deepseek-web.model=deepseek-web
llm.models.deepseek-web.timeout=960s
llm.models.deepseek-web.input-type-id=1
llm.models.deepseek-web.output-type-id=2

# Key 型：复用 spring.ai.openai.* 连接
llm.models.spark-lite.type=api-key
llm.models.spark-lite.model=Lite
llm.models.spark-lite.input-type-id=11
llm.models.spark-lite.output-type-id=12

# 本地假模型：不配 typeId，不扣费
llm.models.mock.type=mock
llm.models.mock.model=mock-ai
llm.models.mock.reply-file=你的本地路径/mock-ai-reply.txt

# ===================== 用途路由 =====================
# 用途 alias：main / summary / tool / test
llm.purposes.main=mock
llm.purposes.summary=mock
llm.purposes.tool=mock
llm.purposes.test=mock
```

切回真实主模型的最小改动是：

```properties
llm.purposes.main=deepseek-web
```

切回前要确认：

1. `http://127.0.0.1:8010` 爬虫后端已启动，且接口能接受 `/chat/completions`；
2. `deepseek-web` 的 `timeout=960s` 与 Python 端等待时间匹配；
3. `input-type-id=1 / output-type-id=2` 在 `ai_token_type` 实际库里有对应记录和合理单价；
4. 主聊天会开始真实扣费，和 mock 时期的行为不同。

---

## 十一、排查速查

- **为什么回复一直是 mock 文案？**
  - 看 `llm.purposes.main` 是否指向 `mock`；
  - 看 `llm.models.mock.reply-file` 指向的 txt 是否存在、是否有内容；
  - 看启动日志 `================ LLM 路由表 ================`。
- **改 `application.properties` 没生效？**
  - 模型路由是启动时构建，必须重启后端；
  - 只有 `mock-ai-reply.txt` 是实时读取，不需要重启。
- **启动报“初始化模型档案失败”或“指向了不存在的模型档案”？**
  - 检查 `llm.models.*.type` 是否拼写正确；
  - `CRAWLER` 是否配了 `endpoint`；
  - `API_KEY` 是否引入了 OpenAI starter 且 `spring.ai.openai.api-key` 有值；
  - `LOCAL` 是否需要 Ollama starter/Bean；
  - `llm.purposes.*` 的 value 是否与某个 `llm.models.<档案id>` 完全一致。
- **切换主模型后开始扣费/报 token 类型不存在？**
  - 看 `MAIN_CHAT` 档案的 `input-type-id / output-type-id`；
  - 看 `ai_token_type` 实际库记录；
  - 看 `TokenCountingAdvisor` 日志中的 `类型ID`、`数量`、`结果`。
- **`SummaryLlmClient` 改了路由，为什么主聊天没变化？**
  - 主聊天主链路没有真正调用总结模型；它使用的是 `MainLlmClient`，滑动窗口总结目前是占位实现。