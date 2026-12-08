package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.event.dto.OrganizerEventPage;
import com.event.backend.modules.event.dto.OrganizerEventSummary;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrganizerEventServiceTest {

    private static final LocalDateTime REVIEWED_AT = LocalDateTime.of(2026, 12, 2, 10, 0);

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventReviewRepository reviewRepository = mock(EventReviewRepository.class);
    private final OrganizerEventService service = new OrganizerEventService(eventRepository, reviewRepository);

    private final UUID organizerId = UUID.randomUUID();

    @Test
    void listShowsEveryFieldAndPageNumber() {
        Event event = event(Event.Status.OPEN);
        when(eventRepository.findPageByOrganizerId(organizerId, PageRequest.of(1, 1)))
                .thenReturn(new PageImpl<>(List.of(event), PageRequest.of(1, 1), 3));

        OrganizerEventPage result = service.list(organizerId, 1, 1);

        assertThat(result).isEqualTo(new OrganizerEventPage(List.of(new OrganizerEventSummary(event.getId(),
                "EV-0001", "งาน", Event.BookingMode.MODE_B, LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 3),
                Event.Status.OPEN, null)), 1, 1, 3, 3));
    }

    @Test
    void returnedDraftShowsLatestReasonOfItsOwn() {
        Event first = event(Event.Status.DRAFT);
        Event second = event(Event.Status.DRAFT);
        Event untouched = event(Event.Status.DRAFT);
        stored(first, second, untouched);
        when(reviewRepository.findByEvent_IdInOrderBySubmittedAtAscIdAsc(
                List.of(first.getId(), second.getId(), untouched.getId())))
                .thenReturn(List.of(
                        review(first, EventReview.Result.RETURNED, "ผัง", "เหตุผลเก่า"),
                        review(second, EventReview.Result.RETURNED, "วันที่", "ของงานที่สอง"),
                        review(first, EventReview.Result.RETURNED, "สถานที่", "เหตุผลล่าสุด")));

        assertThat(service.list(organizerId, 0, 20).itemList())
                .extracting(OrganizerEventSummary::returned)
                .containsExactly(
                        new OrganizerEventSummary.Returned("สถานที่", "เหตุผลล่าสุด", REVIEWED_AT),
                        new OrganizerEventSummary.Returned("วันที่", "ของงานที่สอง", REVIEWED_AT),
                        null);
    }

    @Test
    void draftWhoseLatestReviewIsNotReturnedShowsNoReason() {
        Event event = event(Event.Status.DRAFT);
        stored(event);
        when(reviewRepository.findByEvent_IdInOrderBySubmittedAtAscIdAsc(List.of(event.getId())))
                .thenReturn(List.of(review(event, EventReview.Result.RETURNED, "ผัง", "เก่า"),
                        review(event, null, null, null)));

        assertThat(service.list(organizerId, 0, 20).itemList().getFirst().returned()).isNull();
    }

    @Test
    void onlyDraftIsLookedUpForReason() {
        Event waiting = event(Event.Status.PENDING_APPROVAL);
        Event draft = event(Event.Status.DRAFT);
        stored(waiting, draft);

        service.list(organizerId, 0, 20);

        verify(reviewRepository).findByEvent_IdInOrderBySubmittedAtAscIdAsc(List.of(draft.getId()));
    }

    @Test
    void invalidPageOrSizeIsRejected() {
        for (int[] value : new int[][]{{-1, 20}, {0, 0}, {0, 101}}) {
            assertBadRequest(value[0], value[1], "page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง 100");
        }
        assertBadRequest(Integer.MAX_VALUE, 2, "page มีค่ามากเกินไป");
        verifyNoInteractions(eventRepository, reviewRepository);
    }

    private void assertBadRequest(int page, int size, String message) {
        assertThatThrownBy(() -> service.list(organizerId, page, size))
                .hasMessage(message)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private void stored(Event... event) {
        when(eventRepository.findPageByOrganizerId(organizerId, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(event)));
    }

    private static Event event(Event.Status status) {
        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setCode("EV-0001");
        event.setName("งาน");
        event.setBookingMode(Event.BookingMode.MODE_B);
        event.setStartDate(LocalDate.of(2027, 3, 1));
        event.setEndDate(LocalDate.of(2027, 3, 3));
        event.setStatus(status);
        return event;
    }

    private static EventReview review(Event event, EventReview.Result result, String fixSection, String reason) {
        EventReview review = new EventReview();
        review.setEvent(event);
        review.setResult(result);
        review.setFixSection(fixSection);
        review.setReason(reason);
        review.setReviewedAt(result == null ? null : REVIEWED_AT);
        return review;
    }
}
