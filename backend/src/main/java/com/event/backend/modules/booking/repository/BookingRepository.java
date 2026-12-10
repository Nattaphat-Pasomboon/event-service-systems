package com.event.backend.modules.booking.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.payment.entity.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @EntityGraph(attributePaths = {"vendor", "zone", "booth"})
    Page<Booking> findByEvent_Id(UUID eventId, Pageable pageable);

    @EntityGraph(attributePaths = {"vendor", "zone", "booth"})
    Page<Booking> findByEvent_IdAndStatus(UUID eventId, Booking.Status status, Pageable pageable);

    @EntityGraph(attributePaths = {"vendor", "zone", "booth"})
    Page<Booking> findByEvent_IdAndStatusAndBoothIsNull(UUID eventId, Booking.Status status, Pageable pageable);

    /** การจองที่ชำระแล้วของงาน เรียงตามโซนและรหัสบูธ ใช้เป็นรายการเช็คชื่อ */
    @EntityGraph(attributePaths = {"vendor", "zone", "booth"})
    @Query("select b from Booking b where b.event.id = :eventId and b.status = :status "
            + "order by b.zone.name, b.booth.code, b.id")
    List<Booking> findAttendance(@Param("eventId") UUID eventId, @Param("status") Booking.Status status);

    @Query("select b.id from Booking b where b.checkinTokenHash = :hash and b.event.id = :eventId")
    Optional<UUID> findIdByCheckinTokenHash(@Param("hash") String hash, @Param("eventId") UUID eventId);

    /** จำนวน No-show ของผู้ค้า ข้ามทุกผู้จัดงาน นับเฉพาะที่มาร์คตั้งแต่ since */
    /** เวลาที่ยืนยันสลิปล่าสุดของการจอง null คือไม่มีข้อมูลการชำระที่ยืนยัน */
    @Query("select max(p.reviewedAt) from Payment p where p.invoice.booking.id = :bookingId "
            + "and p.status = com.event.backend.modules.payment.entity.Payment.Status.CONFIRMED")
    LocalDateTime findPaidAt(@Param("bookingId") UUID bookingId);

    /** ล็อกการจองของงานในสถานะที่ระบุ ใช้ตอนยกเลิกงาน เรียงตาม id ให้ลำดับล็อกคงที่ */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.event.id = :eventId and b.status in :status order by b.id")
    List<Booking> findByEventForUpdate(@Param("eventId") UUID eventId,
                                       @Param("status") Collection<Booking.Status> status);

    default int countNoShow(UUID vendorId, Booking.Attendance attendance, LocalDateTime since) {
        return lockIdNoShow(vendorId, attendance.name(), since).size();
    }

    /**
     * ล็อกและอ่านแถวล่าสุดที่ commit แล้ว ใช้แทน count ธรรมดาที่ใน REPEATABLE READ อาจเห็น snapshot เก่า
     * แล้วนับพลาดเมื่อมีอีก transaction เพิ่งมาร์คเสร็จ
     * ข้ามแถวที่ transaction อื่นถืออยู่ (skip locked) ไม่งั้นสองการมาร์คของผู้ค้าคนเดียวกันที่ถือล็อกแถวการจอง
     * คนละแถวจะรอกันเองจน deadlock ฝั่งที่ข้ามไปจะคำนวณซ้ำของตัวเองหลังได้ล็อกผู้ค้า จึงไม่เสียความถูกต้อง
     */
    @Query(value = "select id from booking where vendor_id = :vendorId and attendance_status = :attendance "
            + "and no_show_at >= :since for update skip locked", nativeQuery = true)
    List<String> lockIdNoShow(@Param("vendorId") UUID vendorId, @Param("attendance") String attendance,
                              @Param("since") LocalDateTime since);

    /** การจองที่ชำระแล้วและยังไม่ตัดสินการเข้าร่วม ของงานที่เริ่มแล้วและตั้งเวลาเปิดงานไว้ ผู้เรียกคำนวณเวลาจริงซ้ำ */
    @Query("select b.id from Booking b where b.status = :status and b.attendanceStatus is null "
            + "and b.event.status in :eventStatus and b.event.openTime is not null "
            + "and b.event.startDate <= :today order by b.event.startDate, b.id")
    List<UUID> findIdNoShowCandidate(@Param("status") Booking.Status status,
                                     @Param("eventStatus") Collection<Event.Status> eventStatus,
                                     @Param("today") LocalDate today);

    int countByEvent_IdAndStatus(UUID eventId, Booking.Status status);

    int countByEvent_IdAndStatusAndCheckedInAtIsNotNull(UUID eventId, Booking.Status status);

    boolean existsByBooth_IdAndStatusIn(UUID boothId, Collection<Booking.Status> status);

    boolean existsByEvent_IdAndVendor_IdAndStatusIn(UUID eventId, UUID vendorId, Collection<Booking.Status> status);

    List<Booking> findByEvent_IdAndStatusIn(UUID eventId, Collection<Booking.Status> status);

    @Query("select b.booth.id from Booking b where b.booth.id in :boothId and b.status in :status")
    List<UUID> findBoothIdHeld(@Param("boothId") Collection<UUID> boothId,
                               @Param("status") Collection<Booking.Status> status);

    /** ล็อกแถวการจอง กันผู้จัดงานตัดสินพร้อมกับที่ระบบยกเลิก */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") UUID id);

    /**
     * การจองที่พร้อมเรียกเก็บมานานพอจะเลยกำหนดออกใบแจ้งหนี้ได้ และยังไม่มีใบแจ้งหนี้
     * ไม่กรองตามวิธีออก เพราะงานที่สลับเป็น AUTO หลังอนุมัติแล้วจะมีการจองที่ค้างโดยไม่มีใครออกให้
     */
    @Query("select b.id from Booking b where b.status = :status and b.booth is not null "
            + "and b.event.status in :eventStatus "
            + "and coalesce(b.allocatedAt, b.decidedAt) <= :readyBefore "
            + "and not exists (select 1 from Invoice i where i.booking = b) "
            + "order by coalesce(b.allocatedAt, b.decidedAt)")
    List<UUID> findIdInvoiceOverdue(@Param("status") Booking.Status status,
                                    @Param("eventStatus") Collection<Event.Status> eventStatus,
                                    @Param("readyBefore") LocalDateTime readyBefore);

    /**
     * การจองที่รอชำระเงินและใบแจ้งหนี้เลยกำหนดชำระแล้ว โดยไม่มีสลิปรอตรวจ
     * กำหนดชำระจริงอาจเลื่อนออกไปหลังสลิปถูกปฏิเสธ ผู้เรียกต้องคำนวณซ้ำก่อนยกเลิก
     */
    @Query("select b.id from Invoice i join i.booking b where b.status = :status "
            + "and b.event.status in :eventStatus and i.dueAt < :now "
            + "and not exists (select 1 from Payment p where p.invoice = i and p.status = :pending) "
            + "order by i.dueAt")
    List<UUID> findIdPaymentOverdue(@Param("status") Booking.Status status,
                                    @Param("eventStatus") Collection<Event.Status> eventStatus,
                                    @Param("pending") Payment.Status pending,
                                    @Param("now") LocalDateTime now);

    @Query("select b.id from Booking b where b.status = :status and b.submittedAt <= :submittedBefore "
            + "and b.event.status in :eventStatus order by b.submittedAt")
    List<UUID> findIdByStatus(@Param("status") Booking.Status status,
                              @Param("submittedBefore") LocalDateTime submittedBefore,
                              @Param("eventStatus") Collection<Event.Status> eventStatus);
}
