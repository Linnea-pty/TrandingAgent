# 谦价 · 后端服务（TradingAgent-backend）

基于 Spring Boot 的校园二手交易平台后端，提供商品、订单、求购、社区、私聊、评价、文件上传、后台运营以及三 Agent（自主交易 / 审核 / 监控）相关接口，并通过 SSE 向前端实时推送议价进度。

---

## 技术栈

- **Java 17** + **Spring Boot 4.2**
- **MyBatis-Plus 3.5**（MySQL 8）
- **LangChain4j 1.24**（OpenAI 兼容接口，支持 DeepSeek 等）
- **Spring MVC**（REST + `SseEmitter` + Multipart 上传）
- **Lombok**
- Maven Wrapper（`mvnw` / `mvnw.cmd`）

---

## 快速开始

### 1. 准备 MySQL

```sql
CREATE DATABASE tranding DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

启动时自动执行 `src/main/resources/db/schema.sql`（`CREATE TABLE IF NOT EXISTS`），空库会自动写入演示数据：1 个审核员（`admin`）+ 5 个普通账号（2 买家 / 2 卖家 / 1 用户）+ 500 条商品，以及订单、求购、广场帖子、会话、评价、举报、轮播、公告和示例 Agent 任务。已有数据库缺少新字段时，`DatabaseMigration` 会在启动时自动补齐。

### 2. 配置环境变量

复制 `.env.example` 为 `.env`（项目支持从后端目录或仓库根目录读取 `.env`）：

```bash
cp .env.example .env
```

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `DB_HOST` | MySQL 地址 | `localhost` |
| `DB_PORT` | MySQL 端口 | `3306` |
| `DB_NAME` | 数据库名 | `tranding` |
| `DB_USERNAME` | 数据库用户名 | `tranding` |
| `DB_PASSWORD` | 数据库密码 | `tranding` |
| `SERVER_PORT` | 服务端口 | `8080` |
| `OPENAI_API_KEY` | 大模型 Key；留空则使用本地规则引擎 | 空 |
| `OPENAI_BASE_URL` | OpenAI 兼容接口地址 | `https://api.openai.com/v1` |
| `OPENAI_MODEL` | 模型名 | `gpt-4o-mini` |
| `DEMO_USER_ID` | 演示账号 ID | `u0` |

### 3. 启动与构建

```bash
# 开发运行
./mvnw spring-boot:run          # Windows: mvnw.cmd spring-boot:run

# 打包
./mvnw clean package            # 产物：target/TradingAgent-0.0.1-SNAPSHOT.jar
java -jar target/TradingAgent-0.0.1-SNAPSHOT.jar

# 测试
./mvnw test
```

健康检查：`GET http://localhost:8080/api/health` → `{ "code": 0, "data": { "status": "up" } }`

---

## 配置说明（`application.yml`）

| 配置项 | 说明 | 值 |
| --- | --- | --- |
| `server.port` | 服务端口 | `${SERVER_PORT:8080}` |
| `app.demo-user-id` | 演示登录用户 ID | `u0` |
| `app.ai.*` | 大模型连接配置 | 见上表 |
| `app.agent.round-interval-ms` | 单轮议价间隔 | `3000` |
| `app.agent.max-rounds` | 单路最大议价轮次 | `8` |
| `app.storage.root` | 图片本地存储目录 | `./uploads` |
| `app.storage.public-prefix` | 图片访问前缀 | `/uploads` |
| `app.storage.max-size-mb` | 单图大小上限 | `5` |
| `app.storage.max-dimension` | 图片最大边长（会压缩） | `1600` |
| `spring.servlet.multipart.*` | 上传大小限制 | 单文件 6MB / 请求 30MB |

---

## 鉴权约定

- 登录、注册、演示登录接口返回 `token`，之后请求携带 `Authorization: Bearer <token>`。
- SSE 接口同时支持查询参数 `?token=...`。
- 除 `/api/auth/**` 与 `/api/health` 外，`/api/**` 均需登录（`AuthInterceptor` 统一拦截）。
- Token 为内存存储（服务重启后失效），前端会在启动时自动调用 `/api/auth/demo` 获取演示会话。
- CORS 允许 `http://localhost:*` 与 `http://127.0.0.1:*`。

统一响应包：

```json
{ "code": 0, "message": "ok", "data": {} }
```

失败时 `code != 0`，常见错误码：`40001` 参数错误、`40101` 未登录、`40301` 无权限、`40401` 资源不存在、`40901` 状态冲突、`42201` 业务不可满足、`50001` 内部/模型错误。

---

## 接口概览

### 认证与初始化

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/auth/login` | 登录（按账号或手机号匹配，未匹配回退演示账号） |
| POST | `/api/auth/register` | 注册 |
| POST | `/api/auth/demo` | 演示登录，返回演示账号 token |
| POST | `/api/auth/logout` | 退出登录 |
| GET | `/api/bootstrap` | 一次性拉取首页/应用初始化数据（商品、订单、会话、Agent 任务等） |
| GET | `/api/health` | 健康检查 |

### 用户

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/users/me` | 当前用户信息 |
| GET | `/api/users/{id}` | 用户详情 |
| POST | `/api/users/me/verify` | 提交实名认证 |
| POST | `/api/users/{id}/approve` | 审核通过实名 |
| POST | `/api/users/{id}/ban` / `/unban` | 封禁 / 解封（封禁联动下架商品） |
| POST | `/api/users/me/password` | 修改密码 |
| POST | `/api/users/me/contact` | 修改联系方式 |
| POST | `/api/users/me/avatar` | 更新头像 |

