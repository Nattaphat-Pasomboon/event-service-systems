package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.organizer.dto.FileUploadResponse;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FileUploadService {

    private static final long MAX_BYTE = 10L * 1024 * 1024;
    /** คำขอหนึ่งใบใช้ไม่เกิน 7 ไฟล์ เผื่อไว้ให้เปลี่ยนไฟล์ได้อีกหนึ่งรอบ */
    static final int MAX_UNATTACHED = 15;
    /** ไฟล์ที่ไม่ได้แนบคำขอถูกลบเมื่ออายุเกินนี้ */
    static final Duration UNATTACHED_LIFETIME = Duration.ofHours(24);
    /** สั้นกว่าอายุจริงหนึ่งชั่วโมง ไฟล์ที่การยื่นคำขอรับไว้แล้วจึงไม่ถูกลบระหว่างที่ยังบันทึกไม่เสร็จ */
    static final Duration ATTACHABLE_AGE = UNATTACHED_LIFETIME.minusHours(1);

    private final UserAccountRepository userAccountRepository;
    private final EncryptedFileStore encryptedFileStore;
    private final OrganizerRequestRepository organizerRequestRepository;

    public FileUploadResponse upload(UUID userId, MultipartFile file) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        OrganizerApplicant.require(account);
        byte[] content = read(file);
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));
        if (countWaiting(userId) >= MAX_UNATTACHED) {
            throw full();
        }
        String key = OrganizerFileKey.create(userId, type);
        encryptedFileStore.put(key, content);
        // request ที่มาพร้อมกันนับได้ค่าเดิมก่อนมีใครเขียน จึงนับซ้ำหลังเขียนแล้วถอนไฟล์ของตัวเองถ้าเกิน
        if (countWaiting(userId) > MAX_UNATTACHED) {
            encryptedFileStore.delete(key);
            throw full();
        }
        return new FileUploadResponse(key);
    }

    /** ไฟล์ที่ยังไม่แนบคำขอและยังไม่หมดอายุ ไฟล์หมดอายุเป็นหน้าที่ของ UnattachedFileCleanupJob */
    private long countWaiting(UUID userId) {
        Set<String> attached = new HashSet<>(organizerRequestRepository.findDocumentKeyByUserId(userId));
        Instant expiry = Instant.now().minus(UNATTACHED_LIFETIME);
        return encryptedFileStore.list(OrganizerFileKey.prefix(userId)).stream()
                .filter(file -> !attached.contains(file.key()) && !file.uploadedAt().isBefore(expiry))
                .count();
    }

    private static BusinessException full() {
        return new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "อัปโหลดไฟล์ครบจำนวนแล้ว กรุณาลองใหม่ภายหลัง");
    }

    private static byte[] read(MultipartFile file) {
        if (file.isEmpty()) {
            throw new BusinessException("ต้องแนบไฟล์");
        }
        if (file.getSize() > MAX_BYTE) {
            throw new BusinessException("ไฟล์ต้องมีขนาดไม่เกิน 10 MB");
        }
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw new BusinessException("อ่านไฟล์ที่ส่งมาไม่ได้");
        }
    }
}
