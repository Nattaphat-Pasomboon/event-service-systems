package com.event.backend.modules.refund.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.refund.dto.RefundPage;
import com.event.backend.modules.refund.dto.RefundView;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.PNG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RefundServiceTest {

    private final RefundRepository repository = mock(RefundRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EncryptedFileStore fileStore = mock(EncryptedFileStore.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final RefundService service = new RefundService(repository, userAccountRepository, fileStore, publisher);
    private final RefundViewSlipService slipService = new RefundViewSlipService(repository, fileStore);

    private final Booking booking = billable(LocalDateTime.now().minusDays(10));
    private final UserAccount organizer = booking.getEvent().getOrganizer();
    private final Refund refund = new Refund();

    {
        refund.setId(UUID.randomUUID());
        refund.setBooking(booking);
        refund.setAmount(new BigDecimal("1500.00"));
        refund.setDueAt(LocalDateTime.now().plusDays(5));
        refund.setCreatedAt(LocalDateTime.now());
        when(repository.findByIdForUpdate(refund.getId())).thenReturn(Optional.of(refund));
        when(userAccountRepository.getReferenceById(organizer.getId())).thenReturn(organizer);
    }

    @Test
    void recordingRefundStoresSlipAndTellsTheVendor() {
        RefundView view = complete(organizer.getId(), PNG, "  โอนผ่านธนาคาร  ");

        assertThat(refund.getStatus()).isEqualTo(Refund.Status.REFUNDED);
        assertThat(refund.getRefundedAt()).isNotNull();
        assertThat(refund.getRefundedBy()).isSameAs(organizer);
        assertThat(refund.getNote()).isEqualTo("โอนผ่านธนาคาร");
        assertThat(refund.getSlipKey()).startsWith("refund-slip/booking/" + booking.getId() + "/").endsWith(".png");
        verify(fileStore).put(eq(refund.getSlipKey()), eq(PNG));
        assertThat(view.hasSlip()).isTrue();
        assertThat(view.overdue()).isFalse();
        ArgumentCaptor<RefundNotice> notice = ArgumentCaptor.forClass(RefundNotice.class);
        verify(publisher).publishEvent(notice.capture());
        assertThat(notice.getValue().type()).isEqualTo(RefundNotice.Type.REFUNDED);
        assertThat(notice.getValue().refundAmount()).isEqualByComparingTo("1500.00");
    }

    @Test
    void secondRecordingIsConflictAndStoresNothing() {
        refund.setStatus(Refund.Status.REFUNDED);

        assertStatus(HttpStatus.CONFLICT, () -> complete(organizer.getId(), PNG, null));
        verify(fileStore, never()).put(anyString(), any());
    }

    @Test
    void anotherOrganizerOrUnknownRefundIsNotFound() {
        assertStatus(HttpStatus.NOT_FOUND, () -> complete(UUID.randomUUID(), PNG, null));
        UUID unknown = UUID.randomUUID();
        when(repository.findByIdForUpdate(unknown)).thenReturn(Optional.empty());
        assertStatus(HttpStatus.NOT_FOUND,
                () -> service.complete(organizer.getId(), unknown, file(PNG), null));
        verifyNoInteractions(fileStore);
    }

    @Test
    void slipMustBeAnImageOrPdfAndNoteMustBeShort() {
        assertThatThrownBy(() -> complete(organizer.getId(), new byte[]{1, 2, 3}, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("JPG");
        assertThatThrownBy(() -> complete(organizer.getId(), new byte[0], null))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> complete(organizer.getId(), PNG, "ก".repeat(501)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("หมายเหตุ");
        verifyNoInteractions(fileStore);
        assertThat(refund.getStatus()).isEqualTo(Refund.Status.PENDING);
    }

    @Test
    void failedSaveRemovesTheUploadedSlip() {
        when(repository.saveAndFlush(refund)).thenThrow(new IllegalStateException("db"));

        assertThatThrownBy(() -> complete(organizer.getId(), PNG, null)).isInstanceOf(IllegalStateException.class);
        verify(fileStore).delete(startsWith("refund-slip/booking/"));
    }

    @Test
    void listMarksOnlyPendingPastDueAsOverdueAndChecksPaging() {
        refund.setDueAt(LocalDateTime.now().minusDays(1));
        when(repository.findByOrganizer(eq(organizer.getId()), eq(null), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(refund)));

        RefundPage page = service.list(organizer.getId(), null, null, 0, 20);

        assertThat(page.itemList()).singleElement().satisfies(item -> {
            assertThat(item.overdue()).isTrue();
            assertThat(item.hasSlip()).isFalse();
        });
        refund.setStatus(Refund.Status.REFUNDED);
        assertThat(service.list(organizer.getId(), null, null, 0, 20).itemList().get(0).overdue()).isFalse();
        for (int[] bad : new int[][]{{-1, 20}, {0, 0}, {0, 101}, {Integer.MAX_VALUE, 100}}) {
            assertThatThrownBy(() -> service.list(organizer.getId(), null, null, bad[0], bad[1]))
                    .isInstanceOf(BusinessException.class);
        }
    }

    @Test
    void vendorListsOwnRefunds() {
        UUID vendorId = booking.getVendor().getId();
        refund.setNote("จดภายใน");
        when(repository.findByVendor(eq(vendorId), eq(Refund.Status.PENDING), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(refund)));

        RefundPage page = service.listForVendor(vendorId, Refund.Status.PENDING, 0, 20);

        assertThat(page.itemList()).extracting(RefundView::id).containsExactly(refund.getId());
        assertThat(page.itemList().get(0).note()).isNull();
        when(repository.findByOrganizer(eq(organizer.getId()), eq(null), eq(null), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(refund)));
        assertThat(service.list(organizer.getId(), null, null, 0, 20).itemList().get(0).note())
                .isEqualTo("จดภายใน");
        assertThatThrownBy(() -> service.listForVendor(vendorId, null, 0, 101))
                .isInstanceOf(BusinessException.class);
    }

    // ---------- เปิดสลิป ----------

    @Test
    void slipOpensForOrganizerAndTheRefundedVendorOnly() {
        UUID vendorId = UUID.randomUUID();
        UUID organizerId = UUID.randomUUID();
        when(repository.findSlipAccess(refund.getId()))
                .thenReturn(Optional.of(new RefundRepository.SlipAccess("k", vendorId, organizerId)));
        when(fileStore.get("k")).thenReturn(PNG);

        assertThat(slipService.open(vendorId, refund.getId()).contentType()).isEqualTo("image/png");
        assertThat(slipService.open(organizerId, refund.getId()).content()).isEqualTo(PNG);
        assertStatus(HttpStatus.NOT_FOUND, () -> slipService.open(UUID.randomUUID(), refund.getId()));
    }

    @Test
    void slipIsNotFoundBeforeRefundIsRecorded() {
        UUID vendorId = UUID.randomUUID();
        when(repository.findSlipAccess(refund.getId()))
                .thenReturn(Optional.of(new RefundRepository.SlipAccess(null, vendorId, UUID.randomUUID())));

        assertStatus(HttpStatus.NOT_FOUND, () -> slipService.open(vendorId, refund.getId()));
        verifyNoInteractions(fileStore);
    }

    // ---------- อีเมล ----------

    @Test
    void mailTellsAmountDueDateAndReason() {
        MailService mail = mock(MailService.class);
        MailTemplateRenderer renderer = mock(MailTemplateRenderer.class);
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");
        RefundMailer mailer = new RefundMailer(mail, renderer);
        booking.getVendor().setEmail("vendor@example.com");
        RefundNotice cancelled = RefundNotice.of(RefundNotice.Type.EVENT_CANCELLED, booking,
                new BigDecimal("1500.00"), new BigDecimal("600.00"), LocalDateTime.of(2027, 1, 20, 9, 0), "น้ำท่วม");
        RefundNotice unpaid = RefundNotice.of(RefundNotice.Type.EVENT_CANCELLED, booking, null, null, null, "น้ำท่วม");

        assertThat(RefundMailer.message(cancelled)).contains("1500.00", "20/01/2027", "เต็มจำนวน");
        assertThat(RefundMailer.message(cancelled)).contains("600.00 บาท มาจากสลิปที่ยังรอ");
        assertThat(RefundMailer.message(unpaid)).contains("ไม่ต้องชำระเงิน");
        assertThat(RefundMailer.text(cancelled)).contains("เหตุผล: น้ำท่วม");
        mailer.send(cancelled);
        verify(mail).sendHtml(eq("vendor@example.com"), startsWith("งานถูกยกเลิก"), eq("<html/>"), anyString());

        doThrow(new MailSendException("down")).when(mail).sendHtml(anyString(), anyString(), anyString(), anyString());
        assertThatCode(() -> mailer.onNotice(cancelled)).doesNotThrowAnyException();
        assertThatThrownBy(() -> mailer.send(cancelled)).isInstanceOf(MailSendException.class);
    }

    private RefundView complete(UUID organizerId, byte[] content, String note) {
        return service.complete(organizerId, refund.getId(), file(content), note);
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "slip.png", "image/png", content);
    }

    private static void assertStatus(HttpStatus status, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
