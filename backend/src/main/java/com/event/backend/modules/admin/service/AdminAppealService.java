package com.event.backend.modules.admin.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.dto.AppealDetail;
import com.event.backend.modules.admin.dto.AppealPage;
import com.event.backend.modules.admin.dto.AppealSummary;
import com.event.backend.modules.admin.dto.UserSummary;
import com.event.backend.modules.admin.entity.AccountSuspension;
import com.event.backend.modules.admin.entity.Appeal;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.user.entity.UserAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminAppealService {

    private static final int MAX_SIZE = 100;
    // ยื่นก่อนพิจารณาก่อน code เป็นตัวตัดสินเมื่อเวลาเท่ากัน ลำดับข้ามหน้าจะได้ไม่สลับ
    private static final Sort OLDEST_FIRST = Sort.by("createdAt", "code");

    private final AppealRepository appealRepository;

    @Transactional(readOnly = true)
    public AppealPage list(String status, int page, int size) {
        Appeal.Status wanted = Arrays.stream(Appeal.Status.values())
                .filter(value -> value.name().equalsIgnoreCase(status))
                .findFirst()
                .orElseThrow(() -> new BusinessException("status ต้องเป็น pending, accepted หรือ rejected"));
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        Page<Appeal> found = appealRepository.findByStatus(wanted, PageRequest.of(page, size, OLDEST_FIRST));
        return new AppealPage(found.getContent().stream().map(AdminAppealService::summarize).toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AppealDetail detail(UUID id) {
        Appeal appeal = appealRepository.findById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำอุทธรณ์"));
        AccountSuspension suspension = appeal.getSuspension();
        return new AppealDetail(appeal.getId(), appeal.getCode(), appeal.getStatus(), appeal.getMessage(),
                appeal.getFileKey() != null || !appeal.getAttachmentList().isEmpty(), appeal.getCreatedAt(), appeal.getDecisionNote(),
                appeal.getDecidedBy() == null ? null : appeal.getDecidedBy().getDisplayName(),
                appeal.getDecidedAt(), UserSummary.from(suspension.getUser()),
                new AppealDetail.Suspension(suspension.getType(), suspension.getReason(),
                        suspension.getSuspendedBy().getDisplayName(), suspension.getSuspendedAt(),
                        suspension.getLiftedAt()),
                appeal.getAttachmentList().stream()
                        .map(file -> new AppealDetail.Attachment(file.getId(), file.getUploadedAt()))
                        .toList());
    }

    private static AppealSummary summarize(Appeal appeal) {
        UserAccount user = appeal.getSuspension().getUser();
        return new AppealSummary(appeal.getId(), appeal.getCode(), user.getId(), user.getDisplayName(),
                user.getEmail(), user.getRole(), appeal.getSuspension().getType(),
                appeal.getSuspension().getLiftedAt(), appeal.getStatus(), appeal.getCreatedAt());
    }
}
