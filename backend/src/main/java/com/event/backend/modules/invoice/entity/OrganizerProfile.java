package com.event.backend.modules.invoice.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** ข้อมูลภาษีของผู้จัดงาน ผู้จัดงานที่ไม่เคยตั้งค่าถือว่าไม่จด VAT */
@Entity
@Table(name = "organizer_profile")
@Getter
@Setter
@NoArgsConstructor
public class OrganizerProfile {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "vat_registered", nullable = false)
    private boolean vatRegistered;

    @Column(name = "tax_id", length = 13)
    private String taxId;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "bank_account_name", length = 150)
    private String bankAccountName;

    @Column(name = "bank_account_number", length = 15)
    private String bankAccountNumber;

    /** เบอร์โทร 10 หลัก เลขบัตรประชาชนหรือเลขผู้เสียภาษี 13 หลัก หรือ e-Wallet 15 หลัก */
    @Column(name = "promptpay_id", length = 15)
    private String promptPayId;

    public boolean hasBankAccount() {
        return bankAccountNumber != null;
    }

    /** มีช่องทางให้ผู้ค้าโอนอย่างน้อยหนึ่งทาง */
    public boolean canReceivePayment() {
        return hasBankAccount() || promptPayId != null;
    }

    public OrganizerProfile(UUID userId) {
        this.userId = userId;
    }
}
