package com.event.backend.modules.booth.service;

import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.service.AdminEventService;
import com.event.backend.modules.booth.dto.LayoutPublication;
import com.event.backend.modules.booth.dto.LayoutSave;
import com.event.backend.modules.booth.dto.OrganizerBooth;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booth.service.BoothFixture.assertFailure;
import static com.event.backend.modules.booth.service.BoothFixture.booth;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventLayoutServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventBoothRepository boothRepository = mock(EventBoothRepository.class);
    private final AdminEventService adminEventService = mock(AdminEventService.class);
    private final EventLayoutService service =
            new EventLayoutService(eventRepository, boothRepository, adminEventService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

    @Test
    void saveMovesListedBoothAndKeepsTheRest() {
        stored(Event.Status.DRAFT);
        EventBooth first = booth(null, "A01", 1, 1);
        EventBooth removed = booth(null, "A02", 2, 2);
        EventBooth untouched = booth(null, "A03", 3, 3);
        storedBooth(first, removed, untouched);

        List<OrganizerBooth> result = service.save(organizerId, eventId,
                layout(position(first, 10, 20), position(removed, null, null)));

        assertThat(result).extracting(OrganizerBooth::code, OrganizerBooth::posX, OrganizerBooth::posY)
                .containsExactly(tuple("A01", 10, 20),
                        tuple("A02", null, null),
                        tuple("A03", 3, 3));
        assertThat(first.getPosX()).isEqualTo(10);
        verify(boothRepository).saveAll(List.of(first, removed, untouched));
    }

    @Test
    void anotherOrganizerCannotSaveLayout() {
        stored(Event.Status.DRAFT);
        EventBooth first = booth(null, "A01", 1, 1);
        storedBooth(first);

        assertFailure(() -> service.save(UUID.randomUUID(), eventId, layout(position(first, 9, 9))),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        assertThat(first.getPosX()).isEqualTo(1);
        verify(boothRepository, never()).saveAll(any());
    }

    @Test
    void saveRejectsHalfPositionUnknownAndRepeatedBooth() {
        stored(Event.Status.DRAFT);
        EventBooth first = booth(null, "A01", 1, 1);
        storedBooth(first);

        assertFailure(() -> service.save(organizerId, eventId, layout(position(first, 5, null))),
                HttpStatus.BAD_REQUEST, "ตำแหน่งบูธต้องมีทั้ง posX และ posY");
        assertFailure(() -> service.save(organizerId, eventId,
                        layout(new LayoutSave.Position(UUID.randomUUID(), 1, 1))),
                HttpStatus.BAD_REQUEST, "ไม่พบบูธใน Event นี้");
        assertFailure(() -> service.save(organizerId, eventId,
                        layout(position(first, 1, 1), position(first, 2, 2))),
                HttpStatus.BAD_REQUEST, "ส่งบูธเดียวกันมาซ้ำ");
    }

    @Test
    void openedEventOnlyPlacesBoothThatHasNoPosition() {
        stored(Event.Status.OPEN);
        EventBooth placed = booth(null, "A01", 1, 1);
        EventBooth loose = booth(null, "A02", null, null);
        storedBooth(placed, loose);

        assertFailure(() -> service.save(organizerId, eventId, layout(position(placed, 9, 9))),
                HttpStatus.CONFLICT, "เปิดจองแล้ว ย้ายตำแหน่งบูธไม่ได้");
        assertThat(placed.getPosX()).isEqualTo(1);

        service.save(organizerId, eventId, layout(position(placed, 1, 1), position(loose, 4, 5)));
        assertThat(loose.getPosX()).isEqualTo(4);
        assertThat(loose.getPosY()).isEqualTo(5);
    }

    @Test
    void saveIsRejectedWhileWaitingForReview() {
        stored(Event.Status.PENDING_APPROVAL);

        assertFailure(() -> service.save(organizerId, eventId, layout()),
                HttpStatus.CONFLICT, "Event อยู่ระหว่างรอตรวจ แก้ไขไม่ได้");
    }

    @Test
    void publishStampsTheTimeAndIgnoresCheckOutsideLayout() {
        Event event = stored(Event.Status.DRAFT);
        checklist(item("booth", true), item("zonePrice", true), item("cancellation", false));

        LayoutPublication result = service.publish(organizerId, eventId);

        assertThat(event.getLayoutPublishedAt()).isNotNull();
        assertThat(result).isEqualTo(new LayoutPublication(eventId, event.getLayoutPublishedAt()));
        verify(eventRepository).save(event);
    }

    @Test
    void publishRejectsIncompleteLayout() {
        Event event = stored(Event.Status.DRAFT);
        checklist(item("booth", false), item("zonePrice", false), item("location", false));

        assertFailure(() -> service.publish(organizerId, eventId), HttpStatus.CONFLICT,
                "เผยแพร่ผังไม่ได้ ผังยังไม่ครบ: ข้อ booth, ข้อ zonePrice");
        assertThat(event.getLayoutPublishedAt()).isNull();
        verify(eventRepository, never()).save(any());
    }

    @Test
    void publishOfSomeoneElseIsNotFound() {
        stored(Event.Status.DRAFT);

        assertFailure(() -> service.publish(UUID.randomUUID(), eventId), HttpStatus.NOT_FOUND, "ไม่พบ Event");
    }

    private static EventDetail.CheckItem item(String key, boolean passed) {
        return new EventDetail.CheckItem(key, "ข้อ " + key, passed);
    }

    private void checklist(EventDetail.CheckItem... item) {
        EventDetail detail = mock(EventDetail.class);
        when(detail.checklist()).thenReturn(Arrays.asList(item));
        when(adminEventService.detail(eventId)).thenReturn(detail);
    }

    private static LayoutSave.Position position(EventBooth booth, Integer posX, Integer posY) {
        return new LayoutSave.Position(booth.getId(), posX, posY);
    }

    private static LayoutSave layout(LayoutSave.Position... position) {
        return new LayoutSave(List.of(position));
    }

    private Event stored(Event.Status status) {
        Event event = BoothFixture.event(organizerId, status);
        when(eventRepository.findByIdForUpdate(eventId)).thenReturn(Optional.of(event));
        return event;
    }

    private void storedBooth(EventBooth... booth) {
        when(boothRepository.findByEvent_IdOrderByCode(eventId)).thenReturn(List.of(booth));
    }
}
