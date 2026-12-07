package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventApprovalPage;
import com.event.backend.modules.admin.dto.EventApprovalSummary;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminEventServiceTest {

    private final EventReviewRepository eventReviewRepository = mock(EventReviewRepository.class);
    private final AdminEventService service = new AdminEventService(eventReviewRepository);

    @Test
    void listQueriesPendingEventsWithNearestDueFirst() {
        when(eventReviewRepository.findByResultIsNullAndEvent_Status(any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 10), 0));

        service.list("Pending", 1, 10);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(eventReviewRepository).findByResultIsNullAndEvent_Status(eq(Event.Status.PENDING_APPROVAL),
                pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(10);
        assertThat(pageable.getValue().getSort())
                .containsExactly(Sort.Order.asc("reviewDueAt"), Sort.Order.asc("event.code"));
    }

    @Test
    void listMapsOverdueEvent() {
        EventReview review = review(LocalDateTime.of(2000, 1, 5, 10, 0));
        when(eventReviewRepository.findByResultIsNullAndEvent_Status(any(), any()))
                .thenReturn(new PageImpl<>(List.of(review), PageRequest.of(0, 20), 1));

        EventApprovalPage result = service.list("pending", 0, 20);

        EventApprovalSummary item = result.itemList().getFirst();
        assertThat(item.id()).isEqualTo(review.getEvent().getId());
        assertThat(item.code()).isEqualTo("EV-0021");
        assertThat(item.name()).isEqualTo("ตลาดนัดปลายปี");
        assertThat(item.organizerName()).isEqualTo("ผู้จัดตัวอย่าง");
        assertThat(item.bookingMode()).isEqualTo(Event.BookingMode.MODE_B);
        assertThat(item.status()).isEqualTo(Event.Status.PENDING_APPROVAL);
        assertThat(item.submittedAt()).isEqualTo(LocalDateTime.of(2000, 1, 1, 10, 0));
        assertThat(item.reviewDueAt()).isEqualTo(LocalDateTime.of(2000, 1, 5, 10, 0));
        assertThat(item.overdue()).isTrue();
        assertThat(item.remainingBusinessDay()).isNegative();
        assertThat(result.totalElement()).isEqualTo(1);
        assertThat(result.totalPage()).isEqualTo(1);
    }

    @Test
    void listMapsEventBeforeDue() {
        EventReview review = review(LocalDateTime.of(2100, 1, 5, 10, 0));
        when(eventReviewRepository.findByResultIsNullAndEvent_Status(any(), any()))
                .thenReturn(new PageImpl<>(List.of(review), PageRequest.of(0, 20), 1));

        EventApprovalSummary item = service.list("pending", 0, 20).itemList().getFirst();

        assertThat(item.overdue()).isFalse();
        assertThat(item.remainingBusinessDay()).isPositive();
    }

    @Test
    void listKeepsEventWithoutOrganizerOrBookingMode() {
        EventReview review = review(LocalDateTime.of(2100, 1, 5, 10, 0));
        review.getEvent().setOrganizer(null);
        review.getEvent().setBookingMode(null);
        when(eventReviewRepository.findByResultIsNullAndEvent_Status(any(), any()))
                .thenReturn(new PageImpl<>(List.of(review), PageRequest.of(0, 20), 1));

        EventApprovalSummary item = service.list("pending", 0, 20).itemList().getFirst();

        assertThat(item.organizerName()).isNull();
        assertThat(item.bookingMode()).isNull();
    }

    @Test
    void listRejectsStatusOtherThanPending() {
        assertRejected("approved", 0, 20, "status ต้องเป็น pending");
        verifyNoInteractions(eventReviewRepository);
    }

    @Test
    void listRejectsPageOutOfRange() {
        String message = "page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง 100";

        assertRejected("pending", -1, 20, message);
        assertRejected("pending", 0, 0, message);
        assertRejected("pending", 0, 101, message);
    }

    @Test
    void listRejectsPageWhoseOffsetExceedsInt() {
        assertRejected("pending", Integer.MAX_VALUE, 100, "page มีค่ามากเกินไป");
    }

    private static EventReview review(LocalDateTime reviewDueAt) {
        UserAccount organizer = new UserAccount();
        organizer.setDisplayName("ผู้จัดตัวอย่าง");
        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setCode("EV-0021");
        event.setName("ตลาดนัดปลายปี");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_B);
        event.setStatus(Event.Status.PENDING_APPROVAL);
        EventReview review = new EventReview();
        review.setEvent(event);
        review.setSubmittedAt(LocalDateTime.of(2000, 1, 1, 10, 0));
        review.setReviewDueAt(reviewDueAt);
        return review;
    }

    private void assertRejected(String status, int page, int size, String message) {
        assertThatThrownBy(() -> service.list(status, page, size))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessage(message);
    }
}
