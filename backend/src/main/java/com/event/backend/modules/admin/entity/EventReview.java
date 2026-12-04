package com.event.backend.modules.admin.entity;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "event_review")
@Getter
@Setter
@NoArgsConstructor
public class EventReview {

    public enum Result { APPROVED, RETURNED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "review_due_at", nullable = false)
    private LocalDateTime reviewDueAt;

    @Enumerated(EnumType.STRING)
    private Result result;

    @JdbcTypeCode(SqlTypes.JSON)
    private String checklist;

    @Column(name = "fix_section", length = 100)
    private String fixSection;

    @Column(columnDefinition = "text")
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private UserAccount reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;
}
