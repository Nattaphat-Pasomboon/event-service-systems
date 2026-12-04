package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.dto.OrganizerRequestSummary;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;

@Service
@RequiredArgsConstructor
public class AdminOrganizerRequestService {

    private static final int MAX_SIZE = 100;
    // code เป็นตัวตัดสินเมื่อกำหนดเท่ากัน ลำดับข้ามหน้าจะได้ไม่สลับ
    private static final Sort NEAREST_DUE_FIRST = Sort.by("reviewDueAt", "code");

    private final OrganizerRequestRepository organizerRequestRepository;

    @Transactional(readOnly = true)
    public OrganizerRequestPage list(String status, int page, int size) {
        OrganizerRequest.Status wanted = parseStatus(status);
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        Page<OrganizerRequest> found = organizerRequestRepository
                .findByStatus(wanted, PageRequest.of(page, size, NEAREST_DUE_FIRST));
        return new OrganizerRequestPage(
                found.getContent().stream().map(request -> summarize(request, now)).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    // นับเฉพาะจันทร์-ศุกร์ ยังไม่มีปฏิทินวันหยุดนักขัตฤกษ์ (REQ-46)
    static int remainingBusinessDay(LocalDate today, LocalDate due) {
        if (due.isBefore(today)) {
            return -remainingBusinessDay(due, today);
        }
        return (int) today.plusDays(1).datesUntil(due.plusDays(1))
                .filter(date -> date.getDayOfWeek() != DayOfWeek.SATURDAY
                        && date.getDayOfWeek() != DayOfWeek.SUNDAY)
                .count();
    }

    private static OrganizerRequest.Status parseStatus(String status) {
        return Arrays.stream(OrganizerRequest.Status.values())
                .filter(value -> value.name().equalsIgnoreCase(status))
                .findFirst()
                .orElseThrow(() -> new BusinessException("status ต้องเป็น pending, approved หรือ rejected"));
    }

    private static OrganizerRequestSummary summarize(OrganizerRequest request, LocalDateTime now) {
        boolean pending = request.getStatus() == OrganizerRequest.Status.PENDING;
        Integer remaining = pending
                ? remainingBusinessDay(now.toLocalDate(), request.getReviewDueAt().toLocalDate())
                : null;
        return new OrganizerRequestSummary(request.getId(), request.getCode(), request.getBusinessName(),
                request.getSubmittedAt(), request.getReviewDueAt(), remaining,
                pending && now.isAfter(request.getReviewDueAt()), request.getStatus());
    }
}
