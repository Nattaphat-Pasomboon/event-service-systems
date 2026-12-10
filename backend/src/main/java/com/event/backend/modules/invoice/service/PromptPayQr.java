package com.event.backend.modules.invoice.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

/** ข้อความสำหรับวาดเป็น QR พร้อมเพย์ตามมาตรฐาน EMVCo ใส่ยอดเงินไว้แล้ว ระบบไม่ได้ติดต่อธนาคาร */
public final class PromptPayQr {

    private static final String PROMPTPAY_AID = "A000000677010111";

    private PromptPayQr() {
    }

    /** id คือเบอร์โทร 10 หลัก เลข 13 หลัก หรือ e-Wallet 15 หลัก ที่ตรวจรูปแบบมาแล้ว */
    public static String payload(String id, BigDecimal amount) {
        String target = switch (id.length()) {
            // เบอร์โทรเปลี่ยน 0 หน้าเป็นรหัสประเทศ 66 แล้วเติมให้ครบ 13 หลัก
            case 10 -> field("01", "0066" + id.substring(1));
            case 13 -> field("02", id);
            default -> field("03", id);
        };
        String body = field("00", "01")
                // 12 คือใช้ครั้งเดียวเพราะระบุยอด
                + field("01", "12")
                + field("29", field("00", PROMPTPAY_AID) + target)
                + field("58", "TH")
                + field("53", "764")
                + field("54", amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString())
                + "6304";
        return body + "%04X".formatted(crc16(body));
    }

    private static String field(String tag, String value) {
        return tag + "%02d".formatted(value.length()) + value;
    }

    /** CRC-16/CCITT-FALSE */
    private static int crc16(String text) {
        int crc = 0xFFFF;
        for (byte item : text.getBytes(StandardCharsets.US_ASCII)) {
            crc ^= (item & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                crc = (crc & 0x8000) != 0 ? (crc << 1) ^ 0x1021 : crc << 1;
                crc &= 0xFFFF;
            }
        }
        return crc;
    }
}
