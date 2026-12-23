package com.dukaanai.backend.repository;

import com.dukaanai.backend.entity.UploadedDocument;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface UploadedDocumentRepository extends MongoRepository<UploadedDocument, String> {
    List<UploadedDocument> findByShopIdOrderByCreatedAtDesc(String shopId);
}
