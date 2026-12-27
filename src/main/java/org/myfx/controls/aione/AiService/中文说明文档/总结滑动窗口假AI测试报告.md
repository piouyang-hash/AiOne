# 总结型滑动窗口假 AI 测试报告

> 测试时间：2026-12-23 08:52 ~ 08:59（Asia/Shanghai）
> 测试环境：本地 Windows，`C:\Users\Administrator\IdeaProjects\AiOneTest`，JDK 26，后端 8080 / WebSocket 8094
> 测试模型：`llm.purposes.main=mock`（测试期间临时切换）、`llm.purposes.summary=mock`（原本就是 mock）
> 结论：**总结型滑动窗口生效；第一次摘要、第二次“旧摘要 + 新增对话”合并摘要、以及后续 Prompt 切换到最新摘要，都已用假 AI 实测验证。**

---

## 一、先回答两个问题

### 1. 之前有没有专门测过总结窗口？

没有。

在这次之前只跑过 `autotest/test_chat_fullchain.py` 的假 AI 流式全链路测试，验证的是“登录 → 发消息 → 流式分片 → 结束帧”。`AI对话消息流程.md`、`AI提示词构建机制说明.md` 里关于总结窗口的描述是代码推演，不是专门的运行时验证。

### 2. 这次实测的结论

- **第一次触发**：第 11 轮结束后生成首条摘要，写入 `ai_chat_session_system_prompt` 的 `serial_number=1`；第 12、13 轮最终 Prompt 带入该摘要。
- **第二次触发**：第 16 轮结束后生成第二条摘要，写入 `serial_number=2`；总结调用实际收到的是“已有历史摘要（serial 1）”+“新增对话（第 6~10 轮）”，说明第二次走的是合并摘要，不是只把上一轮摘要单独再总结一遍。
- **后续取值**：第 17 轮最终 Prompt 中的 `<聊天历史摘要>：` 已从旧摘要 A 切换为最新摘要 B；旧摘要不再被直接读取，而是通过合并进新摘要来保留信息。
- 全程没有调用真实 DeepSeek。

---

## 二、测试配置与测试对象

### 1. 配置

| 配置项 | 测试时值 | 说明 |
| --- | --- | --- |
| `llm.purposes.main` | `mock` | 测试脚本临时改，结束后恢复 |
| `llm.purposes.summary` | `mock` | 原本就是 mock |
| `llm.purposes.tool` | `mock` | 未改动 |
| `llm.purposes.test` | `mock` | 未改动 |
| `sliding.window.summary.window-max-round` | `10` | 窗口最大 10 轮 = 20 条消息 |
| `sliding.window.summary.summary-round` | `5` | 每次总结 5 轮 = 10 条消息 |
| 测试账号 | `1001001@qq.com` / userId `1001` | 与假 AI 全链路脚本一致 |

这次用两个不同的 mock 回复标记区分两次摘要：

- 第 1~15 轮：`MOCK-SUMMARY-WINDOW-20261223-A`
- 第 16 轮前切换为：`MOCK-SUMMARY-WINDOW-20261223-B`

这样可以直接观察“旧摘要 A → 最新摘要 B”的切换过程。

### 2. 被测代码链路

- 入口：`POST /ai/chat/send` → 会话队列 → `FluxChatServiceImpl.summarySlidingWindowChatForAiActive`
- Advisor：`SummarySlidingWindowAdvisor(order=20)` → `PromptTemplateRenderAdvisor(order=30)` → `ConversationStoreAdvisor(order=50)`
- 摘要读取：`SummarySlidingWindowAopEnhanceServiceImpl.preGetLatestHistorySummary`
- 摘要生成：`SparkSummarySlidingWindowBusinessService.summarizeConversationWithSlidingWindow`
  → `SummaryLlmClient` → `llm.purposes.summary`（mock）
- 摘要写入：`AiChatSessionSystemPromptServiceImpl.addSessionSystemPrompt`
  → `ai_chat_session_system_prompt`
- 最终 Prompt 证据：`PromptTemplateRenderAdvisor` 在日志中输出的
  `==================== 完整提示词内容 START / END ====================` 区块
- 总结请求证据：`MockChatModel.call(Prompt)` 中新增一条 INFO 日志，打印实际收到的 Prompt
  （仅用于假 AI 测试取证，不参与业务逻辑，也不影响主回复 `stream()` 行为）。

---

## 三、测试方式

新增/使用脚本：

- `autotest/test_summary_window.py`：总结窗口自动测试脚本（现已覆盖两次触发）
- `autotest/MysqlQuery.java`：只读 SQL 查询辅助类（通过 JDBC 查摘要表和消息表）
- `autotest/summary_window_test_result.json`：本次测试的结构化结果

脚本流程：

