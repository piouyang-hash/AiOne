# 用户服务 - JWT 分发与黑名单机制

> 适用范围：AccessToken / RefreshToken 的**签发、下发、前端携带、后端校验、刷新轮换、主动吊销（黑名单）**。
> 注册、登录业务细节见同目录《注册登录流程.md》；退出登录的页面入口见对应文档。
>
> 更新时间：2026-12-23
> 说明：本文按当前源码和实际运行状态整理。重点区分“设计上的规则”和“代码目前真实行为”。

---

## 一、一句话总结

当前系统用的是**无状态 JWT + Redis 黑名单**：

```text
签发：
  /api/user/quick-login  → 发一对 AccessToken + RefreshToken
  /api/user/refresh-token → 旧 Token 轮换，发一对新 Token

分发：
  前端存 Pinia（内存，不落 localStorage）
  REST 请求  → Authorization: Bearer <AccessToken>
  刷新请求  → Authorization: Bearer <RefreshToken>
  WebSocket  → 连接后发 bind|<AccessToken>|<appType>

校验：
  后端不存“有效 Token 白名单”
  只把被主动吊销的 Token 写进 Redis 黑名单
  REST 每次 @CheckJwt、WS 首次 bind、刷新接口都会查黑名单

吊销：
  退出登录 → 拉黑当前 AccessToken + 当前 RefreshToken
  刷新令牌 → 拉黑旧 RefreshToken + 旧 AccessToken
  黑名单 key：jwt:blacklist:<完整Token>，TTL 跟随 Token 剩余有效期，自动过期清理
```

一句话理解：

> **JWT 本身改不了、删不掉；要让它提前失效，只能让后端“记住哪些 token 已经作废”。**

---

## 二、代码地图

### 2.1 后端

| 文件 | 作用 |
|---|---|
| `ServiceCommon/config/JwtConfig.java` | 启动时注入 JWT 密钥和过期时间配置，提供静态 getter |
| `ServiceCommon/utils/JwtTokenUtil.java` | 生成/解析 AccessToken、RefreshToken，按 token 类型选密钥 |
| `ServiceCommon/serviceEnum/JwtTokenType.java` | `ACCESS("access_token")` / `REFRESH("refresh_token")` |
| `ServiceCommon/annotation/CheckJwt.java` | 标记需要 JWT 校验的 Controller 方法/类；默认校验 ACCESS，可指定 REFRESH |
| `ServiceCommon/aspect/RequestContextAspect.java` | `@Order(10)`，先把 IP、方法名、请求头放进 `RequestContext`（ScopedValue） |
| `ServiceCommon/aspect/JwtCheckAspect.java` | `@Order(30)`，鉴权核心：取 token、查黑名单、解析、绑定用户上下文 |
| `ServiceCommon/context/RequestContext.java` | 从请求头 Map 取 `Authorization`，`getToken()` 截取 Bearer 后的 token |
| `ServiceCommon/context/UserContext.java` | 当前请求的用户上下文：`userId / role / appType`（ScopedValue） |
| `ServiceCommon/context/JwtExpireTimeContext.java` | 当前 Token 过期时间上下文（ScopedValue），黑名单 TTL 会用到 |
| `ServiceCommon/utils/JwtTokenBlacklistService.java` | 黑名单统一入口：写 key、查 key、按过期时间算 TTL |
| `ServiceCommon/exception/AuthException.java` | 鉴权异常枚举：过期/签名无效/格式错误/缺失请求头/已吊销/类型不符 |
| `ServiceCommon/exception/GlobalExceptionHandler.java` | 全局异常处理，AuthException 在其中的处理分支返回 401 |
| `UserService/controller/UserController.java` | `/quick-login`、`/login`、`/refresh-token`、`/logout`、`/auto-login` 等接口 |
| `UserService/service/impl/UserServiceImpl.java` | `quickLogin` 签发双 Token；`logout` 吊销 Access + Refresh |
| `ConnectService/netty/ConnectHandler.java` | WebSocket 绑定鉴权：查黑名单 + 验 AccessToken + 绑定 channel 到 userId |

