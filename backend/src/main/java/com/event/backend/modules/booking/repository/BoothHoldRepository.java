package com.event.backend.modules.booking.repository;

import com.event.backend.modules.booking.entity.BoothHold;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BoothHoldRepository extends JpaRepository<BoothHold, UUID> {

    Optional<BoothHold> findByBooth_Id(UUID boothId);

    Optional<BoothHold> findByEvent_IdAndVendor_Id(UUID eventId, UUID vendorId);

    /** อ่านแค่ id ของ Event เพื่อล็อก Event ก่อนโหลดแถวล็อกบูธ ได้ค่าว่างเมื่อไม่ใช่ของผู้ค้าคนนี้ */
    @Query("select h.event.id from BoothHold h where h.id = :id and h.vendor.id = :vendorId")
    Optional<UUID> findEventId(@Param("id") UUID id, @Param("vendorId") UUID vendorId);

    @Query("select h.booth.id from BoothHold h where h.event.id = :eventId and h.expiresAt > :now")
    List<UUID> findHeldBoothId(@Param("eventId") UUID eventId, @Param("now") LocalDateTime now);
}
