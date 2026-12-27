# AI 角色机制说明

> 范围：后端当前代码中，AI 角色（`ai_role`）如何创建、初始化、绑定用户、关联会话、注入聊天人设，以及角色头像、角色清理和当前尚未闭环的部分。
>
> 依据代码：`AiService/controller/AiRoleController.java`、`AiService/entity/ai_chat_db/AiRole.java`、`AiService/entity/ai_chat_db/UserAiRoleBind.java`、`AiService/service/base/ai_chat_db/impl/AiRoleServiceImpl.java`、`AiService/service/base/ai_chat_db/impl/UserAiRoleBindServiceImpl.java`、`AiService/service/upper/impl/UpperAiRoleSessionMapServiceImpl.java`、`AiService/service/base/ai_chat_db/impl/AiChatSessionServiceImpl.java`、`AiService/service/upper/impl/UpperChatPreCheckServiceImpl.java`、`AiService/service/facade/impl/ChatTaskServiceImpl.java`、`AiService/aiClient/advisor/PersonaFillAdvisor.java`、`AiService/aiClient/advisor/SingleActiveSessionAdvisor.java`、`ServiceCommon/event/listener/UserEventListener.java`、`ServiceCommon/service/upper/ImageUploadServiceImpl.java`、`src/main/resources/mybatis/mapper/AiService/ai_chat_db/AiRoleMapper.xml`、`UserAiRoleBindMapper.xml`、`src/main/resources/sql/AiService/ai_chat_schema.sql`、`src/main/resources/sql_backup/初始化Sql.sql`、`src/main/resources/application.properties`。
>
> 说明：本文只记录当前代码事实，不把“有 Service 方法”“表里设计了这个字段”当成已经对外可用。当前对外暴露的角色接口只有新增和查询我的角色两个。

---

## 一、先看结论

1. **角色本体存在 `ai_role` 表**，用户和角色是多对多关系，存在 `user_ai_role_bind` 表；会话通过 `ai_chat_session.role_id` 指向角色，数据库默认值是 `1`。
2. **新用户注册时固定绑定 `role_id = 1`**：`UserAiRoleBindServiceImpl.initUserRoleBind()` 写死 `bind.setRoleId(1)`，和用户主表初始化在同一个主事务里提交。
3. **注册时创建的系统会话默认也是角色 `1`**：`initChatSessionForUserId()` 没有显式写 `roleId`，靠 `AiChatSessionMapper.xml` 的 `insertIgnore` 里 `IFNULL(#{roleId}, 1)` 兜底。
4. **当前对外角色接口只有两个**：
   - `POST /ai/role/add`：新增角色（multipart，可选头像）。
   - `GET /ai/role/my/list`：查询当前用户绑定的角色。
5. **新增角色不会自动绑定到创建者**：`addAiRole()` 只插入 `ai_role`，没有写 `user_ai_role_bind`。而 `/ai/role/my/list` 是按绑定表查的，所以新角色创建成功后，默认不会出现在“我的角色”列表里，除非额外写入绑定关系。
6. **聊天时角色人设只取 `ai_role.persona_core`**：`PersonaFillAdvisor` 按 `roleId` 查角色，把 `persona_core` 塞进 `ChatInformationDTO.persona`，再由 `PromptTemplateRenderAdvisor` 渲染成 SystemMessage 里的“人物设定”。
7. **`personaTone`、`roleStatus`、`visibleScope` 当前只存不用**：聊天提示词没有读取语气风格，角色查询也没有按草稿/发布、私有/公开做过滤；`worldview_setting` 只在建表 SQL 里有，实体类/DTO/VO 都没有映射。
8. **角色不存在时不会报错，但人设为空**：`PersonaFillAdvisor` 查到 `null` 就把 `persona` 置空，模板中的“人物设定”段落会被 Mustache 条件块跳过；聊天会继续跑，只是没有该角色的人设。
9. **角色头像采用“数据库存相对路径，实体返回网络 URL”的方式**：上传成功时实体 setter 会截掉物理存储前缀；查询时 getter 会拼上 `/api/resources/ai-role-avatars`。头像上传失败不会阻止角色创建，只会记日志跳过。
10. **角色的修改、删除、解绑和按角色清理聊天记录目前没有对外 Controller**：`AiRoleService.updateAiRole()`、`AiRoleMapper.deleteById()`、`UpperAiRoleSessionMapServiceImpl.deleteRoleChatRecords()` 都存在，但当前没有 HTTP 入口调用它们。

