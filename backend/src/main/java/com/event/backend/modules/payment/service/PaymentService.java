package com.event.backend.modules.payment.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.storage.DocumentFileType;
import com.event.backend.common.storage.EncryptedFileStore;
import com.event.backend.common.storage.UploadPolicy;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.service.BookingCancellationService;
import com.event.backend.modules.checkin.service.CheckinToken;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.payment.dto.PaymentPage;
import com.event.backend.modules.payment.dto.PaymentVerify;
import com.event.backend.modules.payment.dto.PaymentView;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * ผู้ค้าส่งสลิปได้รวมไม่เกิน 3 ครั้งต่อใบแจ้งหนี้ ผู้จัดงานตรวจแล้วยืนยันหรือปฏิเสธ
 * ล็อกแถวการจองก่อนทุกครั้งที่เปลี่ยนสถานะการชำระเงิน เหมือนที่ผู้จัดงานตัดสินการจองและ job ยกเลิกทำ
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    static final String CANCEL_EXPIRED = "เลยกำหนดชำระเงิน";
    static final String CANCEL_ATTEMPT = "ส่งสลิปครบ 3 ครั้งแต่ไม่ผ่านการตรวจสอบ";
    static final String SLIP_KEY_ROOT = "payment-slip/";
    private static final int MAX_SLIP_MEGABYTE = 5;
    private static final int MAX_PAGE_SIZE = 100;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");
    private static final String NOT_FOUND = "ไม่พบรายการชำระเงิน";

    private final PaymentRepository paymentRepository;
    private final InvoiceRepository invoiceRepository;
    private final BookingRepository bookingRepository;
    private final UserAccountRepository userAccountRepository;
    private final EncryptedFileStore fileStore;
    private final ApplicationEventPublisher eventPublisher;
    private final BookingCancellationService cancellationService;
    private final TransactionOperations transaction;
    private final Clock clock;

    private record Submittable(Invoice invoice, Booking booking, List<Payment> history, LocalDateTime now) {
    }

    /**
     * ผู้ค้าส่งสลิป amount คือยอดที่โอน อัปโหลดไฟล์นอก transaction เพื่อไม่ให้ที่เก็บไฟล์ที่ช้าถือ lock การจองและ
     * connection ค้าง ตรวจเงื่อนไขก่อนอัปโหลดหนึ่งรอบ แล้วตรวจซ้ำใต้ lock ตอนบันทึก ไม่ผ่านให้ลบไฟล์ทิ้ง
     */
    public PaymentView submit(UUID vendorId, UUID invoiceId, BigDecimal amount, MultipartFile file) {
        requireValidAmount(amount);
        byte[] content = UploadPolicy.read(file, MAX_SLIP_MEGABYTE);
        DocumentFileType type = DocumentFileType.detect(content)
                .orElseThrow(() -> new BusinessException("รับเฉพาะไฟล์ JPG, PNG หรือ PDF"));

        transaction.execute(status -> requireSubmittable(vendorId, invoiceId));
        String key = "%s%s/%s.%s".formatted(SLIP_KEY_ROOT, invoiceId, UUID.randomUUID(), type.extension());
        fileStore.put(key, content);
        try {
            return transaction.execute(status -> record(vendorId, invoiceId, amount, key));
        } catch (DataIntegrityViolationException raced) {
            // ตรวจซ้ำไว้แล้ว ที่มาถึงตรงนี้คือสองคำขอส่งสลิปครั้งเดียวกันพร้อมกัน unique key เป็นตัวตัดสิน
            removeQuietly(key);
            throw new BusinessException(HttpStatus.CONFLICT, "มีการส่งสลิปพร้อมกัน กรุณาตรวจสถานะแล้วลองใหม่");
        } catch (RuntimeException failure) {
            removeQuietly(key);
            throw failure;
        }
    }

    private Submittable requireSubmittable(UUID vendorId, UUID invoiceId) {
        // อ่านแบบล็อกก่อน เพื่อไม่ให้การอ่านหลังล็อกการจองติด snapshot เก่า
        Invoice invoice = invoiceRepository.findByIdForShare(invoiceId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบใบแจ้งหนี้"));
        Booking booking = bookingRepository.findByIdForUpdate(invoice.getBooking().getId())
                .filter(found -> found.getVendor().getId().equals(vendorId))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบใบแจ้งหนี้"));
        LocalDateTime now = LocalDateTime.now(clock);
        requireAwaitingPayment(booking);

        List<Payment> history = paymentRepository.findByInvoice_IdOrderByAttemptNo(invoice.getId());
        if (history.stream().anyMatch(item -> item.getStatus() == Payment.Status.PENDING)) {
            throw new BusinessException(HttpStatus.CONFLICT, "มีสลิปที่รอผู้จัดงานตรวจอยู่แล้ว");
        }
        if (history.size() >= Payment.MAX_ATTEMPT) {
            throw new BusinessException(HttpStatus.CONFLICT, "ส่งสลิปครบ 3 ครั้งแล้ว");
        }
        if (now.isAfter(PaymentRules.payDueAt(invoice, history))) {
            throw new BusinessException(HttpStatus.CONFLICT, "เลยกำหนดชำระเงินแล้ว");
        }
        return new Submittable(invoice, booking, history, now);
    }

    private PaymentView record(UUID vendorId, UUID invoiceId, BigDecimal amount, String key) {
        Submittable ready = requireSubmittable(vendorId, invoiceId);
        Invoice invoice = ready.invoice();
        Booking booking = ready.booking();
        List<Payment> history = ready.history();
        Payment payment = new Payment();
        payment.setInvoice(invoice);
        payment.setAttemptNo(history.size() + 1);
        payment.setAmount(amount.setScale(2));
        payment.setSlipKey(key);
        payment.setSubmittedAt(ready.now());
        paymentRepository.saveAndFlush(payment);
        eventPublisher.publishEvent(PaymentNotice.submitted(booking, payment));
        List<Payment> all = new ArrayList<>(history);
        all.add(payment);
        return view(payment, invoice, booking, all);
    }

    /** ผู้จัดงานตรวจสลิป */
    @Transactional
    public PaymentView verify(UUID organizerId, UUID paymentId, PaymentVerify form) {
        boolean confirm = form.decision() == PaymentVerify.Decision.CONFIRM;
        String reason = form.reason() == null || form.reason().isBlank() ? null : form.reason().strip();
        if (confirm && reason != null) {
            throw new BusinessException("การยืนยันไม่ต้องระบุเหตุผล");
        }
        if (!confirm && reason == null) {
            throw new BusinessException("การปฏิเสธต้องระบุเหตุผล");
        }

        // ล็อกสลิปก่อนแล้วจึงล็อกการจอง ตรงข้ามกับตอนส่งสลิปที่ล็อกการจองแล้วเพิ่มแถวใหม่ จึงไม่ติดกันเป็นวงจร
        // เพราะตอนส่งไม่เคยขอล็อกแถวสลิปเดิม สลิปที่ตรวจแล้วไม่เปลี่ยนอีก จึงอ่านสลิปอื่นของใบนี้ได้โดยไม่ต้องล็อก
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND));
        Invoice invoice = payment.getInvoice();
        Booking booking = bookingRepository.findByIdForUpdate(invoice.getBooking().getId())
                .filter(found -> found.getEvent().getOrganizer() != null
                        && organizerId.equals(found.getEvent().getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, NOT_FOUND));
        if (payment.getStatus() != Payment.Status.PENDING) {
            throw new BusinessException(HttpStatus.CONFLICT, "สลิปนี้ตรวจแล้ว");
        }
        requireAwaitingPayment(booking);

        LocalDateTime now = LocalDateTime.now(clock);
        List<Payment> history = paymentRepository.findByInvoice_IdOrderByAttemptNo(invoice.getId());
        BigDecimal paidBefore = PaymentRules.paid(history);
        BigDecimal verified = form.verifiedAmount() == null
                ? (confirm ? payment.getAmount() : BigDecimal.ZERO.setScale(2))
                : form.verifiedAmount().setScale(2);
        if (verified.compareTo(payment.getAmount()) > 0) {
            throw new BusinessException("ยอดที่รับรองต้องไม่เกินยอดที่ผู้ค้าระบุ " + payment.getAmount().toPlainString()
                    + " บาท");
        }
        boolean covered = paidBefore.add(verified).compareTo(invoice.getTotal()) >= 0;
        if (confirm && !covered) {
            throw new BusinessException("ยอดที่รับรองรวม " + paidBefore.add(verified).toPlainString()
                    + " บาท ยังไม่ครบยอดใบแจ้งหนี้ " + invoice.getTotal().toPlainString()
                    + " บาท ให้ปฏิเสธและระบุยอดที่ขาด");
        }
        if (!confirm && covered) {
            throw new BusinessException("ยอดที่รับรองครบยอดใบแจ้งหนี้แล้ว ให้ยืนยันแทนการปฏิเสธ");
        }

        // โอนเกินยอดที่ค้าง: รับรองเท่าที่ต้องจ่ายจริง ส่วนเกินคืนเป็นรายการคืนเงินของมันเอง
        BigDecimal owed = invoice.getTotal().subtract(paidBefore);
        BigDecimal excess = confirm && verified.compareTo(owed) > 0 ? verified.subtract(owed) : BigDecimal.ZERO;
        payment.setVerifiedAmount(excess.signum() > 0 ? owed : verified);
        payment.setReviewedAt(now);
        UserAccount organizer = userAccountRepository.getReferenceById(organizerId);
        payment.setReviewedBy(organizer);
        if (confirm) {
            payment.setStatus(Payment.Status.CONFIRMED);
            booking.setStatus(Booking.Status.PAID);
            String checkinToken = CheckinToken.generate();
            booking.setCheckinTokenHash(CheckinToken.hash(checkinToken));
            bookingRepository.save(booking);
            paymentRepository.save(payment);
            Refund refund = excess.signum() > 0
                    ? cancellationService.refundOverpayment(booking, excess, organizer, now) : null;
            eventPublisher.publishEvent(PaymentNotice.confirmed(booking, payment, checkinToken, refund));
        } else {
            payment.setStatus(Payment.Status.REJECTED);
            payment.setRejectReason(reason);
            paymentRepository.save(payment);
            if (payment.getAttemptNo() >= Payment.MAX_ATTEMPT) {
                cancelUnpaid(booking, CANCEL_ATTEMPT, "เหตุผลที่สลิปล่าสุดไม่ผ่าน: " + reason);
            } else {
                eventPublisher.publishEvent(PaymentNotice.rejected(booking, payment,
                        invoice.getTotal().subtract(paidBefore.add(verified)),
                        PaymentRules.payDueAt(invoice, withUpdated(history, payment))));
            }
        }
        return view(payment, invoice, booking, withUpdated(history, payment));
    }

    /** สลิปทั้งหมดของงานที่ผู้จัดงานเป็นเจ้าของ status เป็น null คือทุกสถานะ */
    @Transactional(readOnly = true)
    public PaymentPage list(UUID organizerId, Payment.Status status, int page, int size) {
        Pageable pageable = pageable(page, size);
        return toPage(paymentRepository.findByOrganizer(organizerId, status, pageable), page, size);
    }

    /** สลิปของงานเดียวที่ผู้จัดงานเป็นเจ้าของ ไม่ใช่เจ้าของได้ผลว่าง */
    @Transactional(readOnly = true)
    public PaymentPage listOfEvent(UUID organizerId, UUID eventId, Payment.Status status, int page, int size) {
        Pageable pageable = pageable(page, size);
        return toPage(paymentRepository.findByOrganizerAndEvent(organizerId, eventId, status, pageable), page, size);
    }

    /** สลิปทั้งหมดของผู้ค้าเอง ใช้ติดตามผลและดูเหตุผลที่ถูกปฏิเสธ */
    @Transactional(readOnly = true)
    public PaymentPage listOfVendor(UUID vendorId, int page, int size) {
        Pageable pageable = pageable(page, size);
        return toPage(paymentRepository.findByVendor(vendorId, pageable), page, size);
    }

    private static Pageable pageable(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_PAGE_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        return PageRequest.of(page, size);
    }

    private PaymentPage toPage(Page<Payment> found, int page, int size) {
        Map<UUID, List<Payment>> historyOf = paymentRepository
                .findByInvoiceIdIn(found.getContent().stream().map(item -> item.getInvoice().getId()).distinct().toList())
                .stream().collect(Collectors.groupingBy(item -> item.getInvoice().getId()));
        List<PaymentView> itemList = found.getContent().stream()
                .map(item -> view(item, item.getInvoice(), item.getInvoice().getBooking(),
                        historyOf.get(item.getInvoice().getId())))
                .toList();
        return new PaymentPage(itemList, page, size, found.getTotalElements(), found.getTotalPages());
    }

    /**
     * ยกเลิกการจองที่ยังไม่ได้ชำระ บูธและสิทธิ์จองของผู้ค้าว่างทันที เพราะสถานะ CANCELLED ไม่นับเป็นการจองที่เปิดอยู่
     * ผู้เรียกถือล็อกแถวการจองอยู่แล้ว และต้องตรวจมาแล้วว่าไม่มีสลิปรอตรวจ
     */
    /** เลยกำหนดชำระเงินและไม่มีสลิปรอตรวจ เป็นสถานะหมดอายุ ไม่ใช่ยกเลิก (REQ-40) ผู้เรียกถือล็อกแถวการจองแล้ว */
    void expireUnpaid(Booking booking, Refund refund) {
        booking.setStatus(Booking.Status.EXPIRED);
        booking.setReason(CANCEL_EXPIRED);
        bookingRepository.save(booking);
        eventPublisher.publishEvent(PaymentNotice.expired(booking, refund));
    }

    void cancelUnpaid(Booking booking, String reason, String detail) {
        booking.setStatus(Booking.Status.CANCELLED);
        booking.setReason(reason);
        bookingRepository.save(booking);
        eventPublisher.publishEvent(PaymentNotice.cancelled(booking, detail));
    }

    private static void requireValidAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new BusinessException("ยอดที่โอนต้องมากกว่า 0");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("ยอดที่โอนต้องไม่เกิน 2 ตำแหน่งทศนิยม");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new BusinessException("ยอดที่โอนมากเกินไป");
        }
    }

    private static void requireAwaitingPayment(Booking booking) {
        if (booking.getStatus() == Booking.Status.PAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ชำระเงินแล้ว");
        }
        if (booking.getStatus() != Booking.Status.AWAITING_PAYMENT) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ไม่ได้อยู่ในสถานะรอชำระเงิน");
        }
        if (!PaymentRules.PAYABLE.contains(booking.getEvent().getStatus())) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว");
        }
    }

    private void removeQuietly(String key) {
        try {
            fileStore.delete(key);
        } catch (BusinessException failure) {
            // ไฟล์ที่ลบไม่ได้ค้างไว้ได้ ไม่มีแถวชี้ถึงและเข้ารหัสไว้ ห้ามให้การลบไปบดบังข้อผิดพลาดจริง
            log.warn("Could not remove unattached payment slip {}", key);
        }
    }

    private static List<Payment> withUpdated(List<Payment> history, Payment updated) {
        List<Payment> all = new ArrayList<>(history.stream().filter(item -> !item.getId().equals(updated.getId())).toList());
        all.add(updated);
        return all;
    }

    private static PaymentView view(Payment payment, Invoice invoice, Booking booking,
                                    Collection<Payment> history) {
        boolean open = booking.getStatus() == Booking.Status.AWAITING_PAYMENT;
        return new PaymentView(payment.getId(), invoice.getId(), invoice.getNumber(), booking.getId(),
                booking.getEvent().getCode(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getVendor().getDisplayName(), payment.getAttemptNo(), payment.getAmount(),
                payment.getVerifiedAmount(), payment.getStatus(), payment.getSubmittedAt(),
                payment.getReviewedAt(), payment.getRejectReason(), invoice.getTotal(),
                PaymentRules.paid(history), PaymentRules.remaining(invoice, history),
                open ? PaymentRules.payDueAt(invoice, history) : null, booking.getStatus());
    }
}
