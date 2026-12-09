package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** เตือนผู้จัดงานเมื่อคำขอจองเลยกำหนดพิจารณา และยกเลิกคำขอเมื่อพ้นวันผ่อนผันหลังเตือน */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingReviewJob {

    static final String CANCEL_REASON = "ผู้จัดงานไม่พิจารณาภายในกำหนด";
    private static final int WARNING_RETRY_BUSINESS_DAY = 3;
    private static final List<Event.Status> REVIEWABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private final BookingRepository bookingRepository;
    private final TransactionOperations transaction;
    private final ApplicationEventPublisher eventPublisher;
    private final BookingMailer mailer;

    @Scheduled(cron = "${app.booking-review.cron}", zone = "Asia/Bangkok")
    public void run() {
        review(LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    void review(LocalDateTime now) {
        // วันทำการไม่สั้นกว่าวันปฏิทิน คำขอที่ใหม่กว่านี้จึงยังไม่ถึงกำหนดแน่นอน
        List<UUID> candidate = bookingRepository.findIdByStatus(Booking.Status.PENDING_APPROVAL,
                now.minusDays(Booking.REVIEW_BUSINESS_DAY), REVIEWABLE);
        for (UUID id : candidate) {
            try {
                // แยก transaction ต่อคำขอ รายการที่พังไม่ลากรายการอื่น rollback ไปด้วย
                transaction.executeWithoutResult(status -> reviewOne(id, now));
            } catch (RuntimeException failure) {
                log.warn("Review of overdue booking {} failed", id, failure);
            }
        }
    }

    private void reviewOne(UUID id, LocalDateTime now) {
        Booking booking = bookingRepository.findByIdForUpdate(id).orElse(null);
        // ผู้จัดงานอาจตัดสินไปแล้วระหว่างที่รอล็อก
        if (booking == null || booking.getStatus() != Booking.Status.PENDING_APPROVAL
                || !REVIEWABLE.contains(booking.getEvent().getStatus())) {
            return;
        }
        if (booking.getRemindedAt() == null) {
            if (now.isAfter(booking.reviewDueAt())) {
                if (warn(booking, now)) {
                    booking.setRemindedAt(now);
                }
                bookingRepository.save(booking);
            }
        } else if (now.isAfter(booking.autoCancelAt())) {
            booking.setStatus(Booking.Status.CANCELLED);
            booking.setDecidedAt(now);
            booking.setReason(CANCEL_REASON);
            bookingRepository.save(booking);
            eventPublisher.publishEvent(BookingNotice.of(BookingNotice.Type.AUTO_CANCELLED, booking));
        }
    }

    /**
     * ส่งไม่ได้จะลองใหม่รอบหน้าโดยยังไม่เริ่มนับวันผ่อนผัน
     *
     * @return true เมื่อเริ่มนับวันผ่อนผันได้
     */
    private boolean warn(Booking booking, LocalDateTime now) {
        try {
            mailer.send(BookingNotice.of(BookingNotice.Type.REVIEW_OVERDUE, booking));
            return true;
        } catch (RuntimeException failure) {
            if (booking.getWarningFailedAt() == null) {
                booking.setWarningFailedAt(now);
            }
            // อีเมลที่ส่งไม่ได้ถาวรต้องไม่ทำให้บูธค้างอยู่ตลอดไป
            boolean giveUp = now.isAfter(
                    BusinessDay.add(booking.getWarningFailedAt(), WARNING_RETRY_BUSINESS_DAY));
            if (giveUp) {
                log.error("Warning for booking {} could not be sent, grace period starts without it",
                        booking.getId(), failure);
            } else {
                log.warn("Warning for booking {} failed, will retry", booking.getId(), failure);
            }
            return giveUp;
        }
    }
}
