package com.event.backend.modules.admin.dto;

import com.event.backend.modules.admin.entity.OrganizerRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** remainingBusinessDay และ overdue ความหมายเดียวกับ OrganizerRequestSummary */
public record OrganizerRequestDetail(UUID id, String code, OrganizerRequest.Status status,
                                     LocalDateTime submittedAt, LocalDateTime reviewDueAt,
                                     Integer remainingBusinessDay, boolean overdue,
                                     String contactName, String contactEmail, String contactPhone,
                                     String businessName, String businessType, String businessAddress,
                                     String businessDetail, List<OrganizerDocumentSummary> documentList,
                                     OrganizerChecklist checklist, int checkedCount, int checkedTotal) {
}
