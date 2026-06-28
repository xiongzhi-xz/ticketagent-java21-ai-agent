# TicketAgent — 交接文档

## 快速状态

```
当前目标：       生产级优化 — Embedding 批处理 + Chunk 重叠 + 知识库扩充
当前阶段：       阶段十五 — 设计文档与实施计划已整理，待代码实现
已完成：         14 个阶段（MVP 全部完成）+ 阶段十五设计文档定稿 + 干净实施计划
未完成：         阶段十五代码实现 → 回归验证 → Git 远端推送
工作区未提交改动：无；本地 git 已初始化并完成首个 commit
我下一步只做：   等 GitHub 远端仓库创建/授权后执行 push；博客展示页已接入并构建通过
```

## 阶段十五 — 生产级优化设计

### 三个优化点

| 优化 | 状态 | 核心改动 |
|---|---|---|
| Chunk 重叠窗口 | 设计定稿 | ChunkBuilder 内部类统一管理 overlap，只输出 String；`effectiveOverlap = min(overlapTokens, maxTokens/3)` |
| Embedding 批处理 | 设计定稿 | EmbeddingBatchWriter 新组件(JdbcTemplate)；两阶段：Ollama无事务→批量写库短事务；fail-fast；`effectiveBatchSize = max(1, batchSize)` |
| 知识库扩充 | 设计定稿 | V6 Flyway 迁移脚本，8 篇新文档 WHERE NOT EXISTS；4 类检索两层验证 |

### 用户反馈修正（已全部写入设计文档）

1. **事务边界** → Ollama 调用无事务，全部成功后短事务写库；fail-fast 不继续后续批次
2. **KbChunkRepository 保持纯粹** → 新增 EmbeddingBatchWriter 组件持有 JdbcTemplate
3. **ChunkBuilder 只输出 String** → splitContent 仍返回 List<String>；chunkDocument() 组装实体
4. **api-key 默认值清空** → `${TRANSIT_API_KEY:}`
5. **验证拆两层** → 检索 Top3 命中正确分类/标题 + 完整问答链路 AI 直接答复+引用
6. **DemoDataInitializer 前置条件** → `init-embed-on-startup=true`
7. **overlap 配置边界** → `effectiveOverlap = min(overlapTokens, maxTokensPerChunk / 3)`

### 后续新增小修正

1. ChunkBuilder 容量公式：`可用容量 = maxTokens - prevOverlapTokens - currentTokens`
2. `resolveEffectiveOverlapTokens()` 封装为独立方法，单测可显式调用
3. `effectiveBatchSize = Math.max(1, batchSize)` 兜底

### 实施顺序

1. Chunk 重叠（ChunkBuilder + 单测 + 配置边界防护）
2. Embedding 批处理（EmbeddingBatchWriter + 分批调用 + fail-fast + api-key 清理）
3. 知识库扩充（V6 SQL）
4. 端到端验证（4 类检索两层验证 + 原有单测不回归）

### 关键文件清单

| 文件 | 改动类型 |
|---|---|
| `src/main/java/com/ticketagent/kb/service/ChunkService.java` | 修改：ChunkBuilder + overlap + resolveEffectiveOverlapTokens |
| `src/main/java/com/ticketagent/kb/service/EmbeddingBatchWriter.java` | 新增：JdbcTemplate 批量写 embedding |
| `src/main/java/com/ticketagent/kb/service/EmbeddingService.java` | 修改：两阶段处理 + 分批调用 + fail-fast |
| `src/main/resources/application.yml` | 修改：batch-size + api-key 清空 |
| `src/main/resources/db/migration/V6__demo_knowledge_expansion.sql` | 新增：8 篇知识文档 |
| `src/test/java/com/ticketagent/kb/service/ChunkServiceTest.java` | 修改：新增 overlap 相关单测 |
| `src/test/java/com/ticketagent/kb/service/EmbeddingServiceTest.java` | 修改：新增分批+重试+BatchWriter 单测 |

### 设计文档位置

`docs/superpowers/specs/2026-06-28-embedding-batch-chunk-overlap-kb-expansion-design.md`

### 实施计划位置（编写中）

`docs/superpowers/plans/2026-06-28-embedding-batch-chunk-overlap-kb-expansion.md`

## 已完成（阶段一~十四）

- [x] 阶段一~九：后端+前端+MQ+监控全部完成
- [x] 阶段十：261 单测全通过
- [x] Chat 模型：Ollama qwen2.5-coder:14b → GLM-5.1 云端 API
- [x] Embedding 模型：nomic-embed-text(768d/英文) → bge-m3(1024d/中文)
- [x] 置信度阈值优化：0.30(极低) → 0.65(合理)
- [x] 三条核心流程 bge-m3 验证（2026-06-28）
- [x] README 完善 + Docker Compose 从零部署修复（2026-06-28）

## 运行环境（Docker Compose 部署）

| 服务 | 地址 | 状态 |
|---|---|---|
| Spring Boot (Docker) | http://localhost:8081 | ✅ Running |
| Vue Frontend | http://localhost:5173 | ⚠️ 需手动启动 `cd frontend && npm run dev` |
| PostgreSQL | localhost:5432 | ✅ Docker healthy |
| Redis | localhost:6380 | ✅ Docker healthy |
| RabbitMQ | localhost:5672 | ✅ Docker healthy |
| Prometheus | localhost:9091 | ✅ Docker running |
| Grafana | localhost:3001 | ✅ Docker running |
| Ollama | localhost:11434 | ✅ Running（bge-m3 1024维，宿主机） |

## 关键配置

### Chat: GLM-5.1 云端 API
- base-url: https://elysiver.h-e.top / model: glm-5.1

### Embedding: Ollama bge-m3（1024维，中文多语言）
- 向量阈值: 0.65
- 引用片段: require-citation=true

### 置信度配置
- vector-similarity-threshold: 0.65
- require-citation: true
- llm-self-eval-enabled: true
- handoff-on-any-fail: true

## 风险和注意事项

- 不要停掉 Docker 中的 PG/Redis/RabbitMQ
- Docker 中 ticketrush 项目也在运行（6379/8080/3000/9090），不要停
- Ollama 需保持运行（bge-m3 Embedding 依赖）
- API Key 默认值已从 application.yml 清空为 `${TRANSIT_API_KEY:}`；真实值只放 `.env`，不要提交
- Redis 密码已加到 application.yml，本地 .env 中 REDIS_PASSWORD=redis123
