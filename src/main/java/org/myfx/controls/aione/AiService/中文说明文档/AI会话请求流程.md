# AI 会话请求流程

> 本文只讲“会话（Session）”本身：会话怎么查、怎么新建、怎么置顶、怎么删除。
> 消息发送和流式回复的完整流程，见同目录的 `AI对话消息流程.md`。
> 说明：未读消息计数、回收站、会话复原相关接口与逻辑已从后端移除，删除会话改为物理删除。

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
| `status` | 会话激活状态：有活跃/关闭语义；同一用户仅允许一条 ACTIVE |
| `is_top` / `top_at` | 是否置顶 / 置顶时间戳 |
| `last_message_content` | 最后一条消息内容，用于会话列表预览 |
| `is_system_session` | 是否系统会话（如“萌芽”）；同一用户仅允许一条系统会话 |
| `system_user_id` / `active_user_id` | MySQL 生成列，分别用于数据库层保证“每用户最多一条系统会话 / 一条 ACTIVE 会话”；匿名会话（`user_id = 0`）不参与唯一约束 |

代码与建表脚本中会话表已不再有 `is_recycle`、`is_deleted` 字段：删除会话时直接删除数据库记录，同时删除该会话关联的消息、系统提示词、关键词。注意：已存在的 MySQL 表不会因为改了脚本就自动删列或清理旧数据，需要手工迁移。

另外，虽然删除已改为物理删除，`AiChatSessionServiceImpl` 里仍保留了 `listUserAllNormalSessions`、`selectListByUserId` 这类旧命名，但它们已不再带任何回收站/逻辑删除过滤条件。

## 二、所有会话接口的共同规则

控制器：`AiService.controller.AiChatSessionController`

统一前缀：

```text
/ai/chat/session
```

共同特点：

1. 全部需要登录：`@CheckJwt`，用户 ID 从登录上下文 `UserContext` 取，不由前端传。
2. 全部配置了 `@AiAppCors`，允许前端跨域。
3. 列表接口为 `maxCount = 20`，其余接口基本是 `@RateLimit(seconds = 60, maxCount = 5)`。
4. 除列表接口外，其他接口先用 `sessionUuid` 查会话：
   - 校验 `sessionUuid` 非空；
   - 调 `aiChatSessionService.getSessionIdByUUID(sessionUuid)`；
   - 内部按 `session_uuid + user_id` 查询；
   - 查不到直接返回 `code = 400`，提示“会话不存在”；
   - 这一步同时起到校验会话归属当前用户的作用。

## 三、会话接口总表

| 方法 | 路径 | 作用 | 入参 |
| --- | --- | --- | --- |
| GET | `/ai/chat/session/sessions/normal` | 查当前用户会话列表 | 无 |
| GET | `/ai/chat/session/system` | 纯查询当前用户的唯一系统会话（不区分活跃/关闭，不新建、不切换） | 无 |
| POST | `/ai/chat/session/active/clear` | 登录后进入空白新对话页：清空当前用户全部活跃状态，不选中任何会话 | 无 |
| POST | `/ai/chat/session/{sessionUuid}/activate` | 将指定会话切换为当前唯一活跃会话（点击历史会话时用） | 路径 `sessionUuid` |
| POST | `/ai/chat/session/{sessionUuid}/top` | 置顶会话 | 路径 `sessionUuid` |
| POST | `/ai/chat/session/{sessionUuid}/untop` | 取消置顶 | 路径 `sessionUuid` |
| POST | `/ai/chat/session/{sessionUuid}/delete` | 物理删除会话 | 路径 `sessionUuid` |

已移除的接口：

- `GET /ai/chat/session/sessions/recycle`
- `POST /ai/chat/session/{sessionUuid}/recover`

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

