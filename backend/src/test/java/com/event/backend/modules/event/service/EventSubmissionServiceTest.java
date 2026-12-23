package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.admin.service.AdminEventService;
import com.event.backend.modules.event.dto.EventSubmissionResponse;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventSubmissionServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventReviewRepository eventReviewRepository = mock(EventReviewRepository.class);
    private final AdminEventService adminEventService = mock(AdminEventService.class);
    private final EventDetail detail = mock(EventDetail.class);
    private final com.event.backend.modules.invoice.repository.OrganizerProfileRepository profileRepository =
            mock(com.event.backend.modules.invoice.repository.OrganizerProfileRepository.class);
    private final com.event.backend.modules.audit.service.AuditLogService auditLogService =
            mock(com.event.backend.modules.audit.service.AuditLogService.class);
    private final EventSubmissionService service = new EventSubmissionService(eventRepository,
            eventReviewRepository, adminEventService,
            org.mockito.Mockito.mock(com.event.backend.modules.refund.repository.RefundRepository.class),
            profileRepository, auditLogService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID organizerId = UUID.randomUUID();
    private final Event event = new Event();

    EventSubmissionServiceTest() {
        UserAccount organizer = new UserAccount();
        organizer.setId(organizerId);
        event.setId(UUID.randomUUID());
        event.setCode("EV-0021");
        event.setOrganizer(organizer);
        event.setStatus(Event.Status.DRAFT);
        when(eventRepository.findByIdForUpdate(event.getId())).thenReturn(Optional.of(event));
        com.event.backend.modules.invoice.entity.OrganizerProfile profile =
                new com.event.backend.modules.invoice.entity.OrganizerProfile(organizerId);
        profile.setPromptPayId("0812345678");
        when(profileRepository.findById(organizerId)).thenReturn(Optional.of(profile));
        when(adminEventService.detail(event.getId())).thenReturn(detail);
        when(detail.checklist()).thenReturn(List.of(new EventDetail.CheckItem("location", "ระบุสถานที่จัดงาน", true)));
    }

    @Test
    void submissionNeedsSomewhereForVendorsToPay() {
        when(profileRepository.findById(organizerId)).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.submit(organizerId, event.getId()))
                .hasMessageContaining("พร้อมเพย์");
        org.assertj.core.api.Assertions.assertThat(event.getStatus()).isEqualTo(Event.Status.DRAFT);
    }

    @Test
    void conflictWhenChecklistNotPassed() {
        when(detail.checklist()).thenReturn(
                List.of(new EventDetail.CheckItem("location", "ระบุสถานที่จัดงาน", false)));

        assertThatThrownBy(() -> service.submit(organizerId, event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT))
                .hasMessageContaining("ระบุสถานที่จัดงาน");
        assertThat(event.getStatus()).isEqualTo(Event.Status.DRAFT);
        verify(eventReviewRepository, never()).save(any());
    }

    @Test
    void submitCreatesPendingReviewAndMovesEventToPendingApproval() {
        EventSubmissionResponse response = service.submit(organizerId, event.getId());

        assertThat(response.status()).isEqualTo(Event.Status.PENDING_APPROVAL);
        assertThat(event.getStatus()).isEqualTo(Event.Status.PENDING_APPROVAL);
        ArgumentCaptor<EventReview> saved = ArgumentCaptor.forClass(EventReview.class);
        verify(eventReviewRepository).save(saved.capture());
        assertThat(saved.getValue().getEvent()).isSameAs(event);
        assertThat(saved.getValue().getResult()).isNull();
        assertThat(saved.getValue().getReviewDueAt()).isAfter(saved.getValue().getSubmittedAt());
        verify(auditLogService).recordEventAction(org.mockito.ArgumentMatchers.eq(event.getOrganizer()),
                org.mockito.ArgumentMatchers.eq(event.getId()), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(com.event.backend.modules.audit.service.AuditLogService.EventAction.EVENT_SUBMIT),
                org.mockito.ArgumentMatchers.contains("PENDING_APPROVAL"));
    }

    @Test
    void resubmitAfterReturnIsAllowedBecauseEventIsDraftAgain() {
        event.setStatus(Event.Status.DRAFT);

        assertThat(service.submit(organizerId, event.getId()).status()).isEqualTo(Event.Status.PENDING_APPROVAL);
    }

    @Test
    void conflictWhenEventIsNotDraft() {
        event.setStatus(Event.Status.PENDING_APPROVAL);

        assertThatThrownBy(() -> service.submit(organizerId, event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(eventReviewRepository, never()).save(any());
    }

    @Test
    void notFoundWhenNotOwner() {
        assertThatThrownBy(() -> service.submit(UUID.randomUUID(), event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(eventReviewRepository, never()).save(any());
    }

    @Test
    void notFoundWhenEventHasNoOrganizer() {
        event.setOrganizer(null);

        assertThatThrownBy(() -> service.submit(organizerId, event.getId()))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
