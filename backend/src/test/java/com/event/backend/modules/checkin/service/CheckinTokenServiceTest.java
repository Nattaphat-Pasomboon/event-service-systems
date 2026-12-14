package com.event.backend.modules.checkin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.checkin.dto.CheckinTokenView;
import com.event.backend.modules.event.entity.Event;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CheckinTokenServiceTest {

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final CheckinTokenService service = new CheckinTokenService(bookingRepository);
    private final Booking booking = billable(LocalDateTime.now().minusDays(1));
    private final UUID vendorId = booking.getVendor().getId();

    {
        booking.setStatus(Booking.Status.PAID);
        booking.setCheckinTokenHash(CheckinToken.hash("old-token"));
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
    }

    @Test
    void reissuedTokenReplacesTheOldOne() {
        CheckinTokenView view = service.issue(vendorId, booking.getId());

        assertThat(view.bookingId()).isEqualTo(booking.getId());
        assertThat(booking.getCheckinTokenHash()).isEqualTo(CheckinToken.hash(view.token()))
                .isNotEqualTo(CheckinToken.hash("old-token"));
        assertThat(service.issue(vendorId, booking.getId()).token()).isNotEqualTo(view.token());
        verify(bookingRepository, times(2)).save(booking);
    }

    @Test
    void onlyTheVendorWhoOwnsTheBookingGetsOne() {
        assertThatThrownBy(() -> service.issue(UUID.randomUUID(), booking.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ไม่พบการจอง");
        assertThatThrownBy(() -> service.issue(vendorId, UUID.randomUUID()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ไม่พบการจอง");
    }

    @Test
    void refusedWhenNotPaidAlreadyCheckedInOrEventIsOver() {
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        assertThatThrownBy(() -> service.issue(vendorId, booking.getId())).hasMessageContaining("ชำระเงินแล้ว");

        booking.setStatus(Booking.Status.PAID);
        booking.setCheckedInAt(LocalDateTime.now());
        assertThatThrownBy(() -> service.issue(vendorId, booking.getId())).hasMessageContaining("เช็คอินแล้ว");

        booking.setCheckedInAt(null);
        booking.getEvent().setStatus(Event.Status.CANCELLED);
        assertThatThrownBy(() -> service.issue(vendorId, booking.getId())).hasMessageContaining("ยกเลิก");

        assertThat(booking.getCheckinTokenHash()).isEqualTo(CheckinToken.hash("old-token"));
        verify(bookingRepository, never()).save(any());
    }
}
