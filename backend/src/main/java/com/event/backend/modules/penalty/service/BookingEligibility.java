package com.event.backend.modules.penalty.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.penalty.dto.BookingRight;
import com.event.backend.modules.penalty.entity.VendorPenalty;
import com.event.backend.modules.penalty.repository.VendorPenaltyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** ตัวตรวจกลางว่าผู้ค้าจองได้ไหม API ส่งคำขอจองต้องเรียก requireCanBook ก่อนสร้างการจองทุกครั้ง */
@Service
@RequiredArgsConstructor
public class BookingEligibility {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final VendorPenaltyRepository penaltyRepository;

    @Transactional(readOnly = true)
    public void requireCanBook(UUID vendorId, LocalDateTime now) {
        BookingRight right = check(vendorId, now);
        if (!right.canBook()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, right.message());
        }
    }

    /** สิทธิ์ ณ เวลา now ห้ามจองที่ครบกำหนดแล้วถือว่าจองได้ แม้ job ยังไม่ได้รีเซ็ตแถว appeal ใส่ทีหลัง */
    @Transactional(readOnly = true)
    public BookingRight check(UUID vendorId, LocalDateTime now) {
        VendorPenalty row = penaltyRepository.findById(vendorId).orElse(null);
        if (row == null) {
            return new BookingRight(true, VendorPenalty.Status.ACTIVE, 0, null, null, null);
        }
        if (row.getStatus() == VendorPenalty.Status.BANNED) {
            if (now.isBefore(row.getBannedUntil())) {
                return new BookingRight(false, row.getStatus(), row.getNoShowCount(), row.getBannedUntil(),
                        "คุณถูกห้ามจองจนถึงวันที่ " + row.getBannedUntil().format(DATE), null);
            }
            return new BookingRight(true, VendorPenalty.Status.ACTIVE, 0, null, null, null);
        }
        if (row.getStatus() == VendorPenalty.Status.APPEAL_REQUIRED) {
            return new BookingRight(false, row.getStatus(), row.getNoShowCount(), null,
                    "คุณไม่เข้าร่วมงานครบ 2 ครั้ง ต้องอุทธรณ์ขอสิทธิ์จองคืนและรอผู้ดูแลระบบอนุมัติก่อน", null);
        }
        return new BookingRight(true, row.getStatus(), row.getNoShowCount(), null, null, null);
    }
}
