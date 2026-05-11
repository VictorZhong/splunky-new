package com.wpb.spky.llm;

/**
 * Configurable LLM call sites. Each enum value can be overridden in
 * {@code splunky.use-cases.<key>.{provider,model}} to point at a different
 * provider/model than the global router default — e.g. cheap local model for
 * intent classification or title summarization, full Copilot for the main
 * diagnosis prompt.
 *
 * <p>Routing precedence in {@link LlmRouter#select(LlmUseCase)}:
 * <ol>
 *   <li>per-use-case override at {@code splunky.use-cases.<key>.provider},
 *       if configured and that provider is available;</li>
 *   <li>global {@code splunky.llm.primary-provider}, if available;</li>
 *   <li>global {@code splunky.llm.fallback-provider}, if available;</li>
 *   <li>{@link java.util.Optional#empty()} (callers must handle gracefully).</li>
 * </ol>
 */
public enum LlmUseCase {
    /** First-pass intent + entity extraction from raw user input. */
    INTENT("intent"),
    /** Splunk query template selection / SPL parameter planning. */
    PLANNING("planning"),
    /** Main evidence-based diagnosis used for the AI summary card. */
    DIAGNOSIS("diagnosis"),
    /** Decide whether a follow-up answers from cache or triggers a re-query. */
    FOLLOWUP_CLASSIFY("followup-classify"),
    /** Compose the assistant reply in the Ask drawer (cache or post-requery). */
    FOLLOWUP_ANSWER("followup-answer"),
    /** Best-effort short title for run / investigation summaries. */
    TITLE("title");

    private final String key;

    LlmUseCase(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
