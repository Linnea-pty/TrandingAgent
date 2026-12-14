# 谦价 · 校园二手交易平台（TradingAgent）

> 让每一件旧物，在校园里遇见下一位主人。

「谦价」是一个面向高校的二手交易平台，在常规二手交易闭环（发布、检索、下单、订单流转、评价、社区、后台运营）之上，引入了三个 Agent：

- **小谦（自主交易 Agent）**：一句话说出需求 → 澄清（最多 2 问）→ 召回候选 → 三路并行议价 → 待确认 → 确认后生成订单。
- **审核 Agent（同步守门）**：发布预检、聊天合规、违禁品类识别、快照存档，拦在动作之前。
- **监控 Agent（异步观察）**：议价异常、纠纷预警、健康度标签，只写状态、不发起对话。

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
- SSE 断线自动重连（指数退避），断线期间 UI 提示状态

### 审核与监控
- 发布预检：`PASS / SUGGEST / BLOCK` 三级裁决，`BLOCK` 拦截提交
- 聊天合规提示：`SUGGEST` 可采纳或仍然发送，`BLOCK` 不进入会话
- 商品快照存档与纠纷字段比对，审查台抽屉查看命中规则与固定证据
- 任务健康度标签（轮次超限、让步异常、卖家响应慢等）

### 运营后台（`/admin/*`）
- 数据看板、用户管理（实名审核 / 封禁联动下架）、商品与求购审核、订单监控、举报与评价处理、轮播与公告管理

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

---

## 文档导航

- 前端详细说明：[TrandingAgent-frontend/README.md](TrandingAgent-frontend/README.md)
- 后端详细说明与接口清单：[TradingAgent-backend/README.md](TradingAgent-backend/README.md)
- Agent 接口契约（含 JSON 示例、SSE 事件表）：[TrandingAgent-frontend/docs/backend-api.md](TrandingAgent-frontend/docs/backend-api.md)
