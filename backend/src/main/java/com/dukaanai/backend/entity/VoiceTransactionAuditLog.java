package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;

@Document("voice_transaction_audit_logs")
@CompoundIndex(def = "{'shopId': 1, 'timestamp': -1}")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoiceTransactionAuditLog {

    @Id
    private String id;

    private String shopId;

    private String userId;

    private String channel; // VOICE, TEXT

    private String spokenTranscript;

    @Indexed
    private String recognizedIntent; // CREATE_SALE, CHECK_INVENTORY, etc.

    private String requestedAction; // JSON string of requested params

    private String validatedAction; // Authoritative DB validated result

    private String saleId;

    private String paymentId;

    private String confirmationStatus; // PENDING_CONFIRMATION, CONFIRMED, CANCELLED, REJECTED

    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();
}
