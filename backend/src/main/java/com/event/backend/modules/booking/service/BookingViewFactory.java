package com.event.backend.modules.booking.service;

import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.entity.BookingPreferredBooth;
import com.event.backend.modules.booking.repository.BookingPreferredBoothRepository;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** สร้างมุมมองการจองสำหรับผู้จัดงาน ใช้ query รวมต่อหน้า ไม่ยิงทีละรายการ */
@Component
@RequiredArgsConstructor
public class BookingViewFactory {

    private final VendorProfileRepository vendorProfileRepository;
    private final BookingPreferredBoothRepository preferredBoothRepository;
    private final BookingRepository bookingRepository;

    public List<BookingView> of(List<Booking> bookingList, LocalDateTime now) {
        if (bookingList.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> shopName = shopNameOf(bookingList);
        Map<UUID, List<BookingPreferredBooth>> preferred = preferredBoothRepository
                .findByBooking_IdInOrderByPriority(bookingList.stream().map(Booking::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(item -> item.getBooking().getId()));
        Set<UUID> held = heldBoothOf(bookingList, preferred);
        return bookingList.stream()
                .map(booking -> view(booking, shopName.get(booking.getVendor().getId()),
                        preferred.getOrDefault(booking.getId(), List.of()), held, now))
                .toList();
    }

    private Map<UUID, String> shopNameOf(List<Booking> bookingList) {
        List<UUID> vendorId = bookingList.stream().map(booking -> booking.getVendor().getId()).distinct().toList();
        return vendorProfileRepository.findByUser_IdIn(vendorId).stream()
                .collect(Collectors.toMap(profile -> profile.getUser().getId(), VendorProfile::getShopName));
    }

    /** ดูเฉพาะบูธของการจองที่ยังไม่จัดสรร เพราะที่จัดสรรแล้วไม่มีความหมายว่าจัดให้ได้ */
    private Set<UUID> heldBoothOf(List<Booking> bookingList, Map<UUID, List<BookingPreferredBooth>> preferred) {
        Set<UUID> boothId = bookingList.stream()
                .filter(booking -> booking.getBooth() == null)
                .flatMap(booking -> preferred.getOrDefault(booking.getId(), List.of()).stream())
                .map(item -> item.getBooth().getId())
                .collect(Collectors.toSet());
        return boothId.isEmpty()
                ? Set.of()
                : new HashSet<>(bookingRepository.findBoothIdHeld(boothId, Booking.OPEN_STATUS));
    }

    private static BookingView view(Booking booking, String shopName, List<BookingPreferredBooth> preferred,
                                    Set<UUID> held, LocalDateTime now) {
        UserAccount vendor = booking.getVendor();
        LocalDateTime due = booking.reviewDueAt();
        return new BookingView(booking.getId(), booking.getStatus(),
                new BookingView.Vendor(shopName, vendor.getDisplayName(), vendor.getEmail(), vendor.getPhone()),
                booking.getProductCategory(), booking.getProductDetail(),
                booking.getZone().getId(), booking.getZone().getName(), booking.getZone().getPrice(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                preferred.stream().map(item -> preferredView(booking, item, held)).toList(),
                booking.getSubmittedAt(), due,
                booking.getStatus() == Booking.Status.PENDING_APPROVAL && now.isAfter(due),
                booking.getDecidedAt(), booking.getReason());
    }

    private static BookingView.PreferredBooth preferredView(Booking booking, BookingPreferredBooth item,
                                                            Set<UUID> held) {
        EventBooth booth = item.getBooth();
        boolean available = booking.getBooth() == null
                && booth.getStatus() == EventBooth.Status.AVAILABLE
                && !held.contains(booth.getId());
        return new BookingView.PreferredBooth(booth.getId(), booth.getCode(), available);
    }
}