1. 先查该用户是否已有系统会话（`is_system_session = 1`，**不限制 `status`**）；
2. 已有：直接返回该 sessionId，幂等；
3. 没有：物理删除该用户下所有旧会话及关联的消息、系统提示词、关键词，再创建一条系统会话：
   - 标题：`萌芽`
   - 最后消息：`手机版对话`
   - `is_system_session = SYSTEM`
   - 自动生成 `sessionUuid`
   - 雪花 `sessionId`
4. 数据库通过 `uk_user_system_session` 保证每个用户最多一条系统会话。

### 3. 登录后的默认状态 / 进入历史会话

前端登录成功后进入**空白新对话页**，不选中任何已有会话，也不自动打开“萌芽”：

```http
POST /ai/chat/session/active/clear
```

后端 `clearActiveSessions()` 行为：

1. 将当前用户所有会话置为 `CLOSED`；
2. **不创建新会话，不选中任何会话**；
3. 前端拉取会话列表供用户进入历史会话，并在本地生成一个新的会话 UUID 作为输入目标；
4. 用户发送第一条消息时，消息链路按这个新 UUID 创建新对话并设为唯一活跃会话。

如果用户点击侧边栏里的历史会话（包括“萌芽”），前端调用：

```http
POST /ai/chat/session/{sessionUuid}/activate
```

后端关闭其他会话并仅将目标会话设为 ACTIVE；成功后前端同步本地列表状态。

`GET /ai/chat/session/system` 保持纯查询：不创建、不切换、不影响当前普通会话；系统会话当前即使为 CLOSED 也会正常返回。

## 五、查询会话列表

```http
GET /ai/chat/session/sessions/normal
Authorization: Bearer <token>
```

后端：

```text
AiChatSessionController.listUserNormalSessions()
  → UserContext 取 userId
  → aiChatSessionService.listUserAllNormalSessions()
  → Mapper.selectListByUserId(userId)
```

SQL：

```sql
SELECT *
FROM ai_chat_session
WHERE user_id = #{userId}
ORDER BY create_time DESC
```

返回：`AppResponse<List<AiChatSessionVO>>`，包含 `lastMessageContent` 用于列表预览，`isSystemSession` 标识系统会话（`SYSTEM` / `NON_SYSTEM`）。

### 前端怎么用

`src/stores/AiChat/baseSessionStore.js`：

```js
fetchUserSessions()
  → 如果 chatList 已有数据就不请求
  → await getUserNormalSessions()
  → GET /ai/chat/session/sessions/normal
  → chatList = 返回数组
  → sessionLastMessage[session.sessionUuid] = session.lastMessageContent
```

列表预览：

- `DropDownList.vue` / `SessionList.vue` 用 `sessionLastMessage[sessionUuid]` 显示最后一条内容。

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
   - 更新条件带 `is_top = 0`，防止并发重复改；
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

## 七、删除会话（物理删除）

```http
POST /ai/chat/session/{sessionUuid}/delete
Authorization: Bearer <token>
```

后端流程：

```text
getSessionIdFromUuid(sessionUuid)
  → aiChatSessionService.deleteSession(sessionId)
  → UserContext 取 userId
  → deleteSessionByUserId(sessionId, userId)
  → deleteSessionCascade(sessionId, userId)
```

实际逻辑（同一事务内）：

1. 按 `session_id + user_id` 删除 `ai_chat_session` 记录；
   - 删除行数为 0：抛出“会话不存在或无操作权限”；
2. 删除 `ai_chat_message` 中该 `session_id + user_id` 的所有消息；
3. 删除 `ai_chat_session_system_prompt` 中该 `session_id + user_id` 的所有系统提示词；
4. 删除 `ai_chat_keyword` 中该 `session_id + user_id` 的所有关键词；
5. 提交事务。任一步异常全部回滚。

说明：

