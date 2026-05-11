package com.wpb.spky.persistence.jpa;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpkyInvestigationRunJpaRepository extends JpaRepository<SpkyInvestigationRunEntity, UUID> {

    List<SpkyInvestigationRunEntity> findByInvestigationIdOrderByRunNoAsc(UUID investigationId);
}
