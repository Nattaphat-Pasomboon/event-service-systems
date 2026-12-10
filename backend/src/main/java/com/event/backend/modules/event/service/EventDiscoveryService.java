package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.event.dto.CancellationPolicyRule;
import com.event.backend.modules.event.dto.EventListing;
import com.event.backend.modules.event.dto.EventListingDetail;
import com.event.backend.modules.event.dto.EventListingPage;
import com.event.backend.modules.event.dto.ZoneAvailability;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** ค้นหาและดู Event ที่เปิดรับจอง ไม่ต้องเข้าสู่ระบบ จึงคืนเฉพาะข้อมูลที่คนทั่วไปเห็นได้ */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventDiscoveryService {

    private static final int MAX_SIZE = 100;

    private final EventRepository eventRepository;
    private final EventBoothRepository eventBoothRepository;
    private final EventZoneRepository eventZoneRepository;
    private final EventCancellationRuleRepository eventCancellationRuleRepository;
    private final EventImageService eventImageService;

    private record Count(long total, long available) {
        static final Count NONE = new Count(0, 0);
    }

    public EventListingPage search(String keyword, LocalDate date, String category, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        Page<Event> found = eventRepository.findBookable(trimToNull(keyword), date, trimToNull(category),
                today(), PageRequest.of(page, size));
        return new EventListingPage(listing(found.getContent()), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    public EventListingDetail detail(UUID id) {
        // งานที่ยังไม่เปิดรับจองต้องตอบเหมือนไม่มีอยู่ ไม่ให้คนนอกรู้ว่ามี Draft
        Event event = eventRepository.findById(id)
                .filter(EventAccess::bookable)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event ที่เปิดรับจอง"));
        Map<UUID, Count> count = countByZone(List.of(id));
        List<ZoneAvailability> zoneList = eventZoneRepository.findByEvent_IdOrderByName(id).stream()
                .map(zone -> view(zone, count.getOrDefault(zone.getId(), Count.NONE)))
                .toList();
        return new EventListingDetail(listing(List.of(event)).getFirst(), event.getDescription(), zoneList);
    }

    private List<EventListing> listing(List<Event> eventList) {
        if (eventList.isEmpty()) {
            return List.of();
        }
        List<UUID> eventId = eventList.stream().map(Event::getId).toList();
        Map<UUID, Count> countByZone = countByZone(eventId);
        Map<UUID, List<UUID>> zoneIdByEvent = eventZoneRepository.findByEvent_IdIn(eventId).stream()
                .collect(Collectors.groupingBy(zone -> zone.getEvent().getId(),
                        Collectors.mapping(EventZone::getId, Collectors.toList())));
        Map<UUID, List<CancellationPolicyRule>> policy = eventCancellationRuleRepository
                .findByEvent_IdInOrderByDaysBeforeDesc(eventId).stream()
                .collect(Collectors.groupingBy(rule -> rule.getEvent().getId(),
                        Collectors.mapping(rule -> new CancellationPolicyRule(
                                rule.getDaysBefore(), rule.getRefundPercent()), Collectors.toList())));
        return eventList.stream().map(event -> {
            List<Count> zoneCount = zoneIdByEvent.getOrDefault(event.getId(), List.of()).stream()
                    .map(zoneId -> countByZone.getOrDefault(zoneId, Count.NONE))
                    .toList();
            return new EventListing(event.getId(), event.getCode(), event.getName(), event.getCategory(),
                    event.getLocation(), event.getStartDate(), event.getEndDate(), event.getOpenTime(),
                    eventImageService.url(event.getImageKey()), event.getBookingMode(),
                    zoneCount.stream().mapToLong(Count::total).sum(),
                    zoneCount.stream().mapToLong(Count::available).sum(),
                    policy.getOrDefault(event.getId(), List.of()));
        }).toList();
    }

    /** จำนวนที่ยังจองได้ในโซน ใช้สูตรเดียวกับที่แสดงให้ผู้ค้าเห็น */
    public long availableInZone(UUID eventId, UUID zoneId) {
        return countByZone(List.of(eventId)).getOrDefault(zoneId, Count.NONE).available();
    }

    /** ว่าง = บูธที่ไม่มีใครถือ หักด้วยการจองโหมด B ที่รอจัดสรรในโซนเดียวกัน */
    private Map<UUID, Count> countByZone(List<UUID> eventId) {
        // ต้องนับการจองที่รอจัดสรรก่อนบูธที่ไม่มีใครถือ การจัดสรรไม่ได้ล็อก Event จึงแทรกระหว่างสองคำสั่งได้
        // ลำดับนี้ทำให้รายการนั้นถูกหักสองครั้ง (นับว่างน้อยไปชั่วขณะ) ลำดับกลับกันจะไม่ถูกหักเลยและรับจองเกิน
        Map<UUID, Long> unallocated = total(
                eventBoothRepository.countUnallocatedByZone(eventId, Booking.OPEN_STATUS));
        Map<UUID, Long> unheld = total(eventBoothRepository.countUnheldByZone(
                eventId, Booking.OPEN_STATUS, LocalDateTime.now(BackendApplication.TIME_ZONE)));
        return eventBoothRepository.countUsableByZone(eventId).stream()
                .collect(Collectors.toMap(EventBoothRepository.ZoneCount::getZoneId, usable -> new Count(
                        usable.getTotal(),
                        Math.max(0, unheld.getOrDefault(usable.getZoneId(), 0L)
                                - unallocated.getOrDefault(usable.getZoneId(), 0L)))));
    }

    private static Map<UUID, Long> total(List<EventBoothRepository.ZoneCount> countList) {
        return countList.stream().collect(Collectors.toMap(EventBoothRepository.ZoneCount::getZoneId,
                EventBoothRepository.ZoneCount::getTotal));
    }

    private static ZoneAvailability view(EventZone zone, Count count) {
        return new ZoneAvailability(zone.getId(), zone.getName(), zone.getPrice(),
                count.total(), count.available());
    }

    private static LocalDate today() {
        return LocalDate.now(BackendApplication.TIME_ZONE);
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
