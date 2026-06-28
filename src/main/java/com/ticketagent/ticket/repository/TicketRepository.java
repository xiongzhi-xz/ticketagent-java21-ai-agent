package com.ticketagent.ticket.repository;

import com.ticketagent.ticket.entity.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TicketRepository extends JpaRepository<Ticket, Long> {

    List<Ticket> findByStatusOrderByCreatedAtDesc(String status);

    List<Ticket> findByAssigneeIdOrderByCreatedAtDesc(Long assigneeId);

    List<Ticket> findByAskRecordId(Long askRecordId);

    /**
     * 按状态统计工单数量（用于指标看板）。
     */
    @Query("SELECT t.status, COUNT(t) FROM Ticket t GROUP BY t.status")
    List<Object[]> countByStatus();
}
