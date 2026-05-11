package com.wpb.spky.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Map;

@ConfigurationProperties(prefix = "splunky")
public record SplunkyProperties(
        PersistenceProperties persistence,
        SessionProperties session,
        LlmProperties llm,
        Map<String, UseCaseProperties> useCases
) {
    public boolean persistenceEnabled() {
        return persistence == null || persistence.enabled() == null || persistence.enabled();
    }

    public int sessionTtlMinutes() {
        return session == null || session.ttlMinutes() == null ? 30 : session.ttlMinutes();
    }

    public boolean acceptFrontendGeneratedSessions() {
        return session != null
                && session.acceptFrontendGeneratedSessions() != null
                && session.acceptFrontendGeneratedSessions();
    }

    public LlmProperties llmOrDefaults() {
        return llm == null ? new LlmProperties(null, null, null, null) : llm;
    }

    public Map<String, UseCaseProperties> useCasesOrEmpty() {
        return useCases == null ? Map.of() : useCases;
    }

    public record SessionProperties(
            Integer ttlMinutes,
            Boolean acceptFrontendGeneratedSessions
    ) {}

    public record PersistenceProperties(
            Boolean enabled
    ) {}

    /**
     * Per-use-case provider/model override. Keyed in YAML by lower-case use-case
     * key (e.g. {@code splunky.use-cases.diagnosis.provider}). Either field may
     * be null; null means "fall back to the global router default".
     */
    public record UseCaseProperties(
            String provider,
            String model
    ) {}

    public record LlmProperties(
            String primaryProvider,
            String fallbackProvider,
            CopilotProperties copilot,
            RemoteProperties remote
    ) {
        public CopilotProperties copilotOrDefaults() {
            return copilot == null ? new CopilotProperties(null, null, null, null, null, null, null, null) : copilot;
        }

        public RemoteProperties remoteOrDefaults() {
            return remote == null ? new RemoteProperties(null, null, null, null, null, null) : remote;
        }
    }

    public record CopilotProperties(
            String bootstrapApiKey,
            String bootstrapSessionToken,
            String model,
            Integer maxCompletionTokens,
            String editorVersion,
            String baseUrl,
            String tokenUrl,
            String proxyUrl
    ) {
        public String modelOrDefault() {
            return isBlank(model) ? "gpt-5.4" : model;
        }

        public int maxCompletionTokensOrDefault() {
            return maxCompletionTokens == null ? 2048 : maxCompletionTokens;
        }

        public String editorVersionOrDefault() {
            return isBlank(editorVersion) ? "1.114.0" : editorVersion;
        }
    }

    public record RemoteProperties(
            String baseUrl,
            String apiKey,
            String model,
            Integer maxCompletionTokens,
            Ib2bProperties ib2b,
            List<RemoteModelProperties> models
    ) {
        public String modelOrDefault() {
            return isBlank(model) ? "gpt-5.4" : model;
        }

        public int maxCompletionTokensOrDefault() {
            return maxCompletionTokens == null ? 2048 : maxCompletionTokens;
        }

        public int maxCompletionTokensOr(int defaultValue) {
            return maxCompletionTokens == null ? defaultValue : maxCompletionTokens;
        }
    }

    public record Ib2bProperties(
            String tokenUrl,
            String username,
            String password,
            Integer tokenTtlSeconds
    ) {
        public int tokenTtlSecondsOr(int defaultValue) {
            return tokenTtlSeconds == null || tokenTtlSeconds <= 0
                    ? defaultValue : tokenTtlSeconds;
        }
    }

    /**
     * Remote model registry entry. {@code url} is the full chat-completions
     * endpoint. {@code auth} accepts {@code BEARER} or {@code IB2B}.
     */
    public record RemoteModelProperties(
            String name,
            String url,
            String auth,
            String apiKey,
            String user,
            Integer maxCompletionTokens
    ) {
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
