package com.event.backend.modules.booking;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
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
}
