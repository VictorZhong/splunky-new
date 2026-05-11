package com.wpb.spky.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "spky_investigation")
@Getter
@Setter
public class SpkyInvestigationEntity {

    @Id
    @Column(name = "investigation_id", nullable = false)
    private UUID investigationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "session_id")
    private UUID sessionId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "environment", nullable = false)
    private String environment;

    @Column(name = "initial_input_type", nullable = false)
    private String initialInputType;

    @Column(name = "initial_input_text", nullable = false, columnDefinition = "text")
    private String initialInputText;

    @Column(name = "active_run_id")
    private UUID activeRunId;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null) status = "RUNNING";
    }
}
