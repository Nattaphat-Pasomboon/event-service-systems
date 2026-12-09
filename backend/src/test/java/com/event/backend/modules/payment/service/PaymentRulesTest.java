package com.event.backend.modules.payment.service;

import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static com.event.backend.modules.booking.BookingFixture.account;
import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.invoiceOf;
import static com.event.backend.modules.payment.PaymentFixture.pending;
import static com.event.backend.modules.payment.PaymentFixture.rejected;
import static org.assertj.core.api.Assertions.assertThat;

class PaymentRulesTest {

    private static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 10, 10, 0);

    private final Booking booking = billable(DUE.minusDays(3));
    private final Invoice invoice = invoiceOf(booking, DUE);

    @Test
    void paidIsSumOfVerifiedAmountOnly() {
        Payment first = rejected(invoice, 1, "1000.00", "1000.00", DUE.minusDays(1), account("o@example.com", "o"));
        Payment second = rejected(invoice, 2, "300.00", "200.50", DUE.minusHours(5), account("o@example.com", "o"));
        Payment waiting = pending(invoice, 3, "999.00", DUE);

        assertThat(PaymentRules.paid(List.of(first, second, waiting))).isEqualByComparingTo("1200.50");
        assertThat(PaymentRules.paid(List.of(waiting))).isEqualByComparingTo("0");
        assertThat(PaymentRules.paid(List.of())).isEqualByComparingTo("0");
    }

    @Test
    void remainingNeverGoesBelowZero() {
        Payment over = rejected(invoice, 1, "2000.00", "2000.00", DUE.minusDays(1), account("o@example.com", "o"));
        Payment part = rejected(invoice, 1, "2000.00", "400.00", DUE.minusDays(1), account("o@example.com", "o"));

        assertThat(PaymentRules.remaining(invoice, List.of(part))).isEqualByComparingTo("1100.00");
        assertThat(PaymentRules.remaining(invoice, List.of(over))).isEqualByComparingTo("0");
        assertThat(PaymentRules.remaining(invoice, List.of())).isEqualByComparingTo("1500.00");
    }

    @Test
    void deadlineIsInvoiceDueWhenNothingWasRejected() {
        assertThat(PaymentRules.payDueAt(invoice, List.of())).isEqualTo(DUE);
        assertThat(PaymentRules.payDueAt(invoice, List.of(pending(invoice, 1, "1500.00", DUE.minusDays(1)))))
                .isEqualTo(DUE);
    }

    @Test
    void deadlineMovesToOneBusinessDayAfterRejectionWhenThatIsLater() {
        LocalDateTime rejectedAt = DUE.plusDays(2);
        Payment late = rejected(invoice, 1, "1500.00", "0.00", rejectedAt, account("o@example.com", "o"));

        assertThat(PaymentRules.payDueAt(invoice, List.of(late))).isEqualTo(BusinessDay.add(rejectedAt, 1));
    }

    @Test
    void deadlineStaysAtOriginalWhenRejectionWasEarly() {
        Payment early = rejected(invoice, 1, "1500.00", "0.00", DUE.minusDays(2), account("o@example.com", "o"));

        assertThat(PaymentRules.payDueAt(invoice, List.of(early))).isEqualTo(DUE);
    }

    @Test
    void deadlineFollowsTheLatestRejection() {
        Payment first = rejected(invoice, 1, "500.00", "0.00", DUE.plusDays(2), account("o@example.com", "o"));
        Payment second = rejected(invoice, 2, "500.00", "0.00", DUE.plusDays(5), account("o@example.com", "o"));

        assertThat(PaymentRules.payDueAt(invoice, List.of(first, second)))
                .isEqualTo(BusinessDay.add(DUE.plusDays(5), 1));
        assertThat(PaymentRules.payDueAt(invoice, List.of(second, first)))
                .isEqualTo(BusinessDay.add(DUE.plusDays(5), 1));
    }

    @Test
    void confirmedPaymentDoesNotMoveDeadline() {
        Payment confirmed = rejected(invoice, 1, "1500.00", "1500.00", DUE.plusDays(4), account("o@example.com", "o"));
        confirmed.setStatus(Payment.Status.CONFIRMED);

        assertThat(PaymentRules.payDueAt(invoice, List.of(confirmed))).isEqualTo(DUE);
    }
}
