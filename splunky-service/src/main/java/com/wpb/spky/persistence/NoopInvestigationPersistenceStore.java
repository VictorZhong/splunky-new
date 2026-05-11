package com.wpb.spky.persistence;

import com.wpb.spky.investigation.InvestigationDtos.ChatMessage;
import com.wpb.spky.investigation.InvestigationDtos.Investigation;
import com.wpb.spky.session.UserSession;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@ConditionalOnProperty(name = "splunky.persistence.enabled", havingValue = "false")
public class NoopInvestigationPersistenceStore implements InvestigationPersistenceStore {

    @Override public void recordInitialRun(UserSession session, Investigation investigation,
                                           List<ChatMessage> initialMessages) {}

    @Override public void recordRerun(UserSession session, Investigation investigation,
                                      List<ChatMessage> followUpMessages) {}

    @Override public void recordCachedFollowUp(UserSession session, String investigationId,
                                               List<ChatMessage> followUpMessages) {}

    @Override public Optional<List<ChatMessage>> loadConversation(String investigationId) {
        return Optional.empty();
    }

    @Override public Optional<Investigation> loadInvestigation(String investigationId) {
        return Optional.empty();
    }
}