### 2.2 前端

| 文件 | 作用 |
|---|---|
| `src/stores/user.js` | 保存 `refreshTokenVO`（accessToken / refreshToken / 过期时长 / rememberMe）、userId、userInfo 等 |
| `src/utils/request.js` | `withAuth` / `addAccessAuthHeader` / `addRefreshAuthHeader`；要求双 Token 都在才算已登录 |
| `src/api/auth/auth.api.js` | 登录、刷新、退出接口封装；刷新接口使用 `'refresh'` 模式带 Header |
| `src/services/auth.service.js` | 登录后保存双 Token、启动延迟刷新任务；刷新成功后接力；退出时拉黑并清状态 |
| `src/stores/useDelayTaskStore.js` | 单次 `setTimeout` 延迟任务，负责在 AccessToken 过期前 60 秒触发刷新 |
| `src/stores/heartbeatStore.js` | WebSocket 连接后发送 `bind|<accessToken>|<appType>` |
| `src/main.js` | 安装 Pinia + `pinia-plugin-persistedstate` 插件（但 `user` store 未声明 `persist`） |

### 2.3 配置

`application.properties`：

```properties
# 两个 Token 使用不同密钥
jwt.access-token.secret=...
jwt.refresh-token.secret=...

jwt.access-token.expiration=3600000              # AccessToken：1 小时
jwt.refresh-token.expiration=604800000           # RefreshToken：7 天
jwt.refresh-token.session-expiration=2592000000  # RefreshToken：30 天
```

当前代码里的映射关系：

| rememberMe | RefreshToken 使用的配置 | 实际有效期 |
|---|---|---|
| `true` | `jwt.refresh-token.expiration` | 7 天 |
| `false` | `jwt.refresh-token.session-expiration` | 30 天 |

> 这个语义确实有点反直觉：`rememberMe=false` 反而拿更长有效期。文档只记录当前真实行为，后续如果要改要同时看 `JwtTokenUtil`、`RefreshTokenVO` 和前端定时逻辑。

---

## 三、Token 长什么样、怎么签发

### 3.1 双 Token 对比

| 项目 | AccessToken | RefreshToken |
|---|---|---|
| 用途 | 调业务接口 | 调 `/api/user/refresh-token` 续期 |
| 签名密钥 | `jwt.access-token.secret` | `jwt.refresh-token.secret`（独立密钥） |
| `token_type` claim | `access_token` | `refresh_token` |
| 有效期 | 固定 1 小时 | 按 `rememberMe`：7 天或 30 天 |
| HTTP 请求位置 | `Authorization: Bearer <AccessToken>` | 刷新接口的 `Authorization: Bearer <RefreshToken>` |
| WebSocket 使用 | `bind|<AccessToken>|<appType>` | 不用于 WS 绑定 |
| 黑名单校验 | REST、WS 绑定都会查 | 刷新接口的 `@CheckJwt(tokenType=REFRESH)` 会查 |

### 3.2 Claims 结构

`JwtTokenUtil.buildTokenClaims` 写入：

```json
{
  "id": 1,
  "role": "USER / ADMIN",
  "appType": "AI_CHAT / READER / ADMIN_SYSTEM / EXTENSION",
  "token_type": "access_token / refresh_token",
  "iat": "签发时间",
  "exp": "过期时间"
}
```

特点：

- 用户 ID、角色、应用类型都在 Token 里，后端不用为了拿这些信息每次都查数据库
- `appType` 写的是枚举名（如 `AI_CHAT`），不是数字 code
- 使用 `Keys.hmacShaKeyFor(secret.getBytes())` 生成 HMAC 密钥，签名算法由密钥长度决定；代码没有硬编码指定 HS256
- AccessToken 和 RefreshToken 用不同密钥：用 RefreshToken 走 AccessToken 验签必然失败，反之亦然

### 3.3 哪些地方会签发 Token

