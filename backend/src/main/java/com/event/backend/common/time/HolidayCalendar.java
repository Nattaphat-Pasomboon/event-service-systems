package com.event.backend.common.time;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * โหลดวันหยุดจากฐานข้อมูลให้ BusinessDay ตอนเริ่มระบบและทุกชั่วโมง เพิ่มวันหยุดใหม่ด้วย SQL ได้โดยไม่ต้อง deploy
 * โหลดไม่สำเร็จจะคงชุดเดิมไว้ ไม่ล้างวันหยุดทิ้ง
 * เทสต์ปิดด้วย app.holiday-calendar.enabled=false เพื่อให้เทสต์ที่ใช้วันที่ตายตัวไม่ขึ้นกับข้อมูลวันหยุดจริง
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.holiday-calendar.enabled", havingValue = "true", matchIfMissing = true)
public class HolidayCalendar {

    private final PublicHolidayRepository repository;

    // โหลดตอนสร้าง bean ซึ่งเกิดก่อน scheduler เริ่ม job รอบแรกจึงเห็นวันหยุดครบ
    @PostConstruct
    public void loadOnStartup() {
        refresh();
    }

    @Scheduled(fixedDelayString = "${app.holiday-calendar.refresh-ms:3600000}",
            initialDelayString = "${app.holiday-calendar.refresh-ms:3600000}")
    public void refresh() {
        try {
            List<LocalDate> date = repository.findAll().stream().map(PublicHoliday::getDate).toList();
            BusinessDay.setHolidays(date);
            log.info("Loaded {} public holidays", date.size());
        } catch (RuntimeException failure) {
            log.error("Loading public holidays failed, keeping the previous list", failure);
        }
    }
}
