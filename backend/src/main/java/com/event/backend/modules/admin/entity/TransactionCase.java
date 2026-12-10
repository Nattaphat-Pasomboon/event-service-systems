package com.event.backend.modules.admin.entity;

import com.event.backend.modules.payment.entity.Payment;
import com.event.backend.modules.refund.entity.Refund;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "transaction_case")
@Getter
@Setter
@NoArgsConstructor
public class TransactionCase {

    public enum Type { REFUND_OVERDUE, PAYMENT_DISPUTE }

    public enum Status { OPEN, RESOLVED, MONITORING, ESCALATED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_id", nullable = false)
    private UserAccount organizer;

    /** null ในเคสที่รวมคำร้องเรียนคืนเงินของผู้ค้าหลายราย */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vendor_id")
    private UserAccount vendor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_id")
    private Refund refund;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(name = "refund_due_at")
    private LocalDateTime refundDueAt;

    @Column(name = "evidence_key")
    private String evidenceKey;

    @Column(name = "resolution_note", columnDefinition = "text")
    private String resolutionNote;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "suspension_id")
    private AccountSuspension suspension;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "closed_by")
    private UserAccount closedBy;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "transactionCase", cascade = CascadeType.ALL)
    @OrderBy("createdAt")
    private List<TransactionCaseNote> noteList = new ArrayList<>();
}