| 接口 / 方法 | 是否签发新 Token | 说明 |
|---|---|---|
| `POST /api/user/quick-login` | 是 | 前端真正使用的登录接口，签发一对 Access + Refresh |
| `POST /api/user/refresh-token` | 是 | 校验旧 RefreshToken 后签发一对新 Token |
| `POST /api/user/login` | 否 | 遗留接口，只校验密码，不生成 Token |
| `POST /api/user/auto-login` | 否 | 只凭现有 AccessToken 返回用户信息，不续期、不发新 Token |
| 注册 | 否 | 注册后需要前端跳登录页重新登录 |

### 3.4 快速登录签发细节

入口：`UserServiceImpl.quickLogin`

```text
校验用户存在 + 密码正确 + ADMIN_SYSTEM 管理员权限
  → generateAccessToken(userId, role, appType)
  → generateRefreshToken(userId, role, appType, rememberMe)
  → 组装 RefreshTokenVO：
       accessToken
       refreshToken
       rememberMe
       accessTokenExpirationTime = 3600000
       refreshTokenExpirationTime = 7天或30天的毫秒数
  → 放进 LoginResultVO.refreshTokenVO 返回
```

注意：`accessTokenExpirationTime` 和 `refreshTokenExpirationTime` 虽然名字叫“过期时间”，**实际存的是毫秒时长，不是绝对时间戳**。前端直接拿它算“多久后触发刷新”：

```js
accessTokenExpirationTime - 60000
```

即 AccessToken 1 小时有效期，登录后 59 分钟触发第一次刷新。

### 3.5 刷新接口签发与轮换细节

入口：`UserController.refreshToken`，方法上：

```java
@CheckJwt(tokenType = JwtTokenType.REFRESH)
```

请求：

```http
POST /api/user/refresh-token
Authorization: Bearer <RefreshToken>
Content-Type: application/json

{
  "rememberMe": true,
  "oldAccessToken": "<旧 AccessToken，可选传但 DTO 上要求非空>",
  "expireTime": 60000
}
```

处理：

1. `JwtCheckAspect` 用 **RefreshToken 密钥**验签并校验 `token_type=refresh_token`
2. 从 `UserContext` 取 `userId / role / appType`
3. 生成新 AccessToken + 新 RefreshToken
4. 拉黑旧 RefreshToken：`jwt:blacklist:<旧RefreshToken>`，TTL 取旧 RefreshToken 剩余有效期
5. 尝试拉黑旧 AccessToken：用 AccessToken 密钥解析 `dto.oldAccessToken`，确认 `id` 等于当前用户，按旧 AccessToken 自身剩余有效期写黑名单
6. 返回新的 `RefreshTokenVO`，前端覆盖本地 Token 并重新设置定时器

几个现实点：

- `expireTime` 这个字段在 DTO 上有 `@NotNull`，但当前后端没有使用它；实际拉黑 TTL 已改为解析 Token 自身的 `exp` 计算剩余时间
- `oldAccessToken` 解析失败/已过期/不属于当前用户时只记 warn，不影响刷新成功
- 旧 RefreshToken 刷新后立即进黑名单，旧 RefreshToken 再调用刷新接口会被拒绝（防重放）
- 刷新接口本身没有额外 `@RateLimit`，只要 RefreshToken 有效就能换新

---

## 四、Token 怎么分发到前端、前端怎么带

### 4.1 前端存哪里

登录成功后 `loginService` 把 `loginResult` 写进 Pinia：

| Pinia 字段 | 内容 |
|---|---|
| `userStore.refreshTokenVO.accessToken` | AccessToken |
| `userStore.refreshTokenVO.refreshToken` | RefreshToken |
| `userStore.refreshTokenVO.rememberMe` | 是否记住我 |
| `userStore.refreshTokenVO.accessTokenExpirationTime` | AccessToken 有效期时长（毫秒） |
| `userStore.refreshTokenVO.refreshTokenExpirationTime` | RefreshToken 有效期时长（毫秒） |
| `userStore.userId` / `userStore.userInfo` | 用户信息 |
| `userStore.isLogin` | 登录标记 |

注意：

