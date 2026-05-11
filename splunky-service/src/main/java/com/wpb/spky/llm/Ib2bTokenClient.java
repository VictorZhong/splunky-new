package com.wpb.spky.llm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wpb.spky.config.SplunkyProperties;
import com.wpb.spky.config.SplunkyProperties.Ib2bProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Exchanges the configured IB2B credential for a short-lived JWT used by
 * internal remote-LLM endpoints.
 */
@Component
public class Ib2bTokenClient {

    private static final Logger log = LoggerFactory.getLogger(Ib2bTokenClient.class);
    private static final int DEFAULT_TTL_SECONDS = 600;

    private final Ib2bProperties config;
    private final ObjectMapper mapper;
    private final RestClient http;
    private final ReentrantLock refreshLock = new ReentrantLock();

    private volatile String cachedToken;
    private volatile Instant cachedExpiresAt = Instant.EPOCH;

    public Ib2bTokenClient(SplunkyProperties properties, ObjectMapper mapper) {
        SplunkyProperties.RemoteProperties remote = properties.llmOrDefaults().remoteOrDefaults();
        this.config = remote.ib2b();
        this.mapper = mapper;
        this.http = RestClient.builder().build();
    }

    public boolean isConfigured() {
        return config != null
                && nonBlank(config.tokenUrl())
                && nonBlank(config.username())
                && nonBlank(config.password());
    }

    public String currentToken() {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "IB2B token translator is not configured "
                            + "(splunky.llm.remote.ib2b.{token-url,username,password}).");
        }
        return refresh(false);
    }

    public String refresh() {
        return refresh(true);
    }

    private String refresh(boolean force) {
        refreshLock.lock();
        try {
            Instant now = Instant.now();
            String token = cachedToken;
            if (!force && token != null && now.isBefore(cachedExpiresAt)) {
                return token;
            }

            Map<String, Object> body = Map.of(
                    "input_token_state", Map.of(
                            "token_type", "CREDENTIAL",
                            "username", config.username(),
                            "password", config.password()
                    ),
                    "output_token_state", Map.of(
                            "token_type", "JWT",
                            "subject_confirmation", "BEARER"
                    )
            );

            String raw = http.post()
                    .uri(config.tokenUrl())
                    .headers(h -> {
                        h.setContentType(MediaType.APPLICATION_JSON);
                        h.set(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
                    })
                    .body(body)
                    .retrieve()
                    .body(String.class);

            TokenResponse parsed;
            try {
                parsed = mapper.readValue(raw, TokenResponse.class);
            } catch (JsonProcessingException ex) {
                throw new RestClientException("IB2B token response was not valid JSON", ex);
            }
            if (parsed == null || !nonBlank(parsed.issuedToken())) {
                throw new RestClientException("IB2B token response did not include issued_token");
            }

            int ttlSeconds = config.tokenTtlSecondsOr(DEFAULT_TTL_SECONDS);
            cachedToken = parsed.issuedToken();
            cachedExpiresAt = Instant.now().plus(Duration.ofSeconds(ttlSeconds));
            log.debug("IB2B token refreshed; ttlSeconds={} tokenChars={}",
                    ttlSeconds, parsed.issuedToken().length());
            return parsed.issuedToken();
        } finally {
            refreshLock.unlock();
        }
    }

    public static String newCorrelationId() {
        return UUID.randomUUID().toString();
    }

    private static boolean nonBlank(String value) {
        return value != null && !value.isBlank();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TokenResponse(@JsonProperty("issued_token") String issuedToken) {}
}
