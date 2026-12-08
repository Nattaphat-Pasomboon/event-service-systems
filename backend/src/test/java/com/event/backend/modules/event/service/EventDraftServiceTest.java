package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.event.dto.EventCreate;
import com.event.backend.modules.event.dto.EventUpdate;
import com.event.backend.modules.event.dto.OrganizerEvent;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventDraftServiceTest {

    private static final LocalDate START = LocalDate.of(2027, 3, 1);
    private static final LocalDate END = LocalDate.of(2027, 3, 3);

    private final EventRepository eventRepository = mock(EventRepository.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EventImageService eventImageService = mock(EventImageService.class);
    private final EventDraftService service = new EventDraftService(eventRepository, userAccountRepository,
            eventImageService, TransactionOperations.withoutTransaction());

    private final UUID organizerId = UUID.randomUUID();
    private final UUID eventId = UUID.randomUUID();
    private final UserAccount organizer = new UserAccount();

    @BeforeEach
    void savingReturnsTheEvent() {
        organizer.setId(organizerId);
        when(userAccountRepository.findById(organizerId)).thenReturn(Optional.of(organizer));
        when(eventRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(eventRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void createSavesTrimmedDraftWithNextCode() {
        when(eventRepository.findLastCodeNumber()).thenReturn(21L);
        when(eventImageService.url("img")).thenReturn("signed");

        OrganizerEvent created = service.create(organizerId,
                new EventCreate(" ตลาดนัด ", " รายละเอียด ", "  ", START, END, "img"));

        assertThat(created.code()).isEqualTo("EV-0022");
        assertThat(created.status()).isEqualTo(Event.Status.DRAFT);
        assertThat(created.name()).isEqualTo("ตลาดนัด");
        assertThat(created.description()).isEqualTo("รายละเอียด");
        assertThat(created.location()).isNull();
        assertThat(created.startDate()).isEqualTo(START);
        assertThat(created.endDate()).isEqualTo(END);
        assertThat(created.imageUrl()).isEqualTo("signed");
        verify(eventImageService).requireAttachable(organizerId, "img");
        ArgumentCaptor<Event> saved = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getOrganizer()).isSameAs(organizer);
        assertThat(saved.getValue().getImageKey()).isEqualTo("img");
    }

    @Test
    void createRejectsEndBeforeStart() {
        assertThatThrownBy(() -> service.create(organizerId, new EventCreate("งาน", null, null, END, START, null)))
                .hasMessage("วันสิ้นสุดต้องไม่ก่อนวันเริ่ม");
        verify(eventRepository, never()).saveAndFlush(any());
    }

    @Test
    void createSavesNothingWhenImageIsRejected() {
        doThrow(new BusinessException("ไม่พบรูป กรุณาอัปโหลดใหม่"))
                .when(eventImageService).requireAttachable(organizerId, "img");

        assertThatThrownBy(() -> service.create(organizerId, new EventCreate("งาน", null, null, null, null, "img")))
                .hasMessage("ไม่พบรูป กรุณาอัปโหลดใหม่");
        verify(eventRepository, never()).saveAndFlush(any());
    }

    @Test
    void duplicateCodeAsksToRetry() {
        when(eventRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_event_code"));

        assertConflict(() -> service.create(organizerId, new EventCreate("งาน", null, null, null, null, null)),
                "มีการสร้าง Event พร้อมกัน กรุณาส่งอีกครั้ง");
    }

    @Test
    void updateChangesOnlyTheFieldThatWasSent() {
        Event event = existing(Event.Status.DRAFT);

        service.update(organizerId, eventId, new EventUpdate("ชื่อใหม่", null, null, null, null, null));

        assertThat(event.getName()).isEqualTo("ชื่อใหม่");
        assertThat(event.getDescription()).isEqualTo("เดิม");
        assertThat(event.getLocation()).isEqualTo("กรุงเทพ");
        assertThat(event.getStartDate()).isEqualTo(START);
        assertThat(event.getEndDate()).isEqualTo(END);
        assertThat(event.getImageKey()).isEqualTo("old");
    }

    @Test
    void emptyTextClearsOptionalField() {
        Event event = existing(Event.Status.DRAFT);

        service.update(organizerId, eventId, new EventUpdate(null, "", " ", null, null, ""));

        assertThat(event.getDescription()).isNull();
        assertThat(event.getLocation()).isNull();
        assertThat(event.getImageKey()).isNull();
        verify(eventImageService, never()).requireAttachable(any(), any());
    }

    @Test
    void draftCanChangeDateAndLocation() {
        Event event = existing(Event.Status.DRAFT);

        service.update(organizerId, eventId,
                new EventUpdate(null, null, "เชียงใหม่", START.plusDays(1), END.plusDays(1), "new"));

        assertThat(event.getLocation()).isEqualTo("เชียงใหม่");
        assertThat(event.getStartDate()).isEqualTo(START.plusDays(1));
        assertThat(event.getEndDate()).isEqualTo(END.plusDays(1));
        assertThat(event.getImageKey()).isEqualTo("new");
        verify(eventImageService).requireAttachable(organizerId, "new");
    }

    @Test
    void newDateIsCheckedAgainstTheStoredOne() {
        existing(Event.Status.DRAFT);

        assertThatThrownBy(() -> service.update(organizerId, eventId,
                new EventUpdate(null, null, null, END.plusDays(1), null, null)))
                .hasMessage("วันสิ้นสุดต้องไม่ก่อนวันเริ่ม");
    }

    @Test
    void bookableEventCannotChangeDateOrLocation() {
        for (Event.Status status : new Event.Status[]{Event.Status.OPEN, Event.Status.CLOSED}) {
            Event event = existing(status);
            for (EventUpdate form : new EventUpdate[]{
                    new EventUpdate(null, null, "เชียงใหม่", null, null, null),
                    new EventUpdate(null, null, "", null, null, null),
                    new EventUpdate(null, null, null, START.minusDays(1), null, null),
                    new EventUpdate(null, null, null, null, END.plusDays(1), null)}) {
                assertConflict(() -> service.update(organizerId, eventId, form),
                        "เปิดจองแล้ว แก้วันจัดงานหรือสถานที่ไม่ได้");
            }
            assertThat(event.getLocation()).isEqualTo("กรุงเทพ");
        }
        verify(eventRepository, never()).save(any());
    }

    @Test
    void bookableEventCanChangeNameWhenCriticalValueIsUnchanged() {
        Event event = existing(Event.Status.OPEN);

        service.update(organizerId, eventId,
                new EventUpdate("ชื่อใหม่", "ใหม่", " กรุงเทพ ", START, END, "new"));

        assertThat(event.getName()).isEqualTo("ชื่อใหม่");
        assertThat(event.getDescription()).isEqualTo("ใหม่");
        assertThat(event.getImageKey()).isEqualTo("new");
    }

    @Test
    void eventUnderReviewOrFinishedCannotBeEdited() {
        EventUpdate form = new EventUpdate("ชื่อใหม่", null, null, null, null, null);
        existing(Event.Status.PENDING_APPROVAL);
        assertConflict(() -> service.update(organizerId, eventId, form), "Event อยู่ระหว่างรอตรวจ แก้ไขไม่ได้");
        for (Event.Status status : new Event.Status[]{Event.Status.COMPLETED, Event.Status.CANCELLED}) {
            existing(status);
            assertConflict(() -> service.update(organizerId, eventId, form),
                    "Event จบหรือถูกยกเลิกแล้ว แก้ไขไม่ได้");
        }
        verify(eventRepository, never()).save(any());
    }

    @Test
    void eventOfAnotherOrganizerIsNotFound() {
        existing(Event.Status.DRAFT);

        assertThatThrownBy(() -> service.update(UUID.randomUUID(), eventId,
                new EventUpdate("ชื่อใหม่", null, null, null, null, null)))
                .hasMessage("ไม่พบ Event")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private Event existing(Event.Status status) {
        Event event = new Event();
        event.setCode("EV-0001");
        event.setOrganizer(organizer);
        event.setStatus(status);
        event.setName("งานเดิม");
        event.setDescription("เดิม");
        event.setLocation("กรุงเทพ");
        event.setStartDate(START);
        event.setEndDate(END);
        event.setImageKey("old");
        when(eventRepository.findByIdForUpdate(eventId)).thenReturn(Optional.of(event));
        return event;
    }

    private static void assertConflict(Runnable action, String message) {
        assertThatThrownBy(action::run)
                .hasMessage(message)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }
}
