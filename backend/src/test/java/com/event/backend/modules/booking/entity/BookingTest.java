package com.event.backend.modules.booking.entity;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 2026-12-07 เป็นวันจันทร์ */
class BookingTest {

    @Test
    void reviewIsDueInTwoBusinessDay() {
        assertThat(submitted(7, 10, 0).reviewDueAt()).isEqualTo(at(9, 10, 0));
        assertThat(submitted(11, 10, 0).reviewDueAt()).isEqualTo(at(15, 10, 0));
    }

    @Test
    void autoCancelIsOneBusinessDayAfterLateReminder() {
        Booking booking = submitted(7, 10, 0);
        booking.setRemindedAt(at(15, 8, 0));

        assertThat(booking.autoCancelAt()).isEqualTo(at(16, 8, 0));
    }

    @Test
    void invoiceIsDueThreeBusinessDayAfterApprovalInModeA() {
        Booking booking = submitted(7, 10, 0);
        booking.setDecidedAt(at(7, 10, 0));

        assertThat(booking.invoiceDueAt()).isEqualTo(at(10, 10, 0));
        booking.setDecidedAt(at(10, 10, 0));
        assertThat(booking.invoiceDueAt()).isEqualTo(at(15, 10, 0));
    }

    @Test
    void invoiceIsDueThreeBusinessDayAfterAllocationInModeB() {
        Booking booking = submitted(7, 10, 0);
        booking.setDecidedAt(at(7, 10, 0));
        booking.setAllocatedAt(at(9, 10, 0));

        assertThat(booking.invoiceDueAt()).isEqualTo(at(14, 10, 0));
    }

    @Test
    void invoiceAutoIssueIsOneBusinessDayAfterLateReminder() {
        Booking booking = submitted(7, 10, 0);
        booking.setDecidedAt(at(7, 10, 0));
        booking.setInvoiceRemindedAt(at(14, 8, 0));

        assertThat(booking.invoiceAutoIssueAt()).isEqualTo(at(15, 8, 0));
    }

    @Test
    void invoiceGraceDayIsNotShortenedByEarlyReminder() {
        Booking booking = submitted(7, 10, 0);
        booking.setDecidedAt(at(7, 10, 0));
        booking.setInvoiceRemindedAt(at(10, 10, 5));

        assertThat(booking.invoiceAutoIssueAt()).isEqualTo(at(11, 10, 5));
        booking.setInvoiceRemindedAt(at(9, 9, 0));
        assertThat(booking.invoiceAutoIssueAt()).isEqualTo(at(11, 10, 0));
    }

    @Test
    void reminderOnWeekendDoesNotShortenGraceDay() {
        Booking booking = submitted(9, 23, 55);
        booking.setRemindedAt(at(12, 0, 0));

        assertThat(booking.autoCancelAt()).isEqualTo(at(14, 23, 55));
    }

    private static Booking submitted(int day, int hour, int minute) {
        Booking booking = new Booking();
        booking.setSubmittedAt(at(day, hour, minute));
        return booking;
    }

    private static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 12, day, hour, minute);
    }
}
