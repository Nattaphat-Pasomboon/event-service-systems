package com.event.backend.modules.invoice.repository;

import com.event.backend.modules.invoice.entity.Invoice;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    boolean existsByBooking_Id(UUID bookingId);

    Optional<Invoice> findByBooking_Id(UUID bookingId);

    Page<Invoice> findByBooking_Vendor_Id(UUID vendorId, Pageable pageable);

    /**
     * อ่านแบบล็อก (ไม่ใช่ snapshot) เพื่อให้การอ่านถัดไปหลังล็อกการจองเห็นข้อมูลล่าสุด
     * ใบแจ้งหนี้ไม่เปลี่ยนหลังออก จึงล็อกแบบแชร์ได้โดยไม่ขวางการเพิ่มสลิป
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select i from Invoice i where i.id = :id")
    Optional<Invoice> findByIdForShare(@Param("id") UUID id);
}
