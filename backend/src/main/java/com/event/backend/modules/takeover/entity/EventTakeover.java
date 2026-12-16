package com.event.backend.modules.takeover.entity;

import com.event.backend.modules.event.entity.Event;
import com.event.backend.modules.user.entity.UserAccount;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Admin หนึ่งคนดูแลงานหนึ่งงานแทนผู้จัดงาน endedAt เป็น null คือยังดูแลอยู่ */
@Entity
@Table(name = "event_takeover")
@Getter
@Setter
@NoArgsConstructor
public class EventTakeover {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admin_id", nullable = false)
    private UserAccount admin;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "ended_at")
    private LocalDateTime endedAt;
}
