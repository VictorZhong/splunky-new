package com.wpb.spky.llm;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.wpb.spky.config.SplunkyProperties;
import com.wpb.spky.config.SplunkyProperties.Ib2bProperties;
import com.wpb.spky.config.SplunkyProperties.LlmProperties;
import com.wpb.spky.config.SplunkyProperties.RemoteModelProperties;
import com.wpb.spky.config.SplunkyProperties.RemoteProperties;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RemoteApiLlmProviderTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void ib2bModelFetchesTokenAndSendsTrustHeader() throws Exception {
        AtomicInteger tokenCalls = new AtomicInteger();
        AtomicReference<String> tokenRequestBody = new AtomicReference<>();
        AtomicReference<String> llmRequestBody = new AtomicReference<>();
        AtomicReference<String> trustTokenHeader = new AtomicReference<>();
        AtomicReference<String> correlationHeader = new AtomicReference<>();
        AtomicReference<String> authorizationHeader = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ib2b", exchange -> {
            tokenCalls.incrementAndGet();
            tokenRequestBody.set(readBody(exchange));
            sendJson(exchange, 200, "{\"issued_token\":\"ib2b-token-1\"}");
        });
        server.createContext("/chat", exchange -> {
            trustTokenHeader.set(exchange.getRequestHeaders().getFirst("X-zzzz-E2E-Trust-Token"));
            correlationHeader.set(exchange.getRequestHeaders().getFirst("X-zzzz-Request-Correlation-Id"));
            authorizationHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            llmRequestBody.set(readBody(exchange));
            sendJson(exchange, 200, """
                    {
                      "choices": [
                        {
                          "finish_reason": "stop",
                          "message": {
                            "role": "assistant",
                            "content": "done",
                            "reasoning_content": "brief reasoning"
                          }
                        }
                      ]
                    }
                    """);
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            RemoteApiLlmProvider provider = new RemoteApiLlmProvider(
                    mapper,
                    properties(baseUrl),
                    new Ib2bTokenClient(properties(baseUrl), mapper));

            assertThat(provider.isAvailable()).isTrue();
            LlmCompletionResponse response = provider.complete(new LlmCompletionRequest(
                    List.of(new LlmCompletionRequest.Message(
                            LlmCompletionRequest.Role.USER, "hello")),
                    null,
                    0.0
            ));

            assertThat(response.provider()).isEqualTo(LlmProviderType.REMOTE_API);
            assertThat(response.model()).isEqualTo("Qwen3-32B-AWQ");
            assertThat(response.content()).isEqualTo("done");
            assertThat(response.finishReason()).isEqualTo("stop");
            assertThat(response.reasoningContent()).isEqualTo("brief reasoning");
            assertThat(tokenCalls).hasValue(1);
            assertThat(tokenRequestBody.get()).contains("\"username\":\"ib2b-user\"");
            assertThat(tokenRequestBody.get()).contains("\"password\":\"ib2b-pass\"");
            assertThat(trustTokenHeader.get()).isEqualTo("ib2b-token-1");
            assertThat(correlationHeader.get()).isNotBlank();
            assertThat(authorizationHeader.get()).isNull();

            Map<String, Object> llmBody = mapper.readValue(
                    llmRequestBody.get(), new TypeReference<>() {});
            assertThat(llmBody)
                    .containsEntry("model", "Qwen3-32B-AWQ")
                    .containsEntry("user", "UC0006040")
                    .containsEntry("max_completion_tokens", 150)
                    .containsEntry("stream", false);
        } finally {
            server.stop(0);
        }
    }

    private static SplunkyProperties properties(String baseUrl) {
        RemoteProperties remote = new RemoteProperties(
                null,
                null,
                "Qwen3-32B-AWQ",
                2048,
                new Ib2bProperties(baseUrl + "/ib2b", "ib2b-user", "ib2b-pass", 600),
                List.of(new RemoteModelProperties(
                        "Qwen3-32B-AWQ",
                        baseUrl + "/chat",
                        "IB2B",
                        null,
                        "UC0006040",
                        150
                ))
        );
        return new SplunkyProperties(
                new SplunkyProperties.PersistenceProperties(false),
                new SplunkyProperties.SessionProperties(30, false),
                new LlmProperties("REMOTE_API", null, null, remote),
                Map.of()
        );
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
