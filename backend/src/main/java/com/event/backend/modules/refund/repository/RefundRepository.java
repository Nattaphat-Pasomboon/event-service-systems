package com.event.backend.modules.refund.repository;

import com.event.backend.modules.refund.entity.Refund;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") UUID id);

    /** รายการคืนเงินของงานที่ผู้จัดงานเป็นเจ้าของ ใกล้กำหนดก่อน status และ eventId เป็น null คือไม่กรอง */
    @Query(value = "select r from Refund r join fetch r.booking b join fetch b.event e join fetch b.vendor "
            + "join fetch b.zone left join fetch b.booth where e.organizer.id = :organizerId "
            + "and (:status is null or r.status = :status) and (:eventId is null or e.id = :eventId) "
            + "order by r.dueAt, r.id",
            countQuery = "select count(r) from Refund r where r.booking.event.organizer.id = :organizerId "
                    + "and (:status is null or r.status = :status) "
                    + "and (:eventId is null or r.booking.event.id = :eventId)")
    Page<Refund> findByOrganizer(@Param("organizerId") UUID organizerId, @Param("status") Refund.Status status,
                                 @Param("eventId") UUID eventId, Pageable pageable);

    /** เงินคืนของผู้ค้า รายการใหม่ก่อน */
    @Query(value = "select r from Refund r join fetch r.booking b join fetch b.event join fetch b.vendor "
            + "join fetch b.zone left join fetch b.booth where b.vendor.id = :vendorId "
            + "and (:status is null or r.status = :status) order by r.createdAt desc, r.id",
            countQuery = "select count(r) from Refund r where r.booking.vendor.id = :vendorId "
                    + "and (:status is null or r.status = :status)")
    Page<Refund> findByVendor(@Param("vendorId") UUID vendorId, @Param("status") Refund.Status status,
                              Pageable pageable);

    @Query("select new com.event.backend.modules.refund.repository.RefundRepository$SlipAccess("
            + "r.slipKey, b.vendor.id, b.event.organizer.id) from Refund r join r.booking b where r.id = :id")
    Optional<SlipAccess> findSlipAccess(@Param("id") UUID id);

    /** slipKey เป็น null เมื่อยังไม่ได้บันทึกการคืน */
    record SlipAccess(String slipKey, UUID vendorId, UUID organizerId) {
    }
}
