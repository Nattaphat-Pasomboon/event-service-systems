package com.event.backend.modules.refund.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.refund.dto.RefundPage;
import com.event.backend.modules.refund.dto.RefundView;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.refund.repository.RefundRepository;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.UUID;

/** ผู้จัดงานดูรายการคืนเงิน และบันทึกว่าคืนแล้วพร้อมสลิป เงินโอนกันนอกระบบ */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    /** คีย์ของสลิปคืนเงิน เก็บเข้ารหัสเพราะมีข้อมูลบัญชีธนาคาร */
    private static final String SLIP_KEY_ROOT = "refund-slip/booking/";
    private static final int MAX_SLIP_MEGABYTE = 5;
    private static final int MAX_NOTE_LENGTH = 500;
    private static final int MAX_PAGE_SIZE = 100;

    private final RefundRepository refundRepository;
    private final UserAccountRepository userAccountRepository;
    private final EncryptedFileStore fileStore;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public RefundPage list(UUID organizerId, Refund.Status status, UUID eventId, int page, int size) {
        Pageable pageable = pageable(page, size);
        return page(refundRepository.findByOrganizer(organizerId, status, eventId, pageable), page, size, true);
    }

    /** รายการเงินคืนของผู้ค้าคนนี้ ใช้หา id สำหรับเปิดสลิปคืนเงิน */
    @Transactional(readOnly = true)
    public RefundPage listForVendor(UUID vendorId, Refund.Status status, int page, int size) {
        Pageable pageable = pageable(page, size);
        // note เป็นบันทึกของผู้จัดงาน ไม่ส่งให้ผู้ค้า
        return page(refundRepository.findByVendor(vendorId, status, pageable), page, size, false);
    }

    private static Pageable pageable(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_PAGE_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        return PageRequest.of(page, size);
    }

    private static RefundPage page(Page<Refund> found, int page, int size, boolean withNote) {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        return new RefundPage(found.getContent().stream().map(item -> view(item, now, withNote)).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    /** บันทึกว่าคืนเงินแล้ว บันทึกได้ครั้งเดียว */
    @Transactional
    public RefundView complete(UUID organizerId, UUID refundId, MultipartFile file, String note) {
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (cleanNote != null && cleanNote.length() > MAX_NOTE_LENGTH) {
            throw new BusinessException("หมายเหตุต้องไม่เกิน " + MAX_NOTE_LENGTH + " ตัวอักษร");
        }
        byte[] content = UploadPolicy.read(file, MAX_SLIP_MEGABYTE);
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));

        // ของผู้จัดงานคนอื่นตอบเหมือนไม่มี
        Refund refund = refundRepository.findByIdForUpdate(refundId)
                .filter(found -> found.getBooking() != null && found.getBooking().getEvent().getOrganizer() != null
                        && organizerId.equals(found.getBooking().getEvent().getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบรายการคืนเงิน"));
        if (refund.getStatus() == Refund.Status.REFUNDED) {
            throw new BusinessException(HttpStatus.CONFLICT, "รายการนี้บันทึกว่าคืนเงินแล้ว");
        }
        Booking booking = refund.getBooking();
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);

        String key = "%s%s/%s.%s".formatted(SLIP_KEY_ROOT, booking.getId(), UUID.randomUUID(), type.extension());
        fileStore.put(key, content);
        try {
            refund.setStatus(Refund.Status.REFUNDED);
            refund.setSlipKey(key);
            refund.setNote(cleanNote);
            refund.setRefundedAt(now);
            refund.setRefundedBy(userAccountRepository.getReferenceById(organizerId));
            refundRepository.saveAndFlush(refund);
            eventPublisher.publishEvent(RefundNotice.of(RefundNotice.Type.REFUNDED, booking, refund.getAmount(),
                    null, refund.getDueAt(), ""));
        } catch (RuntimeException failure) {
            removeQuietly(key);
            throw failure;
        }
        return view(refund, now, true);
    }

    private void removeQuietly(String key) {
        try {
            fileStore.delete(key);
        } catch (BusinessException failure) {
            log.warn("Could not remove unattached refund slip {}", key);
        }
    }

    private static RefundView view(Refund refund, LocalDateTime now, boolean withNote) {
        Booking booking = refund.getBooking();
        return new RefundView(refund.getId(), booking.getId(), booking.getEvent().getId(), booking.getEvent().getName(),
                booking.getVendor().getDisplayName(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(), refund.getAmount(),
                refund.getUnverifiedAmount(), refund.getStatus(), refund.getDueAt(),
                refund.getStatus() == Refund.Status.PENDING && now.isAfter(refund.getDueAt()), refund.getRefundedAt(),
                withNote ? refund.getNote() : null, refund.getSlipKey() != null);
    }
}
