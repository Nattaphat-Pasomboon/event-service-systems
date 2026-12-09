package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.invoice.service.InvoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** จัดสรรบูธโหมด B หลังอนุมัติ ผู้จัดงานเลือกบูธใดในโซนที่ผู้ค้าเลือกก็ได้ บูธที่ผู้ค้าอยากได้เป็นแค่ข้อมูลประกอบ */
@Service
@RequiredArgsConstructor
public class BookingAllocationService {

    private static final String BOOTH_HELD = "บูธนี้มีการจองอื่นถืออยู่แล้ว";

    private final BookingRepository bookingRepository;
    private final EventBoothRepository boothRepository;
    private final BookingViewFactory viewFactory;
    private final InvoiceService invoiceService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public BookingView allocate(UUID organizerId, UUID bookingId, UUID boothId) {
        Booking booking = BookingAccess.requireOwned(bookingRepository.findByIdForUpdate(bookingId), organizerId);
        Event event = booking.getEvent();
        if (event.getBookingMode() != Event.BookingMode.MODE_B) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event นี้ไม่ใช่โหมด B จัดสรรบูธไม่ได้");
        }
        if (booking.getStatus() != Booking.Status.AWAITING_PAYMENT) {
            throw new BusinessException(HttpStatus.CONFLICT, "จัดสรรบูธได้เฉพาะการจองที่อนุมัติแล้ว");
        }
        if (booking.getBooth() != null) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้จัดสรรบูธแล้ว");
        }
        if (event.getStatus() != Event.Status.OPEN && event.getStatus() != Event.Status.CLOSED) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว จัดสรรบูธไม่ได้");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        // ยังไม่มีขั้นตอนเปลี่ยน Event เป็น COMPLETED จึงต้องดูวันสิ้นสุดด้วย
        LocalDate endDate = event.getEndDate();
        if (endDate != null && endDate.isBefore(now.toLocalDate())) {
            throw new BusinessException(HttpStatus.CONFLICT, "จัดสรรบูธไม่ได้ งานจบไปแล้ว");
        }

        EventBooth booth = boothRepository.findById(boothId)
                .filter(found -> found.getEvent().getId().equals(event.getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบูธ"));
        if (booth.getZone() == null || !booth.getZone().getId().equals(booking.getZone().getId())) {
            throw new BusinessException("บูธไม่อยู่ในโซนที่ผู้ค้าเลือก");
        }
        if (booth.getStatus() != EventBooth.Status.AVAILABLE) {
            throw new BusinessException(HttpStatus.CONFLICT, "บูธนี้ปิดใช้งานอยู่");
        }
        if (bookingRepository.existsByBooth_IdAndStatusIn(boothId, Booking.OPEN_STATUS)) {
            throw new BusinessException(HttpStatus.CONFLICT, BOOTH_HELD);
        }

        booking.setBooth(booth);
        booking.setAllocatedAt(now);
        try {
            bookingRepository.saveAndFlush(booking);
        } catch (DataIntegrityViolationException raced) {
            // การตรวจข้างบนอ่านจากภาพเก่าของ transaction สองคำขอพร้อมกันจึงผ่านทั้งคู่ ตัวตัดสินคือ unique key ในฐานข้อมูล
            throw new BusinessException(HttpStatus.CONFLICT, BOOTH_HELD);
        }
        eventPublisher.publishEvent(BookingNotice.of(BookingNotice.Type.ALLOCATED, booking));
        invoiceService.autoIssue(booking, now);
        return viewFactory.of(List.of(booking), now).get(0);
    }
}
