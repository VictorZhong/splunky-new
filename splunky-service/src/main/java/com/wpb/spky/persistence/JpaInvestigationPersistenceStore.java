package com.wpb.spky.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wpb.spky.investigation.InvestigationDtos.ChatMessage;
import com.wpb.spky.investigation.InvestigationDtos.DiagnosisSummary;
import com.wpb.spky.investigation.InvestigationDtos.DownstreamCall;
import com.wpb.spky.investigation.InvestigationDtos.Investigation;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationContext;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationInput;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationResult;
import com.wpb.spky.investigation.InvestigationDtos.InvestigationRunSummary;
import com.wpb.spky.investigation.InvestigationDtos.SequenceViewModel;
import com.wpb.spky.investigation.InvestigationDtos.ServiceGraph;
import com.wpb.spky.investigation.InvestigationDtos.ServiceHeatmapView;
import com.wpb.spky.investigation.InvestigationDtos.SplQueryRecord;
import com.wpb.spky.investigation.InvestigationDtos.SuggestedFollowUp;
import com.wpb.spky.investigation.InvestigationDtos.TimeRange;
import com.wpb.spky.investigation.InvestigationDtos.TimezoneOption;
import com.wpb.spky.investigation.InvestigationDtos.TimelineEvent;
import com.wpb.spky.persistence.jpa.SpkyChatMessageEntity;
import com.wpb.spky.persistence.jpa.SpkyChatMessageJpaRepository;
import com.wpb.spky.persistence.jpa.SpkyInvestigationEntity;
import com.wpb.spky.persistence.jpa.SpkyInvestigationJpaRepository;
import com.wpb.spky.persistence.jpa.SpkyInvestigationRunEntity;
import com.wpb.spky.persistence.jpa.SpkyInvestigationRunJpaRepository;
import com.wpb.spky.session.UserSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-backed write-through for investigations. Active when
 * {@code splunky.persistence.enabled=true} (the default).
 *
 * <p>Crucial invariant: the {@code result_payload_json} column never contains
 * raw Splunk log rows. {@link #stripRawLogs(InvestigationResult)} removes the
 * {@code rawLogs} field before serialization. Raw rows are still attached to
 * the in-memory aggregate (and returned to the FE for the active run) but
 * they leave the JVM only over HTTP, never to persistent storage.
 */
@Slf4j
@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "splunky.persistence.enabled", havingValue = "true", matchIfMissing = true)
public class JpaInvestigationPersistenceStore implements InvestigationPersistenceStore {

    private static final String INPUT_TYPE_FALLBACK = "NATURAL_LANGUAGE";

    private final SpkyInvestigationJpaRepository investigations;
    private final SpkyInvestigationRunJpaRepository runs;
    private final SpkyChatMessageJpaRepository chatMessages;
    private final ObjectMapper mapper;

    @Override
    @Transactional
    public void recordInitialRun(UserSession session, Investigation investigation,
                                 List<ChatMessage> initialMessages) {
        UUID investigationId = parseUuid(investigation.id());
        UUID runId = parseUuid(investigation.activeRunId());
        if (investigationId == null || runId == null) {
            log.debug("Skipping persistence: investigation/run id not a UUID ({}, {})",
                    investigation.id(), investigation.activeRunId());
            return;
        }
        SpkyInvestigationEntity inv = investigations.findById(investigationId)
                .orElseGet(SpkyInvestigationEntity::new);
        Instant now = Instant.now();
        inv.setInvestigationId(investigationId);
        inv.setUserId(session.userId());
        inv.setSessionId(session.sessionId());
        inv.setTitle(truncate(investigation.input().rawText(), 480));
        inv.setEnvironment(session.environment());
        inv.setInitialInputType(firstDetectedType(investigation.input()));
        inv.setInitialInputText(investigation.input().rawText());
        // `spky_investigation.active_run_id` points back to
        // `spky_investigation_run`, while each run also points to its
        // investigation. Persist the parent with a null active run first so
        // Postgres can satisfy both non-deferrable FKs.
        inv.setActiveRunId(null);
        inv.setStatus("RUNNING");
        if (inv.getCreatedAt() == null) {
            inv.setCreatedAt(now);
        }
        inv.setUpdatedAt(now);
        investigations.saveAndFlush(inv);

        runs.saveAndFlush(buildRunEntity(runId, investigationId, 1, "INITIAL", investigation));
        inv.setActiveRunId(runId);
        investigations.save(inv);
        for (ChatMessage msg : initialMessages) {
            chatMessages.save(toChatEntity(investigationId, runId, msg));
        }
    }

