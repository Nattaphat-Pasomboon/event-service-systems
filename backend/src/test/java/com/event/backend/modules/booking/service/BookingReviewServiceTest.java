package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.BookingDecision;
import com.event.backend.modules.booking.dto.BookingPage;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingPreferredBoothRepository;
import com.event.backend.modules.invoice.service.InvoiceService;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.pending;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingReviewServiceTest {

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20, Sort.by("submittedAt", "id"));

    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final EventRepository eventRepository = mock(EventRepository.class);
    private final VendorProfileRepository vendorRepository = mock(VendorProfileRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final InvoiceService invoiceService = mock(InvoiceService.class);
    private final BookingPreferredBoothRepository preferredRepository = mock(BookingPreferredBoothRepository.class);
    private final BookingReviewService service = new BookingReviewService(bookingRepository, eventRepository,
            new BookingViewFactory(vendorRepository, preferredRepository, bookingRepository), invoiceService,
            publisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

    @Test
    void listShowsShopProductAndDeadline() {
        Booking booking = stored(now);
        EventBooth booth = new EventBooth();
        booth.setCode("A01");
        booking.setBooth(booth);
        shop(booking, "ร้านขนม");
        listed(booking);

        BookingPage result = service.list(organizerOf(booking), booking.getEvent().getId(), null, false, 0, 20);

        assertThat(result.itemList()).containsExactly(new BookingView(booking.getId(),
                Booking.Status.PENDING_APPROVAL,
                new BookingView.Vendor("ร้านขนม", "ผู้ค้า", "vendor@example.com", "0800000000"),
                "อาหาร", "ขนมไทย", booking.getZone().getId(), "A", new BigDecimal("1500.00"), "A01", List.of(),
                now, booking.reviewDueAt(), false, null, null));
        assertThat(result.totalElement()).isEqualTo(1);
    }

    @Test
    void onlyPendingBookingPastDeadlineIsOverdue() {
        Booking late = stored(now.minusDays(30));
        Booking decided = pending(now.minusDays(30));
        decided.setEvent(late.getEvent());
        decided.setStatus(Booking.Status.REJECTED);
        listed(late, decided);

        assertThat(service.list(organizerOf(late), late.getEvent().getId(), null, false, 0, 20).itemList())
                .extracting(BookingView::overdue, BookingView::boothCode, view -> view.vendor().shopName())
                .containsExactly(tuple(true, null, null),
                        tuple(false, null, null));
    }

    @Test
    void listCanFilterByStatus() {
        Booking booking = stored(now);
        when(bookingRepository.findByEvent_IdAndStatus(booking.getEvent().getId(), Booking.Status.REJECTED,
                FIRST_PAGE)).thenReturn(new PageImpl<>(List.of()));

        service.list(organizerOf(booking), booking.getEvent().getId(), Booking.Status.REJECTED, false, 0, 20);

        verify(bookingRepository).findByEvent_IdAndStatus(booking.getEvent().getId(), Booking.Status.REJECTED,
                FIRST_PAGE);
        verify(bookingRepository, never()).findByEvent_Id(any(), any());
    }

    @Test
    void unallocatedListsApprovedBookingWithoutBooth() {
        Booking booking = stored(now);
        when(bookingRepository.findByEvent_IdAndStatusAndBoothIsNull(booking.getEvent().getId(),
                Booking.Status.AWAITING_PAYMENT, FIRST_PAGE)).thenReturn(new PageImpl<>(List.of(booking)));

        BookingPage result = service.list(organizerOf(booking), booking.getEvent().getId(), null, true, 0, 20);

        assertThat(result.itemList()).extracting(BookingView::id).containsExactly(booking.getId());
        verify(bookingRepository, never()).findByEvent_Id(any(), any());
        verify(bookingRepository, never()).findByEvent_IdAndStatus(any(), any(), any());
    }

    @Test
    void unallocatedAcceptsAwaitingPaymentStatusOnly() {
        Booking booking = stored(now);
        when(bookingRepository.findByEvent_IdAndStatusAndBoothIsNull(booking.getEvent().getId(),
                Booking.Status.AWAITING_PAYMENT, FIRST_PAGE)).thenReturn(new PageImpl<>(List.of()));

        service.list(organizerOf(booking), booking.getEvent().getId(), Booking.Status.AWAITING_PAYMENT, true, 0, 20);

        assertFailure(() -> service.list(organizerOf(booking), booking.getEvent().getId(),
                        Booking.Status.REJECTED, true, 0, 20),
                HttpStatus.BAD_REQUEST, "unallocated ใช้ร่วมกับ status อื่นนอกจาก AWAITING_PAYMENT ไม่ได้");
    }

    @Test
    void listOfSomeoneElseIsNotFound() {
        Booking booking = stored(now);

        assertFailure(() -> service.list(UUID.randomUUID(), booking.getEvent().getId(), null, false, 0, 20),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void invalidPageOrSizeIsRejected() {
        for (int[] value : new int[][]{{-1, 20}, {0, 0}, {0, 101}}) {
            assertFailure(() -> service.list(UUID.randomUUID(), UUID.randomUUID(), null, false, value[0], value[1]),
                    HttpStatus.BAD_REQUEST, "page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง 100");
        }
        assertFailure(() -> service.list(UUID.randomUUID(), UUID.randomUUID(), null, false, Integer.MAX_VALUE, 2),
                HttpStatus.BAD_REQUEST, "page มีค่ามากเกินไป");
    }

    @Test
    void approveMovesToAwaitingPaymentAndTellsVendor() {
        Booking booking = stored(now);
        shop(booking, "ร้านขนม");

        BookingView result = service.decide(organizerOf(booking), booking.getId(), approve(null));

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(booking.getDecidedAt()).isNotNull();
        assertThat(booking.getReason()).isNull();
        assertThat(result.status()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
        assertThat(result.vendor().shopName()).isEqualTo("ร้านขนม");
        verify(bookingRepository).save(booking);
        verify(publisher).publishEvent(BookingNotice.of(BookingNotice.Type.APPROVED, booking));
        verify(invoiceService).autoIssue(eq(booking), any());
    }

    @Test
    void rejectStoresTrimmedReason() {
        Booking booking = stored(now);

        service.decide(organizerOf(booking), booking.getId(), reject("  สินค้าไม่ตรงงาน "));

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.REJECTED);
        assertThat(booking.getReason()).isEqualTo("สินค้าไม่ตรงงาน");
        verify(publisher).publishEvent(BookingNotice.of(BookingNotice.Type.REJECTED, booking));
        verifyNoInteractions(invoiceService);
    }

    @Test
    void reasonMustMatchDecision() {
        assertFailure(() -> service.decide(UUID.randomUUID(), UUID.randomUUID(), reject(null)),
                HttpStatus.BAD_REQUEST, "การปฏิเสธต้องระบุเหตุผล");
        assertFailure(() -> service.decide(UUID.randomUUID(), UUID.randomUUID(), reject("   ")),
                HttpStatus.BAD_REQUEST, "การปฏิเสธต้องระบุเหตุผล");
        assertFailure(() -> service.decide(UUID.randomUUID(), UUID.randomUUID(), approve("ok")),
                HttpStatus.BAD_REQUEST, "การอนุมัติไม่ต้องระบุเหตุผล");
        verifyNoInteractions(bookingRepository, publisher);
    }

    @Test
    void bookingOfSomeoneElseIsNotFound() {
        Booking booking = stored(now);

        assertFailure(() -> service.decide(UUID.randomUUID(), booking.getId(), approve(null)),
                HttpStatus.NOT_FOUND, "ไม่พบการจอง");
        assertNothingChanged(booking, Booking.Status.PENDING_APPROVAL);
    }

    @Test
    void decidedBookingCannotBeDecidedAgain() {
        Booking booking = stored(now);
        booking.setStatus(Booking.Status.CANCELLED);

        assertFailure(() -> service.decide(organizerOf(booking), booking.getId(), approve(null)),
                HttpStatus.CONFLICT, "การจองนี้ไม่ได้อยู่ระหว่างรอพิจารณา");
        assertNothingChanged(booking, Booking.Status.CANCELLED);
    }

    @Test
    void cancelledEventTakesNoDecision() {
        Booking booking = stored(now);
        booking.getEvent().setStatus(Event.Status.CANCELLED);

        assertFailure(() -> service.decide(organizerOf(booking), booking.getId(), approve(null)),
                HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว พิจารณาการจองไม่ได้");
        assertNothingChanged(booking, Booking.Status.PENDING_APPROVAL);
    }

    @Test
    void suspendedVendorCanOnlyBeRejected() {
        Booking booking = stored(now);
        booking.getEvent().setStatus(Event.Status.CLOSED);
        booking.getVendor().setStatus(UserAccount.Status.SUSPENDED);

        assertFailure(() -> service.decide(organizerOf(booking), booking.getId(), approve(null)),
                HttpStatus.CONFLICT, "อนุมัติไม่ได้ บัญชีผู้ค้าถูกระงับอยู่");
        assertNothingChanged(booking, Booking.Status.PENDING_APPROVAL);

        service.decide(organizerOf(booking), booking.getId(), reject("บัญชีถูกระงับ"));
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.REJECTED);
    }

    @Test
    void endedEventCanOnlyBeRejected() {
        Booking booking = stored(now);
        booking.getEvent().setEndDate(now.toLocalDate().minusDays(1));

        assertFailure(() -> service.decide(organizerOf(booking), booking.getId(), approve(null)),
                HttpStatus.CONFLICT, "อนุมัติไม่ได้ งานจบไปแล้ว");
        assertNothingChanged(booking, Booking.Status.PENDING_APPROVAL);

        service.decide(organizerOf(booking), booking.getId(), reject("งานจบแล้ว"));
        assertThat(booking.getStatus()).isEqualTo(Booking.Status.REJECTED);
    }

    @Test
    void lastDayOfEventStillAllowsApproval() {
        Booking booking = stored(now);
        booking.getEvent().setEndDate(now.toLocalDate());

        service.decide(organizerOf(booking), booking.getId(), approve(null));

        assertThat(booking.getStatus()).isEqualTo(Booking.Status.AWAITING_PAYMENT);
    }

    private void assertNothingChanged(Booking booking, Booking.Status status) {
        assertThat(booking.getStatus()).isEqualTo(status);
        verify(bookingRepository, never()).save(any());
        verifyNoInteractions(publisher);
    }

    private Booking stored(LocalDateTime submittedAt) {
        Booking booking = pending(submittedAt);
        when(bookingRepository.findByIdForUpdate(booking.getId())).thenReturn(Optional.of(booking));
        when(eventRepository.findWithOrganizerById(booking.getEvent().getId()))
                .thenReturn(Optional.of(booking.getEvent()));
        return booking;
    }

    private void listed(Booking... booking) {
        when(bookingRepository.findByEvent_Id(booking[0].getEvent().getId(), FIRST_PAGE))
                .thenReturn(new PageImpl<>(List.of(booking)));
    }

    private void shop(Booking booking, String name) {
        VendorProfile profile = new VendorProfile();
        profile.setUser(booking.getVendor());
        profile.setShopName(name);
        when(vendorRepository.findByUser_IdIn(List.of(booking.getVendor().getId()))).thenReturn(List.of(profile));
    }

    private static UUID organizerOf(Booking booking) {
        return booking.getEvent().getOrganizer().getId();
    }

    private static BookingDecision approve(String reason) {
        return new BookingDecision(BookingDecision.Decision.APPROVE, reason);
    }

    private static BookingDecision reject(String reason) {
        return new BookingDecision(BookingDecision.Decision.REJECT, reason);
    }

    private static void assertFailure(ThrowingCallable action, HttpStatus status, String message) {
        assertThatThrownBy(action)
                .hasMessage(message)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
