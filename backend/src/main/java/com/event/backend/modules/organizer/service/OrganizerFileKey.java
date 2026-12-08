package com.event.backend.modules.organizer.service;

import com.event.backend.common.storage.DocumentFileType;

import java.util.UUID;
import java.util.regex.Pattern;

/** key มี id เจ้าของอยู่ข้างใน ใช้ตรวจตอนยื่นคำขอว่าไม่ได้อ้างไฟล์ของคนอื่น */
final class OrganizerFileKey {

    static final String ROOT = "organizer/";
    private static final Pattern NAME = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.(jpg|png|pdf)");

    private static final Pattern GENERATED = Pattern.compile(ROOT + "[0-9a-f-]{36}/" + NAME.pattern());

    private OrganizerFileKey() {
    }

    static String create(UUID ownerId, DocumentFileType type) {
        return prefix(ownerId) + UUID.randomUUID() + "." + type.extension();
    }

    static boolean isOwnedBy(String key, UUID ownerId) {
        String prefix = prefix(ownerId);
        return key.startsWith(prefix) && NAME.matcher(key.substring(prefix.length())).matches();
    }

    static String prefix(UUID ownerId) {
        return ROOT + ownerId + "/";
    }

    /** key ที่ระบบสร้างเอง ไฟล์ที่วางใน bucket ด้วยมือไม่เข้าเงื่อนไขนี้ */
    static boolean isGenerated(String key) {
        return GENERATED.matcher(key).matches();
    }
}
