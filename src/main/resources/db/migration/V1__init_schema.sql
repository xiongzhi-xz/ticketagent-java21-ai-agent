-- TicketAgent 初始化 Schema
-- V1: 创建所有核心表 + pgvector 扩展

-- 启用 pgvector 扩展
CREATE EXTENSION IF NOT EXISTS vector;

-- ========== 用户表 ==========
CREATE TABLE sys_user (
    id BIGSERIAL PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    password VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    nickname VARCHAR(50),
    status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_sys_user_username ON sys_user(username);

-- ========== 知识文档表 ==========
CREATE TABLE kb_document (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    category VARCHAR(50),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_kb_document_category ON kb_document(category);
CREATE INDEX idx_kb_document_status ON kb_document(status);

-- ========== 知识切片表 ==========
CREATE TABLE kb_chunk (
    id BIGSERIAL PRIMARY KEY,
    document_id BIGINT NOT NULL REFERENCES kb_document(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    embedding vector(1536),
    chunk_index INT NOT NULL,
    token_count INT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_kb_chunk_document_id ON kb_chunk(document_id);

-- ========== 提问记录表 ==========
CREATE TABLE ask_record (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES sys_user(id),
    question TEXT NOT NULL,
    category VARCHAR(50),
    answer TEXT,
    citations JSONB,
    confidence_score DECIMAL(3,2),
    confidence_detail JSONB,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    token_used INT,
    latency_ms INT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ask_record_user_id ON ask_record(user_id);
CREATE INDEX idx_ask_record_status ON ask_record(status);
CREATE INDEX idx_ask_record_category ON ask_record(category);
CREATE INDEX idx_ask_record_created_at ON ask_record(created_at);

-- ========== 工单表 ==========
CREATE TABLE ticket (
    id BIGSERIAL PRIMARY KEY,
    ask_record_id BIGINT NOT NULL REFERENCES ask_record(id),
    assignee_id BIGINT REFERENCES sys_user(id),
    status VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    priority VARCHAR(10) NOT NULL DEFAULT 'MEDIUM',
    resolution TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
    resolved_at TIMESTAMP,
    closed_at TIMESTAMP
);

CREATE INDEX idx_ticket_status ON ticket(status);
CREATE INDEX idx_ticket_assignee_id ON ticket(assignee_id);
CREATE INDEX idx_ticket_created_at ON ticket(created_at);

-- ========== 工单事件表 ==========
CREATE TABLE ticket_event (
    id BIGSERIAL PRIMARY KEY,
    ticket_id BIGINT NOT NULL REFERENCES ticket(id) ON DELETE CASCADE,
    event_type VARCHAR(30) NOT NULL,
    operator_id BIGINT,
    detail JSONB,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ticket_event_ticket_id ON ticket_event(ticket_id);

-- ========== 知识候选表 ==========
CREATE TABLE knowledge_candidate (
    id BIGSERIAL PRIMARY KEY,
    ticket_id BIGINT NOT NULL REFERENCES ticket(id),
    question TEXT NOT NULL,
    answer TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewer_id BIGINT REFERENCES sys_user(id),
    reviewed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_knowledge_candidate_status ON knowledge_candidate(status);
CREATE INDEX idx_knowledge_candidate_ticket_id ON knowledge_candidate(ticket_id);
