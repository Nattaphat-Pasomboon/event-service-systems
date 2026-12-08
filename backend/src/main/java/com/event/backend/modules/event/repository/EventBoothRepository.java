package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.EventBooth;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventBoothRepository extends JpaRepository<EventBooth, UUID> {

    @EntityGraph(attributePaths = "zone")
    List<EventBooth> findByEvent_IdOrderByCode(UUID eventId);

    Optional<EventBooth> findByIdAndEvent_Id(UUID id, UUID eventId);

    boolean existsByEvent_IdAndCode(UUID eventId, String code);

    boolean existsByEvent_IdAndCodeAndIdNot(UUID eventId, String code, UUID id);

    boolean existsByZone_Id(UUID zoneId);
}
