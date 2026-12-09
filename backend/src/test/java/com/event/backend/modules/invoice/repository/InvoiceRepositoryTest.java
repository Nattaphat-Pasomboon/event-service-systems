package com.event.backend.modules.invoice.repository;

import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-", "app.no-show.cron=-"})
@Transactional
class InvoiceRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);
    private static final List<Event.Status> BILLABLE = List.of(Event.Status.OPEN, Event.Status.CLOSED);

    @Autowired
    EntityManager entityManager;
    @Autowired
    InvoiceRepository repository;
    @Autowired
    InvoiceSequenceRepository sequenceRepository;
    @Autowired
    OrganizerProfileRepository profileRepository;
    @Autowired
    BookingRepository bookingRepository;

    @Test
    void invoiceKeepsAmountsAndSnapshotAfterReload() {
        Invoice invoice = invoice(billable(Event.InvoiceMode.MANUAL, 5), "INV-2999-0001");
        invoice.setSellerVatRegistered(true);
        invoice.setSellerTaxId("1234567890123");
        invoice.setVatRate(new BigDecimal("7.00"));
        invoice.setVatAmount(new BigDecimal("105.00"));
        invoice.setTotal(new BigDecimal("1605.00"));
        repository.saveAndFlush(invoice);
        entityManager.clear();

        Invoice found = repository.findById(invoice.getId()).orElseThrow();

        assertThat(found.getNumber()).isEqualTo("INV-2999-0001");
        assertThat(found.getSubtotal()).isEqualByComparingTo("1500.00");
        assertThat(found.getVatRate()).isEqualByComparingTo("7.00");
        assertThat(found.getVatAmount()).isEqualByComparingTo("105.00");
        assertThat(found.getTotal()).isEqualByComparingTo("1605.00");
        assertThat(found.getSellerTaxId()).isEqualTo("1234567890123");
        assertThat(found.getIssuedBy()).isEqualTo(Invoice.IssuedBy.AUTO);
        assertThat(repository.existsByBooking_Id(found.getBooking().getId())).isTrue();
    }

    @Test
    void invoiceNumberIsUnique() {
        repository.saveAndFlush(invoice(billable(Event.InvoiceMode.MANUAL, 5), "INV-2999-0001"));
        Invoice same = invoice(billable(Event.InvoiceMode.MANUAL, 5), "INV-2999-0001");

        assertThatThrownBy(() -> repository.saveAndFlush(same))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_invoice_number");
    }

    @Test
    void bookingHasOneInvoiceOnly() {
        Booking booking = billable(Event.InvoiceMode.MANUAL, 5);
        repository.saveAndFlush(invoice(booking, "INV-2999-0001"));
        Invoice second = invoice(booking, "INV-2999-0002");

        assertThatThrownBy(() -> repository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_invoice_booking");
    }

    @Test
    void sequenceCountsUpPerYear() {
        assertThat(sequenceRepository.next(2998)).isEqualTo(1);
        assertThat(sequenceRepository.next(2998)).isEqualTo(2);
        assertThat(sequenceRepository.next(2998)).isEqualTo(3);
        assertThat(sequenceRepository.next(2999)).isEqualTo(1);
    }

    @Test
    void vatRegistrationNeedsTaxIdInDatabaseToo() {
        UserAccount organizer = account(UserAccount.Role.ORGANIZER);
        OrganizerProfile profile = new OrganizerProfile(organizer.getId());
        profile.setVatRegistered(true);

        assertThatThrownBy(() -> profileRepository.saveAndFlush(profile))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_organizer_profile_vat");
    }

    @Test
    void profileOfNonVatOrganizerNeedsNoTaxId() {
        UserAccount organizer = account(UserAccount.Role.ORGANIZER);
        profileRepository.saveAndFlush(new OrganizerProfile(organizer.getId()));
        entityManager.clear();

        OrganizerProfile found = profileRepository.findById(organizer.getId()).orElseThrow();

        assertThat(found.isVatRegistered()).isFalse();
        assertThat(found.getTaxId()).isNull();
    }

    @Test
    void invoiceModeAndNewBookingColumnsAreStored() {
        Booking booking = billable(Event.InvoiceMode.AUTO, 5);
        booking.setAllocatedAt(NOW.minusDays(1));
        booking.setInvoiceRemindedAt(NOW);
        booking.setInvoiceWarningFailedAt(NOW.minusHours(1));
        entityManager.flush();
        entityManager.clear();

        Booking found = bookingRepository.findById(booking.getId()).orElseThrow();

        assertThat(found.getEvent().getInvoiceMode()).isEqualTo(Event.InvoiceMode.AUTO);
        assertThat(found.getAllocatedAt()).isEqualTo(NOW.minusDays(1));
        assertThat(found.getInvoiceRemindedAt()).isEqualTo(NOW);
        assertThat(found.getInvoiceWarningFailedAt()).isEqualTo(NOW.minusHours(1));
    }

    @Test
    void eventWithoutChoiceIssuesManually() {
        assertThat(billable(Event.InvoiceMode.MANUAL, 5).getEvent().getInvoiceMode())
                .isEqualTo(Event.InvoiceMode.MANUAL);
        Event event = new Event();
        assertThat(event.getInvoiceMode()).isEqualTo(Event.InvoiceMode.MANUAL);
    }

    @Test
    void overdueCandidateIsOldApprovedBookingWithBoothAndNoInvoice() {
        Booking old = billable(Event.InvoiceMode.MANUAL, 5);
        Booking withInvoice = billable(Event.InvoiceMode.MANUAL, 5);
        repository.saveAndFlush(invoice(withInvoice, "INV-2999-0001"));
        Booking auto = billable(Event.InvoiceMode.AUTO, 5);
        Booking noBooth = billable(Event.InvoiceMode.MANUAL, 5);
        noBooth.setBooth(null);
        Booking recent = billable(Event.InvoiceMode.MANUAL, 2);
        Booking pending = billable(Event.InvoiceMode.MANUAL, 5);
        pending.setStatus(Booking.Status.PENDING_APPROVAL);
        Booking completed = billable(Event.InvoiceMode.MANUAL, 5);
        completed.getEvent().setStatus(Event.Status.COMPLETED);
        Booking allocatedRecently = billable(Event.InvoiceMode.MANUAL, 5);
        allocatedRecently.setAllocatedAt(NOW.minusDays(1));
        Booking allocatedLongAgo = billable(Event.InvoiceMode.MANUAL, 1);
        allocatedLongAgo.setAllocatedAt(NOW.minusDays(5));
        entityManager.flush();

        List<UUID> found = bookingRepository.findIdInvoiceOverdue(Booking.Status.AWAITING_PAYMENT,
                BILLABLE, NOW.minusDays(3));

        assertThat(found).contains(old.getId(), allocatedLongAgo.getId(), auto.getId())
                .doesNotContain(withInvoice.getId(), noBooth.getId(), recent.getId(),
                        pending.getId(), completed.getId(), allocatedRecently.getId());
    }

    @Test
    void overdueCandidatesComeOldestFirst() {
        Booking newer = billable(Event.InvoiceMode.MANUAL, 4);
        Booking older = billable(Event.InvoiceMode.MANUAL, 9);
        entityManager.flush();

        List<UUID> found = bookingRepository.findIdInvoiceOverdue(Booking.Status.AWAITING_PAYMENT,
                BILLABLE, NOW.minusDays(3));

        assertThat(found.indexOf(older.getId())).isLessThan(found.indexOf(newer.getId()));
        assertThat(found).contains(newer.getId(), older.getId());
    }

    private Invoice invoice(Booking booking, String number) {
        Invoice invoice = new Invoice();
        invoice.setNumber(number);
        invoice.setBooking(booking);
        invoice.setIssuedBy(Invoice.IssuedBy.AUTO);
        invoice.setIssuedAt(NOW);
        invoice.setDueAt(NOW.plusDays(3));
        invoice.setSubtotal(new BigDecimal("1500.00"));
        invoice.setVatRate(BigDecimal.ZERO);
        invoice.setVatAmount(BigDecimal.ZERO);
        invoice.setTotal(new BigDecimal("1500.00"));
        return invoice;
    }

    /** การจองที่อนุมัติเมื่อ daysAgo วันก่อน NOW และมีบูธ */
    private Booking billable(Event.InvoiceMode mode, int daysAgo) {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        event.setStatus(Event.Status.OPEN);
        event.setInvoiceMode(mode);
        entityManager.persist(event);
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName("A");
        zone.setPrice(new BigDecimal("1500.00"));
        entityManager.persist(zone);
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode("A01");
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(account(UserAccount.Role.VENDOR));
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.AWAITING_PAYMENT);
        booking.setSubmittedAt(NOW.minusDays(daysAgo + 1));
        booking.setDecidedAt(NOW.minusDays(daysAgo));
        entityManager.persist(booking);
        return booking;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("invoice test");
        account.setCreatedAt(NOW);
        entityManager.persist(account);
        return account;
    }
}
