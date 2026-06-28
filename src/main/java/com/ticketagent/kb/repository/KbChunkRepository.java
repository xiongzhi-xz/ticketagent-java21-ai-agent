package com.ticketagent.kb.repository;

import com.ticketagent.kb.entity.KbChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface KbChunkRepository extends JpaRepository<KbChunk, Long> {

    List<KbChunk> findByDocumentIdOrderByChunkIndex(Long documentId);

    void deleteByDocumentId(Long documentId);

    long countByDocumentId(Long documentId);

    @Modifying
    @Query(value = "UPDATE kb_chunk SET embedding = cast(:embedding AS vector) WHERE id = :id", nativeQuery = true)
    void updateEmbedding(@Param("id") Long id, @Param("embedding") String embedding);

    @Query(value = "SELECT COUNT(*) FROM kb_chunk WHERE document_id = :documentId AND embedding IS NOT NULL", nativeQuery = true)
    long countEmbeddedByDocumentId(@Param("documentId") Long documentId);

    @Query(value = """
            SELECT c.id, c.document_id, c.content, c.chunk_index,
                   1 - (c.embedding <=> cast(:queryEmbedding AS vector)) AS similarity
            FROM kb_chunk c
            WHERE c.embedding IS NOT NULL
            ORDER BY c.embedding <=> cast(:queryEmbedding AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<Object[]> findTopKByCosineDistance(@Param("queryEmbedding") String queryEmbedding, @Param("topK") int topK);

    @Query(value = """
            SELECT c.id, c.document_id, c.content, c.chunk_index
            FROM kb_chunk c
            WHERE c.content ILIKE CONCAT('%%', :keyword, '%%')
            LIMIT :topK
            """, nativeQuery = true)
    List<Object[]> findByKeywordIlike(@Param("keyword") String keyword, @Param("topK") int topK);

    @Query(value = """
            SELECT c.id, c.document_id, c.content, c.chunk_index
            FROM kb_chunk c
            JOIN kb_document d ON d.id = c.document_id
            WHERE d.category = :category AND d.status = 'ACTIVE'
            LIMIT :topK
            """, nativeQuery = true)
    List<Object[]> findByCategory(@Param("category") String category, @Param("topK") int topK);
}
