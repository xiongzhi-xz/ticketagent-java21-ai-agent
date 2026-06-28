# 生产级优化设计：Embedding 批处理 + Chunk 重叠 + 知识库扩充

> 日期：2026-06-28（修订版）
> 项目：TicketAgent 企业智能客服工单 Agent 平台
> 阶段：十五

## 背景

MVP 完成后发现三个生产化瓶颈：

1. **Embedding 无分批** — `embedDocument()` 把文档全部 chunk 一次性发给 Ollama，大文档可能 OOM；向量写回逐条 UPDATE，500 chunk = 500 次数据库往返。
2. **Chunk 无重叠** — `overlapTokens=50` 配置存在但未实现，相邻 chunk 间信息断裂，影响检索命中率。
3. **知识库覆盖不足** — 仅 6 篇文档，缺少支付、账户、优惠、尺码、投诉、评价、预售、跨境等常见电商售后场景。

---

## 优化一：Embedding 批处理

### 改动文件

| 文件 | 改动 |
|---|---|
| `EmbeddingService.java` | `embedDocument()` 分批调 Ollama + fail-fast + 委托写入组件 |
| `EmbeddingBatchWriter.java`（新增） | 持有 JdbcTemplate，负责批量写 embedding 向量到 kb_chunk |
| `application.yml` | 新增 `ticketagent.embedding.batch-size: 8`；api-key 默认值改为空 |

### 事务边界（核心修正）

**两阶段分离：Ollama 调用阶段无事务，数据库写入阶段短事务。**

```
阶段一：分批调用 Ollama（无事务）
  chunks → 按 batchSize 分批 → 每批 batchEmbed()
  → 任一批失败 → 缩半重试一次（8→4→2→1）
  → 重试仍失败 → fail-fast，整个 embedDocument 抛 EMBEDDING_FAILED
  → 全部成功 → 积攒到 List<(chunkId, embedding)>

阶段二：批量写库（短事务 @Transactional）
  List<(chunkId, embedding)> → EmbeddingBatchWriter.batchWrite()
  → JdbcTemplate batchUpdate，短事务内一次性提交
  → 失败则回滚，抛 EMBEDDING_FAILED
```

**要点：**
- Ollama 调用不在事务内，避免长事务持有数据库连接
- 任一小批彻底失败立即 fail-fast，不继续处理后续批次
- 全部 embedding 拿到后才开启事务，事务只覆盖写库动作
- 重试策略保留 8→4→2→1，但只对失败小批生效

### EmbeddingBatchWriter 组件

新增 `EmbeddingBatchWriter`，由它持有 `JdbcTemplate`：

```java
@Component
public class EmbeddingBatchWriter {
    private final JdbcTemplate jdbcTemplate;

    @Transactional
    public void batchWrite(List<Long> chunkIds, List<String> vectorStrings) {
        jdbcTemplate.batchUpdate(
            "UPDATE kb_chunk SET embedding = cast(? AS vector) WHERE id = ?",
            new BatchPreparedStatementSetter() { ... }
        );
    }
}
```

- `EmbeddingService` 调用 `embeddingBatchWriter.batchWrite()` 完成写库
- `KbChunkRepository` 不新增批量方法，保持 JpaRepository 纯粹

### batchSize 边界保护

```java
int resolveEffectiveBatchSize() {
    int effective = Math.max(1, batchSize);
    if (effective != batchSize) {
        log.warn("embedding.batch-size={} is invalid, adjusted to {}", batchSize, effective);
    }
    this.effectiveBatchSize = effective;
    return effective;
}
```

- `@PostConstruct` 调用做启动校验
- `embedDocument()` 使用 `this.effectiveBatchSize`
- 配置为 0 或负数时自动兜底为 1

### application.yml 修改

```yaml
# 新增
ticketagent:
  embedding:
    batch-size: 8

# 修改：api-key 默认值改为空，不再硬编码真实 key
spring.ai.openai.api-key: ${TRANSIT_API_KEY:}
```

### 不变的部分

- `embedSingle()` 不变（查询单条不需要批处理）
- `batchEmbed()` 方法签名不变，只是被分批调用
- `IngestService`、`KbDocumentController`、`DemoDataInitializer` 调用方不变（都走 `embedDocument()`）

---

## 优化二：Chunk 重叠窗口

### 改动文件

| 文件 | 改动 |
|---|---|
| `ChunkService.java` | 提取 `ChunkBuilder` 内部类，实现 overlap 逻辑 |

### 核心设计：统一 ChunkBuilder

