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

    public OrganizerProfile(UUID userId) {
        this.userId = userId;
    }
}