### 商品与收藏

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/products` | 商品列表（关键词、分类、价格、成色、排序、分页等） |
| GET | `/api/products/{id}` | 商品详情 |
| GET | `/api/products/{id}/related` | 相关推荐 |
| POST | `/api/products/{id}/view` | 浏览计数 |
| POST | `/api/products` | 发布商品（触发审核预检） |
| PUT | `/api/products/{id}` | 编辑商品 |
| DELETE | `/api/products/{id}` | 卖家删除商品 |
| DELETE | `/api/admin/products/{id}` | 管理员删除商品 |
| PATCH | `/api/products/{id}/status` | 修改商品状态 |
| GET | `/api/favorites` | 收藏列表 |
| GET | `/api/favorites/ids` | 收藏商品 ID 集合 |
| POST | `/api/favorites/{productId}/toggle` | 收藏 / 取消收藏 |
| DELETE | `/api/favorites` | 清空收藏 |

### 订单与评价

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/orders` | 我的订单列表（`?side=` 区分买入/卖出） |
| POST | `/api/orders` | 创建订单 |
| GET | `/api/orders/{id}` | 订单详情 |
| POST | `/api/orders/{id}/advance` | 推进订单状态 |
| POST | `/api/orders/{id}/cancel` | 取消订单 |
| POST | `/api/orders/{id}/dispute` | 标记纠纷 |
| GET | `/api/reviews` | 全部评价 |
| GET | `/api/reviews/received` | 我收到的评价 |
| POST | `/api/reviews` | 提交评价 |
| DELETE | `/api/reviews/{id}` | 删除评价（后台） |

### 求购、社区、举报、内容

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET / POST | `/api/wanted` | 求购列表 / 发布求购 |
| PATCH | `/api/wanted/{id}/status` | 修改求购状态 |
| DELETE | `/api/wanted/{id}` | 删除求购 |
| GET / POST | `/api/posts` | 广场帖子列表 / 发帖 |
| POST | `/api/posts/{id}/like` | 点赞 |
| GET / POST | `/api/reports` | 举报列表 / 提交举报 |
| PATCH | `/api/reports/{id}/status` | 处理举报 |
| GET / POST | `/api/banners` | 轮播列表 / 新增 |
| PATCH | `/api/banners/{id}/toggle` | 轮播上下线 |
| DELETE | `/api/banners/{id}` | 删除轮播 |
| GET / POST | `/api/notices` | 公告列表 / 新增 |
| DELETE | `/api/notices/{id}` | 删除公告 |
| GET | `/api/content/settings` | 获取轮播切换间隔与公告跑马灯时长（秒） |
| PUT | `/api/content/settings` | 保存轮播 / 公告轮换速度设置 |

### 私聊

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/conversations` | 当前用户的会话列表 |
| POST | `/api/conversations/ensure` | 确保与目标用户的会话存在（按商品维度） |
| GET | `/api/conversations/{id}` | 会话详情与消息 |
| POST | `/api/conversations/{id}/messages` | 发送消息（触发聊天合规检查） |
| POST | `/api/conversations/{id}/read` | 标记已读 |
| GET | `/api/conversations/unread-count` | 未读消息数 |

### 文件上传

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/files/images?scene=product\|avatar\|post\|banner` | 上传图片，服务端校验格式/尺寸并压缩，生成缩略图 |
| POST | `/api/files/videos?scene=post\|product` | 上传视频（MP4 / WebM / MOV，默认上限 50MB） |

图片与视频保存在 `app.storage.root` 下按 `yyyy/MM` 分目录存放，通过 `/uploads/**` 静态访问（缓存 1 小时）。

### 自主交易 Agent（小谦）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/agent/tasks` | 一句话创建任务 |
| POST | `/api/agent/tasks/{taskId}/answers` | 提交澄清答案（≤2 问） |
| GET | `/api/agent/tasks` | 任务列表（含议价路线与消息） |
| GET | `/api/agent/tasks/{taskId}` | 任务详情 |
| GET | `/api/agent/tasks/{taskId}/stream` | 单任务 SSE 实时流 |
| GET | `/api/agent/stream` | 当前用户全部任务的 SSE 实时流 |
| POST | `/api/agent/tasks/{taskId}/confirm` | 确认成交，生成订单 |
| POST | `/api/agent/tasks/{taskId}/abort` | 取消任务 |
| PATCH | `/api/agent/tasks/{taskId}` | 调整预算 / 期限后重跑 |
| POST | `/api/agent/tasks/{taskId}/restart` | 重开任务 |
| POST | `/api/agent/tasks/{taskId}/wanted-decision?publish=` | 未找到商品时，用户决定是否发布求购 |
| GET | `/api/agent/summary` | 顶栏统计（处理中 / 待确认 / 已省） |
| GET | `/api/agent/seller/negotiations` | 卖家视角：被议价的商品记录 |

