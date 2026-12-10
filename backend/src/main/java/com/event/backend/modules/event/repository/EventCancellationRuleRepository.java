package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.EventCancellationRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface EventCancellationRuleRepository extends JpaRepository<EventCancellationRule, UUID> {

    List<EventCancellationRule> findByEvent_IdOrderByDaysBeforeDesc(UUID eventId);

    List<EventCancellationRule> findByEvent_IdInOrderByDaysBeforeDesc(Collection<UUID> eventId);

    /** ลบด้วยคำสั่งเดียวทันที ถ้าลบผ่าน entity Hibernate จะ insert ชุดใหม่ก่อนแล้วชน unique key ของ days_before */
    @Modifying
    @Query("delete from EventCancellationRule r where r.event.id = :eventId")
    void deleteByEventId(@Param("eventId") UUID eventId);
}
