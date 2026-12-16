package com.event.backend.modules.payment.entity;

import com.event.backend.modules.invoice.entity.Invoice;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** สลิปที่ผู้ค้าส่งหนึ่งครั้ง ใบแจ้งหนี้หนึ่งใบส่งได้ไม่เกิน {@link #MAX_ATTEMPT} ครั้ง */
@Entity
@Table(name = "payment")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    public enum Status { PENDING, CONFIRMED, REJECTED }

    public static final int MAX_ATTEMPT = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false)
    private Invoice invoice;

    /** ครั้งที่ส่ง เริ่มที่ 1 */
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "attempt_no", nullable = false)
    private int attemptNo;

    /** ยอดที่ผู้ค้าระบุว่าโอน */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    /** ยอดที่ผู้จัดงานตรวจแล้วรับรอง null จนกว่าจะตรวจ */
    @Column(name = "verified_amount", precision = 10, scale = 2)
    private BigDecimal verifiedAmount;

    @Column(name = "slip_key", nullable = false)
    private String slipKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private UserAccount reviewedBy;

    @Column(name = "reject_reason", length = 500)
    private String rejectReason;

    /** เวลาที่เตือนผู้จัดงานว่ามีสลิปรอตรวจเกินกำหนด null คือยังไม่เตือน */
    @Column(name = "reviewer_reminded_at")
    private LocalDateTime reviewerRemindedAt;

    /** เวลาที่แจ้ง Admin ว่าผู้จัดงานยังไม่ตรวจสลิปหลังเตือนแล้ว null คือยังไม่แจ้ง */
    @Column(name = "admin_notified_at")
    private LocalDateTime adminNotifiedAt;
}
