package com.event.backend.common.time;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Set;

/**
 * นับวันทำการ ไม่นับเสาร์ อาทิตย์ และวันหยุดนักขัตฤกษ์ที่โหลดจากตาราง public_holiday (HolidayCalendar)
 * เวลาทั้งหมดเป็นเวลาท้องถิ่นของ Asia/Bangkok ผู้เรียกต้องส่ง LocalDateTime ที่ได้จาก BackendApplication.TIME_ZONE
 * ยังไม่ได้โหลดวันหยุด (เช่นตอนเริ่มระบบ หรือโหลดไม่สำเร็จ) ถือว่าไม่มีวันหยุด นับแค่เสาร์อาทิตย์
 */
public final class BusinessDay {

    private static volatile Set<LocalDate> holidays = Set.of();

    private BusinessDay() {
    }

    /** แทนที่ชุดวันหยุดทั้งชุด เรียกจาก HolidayCalendar และเทสต์เท่านั้น */
    static void setHolidays(Collection<LocalDate> dates) {
        holidays = Set.copyOf(dates);
    }

    public static boolean isBusinessDay(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY && !holidays.contains(date);
    }

    /** บวก day วันทำการ เวลาของวันคงเดิม ถ้า from ตกวันหยุดก็นับจากวันถัดไป */
    public static LocalDateTime add(LocalDateTime from, int day) {
        LocalDateTime due = from;
        int remaining = day;
        while (remaining > 0) {
            due = due.plusDays(1);
            if (isBusinessDay(due.toLocalDate())) {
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
                .filter(BusinessDay::isBusinessDay)
                .count();
    }
}
