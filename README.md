# SpringAI-Chat-Backend
**移动端AI聊天应用生产级后端服务 | 基于SpringBoot 4.x + SpringAI 2.0全新架构**
![Java](https://img.shields.io/badge/Java-21-blue.svg)
![SpringBoot](https://img.shields.io/badge/SpringBoot-4.0.6-green.svg)
![SpringAI](https://img.shields.io/badge/SpringAI-2.0.4-orange.svg)
![License](https://img.shields.io/badge/License-MIT-lightgrey.svg)

---

## 📖 项目概述
SpringAI-Chat-Backend 是一款**完整自洽、开箱即用**的移动端AI聊天软件专属后端系统，专为移动端AI交互场景深度设计。项目采用最新的企业级技术栈构建，基于 **JDK21 + SpringBoot 4.0.6 + SpringAI 2.0.4** 实现AI能力集成，使用 MyBatis-Plus 实现高效数据持久化，以 MySQL 统一持久化业务数据与向量数据，配合 Redis 承载在线心跳 TTL、Token 黑名单与接口限流缓存。

系统实现了从**用户注册登录、AI智能对话、RAG检索增强、自定义智能体、积分计费**到**智能上下文管理**的全闭环功能，各业务模块高度解耦，主体功能基于单体 Spring Boot 应用与 MySQL 即可运行，Redis 仅作为轻量缓存与限流中间件辅助，可直接对接移动端APP、Web 前端等产品。

区别于通用AI后端项目，本项目聚焦**移动端交互体验**，针对前端断开连接、消息打断、流式输出、上下文压缩等实际场景做了深度优化，是一款面向生产环境的专业化AI聊天后端解决方案。

## 🎯 项目定位
- 面向移动端的**专属AI聊天后台**，适配APP/小程序等前端形态
- 零PG数据库依赖，纯MySQL实现RAG向量检索，降低部署与维护成本
- 具备完整用户体系、支付计费体系的**商业化AI后端**
- 高解耦、可扩展的AI会话引擎，支持自定义交互逻辑与上下文策略

## 🛠️ 精准技术栈（含版本）
| 技术分类       | 框架/工具                | 版本号          | 核心用途                     |
|----------------|-------------------------|-----------------|------------------------------|
| 基础环境       | JDK                     | 21              | 项目运行环境                 |
| 核心框架       | Spring Boot             | 4.0.6           | 后端服务基础架构             |
| AI核心引擎     | Spring AI               | 2.0.4        | 大模型对接、AI会话核心实现   |
| 持久层框架     | MyBatis-Plus            | 3.5.16      | MySQL数据操作、ORM映射       |
| 数据库         | MySQL                   | 8.0+            | 业务数据+向量数据统一存储    |
| 缓存中间件     | Redis                   | 6.0+            | 在线心跳TTL、Token黑名单、限流与幂等 |
| 安全认证       | 双Token认证体系         |             | 用户登录、自动登录、权限鉴权 |
| 设计模式       | 责任链模式              | -               | 积分消耗计算、业务逻辑解耦   |
| 核心算法       | 滑动窗口、余弦相似度、欧氏距离 | -         | 上下文管理、RAG向量检索      |

## ✨ 核心功能模块（详细版）
### 1. 用户认证与登录模块（生产级标准）
本模块实现了移动端主流的安全登录体系，完全满足生产环境的安全与体验要求：
- 基础功能：新用户注册、账号密码登录、验证码校验、用户信息管理
- 核心能力：**双Token认证机制**（短时效Access Token + 长时效Refresh Token）
- 体验优化：**无感自动登录**，Token过期自动刷新，前端无感知切换
- 安全保障：Token签名加密、会话隔离、非法请求拦截
- 数据管理：用户状态持久化、登录日志记录

### 2. AI会话与消息管理模块（核心解耦引擎）
项目最核心的AI交互模块，实现了与前端、消息发送层的完全解耦：
- 基础功能：AI会话创建/删除/查询、聊天消息增删改查、历史消息回溯
- **解耦核心特性**：
  1. 前端断开网络连接 → AI后台持续生成回复，不会中断
  2. 前端手动打断AI回复 → 后台支持配置**继续回复句子数量**，模拟AI「意犹未尽」的拟人化效果
- 消息流式输出：自研**聊天消息切分函数**，实现类似微信的AI逐句回复效果，提升阅读体验
- 消息持久化：所有AI对话内容实时入库，支持历史记录全量检索

### 3. RAG检索增强生成模块（纯MySQL原生实现）
摒弃传统PG向量数据库依赖，**100%基于MySQL实现轻量化RAG功能**，部署极简：
- 核心功能：文本向量化存储、向量相似度检索、知识库问答
- 支持两种工业级检索算法：
  1. **余弦相似度**：适用于语义方向匹配
  2. **欧氏距离**：适用于向量空间距离匹配
- 数据流程：文本解析 → 向量生成 → MySQL存储 → 检索召回 → 注入AI上下文
- 优势：无需额外部署向量数据库，单机即可运行，运维成本极低

### 4. 自定义智能体模块（轻量化早期智能体）
面向任务型AI交互设计，支持用户自定义专属AI助手：
- 基础能力：固定系统提示词，强制AI执行指定任务、输出固定格式数据
- 核心功能：**用户自主创建/编辑/删除自定义智能体**，个性化配置提示词
- 适用场景：代码生成、文案写作、数据格式化、专业问答等
- 🚧 开发中：智能体社区（支持智能体分享、收藏、排行榜）

### 5. 积分支付与Token计费模块（商业化闭环）
完整的商业化计费体系，支持AI服务按量收费：
- 基础功能：用户积分充值、积分余额查询、积分消耗记录
- 计费规则：所有AI聊天对话**按规则消耗积分**，无积分无法发起对话
- 底层设计：双表驱动计费逻辑
  1. Token类型表：定义不同AI模型/服务的积分单价
  2. 单轮聊天Token消耗表：统计实际对话Token消耗量
- 核心实现：**责任链模式**处理积分消耗逻辑，解耦计费规则，便于扩展修改

### 6. 智能上下文管理模块（多策略动态适配）
解决大模型Token限制与对话连贯性的核心模块，支持多种上下文管理策略：
- 全维度上下文支撑：结构化信息、AI人格设定、对话总结摘要、长期向量记忆、历史会话记录
- 核心算法：**双滑动窗口机制**
  1. 普通滑动窗口：固定长度截断历史消息，平衡Token消耗
  2. 总结型滑动窗口：每N轮对话自动调用小模型生成摘要，强化AI对长对话的理解能力
- 优化策略：**热缓存纯追加策略**
  - 适用场景：热缓存会话，仅拼接历史消息，不做任何上下文压缩
  - 限制说明：冷启动会话/Token超限场景不推荐使用，逻辑持续迭代完善中

### 7. 🚧 开发中模块
- 分数与角色状态机制：用户行为评分、AI角色状态动态切换（开发中）

## 🏗️ 核心架构设计
1. **分层架构**：控制层 → 服务层 → 持久层 → AI引擎层，职责清晰
2. **解耦设计**：AI会话核心与前端连接状态、消息发送层完全分离，高可用
3. **可扩展架构**：支持快速接入新的大模型、新的计费规则、新的上下文策略
4. **存储分工**：MySQL 统一持久化业务与向量数据（无需额外向量库），Redis 负责在线状态 TTL、Token 黑名单与限流缓存

## 🚀 快速部署指南
### 一、环境要求（严格匹配）
1. JDK 21
2. MySQL 8.0+
3. Maven 3.8+
4. 任意主流IDE（IDEA推荐）

### 二、项目配置（含敏感信息安全处理）
1. 克隆项目到本地
2. **配置文件初始化（必做）**
   - 找到 `src/main/resources/application-example.properties` 模板文件，复制到同目录下并命名为 `application.properties`
   - 该模板已对API Key、数据库密码等敏感信息脱敏，**请勿直接提交重命名后的真实配置文件至GitHub**
3. **填写核心配置**
   - MySQL数据库连接地址、账号、密码
   - SpringAI大模型API Key、模型版本、接口地址
   - JWT认证密钥、Token过期时间
   - 积分计费规则、AI上下文窗口参数等自定义配置
   
### 三、启动项目
1. 运行SpringBoot启动类
2. 服务默认端口：`8080`
3. 启动成功后，可通过接口文档/前端对接测试全功能

## 🌟 项目核心亮点
1. **前沿技术栈**：采用JDK21 + SpringBoot4.0.6 + SpringAI2.0最新版本，性能与兼容性拉满
2. **零依赖RAG**：纯MySQL实现向量存储与检索，告别PG数据库，部署极简
3. **极致移动端体验**：断连续答、打断续说、逐句输出，媲美主流AI产品
4. **生产级安全**：双Token+自动登录，满足企业级安全规范
5. **商业化就绪**：积分充值+计费体系，直接上线盈利
6. **智能上下文**：多窗口策略+向量记忆，解决长对话Token超限问题
7. **高解耦引擎**：AI核心逻辑独立，二次开发成本极低

## 📝 版本迭代规划
### v1.0.0（当前版本）
- 完成用户登录、AI会话、MySQL-RAG、自定义智能体、积分计费、上下文管理核心功能
- 支持双滑动窗口、消息切分、解耦会话引擎

### v1.1.0（规划中）
- 上线智能体社区功能
- 完善上下文纯追加策略，适配全场景
- 优化AI会话并发性能

### v1.2.0（规划中）
- 上线分数与角色状态机制
- 扩展更多向量检索算法
- 支持多模型自由切换

## 📄 许可证
本项目采用 **MIT License** 开源，可自由使用、修改、商用，保留原作者版权信息即可。

---

## 📚 项目文档索引

### 项目核心（最重要，先看这个）
- [PROJECT-CONTEXT.md](PROJECT-CONTEXT.md) —— 项目整体上下文与核心设计

### ServiceCommon（公共基础模块）
- [ServiceCommon总述.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/ServiceCommon总述.md)
- [切面说明.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/切面说明.md)
- [上下文与ScopedValue说明.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/上下文与ScopedValue说明.md)
- [RuntimeException排查与业务错误转化清单.md](src/main/java/org/myfx/controls/aione/ServiceCommon/中文说明文档/RuntimeException排查与业务错误转化清单.md)
- [aspect 包切面配置说明.md](<src/main/java/org/myfx/controls/aione/ServiceCommon/aspect/aspect 包切面配置说明.md>)

### UserService（用户模块）
- [注册登录流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/注册登录流程.md)
- [jwt分发和黑名单机制.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/jwt分发和黑名单机制.md)
- [修改密码和找回密码流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/修改密码和找回密码流程.md)
- [修改个人资料头像流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/修改个人资料头像流程.md)
- [用户反馈流程.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/用户反馈流程.md)
- [TODO和杂项.md](src/main/java/org/myfx/controls/aione/UserService/中文说明文档/TODO和杂项.md)
- [用户反馈链路测试.md](src/main/java/org/myfx/controls/aione/UserService/测试文档/用户反馈链路测试.md)

### AiService（AI 核心模块）
- [AI对话消息流程.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI对话消息流程.md)
- [AI会话请求流程.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI会话请求流程.md)
- [AI任务队列与取消机制说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI任务队列与取消机制说明.md)
- [AI提示词构建机制说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI提示词构建机制说明.md)
- [AI选择机制与底层AI配置说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI选择机制与底层AI配置说明.md)
- [AI角色机制说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/AI角色机制说明.md)
- [用户层交互与提示词模拟.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/用户层交互与提示词模拟.md)
- [长连接配置与实现说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/长连接配置与实现说明.md)
- [积分与Token计算机制.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/积分与Token计算机制.md)
- [支付接口说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/支付接口说明.md)
- [RAG检索完善待办说明.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/RAG检索完善待办说明.md)
- [项目方案与目标.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/项目方案与目标.md)
- [总结滑动窗口假AI测试报告.md](src/main/java/org/myfx/controls/aione/AiService/中文说明文档/总结滑动窗口假AI测试报告.md)
- [上下文窗口Token展示与上限配置待办.md](src/main/java/org/myfx/controls/aione/AiService/项目待做/上下文窗口Token展示与上限配置待办.md)

### SimulatorGameService（小世界模块）
- [说明.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/说明.md)
- [主动消息测试报告.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/测试/主动消息测试报告.md)
- [用户消息状态测试报告.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/测试/用户消息状态测试报告.md)
- [小世界多角色种子测试报告.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/测试/小世界多角色种子测试报告.md)
- [小世界五实例并发测试报告.md](src/main/java/org/myfx/controls/aione/SimulatorGameService/测试/小世界五实例并发测试报告.md)

### ExternalService（外部服务模块）
- [README.md](src/main/java/org/myfx/controls/aione/ExternalService/README.md)
