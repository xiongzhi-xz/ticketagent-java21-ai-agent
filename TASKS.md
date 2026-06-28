# TicketAgent — 任务拆分

## 阶段一：项目骨架 + 数据库

### Task 1.1 — Spring Boot 项目初始化

- **目标**：创建 Maven 项目骨架，配置基础依赖
- **输入**：SPEC.md 技术栈定义
- **输出**：可启动的空 Spring Boot 3 项目
- **涉及文件**：pom.xml, application.yml, 主启动类, package 结构
- **验收标准**：`mvn spring-boot:run` 启动成功，访问 `/actuator/health` 返回 UP
- **是否需要测试**：否

### Task 1.2 — Docker Compose 基础设施

- **目标**：编排 PostgreSQL(pgvector)、Redis、RabbitMQ、Prometheus、Grafana
- **输入**：SPEC.md 部署架构
- **输出**：docker-compose.yml + 各服务配置文件
- **涉及文件**：docker-compose.yml, docker/, prometheus.yml, grafana provisioning
- **验收标准**：`docker-compose up -d` 所有容器健康，pg 可连接，RabbitMQ 管理面板可访问
- **是否需要测试**：否（手动验证）

### Task 1.3 — 数据库 Schema 初始化

- **目标**：创建所有表结构 + pgvector 扩展
- **输入**：SPEC.md 数据模型草案
- **输出**：SQL 迁移脚本
- **涉及文件**：src/main/resources/db/migration/ (Flyway 脚本)
- **验收标准**：应用启动后 Flyway 自动执行，所有表存在，pgvector 扩展启用
- **是否需要测试**：否

### Task 1.4 — 统一响应 + 错误码 + 异常处理

- **目标**：定义统一返回格式、业务错误码、全局异常处理器
- **输入**：常见 REST API 规范
- **输出**：R<T> 响应体、ErrorCode 枚举、GlobalExceptionHandler
- **涉及文件**：common 包
- **验收标准**：随意抛出 BusinessException，返回结构化 JSON 错误响应
- **是否需要测试**：是（单测 ErrorCode 映射）

---

## 阶段二：认证鉴权

### Task 2.1 — 用户实体 + JWT 工具

- **目标**：sys_user 实体映射 + JWT 生成/解析工具类
- **输入**：SPEC.md sys_user 表设计
- **输出**：SysUser 实体、JwtUtil、UserRepository
- **涉及文件**：auth 包
- **验收标准**：单测验证 JWT 生成、解析、过期判断
- **是否需要测试**：是

### Task 2.2 — 登录接口 + Spring Security 鉴权

- **目标**：POST /api/auth/login 返回 JWT；Spring Security + @PreAuthorize 角色鉴权
- **输入**：Task 2.1 输出
- **输出**：AuthController、JwtAuthenticationFilter、SecurityConfig、UserDetailsService 实现
- **涉及文件**：auth 包
- **验收标准**：登录获取 token；带 token 访问受保护接口正常；无 token 返回 401；角色不符返回 403
- **是否需要测试**：是（接口层面手动 + 单测 Filter 逻辑）

### Task 2.3 — 初始化演示用户数据

- **目标**：Flyway 脚本插入三个演示用户（user/agent/admin）
- **输入**：三角色定义
- **输出**：data.sql 或 Flyway V2 脚本
- **涉及文件**：db/migration/
- **验收标准**：启动后可用 user/user123、agent/agent123、admin/admin123 登录
- **是否需要测试**：否

---

## 阶段三：知识库核心

### Task 3.1 — 知识文档 CRUD

- **目标**：kb_document 实体 + CRUD 接口
- **输入**：SPEC.md 知识库管理
- **输出**：KbDocument 实体、Repository、Service、Controller
- **涉及文件**：kb 包
- **验收标准**：ADMIN 角色可增删改查文档；非 ADMIN 返回 403
- **是否需要测试**：是（Service 单测）

### Task 3.2 — 文档切片

- **目标**：按段落/固定长度对文档进行切片
- **输入**：kb_document.content
- **输出**：切片列表写入 kb_chunk 表（不含 embedding）
- **涉及文件**：kb 包（ChunkService）
- **验收标准**：一篇 2000 字文档切成若干片段，每片不超过 500 token，chunk_index 连续
- **是否需要测试**：是（切片算法单测）

### Task 3.3 — Embedding 生成 + 存储

