package com.event.backend.modules.event.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.EventBooth;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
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

    interface ZoneCount {
        UUID getZoneId();

        long getTotal();
    }

    /** บูธที่เปิดใช้และอยู่ในโซน บูธไม่มีโซนจองไม่ได้จึงไม่นับ */
    @Query("""
            select b.zone.id as zoneId, count(b) as total from EventBooth b
            where b.event.id in :eventId
              and b.status = com.event.backend.modules.event.entity.EventBooth$Status.AVAILABLE
            group by b.zone.id
            having b.zone.id is not null
            """)
    List<ZoneCount> countUsableByZone(@Param("eventId") Collection<UUID> eventId);

    /** เหมือน countUsableByZone แต่ไม่นับบูธที่มีการจองถืออยู่ หรือมีผู้ค้าล็อกไว้ */
    @Query("""
            select b.zone.id as zoneId, count(b) as total from EventBooth b
            where b.event.id in :eventId
              and b.status = com.event.backend.modules.event.entity.EventBooth$Status.AVAILABLE
              and not exists (select 1 from Booking k where k.booth = b and k.status in :holding)
              and not exists (select 1 from BoothHold h where h.booth = b and h.expiresAt > :now)
            group by b.zone.id
            having b.zone.id is not null
            """)
    List<ZoneCount> countUnheldByZone(@Param("eventId") Collection<UUID> eventId,
                                      @Param("holding") Collection<Booking.Status> holding,
                                      @Param("now") LocalDateTime now);

    /** การจองโหมด B ที่ยังไม่จัดสรรบูธ กินโควตาของโซนไว้แล้ว */
    @Query("""
            select k.zone.id as zoneId, count(k) as total from Booking k
            where k.event.id in :eventId and k.booth is null and k.status in :holding
            group by k.zone.id
            """)
    List<ZoneCount> countUnallocatedByZone(@Param("eventId") Collection<UUID> eventId,
                                           @Param("holding") Collection<Booking.Status> holding);
}
