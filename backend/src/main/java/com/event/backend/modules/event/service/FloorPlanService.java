package com.event.backend.modules.event.service;

import java.time.LocalDate;
import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.repository.BoothHoldRepository;
import com.event.backend.modules.event.dto.FloorPlan;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * ผังบูธของงานที่เปิดรับจองและเผยแพร่ผังแล้ว โหมด A ทุกคนดูได้
 * โหมด B คนทั่วไปเห็นแค่โซน ตำแหน่งจึงให้เฉพาะผู้ค้าที่ login ใช้เลือกบูธที่อยากได้
 */
@Service
@RequiredArgsConstructor
public class FloorPlanService {

    private final EventRepository eventRepository;
    private final EventBoothRepository eventBoothRepository;
    private final BookingRepository bookingRepository;
    private final BoothHoldRepository boothHoldRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final Clock clock;

    /**
     * vendor = false คือมุมมองสาธารณะ ไม่มีข้อมูลส่วนตัว ใบแจ้งหนี้ หรือรายได้ งานโหมด B เห็นตำแหน่งบูธทั้งหมด
     * แต่สถานะ (state เป็น null) และชื่อร้านมีเฉพาะบูธที่ผู้จัดงานจัดสรรให้ผู้ค้าแล้ว
     */
    @Transactional(readOnly = true)
    public FloorPlan view(UUID eventId, boolean vendor) {
        Event event = eventRepository.findById(eventId)
                .filter(found -> EventAccess.bookable(found, LocalDate.now(clock)))
                .filter(found -> found.getLayoutPublishedAt() != null)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบผังที่เปิดให้ดู"));
        boolean hideUnallocated = !vendor && event.getBookingMode() == Event.BookingMode.MODE_B;
        Map<UUID, Booking> holding = bookingRepository.findByEvent_IdAndStatusIn(eventId, Booking.OPEN_STATUS)
                .stream()
                .filter(booking -> booking.getBooth() != null)
                .collect(Collectors.toMap(booking -> booking.getBooth().getId(), Function.identity()));
        Set<UUID> held = new HashSet<>(boothHoldRepository.findHeldBoothId(
                eventId, LocalDateTime.now(clock)));
        List<UUID> paidVendorId = holding.values().stream()
                .filter(booking -> booking.getStatus() == Booking.Status.PAID)
                .map(booking -> booking.getVendor().getId())
                .toList();
        Map<UUID, String> shopName = vendorProfileRepository.findByUser_IdIn(paidVendorId).stream()
                .collect(Collectors.toMap(profile -> profile.getUser().getId(), VendorProfile::getShopName));
        return new FloorPlan(eventId, eventBoothRepository.findByEvent_IdOrderByCode(eventId).stream()
                .map(booth -> view(booth, holding.get(booth.getId()), held.contains(booth.getId()), shopName, hideUnallocated))
                .toList());
    }

    private static FloorPlan.Booth view(EventBooth booth, Booking booking, boolean held,
                                        Map<UUID, String> shopName, boolean hideUnallocated) {
        EventZone zone = booth.getZone();
        FloorPlan.BoothState state;
        // โหมด B ที่ยังไม่จัดสรรบูธนี้ให้ใคร ไม่บอกว่าว่างหรือไม่ มุมมองสาธารณะเห็นแค่ตำแหน่งกับโซน
        if (booking != null) {
            state = booking.getStatus() == Booking.Status.PAID
                    ? FloorPlan.BoothState.BOOKED : FloorPlan.BoothState.RESERVED;
        } else if (hideUnallocated) {
            state = null;
        } else if (booth.getStatus() != EventBooth.Status.AVAILABLE || zone == null) {
            state = FloorPlan.BoothState.UNAVAILABLE;
        } else {
            state = held ? FloorPlan.BoothState.RESERVED : FloorPlan.BoothState.AVAILABLE;
        }
        return new FloorPlan.Booth(booth.getId(), booth.getCode(),
                zone == null ? null : zone.getId(),
                zone == null ? null : zone.getName(),
                zone == null ? null : zone.getPrice(),
                booth.getWidthM(), booth.getDepthM(), booth.getPosX(), booth.getPosY(), state,
                state == FloorPlan.BoothState.BOOKED ? shopName.get(booking.getVendor().getId()) : null);
    }
}
