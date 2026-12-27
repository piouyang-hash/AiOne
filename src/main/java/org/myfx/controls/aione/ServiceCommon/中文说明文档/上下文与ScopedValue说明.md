# 上下文与 ScopedValue 说明

> 适用范围：`ServiceCommon/context` 下的 `RequestContext`、`UserContext`、`JwtExpireTimeContext`，以及绑定它们的 `RequestContextAspect`、`JwtCheckAspect`。
> 更新时间：2026-12-23
>
> 这份文档讲清楚：这些上下文是干嘛的、`ScopedValue` 怎么用、绑定后什么时候失效、异步线程为什么读不到、以后想新增一个上下文该怎么写。

---

## 一、上下文是干嘛的

一次 HTTP 请求进来后，很多地方都要用同一批信息：

- 这次请求的 IP、请求头、Controller 方法名；
- 当前登录用户是谁（`userId`）、什么角色（`role`）、什么应用类型（`appType`）；
- 当前 Token 什么时候过期（注销/刷新时用来算黑名单 TTL）。

如果不用上下文，就得在 Controller → Service → Mapper 每一层方法签名里加参数传下去，很啰嗦。上下文就是：**在请求入口统一绑定一次，后面同一调用链里随时通过静态方法取**。

本项目没有用 `ThreadLocal`，用的是 Java 标准库的 **`ScopedValue`**（`pom.xml` 里 `<java.version>26</java.version>`）。

---

## 二、ScopedValue 是什么，和 ThreadLocal 有什么区别

可以把它理解成一个**只在代码块/作用域内有效的只读变量**。

```java
ScopedValue<String> KEY = ScopedValue.newInstance();

// 绑定后，在这段代码块里才能读到
ScopedValue.where(KEY, "hello").run(() -> {
    System.out.println(KEY.get()); // hello
});

// 出了这个代码块，再读就是未绑定
```

它和 `ThreadLocal` 的主要区别：

| | `ThreadLocal` | `ScopedValue` |
|---|---|---|
| 绑定范围 | 绑在线程上，手动 `set` / `remove` | 绑在一个代码作用域上，作用域结束自动失效 |
| 忘记清理会怎样 | 线程池复用线程时可能串数据、内存泄漏 | 不存在这个问题，离开作用域自动恢复原状 |
| 值能不能改 | 可以中途 `set` 改掉 | 绑定值是不可变的，作用域内读到的始终是同一个值 |
| 生命周期 | 靠自觉维护 | 代码结构里写清楚了从哪绑、到哪结束 |
| 可读性 | 到处能 `set`，不好追踪来源 | 绑定只发生在 `where(...).run/call(...)` 处，来源清楚 |

一句话：**`ThreadLocal` 是“这根线程上一直挂着一个值”，`ScopedValue` 是“这段执行代码里临时固定一个值，跑完自动收回”。**

本项目里 `ScopedValue` 的值都用 `record` 承载（`RequestContextData`、`UserContextData`），本身就是不可变对象。

---

## 三、项目里的三个上下文

### 3.1 RequestContext（请求上下文）

文件：`ServiceCommon/context/RequestContext.java`

- **ScopedValue 定义：**

```java
public record RequestContextData(
        String ip,
        String methodName,
        Map<String, String> headers
) {}

private static final ScopedValue<RequestContextData> CONTEXT = ScopedValue.newInstance();
```

  这个 `CONTEXT` 是 `private` 的，外部只能通过静态方法读、通过 `bind()` 绑。

- **存什么：** 请求 IP、Controller 方法名、请求头 Map。
- **谁绑：** `RequestContextAspect`（`@Order(10)`）。
- **怎么对外读：**

| 方法 | 返回 |
|---|---|
| `RequestContext.getIp()` | 当前请求 IP，未绑定返回 `null` |
| `RequestContext.getHeaders()` | 请求头 Map，未绑定返回 `null` |
| `RequestContext.getMethodName()` | 当前方法名，未绑定返回 `null` |
| `RequestContext.getHeader(name)` | 按名字取某个请求头，忽略大小写；未绑定/没有返回 `null` |
| `RequestContext.getToken()` | 取 `Authorization` 里的 Bearer Token；缺失或格式不对抛 `AuthException(MISSING_AUTH_HEADER)` |

- **工具方法：**

  - `getIpAddress(HttpServletRequest)`：只返回 `request.getRemoteAddr()`，不信任 `X-Forwarded-For`。
  - `getHeaders(HttpServletRequest)`：复制所有请求头，**同时打一条日志**；打印时 `Authorization`、`Proxy-Authorization`、`Cookie`、`Set-Cookie`、`X-API-Key` 显示成 `***`，但返回给程序的 Map 里是完整值。

### 3.2 UserContext（用户上下文）

文件：`ServiceCommon/context/UserContext.java`

- **ScopedValue 定义：**

```java
public record UserContextData(
        Integer userId,
        RoleEnum role,
        AppTypeEnum appType
) {}

public static final ScopedValue<UserContextData> CONTEXT = ScopedValue.newInstance();
```

  这里的 `CONTEXT` 是 `public`，方便其他切面/工具链式绑定，但平时读还是建议用静态方法。

