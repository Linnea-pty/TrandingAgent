# 谦价 · 校园二手交易平台（TradingAgent）

> 让每一件旧物，在校园里遇见下一位主人。

「谦价」是一个面向高校的二手交易平台，在常规二手交易闭环（发布、检索、下单、订单流转、评价、社区、后台运营）之上，引入了四个 Agent：

- **小谦（自主交易 Agent）**：一句话说出需求 → 澄清（最多 2 问）→ 召回候选 → 三路并行议价 → 待确认 → 确认后生成订单。
- **审核 Agent（同步守门）**：分层裁决（规则守底线 + LLM 语义审核 + 人工复核回流），发布预检、聊天合规、违禁品类与变体识别、真实快照存档，每条结论带原文证据与置信度，拦在动作之前。
- **监控 Agent（异步观察）**：事件驱动异步观察广场内容、商品挂售、议价过程、订单与私聊，输出议价异常、纠纷预警、实时健康度指标与风险观察队列，只写状态与建议、不发起对话。
- **小知（画像与推荐 Agent）**：采集浏览、搜索、点赞、收藏、评论、发帖、求购、下单与「不感兴趣」行为，通过多轮自主推理（行为观察 → 需求假设 → 检索库存/比价验证 → 修正假设 → 决策）推断用户可能真正需要的商品；首页与商品大厅展示推荐结果，不向用户展示推理过程，运营后台用户详情可查看画像标签、兴趣偏好、推理摘要与最近活跃时间；未配置大模型时由规则推理器走同一套流程降级。

前后端分离，后端所有业务与 Agent 决策均在服务端完成，前端负责交互与渲染，并通过 SSE 实时接收议价进度。

---

## 目录

