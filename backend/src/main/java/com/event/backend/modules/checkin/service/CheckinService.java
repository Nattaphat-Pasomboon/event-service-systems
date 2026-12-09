package com.event.backend.modules.checkin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.Attendance;
import com.event.backend.modules.checkin.dto.AttendanceItem;
import com.event.backend.modules.checkin.dto.CheckinRequest;
import com.event.backend.modules.checkin.dto.CheckinResult;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.service.EventAccess;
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
 * เช็คอินผู้ค้าวันงาน ทำได้เฉพาะการจองที่ชำระเงินแล้ว ภายในวันที่จัดงาน
 * ล็อกแถวการจองก่อนตรวจสถานะ สองเครื่องสแกนรหัสเดียวกันพร้อมกัน สำเร็จได้เครื่องเดียว
 */
@Service
@RequiredArgsConstructor
public class CheckinService {

    private static final List<Event.Status> OPEN_STATUS = List.of(Event.Status.OPEN, Event.Status.CLOSED);
    private static final String NOT_FOUND = "ไม่พบการจองในงานนี้";

    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final UserAccountRepository userAccountRepository;

    @Transactional
    public CheckinResult checkIn(UUID organizerId, UUID eventId, CheckinRequest form) {
        String token = form.qrToken() == null ? null : form.qrToken().strip();
        boolean byToken = token != null && !token.isEmpty();
        if (byToken == (form.bookingId() != null)) {
            throw new BusinessException("ต้องระบุ qrToken หรือ bookingId อย่างใดอย่างหนึ่ง");
        }
        Event event = EventAccess.requireOwned(eventRepository.findById(eventId), organizerId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        requireEventDay(event, now.toLocalDate());

        UUID bookingId = byToken
                ? bookingRepository.findIdByCheckinTokenHash(CheckinToken.hash(token), eventId)
                        .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจองจาก QR นี้ในงานนี้"))
                : form.bookingId();
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getEvent().getId().equals(eventId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND));
        if (booking.getStatus() != Booking.Status.PAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ยังไม่ได้ชำระเงิน เช็คอินไม่ได้");
        }
        if (booking.getCheckedInAt() != null) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้เช็คอินแล้ว");
        }
        booking.setCheckedInAt(now);
        booking.setCheckedInBy(userAccountRepository.getReferenceById(organizerId));
        bookingRepository.saveAndFlush(booking);

        return new CheckinResult(item(booking),
                bookingRepository.countByEvent_IdAndStatusAndCheckedInAtIsNotNull(eventId, Booking.Status.PAID),
                bookingRepository.countByEvent_IdAndStatus(eventId, Booking.Status.PAID));
    }

    /** จำนวนที่เช็คอินแล้ว / ทั้งหมด พร้อมรายการให้ติ๊กชื่อ ดูได้ทุกช่วงเวลา */
    @Transactional(readOnly = true)
    public Attendance attendance(UUID organizerId, UUID eventId) {
        EventAccess.requireOwned(eventRepository.findById(eventId), organizerId);
        List<AttendanceItem> itemList = bookingRepository.findAttendance(eventId, Booking.Status.PAID).stream()
                .map(CheckinService::item).toList();
        int checkedIn = (int) itemList.stream().filter(AttendanceItem::checkedIn).count();
        return new Attendance(checkedIn, itemList.size(), itemList);
    }

    private static void requireEventDay(Event event, LocalDate today) {
        if (!OPEN_STATUS.contains(event.getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event ไม่ได้เปิดอยู่ เช็คอินไม่ได้");
        }
        if (event.getStartDate() == null || event.getEndDate() == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event ยังไม่ได้กำหนดวันจัดงาน");
        }
        if (today.isBefore(event.getStartDate()) || today.isAfter(event.getEndDate())) {
            throw new BusinessException(HttpStatus.CONFLICT, "เช็คอินได้เฉพาะวันที่จัดงาน (%s ถึง %s)"
                    .formatted(event.getStartDate(), event.getEndDate()));
        }
    }

    private static AttendanceItem item(Booking booking) {
        return new AttendanceItem(booking.getId(), booking.getVendor().getDisplayName(),
                booking.getZone().getName(), booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getProductCategory(), booking.getCheckedInAt() != null, booking.getCheckedInAt());
    }
}
