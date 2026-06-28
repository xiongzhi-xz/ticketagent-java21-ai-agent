package com.ticketagent.kb.repository;

import com.ticketagent.kb.entity.KbDocument;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KbDocumentRepository extends JpaRepository<KbDocument, Long> {

    Page<KbDocument> findByStatus(String status, Pageable pageable);

    Page<KbDocument> findByCategoryAndStatus(String category, String status, Pageable pageable);

    List<KbDocument> findByCategory(String category);
}
