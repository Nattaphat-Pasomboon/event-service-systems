package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.EventCancellationRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EventCancellationRuleRepository extends JpaRepository<EventCancellationRule, UUID> {

    List<EventCancellationRule> findByEvent_IdOrderByDaysBeforeDesc(UUID eventId);
}
