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

    public enum Status { PENDING_APPROVAL, AWAITING_PAYMENT, REJECTED, CANCELLED }

    /** สถานะที่ยังถือบูธและสิทธิ์จองของผู้ค้าไว้ */
    public static final List<Status> OPEN_STATUS = List.of(Status.PENDING_APPROVAL, Status.AWAITING_PAYMENT);

    public static final int REVIEW_BUSINESS_DAY = 2;
    private static final int GRACE_BUSINESS_DAY = 1;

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

    @Column(length = 500)
    private String reason;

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
