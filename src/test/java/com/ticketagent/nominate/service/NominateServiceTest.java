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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NominateServiceTest {

    @Mock private KnowledgeCandidateRepository candidateRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private AskRecordRepository askRecordRepository;

    private NominateService nominateService;

    @BeforeEach
    void setUp() {
        nominateService = new NominateService(candidateRepository, ticketRepository, askRecordRepository);
    }

    // ========== nominateFromTicket ==========

    @Test
    void nominateFromTicket_resolvedTicketWithResolution_createsCandidate() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        ticket.setAskRecordId(50L);
        ticket.setResolution("退款3天到账");

        AskRecord askRecord = new AskRecord(1L, "退款多久到账");
        askRecord.setId(50L);

        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(askRecordRepository.findById(50L)).thenReturn(Optional.of(askRecord));
        when(candidateRepository.findByTicketId(1L)).thenReturn(List.of());
        when(candidateRepository.save(any(KnowledgeCandidate.class))).thenAnswer(invocation -> {
            KnowledgeCandidate c = invocation.getArgument(0);
            c.setId(100L);
            return c;
        });

        KnowledgeCandidate result = nominateService.nominateFromTicket(1L);

        assertThat(result.getTicketId()).isEqualTo(1L);
        assertThat(result.getQuestion()).isEqualTo("退款多久到账");
        assertThat(result.getAnswer()).isEqualTo("退款3天到账");
        assertThat(result.getStatus()).isEqualTo("PENDING");
        verify(candidateRepository).save(any(KnowledgeCandidate.class));
    }

    @Test
    void nominateFromTicket_ticketNotFound_throws() {
        when(ticketRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> nominateService.nominateFromTicket(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TICKET_NOT_FOUND);
    }

    @Test
    void nominateFromTicket_notResolved_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.OPEN);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> nominateService.nominateFromTicket(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TICKET_STATE_INVALID);
    }

    @Test
    void nominateFromTicket_inProgress_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.IN_PROGRESS);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> nominateService.nominateFromTicket(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.TICKET_STATE_INVALID);
    }

    @Test
    void nominateFromTicket_emptyResolution_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        ticket.setResolution("");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> nominateService.nominateFromTicket(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    void nominateFromTicket_nullResolution_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        ticket.setResolution(null);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        assertThatThrownBy(() -> nominateService.nominateFromTicket(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.PARAM_INVALID);
    }

    @Test
    void nominateFromTicket_askRecordNotFound_throws() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        ticket.setAskRecordId(50L);
        ticket.setResolution("答复内容");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));
        when(candidateRepository.findByTicketId(1L)).thenReturn(List.of());
        when(askRecordRepository.findById(50L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> nominateService.nominateFromTicket(1L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void nominateFromTicket_idempotent_skipsDuplicate() {
        Ticket ticket = createTicket(1L, TicketStatus.RESOLVED);
        ticket.setResolution("已有答复");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(ticket));

        KnowledgeCandidate existing = new KnowledgeCandidate(1L, "原始问题", "原始答复");
        existing.setId(10L);
        when(candidateRepository.findByTicketId(1L)).thenReturn(List.of(existing));

        KnowledgeCandidate result = nominateService.nominateFromTicket(1L);

        assertThat(result.getId()).isEqualTo(10L);
        verify(candidateRepository, never()).save(any());
    }

    // ========== listByStatus ==========

    @Test
    void listByStatus_withStatus_returnsFilteredList() {
        KnowledgeCandidate c1 = new KnowledgeCandidate(1L, "退款问题", "3天到账");
        c1.setId(1L);
        c1.setCreatedAt(LocalDateTime.now());
        when(candidateRepository.findByStatusOrderByCreatedAtDesc("PENDING"))
                .thenReturn(List.of(c1));

        List<CandidateListItem> items = nominateService.listByStatus("PENDING");

        assertThat(items).hasSize(1);
        assertThat(items.get(0).question()).isEqualTo("退款问题");
        assertThat(items.get(0).status()).isEqualTo("PENDING");
    }

    @Test
    void listByStatus_null_returnsAll() {
        KnowledgeCandidate c1 = new KnowledgeCandidate(1L, "问题1", "答复1");
        c1.setId(1L);
        c1.setCreatedAt(LocalDateTime.now());
        when(candidateRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(c1));

        List<CandidateListItem> items = nominateService.listByStatus(null);

        assertThat(items).hasSize(1);
    }

    @Test
    void listByStatus_blank_returnsAll() {
        when(candidateRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of());

        List<CandidateListItem> items = nominateService.listByStatus("");

        assertThat(items).isEmpty();
    }

    // ========== getDetail ==========

    @Test
    void getDetail_found_returnsDetail() {
        KnowledgeCandidate c = new KnowledgeCandidate(1L, "退款多久", "3天到账");
        c.setId(1L);
        c.setCreatedAt(LocalDateTime.now());
        when(candidateRepository.findById(1L)).thenReturn(Optional.of(c));

        CandidateDetail detail = nominateService.getDetail(1L);

        assertThat(detail.id()).isEqualTo(1L);
        assertThat(detail.question()).isEqualTo("退款多久");
        assertThat(detail.answer()).isEqualTo("3天到账");
    }

    @Test
    void getDetail_notFound_throws() {
        when(candidateRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> nominateService.getDetail(999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CANDIDATE_NOT_FOUND);
    }

    // ========== listByTicketId ==========

    @Test
    void listByTicketId_returnsItems() {
        KnowledgeCandidate c1 = new KnowledgeCandidate(1L, "退款问题", "3天到账");
        c1.setId(10L);
        c1.setCreatedAt(LocalDateTime.now());
        when(candidateRepository.findByTicketId(1L)).thenReturn(List.of(c1));

        List<CandidateListItem> items = nominateService.listByTicketId(1L);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).ticketId()).isEqualTo(1L);
    }

    // ========== 辅助方法 ==========

    private Ticket createTicket(Long id, TicketStatus status) {
        Ticket ticket = new Ticket(999L, "MEDIUM");
        ticket.setId(id);
        ticket.setStatus(status.name());
        return ticket;
    }
}
