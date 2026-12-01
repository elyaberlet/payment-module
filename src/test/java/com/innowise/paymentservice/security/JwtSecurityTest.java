
package com.innowise.paymentservice.security;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.innowise.paymentservice.config.SecurityConfig;
import com.innowise.paymentservice.controller.PaymentController;
import com.innowise.paymentservice.service.PaymentService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Проверяет настоящую валидацию JWT: подпись по JWKS, срок действия,
 * тип токена и роль из claim "role".
 *
 * JWKS отдаёт WireMock, токены подписываются тестовым RSA-ключом.
 */
@WebMvcTest(PaymentController.class)
@Import(SecurityConfig.class)
class JwtSecurityTest {

    private static final String KEY_ID = "test-key";
    private static final String START = "2026-01-01T00:00:00Z";
    private static final String END = "2026-01-31T23:59:59Z";

    @RegisterExtension
    static WireMockExtension jwks = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static RSAPrivateKey signingKey;
    private static RSAPrivateKey foreignKey;
    private static RSAPublicKey verificationKey;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> jwks.baseUrl() + "/.well-known/jwks.json"
        );
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    @BeforeAll
    static void generateKeys() throws Exception {
        KeyPair pair = generateKeyPair();

        signingKey = (RSAPrivateKey) pair.getPrivate();
        verificationKey = (RSAPublicKey) pair.getPublic();

        foreignKey = (RSAPrivateKey) generateKeyPair().getPrivate();
    }

    @BeforeEach
    void publishJwks() {
        RSAKey publicJwk = new RSAKey.Builder(verificationKey)
                .keyID(KEY_ID)
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build();

        jwks.stubFor(
                com.github.tomakehurst.wiremock.client.WireMock
                        .get(urlEqualTo("/.well-known/jwks.json"))
                        .willReturn(aResponse()
                                .withStatus(200)
                                .withHeader("Content-Type", "application/json")
                                .withBody(new JWKSet(publicJwk).toString()))
        );
    }

    @Test
    void validAccessTokenOfUserIsAccepted() throws Exception {
        String token = token(
                signingKey, "access", "USER",
                Instant.now().plusSeconds(600)
        );

        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void roleClaimIsMappedToAuthority_adminCanReadPlatformSummary() throws Exception {
        when(paymentService.getPlatformPaymentSummary(
                Instant.parse(START),
                Instant.parse(END)
        )).thenReturn(new BigDecimal("155.00"));

        String token = token(
                signingKey, "access", "ADMIN",
                Instant.now().plusSeconds(600)
        );

        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void roleClaimIsMappedToAuthority_userCannotReadPlatformSummary() throws Exception {
        String token = token(
                signingKey, "access", "USER",
                Instant.now().plusSeconds(600)
        );

        mockMvc.perform(get("/api/payments/summary")
                        .param("startDate", START)
                        .param("endDate", END)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void refreshTokenIsRejected() throws Exception {
        String token = token(
                signingKey, "refresh", "USER",
                Instant.now().plusSeconds(600)
        );

        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenWithoutTokenTypeIsRejected() throws Exception {
        String token = token(
                signingKey, null, "USER",
                Instant.now().plusSeconds(600)
        );

        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String token = token(
                signingKey, "access", "USER",
                Instant.now().minusSeconds(3600)
        );

        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithForeignKeyIsRejected() throws Exception {
        String token = token(
                foreignKey, "access", "USER",
                Instant.now().plusSeconds(600)
        );

        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/payments")
                        .header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void requestWithoutTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/payments"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private static String token(
            RSAPrivateKey key,
            String tokenType,
            String role,
            Instant expiresAt
    ) throws Exception {

        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .claim("user_id", 7L)
                .claim("role", role)
                .issueTime(Date.from(Instant.now().minusSeconds(7200)))
                .expirationTime(Date.from(expiresAt));

        if (tokenType != null) {
            claims.claim("token_type", tokenType);
        }

        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .keyID(KEY_ID)
                        .build(),
                claims.build()
        );

        jwt.sign(new RSASSASigner(key));

        return jwt.serialize();
    }

    private static KeyPair generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }
}
