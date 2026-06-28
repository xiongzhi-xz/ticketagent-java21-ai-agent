# TicketAgent — 企业智能客服工单 Agent 平台

## 项目目标

证明 AI 能力（RAG / Agent）可以接入真实业务系统，做成有流程、有状态、有兜底、有指标的 AI 应用。

核心定位：不是"用户问一句 AI 回一句"的聊天 Demo，而是：
用户提交问题 → AI 分类 → RAG 检索知识库 → AI 生成建议答复+引用依据 → 置信度判断 → 低置信度转人工工单 → 人工处理 → 处理结果沉淀为知识候选 → 管理员审核入库 → 后台统计命中率、转人工率、失败问题。

## 目标用户

企业内部客服、售后、技术支持、小型 SaaS 服务团队。

三种角色：
- **USER（终端用户）**：提交问题，查看答复
- **AGENT（客服坐席）**：处理工单，提供人工答复
- **ADMIN（管理员）**：审核知识候选，查看指标看板

## 核心场景

### 场景一：AI 直接命中
用户提问"退款多久到账" → AI 分类为"退款" → RAG 检索命中知识片段 → 置信度 HIGH → 直接返回答复+引用来源

### 场景二：低置信度转人工
用户提问"我的订单 #12345 物流卡了三天" → RAG 检索无精确匹配 → 置信度 LOW → 自动创建工单 → 坐席处理

### 场景三：人工答复沉淀知识
坐席处理完工单 → 系统生成知识候选 → 管理员审核通过 → Embedding 入库 → 下次类似问题 AI 可直接命中

## MVP 功能清单

### 1. 知识库管理
- [x] 知识文档 CRUD（标题、内容、分类、状态）
- [x] 文档切片（按段落/固定长度）
- [x] 切片 Embedding（Spring AI + pgvector）
- [x] 知识分类标签

### 2. 智能提问
- [x] 用户提交问题接口
- [x] 问题分类（规则优先 + LLM 兜底）
- [x] RAG 检索（Hybrid Search: 向量召回 + 关键词召回 + RRF 合并）
- [x] AI 生成建议答复（含引用片段）
- [x] 置信度评估（三票否决制）
- [x] SSE 流式返回答复
- [x] 提问记录持久化

### 3. 工单系统
- [x] 低置信度自动创建工单
- [x] 工单状态机流转
- [x] 坐席认领/处理/答复
- [x] 工单事件审计流水

### 4. 知识沉淀
- [x] 工单解决后生成知识候选
- [x] 管理员审核（通过/驳回）
- [x] 审核通过后自动 Embedding 入库

### 5. 指标统计
- [x] RAG 命中率
- [x] 转人工率
- [x] 平均处理时长
- [x] 失败问题 Top N
- [x] Token 消耗统计

### 6. 认证鉴权
- [x] JWT 登录
- [x] Spring Security + @PreAuthorize 三角色鉴权（USER / AGENT / ADMIN）

### 7. 前端（最小三页）
- [x] 用户提问页（提问框 + SSE 流式 + 历史记录）
- [x] 坐席工单台（工单列表 + 处理 + 答复）
- [x] 管理看板（知识审核 + 指标图表）

### 8. 基础设施
- [x] Docker Compose 一键启动
- [x] Prometheus + Grafana 监控
- [x] Spring Actuator 健康检查

## 非 MVP 功能（第一版明确不做）

- 多租户
- 复杂 RBAC（数据权限、字段权限、菜单权限）
- 全渠道接入（微信、邮件、抖音）
- 语音 / ASR / TTS
- 实时坐席系统（WebSocket 推送）
- 低代码工作流引擎
- 多模型路由 UI
- 模型微调 / 自托管 LLM
- 复杂的客户/会话/分组体系
- Sentinel 限流降级（TicketRush 已证明）
- 多轮长对话（只做单轮 + 短上下文）

## 技术架构

### 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Java 21 |
| 框架 | Spring Boot 3.x |
| AI | Spring AI（OpenAI 兼容接口） |
| 向量库 | PostgreSQL + pgvector |
| 缓存 | Redis（RAG 检索结果短期缓存、JWT 黑名单、演示级限频，不作为核心链路依赖） |
| 消息队列 | RabbitMQ |
| 监控 | Micrometer + Prometheus + Grafana |
| 前端 | Vue 3 + Element Plus |
| 部署 | Docker Compose |
| 测试 | JUnit 5 + Testcontainers（进阶） |