- **存什么：** 登录用户 ID、角色枚举、应用类型枚举。
- **谁绑：** `JwtCheckAspect`（`@Order(30)`），从 JWT Claims 解析 `id`、`role`、`appType` 后绑定。
- **怎么对外读：**

| 方法 | 返回 |
|---|---|
| `UserContext.getUserId()` | 当前用户 ID，未绑定返回 `null` |
| `UserContext.getRole()` | `RoleEnum`，未绑定返回 `null` |
| `UserContext.getAppType()` | `AppTypeEnum`，未绑定返回 `null` |

- **附带工具：**

  - `validateRole(String)` / `validateAppType(String)`：把 Token 里的字符串校验转成枚举，非法/空会抛 `IllegalArgumentException`。
  - `callWithContext(data, action)`：在绑定了 `UserContextData` 的作用域里执行一个有返回值的 `Callable`。
  - `runWithContext(data, action)`：同上，无返回值 `Runnable` 版本。

### 3.3 JwtExpireTimeContext（JWT 过期时间上下文）

文件：`ServiceCommon/context/JwtExpireTimeContext.java`

- **ScopedValue 定义：**

```java
public static final ScopedValue<Date> CURRENT_EXPIRE_DATE = ScopedValue.newInstance();
```

- **存什么：** 当前 Token 的过期时间 `Date`。
- **谁绑：** `JwtCheckAspect`，和 `UserContext` 一起绑定。
- **怎么读：** `JwtExpireTimeContext.getExpireDate()`，未绑定返回 `null`。
- **用在哪：** 退出登录拉黑当前 Token、刷新 Token 拉黑旧 Token 时，用过期时间算黑名单剩余 TTL。

---

## 四、绑定和读取的实际写法

### 4.1 RequestContext 的绑定

`RequestContextAspect.around()` 里：

```java
var contextData = new RequestContext.RequestContextData(ip, methodName, headers);

return RequestContext.bind(contextData).call(() -> {
    try {
        return joinPoint.proceed();
    } catch (Throwable e) {
        // 日志 + 保留原始异常
        ...
    }
});
```

`RequestContext.bind(data)` 返回的是 `ScopedValue.Carrier`，调用 `.call(...)` 时才真正绑定并执行代码块。方法执行完（正常返回或抛异常）后绑定自动结束。

### 4.2 UserContext + JwtExpireTimeContext 的链式绑定

`JwtCheckAspect.doCheckJwt()` 里：

```java
UserContext.UserContextData contextData = new UserContext.UserContextData(
        userId,
        UserContext.validateRole(roleStr),
        UserContext.validateAppType(appTypeStr)
);

return ScopedValue
        .where(UserContext.CONTEXT, contextData)
        .where(JwtExpireTimeContext.CURRENT_EXPIRE_DATE, expireDate)
        .call(joinPoint::proceed);
```

`ScopedValue.where(...)` 可以连续 `.where(...)` 绑定多个不同的 ScopedValue，然后用一次 `.call(...)` 执行目标方法。

### 4.3 读取时的保护

因为 `CONTEXT.get()` 在未绑定时会抛 `NoSuchElementException`，所以项目里都做了保护：

```java
// RequestContext
public static String getIp() {
    return CONTEXT.isBound() ? CONTEXT.get().ip() : null;
}

// UserContext
private static <T> T getValue(Function<UserContextData, T> mapper) {
    if (!CONTEXT.isBound()) {
        return null;
    }
    try {
        return mapper.apply(CONTEXT.get());
    } catch (NoSuchElementException e) {
        return null;
    }
}
```

所以业务代码调用 `UserContext.getUserId()` 拿不到时是 `null`，不会因为没绑就意外炸掉。`getToken()` 是例外：它本来就要在 `@CheckJwt` 里用，格式不对就应该抛 401。

---

## 五、一次请求中上下文的完整生命周期

```text
RateLimitInterceptor.preHandle
  └─ 此时还没有 RequestContext，直接使用 HttpServletRequest 取 IP

RequestContextAspect（Order=10）绑定 RequestContext
  └─ 作用域 A：ip / methodName / headers

    JwtCheckAspect（Order=30）读取 RequestContext.getToken()
      └─ 校验通过后绑定 UserContext + JwtExpireTimeContext
         └─ 作用域 B：userId / role / appType / expireDate

           UserIdRateLimitAspect 读 UserContext.getUserId()（没有就退回 IP）
           ServiceAuthAspect 读 RequestContext.getHeader("x-service-name")
           RoleAuthAspect 读 UserContext.getRole()
           Controller / Service / Mapper 读 UserContext.getUserId() 等
           UserServiceImpl 退出/刷新时读 RequestContext.getToken()、JwtExpireTimeContext.getExpireDate()

         方法返回或抛异常，作用域 B 自动结束
      └─ 回到 RequestContext 作用域

  RequestContextAspect 返回，作用域 A 自动结束
```

两条重要结论：

