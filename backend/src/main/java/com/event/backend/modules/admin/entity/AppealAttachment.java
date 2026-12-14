package com.event.backend.modules.admin.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "appeal_attachment")
@Getter
@Setter
@NoArgsConstructor
public class AppealAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appeal_id", nullable = false)
    private Appeal appeal;

    @Column(name = "file_key", nullable = false)
    private String fileKey;

    @Column(name = "uploaded_at", nullable = false)
    private LocalDateTime uploadedAt;
}