- 旧字段 `userStore.token` 仍保留，但当前 `LoginResultVO` 不再下发 `token`，所以旧字段基本是空的
- `userStore` 没有配置 `persist: true`；虽然 `main.js` 装了持久化插件，但**Token 实际只存在内存 Pinia 中**
- 刷新浏览器页面后 Pinia 重置，路由守卫看到 `isLogin=false` 会跳回登录/开屏页
- 前端没有把 Token 写到 localStorage 或 Cookie；`localStorage` 只存了记住邮箱之类的页面字段

### 4.2 REST 请求怎么带

`src/utils/request.js`：

```js
function getLoginStateAndToken() {
  const { accessToken, refreshToken } = userStore.refreshTokenVO || {}
  const isLogin = !!(accessToken && refreshToken)
  ...
}
```

规则：

- **必须两个 Token 都有值才算登录**，少一个就认为未登录
- `withAuth(axios实例, config)`：默认取 AccessToken，加 `Authorization: Bearer <AccessToken>`
- `withAuth(axios实例, config, 'refresh')`：取 RefreshToken，加 `Authorization: Bearer <RefreshToken>`
- 当前只有刷新接口明确传 `'refresh'`；其他业务请求使用默认 `'access'`
- 未登录/Token 缺失时直接 reject，并 toast “请先登录~！”

### 4.3 自动刷新怎么触发

登录后 `loginService`：

```js
delayTaskStore.stopTask()
delayTaskStore.startDelayTask(
  userStore.refreshTokenVO.accessTokenExpirationTime - PRE_REFRESH_TIME,
  refreshUserToken
)
```

其中 `PRE_REFRESH_TIME = 60000`（提前 1 分钟）。

`refreshUserToken()` 成功后：

```text
POST /api/user/refresh-token
  → 写入新的 RefreshTokenVO
  → stopTask()
  → 重新按新 AccessToken 有效期 - 60000 设定下一次刷新
```

当前刷新失败时的行为：

- `refreshUserToken` 打印 `❌ Token刷新失败` 并 `Promise.reject`
- 延迟任务的回调不是 `await` 调用，失败后 `finally` 会把本次任务状态清空
- **不会自动重试、不会自动退出登录、也不会跳转登录页**
- 也就是说：自动刷新失败一次后，自动续期链就停了，后续接口请求会拿着过期 AccessToken 去调，直到被后端拒绝

另外，`request.js` 里目前没有 Axios 响应拦截器做“收到 401 后自动刷新并重放请求”，自动续期完全依赖这个延迟任务。

### 4.4 WebSocket 怎么带

`heartbeatStore._sendBindMsg()`：

```text
WebSocket 连接建立
  → 发送文本消息：bind|<AccessToken>|<appType>
```

例如：

```text
bind|eyJhbGciOi...|AI_CHAT
```

前端发送的是 **AccessToken**，不是 userId；后端 `ConnectHandler` 验签后从 Token claims 里取 userId。  
后续心跳消息仍发送 `heartbeat|<userId>|<appType>`，但连接身份已由 bind 时写入的 `channel.attr` 决定。

---

## 五、后端怎么校验 Token

### 5.1 REST 鉴权：`@CheckJwt` + `JwtCheckAspect`

切面顺序：

```text
RequestContextAspect  @Order(10)  初始化请求上下文（headers / ip / methodName）
        ↓
JwtCheckAspect        @Order(30)  鉴权、解析 Claims、绑定用户上下文
        ↓
Controller 方法执行
```

`JwtCheckAspect` 的具体步骤：

1. `RequestContext.getToken()` 取 `Authorization` 头，截掉前 7 个字符（`Bearer `）并 trim
   - 没有 `Authorization` 头 → `AuthException(MISSING_AUTH_HEADER)`
   - 空白 token → `AuthException(MISSING_AUTH_HEADER)`
2. 读取方法/类上的 `@CheckJwt` 注解，得到要求校验的 Token 类型 `requireTokenType`（默认 `ACCESS`）
3. **先查黑名单**：
   ```text
   jwtTokenBlacklistService.isRevoked(token)
   ```
   命中直接抛 `AuthException(TOKEN_REVOKED)`：“Token已失效”
