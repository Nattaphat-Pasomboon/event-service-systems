package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventApprovalPage;
import com.event.backend.modules.admin.dto.EventApprovalSummary;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventCancellationRule;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import com.event.backend.modules.event.service.EventImageService;
import com.event.backend.modules.user.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminEventServiceTest {

    private final EventReviewRepository eventReviewRepository = mock(EventReviewRepository.class);
    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventZoneRepository eventZoneRepository = mock(EventZoneRepository.class);
    private final EventBoothRepository eventBoothRepository = mock(EventBoothRepository.class);
    private final EventCancellationRuleRepository eventCancellationRuleRepository =
            mock(EventCancellationRuleRepository.class);
    private final EventImageService eventImageService = mock(EventImageService.class);
    private final AdminEventService service = new AdminEventService(eventReviewRepository, eventRepository,
            eventZoneRepository, eventBoothRepository, eventCancellationRuleRepository, eventImageService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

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

    @Test
    void detailReturnsFullEventWithPassedChecklist() {
        Event event = completeEvent();
        event.setImageKey("cover");
        when(eventImageService.url("cover")).thenReturn("signed");
        EventZone zoneA = zone(event, "โซน A", "3500.00");
        EventZone zoneB = zone(event, "โซน B", "2000.00");
        stubDetail(event, List.of(zoneA, zoneB),
                List.of(booth(event, zoneA, "A01"), booth(event, zoneA, "A02"), booth(event, zoneB, "B01")),
                List.of(rule(event, 14, 100), rule(event, 0, 0)));
        EventReview pending = review(LocalDateTime.of(2100, 1, 5, 10, 0));
        when(eventReviewRepository.findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.of(pending));

        event.setCategory("อาหาร");

        EventDetail detail = service.detail(event.getId());

        assertThat(detail.category()).isEqualTo("อาหาร");

        assertThat(detail.imageUrl()).isEqualTo("signed");
        assertThat(detail.code()).isEqualTo("EV-0021");
        assertThat(detail.organizerName()).isEqualTo("ผู้จัดตัวอย่าง");
        assertThat(detail.location()).isEqualTo("ลานตัวอย่าง");
        assertThat(detail.startDate()).isEqualTo(LocalDate.of(2100, 1, 15));
        assertThat(detail.boothCount()).isEqualTo(3);
        assertThat(detail.zoneList()).extracting(EventDetail.Zone::name, EventDetail.Zone::boothCount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("โซน A", 2),
                        org.assertj.core.groups.Tuple.tuple("โซน B", 1));
        assertThat(detail.boothList().getFirst().price()).isEqualByComparingTo("3500.00");
        assertThat(detail.cancellationRuleList()).extracting(EventDetail.CancellationRule::refundPercent)
                .containsExactly(100, 0);
        assertThat(detail.review()).isNotNull();
        assertThat(detail.review().overdue()).isFalse();
        assertThat(detail.checklist()).allMatch(EventDetail.CheckItem::passed);
        assertThat(detail.passedCount()).isEqualTo(detail.checkedTotal()).isEqualTo(6);
    }

    @Test
    void detailFailsChecklistForIncompleteEvent() {
        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setCode("EV-0099");
        stubDetail(event, List.of(), List.of(), List.of());
        when(eventReviewRepository.findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.empty());

        EventDetail detail = service.detail(event.getId());

        assertThat(detail.review()).isNull();
        assertThat(detail.organizerName()).isNull();
        assertThat(detail.passedCount()).isZero();
        assertThat(detail.checklist()).noneMatch(EventDetail.CheckItem::passed);
    }

    @Test
    void detailFailsWhenEndDateBeforeStartDateOrBoothHasNoZone() {
        Event event = completeEvent();
        event.setEndDate(LocalDate.of(2100, 1, 10));
        EventZone zoneA = zone(event, "โซน A", "0");
        stubDetail(event, List.of(zoneA), List.of(booth(event, null, "X01")), List.of(rule(event, 7, 50)));
        when(eventReviewRepository.findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.empty());

        EventDetail detail = service.detail(event.getId());

        assertThat(detail.checklist()).filteredOn(item -> !item.passed()).extracting(EventDetail.CheckItem::key)
                .containsExactlyInAnyOrder("eventDate", "booth", "zonePrice");
    }

    @Test
    void detailFailsChecklistForPastDateInvalidRefundAndEmptyZone() {
        Event event = completeEvent();
        event.setStartDate(LocalDate.of(2020, 1, 1));
        event.setEndDate(LocalDate.of(2020, 1, 2));
        EventZone used = zone(event, "โซน A", "100");
        EventZone empty = zone(event, "โซน B", "100");
        stubDetail(event, List.of(used, empty), List.of(booth(event, used, "A01")), List.of(rule(event, 7, 250)));
        when(eventReviewRepository.findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.empty());

        EventDetail detail = service.detail(event.getId());

        assertThat(detail.checklist()).filteredOn(item -> !item.passed()).extracting(EventDetail.CheckItem::key)
                .containsExactlyInAnyOrder("eventDate", "zonePrice", "cancellation");
    }

    @Test
    void detailHidesReviewAlreadyDecided() {
        Event event = completeEvent();
        stubDetail(event, List.of(), List.of(), List.of());
        EventReview decided = review(LocalDateTime.of(2100, 1, 5, 10, 0));
        decided.setResult(EventReview.Result.APPROVED);
        when(eventReviewRepository.findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(event.getId()))
                .thenReturn(Optional.of(decided));

        assertThat(service.detail(event.getId()).review()).isNull();
    }

    @Test
    void detailThrowsNotFoundForUnknownEvent() {
        UUID id = UUID.randomUUID();
        when(eventRepository.findWithOrganizerById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(id))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND))
                .hasMessage("ไม่พบ Event");
    }

    private void stubDetail(Event event, List<EventZone> zones, List<EventBooth> booths,
                            List<EventCancellationRule> rules) {
        when(eventRepository.findWithOrganizerById(event.getId())).thenReturn(Optional.of(event));
        when(eventZoneRepository.findByEvent_IdOrderByName(event.getId())).thenReturn(zones);
        when(eventBoothRepository.findByEvent_IdOrderByCode(event.getId())).thenReturn(booths);
        when(eventCancellationRuleRepository.findByEvent_IdOrderByDaysBeforeDesc(event.getId())).thenReturn(rules);
    }

    private static Event completeEvent() {
        UserAccount organizer = new UserAccount();
        organizer.setDisplayName("ผู้จัดตัวอย่าง");
        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setCode("EV-0021");
        event.setName("ตลาดนัดปลายปี");
        event.setOrganizer(organizer);
        event.setBookingMode(Event.BookingMode.MODE_A);
        event.setStatus(Event.Status.PENDING_APPROVAL);
        event.setLocation("ลานตัวอย่าง");
        event.setStartDate(LocalDate.of(2100, 1, 15));
        event.setEndDate(LocalDate.of(2100, 1, 17));
        return event;
    }

    private static EventZone zone(Event event, String name, String price) {
        EventZone zone = new EventZone();
        zone.setId(UUID.randomUUID());
        zone.setEvent(event);
        zone.setName(name);
        zone.setPrice(new BigDecimal(price));
        return zone;
    }

    @Test
    void boothCheckFailsWhenEveryBoothIsDisabled() {
        Event event = new Event();
        event.setId(UUID.randomUUID());
        EventZone zone = zone(event, "A", "10");
        EventBooth disabled = booth(event, zone, "A01");
        disabled.setStatus(EventBooth.Status.DISABLED);
        stubDetail(event, List.of(zone), List.of(disabled), List.of());

        assertThat(service.detail(event.getId()).checklist())
                .filteredOn(item -> item.key().equals("booth"))
                .extracting(EventDetail.CheckItem::passed)
                .containsExactly(false);
    }

    @Test
    void zoneCheckFailsWhenOneZoneHasOnlyDisabledBooth() {
        Event event = new Event();
        event.setId(UUID.randomUUID());
        EventZone open = zone(event, "A", "10");
        EventZone closed = zone(event, "B", "10");
        EventBooth disabled = booth(event, closed, "B01");
        disabled.setStatus(EventBooth.Status.DISABLED);
        stubDetail(event, List.of(open, closed), List.of(booth(event, open, "A01"), disabled), List.of());

        EventDetail detail = service.detail(event.getId());

        assertThat(detail.checklist())
                .filteredOn(item -> item.key().equals("booth") || item.key().equals("zonePrice"))
                .extracting(EventDetail.CheckItem::key, EventDetail.CheckItem::passed)
                .containsExactly(tuple("booth", true),
                        tuple("zonePrice", false));
        assertThat(detail.boothList()).extracting(EventDetail.Booth::status)
                .containsExactly(EventBooth.Status.AVAILABLE, EventBooth.Status.DISABLED);
    }

    private static EventBooth booth(Event event, EventZone zone, String code) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(new BigDecimal("3"));
        booth.setDepthM(new BigDecimal("3"));
        return booth;
    }

    private static EventCancellationRule rule(Event event, int daysBefore, int refundPercent) {
        EventCancellationRule rule = new EventCancellationRule();
        rule.setEvent(event);
        rule.setDaysBefore(daysBefore);
        rule.setRefundPercent(refundPercent);
        return rule;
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
