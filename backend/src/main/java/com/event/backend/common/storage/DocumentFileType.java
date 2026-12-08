package com.event.backend.common.storage;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** ตรวจชนิดจากเนื้อไฟล์ เพราะชื่อไฟล์และ Content-Type ที่ client ส่งมาปลอมได้ */
public enum DocumentFileType {

    JPG("image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
    PDF("application/pdf", new byte[]{'%', 'P', 'D', 'F', '-'});

    private final String contentType;
    private final byte[] signature;

    DocumentFileType(String contentType, byte[] signature) {
        this.contentType = contentType;
        this.signature = signature;
    }

    public static Optional<DocumentFileType> detect(byte[] content) {
        return Arrays.stream(values())
                .filter(type -> content.length >= type.signature.length
                        && Arrays.equals(content, 0, type.signature.length, type.signature, 0, type.signature.length))
                .findFirst();
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return name().toLowerCase(Locale.ROOT);
    }
}
