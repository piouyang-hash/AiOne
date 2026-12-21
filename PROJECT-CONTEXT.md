# 项目上下文：我们在做什么（给 AI 助手看的，防止再跑偏）

> 最近更新：2026-12-20

## 一句话

我们在做一个**前后端聊天软件**，核心能力是：**AI 可以主动给用户发消息**。AI 主动发的消息和用户发的消息走同一个会话、同一条消息流，像真人发微信一样出现。

**这不是毕业设计，和毕业设计没有任何关系。** 不要再往毕设上联想。

## 三层分工（分层，不要混）

```
┌──────────────────────────────────────────────────────────────┐
│ ① 小世界 / 主动消息引擎 mind（外部独立进程，不在后端里）        │
│   路径：C:\Users\Administrator\Doubao\chats\2026-12-17\new-chat\physio-town\mind │
│   Node 常驻，零第三方依赖，默认 HTTP 127.0.0.1:5789            │
│   负责：小世界（地点/日程/事件）、生理器官分泌物、情绪、人设旋钮、│
│         睡眠扰动、感冒、人物日志/记忆、主动说话的冲动与频率控制  │
│   产出：proactive 事件（动机 + 状态 brief）、canReply 闸门、     │
│         reaction、/stream SSE、out/events.jsonl               │
│   不做：不说台词、不生成最终回复、不管聊天存储与前端推送          │
├──────────────────────────────────────────────────────────────┤
│ ② AiOne 后端（本项目，C:\Users\Administrator\IdeaProjects\AiOne）│
│   Spring Boot + Spring AI，端口 8080（HTTP）+ 8094（Netty WS） │
│   负责：用户/登录/JWT、会话与消息存储、上下文管理、调用大模型     │
│         （LlmGateway 封装：mock / 爬虫 / key）、流式切句、        │
│         消息入库、WebSocket 推送、Telegram 推送、离线历史        │
│   不做：不实现模拟世界、不实现情绪/活跃度/性格系统（旧的已删）     │
├──────────────────────────────────────────────────────────────┤
│ ③ 前端 AIVueApp（D:\MyCode\WebstormProjects\AIVueApp）          │
│   Vue3 + Vite，端口 5175                                       │
│   负责：聊天软件界面——会话列表、聊天气泡、流式显示、未读、角色等  │
│   通过 HTTP(8080) 发消息，通过 WS(ws://...:8094/ws) 收推送       │
└──────────────────────────────────────────────────────────────┘
```

链路总图：

```
用户输入 ─▶ 前端 ──POST /ai/chat/async-stream──▶ 后端 ─▶ 生成/入库/WS 推送 ─▶ 前端显示
mind（小世界）─ proactive 动机+brief ─▶ 中间层 ─▶ 后端（isActiveMessage=true）─▶ 生成/入库/WS 推送 ─▶ 前端显示
用户消息 ─▶ 后端 ─▶ 也发给 mind（POST /user）拿 canReply 闸门/情绪反应
```

## 后端里现存的发送主干（已跑通的部分）

1. `AiController.startAsyncStreamChat`：`POST /ai/chat/async-stream`（JWT）
   - 生成 `taskId`、`userMessageId`，补齐 `userSendTimestamp`，`isActiveMessage=false`
   - 返回三段式 `sessionUuid:taskId:userMessageId`（前端按三段拆）
2. `ChatTaskServiceImpl.addAiChatTaskToQueue`：入 Redis 队列 → 异步执行
   - 用户写的这些队列/流式代码**能跑，不要贬低、不要擅自删**
