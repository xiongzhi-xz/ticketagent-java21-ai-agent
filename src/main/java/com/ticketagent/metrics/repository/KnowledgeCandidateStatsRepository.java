package com.ticketagent.metrics.repository;

import com.ticketagent.nominate.entity.KnowledgeCandidate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * 知识候选聚合查询 Repository — 用于指标看板。
 */
public interface KnowledgeCandidateStatsRepository extends JpaRepository<KnowledgeCandidate, Long> {

    /**
     * 按状态统计候选数量。
     */
    @Query("SELECT c.status, COUNT(c) FROM KnowledgeCandidate c GROUP BY c.status")
    List<Object[]> countByStatus();
}
