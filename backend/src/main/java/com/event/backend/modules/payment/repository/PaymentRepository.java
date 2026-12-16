package com.event.backend.modules.payment.repository;

import com.event.backend.modules.payment.entity.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    /** ผู้ที่เปิดสลิปได้ คือผู้จัดงานเจ้าของงานกับผู้ค้าที่ส่งสลิป */
    record SlipAccess(String slipKey, UUID vendorId, UUID organizerId) {
    }

    /** ล็อกแถวสลิป ใช้ตอนตรวจ กันผู้จัดงานตรวจพร้อมกัน */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> findByIdForUpdate(@Param("id") UUID id);

    List<Payment> findByInvoice_IdOrderByAttemptNo(UUID invoiceId);

    /**
     * สลิปที่ยังรอตรวจ ส่งก่อน submittedBefore และยังไม่ได้แจ้ง Admin เรียงเก่าสุดก่อน
     * เฉพาะการจองที่ยังรอชำระในงานที่ยังตรวจได้ สลิปของงานที่ยกเลิกหรือจบแล้วค้างเป็นรอตรวจตลอดไป ต้องไม่ถูกดึงซ้ำทุกรอบ
     */
    @Query("select p.id from Payment p join p.invoice i join i.booking b "
            + "where p.status = :status and p.submittedAt <= :submittedBefore and p.adminNotifiedAt is null "
            + "and b.status = com.event.backend.modules.booking.entity.Booking.Status.AWAITING_PAYMENT "
            + "and b.event.status in :eventStatus order by p.submittedAt")
    List<UUID> findIdAwaitingReviewAlert(@Param("status") Payment.Status status,
                                         @Param("submittedBefore") java.time.LocalDateTime submittedBefore,
                                         @Param("eventStatus") Collection<com.event.backend.modules.event.entity.Event.Status> eventStatus);

    @Query("select p from Payment p where p.invoice.id in :invoiceId order by p.invoice.id, p.attemptNo")
    List<Payment> findByInvoiceIdIn(@Param("invoiceId") Collection<UUID> invoiceId);

    @Query("select p from Payment p join fetch p.invoice i where i.booking.id in :bookingId "
            + "order by i.id, p.attemptNo")
    List<Payment> findByBookingIdIn(@Param("bookingId") Collection<UUID> bookingId);

    @Query("select new com.event.backend.modules.payment.repository.PaymentRepository$SlipAccess("
            + "p.slipKey, b.vendor.id, b.event.organizer.id) "
            + "from Payment p join p.invoice i join i.booking b where p.id = :id")
    Optional<SlipAccess> findSlipAccess(@Param("id") UUID id);

    /** สลิปทั้งหมดของผู้ค้าคนนี้ รวมการจองที่ยกเลิกแล้ว เพื่อให้ย้อนดูผลได้ เรียงใหม่สุดก่อน */
    @EntityGraph(attributePaths = {"invoice", "invoice.booking", "invoice.booking.vendor",
            "invoice.booking.zone", "invoice.booking.booth", "invoice.booking.event"})
    @Query(value = "select p from Payment p join p.invoice i join i.booking b where b.vendor.id = :vendorId "
            + "order by p.submittedAt desc, p.id",
            countQuery = "select count(p) from Payment p join p.invoice i join i.booking b "
                    + "where b.vendor.id = :vendorId")
    Page<Payment> findByVendor(@Param("vendorId") UUID vendorId, Pageable pageable);

    /** สลิปของงานที่ผู้จัดงานคนนี้เป็นเจ้าของ status เป็น null คือทุกสถานะ เรียงใหม่สุดก่อน */
    @EntityGraph(attributePaths = {"invoice", "invoice.booking", "invoice.booking.vendor",
            "invoice.booking.zone", "invoice.booking.booth", "invoice.booking.event"})
    @Query(value = "select p from Payment p join p.invoice i join i.booking b "
            + "where b.event.organizer.id = :organizerId and (:status is null or p.status = :status) "
            + "and (:status is null or p.status <> com.event.backend.modules.payment.entity.Payment.Status.PENDING "
            + "or b.status <> com.event.backend.modules.booking.entity.Booking.Status.CANCELLED) "
            + "order by p.submittedAt desc, p.id",
            countQuery = "select count(p) from Payment p join p.invoice i join i.booking b "
                    + "where b.event.organizer.id = :organizerId and (:status is null or p.status = :status) "
                    + "and (:status is null or p.status <> com.event.backend.modules.payment.entity.Payment.Status.PENDING "
                    + "or b.status <> com.event.backend.modules.booking.entity.Booking.Status.CANCELLED)")
    Page<Payment> findByOrganizer(@Param("organizerId") UUID organizerId, @Param("status") Payment.Status status,
                                  Pageable pageable);

    /** เหมือน findByOrganizer แต่เฉพาะงานเดียว ใช้ตอน Admin ดูแลงานแทน */
    @EntityGraph(attributePaths = {"invoice", "invoice.booking", "invoice.booking.vendor",
            "invoice.booking.zone", "invoice.booking.booth", "invoice.booking.event"})
    @Query(value = "select p from Payment p join p.invoice i join i.booking b "
            + "where b.event.organizer.id = :organizerId and b.event.id = :eventId "
            + "and (:status is null or p.status = :status) "
            + "and (:status is null or p.status <> com.event.backend.modules.payment.entity.Payment.Status.PENDING "
            + "or b.status <> com.event.backend.modules.booking.entity.Booking.Status.CANCELLED) "
            + "order by p.submittedAt desc, p.id",
            countQuery = "select count(p) from Payment p join p.invoice i join i.booking b "
                    + "where b.event.organizer.id = :organizerId and b.event.id = :eventId "
                    + "and (:status is null or p.status = :status) "
                    + "and (:status is null or p.status <> com.event.backend.modules.payment.entity.Payment.Status.PENDING "
                    + "or b.status <> com.event.backend.modules.booking.entity.Booking.Status.CANCELLED)")
    Page<Payment> findByOrganizerAndEvent(@Param("organizerId") UUID organizerId, @Param("eventId") UUID eventId,
                                          @Param("status") Payment.Status status, Pageable pageable);
}
