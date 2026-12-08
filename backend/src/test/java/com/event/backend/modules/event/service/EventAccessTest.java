package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.event.entity.Event;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventAccessTest {

    private final UUID organizerId = UUID.randomUUID();

    @Test
    void ownerGetsTheEvent() {
        Event event = ownedBy(organizerId);

        assertThat(EventAccess.requireOwned(Optional.of(event), organizerId)).isSameAs(event);
    }

    @Test
    void missingEventAndEventOfSomeoneElseLookTheSame() {
        for (Optional<Event> found : List.of(Optional.<Event>empty(),
                Optional.of(ownedBy(UUID.randomUUID())), Optional.of(new Event()))) {
            assertThatThrownBy(() -> EventAccess.requireOwned(found, organizerId))
                    .hasMessage("ไม่พบ Event")
                    .isInstanceOfSatisfying(BusinessException.class,
                            error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        }
    }

    @ParameterizedTest
    @EnumSource(value = Event.Status.class, names = {"DRAFT", "OPEN", "CLOSED"})
    void ownerCanEditDraftAndOpenedEvent(Event.Status status) {
        Event event = ownedBy(organizerId);
        event.setStatus(status);

        assertThat(EventAccess.requireEditableOwned(Optional.of(event), organizerId)).isSameAs(event);
    }

    @ParameterizedTest
    @EnumSource(value = Event.Status.class, names = {"PENDING_APPROVAL", "COMPLETED", "CANCELLED"})
    void reviewedOrFinishedEventCannotBeEdited(Event.Status status) {
        Event event = ownedBy(organizerId);
        event.setStatus(status);

        assertThatThrownBy(() -> EventAccess.requireEditableOwned(Optional.of(event), organizerId))
                .hasMessageEndingWith("แก้ไขไม่ได้")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void editingEventOfSomeoneElseIsNotFound() {
        Event event = ownedBy(UUID.randomUUID());

        assertThatThrownBy(() -> EventAccess.requireEditableOwned(Optional.of(event), organizerId))
                .hasMessage("ไม่พบ Event")
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private static Event ownedBy(UUID id) {
        UserAccount organizer = new UserAccount();
        organizer.setId(id);
        Event event = new Event();
        event.setOrganizer(organizer);
        return event;
    }
}
