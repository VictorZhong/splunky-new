package com.wpb.spky.persistence;

import com.wpb.spky.investigation.InvestigationDtos.ChatMessage;
import com.wpb.spky.investigation.InvestigationDtos.Investigation;
import com.wpb.spky.session.UserSession;

import java.util.List;
import java.util.Optional;

/**
 * Write-through persistence for investigations. {@link InvestigationService}
 * always serves the live aggregate from in-memory state; this store records
 * the same writes to the {@code spky_investigation}, {@code spky_investigation_run},
 * and {@code spky_chat_message} tables so a JVM restart doesn't lose chat
 * history or run metadata.
 *
 * <p><strong>Raw Splunk log rows are never persisted.</strong> The result
 * payload written to {@code spky_investigation_run.result_payload_json} is
 * stripped of {@code rawLogs} before it leaves the application process.
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link com.wpb.spky.persistence.JpaInvestigationPersistenceStore} —
 *       active when {@code splunky.persistence.enabled=true} (default).</li>
 *   <li>{@link com.wpb.spky.persistence.NoopInvestigationPersistenceStore} —
 *       active in unit tests where the DB is disabled.</li>
 * </ul>
 */
public interface InvestigationPersistenceStore {

    /** Initial run: create investigation row + run row + initial chat pair. */
    void recordInitialRun(UserSession session, Investigation investigation, List<ChatMessage> initialMessages);

    /** Re-query: insert a new run row and update the investigation's active run pointer. */
    void recordRerun(UserSession session, Investigation investigation, List<ChatMessage> followUpMessages);

    /** Cache-hit follow-up: persist only the new chat message pair. */
    void recordCachedFollowUp(UserSession session, String investigationId, List<ChatMessage> followUpMessages);

    /** Hydrate the chat conversation for a given investigation, if any.
     *  Used to repair an in-memory conversation that was lost across a
     *  restart. Returns empty when the investigation isn't in DB. */
    Optional<List<ChatMessage>> loadConversation(String investigationId);

    /** Hydrate an investigation snapshot from persisted derived data.
     *  Raw Splunk rows are intentionally absent; callers should expect
     *  {@code activeResult.rawLogs()} to be empty for DB-rehydrated results. */
    Optional<Investigation> loadInvestigation(String investigationId);
}
