package com.innowise.paymentservice.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.innowise.paymentservice.model.Payment;
import com.innowise.paymentservice.model.PaymentStatus;
import com.innowise.paymentservice.repository.PaymentRepository;
import com.jayway.jsonpath.JsonPath;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Сквозной сценарий: REST -> MongoDB -> внешний генератор чисел (WireMock) -> Kafka.
 * Нужен запущенный Docker (MongoDB и Kafka поднимаются через Testcontainers).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PaymentFlowIntegrationTest {

    private static final String EVENTS_TOPIC = "payment-events";

    @Container
    @ServiceConnection
    static final MongoDBContainer MONGO =
            new MongoDBContainer("mongo:7.0");

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @RegisterExtension
    static final WireMockExtension GATEWAY = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("payment-gateway.base-url", GATEWAY::baseUrl);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://localhost:1/.well-known/jwks.json");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void reset() {
        GATEWAY.resetAll();
        paymentRepository.deleteAll();
    }

    // ---------- асинхронная обработка и Kafka ----------

    @Test
    void evenNumber_shouldReturnAcceptedThenFinishAsSuccessAndPublishEvent() throws Exception {
        stubGatewayNumber("42\n");

        String paymentId = createPayment(7, 1001, "25.50");

        Payment payment = awaitFinalStatus(paymentId);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(payment.getUserId()).isEqualTo(7L);

        JsonNode event = awaitEventForOrder(1001);
        assertThat(event.get("payment_id").asText()).isEqualTo(paymentId);
        assertThat(event.get("order_id").asLong()).isEqualTo(1001L);
        assertThat(event.get("user_id").asLong()).isEqualTo(7L);
        assertThat(event.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(event.get("payment_amount").decimalValue())
                .isEqualByComparingTo("25.50");

        GATEWAY.verify(1, getRequestedFor(urlPathEqualTo("/integers/")));
    }

    @Test
    void oddNumber_shouldFinishAsFailedAndPublishEvent() throws Exception {
        stubGatewayNumber("41");

        String paymentId = createPayment(7, 1002, "10.00");

        assertThat(awaitFinalStatus(paymentId).getStatus())
                .isEqualTo(PaymentStatus.FAILED);
        assertThat(awaitEventForOrder(1002).get("status").asText())
                .isEqualTo("FAILED");
    }

    @Test
    void gatewayServerError_shouldFinishAsFailedAndPublishEvent() throws Exception {
        GATEWAY.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlPathEqualTo("/integers/"))
                .willReturn(aResponse().withStatus(500)));

        String paymentId = createPayment(7, 1003, "10.00");

        assertThat(awaitFinalStatus(paymentId).getStatus())
                .isEqualTo(PaymentStatus.FAILED);
        assertThat(awaitEventForOrder(1003).get("status").asText())
                .isEqualTo("FAILED");
    }

    @Test
    void gatewayGarbage_shouldFinishAsFailed() throws Exception {
        stubGatewayNumber("Error: quota exceeded");

        String paymentId = createPayment(7, 1004, "10.00");

        assertThat(awaitFinalStatus(paymentId).getStatus())
                .isEqualTo(PaymentStatus.FAILED);
    }

    // ---------- права доступа ----------

    @Test
    void getById_shouldAllowOwnerAndAdminAndRejectOtherUser() throws Exception {
        Payment payment = paymentRepository.save(
                payment(7L, 2001L, PaymentStatus.SUCCESS, "30.00", Instant.now()));

        mockMvc.perform(get("/api/payments/{id}", payment.getId())
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order_id").value(2001))
                .andExpect(jsonPath("$.status").value("SUCCESS"));

        mockMvc.perform(get("/api/payments/{id}", payment.getId())
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/payments/{id}", payment.getId())
                        .with(asUser(8, "USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void getById_shouldReturnNotFoundForUnknownId() throws Exception {
        mockMvc.perform(get("/api/payments/{id}", "507f1f77bcf86cd799439011")
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void createPayment_shouldRejectInvalidBodyAndAnonymousCalls() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .with(asUser(7, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":-1,\"payment_amount\":0}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":1,\"payment_amount\":1}"))
                .andExpect(status().isUnauthorized());

        assertThat(paymentRepository.count()).isZero();
    }

    // ---------- фильтры и суммы ----------

    @Test
    void list_shouldHideForeignPaymentsFromUserButNotFromAdmin() throws Exception {
        paymentRepository.save(
                payment(7L, 3001L, PaymentStatus.SUCCESS, "10.00", Instant.now()));
        paymentRepository.save(
                payment(8L, 3002L, PaymentStatus.SUCCESS, "20.00", Instant.now()));

        mockMvc.perform(get("/api/payments")
                        .param("userId", "8")
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].user_id").value(7));

        mockMvc.perform(get("/api/payments")
                        .param("userId", "8")
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].user_id").value(8));

        mockMvc.perform(get("/api/payments")
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2));
    }

    @Test
    void list_shouldFilterByOrderIdAndStatus() throws Exception {
        paymentRepository.save(
                payment(7L, 4001L, PaymentStatus.SUCCESS, "10.00", Instant.now()));
        paymentRepository.save(
                payment(7L, 4001L, PaymentStatus.FAILED, "10.00", Instant.now()));
        paymentRepository.save(
                payment(7L, 4002L, PaymentStatus.SUCCESS, "10.00", Instant.now()));

        mockMvc.perform(get("/api/payments")
                        .param("orderId", "4001")
                        .param("status", "SUCCESS")
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].order_id").value(4001))
                .andExpect(jsonPath("$.content[0].status").value("SUCCESS"));
    }

    @Test
    void summaries_shouldSumOnlySuccessfulPaymentsInRangeAndRespectRoles() throws Exception {
        Instant inside = Instant.parse("2026-01-15T10:00:00Z");

        paymentRepository.save(
                payment(7L, 5001L, PaymentStatus.SUCCESS, "25.50", inside));
        paymentRepository.save(
                payment(7L, 5002L, PaymentStatus.SUCCESS, "74.50", inside));
        paymentRepository.save(
                payment(7L, 5003L, PaymentStatus.FAILED, "500.00", inside));
        paymentRepository.save(
                payment(7L, 5004L, PaymentStatus.SUCCESS, "99.00",
                        Instant.parse("2025-06-01T00:00:00Z")));
        paymentRepository.save(
                payment(8L, 5005L, PaymentStatus.SUCCESS, "50.00", inside));

        String start = "2026-01-01T00:00:00Z";
        String end = "2026-01-31T23:59:59Z";

        mockMvc.perform(get("/api/payments/users/7/summary")
                        .param("startDate", start)
                        .param("endDate", end)
                        .with(asUser(7, "USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(100.0));

        mockMvc.perform(get("/api/payments/users/7/summary")
                        .param("startDate", start)
                        .param("endDate", end)
                        .with(asUser(8, "USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", start)
                        .param("endDate", end)
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(150.0));

        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", start)
                        .param("endDate", end)
                        .with(asUser(7, "USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", end)
                        .param("endDate", start)
                        .with(asUser(1, "ADMIN")))
                .andExpect(status().isBadRequest());
    }

    // ---------- Mongock ----------

    @Test
    void mongockMigration_shouldHaveCreatedIndexesOnStartup() {
        List<String> indexNames = mongoTemplate.indexOps("payments")
                .getIndexInfo()
                .stream()
                .map(info -> info.getName())
                .toList();

        assertThat(indexNames).contains(
                "idx_payments_user_id",
                "idx_payments_order_id",
                "idx_payments_status",
                "idx_payments_timestamp");
    }

    // ---------- вспомогательные методы ----------

    private String createPayment(long userId, long orderId, String amount) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/payments")
                        .with(asUser(userId, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"order_id\":" + orderId
                                + ",\"payment_amount\":" + amount + "}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.user_id").value(userId))
                .andExpect(jsonPath("$.order_id").value(orderId))
                .andReturn();

        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private Payment awaitFinalStatus(String paymentId) {
        await().atMost(Duration.ofSeconds(20))
                .pollInterval(Duration.ofMillis(200))
                .until(() -> paymentRepository.findById(paymentId)
                        .map(Payment::getStatus)
                        .filter(status -> status != PaymentStatus.PENDING)
                        .isPresent());

        return paymentRepository.findById(paymentId).orElseThrow();
    }

    private JsonNode awaitEventForOrder(long orderId) throws Exception {
        try (KafkaConsumer<String, String> consumer = newConsumer()) {
            consumer.subscribe(List.of(EVENTS_TOPIC));

            long deadline = System.currentTimeMillis() + 30_000;

            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, String> record :
                        consumer.poll(Duration.ofMillis(500))) {
                    if (String.valueOf(orderId).equals(record.key())) {
                        return objectMapper.readTree(record.value());
                    }
                }
            }
        }

        return fail("Событие PAYMENT_COMPLETED для заказа "
                + orderId + " не пришло в Kafka");
    }

    private static KafkaConsumer<String, String> newConsumer() {
        java.util.Properties props = new java.util.Properties();

        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG,
                "payment-test-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,
                StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
                StringDeserializer.class.getName());

        return new KafkaConsumer<>(props);
    }

    private static void stubGatewayNumber(String body) {
        GATEWAY.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(
                        urlPathEqualTo("/integers/"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "text/plain")
                        .withBody(body)));
    }

    private static RequestPostProcessor asUser(long userId, String role) {
        return jwt()
                .jwt(token -> token
                        .claim("user_id", userId)
                        .claim("role", role)
                        .claim("token_type", "access"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static Payment payment(
            Long userId,
            Long orderId,
            PaymentStatus status,
            String amount,
            Instant timestamp
    ) {
        Payment payment = new Payment();
        payment.setUserId(userId);
        payment.setOrderId(orderId);
        payment.setStatus(status);
        payment.setPaymentAmount(new BigDecimal(amount));
        payment.setTimestamp(timestamp);
        return payment;
    }
}
