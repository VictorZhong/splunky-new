package com.wpb.spky.persistence.jpa;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpkyEntityLifecycleTest {

    @Test
    void userSessionPrePersistFillsTimestamps() {
        SpkyUserSessionEntity entity = new SpkyUserSessionEntity();

        entity.prePersist();

        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getStartedAt()).isNotNull();
    }

    @Test
    void userAccountLifecycleFillsAndUpdatesTimestamps() {
        SpkyUserAccountEntity entity = new SpkyUserAccountEntity();

        entity.prePersist();
        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getUpdatedAt()).isNotNull();
        assertThat(entity.getStatus()).isEqualTo("ACTIVE");

        entity.setUpdatedAt(null);
        entity.preUpdate();
        assertThat(entity.getUpdatedAt()).isNotNull();
    }

    @Test
    void llmCredentialDefaultsMatchSimplifiedSchema() {
        SpkyLlmCredentialEntity entity = new SpkyLlmCredentialEntity();

        assertThat(entity.getUpdatedAt()).isNotNull();
        assertThat(entity.getMetadata()).isEmpty();
    }

    @Test
    void auditEventPrePersistFillsDefaults() {
        SpkyAuditEventEntity entity = new SpkyAuditEventEntity();

        entity.prePersist();

        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getMetadataJson()).isEqualTo("{}");
    }

    @Test
    void investigationPrePersistFillsDefaults() {
        SpkyInvestigationEntity entity = new SpkyInvestigationEntity();

        entity.prePersist();

        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getUpdatedAt()).isNotNull();
        assertThat(entity.getStatus()).isEqualTo("RUNNING");
    }

    @Test
    void investigationRunPrePersistFillsDefaults() {
        SpkyInvestigationRunEntity entity = new SpkyInvestigationRunEntity();

        entity.prePersist();

        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getStatus()).isEqualTo("COMPLETED");
        assertThat(entity.getDetectedEntitiesJson()).isEqualTo("{}");
        assertThat(entity.getSummaryJson()).isEqualTo("{}");
        assertThat(entity.getResultPayloadJson()).isEqualTo("{}");
    }

    @Test
    void chatMessagePrePersistFillsDefaults() {
        SpkyChatMessageEntity entity = new SpkyChatMessageEntity();

        entity.prePersist();

        assertThat(entity.getCreatedAt()).isNotNull();
        assertThat(entity.getMessageType()).isEqualTo("TEXT");
        assertThat(entity.getMetadataJson()).isEqualTo("{}");
    }
}
