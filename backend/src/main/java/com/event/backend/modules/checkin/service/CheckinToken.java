package com.event.backend.modules.checkin.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** รหัสเช็คอินของผู้ค้า สุ่ม 256 บิต ฐานข้อมูลเก็บเฉพาะ hash ผู้ค้าเห็นรหัสจริงครั้งเดียวในอีเมล */
public final class CheckinToken {

    private static final SecureRandom RANDOM = new SecureRandom();

    private CheckinToken() {
    }

    public static String generate() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
