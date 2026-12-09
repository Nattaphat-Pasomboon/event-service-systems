package com.event.backend.modules.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * reason ต้องมีเมื่อปฏิเสธ
 * verifiedAmount คือยอดที่ผู้จัดงานตรวจจากสลิปแล้วรับรอง ไม่ส่งถือว่า: ยืนยัน = ยอดที่ผู้ค้าระบุ, ปฏิเสธ = 0
 * ปฏิเสธเพราะจ่ายไม่ครบ ให้ส่งยอดที่ได้รับจริง ผู้ค้าจะต้องโอนเพิ่มเฉพาะส่วนที่ขาด
 */
public record PaymentVerify(@NotNull Decision decision,
                            @Size(max = 500) String reason,
                            @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal verifiedAmount) {

    public enum Decision { CONFIRM, REJECT }
}
