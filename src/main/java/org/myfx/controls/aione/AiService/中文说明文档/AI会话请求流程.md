# AI 会话请求流程

> 本文只讲“会话（Session）”本身：会话怎么查、怎么新建、怎么置顶、未读怎么变、怎么删除和复原。
> 消息发送和流式回复的完整流程，见同目录的 `AI对话消息流程.md`。

## 一、会话在系统里的身份

数据库表：`ai_chat_session`

前端使用两个标识：

| 标识 | 类型 | 说明 |
| --- | --- | --- |
| `sessionUuid` | 字符串（标准 UUID v4） | 前端生成和传递，所有会话接口对外使用这个 |
| `sessionId` | Long（雪花 ID） | 数据库主键，后端内部使用 |

后端每次收到会话接口请求，都会先用 `sessionUuid + 当前登录用户ID` 查出 `sessionId`，再做后续操作。

相关字段：

| 字段 | 含义 |
| --- | --- |
| `user_id` | 会话归属用户 |
| `session_uuid` | 对外会话 UUID |
| `session_id` | 主键雪花 ID |
| `chat_title` | 会话标题，默认“新对话” |
| `role_id` | 会话绑定的 AI 角色 ID，默认 1 |
| `status` | 会话激活状态：有活跃/关闭语义 |
| `is_top` / `top_at` | 是否置顶 / 置顶时间戳 |
| `normal_unread_count` | 普通模式未读数 |
| `split_unread_count` | 切分模式未读数 |
| `last_message_content` | 最后一条消息内容，用于会话列表预览 |
| `is_system_session` | 是否系统会话（如“萌芽”） |
| `is_recycle` | 是否在回收站：0 正常，1 已回收 |
| `is_deleted` | 是否系统逻辑删除：0 正常，1 已删除 |

## 二、所有会话接口的共同规则

控制器：`AiService.controller.AiChatSessionController`

统一前缀：

```text
/ai/chat/session
```

共同特点：

1. 全部需要登录：`@CheckJwt`，用户 ID 从登录上下文 `UserContext` 取，不由前端传。
2. 全部配置了 `@AiAppCors`，允许前端跨域。
3. 除正常会话列表外，其余接口基本是 `@RateLimit(seconds = 60, maxCount = 5)`。
4. 除两个列表接口外，其他接口先用 `sessionUuid` 查会话：
   - 校验 `sessionUuid` 非空；
   - 调 `aiChatSessionService.getSessionIdByUUID(sessionUuid)`；
   - 内部按 `session_uuid + user_id + is_recycle = 0 + is_deleted = 0` 查询；
   - 查不到直接返回 `code = 400`，提示“会话不存在”；
   - 这一步同时起到校验会话归属当前用户的作用。

## 三、会话接口总表

| 方法 | 路径 | 作用 | 入参 |
| --- | --- | --- | --- |
| GET | `/ai/chat/session/sessions/normal` | 查正常会话列表 | 无 |
| GET | `/ai/chat/session/sessions/recycle` | 查回收站会话列表 | 无 |
| POST | `/ai/chat/session/{sessionUuid}/top` | 置顶会话 | 路径 `sessionUuid` |
| POST | `/ai/chat/session/{sessionUuid}/untop` | 取消置顶 | 路径 `sessionUuid` |
| POST | `/ai/chat/session/update-unread` | 累加会话未读数 | JSON：`sessionUuid`、`normalUnreadCount`、`splitUnreadCount` |
| POST | `/ai/chat/session/clear-unread` | 清空会话未读数 | JSON：`sessionUuid` |
| POST | `/ai/chat/session/{sessionUuid}/delete` | 删除会话（移入回收站） | 路径 `sessionUuid` |
| POST | `/ai/chat/session/{sessionUuid}/recover` | 从回收站复原会话 | 路径 `sessionUuid` |

注意：控制器里**没有“创建会话”接口**，会话是懒创建的，见下一节。

## 四、创建新对话是怎么进行的

新对话分两类：注册时的默认系统会话、用户主动新建的普通会话。

### 1. 用户主动新建普通会话（前端唯一入口）

前端点击“新建对话”时，**不发建会话请求**，只是本地生成 UUID 并跳到聊天页：

- `src/components/AiSession/chat-header.vue` → `handleWriteClick()`
- `src/components/AiSession/RoleList.vue` → `handleCreateNewChat(item)`

