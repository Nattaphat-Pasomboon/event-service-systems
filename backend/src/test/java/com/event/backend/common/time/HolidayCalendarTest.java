package com.event.backend.common.time;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HolidayCalendarTest {

    private final PublicHolidayRepository repository = mock(PublicHolidayRepository.class);
    private final HolidayCalendar calendar = new HolidayCalendar(repository);

    @AfterEach
    void clearHolidays() {
        BusinessDay.setHolidays(List.of());
    }

    @Test
    void refreshLoadsHolidaysIntoBusinessDay() {
        when(repository.findAll()).thenReturn(List.of(holiday(LocalDate.of(2026, 12, 10))));

        calendar.refresh();

        assertThat(BusinessDay.isBusinessDay(LocalDate.of(2026, 12, 10))).isFalse();
    }

    @Test
    void failedRefreshKeepsThePreviousList() {
        when(repository.findAll()).thenReturn(List.of(holiday(LocalDate.of(2026, 12, 10))));
        calendar.refresh();
        when(repository.findAll()).thenThrow(new IllegalStateException("db down"));

        calendar.refresh();

        assertThat(BusinessDay.isBusinessDay(LocalDate.of(2026, 12, 10))).isFalse();
    }

    @Test
    void removedHolidayIsPickedUpOnNextRefresh() {
        when(repository.findAll()).thenReturn(List.of(holiday(LocalDate.of(2026, 12, 10))));
        calendar.refresh();
        when(repository.findAll()).thenReturn(List.of());

        calendar.refresh();

        assertThat(BusinessDay.isBusinessDay(LocalDate.of(2026, 12, 10))).isTrue();
    }

    private static PublicHoliday holiday(LocalDate date) {
        PublicHoliday holiday = new PublicHoliday();
        holiday.setDate(date);
        holiday.setName("วันหยุด");
        return holiday;
    }
}