---

## 二、数据模型与关系

### 2.1 三张核心表

```text
                    ┌──────────────────────────────┐
                    │           ai_role            │
                    │ role_id (PK, 自增)            │
                    │ role_code (UNIQUE)           │
                    │ name / role_desc             │
                    │ persona_core / persona_tone  │
                    │ avatar_path                  │
                    │ create_user_id               │
                    │ role_status / visible_scope  │
                    └──────────────┬───────────────┘
                                   │ 1
                                   │
                                   │ N
                    ┌──────────────▼───────────────┐
                    │      user_ai_role_bind       │
                    │ id (PK)                      │
                    │ user_id (UNIQUE + role_id)   │
                    │ role_id                      │
                    └──────────────┬───────────────┘
                                   │ 用户与角色多对多绑定
                                   │
                    ┌──────────────▼───────────────┐
                    │      ai_chat_session         │
                    │ session_id (PK)              │
                    │ user_id                      │
                    │ role_id (DEFAULT 1)          │
                    │ session_uuid / status ...    │
                    └──────────────────────────────┘
```

### 2.2 `ai_role` 字段

定义在 `src/main/resources/sql/AiService/ai_chat_schema.sql`，实体类是 `AiService/entity/ai_chat_db/AiRole.java`。

| 字段 | 类型/约束 | 含义 | 当前是否实际参与聊天 |
| --- | --- | --- | --- |
| `role_id` | `int` 自增主键 | 角色 ID | 是，聊天/会话/绑定都用它关联 |
| `role_code` | `varchar(50)` NOT NULL，唯一索引 `uk_role_code` | 角色编码，例如 `DEEPSEEK_AI`、`AFTER_SALE` | 否，只用于查询/识别，不进入提示词 |
| `name` | `varchar(50)` NOT NULL | 角色展示名 | 否，前端展示用；不进提示词 |
| `role_desc` | `varchar(255)` | 角色简介 | 否，前端展示用；不进提示词 |
| `persona_core` | `text` NOT NULL | 人设核心定义 | **是，当前唯一进入 SystemMessage 的角色字段** |
| `persona_tone` | `varchar(50)` DEFAULT `'normal'` | 语气风格（normal/gentle/active/serious） | 否，只存储和返回 |
| `worldview_setting` | `text` NULL | 世界观设定（建表 SQL 有） | 否；实体类没有该字段，当前读写都不会带上 |
| `avatar_path` | `varchar(255)` DEFAULT `''` | 头像相对路径 | 否，仅前端头像展示用 |
| `create_user_id` | `bigint` NOT NULL | 创建人用户 ID | 否，暂无基于创建人的权限校验 |
| `role_status` | `tinyint(1)` NOT NULL DEFAULT 0 | 0 草稿 / 1 已发布 | 否，查询不过滤 |
| `visible_scope` | `tinyint(1)` NOT NULL DEFAULT 0 | 0 私有 / 1 公开 | 否，查询不过滤 |
| `create_time` / `update_time` | `datetime` | 创建/更新时间 | 否，仅记录 |

> 注意：实体类 `AiRole` 的字段到 `visibleScope`、`createTime`、`updateTime` 为止，没有 `worldviewSetting`；`AiRoleAddDTO` 和 `AiRoleVO` 也没有该字段。即使数据库表有这一列，当前 Java 读写链路也不会使用它。

### 2.3 `user_ai_role_bind` 字段

| 字段 | 约束 | 含义 |
| --- | --- | --- |
| `id` | `bigint` 主键 | 绑定记录 ID；业务层用 `SnowflakeGenerator.generateId()` 手动赋值 |
| `user_id` | `bigint` NOT NULL | 用户 ID |
| `role_id` | `int` NOT NULL | 角色 ID |
| `create_time` | `datetime` 默认当前时间 | 绑定时间 |

唯一索引：`uk_user_role (user_id, role_id)`，防止同一用户重复绑定同一角色。

### 2.4 `ai_chat_session.role_id`

- 字段：`role_id INT DEFAULT 1 NULL COMMENT 'AI角色ID，关联角色表（默认值1）'`
- 每条会话最多绑定一个角色；一个角色可以对应多条会话。
- 当前聊天请求本身也会携带 `roleId`，详见第四节。

---

