package com.innowise.paymentservice.migration;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Testcontainers
class PaymentCollectionChangeUnitTest {

    @Container
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7.0");

    private final PaymentCollectionChangeUnit changeUnit = new PaymentCollectionChangeUnit();

    private MongoClient client;
    private MongoDatabase database;

    @BeforeEach
    void connect() {
        client = MongoClients.create(MONGO.getConnectionString());
        database = client.getDatabase("migration_" + UUID.randomUUID().toString().replace("-", ""));
    }

    @AfterEach
    void disconnect() {
        database.drop();
        client.close();
    }

    @Test
    void execute_shouldCreatePaymentsCollection() {
        changeUnit.execute(database);

        assertThat(collectionNames()).contains("payments");
    }

    @Test
    void execute_shouldCreateAllIndexes() {
        changeUnit.execute(database);

        assertThat(indexNames()).contains(
                "idx_payments_user_id",
                "idx_payments_order_id",
                "idx_payments_status",
                "idx_payments_timestamp",
                "idx_payments_status_timestamp");
    }

    @Test
    void execute_shouldIndexExpectedFields() {
        changeUnit.execute(database);

        List<Document> indexes = database.getCollection("payments").listIndexes().into(new ArrayList<>());

        assertThat(keyOf(indexes, "idx_payments_user_id")).containsOnlyKeys("user_id");
        assertThat(keyOf(indexes, "idx_payments_order_id")).containsOnlyKeys("order_id");
        assertThat(keyOf(indexes, "idx_payments_status")).containsOnlyKeys("status");
        assertThat(keyOf(indexes, "idx_payments_timestamp")).containsOnlyKeys("timestamp");
        assertThat(keyOf(indexes, "idx_payments_status_timestamp")).containsOnlyKeys("status", "timestamp");
    }

    @Test
    void execute_shouldBeSafeWhenCollectionAlreadyExists() {
        database.createCollection("payments");

        assertThatCode(() -> changeUnit.execute(database)).doesNotThrowAnyException();

        assertThat(indexNames()).contains("idx_payments_user_id");
    }

    @Test
    void execute_shouldBeIdempotent() {
        changeUnit.execute(database);

        assertThatCode(() -> changeUnit.execute(database)).doesNotThrowAnyException();
    }

    @Test
    void rollback_shouldDropPaymentsCollection() {
        changeUnit.execute(database);

        changeUnit.rollback(database);

        assertThat(collectionNames()).doesNotContain("payments");
    }

    @Test
    void rollback_shouldDoNothingWhenCollectionDoesNotExist() {
        assertThatCode(() -> changeUnit.rollback(database)).doesNotThrowAnyException();
    }

    private List<String> collectionNames() {
        return database.listCollectionNames().into(new ArrayList<>());
    }

    private List<String> indexNames() {
        List<Document> indexes = database.getCollection("payments").listIndexes().into(new ArrayList<>());
        return indexes.stream().map(index -> index.getString("name")).toList();
    }

    private static Document keyOf(List<Document> indexes, String name) {
        return indexes.stream()
                .filter(index -> name.equals(index.getString("name")))
                .map(index -> index.get("key", Document.class))
                .findFirst()
                .orElseThrow();
    }
}
