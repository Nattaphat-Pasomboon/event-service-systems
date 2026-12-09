package com.event.backend.modules.penalty.repository;

import com.event.backend.modules.penalty.entity.VendorPenalty;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VendorPenaltyRepository extends JpaRepository<VendorPenalty, UUID> {

    /**
     * อ่านแบบล็อกเพื่อได้ข้อมูลล่าสุดที่ commit แล้ว (findById ธรรมดาใน REPEATABLE READ อาจเห็น snapshot เก่า
     * แล้วสร้างแถวซ้ำชนกับ transaction อื่น)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from VendorPenalty p where p.vendorId = :vendorId")
    Optional<VendorPenalty> findByIdForUpdate(@Param("vendorId") UUID vendorId);

    /** ผู้ค้าที่ครบกำหนดห้ามจองแล้วและยังไม่ได้รีเซ็ต */
    List<VendorPenalty> findByStatusAndBannedUntilLessThanEqual(VendorPenalty.Status status, LocalDateTime now);
}
