package com.event.backend.modules.event.service;

import java.time.Clock;
import java.time.LocalDate;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.dto.PublicVendor;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import com.event.backend.modules.user.service.ShopImageService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** ผู้เยี่ยมชมค้นหาร้านในงานจากชื่อร้านหรือประเภทสินค้า เห็นเฉพาะร้านที่ชำระเงินแล้ว */
@Service
@RequiredArgsConstructor
public class PublicVendorSearchService {

    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final ShopImageService shopImageService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<PublicVendor> search(UUID eventId, String keyword) {
        // เงื่อนไขเดียวกับผังสาธารณะ งานที่ยังไม่เปิดรับจองหรือยังไม่เผยแพร่ผังต้องตอบเหมือนไม่มีอยู่
        eventRepository.findById(eventId)
                .filter(found -> EventAccess.bookable(found, LocalDate.now(clock)))
                .filter(found -> found.getLayoutPublishedAt() != null)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบงานที่เปิดให้ดู"));
        List<Booking> paid = bookingRepository.findAttendance(eventId, Booking.Status.PAID).stream()
                .filter(booking -> booking.getBooth() != null)
                .toList();
        Map<UUID, VendorProfile> profile = vendorProfileRepository
                .findByUser_IdIn(paid.stream().map(booking -> booking.getVendor().getId()).toList()).stream()
                .collect(Collectors.toMap(found -> found.getUser().getId(), Function.identity()));
        String wanted = keyword == null || keyword.isBlank() ? null : keyword.strip().toLowerCase(Locale.ROOT);
        return paid.stream()
                .filter(booking -> profile.containsKey(booking.getVendor().getId()))
                .filter(booking -> wanted == null
                        || matches(profile.get(booking.getVendor().getId()).getShopName(), wanted)
                        || matches(booking.getProductCategory(), wanted))
                .map(booking -> view(booking, profile.get(booking.getVendor().getId())))
                .toList();
    }

    private PublicVendor view(Booking booking, VendorProfile profile) {
        EventBooth booth = booking.getBooth();
        EventZone zone = booth.getZone();
        return new PublicVendor(profile.getShopName(), booking.getProductCategory(), profile.getDescription(),
                shopImageService.url(profile.getImageKey()), booth.getId(), booth.getCode(),
                zone == null ? null : zone.getId(), zone == null ? null : zone.getName(),
                booth.getPosX(), booth.getPosY(), booth.getWidthM(), booth.getDepthM());
    }

    private static boolean matches(String text, String wanted) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(wanted);
    }
}
