package com.wpb.spky.llm;

/**
 * Result of {@link LlmRouter#select(LlmUseCase)}: the provider to call plus an
 * optional model override the caller should propagate into
 * {@link LlmCompletionRequest#withModel(String)}. {@code modelOverride == null}
 * means "use the provider's configured default model".
 */
public record LlmSelection(LlmProvider provider, String modelOverride) {

    public LlmCompletionResponse complete(LlmCompletionRequest request) {
        LlmCompletionRequest effective = modelOverride == null || modelOverride.isBlank()
                ? request
                : request.withModel(modelOverride);
        return provider.complete(effective);
    }
}
