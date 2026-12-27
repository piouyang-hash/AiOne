# 待办：前端展示上下文窗口 Token 长度 + 可配置上限

日期：2026-12-23
状态：方案待确认，先不开始写功能代码

## 一、功能目标

在聊天前端展示当前上下文窗口的 Token 使用情况，例如：

- `上下文：12,480 / 32,768 tokens（38%）`
- 前端可以修改「上下文窗口上限值」，后端负责校验并持久化保存。
- 上限值只作为展示/预警预算，是否参与真正的截断或触发总结另行确认，不在第一阶段默认改动现有滑动窗口逻辑。

## 二、现有代码基础（已核对）

### 1. Token 计算器

- 类：`AiService/aiClient/DeepSeekTokenizer.java`
- 通过配置项 `deepseek.tokenizer.path` 加载本地 HuggingFaceTokenizer。
- 核心方法：`countTokens(String text)`，返回 `encoding.getIds().length`。
- 初始化参数：`maxLength=131072`，`truncation=false`。

### 2. 当前 Token 统计位置

- 类：`AiService/aiClient/business/TokenCountingAdvisor.java`
- `before()` 中读取 `ChatInformationDTO.fullPromptText`，调用 `tokenizer.countTokens(fullPromptText)` 得到 `inputTokens`，并写回 `ChatInformationDTO.inputTokens`；同时执行输入 Token 扣费。
- 当前 `getOrder()` 返回 `40`，位于 `PromptTemplateRenderAdvisor(order=30)` 渲染最终 Prompt 之后，因此 `fullPromptText` 就是本轮实际发送给模型的完整上下文（系统提示词 + 摘要 + 历史窗口 + 当前用户消息）。
- 流式输出 Token 在 `doOnTerminate` / `doOnCancel` 中通过 `aiReplyContent` 计算，写入 `ChatInformationDTO.outputTokens` 并扣费。
- 也就是说：**本轮输入 Token 已经算好了，只是还没有带给前端。**

### 3. 流式首帧元数据

- DTO：`AiService/aiClient/advisor/dto/ChatStreamMetaDTO.java`
- 目前只有：`userId`、`taskId`、`userMessageId`、`aiMessageId`、`userMessage`、`aiReplyContent`，没有 Token 或上下文上限字段。
- `AiService/service/facade/impl/FluxChatServiceImpl.java` 中，模型流 `doOnNext` 时会：
  - 从响应上下文中取出 `ChatInformationDTO`
  - `BeanUtils.copyProperties(currentDto, metaDTO)`
  - 把 `metaDTO` 作为首帧发送给前端。
- 注意：首帧 `metaDTO` 是在模型产生第一个响应块之后复制的。此时 `inputTokens` 已经在 `TokenCountingAdvisor.before()` 中赋值，因此可以带出去；但 `outputTokens` 要等流终止时才计算，首帧里拿不到最终输出 Token。

### 4. 用户配置现有能力

- 实体：`AiService/entity/ai_chat_db/AiConfig.java`
- 表：`ai_config`，一个用户一条配置。
- 现有字段：`active_chat_mode`（主动聊天开关）、`split_ai_message`（消息切分开关）。
- 现有接口：
  - `GET /ai/config/info`：查询当前用户配置
  - `POST /ai/config/toggle/active-chat`
  - `POST /ai/config/toggle/split-ai-message`
- 建表 SQL：`src/main/resources/sql/AiService/ai_chat_schema.sql`
- Mapper XML：`src/main/resources/mybatis/mapper/AiService/ai_chat_db/AiConfigMapper.xml`

## 三、推荐方案

### 1. 先明确「上下文窗口当前长度」的口径

推荐第一阶段展示 **本轮实际发送给模型的完整 Prompt Token 数**，即 `TokenCountingAdvisor` 算出的 `inputTokens`。

原因：

- 它是后端已经有现成真值的数据，不用重复渲染 Prompt 或猜上下文。
- 它包含了 system prompt、摘要、历史对话和当前用户消息，和模型真正消耗的上下文一致。
- 当前滑动窗口是按「轮数」配置的，不是按 Token 配置；用 `inputTokens` 展示最稳妥。

需要区分两个概念：

- **本轮请求上下文**：`inputTokens`（发请求前已知，首帧就能返回）。
- **AI 回复后的上下文占用**：近似 `inputTokens + outputTokens`。这个值要等流结束才算得完，首帧元数据拿不到。

如果产品上只需要输入框旁边显示「当前上下文用了多少」，第一阶段用 `inputTokens` 即可；如果希望 AI 回复结束后立刻跳到「含本轮回复的总占用」，需要把流结束时的最终统计也返回给前端（见下面第 4 点）。

### 2. 上限值保存：复用 `ai_config`，不加新表

推荐直接在现有用户配置表 `ai_config` 增加一列，例如：

```sql
ALTER TABLE ai_config
    ADD COLUMN context_window_limit INT NOT NULL DEFAULT 32768
    COMMENT '上下文窗口上限（Token，用户可配置，默认32768）';
```

同时更新：

- `ai_chat_schema.sql` 的建表语句。
- `AiConfig` 实体增加 `contextWindowLimit` 字段。
- `AiConfigMapper` / `AiConfigMapper.xml` 增加查询字段、更新方法。
- `AiConfigServiceImpl.addConfig()` 初始化默认值。
- `AiConfigService` 增加 `updateContextWindowLimit(userId, limit)`。
- `AiConfigController` 增加保存接口，例如：

