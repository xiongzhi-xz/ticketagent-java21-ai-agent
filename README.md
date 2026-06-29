# TicketAgent — 企业智能客服工单 Agent 平台

> 证明 AI 能力（RAG / Agent）可以接入真实业务流程的工程化 AI 应用

## 核心亮点

- 🤖 **RAG + Agent 闭环**：用户提问 → AI 分类 → 向量+关键词 Hybrid Search → AI 答复 → 置信度判断 → 低置信度自动转人工工单 → 人工答复知识沉淀 → 下次 AI 直接命中
- 📊 **三票否决置信度**：向量相似度 + 引用片段 + LLM 自评，任一票否决即转人工，阈值可配置
- 🔄 **知识自进化**：工单解决后自动提名知识候选 → 管理员审核 → Embedding 入库 → 再次命中
- 🏗️ **MQ 异步解耦**：RabbitMQ 解耦转人工、知识提名、Embedding 入库三条链路，消费者幂等
- 📈 **指标驱动**：Micrometer + Prometheus + Grafana 全链路可观测
- 🇨🇳 **中文优化**：bge-m3 1024维中文 Embedding 模型，中文语义区分度 +123%

## 系统架构

```mermaid
graph TB
    subgraph 用户端
        U[终端用户] -->|提问| AskAPI[/api/ask]
        AskAPI -->|SSE 流式答复| U
    end

    subgraph AI 处理链路
        AskAPI --> Classify[问题分类<br/>规则+LLM]
        Classify --> VectorSearch[向量检索<br/>pgvector cosine]
        Classify --> KeywordSearch[关键词检索<br/>ILIKE + 分类标签]
        VectorSearch --> RRF[RRF 合并排序]
        KeywordSearch --> RRF
        RRF --> LLM[Spring AI 生成答复]
        LLM --> Confidence[置信度三票否决]
    end

    subgraph 工单系统
        Confidence -->|低置信度| MQ1[RabbitMQ<br/>handoff queue]
        MQ1 --> HandoffConsumer[创建工单 OPEN]
        HandoffConsumer --> TicketAPI[/api/tickets]
        TicketAPI -->|认领/处理/答复| Agent[坐席]
        Agent -->|提交答复| WriteBack[回写 ask_record]
    end

    subgraph 知识沉淀
        Agent -->|标记沉淀| MQ2[RabbitMQ<br/>nominate queue]
        MQ2 --> NominateConsumer[生成知识候选]
        NominateConsumer --> ReviewAPI[/api/candidates]
        ReviewAPI -->|审核通过| MQ3[RabbitMQ<br/>ingest queue]
        MQ3 --> IngestConsumer[Embedding 入库<br/>kb_chunk]
        IngestConsumer -->|下次命中| VectorSearch
    end

    subgraph 监控
        AskAPI --> Metrics[Micrometer]
        Confidence --> Metrics
        TicketAPI --> Metrics
        Metrics --> Prometheus[Prometheus]
        Prometheus --> Grafana[Grafana Dashboard]
    end
```

## 技术栈

| 层 | 选型 | 说明 |
|---|---|---|
| 语言 | Java 21 | 虚拟线程 + Record + Pattern Matching |
| 框架 | Spring Boot 3.3 | Web + Data JPA + Security + Actuator |
| AI | Spring AI 1.0 M4 | OpenAI 兼容接口（Chat）+ Ollama（Embedding） |
| 向量库 | PostgreSQL 16 + pgvector | cosine similarity 检索 |
| 缓存 | Redis 7 | JWT 黑名单 + 演示级限频 |
| 消息队列 | RabbitMQ 3.13 | 三条异步链路解耦 |
| 监控 | Micrometer + Prometheus + Grafana | 业务指标全链路可观测 |
| Embedding | bge-m3 (1024维) | Ollama 本地运行，中文多语言 |
| Chat | GLM-5.1 | OpenAI 兼容云端 API |
| 前端 | Vue 3 + Element Plus | 三页最小 MVP |
| 部署 | Docker Compose | 一键编排所有服务 |
| 测试 | JUnit 5 + Mockito | 261 单测通过 |

## 项目结构

```
ticketagent-java21-ai-agent/
├── src/main/java/com/ticketagent/
│   ├── auth/          # Spring Security + JWT + @PreAuthorize 三角色鉴权
│   ├── ask/           # 提问入口（同步 + SSE 流式）
│   ├── classify/      # 问题分类（规则优先 + LLM 兜底）
│   ├── kb/            # 知识库：文档、切片、Embedding、检索
│   ├── rag/           # Hybrid Search、RRF 合并、置信度评估
│   ├── ticket/        # 工单实体 + 状态机 + 坐席操作
│   ├── handoff/       # 低置信度 → 创建工单
│   ├── nominate/      # 工单解决 → 知识候选
│   ├── review/        # 管理员审核 → 入库
│   ├── metrics/       # Micrometer 指标 + 业务聚合接口
│   ├── mq/            # RabbitMQ 生产/消费（3 队列）
│   ├── llm/           # Spring AI 封装（超时/重试/降级）
│   └── common/        # 错误码、统一响应、异常处理
├── src/main/resources/
│   └── db/migration/  # Flyway 迁移脚本（V1~V5）
├── frontend/          # Vue 3 前端
├── docker/            # Prometheus + Grafana 配置
├── docker-compose.yml
├── .env.example       # 环境变量模板
├── SPEC.md            # 产品规格文档
├── TASKS.md           # 任务拆分
└── HANDOFF.md         # 交接文档
```

