# 积分与 Token 计算机制

> 范围：当前后端从“模型返回 Token 数量”到“累计 Token 用量、扣减算力积分、写流水”的真实实现。
>
> 依据代码：`AiService/aiClient/DeepSeekTokenizer.java`、`AiService/aiClient/business/TokenCountingAdvisor.java`、`AiService/service/base/ai_chat_db/token/**`、`AiService/controller/AiUserTokenBalanceController.java`、`AiService/controller/ai_chat_db/AiUserPointController.java`、`AiService/vo/AiUserPointBalanceVO.java`、`AiService/common/ai_chat_db/**`、`src/main/resources/mybatis/mapper/AiService/ai_chat_db/token/*.xml`、`src/main/resources/sql/AiService/ai_chat_schema.sql`。
>
> 说明：本文按代码现状记录，包含已发现的单位/并发/流水问题；只做说明，不改代码。Token 类型单价、用户余额等真实数据以实际数据库为准。

---

## 一、先看结论

1. **真正可消费的资产只有一种：用户算力积分 `ai_user_point_balance.total_point`**。Token 表 `ai_user_token_balance` 只有 `total_consumed`，实际是“累计消耗统计”，不是“可消费余额”。
2. **积分的数据库单位是微积分**：`total_point` 是 `Long`，`1 积分 = 1,000,000 微积分`。前端 VO 返回时统一除以 `1,000,000`（`AiUserPointBalanceVO`、`AiRechargeGoodsVO`、`AiRechargeOrderDetailVO`）。
3. **Token 类型的单价单位是“元 / 百万 Token”**：`ai_token_type.price_per_million`，例如 `4.00` 表示 4 元/百万 Token。按“1 积分 = 1 元”的换算，本次消耗 Token 数量乘以单价，正好得到微积分数量。
4. **扣费公式**：

   ```text
   本次微积分扣减量 = price_per_million × 本次 Token 数量   （结果取 Long，小数直接截断）
   展示积分         = total_point ÷ 1,000,000
   ```

   例：输入单价 `4.00 元/百万 Token`，本次输入 `1,000 Token`：

   ```text
   4.00 × 1000 = 4000 微积分 = 0.004 积分
   ```

5. **当前主聊天走 `mock` 模型，没有配置 `input-type-id / output-type-id`**，所以 `TokenCountingAdvisor` 虽然会统计 Token 数量并打日志，但不会调用扣费服务，不扣积分。
6. **输入侧有余额预检查，输出侧没有预检查**：
   - 输入扣费前要求 `当前积分 ≥ 输入单价 × (本次输入 Tokens + 2000)`，否则抛 `TokenInsufficientException`；
   - 输出扣费没有预检查，直接扣；
   - 输入扣费失败会阻止本次模型调用；输出扣费发生在流结束/取消时。
7. **对话扣费会写两张流水**：`ai_user_point_record`（积分余额变动）+ `ai_user_token_record`（Token 累计消耗变动），两者在同一个 `@Transactional` 方法里。
8. **充值到账不会写积分流水**：`AlipayCallbackService.rechargeCallback()` 只调用 `addTotalPointByUserId` 改余额，没有写 `ai_user_point_record`，所以充值与消耗的审计链是断开的。
9. **当前实现存在几个需要优先关注的问题**：
   - `calculateDeductPoint` 结果 `.longValue()` 截断，若 `price_per_million × tokens` 小于 1 微积分（或单价为 0），会得到 `0`，随后 `deductTotalPointByUserId` 断言 `deductPoint > 0` 直接抛异常；
   - 积分扣减不是原子 SQL：先查当前余额，再 `UPDATE total_point = 新值`；表里虽然有 `version` 字段，但实体/Mapper 都没用，高并发下会丢更新；
   - Token 余额初始化只建 `DEEPSEEK_INPUT / DEEPSEEK_OUTPUT` 两条，若切到 `spark-lite` 的 `11/12` 等未初始化的 typeId，扣费时会因 Token 记录不存在而失败；
   - `ai_recharge_goods.point` 的单位和 VO 的 `/1,000,000` 展示、回调的直接累加存在明显不一致（详见第九节）。

---

## 二、单位与名词

