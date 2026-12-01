package com.innowise.paymentservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class WebClientConfig {

    @Bean
    public WebClient paymentGatewayWebClient(
            WebClient.Builder builder,
            @Value("${payment-gateway.base-url}") String baseUrl
    ) {
        return builder.baseUrl(baseUrl).build();
    }
}
