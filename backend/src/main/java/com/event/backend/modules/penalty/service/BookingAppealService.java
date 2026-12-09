package com.event.backend.modules.penalty.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.penalty.dto.BookingAppealDecision;
import com.event.backend.modules.penalty.dto.BookingAppealForm;
import com.event.backend.modules.penalty.dto.BookingAppealPage;
import com.event.backend.modules.penalty.dto.BookingAppealView;
import com.event.backend.modules.penalty.dto.BookingRight;
import com.event.backend.modules.penalty.entity.BookingAppeal;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.BookingAppealRepository;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * อุทธรณ์ขอสิทธิ์จองคืนหลัง No-show ครั้งที่ 2 ล็อกบัญชีผู้ค้าก่อนแล้วจึงล็อกคำขอ ทั้งตอนยื่นและตอนตัดสิน
 * เพื่อให้สองทางนี้ไม่ติดกันเป็นวงจร Admin อนุมัติครั้งเดียวคืนสิทธิ์ทั้งหมด การจองที่ค้างอยู่ไม่ถูกแตะ
 */
@Service
@RequiredArgsConstructor
public class BookingAppealService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Sort OLDEST_FIRST = Sort.by("createdAt", "id");

    private final BookingAppealRepository appealRepository;
    private final VendorPenaltyRepository penaltyRepository;
    private final UserAccountRepository userAccountRepository;
    private final BookingEligibility eligibility;
    private final ApplicationEventPublisher eventPublisher;

    /** สิทธิ์จองปัจจุบันของผู้ค้า พร้อมคำขออุทธรณ์ล่าสุด */
    @Transactional(readOnly = true)
    public BookingRight myRight(UUID vendorId) {
        BookingRight right = eligibility.check(vendorId, LocalDateTime.now(BackendApplication.TIME_ZONE));
        BookingAppealView latest = appealRepository.findFirstByVendor_IdOrderByCreatedAtDesc(vendorId)
                .map(BookingAppealService::view).orElse(null);
        return new BookingRight(right.canBook(), right.status(), right.noShowCount(), right.bannedUntil(),
                right.message(), latest);
    }

    @Transactional
    public BookingAppealView submit(UUID vendorId, BookingAppealForm form) {
        UserAccount vendor = userAccountRepository.findByIdForUpdate(vendorId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        VendorPenalty row = penaltyRepository.findByIdForUpdate(vendorId).orElse(null);
        if (row == null || row.getStatus() == VendorPenalty.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "ตอนนี้คุณไม่ต้องอุทธรณ์ขอสิทธิ์จอง");
        }
        if (row.getStatus() == VendorPenalty.Status.BANNED) {
            throw new BusinessException(HttpStatus.CONFLICT, "คุณถูกห้ามจอง 6 เดือน ยื่นอุทธรณ์ไม่ได้");
        }
        if (appealRepository.existsByVendor_IdAndStatus(vendorId, BookingAppeal.Status.PENDING)) {
            throw new BusinessException(HttpStatus.CONFLICT, "มีคำขออุทธรณ์ที่รอพิจารณาอยู่แล้ว");
        }
        BookingAppeal appeal = new BookingAppeal();
        appeal.setVendor(vendor);
        appeal.setMessage(form.message().strip());
        appeal.setCreatedAt(LocalDateTime.now(BackendApplication.TIME_ZONE));
        try {
            appealRepository.saveAndFlush(appeal);
        } catch (DataIntegrityViolationException raced) {
            throw new BusinessException(HttpStatus.CONFLICT, "มีคำขออุทธรณ์ที่รอพิจารณาอยู่แล้ว");
        }
        return view(appeal);
    }

    @Transactional(readOnly = true)
    public BookingAppealPage list(BookingAppeal.Status status, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_PAGE_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        Page<BookingAppeal> found = appealRepository.findByStatus(status == null ? BookingAppeal.Status.PENDING : status,
                PageRequest.of(page, size, OLDEST_FIRST));
        return new BookingAppealPage(found.getContent().stream().map(BookingAppealService::view).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public BookingAppealView decide(UUID adminId, UUID appealId, BookingAppealDecision form) {
        String reason = form.reason() == null ? "" : form.reason().strip();
        if (reason.isEmpty()) {
            throw new BusinessException("ต้องระบุเหตุผล");
        }
        UUID vendorId = appealRepository.findWithVendorById(appealId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำขออุทธรณ์"))
                .getVendor().getId();
        UserAccount vendor = userAccountRepository.findByIdForUpdate(vendorId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        BookingAppeal appeal = appealRepository.findByIdForUpdate(appealId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบคำขออุทธรณ์"));
        if (appeal.getStatus() != BookingAppeal.Status.PENDING) {
            throw new BusinessException(HttpStatus.CONFLICT, "คำขออุทธรณ์นี้พิจารณาแล้ว");
        }
        boolean accept = form.decision() == BookingAppealDecision.Decision.ACCEPT;
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        if (accept) {
            VendorPenalty row = penaltyRepository.findByIdForUpdate(vendorId).orElse(null);
            if (row == null || row.getStatus() == VendorPenalty.Status.BANNED) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "สถานะสิทธิ์จองของผู้ค้าเปลี่ยนไปแล้ว ไม่ต้องอนุมัติอุทธรณ์นี้");
            }
            // ACTIVE คือผู้จัดงานแก้ No-show จนสิทธิ์เปิดอยู่แล้ว ปิดอุทธรณ์ได้โดยไม่ต้องแก้สิทธิ์
            if (row.getStatus() == VendorPenalty.Status.APPEAL_REQUIRED) {
                row.setAppealCleared(true);
                row.setStatus(VendorPenalty.Status.ACTIVE);
                row.setUpdatedAt(now);
                penaltyRepository.save(row);
            }
        }
        appeal.setStatus(accept ? BookingAppeal.Status.ACCEPTED : BookingAppeal.Status.REJECTED);
        appeal.setDecisionNote(reason);
        appeal.setDecidedBy(userAccountRepository.getReferenceById(adminId));
        appeal.setDecidedAt(now);
        appealRepository.save(appeal);
        eventPublisher.publishEvent(PenaltyNotice.of(
                accept ? PenaltyNotice.Type.APPEAL_ACCEPTED : PenaltyNotice.Type.APPEAL_REJECTED, vendor,
                PenaltyService.APPEAL_AT, null, reason));
        return view(appeal);
    }

    private static BookingAppealView view(BookingAppeal appeal) {
        return new BookingAppealView(appeal.getId(), appeal.getVendor().getId(), appeal.getVendor().getDisplayName(),
                appeal.getMessage(), appeal.getStatus(), appeal.getDecisionNote(), appeal.getDecidedAt(),
                appeal.getCreatedAt());
    }
}
