package com.wpb.spky.persistence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wpb.spky.investigation.InvestigationDtos.ChatMessage;
import com.wpb.spky.investigation.InvestigationDtos.DiagnosisSummary;
import com.wpb.spky.investigation.InvestigationDtos.HeatmapBucketLabel;
import com.wpb.spky.investigation.InvestigationDtos.Investigation;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationContext;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationInput;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationResult;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationRunSummary;
import com.wpb.spky.investigation.InvestigationDtos.RawLogEntry;
import com.wpb.spky.investigation.InvestigationDtos.SequenceViewModel;
import com.wpb.spky.investigation.InvestigationDtos.ServiceGraph;
import com.wpb.spky.investigation.InvestigationDtos.ServiceHeatmapView;
import com.wpb.spky.investigation.InvestigationDtos.SplQueryRecord;
import com.wpb.spky.investigation.InvestigationDtos.TimelineEvent;
import com.wpb.spky.investigation.InvestigationDtos.TimeRange;
import com.wpb.spky.investigation.InvestigationDtos.TimezoneOption;
import com.wpb.spky.persistence.jpa.SpkyChatMessageEntity;
import com.wpb.spky.persistence.jpa.SpkyChatMessageJpaRepository;
import com.wpb.spky.persistence.jpa.SpkyInvestigationEntity;
import com.wpb.spky.persistence.jpa.SpkyInvestigationJpaRepository;
import com.wpb.spky.persistence.jpa.SpkyInvestigationRunEntity;
import com.wpb.spky.persistence.jpa.SpkyInvestigationRunJpaRepository;
import com.wpb.spky.session.UserSession;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JpaInvestigationPersistenceStoreTest {

    /**
     * The single most important invariant of the persistence layer: raw
     * Splunk rows must NEVER appear in the JSON we serialize. This test
     * exercises {@code stripRawLogs(...)} directly — a regression here would
     * silently start writing log content into the database.
     */
    @Test
    void stripRawLogsExcludesRawLogsFromSerializedPayload() throws Exception {
        InvestigationResult result = exampleResult(true);
        Map<String, Object> stripped = JpaInvestigationPersistenceStore.stripRawLogs(result);

        assertThat(stripped).doesNotContainKey("rawLogs");

        // Defense in depth: serialize the stripped map and grep the JSON.
        ObjectMapper mapper = new ObjectMapper();
        String json = mapper.writeValueAsString(stripped);
        assertThat(json)
                .doesNotContain("This is a sensitive raw log line")
                .contains("\"timeline\"")
                .contains("\"heatmap\"")
                .contains("\"summary\"");
    }

    @Test
    void stripRawLogsToleratesNullAndPreservesDerivedFields() {
        Map<String, Object> empty = JpaInvestigationPersistenceStore.stripRawLogs(null);
        assertThat(empty).isEmpty();

        Map<String, Object> stripped = JpaInvestigationPersistenceStore.stripRawLogs(exampleResult(false));
        assertThat(stripped)
                .containsKeys("timeline", "heatmap", "summary", "queries")
                .doesNotContainKey("rawLogs");
    }

    @Test
    void parseUuidStripsInvestigationServicePrefix() {
        UUID raw = UUID.fromString("00000000-0000-4000-8000-000000000123");
        UUID parsed = JpaInvestigationPersistenceStore.parseUuid("inv-" + raw);
        assertThat(parsed).isEqualTo(raw);

        UUID parsedRun = JpaInvestigationPersistenceStore.parseUuid("run-" + raw);
        assertThat(parsedRun).isEqualTo(raw);
    }

    @Test
    void parseUuidFallsBackToDerivedUuidForUnusualInputs() {
        UUID a = JpaInvestigationPersistenceStore.parseUuid("not-a-uuid-at-all");
        UUID b = JpaInvestigationPersistenceStore.parseUuid("not-a-uuid-at-all");
        assertThat(a).isNotNull().isEqualTo(b); // deterministic, idempotent
    }

    @Test
    void recordInitialRunFlushesInvestigationBeforeBackfillingActiveRun() {
        UUID investigationId = UUID.fromString("00000000-0000-4000-8000-000000000111");
        UUID runId = UUID.fromString("00000000-0000-4000-8000-000000000222");
        SpkyInvestigationJpaRepository investigations = mock(SpkyInvestigationJpaRepository.class);
        SpkyInvestigationRunJpaRepository runs = mock(SpkyInvestigationRunJpaRepository.class);
        SpkyChatMessageJpaRepository chatMessages = mock(SpkyChatMessageJpaRepository.class);
        AtomicBoolean parentFlushedWithoutActiveRun = new AtomicBoolean(false);
        AtomicBoolean runFlushed = new AtomicBoolean(false);

        when(investigations.findById(investigationId)).thenReturn(Optional.empty());
        when(runs.findById(runId)).thenReturn(Optional.empty());
        when(investigations.saveAndFlush(any(SpkyInvestigationEntity.class))).thenAnswer(invocation -> {
            SpkyInvestigationEntity entity = invocation.getArgument(0);
            assertThat(entity.getActiveRunId()).isNull();
            assertThat(entity.getCreatedAt()).isNotNull();
            assertThat(entity.getUpdatedAt()).isNotNull();
            parentFlushedWithoutActiveRun.set(true);
            return entity;
        });
        when(runs.saveAndFlush(any(SpkyInvestigationRunEntity.class))).thenAnswer(invocation -> {
            SpkyInvestigationRunEntity entity = invocation.getArgument(0);
            assertThat(entity.getCreatedAt()).isNotNull();
            assertThat(entity.getCompletedAt()).isNotNull();
            assertThat(parentFlushedWithoutActiveRun.get()).isTrue();
            runFlushed.set(true);
            return entity;
        });
        when(investigations.save(any(SpkyInvestigationEntity.class))).thenAnswer(invocation -> {
            assertThat(runFlushed.get()).isTrue();
            SpkyInvestigationEntity entity = invocation.getArgument(0);
            assertThat(entity.getActiveRunId()).isEqualTo(runId);
            return entity;
        });
        when(chatMessages.save(any(SpkyChatMessageEntity.class))).thenAnswer(invocation -> {
            SpkyChatMessageEntity entity = invocation.getArgument(0);
            assertThat(entity.getCreatedAt()).isNotNull();
            return entity;
        });

        JpaInvestigationPersistenceStore store = new JpaInvestigationPersistenceStore(
                investigations, runs, chatMessages, new ObjectMapper());
        store.recordInitialRun(session(), exampleInvestigation(investigationId, runId), List.of(
                new ChatMessage("msg-00000000-0000-4000-8000-000000000333",
                        "USER", "hello", "2026-05-09T14:32:00Z", null, "run-" + runId),
                new ChatMessage("msg-00000000-0000-4000-8000-000000000334",
                        "ASSISTANT", "answer", null, null, "run-" + runId)
        ));
    }

    @Test
    void recordRerunAssignsTimestampsBeforeSavingRows() {
        UUID investigationId = UUID.fromString("00000000-0000-4000-8000-000000000711");
        UUID runId = UUID.fromString("00000000-0000-4000-8000-000000000722");
        SpkyInvestigationEntity inv = new SpkyInvestigationEntity();
        inv.setInvestigationId(investigationId);
        inv.setCreatedAt(Instant.parse("2026-05-09T14:30:00Z"));

        SpkyInvestigationJpaRepository investigations = mock(SpkyInvestigationJpaRepository.class);
        SpkyInvestigationRunJpaRepository runs = mock(SpkyInvestigationRunJpaRepository.class);
        SpkyChatMessageJpaRepository chatMessages = mock(SpkyChatMessageJpaRepository.class);

        when(investigations.findById(investigationId)).thenReturn(Optional.of(inv));
        when(runs.findById(runId)).thenReturn(Optional.empty());
        when(runs.save(any(SpkyInvestigationRunEntity.class))).thenAnswer(invocation -> {
            SpkyInvestigationRunEntity entity = invocation.getArgument(0);
            assertThat(entity.getCreatedAt()).isNotNull();
            assertThat(entity.getCompletedAt()).isNotNull();
            return entity;
        });
        when(investigations.save(any(SpkyInvestigationEntity.class))).thenAnswer(invocation -> {
            SpkyInvestigationEntity entity = invocation.getArgument(0);
            assertThat(entity.getUpdatedAt()).isNotNull();
            assertThat(entity.getActiveRunId()).isEqualTo(runId);
            return entity;
        });
        when(chatMessages.save(any(SpkyChatMessageEntity.class))).thenAnswer(invocation -> {
            SpkyChatMessageEntity entity = invocation.getArgument(0);
            assertThat(entity.getCreatedAt()).isNotNull();
            return entity;
        });

        JpaInvestigationPersistenceStore store = new JpaInvestigationPersistenceStore(
                investigations, runs, chatMessages, new ObjectMapper());
        store.recordRerun(session(), investigationWithRunHistory(investigationId, runId), List.of(
                new ChatMessage("msg-00000000-0000-4000-8000-000000000733",
                        "USER", "rerun it", null, "RERUN_QUERY", "run-" + runId)
        ));
    }

    @Test
    void recordCachedFollowUpAssignsMessageTimestampBeforeSaving() {
        UUID investigationId = UUID.fromString("00000000-0000-4000-8000-000000000811");
        SpkyInvestigationEntity inv = new SpkyInvestigationEntity();
        inv.setInvestigationId(investigationId);

        SpkyInvestigationJpaRepository investigations = mock(SpkyInvestigationJpaRepository.class);
        SpkyInvestigationRunJpaRepository runs = mock(SpkyInvestigationRunJpaRepository.class);
        SpkyChatMessageJpaRepository chatMessages = mock(SpkyChatMessageJpaRepository.class);

        when(investigations.findById(investigationId)).thenReturn(Optional.of(inv));
        when(chatMessages.save(any(SpkyChatMessageEntity.class))).thenAnswer(invocation -> {
            SpkyChatMessageEntity entity = invocation.getArgument(0);
            assertThat(entity.getCreatedAt()).isNotNull();
            return entity;
        });
        when(investigations.save(any(SpkyInvestigationEntity.class))).thenAnswer(invocation -> {
            SpkyInvestigationEntity entity = invocation.getArgument(0);
            assertThat(entity.getUpdatedAt()).isNotNull();
            return entity;
        });

        JpaInvestigationPersistenceStore store = new JpaInvestigationPersistenceStore(
                investigations, runs, chatMessages, new ObjectMapper());
        store.recordCachedFollowUp(session(), "inv-" + investigationId, List.of(
                new ChatMessage("msg-00000000-0000-4000-8000-000000000833",
                        "ASSISTANT", "cached answer", null, "ANSWER_FROM_CURRENT_RESULT", null)
        ));
    }

    @Test
    void loadInvestigationRehydratesDerivedPayloadWithoutRawLogs() throws Exception {
        UUID investigationId = UUID.fromString("00000000-0000-4000-8000-000000000444");
        UUID runId = UUID.fromString("00000000-0000-4000-8000-000000000555");
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> payload = JpaInvestigationPersistenceStore.stripRawLogs(exampleResult(true));
        payload.put("runId", "run-" + runId);
        payload.put("runNumber", 1);

        SpkyInvestigationEntity inv = new SpkyInvestigationEntity();
        inv.setInvestigationId(investigationId);
        inv.setInitialInputText("correlation id abc-123");
        inv.setInitialInputType("CORRELATION_ID");
        inv.setEnvironment("DEV");
        inv.setTitle("correlation id abc-123");
        inv.setActiveRunId(runId);
        inv.setCreatedAt(Instant.parse("2026-05-09T14:32:00Z"));
        inv.setUpdatedAt(Instant.parse("2026-05-09T14:33:00Z"));

        SpkyInvestigationRunEntity run = new SpkyInvestigationRunEntity();
        run.setRunId(runId);
        run.setInvestigationId(investigationId);
        run.setRunNo(1);
        run.setTriggerType("INITIAL");
        run.setUserPrompt("correlation id abc-123");
        run.setStatus("COMPLETED");
        run.setFinalStatus("FAILED");
        run.setHypothesis("DB pool saturation");
        run.setConfidence("HIGH");
        run.setResultPayloadJson(mapper.writeValueAsString(payload));
        run.setSummaryJson("{}");
        run.setCreatedAt(Instant.parse("2026-05-09T14:32:00Z"));

        SpkyChatMessageEntity msg = new SpkyChatMessageEntity();
        msg.setMessageId(UUID.fromString("00000000-0000-4000-8000-000000000666"));
        msg.setInvestigationId(investigationId);
        msg.setRunId(runId);
        msg.setRole("USER");
        msg.setContent("correlation id abc-123");
        msg.setMessageType("TEXT");
        msg.setCreatedAt(Instant.parse("2026-05-09T14:32:01Z"));

        SpkyInvestigationJpaRepository investigations = mock(SpkyInvestigationJpaRepository.class);
        SpkyInvestigationRunJpaRepository runs = mock(SpkyInvestigationRunJpaRepository.class);
        SpkyChatMessageJpaRepository chatMessages = mock(SpkyChatMessageJpaRepository.class);
        when(investigations.findById(investigationId)).thenReturn(Optional.of(inv));
        when(runs.findByInvestigationIdOrderByRunNoAsc(investigationId)).thenReturn(List.of(run));
        when(chatMessages.findByInvestigationIdOrderByCreatedAtAsc(investigationId)).thenReturn(List.of(msg));

        JpaInvestigationPersistenceStore store = new JpaInvestigationPersistenceStore(
                investigations, runs, chatMessages, mapper);
        Optional<Investigation> loaded = store.loadInvestigation("inv-" + investigationId);

        assertThat(loaded).isPresent();
        Investigation snapshot = loaded.get();
        assertThat(snapshot.id()).isEqualTo("inv-" + investigationId);
        assertThat(snapshot.activeRunId()).isEqualTo("run-" + runId);
        assertThat(snapshot.activeResult().rawLogs()).isEmpty();
        assertThat(snapshot.activeResult().timeline()).hasSize(1);
        assertThat(snapshot.activeResult().heatmap()).isNotNull();
        assertThat(snapshot.conversation()).hasSize(1);
    }

    // ---- helpers ---------------------------------------------------------

    private static UserSession session() {
        Instant now = Instant.parse("2026-05-09T14:32:00Z");
        return new UserSession(UUID.fromString("00000000-0000-4000-8000-000000000010"),
                UUID.fromString("00000000-0000-4000-8000-000000000011"),
                "zhong.zc", "secret", "DEV", UserSession.SessionStatus.ACTIVE,
                now, now.plusSeconds(1800), now);
    }

    private static Investigation exampleInvestigation(UUID investigationId, UUID runId) {
        TimeRange tr = new TimeRange("Last 30 min", "now-30m", "now",
                new TimezoneOption("UTC", "+00:00"));
        InvestigationInput input = new InvestigationInput(
                "correlation id abc-123", List.of("CORRELATION_ID"), tr,
                "payment-sapi", "abc-123");
        String createdAt = "2026-05-09T14:32:00Z";
        return new Investigation("inv-" + investigationId, "run-" + runId,
                createdAt, createdAt, input,
                List.of(new InvestigationRunSummary("run-" + runId, 1,
                        "Initial investigation", input.rawText(),
                        "ANSWER_FROM_CURRENT_RESULT", "summary", createdAt)),
                exampleResult(false),
                List.of());
    }

    private static Investigation investigationWithRunHistory(UUID investigationId, UUID runId) {
        Investigation original = exampleInvestigation(investigationId, runId);
        return new Investigation(original.id(), original.activeRunId(), original.createdAt(), original.updatedAt(),
                original.input(),
                List.of(
                        new InvestigationRunSummary("run-existing", 1, "Initial investigation",
                                original.input().rawText(), "ANSWER_FROM_CURRENT_RESULT", "summary",
                                original.createdAt()),
                        new InvestigationRunSummary("run-" + runId, 2, "Refined investigation",
                                original.input().rawText(), "RERUN_QUERY", "summary", original.updatedAt())
                ),
                original.activeResult(),
                original.conversation()
        );
    }

    private static InvestigationResult exampleResult(boolean withRawLogs) {
        TimeRange tr = new TimeRange("Last 30 min", "now-30m", "now",
                new TimezoneOption("UTC", "+00:00"));
        DiagnosisSummary summary = new DiagnosisSummary("FAILED", null, "service-a -> service-b",
                "DB pool saturation", "high", 12, List.of("service-a"), List.of(),
                List.of("Restart the affected pod"));
        TimelineEvent event = new TimelineEvent("evt-1", "2026-05-09T14:32:01.000Z",
                "service-a", "EXCEPTION", "ERROR", null,
                "NPE in handler", List.of("log-001"), null);
        ServiceHeatmapView heatmap = new ServiceHeatmapView(List.of(), List.of(
                new HeatmapBucketLabel(0, "2026-05-09T14:32:00Z", "2026-05-09T14:33:00Z")
        ), null, null);
        SplQueryRecord query = new SplQueryRecord("spl-1", "TPL", "Heuristic", "index=*",
                tr, 12, 100, "SUCCESS", "https://splunk.example/job/x");
        List<RawLogEntry> raw = withRawLogs ? List.of(new RawLogEntry(
                "log-1", "2026-05-09T14:32:01.000Z", "ERROR", "service-a",
                "EXCEPTION", "This is a sensitive raw log line containing PII",
                Map.of("request_id", "abc-123"), "https://splunk.example")) : List.of();

        return new InvestigationResult("inv-1", "run-1", 1,
                new InvestigationContext(tr, null, "service-a", "now"),
                summary, List.of(event),
                new ServiceGraph(List.of(), List.of()),
                new SequenceViewModel(List.of(), List.of()),
                List.of(),
                heatmap,
                raw,
                List.of(query),
                List.of());
    }
}
