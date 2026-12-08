package com.event.backend.common.time;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessDayTest {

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
