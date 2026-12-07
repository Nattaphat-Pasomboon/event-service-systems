package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.EventReview;
import com.event.backend.modules.admin.dto.EventDetail;
import com.event.backend.modules.admin.repository.EventReviewRepository;
import com.event.backend.modules.admin.service.AdminEventService;
import com.event.backend.modules.event.dto.EventSubmissionResponse;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.stream.Collectors;

/** ผู้จัดงานส่ง Event (Draft) ตรวจ หรือแก้ตามที่ถูกส่งกลับแล้วส่งตรวจใหม่ */
@Service
@RequiredArgsConstructor
public class EventSubmissionService {

    static final int REVIEW_BUSINESS_DAYS = 3;

    private final EventRepository eventRepository;
    private final EventReviewRepository eventReviewRepository;
    private final AdminEventService adminEventService;

    @Transactional
    public EventSubmissionResponse submit(UUID organizerId, UUID id) {
        // ล็อกแถวไว้ กันกดส่งซ้ำพร้อมกันแล้วเกิดแถวรอตรวจสองแถว
        Event event = eventRepository.findByIdForUpdate(id)
                .filter(found -> found.getOrganizer() != null && organizerId.equals(found.getOrganizer().getId()))
                // ตอบ 404 เหมือนกันทั้งไม่พบและไม่ใช่เจ้าของ ไม่ให้เดาได้ว่ามี Event ของคนอื่น
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));
        if (event.getStatus() != Event.Status.DRAFT) {
            throw new BusinessException(HttpStatus.CONFLICT, "ส่งตรวจได้เฉพาะ Event ที่เป็น Draft");
        }
        requireComplete(event.getId());
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        EventReview review = new EventReview();
        review.setEvent(event);
        review.setSubmittedAt(now);
        review.setReviewDueAt(addBusinessDays(now, REVIEW_BUSINESS_DAYS));
        eventReviewRepository.save(review);
        event.setStatus(Event.Status.PENDING_APPROVAL);
        eventRepository.save(event);
        return new EventSubmissionResponse(event.getId(), event.getCode(), event.getStatus(),
                review.getSubmittedAt(), review.getReviewDueAt());
    }

    /** ใช้รายการตรวจชุดเดียวกับที่ Admin ใช้ตอนอนุมัติ ไม่ให้ส่ง Event ที่ข้อมูลยังไม่ครบเข้าคิวตรวจ */
    private void requireComplete(UUID id) {
        String failed = adminEventService.detail(id).checklist().stream()
                .filter(item -> !item.passed())
                .map(EventDetail.CheckItem::label)
                .collect(Collectors.joining(", "));
        if (!failed.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "ส่งตรวจไม่ได้ ข้อมูลยังไม่ครบ: " + failed);
        }
    }

    // นับเฉพาะจันทร์-ศุกร์ ยังไม่มีปฏิทินวันหยุดนักขัตฤกษ์ (REQ-46)
    static LocalDateTime addBusinessDays(LocalDateTime from, int days) {
        LocalDateTime due = from;
        int remaining = days;
        while (remaining > 0) {
            due = due.plusDays(1);
            if (due.getDayOfWeek() != DayOfWeek.SATURDAY && due.getDayOfWeek() != DayOfWeek.SUNDAY) {
                remaining--;
            }
        }
        return due;
    }
}
