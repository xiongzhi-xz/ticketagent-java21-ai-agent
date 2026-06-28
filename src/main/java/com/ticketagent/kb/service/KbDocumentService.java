package com.ticketagent.kb.service;

import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.kb.dto.KbDocumentCreateRequest;
import com.ticketagent.kb.dto.KbDocumentResponse;
import com.ticketagent.kb.dto.KbDocumentUpdateRequest;
import com.ticketagent.kb.entity.KbDocument;
import com.ticketagent.kb.repository.KbDocumentRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class KbDocumentService {

    private final KbDocumentRepository documentRepository;

    public KbDocumentService(KbDocumentRepository documentRepository) {
        this.documentRepository = documentRepository;
    }

    public Page<KbDocumentResponse> list(String category, String status, Pageable pageable) {
        Page<KbDocument> page;
        if (category != null && status != null) {
            page = documentRepository.findByCategoryAndStatus(category, status, pageable);
        } else if (status != null) {
            page = documentRepository.findByStatus(status, pageable);
        } else {
            page = documentRepository.findAll(pageable);
        }
        return page.map(KbDocumentResponse::from);
    }

    public KbDocumentResponse getById(Long id) {
        KbDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        return KbDocumentResponse.from(doc);
    }

    @Transactional
    public KbDocumentResponse create(KbDocumentCreateRequest request) {
        KbDocument doc = new KbDocument();
        doc.setTitle(request.title());
        doc.setContent(request.content());
        doc.setCategory(request.category());
        documentRepository.save(doc);
        return KbDocumentResponse.from(doc);
    }

    @Transactional
    public KbDocumentResponse update(Long id, KbDocumentUpdateRequest request) {
        KbDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        if (request.title() != null) {
            doc.setTitle(request.title());
        }
        if (request.content() != null) {
            doc.setContent(request.content());
        }
        if (request.category() != null) {
            doc.setCategory(request.category());
        }
        documentRepository.save(doc);
        return KbDocumentResponse.from(doc);
    }

    @Transactional
    public void delete(Long id) {
        KbDocument doc = documentRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.DOCUMENT_NOT_FOUND));
        doc.setStatus("ARCHIVED");
        documentRepository.save(doc);
    }
}
