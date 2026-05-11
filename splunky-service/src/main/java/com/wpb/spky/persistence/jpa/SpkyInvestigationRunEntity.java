package com.wpb.spky.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;
import java.util.UUID;

/**
 * One row per investigation run. Holds derived data only — Splunk raw rows
 * are NEVER serialized into {@code result_payload_json}; only the timeline,
 * heatmap, summary, query metadata, and suggested follow-ups are.
 */
@Entity
@Table(name = "spky_investigation_run")
@Getter
@Setter
public class SpkyInvestigationRunEntity {

    @Id
    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(name = "investigation_id", nullable = false)
    private UUID investigationId;

    @Column(name = "run_no", nullable = false)
    private int runNo;

    @Column(name = "trigger_type", nullable = false)
    private String triggerType;

    @Column(name = "user_prompt", nullable = false, columnDefinition = "text")
    private String userPrompt;

    @Column(name = "intent")
    private String intent;

    @Column(name = "detected_entities_json", nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String detectedEntitiesJson;

    @Column(name = "time_range_from")
    private Instant timeRangeFrom;

    @Column(name = "time_range_to")
    private Instant timeRangeTo;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "final_status")
    private String finalStatus;

    @Column(name = "failure_point")
    private String failurePoint;

    @Column(name = "hypothesis", columnDefinition = "text")
    private String hypothesis;

    @Column(name = "confidence")
    private String confidence;

    @Column(name = "summary_json", nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String summaryJson;

    @Column(name = "result_payload_json", nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String resultPayloadJson;

    @Column(name = "error_message", columnDefinition = "text")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (status == null) status = "COMPLETED";
        if (detectedEntitiesJson == null || detectedEntitiesJson.isBlank()) detectedEntitiesJson = "{}";
        if (summaryJson == null || summaryJson.isBlank()) summaryJson = "{}";
        if (resultPayloadJson == null || resultPayloadJson.isBlank()) resultPayloadJson = "{}";
    }
}