## 三、角色相关业务流程

### 3.1 注册时的默认初始化

入口：`UserEventListener.onUserRegisteredBeforeCommit()`，监听 `UserRegisteredEvent`，使用 `@TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)`。

```text
用户注册主事务（创建 user 主表）
   │
   ▼ TransactionPhase.BEFORE_COMMIT
UserEventListener.onUserRegisteredBeforeCommit()
   │
   ├─ initChatSessionForUserId(userId)
   │     → 创建“手机版对话”系统会话
   │     → ai_chat_session.role_id 由 SQL IFNULL(#{roleId}, 1) 落为 1
   │
   ├─ userProfileService.addUserProfile(userId, appType)
   │
   ├─ userAiRoleBindService.initUserRoleBind(userId)
   │     → 构造 UserAiRoleBind(id=雪花ID, userId=userId, roleId=1)
   │     → 插入 user_ai_role_bind
   │
   ├─ aiConfigService.initConfig(userId)
   ├─ aiTokenTransactionService.initUserTokenBalance(userId)
   └─ aiUserPointBalanceService.initAiUserPointBalance(userId)
        │
        ▼ 主事务提交
```

关键点：

1. **固定绑定角色 1**：`UserAiRoleBindServiceImpl.initUserRoleBind()` 中明确写死 `bind.setRoleId(1)`，不是查“默认角色”，也不是按角色编码找。
2. **同一主事务**：任一初始化步骤抛异常，都会让注册主事务回滚，不会留下“用户创建了但角色绑定没有”的半初始化状态。
3. **强依赖角色 1 预先存在**：`ai_chat_schema.sql` 只有建表 DDL，没有 `INSERT INTO ai_role` 的种子数据；默认角色数据在 `src/main/resources/sql_backup/初始化Sql.sql`。如果新库只执行了 `ai_chat_schema.sql` 而没导入角色 1，`user_ai_role_bind` 仍可能插入成功（表本身没有外键约束），但后续查角色会查不到。

`sql_backup/初始化Sql.sql` 里能看到的内置角色包括：

| 角色编码 | 名称 | 备注 |
| --- | --- | --- |
| `DEEPSEEK_AI` | DeepSeek专业AI助手 | 初始化数据中的第一个角色，通常对应 `role_id = 1` |
| `MENGYA_AI` | 萌牙可爱陪伴AI | 内置陪伴型角色 |
| `AQNU_MALE_TECH_STUDENT` | 裴阳学长 | 带 `worldview_setting` 数据的角色；当前 Java 实体不映射该字段 |

> 当前代码没有“按角色编码自动查默认角色”的逻辑；`initUserRoleBind()` 只认 `role_id = 1`。所以部署新库时，需要先保证 `ai_role` 中存在 ID 为 1 的角色。

### 3.2 新增 AI 角色

接口：`POST /ai/role/add`

- Controller：`AiRoleController.addAiRole()`
- 请求类型：`multipart/form-data`
- 鉴权/限流：`@CheckJwt`，`@RateLimit(seconds = 60, maxCount = 10)`
- 请求 part：
  - `aiRoleDTO`：JSON（`AiRoleAddDTO`）
  - `roleAvatar`：可选图片文件

`AiRoleAddDTO` 字段：

| 字段 | 说明 |
| --- | --- |
| `name` | 角色名称 |
| `roleDesc` | 角色简介 |
| `personaCore` | 人设核心定义 |
| `personaTone` | 语气风格，可为空 |
| `roleStatus` | 0 草稿 / 1 已发布 |
| `visibleScope` | 0 私有 / 1 公开 |

`AiRoleServiceImpl.addAiRole()` 实际执行顺序：

```text
1. Assert addDTO 非空
2. BeanUtil.copyProperties(addDTO, aiRole)
3. 自动生成角色编码：roleCode = "AGENT_" + System.currentTimeMillis()
4. 从 UserContext 取 userId，写入 createUserId
5. 如果 roleAvatar 非空：
      - 文件 > 2MB：只打 warn，跳过上传
      - 否则调用 imageUploadService.uploadAiRoleAvatar(roleAvatar, userId)
      - 上传成功：aiRole.setAvatarPath(avatarPath)
      - 上传抛异常：catch 住，打 error 日志，不影响角色创建
6. 校验：roleCode 非空、name 有文本、roleDesc 有文本、personaCore 非空
7. aiRoleMapper.insert(aiRole)
8. Controller 返回 AppResponse.success(null, "AI角色新增成功")
```

