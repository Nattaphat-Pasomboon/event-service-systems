package com.event.backend.modules.admin.entity;

import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "organizer_request")
@Getter
@Setter
@NoArgsConstructor
public class OrganizerRequest {

    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Column(name = "contact_name", nullable = false, length = 100)
    private String contactName;

    @Column(name = "contact_email", nullable = false, length = 150)
    private String contactEmail;

    @Column(name = "contact_phone", nullable = false, length = 20)
    private String contactPhone;

    @Column(name = "business_name", nullable = false, length = 150)
    private String businessName;

    @Column(name = "business_type", nullable = false, length = 80)
    private String businessType;

    @Column(name = "business_address", nullable = false, columnDefinition = "text")
    private String businessAddress;

    @Column(name = "business_detail", columnDefinition = "text")
    private String businessDetail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    @Column(name = "review_due_at", nullable = false)
    private LocalDateTime reviewDueAt;

    @Column(name = "is_data_complete", nullable = false)
    private boolean dataComplete;

    @Column(name = "is_document_valid", nullable = false)
    private boolean documentValid;

    @Column(name = "is_name_matched", nullable = false)
    private boolean nameMatched;

    @Column(name = "is_history_trusted", nullable = false)
    private boolean historyTrusted;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private UserAccount reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "reject_topic", length = 150)
    private String rejectTopic;

    @Column(name = "reject_detail", columnDefinition = "text")
    private String rejectDetail;

    @OneToMany(mappedBy = "organizerRequest", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrganizerDocument> documentList = new ArrayList<>();
}