| 名词 | 代码/表 | 单位与含义 |
| --- | --- | --- |
| Token | `inputTokens` / `outputTokens` | 用 `DeepSeekTokenizer` 编码后的 token 数量 |
| Token 类型 | `ai_token_type` | 区分厂商、输入/输出方向、单价 |
| Token 单价 | `ai_token_type.price_per_million` | 元 / 百万 Token，`decimal(10,2)` |
| Token 消耗统计 | `ai_user_token_balance.total_consumed` | 累计消耗 Token 数，只增不减，不参与扣费判断 |
| 算力积分（DB） | `ai_user_point_balance.total_point` | `Long`，存的是微积分，`1 积分 = 1,000,000 微积分` |
| 算力积分（前端） | `AiUserPointBalanceVO.totalPoint` | 字符串，数据库值 ÷ 1,000,000 后的展示值 |
| 积分流水 | `ai_user_point_record` | 记录每次积分余额变动前后的值和变动数量 |

### 价格与微积分的换算关系

`ai_token_type.price_per_million` 注释写的是“每百万 Token 价格（元）”，例如 `4.00` 元/百万 Token。

若把 1 积分视为 1 元，则：

```text
每 Token 价格（元） = price_per_million ÷ 1,000,000
本次费用（元）       = price_per_million × tokens ÷ 1,000,000
本次微积分           = 本次费用 × 1,000,000 = price_per_million × tokens
```

所以代码里的 `pricePerMillion.multiply(consumeAmount)` 正好是“微积分数量”，再通过 VO 的 `÷ 1,000,000` 变回“积分”。

---

## 三、表结构与实际用途

### 3.1 `ai_token_type`：Token 类型和单价配置

建表位置：`src/main/resources/sql/AiService/ai_chat_schema.sql`

| 字段 | 含义 | 实际使用 |
| --- | --- | --- |
| `type_id` | 主键 | 模型档案 `llm.models.<id>.input-type-id / output-type-id` 引用的就是这个 ID |
| `vendor` | 厂商编码，如 `DEEPSEEK` | 配置展示/分类 |
| `token_side` | `1` 输入 / `2` 输出 | 语义区分，扣费时不再校验方向 |
| `type_code` | 类型唯一编码，如 `DEEPSEEK_INPUT` | 初始化用户 Token 统计记录时按它查默认两种类型 |
| `type_name` | 类型名称 | 展示 |
| `price_per_million` | 元/百万 Token | 扣费公式的唯一价格来源 |
| `status` | `1` 启用 / `0` 禁用 | **扣费代码没有检查 status**，禁用类型仍会按单价扣费 |

注意：

- 当前 `src/main/resources/sql/AiService/ai_chat_schema.sql` 只建表，没有 `INSERT ai_token_type` 初始化数据；
- 在 `sql_backup/初始化Sql.sql` 里能看到一份旧种子数据：`DEEPSEEK_INPUT` 4.00、`DEEPSEEK_OUTPUT` 16.00、`KIMI_INPUT` 8.00、`KIMI_OUTPUT` 32.00；但该目录不在 `spring.sql.init.schema-locations=classpath:sql/**/*.sql` 扫描范围内，实际库里有没有、单价是多少需要查真实数据库；
- 当前没有查到 `AiTokenType` 的管理 Controller，类型和单价只能直接改库或走 Service 内部调用。

### 3.2 `ai_user_token_balance`：用户 Token 累计消耗表

建表字段：

| 字段 | 含义 |
| --- | --- |
| `balance_id` | 主键 |
| `user_id` | 用户 ID |
| `type_id` | Token 类型 ID |
| `total_consumed` | 累计消耗 Token 数 |
| `create_time` / `update_time` | 时间 |

唯一键：`uk_user_type(user_id, type_id)`。

实际行为：

- 实体 `AiUserTokenBalance` 里还有一个 `totalBalance` 字段，注释写的是“剩余可用Token余额（扣减核心）”；
- 但建表 SQL 没有 `total_balance` 列，`AiUserTokenBalanceMapper.xml` 的 `resultMap` 和 `insert` 也没有它；
- 所以 `totalBalance` 永远为 `null`，**这张表实际上仅统计累计消耗，不能当 Token 钱包使用**；
- 扣费前的“余额检查”查的是 `ai_user_point_balance`，不是这张表。

### 3.3 `ai_user_token_record`：Token 累计消耗流水