需要注意的代码事实：

- **接口不返回新角色 ID**：成功响应中的 `data` 是 `null`，客户端拿不到刚插入的 `role_id`。
- **没有自动绑定**：`addAiRole()` 只写 `ai_role`，没有写 `user_ai_role_bind`。
- **没有重名校验**：只靠数据库 `role_code` 唯一；`name` 允许重复。
- **`roleCode` 用毫秒时间戳生成**：同一毫秒内并发新增可能出现相同 `role_code`，会撞 `uk_role_code`。
- **参数校验不完整**：DTO 上标了 `roleStatus`、`visibleScope` 必填，但服务层没有显式 `Assert` 这两个字段；它们最终由 `ai_role` 表的 `NOT NULL` 约束兜底。`personaCore` 只校验 `notNull`，空字符串能通过。
- **头像失败是静默的**：前端会收到“AI角色新增成功”，但可能实际没有头像。

### 3.3 查询“我的 AI 角色”

接口：`GET /ai/role/my/list`

- Controller：`AiRoleController.getMyAiRoleList()`
- 鉴权/限流：`@CheckJwt`，`@RateLimit(seconds = 60, maxCount = 20)`

执行流程：

```text
getMyAiRoleList()
  │
  ├─ userAiRoleBindService.getMyUserAiRoleBindList()
  │     └─ UserContext 取当前 userId
  │        → userAiRoleBindMapper.selectListByUserId(userId)
  │
  └─ 遍历每个绑定关系 bind：
         ├─ aiRoleService.getByRoleId(bind.getRoleId())
         │     └─ aiRoleMapper.selectById(roleId)
         ├─ new AiRoleVO()
         ├─ BeanUtils.copyProperties(aiRole, aiRoleVO)
         └─ 加入返回列表
```

返回对象 `AiRoleVO` 字段：

```text
roleId, name, roleDesc, personaCore, personaTone, avatarPath,
createUserId, roleStatus, visibleScope, createTime, updateTime
```

代码事实和边界：

1. **数据源是绑定表，不是 `ai_role.create_user_id`**：用户能看到哪些角色，取决于 `user_ai_role_bind` 中有哪些 `role_id`。
2. **`AiRoleVO` 不返回 `roleCode`**：虽然实体和表里有，但 VO 没有这个字段。
3. **没有过滤 `roleStatus` / `visibleScope`**：绑定关系里有的角色，不管草稿/已发布、私有/公开，都会返回。
4. **循环查库（N+1）**：先查一次绑定列表，再对每个 `roleId` 调一次 `getByRoleId()`。
5. **没有空值保护**：如果绑定表里有一条指向已不存在角色的记录，`aiRole` 为 `null`，`BeanUtils.copyProperties(aiRole, aiRoleVO)` 会抛异常，导致整个列表请求失败。
6. **`AiRoleService.getMyRoleList()` 不是这个接口用的方法**：这个方法按 `create_user_id` 查创建过的角色，目前 Controller 没有调用它；实际 `/my/list` 走的是绑定关系。
7. **新建角色默认不在这里出现**：因为 `POST /ai/role/add` 不写绑定表，所以没有额外插入 `user_ai_role_bind` 时，新角色不会出现在 `/ai/role/my/list`。

### 3.4 更新、删除、解绑与清理（当前状态）

相关代码存在，但当前没有 HTTP Controller 调用：

| 能力 | 代码位置 | 实际行为 | 是否对外可用 |
| --- | --- | --- | --- |
| 更新角色 | `AiRoleServiceImpl.updateAiRole(AiRole)` + `AiRoleMapper.updateById` | 按 `role_id` 动态更新非空字段，`update_time = CURRENT_TIMESTAMP` | 否，无 Controller |
| 删除角色本体 | `AiRoleMapper.deleteById(roleId)` | 物理删除 `ai_role` 记录 | 否，无 Service 调用/无 Controller |
| 解绑用户角色 | `UserAiRoleBindServiceImpl.unbindUserAiRole(userId, roleId)` | 删除 `user_ai_role_bind` 中对应绑定，不删角色，也不删会话 | 否，无 Controller（仅被清理服务调用） |
| 按角色清理聊天记录 | `UpperAiRoleSessionMapServiceImpl.deleteRoleChatRecords(roleId, sessionUuids)` | `@Transactional`：1）解绑当前用户与角色；2）按 sessionUuids 查当前用户的会话 ID；3）逐个物理删除会话及其关联数据；**角色本体保留** | 否，无 Controller |