### 工程结构

```
com.ticketagent
├── auth          Spring Security + JWT + @PreAuthorize 三角色鉴权
├── ask           提问入口（同步 + SSE 流式）
├── classify      问题分类（规则优先 + LLM 兜底）
├── kb            知识库：文档、切片、Embedding、检索
├── rag           Hybrid 检索、RRF 合并、引用、置信度评估
├── ticket        工单实体 + 状态机 + 坐席操作
├── handoff       低置信度 → 创建工单
├── nominate      工单解决 → 知识候选
├── review        管理员审核 → 入库
├── metrics       Micrometer 指标 + 业务聚合接口
├── mq            RabbitMQ 生产/消费
├── llm           Spring AI 封装（超时/重试/降级）
└── common        错误码、统一响应、异常处理
```

### 部署架构

```
docker-compose.yml
├── app (Spring Boot)
├── postgres (+ pgvector 扩展)
├── redis
├── rabbitmq
├── prometheus
└── grafana
```

## 数据模型草案

### kb_document（知识文档）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| title | VARCHAR(200) | 标题 |
| content | TEXT | 原文内容 |
| category | VARCHAR(50) | 分类标签 |
| status | VARCHAR(20) | ACTIVE / ARCHIVED |
| created_at | TIMESTAMP | |
| updated_at | TIMESTAMP | |

### kb_chunk（知识切片）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| document_id | BIGINT FK | 所属文档 |
| content | TEXT | 切片内容 |
| embedding | vector(N) | 向量，维度由 ticketagent.embedding.dimension 配置决定 |
| chunk_index | INT | 片段序号 |
| token_count | INT | Token 数 |
| created_at | TIMESTAMP | |

### ask_record（提问记录）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| user_id | BIGINT FK | 提问用户 |
| question | TEXT | 原始问题 |
| category | VARCHAR(50) | 分类结果 |
| answer | TEXT | AI 答复 |
| citations | JSONB | 引用片段列表 |
| confidence_score | DECIMAL(3,2) | 综合置信度 |
| confidence_detail | JSONB | 三票详情 |
| status | VARCHAR(20) | PENDING / ANSWERED_BY_AI / HANDOFF_REQUESTED / HUMAN_RESOLVED |
| token_used | INT | 本次消耗 Token |
| latency_ms | INT | 响应耗时 |
| created_at | TIMESTAMP | |

### ticket（工单）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| ask_record_id | BIGINT FK | 关联提问 |
| assignee_id | BIGINT FK | 指派坐席 |
| status | VARCHAR(20) | 状态 |
| priority | VARCHAR(10) | LOW/MEDIUM/HIGH |
| resolution | TEXT | 人工答复 |
| created_at | TIMESTAMP | |
| updated_at | TIMESTAMP | |
| resolved_at | TIMESTAMP | 解决时间 |
| closed_at | TIMESTAMP | 关闭时间 |

### ticket_event（工单事件）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| ticket_id | BIGINT FK | |
| event_type | VARCHAR(30) | CREATED/ASSIGNED/RESOLVED 等 |
| operator_id | BIGINT | 操作人 |
| detail | JSONB | 事件详情 |
| created_at | TIMESTAMP | |

### knowledge_candidate（知识候选）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| ticket_id | BIGINT FK | 来源工单 |
| question | TEXT | 原始问题 |
| answer | TEXT | 人工答复 |
| status | VARCHAR(20) | PENDING/APPROVED/REJECTED |
| reviewer_id | BIGINT | 审核人 |
| reviewed_at | TIMESTAMP | |
| created_at | TIMESTAMP | |

### sys_user（用户）

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | |
| username | VARCHAR(50) | |
| password | VARCHAR(100) | BCrypt |
| role | VARCHAR(20) | USER/AGENT/ADMIN |
| nickname | VARCHAR(50) | |
| status | VARCHAR(10) | ACTIVE/DISABLED |
| created_at | TIMESTAMP | |

## 核心状态流转

### 提问记录状态

```
PENDING → ANSWERED_BY_AI（置信度 HIGH）
PENDING → HANDOFF_REQUESTED（置信度 LOW，任一票否决）
HANDOFF_REQUESTED → HUMAN_RESOLVED（坐席提交答复回写后）
```

### 工单状态

```
OPEN → ASSIGNED → IN_PROGRESS → RESOLVED → KNOWLEDGE_NOMINATED → CLOSED
                                         → CLOSED（坐席选择不沉淀）
OPEN → CLOSED（管理员直接关闭）
```

