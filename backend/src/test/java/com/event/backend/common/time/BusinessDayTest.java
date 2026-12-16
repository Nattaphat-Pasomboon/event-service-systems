package com.event.backend.common.time;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessDayTest {

    @AfterEach
    void clearHolidays() {
        BusinessDay.setHolidays(List.of());
    }

    @Test
    void addSkipsPublicHolidaysAndWeekends() {
        // พฤหัสบดี 10 ธ.ค. 2026 เป็นวันรัฐธรรมนูญ
        BusinessDay.setHolidays(List.of(LocalDate.of(2026, 12, 10)));

        // พุธ 9 + 1 = ข้ามพฤหัสบดีที่เป็นวันหยุด ไปศุกร์ 11
        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 9, 10, 0), 1))
                .isEqualTo(LocalDateTime.of(2026, 12, 11, 10, 0));
        // พุธ 9 + 3 = ศุกร์ 11, จันทร์ 14, อังคาร 15
        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 9, 10, 0), 3))
                .isEqualTo(LocalDateTime.of(2026, 12, 15, 10, 0));
    }

    @Test
    void holidayNextToAWeekendCountsOnceNotTwice() {
        // ศุกร์ 11 เป็นวันหยุด พฤหัสบดี 10 + 1 วันทำการ = จันทร์ 14 (ข้ามศุกร์ เสาร์ อาทิตย์)
        BusinessDay.setHolidays(List.of(LocalDate.of(2026, 12, 11)));

        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 10, 10, 0), 1))
                .isEqualTo(LocalDateTime.of(2026, 12, 14, 10, 0));
    }

    @Test
    void startingOnAHolidayCountsFromTheNextDay() {
        BusinessDay.setHolidays(List.of(LocalDate.of(2026, 12, 10)));

        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 10, 10, 0), 1))
                .isEqualTo(LocalDateTime.of(2026, 12, 11, 10, 0));
    }

    @Test
    void betweenAndIsBusinessDayAgreeWithHolidays() {
        BusinessDay.setHolidays(List.of(LocalDate.of(2026, 12, 10)));

        assertThat(BusinessDay.isBusinessDay(LocalDate.of(2026, 12, 10))).isFalse();
        assertThat(BusinessDay.isBusinessDay(LocalDate.of(2026, 12, 11))).isTrue();
        assertThat(BusinessDay.isBusinessDay(LocalDate.of(2026, 12, 12))).isFalse();
        // พุธ 9 ถึงศุกร์ 11 มีแค่วันศุกร์ที่เป็นวันทำการ
        assertThat(BusinessDay.between(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 11))).isEqualTo(1);
        assertThat(BusinessDay.between(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 9))).isEqualTo(-1);
    }

    @Test
    void zeroDaysChangesNothing() {
        BusinessDay.setHolidays(List.of(LocalDate.of(2026, 12, 10)));

        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 10, 10, 0), 0))
                .isEqualTo(LocalDateTime.of(2026, 12, 10, 10, 0));
    }

    @Test
    void betweenSkipsWeekend() {
        // 2026-12-03 เป็นวันพฤหัสบดี
        LocalDate thursday = LocalDate.of(2026, 12, 3);
        LocalDate tuesday = LocalDate.of(2026, 12, 8);

        assertThat(BusinessDay.between(thursday, tuesday)).isEqualTo(3);
        assertThat(BusinessDay.between(thursday, thursday)).isZero();
        assertThat(BusinessDay.between(tuesday, thursday)).isEqualTo(-3);
    }

    @Test
    void addSkipsWeekend() {
        // ศุกร์ 4 ธ.ค. 2026 + 3 วันทำการ = พุธ 9 ธ.ค.
        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 4, 10, 0), 3))
                .isEqualTo(LocalDateTime.of(2026, 12, 9, 10, 0));
        // จันทร์ + 3 = พฤหัสบดี
        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 7, 10, 0), 3))
                .isEqualTo(LocalDateTime.of(2026, 12, 10, 10, 0));
        // เสาร์ + 1 = จันทร์
        assertThat(BusinessDay.add(LocalDateTime.of(2026, 12, 5, 10, 0), 1))
                .isEqualTo(LocalDateTime.of(2026, 12, 7, 10, 0));
    }
}
