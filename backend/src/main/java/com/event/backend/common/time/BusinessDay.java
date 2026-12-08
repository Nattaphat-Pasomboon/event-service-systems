package com.event.backend.common.time;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

public final class BusinessDay {

    private BusinessDay() {
    }

    /** นับเฉพาะจันทร์ถึงศุกร์ ยังไม่นับวันหยุดนักขัตฤกษ์ */
    public static LocalDateTime add(LocalDateTime from, int day) {
        LocalDateTime due = from;
        int remaining = day;
        while (remaining > 0) {
            due = due.plusDays(1);
            if (due.getDayOfWeek() != DayOfWeek.SATURDAY && due.getDayOfWeek() != DayOfWeek.SUNDAY) {
                remaining--;
            }
        }
        return due;
    }

    /** จำนวนวันทำการจาก today ถึง due ติดลบเมื่อเลยกำหนดแล้ว */
    public static int between(LocalDate today, LocalDate due) {
        if (due.isBefore(today)) {
            return -between(due, today);
        }
        return (int) today.plusDays(1).datesUntil(due.plusDays(1))
                .filter(date -> date.getDayOfWeek() != DayOfWeek.SATURDAY
                        && date.getDayOfWeek() != DayOfWeek.SUNDAY)
                .count();
    }
}
