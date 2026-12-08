package com.event.backend.modules.organizer.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** ไฟล์ที่ไม่มีคำขอใช้คือสำเนาเอกสารส่วนบุคคลที่ไม่มีเหตุให้เก็บต่อ */
@Component
@RequiredArgsConstructor
public class UnattachedFileCleanupJob {

    private final EncryptedFileStore encryptedFileStore;
    private final OrganizerRequestRepository organizerRequestRepository;

    @Scheduled(cron = "${app.file-cleanup.cron}")
    public void removeExpired() {
        Instant expiry = Instant.now().minus(FileUploadService.UNATTACHED_LIFETIME);
        List<String> expiredKeyList = encryptedFileStore.list(OrganizerFileKey.ROOT).stream()
                .filter(file -> OrganizerFileKey.isGenerated(file.key()) && file.uploadedAt().isBefore(expiry))
                .map(EncryptedFileStore.StoredFile::key)
                .toList();
        if (expiredKeyList.isEmpty()) {
            return;
        }
        Set<String> attached = new HashSet<>(organizerRequestRepository.findDocumentKey());
        expiredKeyList.stream().filter(key -> !attached.contains(key)).forEach(this::remove);
    }

    private void remove(String key) {
        try {
            encryptedFileStore.delete(key);
        } catch (BusinessException failure) {
            // store บันทึก log แล้ว ไฟล์ที่ลบไม่ได้ต้องไม่ขวางไฟล์ถัดไป รอบหน้าจะลองใหม่
        }
    }
}
