package com.innowise.paymentservice.client;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class PaymentGatewayClient {

    private final WebClient paymentGatewayWebClient;

    public Integer generateRandomNumber() {
        return paymentGatewayWebClient
                .get()
                .uri(uriBuilder -> uriBuilder
                        .path("/integers/")
                        .queryParam("num", 1)
                        .queryParam("min", 0)
                        .queryParam("max", 100)
                        .queryParam("col", 1)
                        .queryParam("base", 10)
                        .queryParam("format", "plain")
                        .queryParam("rnd", "new")
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .map(String::trim)
                .map(Integer::parseInt)
                .block(Duration.ofSeconds(5));
    }
}