1. 暂存并恢复 `application.properties`、`mock-ai-reply.txt` 原始字节；确认 `llm.purposes.summary=mock` 后，才临时把 `llm.purposes.main` 切到 `mock`。
2. 启动后端，用测试账号登录，建立 WebSocket 绑定 `AI_CHAT`。
3. 新建一个全新 `sessionUuid`，连续发送 17 轮消息，每轮等待 `isEnd=true`。
   - `/ai/chat/send` 有“60 秒内最多 10 次”的限流，第 11 轮前等待约 60 秒；等待期间断开并在到点后重新建立 WebSocket，避免空闲连接被服务端关闭。
   - 第 16 轮发消息前把 `mock-ai-reply.txt` 从 A 切换成 B。
4. 在每轮发送前记录 `backend-run.log` 字节偏移，按轮次切出 `PromptTemplateRenderAdvisor` 打印的最终 Prompt。
5. 从日志中提取 `MockChatModel.call()` 收到的两次总结请求 Prompt。
6. 测试结束后查询 MySQL：
   - `ai_chat_session`：由 `sessionUuid` 找 `session_id`
   - `ai_chat_session_system_prompt`：查摘要序列号与摘要文本
   - `ai_chat_message`：查消息总数与临时消息数量
7. `finally` 中停止后端、恢复配置和 mock 回复文件；测试后后端保持停止状态，避免误发真实请求。

本轮测试数据：

- `sessionUuid`：`1f27993a-1b67-418c-9051-25520b71bce7`
- `sessionId`：`2135540584109047808`

---

## 四、实测结果

### 1. 17 轮流式请求都正常完成

- 17 轮均收到正常结束帧（`isEnd=true`），没有错误帧。
- 每轮耗时约 176 ~ 688 ms。
- 数据库 `ai_chat_message`：`total=34`、`temp_count=0`，正好是 17 轮 × 每轮 2 条消息（用户 1 条 + AI 1 条）。

### 2. 第一次触发：第 11 轮后生成首条摘要

第 11 轮结束时累计 22 条消息，超过窗口上限 20 条；按 `summary-round=5`（10 条/次）触发首条摘要，总结了最早的 10 条消息（消息 1~10，对应第 1~5 轮）。

后端日志：

```text
2026-12-23T08:59:49.431+08:00  INFO 8120 --- [AiOne] [ndedElastic-116] SparkSummarySlidingWindowBusinessService : 【滑动窗口总结】总结完成 → userId:1001, sessionId:2135540584109047808, 待总结消息数:10, 是否有旧摘要:false, 摘要长度:30
```

第一次总结调用 Prompt 检查：

- 不含 `已有历史摘要：`、不含 `新增对话：`
- 包含第 1~5 轮消息
- 不包含第 6 轮、第 11 轮消息

数据库摘要记录：`serial_number=1`，`system_prompt=MOCK-SUMMARY-WINDOW-20261223-A`。

### 3. 第 12~16 轮 Prompt 使用首条摘要 A

| 轮次 | Prompt 中 `历史对话背景：` | Prompt 中 `<聊天历史摘要>：` 的值 |
| --- | --- | --- |
| 第 11 轮（摘要生成前） | 无 | 无 |
| 第 12 轮 | 有 | `MOCK-SUMMARY-WINDOW-20261223-A` |
| 第 13 轮 | 有 | `MOCK-SUMMARY-WINDOW-20261223-A` |
| 第 16 轮（第二次总结触发前） | 有 | `MOCK-SUMMARY-WINDOW-20261223-A` |

说明：第 11 轮 Prompt 里虽然没有摘要区，但历史消息中的 AI 回复本身也包含 marker（所以不能用“marker 是否出现”判别）；脚本用 `历史对话背景：` 和 `<聊天历史摘要>：` 包装来判断摘要是否注入。

### 4. 第二次触发：第 16 轮后合并旧摘要 + 下一批对话

第 16 轮结束时累计 32 条消息，触发第二次总结。日志：

```text
2026-12-23T08:59:51.508+08:00  INFO 8120 --- [AiOne] [ndedElastic-161] SparkSummarySlidingWindowBusinessService : 【滑动窗口总结】总结完成 → userId:1001, sessionId:2135540584109047808, 待总结消息数:10, 是否有旧摘要:true, 摘要长度:30
```

`MockChatModel.call()` 实际收到的第二次总结 Prompt 片段（日志截取）：

```text
已有历史摘要：
MOCK-SUMMARY-WINDOW-20261223-A

新增对话：
用户：摘要窗口假AI测试第6轮：请回复固定测试文本。
助手：MOCK-SUMMARY-WINDOW-20261223-A
用户：摘要窗口假AI测试第7轮：请回复固定测试文本。
助手：MOCK-SUMMARY-WINDOW-20261223-A
...
```

检查结果：

- `已有历史摘要：` 存在，内容是 `serial_number=1` 的摘要 A；
- `新增对话：` 存在，内容是第 6~10 轮（消息 11~20），不含第 1 轮、不含第 11 轮；
- 第二次总结调用时 mock 回复已切换为 B，因此写入 `serial_number=2` 的摘要为 B（mock 不解析输入，只返回当前回复文件内容；真实模型会把 A 与新对话合并）。

