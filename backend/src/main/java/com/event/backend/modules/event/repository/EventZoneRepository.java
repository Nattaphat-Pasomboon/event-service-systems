package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.EventZone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EventZoneRepository extends JpaRepository<EventZone, UUID> {

    List<EventZone> findByEvent_IdOrderByName(UUID eventId);
}
