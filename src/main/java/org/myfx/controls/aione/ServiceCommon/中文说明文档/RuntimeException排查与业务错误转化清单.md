# RuntimeException 排查与业务错误转化清单

> **2026-12-23 更新：A 类 19 处已全部改为 `BusinessException`，剩余裸 `RuntimeException` 43 处（B 类 6 + C 类 37）。**
> `BusinessException` 定义在 `ServiceCommon.exception`，`GlobalExceptionHandler` 已增加对应处理，按 code 返回 HTTP 状态码和统一响应体。

排查范围：`src/main/java/org/myfx/controls/aione` 下全部 Java 源码（排除注释行）。

## 一、总数

按“包含 `RuntimeException` 的代码行”统计，共 **85 行**：

| 类型 | 数量 | 说明 |
|---|---:|---|
| 自定义异常类声明 `extends RuntimeException` | 19 | 已经是专用异常类，不算裸 `RuntimeException` |
| `catch / instanceof / 重抛变量` | 4 | 异常处理代码，不是新造错误 |
| 直接 `new RuntimeException(...)` | 62 | 本次要排查的对象 |

62 处直接抛出的 `RuntimeException` 按模块分布：

| 模块 | 数量 |
|---|---:|
| AiService | 34 |
| ServiceCommon | 12 |
| UserService | 9 |
| SimulatorGameService | 6 |
| ConnectService | 1 |
| **合计** | **62** |

## 二、结论：有多少能转成业务错误

| 分类 | 数量 | 占比 | 含义 |
|---|---:|---:|---|
| A. 明确可转业务错误 | **19** | 30.6% | 文案本身就是给用户看的业务提示，前端应收到 400/401/403/404/409 等明确错误 |
| B. 看场景可转 / 更适合改幂等或参数处理 | **6** | 9.7% | 大多是内部工具、幂等初始化或底层失败，先确认调用场景再决定 |
| C. 不建议转业务错误 | **37** | 59.7% | 第三方/IO/序列化/配置/内部数据异常/Mock，保留 500 或启动期/开发期错误更合适 |
| **合计** | **62** | 100% | 可考虑转化的一共 **25 处**（A + B） |

一句话版本：**真正适合改成业务错误的有 19 处，另外 6 处看调用场景；剩下 37 处应该保留为技术错误，不然会把服务器/配置问题伪装成用户操作失败。**

## 三、A 类：明确可转业务错误（19 处，已改造）

以下 19 处已全部从 `RuntimeException` 改为 `BusinessException(code, message)`；`SyncChatServiceImpl` 和 `FluxChatServiceImpl` 的兜底包装也已放行 `BusinessException`，避免把业务错误重新包成 500。

| 位置 | 原本文案 | 建议归类 |
|---|---|---|
| `AiService/entity/AIChatRequest.java:124` | 系统提示词不能为空！ | 参数错误 400 |
| `AiService/service/base/ai_chat_db/impl/AiChatMessageServiceImpl.java:347` | 消息删除失败（消息不存在或无操作权限） | 业务错误 404/403 |
| `AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java:381` | 会话不存在或无操作权限 | 业务错误 404/403 |
| `AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java:392` | 会话置顶失败，请重试 | 业务操作失败 409/可重试 |
| `AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java:413` | 会话不存在或无操作权限 | 业务错误 404/403 |
| `AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java:423` | 会话取消置顶失败，请重试 | 业务操作失败 409/可重试 |
| `AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java:578` | 会话不存在或无操作权限 | 业务错误 404/403 |
| `AiService/service/base/ai_chat_db/order/AlipayCallbackService.java:34` | 订单不存在，订单ID：... | 业务/数据错误 404 |
| `AiService/service/base/ai_chat_db/order/AlipayCallbackService.java:52` | 商品不存在，商品ID：... | 业务/数据错误 404 |
| `AiService/service/base/ai_chat_db/order/impl/AiRechargeOrderServiceImpl.java:44` | 存在未支付的充值订单，请先取消后再创建新订单 | 业务冲突 409 |
| `AiService/service/base/my_memory_db/impl/BaseHobbyServiceImpl.java:35` | 运行时错误：爱好【...】已存在，禁止重复新增 | 重复操作 409 |
| `AiService/service/upper/impl/UpperChatPreCheckServiceImpl.java:33` | 会话UUID不能为空（必须为标准UUID v4格式） | 参数错误 400 |
| `UserService/aspect/EmailCodeValidateAspect.java:59` | 测试阶段仅支持验证码：111111 | 验证码错误 400（正式版为“验证码错误或已过期”） |
| `UserService/aspect/EmailCodeValidateAspect.java:117` | 邮箱不能为空 | 参数错误 400 |
| `UserService/aspect/EmailCodeValidateAspect.java:120` | 验证码不能为空 | 参数错误 400 |
| `UserService/service/impl/UserServiceImpl.java:414` | 当前登录用户不存在 | 登录态/用户不存在 401 或 404 |
| `UserService/service/impl/UserServiceImpl.java:429` | 邮箱更新失败，用户不存在或未修改 | 业务错误 404/409 |
| `UserService/service/impl/UserServiceImpl.java:444` | 认证未通过，无法提升为超级管理员 | 权限/认证失败 403 |
| `UserService/controller/VerificationCodeController.java:130` | 测试阶段仅支持验证码：111111 | 验证码错误 400（正式版为“验证码错误或已过期”） |

