package com.event.backend.modules.refund.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.refund.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** เปิดสลิปคืนเงินได้เฉพาะผู้จัดงานเจ้าของงานและผู้ค้าที่ได้รับเงินคืน */
@Service
@RequiredArgsConstructor
public class RefundViewSlipService {

    private final RefundRepository refundRepository;
    private final EncryptedFileStore fileStore;

    public record Slip(byte[] content, String contentType, String extension) {
    }

    public Slip open(UUID userId, UUID refundId) {
        RefundRepository.SlipAccess access = refundRepository.findSlipAccess(refundId)
                .filter(found -> found.slipKey() != null)
                .filter(found -> userId.equals(found.organizerId()) || userId.equals(found.vendorId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบสลิปคืนเงิน"));
        byte[] content = fileStore.get(access.slipKey());
        // ชนิดดูจากเนื้อไฟล์ ไม่ใช้ชื่อไฟล์ เพราะตอนรับไฟล์ก็ตรวจจากเนื้อไฟล์
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ"));
        return new Slip(content, type.contentType(), type.extension());
    }
}
