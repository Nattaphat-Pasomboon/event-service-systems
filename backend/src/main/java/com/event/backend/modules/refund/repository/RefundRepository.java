package com.event.backend.modules.refund.repository;

import com.event.backend.modules.refund.entity.Refund;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") UUID id);

    /** ตัวกรองที่เป็น null คือไม่กรอง ใกล้กำหนดก่อน */
    @Query(value = "select r from Refund r join fetch r.booking b join fetch b.event e join fetch b.vendor "
            + "join fetch b.zone left join fetch b.booth "
            + "where (:organizerId is null or e.organizer.id = :organizerId) "
            + "and (:vendorId is null or b.vendor.id = :vendorId) "
            + "and (:status is null or r.status = :status) and (:eventId is null or e.id = :eventId) "
            + "and (:caseId is null or r.disputeCase.id = :caseId) "
            + "order by r.dueAt, r.id",
            countQuery = "select count(r) from Refund r join r.booking b "
                    + "where (:organizerId is null or b.event.organizer.id = :organizerId) "
                    + "and (:vendorId is null or b.vendor.id = :vendorId) "
                    + "and (:status is null or r.status = :status) "
                    + "and (:eventId is null or b.event.id = :eventId) "
                    + "and (:caseId is null or r.disputeCase.id = :caseId)")
    Page<Refund> search(@Param("organizerId") UUID organizerId, @Param("vendorId") UUID vendorId,
                        @Param("status") Refund.Status status, @Param("eventId") UUID eventId,
                        @Param("caseId") UUID caseId, Pageable pageable);

    @Query("select new com.event.backend.modules.refund.repository.RefundRepository$SlipAccess("
            + "r.slipKey, b.vendor.id, b.event.organizer.id) from Refund r join r.booking b where r.id = :id")
    Optional<SlipAccess> findSlipAccess(@Param("id") UUID id);

    List<Refund> findByDisputeCase_Id(UUID caseId);

    boolean existsByDisputeCase_IdAndStatus(UUID caseId, Refund.Status status);

    boolean existsByBooking_Event_Organizer_IdAndStatusAndDueAtLessThan(UUID organizerId, Refund.Status status,
                                                                       LocalDateTime now);

    /** รายการที่บันทึกคืนแล้วแต่ผู้ค้าโต้แย้ง และ Admin ยังไม่ปิดเคส */
    @Query("select count(r) > 0 from Refund r join r.booking b join r.disputeCase c "
            + "where b.event.organizer.id = :organizerId "
            + "and r.status = com.event.backend.modules.refund.entity.Refund.Status.REFUNDED "
            + "and r.complainedAt >= r.refundedAt "
            + "and c.status <> com.event.backend.modules.admin.entity.TransactionCase.Status.RESOLVED")
    boolean existsOpenDispute(@Param("organizerId") UUID organizerId);

    /** รายการที่ยังไม่ได้เตือนใกล้กำหนด (ถึง soon) หรือยังไม่ได้แจ้งเลยกำหนด */
    @Query("select new com.event.backend.modules.refund.repository.RefundRepository$Reminder("
            + "r.id, e.organizer.id) from Refund r join r.booking b join b.event e "
            + "where r.status = com.event.backend.modules.refund.entity.Refund.Status.PENDING "
            + "and ((r.dueAt <= :soon and r.remindedAt is null) "
            + "or (r.dueAt < :now and r.overdueNotifiedAt is null))")
    List<Reminder> findReminderCandidate(@Param("now") LocalDateTime now, @Param("soon") LocalDateTime soon);

    /** ยอดเลยกำหนดรวมต่อผู้จัดงาน ยอดมากก่อน */
    @Query("select new com.event.backend.modules.refund.repository.RefundRepository$Overdue("
            + "o.displayName, o.email, count(r), sum(r.amount), min(r.dueAt)) "
            + "from Refund r join r.booking b join b.event e join e.organizer o "
            + "where r.status = com.event.backend.modules.refund.entity.Refund.Status.PENDING and r.dueAt < :now "
            + "group by o.id, o.displayName, o.email order by sum(r.amount) desc")
    List<Overdue> summarizeOverdue(@Param("now") LocalDateTime now);

    /** slipKey เป็น null เมื่อยังไม่ได้บันทึกการคืน */
    record SlipAccess(String slipKey, UUID vendorId, UUID organizerId) {
    }

    record Reminder(UUID refundId, UUID organizerId) {
    }

    record Overdue(String organizerName, String organizerEmail, long refundCount, BigDecimal total,
                   LocalDateTime oldestDueAt) {
    }
}
