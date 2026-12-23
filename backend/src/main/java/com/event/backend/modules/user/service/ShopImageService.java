package com.event.backend.modules.user.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.FileKeySpace;
import com.event.backend.common.storage.ImageFileType;
import com.event.backend.common.storage.ImageStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** รูปโปรไฟล์ร้าน อัปโหลดก่อนแล้วจึงใส่คีย์ในโปรไฟล์ รูปเก่าที่ถูกเปลี่ยนให้งานลบไฟล์ค้างเก็บไป */
@Service
@RequiredArgsConstructor
public class ShopImageService {

    private static final int MAX_MEGABYTE = 2;

    private final UserAccountRepository userAccountRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final ImageStore imageStore;
    private final Clock clock;

    /** คืน key สำหรับใส่ใน imageKey ของ PUT /vendor/profile */
    public String upload(UUID userId, MultipartFile file) {
        // POST /files เปิดให้ทุกบัญชีที่ login แล้ว สิทธิ์ของรูปร้านจึงต้องตรวจที่นี่
        UserAccount account = userAccountRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        if (account.getRole() != UserAccount.Role.VENDOR || account.getStatus() != UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "อัปโหลดรูปร้านได้เฉพาะผู้ค้าที่บัญชีใช้งานได้");
        }
        byte[] content = UploadPolicy.read(file, MAX_MEGABYTE);
        ImageFileType type = ImageFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะรูป JPG, PNG หรือ WebP"));
        String key = FileKeySpace.SHOP_IMAGE.create(userId, type.extension());
        UploadPolicy.storeWithinLimit(imageStore, FileKeySpace.SHOP_IMAGE.prefix(userId),
                () -> vendorProfileRepository.findImageKeyByUserId(userId), key,
                () -> imageStore.put(key, content, type.contentType()), clock);
        return key;
    }

    /** ตรวจว่าเป็นรูปของผู้ค้าคนนี้ที่ยังอยู่จริง และไม่ใช่ไฟล์ที่ใกล้ถูกงานลบไฟล์ค้างเก็บไป */
    public void requireAttachable(UUID vendorId, String key) {
        Instant uploadedAt = Optional.of(key)
                .filter(candidate -> FileKeySpace.SHOP_IMAGE.isOwnedBy(candidate, vendorId))
                .flatMap(imageStore::uploadedAt)
                .orElseThrow(() -> new BusinessException("ไม่พบรูป กรุณาอัปโหลดใหม่"));
        if (uploadedAt.isBefore(Instant.now(clock).minus(UploadPolicy.ATTACHABLE_AGE))
                && !vendorProfileRepository.findImageKeyByUserId(vendorId).contains(key)) {
            throw new BusinessException("รูปหมดอายุ กรุณาอัปโหลดใหม่");
        }
    }

    /** สร้างลิงก์ไม่ได้คืน null การเข้าสู่ระบบและดูบัญชีต้องไม่ล้มเพราะที่เก็บรูป (ImageStore บันทึก log แล้ว) */
    public String url(String key) {
        if (key == null) {
            return null;
        }
        try {
            return imageStore.url(key);
        } catch (BusinessException failure) {
            return null;
        }
    }
}
