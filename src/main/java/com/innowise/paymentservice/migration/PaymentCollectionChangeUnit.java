package com.innowise.paymentservice.migration;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import io.mongock.api.annotations.ChangeUnit;
import io.mongock.api.annotations.Execution;
import io.mongock.api.annotations.RollbackExecution;
import org.bson.Document;

import java.util.ArrayList;
import java.util.List;

@ChangeUnit(
        id = "create-payments-collection",
        order = "001",
        author = "payment-service",
        transactional = false
)
public class PaymentCollectionChangeUnit {

    private static final String COLLECTION = "payments";

    @Execution
    public void execute(MongoDatabase mongoDatabase) {
        List<String> collections = mongoDatabase.listCollectionNames()
                .into(new ArrayList<>());

        if (!collections.contains(COLLECTION)) {
            mongoDatabase.createCollection(COLLECTION);
        }

        MongoCollection<Document> payments = mongoDatabase.getCollection(COLLECTION);
        payments.createIndex(
                new Document("user_id", 1),
                new IndexOptions().name("idx_payments_user_id")
        );
        payments.createIndex(
                new Document("order_id", 1),
                new IndexOptions().name("idx_payments_order_id")
        );
        payments.createIndex(
                new Document("status", 1),
                new IndexOptions().name("idx_payments_status")
        );
        payments.createIndex(
                new Document("timestamp", 1),
                new IndexOptions().name("idx_payments_timestamp")
        );
        payments.createIndex(
                new Document("status", 1).append("timestamp", 1),
                new IndexOptions().name("idx_payments_status_timestamp")
        );
    }

    @RollbackExecution
    public void rollback(MongoDatabase mongoDatabase) {
        List<String> collections = mongoDatabase.listCollectionNames()
                .into(new ArrayList<>());
        if (collections.contains(COLLECTION)) {
            mongoDatabase.getCollection(COLLECTION).drop();
        }
    }
}
