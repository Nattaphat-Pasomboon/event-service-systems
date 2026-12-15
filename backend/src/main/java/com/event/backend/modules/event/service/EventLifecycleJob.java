package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.UUID;
import java.util.function.BiPredicate;

/** ปิดรับจองเมื่อถึงวันเริ่มงาน และจบงานเมื่อพ้นวันสิ้นสุด ผู้จัดงานกดก่อนได้ (ดู EventLifecycleService) */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventLifecycleJob {

    private final EventRepository eventRepository;
    private final EventLifecycleService lifecycleService;

    @Scheduled(cron = "${app.event-lifecycle.cron}", zone = "Asia/Bangkok")
    public void run() {
        advance(LocalDate.now(BackendApplication.TIME_ZONE));
    }

    void advance(LocalDate today) {
        // ปิดก่อนจบ งานที่ผู้จัดงานลืมปิดและพ้นวันสิ้นสุดแล้วจะผ่านทั้งสองขั้นในรอบเดียว
        each(eventRepository.findIdByStatusAndStartDateLessThanEqual(Event.Status.OPEN, today), today,
                lifecycleService::autoClose);
        each(eventRepository.findIdByStatusAndEndDateLessThan(Event.Status.CLOSED, today), today,
                lifecycleService::autoComplete);
    }

    private void each(Iterable<UUID> eventIdList, LocalDate today, BiPredicate<UUID, LocalDate> step) {
        for (UUID id : eventIdList) {
            try {
                // transaction ต่อรายการ รายการที่พังไม่ลากรายการอื่น rollback ไปด้วย
                step.test(id, today);
            } catch (RuntimeException failure) {
                log.warn("Advancing status of event {} failed", id, failure);
            }
        }
    }
}
