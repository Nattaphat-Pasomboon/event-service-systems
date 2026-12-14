package com.event.backend.modules.payment.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-", "app.no-show.cron=-"})
@Transactional
class PaymentRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);
    private static final List<Event.Status> PAYABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    @Autowired
    EntityManager entityManager;
    @Autowired
    PaymentRepository repository;
    @Autowired
    InvoiceRepository invoiceRepository;
    @Autowired
    BookingRepository bookingRepository;

    @Test
    void paymentKeepsAllColumnsAfterReload() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        UserAccount reviewer = account(UserAccount.Role.ORGANIZER);
        Payment payment = payment(invoice, 2, "1500.00");
        payment.setStatus(Payment.Status.REJECTED);
        payment.setVerifiedAmount(new BigDecimal("1000.00"));
        payment.setReviewedAt(NOW);
        payment.setReviewedBy(reviewer);
        payment.setRejectReason("ยอดไม่ครบ");
        repository.saveAndFlush(payment);
        entityManager.clear();

        Payment found = repository.findById(payment.getId()).orElseThrow();

        assertThat(found.getAttemptNo()).isEqualTo(2);
        assertThat(found.getAmount()).isEqualByComparingTo("1500.00");
        assertThat(found.getVerifiedAmount()).isEqualByComparingTo("1000.00");
        assertThat(found.getStatus()).isEqualTo(Payment.Status.REJECTED);
        assertThat(found.getReviewedAt()).isEqualTo(NOW);
        assertThat(found.getReviewedBy().getId()).isEqualTo(reviewer.getId());
        assertThat(found.getRejectReason()).isEqualTo("ยอดไม่ครบ");
        assertThat(found.getSlipKey()).isEqualTo(payment.getSlipKey());
        assertThat(found.getInvoice().getId()).isEqualTo(invoice.getId());
    }

    @Test
    void attemptNumberIsUniquePerInvoice() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        repository.saveAndFlush(reviewedRejected(invoice, 1));

        assertThatThrownBy(() -> repository.saveAndFlush(payment(invoice, 1, "100.00")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_payment_invoice_attempt");
    }

    @Test
    void attemptNumberMustBeOneToThree() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));

        for (int attempt : new int[]{0, 4}) {
            Payment bad = reviewedRejected(invoice, attempt);
            assertThatThrownBy(() -> repository.saveAndFlush(bad))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("chk_payment_attempt");
            // flush ที่ล้มเหลวทิ้งงานค้างไว้ใน session ถ้าไม่ล้างจะพยายามเขียนซ้ำในรอบถัดไป
            entityManager.clear();
        }
    }

    @Test
    void onlyOneSlipCanWaitForReviewPerInvoice() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        repository.saveAndFlush(payment(invoice, 1, "1500.00"));

        assertThatThrownBy(() -> repository.saveAndFlush(payment(invoice, 2, "1500.00")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_payment_pending_invoice");
    }

    @Test
    void newSlipCanWaitOnceTheOldOneIsReviewed() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        repository.saveAndFlush(reviewedRejected(invoice, 1));

        repository.saveAndFlush(payment(invoice, 2, "1500.00"));
        entityManager.clear();

        assertThat(repository.findByInvoice_IdOrderByAttemptNo(invoice.getId()))
                .extracting(Payment::getAttemptNo, Payment::getStatus)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, Payment.Status.REJECTED),
                        org.assertj.core.groups.Tuple.tuple(2, Payment.Status.PENDING));
    }

    @Test
    void differentInvoicesCanEachHaveAWaitingSlip() {
        repository.saveAndFlush(payment(invoice(booking(), NOW.plusDays(1)), 1, "1500.00"));
        repository.saveAndFlush(payment(invoice(booking(), NOW.plusDays(1)), 1, "1500.00"));
    }

    @Test
    void amountMustBePositive() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        Payment bad = payment(invoice, 1, "0.00");

        assertThatThrownBy(() -> repository.saveAndFlush(bad))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_payment_amount");
    }

    @Test
    void verifiedAmountCannotExceedDeclaredAmount() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        Payment bad = reviewedRejected(invoice, 1);
        bad.setVerifiedAmount(new BigDecimal("1500.01"));

        assertThatThrownBy(() -> repository.saveAndFlush(bad))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_payment_verified");
    }

    @Test
    void reviewedSlipNeedsReviewerTimeAndVerifiedAmount() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        UserAccount reviewer = account(UserAccount.Role.ORGANIZER);
        for (int missing = 0; missing < 3; missing++) {
            Payment bad = reviewedRejected(invoice, 1 + missing);
            bad.setReviewedBy(missing == 0 ? null : reviewer);
            bad.setReviewedAt(missing == 1 ? null : NOW);
            bad.setVerifiedAmount(missing == 2 ? null : BigDecimal.ZERO);
            assertThatThrownBy(() -> repository.saveAndFlush(bad))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("chk_payment_review");
            entityManager.clear();
        }
    }

    @Test
    void waitingSlipCannotCarryReviewData() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        Payment bad = payment(invoice, 1, "1500.00");
        bad.setReviewedAt(NOW);

        assertThatThrownBy(() -> repository.saveAndFlush(bad))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_payment_review");
    }

    @Test
    void rejectionNeedsReason() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        Payment bad = reviewedRejected(invoice, 1);
        bad.setRejectReason(null);

        assertThatThrownBy(() -> repository.saveAndFlush(bad))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_payment_reject");
    }

    @Test
    void confirmedSlipNeedsNoReason() {
        Invoice invoice = invoice(booking(), NOW.plusDays(1));
        Payment confirmed = reviewedRejected(invoice, 1);
        confirmed.setStatus(Payment.Status.CONFIRMED);
        confirmed.setRejectReason(null);
        confirmed.setVerifiedAmount(new BigDecimal("1500.00"));

        repository.saveAndFlush(confirmed);
    }

    @Test
    void paidBookingStillHoldsItsBoothAndVendorQuota() {
        Booking paid = booking();
        paid.setStatus(Booking.Status.PAID);
        entityManager.flush();

        Booking sameBooth = newBooking(paid.getEvent(), paid.getZone(), paid.getBooth(), account(UserAccount.Role.VENDOR));
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(sameBooth))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_booking_open_booth");
        entityManager.clear();

        Booking sameVendor = newBooking(paid.getEvent(), paid.getZone(), null, paid.getVendor());
        assertThatThrownBy(() -> bookingRepository.saveAndFlush(sameVendor))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_booking_open_vendor");
        assertThat(Booking.OPEN_STATUS).contains(Booking.Status.PAID);
    }

    @Test
    void cancelledBookingFreesItsBoothAfterPaymentWasMissed() {
        Booking cancelled = booking();
        cancelled.setStatus(Booking.Status.CANCELLED);
        entityManager.flush();

        bookingRepository.saveAndFlush(newBooking(cancelled.getEvent(), cancelled.getZone(), cancelled.getBooth(),
                account(UserAccount.Role.VENDOR)));
    }

    @Test
    void overdueCandidateIsUnpaidBookingPastInvoiceDueWithoutWaitingSlip() {
        Booking overdue = booking();
        invoice(overdue, NOW.minusHours(1));
        Booking notDue = booking();
        invoice(notDue, NOW.plusHours(1));
        Booking dueExactly = booking();
        invoice(dueExactly, NOW);
        Booking waiting = booking();
        repository.saveAndFlush(payment(invoice(waiting, NOW.minusDays(1)), 1, "1500.00"));
        Booking rejected = booking();
        repository.saveAndFlush(reviewedRejected(invoice(rejected, NOW.minusDays(1)), 1));
        Booking paid = booking();
        paid.setStatus(Booking.Status.PAID);
        invoice(paid, NOW.minusDays(1));
        Booking cancelled = booking();
        cancelled.setStatus(Booking.Status.CANCELLED);
        invoice(cancelled, NOW.minusDays(1));
        Booking noInvoice = booking();
        Booking completed = booking();
        completed.getEvent().setStatus(Event.Status.COMPLETED);
        invoice(completed, NOW.minusDays(1));
        entityManager.flush();

        List<UUID> found = bookingRepository.findIdPaymentOverdue(Booking.Status.AWAITING_PAYMENT, PAYABLE,
                Payment.Status.PENDING, NOW);

        assertThat(found).contains(overdue.getId(), rejected.getId())
                .doesNotContain(notDue.getId(), dueExactly.getId(), waiting.getId(), paid.getId(),
                        cancelled.getId(), noInvoice.getId(), completed.getId());
    }

    @Test
    void overdueCandidatesComeOldestDueFirst() {
        Booking newer = booking();
        invoice(newer, NOW.minusHours(2));
        Booking older = booking();
        invoice(older, NOW.minusDays(4));
        entityManager.flush();

        List<UUID> found = bookingRepository.findIdPaymentOverdue(Booking.Status.AWAITING_PAYMENT, PAYABLE,
                Payment.Status.PENDING, NOW);

        assertThat(found.indexOf(older.getId())).isLessThan(found.indexOf(newer.getId()));
        assertThat(found).contains(newer.getId(), older.getId());
    }

    @Test
    void slipAccessNamesVendorAndOrganizer() {
        Booking booking = booking();
        Payment payment = repository.saveAndFlush(payment(invoice(booking, NOW.plusDays(1)), 1, "1500.00"));
        entityManager.clear();

        PaymentRepository.SlipAccess access = repository.findSlipAccess(payment.getId()).orElseThrow();

        assertThat(access.slipKey()).isEqualTo(payment.getSlipKey());
        assertThat(access.vendorId()).isEqualTo(booking.getVendor().getId());
        assertThat(access.organizerId()).isEqualTo(booking.getEvent().getOrganizer().getId());
        assertThat(repository.findSlipAccess(UUID.randomUUID())).isEmpty();
    }

    @Test
    void lockedReadFindsThePayment() {
        Payment payment = repository.saveAndFlush(payment(invoice(booking(), NOW.plusDays(1)), 1, "1500.00"));

        assertThat(repository.findByIdForUpdate(payment.getId())).isPresent();
        assertThat(repository.findByIdForUpdate(UUID.randomUUID())).isEmpty();
    }

    @Test
    void invoiceLockedForShareAndLookupByBooking() {
        Booking booking = booking();
        Invoice invoice = invoice(booking, NOW.plusDays(1));

        assertThat(invoiceRepository.findByIdForShare(invoice.getId())).isPresent();
        assertThat(invoiceRepository.findByIdForShare(UUID.randomUUID())).isEmpty();
        assertThat(invoiceRepository.findByBooking_Id(booking.getId())).get().extracting(Invoice::getId)
                .isEqualTo(invoice.getId());
        assertThat(invoiceRepository.findByBooking_Id(UUID.randomUUID())).isEmpty();
    }

    @Test
    void organizerSeesOnlyOwnPaymentsFilteredByStatusNewestFirst() {
        Booking mine = booking();
        Invoice invoice = invoice(mine, NOW.plusDays(1));
        Payment old = reviewedRejected(invoice, 1);
        old.setSubmittedAt(NOW.minusDays(2));
        repository.saveAndFlush(old);
        Payment fresh = payment(invoice, 2, "1500.00");
        fresh.setSubmittedAt(NOW.minusHours(1));
        repository.saveAndFlush(fresh);
        Payment someoneElses = repository.saveAndFlush(payment(invoice(booking(), NOW.plusDays(1)), 1, "1500.00"));
        entityManager.clear();
        UUID organizerId = mine.getEvent().getOrganizer().getId();

        List<Payment> all = repository.findByOrganizer(organizerId, null, PageRequest.of(0, 10)).getContent();
        List<Payment> waiting = repository.findByOrganizer(organizerId, Payment.Status.PENDING, PageRequest.of(0, 10))
                .getContent();

        assertThat(all).extracting(Payment::getId).containsExactly(fresh.getId(), old.getId());
        assertThat(waiting).extracting(Payment::getId).containsExactly(fresh.getId());
        assertThat(all).extracting(Payment::getId).doesNotContain(someoneElses.getId());
        // กราฟที่ดึงไว้ทำให้อ่านต่อได้โดยไม่ต้องมี session
        assertThat(all.get(0).getInvoice().getBooking().getVendor().getDisplayName()).isNotNull();
        assertThat(all.get(0).getInvoice().getBooking().getZone().getName()).isEqualTo("A");
        assertThat(all.get(0).getInvoice().getBooking().getBooth().getCode()).isNotNull();
        assertThat(repository.findByOrganizer(organizerId, null, PageRequest.of(0, 1)).getTotalElements()).isEqualTo(2);
    }

    @Test
    void vendorSeesOnlyOwnPaymentsNewestFirstEvenWhenTheBookingWasCancelled() {
        Booking mine = booking();
        Invoice invoice = invoice(mine, NOW.plusDays(1));
        Payment old = reviewedRejected(invoice, 1);
        old.setSubmittedAt(NOW.minusDays(2));
        repository.saveAndFlush(old);
        Payment fresh = payment(invoice, 2, "1500.00");
        fresh.setSubmittedAt(NOW.minusHours(1));
        repository.saveAndFlush(fresh);
        mine.setStatus(Booking.Status.CANCELLED);
        entityManager.persist(mine);
        Payment someoneElses = repository.saveAndFlush(payment(invoice(booking(), NOW.plusDays(1)), 1, "1500.00"));
        entityManager.clear();

        var page = repository.findByVendor(mine.getVendor().getId(), PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Payment::getId).containsExactly(fresh.getId(), old.getId());
        assertThat(page.getContent()).extracting(Payment::getId).doesNotContain(someoneElses.getId());
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent().get(0).getInvoice().getBooking().getZone().getName()).isEqualTo("A");
    }

    @Test
    void historyOfSeveralInvoicesComesGroupedAndInAttemptOrder() {
        Invoice first = invoice(booking(), NOW.plusDays(1));
        Invoice second = invoice(booking(), NOW.plusDays(1));
        repository.saveAndFlush(reviewedRejected(first, 1));
        repository.saveAndFlush(payment(first, 2, "1500.00"));
        repository.saveAndFlush(payment(second, 1, "1500.00"));
        entityManager.clear();

        List<Payment> found = repository.findByInvoiceIdIn(List.of(first.getId(), second.getId()));

        assertThat(found).hasSize(3);
        assertThat(found.stream().filter(item -> item.getInvoice().getId().equals(first.getId()))
                .map(Payment::getAttemptNo)).containsExactly(1, 2);
    }

    private Payment payment(Invoice invoice, int attemptNo, String amount) {
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAttemptNo(attemptNo);
        payment.setAmount(new BigDecimal(amount));
        payment.setSlipKey("payment-slip/" + invoice.getId() + "/" + UUID.randomUUID() + ".png");
        payment.setSubmittedAt(NOW);
        return payment;
    }

    /** สลิปที่ถูกปฏิเสธและรับรองยอด 0 */
    private Payment reviewedRejected(Invoice invoice, int attemptNo) {
        Payment payment = payment(invoice, attemptNo, "1500.00");
        payment.setStatus(Payment.Status.REJECTED);
        payment.setVerifiedAmount(BigDecimal.ZERO);
        payment.setReviewedAt(NOW);
        payment.setReviewedBy(account(UserAccount.Role.ORGANIZER));
        payment.setRejectReason("ยอดไม่ตรง");
        return payment;
    }

    private Invoice invoice(Booking booking, LocalDateTime dueAt) {
        Invoice invoice = new Invoice();
        invoice.setNumber("INV-9" + UUID.randomUUID().toString().substring(0, 15));
        invoice.setBooking(booking);
        invoice.setIssuedBy(Invoice.IssuedBy.ORGANIZER);
        invoice.setIssuedAt(NOW.minusDays(3));
        invoice.setDueAt(dueAt);
        invoice.setSubtotal(new BigDecimal("1500.00"));
        invoice.setVatRate(BigDecimal.ZERO);
        invoice.setVatAmount(BigDecimal.ZERO);
        invoice.setTotal(new BigDecimal("1500.00"));
        return invoiceRepository.saveAndFlush(invoice);
    }

    /** การจองที่รอชำระเงิน มีบูธ ของผู้จัดงานและ Event ใหม่ */
    private Booking booking() {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setStatus(Event.Status.OPEN);
        event.setOrganizer(account(UserAccount.Role.ORGANIZER));
        entityManager.persist(event);
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode("A" + UUID.randomUUID().toString().substring(0, 4));
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        return newBooking(event, zone, booth, account(UserAccount.Role.VENDOR));
    }

    private Booking newBooking(Event event, EventZone zone, EventBooth booth, UserAccount vendor) {
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(vendor);
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        booking.setSubmittedAt(NOW.minusDays(5));
        booking.setDecidedAt(NOW.minusDays(4));
        entityManager.persist(booking);
        return booking;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("payment test");
        account.setCreatedAt(NOW);
        entityManager.persist(account);
        return account;
    }
}
