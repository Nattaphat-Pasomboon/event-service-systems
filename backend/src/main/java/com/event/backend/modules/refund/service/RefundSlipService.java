package com.event.backend.modules.refund.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.config.StorageProperties;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.admin.entity.TransactionCaseNote;
import com.event.backend.modules.admin.repository.TransactionCaseRepository;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.refund.dto.RefundSlipResponse;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.errors.MinioException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefundSlipService {

    private static final long MAX_BYTE = 5L * 1024 * 1024;

    /** ตรวจชนิดจากเนื้อไฟล์ เพราะชื่อไฟล์และ Content-Type ที่ client ส่งมาปลอมได้ */
    private enum SlipType {
        JPG("image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
        PNG("image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
        PDF("application/pdf", new byte[]{'%', 'P', 'D', 'F', '-'});

        private final String contentType;
        private final byte[] signature;

        SlipType(String contentType, byte[] signature) {
            this.contentType = contentType;
            this.signature = signature;
        }

        private boolean matches(byte[] content) {
            return content.length >= signature.length
                    && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
        }
    }

    private final TransactionCaseRepository transactionCaseRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final MinioClient minioClient;
    private final StorageProperties storageProperties;

    /** อัปโหลดซ้ำได้จนกว่าจะปิดข้อพิพาท เคสชี้ไปที่ไฟล์ล่าสุด */
    @Transactional
    public RefundSlipResponse upload(UUID userId, UUID caseId, MultipartFile file) {
        byte[] content = read(file);
        SlipType type = Arrays.stream(SlipType.values())
                .filter(candidate -> candidate.matches(content))
                .findFirst()
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));
        // เคสของคนอื่นตอบเหมือนไม่มี จะได้ไม่บอกว่า id นี้มีอยู่
        TransactionCase found = transactionCaseRepository.findByIdForUpdate(caseId)
                .filter(candidate -> candidate.getOrganizer().getId().equals(userId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบข้อพิพาท"));
        if (found.getStatus() == TransactionCase.Status.RESOLVED) {
            throw new BusinessException(HttpStatus.CONFLICT, "ข้อพิพาทนี้ปิดแล้ว");
        }
        UserAccount organizer = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));

        String key = "refund-slip/%s/%s.%s".formatted(found.getId(), UUID.randomUUID(),
                type.name().toLowerCase(Locale.ROOT));
        store(key, content, type.contentType);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        found.setEvidenceKey(key);

        TransactionCaseNote note = new TransactionCaseNote();
        note.setTransactionCase(found);
        note.setAuthor(organizer);
        note.setDetail("แนบสลิปคืนเงิน");
        note.setCreatedAt(now);
        found.getNoteList().add(note);
        // เก็บ key ไว้ เพราะเคสชี้แค่ไฟล์ล่าสุด จะได้ย้อนได้ว่าตอนไหนใช้ไฟล์ไหน
        auditLogService.recordDisputeAction(organizer, found.getId(), found.getCode(),
                AuditLogService.DisputeAction.DISPUTE_SLIP_UPLOAD, key);
        return new RefundSlipResponse(found.getId(), found.getCode(), now);
    }

    private static byte[] read(MultipartFile file) {
        if (file.isEmpty()) {
            throw new BusinessException("ต้องแนบไฟล์สลิป");
        }
        if (file.getSize() > MAX_BYTE) {
            throw new BusinessException("ไฟล์ต้องมีขนาดไม่เกิน 5 MB");
        }
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw new BusinessException("อ่านไฟล์ที่ส่งมาไม่ได้");
        }
    }

    private void store(String key, byte[] content, String contentType) {
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(storageProperties.bucketName())
                    .object(key)
                    .stream(new ByteArrayInputStream(content), (long) content.length, -1L)
                    .contentType(contentType)
                    .build());
        } catch (MinioException | IllegalStateException failure) {
            // ต่อไม่ได้หรือหมดเวลา SDK โยน IllegalStateException ไม่ใช่ MinioException
            log.error("Could not store refund slip {}", key, failure);
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "บันทึกไฟล์ไม่สำเร็จ");
        }
    }
}
