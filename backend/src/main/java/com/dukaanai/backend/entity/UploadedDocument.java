package com.dukaanai.backend.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;

@Document("uploaded_documents")
@CompoundIndex(def = "{'shopId': 1, 'createdAt': -1}")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UploadedDocument {
    @Id
    private String id;

    private String shopId;

    private String fileName;

    private String filePath;

    private String contentType;

    private Long fileSize;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
