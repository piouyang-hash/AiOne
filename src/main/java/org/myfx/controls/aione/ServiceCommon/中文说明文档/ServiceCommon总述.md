# ServiceCommon 总述

> 适用范围：`src/main/java/org/myfx/controls/aione/ServiceCommon`。
> 这份文档只讲**这个模块里有什么、请求进来后按什么顺序经过哪些公共组件**，具体每个切面的细节看同目录的 `切面说明.md`。
>
> 更新时间：2026-12-23
> 说明：按当前单体项目源码整理，会区分“现在实际在用的”和“微服务时代留下、现在没接上的”。

---

## 一、一句话定位

`ServiceCommon` 是从原来微服务架构里抽出来的**公共基础模块**。拆成单体以后，它仍然被 `UserService`、`AiService` 等业务模块共用。

它不负责具体业务（不管用户资料、不管 AI 聊天内容），主要负责这些事情：

- **请求上下文**：这次请求的 IP、请求头、方法名、当前登录用户是谁。
- **鉴权与权限**：校验 JWT、校验角色、校验“是不是指定服务在调用”。
- **限流**：按 IP、按 userId 做滑动窗口限流。
- **统一异常处理**：把各种异常转成统一的 `AppResponse` 返回给前端。
- **接口耗时日志、管理员审计**。
- **通用工具和基础配置**：JWT 工具、黑名单、Redis、雪花 ID、文件上传/删除、文件存储路径映射、用户注册/注销事件。

可以把它理解成：**所有业务接口都要穿的一套公共外套**。

---

## 二、一个请求从进来到返回，会经过什么

当前项目里，Controller 上的公共逻辑分成两类：

1. **MVC 拦截器（Interceptor）**：在进入 Controller 方法之前执行。
2. **Spring AOP 切面（Aspect）**：包在 Controller 方法外层，按 `@Order` 从外到内执行。

实际顺序大致是这样：

```text
HTTP 请求
  │
  ├─ RateLimitInterceptor.preHandle        【拦截器】处理 @RateLimit，按 IP 限流
  │     没贴 @RateLimit 直接跳过；超限直接返回 429
  │
  ▼
进入 Controller 的 AOP 代理链（Order 越小越外层）
  │
  ├─ ApiTimeRecordAspect      Order=0     接口耗时计时开始
  ├─ RequestContextAspect     Order=10    绑定请求上下文：IP / 请求头 / 方法名
  ├─ JwtCheckAspect           Order=30    处理 @CheckJwt，绑定 UserContext
  ├─ UserIdRateLimitAspect    Order=40    处理 @UserIdRateLimit，按 userId（或 IP）限流
  ├─ ServiceAuthAspect        Order=50    处理 @ServiceAuth，检查 x-service-name
  ├─ RoleAuthAspect           Order=60    处理 @RequireRole，检查角色枚举
  ├─ AdminAuditAspect         Order=100   处理 @Audit，记录管理员审计日志
  │
  ▼
真正的 Controller 方法 → Service → Mapper
  │
  ▲ 方法返回后，切面按相反顺序退出（AdminAudit → ... → ApiTimeRecord 记耗时）
  │
  └─ 如果中途抛异常，最终由 GlobalExceptionHandler 统一转成 AppResponse
```

有两点容易混：

- `@RateLimit` **不是切面**，它由 `RateLimitInterceptor` 拦截器处理，所以它执行得比所有切面都早，拿不到 `UserContext`，只能按 IP 限流。
- 没有贴对应注解的方法，不会进对应的切面。`RequestContextAspect` 是例外，它匹配三个业务模块的所有 public Controller 方法，会一直生效。

---

## 三、包地图

