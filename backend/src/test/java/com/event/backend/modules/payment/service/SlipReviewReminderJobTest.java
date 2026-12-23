package com.event.backend.modules.payment.service;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.common.mail.MailAlert;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.invoiceOf;
import static com.event.backend.modules.payment.PaymentFixture.pending;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SlipReviewReminderJobTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 10, 0);

    private final PaymentRepository paymentRepository = mock(PaymentRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final SlipReviewReminderJob job = new SlipReviewReminderJob(paymentRepository, userAccountRepository,
            publisher, TransactionOperations.withoutTransaction(), java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final Booking booking = billable(NOW.minusDays(10));
    private final Invoice invoice = invoiceOf(booking, NOW.plusDays(2));
    private final UserAccount admin = admin("admin@example.com");

    {
        when(userAccountRepository.findByRole(UserAccount.Role.ADMIN)).thenReturn(List.of(admin, admin("b@example.com")));
    }

    @Test
    void slipWaitingMoreThanADayRemindsTheOrganizerOnce() {
        Payment slip = candidate(NOW.minusDays(5));

        job.process(NOW);
        job.process(NOW.plusMinutes(10));

        assertThat(slip.getReviewerRemindedAt()).isEqualTo(NOW);
        assertThat(slip.getAdminNotifiedAt()).isNull();
        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(sent.capture());
        assertThat(((MailAlert) sent.getValue()).recipientEmail())
                .isEqualTo(booking.getEvent().getOrganizer().getEmail());
    }

    @Test
    void slipNotYetDueIsLeftAlone() {
        Payment slip = candidate(NOW.minusHours(2));

        job.process(NOW);

        assertThat(slip.getReviewerRemindedAt()).isNull();
        verifyNoInteractions(publisher);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void organizerRemindedAnotherBusinessDayAgoMakesAdminsHearOnceEach() {
        Payment slip = candidate(NOW.minusDays(8));
        slip.setReviewerRemindedAt(NOW.minusDays(5));

        job.process(NOW);

        assertThat(slip.getAdminNotifiedAt()).isEqualTo(NOW);
        verify(publisher, times(2)).publishEvent(any(MailAlert.class));
    }

    @Test
    void adminIsNotToldBeforeTheGraceDayEnds() {
        Payment slip = candidate(NOW.minusDays(8));
        slip.setReviewerRemindedAt(NOW.minusHours(3));

        job.process(NOW);

        assertThat(slip.getAdminNotifiedAt()).isNull();
        verifyNoInteractions(publisher);
    }

    @Test
    void slipReviewedMeanwhileOrOfAFinishedEventIsSkipped() {
        Payment reviewed = candidate(NOW.minusDays(5));
        reviewed.setStatus(Payment.Status.CONFIRMED);
        job.process(NOW);

        Payment ofClosedEvent = candidate(NOW.minusDays(5));
        booking.getEvent().setStatus(Event.Status.COMPLETED);
        job.process(NOW);

        assertThat(ofClosedEvent.getReviewerRemindedAt()).isNull();
        verifyNoInteractions(publisher);
    }

    @Test
    void oneFailingSlipDoesNotStopTheOthers() {
        Payment broken = candidate(NOW.minusDays(5));
        Payment good = pending(invoice, 2, "1500.00", NOW.minusDays(5));
        good.setId(UUID.randomUUID());
        when(paymentRepository.findIdAwaitingReviewAlert(any(), any(), any())).thenReturn(List.of(broken.getId(), good.getId()));
        when(paymentRepository.findByIdForUpdate(broken.getId())).thenThrow(new IllegalStateException("db down"));
        when(paymentRepository.findByIdForUpdate(good.getId())).thenReturn(Optional.of(good));

        job.process(NOW);

        assertThat(good.getReviewerRemindedAt()).isEqualTo(NOW);
    }

    private Payment candidate(LocalDateTime submittedAt) {
        Payment slip = pending(invoice, 1, "1500.00", submittedAt);
        slip.setId(UUID.randomUUID());
        when(paymentRepository.findIdAwaitingReviewAlert(any(), any(), any())).thenReturn(List.of(slip.getId()));
        when(paymentRepository.findByIdForUpdate(slip.getId())).thenReturn(Optional.of(slip));
        return slip;
    }

    private static UserAccount admin(String email) {
        UserAccount account = new UserAccount();
        account.setEmail(email);
        account.setDisplayName("Admin");
        return account;
    }
}
