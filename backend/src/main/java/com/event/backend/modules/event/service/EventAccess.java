package com.event.backend.modules.event.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.user.entity.UserAccount;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** กติกาที่ทุกการจัดการ Event ของผู้จัดงานใช้ร่วมกัน */
public final class EventAccess {

    private EventAccess() {
    }

    /** เปิดรับจอง: อนุมัติแล้ว ยังไม่จบ และผู้จัดงานไม่ถูกระงับ กติกาเดียวกับ query findBookable */
    public static boolean bookable(Event event) {
        return event.getStatus() == Event.Status.OPEN
                && event.getOrganizer().getStatus() == UserAccount.Status.ACTIVE
                && event.getEndDate() != null
                && !event.getEndDate().isBefore(LocalDate.now(BackendApplication.TIME_ZONE));
    }

    /** ตอบ 404 เหมือนกันทั้งไม่พบและไม่ใช่เจ้าของ ไม่ให้เดาได้ว่ามี Event ของคนอื่น */
    public static Event requireOwned(Optional<Event> found, UUID organizerId) {
        return found
                .filter(event -> event.getOrganizer() != null && organizerId.equals(event.getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));
    }

    public static Event requireEditableOwned(Optional<Event> found, UUID organizerId) {
        Event event = requireOwned(found, organizerId);
        requireEditable(event.getStatus());
        return event;
    }

    private static void requireEditable(Event.Status status) {
        if (status == Event.Status.PENDING_APPROVAL) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event อยู่ระหว่างรอตรวจ แก้ไขไม่ได้");
        }
        if (status == Event.Status.COMPLETED || status == Event.Status.CANCELLED) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว แก้ไขไม่ได้");
        }
    }
}
