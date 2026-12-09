package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.AttendanceItem;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.service.EventAccess;
import com.event.backend.modules.penalty.service.PenaltyService;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * สถานะการเข้าร่วมของการจองที่ชำระแล้ว ผู้จัดงานแก้ได้ ส่วน job No-show และการสแกน QR ใช้ apply ตัวเดียวกัน
 * ทุกครั้งที่สถานะเข้าหรือออกจาก NO_SHOW จะคำนวณบทลงโทษของผู้ค้าใหม่
 */
@Service
@RequiredArgsConstructor
public class AttendanceService {

    private static final List<Event.Status> MARKABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED,
            Event.Status.COMPLETED);

    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final UserAccountRepository userAccountRepository;
    private final PenaltyService penaltyService;

    /** ผู้จัดงานแก้สถานะของการจองหนึ่งรายการ ล็อกแถวการจองก่อนตรวจ */
    @Transactional
    public AttendanceItem mark(UUID organizerId, UUID eventId, UUID bookingId, Booking.Attendance status) {
        Event event = EventAccess.requireOwned(eventRepository.findById(eventId), organizerId);
        if (!MARKABLE.contains(event.getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event ไม่ได้เปิดอยู่ แก้สถานะการเข้าร่วมไม่ได้");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        if (status == Booking.Attendance.NO_SHOW) {
            LocalDate today = now.toLocalDate();
            if (event.getStartDate() == null || today.isBefore(event.getStartDate())) {
                throw new BusinessException(HttpStatus.CONFLICT, "งานยังไม่เริ่ม มาร์คไม่เข้าร่วมไม่ได้");
            }
        }
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getEvent().getId().equals(eventId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจองในงานนี้"));
        if (booking.getStatus() != Booking.Status.PAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ยังไม่ได้ชำระเงิน");
        }
        if (booking.getAttendanceStatus() == status) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้อยู่ในสถานะนี้แล้ว");
        }
        apply(booking, status, organizerId, now);
        return item(booking);
    }

    /**
     * เปลี่ยนสถานะการเข้าร่วม ผู้เรียกล็อกแถวการจองไว้แล้ว actorId เป็น null ได้เมื่อระบบทำเอง (ใช้ได้เฉพาะ NO_SHOW)
     */
    void apply(Booking booking, Booking.Attendance status, UUID actorId, LocalDateTime now) {
        Booking.Attendance before = booking.getAttendanceStatus();
        switch (status) {
            case ATTENDED -> {
                booking.setCheckedInAt(now);
                booking.setCheckedInBy(userAccountRepository.getReferenceById(actorId));
                booking.setNoShowAt(null);
            }
            case NO_SHOW -> {
                booking.setNoShowAt(now);
                booking.setCheckedInAt(null);
                booking.setCheckedInBy(null);
            }
            case EXCUSED -> {
                booking.setNoShowAt(null);
                booking.setCheckedInAt(null);
                booking.setCheckedInBy(null);
            }
        }
        booking.setAttendanceStatus(status);
        bookingRepository.saveAndFlush(booking);
        if (before == Booking.Attendance.NO_SHOW || status == Booking.Attendance.NO_SHOW) {
            penaltyService.recompute(booking.getVendor().getId(), now);
        }
    }

    static AttendanceItem item(Booking booking) {
        return new AttendanceItem(booking.getId(), booking.getVendor().getDisplayName(),
                booking.getZone().getName(), booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getProductCategory(), booking.getCheckedInAt() != null, booking.getCheckedInAt(),
                booking.getAttendanceStatus());
    }
}
