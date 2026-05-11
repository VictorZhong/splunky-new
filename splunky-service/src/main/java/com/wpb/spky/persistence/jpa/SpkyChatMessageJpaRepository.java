package com.wpb.spky.persistence.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpkyChatMessageJpaRepository extends JpaRepository<SpkyChatMessageEntity, UUID> {

    List<SpkyChatMessageEntity> findByInvestigationIdOrderByCreatedAtAsc(UUID investigationId);
}
