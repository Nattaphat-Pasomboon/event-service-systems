package com.event.backend.modules.event.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "event_booth")
@Getter
@Setter
@NoArgsConstructor
public class EventBooth {

    public enum Status { AVAILABLE, DISABLED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "zone_id")
    private EventZone zone;

    @Column(nullable = false, length = 10)
    private String code;

    @Column(name = "width_m", nullable = false, precision = 5, scale = 2)
    private BigDecimal widthM;

    @Column(name = "depth_m", nullable = false, precision = 5, scale = 2)
    private BigDecimal depthM;

    @Column(name = "pos_x")
    private Integer posX;

    @Column(name = "pos_y")
    private Integer posY;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.AVAILABLE;
}
