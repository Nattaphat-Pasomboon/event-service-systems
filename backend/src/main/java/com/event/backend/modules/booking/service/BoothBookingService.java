package com.event.backend.modules.booking.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.dto.BookingSubmit;
import com.event.backend.modules.booking.dto.BookingView;
import com.event.backend.modules.booking.dto.BoothHoldView;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.entity.BoothHold;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.repository.BoothHoldRepository;
import com.event.backend.modules.event.dto.CancellationPolicyRule;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.repository.EventBoothRepository;
import com.event.backend.modules.event.repository.EventCancellationRuleRepository;
import com.event.backend.modules.event.repository.EventRepository;
import com.event.backend.modules.event.service.EventAccess;
import com.event.backend.modules.penalty.service.BookingEligibility;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * จองบูธโหมด A สองขั้น: ล็อกบูธ 15 นาที แล้วกรอกข้อมูลสินค้าส่งคำขอ
 * ทั้งสองขั้นล็อกแถว Event ก่อน คนที่แย่งบูธเดียวกันจึงเข้าทีละคน และใช้ READ_COMMITTED ให้เห็นของคนก่อนหน้า
 */
@Service
@RequiredArgsConstructor
public class BoothBookingService {

    private final EventRepository eventRepository;
    private final EventBoothRepository eventBoothRepository;
    private final EventCancellationRuleRepository eventCancellationRuleRepository;
    private final BookingRepository bookingRepository;
    private final BoothHoldRepository boothHoldRepository;
    private final UserAccountRepository userAccountRepository;
    private final BookingEligibility eligibility;
    private final BookingViewFactory viewFactory;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BoothHoldView hold(UUID vendorId, UUID eventId, UUID boothId) {
        Event event = requireOpenForBooth(eventId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        UserAccount vendor = requireVendorCanBook(vendorId, eventId, now);
        EventBooth booth = requireFreeBooth(eventId, boothId);

        BoothHold holder = boothHoldRepository.findByBooth_Id(boothId).orElse(null);
        if (holder != null && holder.activeAt(now)) {
            if (!holder.getVendor().getId().equals(vendorId)) {
                throw new BusinessException(HttpStatus.CONFLICT, "บูธนี้มีผู้ค้ารายอื่นกำลังทำรายการอยู่");
            }
            // กดบูธเดิมซ้ำไม่ต่อเวลา ไม่งั้นถือบูธไว้ได้ไม่จำกัด
            return view(holder);
        }
        if (holder != null) {
            remove(holder);
        }
        BoothHold previous = boothHoldRepository.findByEvent_IdAndVendor_Id(eventId, vendorId).orElse(null);
        if (previous != null) {
            // เปลี่ยนบูธต้องยกเลิกของเดิมเอง ที่หมดเวลาแล้วถือว่าไม่มี
            if (previous.activeAt(now)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "คุณล็อกบูธ " + previous.getBooth().getCode() + " อยู่ กรุณายกเลิกก่อนเลือกบูธใหม่");
            }
            remove(previous);
        }
        BoothHold hold = new BoothHold();
        hold.setEvent(event);
        hold.setBooth(booth);
        hold.setVendor(vendor);
        hold.setExpiresAt(now.plus(BoothHold.DURATION));
        boothHoldRepository.save(hold);
        return view(hold);
    }

    /** บูธที่ผู้ค้าล็อกอยู่ในงานนี้ ให้หน้าเว็บกลับมาทำต่อได้หลังโหลดใหม่ null คือไม่ได้ล็อกหรือหมดเวลาแล้ว */
    @Transactional(readOnly = true)
    public BoothHoldView current(UUID vendorId, UUID eventId) {
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        return boothHoldRepository.findByEvent_IdAndVendor_Id(eventId, vendorId)
                .filter(hold -> hold.activeAt(now))
                .map(this::view)
                .orElse(null);
    }

