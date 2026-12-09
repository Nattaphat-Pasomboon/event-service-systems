package com.event.backend.modules.booking.service;

import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingPreferredBoothRepository;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static com.event.backend.modules.booking.BookingFixture.approvedModeB;
import static com.event.backend.modules.booking.BookingFixture.boothOf;
import static com.event.backend.modules.booking.BookingFixture.pending;
import static com.event.backend.modules.booking.BookingFixture.preferred;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingViewFactoryTest {

    private final VendorProfileRepository vendorRepository = mock(VendorProfileRepository.class);
    private final BookingPreferredBoothRepository preferredRepository = mock(BookingPreferredBoothRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final BookingViewFactory factory =
            new BookingViewFactory(vendorRepository, preferredRepository, bookingRepository);

    private final LocalDateTime now = LocalDateTime.now();

    @Test
    void preferredBoothKeepsPriorityAndSaysWhichCanBeAllocated() {
        Booking booking = approvedModeB(now);
        EventBooth free = boothOf(booking, "B01");
        EventBooth disabled = boothOf(booking, "B02");
        disabled.setStatus(EventBooth.Status.DISABLED);
        EventBooth held = boothOf(booking, "B03");
        when(preferredRepository.findByBooking_IdInOrderByPriority(List.of(booking.getId()))).thenReturn(List.of(
                preferred(booking, free, 1), preferred(booking, disabled, 2), preferred(booking, held, 3)));
        when(bookingRepository.findBoothIdHeld(anyCollection(), eq(Booking.OPEN_STATUS)))
                .thenReturn(List.of(held.getId()));
        shop(booking, "ร้านขนม");

        List<BookingView> result = factory.of(List.of(booking), now);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).vendor().shopName()).isEqualTo("ร้านขนม");
        assertThat(result.get(0).preferredBoothList())
                .extracting(BookingView.PreferredBooth::code, BookingView.PreferredBooth::available)
                .containsExactly(tuple("B01", true), tuple("B02", false), tuple("B03", false));
        verify(bookingRepository).findBoothIdHeld(Set.of(free.getId(), disabled.getId(), held.getId()),
                Booking.OPEN_STATUS);
    }

    @Test
    void preferredBoothIsNotAllocatableOnceBookingHasBooth() {
        Booking booking = approvedModeB(now);
        EventBooth chosen = boothOf(booking, "B01");
        booking.setBooth(chosen);
        when(preferredRepository.findByBooking_IdInOrderByPriority(anyCollection()))
                .thenReturn(List.of(preferred(booking, chosen, 1)));

        List<BookingView> result = factory.of(List.of(booking), now);

        assertThat(result.get(0).preferredBoothList())
                .extracting(BookingView.PreferredBooth::code, BookingView.PreferredBooth::available)
                .containsExactly(tuple("B01", false));
        verify(bookingRepository, never()).findBoothIdHeld(any(), any());
    }

    @Test
    void bookingWithoutPreferenceHasEmptyList() {
        Booking booking = pending(now);

        assertThat(factory.of(List.of(booking), now).get(0).preferredBoothList()).isEmpty();
        verify(bookingRepository, never()).findBoothIdHeld(any(), any());
    }

    @Test
    void preferenceStaysWithItsOwnBooking() {
        Booking first = approvedModeB(now);
        Booking second = approvedModeB(now);
        when(preferredRepository.findByBooking_IdInOrderByPriority(anyCollection())).thenReturn(List.of(
                preferred(first, boothOf(first, "B01"), 1), preferred(second, boothOf(second, "C01"), 1),
                preferred(first, boothOf(first, "B02"), 2)));

        List<BookingView> result = factory.of(List.of(first, second), now);

        assertThat(result.get(0).preferredBoothList()).extracting(BookingView.PreferredBooth::code)
                .containsExactly("B01", "B02");
        assertThat(result.get(1).preferredBoothList()).extracting(BookingView.PreferredBooth::code)
                .containsExactly("C01");
    }

    @Test
    void emptyListTouchesNothing() {
        assertThat(factory.of(List.of(), now)).isEmpty();

        verifyNoInteractions(vendorRepository, preferredRepository, bookingRepository);
    }

    private void shop(Booking booking, String name) {
        VendorProfile profile = new VendorProfile();
        profile.setUser(booking.getVendor());
        profile.setShopName(name);
        when(vendorRepository.findByUser_IdIn(List.of(booking.getVendor().getId()))).thenReturn(List.of(profile));
    }
}
