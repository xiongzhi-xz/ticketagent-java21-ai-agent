-- V5: 将 embedding 维度从 768 改为 1024（适配 bge-m3 中文 Embedding 模型）
-- pgvector 不支持 ALTER COLUMN 直接改维度，需要重建列

-- 先清空旧 embedding 数据（维度不兼容，必须丢弃）
UPDATE kb_chunk SET embedding = NULL WHERE embedding IS NOT NULL;

-- 删除旧向量列
ALTER TABLE kb_chunk DROP COLUMN embedding;

-- 重新创建 1024 维向量列
ALTER TABLE kb_chunk ADD COLUMN embedding vector(1024);