## 快速启动

### 前置条件

| 依赖 | 版本 | 用途 |
|---|---|---|
| Docker & Docker Compose | 最新 | 基础设施编排 |
| JDK 21+ | Temurin | 后端编译运行 |
| Maven 3.9+ | — | Java 构建 |
| Node.js 18+ | — | 前端开发 |
| Ollama | 最新 | 本地 Embedding 模型运行 |

### 1. 配置环境变量

```bash
# 复制环境变量模板
cp .env.example .env

# 编辑 .env，必填项：
# - TRANSIT_API_KEY: 你的 OpenAI 兼容 API Key（如 GLM、DeepSeek、通义千问中转站）
# - TRANSIT_BASE_URL: API 中转站地址
# - AI_MODEL: 模型名称（默认 glm-5.1）
```

> ⚠️ 不要使用 `.env.example` 中的占位符直接运行，必须替换为真实 API 配置。

### 2. 安装 Ollama + Embedding 模型

```bash
# 安装 Ollama（macOS/Linux）
curl -fsSL https://ollama.com/install.sh | sh

# 拉取中文 Embedding 模型（约 1.2GB）
ollama pull bge-m3
```

> Windows 用户从 [ollama.com/download](https://ollama.com/download) 下载安装。  
> Ollama 需保持运行，Embedding 服务依赖 `localhost:11434`。

### 3. 构建后端

```bash
# 编译打包（跳过测试）
mvn package -DskipTests
```

### 4. 启动所有服务

```bash
# Docker Compose 一键启动（包含 PG、Redis、RabbitMQ、app、Prometheus、Grafana）
docker-compose up -d

# 等待健康检查通过（约 30s）
docker-compose ps
```

### 5. 启动前端

```bash
cd frontend
npm install
npm run dev
```

### 服务地址

| 服务 | 地址 | 说明 |
|---|---|---|
| 后端 API | http://localhost:8081 | Spring Boot |
| 前端页面 | http://localhost:5173 | Vue 3（开发模式） |
| RabbitMQ 管理 | http://localhost:15672 | ticketagent / ticketagent123 |
| Grafana | http://localhost:3001 | admin / admin（默认，端口可配置） |
| Prometheus | http://localhost:9091 | 指标拉取（端口可配置） |
| Spring Actuator | http://localhost:8081/actuator/health | 健康检查 |

> 端口可通过 `.env` 配置：`REDIS_PORT`、`GRAFANA_PORT`、`PROMETHEUS_PORT`，避免与本机其他服务冲突。

### 演示账号

| 角色 | 用户名 | 密码 | 首页 |
|---|---|---|---|
| 用户 | user | user123 | /ask |
| 坐席 | agent | agent123 | /tickets |
| 管理员 | admin | admin123 | /dashboard |

## 演示截图

| 登录入口 | 用户提问 |
|---|---|
| ![登录入口](docs/demo/01-login-page.png) | ![用户提问](docs/demo/02-ask-page.png) |

| 坐席工单台 | 管理看板 |
|---|---|
| ![坐席工单台](docs/demo/03-ticket-page.png) | ![管理看板](docs/demo/04-dashboard-page.png) |

## 核心流程

### 流程一：AI 直接命中

```
用户提问"退款多久到账"
  → 分类为"退款"
  → 向量检索命中（bge-m3 相似度 0.7347）
  → 关键词检索命中
  → RRF 合并 → LLM 生成答复
  → 三票全通过 → 直接返回（ANSWERED_BY_AI），耗时 ~6.2s
```

### 流程二：低置信度转人工

```
用户提问"快递丢了怎么办"（首次）
  → RAG 检索无精确匹配（相似度 0.6019 < 0.65）
  → 向量相似度票否决 → 转人工（HANDOFF_REQUESTED）
  → RabbitMQ → 异步创建工单
  → 坐席认领 → 处理 → 提交答复
  → 答复回写 ask_record → 用户可见
```

### 流程三：知识沉淀后再命中

```
工单解决 → 标记知识候选
  → MQ → 生成 knowledge_candidate
  → 管理员审核通过
  → MQ → bge-m3 Embedding 入库（1024维）
  → 下次提问类似问题 → 相似度 0.7371 > 0.65 → AI 直接答复
```

## Embedding 模型

本项目使用 **BAAI/bge-m3**（1024维）中文多语言 Embedding 模型，通过 Ollama 本地运行。

### 选择理由

| 对比项 | nomic-embed-text（旧） | bge-m3（当前） | 提升 |
|---|---|---|---|
| 语言 | 英文为主 | 中文多语言 | 质变 |
| 维度 | 768 | 1024 | 更精细 |
| 中文退款问相似度 | ~0.33 | **0.7347** | +123% |
| 向量阈值 | 0.30（极低，不合理） | **0.65**（合理） | 正常化 |
| 引用片段检查 | 关闭 | **开启** | 严格化 |
| 语义区分力 | 差 | **强** | 质变 |

### 配置项

```yaml
# application.yml
ticketagent:
  embedding:
    dimension: 1024           # bge-m3 维度
  confidence:
    vector-similarity-threshold: 0.65   # 向量相似度阈值
    require-citation: true               # 引用片段检查
    llm-self-eval-enabled: true          # LLM 自评
    handoff-on-any-fail: true            # 三票否决制
```

## 置信度三票否决制

| 票 | 条件 | 默认阈值 |
|---|---|---|
| 向量相似度 | 最高相似度 < 阈值 | 0.65 |
| 引用片段 | 检索结果为空或无引用 | — |
| LLM 自评 | LLM 输出 confidence=low | — |

> 任一票否决即转人工（`handoff-on-any-fail: true`），也可配置为三票全否决才转人工。

## API 概览

| 方法 | 路径 | 角色 | 说明 |
|---|---|---|---|
| POST | /api/auth/login | 公开 | 登录返回 JWT |
| GET | /api/auth/me | 已登录 | 当前用户信息 |
| POST | /api/ask | USER | 提交问题（SSE 流式答复） |
| GET | /api/ask/history | USER | 提问历史 |
| GET | /api/ask/{id} | USER | 提问详情 |
| GET | /api/kb/documents | ADMIN | 知识文档列表 |
| POST | /api/kb/documents | ADMIN | 新增文档 |
| PUT | /api/kb/documents/{id} | ADMIN | 编辑文档 |
| DELETE | /api/kb/documents/{id} | ADMIN | 删除文档 |
| POST | /api/kb/documents/{id}/embed | ADMIN | 触发切片+Embedding |
| GET | /api/tickets | AGENT/ADMIN | 工单列表 |
| GET | /api/tickets/{id} | AGENT/ADMIN | 工单详情 |
| PUT | /api/tickets/{id}/assign | AGENT | 认领工单 |
| PUT | /api/tickets/{id}/resolve | AGENT | 提交答复 |
| PUT | /api/tickets/{id}/close | ADMIN | 关闭工单 |
| GET | /api/candidates | ADMIN | 知识候选列表 |
| PUT | /api/candidates/{id}/approve | ADMIN | 审核通过 |
| PUT | /api/candidates/{id}/reject | ADMIN | 驳回 |
| GET | /api/metrics/dashboard | ADMIN | 看板数据 |
| GET | /api/metrics/failed-questions | ADMIN | 失败问题 Top N |

## Prometheus 指标

```
ticketagent_ask_total{status="answered|handoff"}     提问计数
ticketagent_ask_latency_seconds                      提问延迟
ticketagent_rag_similarity_score                      RAG 相似度累计
ticketagent_ticket_total{status="open|resolved|closed"}  工单计数
ticketagent_knowledge_ingested_total                  知识入库数
ticketagent_llm_token_used_total                      Token 消耗
```

## 测试

```bash
# 单元测试（261 个，无需数据库）
mvn test -Dtest="!TicketAgentApplicationTests"

# 编译检查
mvn compile

# 前端构建
cd frontend && npm run build
```

## 部署架构

```mermaid
graph LR
    subgraph 宿主机
        OLLAMA[Ollama :11434<br/>bge-m3 Embedding]
    end

    subgraph Docker Compose
        APP[Spring Boot :8081]
        PG[PostgreSQL + pgvector :5432]
        REDIS[Redis :6379]
        MQ[RabbitMQ :5672/:15672]
        PROM[Prometheus :9090]
        GRAF[Grafana :3000]
    end

    APP --> PG
    APP --> REDIS
    APP --> MQ
    APP -->|bge-m3 Embedding| OLLAMA
    PROM -->|scrape /actuator/prometheus| APP
    GRAF --> PROM
```

> ⚠️ Ollama 不在 Docker Compose 中，需在宿主机单独运行（GPU 直通配置因环境而异）。

## 简历 Bullet

```
TicketAgent — 企业智能客服工单 Agent 平台
• 设计并实现 AI 嵌入业务流程的智能客服系统：RAG 检索 + 置信度三票否决 + 低置信度自动转人工工单 + 人工答复知识沉淀闭环
• 基于 pgvector Hybrid Search（向量+关键词+RRF）实现知识检索，引用片段可追溯，命中率从 X% 提升至 Y%
• 设计工单状态机 + 事件审计，RabbitMQ 异步解耦知识沉淀链路（候选→审核→Embedding→入库）
• Micrometer + Prometheus + Grafana 构建指标看板：命中率、转人工率、P99 时延、Token 消耗
• Docker Compose 一键部署，Testcontainers 集成测试覆盖全流程
```

## License

MIT