SSE 事件（`text/event-stream`）：
- `snapshot`：连接建立后的任务全量快照
- `task.updated` / `task.status`：任务与议价路线增量更新
- `lane.round`：单路议价一轮更新（报价、轮次、校验结果）
- `task.settled` / `task.failed` / `task.done`：任务结果事件
- `ping`：心跳

> 完整字段、示例与断线重连约定见前端仓库文档 `TrandingAgent-frontend/docs/backend-api.md`。

### 审核 Agent

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/moderation/publish-check` | 发布预检：硬规则 + LLM 语义审核，返回 `pass / suggest / block`、证据与置信度 |
| POST | `/api/moderation/post-check` | 广场帖子预检（文案规则 + 媒体数量/时长/来源校验 + 语义审核） |
| POST | `/api/moderation/chat-check` | 聊天合规检查（结合最近对话上下文，不阻断，返回建议或拦截） |
| GET | `/api/moderation/queue` | 审查台队列（含证据、置信度、来源、人工反馈） |
| POST | `/api/moderation/findings/{id}/feedback` | 人工复核反馈（`confirmed` / `false_positive`），回流校准语义审核 |
| GET | `/api/moderation/snapshot/{productId}` | 真实快照与当前商品的字段级差异比对 |

### 监控 Agent

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/monitor/tasks/{taskId}/health` | 任务健康度：实时卖家指标、快照漂移、让步异常、纠纷风险 |
| GET | `/api/monitor/alerts` | 风险观察队列（异步写入的内容/挂售/议价/订单/私聊风险） |
| POST | `/api/monitor/alerts/{id}/feedback` | 人工反馈（`confirmed` / `false_positive`），回流校准归因 |

### 运营后台

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/admin/stats` | 平台数据看板统计 |
| GET | `/api/admin/orders` | 全平台订单 |
| POST | `/api/admin/orders/{id}/advance` | 后台推进订单状态 |
| POST | `/api/admin/orders/{id}/cancel` | 后台取消订单 |

---

## 目录结构

```text
TradingAgent-backend/
├─ pom.xml
├─ .env.example
├─ uploads/                          # 上传图片存储（运行时生成，已在 .gitignore）
└─ src/main/
   ├─ resources/
   │  ├─ application.yml             # 主配置
   │  └─ db/schema.sql               # 建表脚本（启动自动执行）
   └─ java/com/linnea/tradingagent/
      ├─ TradingAgentApplication.java
      ├─ config/
      │  ├─ AppProperties.java        # app.* 配置绑定
      │  ├─ WebConfig.java            # 拦截器、CORS、静态资源
      │  └─ DatabaseMigration.java    # 轻量字段迁移
      ├─ common/
      │  ├─ ApiResponse.java          # 统一响应包
      │  ├─ BizException.java         # 业务异常
      │  ├─ GlobalExceptionHandler.java
      │  ├─ AuthContext.java / AuthInterceptor.java
      │  ├─ TokenService.java         # 内存 Token 会话
      │  └─ Ids.java / PageResult.java / TimeLabels.java
      ├─ controller/                  # REST 与 SSE 入口
      ├─ service/
      │  ├─ AgentService.java         # 小谦状态机、澄清、召回、议价调度、落单
      │  ├─ SellerAgentService.java   # 卖家议价策略与话术
      │  ├─ AiService.java            # LLM 解析/话术 + 规则降级
      │  ├─ ModerationService.java    # 审核规则与快照
      │  ├─ SseHub.java               # SSE 订阅与推送
      │  ├─ AuthService / UserService / ProductService / OrderService
      │  ├─ CommunityService / ChatService / ReviewService
      │  ├─ AdminService / FileStorageService / LocalFileStorageService
      │  └─ SeedDataService.java      # 空库演示数据
      ├─ entity/                      # 数据库实体（User、Product、Order、AgentTask…）
      ├─ mapper/                      # MyBatis-Plus Mapper
      └─ dto/                         # 请求与响应模型
```

---

## Agent 实现要点

- **需求解析**：`AiService.parseRequirement` 优先走 LLM，失败或未配置 Key 时退回规则解析（预算、品类、物品名、期限、澄清问题）。
- **澄清**：仅当原话未提及成色 / 面交地点时生成对应问题，最多 2 个。
- **议价**：`AgentService` 使用调度线程按 `round-interval-ms` 推进每一路，通过 `SellerAgentService` 生成卖家回复（底价为商品价的 82%，可被 LLM 话术包装）。
- **审核前置**：每轮发出的消息与发布内容都经过 `ModerationService` 规则校验。
- **持久化与推送**：每轮状态写入 `agent_tasks / agent_lanes / agent_lane_messages`，并经由 `SseHub` 推送事件。
- **演示种子**：`SeedDataService` 在空库时写入演示用户、商品、订单、会话与示例 Agent 任务。
