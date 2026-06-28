package com.ticketagent.ask.repository;

import com.ticketagent.ask.entity.AskRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AskRecordRepository extends JpaRepository<AskRecord, Long> {

    List<AskRecord> findByUserIdOrderByCreatedAtDesc(Long userId);

    List<AskRecord> findByStatusOrderByCreatedAtDesc(String status);
}
