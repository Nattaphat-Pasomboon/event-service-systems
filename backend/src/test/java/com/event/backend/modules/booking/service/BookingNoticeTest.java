package com.event.backend.modules.booking.service;

import com.event.backend.modules.booking.entity.Booking;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.event.backend.modules.booking.BookingFixture.approvedModeB;
import static com.event.backend.modules.booking.BookingFixture.boothOf;
import static com.event.backend.modules.booking.BookingFixture.pending;
import static org.assertj.core.api.Assertions.assertThat;

class BookingNoticeTest {

    @Test
    void overdueGoesToOrganizerAndResultGoesToVendor() {
        Booking booking = pending(LocalDateTime.of(2026, 12, 7, 10, 0));
        booking.setReason("เต็ม");

        assertThat(BookingNotice.of(BookingNotice.Type.REVIEW_OVERDUE, booking)).isEqualTo(new BookingNotice(
                BookingNotice.Type.REVIEW_OVERDUE, "organizer@example.com", "ผู้จัด", "ตลาดนัด", "EV-0001", "A",
                "เต็ม", "ผู้ค้า", LocalDate.of(2026, 12, 7), null, true));
        for (BookingNotice.Type type : new BookingNotice.Type[]{BookingNotice.Type.APPROVED,
                BookingNotice.Type.REJECTED, BookingNotice.Type.AUTO_CANCELLED}) {
            assertThat(BookingNotice.of(type, booking).recipientEmail()).isEqualTo("vendor@example.com");
        }
    }

    @Test
    void allocationNoticeCarriesBoothCodeToVendor() {
        Booking booking = approvedModeB(LocalDateTime.of(2026, 12, 7, 10, 0));
        booking.setBooth(boothOf(booking, "A05"));

        BookingNotice notice = BookingNotice.of(BookingNotice.Type.ALLOCATED, booking);

        assertThat(notice.boothCode()).isEqualTo("A05");
        assertThat(notice.recipientEmail()).isEqualTo("vendor@example.com");
    }

    @Test
    void eventWithoutOrganizerHasNoRecipient() {
        Booking booking = pending(LocalDateTime.of(2026, 12, 7, 10, 0));
        booking.getEvent().setOrganizer(null);

        assertThat(BookingNotice.of(BookingNotice.Type.REVIEW_OVERDUE, booking).recipientEmail()).isNull();
    }
}
