package com.event.backend.modules.invoice.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PromptPayQrTest {

    /** ค่าอ้างอิงจากชุดทดสอบของไลบรารี promptpay-qr (dtinth) */
    @Test
    void matchesKnownPayloadForAPhoneNumber() {
        assertThat(PromptPayQr.payload("0000000000", new BigDecimal("4.22"))).isEqualTo(
                "00020101021229370016A000000677010111011300660000000005802TH530376454044.226304E469");
    }

    @Test
    void usesTheNationalIdFieldForThirteenDigits() {
        assertThat(PromptPayQr.payload("1234567890123", new BigDecimal("1605")))
                .contains("0213" + "1234567890123")
                .contains("54071605.00")
                .matches(".*6304[0-9A-F]{4}$");
    }
}
