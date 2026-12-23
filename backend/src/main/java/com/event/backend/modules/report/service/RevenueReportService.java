package com.event.backend.modules.report.service;

import java.time.Clock;
import com.event.backend.common.exception.BusinessException;
import com.event.backend.modules.audit.service.AuditLogService;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.payment.repository.PaymentRepository;
import com.event.backend.modules.report.dto.RevenueReport;
import com.event.backend.modules.report.dto.RevenueReport.RevenueRow;
import com.event.backend.modules.takeover.repository.EventTakeoverRepository;
import com.event.backend.modules.takeover.service.TakeoverService;
import com.event.backend.modules.user.entity.UserAccount;
import com.event.backend.modules.user.repository.UserAccountRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * รายงานรายได้ของผู้จัดงาน (REQ.md 7.2) ผู้จัดงานได้ของตัวเองเท่านั้น ไม่รับ organizerId จากภายนอกนอกจากของตัวเอง
 * Admin ต้องระบุผู้จัดงานและได้เฉพาะงานที่ตนดูแลแทนอยู่ตอนนี้ (ผู้จัดงานยังถูกระงับ) ตรวจทุกครั้ง และลง Audit Log
 */
@Service
@RequiredArgsConstructor
public class RevenueReportService {

    public enum Period { DAY, MONTH, YEAR }

