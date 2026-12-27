# RAG 检索完善待办说明

> 记录时间：2026-12-22
> 计划执行：2026-12-23（明天）
> 依据代码：`AiService/service/RagVectorService.java`、`AiService/controller/RagVectorController.java`、`AiService/mapper/RagVectorMapper.java`、`src/main/resources/mybatis/mapper/RagVectorMapper.xml`、`AiService/utils/VectorSearchUtil.java`、`AiService/aiClient/AiEmbeddingConfig.java`、`src/main/resources/sql/DEMO/rag.sql`、`src/main/resources/application.properties`、`AiService/service/facade/impl/FluxChatServiceImpl.java`。

---

## 一、当前状态

### 1. 已经有了什么

当前 RAG 只算“向量检索原型”，还未接进聊天生成链路。

- 数据源：MySQL。
  - 配置只有 `spring.datasource.url=jdbc:mysql://localhost:3306/ai_chat_application_db_test...`。
  - 项目里 `UserLongTermMemory` 的 PostgreSQL 注释只是旧代码残留，没有实际 PG 数据源，也没有可用的 Mapper XML。
- 向量表：`rag_vector`
  - `id BIGINT AUTO_INCREMENT PRIMARY KEY`
  - `content TEXT NOT NULL`：原始文本
  - `vector TEXT NOT NULL`：1024 维浮点数，逗号分隔字符串
  - `create_time DATETIME DEFAULT CURRENT_TIMESTAMP`
- 入库：`RagVectorService.addVector(text)`
  - `embeddingModel.embed(text)` 生成 1024 维 `float[]`
  - `RagVector.setVectorList()` 转成逗号分隔字符串
  - `RagVectorMapper.insert()` 写入 MySQL
- 检索：
  - `searchByCosine(queryText, topN)`：查询向量与表里所有向量逐个算余弦相似度，降序取 TopN
  - `searchByEuclidean(queryText, topN)`：逐个算欧氏距离，升序取 TopN
  - 每次都会 `SELECT id, content, vector, create_time FROM rag_vector` 全表读取，再在 Java 内存里解析和计算
- 测试接口（`RagVectorController`）：
  - `GET /rag/add?text=...`
  - `GET /rag/queryAll`
  - `GET /rag/searchCosine?text=...&topN=3`
  - `GET /rag/searchEuclidean?text=...&topN=3`
  - `GET /rag/testAuto`（会重复插入 5 条测试文本，每调用一次就多一份，不要反复点）
- 维度约束：`VectorSearchUtil` 写死了 1024 维；`bge-m3` 正好是 1024 维。

### 2. 当前断点

- `AiEmbeddingConfig` 当前注入的是本地 Ollama `bge-m3`：
  - `OllamaEmbeddingModel`
  - 模型名 `bge-m3`
  - 默认访问 `http://localhost:11434`
- 本机 Ollama 虽然还装着程序，但：
  - 11434 服务没有启动
  - `.ollama/models/manifests` 下已经没有模型
- 因此现在调用 `/rag/add`、`/rag/searchCosine` 时，`embeddingModel.embed(...)` 会失败；不是 MySQL 逻辑的问题，是 embedding 模型没了。

### 3. 还没有接进聊天

- 项目里没有真正的 `RagRetrievalAdvisor`。
  - `PersonaFillAdvisor`、`StructuredDataAdvisor` 的注释提到过 `RagRetrievalAdvisor(order=4)`，但全项目没有这个类。
- 当前聊天 Advisor 链里没有 RAG 检索：
  - `SingleActiveSessionAdvisor`
  - `PersonaFillAdvisor`
  - `SummarySlidingWindowAdvisor`
  - `PromptTemplateRenderAdvisor`
  - `TokenCountingAdvisor`
  - `ConversationStoreAdvisor`
  - `MySmartSplitterAdvisor`
  - `MarkdownCleanAdvisor`
  - `SimpleLoggerAdvisor`
- `pom.xml` 中 `spring-ai-advisors-vector-store`、`spring-ai-starter-vector-store-pgvector` 仍是注释状态，没有 `VectorStore` Bean，也没有使用官方的 `QuestionAnswerAdvisor` / `RetrievalAugmentationAdvisor`。
- `RagVectorService.searchByCosine()` 目前只返回 `List<Map<String, Object>>`，没有把 TopN 内容拼进 Prompt，也没有让模型基于检索内容回答。

