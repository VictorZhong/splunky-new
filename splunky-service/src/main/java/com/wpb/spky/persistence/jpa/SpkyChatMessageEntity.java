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

@Entity
@Table(name = "spky_chat_message")
@Getter
@Setter
public class SpkyChatMessageEntity {

    @Id
    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "investigation_id", nullable = false)
    private UUID investigationId;

    @Column(name = "run_id")
    private UUID runId;

    @Column(name = "role", nullable = false)
    private String role;

    @Column(name = "message_type", nullable = false)
    private String messageType;

    @Column(name = "content", nullable = false, columnDefinition = "text")
    private String content;

    @Column(name = "action")
    private String action;

    @Column(name = "metadata_json", nullable = false, columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String metadataJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = Instant.now();
        if (metadataJson == null || metadataJson.isBlank()) metadataJson = "{}";
        if (messageType == null || messageType.isBlank()) messageType = "TEXT";
    }
}