这些位置有一个共同点：**异常文案已经是面向用户的业务提示**，但抛的是裸 `RuntimeException`，会落到全局兜底变成 `code=500“系统繁忙，请稍后再试”`，前端拿不到真正原因。

## 四、B 类：看调用场景决定（6 处）

| 位置 | 原本文案 | 说明 |
|---|---|---|
| `AiService/service/base/ai_chat_db/order/impl/AiRechargeOrderServiceImpl.java:73` | 创建订单失败，请重试 | 实际是数据库 `insert` 返回 0，偏技术失败；可保留 500 通用提示，也可转“订单创建失败”业务错误让用户重试 |
| `AiService/service/upper/impl/UpperChatPreCheckServiceImpl.java:64` | 用户[...]尝试通过UUID[...]激活会话...失败 | 文案带了 userId、UUID、sessionId，不适合直接展示；可转成“会话激活失败，请重试”业务错误，详细内容只写日志 |
| `AiService/service/base/my_memory_db/impl/UserInfoServiceImpl.java:31` | 用户ID[...]已存在，无需重复初始化 | 内部初始化/事件幂等场景；更建议直接 return 不再抛异常，而不是把“重复初始化”当业务错误给用户看 |
| `ServiceCommon/service/base/FileDeleteServiceImpl.java:19` | 文件删除失败：文件路径不能为空 | 参数错误；但该服务目前基本没有业务入口调用，等接入文件业务时再统一处理 |
| `ServiceCommon/service/base/FileDeleteServiceImpl.java:28` | 文件删除失败：文件不存在 | 若对外可转 404，或按幂等删除处理；目前同样未接入业务入口 |
| `ServiceCommon/service/base/FileDeleteServiceImpl.java:34` | 文件删除失败：该路径不是有效文件 | 参数/校验错误；目前同样未接入业务入口 |

## 五、C 类：不建议转业务错误（37 处）

### 1. AiService（19 处）

| 位置 | 原因 |
|---|---|
| `llm/channel/MockChatModel.java:71,94,100` | Mock 测试模型故意抛出的假错误，保留 |
| `service/RagVectorService.java:51,132,169` | 向量插入/检索失败，依赖向量库或模型，属于技术/第三方错误 |
| `service/base/ai_chat_db/order/impl/AiRechargeOrderServiceImpl.java:127` | 同一用户存在多条未支付订单，属于数据异常；文案本身也写了“系统异常，请联系管理员” |
| `service/base/ai_chat_db/token/upper/impl/AiTokenTransactionServiceImpl.java:84` | 未查到默认 AI Token 类型，属于初始化配置/种子数据缺失 |
| `service/base/my_memory_db/impl/UserInfoServiceImpl.java:44` | 用户信息插入失败，数据库写入问题 |
| `service/facade/impl/SyncChatServiceImpl.java:172,201,206` | AI 同步调用/流式调用失败及初始化失败包装 |
| `service/facade/impl/FluxChatServiceImpl.java:364,371,441,455` | AI 流式调用/初始化失败包装，底层异常转成 `RuntimeException(ex)` |
| `utils/AiMarkdownStreamCleaner.java:932` | 资源文件未找到，属于打包/资源缺失 |
| `utils/PromptTemplateReader.java:36,48` | Prompt 模板文件不存在/读取失败，属于资源或部署问题 |