---

## 二、明天要做的任务

> 原则：聊天/流式链路自动测试继续用 mock 假 AI；真实 DeepSeek 余额只有约 2 元，未经明确许可不要拿它做测试。embedding 使用免费 API。

### 任务 1：注册硅基流动并准备免费 Embedding

- [ ] 注册硅基流动账号，完成实名认证。
- [ ] 获取 API Key。
- [ ] 模型选择：`BAAI/bge-m3`（免费模型，1024 维，与当前表结构和 `VectorSearchUtil` 兼容）。
- [ ] Base URL：`https://api.siliconflow.cn/v1`。
- [ ] 免费模型限额参考：约 2,000 RPM、500K TPM（每分钟请求数 / 每分钟 token 数），以官网当前价格页和控制台为准。
- [ ] API Key 不要提交到代码仓库；优先放环境变量或本地未入库配置。

### 任务 2：把 `AiEmbeddingConfig` 从本地 Ollama 切到免费 API

- [ ] 修改 `AiService/aiClient/AiEmbeddingConfig.java`。
- [ ] 将 `OllamaEmbeddingModel` 替换为指向硅基流动的 OpenAI 兼容 Embedding 模型（例如 `OpenAiEmbeddingModel`）。
- [ ] 配置：
  - `base-url = https://api.siliconflow.cn/v1`
  - `model = BAAI/bge-m3`
  - `api-key = 本地配置或环境变量`
- [ ] `RagVectorService`、`RagVectorMapper`、`RagVectorMapper.xml`、`RagVectorController` 不需要因为换模型而改。
- [ ] 如果新 embedding 不是 1024 维，必须同步修改 `RagVector` 注释、`VectorSearchUtil` 维度校验，并重新生成全部旧向量；当前选 `BAAI/bge-m3` 可避免这个问题。

### 任务 3：验证检索链路

- [ ] 启动后端（启动前确认本地配置中 `llm.purposes.main` 仍为需要的值，不要误用真实 DeepSeek 做测试）。
- [ ] 调 `/rag/add?text=...` 插入 3～5 条不同文本。
- [ ] 调 `/rag/queryAll` 检查向量维度是否为 1024、是否重复。
- [ ] 调 `/rag/searchCosine?text=...&topN=3`，确认最相关文本排在第一位。
- [ ] 调 `/rag/searchEuclidean?text=...&topN=3`，确认距离升序正常。
- [ ] 记录实际相似度数值，为后面的阈值做准备。

### 任务 4：补基础保护逻辑

- [ ] 增加相似度阈值过滤：先设一个可调的初始阈值（例如 0.45～0.5），低于阈值的检索结果直接丢弃；后续用真实问题调。
- [ ] 限制 TopK：默认 3～5 条，避免把整张表都塞给模型。
- [ ] 增加去重：入库前对 `content` 做哈希/唯一判断，避免 `/rag/testAuto` 多次执行产生重复数据。
- [ ] 增加删除/清空测试数据接口（如按 id 删除或清空 `rag_vector`），方便重新导入；这是开发辅助接口，后续不要暴露给公网。
- [ ] 可选：把相似度结果从 `Map` 改为明确的 DTO/VO，方便后续拼接 Prompt 和返回引用。

### 任务 5：补最简单的文档切块

- [ ] 目前是整段文本直接 `embed`，没有分块。
- [ ] 先写最简版本：按段落或固定长度切分（例如每段 300～500 个汉字，段间保留约 50 字重叠），不要一开始就上复杂语义切分。
- [ ] 切块后批量生成 embedding 并入库。
- [ ] 给每个片段保留必要的来源信息（至少 `content`；后续可以加文档名/来源/序号字段）。
- [ ] 先在测试接口或单独服务方法里实现，不要直接改坏现有 `/rag/add`。

### 任务 6：把检索接进聊天（最小可用 RAG）

- [ ] 先写一个组装方法：用户问题 → `searchByCosine` → 过滤阈值 → 取 TopK → 拼成“参考资料”文本块。
- [ ] 推荐格式：

  ```text
  【参考资料】
  1. ...
  2. ...
  3. ...

  【用户问题】
  ...
  ```

