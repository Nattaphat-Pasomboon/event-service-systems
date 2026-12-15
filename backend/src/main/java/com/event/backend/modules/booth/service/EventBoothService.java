package com.event.backend.modules.booth.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.repository.BoothHoldRepository;
import com.event.backend.modules.booth.dto.BoothCreate;
import com.event.backend.modules.booth.dto.BoothUpdate;
import com.event.backend.modules.booth.dto.OrganizerBooth;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.repository.EventZoneRepository;
import com.event.backend.modules.event.service.EventAccess;
import com.event.backend.modules.event.service.EventDiscoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EventBoothService {

    private final EventRepository eventRepository;
    private final EventZoneRepository eventZoneRepository;
    private final EventBoothRepository eventBoothRepository;
    private final BookingRepository bookingRepository;
    private final BoothHoldRepository boothHoldRepository;
    private final EventDiscoveryService eventDiscoveryService;

    @Transactional(readOnly = true)
    public List<OrganizerBooth> list(UUID organizerId, UUID eventId) {
        EventAccess.requireOwned(eventRepository.findWithOrganizerById(eventId), organizerId);
        return eventBoothRepository.findByEvent_IdOrderByCode(eventId).stream()
                .map(EventBoothService::view)
                .toList();
    }

    @Transactional
    public OrganizerBooth create(UUID organizerId, UUID eventId, BoothCreate form) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        if (event.getStatus() != Event.Status.DRAFT) {
            // ของที่เพิ่มหลังอนุมัติไม่ผ่านการตรวจ และจะแก้หรือลบไม่ได้อีก
            throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว เพิ่มบูธไม่ได้");
        }
        BoothPosition.requirePair(form.posX(), form.posY());
        String code = form.code().trim();
        requireFreeCode(eventBoothRepository.existsByEvent_IdAndCode(eventId, code));
        EventBooth booth = new EventBooth();
        booth.setEvent(event);
        booth.setZone(requireZone(eventId, form.zoneId()));
        booth.setCode(code);
        booth.setWidthM(form.widthM());
        booth.setDepthM(form.depthM());
        booth.setPosX(form.posX());
        booth.setPosY(form.posY());
        if (form.status() != null) {
            booth.setStatus(form.status());
        }
        return view(eventBoothRepository.save(booth));
    }

    @Transactional
    public OrganizerBooth update(UUID organizerId, UUID eventId, UUID boothId, BoothUpdate form) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        EventBooth booth = requireBooth(eventId, boothId);
        BoothPosition.requirePair(form.posX(), form.posY());

        String code = form.code() == null ? booth.getCode() : form.code().trim();
        boolean codeChanged = !code.equals(booth.getCode());
        boolean zoneChanged = form.zoneId() != null
                && (booth.getZone() == null || !form.zoneId().equals(booth.getZone().getId()));
        boolean sizeChanged = differs(form.widthM(), booth.getWidthM()) || differs(form.depthM(), booth.getDepthM());
        boolean moved = form.posX() != null && BoothPosition.moves(booth, form.posX(), form.posY());
        boolean statusChanged = form.status() != null && form.status() != booth.getStatus();
        // ยังไม่ได้ตรวจจากข้อมูลการจอง จึงถือว่าบูธของ Event ที่เปิดจองแล้วอาจมีคนจอง
        if (event.getStatus() != Event.Status.DRAFT) {
            if (codeChanged || zoneChanged || sizeChanged || moved) {
                throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว แก้หมายเลข โซน ขนาด หรือตำแหน่งบูธไม่ได้");
            }
        }
        if (statusChanged && form.status() == EventBooth.Status.DISABLED) {
            requireNoReservation(booth);
            requireZoneQuotaStillCovered(event, booth);
        }

        if (codeChanged) {
            requireFreeCode(eventBoothRepository.existsByEvent_IdAndCodeAndIdNot(eventId, code, boothId));
            booth.setCode(code);
        }
        if (zoneChanged) {
            booth.setZone(requireZone(eventId, form.zoneId()));
        }
        if (form.widthM() != null) {
            booth.setWidthM(form.widthM());
        }
        if (form.depthM() != null) {
            booth.setDepthM(form.depthM());
        }
        if (form.posX() != null) {
            booth.setPosX(form.posX());
            booth.setPosY(form.posY());
        }
        if (form.status() != null) {
            booth.setStatus(form.status());
        }
        return view(eventBoothRepository.save(booth));
    }

    @Transactional
    public void delete(UUID organizerId, UUID eventId, UUID boothId) {
        Event event = EventAccess.requireEditableOwned(eventRepository.findByIdForUpdate(eventId), organizerId);
        EventBooth booth = requireBooth(eventId, boothId);
        if (event.getStatus() != Event.Status.DRAFT) {
            throw new BusinessException(HttpStatus.CONFLICT, "เปิดจองแล้ว ลบบูธไม่ได้");
        }
        eventBoothRepository.delete(booth);
    }

    /**
     * ปิดบูธที่มีคนจองหรือกำลังทำรายการไม่ได้ ต้องเคลียร์การจองก่อน (REQ.md 4.3)
     * ผู้เรียกล็อก Event แล้ว ซึ่งเป็นล็อกเดียวกับที่ล็อกบูธและส่งคำขอจองใช้ จึงไม่มีใครแทรกกลางได้
     */
    private void requireNoReservation(EventBooth booth) {
        if (bookingRepository.existsByBooth_IdAndStatusIn(booth.getId(), Booking.OPEN_STATUS)) {
            throw new BusinessException(HttpStatus.CONFLICT, "บูธนี้มีการจองอยู่ ต้องจัดการการจองก่อนปิดใช้งาน");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        if (boothHoldRepository.findByBooth_Id(booth.getId()).filter(hold -> hold.activeAt(now)).isPresent()) {
            throw new BusinessException(HttpStatus.CONFLICT, "บูธนี้มีผู้ค้ากำลังทำรายการจองอยู่ ปิดใช้งานไม่ได้ในตอนนี้");
        }
    }

    /**
     * โหมด B การจองยังไม่ผูกบูธจนกว่าจะจัดสรร ที่ว่างของโซนคือบูธที่ไม่มีใครถือหักการจองที่รอจัดสรร
     * ปิดบูธว่างแล้วต้องยังเหลือที่ว่างไม่ติดลบ ไม่งั้นการจองที่รอจัดสรรบางรายจะไม่มีบูธให้ตลอดไป
     */
    private void requireZoneQuotaStillCovered(Event event, EventBooth booth) {
        if (event.getBookingMode() == Event.BookingMode.MODE_B && booth.getZone() != null
                && eventDiscoveryService.availableInZone(event.getId(), booth.getZone().getId()) < 1) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "ปิดบูธนี้ไม่ได้ เพราะบูธที่เหลือในโซนไม่พอสำหรับการจองที่รอจัดสรร ต้องจัดการการจองก่อน");
        }
    }

    private EventBooth requireBooth(UUID eventId, UUID boothId) {
        return eventBoothRepository.findByIdAndEvent_Id(boothId, eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบูธ"));
    }

    private EventZone requireZone(UUID eventId, UUID zoneId) {
        return eventZoneRepository.findByIdAndEvent_Id(zoneId, eventId)
                .orElseThrow(() -> new BusinessException("ไม่พบโซนใน Event นี้"));
    }

    private static void requireFreeCode(boolean taken) {
        if (taken) {
            throw new BusinessException(HttpStatus.CONFLICT, "มีบูธหมายเลขนี้แล้ว");
        }
    }

    private static boolean differs(BigDecimal sent, BigDecimal stored) {
        return sent != null && sent.compareTo(stored) != 0;
    }

    static OrganizerBooth view(EventBooth booth) {
        EventZone zone = booth.getZone();
        return new OrganizerBooth(booth.getId(), booth.getCode(),
                zone == null ? null : zone.getId(),
                zone == null ? null : zone.getName(),
                zone == null ? null : zone.getPrice(),
                booth.getWidthM(), booth.getDepthM(), booth.getPosX(), booth.getPosY(), booth.getStatus());
    }
}
