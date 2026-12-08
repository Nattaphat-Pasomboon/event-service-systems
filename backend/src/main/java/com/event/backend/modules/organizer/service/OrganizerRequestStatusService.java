package com.event.backend.modules.organizer.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.admin.entity.OrganizerDocument;
import com.event.backend.modules.admin.entity.OrganizerRequest;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.MyOrganizerRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrganizerRequestStatusService {

    private final OrganizerRequestRepository organizerRequestRepository;

    @Transactional(readOnly = true)
    public MyOrganizerRequest latestOf(UUID userId) {
        OrganizerRequest request = organizerRequestRepository
                .findFirstByUser_IdOrderBySubmittedAtDescCodeDesc(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ยังไม่มีคำขอเป็นผู้จัดงาน"));
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        boolean pending = request.getStatus() == OrganizerRequest.Status.PENDING;
        boolean rejected = request.getStatus() == OrganizerRequest.Status.REJECTED;
        Integer remaining = pending
                ? BusinessDay.between(now.toLocalDate(), request.getReviewDueAt().toLocalDate())
                : null;
        return new MyOrganizerRequest(request.getId(), request.getCode(), request.getStatus(),
                pending ? MyOrganizerRequest.Step.REVIEW : MyOrganizerRequest.Step.RESULT,
                request.getSubmittedAt(), request.getReviewDueAt(), remaining,
                pending && now.isAfter(request.getReviewDueAt()), request.getReviewedAt(),
                rejected ? request.getRejectTopic() : null, rejected ? request.getRejectDetail() : null,
                request.getContactName(), request.getContactEmail(), request.getContactPhone(),
                request.getBusinessName(), request.getBusinessType(), request.getBusinessAddress(),
                request.getBusinessDetail(),
                request.getDocumentList().stream()
                        .sorted(Comparator.comparing(OrganizerDocument::getType)
                                .thenComparing(OrganizerDocument::getUploadedAt))
                        .map(document -> new MyOrganizerRequest.Document(document.getType(), document.getFileKey(),
                                document.getUploadedAt()))
                        .toList());
    }
}
