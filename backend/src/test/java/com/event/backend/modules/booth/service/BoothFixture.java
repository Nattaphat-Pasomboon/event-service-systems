package com.event.backend.modules.booth.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class BoothFixture {

    private BoothFixture() {
    }

    static Event event(UUID organizerId, Event.Status status) {
        UserAccount organizer = new UserAccount();
        organizer.setId(organizerId);
        Event event = new Event();
        event.setOrganizer(organizer);
        event.setStatus(status);
        return event;
    }

    static EventZone zone(String name, String price) {
        EventZone zone = new EventZone();
        zone.setId(UUID.randomUUID());
        zone.setName(name);
        zone.setPrice(new BigDecimal(price));
        return zone;
    }

    static EventBooth booth(EventZone zone, String code, Integer posX, Integer posY) {
        EventBooth booth = new EventBooth();
        booth.setId(UUID.randomUUID());
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(new BigDecimal("3.00"));
        booth.setDepthM(new BigDecimal("2.00"));
        booth.setPosX(posX);
        booth.setPosY(posY);
        return booth;
    }

    static void assertFailure(ThrowingCallable action, HttpStatus status, String message) {
        assertThatThrownBy(action)
                .hasMessage(message)
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(status));
    }
}
