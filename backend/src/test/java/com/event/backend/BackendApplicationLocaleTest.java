package com.event.backend;

import org.junit.jupiter.api.Test;

import java.util.Calendar;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class BackendApplicationLocaleTest {

    @Test
    void defaultLocaleIsNotAffectedByThaiRegionalFormat() {
        // อ้างถึงคลาสเพื่อให้ static block ทำงาน
        assertThat(BackendApplication.TIME_ZONE).isNotNull();

        for (Locale.Category category : Locale.Category.values()) {
            assertThat(Locale.getDefault(category)).isEqualTo(Locale.US);
        }
        // ไดรเวอร์ฐานข้อมูลใช้ Calendar ตาม locale ถ้าเป็นปฏิทินพุทธ ปีที่เขียนลง DB จะเพี้ยน
        assertThat(Calendar.getInstance().getCalendarType()).isEqualTo("gregory");
    }
}
