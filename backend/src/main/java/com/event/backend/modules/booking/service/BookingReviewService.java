package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.BookingDecision;
import com.event.backend.modules.booking.dto.BookingPage;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.service.EventAccess;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.entity.VendorProfile;
import com.event.backend.modules.user.repository.VendorProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BookingReviewService {

    private static final int MAX_SIZE = 100;
    // คำขอที่รอนานสุดขึ้นก่อน id เป็นตัวตัดสินเมื่อเวลาเท่ากัน
    private static final Sort OLDEST_FIRST = Sort.by("submittedAt", "id");

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final VendorProfileRepository vendorProfileRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public BookingPage list(UUID organizerId, UUID eventId, Booking.Status status, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        EventAccess.requireOwned(eventRepository.findWithOrganizerById(eventId), organizerId);
        Pageable pageable = PageRequest.of(page, size, OLDEST_FIRST);
        Page<Booking> found = status == null
                ? bookingRepository.findByEvent_Id(eventId, pageable)
                : bookingRepository.findByEvent_IdAndStatus(eventId, status, pageable);
        Map<UUID, String> shopName = shopNameOf(found.getContent());
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        return new BookingPage(
                found.getContent().stream()
                        .map(booking -> view(booking, shopName.get(booking.getVendor().getId()), now))
                        .toList(),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public BookingView decide(UUID organizerId, UUID bookingId, BookingDecision form) {
        boolean approve = form.decision() == BookingDecision.Decision.APPROVE;
        String reason = form.reason() == null || form.reason().isBlank() ? null : form.reason().strip();
        if (approve && reason != null) {
            throw new BusinessException("การอนุมัติไม่ต้องระบุเหตุผล");
        }
        if (!approve && reason == null) {
            throw new BusinessException("การปฏิเสธต้องระบุเหตุผล");
        }
        // ตอบ 404 เหมือนกันทั้งไม่พบและไม่ใช่เจ้าของงาน
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .filter(found -> found.getEvent().getOrganizer() != null
                        && organizerId.equals(found.getEvent().getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการจอง"));
        if (booking.getStatus() != Booking.Status.PENDING_APPROVAL) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ไม่ได้อยู่ระหว่างรอพิจารณา");
        }
        Event.Status eventStatus = booking.getEvent().getStatus();
        if (eventStatus != Event.Status.OPEN && eventStatus != Event.Status.CLOSED) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว พิจารณาการจองไม่ได้");
        }
        if (approve && booking.getVendor().getStatus() != UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.CONFLICT, "อนุมัติไม่ได้ บัญชีผู้ค้าถูกระงับอยู่");
        }
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        // ยังไม่มีขั้นตอนเปลี่ยน Event เป็น COMPLETED จึงต้องดูวันสิ้นสุดด้วย
        LocalDate endDate = booking.getEvent().getEndDate();
        if (approve && endDate != null && endDate.isBefore(now.toLocalDate())) {
            throw new BusinessException(HttpStatus.CONFLICT, "อนุมัติไม่ได้ งานจบไปแล้ว");
        }

        // บูธและโควตาคิดจากการจองที่ยังเปิดอยู่ การปฏิเสธจึงคืนให้ทันที
        booking.setStatus(approve ? Booking.Status.AWAITING_PAYMENT : Booking.Status.REJECTED);
        booking.setDecidedAt(now);
        booking.setReason(reason);
        bookingRepository.save(booking);
        eventPublisher.publishEvent(BookingNotice.of(
                approve ? BookingNotice.Type.APPROVED : BookingNotice.Type.REJECTED, booking));
        return view(booking, shopNameOf(List.of(booking)).get(booking.getVendor().getId()), now);
    }

    private Map<UUID, String> shopNameOf(List<Booking> bookingList) {
        List<UUID> vendorId = bookingList.stream().map(booking -> booking.getVendor().getId()).distinct().toList();
        return vendorProfileRepository.findByUser_IdIn(vendorId).stream()
                .collect(Collectors.toMap(profile -> profile.getUser().getId(), VendorProfile::getShopName));
    }

    private static BookingView view(Booking booking, String shopName, LocalDateTime now) {
        UserAccount vendor = booking.getVendor();
        LocalDateTime due = booking.reviewDueAt();
        return new BookingView(booking.getId(), booking.getStatus(),
                new BookingView.Vendor(shopName, vendor.getDisplayName(), vendor.getEmail(), vendor.getPhone()),
                booking.getProductCategory(), booking.getProductDetail(),
                booking.getZone().getName(), booking.getZone().getPrice(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getSubmittedAt(), due,
                booking.getStatus() == Booking.Status.PENDING_APPROVAL && now.isAfter(due),
                booking.getDecidedAt(), booking.getReason());
    }
}
