package com.event.backend.common.storage;

import java.util.UUID;
import java.util.regex.Pattern;

/** key มี id เจ้าของอยู่ข้างใน ใช้ตรวจตอนแนบว่าไม่ได้อ้างไฟล์ของคนอื่น */
public enum FileKeySpace {
    ORGANIZER_DOCUMENT("organizer/", "jpg|png|pdf"),
    EVENT_IMAGE("event/", "jpg|png|webp"),
    SHOP_IMAGE("shop/", "jpg|png|webp"),
    APPEAL("appeal/", "jpg|png|pdf");

    private final String root;
    private final Pattern name;
    private final Pattern generated;

    FileKeySpace(String root, String extension) {
        this.root = root;
        this.name = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.(" + extension + ")");
        this.generated = Pattern.compile(root + "[0-9a-f-]{36}/" + name.pattern());
    }

    public String root() {
        return root;
    }

    public String prefix(UUID ownerId) {
        return root + ownerId + "/";
    }

    public String create(UUID ownerId, String extension) {
        return prefix(ownerId) + UUID.randomUUID() + "." + extension;
    }

    public boolean isOwnedBy(String key, UUID ownerId) {
        String prefix = prefix(ownerId);
        return key.startsWith(prefix) && name.matcher(key.substring(prefix.length())).matches();
    }

    /** key ที่ระบบสร้างเอง ไฟล์ที่วางใน bucket ด้วยมือไม่เข้าเงื่อนไขนี้ */
    public boolean isGenerated(String key) {
        return generated.matcher(key).matches();
    }
}
