package com.event.backend.modules.payment.service;

import com.event.backend.common.mail.MailService;
import com.event.backend.common.mail.MailTemplateRenderer;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import static com.event.backend.modules.booking.BookingFixture.billable;
import static com.event.backend.modules.payment.PaymentFixture.invoiceOf;
import static com.event.backend.modules.payment.PaymentFixture.pending;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentMailerTest {

    private static final LocalDateTime DUE = LocalDateTime.of(2026, 12, 15, 9, 30);

    private final MailService mailService = mock(MailService.class);
    private final MailTemplateRenderer renderer = mock(MailTemplateRenderer.class);
    private final PaymentMailer mailer = new PaymentMailer(mailService, renderer);

    private final Booking booking = billable(DUE.minusDays(5));
    private final Invoice invoice = invoiceOf(booking, DUE);

    @Test
    void submittedMessageTellsOrganizerWhichSlipIsWaiting() {
        assertThat(PaymentMailer.message(submitted()))
                .contains("ผู้ค้า", "ครั้งที่ 1", "1500.00 บาท", "โซน A", "EV-0001", "บูธ A05", "รอคุณตรวจสอบ");
        assertThat(PaymentMailer.text(submitted())).startsWith("เรียนคุณผู้จัด");
    }

    @Test
    void confirmedMessageSaysBookingIsComplete() {
        assertThat(PaymentMailer.message(PaymentNotice.confirmed(booking, confirmedSlip())))
                .contains("ยืนยันการชำระเงิน", "เสร็จสมบูรณ์", "บูธ A05");
    }

    @Test
    void confirmedMessageCarriesCheckinTokenOnlyWhenThereIsOne() {
        assertThat(PaymentMailer.message(PaymentNotice.confirmed(booking, confirmedSlip(), "tok-123")))
                .contains("รหัสเช็คอิน", "tok-123");
        assertThat(PaymentMailer.message(PaymentNotice.confirmed(booking, confirmedSlip()))).doesNotContain("รหัสเช็คอิน");
        assertThat(PaymentMailer.text(PaymentNotice.confirmed(booking, confirmedSlip(), "tok-123")))
                .contains("tok-123");
    }

    @Test
    void rejectedMessageHasRemainingAmountNewDeadlineAndReason() {
        PaymentNotice notice = rejectedNotice();

        assertThat(PaymentMailer.message(notice))
                .contains("ครั้งที่ 1", "ไม่ผ่าน", "1500.00 บาท", "15/12/2026 09:30");
        assertThat(PaymentMailer.text(notice)).contains("\nเหตุผล: รูปไม่ชัด");
    }

    @Test
    void cancelledMessageHasDetailWhenGiven() {
        assertThat(PaymentMailer.message(PaymentNotice.cancelled(booking, "เหตุผลที่สลิปล่าสุดไม่ผ่าน: ปลอม")))
                .contains("ถูกยกเลิก", "เหตุผลที่สลิปล่าสุดไม่ผ่าน: ปลอม");
        assertThat(PaymentMailer.message(PaymentNotice.cancelled(booking, ""))).endsWith("ถูกยกเลิก");
        assertThat(PaymentMailer.message(PaymentNotice.cancelled(booking, null))).endsWith("ถูกยกเลิก");
    }

    @Test
    void everyTypeHasItsOwnTitle() {
        assertThat(PaymentNotice.Type.values()).extracting(PaymentMailer::title).doesNotHaveDuplicates();
    }

    @Test
    void noticesGoToTheRightPerson() {
        assertThat(submitted().recipientEmail()).isEqualTo("organizer@example.com");
        assertThat(PaymentNotice.confirmed(booking, confirmedSlip()).recipientEmail()).isEqualTo("vendor@example.com");
        assertThat(rejectedNotice().recipientEmail()).isEqualTo("vendor@example.com");
        assertThat(PaymentNotice.cancelled(booking, "").recipientEmail()).isEqualTo("vendor@example.com");
    }

    @Test
    void sendsHtmlAndTextToRecipient() {
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");

        mailer.send(submitted());

        verify(mailService).sendHtml(eq("organizer@example.com"), anyString(), eq("<html/>"), anyString());
    }

    @SuppressWarnings("unchecked")
    @Test
    void reasonIsShownOnlyOnRejection() {
        ArgumentCaptor<Map<String, Object>> model = ArgumentCaptor.forClass(Map.class);
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");

        mailer.send(rejectedNotice());
        mailer.send(PaymentNotice.cancelled(booking, "เหตุผลที่สลิปล่าสุดไม่ผ่าน: ปลอม"));

        verify(renderer, org.mockito.Mockito.times(2)).render(anyString(), model.capture());
        assertThat(model.getAllValues().get(0)).containsEntry("reason", "รูปไม่ชัด");
        assertThat(model.getAllValues().get(1)).containsEntry("reason", "");
    }

    @Test
    void expiredNoticeSaysTheBookingExpiredNotThatItWasCancelled() {
        PaymentNotice notice = PaymentNotice.expired(booking, null);

        assertThat(PaymentMailer.title(notice.type())).isEqualTo("การจองหมดอายุ");
        assertThat(PaymentMailer.message(notice)).contains("หมดอายุ").contains("เลยกำหนดชำระเงิน")
                .doesNotContain("ยกเลิก");
    }

    @Test
    void expiredNoticeTellsTheVendorAboutTheRefund() {
        com.event.backend.modules.refund.entity.Refund refund = new com.event.backend.modules.refund.entity.Refund();
        refund.setAmount(new java.math.BigDecimal("500.00"));
        refund.setDueAt(java.time.LocalDateTime.of(2026, 12, 21, 10, 0));

        assertThat(PaymentMailer.message(PaymentNotice.expired(booking, refund))).contains("คืนเงิน 500.00 บาท");
    }

    @Test
    void skipsWhenRecipientHasNoEmail() {
        booking.getVendor().setEmail(null);

        mailer.onNotice(PaymentNotice.confirmed(booking, confirmedSlip()));

        verifyNoInteractions(mailService);
    }

    @Test
    void sendThrowsSoCallersKnowTheMailFailed() {
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");
        doThrow(new MailSendException("smtp down")).when(mailService).sendHtml(anyString(), anyString(), anyString(), anyString());

        assertThatThrownBy(() -> mailer.send(submitted())).isInstanceOf(MailSendException.class);
    }

    @Test
    void failedMailAfterCommitIsOnlyLogged() {
        when(renderer.render(anyString(), anyMap())).thenReturn("<html/>");
        doThrow(new MailSendException("smtp down")).when(mailService).sendHtml(anyString(), anyString(), anyString(), anyString());

        assertThatCode(() -> mailer.onNotice(submitted())).doesNotThrowAnyException();
    }

    private PaymentNotice submitted() {
        return PaymentNotice.submitted(booking, pending(invoice, 1, "1500.00", DUE.minusDays(1)));
    }

    private Payment confirmedSlip() {
        Payment slip = pending(invoice, 1, "1500.00", DUE.minusDays(1));
        slip.setVerifiedAmount(new BigDecimal("1500.00"));
        return slip;
    }

    private PaymentNotice rejectedNotice() {
        Payment slip = pending(invoice, 1, "1500.00", DUE.minusDays(1));
        slip.setRejectReason("รูปไม่ชัด");
        return PaymentNotice.rejected(booking, slip, new BigDecimal("1500.00"), DUE);
    }
}
