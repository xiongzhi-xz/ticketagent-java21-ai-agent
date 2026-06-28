package com.ticketagent.review.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.mq.message.IngestMessage;
import com.ticketagent.mq.producer.IngestProducer;
import com.ticketagent.nominate.entity.KnowledgeCandidate;
import com.ticketagent.nominate.repository.KnowledgeCandidateRepository;
import com.ticketagent.review.dto.ReviewRequest;
import com.ticketagent.review.dto.ReviewResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock private KnowledgeCandidateRepository candidateRepository;
    @Mock private IngestProducer ingestProducer;

    private ReviewService reviewService;

    @BeforeEach
    void setUp() throws Exception {
        reviewService = new ReviewService(candidateRepository, ingestProducer);
        setField(reviewService, "ingestAsync", true);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    // ========== approve ==========

    @Test
    void review_approve_pendingCandidate_sendsIngestMessage() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "退款多久", "3天到账");
        candidate.setId(1L);
        candidate.setStatus("PENDING");

        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any(KnowledgeCandidate.class))).thenAnswer(inv -> inv.getArgument(0));

        ReviewResult result = reviewService.review(1L, 100L, new ReviewRequest("APPROVE"));

        assertThat(result.candidateId()).isEqualTo(1L);
        assertThat(result.previousStatus()).isEqualTo("PENDING");
        assertThat(result.currentStatus()).isEqualTo("APPROVED");
        assertThat(result.reviewerId()).isEqualTo(100L);
        // 通过 MQ 发送入库消息
        verify(ingestProducer).send(any(IngestMessage.class));
    }

    @Test
    void review_approve_caseInsensitive() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("PENDING");

        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ReviewResult result = reviewService.review(1L, 100L, new ReviewRequest("approve"));

        assertThat(result.currentStatus()).isEqualTo("APPROVED");
        verify(ingestProducer).send(any(IngestMessage.class));
    }

    // ========== reject ==========

    @Test
    void review_reject_pendingCandidate_noIngestMessage() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "退款多久", "3天到账");
        candidate.setId(1L);
        candidate.setStatus("PENDING");

        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));
        when(candidateRepository.save(any(KnowledgeCandidate.class))).thenAnswer(inv -> inv.getArgument(0));

        ReviewResult result = reviewService.review(1L, 100L, new ReviewRequest("REJECT"));

        assertThat(result.previousStatus()).isEqualTo("PENDING");
        assertThat(result.currentStatus()).isEqualTo("REJECTED");
        assertThat(candidate.getStatus()).isEqualTo("REJECTED");
        verify(candidateRepository).save(candidate);
        // REJECT 不触发入库消息
        verify(ingestProducer, never()).send(any());
    }

    // ========== 已审核不可再审 ==========

    @Test
    void review_alreadyApproved_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("APPROVED");

        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> reviewService.review(1L, 100L, new ReviewRequest("APPROVE")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_ALREADY_REVIEWED);
    }

    @Test
    void review_alreadyRejected_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("REJECTED");

        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> reviewService.review(1L, 100L, new ReviewRequest("REJECT")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_ALREADY_REVIEWED);
    }

    @Test
    void review_ingested_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("INGESTED");

        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> reviewService.review(1L, 100L, new ReviewRequest("APPROVE")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_ALREADY_REVIEWED);
    }

    // ========== 候选不存在 ==========

    @Test
    void review_candidateNotFound_throws() {
        when(candidateRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reviewService.review(999L, 100L, new ReviewRequest("APPROVE")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_NOT_FOUND);
    }

    // ========== 参数校验 ==========

    @Test
    void review_nullAction_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("PENDING");
        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> reviewService.review(1L, 100L, new ReviewRequest(null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    void review_blankAction_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("PENDING");
        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> reviewService.review(1L, 100L, new ReviewRequest("")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    void review_invalidAction_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(1L);
        candidate.setStatus("PENDING");
        when(candidateRepository.findById(1L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> reviewService.review(1L, 100L, new ReviewRequest("DELETE")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PARAM_INVALID);
    }
}
