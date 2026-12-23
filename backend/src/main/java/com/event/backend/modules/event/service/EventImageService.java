package com.event.backend.modules.event.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.ImageFileType;
import com.event.backend.common.storage.ImageStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EventImageService {

    private final UserAccountRepository userAccountRepository;
    private final EventRepository eventRepository;
    private final ImageStore imageStore;
    private final Clock clock;

    /** คืน key สำหรับใส่ใน imageKey ของ Event */
    public String upload(UUID userId, MultipartFile file) {
        requireApprovedOrganizer(userId);
        byte[] content = UploadPolicy.read(file);
        ImageFileType type = ImageFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะรูป JPG, PNG หรือ WebP"));
        String key = FileKeySpace.EVENT_IMAGE.create(userId, type.extension());
        UploadPolicy.storeWithinLimit(imageStore, FileKeySpace.EVENT_IMAGE.prefix(userId),
                () -> eventRepository.findImageKeyByOrganizerId(userId), key,
                () -> imageStore.put(key, content, type.contentType()), clock);
        return key;
    }

    /** ตรวจว่าเป็นรูปของผู้จัดงานคนนี้ที่ยังอยู่จริง และไม่ใช่ไฟล์ที่ใกล้ถูกงานลบไฟล์ค้างเก็บไป */
    public void requireAttachable(UUID organizerId, String key) {
        Instant uploadedAt = Optional.of(key)
                .filter(candidate -> FileKeySpace.EVENT_IMAGE.isOwnedBy(candidate, organizerId))
                .flatMap(imageStore::uploadedAt)
                .orElseThrow(() -> new BusinessException("ไม่พบรูป กรุณาอัปโหลดใหม่"));
        if (uploadedAt.isBefore(Instant.now(clock).minus(UploadPolicy.ATTACHABLE_AGE))
                && !eventRepository.findImageKeyByOrganizerId(organizerId).contains(key)) {
            throw new BusinessException("รูปหมดอายุ กรุณาอัปโหลดใหม่");
        }
    }

    public String url(String key) {
        return key == null ? null : imageStore.url(key);
    }

    /** POST /files เปิดให้ทุกบัญชีที่ login แล้ว สิทธิ์ของรูป Event จึงต้องตรวจที่นี่ */
    private void requireApprovedOrganizer(UUID userId) {
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        if (account.getRole() != UserAccount.Role.ORGANIZER || account.getStatus() != UserAccount.Status.ACTIVE
                || account.getOrganizerStatus() != UserAccount.OrganizerStatus.APPROVED) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "อัปโหลดรูป Event ได้เฉพาะผู้จัดงานที่ได้รับอนุมัติ");
        }
    }
}
