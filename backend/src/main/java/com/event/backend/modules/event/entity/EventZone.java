package com.event.backend.modules.event.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "event_zone")
@Getter
@Setter
@NoArgsConstructor
public class EventZone {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(nullable = false, length = 50)
    private String name;

    /** ค่าเช่าต่อบูธในโซนนี้ */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;
}