`deleteRoleChatRecords()` 的删除范围来自 `AiChatSessionServiceImpl.batchDeleteSessions()` → `deleteSessionCascade()`：物理删除会话及其关联消息、系统提示词、关键词等会话数据；它不删除 `ai_role` 记录，也不删除其他用户的同角色会话。

---

## 四、聊天链路中的角色机制

### 4.1 发送接口里的 `roleId`

接口：`POST /ai/chat/send`

- 请求体：`AiChatDTO`
- `roleId`：可选，`@Schema` 说明为空默认使用 1，没有 Bean Validation 校验。
- `AiChatController.sendChatMessage()` 会把 `userId` 从 `UserContext` 写入 DTO，但**不主动填 `roleId`**。

随后进入 `ChatTaskServiceImpl.addAiChatTaskToQueue()`：

```java
Integer roleId = aiChatDTO.getRoleId();
if (roleId == null) roleId = 1;

AiChatQueueTask task = new AiChatQueueTask();
task.setRoleId(roleId);
```

队列任务 `AiChatQueueTask` 保存 `roleId`；任务调度时重新拼回 `AiChatDTO`，再交给 `FluxChatServiceImpl`。

```text
POST /ai/chat/send
  └─ AiChatDTO.roleId（可为空）
       └─ ChatTaskServiceImpl.addAiChatTaskToQueue()
            └─ roleId == null ? 1 : roleId
                 └─ Redis 队列 / AiChatQueueTask.roleId
                      └─ 调度时写回 AiChatDTO.roleId
                           └─ FluxChatServiceImpl 组装 ChatInformationDTO.roleId
```

### 4.2 会话如何绑定角色

`SingleActiveSessionAdvisor`（order = 0）在每次聊天流开始前调用：

```java
Integer roleId = chatInfoDTO.getRoleId();
Long validSessionId = upperChatPreCheckService.chatPreCheck(userId, originalSessionUuid, roleId);
chatInfoDTO.setSessionId(validSessionId);
```

`UpperChatPreCheckServiceImpl.chatPreCheck()`：

```text
入参：userId, sessionUuid, roleId
  │
  ├─ roleId == null → roleId = 1
  │
  ├─ 按 sessionUuid + userId 查 sessionId
  │
  ├─ sessionId == null（新会话）
  │     └─ createUserChatSession(userId, sessionUuid, roleId)
  │           ├─ closeAllSessionsByUserId(userId)
  │           ├─ buildDefaultChatSession(userId, null)
  │           ├─ session.setRoleId(roleId)
  │           ├─ session.setIsSystemSession(NON_SYSTEM)
  │           └─ aiChatSessionMapper.insertIgnore(session)
  │                 └─ SQL: IFNULL(#{roleId}, 1)
  │
  └─ sessionId != null（已存在会话）
        └─ 只检查/激活会话
          不会调用 setRoleId，不会更新 ai_chat_session.role_id
```

由此得到几个实际行为：

1. **新建普通会话**：把当前请求的 `roleId`（为空则 1）写进 `ai_chat_session.role_id`。
2. **已存在会话**：`chatPreCheck()` 只负责校验/激活，**不会把会话的 `role_id` 改成请求里的新值**。
3. **注册时创建的系统会话**：通过 `insertIgnore` 的 `IFNULL(#{roleId}, 1)` 落为角色 1。
4. **本轮流式任务使用谁的人设**：当前任务的 `ChatInformationDTO.roleId` 来自 `AiChatDTO.roleId`，也就是本轮请求/队列任务里带的 `roleId`；即使会话表里的 `role_id` 是旧值，本轮仍按请求任务里的 `roleId` 查人设。
5. **重新生成**：`ChatTaskServiceImpl.addRegenerateTaskToQueue()` 不使用请求里的角色，而是从会话取：
   ```java
   task.setRoleId(session.getRoleId() == null ? 1 : session.getRoleId());
   ```
   所以“发送时请求带了新 roleId，但会话表里还是旧 roleId”的情况下，重新生成会按会话表里的旧角色生成。

### 4.3 人设如何进入 Prompt

