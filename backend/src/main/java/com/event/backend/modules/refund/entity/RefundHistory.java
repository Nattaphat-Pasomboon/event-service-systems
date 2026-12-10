package com.event.backend.modules.refund.entity;

import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** ประวัติของรายการคืนเงิน เพิ่มอย่างเดียว actor เป็น null เมื่อระบบเป็นผู้บันทึก */
@Entity
@Table(name = "refund_history")
@Getter
@Setter
@NoArgsConstructor
public class RefundHistory {

    public enum Action { CREATED, REMINDED, OVERDUE, REFUNDED, COMPLAINED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "refund_id", nullable = false)
    private Refund refund;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Action action;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private UserAccount actor;

    @Column(columnDefinition = "text")
    private String detail;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public static RefundHistory of(Refund refund, Action action, UserAccount actor, String detail, LocalDateTime at) {
        RefundHistory history = new RefundHistory();
        history.setRefund(refund);
        history.setAction(action);
        history.setActor(actor);
        history.setDetail(detail);
        history.setCreatedAt(at);
        return history;
    }
}
