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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IngestServiceTest {

    @Mock private KnowledgeCandidateRepository candidateRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private AskRecordRepository askRecordRepository;
    @Mock private KbDocumentRepository documentRepository;
    @Mock private ChunkService chunkService;
    @Mock private EmbeddingService embeddingService;
    @Mock private MetricsService metricsService;

    private IngestService ingestService;

    @BeforeEach
    void setUp() {
        ingestService = new IngestService(
                candidateRepository, ticketRepository, askRecordRepository,
                documentRepository, chunkService, embeddingService, metricsService
        );
    }

    // ========== 正常入库流程 ==========

    @Test
    void ingestCandidate_approvedCandidate_createsDocumentChunksEmbeds() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "退款多久到账", "3-5个工作日到账");
        candidate.setId(10L);
        candidate.setStatus("APPROVED");

        Ticket ticket = new Ticket(50L, "MEDIUM");
        ticket.setId(1L);

        AskRecord askRecord = new AskRecord(1L, "退款多久到账");
        askRecord.setId(50L);
        askRecord.setCategory("退款");

        KbDocument doc = new KbDocument();
        doc.setId(100L);

        when(candidateRepository.findById(10L)).thenReturn(Optional.of(candidate));
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));
        when(documentRepository.save(any(KbDocument.class))).thenAnswer(inv -> {
            KbDocument d = inv.getArgument(0);
            d.setId(100L);
            return d;
        });
        when(chunkService.chunkDocument(100L)).thenReturn(List.of(new KbChunk()));
        when(embeddingService.embedDocument(100L)).thenReturn(1);
        when(candidateRepository.save(any(KnowledgeCandidate.class))).thenAnswer(inv -> inv.getArgument(0));

        Long docId = ingestService.ingestCandidate(10L);

        assertThat(docId).isEqualTo(100L);
        assertThat(candidate.getStatus()).isEqualTo("INGESTED");
        verify(documentRepository).save(any(KbDocument.class));
        verify(chunkService).chunkDocument(100L);
        verify(embeddingService).embedDocument(100L);
        verify(candidateRepository).save(candidate);
    }

    // ========== 分类继承 ==========

    @Test
    void ingestCandidate_inheritsCategoryFromAskRecord() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "发票怎么开", "订单详情页可开");
        candidate.setId(10L);
        candidate.setStatus("APPROVED");

        Ticket ticket = new Ticket(50L, "MEDIUM");
        ticket.setId(1L);

        AskRecord askRecord = new AskRecord(1L, "发票怎么开");
        askRecord.setId(50L);
        askRecord.setCategory("发票");

        when(candidateRepository.findById(10L)).thenReturn(Optional.of(candidate));
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));
        when(documentRepository.save(any(KbDocument.class))).thenAnswer(inv -> {
            KbDocument d = inv.getArgument(0);
            d.setId(200L);
            assertThat(d.getCategory()).isEqualTo("发票");
            assertThat(d.getTitle()).isEqualTo("发票怎么开");
            assertThat(d.getContent()).isEqualTo("订单详情页可开");
            return d;
        });
        when(chunkService.chunkDocument(200L)).thenReturn(List.of());
        when(embeddingService.embedDocument(200L)).thenReturn(0);
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ingestService.ingestCandidate(10L);
    }

    @Test
    void ingestCandidate_noCategory_defaultsToOther() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(10L);
        candidate.setStatus("APPROVED");

        Ticket ticket = new Ticket(50L, "MEDIUM");
        ticket.setId(1L);

        AskRecord askRecord = new AskRecord(1L, "问题");
        askRecord.setId(50L);
        askRecord.setCategory(null);

        when(candidateRepository.findById(10L)).thenReturn(Optional.of(candidate));
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));
        when(documentRepository.save(any(KbDocument.class))).thenAnswer(inv -> {
            KbDocument d = inv.getArgument(0);
            d.setId(300L);
            assertThat(d.getCategory()).isEqualTo("其他");
            return d;
        });
        when(chunkService.chunkDocument(300L)).thenReturn(List.of());
        when(embeddingService.embedDocument(300L)).thenReturn(0);
        when(candidateRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ingestService.ingestCandidate(10L);
    }

    // ========== 状态校验 ==========

    @Test
    void ingestCandidate_pendingCandidate_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(10L);
        candidate.setStatus("PENDING");

        when(candidateRepository.findById(10L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> ingestService.ingestCandidate(10L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_ALREADY_REVIEWED);
    }

    @Test
    void ingestCandidate_rejectedCandidate_throws() {
        KnowledgeCandidate candidate = new KnowledgeCandidate(1L, "问题", "答复");
        candidate.setId(10L);
        candidate.setStatus("REJECTED");

        when(candidateRepository.findById(10L)).thenReturn(Optional.of(candidate));

        assertThatThrownBy(() -> ingestService.ingestCandidate(10L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_ALREADY_REVIEWED);
    }

    @Test
    void ingestCandidate_notFound_throws() {
        when(candidateRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ingestService.ingestCandidate(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_NOT_FOUND);
    }
}