    private static final List<Booking.Status> BILLED = List.of(Booking.Status.AWAITING_PAYMENT, Booking.Status.PAID);
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final EntityManager entityManager;
    private final PaymentRepository paymentRepository;
    private final EventTakeoverRepository takeoverRepository;
    private final UserAccountRepository userAccountRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    @Transactional
    public RevenueReport build(UUID actorId, UUID organizerId, Period period, LocalDate date) {
        boolean admin = TakeoverService.isAdmin();
        UUID owner;
        List<UUID> eventIds = null;
        if (admin) {
            if (organizerId == null) {
                throw new BusinessException("Admin ต้องระบุ organizerId");
            }
            eventIds = takeoverRepository.findActiveEventIds(actorId, organizerId);
            if (eventIds.isEmpty()) {
                throw new BusinessException(HttpStatus.FORBIDDEN,
                        "ต้องดูแลงานของผู้จัดงานคนนี้แทนอยู่ และผู้จัดงานต้องยังถูกระงับ จึงดูรายงานได้");
            }
            owner = organizerId;
        } else {
            if (organizerId != null && !organizerId.equals(actorId)) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "ดูรายงานของผู้จัดงานคนอื่นไม่ได้");
            }
            owner = actorId;
        }
        UserAccount organizer = userAccountRepository.findById(owner)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ไม่พบผู้จัดงาน"));

        LocalDate day = date != null ? date : LocalDate.now(clock);
        LocalDateTime from = switch (period) {
            case DAY -> day.atStartOfDay();
            case MONTH -> day.withDayOfMonth(1).atStartOfDay();
            case YEAR -> day.withDayOfYear(1).atStartOfDay();
        };
        LocalDateTime until = switch (period) {
            case DAY -> from.plusDays(1);
            case MONTH -> from.plusMonths(1);
            case YEAR -> from.plusYears(1);
        };
        RevenueReport report = assemble(organizer, eventIds, from, until, label(period, day));
        if (admin) {
            auditLogService.recordReportExport(userAccountRepository.getReferenceById(actorId), owner,
                    "revenue " + report.periodLabel() + "; rows " + report.rows().size());
        }
        return report;
    }

    private RevenueReport assemble(UserAccount organizer, List<UUID> eventIds, LocalDateTime from,
                                   LocalDateTime until, String periodLabel) {
        // เฉพาะการจองที่ออกใบแจ้งหนี้แล้วและยังไม่ยกเลิก ยกเลิกหรือหมดอายุไม่นับเป็นรายได้หรือยอดค้าง
        // จัดเข้าช่วงด้วยวันที่ตรวจรับรองยอดล่าสุด ไม่มียอดใช้วันออกใบแจ้งหนี้ (สูตรเดียวกับ reference ใน row) กรองในฐานข้อมูล
        String reference = "coalesce((select max(p.reviewedAt) from Payment p where p.invoice = i "
                + "and p.status = :confirmed), i.issuedAt)";
        List<Invoice> invoices = entityManager.createQuery("select i from Invoice i join fetch i.booking b "
                        + "join fetch b.event e join fetch b.vendor v left join fetch b.booth bo "
                        + "left join fetch b.zone z where e.organizer.id = :organizerId and b.status in :billed "
                        + "and (:all = true or e.id in :eventIds) and " + reference + " >= :from and " + reference
                        + " < :until order by i.issuedAt, i.id", Invoice.class)
                .setParameter("confirmed", Payment.Status.CONFIRMED)
                .setParameter("from", from)
                .setParameter("until", until)
                .setParameter("organizerId", organizer.getId())
                .setParameter("billed", BILLED)
                .setParameter("all", eventIds == null)
                .setParameter("eventIds", eventIds == null ? List.of(UUID.randomUUID()) : eventIds)
                .getResultList();
        Map<UUID, List<Payment>> payments = invoices.isEmpty() ? Map.of()
                : paymentRepository.findByInvoiceIdIn(invoices.stream().map(Invoice::getId).toList()).stream()
                .collect(Collectors.groupingBy(payment -> payment.getInvoice().getId()));

        List<Row> rows = invoices.stream()
                .map(invoice -> row(invoice, payments.getOrDefault(invoice.getId(), List.of())))
                .sorted(Comparator.comparing(Row::reference))
                .toList();

        BigDecimal rent = ZERO;
        BigDecimal paid = ZERO;
        BigDecimal outstanding = ZERO;
        BigDecimal running = ZERO;
        java.util.ArrayList<RevenueRow> out = new java.util.ArrayList<>();
        for (Row row : rows) {
            running = running.add(row.paid());
            rent = rent.add(row.rent());
            paid = paid.add(row.paid());
            outstanding = outstanding.add(row.outstanding());
            out.add(new RevenueRow(row.eventName(), row.vendorName(), row.space(), row.rent(), row.paid(),
                    row.outstanding(), running, row.paidAt(), row.status()));
        }
        return new RevenueReport(organizer.getDisplayName(), periodLabel,
                LocalDateTime.now(clock), List.copyOf(out), rent, paid, outstanding);
    }

    /** reference คือวันที่ใช้จัดเข้าช่วง: วันที่ตรวจรับรองยอดล่าสุด ถ้ายังไม่มียอดใช้วันออกใบแจ้งหนี้ */
    private Row row(Invoice invoice, List<Payment> slips) {
        Booking booking = invoice.getBooking();
        List<Payment> confirmed = slips.stream().filter(slip -> slip.getStatus() == Payment.Status.CONFIRMED).toList();
        BigDecimal paid = confirmed.stream().map(slip -> slip.getVerifiedAmount() == null ? ZERO : slip.getVerifiedAmount())
                .reduce(ZERO, BigDecimal::add).min(invoice.getTotal()).setScale(2, java.math.RoundingMode.HALF_UP);
        LocalDateTime paidAt = confirmed.stream().map(Payment::getReviewedAt).filter(java.util.Objects::nonNull)
                .max(Comparator.naturalOrder()).orElse(null);
        BigDecimal rent = invoice.getTotal().setScale(2, java.math.RoundingMode.HALF_UP);
        BigDecimal outstanding = booking.getStatus() == Booking.Status.PAID ? ZERO : rent.subtract(paid).max(ZERO);
        boolean waiting = slips.stream().anyMatch(slip -> slip.getStatus() == Payment.Status.PENDING);
        boolean rejected = slips.stream().anyMatch(slip -> slip.getStatus() == Payment.Status.REJECTED);
        String status = booking.getStatus() == Booking.Status.PAID ? "ชำระแล้ว"
                : waiting ? "รอตรวจสลิป"
                : paid.signum() > 0 ? "ชำระบางส่วน"
                : rejected ? "สลิปถูกปฏิเสธ" : "รอชำระ";
        String space = booking.getBooth() != null ? booking.getBooth().getCode()
                : booking.getZone() != null ? "โซน " + booking.getZone().getName() : "-";
        return new Row(booking.getEvent().getName(), booking.getVendor().getDisplayName(), space, rent, paid,
                outstanding, paidAt, status, paidAt != null ? paidAt : invoice.getIssuedAt());
    }

    private record Row(String eventName, String vendorName, String space, BigDecimal rent, BigDecimal paid,
                       BigDecimal outstanding, LocalDateTime paidAt, String status, LocalDateTime reference) {
    }

    private static String label(Period period, LocalDate day) {
        return switch (period) {
            case DAY -> "รายวัน " + day;
            case MONTH -> "รายเดือน " + day.getYear() + "-" + String.format("%02d", day.getMonthValue());
            case YEAR -> "รายปี " + day.getYear();
        };
    }
}