- **目标**：调用 Spring AI EmbeddingModel 生成向量，写入 kb_chunk.embedding
- **输入**：kb_chunk.content
- **输出**：向量持久化到 pgvector 列
- **涉及文件**：kb 包（EmbeddingService）
- **验收标准**：触发 /api/kb/documents/{id}/embed 后，对应 chunks 有 embedding 值
- **是否需要测试**：是（Mock EmbeddingModel 单测）

### Task 3.4 — 初始化演示知识数据

- **目标**：预置电商售后知识文档（退款、发票、退换货、保修）
- **输入**：SPEC.md 演示数据集
- **输出**：4-6 篇知识文档 + 切片 + Embedding
- **涉及文件**：resources/demo-data/ 或启动脚本
- **验收标准**：启动后知识库有数据，向量检索可返回结果
- **是否需要测试**：否

---

## 阶段四：RAG 检索 + AI 答复（同步主流程）

### Task 4.1 — 向量检索

- **目标**：基于 pgvector 实现 cosine similarity 检索 Top K
- **输入**：用户问题 Embedding
- **输出**：相似片段列表 + 相似度分数
- **涉及文件**：rag 包（VectorSearchService）
- **验收标准**："退款多久到账" 检索到退款相关片段，相似度 > 0.7
- **是否需要测试**：是（集成测试或 Mock）

### Task 4.2 — 关键词召回

- **目标**：基于 ILIKE 模糊匹配 + 分类标签召回实现关键词检索（中文场景不依赖 PostgreSQL full-text search）
- **输入**：用户问题 + 分类结果
- **输出**：匹配片段列表 + 排序分数
- **涉及文件**：rag 包（KeywordSearchService）
- **验收标准**：包含"发票"的问题能通过 ILIKE 或分类标签召回发票相关片段
- **是否需要测试**：是

### Task 4.3 — RRF 合并排序

- **目标**：实现 Reciprocal Rank Fusion 合并两路召回结果
- **输入**：向量召回列表 + 关键词召回列表
- **输出**：合并排序后的 Top 3 片段
- **涉及文件**：rag 包（RrfMergeService）
- **验收标准**：单测验证 RRF 公式正确；两路结果有重叠时去重合并
- **是否需要测试**：是（纯算法单测）

### Task 4.4 — Prompt 组装 + LLM 调用 + SSE 流式

- **目标**：组装 System Prompt + Context + User Question，调用 Spring AI ChatModel 流式返回
- **输入**：RRF 合并后的 Top 3 片段 + 用户问题
- **输出**：SSE 流式答复 + 引用片段 + LLM 自评置信度标签
- **涉及文件**：llm 包、ask 包
- **验收标准**：curl 调用 /api/ask 可收到 SSE 事件流；答复包含引用标记
- **是否需要测试**：是（Mock ChatModel 单测 Prompt 组装逻辑）

### Task 4.5 — 置信度评估（三票否决制）

- **目标**：实现三票否决逻辑，阈值可配置
- **输入**：向量最高相似度、引用片段是否为空、LLM 自评标签
- **输出**：ConfidenceResult（score + detail + isLow）
- **涉及文件**：rag 包（ConfidenceEvaluator）
- **验收标准**：单测覆盖三种否决场景 + 全通过场景；阈值从 yml 读取
- **是否需要测试**：是（核心算法，必须单测）

### Task 4.6 — 问题分类

- **目标**：规则优先（关键词 → 分类映射）+ LLM Few-shot 兜底
- **输入**：用户问题
- **输出**：分类标签（退款/物流/发票/保修/其他）
- **涉及文件**：classify 包
- **验收标准**：含"退款"关键词直接分类；无关键词命中时走 LLM 分类
- **是否需要测试**：是（规则引擎单测）

### Task 4.7 — 提问主流程串联（同步版）

- **目标**：串联分类→检索→RRF→LLM→置信度→记录持久化，形成完整 /api/ask 接口
- **输入**：Task 4.1~4.6 所有输出
- **输出**：完整的提问 API，ask_record 入库
- **涉及文件**：ask 包（AskService、AskController）
- **验收标准**：三类问题分别测试——命中直接答复、低置信度返回 HANDOFF 标记、分类正确写入
- **是否需要测试**：是（Service 层集成测试）

---

## 阶段五：工单系统（同步版先行）

### Task 5.1 — 工单实体 + 状态机

- **目标**：Ticket、TicketEvent 实体 + 状态机迁移逻辑
- **输入**：SPEC.md 工单状态流转
- **输出**：TicketStateMachine（校验合法迁移 + 记录事件）
- **涉及文件**：ticket 包
- **验收标准**：单测验证合法/非法状态迁移；每次迁移产生 ticket_event
- **是否需要测试**：是（核心状态机单测）

