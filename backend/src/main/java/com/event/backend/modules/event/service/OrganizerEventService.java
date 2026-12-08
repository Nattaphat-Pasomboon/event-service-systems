package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.event.dto.OrganizerEventPage;
import com.event.backend.modules.event.dto.OrganizerEventSummary;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrganizerEventService {

    private static final int MAX_SIZE = 100;

    private final EventRepository eventRepository;
    private final EventReviewRepository eventReviewRepository;

    @Transactional(readOnly = true)
    public OrganizerEventPage list(UUID organizerId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        Page<Event> found = eventRepository.findPageByOrganizerId(organizerId, PageRequest.of(page, size));
        List<UUID> draftId = found.getContent().stream()
                .filter(event -> event.getStatus() == Event.Status.DRAFT)
                .map(Event::getId)
                .toList();
        // เรียงเก่าไปใหม่ ตัวหลังทับตัวหน้า จึงเหลือการส่งตรวจครั้งล่าสุดของแต่ละ Event
        Map<UUID, EventReview> latest = eventReviewRepository.findByEvent_IdInOrderBySubmittedAtAscIdAsc(draftId)
                .stream()
                .collect(Collectors.toMap(review -> review.getEvent().getId(), Function.identity(),
                        (older, newer) -> newer));
        return new OrganizerEventPage(
                found.getContent().stream().map(event -> summarize(event, latest.get(event.getId()))).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static OrganizerEventSummary summarize(Event event, EventReview latest) {
        OrganizerEventSummary.Returned returned = latest == null || latest.getResult() != EventReview.Result.RETURNED
                ? null
                : new OrganizerEventSummary.Returned(latest.getFixSection(), latest.getReason(),
                        latest.getReviewedAt());
        return new OrganizerEventSummary(event.getId(), event.getCode(), event.getName(), event.getBookingMode(),
                event.getStartDate(), event.getEndDate(), event.getStatus(), returned);
    }
}
