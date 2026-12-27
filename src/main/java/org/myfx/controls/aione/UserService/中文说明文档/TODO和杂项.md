# 用户服务 - TODO 与杂项

> 用途：集中记录 `UserService` 里**还没修完/没测通/没归类**的问题。
> 主项是**注销账号流程**；其他零散问题先放“杂项”，以后逐项处理。
>
> 更新时间：2026-12-23

---

## 一、TODO 主项：注销账号流程

### 1.1 现在的结论

**当前注销账号链路是断的，不能当作可用功能。**

按源码看，至少有 4 个断点：

| 断点 | 位置 | 现状 |
|---|---|---|
| 前端请求路径不对 | `src/api/auth/user-action/action.api.js` | 调 `DELETE /api/user/${userId}/cancel` |
| 后端实际路径 | `UserController.cancelAccount()` | 是 `DELETE /api/user/cancel`，没有 `{userId}` 路径参数 |
| 前端传的 userId 来源不对 | `CancelAccountPage.vue` | 用的是 `userStore.userInfo?.id`，这是 `user_profile.id`，不是 `user.id`；应使用 `userStore.userId` 或 `userInfo.userId` |
| 后端没真正注销 user 主表 | `UserServiceImpl.cancelUserAccount()` | 只校验用户、发布 `UserCanceledEvent`，**没有调用 `cancelUserMain()` / `logicalDeleteById()`** |
| 成功后跳转路由不存在 | `CancelAccountPage.vue` | `router.replace({ name: 'MyLogin' })`，路由表里只有 `HomeLoginPage`，没有 `MyLogin` |

### 1.2 前端现状

页面：`CancelAccountPage.vue`  
路由：`my/personal-settings/cancel-account`

流程：

1. 页面显示注销须知，10 秒倒计时，倒计时结束才允许点“立即注销账号”
2. `handleConfirm` 取 `const userId = userStore.userInfo?.id`
   - 这个字段是用户资料 ID（`user_profile.id`）
   - 一个用户有多个应用资料时，资料 ID 不一定等于 `user.id`
3. 调 `cancelAccount(userId)`：

   ```js
   export async function cancelAccount(userId) {
       return withAuth(userRequest, {
           url: `/api/user/${userId}/cancel`,
           method: 'DELETE'
       })
   }
   ```

4. 成功（`response.data.code === 200`）：
   - toast “账号注销申请已提交，7 个工作日内完成处理”
   - `localStorage.removeItem('token')`
   - `userStore.$reset()`
   - `resetChatCaches()`
   - 1.5 秒后 `router.replace({ name: 'MyLogin' })`

问题：

- URL 和后端不一致，当前请求会落到不存在的路由（404/兜底错误）
- 即使改成 `/api/user/cancel`，传的 `userInfo.id` 也不是正确身份来源
- 成功后的 `MyLogin` 路由不存在，会报路由找不到，应改为 `HomeLoginPage` 或确认实际登录页 name
- 只删了 `localStorage.token`，没有清 refreshToken 等持久化字段，也没有调后端退出接口拉黑 Token

### 1.3 后端现状

入口：`UserController.cancelAccount()`

```java
@CheckJwt
@RateLimit(seconds = 30, maxCount = 5)
@DeleteMapping("/cancel")
public AppResponse<Void> cancelAccount() {
    boolean isSuccess = userService.cancelUserAccount();
    ...
}
```

`UserServiceImpl.cancelUserAccount()` 当前只做：

1. 取 `UserContext.getUserId()` 并校验
2. `userMapper.findById(currentUserId, NOT_DELETED)` 确认未删除
3. `userEventPublisher.publishUserCanceledEvent(currentUserId)` 发布注销事件
4. 返回 true

它**没有做**：

- 没有调用 `cancelUserMain(new UserOperateDTO(...))`
- 没有直接调用 `userMapper.logicalDeleteById(currentUserId)`
- 没有吊销当前 AccessToken / RefreshToken
- 没有删除或处理 `user_feedback`
- 没有处理 `reward_record`（表设计是 `user_id ON DELETE SET NULL`，但当前是逻辑删除 user，不会触发）
- 没有处理 `user_subscription`

而 `cancelUserMain(UserOperateDTO)` 已经写好了逻辑删除代码，但**全项目没有调用方**。`logicRecoverForCancelFail(...)` 也没有调用方。

`cancelUserMain` 自身还有一个小问题：