核心类：`PersonaFillAdvisor`，`getOrder() = 5`，位于 `SingleActiveSessionAdvisor(0)` 之后、`PromptTemplateRenderAdvisor(30)` 之前。

```text
PersonaFillAdvisor.before()
  │
  ├─ ChatInformationDTO dto = ChatInformationDTO.getFromContext(...)
  ├─ Integer roleId = dto.getRoleId()
  ├─ AiRole aiRole = aiRoleService.getByRoleId(roleId)
  ├─ personaContent = aiRole != null && aiRole.getPersonaCore() != null
  │                      ? aiRole.getPersonaCore()
  │                      : null
  └─ dto.setPersona(personaContent)
```

之后 `PromptTemplateRenderAdvisor` 用 `PromptTemplate.txt` 渲染 SystemMessage，模板中对应片段为：

```mustache
{{#persona}}
人物设定：
{{{persona}}}
{{/persona}}
```

所以：

- **只有 `persona_core` 会进入模型的人设上下文**。
- `personaTone`、`roleDesc`、`name` 不会自动拼进提示词；如果希望模型感知语气/世界观，需要在 `persona_core` 里写，或者后续改 `PersonaFillAdvisor`/模板。
- `PersonaFillAdvisor` **每次请求都实时查一次 `ai_role`**，不是把角色快照存进会话。修改角色的 `persona_core` 后，后续新请求会使用新的人设；历史消息本身不会重写。
- 如果 `aiRole` 为 `null` 或 `persona_core` 为 `null`，`persona` 为 `null`，Mustache 的 `{{#persona}}` 段落不渲染，对话继续但没有角色人设。
- 没有“角色不存在时回退到默认角色 1”的代码；只有 `roleId == null` 时在入队/会话创建入口补 1，`roleId` 为非空但不存在的 ID 时会直接查不到。

### 4.4 角色与会话的完整关系图

```text
ai_role (role_id, persona_core, ...)
   ▲
   │ role_id
   │
   ├── user_ai_role_bind (user_id, role_id)     ← 注册时默认绑定 role_id=1
   │
   └── ai_chat_session (session_id, user_id, role_id)
          ▲
          │ 一个用户可有多个会话，每个会话绑定一个角色
          │
          └── 聊天请求 POST /ai/chat/send { sessionUuid, message, roleId? }
                 │
                 ├─ roleId 为空 → 1
                 ├─ 新会话：把 roleId 写入 session.role_id
                 ├─ 旧会话：不更新 session.role_id
                 └─ 本轮任务：按请求/队列里的 roleId 查 persona_core
```

---

## 五、角色头像机制

### 5.1 上传与落库

入口：`ImageUploadService.uploadAiRoleAvatar(file, userId)` → 通用上传 `uploadCommonAvatar(file, userId, AI_ROLE_AVATAR)`。

相关配置在 `src/main/resources/application.properties`：

```properties
ai-service.ai-role-avatar.storage.path=D:/SpringBoot/MonolithApp/ai-role-avatar
ai-service.ai-role-avatar.resource.url-prefix=/api/resources/ai-role-avatars
ai-service.ai-role-avatar.max-file-size=15MB
```

`AiRole` 实体的路径处理：

- **写入时**：`setAvatarPath(absolutePath)` 判断传入路径是否以配置的物理前缀开头，是则截掉前缀，只把相对路径写入 `avatar_path`；否则原样保存。
- **MyBatis 映射**：`AiRoleMapper.xml` 把 `avatar_path` 映射到 `avatarRelativePath`，insert/update 使用 `#{avatarRelativePath}`，避免走对外 URL getter。
- **读取时**：`getAvatarPath()` 用 `FileStorageConfig.getAiRoleAvatarNetworkUrl()` 拼接网络前缀，返回类似 `/api/resources/ai-role-avatars/...` 的地址；`AiRoleVO.avatarPath` 通过 BeanUtils 拷贝得到的就是这个网络地址。

### 5.2 当前实现中的两个注意点

1. **2MB 常量与配置 15MB 不一致**：
   - `AiRoleServiceImpl` 自己定义了 `MAX_AVATAR_SIZE = 2 * 1024 * 1024`；
   - `application.properties` 中角色头像配置是 `15MB`；
   - 文件大于 2MB 时，Service 层直接打 warn 并跳过上传，不会交给 `ImageUploadService` 的 15MB 限制判断。