流程：

```text
用户点击新建
  → generateUUID() 生成 sessionUuid
  → 如果是选角色新建：aiRoleStore.setCurrentRoleId(roleId)
  → baseSessionStore.setCurrentSessionUuid(sessionUuid)
  → router.push({ name: 'AiChat' })
  → 跳到空白聊天页，此时数据库里还没有这条会话
```

真正落库发生在用户在这个新会话里**第一次发消息**时：

```text
前端 POST /ai/chat/send 带上新 sessionUuid 和 roleId
  → AiChatController 提交异步任务
  → 流式链路中 SingleActiveSessionAdvisor 调用
  → UpperChatPreCheckServiceImpl.chatPreCheck(userId, sessionUuid, roleId)
       │
       ├─ 用 getSessionIdByUUID(sessionUuid, userId) 查询
       │
       ├─ 查不到（新会话）
       │    → createUserChatSession(userId, sessionUuid, roleId)
       │       1. 关闭该用户所有会话的激活状态（status 置为关闭）
       │       2. 生成雪花 sessionId，标题默认“新对话”，状态 ACTIVE，非系统会话
       │       3. roleId 为空默认 1
       │       4. insertIgnore 插入 ai_chat_session
       │       5. 返回新 sessionId
       │
       └─ 查到了（老会话）
            → checkSessionIsActive(userId, sessionId)
            → 如果未激活：closeAllSessionsByUserId(userId)
              → activateSessionByUserAndSession(userId, sessionId)
```

所以：

- 新会话不会出现在会话列表，直到第一条消息发出后后端才插入数据库；
- 同一用户同一时间只保留一个活跃会话；
- `createUserChatSession` 有 `insertIgnore`，重复调用不会重复创建同一条；
- 前端“新建对话”只是换一个 UUID，不请求后端。

### 2. 用户注册时的默认系统会话

用户注册事件触发：

```text
UserRegisteredEvent
  → UserEventListener.onUserRegisteredBeforeCommit()
  → 只有 AppTypeEnum.AI_CHAT 才执行
  → aiChatSessionService.initChatSessionForUserId(userId)
```

`initChatSessionForUserId` 逻辑：

1. 先查该用户是否已有系统会话（`is_system_session = 1` 且有效）；
2. 已有：直接返回该 sessionId，幂等；
3. 没有：物理删除该用户下所有旧会话，再创建一条系统会话：
   - 标题：`萌芽`
   - 最后消息：`手机版对话`
   - `is_system_session = SYSTEM`
   - 自动生成 `sessionUuid`
   - 雪花 `sessionId`

## 五、查询会话列表

### 1. 正常会话列表

```http
GET /ai/chat/session/sessions/normal
Authorization: Bearer <token>
```

后端：

```text
AiChatSessionController.listUserNormalSessions()
  → UserContext 取 userId
  → aiChatSessionService.listUserAllNormalSessions()
  → Mapper.selectListByUserIdAndIsRecycle(userId, NOT_RECYCLE)
```

SQL 条件：

```sql
WHERE user_id = #{userId}
  AND is_recycle = 0
  AND is_deleted = 0
ORDER BY create_time DESC
```

返回：`AppResponse<List<AiChatSessionVO>>`，包含 `lastMessageContent` 用于列表预览。

### 2. 回收站会话列表

```http
GET /ai/chat/session/sessions/recycle
Authorization: Bearer <token>
```

后端条件：

```sql
WHERE user_id = #{userId}
  AND is_recycle = 1
  AND is_deleted = 0
ORDER BY create_time DESC
```

限流：`60 秒最多 5 次`。

### 3. 前端怎么用

`src/stores/AiChat/baseSessionStore.js`：

```js
fetchUserSessions()
  → 如果 chatList 已有数据就不请求
  → await getUserNormalSessions()
  → GET /ai/chat/session/sessions/normal
  → chatList = 返回数组
  → sessionLastMessage[session.sessionUuid] = session.lastMessageContent
```

列表预览和未读数：

- `DropDownList.vue` / `SessionList.vue` 用 `sessionLastMessage[sessionUuid]` 显示最后一条内容；
- `unReadMessageStore` 用会话未读数显示红点。

## 六、置顶 / 取消置顶

### 1. 置顶

