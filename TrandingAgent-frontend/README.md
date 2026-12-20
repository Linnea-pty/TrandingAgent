# 谦价 · 前端（TrandingAgent-frontend）

> 让每一件旧物，在校园里遇见下一位主人。

「谦价」校园二手交易平台的 Web 前端，基于 **Vue 3 + TypeScript + Vite + Pinia + Tailwind CSS** 构建，采用「浅蓝科幻 HUD」视觉风格。覆盖交易主链路、三 Agent（小谦自主交易 / 审核 / 监控）交互以及运营后台，并通过 REST 与 SSE 对接后端服务。

---

## 技术栈

| 类别 | 选型 |
| --- | --- |
| 框架 | Vue 3.5（`<script setup>` + TypeScript） |
| 构建 | Vite 8 |
| 路由 | Vue Router 4（History 模式、懒加载、`scrollBehavior`） |
| 状态 | Pinia 4（`market` / `agent` / `error` 三个 setup store） |
| 样式 | Tailwind CSS 3.4（自定义色板 / 字体 / 阴影 / 关键帧 / 组件层） |
| 图标 | lucide-vue-next |
| 类型检查 | `vue-tsc --build` |

---

## 快速开始

### 环境要求

- Node.js `^22.18.0` 或 `>= 24.12.0`
- 需要先启动后端服务（默认 `http://localhost:8080`）

### 安装与运行

```bash
npm install        # 安装依赖
npm run dev        # 本地开发，默认 http://localhost:5173
npm run build      # 类型检查 + 生产构建
npm run preview    # 预览构建产物
npm run type-check # 仅类型检查
```

开发服务器已在 [vite.config.ts](vite.config.ts) 中配置代理：

| 路径 | 代理目标 |
| --- | --- |
| `/api` | `http://localhost:8080` |
| `/uploads` | `http://localhost:8080` |

### 环境变量（可选）

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `VITE_API_BASE` | 接口基础路径 | `/api` |

> 应用启动时会自动调用 `/api/auth/demo` 获取演示会话（token 存于 `localStorage` 的 `qianjia:token`），无需手动登录即可体验全部功能。

---

## 功能与页面

### Agent 相关

| 路由 | 页面 | 说明 |
| --- | --- | --- |
| `/assistant` | 小谦工作台 | 一句话输入、示例 chips、澄清问题卡、待确认置顶条、任务网格、审查台入口 |
| `/task/:id` | 任务详情 | 需求清单（原话 / 推断 + 置信度）、三路议价、事件流、审核记录、取货路线、健康度 |
| `/arena/:taskId` | 三列议价大厅 | 三路并行议价实时直播：消息流、当前价、目标价、轮次、校验徽章 |

> 在售商品中没有匹配货源时，任务会标记为「暂无货源」并建议发布求购：任务卡片与任务详情展示「发布求购 / 暂不发布」，选择发布后跳转 `/wanted/new` 并按任务信息预填表单，是否发布由用户决定。

顶栏常驻 `AgentStatusBar`：运行任务数 / 待确认数 / 已省金额，以及 SSE 连接状态（连接中 / 正常 / 连接丢失 / 重连中）。

### 交易主链路

| 路由 | 页面 |
| --- | --- |
| `/` | 首页（轮播、公告、小谦入口、热门分类、精选推荐） |
| `/market` | 商品大厅（关键词、分类、价格、成色、排序） |
| `/product/:id` | 商品详情（多图、卖家名片、收藏 / 举报、立即购买） |
| `/publish`（别名 `/sell/new`） | 发布 / 编辑闲置（多图上传 + 发布预检侧栏 + 审查台） |
| `/checkout/:id` | 下单确认 |
| `/orders`、`/order/:id` | 我的订单、订单详情 |
| `/review/:orderId` | 评价交易 |
| `/messages` | 私聊 / 消息（输入框上方合规提示） |
| `/wanted`、`/wanted/new` | 求购大厅、发布求购 |
| `/square` | 广场社区（支持最多 9 张图片 + 1 个视频；发布前展示审核 Agent 预检结果，发布后展示监控 Agent 观察标记） |

### 个人中心与认证

| 路由 | 页面 |
| --- | --- |
| `/login` | 登录 / 注册（`admin` 审核员账号登录后直接跳转 `/admin/dashboard`） |
| `/verify` | 实名认证 |
| `/security` | 账号安全 |
| `/profile` | 个人主页 |
| `/my/listings`、`/my/wanted`、`/favorites` | 我的发布、我的求购、我的收藏 |
| `/credit` | 信用与评价 |

### 运营后台

