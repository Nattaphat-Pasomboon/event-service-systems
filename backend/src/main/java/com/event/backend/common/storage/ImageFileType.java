package com.event.backend.common.storage;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** ตรวจจากเนื้อไฟล์เหมือน DocumentFileType */
public enum ImageFileType {
    JPG("image/jpeg"),
    PNG("image/png"),
    WEBP("image/webp");

    private final String contentType;

    ImageFileType(String contentType) {
        this.contentType = contentType;
    }

    public static Optional<ImageFileType> detect(byte[] content) {
        // WebP คือกล่อง RIFF ที่ระบุชนิดไว้หลังขนาดไฟล์ 4 byte
        if (content.length >= 12 && hasText(content, 0, "RIFF") && hasText(content, 8, "WEBP")) {
            return Optional.of(WEBP);
        }
        return DocumentFileType.detect(content)
                .filter(type -> type != DocumentFileType.PDF)
                .map(type -> valueOf(type.name()));
    }

    private static boolean hasText(byte[] content, int from, String text) {
        byte[] expected = text.getBytes(StandardCharsets.US_ASCII);
        return Arrays.equals(content, from, from + expected.length, expected, 0, expected.length);
    }

    public String contentType() {
        return contentType;
    }

    public String extension() {
        return name().toLowerCase(Locale.ROOT);
    }
}
