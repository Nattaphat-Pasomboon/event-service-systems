package com.event.backend.modules.takeover.repository;

import com.event.backend.modules.takeover.entity.EventTakeover;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventTakeoverRepository extends JpaRepository<EventTakeover, UUID> {

    Optional<EventTakeover> findFirstByEventIdAndAdminIdAndEndedAtIsNull(UUID eventId, UUID adminId);

    /** งานของผู้จัดงานคนนี้ที่ Admin คนนี้ดูแลอยู่ และผู้จัดงานยังถูกระงับ ใช้ตรวจสิทธิ์รายงานรายได้ */
    @Query("select t.event.id from EventTakeover t where t.admin.id = :adminId and t.endedAt is null "
            + "and t.event.organizer.id = :organizerId "
            + "and t.event.organizer.status <> com.event.backend.modules.user.entity.UserAccount.Status.ACTIVE")
    List<UUID> findActiveEventIds(@Param("adminId") UUID adminId, @Param("organizerId") UUID organizerId);
}