数据库最终记录：

| serial_number | system_prompt |
| --- | --- |
| 1 | `MOCK-SUMMARY-WINDOW-20261223-A` |
| 2 | `MOCK-SUMMARY-WINDOW-20261223-B` |

### 5. 第 17 轮 Prompt 切换到最新摘要 B

| 轮次 | Prompt 中 `历史对话背景：` | Prompt 中 `<聊天历史摘要>：` 的值 |
| --- | --- | --- |
| 第 16 轮（第二次总结前） | 有 | `MOCK-SUMMARY-WINDOW-20261223-A` |
| 第 17 轮（第二次总结后） | 有 | `MOCK-SUMMARY-WINDOW-20261223-B` |

说明：`preGetLatestHistorySummary()` 每次按 `serial_number` 取最新一条；第二次摘要落库后，第 17 轮读到的是 serial 2 的 B，旧摘要 A 不再直接注入 Prompt。旧摘要 A 的信息是否保留，取决于真实总结模型是否按 `已有历史摘要 + 新增对话` 合并（当前 mock 不处理质量）。

### 6. “第二次总结是不是把上一轮摘要再总结一遍”？

准确说法是：**把上一轮摘要 + 下一批新增对话一起交给总结模型做合并摘要**，不是只把上一轮摘要单独再总结一遍。

代码对应：

- `SummaryConversationHistoryQueryServiceImpl.querySummaryTargetConversationHistory`
  - 读取当前最新 `serialNumber`（此时为 1）；
  - 计算 `subtractCount=2`，满足 `2 > 1`，开始第二次总结；
  - `startIndex = serialNumber * 10 = 10`，取第 11~20 条消息（第 6~10 轮），所以 `待总结消息数:10`。
- `SparkSummarySlidingWindowBusinessService.summarizeConversationWithSlidingWindow`
  - `previousSummary = loadLatestSummary()` 拿到 serial 1 的 A；
  - `hasPreviousSummary=true`，使用 `MERGE_SUMMARY_SYSTEM_PROMPT`（合并摘要系统提示词）；
  - `buildSummaryInput()` 拼成 `已有历史摘要：...A + 新增对话：第6~10轮`。

另一个容易误解的点：

- 第二次总结总结的是**第 6~10 轮**（消息 11~20），不是第 11~16 轮刚发生的消息。因为滑动窗口是“总消息数每多减一次 10 条消息，就补做一批更早消息的摘要”，摘要进度落后于当前最新消息窗口。
- 之后继续按同样节奏推进：再新增 10 条消息（第 21 轮结束、总消息 42 条）会触发第三次总结，处理第 11~15 轮（消息 21~30），再与 serial 2 合并为 serial 3。

### 7. 自动校验结果

```text
[PASS] 17轮均收到正常流式结束
[PASS] 第11轮 Prompt 尚未带摘要（对照组）
[PASS] 第12/13轮 Prompt 带入首条摘要 A
[PASS] 摘要表写入两条：serial=1 为 A，serial=2 为 B
[PASS] 首次总结调用未带旧摘要，且总结第1~5轮
[PASS] 第二次总结调用带旧摘要 A + 新增对话，且总结第6~10轮
[PASS] 第16轮（第二次总结前）Prompt 仍用旧摘要 A
[PASS] 第17轮（第二次总结后）Prompt 切换为新摘要 B
[PASS] 总结完成日志 2 条，且第二条 hasPreviousSummary=true
[PASS] 消息总数=34 条
判定: PASS
```

---

## 五、边界与后续

- 本次验证了“第一次摘要 → Prompt 带入 → 第二次合并摘要请求 → 最新摘要切换”的完整链路；由于 `llm.purposes.summary=mock`，mock 只返回固定文本 B，不解析输入的旧摘要，所以**无法验证真实模型合并后的摘要质量**（例如有没有真正把 A 的事实保留进 B）。
- 当前配置仍是 `llm.purposes.summary=mock`；如果以后要把总结切到真实 DeepSeek，只需改 `llm.purposes.summary` 的路由并确认对应模型配置，但**不要未经允许拿真实 DeepSeek 做自动测试**。
- 测试没有改动业务逻辑；仅给 `MockChatModel.call()` 增加了记录入参 Prompt 的 INFO 日志，用于本次假 AI 测试取证。测试后 `llm.purposes.main` 已恢复为 `deepseek-flash`，`mock-ai-reply.txt` 已恢复，后端已停止。

---

## 六、复现命令

```powershell
$env:JAVA_HOME='C:\Users\Administrator\.jdks\openjdk-26.0.1'
cd C:\Users\Administrator\IdeaProjects\AiOneTest
python .\autotest\test_summary_window.py
```

预计耗时约 90 秒（含第 11 轮前等待 `/ai/chat/send` 限流窗口约 60 秒）。脚本会自动恢复配置、恢复 mock 回复文件并停止后端；结果同时写入 `autotest/summary_window_test_result.json`。