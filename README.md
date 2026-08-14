# 智旅星图-Spring AI 智能旅行规划助手

基于 **Spring AI + Vue 3** 构建的全栈智能旅行推荐助手，通过 AI 多轮对话帮助用户生成个性化行程规划，集成高德地图实现路径规划、天气查询，并支持基于 RAG 的知识库检索，以及行程单导出为 PDF / Markdown 文档。

---

## 技术栈

### 后端

| 技术 | 版本 | 说明 |
|------|------|------|
| Spring Boot | 3.3.5 | 核心框架 |
| Spring AI | 1.1.5 | AI 集成框架（对接 LLM、Tool Calling、RAG） |
| MyBatis-Plus | 3.5.10 | ORM 框架，简化数据库操作 |
| MySQL | 8.x | 关系型数据库，存储用户和规划数据 |
| Redis | - | 缓存、向量存储（RAG 知识库） |
| MinIO | 8.2.2 | 对象存储，用于头像等文件存储 |
| Reactor Core | - | 响应式编程，支持 SSE 流式输出 |
| FastJSON | 2.0.40 | JSON 解析 |
| Spring Security Crypto | - | BCrypt 密码加密 |
| JWT (jjwt) | 2.0.0 | 用户身份认证 |
| Apache PDFBox | - | PDF 文档生成 |

### 前端

| 技术 | 说明 |
|------|------|
| Vue 3 | 渐进式 JavaScript 框架 |
| Vite | 构建工具 |
| Element Plus | UI 组件库 |
| Pinia | 状态管理 |
| Vue Router | 路由管理 |
| Axios | HTTP 请求 |
| 高德地图 JS API | 地图展示 |

### AI / LLM

| 能力 | 实现 |
|------|------|
| 对话模型 | DeepSeek V4 Flash（通过 OpenAI 兼容接口对接） |
| 嵌入模型 | nomic-embed-text（本地 Ollama） |
| 向量存储 | Redis Vector Store |
| RAG 检索 | QuestionAnswerAdvisor + PDF 文档读取 |
| Tool Calling | 天气查询、路径规划、规划数据库查询 |

### 第三方 API

| API | 用途 |
|-----|------|
| 高德地图天气 API | 实时天气查询 + 4 天预报 |
| 高德地图地理编码 API | 地址 → 坐标转换 |
| 高德地图路径规划 API | 驾车 / 公交 / 步行 / 骑行路线规划 |

---

## 功能介绍

### 1. AI 智能对话

- **多轮对话**：基于 Spring AI 的 ChatClient 实现上下文感知的多轮对话
- **SSE 流式输出**：通过 Server-Sent Events 实现 AI 回复的逐字/逐段流式渲染，提升用户体验
- **会话管理**：支持创建、删除、清空会话，按时间倒序展示会话列表
- **历史消息分页**：支持分页加载历史对话消息

### 2. 旅行规划生成

- **结构化规划**：用户填写目的地、日期、人数、偏好等信息后，AI 生成包含以下内容的完整规划：
  - 行程概览（标题、目的地、日期、节奏、住宿偏好）
  - 预算详情（总预算、各项分配、每日花费预估）
  - 每日行程（景点安排、餐饮推荐、交通指引）
  - 地图点位（景点坐标、标记展示）
  - 交通段详情（出行方式、距离、耗时）
- **持久化存储**：规划结果存入 MySQL，支持历史规划查看、删除
- **一键导出**：支持将规划导出为 PDF 或 Markdown 文档，方便保存和分享

### 3. 天气查询

- 实时天气查询（温度、风向、湿度）
- 未来 4 天天气预报
- AI 对话中自动调用天气工具（Tool Calling）

### 4. 路径规划

- 支持驾车、公共交通、步行、骑行四种出行方式
- AI 对话中根据用户需求自动调用路径规划工具
- 返回距离、耗时、换乘方案等详细信息

### 5. RAG 知识库

- 基于 Redis 向量存储构建旅行知识库
- 使用 PDF 文档读取器解析旅行攻略文档（`travel.txt`）
- AI 回答时优先检索知识库内容，提供具体的地址、价格、营业时间等信息
- 支持知识增强后的行程规划

### 6. 用户系统

- **注册 / 登录**：验证码 + 用户名密码 + BCrypt 加密
- **JWT 认证**：基于 Token 的无状态认证，拦截器统一校验
- **个人资料**：昵称、邮箱、性别、生日、个人简介
- **头像上传**：MinIO 对象存储，支持图片上传和 URL 访问
- **旅行历史**：查看和管理个人历史旅行规划

### 7. 行程单导出

- **PDF 导出**：将行程规划一键导出为排版精美的 PDF 文档，包含行程概览、每日行程、预算明细、地图点位等完整信息
- **Markdown 导出**：将行程规划导出为 Markdown 格式，便于在 GitHub、Notion 等平台查看和分享
- **多模板支持**：提供多种导出模板，支持自定义样式
- **文件下载**：导出文件直接下载到本地，无需二次处理

---

## 项目结构