| 目录 | 里面有什么 | 当前状态 |
|---|---|---|
| `annotation/` | `@CheckJwt`、`@RateLimit`、`@UserIdRateLimit`、`@RequireRole`、`@ServiceAuth`、`@Audit`、`@ApiTimeRecord`，以及几个 CORS 注解 | 除 `@Audit` 目前没人用外，其余都有实际使用 |
| `aspect/` | 7 个切面：耗时统计、请求上下文、JWT、用户限流、服务鉴权、角色鉴权、管理员审计 | 均注册为 Spring Bean，是否执行看切入点是否命中 |
| `interceptor/` | `RateLimitInterceptor` | 已注册到 `WebConfig`，拦截 `/**` |
| `context/` | `RequestContext`、`UserContext`、`JwtExpireTimeContext` | 使用 Java 21+ 的 `ScopedValue`，替代 `ThreadLocal` |
| `exception/` | `GlobalExceptionHandler` + 一些自定义异常（`AuthException`、`ForbiddenException`、`ServiceOnlyAccessException`、`FileSizeExceededException`、`IpRateLimitException`） | 全局异常处理生效；个别自定义异常还没配专门 handler |
| `utils/` | `JwtTokenUtil`、`JwtTokenBlacklistService`、`RedisRateLimiter`、`SnowflakeGenerator`、`HashCalculatorUtil`、`FileMagicNumberUtil`、`FileStorageUtil`、`FileDeleteUtil`、`PathConvertUtil` | 部分在用，文件删除那套只接了一半 |
| `config/` | `WebConfig`、`WebMvcResourceConfig`、`JwtConfig`、`FileStorageConfig`、`RedisConfig`、`AsyncConfig`、`SwaggerConfig`、`RestTemplateConfig` | 基础配置 |
| `event/` | 用户注册/注销事件、发布器、`UserEventListener` | 现在注册和注销链路在用 |
| `service/`、`mapper/`、`entity/` | 文件操作日志、文件删除失败日志、文件异常处理、管理员审计日志 | 只有管理员审计和 AI 角色头像上传日志部分在用，文件异常处理表目前零调用 |
| `serviceEnum/` | 角色、应用类型、JWT 类型、文件业务类型、操作状态等枚举 | 共用 |
| 根目录 | `AppResponse` 统一返回体、`SwaggerResponseConstants` | 共用 |

---

## 四、上下文是怎么传的

`ServiceCommon/context` 下有三个上下文：

| 上下文 | 存什么 | 谁来绑定 |
|---|---|---|
| `RequestContext` | 请求 IP、方法名、全部请求头（日志打印时敏感头会脱敏） | `RequestContextAspect`（Order=10） |
| `UserContext` | `userId`、`role`、`appType` | `JwtCheckAspect`（Order=30）解析 Token 后绑定 |
| `JwtExpireTimeContext` | 当前 Token 的过期时间 `Date` | `JwtCheckAspect` 一并绑定 |

它们用的是 `ScopedValue`，不是 `ThreadLocal`：

- 绑定只在当前调用链的作用域里有效，方法返回或抛异常后自动失效，不需要手动 `remove()`，也没有 `ThreadLocal` 忘记清理导致的串用户问题。
- 只有同一线程/同一 `ScopedValue` 作用域内的同步调用能读到。**如果自己另开线程或丢进线程池异步执行，上下文不会自动带过去**，需要调用前先把 `userId` 等值取出来传参。

`RequestContext` 里几个行为：

- `getToken()` 严格要求 `Authorization` 以 `Bearer ` 开头（不区分大小写），格式不对或缺 token 直接抛 `AuthException(MISSING_AUTH_HEADER)`。
- `getIpAddress()` 只认 `request.getRemoteAddr()`，不信任前端可随便伪造的 `X-Forwarded-For`。
- `getHeaders()` 打印日志时，`Authorization`、`Cookie`、`X-API-Key` 等会显示成 `***`。

---

## 五、异常统一怎么返回

`GlobalExceptionHandler` 是 `@RestControllerAdvice`，优先级最高（`Ordered.HIGHEST_PRECEDENCE`），统一把异常包装成 `AppResponse`：

| 异常 | 当前结果 |
|---|---|
| `AuthException` | HTTP 401，`errorCode` 放在 `data` 里 |
| `ForbiddenException`、`ServiceOnlyAccessException` | HTTP 403，返回明确权限不足文案 |
| `ResponseStatusException` | 按异常里的 HTTP 状态码返回，例如限流是 429 |
| `FileSizeExceededException` | HTTP 413 |
| `InvalidImageFormatException` | HTTP 400 |
| `NullParamException`、`IllegalParamException`、`RegisterException`、`LoginException`、`VipException` 等业务异常 | 各自映射到 400 / 401 / 403 / 404 等响应 |
| 其它未知异常 | 日志里记完整堆栈；前端只收到 `{"code":500,"message":"系统繁忙，请稍后再试"}`（HTTP 状态仍是 200，按项目原先的统一返回体习惯走 body 里的 code） |