```java
User user = userMapper.findById(userDTO.getUserId(), LogicalDeleteEnum.NOT_DELETED);
if (user != null && user.getIsDeleted().getCode() == 1) {
    return true; // 幂等
}
```

查询条件是 `NOT_DELETED`，查出来的记录 `is_deleted` 必然是 0，这个幂等判断永远不成立；应改为单独查（不限制删除状态）或直接依赖 `logicalDeleteById` 的影响行数。

### 1.4 目前注销事件链实际做了什么

`UserServiceImpl.cancelUserAccount()` 发布 `UserCanceledEvent` 后：

| 阶段 | 监听器 | 实际动作 |
|---|---|---|
| `BEFORE_COMMIT` | `ServiceCommon/event/listener/UserEventListener.onUserCanceledBeforeCommit` | `aiChatSessionService.deleteAllForAccountCancel(userId)`，物理删除该用户 AI 会话及关联数据；失败会回滚主事务 |
| `AFTER_COMMIT` | `UserEventPublisher.publishUserCancellationCompletedEvent` | 发布注销完成事件 |
| `UserCancellationCompletedEvent` | `UserEventListener.onUserCancellationCompleted`，`REQUIRES_NEW` | `userProfileService.deleteByUserId(userId)`，删 `user_profile` |
| 普通 `@EventListener` | `AvatarService.handleUserCanceledEvent` | 注册删除该用户全部头像文件的事务回调 |

结果：

- AI 会话和用户资料会被删
- `user` 主表没删 → 用户记录还在，`is_deleted = 0`
- 头像文件删除回调因为传的是纯文件名（见“杂项：头像清理”），大概率删不掉
- `user_feedback` 不删，仍保留
- 用户下次用原邮箱和密码仍能登录，登录事件还会重新初始化 `user_profile`

也就是说：**现在点注销，结果是“清掉会话和资料”，不是“账号注销”。**

### 1.5 建议修复顺序

1. **先统一接口契约**
   - 后端路径定为 `DELETE /api/user/cancel`（保持现状）
   - 前端 `cancelAccount()` 去掉 `userId`，固定请求 `/api/user/cancel`
   - `CancelAccountPage` 不再传 `userInfo.id`

2. **后端补齐主表逻辑删除**
   - `cancelUserAccount()` 校验通过后调用 `cancelUserMain(new UserOperateDTO(currentUserId, ...))`，或直接调用 `userMapper.logicalDeleteById(currentUserId)`
   - 建议把“用户不存在”“已注销”做成明确返回，而不是返回 404 文案后前端当失败
   - 事件发布放在逻辑删除的同一个事务里
   - 处理失败时考虑 `logicRecoverForCancelFail` 或依赖事务回滚，不要留半截状态

3. **补 Token 吊销**
   - 注销前/后拉黑当前 AccessToken 和 RefreshToken
   - 或者让 `JwtCheckAspect` 查询用户是否 `is_deleted = 1`，逻辑删除后旧 Token 直接不可用
   - 前端清 `userStore` 时同时清持久化 storage 中的 refreshToken

4. **补跨模块清理**
   - `user_feedback`：注销时是否物理删除、还是匿名化保留，需要定规则
   - `reward_record`：保留交易记录但脱敏/置空关联，还是保留原样
   - `user_subscription`：生效中的订阅怎么处理
   - AI 会话、`user_profile` 现有事件链保留，确认重复调用幂等

5. **修前端跳转**
   - `router.replace({ name: 'MyLogin' })` 改为路由表里真实存在的 `HomeLoginPage`
   - 成功文案“7 个工作日内完成处理”和当前同步注销语义不一致，需要统一（要么立即注销，要么明确是申请制）

6. **测试脚本**
   - 建议单独写 `scripts/cancel-account-test.mjs` 或并入现有登录测试：
     1. 注册/登录测试账号
     2. 记录旧 AccessToken / RefreshToken
     3. 调 `DELETE /api/user/cancel`
     4. 校验：旧 Token 被拒；`user.is_deleted = 1`；`user_profile` 已删除；AI 会话已删除；再次登录失败；重复注销幂等；其他用户数据不受影响

### 1.6 注销待确认的产品规则

先把规则定死再改代码：

- 注销是立即生效，还是申请后延迟 7 天？
- 注销后邮箱能否重新注册？
- 反馈、打赏记录、订阅、订单是删除、匿名化还是保留？
- 注销后旧 Token 是立即失效，还是等自然过期？

---

## 二、杂项

### 2.1 修改邮箱流程