```http
POST /ai/config/context-window/limit
Content-Type: application/json

{ "contextWindowLimit": 32768 }
```

校验建议：

- 必须是正整数。
- 建议下限 1024，上限 131072（和本地 Tokenizer 的 `maxLength=131072` 对齐；如果按具体模型窗口限制，可以后续改成模型配置）。
- 只允许修改当前登录用户自己的配置，userId 从 `UserContext` 取。

复用 `ai_config` 的好处是：`GET /ai/config/info` 已经存在，前端进入页面直接拿到上限，不需要新增查询接口；保存后也只需要一个更新接口。

### 3. 把上下文用量带给前端

给 `ChatStreamMetaDTO` 增加字段，例如：

- `inputTokens`：本轮 Prompt 的输入 Token 数。
- `contextWindowLimit`：当前用户配置的上限。
- 可选：`contextUsedTokens`（等于本轮的 `inputTokens`，语义更贴近前端展示）。
- 可选：`outputTokens`（首帧无法拿到最终值，建议放到结束帧/结束事件）。

`FluxChatServiceImpl` 在构建 `ChatInformationDTO` 时，读取一次当前用户的 `AiConfig`，把 `contextWindowLimit` 放进 DTO 或直接放进 `metaDTO`；`TokenCountingAdvisor.before()` 已经写入 `inputTokens`，首帧 `BeanUtils.copyProperties` 时就能一起拷贝过去。

前端收到首帧后刷新：

```text
上下文 12,480 / 32,768 tokens（38%）
```

输入框上方的上限设置保存时调用新接口，成功后就地更新本地值。

### 4. 流结束后的「含输出总占用」（第二阶段可选）

如果希望 AI 回复完之后，展示的进度条把本轮 AI 回复也算进去：

- 在流结束时计算 `inputTokens + outputTokens`。
- 增加一个结束帧字段（例如扩展结束包 `ChatStreamEndMetaVO`），或在 END 帧里带 `usage`。
- 或者把最新值存到会话表/Redis，前端收到 END 后刷新一次。

注意不要在 `TokenCountingAdvisor.before()` 里重复扣费或重复计算；输出 Token 已经在 `doOnTerminate` / `doOnCancel` 中统计并扣费，直接复用即可。

### 5. 页面刷新后的历史值（按需要再做）

如果前端希望「刷新页面/切换会话后，还没发新消息也能看到上次上下文长度」：

- 推荐在会话表 `ai_chat_session` 增加 `last_input_tokens`、`last_output_tokens` 或 `last_context_tokens`、`last_context_update_time` 字段，在每轮流结束时更新。
- 提供查询接口按 `sessionUuid` 返回最近一次统计。
- 如果第一阶段只要求当前聊天过程中实时展示，可以先不做持久化历史值，只做首帧实时返回 + 上限配置。

### 6. 是否用上限做限制

建议第一阶段：

- 上限只用于前端展示和预警，不改变现有滑动窗口/摘要逻辑。
- 超过上限时前端变红/提示，后端不强制截断。

如果后面要「超过上限自动截断历史或触发总结」，需要另立需求：当前 `SlidingWindowConfig` / `SummarySlidingWindowConfig` 是按轮数控制窗口，不是按 Token 控制；改成按 Token 预算裁剪需要重新设计上下文加载逻辑并补测试。

## 四、待办清单

- [ ] 确认上下文长度口径：只展示本轮 `inputTokens`，还是流结束后展示 `inputTokens + outputTokens`
- [ ] 确认上限保存粒度：按用户（推荐，复用 `ai_config`）还是按会话/按角色
- [ ] 确认上限是否只做展示预警，还是要参与截断/触发总结
- [ ] `ai_config` 增加 `context_window_limit` 字段 + 迁移 SQL + 建表 SQL 同步
- [ ] `AiConfig` 实体、Mapper、Mapper XML、Service、Controller 增加读取与更新上限能力
- [ ] `ChatStreamMetaDTO` 增加上下文 Token 字段，并确认 `BeanUtils.copyProperties` 正确拷贝
- [ ] `FluxChatServiceImpl` 构建首帧时带上 `inputTokens` 与 `contextWindowLimit`
- [ ] （可选）流结束帧返回最终用量，或会话表持久化最近一次用量
- [ ] 前端展示进度条/文本，添加上限设置输入框并调用保存接口
- [ ] 用 mock 假 AI 做全链路验证：发送多轮消息，确认首帧 `inputTokens` 与 `TokenCountingAdvisor` 日志/Tokeizer 计算一致，确认上限保存后重启仍生效，禁止调用真实 DeepSeek
- [ ] 补测试报告到 `中文说明文档`

## 五、待确认问题

1. 「当前长度」是指本轮发出前的 Prompt Token，还是 AI 回复后累计的上下文总占用？
2. 上限是每个用户一个全局值，还是每个会话、每个角色分别保存？
3. 超上限是否需要后端真正限制（截断/触发总结），还是只给前端做警告？
4. 前端刷新页面后是否必须马上显示上一次会话的上下文长度？如果需要，就要做会话表持久化或查询接口。