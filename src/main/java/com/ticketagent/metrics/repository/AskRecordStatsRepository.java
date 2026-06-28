package com.ticketagent.metrics.repository;

import com.ticketagent.ask.entity.AskRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

/**
 * 提问记录聚合查询 Repository — 用于指标看板。
 */
public interface AskRecordStatsRepository extends JpaRepository<AskRecord, Long> {

    /**
     * 按状态统计提问数量。
     */
    @Query("SELECT a.status, COUNT(a) FROM AskRecord a GROUP BY a.status")
    List<Object[]> countByStatus();

    /**
     * 查询转人工/低置信度的问题 Top N（按置信度从低到高）。
     */
    @Query("SELECT a FROM AskRecord a WHERE a.status = 'HANDOFF_REQUESTED' OR a.status = 'HUMAN_RESOLVED' ORDER BY a.confidenceScore ASC")
    List<AskRecord> findFailedQuestionsTop();

    /**
     * 统计总 Token 消耗。
     */
    @Query("SELECT COALESCE(SUM(a.tokenUsed), 0) FROM AskRecord a")
    Long sumTokenUsed();

    /**
     * 统计平均置信度分数。
     */
    @Query("SELECT COALESCE(AVG(a.confidenceScore), 0) FROM AskRecord a")
    Double avgConfidenceScore();
}
