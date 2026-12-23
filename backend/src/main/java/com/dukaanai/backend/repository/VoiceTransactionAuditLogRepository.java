package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.VoiceTransactionAuditLog;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VoiceTransactionAuditLogRepository extends MongoRepository<VoiceTransactionAuditLog, String> {
    List<VoiceTransactionAuditLog> findByShopIdOrderByTimestampDesc(String shopId);
}
