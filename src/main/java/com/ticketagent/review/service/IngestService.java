package com.ticketagent.review.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.kb.entity.KbChunk;
import com.ticketagent.kb.entity.KbDocument;
import com.ticketagent.kb.repository.KbDocumentRepository;
import com.ticketagent.kb.service.ChunkService;
import com.ticketagent.kb.service.EmbeddingService;
import com.ticketagent.metrics.MetricsService;
import com.ticketagent.nominate.entity.KnowledgeCandidate;
import com.ticketagent.nominate.repository.KnowledgeCandidateRepository;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 知识入库服务 — 审核通过后将知识候选写入知识库（同步版）。
 *
 * 流程：
 * 1. 管理员审核通过 → candidate.status = APPROVED
 * 2. 调用 ingestCandidate()
 *    a. 创建 kb_document（title=question, content=answer, category=原问题分类）
 *    b. 切片 → Embedding → 写入 kb_chunk
 *    c. candidate.status → INGESTED
 * 3. 再次提问相同问题，RAG 可命中新知识
 */
@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    private final KnowledgeCandidateRepository candidateRepository;
    private final TicketRepository ticketRepository;
    private final AskRecordRepository askRecordRepository;
    private final KbDocumentRepository documentRepository;
    private final ChunkService chunkService;
    private final EmbeddingService embeddingService;
    private final MetricsService metricsService;

    public IngestService(KnowledgeCandidateRepository candidateRepository,
                         TicketRepository ticketRepository,
                         AskRecordRepository askRecordRepository,
                         KbDocumentRepository documentRepository,
                         ChunkService chunkService,
                         EmbeddingService embeddingService,
                         MetricsService metricsService) {
        this.candidateRepository = candidateRepository;
        this.ticketRepository = ticketRepository;
        this.askRecordRepository = askRecordRepository;
        this.documentRepository = documentRepository;
        this.chunkService = chunkService;
        this.embeddingService = embeddingService;
        this.metricsService = metricsService;
    }

    /**
     * 审核通过后 Embedding 入库。
     *
     * @param candidateId 知识候选 ID
     * @return 创建的 kb_document ID
     */
    @Transactional
    public Long ingestCandidate(Long candidateId) {
        KnowledgeCandidate candidate = candidateRepository.findById(candidateId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CANDIDATE_NOT_FOUND));

        // 校验状态：只有 APPROVED 才能入库
        if (!"APPROVED".equals(candidate.getStatus())) {
            throw new BusinessException(ErrorCode.CANDIDATE_ALREADY_REVIEWED,
                    "只有 APPROVED 状态的候选才能入库，当前状态: " + candidate.getStatus());
        }

        // 幂等检查：已经是 INGESTED 的不再处理
        if ("INGESTED".equals(candidate.getStatus())) {
            log.warn("Candidate {} already ingested, skipping", candidateId);
            return null;
        }

        // 获取关联工单 → ask_record 的分类
        String category = resolveCategory(candidate.getTicketId());

        // 1. 创建 kb_document
        KbDocument document = new KbDocument();
        document.setTitle(candidate.getQuestion());
        document.setContent(candidate.getAnswer());
        document.setCategory(category);
        document = documentRepository.save(document);

        log.info("Created kb_document from candidate: docId={}, candidateId={}", document.getId(), candidateId);

        // 2. 切片
        List<KbChunk> chunks = chunkService.chunkDocument(document.getId());
        log.info("Chunked {} pieces for document {}", chunks.size(), document.getId());

        // 3. Embedding 入库
        int embeddedCount = embeddingService.embedDocument(document.getId());
        log.info("Embedded {} chunks for document {}", embeddedCount, document.getId());

        // 4. 更新候选状态为 INGESTED
        candidate.setStatus("INGESTED");
        candidateRepository.save(candidate);

        log.info("Candidate ingested: candidateId={}, docId={}, chunks={}", candidateId, document.getId(), embeddedCount);

        // 埋点：知识入库
        metricsService.incrementKnowledgeIngested();

        return document.getId();
    }

    /**
     * 从工单链路获取问题分类。
     */
    private String resolveCategory(Long ticketId) {
        return ticketRepository.findById(ticketId)
                .map(ticket -> askRecordRepository.findById(ticket.getAskRecordId())
                        .map(AskRecord::getCategory)
                        .orElse("其他"))
                .orElse("其他");
    }
}