建表字段：`record_id`（手动雪花 ID）、`user_id`、`type_id`、`change_type`、`change_amount`、`change_way`、`before_consumed`、`after_consumed`、`remark`、`create_time`。

实体中额外定义了 `beforeBalance` / `afterBalance`，但表没有这两列，Mapper XML 的 `insert` 也没有写入，实际永远为 `null`。

当前扣费写入的值：

| 字段 | 写入值 |
| --- | --- |
| `change_type` | `TokenChangeTypeEnum.CONSUME`（code=1） |
| `change_amount` | 本次 Token 数 |
| `change_way` | `USER_CHAT` 或 `AI_REPLY` |
| `before_consumed` | 扣费前查到的 `total_consumed` |
| `after_consumed` | `total_consumed + consumeAmount` |
| `remark` | `"用户主动聊天消耗Token"` / `"AI回复消耗Token"` |

`TokenChangeTypeEnum.BILLING`（code=2，“计费/重置”）没有查到调用方；`TokenChangeWayEnum` 中 `AI_CHAT / GIFT / RECHARGE / ACTIVITY` 也没有查到业务写入。

### 3.4 `ai_user_point_balance`：唯一可消费积分余额

建表字段：`id`、`user_id`（唯一）、`total_point`、`version`、`create_time`、`update_time`。

注意：

- SQL 里定义了 `version` 并注释“乐观锁版本号”，但实体 `AiUserPointBalance` 没有 `version` 字段；
- `AiUserPointBalanceMapper.xml` 的查询和更新 SQL 都没有碰 `version`；
- 实际没有乐观锁保护。

### 3.5 `ai_user_point_record`：积分余额变动流水

字段：`record_id`（手动雪花 ID）、`user_id`、`change_type`、`change_amount`、`change_way`、`before_point`、`after_point`、`remark`、`create_time`。

表注释写 `change_type`：`1-消耗扣减 2-充值增加 3-赠送增加`；但当前代码里：

- 只有 `AiTokenTransactionServiceImpl.consumeTokenInternal()` 写入流水，固定 `change_type = 1`，`change_way = USER_CHAT / AI_REPLY`；
- `change_type = 2/3` 没有任何写入方；
- 充值回调加积分时没有写本表；
- 只有“扣费”有积分流水，“充值/赠送/测试加积分”没有流水。

### 3.6 `ai_chat_schema.sql` 与代码的字段漂移

| 位置 | SQL | 代码实际 |
| --- | --- | --- |
| `ai_user_token_record.change_type` | 注释 `1-消耗扣减 2-充值增加 3-赠送增加` | `TokenChangeTypeEnum` 实际是 `1-CONSUME 消耗（累加）`、`2-BILLING 计费/重置（扣减）` |
| `ai_user_token_record` | 无 `before_balance/after_balance` | 实体有字段，但 Mapper 不写，读出为 null |
| `ai_user_token_balance` | 无 `total_balance` | 实体有字段，但 Mapper 不写，读出为 null |
| `ai_user_point_balance` | 有 `version` 列 | 实体、Mapper 均未使用 |
| `ai_token_type.status` | 有启用/禁用 | 扣费代码不检查 status |

---

## 四、用户注册时初始化了什么

入口：`UserEventListener.onUserRegisteredBeforeCommit()`，在注册主事务的 `BEFORE_COMMIT` 阶段执行，与 `user` 插入同事务：

```java
userProfileService.addUserProfile(userId, appType);
userAiRoleBindService.initUserRoleBind(userId);
aiConfigService.initConfig(userId);
aiTokenTransactionService.initUserTokenBalance(userId);
aiUserPointBalanceService.initAiUserPointBalance(userId);
```

> 2026-12-24 调整：原先放在 `AFTER_COMMIT` + `REQUIRES_NEW` 独立事务里，失败会被日志吞掉且主表已提交；现在改为同主事务，任一步失败整体回滚。

### 4.1 `initUserTokenBalance(userId)`

`AiTokenTransactionServiceImpl.initUserTokenBalance`：

1. 校验 `userId > 0`；
2. 调用 `aiTokenTypeService.getDefaultAiTokenTypeList()`；
3. 该函数固定查 `DEEPSEEK_INPUT` 和 `DEEPSEEK_OUTPUT` 两种类型，任一不存在直接 `Assert` 抛异常；
4. 为这两种类型各插一条 `ai_user_token_balance`，`total_consumed = 0`。

