package com.event.backend.modules.user.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "user_account")
// เขียนเฉพาะคอลัมน์ที่เปลี่ยน งานอื่นที่บันทึกบัญชีพร้อมกับการระงับจะไม่เอา status เก่ามาเขียนทับ
@DynamicUpdate
@Getter
@Setter
@NoArgsConstructor
public class UserAccount {

    public enum Role { ADMIN, ORGANIZER, VENDOR }

    public enum Status { ACTIVE, SUSPENDED, BANNED }

    /** ผลอนุมัติการเป็นผู้จัดงาน ใช้เฉพาะ role ORGANIZER (null สำหรับ role อื่น) */
    public enum OrganizerStatus { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.ACTIVE;

    @Enumerated(EnumType.STRING)
    @Column(name = "organizer_status")
    private OrganizerStatus organizerStatus;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(length = 20)
    private String phone;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
