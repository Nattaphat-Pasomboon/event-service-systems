package com.event.backend.modules.admin.repository;

import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.event.entity.Event;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventReviewRepository extends JpaRepository<EventReview, UUID> {

    /** การส่งตรวจที่ยังไม่มีผล (result เป็น null) ของ Event ที่มีสถานะตามที่ระบุ โหลด Event และผู้จัดงานมาในคำสั่งเดียว */
    @EntityGraph(attributePaths = {"event", "event.organizer"})
    Page<EventReview> findByResultIsNullAndEvent_Status(Event.Status status, Pageable pageable);

    /** การส่งตรวจล่าสุดของ Event */
    Optional<EventReview> findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(UUID eventId);

    /** การส่งตรวจทั้งหมดของหลาย Event เรียงเก่าไปใหม่ */
    List<EventReview> findByEvent_IdInOrderBySubmittedAtAscIdAsc(Collection<UUID> eventId);

    /** การส่งตรวจที่ยังรอผลของ Event */
    Optional<EventReview> findFirstByEvent_IdAndResultIsNullOrderBySubmittedAtDescIdDesc(UUID eventId);
}
