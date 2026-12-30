package com.thinklab.infrastructure.adapter.out.persistence.repository;

import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.thinklab.kit.data.DeclaredIndexes;
import jakarta.inject.Singleton;
import org.bson.Document;

import java.util.List;

/**
 * The indexes of the collection, which the kit creates at startup (kit ADR-012). One for each way the incidents are looked for, and the
 * unique one that makes a repeated request find the incident it already opened.
 */
@Singleton
public class IncidentIndexes implements DeclaredIndexes {

    @Override
    public String collection() {
        return IncidentMongoRepositoryAdapter.COLLECTION_NAME;
    }

    @Override
    public List<IndexModel> indexes() {
        return List.of(
                new IndexModel(Indexes.ascending("organisationId", "status", "priority"),
                        new IndexOptions().name("organisationId_1_status_1_priority_1")),
                new IndexModel(Indexes.ascending("organisationId", "assigneeId"), new IndexOptions().name("organisationId_1_assigneeId_1")),
                new IndexModel(Indexes.ascending("organisationId", "requesterId"), new IndexOptions().name("organisationId_1_requesterId_1")),
                new IndexModel(Indexes.ascending("organisationId", "affectedAssetIds"),
                        new IndexOptions().name("organisationId_1_affectedAssetIds_1")),
                new IndexModel(Indexes.ascending("organisationId", "idempotencyKey"),
                        new IndexOptions().name("organisationId_1_idempotencyKey_1")
                                .unique(true).partialFilterExpression(new Document("idempotencyKey", new Document("$type", "string")))),
                IncidentMongoRepositoryAdapter.NEWEST_FIRST.index("organisationId"));
    }
}
