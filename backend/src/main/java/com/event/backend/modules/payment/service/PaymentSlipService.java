package com.event.backend.modules.payment.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.payment.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** เปิดไฟล์สลิป เฉพาะผู้จัดงานเจ้าของงานและผู้ค้าที่ส่งสลิป คนอื่นได้ 404 เหมือนไม่มีสลิป */
@Service
@RequiredArgsConstructor
public class PaymentSlipService {

    public record Slip(byte[] content, String contentType, String extension) {
    }

    private final PaymentRepository paymentRepository;
    private final EncryptedFileStore fileStore;

    public Slip open(UUID userId, UUID paymentId) {
        PaymentRepository.SlipAccess access = paymentRepository.findSlipAccess(paymentId)
                .filter(found -> userId.equals(found.organizerId()) || userId.equals(found.vendorId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบสลิป"));
        byte[] content = fileStore.get(access.slipKey());
        // ชนิดดูจากเนื้อไฟล์ ไม่ใช้ชื่อไฟล์ เพราะตอนรับไฟล์ก็ตรวจจากเนื้อไฟล์
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException(HttpStatus.BAD_GATEWAY, "เปิดไฟล์ไม่สำเร็จ"));
        return new Slip(content, type.contentType(), type.extension());
    }
}