问题/限制：

- **只初始化 DeepSeek 的输入/输出两种类型**。如果模型档案配置的 typeId 是 `11/12`（当前 `spark-lite` 的配置）或其他自定义类型，用户没有对应的 `ai_user_token_balance` 行；真正扣费时 `consumeTokenInternal` 会断言“用户Token记录不存在，请先初始化”而失败；
- 没有幂等判断：重复调用会对同一 `user_id + type_id` 再次插入，触发唯一键冲突；
- 若 `DEEPSEEK_INPUT / DEEPSEEK_OUTPUT` 在实际库中不存在，注册主事务会失败并整体回滚（接口返回失败、`user` 不会残留）；默认类型现已写入 `ai_chat_schema.sql` 的幂等初始化 SQL。

### 4.2 `initAiUserPointBalance(userId)`

`AiUserPointBalanceServiceImpl.initAiUserPointBalance`：

- 插入一条 `ai_user_point_balance`，`total_point = 0`；
- **注册不赠送积分**。新用户初始积分为 0，如果主模型切换到需要计费的真实模型，首次对话的输入预检查就会因积分不足失败。

---

## 五、一次对话的 Token 与积分扣费全流程

当前网页聊天主链路：

```text
FluxChatServiceImpl.executeChatStreamWithContext()
  ├─ buildChatInformationDTO()
  │    ├─ mainLlmClient.getAiModelClient()
  │    ├─ dto.inputTypeId  = 当前 MAIN_CHAT 档案的 inputTypeId
  │    └─ dto.outputTypeId = 当前 MAIN_CHAT 档案的 outputTypeId
  │
  └─ mainLlmClient.getClient().prompt()...advisors(...).stream()
       └─ Advisor 链（order 升序）
            TokenCountingAdvisor (order=40)
              ├─ before()：统计输入 Token → 输入扣费
              └─ adviseStream()：doOnTerminate / doOnCancel → 统计输出 Token → 输出扣费
```

注意：当前 `MAIN_CHAT` 指向 `mock`，而 `mock` 档案没有配置 `input-type-id / output-type-id`，所以传给 DTO 的两个 typeId 都是 `null`，下面的扣费分支不会执行；但 Token 数量统计和日志仍会发生（前提是 `fullPromptText` / `aiReplyContent` 有内容）。

### 5.1 输入侧：`TokenCountingAdvisor.before()`

代码逻辑：

1. 从 `ChatClientRequest.context()` 取 `ChatInformationDTO`；
2. 取 `fullPromptText`（由前面的 `PromptTemplateRenderAdvisor` 等在拼接完 system + 历史 + 当前用户输入后写入）；
3. 非空则 `DeepSeekTokenizer.countTokens(fullPromptText)`，写入 `chatInfoDTO.inputTokens`；
4. 取 `userId`、`inputTypeId`；
5. 只有 `userId != null && inputTypeId != null && inputTokens > 0` 才调用：

   ```java
   tokenTransactionService.consumeTokenByUserChat(userId, inputTypeId, (long) inputTokens);
   ```

6. 返回的 boolean 只用于日志，不阻断后续流程。

`consumeTokenByUserChat()` 内部：

1. `checkUserPointBalance(userId, typeId, consumeAmount)`：
   - 查 `ai_user_point_balance`，不存在直接断言失败；
   - 计算 `totalConsumeToken = consumeAmount + MAX_TOKEN_OUTPUT(2000)`；
   - 计算 `needDeductPoint = calculateDeductPoint(typeId, totalConsumeToken)`；
   - 若 `当前积分 < needDeductPoint`，抛 `TokenInsufficientException`。
2. 调用公共 `consumeTokenInternal(..., TokenChangeWayEnum.USER_CHAT, "用户主动聊天消耗Token")`。

### 5.2 输出侧：`TokenCountingAdvisor.adviseStream()`

代码逻辑：

```java
return chain.nextStream(processedRequest)
        .doOnTerminate(() -> handleStreamTokenStats(processedRequest, "流终止"))
        .doOnCancel(() -> handleStreamTokenStats(processedRequest, "流取消"));
```

`handleStreamTokenStats()`：

