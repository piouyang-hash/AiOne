# AiOne 项目上下文与核心链路说明

> 最近更新：2026-12-27（已按当前代码同步接口路径与内存队列实现）

## 项目定位

这是一个前后端分离的 AI 角色对话软件，目标是模拟真人社交软件中的聊天体验：用户与 AI 在同一套会话与消息流里收发消息，支持逐句流式输出、自然对话式打断、上下文压缩，并探索 AI 主动发起消息的产品形态。

## 模块分层

```
┌──────────────────────────────────────────────────────────────────┐
│ ① 小世界 / 主动消息模拟引擎 SimulatorGameService（在 AiOne 后端内）│
│   代码包：org.myfx.controls.aione.SimulatorGameService            │
│   随 Spring Boot 应用启动（simulator-game.enabled=false 时默认关闭）│
│   职责：角色档案、小世界（地点/日程/事件）、生理与情绪状态、人设、    │
│         主动说话冲动与频率控制、状态快照归档与恢复                  │
│   产出：proactive 事件（动机 + brief）、canReply 闸门、SSE 状态流   │
│   边界：负责模拟状态与动机，不直接生成最终聊天台词、不管聊天落库      │
├──────────────────────────────────────────────────────────────────┤
│ ② AiOne 后端（本仓库 AiOne）                                       │
│   技术栈：JDK 26 + Spring Boot 4.1.4 + Spring AI 2.0.4 + MyBatis-Plus│
│   端口：HTTP 8080、Netty WebSocket 8094（路径 /ws）                 │
│   职责：用户与 JWT 双 Token、会话与消息存储、上下文与摘要窗口、       │
│         模型网关 LlmGateway、Advisor 链、流式切句与取消状态机、       │
│         消息落库与 WebSocket 推送、积分计费与支付宝沙箱回调           │
├──────────────────────────────────────────────────────────────────┤
│ ③ 前端 AIVueApp（配套仓库 AIVueApp）                               │
│   技术栈：Vue 3 + Vite + Pinia（Vite 开发服务端口 5175）            │
│   职责：会话列表、聊天气泡、流式渲染、角色列表手势交互、移动端适配    │
│   通信：通过 HTTP 接口（8080）提交消息，通过 WS（8094/ws）接收推送   │
└──────────────────────────────────────────────────────────────────┘
```

## 主聊天链路（当前生效代码）

```
用户输入 ─▶ 前端 ──POST /ai/chat/send (JWT)──▶ AiChatController ─▶ 会话内存队列
                                                     │
                                                     ▼
                                        FluxChatServiceImpl 调模型 + Advisor 链
                                                     │
                                  ┌──────────────────┴──────────────────┐
                                  ▼                                     ▼
                       ConversationStore 落库 MySQL          Netty WS 8094 推送 ChatChunkDTO
                                  ▲                                     │
                                  └──── 前端断线重连后重拉历史补偿 ◀──────┘

重生成：前端 ──POST /ai/chat/regenerate (JWT)──▶ 会话队列（标记 regenerate）─▶ 重生成指定轮次回复
```

### 1. 入口与队列（`ChatTaskServiceImpl`）
- 当前正式聊天入口为 `AiChatController`：
  - `POST /ai/chat/send`（`@CheckJwt`）：发送普通用户消息，生成 `taskId` 等字段后投递任务并异步返回。
  - `POST /ai/chat/regenerate`（`@CheckJwt`）：重生成已有对话轮次，携带重生成目标消息 ID。
- 队列实现为**单体内存队列**：`ConcurrentHashMap<String, SessionQueueState>`（key 为 `userId:sessionUuid`），每个 `SessionQueueState` 内包含 `ArrayDeque<AiChatQueueTask>`、`draining` 标志与当前任务取消 `Sinks`，状态修改由 `synchronized` 同步保护，保证单会话内单消费者串行执行。
- 抢占规则：
  - 普通用户消息会抢占当前正在执行的任务；主动消息（`isActiveMessage=true`）不取消当前任务，仅排队等待。
  - 排队期间已被后续普通用户消息“顶掉”的任务（非最新普通用户消息），启动时通过 `presetCancellationBudget` 预置截断预算，最多放行 2 句（`SUPERSEDED_TASK_MAX_SENTENCES` 复用 `POST_CANCEL_CHUNKS`）。