```
code/
├── SpringAI-Backend/              # 后端项目
│   ├── src/main/java/com/cykj/
│   │   ├── common/                # 通用类（Result 统一响应、Constants）
│   │   ├── config/                # 配置类（AI、MinIO、RAG、Redis、WebMvc）
│   │   ├── controller/            # 控制器（Auth、Chat、Plan、User、Export）
│   │   ├── dto/                   # 数据传输对象
│   │   ├── entity/                # 数据库实体
│   │   ├── exception/             # 全局异常处理
│   │   ├── function/              # AI 工具函数（天气、路径、规划查询）
│   │   ├── interceptor/           # 登录拦截器
│   │   ├── mapper/                # MyBatis Mapper
│   │   ├── service/               # 业务逻辑层（含 PDF/Markdown 导出服务）
│   │   └── util/                  # 工具类（JWT、MinIO、验证码、用户上下文）
│   ├── src/main/resources/
│   │   ├── db/schema.sql          # 数据库建表脚本
│   │   ├── application.yml       # 应用配置
│   │   └── travel.txt             # 旅行知识库文档
│   └── pom.xml                    # Maven 依赖配置
│
└── SpringAi-Vue-User/             # 前端项目
    ├── src/
    │   ├── api/                   # API 接口封装（含导出接口）
    │   ├── components/plan/       # 规划详情组件（含 PDF/Markdown 导出）
    │   ├── composables/           # 组合式函数（地图）
    │   ├── router/                # 路由配置
    │   ├── stores/                # Pinia 状态管理
    │   ├── views/                 # 页面视图
    │   │   ├── LoginView.vue      # 登录 / 注册页
    │   │   ├── ChatView.vue       # AI 对话页
    │   │   ├── PlanView.vue       # 行程规划表单页
    │   │   ├── ChecklistView.vue  # 规划结果详情页（含导出功能）
    │   │   ├── UserCenterView.vue # 用户中心页
    │   │   └── MainLayout.vue     # 主布局
    │   └── App.vue
    └── package.json
```

---

## 快速开始

### 环境要求

- **JDK 17+**
- **Node.js 18+**
- **MySQL 8.x**
- **Redis 6.x**（需支持向量存储）
- **MinIO**（对象存储）
- **Maven 3.8+**
- **Ollama**（本地嵌入模型，可选）

### 后端启动

**1. 创建数据库并导入表结构**

```sql
CREATE DATABASE travel_planning_agent DEFAULT CHARSET utf8mb4;
USE travel_planning_agent;
-- 执行 SpringAI-Backend/src/main/resources/db/schema.sql
```

**2. 修改配置**

编辑 `SpringAI-Backend/src/main/resources/application.yml`，修改以下配置：

- `spring.datasource.url` / `username` / `password`：MySQL 数据库连接
- `spring.data.redis.host` / `port` / `password`：Redis 连接
- `minio.url` / `accessKey` / `secretKey`：MinIO 连接
- `spring.ai.openai.api-key` / `base-url` / `model`：LLM 模型配置
- `weather.api-key` / `amap.api-key`：高德地图 API Key

**3. 启动后端**

```bash
cd SpringAI-Backend
mvn spring-boot:run
```

服务默认启动在 `http://localhost:8080/api`

### 前端启动

**1. 安装依赖**

```bash
cd SpringAi-Vue-User
npm install
```

**2. 配置环境变量**

编辑 `.env.development`，设置后端 API 地址：

```
VITE_API_BASE_URL=http://localhost:8080/api
```

**3. 启动前端**

```bash
npm run dev
```

前端默认启动在 `http://localhost:5173`

---

## API 接口概览

### 认证模块 `/auth`

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/auth/captcha` | 获取图形验证码 |
| POST | `/auth/register` | 用户注册 |
| POST | `/auth/login` | 用户登录（返回 JWT） |

### 用户模块 `/user`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/user/upload/avatar` | 上传头像到 MinIO |
| GET | `/user/profile` | 获取当前用户资料 |
| PUT | `/user/profile` | 更新用户资料 |

### 对话模块 `/chat`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/chat/session` | 创建新会话 |
| GET | `/chat/sessions` | 获取会话列表 |
| DELETE | `/chat/session/{sessionId}` | 删除会话 |
| GET | `/chat/session/{sessionId}/messages` | 分页获取消息 |
| POST | `/chat/send` | 发送消息（SSE 流式回复） |
| DELETE | `/chat/session/{sessionId}/messages` | 清空会话消息 |

### 规划模块 `/plan`

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/plan/generate` | 生成 AI 旅行规划 |
| GET | `/plan/history` | 获取历史规划列表 |
| GET | `/plan/result/latest` | 获取最新规划 |
| GET | `/plan/result/{planId}` | 获取指定规划详情 |
| DELETE | `/plan/result/{planId}` | 删除指定规划 |
| GET | `/plan/export/pdf/{planId}` | 导出行程单为 PDF 文件 |
| GET | `/plan/export/md/{planId}` | 导出行程单为 Markdown 文件 |

---

## AI 工具函数

本项目通过 Spring AI 的 Tool Calling 机制，为 AI 大模型注册了以下工具：

| 工具 | 类名 | 说明 |
|------|------|------|
| 天气查询 | `WeatherFunction` | 查询指定城市的实时天气或 4 天预报 |
| 路径规划 | `AmapRouteFunction` | 查询两点之间的驾车/公交/步行/骑行路线 |
| 规划查询 | `PlanQueryFunction` | 查询当前用户的历史旅行规划记录 |

AI 在对话时会根据用户意图自动选择调用合适的工具，结合 RAG 知识库和自身模型能力，提供准确、详实的旅行建议。

---

## 许可证

本项目仅供学习交流使用。