### 2. ServiceCommon（9 处）

| 位置 | 原因 |
|---|---|
| `aspect/AdminAuditAspect.java:108,139,146` | 审计切面的开发期误用/出参校验，属于程序员错误，应该让开发阶段暴露 |
| `aspect/RequestContextAspect.java:81` | 非 `RuntimeException` 的 `Throwable` 统一包装，属于基础设施兜底 |
| `service/base/FileDeleteServiceImpl.java:41,49` | 文件删除失败/IO 异常包装；第 49 行还会把上面自己抛的 `RuntimeException` 再包一层，属于技术错误 |
| `service/upper/ImageDeleteServiceImpl.java:57` | 图片删除失败包装，IO/文件系统问题 |
| `service/upper/ImageUploadServiceImpl.java:73,132` | 上传失败 IO 包装；文件大小配置解析失败属于配置问题 |

### 3. UserService（2 处）

| 位置 | 原因 |
|---|---|
| `aspect/EmailCodeValidateAspect.java:92` | 反射获取邮箱失败，属于内部实现错误 |
| `service/EmailService.java:38` | 邮件发送失败，依赖外部邮箱服务，属于第三方/基础设施错误（前端可提示“发送失败，请稍后重试”，但不应当作业务规则错误） |

### 4. SimulatorGameService（6 处）

| 位置 | 原因 |
|---|---|
| `engine/util/Json.java:23,28,34,39,46,55` | JSON 序列化/反序列化/文件读写失败包装，技术错误 |

### 5. ConnectService（1 处）

| 位置 | 原因 |
|---|---|
| `dto/WebSocketMessage.java:69` | WebSocket 消息构建失败，技术错误 |

## 六、19 个自定义异常类（已继承 RuntimeException）

这些不是裸 `RuntimeException`，不用转：

- AiService（2）：`TokenInsufficientException`、`LlmChannelException`
- ServiceCommon（5）：`AuthException`、`FileSizeExceededException`、`ForbiddenException`、`IpRateLimitException`、`ServiceOnlyAccessException`
- UserService（12）：`AuthException`、`IllegalParamException`、`InvalidImageFormatException`、`LoginException`、`NullParamException`、`OldNewEmailSameException`、`OldNewPasswordSameException`、`RegisterException`、`UserAlreadyExistsException`、`UserHasNoAvatarException`、`UserNotFoundException`、`VipException`

另外注意：`ServiceCommon` 和 `UserService` 各有一个 `AuthException`，目前是两套同名类，后续可以统一收口，避免全局异常处理器同时 import 两边造成混淆。

## 七、建议的改造顺序

1. **先改 A 类 19 处**，优先 `UserService` 的 7 处和 `AiService` 的会话/消息/订单 12 处；这些会直接影响前端提示。
2. **顺手清理 B 类 6 处**：`UpperChatPreCheckServiceImpl:64` 换成不带内部 ID 的通用提示；`UserInfoServiceImpl:31` 改成幂等返回；`FileDeleteServiceImpl` 三个参数/不存在错误等文件业务接入时再统一。
3. **C 类 37 处保持现状**，特别是 AI 调用、向量检索、JSON、邮件发送、Prompt 资源和审计切面；这些转成业务错误反而会掩盖真正的服务端故障。
4. 改造时同步处理 `GlobalExceptionHandler` 的分工：ServiceCommon 管通用错误，各业务模块自己的异常最好由模块自己的 advice 处理，避免 `Exception.class` 兜底把业务异常抢走。

> 说明：A 类 19 处已改造；B/C 类尚未改动。