4. 用对应密钥解析 Token：
   - `requireTokenType = ACCESS` → AccessToken 密钥
   - `requireTokenType = REFRESH` → RefreshToken 密钥
5. 校验 `claims.token_type` 是否等于要求的类型；不匹配抛 `REQUIRE_ACCESS_TOKEN`
6. 从 claims 取：
   - `id` → `UserContext.userId`
   - `role` → `UserContext.validateRole(...)`
   - `appType` → `UserContext.validateAppType(...)`
   - `exp` → `JwtExpireTimeContext`
7. 用 `ScopedValue.where(...).call(joinPoint::proceed)` 绑定上下文执行 Controller
   - 请求结束作用域自动解绑，不需要手动 ThreadLocal remove

### 5.2 解析异常映射

`JwtTokenUtil.extractAllClaimsByCustomKey`：

| JJWT 异常 | 转成 `AuthException` | 含义 |
|---|---|---|
| `ExpiredJwtException` | `TOKEN_EXPIRED` | Token 已过期 |
| `SignatureException` | `INVALID_SIGNATURE` | 签名无效/密钥不匹配/被篡改 |
| `MalformedJwtException` | `MALFORMED_TOKEN` | 不是合法 JWT 结构 |
| 其他 `JwtException` / `IllegalArgumentException` | `OTHER` | 其他 JWT 解析异常 |

### 5.3 WebSocket 绑定鉴权：`ConnectHandler`

当消息以 `bind|` 开头：

```text
协议：bind|<accessToken>|<appName>
```

步骤：

1. 按 `|` 拆分，必须正好 3 段
2. 解析 `appName` 为 `AppTypeEnum`
3. 查黑名单：`jwtTokenBlacklistService.isRevoked(accessToken)`，命中抛 `TOKEN_REVOKED`
4. 用 **ACCESS 密钥**解析 accessToken，并校验 `token_type == access_token`
5. 从 claims 取 `id` 作为 userId；缺 userId 直接拒绝
6. 如果 Token 里有 `appType`，必须和客户端声明的 `appName` 一致，否则拒绝绑定
7. 如果 channel 已经绑定过用户：
   - 同一个用户重复 bind → 返回“绑定成功”
   - 不同用户 → 拒绝，防止一条连接被改绑到另一个用户
8. 绑定成功：
   - `channel.attr(USER_ID_KEY)` / `APP_NAME_KEY` 写值
   - `channelManager.bind(userId, channel)`
   - Redis 记录 channel 绑定关系
   - 返回 `WebSocketMessage.heartbeat("绑定成功")`
9. 绑定失败：发失败消息并关闭连接

注意：**黑名单只在 WS 首次 bind 时检查**。已经绑定成功的 WebSocket 连接，后续即使该 AccessToken 被退出登录拉黑，连接不会自动断开；非 bind 消息直接交给后续 handler 处理。

### 5.4 鉴权异常返回

`GlobalExceptionHandler` 中有 `AuthException` 专属处理分支，设计上返回 HTTP 401 + `AppResponse.code=401`，`data` 里带：

```json
{
  "errorCode": "TOKEN_REVOKED",
  "detail": "ServiceCommon抛出的身份校验错误：Token已失效..."
}
```

但当前实测时日志里出现过 `AuthException` 被 `RuntimeException` 包装后进入兜底异常处理的情况，表现为接口返回业务 `code=500`，不过拦截本身是生效的、`errorCode` 逻辑在日志中仍可看到 `TOKEN_REVOKED`。排查时不要只看 HTTP 状态码，要看异常日志里的 `Caused by: AuthException`。

---

## 六、黑名单机制

### 6.1 为什么是“黑名单”而不是“删除 Token”

JWT 是无状态凭证：

- 后端只签发，不在数据库存 token 记录
- 验签通过且没过期，后端默认就认
- 所以退出登录时“删除本地 token”只是这台浏览器不再带它；旧 token 本身仍然能通过验签
- 要让服务端主动拒绝旧 token，必须额外记录“哪些 token 已作废”

