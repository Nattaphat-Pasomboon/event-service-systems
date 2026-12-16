package com.event.backend.modules.refund.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.mail.MailAlert;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.entity.TransactionCaseNote;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.entity.RefundHistory;
import com.event.backend.modules.refund.repository.RefundHistoryRepository;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * คำร้องเรียนของผู้ค้า รวมเป็นเคสเดียวต่อผู้จัดงานให้ Admin
 * ล็อกแถวเคสก่อนเปลี่ยนเสมอ ลำดับเดียวกับ Admin (เคสแล้วจึงบัญชี) ส่วนแถวผู้จัดงานล็อกเฉพาะตอนจะเปิดเคสใหม่
 * ใช้ READ_COMMITTED จะได้เห็นเคสที่คนก่อนหน้าเพิ่ง commit
 */
@Service
@RequiredArgsConstructor
public class RefundCaseService {

    private static final int MAX_DETAIL = 1000;

    private final RefundRepository refundRepository;
    private final RefundHistoryRepository historyRepository;
    private final TransactionCaseRepository caseRepository;
    private final UserAccountRepository userAccountRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * ร้องเรียนได้เมื่อเลยกำหนดแล้ว หรือผู้จัดงานบันทึกว่าคืนแล้วแต่ผู้ค้าไม่ได้รับ
     * คนที่ร้องเรียนตอนยังไม่คืนร้องได้อีกครั้งหลังมีการบันทึกคืน กันสลิปปลอมปิดเรื่องถาวร
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void complain(UUID vendorId, UUID refundId, String detail) {
        String text = detail == null ? "" : detail.strip();
        if (text.isEmpty() || text.length() > MAX_DETAIL) {
            throw new BusinessException("ต้องใส่รายละเอียดไม่เกิน " + MAX_DETAIL + " ตัวอักษร");
        }
        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .filter(found -> found.getBooking() != null
                        && vendorId.equals(found.getBooking().getVendor().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบรายการคืนเงิน"));
        if (refund.getComplainedAt() != null && !canDisputeRecord(refund)) {
            throw new BusinessException(HttpStatus.CONFLICT, "ร้องเรียนรายการนี้ไปแล้ว");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        if (refund.getStatus() == Refund.Status.PENDING && !now.isAfter(refund.getDueAt())) {
            throw new BusinessException(HttpStatus.CONFLICT, "ร้องเรียนได้เมื่อเลยกำหนดคืนเงินแล้ว");
        }
        UserAccount organizer = refund.getBooking().getEvent().getOrganizer();
        UserAccount vendor = refund.getBooking().getVendor();

        TransactionCase found = openCase(organizer.getId());
        if (found == null) {
            // สองรายการแรกของผู้จัดงานพร้อมกันต้องได้เคสเดียว ล็อกแล้วค้นซ้ำ
            userAccountRepository.findByIdForUpdate(organizer.getId());
            found = openCase(organizer.getId());
        }
        boolean opened = found == null;
        if (opened) {
            TransactionCase created = new TransactionCase();
            created.setCode("RF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));
            created.setType(TransactionCase.Type.REFUND_OVERDUE);
            created.setOrganizer(organizer);
            created.setAmount(refund.getAmount());
            created.setRefundDueAt(refund.getDueAt());
            created.setCreatedAt(now);
            found = caseRepository.save(created);
        }
        refund.setComplaint(text);
        refund.setComplainedAt(now);
        refund.setDisputeCase(found);
        refundRepository.saveAndFlush(refund);

        TransactionCaseNote note = new TransactionCaseNote();
        note.setTransactionCase(found);
        note.setAuthor(vendor);
        note.setDetail("รายการคืนเงิน %s ยอด %s บาท: %s".formatted(refund.getId(),
                refund.getAmount().toPlainString(), text));
        note.setCreatedAt(now);
        found.getNoteList().add(note);
        recompute(found);
        historyRepository.save(RefundHistory.of(refund, RefundHistory.Action.COMPLAINED, vendor, text, now));

        eventPublisher.publishEvent(new MailAlert(organizer.getEmail(), organizer.getDisplayName(),
                "ผู้ค้าร้องเรียนเรื่องคืนเงิน",
                "ผู้ค้า %s ร้องเรียนรายการคืนเงิน %s บาท ของงาน %s".formatted(vendor.getDisplayName(),
                        refund.getAmount().toPlainString(), refund.getBooking().getEvent().getName())));
        // ข้อโต้แย้งหลังบันทึกคืนแล้วอาจยังไม่เลยกำหนด จึงไม่ขึ้นในรายการค้างของ Admin ต้องส่งอีเมลทุกครั้ง
        if (opened || refund.getStatus() == Refund.Status.REFUNDED) {
            for (UserAccount admin : userAccountRepository.findByRole(UserAccount.Role.ADMIN)) {
                eventPublisher.publishEvent(new MailAlert(admin.getEmail(), admin.getDisplayName(),
                        "มีคำร้องเรียนการคืนเงินใหม่", "เคส %s ผู้จัดงาน %s ถูกร้องเรียนเรื่องคืนเงิน"
                        .formatted(found.getCode(), organizer.getDisplayName())));
            }
        }
    }

    private TransactionCase openCase(UUID organizerId) {
        return caseRepository.findOpenGroupCase(organizerId, TransactionCase.Type.REFUND_OVERDUE,
                TransactionCase.Status.RESOLVED).stream().findFirst().orElse(null);
    }

    /** บันทึกคืนหลังคำร้องเรียนครั้งก่อน ผู้ค้ายังไม่ได้โต้แย้งการบันทึกนั้น */
    private static boolean canDisputeRecord(Refund refund) {
        return refund.getStatus() == Refund.Status.REFUNDED
                && refund.getComplainedAt().isBefore(refund.getRefundedAt());
    }

    /** ล็อกเคสก่อนเขียนรายการคืนเงิน ให้ลำดับการล็อกตรงกับ Admin */
    void lock(TransactionCase found) {
        caseRepository.findByIdForUpdate(found.getId());
    }

    /** เรียกหลังบันทึกคืนเงินรายการที่อยู่ในเคส ปิดเคสเองเมื่อไม่เหลือรายการค้างหรือโต้แย้ง */
    void afterRefund(TransactionCase found, LocalDateTime now) {
        TransactionCase locked = caseRepository.findByIdForUpdate(found.getId()).orElse(found);
        if (locked.getStatus() != TransactionCase.Status.RESOLVED && !recompute(locked)) {
            locked.setStatus(TransactionCase.Status.RESOLVED);
            locked.setResolutionNote("ผู้จัดงานบันทึกคืนเงินครบแล้ว");
            locked.setClosedAt(now);
        }
    }

    /** ปรับยอดและกำหนดของเคสตามรายการที่ยังค้าง คืน false เมื่อไม่เหลือแล้ว */
    private boolean recompute(TransactionCase found) {
        List<Refund> outstanding = refundRepository.findByDisputeCase_Id(found.getId()).stream()
                .filter(RefundCaseService::isOutstanding)
                .toList();
        if (outstanding.isEmpty()) {
            return false;
        }
        found.setAmount(outstanding.stream().map(Refund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        found.setRefundDueAt(outstanding.stream().map(Refund::getDueAt).min(LocalDateTime::compareTo).orElseThrow());
        return true;
    }

    /** ยังไม่คืน หรือผู้ค้าร้องเรียนหลังผู้จัดงานบันทึกว่าคืนแล้ว (ให้ Admin ตัดสิน) */
    private static boolean isOutstanding(Refund refund) {
        return refund.getStatus() == Refund.Status.PENDING
                || (refund.getComplainedAt() != null && !refund.getComplainedAt().isBefore(refund.getRefundedAt()));
    }
}
