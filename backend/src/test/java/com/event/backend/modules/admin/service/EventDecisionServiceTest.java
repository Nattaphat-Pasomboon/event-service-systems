package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventApprovalRequest;
import com.event.backend.modules.admin.dto.EventApprovalRequest.Decision;
import com.event.backend.modules.admin.dto.EventApprovalResponse;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EventDecisionServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventReviewRepository eventReviewRepository = mock(EventReviewRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final AdminEventService adminEventService = mock(AdminEventService.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final EventDecisionService service = new EventDecisionService(eventRepository, eventReviewRepository,
            userAccountRepository, adminEventService, auditLogService, publisher, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID adminId = UUID.randomUUID();
    private final Event event = event(Event.Status.PENDING_APPROVAL);
    private final EventReview review = new EventReview();
    private final UserAccount admin = new UserAccount();

    EventDecisionServiceTest() {
        review.setEvent(event);
        admin.setId(adminId);
        when(eventRepository.findByIdForUpdate(event.getId())).thenReturn(Optional.of(event));
        when(eventReviewRepository.findFirstByEvent_IdAndResultIsNullOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.of(review));
        when(userAccountRepository.findById(adminId)).thenReturn(Optional.of(admin));
    }

    @Test
    void approveOpensEventRecordsReviewAuditAndNotifies() {
        stubChecklist(true);

        EventApprovalResponse response = service.decide(adminId, event.getId(),
                new EventApprovalRequest(Decision.APPROVE, null, null));

        assertThat(response.status()).isEqualTo(Event.Status.OPEN);
        assertThat(event.getStatus()).isEqualTo(Event.Status.OPEN);
        assertThat(review.getResult()).isEqualTo(EventReview.Result.APPROVED);
        assertThat(review.getReviewedBy()).isSameAs(admin);
        assertThat(review.getReviewedAt()).isNotNull();
        verify(auditLogService).recordEventAction(admin, event.getId(), "EV-0021",
                AuditLogService.EventAction.EVENT_APPROVE, "approved");
        ArgumentCaptor<EventDecidedEvent> notified = ArgumentCaptor.forClass(EventDecidedEvent.class);
        verify(publisher).publishEvent(notified.capture());
        assertThat(notified.getValue().approved()).isTrue();
        assertThat(notified.getValue().organizerEmail()).isEqualTo("o@example.com");
    }

    @Test
    void rejectReturnsEventToDraftWithSectionAndReason() {
        EventApprovalResponse response = service.decide(adminId, event.getId(),
                new EventApprovalRequest(Decision.REJECT, "  ผังบูธ ", " ผังยังไม่ครบ "));

        assertThat(response.status()).isEqualTo(Event.Status.DRAFT);
        assertThat(review.getResult()).isEqualTo(EventReview.Result.RETURNED);
        assertThat(review.getFixSection()).isEqualTo("ผังบูธ");
        assertThat(review.getReason()).isEqualTo("ผังยังไม่ครบ");
        verify(auditLogService).recordEventAction(admin, event.getId(), "EV-0021",
                AuditLogService.EventAction.EVENT_REJECT, "returned section: ผังบูธ reason: ผังยังไม่ครบ");
        ArgumentCaptor<EventDecidedEvent> notified = ArgumentCaptor.forClass(EventDecidedEvent.class);
        verify(publisher).publishEvent(notified.capture());
        assertThat(notified.getValue().approved()).isFalse();
        assertThat(notified.getValue().fixSection()).isEqualTo("ผังบูธ");
        // ส่งกลับไม่ต้องรอรายการตรวจผ่าน
        verifyNoInteractions(adminEventService);
    }

    @Test
    void suspendedOrganizerEventCannotBeApprovedButCanBeReturned() {
        stubChecklist(true);
        event.getOrganizer().setStatus(UserAccount.Status.BANNED);

        assertThatThrownBy(() -> service.decide(adminId, event.getId(),
                new EventApprovalRequest(Decision.APPROVE, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("ถูกระงับ");
        assertThat(event.getStatus()).isEqualTo(Event.Status.PENDING_APPROVAL);

        service.decide(adminId, event.getId(), new EventApprovalRequest(Decision.REJECT, "ผู้จัดงาน", "ถูกระงับ"));
        assertThat(event.getStatus()).isEqualTo(Event.Status.DRAFT);
    }

    @Test
    void approveIsRefusedWhenChecklistNotPassed() {
        stubChecklist(false);

        assertThatThrownBy(() -> service.decide(adminId, event.getId(),
                new EventApprovalRequest(Decision.APPROVE, null, null)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("ระบุสถานที่จัดงาน");
        assertThat(event.getStatus()).isEqualTo(Event.Status.PENDING_APPROVAL);
        verify(publisher, never()).publishEvent(any(Object.class));
        verifyNoInteractions(auditLogService);
    }

    @Test
    void approveRejectsReasonFields() {
        assertBadRequest(new EventApprovalRequest(Decision.APPROVE, "ผังบูธ", null),
                "การอนุมัติไม่ต้องระบุจุดที่ต้องแก้และเหตุผล");
        assertBadRequest(new EventApprovalRequest(Decision.APPROVE, null, "เหตุผล"),
                "การอนุมัติไม่ต้องระบุจุดที่ต้องแก้และเหตุผล");
    }

    @Test
    void rejectRequiresBothSectionAndReason() {
        String message = "การส่งกลับต้องระบุทั้งจุดที่ต้องแก้และเหตุผล";
        assertBadRequest(new EventApprovalRequest(Decision.REJECT, null, null), message);
        assertBadRequest(new EventApprovalRequest(Decision.REJECT, "ผังบูธ", "  "), message);
        assertBadRequest(new EventApprovalRequest(Decision.REJECT, "", "เหตุผล"), message);
    }

    @Test
    void conflictWhenEventNotPendingApproval() {
        event.setStatus(Event.Status.OPEN);

        assertThatThrownBy(() -> service.decide(adminId, event.getId(),
                new EventApprovalRequest(Decision.REJECT, "ผังบูธ", "เหตุผล")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(eventReviewRepository, never()).save(any());
    }

    @Test
    void conflictWhenNoReviewAwaitingResult() {
        when(eventReviewRepository.findFirstByEvent_IdAndResultIsNullOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decide(adminId, event.getId(),
                new EventApprovalRequest(Decision.REJECT, "ผังบูธ", "เหตุผล")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void notFoundForUnknownEvent() {
        UUID unknown = UUID.randomUUID();
        when(eventRepository.findByIdForUpdate(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decide(adminId, unknown,
                new EventApprovalRequest(Decision.REJECT, "ผังบูธ", "เหตุผล")))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(eventRepository, never()).save(any());
        verify(userAccountRepository, never()).findById(eq(unknown));
    }

    private void stubChecklist(boolean allPassed) {
        EventDetail detail = mock(EventDetail.class);
        when(detail.checklist()).thenReturn(List.of(
                new EventDetail.CheckItem("bookingMode", "เลือกโหมดการจอง", true),
                new EventDetail.CheckItem("location", "ระบุสถานที่จัดงาน", allPassed)));
        when(adminEventService.detail(event.getId())).thenReturn(detail);
    }

    private void assertBadRequest(EventApprovalRequest request, String message) {
        assertThatThrownBy(() -> service.decide(adminId, event.getId(), request))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessage(message);
    }

    private static Event event(Event.Status status) {
        UserAccount organizer = new UserAccount();
        organizer.setDisplayName("สมชาย");
        organizer.setEmail("o@example.com");
        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setCode("EV-0021");
        event.setName("ตลาดนัด");
        event.setOrganizer(organizer);
        event.setStatus(status);
        return event;
    }
}