2. **头像失败不影响角色创建**：无论超过 2MB 还是上传过程抛异常，`addAiRole()` 都只是记日志，最后仍会插入角色并返回成功；调用方需要自己检查返回的 `avatarPath` 是否为空来判断头像是否真正上传成功。

---

## 六、当前尚未闭环/容易踩坑的地方

| 优先级 | 现象 | 代码依据/影响 |
| --- | --- | --- |
| 高 | 新建角色不会自动绑定创建者，`GET /ai/role/my/list` 看不到新角色 | `AiRoleServiceImpl.addAiRole()` 只 insert `ai_role`；`AiRoleController.getMyAiRoleList()` 只查 `user_ai_role_bind`；且没有绑定接口 |
| 高 | 新库如果只建表不导入角色 1，注册绑定和默认会话会指向不存在的角色 | `initUserRoleBind()` 硬编码 `roleId=1`；`ai_chat_schema.sql` 无 seed 数据，默认角色在 `sql_backup/初始化Sql.sql`；表无外键，绑定不会报错但查询/人设异常 |
| 高 | 绑定表存在悬空 `role_id` 时，`/ai/role/my/list` 整个请求可能失败 | `BeanUtils.copyProperties(aiRole, aiRoleVO)` 前没有判空 |
| 中 | `POST /ai/role/add` 成功返回 `data=null`，拿不到新角色 ID | 无绑定接口时，客户端也无法继续把新角色绑定到当前用户 |
| 中 | `roleStatus`、`visibleScope`、`personaTone` 实际不生效 | 仅存储/返回；查询不过滤状态/可见范围，提示词不读取语气 |
| 中 | 同一会话发送时请求 `roleId` 与 `session.role_id` 可能不一致 | `chatPreCheck` 对已存在会话不更新 `role_id`；本轮任务按请求 `roleId`，重新生成按 `session.role_id` |
| 中 | 角色头像 2MB 上限与配置 15MB 不一致，失败静默 | `AiRoleServiceImpl.MAX_AVATAR_SIZE` 与 `application.properties` |
| 低 | 角色更新、删除、解绑、清理聊天记录都没有对外接口 | Service/Mapper 方法已存在，但 Controller 没有对应 mapping |
| 低 | `worldview_setting` 建表有列，Java 实体/DTO/VO 未映射 | 当前读写链路完全不会使用该字段 |

---

## 七、接口速查

| 方法 | 路径 | 鉴权 | 请求 | 返回 | 说明 |
| --- | --- | --- | --- | --- | --- |
| POST | `/ai/role/add` | `@CheckJwt` | `multipart/form-data`：`aiRoleDTO`（JSON）+ 可选 `roleAvatar` | `AppResponse<String>`，data 为 `null` | 只插入 `ai_role`，不自动绑定用户，不返回角色 ID |
| GET | `/ai/role/my/list` | `@CheckJwt` | 无 | `AppResponse<List<AiRoleVO>>` | 按 `user_ai_role_bind` 查当前用户绑定角色，逐条查 `ai_role` |
| POST | `/ai/chat/send` | `@CheckJwt` | JSON：`sessionUuid`、`message`、可选 `roleId` 等 | `sessionUuid:taskId:userMessageId` | `roleId` 为空默认 1；新会话写入角色，旧会话不改 `role_id`；本轮按请求角色取人设 |
| POST | `/ai/chat/regenerate` | `@CheckJwt` | `sessionUuid`、`assistantMessageId` | 任务信息 | 角色取会话的 `role_id`，为空默认 1 |

---

## 八、排查角色问题时看哪里

1. **这个用户绑定了哪些角色**
   ```sql
   SELECT * FROM user_ai_role_bind WHERE user_id = ?;
   ```
2. **角色本体是否存在、人设是什么**
   ```sql
   SELECT role_id, role_code, name, persona_core, role_status, visible_scope
   FROM ai_role WHERE role_id = ?;
   ```
3. **会话当前绑定的角色**
   ```sql
   SELECT session_uuid, role_id, is_system_session, status
   FROM ai_chat_session WHERE user_id = ?;
   ```
4. **请求日志**：`SingleActiveSessionAdvisor` 会打印 `userId`、`sessionUuid`、`roleId`；`PersonaFillAdvisor` 在查不到角色时不会报错，只会在最终 Prompt 中缺少“人物设定”段落，排查时要对照当前任务实际携带的 `roleId`。