### 知识候选状态

```
PENDING → APPROVED → INGESTED（Embedding 完成）
PENDING → REJECTED
```

## API 设计草案

### 认证

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | /api/auth/login | 登录，返回 JWT |
| GET | /api/auth/me | 当前用户信息 |

### 提问

| 方法 | 路径 | 说明 | 角色 |
|---|---|---|---|
| POST | /api/ask | 提交问题，返回 SSE 流式答复（前端使用 fetch + ReadableStream） | USER |
| GET | /api/ask/history | 提问历史 | USER |
| GET | /api/ask/{id} | 提问详情 | USER |

> SSE 方案说明：使用 POST + `text/event-stream` 响应，前端通过 `fetch` + `ReadableStream` 消费（EventSource 仅支持 GET，不适用）。Spring Boot 端使用 `SseEmitter` 或 `Flux<ServerSentEvent>` 实现。

### 知识库

| 方法 | 路径 | 说明 | 角色 |
|---|---|---|---|
| GET | /api/kb/documents | 文档列表 | ADMIN |
| POST | /api/kb/documents | 新增文档 | ADMIN |
| PUT | /api/kb/documents/{id} | 编辑文档 | ADMIN |
| DELETE | /api/kb/documents/{id} | 删除文档 | ADMIN |
| POST | /api/kb/documents/{id}/embed | 触发切片+Embedding | ADMIN |

### 工单

| 方法 | 路径 | 说明 | 角色 |
|---|---|---|---|
| GET | /api/tickets | 工单列表 | AGENT/ADMIN |
| GET | /api/tickets/{id} | 工单详情 | AGENT/ADMIN |
| PUT | /api/tickets/{id}/assign | 认领 | AGENT |
| PUT | /api/tickets/{id}/resolve | 提交答复 | AGENT |
| PUT | /api/tickets/{id}/close | 关闭 | ADMIN |

### 知识候选

| 方法 | 路径 | 说明 | 角色 |
|---|---|---|---|
| GET | /api/candidates | 候选列表 | ADMIN |
| PUT | /api/candidates/{id}/approve | 审核通过 | ADMIN |
| PUT | /api/candidates/{id}/reject | 驳回 | ADMIN |

### 指标

| 方法 | 路径 | 说明 | 角色 |
|---|---|---|---|
| GET | /api/metrics/dashboard | 看板数据 | ADMIN |
| GET | /api/metrics/failed-questions | 失败问题 Top N | ADMIN |

## RAG / Agent 流程设计

### 检索流程

```
用户问题
  → 问题分类（classify）
  → 查询改写（可选，第一版可不做）
  → Hybrid Search:
      ├── 向量召回（pgvector cosine similarity, top 5）
      └── 关键词召回（ILIKE + 分类标签匹配, top 5）
         注：中文场景不依赖 PostgreSQL 原生 full-text search，
         MVP 使用关键词规则表 + ILIKE 模糊匹配 + 分类标签召回，
         后续可引入 jieba 分词或外部搜索引擎
  → RRF 合并排序
  → 取 Top 3 片段作为 Context
  → Prompt 组装（system prompt + context + user question）
  → LLM 生成答复（SSE 流式）
  → 提取引用片段
  → 返回
```

### 置信度评估（三票否决制）

任意一条命中即判定为低置信度，触发转人工：

| 票 | 条件 | 阈值 |
|---|---|---|
| 向量相似度票 | 最高相似度 < 阈值 | 可配置，默认 0.75 |
| 引用片段票 | 检索结果为空或无相关片段 | — |
| LLM 自评票 | LLM 在答复中自评 confidence=low | Prompt 要求 LLM 输出置信度标签 |

**配置项**（application.yml）：

```yaml
ticketagent:
  embedding:
    dimension: 1536  # 与 Embedding 模型绑定，默认 text-embedding-3-small = 1536
  confidence:
    vector-similarity-threshold: 0.75
    require-citation: true
    llm-self-eval-enabled: true
    handoff-on-any-fail: true  # 三票否决制
```

### 问题分类

规则优先 + LLM 兜底：

1. 关键词规则匹配（退款、物流、发票、保修 → 对应分类）
2. 规则未命中 → LLM Few-shot 分类
3. 分类结果写入 ask_record.category

## 人工工单流程设计

