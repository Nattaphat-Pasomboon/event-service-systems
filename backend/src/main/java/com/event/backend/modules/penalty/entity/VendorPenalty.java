package com.event.backend.modules.penalty.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** สิทธิ์จองของผู้ค้า มีแถวเมื่อเคยถูกนับ No-show อย่างน้อยหนึ่งครั้ง ไม่มีแถวคือไม่มีโทษ */
@Entity
@Table(name = "vendor_penalty")
@Getter
@Setter
@NoArgsConstructor
public class VendorPenalty {

    public enum Status { ACTIVE, APPEAL_REQUIRED, BANNED }

    @Id
    @Column(name = "vendor_id")
    private UUID vendorId;

    @Column(name = "no_show_count", nullable = false)
    private int noShowCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.ACTIVE;

    /** Admin อนุมัติอุทธรณ์ของ No-show ครั้งที่ 2 แล้ว */
    @Column(name = "appeal_cleared", nullable = false)
    private boolean appealCleared;

    @Column(name = "banned_until")
    private LocalDateTime bannedUntil;

    /** นับเฉพาะ No-show ตั้งแต่เวลานี้ null คือนับทั้งหมด */
    @Column(name = "counted_since")
    private LocalDateTime countedSince;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public VendorPenalty(UUID vendorId, LocalDateTime now) {
        this.vendorId = vendorId;
        this.updatedAt = now;
    }
}
