package com.event.backend.modules.invoice.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.booking.repository.BookingRepository;
import com.event.backend.modules.booking.service.BookingAccess;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.invoice.dto.InvoiceView;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.invoice.repository.InvoiceSequenceRepository;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** ออกใบแจ้งหนี้ให้การจองที่อนุมัติและมีบูธแล้ว ผู้จัดงานจด VAT จะบวก VAT 7% จากราคาโซน */
@Service
@RequiredArgsConstructor
public class InvoiceService {

    public static final int PAYMENT_BUSINESS_DAY = 3;
    public static final BigDecimal VAT_RATE = new BigDecimal("7.00");

    private final BookingRepository bookingRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceSequenceRepository sequenceRepository;
    private final OrganizerProfileRepository profileRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** ผู้จัดงานออกเอง */
    @Transactional
    public InvoiceView issue(UUID organizerId, UUID bookingId) {
        Booking booking = BookingAccess.requireOwned(bookingRepository.findByIdForUpdate(bookingId), organizerId);
        LocalDateTime now = LocalDateTime.now(BackendApplication.TIME_ZONE);
        requireIssuable(booking);
        LocalDate endDate = booking.getEvent().getEndDate();
        if (endDate != null && endDate.isBefore(now.toLocalDate())) {
            throw new BusinessException(HttpStatus.CONFLICT, "ออกใบแจ้งหนี้ไม่ได้ งานจบไปแล้ว");
        }
        return view(create(booking, Invoice.IssuedBy.ORGANIZER, now));
    }

    /**
     * ออกให้อัตโนมัติถ้างานตั้งไว้ ใช้ตอนอนุมัติ (โหมด A) และตอนจัดสรรบูธ (โหมด B)
     * ผู้เรียกถือล็อกแถวการจองอยู่แล้ว และต้องตรวจสถานะการจองมาก่อน
     */
    public void autoIssue(Booking booking, LocalDateTime now) {
        if (booking.getEvent().getInvoiceMode() == Event.InvoiceMode.AUTO && booking.getBooth() != null) {
            create(booking, Invoice.IssuedBy.AUTO, now);
        }
    }

    /** ระบบออกให้เมื่อผู้จัดงานเลยกำหนด ผู้เรียกถือล็อกแถวการจองอยู่แล้ว */
    void issueOverdue(Booking booking, LocalDateTime now) {
        create(booking, Invoice.IssuedBy.OVERDUE, now);
    }

    private void requireIssuable(Booking booking) {
        if (booking.getStatus() != Booking.Status.AWAITING_PAYMENT) {
            throw new BusinessException(HttpStatus.CONFLICT, "ออกใบแจ้งหนี้ได้เฉพาะการจองที่อนุมัติแล้ว");
        }
        if (booking.getBooth() == null) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ยังไม่ได้จัดสรรบูธ ออกใบแจ้งหนี้ไม่ได้");
        }
        Event.Status eventStatus = booking.getEvent().getStatus();
        if (eventStatus != Event.Status.OPEN && eventStatus != Event.Status.CLOSED) {
            throw new BusinessException(HttpStatus.CONFLICT, "Event จบหรือถูกยกเลิกแล้ว ออกใบแจ้งหนี้ไม่ได้");
        }
        if (invoiceRepository.existsByBooking_Id(booking.getId())) {
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ออกใบแจ้งหนี้แล้ว");
        }
    }

    private Invoice create(Booking booking, Invoice.IssuedBy issuedBy, LocalDateTime now) {
        OrganizerProfile profile = profileRepository.findById(booking.getEvent().getOrganizer().getId())
                .orElse(null);
        boolean vat = profile != null && profile.isVatRegistered();
        BigDecimal subtotal = booking.getZone().getPrice();
        BigDecimal vatAmount = vat
                ? subtotal.multiply(VAT_RATE).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2);

        Invoice invoice = new Invoice();
        invoice.setNumber("INV-%d-%04d".formatted(now.getYear(), sequenceRepository.next(now.getYear())));
        invoice.setBooking(booking);
        invoice.setIssuedBy(issuedBy);
        invoice.setIssuedAt(now);
        invoice.setDueAt(BusinessDay.add(now, PAYMENT_BUSINESS_DAY));
        invoice.setSubtotal(subtotal);
        invoice.setVatRate(vat ? VAT_RATE : BigDecimal.ZERO.setScale(2));
        invoice.setVatAmount(vatAmount);
        invoice.setTotal(subtotal.add(vatAmount));
        invoice.setSellerVatRegistered(vat);
        invoice.setSellerTaxId(vat ? profile.getTaxId() : null);
        try {
            invoiceRepository.saveAndFlush(invoice);
        } catch (DataIntegrityViolationException raced) {
            // ตรวจซ้ำไว้แล้ว ที่มาถึงตรงนี้คือสองคำขอออกใบเดียวกันพร้อมกัน unique key ของการจองเป็นตัวตัดสิน
            throw new BusinessException(HttpStatus.CONFLICT, "การจองนี้ออกใบแจ้งหนี้แล้ว");
        }
        eventPublisher.publishEvent(InvoiceNotice.issued(invoice));
        return invoice;
    }

    private static InvoiceView view(Invoice invoice) {
        Booking booking = invoice.getBooking();
        return new InvoiceView(invoice.getId(), invoice.getNumber(), booking.getId(), booking.getEvent().getCode(),
                booking.getZone().getName(), booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getVendor().getDisplayName(), invoice.getIssuedBy(), invoice.getIssuedAt(),
                invoice.getDueAt(), invoice.getSubtotal(), invoice.getVatRate(), invoice.getVatAmount(),
                invoice.getTotal(), invoice.isSellerVatRegistered(), invoice.getSellerTaxId());
    }
}