文件位置：

- 前端：`ChangeEmailPage.vue` + `ChangeEmailComponents/VerifyOldEmail.vue`、`SetNewEmail.vue`
- 后端：`POST /api/user/change-email`，Service `UserServiceImpl.changeEmail(String newEmail)`

现状与问题：

1. **验证码仍是测试模式 `111111`**
   - 发码接口当前固定 `111111`，不真发邮件
   - `@ValidEmailCode` 切面也只认 `111111`

2. **旧邮箱验证只在前端做，服务端没有强制**
   - `VerifyOldEmail.vue` 调 `/code/verification-code/verify/current-user` 校验旧邮箱验证码
   - 验证通过后前端把 `currentStep` 改成 2
   - 但 `/api/user/change-email` 本身只校验：
     - 当前登录
     - 新邮箱格式
     - 新旧邮箱不一致
     - 新邮箱未被占用
     - 新邮箱验证码
   - **没有校验“旧邮箱已验证”的凭证**，直接调接口可以跳过第一步

3. **验证码验证不一次性消费**
   - 测试模式 `111111` 可重复用
   - 正式逻辑里成功会删 Redis key，恢复真实发送后要回归测试

4. **前端成功用 `alert`**
   - `ChangeEmailPage.handleModifySuccess` 用 `alert('邮箱修改成功！')`，风格不统一
   - 成功后返回设置页

5. **改邮箱不吊销旧 Token**
   - 邮箱变了，旧 AccessToken / RefreshToken 仍然有效
   - 是否需要在改邮箱后强制重新登录，待定

### 2.2 邮箱验证码与邮件发送

当前状态：

- `VerificationCodeController` 三个地方都是测试硬编码：
  - `/code/verification-code/send`：固定 `111111`，只打日志，`Thread.sleep(3000)`，真实发送被注释
  - `/code/verification-code/verify`：走 `@ValidEmailCode`，切面只认 `111111`
  - `/code/verification-code/verify/current-user`：方法内自己判断 `code == "111111"`
- 正式逻辑还在：
  - `VerificationService.sendCode(email)`：6 位码、发 QQ 邮件、Redis 存 `verify:code:<email>`、TTL 5 分钟
  - `VerificationService.isInvalidCode(email, code)`：校验成功删除 key
  - 配置：`verification.code.expire-minutes=5`、`spring.mail.*`

TODO：

- 确认 QQ SMTP 授权码可用，真发一封邮件验证
- 恢复真实的发码和校验逻辑，去掉三处 `111111`
- 登录、注册、找回密码、改邮箱全部回归
- 限流 + 一次性消费 + 过期清理测试
- 发码接口现在 `Thread.sleep(3000)`，恢复时要删掉

### 2.3 头像目录与 URL 修复

详细分析见《修改个人资料头像流程.md》，这里只列待办：

- 统一头像存储配置：目前上传写 `avatar.storage.path`（`D:/my-user-db/avatars`），静态映射读 `user-service.user-avatar.storage.path`（`D:/SpringBoot/MonolithApp/user-avatar`）
- `UserProfile.setAvatarUrl` 在 Windows 下存在正/反斜杠前缀匹配问题
- 默认头像 `DEFAULT_AVATAR` 也是旧目录完整路径
- 旧头像删除：
  - `deleteOldestAvatar` 在文件写入前统计数量，上限会多留一个
  - 传给 `FileDeleteUtil` 的是纯文件名，不是绝对路径，删除会失败
- 旧接口 `/user-profile/api/avatar?fileName=` 用文件名和绝对路径列表比，必 403
- `/avatars/list` 返回服务器绝对路径，泄露目录
- 头像上传未校验 `user-service.user-avatar.max-file-size=15MB`，实际只受 Spring 10MB 限制

### 2.4 头像清理定时任务

文件：`UserService/task/AvatarCleanTask.java`

问题：

1. `@Scheduled(cron = "0 0 1 1 */3 ?")` 每 3 个月执行一次
2. 排序用 `extractTimestamp`：

   ```java
   String[] parts = fileName.split("_");
   return Long.parseLong(parts[2]);
   ```

   但新头像文件名格式是 `userId-hash-timestamp.ext`，没有下划线，会 `ArrayIndexOutOfBoundsException`
3. 删除时把 `listUserAvatars` 返回的绝对路径传给 `avatarFileUtil.deleteAvatar(fileToDelete)`，而 `deleteAvatar` 内部又拼了一次 `avatarRootPath + File.separator + fileName`，路径会变成双重路径，删不掉
4. 旧格式 `avatar_1_176...` 和新格式 `1-hash-176...` 混存，排序/解析要兼容或迁移

