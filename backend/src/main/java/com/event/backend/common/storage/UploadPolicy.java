package com.event.backend.common.storage;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

/** กติกาของไฟล์ที่อัปโหลดแยกก่อน แล้วค่อยแนบกับข้อมูลภายหลัง */
public final class UploadPolicy {

    /** คำขอผู้จัดงานหนึ่งใบใช้ไม่เกิน 7 ไฟล์ เผื่อไว้ให้เปลี่ยนไฟล์ได้อีกหนึ่งรอบ */
    public static final int MAX_UNATTACHED = 15;
    /** ไฟล์ที่ไม่ได้ถูกแนบจะถูกลบเมื่ออายุเกินนี้ */
    public static final Duration UNATTACHED_LIFETIME = Duration.ofHours(24);
    /** สั้นกว่าอายุจริงหนึ่งชั่วโมง ไฟล์ที่รับแนบไว้แล้วจึงไม่ถูกลบระหว่างที่ยังบันทึกไม่เสร็จ */
    public static final Duration ATTACHABLE_AGE = UNATTACHED_LIFETIME.minusHours(1);

    private UploadPolicy() {
    }

    public static byte[] read(MultipartFile file) {
        return read(file, 10);
    }

    /** maxMegabyte ต้องไม่เกินเพดานรวมของการอัปโหลดใน application.yml */
    public static byte[] read(MultipartFile file, int maxMegabyte) {
        if (file.isEmpty()) {
            throw new BusinessException("ต้องแนบไฟล์");
        }
        if (file.getSize() > maxMegabyte * 1024L * 1024) {
            throw new BusinessException("ไฟล์ต้องมีขนาดไม่เกิน " + maxMegabyte + " MB");
        }
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw new BusinessException("อ่านไฟล์ที่ส่งมาไม่ได้");
        }
    }

    /** เขียนไฟล์โดยไม่ให้ไฟล์ที่ยังไม่แนบของเจ้าของคนเดียวเกินเพดาน */
    public static void storeWithinLimit(MinioObjectStore store, String ownerPrefix,
                                        Supplier<? extends Collection<String>> attachedKey,
                                        String key, Runnable write, Clock clock) {
        if (countWaiting(store, ownerPrefix, attachedKey, clock) >= MAX_UNATTACHED) {
            throw full();
        }
        write.run();
        // request ที่มาพร้อมกันนับได้ค่าเดิมก่อนมีใครเขียน จึงนับซ้ำหลังเขียนแล้วถอนไฟล์ของตัวเองถ้าเกิน
        if (countWaiting(store, ownerPrefix, attachedKey, clock) > MAX_UNATTACHED) {
            store.delete(key);
            throw full();
        }
    }

    /** ไฟล์ที่ยังไม่ถูกแนบและยังไม่หมดอายุ ไฟล์หมดอายุเป็นหน้าที่ของงานลบไฟล์ค้าง */
    private static long countWaiting(MinioObjectStore store, String ownerPrefix,
                                     Supplier<? extends Collection<String>> attachedKey, Clock clock) {
        Set<String> attached = new HashSet<>(attachedKey.get());
        Instant expiry = Instant.now(clock).minus(UNATTACHED_LIFETIME);
        return store.list(ownerPrefix).stream()
                .filter(file -> !attached.contains(file.key()) && !file.uploadedAt().isBefore(expiry))
                .count();
    }

    private static BusinessException full() {
        return new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "อัปโหลดไฟล์ครบจำนวนแล้ว กรุณาลองใหม่ภายหลัง");
    }
}
