# 生产级优化实施计划：Embedding 批处理 + Chunk 重叠 + 知识库扩充

日期：2026-06-28

## 目标

在不扩大 MVP 业务范围的前提下，增强 TicketAgent 的 RAG 工程质量：

- Chunk 支持尾部重叠窗口，减少语义边界断裂。
- Embedding 支持分批调用和短事务批量写库，避免大文档一次性提交造成不稳定。
- 扩充电商售后演示知识库，让 RAG 验证覆盖更多真实问题类型。

## 全局约束

- 不改现有 `V1` 到 `V5` 迁移脚本。
- 不改 `DemoDataInitializer` 主逻辑。
- 不改前端。
- 不让 `ChunkBuilder` 直接生成 `KbChunk` 实体。
- 不在 `JpaRepository` 接口里写 `JdbcTemplate` 实现。
- 不在 `application.yml` 硬编码 API Key。
- `overlapTokens=0` 时行为等同旧版。
- `effectiveOverlapTokens = min(overlapTokens, maxTokensPerChunk / 3)`。
- `effectiveBatchSize = max(1, batchSize)`。
- ChunkBuilder 可用容量按实际前缀计算：`maxTokens - prevOverlapTokens - currentBodyTokens`。
- 验证分两层：检索 Top3 命中正确分类/标题，完整问答链路能直接答复并带引用。
- 新增演示知识 SQL 使用 `WHERE NOT EXISTS` 防重复。

## Task 1：Chunk 重叠窗口

涉及文件：

- `src/main/java/com/ticketagent/kb/service/ChunkService.java`
- `src/test/java/com/ticketagent/kb/service/ChunkServiceTest.java`

实现要点：

- 新增 `resolveEffectiveOverlapTokens()`，用于配置边界兜底。
- 新增 `ChunkBuilder` 内部类，只负责拼接文本和管理 overlap，不创建实体。
- `splitContent()` 仍返回 `List<String>`。
- `chunkDocument()` 继续负责设置 `documentId`、`chunkIndex`、`tokenCount` 并保存。
- 长段落句子切分也走同一套 overlap 构建逻辑。

验收：

- 首个 chunk 无前缀 overlap。
- 非首个 chunk 包含上一个 chunk 末尾 overlap。
- `overlapTokens=0` 时无重叠。
- `overlapTokens >= maxTokensPerChunk` 时会被降级。
- 每个 chunk 的估算 token 数不超过 `maxTokensPerChunk`，除非单句本身超过上限。
- `mvn test -Dtest=ChunkServiceTest` 通过。

## Task 2：Embedding 分批与批量写库

涉及文件：

- `src/main/java/com/ticketagent/kb/service/EmbeddingService.java`
- `src/main/java/com/ticketagent/kb/service/EmbeddingBatchWriter.java`
- `src/test/java/com/ticketagent/kb/service/EmbeddingServiceTest.java`
- `src/main/resources/application.yml`

实现要点：

- 新增 `ticketagent.embedding.batch-size` 配置。
- `EmbeddingService.embedDocument()` 分两阶段：
  1. 无事务分批调用 Ollama 获取 embedding。
  2. 全部成功后调用 `EmbeddingBatchWriter` 短事务写库。
- 任一批彻底失败后 fail-fast，不写库。
- `EmbeddingBatchWriter` 使用 `JdbcTemplate.batchUpdate()` 更新 pgvector 列。
- `application.yml` 中 API Key 默认值保持为空：`${TRANSIT_API_KEY:}`。

验收：

- `batch-size <= 0` 时兜底为 1。
- 分批调用次数符合预期。
- 单批失败会缩小批次重试。
- 彻底失败不会写库。
- 成功后调用批量写库组件。
- `mvn test -Dtest=EmbeddingServiceTest` 通过。

## Task 3：知识库扩充

涉及文件：

- `src/main/resources/db/migration/V6__demo_knowledge_expansion.sql`

新增文档：

- 支付方式与安全保障
- 账户安全与登录问题
- 优惠券与促销活动规则
- 商品尺码选择指南
- 售后投诉与反馈渠道
- 商品评价与晒单规则
- 预售与定金规则
- 跨境购与海淘须知

验收：

- Flyway 执行后 `kb_document` 总数从 6 增加到 14。
- 新增 8 篇均为 `ACTIVE`。
- 启动时在 `ticketagent.demo.init-embed-on-startup=true` 条件下自动切片并 embedding。
- 支付、账户、优惠、跨境四类问题 Top3 命中对应文档。

## Task 4：回归验证

命令：

```powershell
mvn test -Dtest="!TicketAgentApplicationTests"
mvn compile
```

本地服务验证：

- `http://localhost:8081/actuator/health`
- `http://localhost:8081/actuator/prometheus`
- `http://localhost:5173`

验收：

- 核心单测全绿。
- 后端健康检查返回 200。
- Prometheus 指标可访问。
- 前端页面可打开。
- README 与 HANDOFF 更新当前状态。
