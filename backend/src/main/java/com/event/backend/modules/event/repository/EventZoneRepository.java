package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.EventZone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventZoneRepository extends JpaRepository<EventZone, UUID> {

    List<EventZone> findByEvent_IdOrderByName(UUID eventId);

    Optional<EventZone> findByIdAndEvent_Id(UUID id, UUID eventId);

    boolean existsByEvent_IdAndName(UUID eventId, String name);

    List<EventZone> findByEvent_IdIn(Collection<UUID> eventId);

    boolean existsByEvent_IdAndNameAndIdNot(UUID eventId, String name, UUID id);
}
