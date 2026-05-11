package com.wpb.spky.llm;

import com.wpb.spky.config.SplunkyProperties;
import com.wpb.spky.config.SplunkyProperties.UseCaseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Selects the LLM provider for a given call site.
 *
 * <p>Routing precedence:
 * <ol>
 *   <li>Per-use-case override at {@code splunky.use-cases.<key>.provider}, if
 *       configured and that provider is available.</li>
 *   <li>Global {@code splunky.llm.primary-provider}, if available.</li>
 *   <li>Global {@code splunky.llm.fallback-provider}, if available.</li>
 *   <li>Empty (callers must handle the missing-provider case gracefully).</li>
 * </ol>
 *
 * <p>The selection also carries an optional {@code modelOverride} so a use case
 * can pin a specific model name (e.g. a cheap local model for title
 * summarization) without changing the provider's global default.
 */
@Component
public class LlmRouter {

    private static final Logger log = LoggerFactory.getLogger(LlmRouter.class);

    private final Map<LlmProviderType, LlmProvider> providers = new EnumMap<>(LlmProviderType.class);
    private final LlmProviderType primary;
    private final LlmProviderType fallback;
    private final Map<String, UseCaseProperties> useCases;

    public LlmRouter(List<LlmProvider> providerBeans, SplunkyProperties properties) {
        for (LlmProvider provider : providerBeans) {
            providers.put(provider.providerType(), provider);
        }
        SplunkyProperties.LlmProperties llm = properties.llmOrDefaults();
        this.primary = LlmProviderType.parse(llm.primaryProvider(), LlmProviderType.COPILOT_PERSONAL);
        this.fallback = LlmProviderType.parse(llm.fallbackProvider(), LlmProviderType.REMOTE_API);
        this.useCases = normalize(properties.useCasesOrEmpty());
    }

    // ---- legacy entry points (unchanged behavior) ----------------------------

    public LlmProvider current() {
        Optional<LlmProvider> available = currentIfAvailable();
        if (available.isPresent()) return available.get();
        log.warn("No LLM provider is available; returning primary {} so calls fail with a configuration error.", primary);
        LlmProvider provider = providers.get(primary);
        if (provider != null) return provider;
        return providers.values().stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No LLM providers are registered."));
    }

    public Optional<LlmProvider> currentIfAvailable() {
        return select(null).map(LlmSelection::provider);
    }

    /**
     * Return a specific provider directly, bypassing use-case model overrides.
     * Useful for hard-wired fallback paths that target one provider explicitly.
     */
    public Optional<LlmProvider> providerIfAvailable(LlmProviderType providerType) {
        if (providerType == null) return Optional.empty();
        LlmProvider provider = providers.get(providerType);
        return provider != null && provider.isAvailable()
                ? Optional.of(provider)
                : Optional.empty();
    }

    // ---- per-use-case selection ---------------------------------------------

    /**
     * Resolve the provider + model override for a use case. Returns empty when
     * no provider in the chain (override → primary → fallback) is available.
     * A {@code null} use case skips the per-use-case lookup and just runs the
     * global primary/fallback chain.
     */
    public Optional<LlmSelection> select(LlmUseCase useCase) {
        UseCaseProperties override = useCase == null ? null : useCases.get(useCase.key());
        String modelOverride = override == null ? null : trimToNull(override.model());

        LlmProviderType overrideType = override == null ? null : parseOrNull(override.provider());
        if (overrideType != null) {
            LlmProvider direct = providers.get(overrideType);
            if (direct != null && direct.isAvailable()) {
                return Optional.of(new LlmSelection(direct, modelOverride));
            }
            log.warn("Use-case {} requested provider {} but it is unavailable; falling back to global routing.",
                    useCase, overrideType);
        }

        LlmProvider p = providers.get(primary);
        if (p != null && p.isAvailable()) return Optional.of(new LlmSelection(p, modelOverride));
        LlmProvider f = providers.get(fallback);
        if (f != null && f.isAvailable()) {
            log.warn("Primary LLM provider {} unavailable, using fallback {}", primary, fallback);
            return Optional.of(new LlmSelection(f, modelOverride));
        }
        return Optional.empty();
    }

    // ---- helpers -------------------------------------------------------------

    private static LlmProviderType parseOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LlmProviderType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Map<String, UseCaseProperties> normalize(Map<String, UseCaseProperties> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, UseCaseProperties> normalized = new HashMap<>();
        for (Map.Entry<String, UseCaseProperties> e : raw.entrySet()) {
            if (e.getKey() == null) continue;
            normalized.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue());
        }
        return Map.copyOf(normalized);
    }
}
