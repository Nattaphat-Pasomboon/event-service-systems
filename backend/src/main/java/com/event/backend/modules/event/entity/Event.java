package com.event.backend.modules.event.entity;

import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "event")
@Getter
@Setter
@NoArgsConstructor
public class Event {

    public enum Status { DRAFT, PENDING_APPROVAL, OPEN, CLOSED, COMPLETED, CANCELLED }

    /** MODE_A: ผู้ค้าเลือกตำแหน่งบูธจากผังเอง, MODE_B: ผู้ค้าเลือกโซนหรือประเภทบูธ แล้วผู้จัดงานจัดสรรตำแหน่งให้ */
    public enum BookingMode { MODE_A, MODE_B }

    /** AUTO: ออกใบแจ้งหนี้ให้เองเมื่อพร้อม (A ตอนอนุมัติ, B ตอนจัดสรรบูธ) MANUAL: ผู้จัดงานออกเอง */
    public enum InvoiceMode { AUTO, MANUAL }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(length = 150)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organizer_id")
    private UserAccount organizer;

    @Enumerated(EnumType.STRING)
    @Column(name = "booking_mode")
    private BookingMode bookingMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_mode", nullable = false)
    private InvoiceMode invoiceMode = InvoiceMode.MANUAL;

    @Column(columnDefinition = "text")
    private String description;

    @Column(length = 255)
    private String location;

    /** หมวดของงาน ผู้จัดงานกรอกเอง ใช้กรองตอนค้นหา */
    @Column(length = 100)
    private String category;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    /** เวลาเปิดงาน ใช้นับเวลาไม่เข้าร่วม (ผ่อนผันหลังเปิดงาน) null คือยังไม่ตั้ง */
    @Column(name = "open_time")
    private LocalTime openTime;

    /** เหตุผลและเวลาที่ผู้จัดงานยกเลิก มีเมื่อยกเลิกผ่าน POST /events/{id}/cancel */
    @Column(name = "cancel_reason", columnDefinition = "text")
    private String cancelReason;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "image_key")
    private String imageKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.DRAFT;

    @Column(name = "layout_published_at")
    private LocalDateTime layoutPublishedAt;
}
