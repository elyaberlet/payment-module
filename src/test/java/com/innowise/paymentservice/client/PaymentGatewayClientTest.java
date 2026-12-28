package com.innowise.paymentservice.client;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaymentGatewayClientTest {

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private PaymentGatewayClient client;

    @BeforeEach
    void setUp() {
        client = new PaymentGatewayClient(WebClient.builder().baseUrl(wireMock.baseUrl()).build());
    }

    @Test
    void generateRandomNumber_shouldParseNumberAndTrimWhitespace() {
        stubBody(200, "42\n");

        assertEquals(42, client.generateRandomNumber());
    }

    @Test
    void generateRandomNumber_shouldReturnOddNumber() {
        stubBody(200, "41");

        assertEquals(41, client.generateRandomNumber());
    }

    @Test
    void generateRandomNumber_shouldSendExpectedQueryParameters() {
        stubBody(200, "7");

        client.generateRandomNumber();

        wireMock.verify(1, getRequestedFor(urlPathEqualTo("/integers/"))
                .withQueryParam("num", equalTo("1"))
                .withQueryParam("min", equalTo("0"))
                .withQueryParam("max", equalTo("100"))
                .withQueryParam("col", equalTo("1"))
                .withQueryParam("base", equalTo("10"))
                .withQueryParam("format", equalTo("plain"))
                .withQueryParam("rnd", equalTo("new")));
    }

    @Test
    void generateRandomNumber_shouldFailOnServerError() {
        stubBody(500, "Internal Server Error");

        assertThrows(WebClientResponseException.class, () -> client.generateRandomNumber());
    }

    @Test
    void generateRandomNumber_shouldFailWhenQuotaIsExceeded() {
        stubBody(503, "Error: quota exceeded");

        assertThrows(WebClientResponseException.class, () -> client.generateRandomNumber());
    }

    @Test
    void generateRandomNumber_shouldFailOnNonNumericBody() {
        stubBody(200, "Error: you have used up your quota");

        assertThrows(NumberFormatException.class, () -> client.generateRandomNumber());
    }

    @Test
    void generateRandomNumber_shouldFailOnBlankBody() {
        stubBody(200, " \n");

        assertThrows(NumberFormatException.class, () -> client.generateRandomNumber());
    }

    private void stubBody(int status, String body) {
        wireMock.stubFor(get(urlPathEqualTo("/integers/"))
                .willReturn(aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "text/plain")
                        .withBody(body)));
    }
}
