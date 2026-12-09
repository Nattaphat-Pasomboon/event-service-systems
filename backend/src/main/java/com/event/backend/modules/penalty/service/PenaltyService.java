package com.event.backend.modules.penalty.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * นับ No-show สะสมของผู้ค้าจากทุกผู้จัดงาน แล้วคำนวณสิทธิ์จองใหม่ทุกครั้งที่จำนวนเปลี่ยน
 *  - 1 ครั้ง: เตือน  - 2 ครั้ง: จองไม่ได้จนกว่าจะอุทธรณ์และ Admin อนุมัติ  - 3 ครั้ง: ห้ามจอง 6 เดือน แล้วเปิดสิทธิ์และเริ่มนับใหม่
 * ผู้เรียกต้องอยู่ใน transaction และเรียกหลังล็อกแถวการจองที่เปลี่ยน (ลำดับล็อก: การจอง แล้วบัญชีผู้ค้า)
 */
@Service
@RequiredArgsConstructor
public class PenaltyService {

    public static final int APPEAL_AT = 2;
    public static final int BAN_AT = 3;
    public static final int BAN_MONTH = 6;
    private static final LocalDateTime EPOCH = LocalDateTime.of(1970, 1, 1, 0, 0);

    private final VendorPenaltyRepository penaltyRepository;
    private final BookingRepository bookingRepository;
    private final UserAccountRepository userAccountRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** ล็อกบัญชีผู้ค้า นับ No-show ใหม่ แล้วปรับสถานะสิทธิ์จองและแจ้งผู้ค้าเมื่อจำนวนเพิ่ม */
    @Transactional(propagation = Propagation.MANDATORY)
    public VendorPenalty recompute(UUID vendorId, LocalDateTime now) {
        UserAccount vendor = userAccountRepository.findByIdForUpdate(vendorId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบผู้ค้า"));
        VendorPenalty row = penaltyRepository.findByIdForUpdate(vendorId).orElseGet(() -> new VendorPenalty(vendorId, now));

        if (row.getStatus() == VendorPenalty.Status.BANNED && !now.isBefore(row.getBannedUntil())) {
            // ครบกำหนดห้ามจอง เปิดสิทธิ์และเริ่มนับใหม่จากวันที่ครบ
            row.setCountedSince(row.getBannedUntil());
            row.setStatus(VendorPenalty.Status.ACTIVE);
            row.setBannedUntil(null);
            row.setAppealCleared(false);
            row.setNoShowCount(0);
            eventPublisher.publishEvent(PenaltyNotice.of(PenaltyNotice.Type.BAN_LIFTED, vendor, 0, null, null));
        }

        int prior = row.getNoShowCount();
        LocalDateTime since = row.getCountedSince() == null ? EPOCH : row.getCountedSince();
        int count = bookingRepository.countNoShow(vendorId, Booking.Attendance.NO_SHOW, since);
        row.setNoShowCount(count);
        if (count >= BAN_AT) {
            row.setStatus(VendorPenalty.Status.BANNED);
            if (row.getBannedUntil() == null) {
                row.setBannedUntil(now.plusMonths(BAN_MONTH));
            }
        } else {
            row.setBannedUntil(null);
            if (count == APPEAL_AT) {
                row.setStatus(row.isAppealCleared() ? VendorPenalty.Status.ACTIVE
                        : VendorPenalty.Status.APPEAL_REQUIRED);
            } else {
                row.setStatus(VendorPenalty.Status.ACTIVE);
                row.setAppealCleared(false);
            }
        }
        row.setUpdatedAt(now);
        penaltyRepository.save(row);

        if (count > prior) {
            publishWarning(vendor, row, count);
        }
        return row;
    }

    private void publishWarning(UserAccount vendor, VendorPenalty row, int count) {
        if (count >= BAN_AT) {
            eventPublisher.publishEvent(PenaltyNotice.of(PenaltyNotice.Type.BANNED, vendor, count,
                    row.getBannedUntil(), null));
        } else if (count == APPEAL_AT && row.getStatus() == VendorPenalty.Status.APPEAL_REQUIRED) {
            eventPublisher.publishEvent(PenaltyNotice.of(PenaltyNotice.Type.APPEAL_REQUIRED, vendor, count, null,
                    null));
        } else if (count == 1) {
            eventPublisher.publishEvent(PenaltyNotice.of(PenaltyNotice.Type.WARNING, vendor, count, null, null));
        }
    }
}
