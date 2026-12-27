# 项目上下文：我们在做什么（给 AI 助手看的，防止再跑偏）

> 最近更新：2026-12-21

## 一句话

我们在做一个**前后端聊天软件**，核心能力是：**AI 可以主动给用户发消息**。AI 主动发的消息和用户发的消息走同一个会话、同一条消息流，像真人发微信一样出现。

**这不是毕业设计，和毕业设计没有任何关系。** 不要再往毕设上联想。

## 三层分工（分层，不要混）

```
┌──────────────────────────────────────────────────────────────┐
│ ① 小世界 / 主动消息引擎 SimulatorGameService（在 AiOne 后端内） │
│   代码：src/main/java/org/myfx/controls/aione/SimulatorGameService │
│   Java 常驻，随 AiOne 启动；旧 Node mind 只作移植参考，不再运行  │
│   负责：角色档案、小世界（地点/日程/事件）、生理器官分泌物、情绪、│
│         人设旋钮、睡眠/感冒、主动说话的冲动与频率控制、归档恢复  │
│   产出：proactive 事件（动机 + 定性 brief）、canReply 闸门、     │
│         /simulator-game/state|brief|events|stream SSE          │
│   不做：不说台词、不生成最终回复、不管聊天存储与前端推送          │
├──────────────────────────────────────────────────────────────┤
│ ② AiOne 后端（本项目，C:\Users\Administrator\IdeaProjects\AiOneTest）│
│   注意：默认只启动 AiOneTest，同级的 AiOne 目录是旧副本，不要启动         │
│   Spring Boot + Spring AI，端口 8080（HTTP）+ 8094（Netty WS） │
│   负责：用户/登录/JWT、会话与消息存储、上下文管理、调用大模型     │
│         （LlmGateway 封装：mock / 爬虫 / key）、流式切句、        │
│         消息入库、WebSocket 推送、Telegram 推送、离线历史；      │
│         以及 ① 的模拟世界与角色档案                               │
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
SimulatorGameService ─ proactive 事件+brief ─▶ 后端（isActiveMessage=true）─▶ 生成/入库/WS 推送 ─▶ 前端显示
用户消息 ─▶ 后端 ─▶ 也调 /simulator-game/user/message 拿 canReply 闸门/情绪反应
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
- 新的模拟世界已经迁到 `SimulatorGameService` 包（角色档案、生理、情绪、世界、规划、brief、事件、SSE、快照）；旧 Node `mind` 只作对照参考，不再启动。旧的 `SimulationGame` / `SimulationGameSchedule` / `AiScheduleChatServiceImpl` 残留仍不要捡起来用。
- **主动消息接入尚未完成**：`SimulatorGameService` 已经会产出 proactive 事件和 brief，但“事件 → 调 LLM 生成台词 → 落库/WS/TG 推送”这一段还没接。
- **用户消息接入尚未完成**：聊天入口还没调用 `/simulator-game/user/message` 闸门，也没处理被挡消息的 deferred_reply。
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
- mind（旧参考，不再启动）：`physio-town\mind\run.ps1` 或 `start-mind.bat`，HTTP `127.0.0.1:5789`

## 做事规矩

- 不把毕业设计扯进来；不贬低用户手写的能跑的代码（`ChatTaskServiceImpl`、token 模块等）。
- 小世界由 Java `SimulatorGameService` 负责，不要再用/启动 Node `mind`；角色档案卡也归它持有，聊天后端只引用 `profileId`。
- 模拟恢复固定“暂停式接着来”：从 `data/simulator-game/mind-state.json` 快照继续，不按停机时长补 tick，不因存档旧而清空。
- 不擅自删改用户代码；改完要真实跑一遍链路验证，不要把“脚本模拟一半”当验证（例如手写 WebSocket 绑定不代表浏览器端 WS 在线）。
- 先对齐理念和分层，再动手；不确定就先问。