`ForbiddenException`（角色权限校验失败）和 `ServiceOnlyAccessException`（`@ServiceAuth` 校验失败）现在都已在 `GlobalExceptionHandler` 中单独映射为 HTTP 403，不再掉进通用兜底变成 500。

---

## 六、配置相关

| 配置类 | 管什么 |
|---|---|
| `JwtConfig` | 启动时读取 `jwt.access-token.*`、`jwt.refresh-token.*` 到静态字段 |
| `FileStorageConfig` | 读取 AI 角色头像、用户头像、书籍封面三组存储路径/URL 前缀/大小限制，启动时自动建目录 |
| `WebMvcResourceConfig` | 把 `/ai-role-avatar/**` 等 URL 映射到服务器本地目录 |
| `WebConfig` | 注册 `RateLimitInterceptor`，拦截 `/**` |
| `RedisConfig` | Redis 相关配置 |
| `AsyncConfig` | `fileDeleteExecutor` 线程池（核心 5、最大 20、队列 100） |
| `SwaggerConfig`、`RestTemplateConfig` | 接口文档、HTTP 客户端配置 |

文件这块现在实际用得最完整的是 AI 角色头像上传（`ImageUploadServiceImpl`）；用户头像走 `UserService` 自己的 `AvatarService`。文件操作日志、删除失败重试表、文件异常处理表只搭了架子，当前没有完整闭环，暂时不要把它当成可靠的文件审计系统。

---

## 七、哪些是主线，哪些是历史遗留

**现在明确在跑的：**

- 请求上下文绑定、JWT 鉴权、`@RequireRole` 角色校验。
- IP 滑动窗口限流（`@RateLimit`，Redis ZSET + Lua）和登录用户限流（`@UserIdRateLimit`）。
- 全局异常统一处理、接口耗时统计。
- 用户注册/注销事件监听。
- AI 角色头像上传、图片魔数校验、文件存储路径映射。

**微服务时代留下、现在有局限或没接上的：**

- `@ServiceAuth` 只检查请求头 `x-service-name`，客户端自己也能伪造这个头；在单体里它目前不是可靠的内部接口保护。
- `@Audit` 和 `AdminAuditAspect` 全项目目前没有使用点（方法名规则也限制只能增删改，不能以 query/get/select/list 开头）。
- `file_delete_failed_log`、`file_exception_handler` 没有定时重试或人工处理入口。
- `entity/kafka/` 下的消息类、文件删除异步链路基本是历史代码。

---

## 八、改东西时去哪找

| 想改什么 | 看哪里 |
|---|---|
| 登录校验、Token 解析、黑名单 | `aspect/JwtCheckAspect.java`、`utils/JwtTokenUtil.java`、`utils/JwtTokenBlacklistService.java` |
| 请求 IP、请求头、方法名 | `aspect/RequestContextAspect.java`、`context/RequestContext.java` |
| 限流规则、429 文案 | `interceptor/RateLimitInterceptor.java`、`aspect/UserIdRateLimitAspect.java`、`utils/RedisRateLimiter.java` |
| 角色权限、服务鉴权 | `aspect/RoleAuthAspect.java`、`aspect/ServiceAuthAspect.java` |
| 异常返回格式 | `exception/GlobalExceptionHandler.java` |
| 接口耗时日志 | `aspect/ApiTimeRecordAspect.java` |
| 管理员审计 | `aspect/AdminAuditAspect.java`、`service/AdminAuditLogService*` |
| 文件上传/路径/大小限制 | `service/`、`utils/File*`、`config/FileStorageConfig.java`、`config/WebMvcResourceConfig.java` |
| 用户注册/注销后初始化、清理 | `event/listener/UserEventListener.java` |

切面的逐个说明和执行细节，看 `切面说明.md`。