    @Override
    @Transactional
    public void recordRerun(UserSession session, Investigation investigation,
                            List<ChatMessage> followUpMessages) {
        UUID investigationId = parseUuid(investigation.id());
        UUID runId = parseUuid(investigation.activeRunId());
        if (investigationId == null || runId == null) return;

        SpkyInvestigationEntity inv = investigations.findById(investigationId).orElse(null);
        if (inv == null) {
            log.debug("Skipping rerun persistence: investigation row missing for {}", investigationId);
            return;
        }
        int runNumber = investigation.runs() == null ? 1 : investigation.runs().size();
        if (runNumber < 1) runNumber = 1;
        runs.save(buildRunEntity(runId, investigationId, runNumber, "FOLLOW_UP_RERUN", investigation));

        inv.setActiveRunId(runId);
        inv.setUpdatedAt(Instant.now());
        investigations.save(inv);

        for (ChatMessage msg : followUpMessages) {
            chatMessages.save(toChatEntity(investigationId, runId, msg));
        }
    }

    @Override
    @Transactional
    public void recordCachedFollowUp(UserSession session, String investigationIdRaw,
                                     List<ChatMessage> followUpMessages) {
        UUID investigationId = parseUuid(investigationIdRaw);
        if (investigationId == null) return;
        SpkyInvestigationEntity inv = investigations.findById(investigationId).orElse(null);
        if (inv == null) return;
        for (ChatMessage msg : followUpMessages) {
            UUID runId = parseUuid(msg.relatedRunId());
            chatMessages.save(toChatEntity(investigationId, runId, msg));
        }
        inv.setUpdatedAt(Instant.now());
        investigations.save(inv);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<List<ChatMessage>> loadConversation(String investigationIdRaw) {
        UUID investigationId = parseUuid(investigationIdRaw);
        if (investigationId == null) return Optional.empty();
        if (!investigations.existsById(investigationId)) return Optional.empty();
        return Optional.of(loadConversationRows(investigationId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Investigation> loadInvestigation(String investigationIdRaw) {
        UUID investigationId = parseUuid(investigationIdRaw);
        if (investigationId == null) return Optional.empty();
        Optional<SpkyInvestigationEntity> investigationRow = investigations.findById(investigationId);
        if (investigationRow.isEmpty()) return Optional.empty();

        SpkyInvestigationEntity inv = investigationRow.get();
        List<SpkyInvestigationRunEntity> runRows =
                runs.findByInvestigationIdOrderByRunNoAsc(investigationId);
        if (runRows.isEmpty()) return Optional.empty();

        SpkyInvestigationRunEntity activeRun = activeRun(inv, runRows);
        InvestigationResult activeResult = hydrateResult(investigationId, activeRun);
        InvestigationContext context = activeResult == null ? null : activeResult.context();
        InvestigationInput input = new InvestigationInput(
                inv.getInitialInputText(),
                List.of(firstNonBlank(inv.getInitialInputType(), INPUT_TYPE_FALLBACK)),
                context == null ? null : context.timeRange(),
                context == null ? null : context.apiName(),
                context == null ? null : context.correlationId()
        );

        List<InvestigationRunSummary> runSummaries = new ArrayList<>(runRows.size());
        for (SpkyInvestigationRunEntity row : runRows) {
            runSummaries.add(new InvestigationRunSummary(
                    externalId("run", row.getRunId()),
                    row.getRunNo(),
                    runTitle(row.getTriggerType()),
                    row.getUserPrompt(),
                    row.getTriggerType(),
                    row.getHypothesis(),
                    instantString(firstNonNull(row.getCreatedAt(), row.getCompletedAt()))
            ));
        }

        return Optional.of(new Investigation(
                externalId("inv", investigationId),
                externalId("run", activeRun.getRunId()),
                instantString(inv.getCreatedAt()),
                instantString(inv.getUpdatedAt()),
                input,
                List.copyOf(runSummaries),
                activeResult,
                loadConversationRows(investigationId)
        ));
    }

    private List<ChatMessage> loadConversationRows(UUID investigationId) {
        List<SpkyChatMessageEntity> rows =
                chatMessages.findByInvestigationIdOrderByCreatedAtAsc(investigationId);
        List<ChatMessage> mapped = new ArrayList<>(rows.size());
        for (SpkyChatMessageEntity row : rows) {
            mapped.add(new ChatMessage(
                    row.getMessageId().toString(),
                    row.getRole(),
                    row.getContent(),
                    row.getCreatedAt() == null ? null : row.getCreatedAt().toString(),
                    row.getAction(),
                    externalId("run", row.getRunId())
            ));
        }
        return mapped;
    }

    // ---- helpers --------------------------------------------------------

    private InvestigationResult hydrateResult(UUID investigationId, SpkyInvestigationRunEntity activeRun) {
        PersistedResultPayload payload = readPayload(activeRun.getResultPayloadJson());
        String runId = firstNonBlank(payload.runId(), externalId("run", activeRun.getRunId()));
        int runNumber = payload.runNumber() > 0 ? payload.runNumber() : activeRun.getRunNo();
        return new InvestigationResult(
                externalId("inv", investigationId),
                runId,
                runNumber,
                payload.context(),
                firstNonNull(payload.summary(), fallbackSummary(activeRun)),
                safeList(payload.timeline()),
                firstNonNull(payload.serviceGraph(), new ServiceGraph(List.of(), List.of())),
                firstNonNull(payload.sequence(), new SequenceViewModel(List.of(), List.of())),
                safeList(payload.downstreamCalls()),
                firstNonNull(payload.heatmap(), new ServiceHeatmapView(List.of(), List.of(), null, null)),
                List.of(),
                safeList(payload.queries()),
                safeList(payload.suggestedFollowUps())
        );
    }

    private PersistedResultPayload readPayload(String json) {
        if (json == null || json.isBlank()) {
            return PersistedResultPayload.empty();
        }
        try {
            return mapper.readValue(json, PersistedResultPayload.class);
        } catch (Exception ex) {
            log.warn("Failed to deserialize persisted investigation result: {}", ex.getMessage());
            return PersistedResultPayload.empty();
        }
    }

    private static SpkyInvestigationRunEntity activeRun(SpkyInvestigationEntity inv,
                                                        List<SpkyInvestigationRunEntity> runRows) {
        UUID activeRunId = inv.getActiveRunId();
        if (activeRunId != null) {
            for (SpkyInvestigationRunEntity row : runRows) {
                if (activeRunId.equals(row.getRunId())) return row;
            }
        }
        return runRows.get(runRows.size() - 1);
    }

    private static DiagnosisSummary fallbackSummary(SpkyInvestigationRunEntity row) {
        return new DiagnosisSummary(
                firstNonBlank(row.getFinalStatus(), "UNKNOWN"),
                null,
                row.getFailurePoint(),
                row.getHypothesis(),
                firstNonBlank(row.getConfidence(), "UNKNOWN"),
                0,
                List.of(),
                List.of(),
                List.of()
        );
    }

    private static String runTitle(String triggerType) {
        if ("FOLLOW_UP_RERUN".equals(triggerType)) return "Refined investigation";
        if ("MANUAL_RERUN".equals(triggerType)) return "Manual rerun";
        return "Initial investigation";
    }

    private SpkyInvestigationRunEntity buildRunEntity(UUID runId, UUID investigationId, int runNo,
                                                     String triggerType, Investigation investigation) {
        SpkyInvestigationRunEntity entity = runs.findById(runId).orElseGet(SpkyInvestigationRunEntity::new);
        entity.setRunId(runId);
        entity.setInvestigationId(investigationId);
        entity.setRunNo(runNo);
        entity.setTriggerType(triggerType);
        entity.setUserPrompt(investigation.input().rawText());
        entity.setIntent(firstDetectedType(investigation.input()));
        entity.setDetectedEntitiesJson(serialize(Map.of(
                "apiName", nullSafe(investigation.input().apiName()),
                "correlationId", nullSafe(investigation.input().correlationId()))));
        entity.setStatus("COMPLETED");
        Instant now = Instant.now();
        if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(now);
        }
        entity.setCompletedAt(now);

        InvestigationResult result = investigation.activeResult();
        if (result != null && result.summary() != null) {
            entity.setFinalStatus(constrainFinalStatus(result.summary().status()));
            entity.setFailurePoint(truncate(result.summary().failurePoint(), 480));
            entity.setHypothesis(result.summary().rootCauseHypothesis());
            entity.setConfidence(constrainConfidence(result.summary().confidence()));
            entity.setSummaryJson(serialize(result.summary()));
        } else {
            entity.setSummaryJson("{}");
        }
        entity.setResultPayloadJson(serialize(stripRawLogs(result)));
        return entity;
    }

    /** Build a JSON-safe view of the result payload with raw Splunk rows
     *  excluded. We never put log content past the JVM. */
    static Map<String, Object> stripRawLogs(InvestigationResult result) {
        if (result == null) return Map.of();
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        map.put("runId", result.runId());
        map.put("runNumber", result.runNumber());
        map.put("context", result.context());
        map.put("summary", result.summary());
        map.put("timeline", result.timeline());
        map.put("serviceGraph", result.serviceGraph());
        map.put("sequence", result.sequence());
        map.put("downstreamCalls", result.downstreamCalls());
        map.put("heatmap", result.heatmap());
        map.put("queries", result.queries());
        map.put("suggestedFollowUps", result.suggestedFollowUps());
        // Intentionally omit `rawLogs`. See class-level Javadoc.
        return map;
    }

    private SpkyChatMessageEntity toChatEntity(UUID investigationId, UUID runId, ChatMessage msg) {
        SpkyChatMessageEntity entity = new SpkyChatMessageEntity();
        UUID messageId = parseUuid(msg.id());
        entity.setMessageId(messageId == null ? UUID.randomUUID() : messageId);
        entity.setInvestigationId(investigationId);
        entity.setRunId(runId);
        entity.setRole(msg.role() == null ? "USER" : msg.role());
        entity.setMessageType("TEXT");
        entity.setContent(msg.content() == null ? "" : msg.content());
        entity.setAction(constrainAction(msg.actionType()));
        Instant createdAt = null;
        if (msg.createdAt() != null) {
            try {
                createdAt = Instant.parse(msg.createdAt());
            } catch (Exception ex) {
                createdAt = Instant.now();
            }
        }
        entity.setCreatedAt(firstNonNull(createdAt, Instant.now()));
        entity.setMetadataJson("{}");
        return entity;
    }

    private String serialize(Object value) {
        try {
            if (value instanceof ObjectNode node) return mapper.writeValueAsString(node);
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            log.warn("Failed to serialize {} for persistence: {}",
                    value == null ? "null" : value.getClass().getSimpleName(), ex.getMessage());
            return "{}";
        }
    }

    private static String firstDetectedType(InvestigationInput input) {
        List<String> types = input.detectedTypes();
        if (types == null || types.isEmpty()) return INPUT_TYPE_FALLBACK;
        String raw = types.get(0).toUpperCase(Locale.ROOT);
        return switch (raw) {
            case "CORRELATION_ID", "ERROR_RESPONSE", "API_NAME", "FIELD_VALUE",
                 "NATURAL_LANGUAGE", "UNKNOWN" -> raw;
            default -> "NATURAL_LANGUAGE";
        };
    }

    private static String constrainFinalStatus(String value) {
        if (value == null) return null;
        String upper = value.toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "SUCCESS", "FAILED", "PARTIAL", "UNKNOWN" -> upper;
            default -> "UNKNOWN";
        };
    }

    private static String constrainConfidence(String value) {
        if (value == null) return null;
        String upper = value.toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "HIGH", "MEDIUM", "LOW", "UNKNOWN" -> upper;
            default -> "UNKNOWN";
        };
    }

    private static String constrainAction(String action) {
        if (action == null) return null;
        return switch (action) {
            case "ANSWER_FROM_CURRENT_RESULT", "REFINE_ANALYSIS",
                 "RERUN_QUERY", "NEW_INVESTIGATION" -> action;
            default -> null;
        };
    }

    /** Investigation/run/message ids in {@link InvestigationService} carry a
     *  short prefix (e.g. {@code inv-<uuid>}). Strip it before parsing so we
     *  can store the bare UUID. Generates a stable derived UUID for ids that
     *  aren't UUID-shaped. */
    static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String trimmed = raw.trim();
        int dash = trimmed.indexOf('-');
        if (dash > 0 && dash < 6) {
            trimmed = trimmed.substring(dash + 1);
        }
        try {
            return UUID.fromString(trimmed);
        } catch (IllegalArgumentException ex) {
            return UUID.nameUUIDFromBytes(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) return value;
        return value.substring(0, max);
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private static String externalId(String prefix, UUID id) {
        return id == null ? null : prefix + "-" + id;
    }

    private static String instantString(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    private static <T> T firstNonNull(T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private record PersistedResultPayload(
            String runId,
            int runNumber,
            InvestigationContext context,
            DiagnosisSummary summary,
            List<TimelineEvent> timeline,
            ServiceGraph serviceGraph,
            SequenceViewModel sequence,
            List<DownstreamCall> downstreamCalls,
            ServiceHeatmapView heatmap,
            List<SplQueryRecord> queries,
            List<SuggestedFollowUp> suggestedFollowUps
    ) {
        static PersistedResultPayload empty() {
            return new PersistedResultPayload(null, 0, null, null, null, null,
                    null, null, null, null, null);
        }
    }
}
