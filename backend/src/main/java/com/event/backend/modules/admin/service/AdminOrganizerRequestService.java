package com.event.backend.modules.admin.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.OrganizerChecklist;
import com.event.backend.modules.admin.dto.OrganizerDocumentSummary;
import com.event.backend.modules.admin.dto.OrganizerRequestDetail;
import com.event.backend.modules.admin.dto.OrganizerRequestPage;
import com.event.backend.modules.admin.dto.OrganizerRequestSummary;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class AdminOrganizerRequestService {

    private static final int MAX_SIZE = 100;
    private static final int CHECKLIST_TOTAL = 4;
    // code เป็นตัวตัดสินเมื่อกำหนดเท่ากัน ลำดับข้ามหน้าจะได้ไม่สลับ
    private static final Sort NEAREST_DUE_FIRST = Sort.by("reviewDueAt", "code");

    private final OrganizerRequestRepository organizerRequestRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;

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

    @Transactional(readOnly = true)
    public OrganizerRequestDetail detail(UUID id) {
        return toDetail(findRequest(id), LocalDateTime.now(BackendApplication.TIME_ZONE));
    }

    @Transactional
    public OrganizerRequestDetail updateChecklist(UUID adminId, UUID id, OrganizerChecklist checklist) {
        OrganizerRequest request = findRequest(id);
        if (request.getStatus() != OrganizerRequest.Status.PENDING) {
            throw new BusinessException(HttpStatus.CONFLICT, "คำขอพิจารณาแล้ว แก้ผลการตรวจไม่ได้");
        }
        UserAccount admin = userAccountRepository.findById(adminId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        request.setDataComplete(checklist.dataComplete());
        request.setDocumentValid(checklist.documentValid());
        request.setNameMatched(checklist.nameMatched());
        request.setHistoryTrusted(checklist.historyTrusted());
        organizerRequestRepository.save(request);
        auditLogService.recordOrganizerAction(admin, request.getId(), request.getCode(),
                AuditLogService.OrganizerAction.ORGANIZER_CHECKLIST_UPDATE,
                "dataComplete=%s documentValid=%s nameMatched=%s historyTrusted=%s".formatted(
                        checklist.dataComplete(), checklist.documentValid(),
                        checklist.nameMatched(), checklist.historyTrusted()));
        return toDetail(request, LocalDateTime.now(BackendApplication.TIME_ZONE));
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

    private OrganizerRequest findRequest(UUID id) {
        return organizerRequestRepository.findById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำขอ"));
    }

    private static OrganizerRequest.Status parseStatus(String status) {
        return Arrays.stream(OrganizerRequest.Status.values())
                .filter(value -> value.name().equalsIgnoreCase(status))
                .findFirst()
                .orElseThrow(() -> new BusinessException("status ต้องเป็น pending, approved หรือ rejected"));
    }

    private static OrganizerRequestSummary summarize(OrganizerRequest request, LocalDateTime now) {
        Sla sla = slaOf(request, now);
        return new OrganizerRequestSummary(request.getId(), request.getCode(), request.getBusinessName(),
                request.getSubmittedAt(), request.getReviewDueAt(), sla.remainingBusinessDay(), sla.overdue(),
                request.getStatus());
    }

    private static OrganizerRequestDetail toDetail(OrganizerRequest request, LocalDateTime now) {
        Sla sla = slaOf(request, now);
        OrganizerChecklist checklist = new OrganizerChecklist(request.isDataComplete(), request.isDocumentValid(),
                request.isNameMatched(), request.isHistoryTrusted());
        int checkedCount = (int) Stream.of(checklist.dataComplete(), checklist.documentValid(),
                checklist.nameMatched(), checklist.historyTrusted()).filter(Boolean::booleanValue).count();
        return new OrganizerRequestDetail(request.getId(), request.getCode(), request.getStatus(),
                request.getSubmittedAt(), request.getReviewDueAt(), sla.remainingBusinessDay(), sla.overdue(),
                request.getContactName(), request.getContactEmail(), request.getContactPhone(),
                request.getBusinessName(), request.getBusinessType(), request.getBusinessAddress(),
                request.getBusinessDetail(),
                request.getDocumentList().stream()
                        .sorted(Comparator.comparing(OrganizerDocument::getType)
                                .thenComparing(OrganizerDocument::getUploadedAt))
                        .map(document -> new OrganizerDocumentSummary(document.getId(), document.getType(),
                                document.getUploadedAt()))
                        .toList(),
                checklist, checkedCount, CHECKLIST_TOTAL);
    }

    private static Sla slaOf(OrganizerRequest request, LocalDateTime now) {
        boolean pending = request.getStatus() == OrganizerRequest.Status.PENDING;
        Integer remaining = pending
                ? remainingBusinessDay(now.toLocalDate(), request.getReviewDueAt().toLocalDate())
                : null;
        return new Sla(remaining, pending && now.isAfter(request.getReviewDueAt()));
    }

    private record Sla(Integer remainingBusinessDay, boolean overdue) {
    }
}