```http
POST /ai/chat/session/{sessionUuid}/top
Authorization: Bearer <token>
```

后端：

```text
getSessionIdFromUuid(sessionUuid) 拿到 sessionId
  → topSession(sessionId)
  → UserContext 取 userId
  → topSessionByUserId(sessionId, userId)
```

逻辑：

1. 按 `sessionId + userId` 查会话，不存在或无权限抛异常；
2. 如果当前 `isTop == 0`：
   - SQL 把 `is_top` 反转成 1，并把 `top_at = 当前毫秒时间戳`；
   - 更新条件带 `is_top = 0` 和 `is_deleted = 0`，防止并发重复改；
3. 如果已经置顶：只打日志，不做操作（幂等）。

### 2. 取消置顶

```http
POST /ai/chat/session/{sessionUuid}/untop
Authorization: Bearer <token>
```

逻辑与置顶对称：

- 仅 `isTop == 1` 时反转成 0，并把 `top_at` 置空；
- 已取消置顶则跳过。

### 3. 前端调用

- 下拉列表：`DropDownList.vue` 的 `handleTopSession(session)` 调用 `topChatSession` / `untopChatSession`，成功后 `baseSessionStore.updateSession(sessionUuid, { isTop, topAt })` 做本地同步；
- 右键菜单：`ContextMenu.vue` 直接改 `currentItem.isTop` / `topAt`。

## 七、未读数更新与清空

### 1. 累加未读数

```http
POST /ai/chat/session/update-unread
Content-Type: application/json
Authorization: Bearer <token>

{
  "sessionUuid": "ce4e20e5-d016-49ac-9410-570816b19042",
  "normalUnreadCount": 1,
  "splitUnreadCount": 5
}
```

注意：接口名叫 `update-unread`，但 Service 实际是**累加**，不是覆盖：

```text
increaseSessionUnreadCount(sessionId, userId, normalUnreadCount, splitUnreadCount)
  → 先查会话校验归属
  → finalNormal = 原 normal + 传入 normal（传 null 则不改该字段）
  → finalSplit  = 原 split  + 传入 split（传 null 则不改该字段）
  → 更新 normal_unread_count / split_unread_count
```

AI 回复完成后，后端也会调用相同语义的累加方法（`ChatMessageStoreServiceImpl.updateAiMessageAndSession()` → `AiChatSessionService.increaseSessionUnreadCount(sessionId, userId, 1, splitUnreadCount)`）。

### 2. 清空未读数

```http
POST /ai/chat/session/clear-unread
Content-Type: application/json
Authorization: Bearer <token>

{
  "sessionUuid": "ce4e20e5-d016-49ac-9410-570816b19042"
}
```

后端调用 `clearSessionUnreadCount(sessionId)`：

- 校验会话属于当前用户；
- 把 `normal_unread_count` 和 `split_unread_count` 同时置 0；
- 影响行数为 0 抛异常。

前端在进入会话或点击会话时调用：

- `AIChatContent.vue`
- `DropDownList.vue`

## 八、删除会话与回收站复原

### 1. 删除会话（移入回收站）

```http
POST /ai/chat/session/{sessionUuid}/delete
Authorization: Bearer <token>
```

后端流程：

```text
getSessionIdFromUuid(sessionUuid)
  → deleteSession(sessionId)
  → UserContext 取 userId
  → deleteSessionByUserId(sessionId, userId)
```

实际逻辑：

1. `selectFullBySessionIdAndUserId` 查询会话，校验存在且属于当前用户；
2. 如果当前 `isRecycle == NOT_RECYCLE`：
   - 调 `toggleRecycleStatusBySessionIdAndUserId(sessionId, userId, NOT_RECYCLE)`；
   - SQL：`SET is_recycle = 1 - is_recycle WHERE session_id = ... AND user_id = ... AND is_recycle = 0 AND is_deleted = 0`；
   - 影响行数必须为 1，否则异常；
3. 如果已经在回收站：打 warn，不重复操作（幂等）。

重点：

- 删除只是 `is_recycle = 1`，**不是物理删除，也不是 is_deleted=1**；
- 删除后该 `sessionUuid` 在正常查询中查不到（`getSessionIdByUUID` 带 `is_recycle=0`），所以再拿它调置顶/未读等接口会返回 400 会话不存在；
- 删除接口不会修改 `status`（是否活跃）。

