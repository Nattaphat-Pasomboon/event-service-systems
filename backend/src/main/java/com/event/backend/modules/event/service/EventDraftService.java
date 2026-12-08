package com.event.backend.modules.event.service;

import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.event.dto.EventCreate;
import com.event.backend.modules.event.dto.EventUpdate;
import com.event.backend.modules.event.dto.OrganizerEvent;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** ผู้จัดงานสร้างและแก้ Event ตรวจรูปกับ MinIO ก่อนเปิด transaction เพื่อไม่ถือล็อกระหว่างรอ */
@Service
@RequiredArgsConstructor
public class EventDraftService {

    private final EventRepository eventRepository;
    private final UserAccountRepository userAccountRepository;
    private final EventImageService eventImageService;
    private final TransactionOperations transaction;

    public OrganizerEvent create(UUID organizerId, EventCreate form) {
        requireDateOrder(form.startDate(), form.endDate());
        String imageKey = trimToNull(form.imageKey());
        if (imageKey != null) {
            eventImageService.requireAttachable(organizerId, imageKey);
        }
        return view(transaction.execute(status -> insert(organizerId, form, imageKey)));
    }

    public OrganizerEvent update(UUID organizerId, UUID id, EventUpdate form) {
        String imageKey = trimToNull(form.imageKey());
        if (imageKey != null) {
            eventImageService.requireAttachable(organizerId, imageKey);
        }
        return view(transaction.execute(status -> apply(organizerId, id, form)));
    }

    private Event insert(UUID organizerId, EventCreate form, String imageKey) {
        UserAccount organizer = userAccountRepository.findById(organizerId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        Event event = new Event();
        event.setCode("EV-%04d".formatted(eventRepository.findLastCodeNumber() + 1));
        event.setOrganizer(organizer);
        event.setName(form.name().trim());
        event.setDescription(trimToNull(form.description()));
        event.setLocation(trimToNull(form.location()));
        event.setStartDate(form.startDate());
        event.setEndDate(form.endDate());
        event.setImageKey(imageKey);
        try {
            return eventRepository.saveAndFlush(event);
        } catch (DataIntegrityViolationException failure) {
            // สองคนสร้างพร้อมกันจะได้เลขเดียวกัน unique key กันไว้ ให้ส่งใหม่
            throw new BusinessException(HttpStatus.CONFLICT, "มีการสร้าง Event พร้อมกัน กรุณาส่งอีกครั้ง");
        }
    }

    private Event apply(UUID organizerId, UUID id, EventUpdate form) {
        // ล็อกแถวเดียวกับการส่งตรวจและการอนุมัติ ไม่ให้ข้อมูลเปลี่ยนระหว่างที่สถานะกำลังเปลี่ยน
        Event event = eventRepository.findByIdForUpdate(id)
                .filter(found -> found.getOrganizer() != null && organizerId.equals(found.getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event"));
        requireEditable(event.getStatus());

        String location = form.location() == null ? event.getLocation() : trimToNull(form.location());
        LocalDate startDate = form.startDate() == null ? event.getStartDate() : form.startDate();
        LocalDate endDate = form.endDate() == null ? event.getEndDate() : form.endDate();
        // ยังไม่มีข้อมูลการจอง จึงถือว่า Event ที่เปิดจองแล้วอาจมีคนจอง
        if (event.getStatus() != Event.Status.DRAFT && (!Objects.equals(location, event.getLocation())
                || !Objects.equals(startDate, event.getStartDate())
                || !Objects.equals(endDate, event.getEndDate()))) {
            throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว แก้วันจัดงานหรือสถานที่ไม่ได้");
        }
        if (form.startDate() != null || form.endDate() != null) {
            requireDateOrder(startDate, endDate);
        }

        if (form.name() != null) {
            event.setName(form.name().trim());
        }
        if (form.description() != null) {
            event.setDescription(trimToNull(form.description()));
        }
        if (form.imageKey() != null) {
            event.setImageKey(trimToNull(form.imageKey()));
        }
        event.setLocation(location);
        event.setStartDate(startDate);
        event.setEndDate(endDate);
        return eventRepository.save(event);
    }

    private static void requireEditable(Event.Status status) {
        if (status == Event.Status.PENDING_APPROVAL) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event อยู่ระหว่างรอตรวจ แก้ไขไม่ได้");
        }
        if (status == Event.Status.COMPLETED || status == Event.Status.CANCELLED) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว แก้ไขไม่ได้");
        }
    }

    private static void requireDateOrder(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new BusinessException("วันสิ้นสุดต้องไม่ก่อนวันเริ่ม");
        }
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private OrganizerEvent view(Event event) {
        return new OrganizerEvent(event.getId(), event.getCode(), event.getStatus(), event.getName(),
                event.getDescription(), event.getLocation(), event.getStartDate(), event.getEndDate(),
                event.getImageKey(), eventImageService.url(event.getImageKey()));
    }
}
