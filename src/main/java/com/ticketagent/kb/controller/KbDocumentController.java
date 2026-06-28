package com.ticketagent.kb.controller;

import com.ticketagent.common.R;
import com.ticketagent.kb.dto.KbDocumentCreateRequest;
import com.ticketagent.kb.dto.KbDocumentResponse;
import com.ticketagent.kb.dto.KbDocumentUpdateRequest;
import com.ticketagent.kb.service.EmbeddingService;
import com.ticketagent.kb.service.KbDocumentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/kb/documents")
@PreAuthorize("hasRole('ADMIN')")
public class KbDocumentController {

    private final KbDocumentService documentService;
    private final EmbeddingService embeddingService;

    public KbDocumentController(KbDocumentService documentService, EmbeddingService embeddingService) {
        this.documentService = documentService;
        this.embeddingService = embeddingService;
    }

    @GetMapping
    public R<Page<KbDocumentResponse>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @PageableDefault(size = 20) Pageable pageable) {
        return R.ok(documentService.list(category, status, pageable));
    }

    @GetMapping("/{id}")
    public R<KbDocumentResponse> getById(@PathVariable Long id) {
        return R.ok(documentService.getById(id));
    }

    @PostMapping
    public R<KbDocumentResponse> create(@Valid @RequestBody KbDocumentCreateRequest request) {
        return R.ok(documentService.create(request));
    }

    @PutMapping("/{id}")
    public R<KbDocumentResponse> update(@PathVariable Long id, @Valid @RequestBody KbDocumentUpdateRequest request) {
        return R.ok(documentService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        documentService.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/embed")
    public R<Integer> embed(@PathVariable Long id) {
        documentService.getById(id);
        int count = embeddingService.embedDocument(id);
        return R.ok(count);
    }
}