1. 取 `chatInfoDTO.aiReplyContent`（`MySmartSplitterAdvisor` 在切分时更新的模型原始全文）；
2. 非空则 `DeepSeekTokenizer.countTokens(aiReplyContent)`，写入 `outputTokens`；
3. 取 `userId`、`outputTypeId`；
4. 只有 `userId != null && outputTypeId != null && outputTokens > 0` 才调用：

   ```java
   tokenTransactionService.consumeTokenByAiReply(userId, outputTypeId, (long) outputTokens);
   ```

输出侧特点：

- 没有像输入侧那样做 `checkUserPointBalance` 预检查；
- 扣费时机在流终止（正常完成或异常终止）或客户端取消时；
- `doOnTerminate` 和 `doOnCancel` 都可能触发 `handleStreamTokenStats`，正常完成时通常只走终止；取消场景是否同时触发两个回调需结合 Reactor 行为确认，存在重复结算风险点，建议后续用单元测试/日志核对；
- 非流式 `TokenCountingAdvisor.after()` 也有相同扣费逻辑，从 `response.chatResponse().getResult().getOutput().getText()` 统计输出并调用 `consumeTokenByAiReply`。

### 5.3 公共扣费逻辑 `consumeTokenInternal()`

参数：

- `userId`：用户 ID；
- `typeId`：输入或输出 Token 类型 ID；
- `consumeAmount`：本次 Token 数量（必须 > 0）；
- `changeWay`：`USER_CHAT` 或 `AI_REPLY`；
- `remark`：中文备注。

执行顺序：

1. 断言 `userId / typeId / consumeAmount > 0 / changeWay` 非空合法；
2. 查询 `ai_user_token_balance(userId, typeId)`，不存在抛异常；
3. 取 `totalConsumed`；
4. `deductPoint = calculateDeductPoint(typeId, consumeAmount)`；
5. 查扣减前积分 `beforePoint = aiUserPointBalanceService.getAiUserPointBalance(userId).getTotalPoint()`；
6. `calculateAndDeductPoint(userId, typeId, consumeAmount)`：
   - 再次计算 `deductPoint`；
   - 调 `deductTotalPointByUserId(userId, deductPoint)`；
7. 查扣减后积分 `afterPoint`；
8. 插入 `ai_user_point_record`：
   - `recordId = SnowflakeGenerator.generateId()`
   - `changeType = 1`（固定消耗）
   - `changeAmount = deductPoint`
   - `changeWay = changeWay.name()`
   - `beforePoint / afterPoint`
   - `remark`
9. `tokenBalanceService.incrConsume(userId, typeId, consumeAmount)`：
   - SQL：`UPDATE ai_user_token_balance SET total_consumed = total_consumed + #{consumeAmount} WHERE user_id = ? AND type_id = ?`；
10. 插入 `ai_user_token_record`：
    - `recordId = 雪花 ID`
    - `changeType = CONSUME`
    - `changeAmount = consumeAmount`
    - `changeWay = changeWay`
    - `beforeConsumed = totalConsumed`
    - `afterConsumed = totalConsumed + consumeAmount`
    - `remark`

整个过程在 `@Transactional(rollbackFor = Exception.class)` 中；若积分扣减失败、流水插入失败等，会回滚。

### 5.4 `calculateDeductPoint()` 精确行为

```java
private Long calculateDeductPoint(Long typeId, Long consumeAmount) {
    AiTokenType aiTokenType = aiTokenTypeService.getAiTokenTypeById(typeId);
    Assert.notNull(aiTokenType, "Token类型配置不存在");
    BigDecimal pricePerMillion = aiTokenType.getPricePerMillion();
    Assert.notNull(pricePerMillion, "Token单价不能为空");
    return pricePerMillion.multiply(new BigDecimal(consumeAmount)).longValue();
}
```

行为：

- 查不到 `ai_token_type` 记录 → 断言失败；
- 单价为 null → 断言失败；
- `pricePerMillion × consumeAmount` 得到 `BigDecimal`，`.longValue()` 直接截断小数部分（向零取整），不做四舍五入；
- 例：
  - 单价 `4.00`，tokens `1000` → `4000` 微积分 → 展示 `0.004` 积分；
  - 单价 `16.00`，tokens `500` → `8000` 微积分 → 展示 `0.008` 积分；
  - 单价 `0.50`，tokens `1` → `0.5` → 截断成 `0` 微积分；
  - 单价 `0.00` → 无论多少 tokens 都是 `0`。

