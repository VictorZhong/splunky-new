package com.wpb.spky.investigation;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wpb.spky.llm.LlmCompletionRequest;
import com.wpb.spky.llm.LlmCompletionRequest.Message;
import com.wpb.spky.llm.LlmCompletionRequest.Role;
import com.wpb.spky.llm.LlmRouter;
import com.wpb.spky.llm.LlmUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Decide whether a follow-up question can be answered from the current
 * investigation evidence ({@code ANSWER_FROM_CURRENT_RESULT} /
 * {@code REFINE_ANALYSIS}) or whether it requires a fresh Splunk query
 * ({@code RERUN_QUERY}) or a brand-new investigation
 * ({@code NEW_INVESTIGATION}).
 *
 * <p>The classifier asks the LLM to return one of these enum values as JSON.
 * If the LLM is unavailable or returns garbage, it falls back to a
 * deterministic keyword classifier — historically what splunky-old shipped.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FollowUpClassifierService {

    public enum FollowUpAction {
        ANSWER_FROM_CURRENT_RESULT,
        REFINE_ANALYSIS,
        RERUN_QUERY,
        NEW_INVESTIGATION;

        static FollowUpAction parse(String raw) {
            if (raw == null) return ANSWER_FROM_CURRENT_RESULT;
            try {
                return FollowUpAction.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return ANSWER_FROM_CURRENT_RESULT;
            }
        }
    }

    private static final Set<String> RERUN_HINTS = Set.of(
            "expand", "widen", "narrow", "rerun", "re-run", "again",
            "last hour", "last 1 hour", "last 24h", "last week", "different env",
            "another env", "switch env", "more rows", "broader");
    private static final Set<String> REFINE_HINTS = Set.of(
            "summary", "incident", "write", "rewrite", "explain", "rephrase",
            "shorter", "longer", "for qa", "for the team");
    private static final Pattern NEW_INVESTIGATION = Pattern.compile(
            "\\b(new investigation|new search|start over|forget this)\\b", Pattern.CASE_INSENSITIVE);

    private final LlmRouter llmRouter;
    private final ObjectMapper mapper;

    public FollowUpAction classify(String prompt, String currentSummary) {
        if (prompt == null || prompt.isBlank()) return FollowUpAction.ANSWER_FROM_CURRENT_RESULT;

        return llmRouter.select(LlmUseCase.FOLLOWUP_CLASSIFY)
                .map(selection -> {
                    try {
                        String content = selection.complete(new LlmCompletionRequest(
                                List.of(
                                        new Message(Role.SYSTEM, systemPrompt()),
                                        new Message(Role.USER, userPrompt(prompt, currentSummary))
                                ),
                                200,
                                0.0
                        )).content();
                        ClassificationModel parsed = mapper.readValue(stripJsonFence(content), ClassificationModel.class);
                        FollowUpAction action = FollowUpAction.parse(parsed.action());
                        log.debug("Follow-up classifier selected {} (raw={})", action, parsed.action());
                        return action;
                    } catch (JsonProcessingException ex) {
                        log.warn("Follow-up classifier returned non-JSON; falling back to heuristic.");
                        return heuristic(prompt);
                    } catch (Exception ex) {
                        log.warn("Follow-up classifier failed: {} ; falling back to heuristic.", ex.getMessage());
                        return heuristic(prompt);
                    }
                })
                .orElseGet(() -> heuristic(prompt));
    }

    static FollowUpAction heuristic(String prompt) {
        String lower = prompt.toLowerCase(Locale.ROOT);
        if (NEW_INVESTIGATION.matcher(lower).find()) return FollowUpAction.NEW_INVESTIGATION;
        for (String hint : RERUN_HINTS) {
            if (lower.contains(hint)) return FollowUpAction.RERUN_QUERY;
        }
        for (String hint : REFINE_HINTS) {
            if (lower.contains(hint)) return FollowUpAction.REFINE_ANALYSIS;
        }
        return FollowUpAction.ANSWER_FROM_CURRENT_RESULT;
    }

    private String systemPrompt() {
        return """
            You are Splunky's follow-up router. Decide which action to take for the user's
            follow-up question, based on the current investigation summary they are looking
            at. Return ONLY a single JSON object with one key, `action`, whose value is one
            of:

              - ANSWER_FROM_CURRENT_RESULT  the question can be answered from the current
                evidence without re-querying Splunk.
              - REFINE_ANALYSIS             the user wants the existing answer reformatted
                or rewritten (e.g. "write an incident summary", "explain confidence").
              - RERUN_QUERY                 the user wants a fresh Splunk query — different
                time range, different scope, expand/narrow, similar errors elsewhere.
              - NEW_INVESTIGATION           the user is asking about a completely different
                problem unrelated to the current investigation.

            Do not add prose. Output strictly JSON, e.g. {"action": "RERUN_QUERY"}.
            """;
    }

    private String userPrompt(String prompt, String currentSummary) {
        return """
            CURRENT_INVESTIGATION_SUMMARY:
            %s

            FOLLOW_UP_QUESTION:
            %s
            """.formatted(currentSummary == null ? "(none)" : currentSummary, prompt);
    }

    static String stripJsonFence(String raw) {
        if (raw == null) return "{}";
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                trimmed = trimmed.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return trimmed.isEmpty() ? "{}" : trimmed;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ClassificationModel(String action) {}
}
