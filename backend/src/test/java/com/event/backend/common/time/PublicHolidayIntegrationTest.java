package com.event.backend.common.time;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {"app.booking-review.cron=-", "app.invoice-overdue.cron=-", "app.payment-expiry.cron=-",
        "app.no-show.cron=-", "app.refund-reminder.cron=-", "app.refund-summary.cron=-",
        "app.event-lifecycle.cron=-", "app.slip-review-reminder.cron=-"})
class PublicHolidayIntegrationTest {

    @Autowired
    PublicHolidayRepository repository;

    @Test
    void seededHolidaysAreAllWeekdaysSoNoneIsCountedTwice() {
        List<PublicHoliday> seeded = repository.findAll();

        assertThat(seeded).isNotEmpty();
        assertThat(seeded).extracting(PublicHoliday::getDate)
                .noneMatch(date -> date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY);
    }

    @Test
    void calendarLoadsTheSeededHolidaysIntoBusinessDay() {
        try {
            new HolidayCalendar(repository).refresh();

            // พฤหัสบดี 10 ธ.ค. 2026 วันรัฐธรรมนูญ ข้ามไปศุกร์ 11
            assertThat(BusinessDay.add(java.time.LocalDateTime.of(2026, 12, 9, 10, 0), 1))
                    .isEqualTo(java.time.LocalDateTime.of(2026, 12, 11, 10, 0));
        } finally {
            BusinessDay.setHolidays(List.of());
        }
    }

    @Test
    void specialAndLunarHolidaysAnnouncedByTheCabinetAreSeeded() {
        assertThat(repository.findAllById(List.of(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 12, 16),
                LocalDate.of(2027, 2, 22), LocalDate.of(2027, 5, 20), LocalDate.of(2027, 7, 19)))).hasSize(5);
    }

    @Test
    void knownHolidaysOf2026AreSeeded() {
        assertThat(repository.findAllById(List.of(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 4, 13),
                LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 31)))).hasSize(5);
        // 5 ธ.ค. 2026 เป็นวันเสาร์ วันหยุดจึงเป็นวันจันทร์ที่ 7 ที่ชดเชย
        assertThat(repository.existsById(LocalDate.of(2026, 12, 5))).isFalse();
    }
}
