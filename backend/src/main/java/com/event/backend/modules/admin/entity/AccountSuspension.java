package com.event.backend.modules.admin.entity;

import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "account_suspension")
@Getter
@Setter
@NoArgsConstructor
public class AccountSuspension {

    public enum Type { TEMPORARY, PERMANENT }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Column(nullable = false, columnDefinition = "text")
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "suspended_by", nullable = false)
    private UserAccount suspendedBy;

    @Column(name = "suspended_at", nullable = false)
    private LocalDateTime suspendedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lifted_by")
    private UserAccount liftedBy;

    @Column(name = "lifted_at")
    private LocalDateTime liftedAt;
}
