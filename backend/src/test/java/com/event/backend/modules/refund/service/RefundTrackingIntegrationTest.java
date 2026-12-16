package com.event.backend.modules.refund.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailService;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.dto.DisputeUpdateRequest;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.service.AdminDisputeService;
import com.event.backend.modules.admin.service.AdminTransactionService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.service.EventSubmissionService;
import com.event.backend.modules.payment.PaymentFixture;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.entity.RefundHistory;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/** ใช้ MySQL จริงและ commit จริง: เตือน ร้องเรียน เคสรวมต่อผู้จัดงาน บันทึกคืน และประวัติ */
@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-",
        "app.payment-expiry.cron=-", "app.no-show.cron=-", "app.refund-reminder.cron=-",
        "app.refund-summary.cron=-", "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
class RefundTrackingIntegrationTest {

    @Autowired
    RefundService refundService;
    @Autowired
    RefundCaseService caseService;
    @Autowired
    RefundJob job;
    @Autowired
    EventSubmissionService submissionService;
    @Autowired
    AdminDisputeService disputeService;
    @Autowired
    AdminTransactionService transactionService;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;
    @MockitoBean
    MailService mailService;
    @MockitoBean
    EncryptedFileStore fileStore;

    private final LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
    private final List<UUID> userId = new ArrayList<>();
    private UserAccount organizer;
    private UserAccount admin;
    private Event event;
    private Event draft;
    private Refund first;
    private Refund second;
    private Refund soon;

    @BeforeEach
    void commitRefunds() {
        transaction.executeWithoutResult(status -> {
            organizer = account(UserAccount.Role.ORGANIZER);
            admin = account(UserAccount.Role.ADMIN);
            event = event(Event.Status.CANCELLED);
            draft = event(Event.Status.DRAFT);
            EventZone zone = new EventZone();
            zone.setEvent(event);
            zone.setName("A");
            zone.setPrice(new BigDecimal("1500.00"));
            entityManager.persist(zone);
            first = refund(zone, "A01", now.minusDays(3));
            second = refund(zone, "A02", now.minusDays(1));
            soon = refund(zone, "A03", now.plusHours(5));
        });
    }

    @AfterEach
    void remove() {
        String org = organizer.getId().toString();
        String ofOrganizer = "(SELECT b.id FROM booking b JOIN event e ON e.id = b.event_id WHERE e.organizer_id = ?)";
        jdbc.update("DELETE FROM refund WHERE booking_id IN " + ofOrganizer, org);
        jdbc.update("DELETE FROM transaction_case_note WHERE case_id IN "
                + "(SELECT id FROM transaction_case WHERE organizer_id = ?)", org);
        jdbc.update("DELETE FROM transaction_case WHERE organizer_id = ?", org);
        for (Event item : List.of(event, draft)) {
            String id = item.getId().toString();
            jdbc.update("DELETE FROM booking WHERE event_id = ?", id);
            jdbc.update("DELETE FROM event_booth WHERE event_id = ?", id);
            jdbc.update("DELETE FROM event_zone WHERE event_id = ?", id);
            jdbc.update("DELETE FROM event WHERE id = ?", id);
        }
        for (UUID id : userId) {
            jdbc.update("DELETE FROM audit_log WHERE actor_id = ?", id.toString());
            jdbc.update("DELETE FROM user_account WHERE id = ?", id.toString());
        }
    }

    @Test
    void reminderRunsOncePerRefundAndOrganizerGetsOneMailPerKind() {
        job.remind(now);
        job.remind(now);

        assertThat(historyOf(soon)).containsExactly(RefundHistory.Action.REMINDED);
        assertThat(historyOf(first)).containsExactly(RefundHistory.Action.OVERDUE);
        verify(mailService, timeout(5000)).sendHtml(eq(organizer.getEmail()), eq("ใกล้ครบกำหนดคืนเงิน"),
                anyString(), anyString());
        verify(mailService, after(1000).times(2)).sendHtml(eq(organizer.getEmail()), anyString(), anyString(),
                anyString());
        verify(mailService).sendHtml(eq(first.getBooking().getVendor().getEmail()), anyString(), anyString(),
                anyString());

        job.summarize(now);
        verify(mailService, timeout(5000)).sendHtml(eq(admin.getEmail()), eq("สรุปการคืนเงินที่เลยกำหนด"),
                anyString(), anyString());
    }