1. **离开作用域后再调 `UserContext.getUserId()` 就是 `null`**，不会残留上一个请求的用户。
2. **切面顺序决定了谁能读到谁**：`JwtCheckAspect` 必须在 `UserIdRateLimitAspect`、`RoleAuthAspect` 之前，否则后面读到的都是 `null`。

---

## 六、几个容易踩的坑

### 6.1 异步线程读不到上下文

`ScopedValue` 绑定的是当前执行作用域，不会跟着任务跑到别的线程。在当前项目使用的 JDK 26 下，直接 `new Thread`、`Thread.ofVirtual()`、已有线程池都读不到当前请求的绑定（`isBound()` 为 false）。

所以：

- 如果在 Controller 里想丢线程池异步处理，先取出来再传参：

```java
Integer userId = UserContext.getUserId();
executor.execute(() -> doSomething(userId)); // 不要在线程池里直接 UserContext.getUserId()
```

- 确实需要在线程池里还能读到，就在异步任务内部重新绑定：

```java
UserContext.UserContextData data = new UserContext.UserContextData(userId, role, appType);
UserContext.runWithContext(data, () -> {
    // 这里可以正常读 UserContext
});
```

- 事件监听也是个好例子：`UserRegisteredEvent` 里直接带 `userId`、`appType`，`UserEventListener` 在异步/新事务里用的是事件参数，不指望 `UserContext`。

### 6.2 不要把上下文对象改来改去

`RequestContextData` / `UserContextData` 都是 `record`，不可变。不要试图在 Service 里修改里面的字段；需要不同身份执行，就用新的 `contextData` 嵌套绑定一层，或者把参数作为方法参数传。

### 6.3 同一个 ScopedValue 嵌套绑定会临时覆盖

同一个 key 在外层已绑定的情况下，内层再 `ScopedValue.where(KEY, 新值)` 是允许的：内层读到新值，内层退出后恢复外层的值（JDK 26 行为）。项目里目前没有做这种覆盖，三个上下文都是不同 key，互不冲突。

### 6.4 不在切面作用域里的静态工具方法

- `RateLimitInterceptor.preHandle` 执行时 `RequestContext` 还没绑定，所以它不能调 `RequestContext.getIp()`（会得到 null），只能直接调 `RequestContext.getIpAddress(request)`。
- `@UserIdRateLimit` 如果没配 `@CheckJwt`，就没有 `UserContext`，`UserContext.getUserId()` 返回 null，限流切面会退回按 IP。
- 工具类如果可能被定时任务/异步线程调用，读到 `UserContext.getUserId()` 为 null 时要做兜底或显式传参，不要直接 `int` 拆箱。

---

## 七、以后想新增一个上下文，怎么写

以“链路追踪 traceId”为例：

```java
public final class TraceContext {

    public record TraceContextData(String traceId, String path) {}

    private static final ScopedValue<TraceContextData> CONTEXT = ScopedValue.newInstance();

    private TraceContext() {}

    public static ScopedValue.Carrier bind(TraceContextData data) {
        return ScopedValue.where(CONTEXT, data);
    }

    public static String getTraceId() {
        return CONTEXT.isBound() ? CONTEXT.get().traceId() : null;
    }
}
```

在切面入口绑定：

```java
var data = new TraceContext.TraceContextData(traceId, request.getRequestURI());
return TraceContext.bind(data).call(joinPoint::proceed);
```

建议遵守这几条：

1. 数据用不可变 `record` 承载。
2. `ScopedValue` 字段尽量 `private`，对外只暴露 `getXxx()` 静态方法，统一处理未绑定返回 null。
3. 只在一个最外层入口绑定，不要散落在业务代码里到处 `bind`。
4. 新增的 `ScopedValue` 不要和已有 key 重复。
5. 如果值要跨线程传，不作为上下文依赖，改成方法参数或事件字段。

---

## 八、相关文件

| 文件 | 作用 |
|---|---|
| `ServiceCommon/context/RequestContext.java` | 请求 IP、方法名、请求头、Bearer Token 读取，请求头日志脱敏 |
| `ServiceCommon/context/UserContext.java` | 当前登录用户 `userId / role / appType` 和角色/应用类型校验 |
| `ServiceCommon/context/JwtExpireTimeContext.java` | 当前 Token 过期时间 |
| `ServiceCommon/aspect/RequestContextAspect.java` | `@Order(10)` 绑定 `RequestContext` |
| `ServiceCommon/aspect/JwtCheckAspect.java` | `@Order(30)` 校验 `@CheckJwt`，绑定 `UserContext` 和 `JwtExpireTimeContext` |
| `ServiceCommon/aspect/UserIdRateLimitAspect.java` | 读 `UserContext.getUserId()`；没有则退回 `RequestContext.getIp()` |
| `ServiceCommon/aspect/RoleAuthAspect.java` | 读 `UserContext.getRole()` |
| `ServiceCommon/aspect/ServiceAuthAspect.java` | 读 `RequestContext.getHeader("x-service-name")` |
| `ServiceCommon/interceptor/RateLimitInterceptor.java` | 此时上下文未绑定，直接用 `HttpServletRequest` 取 IP |