前端流程：

- `DropDownList.vue` → `handleDeleteSession(session)`：
  - 确认弹窗；
  - `await deleteChatSession(sessionUuid)`；
  - `session.isDeleted = 1`；
  - `chatDomainStore.deleteSessionByUuid(sessionUuid)` 从当前会话列表 UI 移除；
- `ContextMenu.vue` → “从对话列表删除”：
  - 提示“删除后，可以在回收站恢复”；
  - 调 `deleteChatSession(sessionUuid)`；
  - 同样本地标记删除并移除。

### 2. 从回收站复原

```http
POST /ai/chat/session/{sessionUuid}/recover
Authorization: Bearer <token>
```

逻辑：

1. 校验会话归属；
2. 仅当 `isRecycle == RECYCLED` 时：
   - 调 `toggleRecycleStatusBySessionIdAndUserId(sessionId, userId, RECYCLED)`；
   - 条件 `is_recycle = 1` 时反转回 0；
3. 如果本来不在回收站：打 warn，不做操作。

### 3. 回收站相关现状

- 后端已提供：`/sessions/recycle` 查询列表、`/{sessionUuid}/recover` 复原；
- 前端已封装 API / service：
  - `listUserDeletedSessionsApi`
  - `recoverChatSessionApi`
  - `getUserDeletedSessions()`
  - `recoverChatSession()`
- 但当前页面组件里没有搜索到调用回收站列表和复原的 UI 入口（例如没有页面调用 `getUserDeletedSessions` / `recoverChatSession`），目前前端只接了“删除移入回收站”，回收站页面还没接；
- Service 里还有一个 `manualDeleteRecycleSession(sessionId)` 用于物理删除回收站会话，但当前控制器没有暴露对应 HTTP 接口；另外 `batchRecycleSessions` 被 `UpperAiRoleSessionMapServiceImpl` 内部调用。

## 九、一次完整的新建 → 使用 → 删除时序

```text
1. 用户点“新建对话”
   → 前端生成 sessionUuid
   → 只设置当前 sessionUuid，跳到空白页

2. 用户输入“你好”点击发送
   → POST /ai/chat/send { sessionUuid, roleId, message }
   → 后端异步任务中 SingleActiveSessionAdvisor
   → UpperChatPreCheckServiceImpl.chatPreCheck()
   → getSessionIdByUUID 查不到
   → createUserChatSession()
        → 关闭用户其它会话
        → 插入新会话（标题“新对话”，is_recycle=0, is_deleted=0）
   → 后续消息落库、更新 last_message_content、累加未读数

3. 前端查会话列表
   → GET /ai/chat/session/sessions/normal
   → 返回新会话（按 create_time DESC）
   → 显示标题/最后消息/未读数

4. 点击会话 / 进入聊天页
   → POST /ai/chat/session/clear-unread
   → normal_unread_count、split_unread_count 清零

5. 长按或右键会话
   → 置顶：POST /{sessionUuid}/top
   → 取消置顶：POST /{sessionUuid}/untop

6. 删除会话
   → POST /{sessionUuid}/delete
   → is_recycle 变成 1
   → 前端从列表移除
   → 数据仍在数据库，只是正常列表查不到

7. 如果以后接回收站
   → GET /ai/chat/session/sessions/recycle 查回收站
   → POST /{sessionUuid}/recover 复原
```

## 十、容易混淆的点

1. **没有单独的“创建会话”接口**：前端只是生成本地 UUID，后端在第一条消息到达时懒创建。
2. **消息发送接口不是会话接口**：`POST /ai/chat/send` 在 `AiChatController`，不在 `AiChatSessionController`。
3. **删除会话不是物理删除**：只是把 `is_recycle` 改为 1，可在回收站复原。
4. **update-unread 实际是累加**：传 `null` 不修改对应字段，不是直接覆盖。
5. **所有按 sessionUuid 操作的接口都要求会话未回收、未删除**：已删除会话只能先 `recover` 才能再操作。
6. **同一用户同时只有一个活跃会话**：创建或激活会话时会关闭其它会话。
7. **会话列表顺序**：后端 SQL 当前固定 `ORDER BY create_time DESC`，置顶排序如果页面要排在最前，需要前端或后续 SQL 再接 `is_top` 排序逻辑。