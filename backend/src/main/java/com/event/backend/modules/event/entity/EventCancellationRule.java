package com.event.backend.modules.event.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * ยกเลิกก่อนวันเริ่มงานอย่างน้อย daysBefore วัน (วันปฏิทิน ไม่ใช่วันทำการ รวมค่าที่เท่ากันพอดี) คืนเงิน refundPercent %
 * เช่น 14 → 100, 7 → 50, 0 → 0 คือ 14 วันขึ้นไปคืนเต็ม 7-13 วันคืนครึ่ง น้อยกว่า 7 วันไม่คืน
 */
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
