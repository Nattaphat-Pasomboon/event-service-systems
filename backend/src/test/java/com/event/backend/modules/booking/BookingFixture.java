package com.event.backend.modules.booking;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.entity.BookingPreferredBooth;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public final class BookingFixture {

    private BookingFixture() {
    }

    public static UserAccount account(String email, String name) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setEmail(email);
        account.setDisplayName(name);
        account.setPhone("0800000000");
        return account;
    }

    /** Event ที่เปิดจองแล้ว มีคำขอรอพิจารณาหนึ่งรายการในโซน A */
    public static Booking pending(LocalDateTime submittedAt) {
        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setCode("EV-0001");
        event.setName("ตลาดนัด");
        event.setStatus(Event.Status.OPEN);
        event.setOrganizer(account("organizer@example.com", "ผู้จัด"));
        EventZone zone = new EventZone();
        zone.setId(UUID.randomUUID());
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        Booking booking = new Booking();
        booking.setId(UUID.randomUUID());
        booking.setEvent(event);
        booking.setVendor(account("vendor@example.com", "ผู้ค้า"));
        booking.setZone(zone);
        booking.setProductCategory("อาหาร");
        booking.setProductDetail("ขนมไทย");
        booking.setSubmittedAt(submittedAt);
        return booking;
    }

    /** การจองโหมด B ที่อนุมัติแล้วและยังไม่จัดสรรบูธ */
    public static Booking approvedModeB(LocalDateTime submittedAt) {
        Booking booking = pending(submittedAt);
        booking.getEvent().setBookingMode(Event.BookingMode.MODE_B);
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        return booking;
    }

    /** การจองที่อนุมัติแล้วและมีบูธ พร้อมออกใบแจ้งหนี้ ราคาโซน 1500.00 */
    public static Booking billable(LocalDateTime decidedAt) {
        Booking booking = pending(decidedAt.minusDays(1));
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        booking.setDecidedAt(decidedAt);
        booking.setBooth(boothOf(booking, "A05"));
        return booking;
    }

    /** บูธเปิดใช้งานในโซนและ Event ของการจองนี้ */
    public static EventBooth boothOf(Booking booking, String code) {
        EventBooth booth = new EventBooth();
        booth.setId(UUID.randomUUID());
        booth.setEvent(booking.getEvent());
        booth.setZone(booking.getZone());
        booth.setCode(code);
        return booth;
    }

    public static BookingPreferredBooth preferred(Booking booking, EventBooth booth, int priority) {
        BookingPreferredBooth preferred = new BookingPreferredBooth();
        preferred.setBooking(booking);
        preferred.setBooth(booth);
        preferred.setPriority(priority);
        return preferred;
    }
}
