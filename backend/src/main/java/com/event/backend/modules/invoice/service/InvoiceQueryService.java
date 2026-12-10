package com.event.backend.modules.invoice.service;

import com.event.backend.BackendApplication;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.invoice.dto.InvoiceDetail;
import com.event.backend.modules.invoice.dto.InvoicePage;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.invoice.entity.OrganizerProfile;
import com.event.backend.modules.invoice.repository.InvoiceRepository;
import com.event.backend.modules.invoice.repository.OrganizerProfileRepository;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.payment.service.PaymentRules;
import com.event.backend.modules.user.entity.UserAccount;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** อ่านใบแจ้งหนี้พร้อมยอดค้างและช่องทางโอน ช่องทางใช้ของโปรไฟล์ผู้จัดงานล่าสุดเสมอ */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InvoiceQueryService {

    private static final int MAX_SIZE = 100;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "issuedAt", "number");

    private final InvoiceRepository invoiceRepository;
    private final PaymentRepository paymentRepository;
    private final OrganizerProfileRepository profileRepository;

    /** เห็นได้เฉพาะผู้ค้าเจ้าของการจองและผู้จัดงานเจ้าของงาน คนอื่นตอบเหมือนไม่มีอยู่ */
    public InvoiceDetail get(UUID userId, UUID invoiceId) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .filter(found -> userId.equals(found.getBooking().getVendor().getId())
                        || userId.equals(found.getBooking().getEvent().getOrganizer().getId()))
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบใบแจ้งหนี้"));
        return detail(List.of(invoice)).getFirst();
    }

    public InvoicePage listOfVendor(UUID vendorId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessException("page ต้องไม่ติดลบ และ size ต้องอยู่ระหว่าง 1 ถึง " + MAX_SIZE);
        }
        // Spring Data JPA โยน error (กลายเป็น 500) เมื่อ offset เกินช่วงของ int
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BusinessException("page มีค่ามากเกินไป");
        }
        Page<Invoice> found = invoiceRepository.findByBooking_Vendor_Id(vendorId,
                PageRequest.of(page, size, NEWEST_FIRST));
        return new InvoicePage(detail(found.getContent()), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    private List<InvoiceDetail> detail(List<Invoice> invoiceList) {
        if (invoiceList.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<Payment>> paymentOf = paymentRepository
                .findByBookingIdIn(invoiceList.stream().map(invoice -> invoice.getBooking().getId()).toList())
                .stream()
                .collect(Collectors.groupingBy(payment -> payment.getInvoice().getId()));
        Map<UUID, OrganizerProfile> profileOf = profileRepository
                .findAllById(invoiceList.stream()
                        .map(invoice -> invoice.getBooking().getEvent().getOrganizer().getId())
                        .distinct()
                        .toList())
                .stream()
                .collect(Collectors.toMap(OrganizerProfile::getUserId, profile -> profile));
        return invoiceList.stream()
                .map(invoice -> view(invoice, paymentOf.getOrDefault(invoice.getId(), List.of()),
                        profileOf.get(invoice.getBooking().getEvent().getOrganizer().getId())))
                .toList();
    }

    private static InvoiceDetail view(Invoice invoice, List<Payment> paymentList, OrganizerProfile profile) {
        Booking booking = invoice.getBooking();
        BigDecimal remaining = PaymentRules.remaining(invoice, paymentList);
        InvoiceDetail.InvoiceState state = state(booking, paymentList);
        LocalDateTime dueAt = PaymentRules.payDueAt(invoice, paymentList);
        return new InvoiceDetail(invoice.getId(), invoice.getNumber(), booking.getId(), booking.getEvent().getCode(),
                booking.getEvent().getName(), booking.getZone().getName(),
                booking.getBooth() == null ? null : booking.getBooth().getCode(),
                booking.getVendor().getDisplayName(), booking.getEvent().getOrganizer().getDisplayName(),
                invoice.isSellerVatRegistered(), invoice.getSellerTaxId(), invoice.getIssuedAt(),
                dueAt, invoice.getSubtotal(), invoice.getVatRate(),
                invoice.getVatAmount(), invoice.getTotal(), PaymentRules.paid(paymentList), remaining, state,
                state == InvoiceDetail.InvoiceState.UNPAID && remaining.signum() > 0
                        && acceptsSlip(booking, paymentList, dueAt) ? channel(profile, remaining) : null);
    }

    private static InvoiceDetail.InvoiceState state(Booking booking, List<Payment> paymentList) {
        if (booking.getStatus() == Booking.Status.PAID) {
            return InvoiceDetail.InvoiceState.PAID;
        }
        if (booking.getStatus() != Booking.Status.AWAITING_PAYMENT) {
            return InvoiceDetail.InvoiceState.CANCELLED;
        }
        return paymentList.stream().anyMatch(payment -> payment.getStatus() == Payment.Status.PENDING)
                ? InvoiceDetail.InvoiceState.PENDING_REVIEW : InvoiceDetail.InvoiceState.UNPAID;
    }

    /** เงื่อนไขเดียวกับตอนส่งสลิป ไม่บอกบัญชีให้โอนถ้าโอนแล้วจะแนบสลิปไม่ได้ */
    private static boolean acceptsSlip(Booking booking, List<Payment> paymentList, LocalDateTime dueAt) {
        return PaymentRules.PAYABLE.contains(booking.getEvent().getStatus())
                && booking.getVendor().getStatus() == UserAccount.Status.ACTIVE
                && paymentList.size() < Payment.MAX_ATTEMPT
                && !LocalDateTime.now(BackendApplication.TIME_ZONE).isAfter(dueAt);
    }

    private static InvoiceDetail.PaymentChannel channel(OrganizerProfile profile, BigDecimal amount) {
        if (profile == null || !profile.canReceivePayment()) {
            return null;
        }
        return new InvoiceDetail.PaymentChannel(
                profile.hasBankAccount() ? new InvoiceDetail.Bank(profile.getBankName(),
                        profile.getBankAccountName(), profile.getBankAccountNumber()) : null,
                profile.getPromptPayId() == null ? null : new InvoiceDetail.PromptPay(profile.getPromptPayId(),
                        PromptPayQr.payload(profile.getPromptPayId(), amount)));
    }
}
