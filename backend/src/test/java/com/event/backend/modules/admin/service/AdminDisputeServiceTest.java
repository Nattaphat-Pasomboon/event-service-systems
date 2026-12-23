package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AccountSuspendRequest;
import com.event.backend.modules.admin.dto.DisputeDetail;
import com.event.backend.modules.admin.dto.DisputeUpdateRequest;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.repository.AccountSuspensionRepository;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class AdminDisputeServiceTest {

    private final TransactionCaseRepository caseRepository = mock(TransactionCaseRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AccountSuspensionRepository suspensionRepository = mock(AccountSuspensionRepository.class);
    private final AccountStatusService accountStatusService = mock(AccountStatusService.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final AdminDisputeService service = new AdminDisputeService(caseRepository,
            org.mockito.Mockito.mock(com.event.backend.modules.refund.repository.RefundRepository.class), userAccountRepository,
            suspensionRepository, accountStatusService, auditLogService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount admin = account("Admin");
    private final UserAccount organizer = account("Organizer");
    private final TransactionCase dispute = new TransactionCase();

    @BeforeEach
    void givenOpenDispute() {
        dispute.setId(UUID.randomUUID());
        dispute.setCode("TX-0001");
        dispute.setType(TransactionCase.Type.REFUND_OVERDUE);
        dispute.setOrganizer(organizer);
        dispute.setVendor(account("Vendor"));
        dispute.setAmount(BigDecimal.TEN);
        when(caseRepository.findByIdForUpdate(dispute.getId())).thenReturn(Optional.of(dispute));
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(userAccountRepository.findByIdForUpdate(organizer.getId())).thenReturn(Optional.of(organizer));
    }

    @Test
    void noteOnlyKeepsStatus() {
        DisputeDetail result = update("  โทรหาผู้จัดงานแล้ว  ", null, null);

        assertThat(result.status()).isEqualTo(TransactionCase.Status.OPEN);
        assertThat(result.noteList()).singleElement().satisfies(note -> {
            assertThat(note.authorName()).isEqualTo("Admin");
            assertThat(note.detail()).isEqualTo("โทรหาผู้จัดงานแล้ว");
        });
        verify(auditLogService).recordDisputeAction(admin, dispute.getId(), "TX-0001",
                AuditLogService.DisputeAction.DISPUTE_NOTE, null);
        verifyNoInteractions(accountStatusService);
    }

    @Test
    void resolveWithSlipClosesAndAuditsReason() {
        dispute.setEvidenceKey("refund-slip/x.pdf");

        DisputeDetail result = update(null, TransactionCase.Status.RESOLVED, "คืนเงินครบ");

        assertThat(result.status()).isEqualTo(TransactionCase.Status.RESOLVED);
        assertThat(result.resolutionNote()).isEqualTo("คืนเงินครบ");
        assertThat(result.closedByName()).isEqualTo("Admin");
        assertThat(result.closedAt()).isNotNull();
        verify(auditLogService).recordDisputeAction(admin, dispute.getId(), "TX-0001",
                AuditLogService.DisputeAction.DISPUTE_RESOLVE, "คืนเงินครบ");
    }

    @Test
    void resolveWithoutSlipIsRefused() {
        assertError(HttpStatus.CONFLICT, "ต้องมีสลิปคืนเงินจากผู้จัดงานก่อนปิดข้อพิพาท",
                () -> update("x", TransactionCase.Status.RESOLVED, "x"));
        assertThat(dispute.getStatus()).isEqualTo(TransactionCase.Status.OPEN);
        assertThat(dispute.getNoteList()).isEmpty();
        verifyNoInteractions(auditLogService);
    }

    @Test
    void monitoringKeepsCaseOpenWithReason() {
        DisputeDetail result = update(null, TransactionCase.Status.MONITORING, "ขอเลื่อน 3 วัน");

        assertThat(result.status()).isEqualTo(TransactionCase.Status.MONITORING);
        assertThat(result.closedAt()).isNull();
    }

    @Test
    void escalateSuspendsActiveOrganizerAndLinksSuspension() {
        AccountSuspension suspension = new AccountSuspension();
        suspension.setId(UUID.randomUUID());
        when(suspensionRepository.findByUser_IdAndLiftedAtIsNull(organizer.getId()))
                .thenReturn(List.of(suspension));

        DisputeDetail result = update(null, TransactionCase.Status.ESCALATED, "ไม่คืนเงิน");

        assertThat(result.suspensionId()).isEqualTo(suspension.getId());
        verify(accountStatusService).suspend(admin.getId(), organizer.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "ไม่คืนเงิน"));
    }

    @Test
    void escalateDoesNotSuspendTwice() {
        organizer.setStatus(UserAccount.Status.BANNED);

        assertThat(update(null, TransactionCase.Status.ESCALATED, "x").status())
                .isEqualTo(TransactionCase.Status.ESCALATED);
        assertError(HttpStatus.CONFLICT, "ข้อพิพาทนี้ส่งไประงับบัญชีแล้ว",
                () -> update(null, TransactionCase.Status.ESCALATED, "x"));
        verifyNoInteractions(accountStatusService);
    }

    @Test
    void escalateAgainAfterOrganizerWasReactivated() {
        dispute.setStatus(TransactionCase.Status.ESCALATED);

        update(null, TransactionCase.Status.ESCALATED, "ยังไม่คืนเงิน");

        verify(accountStatusService).suspend(admin.getId(), organizer.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "ยังไม่คืนเงิน"));
    }

    @Test
    void monitoringTakesNoteAsReason() {
        DisputeDetail result = update("รอผู้จัดงานโอนวันศุกร์", TransactionCase.Status.MONITORING, null);

        assertThat(result.resolutionNote()).isEqualTo("รอผู้จัดงานโอนวันศุกร์");
        assertThat(result.noteList()).singleElement()
                .satisfies(note -> assertThat(note.detail()).isEqualTo("รอผู้จัดงานโอนวันศุกร์"));
        verify(auditLogService).recordDisputeAction(admin, dispute.getId(), "TX-0001",
                AuditLogService.DisputeAction.DISPUTE_MONITOR, "รอผู้จัดงานโอนวันศุกร์");
    }

    @Test
    void escalateTakesNoteAsSuspensionReason() {
        update("ติดต่อไม่ได้ 3 ครั้ง", TransactionCase.Status.ESCALATED, null);

        verify(accountStatusService).suspend(admin.getId(), organizer.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "ติดต่อไม่ได้ 3 ครั้ง"));
    }

    @Test
    void reasonKeepsInternalNoteOutOfSuspension() {
        update("บันทึกภายใน", TransactionCase.Status.ESCALATED, "ไม่คืนเงินตามกำหนด");

        verify(accountStatusService).suspend(admin.getId(), organizer.getId(),
                new AccountSuspendRequest(AccountSuspension.Type.TEMPORARY, "ไม่คืนเงินตามกำหนด"));
    }

    @Test
    void measureWithoutNoteAndResolveWithOnlyNoteAreRejected() {
        dispute.setEvidenceKey("refund-slip/x.pdf");

        assertError(HttpStatus.BAD_REQUEST, "ต้องระบุหมายเหตุ",
                () -> update(null, TransactionCase.Status.MONITORING, null));
        assertError(HttpStatus.BAD_REQUEST, "ต้องระบุหมายเหตุ",
                () -> update("  ", TransactionCase.Status.ESCALATED, null));
        assertError(HttpStatus.BAD_REQUEST, "ต้องระบุเหตุผลเมื่อปิดข้อพิพาท",
                () -> update("คืนแล้ว", TransactionCase.Status.RESOLVED, null));
        verifyNoInteractions(auditLogService, accountStatusService);
    }

    @Test
    void closedDisputeAcceptsNoteButNotStatus() {
        dispute.setStatus(TransactionCase.Status.RESOLVED);

        assertError(HttpStatus.CONFLICT, "ข้อพิพาทนี้ปิดแล้ว",
                () -> update(null, TransactionCase.Status.MONITORING, "x"));
        assertThat(update("ผู้ค้ายืนยันได้รับเงิน", null, null).noteList()).hasSize(1);
    }

    @Test
    void invalidRequestAndUnknownDisputeAreRejected() {
        assertError(HttpStatus.BAD_REQUEST, "ต้องระบุ note หรือ status", () -> update("  ", null, null));
        assertError(HttpStatus.BAD_REQUEST, "ต้องระบุเหตุผลเมื่อปิดข้อพิพาท",
                () -> update(null, TransactionCase.Status.RESOLVED, "　"));
        assertError(HttpStatus.BAD_REQUEST, "reason ใช้คู่กับ status เท่านั้น", () -> update("x", null, "x"));
        assertError(HttpStatus.BAD_REQUEST, "status ต้องเป็น RESOLVED, MONITORING หรือ ESCALATED",
                () -> update(null, TransactionCase.Status.OPEN, "x"));
        assertError(HttpStatus.NOT_FOUND, "ไม่พบข้อพิพาท", () -> service.update(admin.getId(), UUID.randomUUID(),
                new DisputeUpdateRequest("x", null, null)));
        verifyNoInteractions(auditLogService, accountStatusService);
    }

    private DisputeDetail update(String note, TransactionCase.Status status, String reason) {
        return service.update(admin.getId(), dispute.getId(), new DisputeUpdateRequest(note, status, reason));
    }

    private static void assertError(HttpStatus expected, String message, Runnable action) {
        assertThatThrownBy(action::run).hasMessage(message).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.getStatus()).isEqualTo(expected));
    }

    private static UserAccount account(String name) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setDisplayName(name);
        account.setEmail(name.toLowerCase() + "@example.com");
        account.setStatus(UserAccount.Status.ACTIVE);
        return account;
    }
}
