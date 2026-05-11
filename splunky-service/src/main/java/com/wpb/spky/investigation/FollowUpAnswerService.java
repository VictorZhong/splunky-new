package com.wpb.spky.investigation;

import com.wpb.spky.investigation.InvestigationDtos.DiagnosisSummary;
import com.wpb.spky.investigation.InvestigationDtos.Investigation;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationResult;
import com.wpb.spky.llm.LlmCompletionRequest;
import com.wpb.spky.llm.LlmCompletionRequest.Message;
import com.wpb.spky.llm.LlmCompletionRequest.Role;
import com.wpb.spky.llm.LlmRouter;
import com.wpb.spky.llm.LlmUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Compose the assistant reply shown in the Ask drawer. Used for both the
 * cache-hit case ({@code ANSWER_FROM_CURRENT_RESULT} / {@code REFINE_ANALYSIS})
 * and the post-requery case (after {@code RERUN_QUERY} has refreshed the
 * active result).
 *
 * <p>If the LLM is unavailable, falls back to a simple deterministic answer
 * built from the current diagnosis summary.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FollowUpAnswerService {

    private final LlmRouter llmRouter;

    public String answer(String prompt, Investigation investigation, boolean wasRequeried) {
        if (investigation == null) {
            return "I don't have an active investigation to draw evidence from. Try starting a new one.";
        }

        return llmRouter.select(LlmUseCase.FOLLOWUP_ANSWER)
                .map(selection -> {
                    try {
                        return selection.complete(new LlmCompletionRequest(
                                List.of(
                                        new Message(Role.SYSTEM, systemPrompt(wasRequeried)),
                                        new Message(Role.USER, userPrompt(prompt, investigation, wasRequeried))
                                ),
                                900,
                                0.2
                        )).content();
                    } catch (Exception ex) {
                        log.warn("Follow-up answer generation failed: {} ; using fallback.", ex.getMessage());
                        return fallback(prompt, investigation, wasRequeried);
                    }
                })
                .orElseGet(() -> fallback(prompt, investigation, wasRequeried));
    }

    private String systemPrompt(boolean wasRequeried) {
        return """
            You are Splunky, an AI log-investigation assistant. Speak in first person ("I"),
            sentence case, no marketing tone. Answer the user's follow-up question using
            ONLY the evidence captured in the current investigation summary. Be concise —
            two or three short paragraphs at most.

            Distinguish direct evidence from inference. If the evidence does not support an
            answer, say so plainly and suggest what the user could try next.
            %s
            """.formatted(wasRequeried
                ? "The active result was just refreshed by re-querying Splunk. Begin your reply with one sentence noting what the new query found."
                : "The active result is unchanged; do NOT claim a re-query happened.");
    }

    private String userPrompt(String prompt, Investigation investigation, boolean wasRequeried) {
        InvestigationResult result = investigation.activeResult();
        DiagnosisSummary summary = result == null ? null : result.summary();
        StringBuilder buf = new StringBuilder();
        buf.append("USER_FOLLOW_UP:\n").append(prompt).append("\n\n");
        buf.append("INVESTIGATION_CONTEXT:\n");
        buf.append("- run_id: ").append(investigation.activeRunId()).append('\n');
        buf.append("- requeried: ").append(wasRequeried).append('\n');
        if (summary != null) {
            buf.append("- summary_status: ").append(summary.status()).append('\n');
            buf.append("- failure_point: ").append(summary.failurePoint()).append('\n');
            buf.append("- root_cause_hypothesis: ").append(summary.rootCauseHypothesis()).append('\n');
            buf.append("- confidence: ").append(summary.confidence()).append('\n');
            buf.append("- logs_found: ").append(summary.logsFound()).append('\n');
            if (summary.recommendedActions() != null && !summary.recommendedActions().isEmpty()) {
                buf.append("- recommended_actions:\n");
                summary.recommendedActions().forEach(a -> buf.append("    * ").append(a).append('\n'));
            }
        } else {
            buf.append("- summary: (none)\n");
        }
        return buf.toString();
    }

    private static String fallback(String prompt, Investigation investigation, boolean wasRequeried) {
        InvestigationResult result = investigation.activeResult();
        DiagnosisSummary summary = result == null ? null : result.summary();
        if (summary == null) {
            return wasRequeried
                    ? "I re-ran the Splunk query but couldn't build a richer summary. Try narrowing the time range or adding more specific terms."
                    : "I don't have a summary to draw from yet — try sending an investigation input first.";
        }
        StringBuilder buf = new StringBuilder();
        if (wasRequeried) {
            buf.append("I re-ran the Splunk query and refreshed the active result. ");
        }
        buf.append(summary.rootCauseHypothesis() == null
                ? "No root cause hypothesis is available."
                : summary.rootCauseHypothesis());
        if (summary.recommendedActions() != null && !summary.recommendedActions().isEmpty()) {
            buf.append("\n\nNext steps:");
            summary.recommendedActions().forEach(a -> buf.append("\n - ").append(a));
        }
        if (prompt != null && !prompt.isBlank()) {
            buf.append("\n\n(Replying without LLM context; configure an LLM provider for richer answers.)");
        }
        return buf.toString();
    }
}
