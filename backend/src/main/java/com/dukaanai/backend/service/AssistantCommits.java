package com.dukaanai.backend.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class AssistantCommits {
    private final MongoTemplate mongo;

    // Mongo's unique _id is the replay fence. Insert and mutation commit or abort together.
    @Transactional(propagation=Propagation.MANDATORY)
    public void claim(String shop,String kind,String id) {
        mongo.insert(new org.bson.Document("_id",shop+":"+kind+":"+id)
                .append("at",new java.util.Date()),"assistant_commits");
    }
}
