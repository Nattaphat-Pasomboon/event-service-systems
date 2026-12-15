package com.event.backend.modules.booking.entity;

import com.event.backend.common.time.BusinessDay;
import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.event.entity.EventBooth;
import com.event.backend.modules.event.entity.EventZone;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "booking")
@Getter
@Setter
@NoArgsConstructor
public class Booking {

    /** EXPIRED คือเลยกำหนดชำระเงินโดยไม่มีสลิปรอตรวจ ส่วนยกเลิกด้วยเหตุอื่นเป็น CANCELLED */
    public enum Status { PENDING_APPROVAL, AWAITING_PAYMENT, PAID, REJECTED, CANCELLED, EXPIRED }

    /** สถานะการเข้าร่วมของการจองที่ชำระแล้ว null คือยังไม่ตัดสิน EXCUSED คือไม่มาแต่ไม่นับโทษ */
    public enum Attendance { ATTENDED, NO_SHOW, EXCUSED }

    /** สถานะที่ยังถือบูธและสิทธิ์จองของผู้ค้าไว้ */
    public static final List<Status> OPEN_STATUS =
            List.of(Status.PENDING_APPROVAL, Status.AWAITING_PAYMENT, Status.PAID);

    public static final int REVIEW_BUSINESS_DAY = 2;
    private static final int GRACE_BUSINESS_DAY = 1;
    public static final int INVOICE_BUSINESS_DAY = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vendor_id", nullable = false)
    private UserAccount vendor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "zone_id", nullable = false)
    private EventZone zone;

    /** null ในโหมด B ที่ยังไม่ได้จัดสรรบูธ */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booth_id")
    private EventBooth booth;

    @Column(name = "product_category", nullable = false, length = 100)
    private String productCategory;

    @Column(name = "product_detail", columnDefinition = "text")
    private String productDetail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING_APPROVAL;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "warning_failed_at")
    private LocalDateTime warningFailedAt;

    @Column(name = "reminded_at")
    private LocalDateTime remindedAt;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    /** เวลาที่จัดสรรบูธ มีเฉพาะโหมด B */
    @Column(name = "allocated_at")
    private LocalDateTime allocatedAt;

    @Column(name = "invoice_reminded_at")
    private LocalDateTime invoiceRemindedAt;

    @Column(name = "invoice_warning_failed_at")
    private LocalDateTime invoiceWarningFailedAt;

    @Column(length = 500)
    private String reason;

    /** SHA-256 ของรหัส QR เช็คอิน สร้างตอนยืนยันชำระเงิน */
    @Column(name = "checkin_token_hash", length = 64)
    private String checkinTokenHash;

    @Column(name = "checked_in_at")
    private LocalDateTime checkedInAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "checked_in_by")
    private UserAccount checkedInBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "attendance_status")
    private Attendance attendanceStatus;

    /** เวลาที่มาร์ค NO_SHOW มีเมื่อ attendanceStatus เป็น NO_SHOW เท่านั้น */
    @Column(name = "no_show_at")
    private LocalDateTime noShowAt;

    /** ผู้จัดงานต้องออกใบแจ้งหนี้ภายในเวลานี้ นับจากวันที่การจองพร้อมเรียกเก็บ (A: อนุมัติ, B: จัดสรรบูธ) */
    public LocalDateTime invoiceDueAt() {
        return BusinessDay.add(allocatedAt != null ? allocatedAt : decidedAt, INVOICE_BUSINESS_DAY);
    }

    /** ระบบออกใบแจ้งหนี้ให้ได้หลังเวลานี้ ใช้เมื่อเตือนแล้วเท่านั้น เทียบกับกำหนดด้วยเหมือน autoCancelAt */
    public LocalDateTime invoiceAutoIssueAt() {
        LocalDateTime afterDue = BusinessDay.add(invoiceDueAt(), GRACE_BUSINESS_DAY);
        LocalDateTime afterReminder = BusinessDay.add(invoiceRemindedAt, GRACE_BUSINESS_DAY);
        return afterDue.isAfter(afterReminder) ? afterDue : afterReminder;
    }

    public LocalDateTime reviewDueAt() {
        return BusinessDay.add(submittedAt, REVIEW_BUSINESS_DAY);
    }

    /**
     * ยกเลิกอัตโนมัติได้หลังเวลานี้ ใช้เมื่อเตือนแล้วเท่านั้น
     * เทียบกับกำหนดพิจารณาด้วย ไม่ให้การเตือนช่วงวันหยุดกินวันผ่อนผันไป
     */
    public LocalDateTime autoCancelAt() {
        LocalDateTime afterDue = BusinessDay.add(reviewDueAt(), GRACE_BUSINESS_DAY);
        LocalDateTime afterReminder = BusinessDay.add(remindedAt, GRACE_BUSINESS_DAY);
        return afterDue.isAfter(afterReminder) ? afterDue : afterReminder;
    }
}
