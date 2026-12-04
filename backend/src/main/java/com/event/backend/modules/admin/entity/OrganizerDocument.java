package com.event.backend.modules.admin.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "organizer_document")
@Getter
@Setter
@NoArgsConstructor
public class OrganizerDocument {

    public enum Type { ID_CARD, BUSINESS_REGISTRATION, BUSINESS_PHOTO, PORTFOLIO }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_request_id", nullable = false)
    private OrganizerRequest organizerRequest;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Column(name = "file_key", nullable = false)
    private String fileKey;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;
}