### 2. 流式生成、切句与取消（`FluxChatServiceImpl` / Advisor 链）
- 模型调用统一走 `LlmGateway`，按用途路由（`main` / `summary` / `tool` / `test`）。本地开发默认四个用途全部为 `mock`，`MockChatModel` 实时读取根目录 `mock-ai-reply.txt` 按字流式输出，不访问外网模型。
- Advisor 链按顺序包裹请求与响应流，核心节点包括上下文/摘要窗口、提示词构建、Token 统计（`TokenCountingAdvisor`）、会话存储（`ConversationStoreAdvisor`）、流式切句与取消过滤（`MySmartSplitterAdvisor`）等。
- 取消状态机位于 `StreamFlowController`（`RUNNING → GRACE → STOPPED`）：
  - `requestCancel()` 幂等触发取消，进入 `GRACE` 态并设置剩余收尾预算（`POST_CANCEL_CHUNKS = 2`）。
  - 切句层在放行预算内句子时递减计数，预算耗尽后将状态切为 `STOPPED`，`takeUntil` 触发后立即向上游取消订阅（关闭模型 HTTP 流），发送前检查 `sink.isCancelled()` 丢弃残余字符。
- 持久化一致性：
  - 外层 `doOnNext` 逐段累计实际交付文本（`recordDeliveredChunk`）。
  - 取消时 `ConversationStoreAdvisor` 用已交付文本覆盖最终保存内容，确保落库与客户端收到的内容一致；重生成若无新产出则保留旧回复。

## SimulatorGameService 接入现状

- 模拟世界已迁移至 Java `SimulatorGameService`（角色档案、生理/情绪、世界事件、brief、SSE、快照恢复），早期独立脚本与旧情绪/性格体系不再作为主链路使用（早期表结构备份见 `src/main/resources/sql_backup/`）。
- **主动消息接入尚未完成**：引擎可产出 `proactive` 事件和 `brief`，但“事件 → 调用大模型生成台词 → 落库与 WS 推送”链路尚未完整接通。
- **用户消息接入尚未完成**：主聊天入口尚未完整接入小世界 `canReply` 闸门与 `deferred_reply` 延迟回复逻辑。

## 当前已知问题与边界

1. **前端登录态与 WS 生命周期**：`user` store 未开启持久化，浏览器刷新后 Refresh Token 会丢失导致掉登录态；WebSocket 重连次数有限，重连失败后需重新登录或手动恢复。业务请求采用手动封装请求头，尚未实现 Axios 401 响应拦截自动刷新重试。
2. **后端离线补偿未完成**：用户不在线时 WS 推送直接跳过（消息已落库 MySQL），需要前端重连后主动重拉历史消息；Redis 中写入的流式缓存 key 当前只写不读。
3. **RAG 独立原型未接入聊天**：向量检索通过独立 Controller 提供，主对话 Prompt 构建未调用 `RagVectorService`。
4. **计费与支付安全边界**：积分扣减存在“先查后改”的并发覆盖风险，支付回调需校验条件更新受影响行数并防并发重复发放；部分测试接口（测试充值回调、测试加分、RAG 写入与测试钩子接口）未加完整鉴权或环境隔离，固定验证码 `111111` 仅限本地开发使用，部署公网前必须整改。

## 本地运行环境

- JDK 26（`pom.xml` 中 `java.version` / `source` 为 26，构建时需确保 `JAVA_HOME` 指向 JDK 26）
- 编译：`./mvnw -DskipTests clean compile`（在项目根目录执行）
- 启动：`./mvnw -DskipTests spring-boot:run` 或运行 `AiOneApplication` 主类
- 本地依赖：Docker 运行 MySQL 8（默认库 `ai_chat_application_db`）与 Redis
- 配置文件：复制 `src/main/resources/application-example.properties` 为 `src/main/resources/application.properties` 并填入本地连接信息（该文件已被 `.gitignore` 忽略）
- 前端：配套仓库 `AIVueApp`，`.env` 中 `VITE_BASE_IP` 指向后端所在机器 IP，Vite 开发端口 5175（`/ws` 代理到 8094）

## 修改代码时的约束（工程约定）

- 修改队列、流式取消、落库或扣费链路后，先使用本地 Mock 模型跑通 `autotest/` 下对应的全链路测试并核对断言报告，不以肉眼观察代替验证。
- 测试过程不调用真实付费大模型 API，避免产生额外费用。
- 新增或调整架构、接口路径、环境要求时，同步更新本文件与 `README.md`，保持文档与代码一致。
