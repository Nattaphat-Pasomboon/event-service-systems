package com.event.backend.modules.booth.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booth.dto.OrganizerZone;
import com.event.backend.modules.booth.dto.ZoneCreate;
import com.event.backend.modules.booth.dto.ZoneUpdate;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import com.event.backend.modules.event.service.EventAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventZoneService {

    private final EventRepository eventRepository;
    private final EventZoneRepository eventZoneRepository;
    private final EventBoothRepository eventBoothRepository;

    @Transactional(readOnly = true)
    public List<OrganizerZone> list(UUID organizerId, UUID eventId) {
        EventAccess.requireOwned(eventRepository.findWithOrganizerById(eventId), organizerId);
        Map<UUID, List<EventBooth>> byZone = boothByZone(eventId);
        return eventZoneRepository.findByEvent_IdOrderByName(eventId).stream()
                .map(zone -> view(zone, byZone.getOrDefault(zone.getId(), List.of())))
                .toList();
    }

    // ทุกการเขียนล็อกแถว Event เดียวกับการส่งตรวจ ผังจึงไม่เปลี่ยนระหว่างที่สถานะกำลังเปลี่ยน และเช็กซ้ำได้โดยไม่ชนกัน
    @Transactional
    public OrganizerZone create(UUID organizerId, UUID eventId, ZoneCreate form) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        if (event.getStatus() != Event.Status.DRAFT) {
            // ของที่เพิ่มหลังอนุมัติไม่ผ่านการตรวจ และจะแก้หรือลบไม่ได้อีก
            throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว เพิ่มโซนไม่ได้");
        }
        String name = form.name().trim();
        requireFreeName(eventZoneRepository.existsByEvent_IdAndName(eventId, name));
        EventZone zone = new EventZone();
        zone.setEvent(event);
        zone.setName(name);
        zone.setPrice(form.price());
        return view(eventZoneRepository.save(zone), List.of());
    }

    @Transactional
    public OrganizerZone update(UUID organizerId, UUID eventId, UUID zoneId, ZoneUpdate form) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        EventZone zone = requireZone(eventId, zoneId);
        if (form.price() != null && form.price().compareTo(zone.getPrice()) != 0) {
            // ยังไม่ได้ตรวจจากข้อมูลการจอง จึงถือว่า Event ที่เปิดจองแล้วอาจมีคนจอง
            if (event.getStatus() != Event.Status.DRAFT) {
                throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว แก้ค่าเช่าของโซนไม่ได้");
            }
            zone.setPrice(form.price());
        }
        if (form.name() != null) {
            String name = form.name().trim();
            requireFreeName(eventZoneRepository.existsByEvent_IdAndNameAndIdNot(eventId, name, zoneId));
            zone.setName(name);
        }
        return view(eventZoneRepository.save(zone), boothByZone(eventId).getOrDefault(zoneId, List.of()));
    }

    @Transactional
    public void delete(UUID organizerId, UUID eventId, UUID zoneId) {
        EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        EventZone zone = requireZone(eventId, zoneId);
        if (eventBoothRepository.existsByZone_Id(zoneId)) {
            throw new BusinessException(HttpStatus.CONFLICT, "โซนยังมีบูธ ย้ายหรือลบบูธก่อน");
        }
        eventZoneRepository.delete(zone);
    }

    private EventZone requireZone(UUID eventId, UUID zoneId) {
        return eventZoneRepository.findByIdAndEvent_Id(zoneId, eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบโซน"));
    }

    private static void requireFreeName(boolean taken) {
        if (taken) {
            throw new BusinessException(HttpStatus.CONFLICT, "มีโซนชื่อนี้แล้ว");
        }
    }

    private Map<UUID, List<EventBooth>> boothByZone(UUID eventId) {
        return eventBoothRepository.findByEvent_IdOrderByCode(eventId).stream()
                .filter(booth -> booth.getZone() != null)
                .collect(Collectors.groupingBy(booth -> booth.getZone().getId()));
    }

    private static OrganizerZone view(EventZone zone, List<EventBooth> inZone) {
        int quota = (int) inZone.stream()
                .filter(booth -> booth.getStatus() == EventBooth.Status.AVAILABLE)
                .count();
        return new OrganizerZone(zone.getId(), zone.getName(), zone.getPrice(), inZone.size(), quota);
    }
}
