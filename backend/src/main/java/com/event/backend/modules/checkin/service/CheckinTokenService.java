package com.event.backend.modules.checkin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.CheckinTokenView;
import com.event.backend.modules.event.entity.Event;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** ระบบเก็บแค่ค่าแฮชของรหัสเช็คอิน ผู้ค้าที่หารหัสในอีเมลไม่เจอจึงขอรหัสใหม่ได้ รหัสเดิมใช้ไม่ได้อีก */
@Service
@RequiredArgsConstructor
public class CheckinTokenService {

    private static final List<Event.Status> ACTIVE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    private final BookingRepository bookingRepository;

    // READ_COMMITTED เพราะต้องเห็นสถานะที่เพิ่งเปลี่ยนหลังได้ล็อก ไม่ใช่ snapshot เก่า
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CheckinTokenView issue(UUID vendorId, UUID bookingId) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getVendor().getId().equals(vendorId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจอง"));
        if (booking.getStatus() != Booking.Status.PAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "ขอรหัสเช็คอินได้เฉพาะการจองที่ชำระเงินแล้ว");
        }
        if (booking.getCheckedInAt() != null) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้เช็คอินแล้ว");
        }
        if (!ACTIVE.contains(booking.getEvent().getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว");
        }
        String token = CheckinToken.generate();
        booking.setCheckinTokenHash(CheckinToken.hash(token));
        bookingRepository.save(booking);
        return new CheckinTokenView(booking.getId(), token);
    }
}