当前选择是反向记录：**只记录被吊销的 token，不记录所有有效 token**。

### 6.2 统一 key 规则

`JwtTokenBlacklistService`：

```text
Redis key:   jwt:blacklist:<完整 Token 字符串>
Redis value: revoked
TTL:         Token 自身剩余有效期（毫秒）
```

方法：

| 方法 | 作用 |
|---|---|
| `revokeUntil(token, expiration)` | 计算 `expiration - now`，大于 0 才写 |
| `revoke(token, ttlMillis)` | 按指定 TTL 写 key；token 空白或 TTL ≤ 0 直接跳过 |
| `isRevoked(token)` | 查 `jwt:blacklist:<token>` 是否存在 |

设计要点：

- TTL 跟 Token 自己一起过期，不需要定时任务清理
- 已过期的 Token 本来就会验签失败，无需再查黑名单
- key 里包含完整 token；token 过期后 key 自动消失
- 之前刷新接口写过 `jwt:blacklist:access:` / `jwt:blacklist:refresh:` 前缀，和校验切面查的 `jwt:blacklist:` 不一致；现在已统一为无前缀后缀的 `jwt:blacklist:<token>`，旧前缀 key 不再被新校验逻辑读取

### 6.3 哪些地方会写黑名单

| 场景 | 写入的 Token | TTL | 校验逻辑 |
|---|---|---|---|
| 退出登录 `POST /api/user/logout` | 当前 AccessToken（从 RequestContext 取） | `JwtExpireTimeContext` 的过期时间 - 当前时间 | 先由 `@CheckJwt` 验当前 AccessToken 合法后才执行 |
| 退出登录 | 请求体里可选传入的 RefreshToken | 解析 RefreshToken 后的 `exp` - 当前时间 | 必须用 Refresh 密钥验签成功、`token_type=refresh_token`、`id` 等于当前用户，才拉黑；无效/过期/不属于当前用户只记 warn 跳过 |
| 刷新 Token `POST /api/user/refresh-token` | 旧 RefreshToken（Header 里的那个） | 旧 RefreshToken `exp` - 当前时间 | 刷新接口 `@CheckJwt(tokenType=REFRESH)` 先校验 |
| 刷新 Token | 请求体里的 `oldAccessToken` | 旧 AccessToken `exp` - 当前时间 | 用 Access 密钥解析、校验 `id` 属于当前用户；失败跳过、不影响刷新 |

退出登录不写黑名单的情况：

- 当前 AccessToken 已过期（`@CheckJwt` 阶段就会抛 `TOKEN_EXPIRED`，走不到 Service）
- 传了空 RefreshToken / 不传 RefreshToken（此时只拉黑 AccessToken）
- 传入的 RefreshToken 已过期、被篡改、类型不对或属于别人（跳过拉黑，退出仍返回成功）

刷新令牌不写黑名单的情况：

- 旧 RefreshToken 已通过 `@CheckJwt`，所以一定在有效期内；一定会被拉黑
- `oldAccessToken` 无效/过期/不属于当前用户：跳过，不影响刷新成功

看代码/看 Redis 时的关键点：

```text
logout 拉黑的是：
  jwt:blacklist:<当前 AccessToken>
  jwt:blacklist:<请求体里的 RefreshToken>

refresh 拉黑的是：
  jwt:blacklist:<旧 RefreshToken>
  jwt:blacklist:<oldAccessToken>
```

两个 Token 都是同一个 key 前缀，但值是各自的完整 token 字符串，所以不会互相覆盖。

### 6.4 哪些地方会查黑名单

| 场景 | 查什么 Token | 结果 |
|---|---|---|
| REST 接口有 `@CheckJwt` | Header 里的 Bearer Token（按接口要求可能是 Access 或 Refresh） | 命中 → `TOKEN_REVOKED` |
| 刷新接口 | Header 里的 RefreshToken | 命中 → 刷新失败，前端无法续期 |
| WebSocket 首次 `bind` | 客户端发来的 AccessToken | 命中 → 返回绑定失败并关闭连接 |
| 退出接口本身 | 当前 AccessToken | 已被拉黑的 AccessToken 不能再调用退出接口 |
| 登录接口 / 注册接口 | 不查 | 无 `@CheckJwt` |

