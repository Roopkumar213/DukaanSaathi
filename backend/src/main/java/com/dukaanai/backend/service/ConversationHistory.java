package com.dukaanai.backend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConversationHistory {
    private final MongoTemplate mongo;
    private static final ZoneId SHOP_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int LIMIT = 30;

    public record Turn(String id, String day, long time, String question, String answer, boolean voice) {}
    public record Page(List<Turn> turns, String next) {}

    @Document("assistant_turns")
    @CompoundIndex(name="owner_history", def="{'shopId':1,'userId':1,'_id':-1}")
    @CompoundIndex(name="owner_day", def="{'shopId':1,'userId':1,'day':1,'_id':-1}")
    record Entry(@Id ObjectId id, String shopId, String userId, String day, long time,
                 String question, String answer, boolean voice) {
        Turn turn() { return new Turn(id.toHexString(),day,time,question,answer,voice); }
    }

    public Turn save(String shop, String user, String question, String answer, boolean voice) {
        if (shop == null || user == null || question == null || question.isBlank()
                || answer == null || answer.isBlank()) return null;
        var now = Instant.now();
        var entry = new Entry(new ObjectId(), shop, user, now.atZone(SHOP_ZONE).toLocalDate().toString(),
                now.toEpochMilli(), question, answer, voice);
        try {
            return mongo.insert(entry).turn();
        } catch (RuntimeException unavailable) {
            // History failure must never cause a completed sale to be retried.
            log.warn("Assistant history unavailable: {}", unavailable.getClass().getSimpleName());
            return null;
        }
    }

    public Page read(String shop, String user, LocalDate date, String before) {
        if (shop == null || user == null) throw new IllegalArgumentException("Sign in to a shop.");
        var filter = Criteria.where("shopId").is(shop).and("userId").is(user);
        if (date != null) filter.and("day").is(date.toString());
        if (before != null) {
            if (!ObjectId.isValid(before)) throw new IllegalArgumentException("Invalid history cursor.");
            filter.and("_id").lt(new ObjectId(before));
        }
        var query = Query.query(filter).with(Sort.by(Sort.Direction.DESC, "_id")).limit(LIMIT + 1);
        var rows = mongo.find(query, Entry.class);
        var turns = rows.stream().limit(LIMIT).map(Entry::turn).toList();
        return new Page(turns, rows.size() > LIMIT ? turns.getLast().id() : null);
    }
}