    @Test
    void overdueRefundBlocksNewEventUntilPaid() {
        assertThatThrownBy(() -> submissionService.submit(organizer.getId(), draft.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("คืนเงิน");

        record(first);
        record(second);

        // ผ่านด่านคืนเงินแล้ว ไปติดที่ข้อมูลงานยังไม่ครบแทน
        assertThatThrownBy(() -> submissionService.submit(organizer.getId(), draft.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ข้อมูลยังไม่ครบ");
    }

    @Test
    void disputedRefundBlocksNewEventUntilAdminCloses() {
        record(first);
        record(second);
        complain(first);

        assertThatThrownBy(() -> submissionService.submit(organizer.getId(), draft.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("โต้แย้ง");

        disputeService.update(admin.getId(), UUID.fromString((String) theCase().get("id")),
                new DisputeUpdateRequest(null, TransactionCase.Status.RESOLVED, "ตรวจแล้ว"));
        assertThatThrownBy(() -> submissionService.submit(organizer.getId(), draft.getId()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ข้อมูลยังไม่ครบ");
    }

    @Test
    void complaintsShareOneCaseThatClosesItselfWhenAllPaid() {
        complain(first);
        complain(second);

        Map<String, Object> row = theCase();
        assertThat(row.get("vendor_id")).isNull();
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("3000.00");
        String caseId = (String) row.get("id");
        assertThat(transactionService.list("open", null, null, 0, 100).itemList())
                .anySatisfy(item -> assertThat(item.vendor()).isNull());
        assertThat(disputeService.detail(UUID.fromString(caseId)).noteList()).hasSize(2);
        assertThat(refundService.find(admin.getId(), null, null, UUID.fromString(caseId), 0, 20).totalElement())
                .isEqualTo(2);
        assertThatThrownBy(() -> disputeService.update(admin.getId(), UUID.fromString(caseId),
                new DisputeUpdateRequest(null, TransactionCase.Status.RESOLVED, "ปิด")))
                .isInstanceOf(BusinessException.class);

        record(first);
        assertThat(theCase().get("status")).isEqualTo("OPEN");
        assertThat((BigDecimal) theCase().get("amount")).isEqualByComparingTo("1500.00");
        record(second);

        assertThat(theCase().get("status")).isEqualTo("RESOLVED");
        assertThat(historyOf(first)).containsExactly(RefundHistory.Action.COMPLAINED, RefundHistory.Action.REFUNDED);
    }

    @Test
    void complaintAfterRecordedRefundStaysForAdmin() {
        record(first);
        complain(first);

        assertThat(theCase().get("status")).isEqualTo("OPEN");
        UUID caseId = UUID.fromString((String) theCase().get("id"));
        assertThat(disputeService.update(admin.getId(), caseId,
                new DisputeUpdateRequest(null, TransactionCase.Status.RESOLVED, "ตรวจสลิปแล้ว")).status())
                .isEqualTo(TransactionCase.Status.RESOLVED);
    }

    @Test
    void fakeSlipCanBeDisputedOnceMore() {
        complain(first);
        record(first);
        assertThat(theCase().get("status")).isEqualTo("RESOLVED");

        complain(first);

        assertThat(jdbc.queryForList("SELECT status FROM transaction_case WHERE organizer_id = ?", String.class,
                organizer.getId().toString())).containsExactlyInAnyOrder("RESOLVED", "OPEN");
        verify(mailService, timeout(5000).times(2)).sendHtml(eq(admin.getEmail()), anyString(), anyString(),
                anyString());
        assertThatThrownBy(() -> complain(first)).isInstanceOf(BusinessException.class);
    }

    @Test
    void complaintWaitsForAdminDecisionOnTheSameCase() throws Exception {
        complain(first);
        UUID caseId = UUID.fromString((String) theCase().get("id"));
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> complaint = transaction.execute(status -> {
                TransactionCase found = entityManager.find(TransactionCase.class, caseId,
                        LockModeType.PESSIMISTIC_WRITE);
                found.setStatus(TransactionCase.Status.RESOLVED);
                entityManager.flush();
                Future<?> waiting = pool.submit(() -> complain(second));
                assertThatThrownBy(() -> waiting.get(2, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                return waiting;
            });
            complaint.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        // เคสที่ Admin ปิดยังปิดอยู่ คำร้องใหม่ไปเปิดเคสของตัวเอง
        assertThat(jdbc.queryForList("SELECT status FROM transaction_case WHERE organizer_id = ?", String.class,
                organizer.getId().toString())).containsExactlyInAnyOrder("RESOLVED", "OPEN");
    }

    @Test
    void complaintRulesAreEnforced() {
        assertThatThrownBy(() -> complain(soon)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("เลยกำหนด");
        assertThatThrownBy(() -> caseService.complain(second.getBooking().getVendor().getId(), first.getId(), "x"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ไม่พบ");
        complain(first);
        assertThatThrownBy(() -> complain(first)).isInstanceOf(BusinessException.class);
    }

    @Test
    void simultaneousComplaintsOpenOneCase() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> future = new ArrayList<>();
            for (Refund refund : List.of(first, second)) {
                future.add(pool.submit(() -> {
                    start.await();
                    complain(refund);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> item : future) {
                item.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat((BigDecimal) theCase().get("amount")).isEqualByComparingTo("3000.00");
    }

    @Test
    void reportListsOnlyOwnRows() {
        UUID vendorId = first.getBooking().getVendor().getId();

        String mine = new String(refundService.export(vendorId, null, null, null), StandardCharsets.UTF_8);
        String all = new String(refundService.export(organizer.getId(), Refund.Status.PENDING, event.getId(), null),
                StandardCharsets.UTF_8);

        assertThat(mine.split("\r\n")).hasSize(2);
        assertThat(all.split("\r\n")).hasSize(4);
        assertThat(refundService.history(vendorId, first.getId())).isEmpty();
    }

    private void complain(Refund refund) {
        caseService.complain(refund.getBooking().getVendor().getId(), refund.getId(), "ยังไม่ได้รับเงิน");
    }

    private void record(Refund refund) {
        refundService.complete(organizer.getId(), refund.getId(),
                new MockMultipartFile("proofSlip", "s.png", "image/png", PaymentFixture.PNG), null);
    }

    private Map<String, Object> theCase() {
        return jdbc.queryForMap("SELECT id, vendor_id, amount, status FROM transaction_case WHERE organizer_id = ?",
                organizer.getId().toString());
    }

    private List<RefundHistory.Action> historyOf(Refund refund) {
        return refundService.history(organizer.getId(), refund.getId()).stream()
                .map(item -> item.action()).toList();
    }

    private Event event(Event.Status status) {
        Event item = new Event();
        item.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        item.setStatus(status);
        item.setOrganizer(organizer);
        item.setStartDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(5));
        item.setEndDate(LocalDate.now(BackendApplication.TIME_ZONE).plusDays(6));
        entityManager.persist(item);
        return item;
    }

    private Refund refund(EventZone zone, String code, LocalDateTime dueAt) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        entityManager.persist(booth);
        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setZone(zone);
        booking.setBooth(booth);
        booking.setVendor(account(UserAccount.Role.VENDOR));
        booking.setProductCategory("อาหาร");
        booking.setStatus(Booking.Status.CANCELLED);
        booking.setSubmittedAt(now.minusDays(20));
        booking.setDecidedAt(now.minusDays(19));
        entityManager.persist(booking);
        Refund refund = new Refund();
        refund.setBooking(booking);
        refund.setAmount(new BigDecimal("1500.00"));
        refund.setDueAt(dueAt);
        refund.setCreatedAt(now.minusDays(15));
        entityManager.persist(refund);
        return refund;
    }

    private UserAccount account(UserAccount.Role role) {
        UserAccount account = new UserAccount();
        account.setEmail(UUID.randomUUID() + "@example.com");
        account.setRole(role);
        account.setPasswordHash("unused");
        account.setDisplayName("refund test");
        account.setCreatedAt(now);
        entityManager.persist(account);
        userId.add(account.getId());
        return account;
    }
}
