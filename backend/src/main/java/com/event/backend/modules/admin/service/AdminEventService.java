package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.EventApprovalPage;
import com.event.backend.modules.admin.dto.EventApprovalSummary;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.event.entity.Event;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AdminEventService {

    private static final int MAX_SIZE = 100;
    // code เป็นตัวตัดสินเมื่อกำหนดเท่ากัน ลำดับข้ามหน้าจะได้ไม่สลับ
    private static final Sort NEAREST_DUE_FIRST = Sort.by("reviewDueAt", "event.code");

    private final EventReviewRepository eventReviewRepository;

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

    private static EventApprovalSummary summarize(EventReview review, LocalDateTime now) {
        Event event = review.getEvent();
        return new EventApprovalSummary(event.getId(), event.getCode(), event.getName(),
                event.getOrganizer() == null ? null : event.getOrganizer().getDisplayName(),
                event.getBookingMode(), event.getStatus(), review.getSubmittedAt(), review.getReviewDueAt(),
                AdminOrganizerRequestService.remainingBusinessDay(now.toLocalDate(),
                        review.getReviewDueAt().toLocalDate()),
                now.isAfter(review.getReviewDueAt()));
    }
}