### 5.5 积分预检查公式

输入侧 `checkUserPointBalance`：

```text
预估 Token 数 = 本次输入 Token 数 + 2000（MAX_TOKEN_OUTPUT）
预估微积分   = price_per_million × (本次输入 Token 数 + 2000)
若 当前 total_point < 预估微积分 → 抛 TokenInsufficientException
```

例：输入单价 `4.00`，本次输入 `1000 Token`：

```text
预估微积分 = 4 × (1000 + 2000) = 12000 微积分 = 0.012 积分
当前积分 < 0.012 积分 → 抛 TokenInsufficientException
```

注意：

- 这个预检查只针对输入侧，且用的是输入 typeId 的单价；
- 输出侧没有预检查；如果一次回复很长，输入扣完后再扣输出时可能因余额不足而抛异常；
- 预检查只是 `SELECT` 后比较，和真正扣减之间没有锁，高并发下仍可能同时通过预检查。

---

## 六、以当前配置为例的实际结果

当前 `application.properties`：

```properties
llm.purposes.main=mock
llm.models.mock.type=mock
llm.models.mock.model=mock-ai
llm.models.mock.reply-file=...
# 没有 input-type-id / output-type-id
```

当前 `MAIN_CHAT` 档案没有 typeId，因此：

| 环节 | 当前行为 |
| --- | --- |
| 输入 Token 统计 | `fullPromptText` 非空时仍调用 `DeepSeekTokenizer` 计算，并 `log.info("输入Token数：{}")` |
| 输入扣费 | `inputTypeId == null`，不调用 `consumeTokenByUserChat` |
| 输出 Token 统计 | `aiReplyContent` 非空时仍计算并打日志 |
| 输出扣费 | `outputTypeId == null`，不调用 `consumeTokenByAiReply` |
| 积分余额 | 不变化 |
| Token 累计消耗 | 不变化 |
| 积分/Token 流水 | 不新增 |

如果后续把 `llm.purposes.main` 切回 `deepseek-web`（`input-type-id=1 / output-type-id=2`）：

1. `buildChatInformationDTO` 会拿到 `1 / 2`；
2. `TokenCountingAdvisor` 会按 `ai_token_type` 中 `type_id=1/2` 的单价扣积分并写流水；
3. 前提：
   - 用户已初始化 `DEEPSEEK_INPUT / DEEPSEEK_OUTPUT` 两条 `ai_user_token_balance` 记录（注册初始化会创建）；
   - 用户积分余额足够支付输入预检查；
   - `ai_token_type` 存在 `1/2` 记录且单价不是 0；
4. 新用户初始积分为 0，若没有后台加积分/充值，会直接被输入预检查拦住。

---

## 七、Token 统计入口与文本口径

- Tokenizer：`DeepSeekTokenizer`，从 `deepseek.tokenizer.path` 加载 HuggingFaceTokenizer，`maxLength=131072`、`truncation=false`；`countTokens(text)` 返回 `encoding.getIds().length`（包含特殊 token）。
- 输入侧统计文本：`chatInfoDTO.fullPromptText`，由提示词渲染顾问在完整 prompt 组装完后写入（system + 历史上下文/摘要 + 当前用户消息）。
- 输出侧统计文本：`chatInfoDTO.aiReplyContent`，由 `MySmartSplitterAdvisor` 按原始回复全文更新（模型原始输出，不是切句后的 JSON）。
- 统计结果会写回 `ChatInformationDTO.inputTokens / outputTokens`，并会被 `ChatStreamMetaDTO` 拷贝，首帧可能带到前端；是否展示由前端决定。
- Tokenizer 是本地 DeepSeek tokenizer，对非 DeepSeek 模型（如讯飞星火）仍按同一 tokenizer 计数，数值只是近似，不是厂商返回的真实 usage。

---

## 八、当前已知问题与改进切入点（仅分析，未改代码）

### 8.1 金额/单位与边界

1. **微积分截断为 0 会触发扣费异常**。
   - `calculateDeductPoint` 用 `.longValue()` 截断；
   - 若 `price_per_million × tokens < 1`（例如低单价 + 少量 Token，或单价 `0.00`），结果为 `0`；
   - 随后 `deductTotalPointByUserId(userId, 0)` 中 `Assert.isTrue(deductPoint > 0)` 抛 `IllegalArgumentException("扣减的积分数量必须大于0")`；
   - 这会导致 `consumeTokenInternal` 事务失败，输入侧可能直接阻断模型调用，输出侧可能在流结束时抛异常；
   - 改进方向：明确最小计费单位/向上取整策略，或明确单价为 0 的免费类型跳过扣减；同时保证 `deductPoint <= 0` 时不调用扣减方法。

