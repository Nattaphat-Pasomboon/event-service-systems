package com.event.backend.modules.booth.service;

import com.event.backend.modules.booth.dto.BoothCreate;
import com.event.backend.modules.booth.dto.BoothUpdate;
import com.event.backend.modules.booth.dto.OrganizerBooth;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.entity.BoothHold;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.repository.BoothHoldRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.service.EventDiscoveryService;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.event.backend.modules.booth.service.BoothFixture.assertFailure;
import static com.event.backend.modules.booth.service.BoothFixture.booth;
import static com.event.backend.modules.booth.service.BoothFixture.zone;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventBoothServiceTest {

    private static final String LOCKED = "เปิดจองแล้ว แก้หมายเลข โซน ขนาด หรือตำแหน่งบูธไม่ได้";

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final EventZoneRepository zoneRepository = mock(EventZoneRepository.class);
    private final EventBoothRepository boothRepository = mock(EventBoothRepository.class);
    private final BookingRepository bookingRepository = mock(BookingRepository.class);
    private final BoothHoldRepository holdRepository = mock(BoothHoldRepository.class);
    private final EventDiscoveryService discoveryService = mock(EventDiscoveryService.class);
    private final EventBoothService service = new EventBoothService(eventRepository, zoneRepository, boothRepository,
            bookingRepository, holdRepository, discoveryService, java.time.Clock.system(com.event.backend.BackendApplication.TIME_ZONE));

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();
    private EventZone food;

    @BeforeEach
    void setUp() {
        when(boothRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        food = storedZone("A", "500.00");
    }

    @Test
    void listShowsPriceFromZoneAndKeepsBoothWithoutZone() {
        stored(Event.Status.DRAFT);
        EventBooth placed = booth(food, "A01", 10, 20);
        EventBooth loose = booth(null, "X01", null, null);
        when(boothRepository.findByEvent_IdOrderByCode(eventId)).thenReturn(List.of(placed, loose));

        assertThat(service.list(organizerId, eventId)).containsExactly(
                new OrganizerBooth(placed.getId(), "A01", food.getId(), "A", new BigDecimal("500.00"),
                        new BigDecimal("3.00"), new BigDecimal("2.00"), 10, 20, EventBooth.Status.AVAILABLE),
                new OrganizerBooth(loose.getId(), "X01", null, null, null,
                        new BigDecimal("3.00"), new BigDecimal("2.00"), null, null, EventBooth.Status.AVAILABLE));
    }

    @Test
    void listOfSomeoneElseIsNotFound() {
        stored(Event.Status.DRAFT);

        assertFailure(() -> service.list(UUID.randomUUID(), eventId), HttpStatus.NOT_FOUND, "ไม่พบ Event");
    }

    @Test
    void createSavesEveryField() {
        Event event = stored(Event.Status.DRAFT);

        service.create(organizerId, eventId, new BoothCreate(" A01 ", food.getId(), new BigDecimal("4"),
                new BigDecimal("2.5"), 10, 20, EventBooth.Status.DISABLED));

        EventBooth saved = savedBooth();
        assertThat(saved.getEvent()).isSameAs(event);
        assertThat(saved.getZone()).isSameAs(food);
        assertThat(saved.getCode()).isEqualTo("A01");
        assertThat(saved.getWidthM()).isEqualByComparingTo("4");
        assertThat(saved.getDepthM()).isEqualByComparingTo("2.5");
        assertThat(saved.getPosX()).isEqualTo(10);
        assertThat(saved.getPosY()).isEqualTo(20);
        assertThat(saved.getStatus()).isEqualTo(EventBooth.Status.DISABLED);
    }

    @Test
    void createFromListIsAvailableWithoutPosition() {
        stored(Event.Status.DRAFT);

        service.create(organizerId, eventId, newBooth("A01", food.getId(), null, null));

        assertThat(savedBooth().getStatus()).isEqualTo(EventBooth.Status.AVAILABLE);
        assertThat(savedBooth().getPosX()).isNull();
    }

    @Test
    void createRejectsHalfPositionTakenCodeAndForeignZone() {
        stored(Event.Status.DRAFT);
        when(boothRepository.existsByEvent_IdAndCode(eventId, "A09")).thenReturn(true);

        assertFailure(() -> service.create(organizerId, eventId, newBooth("A01", food.getId(), 1, null)),
                HttpStatus.BAD_REQUEST, "ตำแหน่งบูธต้องมีทั้ง posX และ posY");
        assertFailure(() -> service.create(organizerId, eventId, newBooth("A09", food.getId(), null, null)),
                HttpStatus.CONFLICT, "มีบูธหมายเลขนี้แล้ว");
        assertFailure(() -> service.create(organizerId, eventId, newBooth("A01", UUID.randomUUID(), null, null)),
                HttpStatus.BAD_REQUEST, "ไม่พบโซนใน Event นี้");
        verify(boothRepository, never()).save(any());
    }

    @Test
    void createIsRejectedAfterEventFinished() {
        stored(Event.Status.COMPLETED);

        assertFailure(() -> service.create(organizerId, eventId, newBooth("A01", food.getId(), null, null)),
                HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว แก้ไขไม่ได้");
    }

    @Test
    void updateChangesEveryFieldOfDraft() {
        stored(Event.Status.DRAFT);
        EventZone craft = storedZone("B", "300.00");
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));

        service.update(organizerId, eventId, booth.getId(), new BoothUpdate(" B01 ", craft.getId(),
                new BigDecimal("4"), new BigDecimal("5"), 30, 40, EventBooth.Status.DISABLED));

        assertThat(booth.getCode()).isEqualTo("B01");
        assertThat(booth.getZone()).isSameAs(craft);
        assertThat(booth.getWidthM()).isEqualByComparingTo("4");
        assertThat(booth.getDepthM()).isEqualByComparingTo("5");
        assertThat(booth.getPosX()).isEqualTo(30);
        assertThat(booth.getPosY()).isEqualTo(40);
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.DISABLED);
        verify(boothRepository).save(booth);
    }

    @Test
    void emptyUpdateKeepsEveryField() {
        stored(Event.Status.DRAFT);
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));

        service.update(organizerId, eventId, booth.getId(), change(null, null, null, null, null, null, null));

        assertThat(booth.getCode()).isEqualTo("A01");
        assertThat(booth.getZone()).isSameAs(food);
        assertThat(booth.getWidthM()).isEqualByComparingTo("3");
        assertThat(booth.getDepthM()).isEqualByComparingTo("2");
        assertThat(booth.getPosX()).isEqualTo(10);
        assertThat(booth.getPosY()).isEqualTo(20);
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.AVAILABLE);
    }

    @Test
    void updateRejectsHalfPositionTakenCodeAndForeignZone() {
        stored(Event.Status.DRAFT);
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));
        when(boothRepository.existsByEvent_IdAndCodeAndIdNot(eventId, "A02", booth.getId())).thenReturn(true);

        assertFailure(() -> service.update(organizerId, eventId, booth.getId(),
                        change(null, null, null, null, null, 5, null)),
                HttpStatus.BAD_REQUEST, "ตำแหน่งบูธต้องมีทั้ง posX และ posY");
        assertFailure(() -> service.update(organizerId, eventId, booth.getId(),
                        change("A02", null, null, null, null, null, null)),
                HttpStatus.CONFLICT, "มีบูธหมายเลขนี้แล้ว");
        assertFailure(() -> service.update(organizerId, eventId, booth.getId(),
                        change(null, UUID.randomUUID(), null, null, null, null, null)),
                HttpStatus.BAD_REQUEST, "ไม่พบโซนใน Event นี้");
        verify(boothRepository, never()).save(any());
    }

    @Test
    void openedEventLocksCodeZoneSizeAndPosition() {
        stored(Event.Status.OPEN);
        EventZone craft = storedZone("B", "300.00");
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));

        for (BoothUpdate form : List.of(
                change("A02", null, null, null, null, null, null),
                change(null, craft.getId(), null, null, null, null, null),
                change(null, null, "4", null, null, null, null),
                change(null, null, null, "4", null, null, null),
                change(null, null, null, null, 11, 20, null))) {
            assertFailure(() -> service.update(organizerId, eventId, booth.getId(), form),
                    HttpStatus.CONFLICT, LOCKED);
        }
        verify(boothRepository, never()).save(any());
    }

    @Test
    void openedEventLetsOrganizerDisableAndReopenAFreeBooth() {
        stored(Event.Status.OPEN);
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));

        service.update(organizerId, eventId, booth.getId(),
                change(null, null, null, null, null, null, EventBooth.Status.DISABLED));
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.DISABLED);

        service.update(organizerId, eventId, booth.getId(),
                change(null, null, null, null, null, null, EventBooth.Status.AVAILABLE));
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.AVAILABLE);
    }

    @Test
    void zoneBookingEventKeepsEnoughBoothsForPendingRequests() {
        Event event = stored(Event.Status.OPEN);
        event.setBookingMode(Event.BookingMode.MODE_B);
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));
        when(discoveryService.availableInZone(event.getId(), food.getId())).thenReturn(0L);

        assertFailure(() -> service.update(organizerId, eventId, booth.getId(),
                        change(null, null, null, null, null, null, EventBooth.Status.DISABLED)),
                HttpStatus.CONFLICT,
                "ปิดบูธนี้ไม่ได้ เพราะบูธที่เหลือในโซนไม่พอสำหรับการจองที่รอจัดสรร ต้องจัดการการจองก่อน");
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.AVAILABLE);

        when(discoveryService.availableInZone(event.getId(), food.getId())).thenReturn(1L);
        service.update(organizerId, eventId, booth.getId(),
                change(null, null, null, null, null, null, EventBooth.Status.DISABLED));
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.DISABLED);
    }

    @Test
    void bookedBoothCannotBeDisabledUntilTheBookingIsCleared() {
        stored(Event.Status.OPEN);
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));
        when(bookingRepository.existsByBooth_IdAndStatusIn(booth.getId(), Booking.OPEN_STATUS)).thenReturn(true);

        assertFailure(() -> service.update(organizerId, eventId, booth.getId(),
                        change(null, null, null, null, null, null, EventBooth.Status.DISABLED)),
                HttpStatus.CONFLICT, "บูธนี้มีการจองอยู่ ต้องจัดการการจองก่อนปิดใช้งาน");

        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.AVAILABLE);
        verify(boothRepository, never()).save(any());
    }

    @Test
    void boothWithAnActiveHoldCannotBeDisabledButAnExpiredHoldIsIgnored() {
        stored(Event.Status.OPEN);
        EventBooth booth = storedBooth(booth(food, "A01", 10, 20));
        BoothHold hold = new BoothHold();
        hold.setExpiresAt(LocalDateTime.now().plusMinutes(10));
        when(holdRepository.findByBooth_Id(booth.getId())).thenReturn(Optional.of(hold));

        assertFailure(() -> service.update(organizerId, eventId, booth.getId(),
                        change(null, null, null, null, null, null, EventBooth.Status.DISABLED)),
                HttpStatus.CONFLICT, "บูธนี้มีผู้ค้ากำลังทำรายการจองอยู่ ปิดใช้งานไม่ได้ในตอนนี้");

        hold.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        service.update(organizerId, eventId, booth.getId(),
                change(null, null, null, null, null, null, EventBooth.Status.DISABLED));
        assertThat(booth.getStatus()).isEqualTo(EventBooth.Status.DISABLED);
    }

    @Test
    void openedEventCannotAddBooth() {
        stored(Event.Status.OPEN);

        assertFailure(() -> service.create(organizerId, eventId, newBooth("A01", food.getId(), null, null)),
                HttpStatus.CONFLICT, "เปิดจองแล้ว เพิ่มบูธไม่ได้");
        verify(boothRepository, never()).save(any());
    }

    @Test
    void anotherOrganizerCannotWriteBooth() {
        stored(Event.Status.DRAFT);
        EventBooth booth = storedBooth(booth(food, "A01", null, null));
        UUID stranger = UUID.randomUUID();

        assertFailure(() -> service.create(stranger, eventId, newBooth("A02", food.getId(), null, null)),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        assertFailure(() -> service.update(stranger, eventId, booth.getId(),
                        change("A02", null, null, null, null, null, null)),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        assertFailure(() -> service.delete(stranger, eventId, booth.getId()),
                HttpStatus.NOT_FOUND, "ไม่พบ Event");
        verify(boothRepository, never()).save(any());
        verify(boothRepository, never()).delete(any());
    }

    @Test
    void openedEventAcceptsUnchangedValueAndFirstPlacement() {
        stored(Event.Status.OPEN);
        EventBooth booth = storedBooth(booth(food, "A01", null, null));
        booth.setStatus(EventBooth.Status.DISABLED);

        service.update(organizerId, eventId, booth.getId(), new BoothUpdate("A01", food.getId(),
                new BigDecimal("3"), new BigDecimal("2"), 10, 20, EventBooth.Status.DISABLED));

        assertThat(booth.getPosX()).isEqualTo(10);
        assertThat(booth.getPosY()).isEqualTo(20);
        verify(boothRepository).save(booth);
    }

    @Test
    void deleteRemovesBoothOfDraftOnly() {
        stored(Event.Status.DRAFT);
        EventBooth booth = storedBooth(booth(food, "A01", null, null));

        service.delete(organizerId, eventId, booth.getId());
        verify(boothRepository).delete(booth);
    }

    @Test
    void openedEventCannotDeleteBooth() {
        stored(Event.Status.CLOSED);
        EventBooth booth = storedBooth(booth(food, "A01", null, null));

        assertFailure(() -> service.delete(organizerId, eventId, booth.getId()),
                HttpStatus.CONFLICT, "เปิดจองแล้ว ลบบูธไม่ได้");
        verify(boothRepository, never()).delete(any());
    }

    @Test
    void boothOfAnotherEventIsNotFound() {
        stored(Event.Status.DRAFT);

        assertFailure(() -> service.delete(organizerId, eventId, UUID.randomUUID()),
                HttpStatus.NOT_FOUND, "ไม่พบบูธ");
    }

    private static BoothCreate newBooth(String code, UUID zoneId, Integer posX, Integer posY) {
        return new BoothCreate(code, zoneId, BigDecimal.ONE, BigDecimal.ONE, posX, posY, null);
    }

    private static BoothUpdate change(String code, UUID zoneId, String width, String depth,
                                      Integer posX, Integer posY, EventBooth.Status status) {
        return new BoothUpdate(code, zoneId, width == null ? null : new BigDecimal(width),
                depth == null ? null : new BigDecimal(depth), posX, posY, status);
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

    private EventBooth storedBooth(EventBooth booth) {
        when(boothRepository.findByIdAndEvent_Id(booth.getId(), eventId)).thenReturn(Optional.of(booth));
        return booth;
    }

    private EventBooth savedBooth() {
        ArgumentCaptor<EventBooth> saved = ArgumentCaptor.forClass(EventBooth.class);
        verify(boothRepository, atLeastOnce()).save(saved.capture());
        return saved.getValue();
    }
}