### 2.5 用户反馈优化

详细流程见《用户反馈流程.md》，TODO：

- `submitFeedbackWithHandle` 成功后无提示、不清空、不跳转；失败只打控制台
- 没有“我的反馈”列表/详情接口，管理员回复后用户看不到
- 后端 `FeedbackDTO` 无校验，非法类型/超长 contact 走数据库报错 500
- 管理员回复不校验 status、replyContent、feedbackId
- `add_book` 钉钉通知 TODO，目前只打日志
- `deleteFeedbackById` 有 Service/Mapper 无 Controller 入口
- 提交成功不返回反馈 ID

### 2.6 打赏 / 订阅 / VIP

- 打赏：`POST /rewards/add`
  - 仅允许 `order-service` 调用：`@ServiceAuth(allowedServices = {"order-service"})`
  - 同时挂了 `@CheckJwt`，且服务内部用 `UserContext.getUserId()` 取用户
  - 待核实：订单服务调用时是否需要透传用户 JWT，`@ServiceAuth` 和 `@CheckJwt` 同时存在是否冲突
  - 金额规则只写在注释/Swagger（5/10/15）；`RewardRequestDTO` 没有 `@NotNull` 等校验，Service 也不校验金额，直接写库，当前直接调接口传其他整数也会落库
- 订阅/VIP：
  - 有 `UserSubscription` 实体、`UserSubscriptionMapper`、`VipException`
  - 没有 Service/Controller，没有调用方，属于预留半成品
  - 后续要么接入订单/支付，要么先明确废弃

### 2.7 管理员提权与认证码

- `POST /code/admin/auth/generate`
  - 无 `@CheckJwt`，任何人可调用生成
  - 生成 6 位 key + 32 位 value，只打印后端日志，有效期 1 分钟（`admin.auth.expire-minutes`）
- `POST /api/user/upgrade-to-admin?key=...&value=...`
  - 需登录、USER 角色
  - 2 分钟最多 3 次
  - 验证通过后把当前用户角色改成 ADMIN，并发布 `UserUpgradeToAdminEvent` 初始化管理系统资料
- TODO：
  - 确认 `/code/admin/auth/generate` 是否应该限制 IP 或内网访问，避免公网任意刷认证码
  - 日志中打印认证密钥是否合适
  - 提权后旧 Token 里的 role 是否会立即变成 ADMIN，还是需要重新登录（当前看 Token 里带 role，可能旧 Token 仍是 USER）

### 2.8 配置清理与安全

- `application.properties` 里有明文敏感信息（邮箱授权码、JWT secret、第三方 key 等），发布前应挪到环境变量或配置中心；本文不记录具体值
- 旧头像配置注释写着“以后可以删除”，但 `AvatarService`、`UserProfileServiceImpl`、`AvatarCleanTask`、`AvatarFileTaskUtil` 还在用：
  - `avatar.storage.path`
  - `avatar.resource.url-prefix`
  - `avatar.clean.reserve-count`
  - `avatar.max-count`
  - `app.upload-dir`
- 删除旧配置前必须先完成头像目录统一
- 限流数值、定时任务 cron 目前散落在注解里，后续可考虑配置化

### 2.9 零散接口（待归入文档）

- `GET /api/user/getById`：给 `order-service` 的 `@ServiceAuth` 内部查询
- `POST /api/user/auto-login`：免密自动登录
- `GET /api/user/desensitize-email`：当前用户脱敏邮箱
- 登录成功事件 `UserLoginEventListener`：异步检查并按需初始化 `user_profile`
- 注册事件链：`UserRegisteredEvent` / `UserRegistrationCompletedEvent`，初始化 AI 会话、角色绑定、配置、Token 余额等
- 这些可以以后合并成一篇“用户查询与内部接口”或“事件链总览”，优先级低于注销和邮箱。

---

## 三、建议处理顺序

1. 注销账号：修接口路径 → 主表逻辑删除 → Token 吊销 → 前端跳转 → 写测试脚本
2. 恢复真实验证码与邮件发送
3. 修头像目录统一与旧头像删除
4. 修 `AvatarCleanTask`
5. 补修改邮箱的服务端旧邮箱校验
6. 补反馈前端提示与“我的反馈”查询
7. 核实打赏/订阅、管理员提权、配置外置