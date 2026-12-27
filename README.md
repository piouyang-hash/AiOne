# AiOne 后端（SpringAI-Chat-Backend）

**个人全栈项目后端：移动端AI角色对话系统**
![Java](https://img.shields.io/badge/Java-26-blue.svg)
![SpringBoot](https://img.shields.io/badge/SpringBoot-4.1.4-green.svg)
![SpringAI](https://img.shields.io/badge/SpringAI-2.0.4-orange.svg)
![License](https://img.shields.io/badge/License-MIT-lightgrey.svg)

## 📖 项目概述

这是个人全栈AI聊天项目 `AiOne` 的后端服务（配套前端仓库：[AIVueApp](https://github.com/piouyang-hash/AIVueApp)），基于 **JDK26 + Spring Boot 4.1.4 + Spring AI 2.0.4** 构建，使用 MyBatis-Plus 3.5.16 操作 MySQL 持久化业务数据，Redis 承担Token黑名单、限流与在线心跳TTL缓存，并通过独立 Netty WebSocket 服务向客户端推送流式回复。

项目从 2026 年 5 月开始开发并持续迭代至今（5 月早期使用 Spring AI 官方预览版 `2.0.0-M6` / `2.0.0-M7`，后续升级到正式版 `2.0.4`）。前期参考过官方文档与通用工程范式完成登录鉴权、支付宝沙箱接入等基础能力，核心交互规则、数据模型与流式打断收尾链路为自主设计并在 AI 编程工具辅助下实现和联调。

## 🎯 通信模型与核心链路

项目采用 **“HTTP 提交任务 + WebSocket 接收流式推送”** 的架构（不是全量基于 WebSocket）：

1. 前端通过 `POST /ai/chat/send` 发送普通用户消息，通过 `POST /ai/chat/regenerate` 发起重生成（均需 JWT 鉴权）。接口创建 `taskId` 后把任务放入队列，HTTP 响应不等待模型生成结束。
2. 每个会话对应一个内存串行队列（`userId:sessionUuid` 维度的 `ArrayDeque` + 单消费者状态），同一会话任务依次执行。普通用户消息会抢占正在生成的旧任务；主动消息只排队、不打断当前用户回复。
3. 模型流通过 Spring AI Advisor 链处理：上下文与摘要滑动窗口 → Prompt 构建 → Token 统计 → 会话落库 → 流式切句与取消过滤。
4. 切分后的句子封装为 `ChatChunkDTO`（首帧带 `taskId` 等元数据，中间帧带切句内容，尾帧带结束标记），经 Netty WebSocket（端口 `8094`、路径 `/ws`）推送给在线客户端，同时落库 MySQL。

## ✨ 核心功能与设计

### 1. 流式切句与取消收尾状态机（项目重点迭代模块）
- **拟人打断而非立即掐断**：前端没有照搬主流软件的“暂停按钮”，而是采用“发新消息打断旧回复”的自然对话方式。旧任务收到取消信号后进入 `GRACE` 收尾阶段，最多再向外放行 2 个内容分片后进入 `STOPPED`（常量 `POST_CANCEL_CHUNKS=2`）。
- **排队任务抢占截断**：某条任务还在队列里排队时，若用户又发了更新的消息，这条“被顶掉”的任务启动后最多放行 2 句就会截断，避免排队消息刷屏；最新一条用户消息始终完整生成。
- **真正取消上游模型流**：切句与取消通过 `Flux.create` + `Sinks` 桥接，取消信号向下游传播的同时向上游取消订阅（`subscription.cancel()`），关闭与模型服务的 HTTP 流连接，停止继续拉取 Token；发句前检查 `sink.isCancelled()` 丢弃残余字符。
- **落库内容与实际交付一致**：取消截断时，`ConversationStoreAdvisor` 使用已推送给客户端的累计文本（`recordDeliveredChunk`）落库，保证数据库保存的回复与前端实际看到的回复一致；重生成时若新回复未产出有效内容则保留旧回答。

### 2. 双Token认证与WebSocket鉴权
- Access Token 与 Refresh Token 使用不同密钥和过期时间，带 `token_type` 声明区分用途，退出登录与异常场景写入 Redis 黑名单。
- Netty 端通过 `bind|accessToken|appName` 完成绑定：校验 JWT 签名、Redis 黑名单、`token_type` 与应用类型，`userId` 只从验签后的 JWT Claims 中获取，拒绝客户端伪造用户 ID；绑定后使用 `remove(userId, channel)` 避免旧连接关闭时误删新连接。
- 在线状态通过 Redis 心跳 TTL 续期维护（心跳 key 不存在时不复活）。

### 3. 智能上下文与消息管理
- 普通滑动窗口与总结型滑动窗口：按窗口大小截取历史，达到轮次阈值时调用摘要模型压缩历史对话。
- 会话与消息管理：会话创建/修改/删除、历史消息查询、消息重生成、用户自定义角色提示词配置。
- 模型路由（`LlmGateway`）：支持按用途（`main`/`summary`/`tool`/`test`）配置 `api-key`、`local`、`mock` 等不同通道，方便无 Key 联调与隔离测试。

### 4. 积分计费与支付宝沙箱支付（功能原型）
- 基于 `TokenCountingAdvisor` 统计 Token 消耗：请求前统计输入并扣减，流结束或取消时统计实际回复 Token 并记录积分流水与 Token 流水。
- 集成支付宝电脑网站支付（沙箱环境）：创建充值订单、跳转支付表单、RSA2 验签异步回调更新订单状态并发放积分。
- 注：计费与支付为跑通流程的原型实现，高并发扣减原子性、回调幂等与部分测试入口隔离仍在加固（见下文“已知边界”）。

### 5. 独立与实验性模块（如实说明边界）
- **向量检索原型（`RagVectorService`）**：调用 Ollama `bge-m3` 生成向量，以字符串形式存入 MySQL，在 Java 侧计算余弦相似度/欧氏距离并返回 TopN。**当前为独立接口测试模块，尚未接入主聊天 Prompt 链路**，也没有做向量索引或知识库分块流水线。
- **小世界与主动消息引擎（`SimulatorGameService`）**：角色档案、日程/事件、情绪与主动说话冲动模拟。引擎可独立产出 `proactive` 事件和 `brief`，但“主动事件 → 调用大模型生成台词 → 入库推送”这一段尚未完整接入主聊天链路，配置 `simulator-game.enabled=false` 时默认关闭。

## 🛠️ 技术栈与版本（以 `pom.xml` 为准）

| 技术分类 | 框架/工具 | 版本 | 核心用途 |
|---|---|---|---|
| 运行环境 | JDK | 26 | Java 编译与运行环境（`pom.xml` 配置 `<source>26</source>`） |
| 核心框架 | Spring Boot | 4.1.4 | WebMVC + WebFlux、应用容器与自动装配 |
| AI 框架 | Spring AI | 2.0.4 | `ChatClient`、Advisor 链与流式模型调用 |
| 持久层 | MyBatis-Plus | 3.5.16（`mybatis-plus-spring-boot4-starter`） | MySQL 数据访问 |
| 数据库 | MySQL | 8.0+ | 用户、会话、消息、积分流水、订单、向量等持久化 |
| 缓存 | Redis | 6.0+ | Token 黑名单、在线心跳 TTL、接口限流与幂等占位 |
| 长连接 | Netty | 随 Spring Boot 管理版本 | 独立端口 8094 WebSocket 服务 |
| 支付 | 支付宝开放平台 SDK | 见 `pom.xml` | 支付宝沙箱支付与验签 |
| 接口文档 | Springdoc OpenAPI | 3.0.3 | Swagger UI 接口文档 |

## 🚀 快速启动（本地运行）

### 一、环境要求
1. **JDK 26**（必须匹配，低版本 JDK 编译不过 `pom.xml`）
2. MySQL 8.0+ 与 Redis 6.0+（本地可用 Docker 启动）
3. Maven 3.8+（或直接使用项目自带的 `mvnw` / `mvnw.cmd`）

### 二、配置文件初始化
1. 复制 `src/main/resources/application-example.properties` 到同目录下，重命名为 `application.properties`（该文件名已被 `.gitignore` 忽略）。
2. 必填/按需填写：
   - MySQL 地址、库名、账号与密码；Redis 地址、端口与密码
   - JWT 双 Token 密钥（自定义不少于 32 位的随机字符串）
   - 如需真实模型回复：在 `spring.ai.openai.api-key` 与 `spring.ai.openai.base-url` 填入模型服务 Key 和地址，并将 `llm.purposes.main` 等用途指向对应模型档案
   - 本地文件上传路径（`*.storage.path`、`app.upload-dir`）可按本机目录调整

### 三、Mock 假模型运行（不花一分钱 API 费用）
模板默认已将 `llm.purposes.main`、`summary`、`tool`、`test` 全部指向 `mock`：
- `MockChatModel` 每次调用读取项目根目录 `mock-ai-reply.txt`，按固定间隔逐字流式吐出，不发起任何外部模型网络请求，也不走 Token 扣费。
- 修改 `mock-ai-reply.txt` 内容后无需重启即可生效，适合调试流式切句、取消截断和 WS 推送。

### 四、启动服务
1. 先启动本地 MySQL 与 Redis
2. 编译运行（确保 `JAVA_HOME` 指向 JDK 26）：
   ```bash
   ./mvnw -DskipTests spring-boot:run
   ```
   或运行主启动类 `org.myfx.controls.aione.AiOneApplication`。
3. 服务端口：
   - HTTP 接口：`8080`（Swagger UI：`http://localhost:8080/swagger-ui.html`）
   - Netty WebSocket：`8094`（路径 `/ws`，绑定格式 `bind|accessToken|appName`）

## ✅ 自动化测试与报告

`autotest/` 目录下存放了使用本地 Mock 模型与 Docker MySQL 的全链路回归脚本及运行结果 JSON（全部在本机真实跑通，非手写编造，但目前尚未配置 GitHub Actions 云端 CI）：

| 测试报告文件 | 场景 | 结果 |
|---|---|---|
| `autotest/regenerate_test_result.json` | 消息重生成全链路（登录、发送、流式结束帧、重生成落库、失败保留旧回复等断言） | 59/59 通过 |
| `autotest/summary_window_test_result.json` | 总结型滑动窗口触发与摘要落库断言 | 10/10 通过 |
| `autotest/superseded_queue_truncation_test_result.json` | 连续发消息排队与抢占截断（含毫秒级帧到达时间戳、取消后收尾句数、“数据库落库内容==前端实际收到内容”一致性校验） | 18/18 通过 |

本地复跑测试前请注意：
- 后端需在本机 `8080` / `8094` 端口启动（模型路由保持 `mock`）。
- 部分脚本通过 `docker exec` 查询 MySQL 校验落库，需先设置环境变量 `MYSQL_ROOT_PASSWORD`（本地 MySQL root 密码）及脚本内的本地容器名/库名参数。
- 本地开发环境下邮箱验证码固定为 `111111`（仅用于本地联调，部署公网前必须改造）。

## ⚠️ 已知边界与待加固项（不夸大完成度）

1. **RAG 未接入主对话**：当前向量检索只通过独立接口调用，主聊天 Prompt 不读取向量库；向量检索为全表内存打分，数据量大时需要引入索引或向量库。
2. **单机内存状态与断线补偿**：会话任务队列（`ConcurrentHashMap`）与 WebSocket 连接表（`ChannelManager` 本地 Map）都在单机 JVM 内存中，多实例部署或进程重启会丢失队列状态；Redis 中写入的流式缓存 key 目前只写不读，离线期间未收到的推送需要前端重连后重拉历史消息补偿。
3. **双 Token 前端配合细节**：前端采用定时器提前续期 Refresh Token，尚未实现业务请求收到 401 后自动刷新并重试原请求；`user` store 刷新持久化与 WS 重连策略仍在完善。
4. **支付与并发安全加固中**：支付宝异步回调“先查状态再更新再加积分”在并发重复回调下需校验条件更新的受影响行数并保证事务与唯一约束；积分扣减需改为 SQL 原子扣减（`total_point = total_point - ? AND total_point >= ?`）；测试用充值/积分接口需加环境隔离（`@Profile`）或移除；内部测试控制器需加鉴权或仅本地开启。

## 📝 版本记录（部分）

- **2026-05**：项目初始化，使用 Spring AI `2.0.0-M6`；同月升级至 `2.0.0-M7`。
- **2026-06 至 2026-12**：持续本地迭代，完成 Advisor 链重构、Netty WebSocket 独立服务、取消截断与重生成链路、摘要滑动窗口、`SimulatorGameService` 小世界引擎、前端侧边栏解耦与移动端手势适配（GitHub 提交记录了部分阶段性里程碑）。
- **2026-12-27**：升级 Spring AI 至 `2.0.4`，完善排队消息抢占截断与测试报告，脱敏公开配置并同步 README。

## 📄 许可证

本项目采用 MIT License 开源，仅作为个人学习与交流作品分享。

---

## 📚 项目文档索引

### 项目核心
- [PROJECT-CONTEXT.md](PROJECT-CONTEXT.md) —— 项目整体分层、上下文与核心链路说明

### ServiceCommon（公共基础模块）
- [ServiceCommon总述.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/ServiceCommon总述.md)
- [切面说明.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/切面说明.md)
- [上下文与ScopedValue说明.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/上下文与ScopedValue说明.md)
- [RuntimeException排查与业务错误转化清单.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/RuntimeException排查与业务错误转化清单.md)

### UserService（用户模块）
- [注册登录流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/注册登录流程.md)
- [jwt分发和黑名单机制.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/jwt分发和黑名单机制.md)
- [修改密码和找回密码流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/修改密码和找回密码流程.md)
- [修改个人资料头像流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/修改个人资料头像流程.md)
- [用户反馈流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/用户反馈流程.md)

### AiService（AI 核心模块）
- [AI对话消息流程.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI对话消息流程.md)
- [AI会话请求流程.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI会话请求流程.md)
- [AI任务队列与取消机制说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI任务队列与取消机制说明.md)
- [AI提示词构建机制说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI提示词构建机制说明.md)
- [AI选择机制与底层AI配置说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI选择机制与底层AI配置说明.md)
- [AI角色机制说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI角色机制说明.md)
- [长连接配置与实现说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/长连接配置与实现说明.md)
- [积分与Token计算机制.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/积分与Token计算机制.md)
- [支付接口说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/支付接口说明.md)
- [RAG检索完善待办说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/RAG检索完善待办说明.md)
- [总结滑动窗口假AI测试报告.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/总结滑动窗口假AI测试报告.md)

### SimulatorGameService（小世界模块）
- [说明.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/说明.md)
- [主动消息测试报告.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/测试/主动消息测试报告.md)

### ExternalService（外部服务模块）
- [README.md](src/main/java/org/myfx/controls/aione/ExternalService/README.md)