    /** ผู้ค้าปล่อยบูธที่ล็อกไว้เอง ใช้ได้แม้งานปิดรับจองไปแล้ว */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void release(UUID vendorId, UUID holdId) {
        UUID eventId = requireOwnHoldEventId(vendorId, holdId);
        // ล็อก Event เหมือน submit ไม่ให้ยกเลิกกับส่งคำขอทำพร้อมกัน
        eventRepository.findByIdForUpdate(eventId);
        BoothHold hold = boothHoldRepository.findById(holdId).orElseThrow(BoothBookingService::holdNotFound);
        boothHoldRepository.delete(hold);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView submit(UUID vendorId, UUID holdId, BookingSubmit form) {
        UUID eventId = requireOwnHoldEventId(vendorId, holdId);
        Event event = requireOpenForBooth(eventId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        UserAccount vendor = requireVendorCanBook(vendorId, eventId, now);
        // อ่านหลังได้ล็อกแล้ว ระหว่างรอผู้ค้ารายอื่นอาจแทนที่แถวที่หมดเวลาไปแล้ว
        BoothHold hold = boothHoldRepository.findById(holdId)
                .filter(found -> found.activeAt(now))
                .orElseThrow(() -> new BusinessException(HttpStatus.CONFLICT,
                        "หมดเวลาล็อกบูธแล้ว กรุณาเลือกบูธใหม่"));
        EventBooth booth = requireFreeBooth(eventId, hold.getBooth().getId());

        Booking booking = new Booking();
        booking.setEvent(event);
        booking.setVendor(vendor);
        booking.setZone(booth.getZone());
        booking.setBooth(booth);
        booking.setProductCategory(form.productCategory().strip());
        booking.setProductDetail(form.productDetail() == null || form.productDetail().isBlank()
                ? null : form.productDetail().strip());
        booking.setSubmittedAt(now);
        bookingRepository.save(booking);
        boothHoldRepository.delete(hold);
        return viewFactory.of(List.of(booking), now).get(0);
    }

    private UUID requireOwnHoldEventId(UUID vendorId, UUID holdId) {
        return boothHoldRepository.findEventId(holdId, vendorId).orElseThrow(BoothBookingService::holdNotFound);
    }

    private static BusinessException holdNotFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบการล็อกบูธ กรุณาเลือกบูธใหม่");
    }

    /** เปิดรับจอง เป็นโหมด A และเผยแพร่ผังแล้ว */
    private Event requireOpenForBooth(UUID eventId) {
        Event event = eventRepository.findByIdForUpdate(eventId)
                .filter(EventAccess::bookable)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบ Event ที่เปิดรับจอง"));
        if (event.getBookingMode() != Event.BookingMode.MODE_A) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event นี้จองแบบเลือกโซน เลือกบูธเองไม่ได้");
        }
        if (event.getLayoutPublishedAt() == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "ผู้จัดงานยังไม่เผยแพร่ผัง ยังจองไม่ได้");
        }
        return event;
    }

    private UserAccount requireVendorCanBook(UUID vendorId, UUID eventId, LocalDateTime now) {
        // ล็อกแถวบัญชี การระงับที่เกิดพร้อมกันจึงแทรกกลางการจองไม่ได้
        UserAccount vendor = userAccountRepository.findByIdForUpdate(vendorId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบัญชีผู้ใช้"));
        if (vendor.getStatus() != UserAccount.Status.ACTIVE) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "บัญชีถูกระงับ จองบูธไม่ได้");
        }
        eligibility.requireCanBook(vendorId, now);
        if (bookingRepository.existsByEvent_IdAndVendor_IdAndStatusIn(eventId, vendorId, Booking.OPEN_STATUS)) {
            throw new BusinessException(HttpStatus.CONFLICT, "คุณมีการจองในงานนี้แล้ว จองได้ 1 บูธต่อ 1 งาน");
        }
        return vendor;
    }

    private EventBooth requireFreeBooth(UUID eventId, UUID boothId) {
        EventBooth booth = eventBoothRepository.findByIdAndEvent_Id(boothId, eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบบูธ"));
        if (booth.getStatus() != EventBooth.Status.AVAILABLE || booth.getZone() == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "บูธนี้ไม่เปิดให้จอง");
        }
        if (bookingRepository.existsByBooth_IdAndStatusIn(boothId, Booking.OPEN_STATUS)) {
            throw new BusinessException(HttpStatus.CONFLICT, "บูธนี้ถูกจองแล้ว");
        }
        return booth;
    }

    /** ลบทันที ไม่งั้น Hibernate จะ insert แถวใหม่ก่อนแล้วชน unique key */
    private void remove(BoothHold hold) {
        boothHoldRepository.delete(hold);
        boothHoldRepository.flush();
    }

    private BoothHoldView view(BoothHold hold) {
        EventBooth booth = hold.getBooth();
        List<CancellationPolicyRule> policy = eventCancellationRuleRepository
                .findByEvent_IdOrderByDaysBeforeDesc(hold.getEvent().getId()).stream()
                .map(rule -> new CancellationPolicyRule(rule.getDaysBefore(), rule.getRefundPercent()))
                .toList();
        return new BoothHoldView(hold.getId(), booth.getId(), booth.getCode(), booth.getZone().getName(),
                booth.getZone().getPrice(), hold.getExpiresAt(), policy);
    }
}