```
置信度 LOW
  → 发送 MQ 消息（ask.handoff queue）
  → Consumer 创建工单（status=OPEN）
  → 坐席在工单台看到新工单
  → 坐席认领（OPEN → ASSIGNED）
  → 坐席处理（ASSIGNED → IN_PROGRESS）
  → 坐席提交答复（IN_PROGRESS → RESOLVED）
  → 答复回写到 ask_record
  → 用户可查看答复
```

## 知识沉淀流程设计

```
工单 RESOLVED
  → 发送 MQ 消息（ticket.resolved queue）
  → Consumer 生成知识候选（question + resolution → knowledge_candidate）
  → 管理员在看板审核
  → 审核通过
  → 发送 MQ 消息（knowledge.approved queue）
  → Consumer 执行：
      1. 创建 kb_document
      2. 切片
      3. Embedding
      4. 写入 kb_chunk
  → 下次类似问题可被 RAG 命中
```

## 指标看板设计

### 核心指标

| 指标 | 计算方式 | 展示 |
|---|---|---|
| RAG 命中率 | ANSWERED_BY_AI / 总提问 × 100% | 趋势折线 |
| 转人工率 | HANDOFF / 总提问 × 100% | 趋势折线 |
| 平均响应时长 | avg(latency_ms) | 数值卡片 |
| 平均工单处理时长 | avg(resolved_at - created_at) | 数值卡片 |
| 失败问题 Top N | HANDOFF 状态的问题按分类聚合 | 表格 |
| 知识沉淀数 | INGESTED 状态候选数 | 数值卡片 |
| Token 消耗 | sum(token_used) 按天聚合 | 柱状图 |

### Prometheus 指标

```
ticketagent_ask_total{status="answered|handoff"}
ticketagent_ask_latency_seconds
ticketagent_rag_similarity_score
ticketagent_ticket_total{status="open|resolved|closed"}
ticketagent_knowledge_ingested_total
ticketagent_llm_token_used_total
```

## 测试策略

### 第一阶段（MVP 必须）

- **单元测试**：置信度计算、状态机迁移、RRF 合并算法、分类规则引擎、错误码
- **接口测试**：核心 API 手动验证 + Swagger
- **Docker Compose 本地验证**：三类问题闭环跑通

### 第二阶段（进阶）

- **集成测试**：Testcontainers 起 PostgreSQL + RabbitMQ，覆盖全流程
- **RAG Eval**：10 条问题清单 + 命中率回归脚本
- **压测**：简单 JMeter 脚本验证基础吞吐

## 验收标准

1. docker-compose up 一键启动，所有服务健康
2. 三类演示问题跑通：AI 命中 / 转人工 / 沉淀后再命中
3. 前端三页可操作：提问 → 流式答复 / 工单台 → 处理 / 看板 → 审核 + 指标
4. 单测覆盖核心算法，CI 通过
5. Grafana 看板可展示核心指标
6. README 含架构图、演示 GIF、快速启动指南

## 演示数据集

主题：**电商售后场景**

| 类型 | 示例问题 | 预期行为 |
|---|---|---|
| AI 命中 | "退款多久到账" / "如何申请发票" | RAG 检索命中，直接答复 |
| 转人工 | "订单 #12345 物流卡了三天" / "我要投诉快递员" | 置信度 LOW，创建工单 |
| 沉淀后命中 | "跨境订单退货流程"（首次转人工，沉淀后可命中） | 第一次转人工→沉淀→第二次直接答复 |

初始知识库预置：退款政策、发票申请流程、退换货规则、保修条款。

## README 展示重点

- 架构图（Mermaid / 手绘）
- 核心流程图（提问→分类→RAG→置信度→工单→沉淀）
- 快速启动（docker-compose up）
- 演示 GIF / 录屏
- 技术亮点 bullet
- 指标看板截图

## 简历 Bullet 预期

```
TicketAgent — 企业智能客服工单 Agent 平台
• 设计并实现 AI 嵌入业务流程的智能客服系统：RAG 检索 + 置信度三票否决 + 低置信度自动转人工工单 + 人工答复知识沉淀闭环
• 基于 pgvector Hybrid Search（向量+关键词+RRF）实现知识检索，引用片段可追溯，命中率从 X% 提升至 Y%
• 设计工单状态机 + 事件审计，RabbitMQ 异步解耦知识沉淀链路（候选→审核→Embedding→入库）
• Micrometer + Prometheus + Grafana 构建指标看板：命中率、转人工率、P99 时延、Token 消耗
• Docker Compose 一键部署，Testcontainers 集成测试覆盖全流程
```