### 6.5 黑名单能覆盖什么，不能覆盖什么

能覆盖：

- 退出登录后，旧 AccessToken 不能再调 REST 接口
- 退出登录后，旧 RefreshToken 不能再换新 Token（前提是前端把 RefreshToken 带上了）
- 刷新轮换后，旧 RefreshToken 再用来刷新会被拒绝（防重放）
- 旧的 AccessToken 在刷新时如果解析成功且属于当前用户，也会被拉黑
- WebSocket 首次连接不能用已吊销的 AccessToken 绑定

目前不覆盖：

- **只吊销当前这一对 Token**：用户在 A 设备退出，不影响 B 设备之前登录拿到的 Token
- **已建立的 WebSocket 连接**：bind 后不会再查黑名单，退出登录不会主动断开这个连接
- **没有用户级版本号**：改密码、管理员封禁等操作不会自动让该用户所有旧 Token 失效；改密码流程当前只更新密码哈希
- **没有主动清理单个用户的全部会话**：需要逐个 token 拉黑，当前没有实现“退出所有设备”

---

## 七、实测验证方式

仓库里有可重复运行的退出/黑名单测试脚本：

```bash
node scripts/logout-test.mjs
```

测试账号来自本地测试库（脚本里默认 `1001001@qq.com / 123456`），覆盖：

1. 登录拿到 AccessToken + RefreshToken
2. 退出前用 AccessToken 调 `/api/user/desensitize-email` 成功
3. 调 `/api/user/logout`，同时提交 RefreshToken
4. 旧 AccessToken 再调接口 → 被拒绝，日志出现 `TOKEN_REVOKED`
5. 旧 RefreshToken 调 `/api/user/refresh-token` → 被拒绝
6. 重新登录 → 新 AccessToken 可正常使用

注意：`/api/user/logout` 有 `@RateLimit(seconds = 30, maxCount = 1)`，脚本短时间重复跑第二次可能触发限流，需要等 30 秒或换时间窗口。

---

## 八、常见问题怎么排查

### 8.1 返回“Token已失效”

按顺序查：

1. 这个 token 是不是刚才退出登录或刷新接口用过的那一个
2. Redis 里是否存在 key：`jwt:blacklist:<token>`
3. 是否在刷新前手动改过时间/重复用了旧 RefreshToken
4. 是否是旧版前缀 key（`jwt:blacklist:access:` / `jwt:blacklist:refresh:`），这类 key 当前校验切面不会读取
5. 是否实际是 `TOKEN_EXPIRED` 或 `INVALID_SIGNATURE`，只是文案被前端统一展示成“Token已失效”

### 8.2 刷新突然不工作了

重点查：

1. 前端 `userStore.refreshTokenVO` 里两个 token 是否都存在；`withAuth` 要求双 token 才能发请求
2. 之前是否重复用了旧 RefreshToken；旧 RefreshToken 刷新一次后就被拉黑
3. RefreshToken 是否超过 7 天/30 天
4. 之前自动刷新是否已经失败过一次：当前失败后不会自动重试，定时链会断
5. 页面是否刷新过：Token 只在内存 Pinia，刷新后登录态丢失

### 8.3 WebSocket 绑定失败

检查：

1. 消息格式是否严格为 `bind|<accessToken>|<appType>`，三段不能多不能少
2. 用的是 AccessToken，不是 RefreshToken
3. Token 是否已进入黑名单
4. Token 里 `appType` 是否和第三段 `appName` 一致
5. 当前连接是否已经绑定其他用户（不允许改绑）

### 8.4 退出后旧 RefreshToken 还能用

确认调用退出接口时前端有没有把 RefreshToken 放在请求体：

```json
{ "refreshToken": "..." }
```

