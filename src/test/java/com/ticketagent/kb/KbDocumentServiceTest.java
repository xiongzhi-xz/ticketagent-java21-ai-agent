package com.ticketagent.kb;

import com.ticketagent.common.BusinessException;
import com.ticketagent.kb.dto.KbDocumentCreateRequest;
import com.ticketagent.kb.dto.KbDocumentResponse;
import com.ticketagent.kb.dto.KbDocumentUpdateRequest;
import com.ticketagent.kb.entity.KbDocument;
import com.ticketagent.kb.repository.KbDocumentRepository;
import com.ticketagent.kb.service.KbDocumentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KbDocumentServiceTest {

    @Mock
    private KbDocumentRepository documentRepository;

    @InjectMocks
    private KbDocumentService documentService;

    private KbDocument sampleDoc;

    @BeforeEach
    void setUp() {
        sampleDoc = new KbDocument();
        sampleDoc.setId(1L);
        sampleDoc.setTitle("退款政策");
        sampleDoc.setContent("退款将在7个工作日内到账");
        sampleDoc.setCategory("退款");
        sampleDoc.setStatus("ACTIVE");
    }

    @Test
    void create_shouldSaveAndReturnResponse() {
        var request = new KbDocumentCreateRequest("退款政策", "退款将在7个工作日内到账", "退款");
        when(documentRepository.save(any(KbDocument.class))).thenAnswer(inv -> {
            KbDocument doc = inv.getArgument(0);
            doc.setId(1L);
            return doc;
        });

        KbDocumentResponse response = documentService.create(request);

        assertEquals("退款政策", response.title());
        assertEquals("退款", response.category());
        assertEquals("ACTIVE", response.status());
        verify(documentRepository).save(any(KbDocument.class));
    }

    @Test
    void getById_shouldReturnDocWhenExists() {
        when(documentRepository.findById(1L)).thenReturn(Optional.of(sampleDoc));

        KbDocumentResponse response = documentService.getById(1L);

        assertEquals(1L, response.id());
        assertEquals("退款政策", response.title());
    }

    @Test
    void getById_shouldThrowWhenNotFound() {
        when(documentRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> documentService.getById(99L));
    }

    @Test
    void update_shouldModifyFields() {
        when(documentRepository.findById(1L)).thenReturn(Optional.of(sampleDoc));
        when(documentRepository.save(any(KbDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        var request = new KbDocumentUpdateRequest("退款政策（更新）", null, "退款");
        KbDocumentResponse response = documentService.update(1L, request);

        assertEquals("退款政策（更新）", response.title());
        assertEquals("退款将在7个工作日内到账", response.content());
    }

    @Test
    void update_shouldThrowWhenNotFound() {
        when(documentRepository.findById(99L)).thenReturn(Optional.empty());

        var request = new KbDocumentUpdateRequest("new title", null, null);
        assertThrows(BusinessException.class, () -> documentService.update(99L, request));
    }

    @Test
    void delete_shouldArchiveDocument() {
        when(documentRepository.findById(1L)).thenReturn(Optional.of(sampleDoc));
        when(documentRepository.save(any(KbDocument.class))).thenAnswer(inv -> inv.getArgument(0));

        documentService.delete(1L);

        assertEquals("ARCHIVED", sampleDoc.getStatus());
        verify(documentRepository).save(sampleDoc);
    }

    @Test
    void list_shouldReturnPagedResults() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<KbDocument> page = new PageImpl<>(List.of(sampleDoc), pageable, 1);
        when(documentRepository.findAll(pageable)).thenReturn(page);

        Page<KbDocumentResponse> result = documentService.list(null, null, pageable);

        assertEquals(1, result.getTotalElements());
        assertEquals("退款政策", result.getContent().get(0).title());
    }

    @Test
    void list_withStatusFilter_shouldUseFilteredQuery() {
        Pageable pageable = PageRequest.of(0, 20);
        Page<KbDocument> page = new PageImpl<>(List.of(sampleDoc), pageable, 1);
        when(documentRepository.findByStatus("ACTIVE", pageable)).thenReturn(page);

        Page<KbDocumentResponse> result = documentService.list(null, "ACTIVE", pageable);

        assertEquals(1, result.getTotalElements());
        verify(documentRepository).findByStatus("ACTIVE", pageable);
    }
}
