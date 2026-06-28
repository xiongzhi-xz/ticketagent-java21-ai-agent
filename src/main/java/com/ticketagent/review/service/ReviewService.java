package com.ticketagent.review.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.mq.message.IngestMessage;
import com.ticketagent.mq.producer.IngestProducer;
import com.ticketagent.nominate.entity.KnowledgeCandidate;
import com.ticketagent.nominate.repository.KnowledgeCandidateRepository;
import com.ticketagent.review.dto.ReviewRequest;
import com.ticketagent.review.dto.ReviewResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 知识候选审核服务 — 管理员通过或驳回知识候选。
 *
 * 状态流转：
 * PENDING → APPROVED（审核通过，通过 MQ 异步触发 Embedding 入库）
 * PENDING → REJECTED（驳回，不再处理）
 *
 * 注意：已审核的候选不能再次审核。
 */
@Service
public class ReviewService {

    private static final Logger log = LoggerFactory.getLogger(ReviewService.class);

    private final KnowledgeCandidateRepository candidateRepository;
    private final IngestProducer ingestProducer;

    /** 是否启用 MQ 异步入库（可通过配置切换回同步模式） */
    @Value("${ticketagent.mq.ingest-async:true}")
    private boolean ingestAsync;

    public ReviewService(KnowledgeCandidateRepository candidateRepository,
                         IngestProducer ingestProducer) {
        this.candidateRepository = candidateRepository;
        this.ingestProducer = ingestProducer;
    }

    /**
     * 审核知识候选 — 通过或驳回。
     *
     * @param candidateId 候选 ID
     * @param reviewerId  审核人 ID
     * @param request      审核请求（APPROVE / REJECT）
     * @return 审核结果
     */
    @Transactional
    public ReviewResult review(Long candidateId, Long reviewerId, ReviewRequest request) {
        KnowledgeCandidate candidate = candidateRepository.findById(candidateId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CANDIDATE_NOT_FOUND));

        // 校验状态：只有 PENDING 才能审核
        if (!"PENDING".equals(candidate.getStatus())) {
            throw new BusinessException(ErrorCode.CANDIDATE_ALREADY_REVIEWED,
                    "知识候选已审核，当前状态: " + candidate.getStatus());
        }

        // 校验操作
        if (request.action() == null || request.action().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "审核操作不能为空");
        }

        String previousStatus = candidate.getStatus();
        String newStatus;

        switch (request.action().toUpperCase()) {
            case "APPROVE" -> newStatus = "APPROVED";
            case "REJECT" -> newStatus = "REJECTED";
            default -> throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "无效审核操作: " + request.action() + "，仅支持 APPROVE/REJECT");
        }

        candidate.setStatus(newStatus);
        candidate.setReviewerId(reviewerId);
        candidate.setReviewedAt(LocalDateTime.now());

        candidateRepository.save(candidate);

        log.info("Candidate reviewed: candidateId={}, {} → {}, reviewerId={}",
                candidateId, previousStatus, newStatus, reviewerId);

        // APPROVED 后通过 MQ 异步触发 Embedding 入库
        if ("APPROVED".equals(newStatus) && ingestAsync) {
            ingestProducer.send(new IngestMessage(candidateId));
            log.info("Ingest message sent to MQ: candidateId={}", candidateId);
        }

        return new ReviewResult(candidateId, previousStatus, newStatus, reviewerId, candidate.getReviewedAt());
    }
}
