package com.wpb.spky.llm;

import com.wpb.spky.config.SplunkyProperties;
import com.wpb.spky.config.SplunkyProperties.LlmProperties;
import com.wpb.spky.config.SplunkyProperties.UseCaseProperties;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class LlmRouterUseCaseTest {

    /** Available stub provider that returns a recognizable completion. */
    static final class StubProvider implements LlmProvider {
        private final LlmProviderType type;
        private final boolean available;
        StubProvider(LlmProviderType type, boolean available) {
            this.type = type;
            this.available = available;
        }
        @Override public LlmProviderType providerType() { return type; }
        @Override public boolean isAvailable() { return available; }
        @Override public LlmCompletionResponse complete(LlmCompletionRequest req) {
            return new LlmCompletionResponse(type, req.model(), "ok", List.of());
        }
    }

    private SplunkyProperties properties(String primary, String fallback,
                                         Map<String, UseCaseProperties> useCases) {
        return new SplunkyProperties(
                new SplunkyProperties.PersistenceProperties(false),
                new SplunkyProperties.SessionProperties(30, false),
                new LlmProperties(primary, fallback, null, null),
                useCases
        );
    }

    @Test
    void selectFallsBackToPrimaryWhenNoUseCaseOverride() {
        var copilot = new StubProvider(LlmProviderType.COPILOT_PERSONAL, true);
        var remote = new StubProvider(LlmProviderType.REMOTE_API, true);
        var router = new LlmRouter(List.of(copilot, remote),
                properties("COPILOT_PERSONAL", "REMOTE_API", Map.of()));

        Optional<LlmSelection> selection = router.select(LlmUseCase.DIAGNOSIS);

        assertThat(selection).isPresent();
        assertThat(selection.get().provider()).isSameAs(copilot);
        assertThat(selection.get().modelOverride()).isNull();
    }

    @Test
    void selectHonorsPerUseCaseProviderAndModelOverride() {
        var copilot = new StubProvider(LlmProviderType.COPILOT_PERSONAL, true);
        var remote = new StubProvider(LlmProviderType.REMOTE_API, true);
        Map<String, UseCaseProperties> useCases = new HashMap<>();
        useCases.put("title", new UseCaseProperties("REMOTE_API", "Qwen3-32B-AWQ"));
        var router = new LlmRouter(List.of(copilot, remote),
                properties("COPILOT_PERSONAL", "REMOTE_API", useCases));

        Optional<LlmSelection> selection = router.select(LlmUseCase.TITLE);

        assertThat(selection).isPresent();
        assertThat(selection.get().provider()).isSameAs(remote);
        assertThat(selection.get().modelOverride()).isEqualTo("Qwen3-32B-AWQ");
    }

    @Test
    void selectFallsBackToGlobalChainWhenOverrideProviderUnavailable() {
        var copilot = new StubProvider(LlmProviderType.COPILOT_PERSONAL, true);
        var remote = new StubProvider(LlmProviderType.REMOTE_API, false);
        Map<String, UseCaseProperties> useCases = new HashMap<>();
        useCases.put("title", new UseCaseProperties("REMOTE_API", "tiny"));
        var router = new LlmRouter(List.of(copilot, remote),
                properties("COPILOT_PERSONAL", "REMOTE_API", useCases));

        Optional<LlmSelection> selection = router.select(LlmUseCase.TITLE);

        assertThat(selection).isPresent();
        assertThat(selection.get().provider()).isSameAs(copilot);
        // model override is preserved across the fallback so the use case still
        // pins its desired model on whichever provider it lands on.
        assertThat(selection.get().modelOverride()).isEqualTo("tiny");
    }

    @Test
    void selectionCompletePropagatesModelOverrideIntoRequest() {
        var copilot = new StubProvider(LlmProviderType.COPILOT_PERSONAL, true);
        Map<String, UseCaseProperties> useCases = new HashMap<>();
        useCases.put("planning", new UseCaseProperties("COPILOT_PERSONAL", "gpt-4o-mini"));
        var router = new LlmRouter(List.of(copilot),
                properties("COPILOT_PERSONAL", "REMOTE_API", useCases));

        LlmSelection selection = router.select(LlmUseCase.PLANNING).orElseThrow();
        LlmCompletionResponse resp = selection.complete(
                new LlmCompletionRequest(List.of(), 256, 0.0));

        // Stub echoes back request.model() — confirms the override was applied.
        assertThat(resp.model()).isEqualTo("gpt-4o-mini");
    }

    @Test
    void selectReturnsEmptyWhenNoProviderAvailable() {
        var copilot = new StubProvider(LlmProviderType.COPILOT_PERSONAL, false);
        var remote = new StubProvider(LlmProviderType.REMOTE_API, false);
        var router = new LlmRouter(List.of(copilot, remote),
                properties("COPILOT_PERSONAL", "REMOTE_API", Map.of()));

        assertThat(router.select(LlmUseCase.DIAGNOSIS)).isEmpty();
        assertThat(router.currentIfAvailable()).isEmpty();
    }
}
