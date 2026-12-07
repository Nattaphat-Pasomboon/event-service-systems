package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.Event;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    @EntityGraph(attributePaths = "organizer")
    Optional<Event> findWithOrganizerById(UUID id);
}
