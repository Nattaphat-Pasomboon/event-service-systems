package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.OrganizerDecisionRequest;
import com.event.backend.modules.admin.dto.OrganizerDecisionResponse;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrganizerDecisionServiceTest {

    private final OrganizerRequestRepository organizerRequestRepository = mock(OrganizerRequestRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);
    private final OrganizerDecisionService service = new OrganizerDecisionService(organizerRequestRepository,
            userAccountRepository, auditLogService, eventPublisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UserAccount admin = new UserAccount();
    private final OrganizerRequest request = new OrganizerRequest();
    private final UserAccount applicant = new UserAccount();

    @BeforeEach
    void givenPendingRequestWithFullChecklist() {
        admin.setId(UUID.randomUUID());
        applicant.setRole(UserAccount.Role.ORGANIZER);
        applicant.setOrganizerStatus(UserAccount.OrganizerStatus.PENDING);
        request.setUser(applicant);
        request.setId(UUID.randomUUID());
        request.setCode("ORG-0012");
        request.setContactName("สมชาย");
        request.setContactEmail("a@example.com");
        request.setBusinessName("ร้านตัวอย่าง");
        request.setDataComplete(true);
        request.setDocumentValid(true);
        request.setNameMatched(true);
        request.setHistoryTrusted(true);
        when(organizerRequestRepository.findByIdForUpdate(request.getId())).thenReturn(Optional.of(request));
        when(userAccountRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
    }

    private static OrganizerDecisionRequest approve() {
        return new OrganizerDecisionRequest(OrganizerDecisionRequest.Decision.APPROVE, null, null);
    }

    private static OrganizerDecisionRequest reject(String topic, String detail) {
        return new OrganizerDecisionRequest(OrganizerDecisionRequest.Decision.REJECT, topic, detail);
    }

    @Test
    void approveGrantsApplicantOrganizerStatus() {
        service.decide(admin.getId(), request.getId(), approve());

        assertThat(applicant.getOrganizerStatus()).isEqualTo(UserAccount.OrganizerStatus.APPROVED);
        verify(userAccountRepository).save(applicant);
    }

    @Test
    void suspendedApplicantCannotBeApproved() {
        applicant.setStatus(UserAccount.Status.SUSPENDED);

        assertThatThrownBy(() -> service.decide(admin.getId(), request.getId(), approve()))
                .isInstanceOf(com.event.backend.common.exception.BusinessException.class)
                .hasMessageContaining("ถูกระงับ");
        assertThat(applicant.getOrganizerStatus()).isEqualTo(UserAccount.OrganizerStatus.PENDING);
        verify(userAccountRepository, never()).save(applicant);
    }

    @Test
    void rejectMarksApplicantRejected() {
        service.decide(admin.getId(), request.getId(), reject("เอกสารไม่ครบ", "ขาดสำเนาบัตร"));

        assertThat(applicant.getOrganizerStatus()).isEqualTo(UserAccount.OrganizerStatus.REJECTED);
    }

    @Test
    void decisionDoesNotTouchApplicantThatIsNotOrganizerRole() {
        applicant.setRole(UserAccount.Role.VENDOR);
        applicant.setOrganizerStatus(null);

        service.decide(admin.getId(), request.getId(), approve());

        assertThat(applicant.getOrganizerStatus()).isNull();
        verify(userAccountRepository, never()).save(applicant);
    }

    @Test
    void approveSetsStatusReviewerAndNotifies() {
        OrganizerDecisionResponse response = service.decide(admin.getId(), request.getId(), approve());

        assertThat(response.status()).isEqualTo(OrganizerRequest.Status.APPROVED);
        assertThat(request.getStatus()).isEqualTo(OrganizerRequest.Status.APPROVED);
        assertThat(request.getReviewedBy()).isSameAs(admin);
        assertThat(request.getReviewedAt()).isNotNull();
        assertThat(request.getRejectTopic()).isNull();
        verify(organizerRequestRepository).save(request);
        verify(auditLogService).recordOrganizerAction(admin, request.getId(), "ORG-0012",
                AuditLogService.OrganizerAction.ORGANIZER_APPROVE, "approved");
        ArgumentCaptor<OrganizerDecidedEvent> event = ArgumentCaptor.forClass(OrganizerDecidedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().approved()).isTrue();
        assertThat(event.getValue().contactEmail()).isEqualTo("a@example.com");
    }

    @Test
    void approveRequiresAllFourChecklistItems() {
        request.setHistoryTrusted(false);

        assertRejected(() -> service.decide(admin.getId(), request.getId(), approve()),
                HttpStatus.CONFLICT, "ต้องติ๊กเช็คลิสต์ให้ครบทั้ง 4 ข้อก่อนอนุมัติ");
        assertThat(request.getStatus()).isEqualTo(OrganizerRequest.Status.PENDING);
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void approveRejectsReasonText() {
        assertRejected(() -> service.decide(admin.getId(), request.getId(),
                        new OrganizerDecisionRequest(OrganizerDecisionRequest.Decision.APPROVE, "หัวข้อ", null)),
                HttpStatus.BAD_REQUEST, "การอนุมัติไม่ต้องระบุเหตุผล");
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void rejectStoresTopicAndDetailEvenWhenChecklistIncomplete() {
        request.setDataComplete(false);

        OrganizerDecisionResponse response = service.decide(admin.getId(), request.getId(),
                reject("  เอกสารไม่ครบ ", " ขาดสำเนาบัตร "));

        assertThat(response.status()).isEqualTo(OrganizerRequest.Status.REJECTED);
        assertThat(request.getRejectTopic()).isEqualTo("เอกสารไม่ครบ");
        assertThat(request.getRejectDetail()).isEqualTo("ขาดสำเนาบัตร");
        verify(auditLogService).recordOrganizerAction(admin, request.getId(), "ORG-0012",
                AuditLogService.OrganizerAction.ORGANIZER_REJECT,
                "rejected topic: เอกสารไม่ครบ detail: ขาดสำเนาบัตร");
        ArgumentCaptor<OrganizerDecidedEvent> event = ArgumentCaptor.forClass(OrganizerDecidedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().approved()).isFalse();
        assertThat(event.getValue().rejectDetail()).isEqualTo("ขาดสำเนาบัตร");
    }

    @Test
    void rejectRequiresBothTopicAndDetail() {
        assertRejected(() -> service.decide(admin.getId(), request.getId(), reject("เอกสารไม่ครบ", null)),
                HttpStatus.BAD_REQUEST, "การปฏิเสธต้องระบุทั้งหัวข้อเหตุผลและรายละเอียด");
        assertRejected(() -> service.decide(admin.getId(), request.getId(), reject("  ", "รายละเอียด")),
                HttpStatus.BAD_REQUEST, "การปฏิเสธต้องระบุทั้งหัวข้อเหตุผลและรายละเอียด");
        assertThat(request.getStatus()).isEqualTo(OrganizerRequest.Status.PENDING);
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void decideRejectsRequestThatIsAlreadyDecided() {
        request.setStatus(OrganizerRequest.Status.REJECTED);

        assertRejected(() -> service.decide(admin.getId(), request.getId(), approve()),
                HttpStatus.CONFLICT, "คำขอนี้พิจารณาแล้ว");
        verifyNoInteractions(auditLogService, eventPublisher);
    }

    @Test
    void decideRejectsUnknownRequest() {
        assertRejected(() -> service.decide(admin.getId(), UUID.randomUUID(), approve()),
                HttpStatus.NOT_FOUND, "ไม่พบคำขอ");
    }

    private static void assertRejected(org.assertj.core.api.ThrowableAssert.ThrowingCallable call,
                                       HttpStatus status, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status))
                .hasMessage(message);
    }
}