### Task 5.2 — 低置信度创建工单（同步版）

- **目标**：置信度 LOW 时同步创建工单（MQ 版后续替换）
- **输入**：AskService 置信度判定结果
- **输出**：工单创建 + ask_record 状态更新
- **涉及文件**：handoff 包
- **验收标准**：低置信度问题自动产生 OPEN 状态工单
- **是否需要测试**：是

### Task 5.3 — 坐席工单操作接口

- **目标**：认领、处理中、提交答复、关闭
- **输入**：Task 5.1 状态机
- **输出**：TicketController CRUD + 状态变更接口
- **涉及文件**：ticket 包
- **验收标准**：坐席登录后可认领→处理→提交答复；非法操作返回错误
- **是否需要测试**：是

---

## 阶段六：知识沉淀（同步版先行）

### Task 6.1 — 工单解决生成知识候选（同步版）

- **目标**：工单 RESOLVED 后自动创建 knowledge_candidate
- **输入**：工单的 question + resolution
- **输出**：PENDING 状态的知识候选记录
- **涉及文件**：nominate 包
- **验收标准**：坐席提交答复后，候选表自动产生记录
- **是否需要测试**：是

### Task 6.2 — 管理员审核接口

- **目标**：审核通过/驳回知识候选
- **输入**：knowledge_candidate 列表
- **输出**：状态变更为 APPROVED/REJECTED
- **涉及文件**：review 包
- **验收标准**：ADMIN 角色可审核；审核通过后状态正确
- **是否需要测试**：是

### Task 6.3 — 审核通过后 Embedding 入库（同步版）

- **目标**：APPROVED 后创建 kb_document → 切片 → Embedding → 写入 kb_chunk
- **输入**：knowledge_candidate 的 question + answer
- **输出**：新知识片段可被 RAG 检索到
- **涉及文件**：review 包、kb 包
- **验收标准**：审核通过后再次提问相同问题，RAG 可命中新知识
- **是否需要测试**：是（端到端验证）

---

## 阶段七：MQ 异步化

### Task 7.1 — RabbitMQ 配置 + 消息定义

- **目标**：定义三个队列 + Exchange + 消息体
- **输入**：SPEC.md MQ 三条链路
- **输出**：RabbitMQ 配置类、消息 DTO
- **涉及文件**：mq 包
- **验收标准**：应用启动后 RabbitMQ 管理面板可见三个队列
- **是否需要测试**：否

### Task 7.2 — 转人工链路异步化

- **目标**：低置信度时发 MQ 消息，Consumer 创建工单（替换 Task 5.2 同步逻辑）
- **输入**：Task 7.1 配置
- **输出**：HandoffProducer + HandoffConsumer
- **涉及文件**：mq 包、handoff 包
- **验收标准**：低置信度问题发出消息后异步创建工单；RabbitMQ 面板可见消息流转
- **是否需要测试**：是

### Task 7.3 — 知识沉淀链路异步化

- **目标**：工单 RESOLVED 发消息 → 生成候选；APPROVED 发消息 → Embedding 入库
- **输入**：Task 7.1 配置
- **输出**：NominateProducer/Consumer + IngestProducer/Consumer
- **涉及文件**：mq 包、nominate 包、review 包
- **验收标准**：全链路异步跑通；重复消息幂等处理
- **是否需要测试**：是

---

## 阶段八：指标监控

### Task 8.1 — Micrometer 业务指标埋点

- **目标**：在关键节点埋入 Counter / Timer / Gauge
- **输入**：SPEC.md Prometheus 指标列表
- **输出**：/actuator/prometheus 可暴露业务指标
- **涉及文件**：metrics 包、各 Service 埋点
- **验收标准**：提问后 ticketagent_ask_total 计数增加；延迟指标有值
- **是否需要测试**：否（Prometheus 拉取验证）

### Task 8.2 — 业务聚合看板接口

- **目标**：/api/metrics/dashboard 返回命中率、转人工率、处理时长等聚合数据
- **输入**：ask_record + ticket 表聚合查询
- **输出**：JSON 看板数据
- **涉及文件**：metrics 包
- **验收标准**：有提问数据后接口返回正确统计值
- **是否需要测试**：是（SQL 聚合逻辑单测）

### Task 8.3 — Grafana Dashboard 配置

- **目标**：导入/编写 Grafana JSON Dashboard
- **输入**：Task 8.1 指标名
- **输出**：grafana/dashboards/ticketagent.json
- **涉及文件**：docker/grafana/
- **验收标准**：docker-compose up 后 Grafana 自动加载看板，有图表展示
- **是否需要测试**：否