提取内部类 `ChunkBuilder`，仅生成 `String` chunk，不生成 `KbChunk` 实体：

- `ChunkBuilder(int maxTokens, int overlapTokens, String prevOverlap, int prevOverlapTokens)` — 构造时传入上一个 chunk 的 overlap 前缀
- `boolean tryAppend(String text, int tokenCount)` — 尝试追加内容，检查剩余容量（可用容量 = maxTokens - prevOverlapTokens - currentTokens），返回是否成功
- `String build()` — 返回当前 chunk 的完整文本（overlap 前缀 + 追加内容）
- `int totalTokens()` — 返回当前 chunk 总 token 数（含 overlap 前缀）
- `String extractOverlap()` — 从当前 chunk 末尾截取 overlapTokens 个 token 的文字
- `int extractOverlapTokens()` — 返回 overlap 文本的实际 token 数

**重叠规则：**

1. 每个 chunk 可用容量 = `maxTokensPerChunk - prevOverlapTokens - currentTokens`（实际前缀 token 数计入上限，当前 chunk 不足 overlap 时 prevOverlapTokens < effectiveOverlapTokens）
2. 首个 chunk（index=0）无 overlap
3. `overlapTokens=0` 时行为等同当前（无重叠）
4. `splitContent` 和 `splitLongParagraph` 都向同一个 ChunkBuilder 追加，不各自维护 overlap 状态
5. chunkIndex 连续递增，tokenCount 包含 overlap 部分
6. overlap 前缀不超过 maxTokensPerChunk

**与 chunkDocument() 的衔接：**

```java
// chunkDocument() 不变：删旧 → splitContent → 组装 KbChunk → 保存
List<String> chunkTexts = splitContent(document.getContent());
for (int i = 0; i < chunkTexts.size(); i++) {
    KbChunk chunk = new KbChunk();
    chunk.setDocumentId(documentId);
    chunk.setContent(chunkTexts.get(i));
    chunk.setChunkIndex(i);
    chunk.setTokenCount(estimateTokenCount(chunkTexts.get(i)));
    chunkRepository.save(chunk);
}
```

`splitContent()` 仍返回 `List<String>`，chunkDocument() 继续负责设置 documentId、chunkIndex、tokenCount 并保存。ChunkBuilder 只管切分文本和 overlap。

**数据流：**

```
chunk_0: [段落A][段落B][段落C]                       ← 无前缀
chunk_1: [chunk_0末尾50token][段落D][段落E]            ← 有前缀，总容量仍 ≤ 500
chunk_2: [chunk_1末尾50token][段落F]                  ← 有前缀
```

**overlap 提取方式：**

用 `estimateTokenCount()` 从末尾逐字符向前累加，直到累积 token 数 ≥ overlapTokens，截取该段作为 overlap。返回截取文字和实际 token 数。

### effectiveOverlapTokens 计算位置

`@PostConstruct` 初始化一次，但单测需要可重复调用。封装为独立方法：

```java
int resolveEffectiveOverlapTokens() {
    int effective = Math.min(overlapTokens, maxTokensPerChunk / 3);
    if (effective != overlapTokens) {
        log.warn("overlapTokens={} exceeds maxTokensPerChunk/3={}, effective overlap adjusted to {}",
                 overlapTokens, maxTokensPerChunk / 3, effective);
    }
    this.effectiveOverlapTokens = effective;
    return effective;
}
```

- `@PostConstruct` 调用 `resolveEffectiveOverlapTokens()` 做启动校验
- `splitContent()` 每次调用时读取 `this.effectiveOverlapTokens`，不做重复计算
- 单测中修改 `maxTokensPerChunk` / `overlapTokens` 后，显式调用 `resolveEffectiveOverlapTokens()` 触发重新计算

### 单测覆盖

| 场景 | 验证点 |
|---|---|
| `overlapTokens=0` | 行为等同当前（无重叠） |
| 首个 chunk 无 overlap | chunk_0 的 content 不以任何前缀开头 |
| 长段落切分 overlap | `splitLongParagraph` 内切出的 chunk 间也有 overlap |
| chunkIndex 连续 | 0, 1, 2, ... 无断层 |
| tokenCount 包含 overlap | 有前缀的 chunk 的 tokenCount = 前缀 token + 新内容 token |
| overlap 前缀不超上限 | 有前缀的 chunk 实际 tokenCount ≤ maxTokensPerChunk |
| overlap >= maxTokens/3 | effectiveOverlap 被自动降级，日志 warn |

### 不变的部分

