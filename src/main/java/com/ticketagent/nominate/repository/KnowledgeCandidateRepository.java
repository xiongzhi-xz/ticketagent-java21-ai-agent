package com.ticketagent.nominate.repository;

import com.ticketagent.nominate.entity.KnowledgeCandidate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeCandidateRepository extends JpaRepository<KnowledgeCandidate, Long> {

    /**
     * 按状态查询候选列表，按创建时间倒序。
     */
    List<KnowledgeCandidate> findByStatusOrderByCreatedAtDesc(String status);

    /**
     * 查询某工单关联的候选列表。
     */
    List<KnowledgeCandidate> findByTicketId(Long ticketId);

    /**
     * 查询所有候选列表，按创建时间倒序。
     */
    List<KnowledgeCandidate> findAllByOrderByCreatedAtDesc();
}
