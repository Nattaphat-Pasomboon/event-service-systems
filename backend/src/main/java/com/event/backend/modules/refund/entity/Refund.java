package com.event.backend.modules.refund.entity;

import com.event.backend.modules.admin.entity.TransactionCase;
import com.event.backend.modules.booking.entity.Booking;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** เงินที่ผู้จัดงานต้องคืนผู้ค้าของการจองหนึ่งรายการ ผู้จัดงานโอนเองแล้วบันทึกว่าคืนแล้ว */
@Entity
@Table(name = "refund")
@Getter
@Setter
@NoArgsConstructor
public class Refund {

    public enum Status { PENDING, REFUNDED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @Column(precision = 10, scale = 2)
    private BigDecimal amount;

    /** ส่วนของ amount ที่มาจากสลิปซึ่งยังไม่ได้ตรวจตอนยกเลิก ผู้จัดงานต้องตรวจก่อนโอน */
    @Column(name = "unverified_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal unverifiedAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Column(name = "due_at")
    private LocalDateTime dueAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "slip_key")
    private String slipKey;

    @Column(columnDefinition = "text")
    private String note;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refunded_by")
    private UserAccount refundedBy;

    @Column(name = "reminded_at")
    private LocalDateTime remindedAt;

    @Column(name = "overdue_notified_at")
    private LocalDateTime overdueNotifiedAt;

    @Column(columnDefinition = "text")
    private String complaint;

    @Column(name = "complained_at")
    private LocalDateTime complainedAt;

    /** เคสของ Admin ที่รายการนี้ถูกร้องเรียนเข้าไป */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "case_id")
    private TransactionCase disputeCase;
}