如果只传了 AccessToken，或者手动用空请求体调用，后端只会拉黑 AccessToken，旧 RefreshToken 在过期前仍可尝试刷新。正常前端 `performLogout()` 会从 `userStore.refreshTokenVO.refreshToken` 取出来带上。

---

## 九、当前已知细节与风险

1. **Token 只在 Pinia 内存里**
   - `userStore` 未开启 `persist: true`
   - 页面刷新后登录态直接丢失，虽然后端 JWT 实际没过期
   - 前端没有在启动时自动调用 `/api/user/auto-login` 恢复登录态

2. **自动刷新失败没有兜底**
   - 失败只 `console.error` + reject
   - 没有重试、没有停止后提示、没有自动跳登录页
   - 用户会继续停留在页面上，直到某个接口因为 Token 过期失败

3. **黑名单响应码不总是 401**
   - `GlobalExceptionHandler` 里 `AuthException` 分支设计是 401
   - 但目前实测部分链路中 `AuthException` 被 `RuntimeException` 包装，最终落到 500 兜底
   - 不影响“拦截生效”，但前端如果依赖 HTTP 401 做统一登出，目前不可靠

4. **`RequestContext.getToken()` 对 Header 格式假设很强**
   - 直接 `authorizationHeader.substring(7).trim()`
   - 没校验是否以 `Bearer ` 开头，也没校验长度是否 ≥ 7
   - 如果传了 `Bearer`（长度 6）或格式不对，可能抛非 `AuthException` 的越界异常，最后表现为 500

5. **请求头日志会打印完整 Authorization**
   - `RequestContext.getHeaders()` 里 `log.info("请求头：{}", headers)`
   - 会把 `Authorization` 里的 JWT 原样打进日志，存在日志泄露 Token 的风险

6. **Token 类型不匹配时提示语固定**
   - 不管要求 ACCESS 还是要求 REFRESH，实际不匹配都抛 `REQUIRE_ACCESS_TOKEN`
   - 例如刷新接口传了 AccessToken，提示仍然是“仅允许访问令牌访问业务接口”，语义有点反

7. **`RefreshTokenDTO.expireTime` 是历史遗留字段**
   - DTO 上仍要求 `@NotNull`
   - 当前后端不再使用该字段计算 TTL，而是解析旧 AccessToken 的 `exp`
   - 前端仍然固定传 `60000`，保持兼容

8. **旧黑名单 key 不兼容**
   - 统一前如果 Redis 里已经写过 `jwt:blacklist:access:<token>` 或 `jwt:blacklist:refresh:<token>`，现在的 `isRevoked()` 只查 `jwt:blacklist:<token>`，读取不到旧 key
   - 本地重启/清 Redis 后无影响；如果线上切换，需要留意这段过渡期

9. **WS 已建立连接不会被退出登录强制断开**
   - `ConnectHandler` 只在 bind 时做黑名单校验
   - 已绑定 channel 不会因后续 token 拉黑而自动失效
   - 如果需要“退出即断线”，需要额外在 logout 时通过 `ChannelManager`/Redis 踢掉对应 channel

---

## 十、后续如果要改，优先看这些入口

- **调整有效期**：`JwtTokenUtil.generateAccessToken / generateRefreshToken`、`RefreshTokenVO.setRememberMe`、前端 `PRE_REFRESH_TIME`
- **调整黑名单规则**：`JwtTokenBlacklistService`，所有写/查都必须走它，不要再各自拼 key
- **改鉴权流程**：`JwtCheckAspect`；要特别注意方法上的 `tokenType`
- **改 WebSocket 鉴权**：`ConnectHandler.handleBindMessage` 和前端 `heartbeatStore._sendBindMsg`
- **改前端刷新策略**：`auth.service.js` 的 `refreshUserToken` 和 `useDelayTaskStore.js`

---

## 十一、本文不展开的内容

- 注册/登录接口本身的业务细节（见《注册登录流程.md》）
- 退出登录弹窗与页面跳转
- 注销账号级联删除
- 修改密码/找回密码
- 微服务内部 `@ServiceAuth` 调用鉴权（那是 `x-service-name` 请求头校验，不是 JWT）