package com.ticketagent.nominate.service;

import com.ticketagent.ask.entity.AskRecord;
import com.ticketagent.ask.repository.AskRecordRepository;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.nominate.dto.CandidateDetail;
import com.ticketagent.nominate.dto.CandidateListItem;
import com.ticketagent.nominate.entity.KnowledgeCandidate;
import com.ticketagent.nominate.repository.KnowledgeCandidateRepository;
import com.ticketagent.ticket.TicketStatus;
import com.ticketagent.ticket.entity.Ticket;
import com.ticketagent.ticket.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 知识沉淀服务 — 工单解决后生成知识候选（同步版）。
 *
 * 流程：
 * 1. 坐席提交答复 → Ticket.status = RESOLVED
 * 2. 调用 nominateFromTicket() → 创建 KnowledgeCandidate（status=PENDING）
 * 3. Ticket.status 迁移到 KNOWLEDGE_NOMINATED
 */
@Service
public class NominateService {

    private static final Logger log = LoggerFactory.getLogger(NominateService.class);

    private final KnowledgeCandidateRepository candidateRepository;
    private final TicketRepository ticketRepository;
    private final AskRecordRepository askRecordRepository;

    public NominateService(KnowledgeCandidateRepository candidateRepository,
                           TicketRepository ticketRepository,
                           AskRecordRepository askRecordRepository) {
        this.candidateRepository = candidateRepository;
        this.ticketRepository = ticketRepository;
        this.askRecordRepository = askRecordRepository;
    }

    /**
     * 工单解决后生成知识候选。
     *
     * 前置条件：Ticket.status 必须为 RESOLVED，且有 resolution 内容。
     *
     * @param ticketId 工单 ID
     * @return 生成的知识候选记录
     */
    @Transactional
    public KnowledgeCandidate nominateFromTicket(Long ticketId) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TICKET_NOT_FOUND));

        // 校验工单状态：必须是 RESOLVED
        if (!TicketStatus.RESOLVED.name().equals(ticket.getStatus())) {
            throw new BusinessException(ErrorCode.TICKET_STATE_INVALID,
                    "只有 RESOLVED 状态的工单才能生成知识候选，当前状态: " + ticket.getStatus());
        }

        // 校验答复内容
        if (ticket.getResolution() == null || ticket.getResolution().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "工单无答复内容，无法生成知识候选");
        }

        // 幂等检查：同一工单不重复生成
        List<KnowledgeCandidate> existing = candidateRepository.findByTicketId(ticketId);
        if (!existing.isEmpty()) {
            log.warn("Knowledge candidate already exists for ticketId={}, skipping", ticketId);
            return existing.get(0);
        }

        // 从关联 ask_record 获取原始问题
        AskRecord askRecord = askRecordRepository.findById(ticket.getAskRecordId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "关联提问记录不存在"));

        KnowledgeCandidate candidate = new KnowledgeCandidate(
                ticketId,
                askRecord.getQuestion(),
                ticket.getResolution()
        );

        candidate = candidateRepository.save(candidate);
        log.info("Knowledge candidate created: candidateId={}, ticketId={}, question={}",
                candidate.getId(), ticketId,
                askRecord.getQuestion().substring(0, Math.min(50, askRecord.getQuestion().length())));

        return candidate;
    }

    /**
     * 按状态查询候选列表。
     */
    public List<CandidateListItem> listByStatus(String status) {
        if (status != null && !status.isBlank()) {
            return candidateRepository.findByStatusOrderByCreatedAtDesc(status)
                    .stream()
                    .map(this::toListItem)
                    .collect(Collectors.toList());
        }
        return candidateRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::toListItem)
                .collect(Collectors.toList());
    }

    /**
     * 查询候选详情。
     */
    public CandidateDetail getDetail(Long candidateId) {
        KnowledgeCandidate candidate = candidateRepository.findById(candidateId)
                .orElseThrow(() -> new BusinessException(ErrorCode.CANDIDATE_NOT_FOUND));
        return toDetail(candidate);
    }

    /**
     * 查询某工单关联的候选列表。
     */
    public List<CandidateListItem> listByTicketId(Long ticketId) {
        return candidateRepository.findByTicketId(ticketId)
                .stream()
                .map(this::toListItem)
                .collect(Collectors.toList());
    }

    // ========== 内部方法 ==========

    private CandidateListItem toListItem(KnowledgeCandidate candidate) {
        return new CandidateListItem(
                candidate.getId(),
                candidate.getTicketId(),
                candidate.getQuestion(),
                candidate.getStatus(),
                candidate.getCreatedAt() != null ? candidate.getCreatedAt().toString() : null
        );
    }

    private CandidateDetail toDetail(KnowledgeCandidate candidate) {
        return new CandidateDetail(
                candidate.getId(),
                candidate.getTicketId(),
                candidate.getQuestion(),
                candidate.getAnswer(),
                candidate.getStatus(),
                candidate.getReviewerId(),
                candidate.getReviewedAt(),
                candidate.getCreatedAt()
        );
    }
}