---

## 阶段九：前端三页

### Task 9.1 — Vue 3 项目初始化

- **目标**：Vite + Vue 3 + Element Plus + Axios + Router 项目骨架
- **输入**：前端技术选型
- **输出**：可运行的空 Vue 项目
- **涉及文件**：frontend/
- **验收标准**：`npm run dev` 启动成功，访问空白页面
- **是否需要测试**：否

### Task 9.2 — 登录 + 路由守卫

- **目标**：登录页面 + JWT 存储 + 路由鉴权
- **输入**：/api/auth/login 接口
- **输出**：登录页 + token 管理 + 角色路由
- **涉及文件**：frontend/src/views/Login.vue, router/, store/
- **验收标准**：三个用户分别登录，跳转到对应页面
- **是否需要测试**：否

### Task 9.3 — 用户提问页

- **目标**：提问框 + SSE 流式显示 + 历史列表
- **输入**：/api/ask 接口
- **输出**：AskView.vue
- **涉及文件**：frontend/src/views/AskView.vue
- **验收标准**：输入问题后流式展示答复；低置信度显示"已转人工"
- **是否需要测试**：否

### Task 9.4 — 坐席工单台

- **目标**：工单列表 + 认领 + 处理 + 提交答复
- **输入**：/api/tickets 系列接口
- **输出**：TicketView.vue
- **涉及文件**：frontend/src/views/TicketView.vue
- **验收标准**：坐席可看到待处理工单，操作流程顺畅
- **是否需要测试**：否

### Task 9.5 — 管理看板

- **目标**：知识候选审核 + 指标图表
- **输入**：/api/candidates, /api/metrics/dashboard 接口
- **输出**：DashboardView.vue
- **涉及文件**：frontend/src/views/DashboardView.vue
- **验收标准**：可审核候选；图表展示命中率、转人工率趋势
- **是否需要测试**：否

---

## 阶段十：测试 + 文档 + 收尾

### Task 10.1 — 单测补齐

- **目标**：确保核心算法覆盖率 > 80%
- **输入**：Task 4.3, 4.5, 5.1 等核心逻辑
- **输出**：test/ 目录下单测文件
- **涉及文件**：src/test/
- **验收标准**：`mvn test` 全部通过
- **是否需要测试**：是（本身就是测试任务）

### Task 10.2 — Testcontainers 集成测试

- **目标**：全流程集成测试（提问→工单→沉淀→再命中）
- **输入**：Docker 环境
- **输出**：集成测试类
- **涉及文件**：src/test/integration/
- **验收标准**：Testcontainers 自动起容器，三类问题闭环通过
- **是否需要测试**：是

### Task 10.3 — README + 架构图

- **目标**：项目 README（架构图、快速启动、技术亮点、演示路径）
- **输入**：SPEC.md 所有内容
- **输出**：README.md + docs/architecture.md
- **涉及文件**：README.md, docs/
- **验收标准**：README 包含 Mermaid 架构图、启动命令、演示截图占位
- **是否需要测试**：否

### Task 10.4 — 演示录屏 + GIF

- **目标**：录制三类问题演示，生成 GIF 嵌入 README
- **输入**：完整运行系统
- **输出**：demo.gif 或 MP4
- **涉及文件**：docs/demo/
- **验收标准**：GIF 展示完整闭环（命中→转人工→沉淀→再命中）
- **是否需要测试**：否

---

## 任务总览

| 阶段 | 任务数 | 预估时间 |
|---|---|---|
| 一、项目骨架 + 数据库 | 4 | 1.5h |
| 二、认证鉴权 | 3 | 1h |
| 三、知识库核心 | 4 | 2h |
| 四、RAG + AI 答复 | 7 | 3.5h |
| 五、工单系统 | 3 | 1.5h |
| 六、知识沉淀 | 3 | 1.5h |
| 七、MQ 异步化 | 3 | 1.5h |
| 八、指标监控 | 3 | 1.5h |
| 九、前端三页 | 5 | 3h |
| 十、测试 + 文档 | 4 | 2h |
| **总计** | **39** | **~19h** |

## 开发顺序原则

1. **先跑通同步主流程**（阶段 1-6），再补异步（阶段 7）
2. **先后端再前端**（阶段 9 可独立并行开发）
3. **监控可穿插**（Task 8.1 埋点在各阶段开发时顺手加）
4. **测试持续补**（核心算法任务自带单测，收尾阶段补集成测试）