| 路由 | 页面 |
| --- | --- |
| `/admin/dashboard` | 数据看板 |
| `/admin/users` | 用户管理 |
| `/admin/products` | 商品 / 求购管理 |
| `/admin/orders` | 交易监控 |
| `/admin/reports` | 举报与评价 |
| `/admin/content` | 轮播与公告（轮播支持上传背景图、可配置轮播切换间隔与公告滚动时长，底部带实时轮播/跑马灯小演示） |

此外包含品牌化 404 页面与按路由重建的 `ErrorBoundary`。

---

## 设计语言：浅蓝科幻（Light Sci-Fi HUD）

| 元素 | 说明 |
| --- | --- |
| 底色 | 雾蓝 `haze #E9F1FB`，叠加柔光与 32px 细网格 |
| 主色 | 电蓝 `azure #0B63F6`、青绿 `teal #00A6B8`、青 `cyan #0B93B3`、紫 `violet #6D5CFF`、荧光 `neon #22D3EE` |
| 文字 | `ink #0A1B2E` / `ink2 #2C4B69` / `ink3 #5E7E9B`，线框 `line #CBDDEF` |
| 字体 | Space Grotesk（标题 / 数字）+ Inter（正文）+ JetBrains Mono（编号、状态） |
| 组件类 | `hud-panel`、`shadow-glow`、`mono-label`、`num-display`、`badge-live` |
| 图形 | 无外链图片，商品图由 `ProductArt.vue` 按品类 + seed 生成 SVG 插画 |

响应式布局：桌面三栏 / 移动端折叠单栏。

---

## 代码组织

```text
src/
├─ main.ts                    # 应用入口
├─ App.vue                    # 前台 AppShell / 后台独立布局
├─ style.css                  # Tailwind 层 + HUD 组件类
├─ types.ts                   # 全局类型定义
├─ router/index.ts            # 路由表、懒加载、标题与滚动行为
├─ api/
│  ├─ http.ts                 # fetch 封装（token、统一响应包、错误映射、上传）
│  ├─ index.ts                # 各业务接口封装 + 会话初始化
│  ├─ agentStream.ts          # SSE 传输层（断线重连、指数退避、事件分发）
│  └─ image.ts                # 图片相关工具
├─ stores/
│  ├─ market.ts               # 商品/订单/求购/社区/会话等业务状态与写操作
│  ├─ agent.ts                # 任务列表、澄清、议价事件处理、确认落单、审核函数
│  └─ error.ts                # 全局错误收集
├─ data/
│  ├─ mock.ts                 # 本地兜底数据
│  └─ agent.ts                # 审核规则常量与展示数据
├─ components/                # 布局、商品、议价路线、审查台、错误边界等通用组件
└─ views/                     # 业务页面（含 admin/ 后台页面）
```

接口契约文档见 [docs/backend-api.md](docs/backend-api.md)。

---

## 运行机制要点

### 会话与初始化

1. 应用启动时读取 `localStorage` 中的 token，没有则调用 `POST /api/auth/demo` 获取演示账号会话。
2. 调用 `GET /api/bootstrap` 一次性拉取用户、商品、订单、求购、帖子、会话、评价、举报、轮播、公告、收藏、统计和 Agent 任务，写入 `useMarketStore` 与 `useAgentStore`。
3. 登录 / 注册成功后清空旧状态并重新 bootstrap。

### SSE 实时流

`src/api/agentStream.ts` 统一封装实时议价流：

- 默认连接 `/api/agent/stream`；指定任务时连接 `/api/agent/tasks/{taskId}/stream`（token 通过查询参数透传）。
- 监听事件：`snapshot`、`task.updated`、`task.status`、`lane.round`、`task.settled`、`task.failed`、`task.done`。
- 断线状态机：`lost → reconnecting → open`，重连采用指数退避（0.8s × 2ⁿ，上限 8s），UI 在顶栏与议价大厅同步提示。

### 错误治理

| 层级 | 行为 |
| --- | --- |
| 组件树 | `ErrorBoundary` 局部替换出错区块，支持重试 / 回首页 / 复制诊断信息 |
| 应用级 | `app.config.errorHandler` + `unhandledrejection` / `window.error` 写入 `useErrorStore` |
| 路由级 | `router.onError` 兜底懒加载 chunk 失败 |
| 接口级 | `http.ts` 统一解析 `{ code, message, data }`，失败抛出 `ApiError` |

---

## 相关文档

- 项目总览：[../README.md](../README.md)
- 后端服务说明：[../TradingAgent-backend/README.md](../TradingAgent-backend/README.md)
- Agent 接口契约（完整 JSON 示例、SSE 事件表、错误码）：[docs/backend-api.md](docs/backend-api.md)
