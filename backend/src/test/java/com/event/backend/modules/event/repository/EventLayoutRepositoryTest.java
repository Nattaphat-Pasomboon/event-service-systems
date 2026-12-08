package com.event.backend.modules.event.repository;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class EventLayoutRepositoryTest {

    @Autowired
    private EventRepository eventRepository;
    @Autowired
    private EventZoneRepository zoneRepository;
    @Autowired
    private EventBoothRepository boothRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    void lookupAndDuplicateCheckStayInsideTheEvent() {
        Event event = saveEvent();
        Event other = saveEvent();
        EventZone zone = saveZone(event, "Food");
        EventZone empty = saveZone(event, "Craft");
        EventBooth booth = saveBooth(event, zone, "A01");

        assertThat(zoneRepository.findByIdAndEvent_Id(zone.getId(), event.getId())).contains(zone);
        assertThat(zoneRepository.findByIdAndEvent_Id(zone.getId(), other.getId())).isEmpty();
        assertThat(boothRepository.findByIdAndEvent_Id(booth.getId(), event.getId())).contains(booth);
        assertThat(boothRepository.findByIdAndEvent_Id(booth.getId(), other.getId())).isEmpty();

        // collation ของฐานข้อมูลไม่แยกตัวพิมพ์ ตรงกับ unique key
        assertThat(zoneRepository.existsByEvent_IdAndName(event.getId(), "food")).isTrue();
        assertThat(zoneRepository.existsByEvent_IdAndName(other.getId(), "Food")).isFalse();
        assertThat(zoneRepository.existsByEvent_IdAndNameAndIdNot(event.getId(), "Food", zone.getId())).isFalse();
        assertThat(zoneRepository.existsByEvent_IdAndNameAndIdNot(event.getId(), "Food", empty.getId())).isTrue();

        assertThat(boothRepository.existsByEvent_IdAndCode(event.getId(), "a01")).isTrue();
        assertThat(boothRepository.existsByEvent_IdAndCode(other.getId(), "A01")).isFalse();
        assertThat(boothRepository.existsByEvent_IdAndCodeAndIdNot(event.getId(), "A01", booth.getId())).isFalse();
        assertThat(boothRepository.existsByEvent_IdAndCodeAndIdNot(event.getId(), "A01", UUID.randomUUID()))
                .isTrue();

        assertThat(boothRepository.existsByZone_Id(zone.getId())).isTrue();
        assertThat(boothRepository.existsByZone_Id(empty.getId())).isFalse();
    }

    @Test
    void zoneNameDifferingOnlyByToneMarkIsAnotherName() {
        Event event = saveEvent();
        saveZone(event, "เสือ");

        assertThat(zoneRepository.existsByEvent_IdAndName(event.getId(), "เสื้อ")).isFalse();
        saveZone(event, "เสื้อ");
        assertThat(zoneRepository.findByEvent_IdOrderByName(event.getId())).hasSize(2);
    }

    @Test
    void boothStatusAndPublishTimeAreStored() {
        Event event = saveEvent();
        EventBooth booth = saveBooth(event, saveZone(event, "Food"), "A01");
        booth.setStatus(EventBooth.Status.DISABLED);
        event.setLayoutPublishedAt(LocalDateTime.of(2027, 1, 2, 3, 4, 5));
        entityManager.flush();
        entityManager.clear();

        assertThat(boothRepository.findById(booth.getId()).orElseThrow().getStatus())
                .isEqualTo(EventBooth.Status.DISABLED);
        assertThat(eventRepository.findById(event.getId()).orElseThrow().getLayoutPublishedAt())
                .isEqualTo(LocalDateTime.of(2027, 1, 2, 3, 4, 5));
    }

    private Event saveEvent() {
        Event event = new Event();
        event.setCode("T-" + UUID.randomUUID().toString().substring(0, 12));
        return eventRepository.saveAndFlush(event);
    }

    private EventZone saveZone(Event event, String name) {
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName(name);
        zone.setPrice(BigDecimal.TEN);
        return zoneRepository.saveAndFlush(zone);
    }

    private EventBooth saveBooth(Event event, EventZone zone, String code) {
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(zone);
        booth.setCode(code);
        booth.setWidthM(BigDecimal.ONE);
        booth.setDepthM(BigDecimal.ONE);
        return boothRepository.saveAndFlush(booth);
    }
}