2. **“1 积分 = 1 元”仅由 VO 除法隐含表达，代码里没有常量/注释约束**。
   - `AiUserPointBalanceVO` 注释写“1积分=1000000微积分”，但实体、Service、SQL 注释都没有统一声明；
   - 如果以后产品调整积分兑换比例，需要同时改扣费公式、VO 换算、充值商品 point 单位，当前分散在多个类中，容易漏改。

3. **Token type 的 `status` 未参与扣费**。
   - 禁用的 `ai_token_type` 仍可按单价扣费；
   - 改进方向：扣费前校验 `status == 1`，或明确“禁用只影响前端展示”的语义。

### 8.2 并发与一致性

4. **积分扣减/增加不是原子操作**。
   - `deductTotalPointByUserId`：先 `selectByUserId` 取当前余额，在 Java 里减法，再 `UPDATE SET total_point = 新值 WHERE user_id = ?`；
   - `addTotalPointByUserId` 同理：先查后加，再写绝对值；
   - 表里的 `version` 乐观锁列没有使用；
   - 同一用户同时有流式输出扣费、充值回调加积分、测试加积分时，后写会覆盖先写，造成丢更新；
   - 改进方向：改为原子 SQL（如 `UPDATE ... SET total_point = total_point - ? WHERE user_id = ? AND total_point >= ?` 并检查影响行数），或真正启用 `version` 乐观锁。

5. **预检查与扣减分离**。
   - 输入预检查只做一次查询比较，之后扣减时又重新查一次；
   - 并发请求可能都通过预检查，导致余额被扣到不足或扣减失败；
   - 改进方向：把余额校验和扣减合并到同一条带条件的原子更新中。

6. **取消/异常终止时输出扣费可能重复或不确定**。
   - `TokenCountingAdvisor` 同时在 `doOnTerminate` 和 `doOnCancel` 里调用 `handleStreamTokenStats`；
   - 没有“已结算”标记；Reactor 取消操作在某些链路下可能触发多个终止信号，存在重复写输出流水/重复扣费的风险点，需要实际测试确认；
   - 改进方向：在 `ChatInformationDTO` 增加“输出已结算”原子标记，或只保留一个终止回调入口。

7. **Token 累计消耗的 `before_consumed` 可能不准**。
   - `consumeTokenInternal` 先查 `totalConsumed`，再调用 `incrConsume` 原子累加，最后流水写 `beforeConsumed + consumeAmount`；
   - 若同一用户同一 typeId 并发扣费，两个请求可能读到相同 `beforeConsumed`，累计值本身不会丢（SQL 是 `total_consumed + ?`），但流水的 before/after 会有并发交错、不严格连续；
   - 改进方向：用 `UPDATE ... RETURNING`（MySQL 不支持）或先更新再查、或用行锁串行化同一用户扣费。

### 8.3 初始化与计费覆盖范围

8. **只初始化 DeepSeek 两种 Token 类型的余额记录**。
   - 当前 `spark-lite` 配置 `input-type-id=11 / output-type-id=12`；若把它设为 `main`，由于新用户没有 `11/12` 的 `ai_user_token_balance` 记录，扣费会断言失败；
   - 注册初始化失败还会导致同一 `REQUIRES_NEW` 事务里的用户资料/角色/配置初始化一起回滚；
   - 改进方向：按 `ai_token_type` 全量启用类型初始化，或扣费时自动补建缺失记录（但需明确业务规则）。

9. **新用户初始积分为 0，没有赠送**。
   - 切到真实模型后新用户无法直接对话；
   - 当前只有 `AiUserPointController.addUserTotalPoint()` 测试接口能加积分，而且写死 `userId=1`、`addPoint=100L`（100 微积分 = 0.0001 积分），且不写流水；
   - 改进方向：确定新用户赠送积分/初始额度策略，并走正式积分流水。

