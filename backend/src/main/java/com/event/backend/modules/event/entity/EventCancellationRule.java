package com.event.backend.modules.event.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** ยกเลิกก่อนวันจัดงานอย่างน้อย daysBefore วัน คืนเงิน refundPercent % */
@Entity
@Table(name = "event_cancellation_rule")
@Getter
@Setter
@NoArgsConstructor
public class EventCancellationRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "days_before", nullable = false)
    private int daysBefore;

    @Column(name = "refund_percent", nullable = false)
    private int refundPercent;
}
