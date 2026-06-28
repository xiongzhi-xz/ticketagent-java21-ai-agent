-- V4: 将 embedding 维度从 1536 改为 768（适配 Ollama nomic-embed-text）
-- pgvector 不支持 ALTER COLUMN 直接改维度，需要重建列

-- 删除旧向量列
ALTER TABLE kb_chunk DROP COLUMN embedding;

-- 重新创建 768 维向量列
ALTER TABLE kb_chunk ADD COLUMN embedding vector(768);
