package com.event.backend.modules.penalty.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.account;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PenaltyServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    private final VendorPenaltyRepository penaltyRepository = mock(VendorPenaltyRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final PenaltyService service = new PenaltyService(penaltyRepository, bookingRepository,
            userAccountRepository, publisher);

    private final UserAccount vendor = account("vendor@example.com", "ผู้ค้า");
    private final UUID vendorId = vendor.getId();

    {
        when(userAccountRepository.findByIdForUpdate(vendorId)).thenReturn(Optional.of(vendor));
    }

    @Test
    void noNoShowMeansActiveAndNoNotice() {
        count(0);

        VendorPenalty row = service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
        assertThat(row.getNoShowCount()).isZero();
        verify(publisher, never()).publishEvent(any(PenaltyNotice.class));
        verify(penaltyRepository).save(row);
    }

    @Test
    void firstNoShowIsAWarningOnly() {
        count(1);

        VendorPenalty row = service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
        assertThat(row.getNoShowCount()).isEqualTo(1);
        assertThat(notice().type()).isEqualTo(PenaltyNotice.Type.WARNING);
        assertThat(notice().recipientEmail()).isEqualTo("vendor@example.com");
    }

    @Test
    void secondNoShowNeedsAppealBeforeBookingAgain() {
        existing(1);
        count(2);

        VendorPenalty row = service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.APPEAL_REQUIRED);
        assertThat(row.getBannedUntil()).isNull();
        assertThat(notice().type()).isEqualTo(PenaltyNotice.Type.APPEAL_REQUIRED);
    }

    @Test
    void secondNoShowAfterApprovedAppealStaysActive() {
        VendorPenalty row = existing(2);
        row.setAppealCleared(true);
        count(2);

        service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
        verify(publisher, never()).publishEvent(any(PenaltyNotice.class));
    }

    @Test
    void thirdNoShowBansForSixMonths() {
        existing(2);
        count(3);

        VendorPenalty row = service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.BANNED);
        assertThat(row.getBannedUntil()).isEqualTo(NOW.plusMonths(6));
        assertThat(notice().type()).isEqualTo(PenaltyNotice.Type.BANNED);
        assertThat(notice().bannedUntil()).isEqualTo(NOW.plusMonths(6));
        assertThat(PenaltyMailer.message(notice())).contains("14/06/2027");
    }

    @Test
    void banIsNotExtendedWhenRecomputedLater() {
        VendorPenalty row = existing(3);
        row.setStatus(VendorPenalty.Status.BANNED);
        row.setBannedUntil(NOW.plusMonths(2));
        count(3);

        service.recompute(vendorId, NOW);

        assertThat(row.getBannedUntil()).isEqualTo(NOW.plusMonths(2));
        verify(publisher, never()).publishEvent(any(PenaltyNotice.class));
    }

    @Test
    void organizerExcusingBringsPenaltyBackDown() {
        VendorPenalty row = existing(3);
        row.setStatus(VendorPenalty.Status.BANNED);
        row.setBannedUntil(NOW.plusMonths(5));
        count(2);

        service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.APPEAL_REQUIRED);
        assertThat(row.getBannedUntil()).isNull();

        count(1);
        service.recompute(vendorId, NOW);
        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);

        count(0);
        service.recompute(vendorId, NOW);
        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
        assertThat(row.getNoShowCount()).isZero();
    }

    @Test
    void droppingBelowTwoForgetsTheApprovedAppeal() {
        VendorPenalty row = existing(2);
        row.setAppealCleared(true);
        count(1);

        service.recompute(vendorId, NOW);

        assertThat(row.isAppealCleared()).isFalse();
        count(2);
        service.recompute(vendorId, NOW);
        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.APPEAL_REQUIRED);
    }

    @Test
    void sameCountAgainSendsNothing() {
        existing(1);
        count(1);

        service.recompute(vendorId, NOW);

        verify(publisher, never()).publishEvent(any(PenaltyNotice.class));
    }

    @Test
    void expiredBanOpensRightsAndRestartsCounting() {
        VendorPenalty row = existing(3);
        row.setStatus(VendorPenalty.Status.BANNED);
        row.setBannedUntil(NOW.minusDays(1));
        count(0);

        service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
        assertThat(row.getBannedUntil()).isNull();
        assertThat(row.getNoShowCount()).isZero();
        assertThat(row.getCountedSince()).isEqualTo(NOW.minusDays(1));
        ArgumentCaptor<LocalDateTime> since = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(bookingRepository).countNoShow(eq(vendorId), eq(Booking.Attendance.NO_SHOW), since.capture());
        assertThat(since.getValue()).isEqualTo(NOW.minusDays(1));
        assertThat(notice().type()).isEqualTo(PenaltyNotice.Type.BAN_LIFTED);
    }

    @Test
    void banEndingExactlyNowIsAlreadyOver() {
        VendorPenalty row = existing(3);
        row.setStatus(VendorPenalty.Status.BANNED);
        row.setBannedUntil(NOW);
        count(0);

        service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.ACTIVE);
    }

    @Test
    void banStillRunningIsKeptEvenWhenRecomputed() {
        VendorPenalty row = existing(3);
        row.setStatus(VendorPenalty.Status.BANNED);
        row.setBannedUntil(NOW.plusSeconds(1));
        count(3);

        service.recompute(vendorId, NOW);

        assertThat(row.getStatus()).isEqualTo(VendorPenalty.Status.BANNED);
        verify(publisher, never()).publishEvent(any(PenaltyNotice.class));
    }

    @Test
    void countsFromTheBeginningWhenNeverReset() {
        count(0);

        service.recompute(vendorId, NOW);

        ArgumentCaptor<LocalDateTime> since = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(bookingRepository).countNoShow(eq(vendorId), eq(Booking.Attendance.NO_SHOW), since.capture());
        assertThat(since.getValue()).isBefore(LocalDateTime.of(2000, 1, 1, 0, 0));
    }

    @Test
    void unknownVendorIsNotFound() {
        UUID unknown = UUID.randomUUID();
        when(userAccountRepository.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.recompute(unknown, NOW)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(penaltyRepository, never()).save(any());
    }

    @Test
    void lockTheVendorBeforeReadingTheCounter() {
        count(1);

        service.recompute(vendorId, NOW);

        var order = org.mockito.Mockito.inOrder(userAccountRepository, penaltyRepository, bookingRepository);
        order.verify(userAccountRepository).findByIdForUpdate(vendorId);
        order.verify(penaltyRepository).findByIdForUpdate(vendorId);
        order.verify(bookingRepository).countNoShow(eq(vendorId), any(), any());
    }

    @Test
    void noticeIsSentOncePerIncrease() {
        existing(0);
        count(1);
        service.recompute(vendorId, NOW);
        count(2);
        service.recompute(vendorId, NOW);
        count(3);
        service.recompute(vendorId, NOW);

        ArgumentCaptor<PenaltyNotice> sent = ArgumentCaptor.forClass(PenaltyNotice.class);
        verify(publisher, times(3)).publishEvent(sent.capture());
        assertThat(sent.getAllValues()).extracting(PenaltyNotice::type).containsExactly(
                PenaltyNotice.Type.WARNING, PenaltyNotice.Type.APPEAL_REQUIRED, PenaltyNotice.Type.BANNED);
    }

    private VendorPenalty existing(int noShowCount) {
        VendorPenalty row = new VendorPenalty(vendorId, NOW.minusDays(1));
        row.setNoShowCount(noShowCount);
        when(penaltyRepository.findByIdForUpdate(vendorId)).thenReturn(Optional.of(row));
        return row;
    }

    private void count(int value) {
        when(bookingRepository.countNoShow(eq(vendorId), eq(Booking.Attendance.NO_SHOW), any())).thenReturn(value);
    }

    private PenaltyNotice notice() {
        ArgumentCaptor<PenaltyNotice> captor = ArgumentCaptor.forClass(PenaltyNotice.class);
        verify(publisher, org.mockito.Mockito.atLeastOnce()).publishEvent(captor.capture());
        return captor.getValue();
    }
}
