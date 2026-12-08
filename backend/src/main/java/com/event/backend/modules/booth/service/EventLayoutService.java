package com.event.backend.modules.booth.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.service.AdminEventService;
import com.event.backend.modules.booth.dto.LayoutPublication;
import com.event.backend.modules.booth.dto.LayoutSave;
import com.event.backend.modules.booth.dto.OrganizerBooth;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.service.EventAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventLayoutService {

    /** ข้อใน checklist ของ Admin ที่เกี่ยวกับผัง */
    private static final Set<String> LAYOUT_CHECK = Set.of("booth", "zonePrice");

    private final EventRepository eventRepository;
    private final EventBoothRepository eventBoothRepository;
    private final AdminEventService adminEventService;

    @Transactional
    public List<OrganizerBooth> save(UUID organizerId, UUID eventId, LayoutSave form) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        List<EventBooth> boothList = eventBoothRepository.findByEvent_IdOrderByCode(eventId);
        Map<UUID, EventBooth> byId = boothList.stream()
                .collect(Collectors.toMap(EventBooth::getId, Function.identity()));
        Set<UUID> placed = new HashSet<>();
        for (LayoutSave.Position position : form.boothList()) {
            BoothPosition.requirePair(position.posX(), position.posY());
            EventBooth booth = byId.get(position.boothId());
            if (booth == null) {
                throw new BusinessException("ไม่พบบูธใน Event นี้");
            }
            if (!placed.add(position.boothId())) {
                throw new BusinessException("ส่งบูธเดียวกันมาซ้ำ");
            }
            if (event.getStatus() != Event.Status.DRAFT
                    && BoothPosition.moves(booth, position.posX(), position.posY())) {
                throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว ย้ายตำแหน่งบูธไม่ได้");
            }
            booth.setPosX(position.posX());
            booth.setPosY(position.posY());
        }
        eventBoothRepository.saveAll(boothList);
        return boothList.stream().map(EventBoothService::view).toList();
    }

    @Transactional
    public LayoutPublication publish(UUID organizerId, UUID eventId) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        String failed = adminEventService.detail(eventId).checklist().stream()
                .filter(item -> LAYOUT_CHECK.contains(item.key()) && !item.passed())
                .map(EventDetail.CheckItem::label)
                .collect(Collectors.joining(", "));
        if (!failed.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "เผยแพร่ผังไม่ได้ ผังยังไม่ครบ: " + failed);
        }
        event.setLayoutPublishedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        eventRepository.save(event);
        return new LayoutPublication(eventId, event.getLayoutPublishedAt());
    }
}
