package com.event.backend.modules.organizer.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.ImageStore;
import com.event.backend.common.storage.MinioObjectStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.admin.repository.AppealRepository;
import com.event.backend.modules.admin.repository.OrganizerRequestRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/** ไฟล์ที่ไม่มีคำขอหรือ Event ใช้ ไม่มีเหตุให้เก็บต่อ โดยเฉพาะสำเนาเอกสารส่วนบุคคล */
@Component
@RequiredArgsConstructor
public class UnattachedFileCleanupJob {

    private final EncryptedFileStore encryptedFileStore;
    private final OrganizerRequestRepository organizerRequestRepository;
    private final ImageStore imageStore;
    private final EventRepository eventRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final AppealRepository appealRepository;
    private final Clock clock;

    @Scheduled(cron = "${app.file-cleanup.cron}")
    public void removeExpired() {
        sweep(encryptedFileStore, FileKeySpace.ORGANIZER_DOCUMENT, organizerRequestRepository::findDocumentKey);
        sweep(encryptedFileStore, FileKeySpace.APPEAL, appealRepository::findAttachmentKey);
        sweep(imageStore, FileKeySpace.EVENT_IMAGE, eventRepository::findImageKey);
        sweep(imageStore, FileKeySpace.SHOP_IMAGE, vendorProfileRepository::findImageKey);
    }

    private void sweep(MinioObjectStore store, FileKeySpace space, Supplier<List<String>> attachedKey) {
        Instant expiry = Instant.now(clock).minus(UploadPolicy.UNATTACHED_LIFETIME);
        List<String> expiredKeyList = store.list(space.root()).stream()
                .filter(file -> space.isGenerated(file.key()) && file.uploadedAt().isBefore(expiry))
                .map(MinioObjectStore.StoredFile::key)
                .toList();
        if (expiredKeyList.isEmpty()) {
            return;
        }
        Set<String> attached = new HashSet<>(attachedKey.get());
        expiredKeyList.stream().filter(key -> !attached.contains(key)).forEach(key -> remove(store, key));
    }

    private void remove(MinioObjectStore store, String key) {
        try {
            store.delete(key);
        } catch (BusinessException failure) {
            // store บันทึก log แล้ว ไฟล์ที่ลบไม่ได้ต้องไม่ขวางไฟล์ถัดไป รอบหน้าจะลองใหม่
        }
    }
}
