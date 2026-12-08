package com.event.backend.modules.booth.service;

import com.event.backend.modules.booth.dto.OrganizerZone;
import com.event.backend.modules.booth.dto.ZoneCreate;
import com.event.backend.modules.booth.dto.ZoneUpdate;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booth.service.BoothFixture.assertFailure;
import static com.event.backend.modules.booth.service.BoothFixture.booth;
import static com.event.backend.modules.booth.service.BoothFixture.zone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventZoneServiceTest {

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventZoneRepository zoneRepository = mock(EventZoneRepository.class);
    private final EventBoothRepository boothRepository = mock(EventBoothRepository.class);
    private final EventZoneService service = new EventZoneService(eventRepository, zoneRepository, boothRepository);

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();

    @BeforeEach
    void savingReturnsTheZone() {
        when(zoneRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void listCountsBoothOfEachZoneAndQuotaSkipsDisabled() {
        stored(Event.Status.DRAFT);
        EventZone food = zone("A", "500.00");
        EventZone craft = zone("B", "300.00");
        EventBooth disabled = booth(food, "A02", null, null);
        disabled.setStatus(EventBooth.Status.DISABLED);
        when(zoneRepository.findByEvent_IdOrderByName(eventId)).thenReturn(List.of(food, craft));
        when(boothRepository.findByEvent_IdOrderByCode(eventId))
                .thenReturn(List.of(booth(food, "A01", null, null), disabled, booth(null, "X01", null, null)));

        assertThat(service.list(organizerId, eventId)).containsExactly(
                new OrganizerZone(food.getId(), "A", new BigDecimal("500.00"), 2, 1),
                new OrganizerZone(craft.getId(), "B", new BigDecimal("300.00"), 0, 0));
    }

    @Test
    void listOfSomeoneElseIsNotFound() {
        stored(Event.Status.DRAFT);

        assertFailure(() -> service.list(UUID.randomUUID(), eventId), HttpStatus.NOT_FOUND, "ไม่พบ Event");
    }

    @Test
    void createSavesTrimmedZoneOfTheEvent() {
        Event event = stored(Event.Status.DRAFT);

        service.create(organizerId, eventId, new ZoneCreate("  โซน A ", new BigDecimal("500")));

        ArgumentCaptor<EventZone> saved = ArgumentCaptor.forClass(EventZone.class);
        verify(zoneRepository).save(saved.capture());
        assertThat(saved.getValue().getEvent()).isSameAs(event);
        assertThat(saved.getValue().getName()).isEqualTo("โซน A");
        assertThat(saved.getValue().getPrice()).isEqualByComparingTo("500");
    }

    @Test
    void createRejectsTakenName() {
        stored(Event.Status.DRAFT);
        when(zoneRepository.existsByEvent_IdAndName(eventId, "A")).thenReturn(true);

        assertFailure(() -> service.create(organizerId, eventId, new ZoneCreate(" A ", BigDecimal.ONE)),
                HttpStatus.CONFLICT, "มีโซนชื่อนี้แล้ว");
        verify(zoneRepository, never()).save(any());
    }

    @Test
    void createIsRejectedWhileWaitingForReview() {
        stored(Event.Status.PENDING_APPROVAL);

        assertFailure(() -> service.create(organizerId, eventId, new ZoneCreate("A", BigDecimal.ONE)),
                HttpStatus.CONFLICT, "Event อยู่ระหว่างรอตรวจ แก้ไขไม่ได้");
        verify(zoneRepository, never()).save(any());
    }

    @Test
    void updateChangesNameAndPriceOfDraft() {
        stored(Event.Status.DRAFT);
        EventZone zone = storedZone("A", "500.00");
        when(boothRepository.findByEvent_IdOrderByCode(eventId)).thenReturn(List.of(booth(zone, "A01", null, null)));

        OrganizerZone result = service.update(organizerId, eventId, zone.getId(),
                new ZoneUpdate(" B ", new BigDecimal("700")));

        assertThat(result).isEqualTo(new OrganizerZone(zone.getId(), "B", new BigDecimal("700"), 1, 1));
        verify(zoneRepository).save(zone);
    }

    @Test
    void updateRejectsNameOfAnotherZone() {
        stored(Event.Status.DRAFT);
        EventZone zone = storedZone("A", "500.00");
        when(zoneRepository.existsByEvent_IdAndNameAndIdNot(eventId, "B", zone.getId())).thenReturn(true);

        assertFailure(() -> service.update(organizerId, eventId, zone.getId(), new ZoneUpdate("B", null)),
                HttpStatus.CONFLICT, "มีโซนชื่อนี้แล้ว");
        assertThat(zone.getName()).isEqualTo("A");
    }

    @Test
    void openedEventKeepsPriceButCanRename() {
        stored(Event.Status.OPEN);
        EventZone zone = storedZone("A", "500.00");

        assertFailure(() -> service.update(organizerId, eventId, zone.getId(),
                        new ZoneUpdate(null, new BigDecimal("501"))),
                HttpStatus.CONFLICT, "เปิดจองแล้ว แก้ค่าเช่าของโซนไม่ได้");
        assertThat(zone.getPrice()).isEqualByComparingTo("500");

        service.update(organizerId, eventId, zone.getId(), new ZoneUpdate("B", new BigDecimal("500")));
        assertThat(zone.getName()).isEqualTo("B");
    }

    @Test
    void openedEventCannotAddZone() {
        stored(Event.Status.OPEN);

        assertFailure(() -> service.create(organizerId, eventId, new ZoneCreate("A", BigDecimal.ONE)),
                HttpStatus.CONFLICT, "เปิดจองแล้ว เพิ่มโซนไม่ได้");
        verify(zoneRepository, never()).save(any());
    }

    @Test
    void anotherOrganizerCannotWriteZone() {
        stored(Event.Status.DRAFT);
        EventZone zone = storedZone("A", "500.00");
        UUID stranger = UUID.randomUUID();

        assertFailure(() -> service.create(stranger, eventId, new ZoneCreate("B", BigDecimal.ONE)),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        assertFailure(() -> service.update(stranger, eventId, zone.getId(), new ZoneUpdate("B", null)),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        assertFailure(() -> service.delete(stranger, eventId, zone.getId()), HttpStatus.NOT_FOUND, "ไม่พบ Event");
        verify(zoneRepository, never()).save(any());
        verify(zoneRepository, never()).delete(any());
    }

    @Test
    void zoneOfAnotherEventIsNotFound() {
        stored(Event.Status.DRAFT);

        assertFailure(() -> service.update(organizerId, eventId, UUID.randomUUID(), new ZoneUpdate("B", null)),
                HttpStatus.NOT_FOUND, "ไม่พบโซน");
        assertFailure(() -> service.delete(organizerId, eventId, UUID.randomUUID()),
                HttpStatus.NOT_FOUND, "ไม่พบโซน");
    }

    @Test
    void deleteRemovesEmptyZoneOnly() {
        stored(Event.Status.DRAFT);
        EventZone zone = storedZone("A", "500.00");
        when(boothRepository.existsByZone_Id(zone.getId())).thenReturn(true, false);

        assertFailure(() -> service.delete(organizerId, eventId, zone.getId()),
                HttpStatus.CONFLICT, "โซนยังมีบูธ ย้ายหรือลบบูธก่อน");
        verify(zoneRepository, never()).delete(any());

        service.delete(organizerId, eventId, zone.getId());
        verify(zoneRepository).delete(zone);
    }

    private Event stored(Event.Status status) {
        Event event = BoothFixture.event(organizerId, status);
        when(eventRepository.findByIdForUpdate(eventId)).thenReturn(Optional.of(event));
        when(eventRepository.findWithOrganizerById(eventId)).thenReturn(Optional.of(event));
        return event;
    }

    private EventZone storedZone(String name, String price) {
        EventZone zone = zone(name, price);
        when(zoneRepository.findByIdAndEvent_Id(zone.getId(), eventId)).thenReturn(Optional.of(zone));
        return zone;
    }
}