10. **`AiUserPointController.addUserTotalPoint` 是安全隐患/测试残留**。
    - 任意登录用户调用都会给 `userId=1` 增加 100 微积分（不是当前用户）；
    - 没有写 `ai_user_point_record`；
    - Swagger 还写“硬编码用户 ID 和增加积分数值”；
    - 改进方向：删除该测试接口或改成管理员接口/开发环境 Profile 限定。

11. **充值到账不写积分流水**。
    - `AlipayCallbackService.rechargeCallback()` 只改余额；
    - `ai_user_point_record` 的 `change_type=2（充值增加）` 从未使用；
    - 导致余额对账只能看 `ai_user_point_balance` 当前值，无法从流水追溯充值；
    - 改进方向：充值成功时在同一事务写一条 `change_type=2 / change_way=RECHARGE / change_amount=到账积分 / before_point / after_point` 的积分流水（具体字段和单位见支付文档）。

12. **充值与扣费的 `goods.point` 单位不一致**。
    - `AiRechargeGoodsVO` / `AiRechargeOrderDetailVO` 把数据库 `point` 当微积分，除以 `1,000,000` 展示；
    - `AlipayCallbackService` 直接把 `goods.getPoint()` 原样加到 `total_point`；
    - 仓库备份初始化脚本 `sql_backup/初始化Sql.sql` 里 5 元档位 `point = 5`；
    - 按这套种子数据：VO 显示 `5 ÷ 1,000,000 = 0.000005 积分`，充值也只会到账 5 微积分 = 0.000005 积分，与“5 元到账 5 积分”的商品语义不一致；
    - 实际数据库里的 `point` 单位需要核对：如果本意是 5 积分，数据库应存 `5,000,000` 微积分，或者回调写入时 `× 1,000,000`，二者必须统一。

### 8.4 可观测性与管理

13. **没有 Token 类型/余额调整的管理接口**（当前只查到查询接口和测试加积分接口）。
    - 调整单价、启用/禁用类型、给用户充值/赠送积分都只能直接操作数据库或通过未完成的服务方法；
    - 改进方向：补管理端接口，并强制走流水。

14. **Token 余额接口返回的 `totalBalance` 恒为 null**。
    - `GET /ai/token-balance/my/list` 返回 `List<AiUserTokenBalance>`；
    - 前端若展示“剩余可用 Token”，拿到的是 `null`；实际只有 `totalConsumed` 统计；
    - 改进方向：清理实体字段/接口语义，或新增真正可用的 Token 钱包模型（如果产品上确实需要按 Token 计量余额，而不是只用积分）。

15. **缺少对账/汇总接口**。
    - 当前只能通过 `ai_user_point_record`、`ai_user_token_record`、`ai_user_point_balance` 直接查库；
    - 充值无积分流水、测试加积分无流水，使得“余额 = 期初 + 充值 + 赠送 - 消耗”的等式无法完整对账。

---

## 九、排查速查

- **为什么聊了很久积分不变？**
  - 看 `llm.purposes.main` 是否指向 `mock`；
  - 看该档案有没有配置 `input-type-id / output-type-id`；
  - 没有 typeId 时 `TokenCountingAdvisor` 只统计日志，不扣费。
- **切到真实模型后报“积分余额不足”？**
  - 查 `ai_user_point_balance.total_point`（微积分）；
  - 新用户初始为 0；
  - 输入预检查要求 `total_point >= price_per_million × (inputTokens + 2000)`。
- **报“用户Token记录不存在，请先初始化”？**
  - 查 `ai_user_token_balance` 是否有该用户 + 该 `typeId` 的记录；
  - 初始化只建了 `DEEPSEEK_INPUT / DEEPSEEK_OUTPUT`，其他 typeId 不会自动有记录。
- **报“扣减的积分数量必须大于0”？**
  - 查该 `typeId` 的 `price_per_million` 是否为 0；
  - 或本次 `tokens` 太小，乘积不足 1 微积分被 `.longValue()` 截成 0。
- **积分扣了但流水对不上？**
  - 看 `ai_user_token_record` 是否每次扣费都有；
  - 看 `ai_user_point_record` 只记录了消耗，充值/测试加积分没有流水；
  - 并发场景看余额是否被覆盖（当前是非原子更新）。
- **`/ai/token-balance/my/list` 里 totalBalance 为什么是 null？**
  - 表和 Mapper 没有这一列，当前只有 `total_consumed` 统计。