3. `FluxChatServiceImpl.newStreamChatWithStorageAndPushAndTelegram`
   - Advisor 链：SingleActiveSession → CurrentExecutingEvent → PersonaFill → SummarySlidingWindow → PromptTemplateRender → TokenCounting → ConversationStore → MySmartSplitter(20) → MarkdownClean → SimpleLogger
   - LLM 走 `LlmGateway`，当前四个用途（main/summary/tool/test）全是 `mock`
   - mock：`MockChatModel` 每次都实时读根目录 `mock-ai-reply.txt`（改文件即生效，无需重启/编译），20ms/字流式
   - `ConversationStoreAdvisor` 落库；`ChatChunkDTO` 序列化后经 Netty WS 8094 推 `AI_PUSH`，同时推 Telegram
   - 首帧 `isFirst=true` 带 meta（taskId、userMessageId、aiMessageId、userReplyContent 等），中间帧 `content={taskId, aiReplyContent}`，尾帧 `isEnd=true`、`content=taskId`
   - 主动消息标记 `isActiveMessage=true` 时，落库 role 用 `SPRINGBOOT`（“伪装角色，营造 AI 主动发消息的错觉”）

## 现在处于什么状态、还缺什么

- 旧的情绪/活跃度/性格体系已从代码中删除（tag `archive-old-emotion-activity`，表备份在 `src/main/resources/sql_backup/`）。
- 后端残留的 `SimulationGame` 包、`SimulationGameSchedule`（@Scheduled 被注释）、`AiScheduleChatServiceImpl`（核心被注释）是**旧小世界遗留**，不是方向；**不要在后端里继续做模拟世界**，小世界在 ① mind 里。
- **主动消息的外部触发尚未实现**：mind 的 proactive 事件 → 中间层 → 后端 的通道还没做。
- 用户消息 → mind 的 `POST /user`（canReply 闸门）也还没接。
- 前端发消息走异步任务 + WS 推送；项目里另有 fetch 流式接口 `POST /ai/chat/sliding-window`（未被当前聊天页使用）。

## 已知问题（截至 2026-12-20，待修）

1. **前端 WS 生命周期脆弱**：`initWebSocketService()` 只在登录提交时调用（`LoginPage.vue` / `HomeLoginPage.vue`）；`websocketUtil.js` 断线重连 10 次×3s 后永久放弃；`src/stores/user.js` 未持久化（刷新页面掉登录态，`withAuth` 本地拦截）。后端重启或页面刷新后 WS 不在线，消息生成落库但推不出去（日志：`❌ 用户X不在线，跳过WebSocket推送`）。
2. **后端离线无补偿**：用户不在线时推送直接跳过，前端不重拉历史就看不到回复。
3. **错误帧字段名不一致**：后端 `ChatChunkDTO.isError` Lombok 序列化后是 `error`，前端 `parseChatChunk` 判的是 `isError`，错误帧会被当普通文本帧。
4. AI 目前全部是 mock；真实模型接入前需要配 `llm.models.*` 和 `llm.purposes.*`。

## 环境 & 启动

- 后端 JDK：`C:\Users\Administrator\.jdks\openjdk-26.0.1`（系统默认是 JDK17，必须显式指定 `JAVA_HOME`）
- 编译：`.\mvnw.cmd -o -DskipTests clean compile`（在 AiOne 根目录）
- 启动：`.\mvnw.cmd -o -DskipTests spring-boot:run > backend-run.log 2>&1`，约 25-30 秒出现 `Started AiOneApplication`
- Docker 容器：`mysql-piouyang-new`（3306，root/<LOCAL_MYSQL_PASSWORD>，库 `ai_chat_application_db`）、`redis`（6379，密码 `123456`）
- 前端：`D:\MyCode\WebstormProjects\AIVueApp`，Vite 5175；`.env` 里 `VITE_BASE_IP=192.168.1.3`，HTTP `http://192.168.1.3:8080`，WS `ws://192.168.1.3:8094/ws`
- mind：`physio-town\mind\run.ps1` 或 `start-mind.bat`，HTTP `127.0.0.1:5789`

## 做事规矩

- 不把毕业设计扯进来；不贬低用户手写的能跑的代码（`ChatTaskServiceImpl`、token 模块等）。
- 不在后端实现小世界/情绪/活跃度/性格——那是外部 mind 的事。
- 不擅自删改用户代码；改完要真实跑一遍链路验证，不要把“脚本模拟一半”当验证（例如手写 WebSocket 绑定不代表浏览器端 WS 在线）。
- 先对齐理念和分层，再动手；不确定就先问。