- 删除是物理删除，**删除后不可恢复**；
- 删除后该 `sessionUuid` 在 `ai_chat_session` 中已不存在，再拿它调置顶等接口会返回 400 会话不存在；
- `ai_chat_session.session_uuid` 唯一约束不再被已删除会话占用；如果前端还用旧 `sessionUuid` 发消息，会被当作新会话重新插入；
- 系统会话“萌芽”在删除接口中已做保护：`is_system_session = 1` 时返回 400“系统会话不可删除”，无法通过该接口删除；
- 当前 `deleteSession`、`batchDeleteSessions`、`deleteAllForAccountCancel` 都带事务；`deleteSession` 内部调用的 `deleteSessionByUserId` 虽然也有事务注解，但因为同类内部调用不会走代理，实际由外层 `deleteSession` 的事务兜底。

### 其他删除场景

- **角色聊天记录清理**：`UpperAiRoleSessionMapServiceImpl.deleteRoleChatRecords()` 解绑角色后，按 `sessionUuids` 查出会话ID，调用 `batchDeleteSessions(userId, sessionIds)`，逐个物理删除会话及关联数据。
- **账号注销**：`UserEventListener.onUserCanceledBeforeCommit()` 调用 `deleteAllForAccountCancel(userId)`，物理删除该用户所有会话、消息、系统提示词、关键词。
- **注册初始化清理旧数据**：`initChatSessionForUserId()` 在未找到有效系统会话时，同样会物理删除该用户所有会话及关联数据后重建系统会话。

前端删除流程：

- `DropDownList.vue` → `handleDeleteSession(session)`：
  - 确认弹窗；
  - `await deleteChatSession(sessionUuid)`；
  - `session.isDeleted = 1`；
  - `chatDomainStore.deleteSessionByUuid(sessionUuid)` 从当前会话列表 UI 移除；
- `ContextMenu.vue` → “从对话列表删除”：
  - 弹窗提示删除；
  - 调 `deleteChatSession(sessionUuid)`；
  - 同样本地标记删除并移除。

前端旧的回收站/复原封装（`listUserDeletedSessionsApi`、`recoverChatSessionApi`、`getUserDeletedSessions`、`recoverChatSession`）后端已无对应接口，属于过时封装。

## 八、一次完整的新建 → 使用 → 删除时序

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
        → 插入新会话（标题“新对话”）
   → 后续消息落库、更新 last_message_content

3. 前端查会话列表
   → GET /ai/chat/session/sessions/normal
   → 返回该用户所有会话（按 create_time DESC）
   → 显示标题/最后消息

4. 长按或右键会话
   → 置顶：POST /{sessionUuid}/top
   → 取消置顶：POST /{sessionUuid}/untop

5. 删除会话
   → POST /{sessionUuid}/delete
   → 物理删除会话行 + 该会话的消息 + 系统提示词 + 关键词
   → 前端从列表移除
   → 不可恢复
```

## 九、容易混淆的点

1. **没有单独的“创建会话”接口**：前端只是生成本地 UUID，后端在第一条消息到达时懒创建。
2. **消息发送接口不是会话接口**：`POST /ai/chat/send` 在 `AiChatController`，不在 `AiChatSessionController`。
3. **删除会话是物理删除**：会话行、消息、系统提示词、关键词一起删，没有回收站，也没有复原接口。
4. **会话表不再有 `is_deleted` / `is_recycle` 字段**：所有会话列表和查询都不再带这两个过滤条件。
5. **同一用户同时只有一个活跃会话**：创建或激活会话时会关闭其它会话，数据库用 `uk_user_active_session` 兜底保证。
6. **会话列表顺序**：后端 SQL 按 `create_time DESC`，置顶排序由前端 `softSession.js` 的 `sortChatList()` 处理。
7. **系统会话唯一**：每个用户最多一条“萌芽”，数据库用 `uk_user_system_session` 保证；`GET /system` 纯查询，不创建也不切换。
8. **登录默认进入空白新对话页**：登录后调用 `POST /active/clear` 清空活跃状态，不选中任何历史会话；发送第一条消息才创建新对话，点击历史会话才显式调用 `/activate`。