package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.admin.dto.EventApprovalPage;
import com.event.backend.modules.admin.dto.EventApprovalSummary;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import com.event.backend.modules.event.service.EventImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminEventService {

    private static final int MAX_SIZE = 100;
    // code เป็นตัวตัดสินเมื่อกำหนดเท่ากัน ลำดับข้ามหน้าจะได้ไม่สลับ
    private static final Sort NEAREST_DUE_FIRST = Sort.by("reviewDueAt", "event.code");

    private final EventReviewRepository eventReviewRepository;
    private final EventRepository eventRepository;
    private final EventZoneRepository eventZoneRepository;
    private final EventBoothRepository eventBoothRepository;
    private final EventCancellationRuleRepository eventCancellationRuleRepository;
    private final EventImageService eventImageService;

    @Transactional(readOnly = true)
    public EventApprovalPage list(String status, int page, int size) {
        if (!"pending".equalsIgnoreCase(status)) {
            throw new BusinessException("status ต้องเป็น pending");
        }
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Page<EventReview> found = eventReviewRepository.findByResultIsNullAndEvent_Status(
                Event.Status.PENDING_APPROVAL, PageRequest.of(page, size, NEAREST_DUE_FIRST));
        return new EventApprovalPage(
                found.getContent().stream().map(review -> summarize(review, now)).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public EventDetail detail(UUID id) {
        Event event = eventRepository.findWithOrganizerById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));
        List<EventZone> zones = eventZoneRepository.findByEvent_IdOrderByName(id);
        List<EventBooth> booths = eventBoothRepository.findByEvent_IdOrderByCode(id);
        List<EventDetail.CancellationRule> rules = eventCancellationRuleRepository
                .findByEvent_IdOrderByDaysBeforeDesc(id).stream()
                .map(rule -> new EventDetail.CancellationRule(rule.getDaysBefore(), rule.getRefundPercent()))
                .toList();

        Map<UUID, Long> boothPerZone = booths.stream().filter(booth -> booth.getZone() != null)
                .collect(Collectors.groupingBy(booth -> booth.getZone().getId(), Collectors.counting()));
        List<EventDetail.Zone> zoneList = zones.stream()
                .map(zone -> new EventDetail.Zone(zone.getId(), zone.getName(), zone.getPrice(),
                        boothPerZone.getOrDefault(zone.getId(), 0L).intValue()))
                .toList();
        List<EventDetail.Booth> boothList = booths.stream()
                .map(booth -> new EventDetail.Booth(booth.getCode(),
                        booth.getZone() == null ? null : booth.getZone().getName(),
                        booth.getWidthM(), booth.getDepthM(),
                        booth.getZone() == null ? null : booth.getZone().getPrice(),
                        booth.getPosX(), booth.getPosY(), booth.getStatus()))
                .toList();

        // แสดง SLA เฉพาะการส่งตรวจที่ยังรอผล
        EventDetail.Review review = eventReviewRepository.findFirstByEvent_IdOrderBySubmittedAtDescIdDesc(id)
                .filter(latest -> latest.getResult() == null)
                .map(latest -> toReview(latest, LocalDateTime.now(BackendApplication.TIME_ZONE)))
                .orElse(null);

        Set<UUID> bookableZone = booths.stream()
                .filter(booth -> booth.getZone() != null && booth.getStatus() == EventBooth.Status.AVAILABLE)
                .map(booth -> booth.getZone().getId())
                .collect(Collectors.toSet());
        List<EventDetail.CheckItem> checklist = buildChecklist(event, zoneList, boothList, bookableZone, rules,
                LocalDate.now(BackendApplication.TIME_ZONE));
        int passed = (int) checklist.stream().filter(EventDetail.CheckItem::passed).count();
        return new EventDetail(event.getId(), event.getCode(), event.getName(),
                event.getOrganizer() == null ? null : event.getOrganizer().getDisplayName(),
                event.getBookingMode(), event.getStatus(), event.getDescription(), event.getLocation(),
                event.getStartDate(), event.getEndDate(), eventImageService.url(event.getImageKey()), event.getCategory(), boothList.size(), zoneList,
                boothList, rules, review, checklist, passed, checklist.size());
    }

    private static EventDetail.Review toReview(EventReview review, LocalDateTime now) {
        return new EventDetail.Review(review.getSubmittedAt(), review.getReviewDueAt(),
                BusinessDay.between(now.toLocalDate(),
                        review.getReviewDueAt().toLocalDate()),
                now.isAfter(review.getReviewDueAt()));
    }

    /** รายการตรวจที่ระบบตรวจให้จากข้อมูลที่ผู้จัดงานกรอก แอดมินยังต้องดูเนื้อหาจริงก่อนตัดสิน */
    private static List<EventDetail.CheckItem> buildChecklist(Event event, List<EventDetail.Zone> zones,
                                                              List<EventDetail.Booth> booths,
                                                              Set<UUID> bookableZone,
                                                              List<EventDetail.CancellationRule> rules,
                                                              LocalDate today) {
        // วันเริ่มงานต้องไม่ผ่านไปแล้ว และวันจบต้องไม่ก่อนวันเริ่ม
        boolean datesValid = event.getStartDate() != null && event.getEndDate() != null
                && !event.getStartDate().isBefore(today) && !event.getEndDate().isBefore(event.getStartDate());
        // ทุกโซนต้องมีราคา และมีบูธที่เปิดใช้งานอย่างน้อยหนึ่งใบ ไม่เช่นนั้นจองไม่ได้
        boolean pricesValid = !zones.isEmpty() && zones.stream()
                .allMatch(zone -> zone.price().compareTo(BigDecimal.ZERO) > 0 && bookableZone.contains(zone.id()));
        boolean rulesValid = !rules.isEmpty() && rules.stream()
                .allMatch(rule -> rule.daysBefore() >= 0 && rule.refundPercent() >= 0 && rule.refundPercent() <= 100);
        // โหมด A ผู้ค้าเลือกบูธจากผังเอง บูธทุกใบจึงต้องอยู่ในโซนที่มีราคา
        boolean boothsInZone = !bookableZone.isEmpty() && booths.stream().allMatch(booth -> booth.zoneName() != null);
        return List.of(
                new EventDetail.CheckItem("bookingMode", "เลือกโหมดการจอง", event.getBookingMode() != null),
                new EventDetail.CheckItem("eventDate", "วันจัดงานครบและถูกต้อง", datesValid),
                new EventDetail.CheckItem("location", "ระบุสถานที่จัดงาน",
                        event.getLocation() != null && !event.getLocation().isBlank()),
                new EventDetail.CheckItem("booth", "มีบูธที่เปิดใช้งานและทุกบูธอยู่ในโซน", boothsInZone),
                new EventDetail.CheckItem("zonePrice", "ทุกโซนกำหนดราคาและมีบูธที่เปิดใช้งาน", pricesValid),
                new EventDetail.CheckItem("cancellation", "กำหนดเงื่อนไขการยกเลิกและคืนเงิน (คืนเงิน 0-100%)", rulesValid));
    }

    private static EventApprovalSummary summarize(EventReview review, LocalDateTime now) {
        Event event = review.getEvent();
        return new EventApprovalSummary(event.getId(), event.getCode(), event.getName(),
                event.getOrganizer() == null ? null : event.getOrganizer().getDisplayName(),
                event.getBookingMode(), event.getStatus(), review.getSubmittedAt(), review.getReviewDueAt(),
                BusinessDay.between(now.toLocalDate(),
                        review.getReviewDueAt().toLocalDate()),
                now.isAfter(review.getReviewDueAt()));
    }
}