- `chunkDocument()` 入口逻辑不变（删旧 → 切分 → 组装 → 保存）
- `estimateTokenCount()` 不变
- `ticketagent.chunk.max-tokens: 500` 不变
- `ticketagent.chunk.overlap-tokens: 50` 已存在，直接生效

---

## 优化三：知识库扩充

### 新增文件

| 文件 | 说明 |
|---|---|
| `V6__demo_knowledge_expansion.sql` | 插入 8 篇新知识文档 |

### 新增 8 篇文档

| 标题 | 分类 | 字数 | 对应演示问题 |
|---|---|---|---|
| 支付方式与安全保障 | 支付 | ~600 | "支持哪些支付方式？微信支付安全吗？" |
| 账户安全与登录问题 | 账户 | ~550 | "忘记密码怎么找回？账户被盗怎么办？" |
| 优惠券与促销活动规则 | 优惠 | ~600 | "优惠券怎么使用？满减和优惠券能叠加吗？" |
| 商品尺码选择指南 | 尺码 | ~500 | "尺码不合适怎么换？尺码表在哪里看？" |
| 售后投诉与反馈渠道 | 投诉 | ~550 | "怎么投诉快递员？投诉多久有回复？" |
| 商品评价与晒单规则 | 评价 | ~500 | "评价有奖励吗？怎么删除评价？" |
| 预售与定金规则 | 预售 | ~550 | "预售定金能退吗？尾款什么时候付？" |
| 跨境购与海淘须知 | 跨境 | ~600 | "跨境购关税谁承担？海淘退货怎么处理？" |

### SQL 约束

- 所有 INSERT 用 `WHERE NOT EXISTS` 防重复
- 不修改 V3 迁移
- 状态全部 ACTIVE
- 写作风格与现有 6 篇一致：标题 + 编号段落 + 具体政策数字

### 验证计划

**前置条件：**

- `ticketagent.demo.init-embed-on-startup=true`（当前已是默认值）
- Ollama 运行中（bge-m3 模型已拉取）

**验证步骤：**

| 步骤 | 操作 | 预期 |
|---|---|---|
| 1 | 重启应用（Flyway 执行 V6） | 8 篇新文档入库，kb_document 总数 = 14 |
| 2 | DemoDataInitializer 自动运行 | 新增 8 篇自动切片 + embedding（依赖 init-embed-on-startup=true） |
| 3 | 检查 kb_chunk 数量 | 14 篇文档各有 1-2 个 chunk，总数合理 |
| 4 | 检索验证 | 4 类问题 Top3 命中正确分类/标题 |
| 5 | 完整问答验证 | 4 类问题 AI 直接答复 + 引用片段 + 判定为 ANSWERED_BY_AI |
| 6 | 原有单测回归 | 261 + 新增单测全通过 |

**4 类检索验证问题（两层验证）：**

| 分类 | 验证问题 | 层一：检索 Top3 命中 | 层二：AI 直接答复+引用 |
|---|---|---|---|
| 支付 | "支持哪些支付方式？微信支付安全吗？" | Top3 包含「支付方式与安全保障」 | 是 |
| 账户 | "忘记密码怎么找回？账户被盗怎么办？" | Top3 包含「账户安全与登录问题」 | 是 |
| 优惠 | "优惠券怎么使用？满减和优惠券能叠加吗？" | Top3 包含「优惠券与促销活动规则」 | 是 |
| 跨境 | "跨境购关税谁承担？海淘退货怎么处理？" | Top3 包含「跨境购与海淘须知」 | 是 |

> 验证不依赖"相似度 > 0.65"作为唯一指标，而是同时验证检索命中正确文档和完整问答链路产出。

---

## 实施顺序

1. **Chunk 重叠**（ChunkBuilder + 单测 + 配置边界防护） — 不依赖其他改动，先落地可验证
2. **Embedding 批处理**（EmbeddingBatchWriter + 分批调用 + fail-fast + api-key 清理） — 依赖 Chunk 改动完成
3. **知识库扩充**（V6 SQL） — 最后加数据，配合 Embedding 优化批量入库
4. **端到端验证** — 4 类检索两层验证 + 原有单测不回归

---

## 不做的事

- 不改现有 V1~V5 迁移脚本
- 不改 DemoDataInitializer 逻辑
- 不改前端
- 不改向量维度（仍是 1024）
- 不改 Chat 模型（仍是 GLM-5.1）
- 不在 JpaRepository 接口里写 JdbcTemplate 实现
- 不让 ChunkBuilder 直接生成 KbChunk 实体
- 不硬编码 API Key 在 application.yml
