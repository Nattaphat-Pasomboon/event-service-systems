package com.event.backend.modules.invoice.entity;

import com.event.backend.modules.booking.entity.Booking;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "invoice")
@Getter
@Setter
@NoArgsConstructor
public class Invoice {

    /** ORGANIZER: ผู้จัดงานออกเอง, AUTO: งานตั้งให้ออกอัตโนมัติ, OVERDUE: ระบบออกให้เพราะผู้จัดงานเลยกำหนด */
    public enum IssuedBy { ORGANIZER, AUTO, OVERDUE }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 20)
    private String number;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Enumerated(EnumType.STRING)
    @Column(name = "issued_by", nullable = false)
    private IssuedBy issuedBy;

    @Column(name = "issued_at", nullable = false)
    private LocalDateTime issuedAt;

    /** ผู้ค้าต้องชำระภายในเวลานี้ */
    @Column(name = "due_at", nullable = false)
    private LocalDateTime dueAt;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal subtotal;

    /** อัตรา VAT เป็นเปอร์เซ็นต์ 0 เมื่อผู้จัดงานไม่จด VAT */
    @Column(name = "vat_rate", nullable = false, precision = 4, scale = 2)
    private BigDecimal vatRate;

    @Column(name = "vat_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal vatAmount;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal total;

    @Column(name = "seller_vat_registered", nullable = false)
    private boolean sellerVatRegistered;

    @Column(name = "seller_tax_id", length = 13)
    private String sellerTaxId;
}
