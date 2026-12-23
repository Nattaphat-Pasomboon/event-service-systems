package com.event.backend.modules.checkin.service;

import java.time.Clock;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import com.event.backend.modules.penalty.service.PenaltyService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * มาร์คผู้ค้าที่ยังไม่เช็คอินหลังเปิดงานเกินเวลาผ่อนผัน (ค่าเริ่มต้น 120 นาที) เป็นไม่เข้าร่วม
 * นับจากวันแรกของงานเท่านั้น ผู้จัดงานแก้สถานะภายหลังได้ และปลดการห้ามจองที่ครบกำหนดแล้วในรอบเดียวกัน
 */
@Slf4j
@Component
public class NoShowJob {

    private static final List<Event.Status> PAYABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private final BookingRepository bookingRepository;
    private final VendorPenaltyRepository penaltyRepository;
    private final AttendanceService attendanceService;
    private final PenaltyService penaltyService;
    private final TransactionOperations transaction;
    private final long graceMinute;
    private final Clock clock;

    public NoShowJob(BookingRepository bookingRepository, VendorPenaltyRepository penaltyRepository,
                     AttendanceService attendanceService, PenaltyService penaltyService,
                     TransactionOperations transaction, @Value("${app.no-show.grace-minutes}") long graceMinute,
                     Clock clock) {
        this.bookingRepository = bookingRepository;
        this.penaltyRepository = penaltyRepository;
        this.attendanceService = attendanceService;
        this.penaltyService = penaltyService;
        this.transaction = transaction;
        this.graceMinute = graceMinute;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.no-show.cron}", zone = "Asia/Bangkok")
    public void run() {
        process(LocalDateTime.now(clock));
    }

    void process(LocalDateTime now) {
        List<UUID> candidate = bookingRepository.findIdNoShowCandidate(Booking.Status.PAID, PAYABLE,
                now.toLocalDate());
        for (UUID id : candidate) {
            try {
                // แยก transaction ต่อรายการ รายการที่พังไม่ลากรายการอื่น rollback ไปด้วย
                transaction.executeWithoutResult(status -> markOne(id, now));
            } catch (RuntimeException failure) {
                log.warn("Marking no-show of booking {} failed", id, failure);
            }
        }
        for (VendorPenalty expired : penaltyRepository.findByStatusAndBannedUntilLessThanEqual(
                VendorPenalty.Status.BANNED, now)) {
            try {
                transaction.executeWithoutResult(status -> penaltyService.recompute(expired.getVendorId(), now));
            } catch (RuntimeException failure) {
                log.warn("Releasing expired ban of vendor {} failed", expired.getVendorId(), failure);
            }
        }
    }

    private void markOne(UUID id, LocalDateTime now) {
        Booking booking = bookingRepository.findByIdForUpdate(id).orElse(null);
        // ผู้ค้าอาจเช็คอิน หรือผู้จัดงานอาจตัดสินไปแล้วระหว่างที่รอล็อก
        if (booking == null || booking.getStatus() != Booking.Status.PAID || booking.getAttendanceStatus() != null
                || !PAYABLE.contains(booking.getEvent().getStatus())) {
            return;
        }
        Event event = booking.getEvent();
        if (event.getStartDate() == null || event.getOpenTime() == null) {
            return;
        }
        LocalDateTime cutoff = event.getStartDate().atTime(event.getOpenTime()).plusMinutes(graceMinute);
        if (now.isBefore(cutoff)) {
            return;
        }
        // ชำระเงินหลังพ้นช่วงผ่อนผันแล้ว ผู้ค้าไม่มีโอกาสมาทันตั้งแต่ต้น ไม่นับเป็นไม่เข้าร่วม
        // (ยังเช็คอินหรือให้ผู้จัดงานแก้สถานะได้ตามปกติ)
        LocalDateTime paidAt = bookingRepository.findPaidAt(id);
        if (paidAt != null && !paidAt.isBefore(cutoff)) {
            return;
        }
        attendanceService.apply(booking, Booking.Attendance.NO_SHOW, null, now);
    }
}
