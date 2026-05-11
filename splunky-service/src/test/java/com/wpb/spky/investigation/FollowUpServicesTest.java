package com.wpb.spky.investigation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wpb.spky.config.SplunkyProperties;
import com.wpb.spky.config.SplunkyProperties.LlmProperties;
import com.wpb.spky.investigation.FollowUpClassifierService.FollowUpAction;
import com.wpb.spky.investigation.InvestigationDtos.ChatMessage;
import com.wpb.spky.investigation.InvestigationDtos.DiagnosisSummary;
import com.wpb.spky.investigation.InvestigationDtos.Investigation;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationContext;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationInput;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationResult;
import com.wpb.spky.investigation.InvestigationDtos.SequenceViewModel;
import com.wpb.spky.investigation.InvestigationDtos.ServiceGraph;
import com.wpb.spky.investigation.InvestigationDtos.TimeRange;
import com.wpb.spky.investigation.InvestigationDtos.TimezoneOption;
import com.wpb.spky.llm.LlmCompletionRequest;
import com.wpb.spky.llm.LlmCompletionResponse;
import com.wpb.spky.llm.LlmProvider;
import com.wpb.spky.llm.LlmProviderType;
import com.wpb.spky.llm.LlmRouter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FollowUpServicesTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void classifierFallsBackToHeuristicWhenNoLlm() {
        FollowUpClassifierService classifier = new FollowUpClassifierService(
                new LlmRouter(List.of(), props()), mapper);

        assertThat(classifier.classify("Expand the time range to last 1 hour", "summary"))
                .isEqualTo(FollowUpAction.RERUN_QUERY);
        assertThat(classifier.classify("Write an incident summary for QA", "summary"))
                .isEqualTo(FollowUpAction.REFINE_ANALYSIS);
        assertThat(classifier.classify("Why is confidence high?", "summary"))
                .isEqualTo(FollowUpAction.ANSWER_FROM_CURRENT_RESULT);
        assertThat(classifier.classify("New investigation: payment failures", "summary"))
                .isEqualTo(FollowUpAction.NEW_INVESTIGATION);
    }

    @Test
    void classifierUsesLlmJsonResponseWhenProviderAvailable() {
        StubProvider provider = new StubProvider("{\"action\": \"RERUN_QUERY\"}");
        FollowUpClassifierService classifier = new FollowUpClassifierService(
                new LlmRouter(List.of(provider), props()), mapper);

        // The user prompt looks like an answer-from-cache question, but the
        // LLM stub overrides it.
        FollowUpAction action = classifier.classify("Explain the failure point.", "current summary");

        assertThat(action).isEqualTo(FollowUpAction.RERUN_QUERY);
    }

    @Test
    void classifierStripsJsonFenceFromLlmReply() {
        String fenced = "```json\n{\"action\": \"REFINE_ANALYSIS\"}\n```";
        StubProvider provider = new StubProvider(fenced);
        FollowUpClassifierService classifier = new FollowUpClassifierService(
                new LlmRouter(List.of(provider), props()), mapper);

        assertThat(classifier.classify("write a short update", "x"))
                .isEqualTo(FollowUpAction.REFINE_ANALYSIS);
    }

    @Test
    void answererFallsBackToSummaryWhenNoLlm() {
        FollowUpAnswerService answerer = new FollowUpAnswerService(
                new LlmRouter(List.of(), props()));

        Investigation inv = investigation("Database pool exhausted; latency rose to 30s.",
                List.of("Restart the affected pod", "Increase pool size"));
        String reply = answerer.answer("Was DB the cause?", inv, false);

        assertThat(reply).contains("Database pool exhausted");
        assertThat(reply).contains("Restart the affected pod");
        assertThat(reply).doesNotContain("re-ran");
    }

    @Test
    void answererPrependsRequeryNoteWhenWasRequeriedTrue() {
        FollowUpAnswerService answerer = new FollowUpAnswerService(
                new LlmRouter(List.of(), props()));

        Investigation inv = investigation("DB timeout, 12 events.", List.of());
        String reply = answerer.answer("Did it spread to other services?", inv, true);

        assertThat(reply).startsWith("I re-ran the Splunk query");
    }

    @Test
    void answererUsesLlmReplyWhenAvailable() {
        StubProvider provider = new StubProvider("Plain answer from the LLM.");
        FollowUpAnswerService answerer = new FollowUpAnswerService(
                new LlmRouter(List.of(provider), props()));

        Investigation inv = investigation("X", List.of());
        String reply = answerer.answer("Anything?", inv, false);

        assertThat(reply).isEqualTo("Plain answer from the LLM.");
    }

    // ---- helpers --------------------------------------------------------

    private static SplunkyProperties props() {
        return new SplunkyProperties(
                new SplunkyProperties.PersistenceProperties(false),
                new SplunkyProperties.SessionProperties(30, false),
                new LlmProperties("COPILOT_PERSONAL", "REMOTE_API", null, null),
                null);
    }

    private static Investigation investigation(String hypothesis, List<String> recommendations) {
        TimeRange tr = new TimeRange("Last 30 min", "now-30m", "now",
                new TimezoneOption("UTC", "+00:00"));
        DiagnosisSummary summary = new DiagnosisSummary(
                "FAILED", null, "service-a -> service-b", hypothesis,
                "high", 12, List.of("service-a"), List.of(), recommendations);
        InvestigationInput input = new InvestigationInput("test", List.of("NATURAL_LANGUAGE"),
                tr, "service-a", null);
        InvestigationResult result = new InvestigationResult("inv-1", "run-1", 1,
                new InvestigationContext(tr, null, "service-a", "now"),
                summary, List.of(), new ServiceGraph(List.of(), List.of()),
                new SequenceViewModel(List.of(), List.of()),
                List.of(), List.of(), List.of(), List.of());
        ChatMessage initial = new ChatMessage("msg-1", "USER", "test", "now", null, "run-1");
        return new Investigation("inv-1", "run-1", "now", "now", input, List.of(), result,
                new java.util.ArrayList<>(List.of(initial)));
    }

    private static final class StubProvider implements LlmProvider {
        private final String reply;
        StubProvider(String reply) { this.reply = reply; }
        @Override public LlmProviderType providerType() { return LlmProviderType.COPILOT_PERSONAL; }
        @Override public boolean isAvailable() { return true; }
        @Override public LlmCompletionResponse complete(LlmCompletionRequest req) {
            return new LlmCompletionResponse(LlmProviderType.COPILOT_PERSONAL, "stub", reply, List.of());
        }
    }
}