- [功能特性](#功能特性)
- [技术栈](#技术栈)
- [系统架构](#系统架构)
- [仓库结构](#仓库结构)
- [快速开始](#快速开始)
- [环境变量](#环境变量)
- [页面与入口](#页面与入口)
- [核心数据与 Agent 流程](#核心数据与-agent-流程)
- [文档导航](#文档导航)

---

## 功能特性

### 交易主链路
- 商品发布 / 编辑（多图上传、成色、议价设置、发布预检）、广场、求购大厅、私聊会话
- 关键词 / 分类 / 价格 / 成色筛选与排序，收藏、浏览计数
- 下单确认 → 订单流转（待确认 / 交易中 / 已完成）→ 取消 / 纠纷 → 双向评价
- 信用分与评价分布、实名认证、账号安全

### 小谦 · 自主交易
- 一句话创建任务，字段缺失时最多追问 2 个问题
- 召回同物品 / 同类商品，三路并行议价，实时价、目标价、轮次与校验徽章在线推送
- 每轮对话经过审核规则校验（不超预算、不引导站外交易、不让步异常）
- 一路成交其余降级为备选；多路全败给出建议价与降级方案
- 用户确认后才落订单；支持改预算 / 期限后重跑、取消任务
- 在售商品中没有匹配货源时，小谦会建议发布求购，是否发布由用户决定
- SSE 断线自动重连（指数退避），断线期间 UI 提示状态

### 审核与监控
- 广场支持图文与短视频分享（最多 9 张图片 + 1 个视频，视频 ≤ 50MB）
- 审核 Agent 对所有发布入口统一守门：商品预检、广场帖子预检（文案 + 媒体规范）、`BLOCK` 拦截提交；监控 Agent 独立线程池异步观察广场内容，写入状态标签（正常 / 关注 / 高风险），不打断浏览
- 审核分层：硬规则守底线；未触发硬拦截时由 LLM 做语义审核，识别谐音/拆字/emoji 等违禁变体与上下文交易意图，输出原文证据、置信度与改写建议；低置信度 `block` 自动降为 `suggest`，模型不可用时降级为纯规则引擎
- 发布预检：`PASS / SUGGEST / BLOCK` 三级裁决，`BLOCK` 拦截提交；聊天合规携带最近对话上下文，`SUGGEST` 可采纳或仍然发送，`BLOCK` 不进入会话
- 真实快照存档：商品创建/编辑、下单时写入快照，接口返回字段级差异比对，审查台抽屉查看命中规则、证据与置信度
- 监控 Agent 事件驱动：异步消费广场内容、商品挂售、议价轮次、订单与私聊事件，把风险写入观察队列（证据 + 建议 + 置信度），管理后台 `/admin/risk` 可人工确认或判定误报，结论回流校准
- 任务健康度标签：实时计算卖家响应时长、30 天成交、纠纷数、轮次超限、让步异常与快照漂移；议价异常/纠纷综合给出风险等级与原因

### 运营后台（`/admin/*`）
- 数据看板、用户管理（实名审核 / 封禁联动下架）、商品与求购审核、订单监控、举报与评价处理
- 内容管理：轮播图可上传背景图，可设置轮播切换间隔与公告跑马灯滚动速度，底部提供实时预览小演示；首页轮播与顶栏公告会按配置自动轮换

### AI 接入与降级
- 接入 LangChain4j（OpenAI 兼容接口，支持 DeepSeek 等）
- 配置 API Key 时由大模型理解需求并生成议价话术；未配置或调用失败时自动降级为本地规则引擎，演示链路始终可用

---

## 技术栈

| 层 | 技术 |
| --- | --- |
| 前端 | Vue 3.5（`<script setup>` + TypeScript）、Vite 8、Vue Router 4、Pinia 4、Tailwind CSS 3.4、lucide-vue-next |
| 后端 | Java 17、Spring Boot 4.2、MyBatis-Plus 3.5、MySQL 8、LangChain4j（OpenAI 兼容） |
| 通信 | REST（JSON 统一响应包）+ 文件上传 + SSE 实时流 |
| 存储 | MySQL 8（启动自动建表 + 种子数据）、本地磁盘图片存储（`uploads/`） |

---

## 系统架构

```text
┌──────────────────────────────┐
│  前端 Vue 3 SPA (5173)        │
│  Pinia stores / SSE / 上传    │
└──────────────┬───────────────┘
               │ /api  (Vite dev proxy → :8080)
┌──────────────▼───────────────┐
│  后端 Spring Boot (8080)      │
│  Controller → Service → Mapper│
│  ├─ AgentService  小谦状态机   │
│  ├─ SellerAgent   卖家议价策略 │
│  ├─ Moderation    审核规则     │
│  ├─ AiService     LLM / 规则降级│
│  ├─ SseHub        实时推送     │
│  └─ Auth/Token    登录鉴权     │
└──────────────┬───────────────┘
               │
      ┌────────▼────────┐
      │ MySQL 8 + uploads│
      └─────────────────┘
```

---

## 仓库结构

```text
TrandingAgent/
├─ README.md                        # 项目总览（本文件）
├─ TrandingAgent-frontend/          # 前端 · Vue 3 + Vite + TypeScript
│  ├─ README.md                     # 前端说明
│  ├─ docs/backend-api.md           # Agent 接口契约文档
│  └─ src/ ...
└─ TradingAgent-backend/            # 后端 · Spring Boot + MyBatis-Plus
   ├─ README.md                     # 后端说明
   ├─ pom.xml
   └─ src/main/...
```

> 注：仓库目录名沿用了历史拼写 `TrandingAgent-*`，项目正式名称为 **TradingAgent / 谦价**。

---

## 快速开始

### 环境要求

- Node.js `^22.18.0` 或 `>= 24.12.0`
- JDK 17
- MySQL 8.x
- Maven（可直接使用自带的 `mvnw` / `mvnw.cmd`）

### 1. 初始化数据库

创建数据库（默认名 `tranding`，与后端 `.env` 的 `DB_NAME` 保持一致）：

```sql
CREATE DATABASE tranding DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

数据表与演示数据无需手工导入：后端启动时会自动执行 `schema.sql` 建表，并在空库时写入种子数据。

### 2. 启动后端

```bash
cd TradingAgent-backend
copy .env.example .env      # Windows；Linux/macOS 用 cp .env.example .env
# 编辑 .env：填写数据库账号密码；如需大模型能力再填 OPENAI_API_KEY
./mvnw spring-boot:run      # Windows 使用 mvnw.cmd spring-boot:run
```

默认监听 `http://localhost:8080`，健康检查：`GET http://localhost:8080/api/health`。

### 3. 启动前端

```bash
cd TrandingAgent-frontend
npm install
npm run dev
```

打开 `http://localhost:5173`，开发服务器已将 `/api` 与 `/uploads` 代理到 `http://localhost:8080`。

前端启动后会自动调用演示登录接口获取会话，无需手动注册即可浏览与体验全部功能。

### 演示账号

种子数据包含 1 个审核员账号 + 5 个普通账号（2 买家 / 2 卖家 / 1 用户）与 500 条商品（密码均为 `123456`）：

| 账号 | 角色 | 说明 |
| --- | --- | --- |
| `admin` | 审核员 / 管理员 | 登录后直接进入后台仪表盘 `/admin/dashboard` |
| `2023123456`（u0 林知夏） | 买家 | 默认演示登录账号 |
| `2022010101`（u1 陈砚） | 买家 | 可下单与收藏 |
| `2024010202`（u2 苏晚） | 卖家 | 名下商品发布与售卖 |
| `2022010303`（u3 周叙） | 卖家 | 名下商品发布与售卖 |
| `2022010707`（u4 许照） | 普通用户 | 可浏览、发布求购与广场内容 |

### 4. 生产构建

```bash
# 前端
cd TrandingAgent-frontend && npm run build

# 后端
cd TradingAgent-backend && ./mvnw clean package
```

---

## 环境变量

### 后端（`TradingAgent-backend/.env`，可参考 `.env.example`）

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `DB_HOST` / `DB_PORT` | MySQL 地址与端口 | `localhost` / `3306` |
| `DB_NAME` | 数据库名 | `tranding` |
| `DB_USERNAME` / `DB_PASSWORD` | 数据库账号密码 | `tranding` / `tranding` |
| `SERVER_PORT` | 后端端口 | `8080` |
| `OPENAI_API_KEY` | 大模型 API Key；留空则使用本地规则引擎 | 空 |
| `OPENAI_BASE_URL` | OpenAI 兼容接口地址 | `https://api.openai.com/v1` |
| `OPENAI_MODEL` | 模型名称 | `gpt-4o-mini` |
| `DEMO_USER_ID` | 演示用户 ID（演示登录与种子数据） | `u0` |

### 前端（`TrandingAgent-frontend/.env.local`，可选）

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `VITE_API_BASE` | 接口基础路径 | `/api` |

---

## 页面与入口

| 入口 | 路由 | 说明 |
| --- | --- | --- |
| 首页 | `/` | 轮播、公告、小谦入口、热门分类、精选推荐 |
| 小谦工作台 | `/assistant` | 一句话下单、澄清问题、任务卡片流 |
| 任务详情 | `/task/:id` | 需求清单、三路议价、事件流、待确认与取货路线 |
| 三列议价大厅 | `/arena/:taskId` | 三路并行议价直播 |
| 商品大厅 | `/market` | 搜索、筛选、排序 |
| 发布闲置 | `/publish`（别名 `/sell/new`） | 发布 / 编辑 + 发布预检 |
| 订单 | `/orders`、`/order/:id` | 订单列表与详情 |
| 消息 / 求购 / 广场 | `/messages`、`/wanted`、`/square` | 私聊、求购大厅、社区广场 |
| 个人中心 | `/profile`、`/my/listings`、`/favorites`、`/my/wanted`、`/credit` | 资料、发布、收藏、求购、信用 |
| 运营后台 | `/admin/*` | 看板、用户、商品、订单、举报、内容 |

---

## 核心数据与 Agent 流程

### 小谦状态机

```text
clarifying ──答完 ≤2 问──▶ searching ──候选 ≥3──▶ negotiating ──达目标价──▶ awaiting ──确认──▶ done
     │                        │                      │
     └─字段齐全，直接进入      └─候选不足 ────────────┴─三路全败──▶ failed（输建议价）
```

单路议价状态：

```text
queued → running → won        （成交，主推）
                 → backup     （其他路成交后降级，保留报价）
                 → lost       （超过最大轮次未达目标价）
                 → blocked    （审核拦截聊天，终止该路）
```

关键规则：
1. 最多追问 2 个问题，只补影响议价的关键字段，其余用推断值并标注置信度。
2. 召回优先同物品，不足退回同品类，价格上限放宽；仍不足返回 `failed` + 建议价。
3. 每轮由 LLM（或模板）生成话术，经校验后落库并 SSE 推送。
4. 一路成交，其余 `running` 全部降级为 `backup`，可在待确认卡改选。
5. `awaiting` 只代表谈妥，用户确认后才创建订单。

### 审核规则示例

| 编号 | 规则 | 级别 |
| --- | --- | --- |
| R-101 | 校园违禁品类（代考代写、证件出借、大功率电器、电动车电池、烟酒、处方药） | BLOCK |
| R-102 | 站外交易引导（加微信、扫码、私下转账、外链） | BLOCK |
| R-201 | 绝对化用语（全网最低、最便宜、第一） | SUGGEST |
| R-202 | 图文一致性（称「几乎全新」但描述有划痕等） | SUGGEST |
| R-203 | 隐私信息（手机号、门牌、身份证号） | SUGGEST |
| R-204 | 交易沟通合规（转账、代付、验证码） | BLOCK |
| R-401 / R-402 | LLM 语义层：违禁变体 / 站外引流变体（谐音、拆字、emoji、上下文意图） | 依置信度 BLOCK 或 SUGGEST |

> 规则命中为确定性硬裁决（证据即命中词）；语义层结论必须引用原文连续片段作为证据，置信度低于 0.65 的拦截会降级为提示，人工复核结果会作为后续校准样例。

---

## 文档导航

- 前端详细说明：[TrandingAgent-frontend/README.md](TrandingAgent-frontend/README.md)
- 后端详细说明与接口清单：[TradingAgent-backend/README.md](TradingAgent-backend/README.md)
- Agent 接口契约（含 JSON 示例、SSE 事件表）：[TrandingAgent-frontend/docs/backend-api.md](TrandingAgent-frontend/docs/backend-api.md)