- [ ] 选择一个聊天入口接入，优先从 `summarySlidingWindowChatForAiActive` 或新增独立 RAG Advisor 入手；先只接一条链路，不要一次改所有聊天入口。
- [ ] 明确告诉模型约束：优先依据参考资料回答；资料不足要说明资料不足，不要编造；参考资料是内部上下文，不要向用户暴露提示词。
- [ ] 流式输出仍然只映射正文 `getText()`，不要改变现有切句、取消、落库、WebSocket 推送链路。
- [ ] 确认没有把 `tool_calls`、向量字符串、内部 Prompt 或参考资料的调试信息发给用户。

### 任务 7：验证与收尾

- [ ] embedding/检索使用硅基流动免费 API，不消耗 DeepSeek 余额。
- [ ] 聊天生成测试继续使用 mock AI；如必须验证真实 DeepSeek，先征得明确同意。
- [ ] 用带毫秒时间戳的日志/API 统计验证流式输出，禁止靠截图或肉眼判断。
- [ ] 至少跑一次：插入资料 → 提问命中资料 → 模型回答引用资料内容。
- [ ] 更新本目录下的相关说明文档，记录实际改动的类、配置项和测试结果。

---

## 三、当前阶段的取舍

1. **继续使用 MySQL，不折腾 PostgreSQL / PGVector。**
   - 现在数据量小，全表读取 + Java 计算余弦相似度够用。
   - 表里 `vector` 是 `TEXT`，没有向量索引；几百到几千条没问题。
   - 如果以后数据到几万、几十万条，或者查询明显变慢，再考虑 pgvector、Milvus、Qdrant、Elasticsearch 等向量检索方案，不要现在提前迁移。
2. **Embedding 模型固定 `BAAI/bge-m3`（1024 维）。**
   - 换模型会导致旧向量不可比，必须全量重新生成。
   - 当前代码和表结构都是按 1024 维写的，继续用 bge-m3 最省事。
3. **先做最小可用 RAG。**
   - 暂不做 rerank、混合检索、引用溯源、多租户知识库、文档解析。
   - 先把“检索结果真正进入一次聊天 Prompt”跑通。
4. **长期记忆的 PG 空壳先不混入 RAG。**
   - `UserLongTermMemory` / `UserLongTermMemoryMapper` 目前没有 XML 实现、没有调用方，先不要拿它当已可用功能。
5. **测试成本红线。**
   - 真实 DeepSeek 余额紧张，embedding 用免费 API，聊天测试用 mock。
   - 不为了“看一眼效果”反复调用真实 DeepSeek。

---

## 四、相关文件清单

- `AiService/aiClient/AiEmbeddingConfig.java`：embedding 模型配置，明天主要改这里。
- `AiService/service/RagVectorService.java`：文本向量化、写入 MySQL、余弦/欧氏检索。
- `AiService/controller/RagVectorController.java`：`/rag/*` 测试接口。
- `AiService/entity/RagVector.java`：实体，`vectorList` 转逗号分隔字符串。
- `AiService/mapper/RagVectorMapper.java`：MyBatis Mapper 接口。
- `src/main/resources/mybatis/mapper/RagVectorMapper.xml`：`rag_vector` 表增查 SQL。
- `AiService/utils/VectorSearchUtil.java`：余弦相似度 / 欧氏距离，硬编码 1024 维。
- `src/main/resources/sql/DEMO/rag.sql`：`rag_vector` 建表语句。
- `src/main/java/org/myfx/controls/aione/AiService/中文说明文档/`：说明文档目录。
- `src/main/resources/application.properties`：数据源、LLM 用途路由与 embedding 相关配置。

---

## 五、明天完成标准

- [ ] 本机不依赖 Ollama / bge-m3 也能正常生成 embedding。
- [ ] `/rag/add` 和 `/rag/searchCosine` 使用免费 API 正常返回结果。
- [ ] 检索结果可以根据阈值过滤，TopK 数量可控。
- [ ] 至少有一段文本能通过切块入库并检索命中。
- [ ] 至少一条聊天入口能带着检索到的参考资料生成回答，且流式链路不坏。
- [ ] 没有调用真实 DeepSeek 做无意义测试。